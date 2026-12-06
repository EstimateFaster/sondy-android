package sondy.fasite.bluebridge.engine

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import sondy.fasite.bluebridge.BuildConfig
import sondy.fasite.bluebridge.coreengine.AudioAssembler
import sondy.fasite.bluebridge.coreengine.ChapterCompileConfig
import sondy.fasite.bluebridge.coreengine.ChapterCompileException
import sondy.fasite.bluebridge.coreengine.ChapterCompiler
import sondy.fasite.bluebridge.coreengine.ChapterIR
import sondy.fasite.bluebridge.coreengine.ChapterRenderPlan
import sondy.fasite.bluebridge.coreengine.CharacterRegistry
import sondy.fasite.bluebridge.coreengine.ChunkCheckpoint
import sondy.fasite.bluebridge.coreengine.ChunkCompileStat
import sondy.fasite.bluebridge.coreengine.DirectOpenAiLlmClient
import sondy.fasite.bluebridge.coreengine.EphemeralSecret
import sondy.fasite.bluebridge.coreengine.FishTtsClient
import sondy.fasite.bluebridge.coreengine.Jump3rMp3Encoder
import sondy.fasite.bluebridge.coreengine.LeaseCryptoClient
import sondy.fasite.bluebridge.coreengine.LlmAnnotationClient
import sondy.fasite.bluebridge.coreengine.LlmChatResponse
import sondy.fasite.bluebridge.coreengine.LlmPermanentException
import sondy.fasite.bluebridge.coreengine.LlmRateLimitedException
import sondy.fasite.bluebridge.coreengine.RegistrySnapshot
import sondy.fasite.bluebridge.coreengine.RenderPlanner
import sondy.fasite.bluebridge.coreengine.RenderUnit
import sondy.fasite.bluebridge.coreengine.SourceIngest
import sondy.fasite.bluebridge.coreengine.TtsPermanentException
import sondy.fasite.bluebridge.coreengine.TtsRateLimitedException
import sondy.fasite.bluebridge.coreengine.TtsSynthResult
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
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Production native Kotlin audiobook generation engine (E01–E05).
 *
 * Architecture & invariants:
 * - Pure Kotlin native sparse-annotation compiler (`PROTOCOL_V1` + `p2`) + Story Forge 63-voice pool.
 * - Direct Android -> Provider HTTPS calls (DeepSeek V4.1 Flash + Fish Audio free TTS or custom models).
 * - Built-in models acquire on-demand hybrid-encrypted leases from Sondy Cloud (`POST /v1/generation/leases`),
 *   decrypt API keys strictly in RAM via [EphemeralSecret], settle/release metadata, and wipe keys immediately.
 * - Custom models read keys strictly from Android Keystore ([SecureModelKeyStore]), bypass Cloud entirely,
 *   and consume zero built-in quota.
 * - Global concurrency gates: LLM = 2, TTS = 4; multi-book parallel; per-book sequential character commits;
 *   chapter `i+1` compilation overlaps chapter `i` TTS + audio stitching!
 * - Chapter-by-chapter immediate playback: each chapter atomically commits `.mp3` and `DONE` state as soon
 *   as finished.
 * - Crash recovery, pause/cancel, failed-chapter-only retry, manual quota-exhausted resume.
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

    // Global concurrency gates (01_ENGINE.md: LLM = 2, TTS = 4)
    private val llmGate = Semaphore(permits = 2)
    private val ttsGate = Semaphore(permits = 4)

    // Per-book sequential character-registry commit lock
    private val bookLocks = ConcurrentHashMap<String, Mutex>()
    // Active task jobs keyed by taskId
    private val activeJobs = ConcurrentHashMap<String, Job>()
    // Track live ephemeral secrets so logout/cancel wipes them immediately
    private val liveSecrets = ConcurrentHashMap.newKeySet<EphemeralSecret>()

    private val mp3Encoder = Jump3rMp3Encoder()

    @Serializable
    private data class StoredChunkCheckpoint(
        val chunkId: String,
        val rawOutput: String,
        val annotations: Map<String, List<String>>, // segId -> [speakerId, emotion]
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
            val allBooks = mutableListOf<String>()
            // Mark any leftover RUNNING/QUEUED tasks from a killed process as PAUSED cleanly
            val db = database.openHelper.writableDatabase
            val now = System.currentTimeMillis()
            db.execSQL(
                "UPDATE tasks SET taskState = 'PAUSED', errorMessage = '上次后台任务已中断，可点击继续生成', updatedAt = ? WHERE taskState IN ('RUNNING','QUEUED')",
                arrayOf<Any>(now),
            )
            db.execSQL(
                "UPDATE chapters SET state = 'PENDING', progressPercent = 0 WHERE state = 'GENERATING'",
            )
            allBooks.clear()
        }
    }

    override suspend fun enqueue(request: GenerationRequest): TaskId {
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
        val selectedSet = request.chapterIds.map { it.value }.toSet()
        val alreadyDone = chapters.count { it.chapterId in selectedSet && it.state == "DONE" && storage.isPlayableAudioFile(it.audioPath) }

        val entity = TaskEntity(
            taskId = taskId,
            bookId = request.bookId,
            ownerId = request.ownerId,
            engineType = engineType.name,
            taskState = TaskState.QUEUED.name,
            completedChapters = alreadyDone,
            totalChapters = request.chapterIds.size,
            currentChapterId = request.chapterIds.firstOrNull()?.value,
            stage = GenerationStage.ANALYZE_TEXT.name,
            progressFraction = if (request.chapterIds.isNotEmpty()) alreadyDone.toFloat() / request.chapterIds.size else 0f,
            chapterIdsJson = json.encodeToString(request.chapterIds.map { it.value }),
            llmProfileName = request.llmProfileRef.displayName,
            ttsProfileName = request.ttsProfileRef.displayName,
            usesBuiltinQuota = request.usesBuiltinQuota,
            createdAt = now,
            updatedAt = now,
        )
        database.taskDao().upsertTask(entity)

        // Reset failed chapters in selection back to PENDING before running
        chapters.filter { it.chapterId in selectedSet && it.state == "FAILED" }.forEach { ch ->
            database.chapterDao().updateChapterStatus(
                chapterId = ch.chapterId,
                state = "PENDING",
                progress = 0,
                audioPath = null,
                durationMs = 0L,
                engineType = engineType.name,
                errorMessage = null,
            )
        }

        launchTaskJob(taskId, request.llmProfileRef.profileId, request.ttsProfileRef.profileId)
        return TaskId(taskId)
    }

    override fun observe(taskId: TaskId): Flow<GenerationSnapshot?> =
        database.taskDao().observeTask(taskId.value).map { it?.toSnapshot() }

    override fun observeAll(): Flow<List<GenerationSnapshot>> =
        kotlinx.coroutines.flow.flowOf(emptyList())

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
        val task = database.taskDao().getTask(taskId.value) ?: return
        database.taskDao().upsertTask(
            task.copy(
                taskState = TaskState.CANCELLED.name,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        val chapters = database.chapterDao().getChaptersSync(task.bookId)
        chapters.filter { it.state == "GENERATING" }.forEach { ch ->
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
        liveSecrets.forEach { runCatching { it.close() } }
        liveSecrets.clear()
        GenerationForegroundService.stop(appContext)
    }

    /**
     * Manual character voice override (highest priority).
     * Persists the override in [CharacterRegistry] + [RoleBindingEntity] and invalidates ONLY
     * unfinished chapter render plans so completed chapters keep their existing audio.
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
            val stableId = bindingId.substringAfter("::", "")
            if (stableId.startsWith("c")) {
                runCatching {
                    if (VoicePool.isValidCategory(voiceCategoryOrId) && voiceCategoryOrId != VoicePool.NARRATOR_CATEGORY) {
                        reg.bindVoice(stableId, voiceCategoryOrId)
                    } else {
                        reg.bindVoice(stableId, voiceCategoryOrId, customVoiceId = providerVoiceId)
                    }
                    saveBookRegistry(bookId, reg)
                }
            }
            database.roleBindingDao().updateRoleVoice(
                bindingId = bindingId,
                voiceId = providerVoiceId,
                voiceName = voiceName,
                voiceMeta = voiceMeta,
            )
            database.chapterArtifactDao().invalidateUnfinishedPlans(bookId, System.currentTimeMillis())
        }
    }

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

        val fullBookText = sourceFile.readText(Charsets.UTF_8)
        val chapterIds = parseChapterIds(initialTask.chapterIdsJson)
        val allBookChapters = database.chapterDao().getChaptersSync(book.bookId).associateBy { it.chapterId }
        val targetChapters = chapterIds.mapNotNull { allBookChapters[it] }
        if (targetChapters.isEmpty()) {
            failTask(initialTask, "NO_CHAPTERS", "没有可生成的章节")
            return
        }

        val llmProfile = resolveModelProfile(initialTask.ownerId, "LLM", explicitLlmProfileId)
        val ttsProfile = resolveModelProfile(initialTask.ownerId, "TTS", explicitTtsProfileId)
        val singleNarratorMode = book.narrationMode == NarrationMode.SINGLE_NARRATOR.name

        markTaskState(
            taskId = taskId,
            state = TaskState.RUNNING,
            stage = GenerationStage.ANALYZE_TEXT,
            currentChapterId = targetChapters.first().chapterId,
            completedCount = targetChapters.count { it.state == "DONE" && storage.isPlayableAudioFile(it.audioPath) },
            totalCount = targetChapters.size,
        )

        val pendingChapters = targetChapters.filterNot { it.state == "DONE" && storage.isPlayableAudioFile(it.audioPath) }
        if (pendingChapters.isEmpty()) {
            markTaskCompleted(taskId, targetChapters.size)
            return
        }

        // Pipeline overlap: compile chapter i+1 while synthesizing & stitching chapter i!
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
                    updateChapterProgress(chapter, "GENERATING", 10, null)
                    updateTaskProgress(
                        taskId = taskId,
                        bookTitle = book.title,
                        stage = GenerationStage.ANALYZE_TEXT,
                        currentChapterId = chapter.chapterId,
                        totalCount = targetChapters.size,
                        allTargetIds = chapterIds,
                    )

                    // Stage 1 + 2: Compile ChapterIR sequentially per book so character registry commits stay ordered
                    val ir: ChapterIR = try {
                        bookMutex.withLock {
                            compileOrLoadChapterIr(
                                book = book,
                                chapter = chapter,
                                chapterText = chapterText,
                                singleNarratorMode = singleNarratorMode,
                                llmProfile = llmProfile,
                                taskId = taskId,
                                totalChapters = targetChapters.size,
                                allTargetIds = chapterIds,
                            )
                        }
                    } catch (e: QuotaBlockedException) {
                        markTaskWaitingQuota(taskId, e)
                        throw CancellationException("Waiting quota")
                    } catch (e: EntitlementBlockedException) {
                        markTaskWaitingEntitlement(taskId, e.message ?: "当前订阅不支持该模式")
                        throw CancellationException("Waiting entitlement")
                    } catch (e: ServiceBlockedException) {
                        markTaskPausedWithError(taskId, e.errorCode, e.message ?: "服务暂不可用")
                        throw CancellationException("Service blocked")
                    } catch (e: NetworkBlockedException) {
                        markTaskWaitingNetwork(taskId, e.message ?: "网络连接中断，恢复后可继续生成")
                        throw CancellationException("Waiting network")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        failedChapters++
                        lastErrorMsg = e.message ?: "章节剧本编译失败"
                        updateChapterProgress(chapter, "FAILED", 0, lastErrorMsg)
                        continue
                    }

                    // Stage 3 + 4: Synthesize TTS & Stitch MP3 concurrently with next chapter's LLM compilation!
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
                            )
                        } catch (e: QuotaBlockedException) {
                            markTaskWaitingQuota(taskId, e)
                            throw CancellationException("Waiting quota")
                        } catch (e: EntitlementBlockedException) {
                            markTaskWaitingEntitlement(taskId, e.message ?: "当前订阅不支持该模式")
                            throw CancellationException("Waiting entitlement")
                        } catch (e: ServiceBlockedException) {
                            markTaskPausedWithError(taskId, e.errorCode, e.message ?: "语音服务暂不可用")
                            throw CancellationException("Service blocked")
                        } catch (e: NetworkBlockedException) {
                            markTaskWaitingNetwork(taskId, e.message ?: "网络连接中断，恢复后可继续生成")
                            throw CancellationException("Waiting network")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            failedChapters++
                            lastErrorMsg = e.message ?: "章节语音合成失败"
                            updateChapterProgress(chapter, "FAILED", 0, lastErrorMsg)
                        }
                    }
                    synthJobs += synthDeferred
                    // Keep at most 2 chapters in TTS pipeline simultaneously so memory & disk stay bounded
                    if (synthJobs.size >= 2) {
                        synthJobs.removeAt(0).await()
                    }
                }
                synthJobs.awaitAll()
            }
        } catch (_: CancellationException) {
            return
        }

        val latestTask = database.taskDao().getTask(taskId) ?: return
        if (latestTask.taskState != TaskState.RUNNING.name && latestTask.taskState != TaskState.QUEUED.name) {
            return
        }

        val refreshedChapters = database.chapterDao().getChaptersSync(book.bookId).filter { it.chapterId in chapterIds.toSet() }
        val doneCount = refreshedChapters.count { it.state == "DONE" && storage.isPlayableAudioFile(it.audioPath) }
        val failCount = refreshedChapters.count { it.state == "FAILED" }
        if (failCount > 0) {
            database.taskDao().upsertTask(
                latestTask.copy(
                    taskState = TaskState.FAILED.name,
                    completedChapters = doneCount,
                    progressFraction = doneCount.toFloat() / targetChapters.size.coerceAtLeast(1),
                    errorCode = "CHAPTER_FAILED",
                    errorMessage = lastErrorMsg ?: "$failCount 个章节生成失败，可单独重试",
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
        llmProfile: ResolvedProfile,
        taskId: String,
        totalChapters: Int,
        allTargetIds: List<String>,
    ): ChapterIR {
        val chapterSha = SourceIngest.sha256Hex(chapterText.toByteArray(Charsets.UTF_8))
        val irFile = storage.chapterIrFile(book.ownerId, book.bookId, chapter.chapterId)
        val existingArtifact = database.chapterArtifactDao().getArtifact(chapter.chapterId)

        // Reuse already-compiled verified ChapterIR if source text unchanged
        if (existingArtifact?.parseStatus == "DONE" && existingArtifact.chapterSha256 == chapterSha && irFile.isFile) {
            runCatching {
                return ChapterIR.fromJson(irFile.readText(Charsets.UTF_8))
            }
        }

        // Single-narrator mode skips LLM entirely (zero LLM tokens / quota!)
        if (singleNarratorMode) {
            val segments = sondy.fasite.bluebridge.coreengine.Segmenter.segmentChapter(chapterText)
            val irSegments = segments.map { seg ->
                sondy.fasite.bluebridge.coreengine.SegmentIR(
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
            val cpLen = sondy.fasite.bluebridge.coreengine.CharMap.cpLen(chapterText)
            val ir = ChapterIR(
                bookId = book.bookId,
                chapterIndex = chapter.orderIndex - 1,
                chapterTitle = chapter.title,
                chapterSha256 = chapterSha,
                textCpLen = cpLen,
                segments = irSegments,
                coverage = sondy.fasite.bluebridge.coreengine.IrCoverage(cpLen, cpLen, 0, 0, true),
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
        val checkpoints = loadCheckpoints(existingArtifact)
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
                updateChapterProgress(chapter, "GENERATING", pct.coerceIn(10, 45), null)
                updateTaskProgress(
                    taskId = taskId,
                    bookTitle = book.title,
                    stage = GenerationStage.ASSIGN_ROLES,
                    currentChapterId = chapter.chapterId,
                    totalCount = totalChapters,
                    allTargetIds = allTargetIds,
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
    ) {
        val registry = loadBookRegistry(book.bookId)
        val narratorVoice = book.narratorVoiceId.ifBlank { VoicePool.NARRATOR_VOICE_ID }
        val activeTtsModel = ttsProfile.modelName.ifBlank { FishTtsClient.DEFAULT_MODEL }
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

        updateTaskProgress(
            taskId = taskId,
            bookTitle = book.title,
            stage = GenerationStage.SYNTHESIZE_AUDIO,
            currentChapterId = chapter.chapterId,
            totalCount = totalChapters,
            allTargetIds = allTargetIds,
        )

        val cacheDir = storage.ttsCacheDir(book.ownerId)
        val results = arrayOfNulls<TtsSynthResult>(plan.units.size)
        var completedUnits = 0
        val progressLock = Mutex()

        coroutineScope {
            val jobs = plan.units.mapIndexed { idx, unit ->
                async(Dispatchers.IO) {
                    val res = synthesizeSingleUnit(ttsProfile, unit, cacheDir)
                    results[idx] = res
                    progressLock.withLock {
                        completedUnits++
                        val pct = 45 + ((completedUnits.toFloat() / plan.units.size.coerceAtLeast(1)) * 45f).toInt()
                        updateChapterProgress(chapter, "GENERATING", pct.coerceIn(45, 90), null)
                    }
                }
            }
            jobs.awaitAll()
        }

        // Stage 4: Merge chapter units into single 44.1k mono 128k MP3
        updateTaskProgress(
            taskId = taskId,
            bookTitle = book.title,
            stage = GenerationStage.MERGE_CHAPTER,
            currentChapterId = chapter.chapterId,
            totalCount = totalChapters,
            allTargetIds = allTargetIds,
        )
        updateChapterProgress(chapter, "GENERATING", 92, null)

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
                baseUrl = if (kind == "LLM") "https://api.deepseek.com/v1/chat/completions" else FishTtsClient.DEFAULT_ENDPOINT,
                modelName = if (kind == "LLM") "deepseek-flash" else FishTtsClient.DEFAULT_MODEL,
                adapter = if (kind == "LLM") "openai" else "fish",
            )
        }
        return ResolvedProfile(
            profileId = chosen.profileId,
            isBuiltin = false,
            baseUrl = chosen.baseUrl,
            modelName = chosen.modelName,
            adapter = chosen.adapter.ifBlank { if (kind == "LLM") "openai" else "fish" },
        )
    }

    private fun createLlmClient(profile: ResolvedProfile, approxChars: Int): LlmAnnotationClient {
        if (!profile.isBuiltin) {
            // Custom LLM: direct call using Android Keystore secret; NEVER touches Sondy Cloud or built-in quota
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
                        throw IOException("自定义模型调用失败（HTTP ${e.httpStatus}）", e)
                    } catch (e: IOException) {
                        throw NetworkBlockedException("自定义模型连接失败，请检查网络或接口配置")
                    }
                }
            }
        }

        // Built-in LLM: lease encrypted key from Sondy Cloud -> direct HTTPS call -> settle/release -> wipe key
        return object : LlmAnnotationClient {
            override suspend fun chat(
                systemPrompt: String,
                userPrompt: String,
                maxTokens: Int,
                temperature: Double,
            ): LlmChatResponse = llmGate.withPermit {
                val api = apiClientProvider()
                val keyPair = LeaseCryptoClient.generateEphemeralRsaKeyPair()
                val estimatedUnits = ((systemPrompt.length + userPrompt.length) / 2 + 1200).coerceIn(200, 120_000)
                val leaseRes = api.requestGenerationLease(
                    LeaseRequestDto(
                        providerKind = "llm",
                        estimatedUnits = estimatedUnits,
                        estimatedChars = approxChars.coerceAtLeast(1),
                        clientPublicKeySpkiBase64 = keyPair.spkiBase64Url,
                        clientVersion = BuildConfig.VERSION_NAME,
                    ),
                )
                val lease = unwrapLeaseResult(leaseRes)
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
                    response
                } catch (e: CancellationException) {
                    runCatching { api.releaseGenerationLease(lease.leaseId, "USER_CANCELLED") }
                    throw e
                } catch (e: LlmRateLimitedException) {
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
                    throw NetworkBlockedException("模型服务繁忙，请稍后继续生成")
                } catch (e: LlmPermanentException) {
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
                    throw ServiceBlockedException("PROVIDER_ERROR", "内置文本分析服务异常，请稍后重试")
                } catch (e: IOException) {
                    runCatching { api.releaseGenerationLease(lease.leaseId, "NETWORK_ERROR") }
                    throw NetworkBlockedException("网络连接不稳定，请恢复网络后继续生成")
                } finally {
                    secret.close()
                    liveSecrets -= secret
                }
            }
        }
    }

    private suspend fun synthesizeSingleUnit(
        profile: ResolvedProfile,
        unit: RenderUnit,
        cacheDir: File,
    ): TtsSynthResult = ttsGate.withPermit {
        // Fast path: check verified disk cache BEFORE requesting any Cloud lease!
        val probeClient = FishTtsClient(
            endpointUrl = profile.baseUrl,
            modelName = profile.modelName.ifBlank { FishTtsClient.DEFAULT_MODEL },
            adapter = profile.adapter,
            apiKeyProvider = { "" },
            cacheDir = cacheDir,
            verifier = AndroidMediaCodecDecoder,
        )
        val cachedFile = File(File(cacheDir, unit.cacheKey.take(2)), "${unit.cacheKey}.mp3")
        val cachedMeta = File(File(cacheDir, unit.cacheKey.take(2)), "${unit.cacheKey}.json")
        if (cachedFile.isFile && cachedMeta.isFile) {
            runCatching {
                val res = probeClient.synthesize(unit)
                if (res.fromCache) return@withPermit res
            }
        }

        if (!profile.isBuiltin) {
            val key = modelKeyStore.readApiKey(profile.profileId)
                ?: throw ServiceBlockedException("CUSTOM_KEY_MISSING", "自定义语音服务密钥未配置")
            val customClient = FishTtsClient(
                endpointUrl = profile.baseUrl,
                modelName = profile.modelName.ifBlank { FishTtsClient.DEFAULT_MODEL },
                fallbackModel = null,
                adapter = profile.adapter,
                apiKeyProvider = { key },
                cacheDir = cacheDir,
                verifier = AndroidMediaCodecDecoder,
            )
            return@withPermit try {
                customClient.synthesize(unit)
            } catch (e: TtsPermanentException) {
                throw IOException("自定义语音服务失败（HTTP ${e.httpStatus}）", e)
            } catch (e: IOException) {
                throw NetworkBlockedException("自定义语音服务连接失败，请检查网络或配置")
            }
        }

        // Built-in Fish Audio TTS: request lease -> decrypt in RAM -> direct Fish HTTPS -> settle (0 cost) -> wipe key
        val api = apiClientProvider()
        val keyPair = LeaseCryptoClient.generateEphemeralRsaKeyPair()
        val estimatedUnits = unit.utf8Bytes.coerceAtLeast(1)
        val leaseRes = api.requestGenerationLease(
            LeaseRequestDto(
                providerKind = "tts",
                estimatedUnits = estimatedUnits,
                estimatedChars = unit.text.length,
                clientPublicKeySpkiBase64 = keyPair.spkiBase64Url,
                clientVersion = BuildConfig.VERSION_NAME,
            ),
        )
        val lease = unwrapLeaseResult(leaseRes)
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
            val directTts = FishTtsClient(
                endpointUrl = lease.baseUrl,
                modelName = lease.model.ifBlank { FishTtsClient.DEFAULT_MODEL },
                fallbackModel = FishTtsClient.FALLBACK_MODEL,
                adapter = "fish",
                apiKeyProvider = { secret.asStringOrThrow() },
                cacheDir = cacheDir,
                verifier = AndroidMediaCodecDecoder,
            )
            val result = directTts.synthesize(unit)
            if (result.fromCache) {
                runCatching { api.releaseGenerationLease(lease.leaseId, "CACHE_HIT") }
            } else {
                val settle = api.settleGenerationLease(
                    leaseId = lease.leaseId,
                    request = LeaseSettleRequestDto(
                        status = "success",
                        durationMs = result.latencyMs.toInt().coerceAtLeast(0),
                        usage = LeaseUsageReportDto(
                            ttsUtf8Bytes = result.utf8BytesSent,
                            ttsChars = unit.text.length,
                            requestCount = result.attempts,
                        ),
                    ),
                )
                if (settle is ApiResult.Success) {
                    settle.data.quota?.let(onQuotaUpdated)
                }
            }
            result
        } catch (e: CancellationException) {
            runCatching { api.releaseGenerationLease(lease.leaseId, "USER_CANCELLED") }
            throw e
        } catch (e: TtsRateLimitedException) {
            runCatching {
                api.settleGenerationLease(
                    lease.leaseId,
                    LeaseSettleRequestDto(
                        status = "rate_limited",
                        durationMs = (System.currentTimeMillis() - started).toInt(),
                        errorCode = "PROVIDER_RATE_LIMITED",
                        usage = LeaseUsageReportDto(ttsUtf8Bytes = 0),
                    ),
                )
            }
            throw NetworkBlockedException("语音合成服务繁忙，请稍后继续生成")
        } catch (e: TtsPermanentException) {
            runCatching {
                api.settleGenerationLease(
                    lease.leaseId,
                    LeaseSettleRequestDto(
                        status = "failed",
                        durationMs = (System.currentTimeMillis() - started).toInt(),
                        errorCode = "HTTP_${e.httpStatus}",
                        usage = LeaseUsageReportDto(ttsUtf8Bytes = 0),
                    ),
                )
            }
            throw ServiceBlockedException("PROVIDER_ERROR", "内置语音合成服务异常，请稍后重试")
        } catch (e: IOException) {
            runCatching { api.releaseGenerationLease(lease.leaseId, "NETWORK_ERROR") }
            throw NetworkBlockedException("网络连接不稳定，请恢复网络后继续生成")
        } finally {
            secret.close()
            liveSecrets -= secret
        }
    }

    private fun <T> unwrapLeaseResult(result: ApiResult<T>): T {
        return when (result) {
            is ApiResult.Success -> result.data
            is ApiResult.Failure -> when {
                result.isNetworkError -> throw NetworkBlockedException("无法连接云端服务，请检查网络后重试")
                result.code == ApiErrorCode.QUOTA_EXHAUSTED -> throw QuotaBlockedException(
                    blockedWindows = result.details["blockedWindows"]?.toString()
                        ?.removeSurrounding("[", "]")
                        ?.split(",")
                        ?.map { it.trim().trim('"') }
                        ?.filter { it.isNotEmpty() }
                        .orEmpty(),
                    nextRecoveryAt = result.details["nextRecoveryAt"]?.toString()?.trim('"')?.takeIf { it != "null" },
                    eligibleAt = result.details["eligibleAt"]?.toString()?.trim('"')?.takeIf { it != "null" },
                    message = result.message.ifBlank { "内置使用额度已用完" },
                )
                result.code == ApiErrorCode.ENTITLEMENT_REQUIRED || result.code == ApiErrorCode.ACCOUNT_BANNED ->
                    throw EntitlementBlockedException(result.message.ifBlank { "当前账户方案暂不支持此操作" })
                result.code == ApiErrorCode.FEATURE_DISABLED ->
                    throw ServiceBlockedException("FEATURE_DISABLED", result.message.ifBlank { "内置生成能力暂未开放，您可在设置中配置自定义模型" })
                result.code == ApiErrorCode.MAINTENANCE ->
                    throw ServiceBlockedException("MAINTENANCE", result.message.ifBlank { "生成服务正在维护，已生成章节仍可正常收听" })
                else ->
                    throw ServiceBlockedException(result.rawCode, result.message.ifBlank { "暂时无法开始生成，请稍后重试" })
            }
        }
    }

    // -- Persistence & State Helpers ------------------------------------------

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
                voiceId = c.providerVoiceId,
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
        return fullBookText.substring(start, end)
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
    ) {
        val task = database.taskDao().getTask(taskId) ?: return
        if (task.taskState != TaskState.RUNNING.name && task.taskState != TaskState.QUEUED.name) return
        val chapters = database.chapterDao().getChaptersSync(task.bookId).filter { it.chapterId in allTargetIds.toSet() }
        val done = chapters.count { it.state == "DONE" }
        val partialSum = chapters.sumOf {
            when (it.state) {
                "DONE" -> 100
                "GENERATING" -> it.progressPercent.coerceIn(0, 99)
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
            title = "正在生成《$bookTitle》",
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
