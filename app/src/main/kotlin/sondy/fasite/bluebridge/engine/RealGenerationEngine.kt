package sondy.fasite.bluebridge.engine

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import sondy.fasite.bluebridge.BuildConfig
import sondy.fasite.bluebridge.coreengine.AudioAssembler
import sondy.fasite.bluebridge.coreengine.ChapterCompileConfig
import sondy.fasite.bluebridge.coreengine.ChapterCompiler
import sondy.fasite.bluebridge.coreengine.ChapterIR
import sondy.fasite.bluebridge.coreengine.CharacterRecord
import sondy.fasite.bluebridge.coreengine.CharacterRegistry
import sondy.fasite.bluebridge.coreengine.CharMap
import sondy.fasite.bluebridge.coreengine.ChunkCheckpoint
import sondy.fasite.bluebridge.coreengine.ChunkCompileStat
import sondy.fasite.bluebridge.coreengine.DirectOpenAiLlmClient
import sondy.fasite.bluebridge.coreengine.Emotion
import sondy.fasite.bluebridge.coreengine.EphemeralSecret
import sondy.fasite.bluebridge.coreengine.FishTtsClient
import sondy.fasite.bluebridge.coreengine.IrCoverage
import sondy.fasite.bluebridge.coreengine.Jump3rMp3Encoder
import sondy.fasite.bluebridge.coreengine.LeaseCryptoClient
import sondy.fasite.bluebridge.coreengine.LlmAnnotationClient
import sondy.fasite.bluebridge.coreengine.LlmChatResponse
import sondy.fasite.bluebridge.coreengine.LlmPermanentException
import sondy.fasite.bluebridge.coreengine.LlmRateLimitedException
import sondy.fasite.bluebridge.coreengine.QwenTtsClient
import sondy.fasite.bluebridge.coreengine.RegistrySnapshot
import sondy.fasite.bluebridge.coreengine.RenderPlanner
import sondy.fasite.bluebridge.coreengine.RenderUnit
import sondy.fasite.bluebridge.coreengine.SegmentIR
import sondy.fasite.bluebridge.coreengine.Segmenter
import sondy.fasite.bluebridge.coreengine.SourceIngest
import sondy.fasite.bluebridge.coreengine.TextSanitizer
import sondy.fasite.bluebridge.coreengine.TtsPermanentException
import sondy.fasite.bluebridge.coreengine.TtsRateLimitedException
import sondy.fasite.bluebridge.coreengine.TtsRateLimiter
import sondy.fasite.bluebridge.coreengine.TtsSynthResult
import sondy.fasite.bluebridge.coreengine.TtsSynthesizer
import sondy.fasite.bluebridge.coreengine.VoicePool
import sondy.fasite.bluebridge.data.db.BookEntity
import sondy.fasite.bluebridge.data.db.ChapterArtifactEntity
import sondy.fasite.bluebridge.data.db.ChapterEntity
import sondy.fasite.bluebridge.data.db.CharacterRegistryEntity
import sondy.fasite.bluebridge.data.db.RoleBindingEntity
import sondy.fasite.bluebridge.data.db.SondyDatabase
import sondy.fasite.bluebridge.data.db.TaskEntity
import sondy.fasite.bluebridge.data.security.SecureModelKeyStore
import sondy.fasite.bluebridge.data.storage.LocalStorageManager
import sondy.fasite.bluebridge.network.ApiResult
import sondy.fasite.bluebridge.network.SondyApiClient
import sondy.fasite.bluebridge.network.dto.ApiErrorCode
import sondy.fasite.bluebridge.network.dto.LeaseRequestDto
import sondy.fasite.bluebridge.network.dto.LeaseSettleRequestDto
import sondy.fasite.bluebridge.network.dto.LeaseUsageReportDto
import sondy.fasite.bluebridge.network.dto.QuotaDto
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException

/**
 * Production native Kotlin audiobook generation engine (E01–E06 + Story Forge Transparent Workbench).
 *
 * Key guarantees:
 * - Pure Kotlin native sparse-annotation compiler (`PROTOCOL_V1` + `p2`) + Story Forge 63-voice pool.
 * - Normalizes all voice IDs via [VoicePool.resolveFishVoiceId] so Fish Audio never receives invalid DB PKs.
 * - Chapter-batch TTS leases (up to 24 uncached units per lease) + [NonCancellable] lease release/settle
 *   so zero `ACTIVE` leases ever leak and quota updates stay smooth & exact.
 * - Supports `FULL` (parse+render), `PARSE_ONLY` (script allocation only), `RENDER_ONLY`,
 *   per-sentence audition (`auditionSegment`), inline script editing (`updateSegmentAssignment`),
 *   and real-time global chapter progress synchronization (`chapterLiveProgress`).
 */
class RealGenerationEngine(
    private val appContext: Context,
    private val database: SondyDatabase,
    private val storage: LocalStorageManager,
    private val apiClientProvider: () -> SondyApiClient,
    private val modelKeyStore: SecureModelKeyStore,
    private val onQuotaUpdated: (QuotaDto) -> Unit = {},
) : GenerationEngine {

    override val engineType: EngineType = EngineType.FUTURE_REAL
    override val isAvailable: Boolean = true

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // Global concurrency gates (LLM = 2, TTS = 6 with shared 150 RPM token bucket under 180 RPM ceiling)
    private val llmGate = Semaphore(permits = 2)
    private val ttsGate = Semaphore(permits = 4)
    private val qwenRateLimiter = TtsRateLimiter(requestsPerMinute = TtsRateLimiter.DEFAULT_RPM, maxBurst = TtsRateLimiter.DEFAULT_BURST)

    // Per-book sequential character-registry commit lock
    private val bookLocks = ConcurrentHashMap<String, Mutex>()
    // Active task jobs & run options keyed by taskId
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val taskRunModes = ConcurrentHashMap<String, Pair<GenerationRunMode, Boolean>>()
    // Track live ephemeral secrets so logout/cancel wipes them immediately
    private val liveSecrets = ConcurrentHashMap.newKeySet<EphemeralSecret>()

    private val _chapterLiveProgress = MutableStateFlow<Map<String, ChapterLiveProgress>>(emptyMap())
    val chapterLiveProgress: StateFlow<Map<String, ChapterLiveProgress>> = _chapterLiveProgress.asStateFlow()

    private val mp3Encoder = Jump3rMp3Encoder()

    @Serializable
    private data class StoredChunkCheckpoint(
        val chunkId: String,
        val rawOutput: String,
        val annotations: Map<String, List<String>>,
        val noDialogueIds: List<String>,
        val stat: ChunkCompileStat,
    )

    private class QuotaBlockedException(
        val blockedWindows: List<String>,
        val nextRecoveryAt: String?,
        val eligibleAt: String?,
        message: String,
    ) : RuntimeException(message)

    private class EntitlementBlockedException(message: String) : RuntimeException(message)
    private class ServiceBlockedException(val errorCode: String, message: String) : RuntimeException(message)
    private class NetworkBlockedException(message: String) : RuntimeException(message)

    init {
        scope.launch {
            recoverInterruptedTasks()
        }
    }

    private suspend fun recoverInterruptedTasks() {
        runCatching {
            val db = database.openHelper.writableDatabase
            val now = System.currentTimeMillis()
            db.execSQL(
                "UPDATE tasks SET taskState = 'PAUSED', errorMessage = '上次后台任务已中断，可点击继续生成', updatedAt = ? WHERE taskState IN ('RUNNING','QUEUED')",
                arrayOf<Any>(now),
            )
            db.execSQL(
                "UPDATE chapters SET state = 'PENDING', progressPercent = 0 WHERE state = 'GENERATING'",
            )
            db.execSQL(
                "UPDATE chapter_artifacts SET parseStatus = 'PENDING' WHERE parseStatus = 'COMPILING'",
            )
            db.execSQL(
                "UPDATE chapter_artifacts SET audioStatus = 'PENDING' WHERE audioStatus = 'SYNTHESIZING'",
            )
        }
    }

    override suspend fun enqueue(request: GenerationRequest): TaskId =
        enqueueWithMode(request, GenerationRunMode.FULL, forceReparse = false)

    suspend fun enqueueWithMode(
        request: GenerationRequest,
        mode: GenerationRunMode = GenerationRunMode.FULL,
        forceReparse: Boolean = false,
    ): TaskId {
        val activeTasks = database.taskDao().getActiveTasksForBook(request.bookId)
        val activeChapterIds = activeTasks.flatMap { parseChapterIds(it.chapterIdsJson) }.map(::ChapterId).toSet()
        GenerationStateMachine.validateNoChapterOverlap(
            bookId = request.bookId,
            requestedChapters = request.chapterIds,
            activeBookChapterIds = activeChapterIds,
        )

        val now = System.currentTimeMillis()
        val taskId = "task_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val chapters = database.chapterDao().getChaptersSync(request.bookId)
        val artifacts = database.chapterArtifactDao().getArtifactsForBook(request.bookId).associateBy { it.chapterId }
        val selectedSet = request.chapterIds.map { it.value }.toSet()
        val alreadyDone = when (mode) {
            GenerationRunMode.PARSE_ONLY -> if (forceReparse) 0 else chapters.count {
                it.chapterId in selectedSet && artifacts[it.chapterId]?.parseStatus == "DONE"
            }
            else -> chapters.count {
                it.chapterId in selectedSet && it.state == "DONE" && storage.isPlayableAudioFile(it.audioPath) && !forceReparse
            }
        }

        val entity = TaskEntity(
            taskId = taskId,
            bookId = request.bookId,
            ownerId = request.ownerId,
            engineType = engineType.name,
            taskState = TaskState.QUEUED.name,
            completedChapters = alreadyDone,
            totalChapters = request.chapterIds.size,
            currentChapterId = request.chapterIds.firstOrNull()?.value,
            stage = if (mode == GenerationRunMode.RENDER_ONLY) GenerationStage.SYNTHESIZE_AUDIO.name else GenerationStage.ANALYZE_TEXT.name,
            progressFraction = if (request.chapterIds.isNotEmpty()) alreadyDone.toFloat() / request.chapterIds.size else 0f,
            chapterIdsJson = json.encodeToString(request.chapterIds.map { it.value }),
            llmProfileName = request.llmProfileRef.displayName,
            ttsProfileName = request.ttsProfileRef.displayName,
            usesBuiltinQuota = request.usesBuiltinQuota,
            createdAt = now,
            updatedAt = now,
        )
        database.taskDao().upsertTask(entity)

        // Reset failed chapters (or all selected when forceReparse) back to clean state
        chapters.filter { it.chapterId in selectedSet && (it.state == "FAILED" || forceReparse) }.forEach { ch ->
            val keepAudio = !forceReparse && ch.state == "DONE" && storage.isPlayableAudioFile(ch.audioPath)
            database.chapterDao().updateChapterStatus(
                chapterId = ch.chapterId,
                state = if (keepAudio) "DONE" else "PENDING",
                progress = if (keepAudio) 100 else 0,
                audioPath = if (keepAudio) ch.audioPath else null,
                durationMs = if (keepAudio) ch.durationMs else 0L,
                engineType = engineType.name,
                errorMessage = null,
            )
            if (forceReparse) {
                database.chapterArtifactDao().deleteArtifact(ch.chapterId)
            }
        }

        taskRunModes[taskId] = mode to forceReparse
        launchTaskJob(taskId, request.llmProfileRef.profileId, request.ttsProfileRef.profileId)
        return TaskId(taskId)
    }

    override fun observe(taskId: TaskId): Flow<GenerationSnapshot?> =
        database.taskDao().observeTask(taskId.value).map { it?.toSnapshot() }

    override fun observeAll(): Flow<List<GenerationSnapshot>> =
        database.taskDao().observeAllTasks().map { list -> list.map { it.toSnapshot() } }

    override suspend fun pause(taskId: TaskId) {
        activeJobs.remove(taskId.value)?.cancel()
        val task = database.taskDao().getTask(taskId.value) ?: return
        val cur = runCatching { TaskState.valueOf(task.taskState) }.getOrNull() ?: return
        if (GenerationStateMachine.canPause(cur)) {
            database.taskDao().upsertTask(
                task.copy(
                    taskState = TaskState.PAUSED.name,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
        resetGeneratingChaptersForBook(task.bookId)
        updateForegroundServiceState()
    }

    override suspend fun resume(taskId: TaskId) {
        val task = database.taskDao().getTask(taskId.value) ?: return
        val cur = runCatching { TaskState.valueOf(task.taskState) }.getOrNull() ?: return
        if (!GenerationStateMachine.canResume(cur)) return
        database.taskDao().upsertTask(
            task.copy(
                taskState = TaskState.QUEUED.name,
                errorCode = null,
                errorMessage = null,
                blockedWindowsJson = "[]",
                nextRecoveryAt = null,
                eligibleAt = null,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        launchTaskJob(task.taskId, null, null)
    }

    override suspend fun retryFailedChapter(taskId: TaskId, chapterId: ChapterId) {
        val task = database.taskDao().getTask(taskId.value) ?: return
        database.chapterDao().updateChapterStatus(
            chapterId = chapterId.value,
            state = "PENDING",
            progress = 0,
            audioPath = null,
            durationMs = 0L,
            engineType = engineType.name,
            errorMessage = null,
        )
        database.taskDao().upsertTask(
            task.copy(
                taskState = TaskState.QUEUED.name,
                errorCode = null,
                errorMessage = null,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        launchTaskJob(task.taskId, null, null)
    }

    override suspend fun cancel(taskId: TaskId) {
        activeJobs.remove(taskId.value)?.cancel()
        taskRunModes.remove(taskId.value)
        val task = database.taskDao().getTask(taskId.value) ?: return
        database.taskDao().upsertTask(
            task.copy(
                taskState = TaskState.CANCELLED.name,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        resetGeneratingChaptersForBook(task.bookId)
        updateForegroundServiceState()
    }

    fun pauseAllActiveTasks() {
        val ids = activeJobs.keys.toList()
        scope.launch {
            for (id in ids) {
                runCatching { pause(TaskId(id)) }
            }
        }
    }

    /**
     * Immediately stops all active tasks and zeroes every in-memory ephemeral built-in secret on logout.
     */
    fun clearSensitiveMemoryOnLogout() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        taskRunModes.clear()
        _chapterLiveProgress.value = emptyMap()
        liveSecrets.forEach { runCatching { it.close() } }
        liveSecrets.clear()
        GenerationForegroundService.stop(appContext)
    }

    // -- Story Forge Transparent Workbench APIs -------------------------------

    /**
     * Loads complete transparent state for a single chapter:
     * raw text preview (when unparsed), parsed script segments with speaker/emotion/voice,
     * per-segment verified TTS cache audio paths, and character registry.
     */
    suspend fun loadChapterWorkbench(
        ownerId: String,
        bookId: String,
        chapterId: String,
    ): ChapterWorkbenchData? = withContext(Dispatchers.IO) {
        val book = database.bookDao().getBook(bookId, ownerId) ?: return@withContext null
        val chapter = database.chapterDao().getChapter(chapterId) ?: return@withContext null
        val sourceFile = File(book.sourcePath)
        val rawText = if (sourceFile.isFile) {
            extractChapterText(sourceFile.readText(Charsets.UTF_8), chapter)
        } else {
            ""
        }
        val artifact = database.chapterArtifactDao().getArtifact(chapterId)
        val registry = loadBookRegistry(bookId)
        val safeNarratorVoice = VoicePool.resolveQwenVoiceId(book.narratorVoiceId)
        val narratorSpec = VoicePool.BY_VOICE_ID[safeNarratorVoice] ?: VoicePool.BY_CATEGORY[VoicePool.NARRATOR_CATEGORY]
        val narratorLabel = book.narratorVoiceName.ifBlank { narratorSpec?.displayName ?: "旁白" }
        val singleNarratorMode = book.narrationMode == NarrationMode.SINGLE_NARRATOR.name

        val ttsProfile = resolveModelProfile(ownerId, "TTS", null)
        val activeTtsModel = ttsProfile.modelName.ifBlank { QwenTtsClient.DEFAULT_MODEL }
        val cacheDir = storage.ttsCacheDir(ownerId)
        val probeClient = QwenTtsClient(
            endpointUrl = ttsProfile.baseUrl,
            modelName = activeTtsModel,
            apiKeyProvider = { "" },
            cacheDir = cacheDir,
            verifier = AndroidMediaCodecDecoder,
        )

        val irFile = artifact?.irPath?.let(::File)?.takeIf { it.isFile }
            ?: storage.chapterIrFile(ownerId, bookId, chapterId).takeIf { it.isFile }
        val ir = irFile?.let { runCatching { ChapterIR.fromJson(it.readText(Charsets.UTF_8)) }.getOrNull() }

        val hasSpokenContentRegex = Regex("""[\p{IsHan}A-Za-z0-9]""")
        val segments = if (ir != null) {
            ir.segments
                .filter { seg ->
                    val trimmed = seg.renderText.trim()
                    trimmed.isNotEmpty() && hasSpokenContentRegex.containsMatchIn(trimmed)
                }
                .mapIndexed { idx, seg ->
                val isNarration = singleNarratorMode || seg.kind == "narration"
                val charRec = if (!isNarration && seg.speakerId.startsWith("c")) registry.get(seg.speakerId) else null
                val speakerName = if (isNarration) "旁白" else (charRec?.canonicalName ?: "角色 ${seg.speakerId}")
                val voiceId = if (isNarration) {
                    safeNarratorVoice
                } else {
                    VoicePool.resolveQwenVoiceId(charRec?.providerVoiceId, safeNarratorVoice, charRec?.voiceCategory)
                }
                val voiceLabel = if (isNarration) {
                    narratorLabel
                } else {
                    val spec = charRec?.voiceCategory?.let { VoicePool.canonicalCategory(it)?.let(VoicePool.BY_CATEGORY::get) }
                        ?: VoicePool.BY_VOICE_ID[voiceId]
                    spec?.displayName ?: spec?.label?.substringBefore("·")?.trim() ?: charRec?.voiceCategory ?: "默认音色"
                }
                val unit = RenderPlanner.buildSingleSegmentUnit(
                    seg = seg,
                    registry = registry,
                    narratorVoiceId = safeNarratorVoice,
                    singleNarratorMode = singleNarratorMode,
                    ttsModel = activeTtsModel,
                )
                val cachedAudio = unit?.let { probeClient.cachedAudioFileIfValid(it)?.absolutePath }
                WorkbenchSegmentItem(
                    segmentId = seg.id,
                    seqIndex = idx,
                    kind = if (isNarration) "narration" else "dialogue",
                    speakerId = if (isNarration) "narr" else seg.speakerId,
                    speakerName = speakerName,
                    voiceId = voiceId,
                    voiceLabel = voiceLabel,
                    emotion = seg.emotion,
                    text = seg.renderText.trim(),
                    cachedAudioPath = cachedAudio,
                )
            }
        } else {
            emptyList()
        }

        val hasPlayableChapterAudio = chapter.state == "DONE" && storage.isPlayableAudioFile(chapter.audioPath)
        val effectiveParseStatus = when {
            ir != null -> "DONE"
            else -> artifact?.parseStatus ?: "PENDING"
        }
        val effectiveAudioStatus = when {
            hasPlayableChapterAudio && artifact?.audioStatus != "PENDING" -> "DONE"
            chapter.state == "FAILED" -> "FAILED"
            else -> artifact?.audioStatus ?: if (hasPlayableChapterAudio) "DONE" else "PENDING"
        }

        ChapterWorkbenchData(
            bookId = bookId,
            bookTitle = book.title,
            chapterId = chapterId,
            chapterIndex = chapter.orderIndex,
            chapterTitle = chapter.title,
            rawText = rawText,
            parseStatus = effectiveParseStatus,
            audioStatus = effectiveAudioStatus,
            chapterState = chapter.state,
            chapterAudioPath = if (hasPlayableChapterAudio) chapter.audioPath else null,
            chapterDurationMs = chapter.durationMs,
            chapterError = chapter.errorMessage,
            segments = segments,
            characters = registry.listCharacters(),
            narratorVoiceId = safeNarratorVoice,
            narratorVoiceLabel = narratorLabel,
            hasStaleAudio = hasPlayableChapterAudio && artifact?.audioStatus == "PENDING",
        )
    }

    /**
     * Inline edit for a single script segment (speaker / emotion / optional text tweak).
     * Preserves untouched segments' TTS cache and marks chapter audio stale (`PENDING`) for re-stitching.
     */
    suspend fun updateSegmentAssignment(
        ownerId: String,
        bookId: String,
        chapterId: String,
        segmentId: String,
        speakerId: String,
        emotion: String,
        newText: String? = null,
    ): ChapterWorkbenchData? = withContext(Dispatchers.IO) {
        val lock = bookLocks.computeIfAbsent(bookId) { Mutex() }
        lock.withLock {
            val irFile = storage.chapterIrFile(ownerId, bookId, chapterId)
            if (!irFile.isFile) return@withLock null
            val ir = ChapterIR.fromJson(irFile.readText(Charsets.UTF_8))
            val normEmotion = Emotion.normalizeOrNull(emotion)?.wireName ?: "neutral"
            val isNarr = speakerId == "narr" || speakerId == "narrator"
            val updatedSegments = ir.segments.map { seg ->
                if (seg.id != segmentId) seg
                else seg.copy(
                    kind = if (isNarr) "narration" else "dialogue",
                    speakerId = if (isNarr) "narr" else speakerId,
                    emotion = normEmotion,
                    renderText = newText?.trim()?.takeIf { it.isNotEmpty() } ?: seg.renderText,
                    origin = "manual_edit",
                )
            }
            val updatedIr = ir.copy(segments = updatedSegments)
            storage.atomicWrite(irFile) { it.write(updatedIr.toJson().toByteArray(Charsets.UTF_8)) }

            val existingArtifact = database.chapterArtifactDao().getArtifact(chapterId)
            database.chapterArtifactDao().upsertArtifact(
                ChapterArtifactEntity(
                    chapterId = chapterId,
                    bookId = bookId,
                    chapterSha256 = updatedIr.chapterSha256,
                    irPath = irFile.absolutePath,
                    planPath = null,
                    checkpointsJson = existingArtifact?.checkpointsJson ?: "{}",
                    parseStatus = "DONE",
                    audioStatus = "PENDING",
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
        loadChapterWorkbench(ownerId, bookId, chapterId)
    }

    /**
     * Adds a new character to a book's registry so users can assign it right from the segment editor.
     */
    suspend fun addBookCharacter(
        bookId: String,
        name: String,
        voiceCategory: String,
    ): CharacterRecord = withContext(Dispatchers.IO) {
        val lock = bookLocks.computeIfAbsent(bookId) { Mutex() }
        lock.withLock {
            val reg = loadBookRegistry(bookId)
            val safeCat = if (VoicePool.isValidCategory(voiceCategory) && voiceCategory != VoicePool.NARRATOR_CATEGORY) {
                voiceCategory
            } else {
                VoicePool.fallbackCategory("unknown", "supporting")
            }
            val stableId = reg.registerNew(
                tmpId = null,
                name = name.trim(),
                gender = "unknown",
                importance = "supporting",
                voiceCategory = safeCat,
                chapterIndex = 0,
            )
            reg.bindVoice(stableId, safeCat)
            saveBookRegistry(bookId, reg)
            syncRolesToRoom(bookId, reg)
            reg.get(stableId)!!
        }
    }

    /**
     * Synthesizes (or returns verified cached audio for) a SINGLE sentence so users can audition
     * any line in the script immediately before rendering the entire chapter!
     */
    suspend fun auditionSegment(
        ownerId: String,
        bookId: String,
        chapterId: String,
        segmentId: String,
        forceRegen: Boolean = false,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val book = database.bookDao().getBook(bookId, ownerId)
                ?: throw IllegalStateException("作品不存在")
            val irFile = storage.chapterIrFile(ownerId, bookId, chapterId)
            if (!irFile.isFile) throw IllegalStateException("请先解析本章剧本后再试听")
            val ir = ChapterIR.fromJson(irFile.readText(Charsets.UTF_8))
            val seg = ir.segments.firstOrNull { it.id == segmentId }
                ?: throw IllegalStateException("未找到对应台词片段")

            val registry = loadBookRegistry(bookId)
            val safeNarrator = VoicePool.resolveQwenVoiceId(book.narratorVoiceId)
            val singleNarratorMode = book.narrationMode == NarrationMode.SINGLE_NARRATOR.name
            val ttsProfile = resolveModelProfile(ownerId, "TTS", null)
            val activeTtsModel = ttsProfile.modelName.ifBlank { QwenTtsClient.DEFAULT_MODEL }
            val unit = RenderPlanner.buildSingleSegmentUnit(
                seg = seg,
                registry = registry,
                narratorVoiceId = safeNarrator,
                singleNarratorMode = singleNarratorMode,
                ttsModel = activeTtsModel,
            ) ?: throw IllegalStateException("该片段没有可朗读内容")

            val cacheDir = storage.ttsCacheDir(ownerId)
            val probeClient = QwenTtsClient(
                endpointUrl = ttsProfile.baseUrl,
                modelName = activeTtsModel,
                apiKeyProvider = { "" },
                cacheDir = cacheDir,
                verifier = AndroidMediaCodecDecoder,
            )
            if (forceRegen) {
                probeClient.invalidateCache(unit)
            } else {
                probeClient.cachedAudioFileIfValid(unit)?.let { return@runCatching it }
            }

            val res = synthesizeUnitBatch(ttsProfile, listOf(unit), cacheDir).first()
            res.audioFile
        }
    }

    /**
     * Manual character voice override (highest priority).
     */
    suspend fun overrideRoleVoice(
        bookId: String,
        bindingId: String,
        voiceCategoryOrId: String,
        providerVoiceId: String,
        voiceName: String,
        voiceMeta: String,
    ) {
        val lock = bookLocks.computeIfAbsent(bookId) { Mutex() }
        lock.withLock {
            val reg = loadBookRegistry(bookId)
            val resolvedVid = VoicePool.resolveQwenVoiceId(providerVoiceId.ifBlank { voiceCategoryOrId }, hintCategory = voiceCategoryOrId)
            val stableId = bindingId.substringAfter("::", "")
            if (stableId.startsWith("c")) {
                runCatching {
                    val matchedSpec = VoicePool.canonicalCategory(voiceCategoryOrId)?.let { VoicePool.BY_CATEGORY[it] }
                        ?: VoicePool.BY_VOICE_ID[resolvedVid]
                    if (matchedSpec != null && matchedSpec.category != VoicePool.NARRATOR_CATEGORY) {
                        reg.bindVoice(stableId, matchedSpec.category)
                    } else {
                        reg.bindVoice(stableId, voiceCategoryOrId.ifBlank { "custom" }, customVoiceId = resolvedVid)
                    }
                    saveBookRegistry(bookId, reg)
                }
            }
            database.roleBindingDao().updateRoleVoice(
                bindingId = bindingId,
                voiceId = resolvedVid,
                voiceName = voiceName,
                voiceMeta = voiceMeta,
            )
            database.chapterArtifactDao().invalidateUnfinishedPlans(bookId, System.currentTimeMillis())
        }
    }

    // -- Task Execution -------------------------------------------------------

    private fun launchTaskJob(taskId: String, explicitLlmProfileId: String?, explicitTtsProfileId: String?) {
        activeJobs.remove(taskId)?.cancel()
        val job = scope.launch {
            try {
                executeTask(taskId, explicitLlmProfileId, explicitTtsProfileId)
            } catch (_: CancellationException) {
                // Pause/cancel already persisted target state
            } finally {
                activeJobs.remove(taskId)
                updateForegroundServiceState()
            }
        }
        activeJobs[taskId] = job
    }

    private suspend fun executeTask(
        taskId: String,
        explicitLlmProfileId: String?,
        explicitTtsProfileId: String?,
    ) {
        val initialTask = database.taskDao().getTask(taskId) ?: return
        val book = database.bookDao().getBook(initialTask.bookId, initialTask.ownerId) ?: run {
            failTask(initialTask, "BOOK_NOT_FOUND", "作品文件不存在")
            return
        }
        val sourceFile = File(book.sourcePath)
        if (!sourceFile.isFile) {
            failTask(initialTask, "SOURCE_MISSING", "本地小说源文件已丢失，请重新导入")
            return
        }

        val (runMode, forceReparse) = taskRunModes[taskId] ?: (GenerationRunMode.FULL to false)
        val fullBookText = sourceFile.readText(Charsets.UTF_8)
        val chapterIds = parseChapterIds(initialTask.chapterIdsJson)
        val allBookChapters = database.chapterDao().getChaptersSync(book.bookId).associateBy { it.chapterId }
        val targetChapters = chapterIds.mapNotNull { allBookChapters[it] }
        if (targetChapters.isEmpty()) {
            failTask(initialTask, "NO_CHAPTERS", "没有可处理的章节")
            return
        }

        val llmProfile = resolveModelProfile(initialTask.ownerId, "LLM", explicitLlmProfileId)
        val ttsProfile = resolveModelProfile(initialTask.ownerId, "TTS", explicitTtsProfileId)
        val singleNarratorMode = book.narrationMode == NarrationMode.SINGLE_NARRATOR.name
        val artifactsByChapter = database.chapterArtifactDao().getArtifactsForBook(book.bookId).associateBy { it.chapterId }

        val initialCompleted = when (runMode) {
            GenerationRunMode.PARSE_ONLY -> if (forceReparse) 0 else targetChapters.count {
                artifactsByChapter[it.chapterId]?.parseStatus == "DONE"
            }
            else -> targetChapters.count {
                it.state == "DONE" && storage.isPlayableAudioFile(it.audioPath) && !forceReparse
            }
        }

        markTaskState(
            taskId = taskId,
            state = TaskState.RUNNING,
            stage = if (runMode == GenerationRunMode.RENDER_ONLY) GenerationStage.SYNTHESIZE_AUDIO else GenerationStage.ANALYZE_TEXT,
            currentChapterId = targetChapters.first().chapterId,
            completedCount = initialCompleted,
            totalCount = targetChapters.size,
        )

        val pendingChapters = when (runMode) {
            GenerationRunMode.PARSE_ONLY -> targetChapters.filter {
                forceReparse || artifactsByChapter[it.chapterId]?.parseStatus != "DONE"
            }
            else -> targetChapters.filterNot {
                !forceReparse && it.state == "DONE" && storage.isPlayableAudioFile(it.audioPath)
            }
        }
        if (pendingChapters.isEmpty()) {
            markTaskCompleted(taskId, targetChapters.size)
            return
        }

        val bookMutex = bookLocks.computeIfAbsent(book.bookId) { Mutex() }
        val synthJobs = mutableListOf<kotlinx.coroutines.Deferred<Unit>>()
        var failedChapters = 0
        var lastErrorMsg: String? = null

        try {
            coroutineScope {
                for (chapter in pendingChapters) {
                    val currentTask = database.taskDao().getTask(taskId) ?: return@coroutineScope
                    if (currentTask.taskState != TaskState.RUNNING.name && currentTask.taskState != TaskState.QUEUED.name) {
                        return@coroutineScope
                    }

                    val chapterText = extractChapterText(fullBookText, chapter)
                    updateChapterProgress(chapter, "GENERATING", 5, null)
                    setChapterLive(chapter.chapterId, "正在准备剧本分析…", 0, 1, 5, isCompiling = true)
                    updateTaskProgress(
                        taskId = taskId,
                        bookTitle = book.title,
                        stage = GenerationStage.ANALYZE_TEXT,
                        currentChapterId = chapter.chapterId,
                        totalCount = targetChapters.size,
                        allTargetIds = chapterIds,
                        runMode = runMode,
                    )

                    // Stage 1 + 2: Compile or reuse ChapterIR sequentially per book
                    val ir: ChapterIR = try {
                        bookMutex.withLock {
                            compileOrLoadChapterIr(
                                book = book,
                                chapter = chapter,
                                chapterText = chapterText,
                                singleNarratorMode = singleNarratorMode,
                                forceReparse = forceReparse,
                                llmProfile = llmProfile,
                                taskId = taskId,
                                totalChapters = targetChapters.size,
                                allTargetIds = chapterIds,
                                runMode = runMode,
                            )
                        }
                    } catch (e: QuotaBlockedException) {
                        resetChapterOnInterrupt(chapter, e.message)
                        markTaskWaitingQuota(taskId, e)
                        throw CancellationException("Waiting quota")
                    } catch (e: EntitlementBlockedException) {
                        resetChapterOnInterrupt(chapter, e.message)
                        markTaskWaitingEntitlement(taskId, e.message ?: "当前订阅不支持该模式")
                        throw CancellationException("Waiting entitlement")
                    } catch (e: ServiceBlockedException) {
                        resetChapterOnInterrupt(chapter, e.message)
                        markTaskPausedWithError(taskId, e.errorCode, e.message ?: "文本分析服务暂不可用")
                        throw CancellationException("Service blocked")
                    } catch (e: NetworkBlockedException) {
                        resetChapterOnInterrupt(chapter, e.message)
                        markTaskWaitingNetwork(taskId, e.message ?: "网络连接中断，恢复后可继续")
                        throw CancellationException("Waiting network")
                    } catch (e: CancellationException) {
                        resetChapterOnInterrupt(chapter, null)
                        throw e
                    } catch (e: Throwable) {
                        failedChapters++
                        lastErrorMsg = e.message ?: "章节剧本解析失败"
                        clearChapterLive(chapter.chapterId)
                        updateChapterProgress(chapter, "FAILED", 0, lastErrorMsg)
                        continue
                    }

                    if (runMode == GenerationRunMode.PARSE_ONLY) {
                        // Parse-only finishes here so user can review/edit script and audition lines!
                        val keepAudio = chapter.state == "DONE" && storage.isPlayableAudioFile(chapter.audioPath)
                        clearChapterLive(chapter.chapterId)
                        database.chapterDao().updateChapterStatus(
                            chapterId = chapter.chapterId,
                            state = if (keepAudio) "DONE" else "PENDING",
                            progress = if (keepAudio) 100 else 0,
                            audioPath = if (keepAudio) chapter.audioPath else null,
                            durationMs = if (keepAudio) chapter.durationMs else 0L,
                            engineType = engineType.name,
                            errorMessage = null,
                        )
                        updateTaskProgress(
                            taskId = taskId,
                            bookTitle = book.title,
                            stage = GenerationStage.ASSIGN_ROLES,
                            currentChapterId = chapter.chapterId,
                            totalCount = targetChapters.size,
                            allTargetIds = chapterIds,
                            runMode = runMode,
                        )
                        continue
                    }

                    // Stage 3 + 4: Synthesize TTS & Stitch MP3 (overlaps next chapter's LLM compile!)
                    val synthDeferred = async(Dispatchers.IO) {
                        try {
                            synthesizeAndStitchChapter(
                                book = book,
                                chapter = chapter,
                                ir = ir,
                                singleNarratorMode = singleNarratorMode,
                                ttsProfile = ttsProfile,
                                taskId = taskId,
                                totalChapters = targetChapters.size,
                                allTargetIds = chapterIds,
                                runMode = runMode,
                            )
                        } catch (e: QuotaBlockedException) {
                            resetChapterOnInterrupt(chapter, e.message)
                            markTaskWaitingQuota(taskId, e)
                            throw CancellationException("Waiting quota")
                        } catch (e: EntitlementBlockedException) {
                            resetChapterOnInterrupt(chapter, e.message)
                            markTaskWaitingEntitlement(taskId, e.message ?: "当前订阅不支持该模式")
                            throw CancellationException("Waiting entitlement")
                        } catch (e: ServiceBlockedException) {
                            resetChapterOnInterrupt(chapter, e.message)
                            markTaskPausedWithError(taskId, e.errorCode, e.message ?: "语音合成服务暂不可用")
                            throw CancellationException("Service blocked")
                        } catch (e: NetworkBlockedException) {
                            resetChapterOnInterrupt(chapter, e.message)
                            markTaskWaitingNetwork(taskId, e.message ?: "网络连接中断，恢复后可继续")
                            throw CancellationException("Waiting network")
                        } catch (e: CancellationException) {
                            resetChapterOnInterrupt(chapter, null)
                            throw e
                        } catch (e: Throwable) {
                            failedChapters++
                            lastErrorMsg = e.message ?: "章节语音合成失败"
                            clearChapterLive(chapter.chapterId)
                            updateChapterProgress(chapter, "FAILED", 0, lastErrorMsg)
                        }
                    }
                    synthJobs += synthDeferred
                    if (synthJobs.size >= 2) {
                        synthJobs.removeAt(0).await()
                    }
                }
                synthJobs.awaitAll()
            }
        } catch (_: CancellationException) {
            withContext(NonCancellable) {
                resetGeneratingChaptersForBook(book.bookId)
            }
            return
        }

        val latestTask = database.taskDao().getTask(taskId) ?: return
        if (latestTask.taskState != TaskState.RUNNING.name && latestTask.taskState != TaskState.QUEUED.name) {
            return
        }

        val refreshedChapters = database.chapterDao().getChaptersSync(book.bookId).filter { it.chapterId in chapterIds.toSet() }
        val refreshedArtifacts = database.chapterArtifactDao().getArtifactsForBook(book.bookId).associateBy { it.chapterId }
        val doneCount = when (runMode) {
            GenerationRunMode.PARSE_ONLY -> refreshedChapters.count { refreshedArtifacts[it.chapterId]?.parseStatus == "DONE" }
            else -> refreshedChapters.count { it.state == "DONE" && storage.isPlayableAudioFile(it.audioPath) }
        }
        val failCount = refreshedChapters.count { it.state == "FAILED" }
        if (failCount > 0) {
            database.taskDao().upsertTask(
                latestTask.copy(
                    taskState = TaskState.FAILED.name,
                    completedChapters = doneCount,
                    progressFraction = doneCount.toFloat() / targetChapters.size.coerceAtLeast(1),
                    errorCode = "CHAPTER_FAILED",
                    errorMessage = lastErrorMsg ?: "$failCount 个章节处理失败，可点击单独重试",
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        } else if (doneCount >= targetChapters.size) {
            markTaskCompleted(taskId, targetChapters.size)
        }
    }

    private suspend fun compileOrLoadChapterIr(
        book: BookEntity,
        chapter: ChapterEntity,
        chapterText: String,
        singleNarratorMode: Boolean,
        forceReparse: Boolean,
        llmProfile: ResolvedProfile,
        taskId: String,
        totalChapters: Int,
        allTargetIds: List<String>,
        runMode: GenerationRunMode,
    ): ChapterIR {
        val chapterSha = SourceIngest.sha256Hex(chapterText.toByteArray(Charsets.UTF_8))
        val irFile = storage.chapterIrFile(book.ownerId, book.bookId, chapter.chapterId)
        val existingArtifact = database.chapterArtifactDao().getArtifact(chapter.chapterId)

        if (!forceReparse && existingArtifact?.parseStatus == "DONE" && existingArtifact.chapterSha256 == chapterSha && irFile.isFile) {
            runCatching {
                val cachedIr = ChapterIR.fromJson(irFile.readText(Charsets.UTF_8))
                setChapterLive(chapter.chapterId, "复用已解析剧本（${cachedIr.segments.size} 句）", 1, 1, 45, isCompiling = false)
                return cachedIr
            }
        }

        if (singleNarratorMode) {
            val segments = Segmenter.segmentChapter(chapterText)
            val irSegments = segments.map { seg ->
                SegmentIR(
                    id = seg.id,
                    kind = "narration",
                    speakerId = "narr",
                    emotion = "neutral",
                    cpStart = seg.cpStart,
                    cpEnd = seg.cpEnd,
                    sourceText = seg.sourceText,
                    renderText = seg.renderText,
                    renderOps = seg.renderOps,
                    chunkId = "single",
                    origin = "default",
                )
            }
            val cpLen = CharMap.cpLen(chapterText)
            val ir = ChapterIR(
                bookId = book.bookId,
                chapterIndex = chapter.orderIndex - 1,
                chapterTitle = chapter.title,
                chapterSha256 = chapterSha,
                textCpLen = cpLen,
                segments = irSegments,
                coverage = IrCoverage(cpLen, cpLen, 0, 0, true),
                model = "single-narrator-local",
            )
            storage.atomicWrite(irFile) { it.write(ir.toJson().toByteArray(Charsets.UTF_8)) }
            database.chapterArtifactDao().upsertArtifact(
                ChapterArtifactEntity(
                    chapterId = chapter.chapterId,
                    bookId = book.bookId,
                    chapterSha256 = chapterSha,
                    irPath = irFile.absolutePath,
                    planPath = existingArtifact?.planPath,
                    checkpointsJson = "{}",
                    parseStatus = "DONE",
                    audioStatus = existingArtifact?.audioStatus ?: "PENDING",
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            return ir
        }

        val registry = loadBookRegistry(book.bookId)
        val checkpoints = if (forceReparse) emptyMap() else loadCheckpoints(existingArtifact)
        val llmClient = createLlmClient(llmProfile, chapterText.length)
        val compiler = ChapterCompiler(
            llmClient = llmClient,
            config = ChapterCompileConfig(modelName = llmProfile.modelName.ifBlank { "deepseek-flash" }),
        )

        val mutableCheckpoints = checkpoints.toMutableMap()
        val ir = compiler.compileChapter(
            bookId = book.bookId,
            bookTitle = book.title,
            chapterIndex = chapter.orderIndex - 1,
            chapterTitle = chapter.title,
            chapterText = chapterText,
            registry = registry,
            existingCheckpoints = checkpoints,
            onChunkCompleted = { cp, doneChunks, totalChunks ->
                mutableCheckpoints[cp.chunkId] = cp
                saveBookRegistry(book.bookId, registry)
                syncRolesToRoom(book.bookId, registry)
                database.chapterArtifactDao().upsertArtifact(
                    ChapterArtifactEntity(
                        chapterId = chapter.chapterId,
                        bookId = book.bookId,
                        chapterSha256 = chapterSha,
                        irPath = existingArtifact?.irPath,
                        planPath = existingArtifact?.planPath,
                        checkpointsJson = encodeCheckpoints(mutableCheckpoints),
                        parseStatus = "COMPILING",
                        audioStatus = existingArtifact?.audioStatus ?: "PENDING",
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
                val pct = 10 + ((doneChunks.toFloat() / totalChunks.coerceAtLeast(1)) * 35f).toInt()
                setChapterLive(
                    chapter.chapterId,
                    "正在分配角色台词（$doneChunks/$totalChunks 段）",
                    doneChunks,
                    totalChunks,
                    pct.coerceIn(10, 45),
                    isCompiling = true,
                )
                updateChapterProgress(chapter, "GENERATING", pct.coerceIn(10, 45), null)
                updateTaskProgress(
                    taskId = taskId,
                    bookTitle = book.title,
                    stage = GenerationStage.ASSIGN_ROLES,
                    currentChapterId = chapter.chapterId,
                    totalCount = totalChapters,
                    allTargetIds = allTargetIds,
                    runMode = runMode,
                )
            },
        )

        saveBookRegistry(book.bookId, registry)
        syncRolesToRoom(book.bookId, registry)
        storage.atomicWrite(irFile) { it.write(ir.toJson().toByteArray(Charsets.UTF_8)) }
        database.chapterArtifactDao().upsertArtifact(
            ChapterArtifactEntity(
                chapterId = chapter.chapterId,
                bookId = book.bookId,
                chapterSha256 = chapterSha,
                irPath = irFile.absolutePath,
                planPath = null,
                checkpointsJson = encodeCheckpoints(mutableCheckpoints),
                parseStatus = "DONE",
                audioStatus = "PENDING",
                updatedAt = System.currentTimeMillis(),
            ),
        )
        return ir
    }

    private suspend fun synthesizeAndStitchChapter(
        book: BookEntity,
        chapter: ChapterEntity,
        ir: ChapterIR,
        singleNarratorMode: Boolean,
        ttsProfile: ResolvedProfile,
        taskId: String,
        totalChapters: Int,
        allTargetIds: List<String>,
        runMode: GenerationRunMode,
    ) {
        val registry = loadBookRegistry(book.bookId)
        val narratorVoice = VoicePool.resolveQwenVoiceId(book.narratorVoiceId)
        val activeTtsModel = ttsProfile.modelName.ifBlank { QwenTtsClient.DEFAULT_MODEL }
        val plan = RenderPlanner.buildPlan(
            ir = ir,
            registry = registry,
            narratorVoiceId = narratorVoice,
            singleNarratorMode = singleNarratorMode,
            ttsModel = activeTtsModel,
        )

        val planFile = storage.chapterPlanFile(book.ownerId, book.bookId, chapter.chapterId)
        storage.atomicWrite(planFile) { it.write(plan.toJson().toByteArray(Charsets.UTF_8)) }

        if (plan.units.isEmpty()) {
            throw IOException("章节不含可朗读文本")
        }

        val existingArtifact0 = database.chapterArtifactDao().getArtifact(chapter.chapterId)
        database.chapterArtifactDao().upsertArtifact(
            ChapterArtifactEntity(
                chapterId = chapter.chapterId,
                bookId = book.bookId,
                chapterSha256 = ir.chapterSha256,
                irPath = existingArtifact0?.irPath ?: storage.chapterIrFile(book.ownerId, book.bookId, chapter.chapterId).absolutePath,
                planPath = planFile.absolutePath,
                checkpointsJson = existingArtifact0?.checkpointsJson ?: "{}",
                parseStatus = "DONE",
                audioStatus = "SYNTHESIZING",
                updatedAt = System.currentTimeMillis(),
            ),
        )

        updateTaskProgress(
            taskId = taskId,
            bookTitle = book.title,
            stage = GenerationStage.SYNTHESIZE_AUDIO,
            currentChapterId = chapter.chapterId,
            totalCount = totalChapters,
            allTargetIds = allTargetIds,
            runMode = runMode,
        )

        val cacheDir = storage.ttsCacheDir(book.ownerId)
        val totalUnits = plan.units.size
        val results = arrayOfNulls<TtsSynthResult>(totalUnits)
        val completedCounter = AtomicInteger(0)

        // 1. Resolve all verified cache hits first (zero Cloud calls, zero network!)
        val probeClient = QwenTtsClient(
            endpointUrl = ttsProfile.baseUrl,
            modelName = activeTtsModel,
            apiKeyProvider = { "" },
            cacheDir = cacheDir,
            verifier = AndroidMediaCodecDecoder,
        )
        val uncachedIndices = mutableListOf<Int>()
        for (idx in plan.units.indices) {
            val unit = plan.units[idx]
            val cachedFile = probeClient.cachedAudioFileIfValid(unit)
            if (cachedFile != null) {
                results[idx] = TtsSynthResult(
                    audioFile = cachedFile,
                    cacheKey = unit.cacheKey,
                    audioSha256 = "",
                    bytes = cachedFile.length(),
                    utf8BytesSent = 0,
                    fromCache = true,
                    attempts = 0,
                    latencyMs = 0L,
                    modelUsed = activeTtsModel,
                )
                completedCounter.incrementAndGet()
            } else {
                uncachedIndices += idx
            }
        }

        val initialDone = completedCounter.get()
        val initialPct = 45 + ((initialDone.toFloat() / totalUnits.coerceAtLeast(1)) * 45f).toInt()
        setChapterLive(
            chapter.chapterId,
            "正在合成语音（$initialDone/$totalUnits 句）",
            initialDone,
            totalUnits,
            initialPct.coerceIn(45, 90),
            isSynthesizing = true,
        )
        updateChapterProgress(chapter, "GENERATING", initialPct.coerceIn(45, 90), null)

        // 2. Synthesize uncached units in batches of up to 24 (1 Cloud lease per batch!)
        val batchChunks = uncachedIndices.chunked(24)
        for (batchIdxList in batchChunks) {
            val batchUnits = batchIdxList.map { plan.units[it] }
            val batchResults = synthesizeUnitBatch(
                profile = ttsProfile,
                units = batchUnits,
                cacheDir = cacheDir,
                onUnitDone = {
                    val done = completedCounter.incrementAndGet()
                    val pct = 45 + ((done.toFloat() / totalUnits.coerceAtLeast(1)) * 45f).toInt()
                    setChapterLive(
                        chapter.chapterId,
                        "正在合成语音（$done/$totalUnits 句）",
                        done,
                        totalUnits,
                        pct.coerceIn(45, 90),
                        isSynthesizing = true,
                    )
                    updateChapterProgress(chapter, "GENERATING", pct.coerceIn(45, 90), null)
                    updateTaskProgress(
                        taskId = taskId,
                        bookTitle = book.title,
                        stage = GenerationStage.SYNTHESIZE_AUDIO,
                        currentChapterId = chapter.chapterId,
                        totalCount = totalChapters,
                        allTargetIds = allTargetIds,
                        runMode = runMode,
                    )
                },
            )
            batchIdxList.forEachIndexed { offset, originalIdx ->
                results[originalIdx] = batchResults[offset]
            }
        }

        // Stage 4: Merge chapter units into single 44.1k mono 128k MP3
        setChapterLive(chapter.chapterId, "正在拼接章节成品音频…", totalUnits, totalUnits, 93, isMerging = true)
        updateTaskProgress(
            taskId = taskId,
            bookTitle = book.title,
            stage = GenerationStage.MERGE_CHAPTER,
            currentChapterId = chapter.chapterId,
            totalCount = totalChapters,
            allTargetIds = allTargetIds,
            runMode = runMode,
        )
        updateChapterProgress(chapter, "GENERATING", 93, null)

        val unitFiles = results.map { it!!.audioFile }
        val pauses = plan.units.map { it.pauseAfterMs }
        val outMp3 = storage.chapterMp3File(book.ownerId, book.bookId, chapter.chapterId)
        val stitched = AudioAssembler.stitchChapter(
            unitFiles = unitFiles,
            pausesAfterMs = pauses,
            outputFile = outMp3,
            workDir = storage.audioWorkDir(book.ownerId, book.bookId),
            decoder = AndroidMediaCodecDecoder,
            mp3Encoder = mp3Encoder,
            normalizeLoudness = true,
        )

        // Atomic commit: chapter is immediately playable in Media3!
        clearChapterLive(chapter.chapterId)
        database.chapterDao().updateChapterStatus(
            chapterId = chapter.chapterId,
            state = "DONE",
            progress = 100,
            audioPath = stitched.outputFile.absolutePath,
            durationMs = stitched.durationMs,
            engineType = engineType.name,
            errorMessage = null,
        )
        val existingArtifact = database.chapterArtifactDao().getArtifact(chapter.chapterId)
        database.chapterArtifactDao().upsertArtifact(
            ChapterArtifactEntity(
                chapterId = chapter.chapterId,
                bookId = book.bookId,
                chapterSha256 = ir.chapterSha256,
                irPath = existingArtifact?.irPath,
                planPath = planFile.absolutePath,
                checkpointsJson = existingArtifact?.checkpointsJson ?: "{}",
                parseStatus = "DONE",
                audioStatus = "DONE",
                updatedAt = System.currentTimeMillis(),
            ),
        )
        updateTaskProgress(
            taskId = taskId,
            bookTitle = book.title,
            stage = GenerationStage.MERGE_CHAPTER,
            currentChapterId = chapter.chapterId,
            totalCount = totalChapters,
            allTargetIds = allTargetIds,
            runMode = runMode,
        )
    }

    // -- LLM & TTS Direct Execution (Built-in Lease vs Custom Keystore) -------

    private data class ResolvedProfile(
        val profileId: String,
        val isBuiltin: Boolean,
        val baseUrl: String,
        val modelName: String,
        val adapter: String,
    )

    private suspend fun resolveModelProfile(ownerId: String, kind: String, explicitId: String?): ResolvedProfile {
        val profiles = database.modelProfileDao().getProfilesByKind(ownerId, kind)
        val chosen = explicitId?.let { id -> profiles.firstOrNull { it.profileId == id } }
            ?: profiles.firstOrNull { it.selected }
            ?: profiles.firstOrNull { it.isBuiltin }
        if (chosen == null || chosen.isBuiltin) {
            return ResolvedProfile(
                profileId = chosen?.profileId ?: "builtin-${kind.lowercase()}",
                isBuiltin = true,
                baseUrl = if (kind == "LLM") "https://api.deepseek.com/v1/chat/completions" else QwenTtsClient.DEFAULT_ENDPOINT,
                modelName = if (kind == "LLM") "deepseek-flash" else QwenTtsClient.DEFAULT_MODEL,
                adapter = if (kind == "LLM") "openai" else "qwen",
            )
        }
        return ResolvedProfile(
            profileId = chosen.profileId,
            isBuiltin = false,
            baseUrl = chosen.baseUrl,
            modelName = chosen.modelName,
            adapter = chosen.adapter.ifBlank { if (kind == "LLM") "openai" else "qwen" },
        )
    }

    private fun createLlmClient(profile: ResolvedProfile, approxChars: Int): LlmAnnotationClient {
        if (!profile.isBuiltin) {
            return object : LlmAnnotationClient {
                override suspend fun chat(
                    systemPrompt: String,
                    userPrompt: String,
                    maxTokens: Int,
                    temperature: Double,
                ): LlmChatResponse = llmGate.withPermit {
                    val key = modelKeyStore.readApiKey(profile.profileId)
                        ?: throw ServiceBlockedException("CUSTOM_KEY_MISSING", "自定义模型密钥未配置，请前往「自定义模型」检查")
                    val direct = DirectOpenAiLlmClient(
                        endpointUrl = profile.baseUrl,
                        model = profile.modelName.ifBlank { "deepseek-flash" },
                        apiKeyProvider = { key },
                        sendDeepSeekThinkingDisable = profile.baseUrl.contains("deepseek", ignoreCase = true) ||
                            profile.modelName.contains("deepseek", ignoreCase = true),
                    )
                    try {
                        direct.chat(systemPrompt, userPrompt, maxTokens, temperature)
                    } catch (e: LlmPermanentException) {
                        throw ServiceBlockedException("CUSTOM_LLM_HTTP_${e.httpStatus}", "自定义文本模型失败（HTTP ${e.httpStatus}）")
                    } catch (e: IOException) {
                        throw NetworkBlockedException("无法连接自定义文本模型（${shortNetworkReason(e)}）")
                    }
                }
            }
        }

        return object : LlmAnnotationClient {
            override suspend fun chat(
                systemPrompt: String,
                userPrompt: String,
                maxTokens: Int,
                temperature: Double,
            ): LlmChatResponse = llmGate.withPermit {
                val api = apiClientProvider()
                val keyPair = LeaseCryptoClient.generateEphemeralRsaKeyPair()
                // Accurate estimate: ~0.7 tokens per Chinese char + ~400 output overhead
                val estimatedUnits = (((systemPrompt.length + userPrompt.length) * 7) / 10 + 400).coerceIn(250, 16_000)
                val leaseRes = api.requestGenerationLease(
                    LeaseRequestDto(
                        providerKind = "llm",
                        estimatedUnits = estimatedUnits,
                        estimatedChars = approxChars.coerceAtLeast(1),
                        clientPublicKeySpkiBase64 = keyPair.spkiBase64Url,
                        clientVersion = BuildConfig.VERSION_NAME,
                    ),
                )
                val lease = unwrapLeaseResult(leaseRes, stageName = "文本分析")
                val secret = LeaseCryptoClient.decryptLeaseEnvelope(
                    privateKeyPair = keyPair,
                    wrappedKeyBase64Url = lease.encryptedEnvelope.wrappedKey,
                    ivBase64Url = lease.encryptedEnvelope.iv,
                    ciphertextBase64Url = lease.encryptedEnvelope.ciphertext,
                    aad = lease.encryptedEnvelope.aad,
                )
                liveSecrets += secret
                val started = System.currentTimeMillis()
                try {
                    val direct = DirectOpenAiLlmClient(
                        endpointUrl = lease.baseUrl,
                        model = lease.model,
                        apiKeyProvider = { secret.asStringOrThrow() },
                        sendDeepSeekThinkingDisable = lease.provider == "deepseek" || lease.model.contains("deepseek", ignoreCase = true),
                    )
                    val response = direct.chat(systemPrompt, userPrompt, maxTokens, temperature)
                    withContext(NonCancellable) {
                        val settle = api.settleGenerationLease(
                            leaseId = lease.leaseId,
                            request = LeaseSettleRequestDto(
                                status = "success",
                                durationMs = response.latencyMs.toInt().coerceAtLeast(0),
                                providerRequestId = response.requestId.ifBlank { null },
                                usage = LeaseUsageReportDto(
                                    inputTokens = response.usage.inputTokens,
                                    cachedInputTokens = response.usage.cachedInputTokens,
                                    outputTokens = response.usage.outputTokens,
                                    requestCount = response.attempts,
                                ),
                            ),
                        )
                        if (settle is ApiResult.Success) {
                            settle.data.quota?.let(onQuotaUpdated)
                        }
                    }
                    response
                } catch (e: CancellationException) {
                    withContext(NonCancellable) {
                        runCatching { api.releaseGenerationLease(lease.leaseId, "USER_CANCELLED") }
                    }
                    throw e
                } catch (e: LlmRateLimitedException) {
                    withContext(NonCancellable) {
                        runCatching {
                            api.settleGenerationLease(
                                lease.leaseId,
                                LeaseSettleRequestDto(
                                    status = "rate_limited",
                                    durationMs = (System.currentTimeMillis() - started).toInt(),
                                    errorCode = "PROVIDER_RATE_LIMITED",
                                    usage = LeaseUsageReportDto(inputTokens = 0, outputTokens = 0),
                                ),
                            )
                        }
                    }
                    throw NetworkBlockedException("DeepSeek 服务繁忙限流（HTTP ${e.httpStatus}），请稍后继续")
                } catch (e: LlmPermanentException) {
                    withContext(NonCancellable) {
                        runCatching {
                            api.settleGenerationLease(
                                lease.leaseId,
                                LeaseSettleRequestDto(
                                    status = "failed",
                                    durationMs = (System.currentTimeMillis() - started).toInt(),
                                    errorCode = "HTTP_${e.httpStatus}",
                                    usage = LeaseUsageReportDto(inputTokens = 0, outputTokens = 0),
                                ),
                            )
                        }
                    }
                    throw ServiceBlockedException(
                        "LLM_HTTP_${e.httpStatus}",
                        "文本分析失败（HTTP ${e.httpStatus}）：${e.message?.take(80) ?: "请检查模型配置"}",
                    )
                } catch (e: IOException) {
                    withContext(NonCancellable) {
                        runCatching { api.releaseGenerationLease(lease.leaseId, "NETWORK_ERROR") }
                    }
                    throw NetworkBlockedException("无法连接 DeepSeek 服务（${shortNetworkReason(e)}），请恢复网络后继续")
                } finally {
                    secret.close()
                    liveSecrets -= secret
                }
            }
        }
    }

    /**
     * Synthesizes a batch of uncached [RenderUnit]s using a SINGLE Cloud TTS lease (for built-in mode)
     * or the local Android Keystore key (for custom mode), bounded by [ttsGate] (4 concurrent).
     * Always settles or releases inside [NonCancellable] so zero leases leak on error/cancellation!
     */
    private suspend fun synthesizeUnitBatch(
        profile: ResolvedProfile,
        units: List<RenderUnit>,
        cacheDir: File,
        onUnitDone: suspend () -> Unit = {},
    ): List<TtsSynthResult> {
        if (units.isEmpty()) return emptyList()

        if (!profile.isBuiltin) {
            val key = modelKeyStore.readApiKey(profile.profileId)
                ?: throw ServiceBlockedException("CUSTOM_KEY_MISSING", "自定义语音服务密钥未配置")
            val customClient: TtsSynthesizer = when (profile.adapter.lowercase()) {
                "qwen", "dashscope", "aliyun" -> QwenTtsClient(
                    endpointUrl = profile.baseUrl,
                    modelName = profile.modelName.ifBlank { QwenTtsClient.DEFAULT_MODEL },
                    apiKeyProvider = { key },
                    cacheDir = cacheDir,
                    verifier = AndroidMediaCodecDecoder,
                    rateLimiter = qwenRateLimiter,
                )
                else -> FishTtsClient(
                    endpointUrl = profile.baseUrl,
                    modelName = profile.modelName.ifBlank { FishTtsClient.DEFAULT_MODEL },
                    fallbackModel = null,
                    adapter = profile.adapter,
                    apiKeyProvider = { key },
                    cacheDir = cacheDir,
                    verifier = AndroidMediaCodecDecoder,
                )
            }
            return coroutineScope {
                units.map { unit ->
                    async(Dispatchers.IO) {
                        ttsGate.withPermit {
                            try {
                                val r = customClient.synthesize(unit)
                                onUnitDone()
                                r
                            } catch (e: TtsRateLimitedException) {
                                throw NetworkBlockedException("自定义语音服务限流（HTTP ${e.httpStatus}），请稍后继续")
                            } catch (e: TtsPermanentException) {
                                throw ServiceBlockedException(
                                    "CUSTOM_TTS_HTTP_${e.httpStatus}",
                                    "自定义语音合成失败（HTTP ${e.httpStatus}）：${e.message?.take(80) ?: ""}",
                                )
                            } catch (e: IOException) {
                                throw NetworkBlockedException("无法连接自定义语音服务（${shortNetworkReason(e)}）")
                            }
                        }
                    }
                }.awaitAll()
            }
        }

        // Built-in Qwen Audio 3.0 TTS Flash: 1 Cloud lease (with short-term st- token) for the entire batch!
        val api = apiClientProvider()
        val keyPair = LeaseCryptoClient.generateEphemeralRsaKeyPair()
        val totalEstimatedBillingChars = units.sumOf {
            if (it.billingChars > 0) it.billingChars else RenderPlanner.qwenBillingChars(it.text)
        }.coerceIn(10, 120_000)
        val leaseRes = api.requestGenerationLease(
            LeaseRequestDto(
                providerKind = "tts",
                estimatedUnits = totalEstimatedBillingChars,
                estimatedChars = totalEstimatedBillingChars,
                clientPublicKeySpkiBase64 = keyPair.spkiBase64Url,
                clientVersion = BuildConfig.VERSION_NAME,
            ),
        )
        val lease = unwrapLeaseResult(leaseRes, stageName = "语音合成")
        val secret = LeaseCryptoClient.decryptLeaseEnvelope(
            privateKeyPair = keyPair,
            wrappedKeyBase64Url = lease.encryptedEnvelope.wrappedKey,
            ivBase64Url = lease.encryptedEnvelope.iv,
            ciphertextBase64Url = lease.encryptedEnvelope.ciphertext,
            aad = lease.encryptedEnvelope.aad,
        )
        liveSecrets += secret

        val started = System.currentTimeMillis()
        val sentBytes = AtomicInteger(0)
        val billedChars = AtomicInteger(0)
        val reqCount = AtomicInteger(0)
        val okCount = AtomicInteger(0)
        val totalLatency = AtomicLong(0L)
        var lastProviderRequestId: String? = null

        val isLegacyFishLease = lease.provider.equals("fish_audio", ignoreCase = true) ||
            lease.baseUrl.contains("fish.audio", ignoreCase = true)
        val ttsLabel = if (isLegacyFishLease) "Fish 语音" else "千问语音"
        try {
            val primaryModel = lease.model.ifBlank { QwenTtsClient.DEFAULT_MODEL }
            val directTts: TtsSynthesizer = if (isLegacyFishLease) {
                FishTtsClient(
                    endpointUrl = lease.baseUrl,
                    modelName = primaryModel,
                    fallbackModel = FishTtsClient.FALLBACK_MODEL,
                    adapter = "fish",
                    apiKeyProvider = { secret.asStringOrThrow() },
                    cacheDir = cacheDir,
                    verifier = AndroidMediaCodecDecoder,
                )
            } else {
                QwenTtsClient(
                    endpointUrl = lease.baseUrl,
                    modelName = primaryModel,
                    apiKeyProvider = { secret.asStringOrThrow() },
                    cacheDir = cacheDir,
                    verifier = AndroidMediaCodecDecoder,
                    rateLimiter = qwenRateLimiter,
                )
            }

            val results = coroutineScope {
                units.map { unit ->
                    async(Dispatchers.IO) {
                        ttsGate.withPermit {
                            val r = directTts.synthesize(unit)
                            if (!r.fromCache) {
                                sentBytes.addAndGet(r.utf8BytesSent)
                                billedChars.addAndGet(r.billingChars.coerceAtLeast(1))
                                reqCount.addAndGet(r.attempts.coerceAtLeast(1))
                                totalLatency.addAndGet(r.latencyMs)
                                if (r.providerRequestId.isNotBlank()) lastProviderRequestId = r.providerRequestId
                                okCount.incrementAndGet()
                            }
                            onUnitDone()
                            r
                        }
                    }
                }.awaitAll()
            }

            withContext(NonCancellable) {
                if (okCount.get() == 0) {
                    runCatching { api.releaseGenerationLease(lease.leaseId, "CACHE_HIT") }
                } else {
                    val settle = api.settleGenerationLease(
                        leaseId = lease.leaseId,
                        request = LeaseSettleRequestDto(
                            status = "success",
                            durationMs = (System.currentTimeMillis() - started).toInt().coerceAtLeast(0),
                            providerRequestId = lastProviderRequestId,
                            usage = LeaseUsageReportDto(
                                ttsUtf8Bytes = sentBytes.get(),
                                ttsChars = billedChars.get(),
                                requestCount = reqCount.get().coerceAtLeast(1),
                            ),
                        ),
                    )
                    if (settle is ApiResult.Success) {
                        settle.data.quota?.let(onQuotaUpdated)
                    }
                }
            }
            return results
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                if (okCount.get() > 0) {
                    runCatching {
                        val settle = api.settleGenerationLease(
                            lease.leaseId,
                            LeaseSettleRequestDto(
                                status = "success",
                                durationMs = (System.currentTimeMillis() - started).toInt().coerceAtLeast(0),
                                providerRequestId = lastProviderRequestId,
                                usage = LeaseUsageReportDto(
                                    ttsUtf8Bytes = sentBytes.get(),
                                    ttsChars = billedChars.get(),
                                    requestCount = reqCount.get().coerceAtLeast(1),
                                ),
                            ),
                        )
                        if (settle is ApiResult.Success) settle.data.quota?.let(onQuotaUpdated)
                    }
                } else {
                    runCatching { api.releaseGenerationLease(lease.leaseId, "USER_CANCELLED") }
                }
            }
            throw e
        } catch (e: TtsRateLimitedException) {
            withContext(NonCancellable) {
                runCatching {
                    val settle = api.settleGenerationLease(
                        lease.leaseId,
                        LeaseSettleRequestDto(
                            status = if (okCount.get() > 0) "success" else "rate_limited",
                            durationMs = (System.currentTimeMillis() - started).toInt(),
                            errorCode = "PROVIDER_RATE_LIMITED",
                            usage = LeaseUsageReportDto(
                                ttsUtf8Bytes = sentBytes.get(),
                                ttsChars = billedChars.get(),
                                requestCount = reqCount.get(),
                            ),
                        ),
                    )
                    if (settle is ApiResult.Success) settle.data.quota?.let(onQuotaUpdated)
                }
            }
            throw NetworkBlockedException("${ttsLabel}服务繁忙限流（HTTP ${e.httpStatus}），请稍后继续")
        } catch (e: TtsPermanentException) {
            withContext(NonCancellable) {
                runCatching {
                    val settle = api.settleGenerationLease(
                        lease.leaseId,
                        LeaseSettleRequestDto(
                            status = if (okCount.get() > 0) "success" else "failed",
                            durationMs = (System.currentTimeMillis() - started).toInt(),
                            errorCode = "HTTP_${e.httpStatus}",
                            usage = LeaseUsageReportDto(
                                ttsUtf8Bytes = sentBytes.get(),
                                ttsChars = billedChars.get(),
                                requestCount = reqCount.get(),
                            ),
                        ),
                    )
                    if (settle is ApiResult.Success) settle.data.quota?.let(onQuotaUpdated)
                }
            }
            throw ServiceBlockedException(
                "TTS_HTTP_${e.httpStatus}",
                "${ttsLabel}合成失败（HTTP ${e.httpStatus}）：${e.message?.take(90) ?: "请检查音色与模型配置"}",
            )
        } catch (e: IOException) {
            withContext(NonCancellable) {
                if (okCount.get() > 0) {
                    runCatching {
                        val settle = api.settleGenerationLease(
                            lease.leaseId,
                            LeaseSettleRequestDto(
                                status = "success",
                                durationMs = (System.currentTimeMillis() - started).toInt(),
                                errorCode = "NETWORK_ERROR",
                                usage = LeaseUsageReportDto(
                                    ttsUtf8Bytes = sentBytes.get(),
                                    ttsChars = billedChars.get(),
                                    requestCount = reqCount.get(),
                                ),
                            ),
                        )
                        if (settle is ApiResult.Success) settle.data.quota?.let(onQuotaUpdated)
                    }
                } else {
                    runCatching { api.releaseGenerationLease(lease.leaseId, "NETWORK_ERROR") }
                }
            }
            throw NetworkBlockedException("无法连接${ttsLabel}服务（${shortNetworkReason(e)}），请检查网络后继续")
        } finally {
            secret.close()
            liveSecrets -= secret
        }
    }

    private fun <T> unwrapLeaseResult(result: ApiResult<T>, stageName: String): T {
        return when (result) {
            is ApiResult.Success -> result.data
            is ApiResult.Failure -> when {
                result.isNetworkError -> throw NetworkBlockedException(
                    "${stageName}连接云端失败（${shortNetworkReason(result.cause)}），请检查网络后重试",
                )
                result.code == ApiErrorCode.QUOTA_EXHAUSTED -> {
                    val reason = result.details["reason"]?.toString()?.trim('"')
                    if (reason == "too_many_in_flight") {
                        throw NetworkBlockedException("云端在途并发请求较多，请稍等几秒后点击「继续生成」")
                    }
                    val blocked = result.details["blockedWindows"]?.toString()
                        ?.removeSurrounding("[", "]")
                        ?.split(",")
                        ?.map { it.trim().trim('"') }
                        ?.filter { it.isNotEmpty() }
                        .orEmpty()
                    throw QuotaBlockedException(
                        blockedWindows = blocked,
                        nextRecoveryAt = result.details["nextRecoveryAt"]?.toString()?.trim('"')?.takeIf { it != "null" },
                        eligibleAt = result.details["eligibleAt"]?.toString()?.trim('"')?.takeIf { it != "null" },
                        message = result.message.ifBlank { "内置使用额度已用完" },
                    )
                }
                result.code == ApiErrorCode.ENTITLEMENT_REQUIRED || result.code == ApiErrorCode.ACCOUNT_BANNED ->
                    throw EntitlementBlockedException(result.message.ifBlank { "当前账户方案暂不支持此操作" })
                result.code == ApiErrorCode.FEATURE_DISABLED ->
                    throw ServiceBlockedException("FEATURE_DISABLED", result.message.ifBlank { "内置生成能力暂未开放，请开启云端开关或配置自定义模型" })
                result.code == ApiErrorCode.MAINTENANCE ->
                    throw ServiceBlockedException("MAINTENANCE", result.message.ifBlank { "生成服务正在维护，已生成章节仍可正常收听" })
                else ->
                    throw ServiceBlockedException(result.rawCode, "${stageName}授权失败：${result.message.ifBlank { result.rawCode }}")
            }
        }
    }

    private fun shortNetworkReason(t: Throwable?): String = when (t) {
        is SocketTimeoutException -> "请求超时"
        is UnknownHostException -> "域名无法解析"
        is ConnectException -> "连接被拒绝"
        is SSLException -> "TLS 握手失败"
        else -> t?.message?.take(48)?.ifBlank { "网络异常" } ?: "网络异常"
    }

    // -- Live Progress & Persistence Helpers ----------------------------------

    private fun setChapterLive(
        chapterId: String,
        stageLabel: String,
        doneUnits: Int,
        totalUnits: Int,
        percent: Int,
        isCompiling: Boolean = false,
        isSynthesizing: Boolean = false,
        isMerging: Boolean = false,
    ) {
        _chapterLiveProgress.update { map ->
            map + (chapterId to ChapterLiveProgress(
                chapterId = chapterId,
                stageLabel = stageLabel,
                doneUnits = doneUnits,
                totalUnits = totalUnits,
                percent = percent,
                isCompiling = isCompiling,
                isSynthesizing = isSynthesizing,
                isMerging = isMerging,
            ))
        }
    }

    private fun clearChapterLive(chapterId: String) {
        _chapterLiveProgress.update { it - chapterId }
    }

    private suspend fun resetChapterOnInterrupt(chapter: ChapterEntity, error: String?) {
        withContext(NonCancellable) {
            clearChapterLive(chapter.chapterId)
            val fresh = database.chapterDao().getChapter(chapter.chapterId) ?: chapter
            if (fresh.state == "GENERATING") {
                database.chapterDao().updateChapterStatus(
                    chapterId = fresh.chapterId,
                    state = "PENDING",
                    progress = 0,
                    audioPath = fresh.audioPath,
                    durationMs = fresh.durationMs,
                    engineType = engineType.name,
                    errorMessage = error,
                )
            }
            val art = database.chapterArtifactDao().getArtifact(chapter.chapterId)
            if (art != null && (art.parseStatus == "COMPILING" || art.audioStatus == "SYNTHESIZING")) {
                database.chapterArtifactDao().upsertArtifact(
                    art.copy(
                        parseStatus = if (art.parseStatus == "COMPILING") "PENDING" else art.parseStatus,
                        audioStatus = if (art.audioStatus == "SYNTHESIZING") "PENDING" else art.audioStatus,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    private suspend fun resetGeneratingChaptersForBook(bookId: String) {
        val chapters = database.chapterDao().getChaptersSync(bookId)
        chapters.forEach { ch ->
            clearChapterLive(ch.chapterId)
            if (ch.state == "GENERATING") {
                database.chapterDao().updateChapterStatus(
                    chapterId = ch.chapterId,
                    state = "PENDING",
                    progress = 0,
                    audioPath = ch.audioPath,
                    durationMs = ch.durationMs,
                    engineType = ch.engineType,
                    errorMessage = null,
                )
            }
        }
        database.chapterArtifactDao().getArtifactsForBook(bookId).forEach { art ->
            if (art.parseStatus == "COMPILING" || art.audioStatus == "SYNTHESIZING") {
                database.chapterArtifactDao().upsertArtifact(
                    art.copy(
                        parseStatus = if (art.parseStatus == "COMPILING") "PENDING" else art.parseStatus,
                        audioStatus = if (art.audioStatus == "SYNTHESIZING") "PENDING" else art.audioStatus,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    private suspend fun loadBookRegistry(bookId: String): CharacterRegistry {
        val row = database.characterRegistryDao().getSnapshot(bookId)
        val snap = row?.let { runCatching { json.decodeFromString<RegistrySnapshot>(it.snapshotJson) }.getOrNull() }
            ?: RegistrySnapshot()
        return CharacterRegistry(snap)
    }

    private suspend fun saveBookRegistry(bookId: String, registry: CharacterRegistry) {
        val snapJson = json.encodeToString(registry.exportSnapshot())
        database.characterRegistryDao().upsertSnapshot(
            CharacterRegistryEntity(bookId = bookId, snapshotJson = snapJson, updatedAt = System.currentTimeMillis()),
        )
    }

    private suspend fun syncRolesToRoom(bookId: String, registry: CharacterRegistry) {
        val chars = registry.listCharacters()
        if (chars.isEmpty()) return
        val entities = chars.map { c ->
            val spec = VoicePool.BY_CATEGORY[c.voiceCategory]
            val aliasNote = if (c.aliases.isNotEmpty()) "别名：${c.aliases.take(3).joinToString("、")}" else ""
            val lockNote = if (c.manualOverride) "手动指定" else "自动锁定"
            val meta = listOf(lockNote, spec?.label ?: c.voiceCategory, aliasNote)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            RoleBindingEntity(
                bindingId = "${bookId}::${c.stableId}",
                bookId = bookId,
                roleName = c.canonicalName,
                lineCount = when (c.importance) {
                    "protagonist" -> 100
                    "supporting" -> 50
                    else -> 10
                },
                voiceId = VoicePool.resolveFishVoiceId(c.providerVoiceId),
                voiceName = spec?.label?.substringBefore("·")?.trim() ?: c.voiceCategory,
                voiceMeta = meta,
            )
        }
        database.roleBindingDao().upsertRoles(entities)
    }

    private fun loadCheckpoints(artifact: ChapterArtifactEntity?): Map<String, ChunkCheckpoint> {
        if (artifact == null || artifact.checkpointsJson.isBlank() || artifact.checkpointsJson == "{}") {
            return emptyMap()
        }
        return runCatching {
            val stored = json.decodeFromString<Map<String, StoredChunkCheckpoint>>(artifact.checkpointsJson)
            stored.mapValues { (_, v) ->
                ChunkCheckpoint(
                    chunkId = v.chunkId,
                    rawOutput = v.rawOutput,
                    annotations = v.annotations.mapValues { (_, pair) ->
                        (pair.getOrNull(0) ?: "unknown") to (pair.getOrNull(1) ?: "neutral")
                    },
                    noDialogueIds = v.noDialogueIds.toSet(),
                    stat = v.stat,
                )
            }
        }.getOrDefault(emptyMap())
    }

    private fun encodeCheckpoints(map: Map<String, ChunkCheckpoint>): String {
        val stored = map.mapValues { (_, cp) ->
            StoredChunkCheckpoint(
                chunkId = cp.chunkId,
                rawOutput = cp.rawOutput,
                annotations = cp.annotations.mapValues { (_, p) -> listOf(p.first, p.second) },
                noDialogueIds = cp.noDialogueIds.toList(),
                stat = cp.stat,
            )
        }
        return json.encodeToString(stored)
    }

    private fun extractChapterText(fullBookText: String, chapter: ChapterEntity): String {
        val start = chapter.sourceStartOffset.toInt().coerceIn(0, fullBookText.length)
        val end = chapter.sourceEndOffset.toInt().coerceIn(start, fullBookText.length)
        return TextSanitizer.sanitizeChapter(fullBookText.substring(start, end))
    }

    private suspend fun updateChapterProgress(chapter: ChapterEntity, state: String, progress: Int, error: String?) {
        database.chapterDao().updateChapterStatus(
            chapterId = chapter.chapterId,
            state = state,
            progress = progress,
            audioPath = if (state == "DONE") chapter.audioPath else null,
            durationMs = if (state == "DONE") chapter.durationMs else 0L,
            engineType = engineType.name,
            errorMessage = error,
        )
    }

    private suspend fun updateTaskProgress(
        taskId: String,
        bookTitle: String,
        stage: GenerationStage,
        currentChapterId: String,
        totalCount: Int,
        allTargetIds: List<String>,
        runMode: GenerationRunMode = GenerationRunMode.FULL,
    ) {
        val task = database.taskDao().getTask(taskId) ?: return
        if (task.taskState != TaskState.RUNNING.name && task.taskState != TaskState.QUEUED.name) return
        val chapters = database.chapterDao().getChaptersSync(task.bookId).filter { it.chapterId in allTargetIds.toSet() }
        val artifacts = database.chapterArtifactDao().getArtifactsForBook(task.bookId).associateBy { it.chapterId }
        val done = when (runMode) {
            GenerationRunMode.PARSE_ONLY -> chapters.count { artifacts[it.chapterId]?.parseStatus == "DONE" }
            else -> chapters.count { it.state == "DONE" }
        }
        val partialSum = chapters.sumOf {
            when {
                runMode == GenerationRunMode.PARSE_ONLY && artifacts[it.chapterId]?.parseStatus == "DONE" -> 100
                it.state == "DONE" -> 100
                it.state == "GENERATING" -> it.progressPercent.coerceIn(0, 99)
                else -> 0
            }
        }
        val fraction = (partialSum.toFloat() / (totalCount.coerceAtLeast(1) * 100f)).coerceIn(0f, 1f)
        database.taskDao().upsertTask(
            task.copy(
                taskState = TaskState.RUNNING.name,
                completedChapters = done,
                currentChapterId = currentChapterId,
                stage = stage.name,
                progressFraction = fraction,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        GenerationForegroundService.updateProgress(
            context = appContext,
            title = "正在处理《$bookTitle》",
            text = "第 ${(done + 1).coerceAtMost(totalCount)} / $totalCount 章 · ${stage.displayLabel}",
            progress = (fraction * 100f).toInt(),
        )
    }

    private suspend fun markTaskState(
        taskId: String,
        state: TaskState,
        stage: GenerationStage,
        currentChapterId: String?,
        completedCount: Int,
        totalCount: Int,
    ) {
        val task = database.taskDao().getTask(taskId) ?: return
        database.taskDao().upsertTask(
            task.copy(
                taskState = state.name,
                stage = stage.name,
                currentChapterId = currentChapterId,
                completedChapters = completedCount,
                progressFraction = completedCount.toFloat() / totalCount.coerceAtLeast(1),
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private suspend fun markTaskCompleted(taskId: String, totalCount: Int) {
        val task = database.taskDao().getTask(taskId) ?: return
        taskRunModes.remove(taskId)
        database.taskDao().upsertTask(
            task.copy(
                taskState = TaskState.COMPLETED.name,
                completedChapters = totalCount,
                progressFraction = 1f,
                stage = GenerationStage.MERGE_CHAPTER.name,
                errorCode = null,
                errorMessage = null,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private suspend fun markTaskWaitingQuota(taskId: String, e: QuotaBlockedException) {
        val task = database.taskDao().getTask(taskId) ?: return
        database.taskDao().upsertTask(
            task.copy(
                taskState = TaskState.WAITING_QUOTA.name,
                blockedWindowsJson = json.encodeToString(e.blockedWindows),
                nextRecoveryAt = e.nextRecoveryAt,
                eligibleAt = e.eligibleAt,
                errorCode = "QUOTA_EXHAUSTED",
                errorMessage = e.message,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private suspend fun markTaskWaitingEntitlement(taskId: String, msg: String) {
        val task = database.taskDao().getTask(taskId) ?: return
        database.taskDao().upsertTask(
            task.copy(
                taskState = TaskState.WAITING_ENTITLEMENT.name,
                errorCode = "ENTITLEMENT_REQUIRED",
                errorMessage = msg,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private suspend fun markTaskWaitingNetwork(taskId: String, msg: String) {
        val task = database.taskDao().getTask(taskId) ?: return
        database.taskDao().upsertTask(
            task.copy(
                taskState = TaskState.WAITING_NETWORK.name,
                errorCode = "NETWORK_ERROR",
                errorMessage = msg,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private suspend fun markTaskPausedWithError(taskId: String, code: String, msg: String) {
        val task = database.taskDao().getTask(taskId) ?: return
        database.taskDao().upsertTask(
            task.copy(
                taskState = TaskState.PAUSED.name,
                errorCode = code,
                errorMessage = msg,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private suspend fun failTask(task: TaskEntity, code: String, msg: String) {
        database.taskDao().upsertTask(
            task.copy(
                taskState = TaskState.FAILED.name,
                errorCode = code,
                errorMessage = msg,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private fun updateForegroundServiceState() {
        if (activeJobs.isEmpty()) {
            GenerationForegroundService.stop(appContext)
        }
    }

    private fun parseChapterIds(rawJson: String): List<String> =
        runCatching { json.decodeFromString<List<String>>(rawJson) }.getOrDefault(emptyList())

    private fun TaskEntity.toSnapshot(): GenerationSnapshot =
        GenerationSnapshot(
            taskId = TaskId(taskId),
            bookId = bookId,
            ownerId = ownerId,
            taskState = runCatching { TaskState.valueOf(taskState) }.getOrDefault(TaskState.PAUSED),
            completedChapters = completedChapters,
            totalChapters = totalChapters,
            currentChapterId = currentChapterId?.let(::ChapterId),
            stage = stage?.let { runCatching { GenerationStage.valueOf(it) }.getOrNull() },
            progressFraction = progressFraction,
            blockedWindows = runCatching { json.decodeFromString<List<String>>(blockedWindowsJson) }.getOrDefault(emptyList()),
            nextRecoveryAt = nextRecoveryAt,
            eligibleAt = eligibleAt,
            errorCode = errorCode,
            errorMessage = errorMessage,
            engineType = runCatching { EngineType.valueOf(engineType) }.getOrDefault(EngineType.FUTURE_REAL),
            updatedAt = updatedAt,
        )
}
