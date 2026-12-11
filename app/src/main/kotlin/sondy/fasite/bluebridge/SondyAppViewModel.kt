package sondy.fasite.bluebridge

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sondy.fasite.bluebridge.coreengine.SondyVoicePack
import sondy.fasite.bluebridge.coreengine.VoicePackCodec
import sondy.fasite.bluebridge.coreengine.VoicePackEntry
import sondy.fasite.bluebridge.coreengine.VoicePool
import sondy.fasite.bluebridge.data.cover.CoverGenerator
import sondy.fasite.bluebridge.data.cover.CoverSpec
import sondy.fasite.bluebridge.data.db.*
import sondy.fasite.bluebridge.data.importer.ImportedTxtResult
import sondy.fasite.bluebridge.data.importer.TxtCharsetOption
import sondy.fasite.bluebridge.data.importer.TxtImportEngine
import sondy.fasite.bluebridge.data.prefs.AppPreferences
import sondy.fasite.bluebridge.data.prefs.LibraryViewMode
import sondy.fasite.bluebridge.data.prefs.ThemeMode
import sondy.fasite.bluebridge.data.storage.LocalStorageManager
import sondy.fasite.bluebridge.data.storage.StorageStats
import sondy.fasite.bluebridge.engine.*
import sondy.fasite.bluebridge.network.*
import java.io.File
import java.util.UUID

data class BookWithChapters(
    val book: BookEntity,
    val chapters: List<ChapterEntity>,
    val latestTask: TaskEntity? = null,
) {
    val coverSpec: CoverSpec
        get() = CoverSpec(book.coverPalette, book.coverLayout, book.coverSalt, book.coverImagePath)

    val doneCount: Int get() = chapters.count { it.state == "DONE" }
    val failedCount: Int get() = chapters.count { it.state == "FAILED" }
    val totalCount: Int get() = chapters.size
}

data class DraftImportState(
    val imported: ImportedTxtResult,
    val title: String,
    val cover: CoverSpec,
    val selectedIndices: Set<Int>,
    val narrationMode: NarrationMode = NarrationMode.MULTI_ROLE,
    val narratorVoiceId: String = "",
    val narratorVoiceName: String = "默认旁白",
)

data class PendingCoverCropState(
    val sourceUri: Uri,
    val targetBookId: String?, // null = draftImport, non-null = existing book
)

data class SondyUiState(
    val isBooting: Boolean = true,
    val showOnboarding: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null,
    val updateDialogDismissed: Boolean = false,
    val voicePacks: List<SondyVoicePack> = VoicePackCodec.builtinPacks(),
    val activeVoicePackId: String = SondyVoicePack.BUILTIN_QWEN_ID,
    val books: List<BookWithChapters> = emptyList(),
    val chapterArtifacts: Map<String, ChapterArtifactEntity> = emptyMap(),
    val chapterWorkbench: ChapterWorkbenchData? = null,
    val workbenchLoading: Boolean = false,
    val auditioningSegmentId: String? = null,
    val auditioningCustomVoiceId: String? = null,
    val modelProfiles: List<ModelProfileEntity> = emptyList(),
    val storageStats: StorageStats = StorageStats(0, 0, 0, 0),
    val draftImport: DraftImportState? = null,
    val pendingCoverCrop: PendingCoverCropState? = null,
    val prefs: AppPreferences = AppPreferences(),
    val toastMessage: String? = null,
) {
    val activeOwnerId: String get() = LocalStorageManager.LOCAL_OWNER_ID

    val activeVoicePack: SondyVoicePack
        get() = voicePacks.firstOrNull { it.id == activeVoicePackId }
            ?: voicePacks.firstOrNull()
            ?: VoicePackCodec.builtinQwenDefault()

    val voices: List<VoicePackEntry>
        get() = activeVoicePack.voices

    val selectedLlmProfile: ModelProfileEntity?
        get() = modelProfiles.firstOrNull { it.kind == "LLM" && it.selected }
            ?: modelProfiles.firstOrNull { it.kind == "LLM" }

    val selectedTtsProfile: ModelProfileEntity?
        get() = modelProfiles.firstOrNull { it.kind == "TTS" && it.selected }
            ?: modelProfiles.firstOrNull { it.kind == "TTS" }

    val hasReadyLlm: Boolean
        get() {
            val p = selectedLlmProfile ?: return false
            val isLocal = p.baseUrl.contains("localhost", ignoreCase = true) || p.baseUrl.contains("127.0.0.1")
            return p.hasApiKey || isLocal
        }

    val hasReadyTts: Boolean
        get() {
            val p = selectedTtsProfile ?: return false
            val isLocal = p.baseUrl.contains("localhost", ignoreCase = true) || p.baseUrl.contains("127.0.0.1")
            return p.hasApiKey || isLocal
        }

    val activeTaskBooks: List<BookWithChapters>
        get() = books.filter { b ->
            val st = b.latestTask?.taskState
            st == TaskState.QUEUED.name || st == TaskState.RUNNING.name ||
                st == TaskState.PAUSED.name || st == TaskState.WAITING_NETWORK.name ||
                st == TaskState.FAILED.name
        }

    val activeTaskBook: BookWithChapters?
        get() = activeTaskBooks.firstOrNull()

    val libraryBooks: List<BookWithChapters>
        get() = books.sortedWith(
            compareBy<BookWithChapters> { if (it.book.sortOrder > 0) 1 else 0 }
                .thenBy { it.book.sortOrder }
                .thenByDescending { it.book.updatedAt },
        )
}

private data class LocalWorkspaceSnapshot(
    val books: List<BookWithChapters>,
    val profiles: List<ModelProfileEntity>,
    val stats: StorageStats,
    val artifacts: Map<String, ChapterArtifactEntity>,
    val customVoicePacks: List<SondyVoicePack>,
)

class SondyAppViewModel(private val app: SondyApplication) : ViewModel() {

    private val ownerId: String = LocalStorageManager.LOCAL_OWNER_ID

    private val _uiState = MutableStateFlow(SondyUiState())
    val uiState: StateFlow<SondyUiState> = _uiState.asStateFlow()

    val playerState = app.audioPlayer.state
    val auditionVoiceId = app.audioPlayer.auditionVoiceId
    val chapterLiveProgress: StateFlow<Map<String, ChapterLiveProgress>> =
        (app.generationEngine as? RealGenerationEngine)?.chapterLiveProgress
            ?: MutableStateFlow(emptyMap())

    @Volatile
    private var pendingAutoPlay: Pair<String, String>? = null

    init {
        app.audioPlayer.connect()
        observePreferences()
        bootstrapLocalWorkspace()
    }

    private fun observePreferences() {
        viewModelScope.launch {
            app.prefsStore.preferences.collect { p ->
                _uiState.update { st ->
                    val resolvedPackId = if (st.voicePacks.any { it.id == p.activeVoicePackId }) {
                        p.activeVoicePackId
                    } else {
                        SondyVoicePack.BUILTIN_QWEN_ID
                    }
                    val pack = st.voicePacks.firstOrNull { it.id == resolvedPackId }
                        ?: VoicePackCodec.builtinQwenDefault()
                    VoicePool.setActivePack(pack)
                    st.copy(
                        prefs = p,
                        activeVoicePackId = resolvedPackId,
                    )
                }
            }
        }
    }

    private fun bootstrapLocalWorkspace() {
        viewModelScope.launch {
            val initialPrefs = app.prefsStore.preferences.first()
            reconcileMissingAudioFiles()
            val existingBooks = withContext(Dispatchers.IO) { app.database.bookDao().getBooksSync(ownerId) }
            val existingProfiles = withContext(Dispatchers.IO) {
                app.database.modelProfileDao().getProfilesByKind(ownerId, "LLM") +
                    app.database.modelProfileDao().getProfilesByKind(ownerId, "TTS")
            }
            // Existing users upgrading from earlier versions skip first-launch onboarding automatically
            val shouldAutoCompleteOnboarding = !initialPrefs.onboardingCompleted &&
                (existingBooks.isNotEmpty() || existingProfiles.isNotEmpty())
            if (shouldAutoCompleteOnboarding) {
                app.prefsStore.setOnboardingCompleted(true)
            }
            val showOnboarding = !initialPrefs.onboardingCompleted && !shouldAutoCompleteOnboarding

            _uiState.update {
                it.copy(
                    isBooting = false,
                    showOnboarding = showOnboarding,
                    prefs = initialPrefs.copy(onboardingCompleted = !showOnboarding),
                    activeVoicePackId = initialPrefs.activeVoicePackId,
                )
            }

            bindLocalWorkspace()
            checkForUpdatesOnLaunch()
        }
    }

    private fun bindLocalWorkspace() {
        viewModelScope.launch {
            combine(
                app.database.bookDao().observeBooks(ownerId),
                app.database.chapterDao().observeAllChaptersForOwner(ownerId),
                app.database.taskDao().observeTasks(ownerId),
                app.database.modelProfileDao().observeProfiles(ownerId),
                app.database.chapterArtifactDao().observeAllArtifactsForOwner(ownerId),
                app.database.voicePackDao().observeVoicePacks(),
            ) { values ->
                @Suppress("UNCHECKED_CAST")
                val books = values[0] as List<BookEntity>
                @Suppress("UNCHECKED_CAST")
                val allChapters = values[1] as List<ChapterEntity>
                @Suppress("UNCHECKED_CAST")
                val tasks = values[2] as List<TaskEntity>
                @Suppress("UNCHECKED_CAST")
                val profiles = values[3] as List<ModelProfileEntity>
                @Suppress("UNCHECKED_CAST")
                val artifacts = values[4] as List<ChapterArtifactEntity>
                @Suppress("UNCHECKED_CAST")
                val packEntities = values[5] as List<VoicePackEntity>

                val chaptersByBook = allChapters.groupBy { it.bookId }
                val tasksByBook = tasks.groupBy { it.bookId }
                val hydrated = books.map { book ->
                    BookWithChapters(
                        book = book,
                        chapters = chaptersByBook[book.bookId].orEmpty().sortedBy { it.orderIndex },
                        latestTask = tasksByBook[book.bookId]?.maxByOrNull { it.updatedAt },
                    )
                }
                val playableCount = hydrated.sumOf { b ->
                    b.chapters.count { it.state == "DONE" && app.storage.isPlayableAudioFile(it.audioPath) }
                }
                val stats = withContext(Dispatchers.IO) {
                    app.storage.computeStorageStats(ownerId, playableCount)
                }
                val customPacks = packEntities.mapNotNull { entity ->
                    VoicePackCodec.decodeAndValidate(entity.packJson).getOrNull()
                }
                LocalWorkspaceSnapshot(
                    books = hydrated,
                    profiles = profiles,
                    stats = stats,
                    artifacts = artifacts.associateBy { it.chapterId },
                    customVoicePacks = customPacks,
                )
            }.collect { local ->
                val allPacks = VoicePackCodec.builtinPacks() + local.customVoicePacks.filter { custom ->
                    custom.id != SondyVoicePack.BUILTIN_QWEN_ID && custom.id != SondyVoicePack.BUILTIN_OPENAI_ID
                }
                val openWb = _uiState.value.chapterWorkbench
                _uiState.update { st ->
                    val resolvedActiveId = if (allPacks.any { it.id == st.activeVoicePackId }) {
                        st.activeVoicePackId
                    } else {
                        SondyVoicePack.BUILTIN_QWEN_ID
                    }
                    val activePack = allPacks.firstOrNull { it.id == resolvedActiveId }
                        ?: VoicePackCodec.builtinQwenDefault()
                    VoicePool.setActivePack(activePack)
                    st.copy(
                        books = local.books,
                        chapterArtifacts = local.artifacts,
                        modelProfiles = local.profiles,
                        storageStats = local.stats,
                        voicePacks = allPacks,
                        activeVoicePackId = resolvedActiveId,
                    )
                }
                if (openWb != null) {
                    refreshChapterWorkbenchSilently(openWb.bookId, openWb.chapterId)
                }
                val autoTarget = pendingAutoPlay
                if (autoTarget != null && _uiState.value.prefs.autoPlayOnReady) {
                    val (targetBookId, targetChapterId) = autoTarget
                    val readyBook = local.books.firstOrNull { it.book.bookId == targetBookId }
                    val readyChapter = readyBook?.chapters?.firstOrNull { it.chapterId == targetChapterId }
                    if (readyChapter?.state == "DONE" && app.storage.isPlayableAudioFile(readyChapter.audioPath)) {
                        pendingAutoPlay = null
                        if (playBookChapter(targetBookId, targetChapterId)) {
                            showToast("第 ${readyChapter.orderIndex} 章已就绪，开始播放")
                        }
                    }
                }
            }
        }
    }

    private suspend fun reconcileMissingAudioFiles() = withContext(Dispatchers.IO) {
        val chapters = app.database.chapterDao().getAllChaptersForOwner(ownerId)
        chapters.forEach { ch ->
            if (ch.state == "DONE" && !app.storage.isPlayableAudioFile(ch.audioPath)) {
                app.database.chapterDao().updateChapterStatus(
                    chapterId = ch.chapterId,
                    state = "PENDING",
                    progress = 0,
                    audioPath = null,
                    durationMs = 0L,
                    engineType = ch.engineType,
                    errorMessage = "本地音频文件已丢失，可重新生成",
                )
            }
        }
    }

    // --- Onboarding ---

    fun completeOnboarding(
        quickLlmPreset: ModelProviderPreset? = null,
        quickLlmApiKey: String? = null,
        quickTtsPreset: ModelProviderPreset? = null,
        quickTtsApiKey: String? = null,
    ) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (quickLlmPreset != null && (!quickLlmApiKey.isNullOrBlank() || !quickLlmPreset.requiresApiKey)) {
                    val id = "llm_${UUID.randomUUID().toString().take(10)}"
                    if (!quickLlmApiKey.isNullOrBlank()) {
                        app.modelKeyStore.saveApiKey(id, quickLlmApiKey.trim())
                    }
                    app.database.modelProfileDao().upsertProfile(
                        ModelProfileEntity(
                            profileId = id,
                            ownerId = ownerId,
                            kind = "LLM",
                            name = quickLlmPreset.displayName,
                            baseUrl = quickLlmPreset.baseUrl,
                            modelName = quickLlmPreset.defaultModel,
                            adapter = quickLlmPreset.adapter,
                            isBuiltin = false,
                            hasApiKey = !quickLlmApiKey.isNullOrBlank(),
                            tested = false,
                            lastTestMessage = "",
                            selected = true,
                            createdAt = System.currentTimeMillis(),
                        ),
                    )
                    app.database.modelProfileDao().selectProfile(ownerId, "LLM", id)
                }
                if (quickTtsPreset != null && (!quickTtsApiKey.isNullOrBlank() || !quickTtsPreset.requiresApiKey)) {
                    val id = "tts_${UUID.randomUUID().toString().take(10)}"
                    if (!quickTtsApiKey.isNullOrBlank()) {
                        app.modelKeyStore.saveApiKey(id, quickTtsApiKey.trim())
                    }
                    app.database.modelProfileDao().upsertProfile(
                        ModelProfileEntity(
                            profileId = id,
                            ownerId = ownerId,
                            kind = "TTS",
                            name = quickTtsPreset.displayName,
                            baseUrl = quickTtsPreset.baseUrl,
                            modelName = quickTtsPreset.defaultModel,
                            adapter = quickTtsPreset.adapter,
                            isBuiltin = false,
                            hasApiKey = !quickTtsApiKey.isNullOrBlank(),
                            tested = false,
                            lastTestMessage = "",
                            selected = true,
                            createdAt = System.currentTimeMillis(),
                        ),
                    )
                    app.database.modelProfileDao().selectProfile(ownerId, "TTS", id)
                    // Match starter voice pack if OpenAI TTS selected
                    if (quickTtsPreset.adapter == "openai") {
                        app.prefsStore.setActiveVoicePackId(SondyVoicePack.BUILTIN_OPENAI_ID)
                    }
                }
            }
            app.prefsStore.setOnboardingCompleted(true)
            _uiState.update { it.copy(showOnboarding = false) }
        }
    }

    fun reopenOnboarding() {
        _uiState.update { it.copy(showOnboarding = true) }
    }

    // --- GitHub Releases Update Check ---

    private fun checkForUpdatesOnLaunch() {
        viewModelScope.launch {
            val res = app.releaseChecker.checkForUpdate(BuildConfig.VERSION_NAME)
            if (res is UpdateCheckResult.Success) {
                val info = res.info
                if (info != null && info.hasUpdate) {
                    _uiState.update { it.copy(availableUpdate = info, updateDialogDismissed = false) }
                }
            }
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(updateDialogDismissed = true) }
    }

    fun checkForUpdates(onResult: (AppUpdateInfo?, String?) -> Unit) {
        viewModelScope.launch {
            when (val res = app.releaseChecker.checkForUpdate(BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.Success -> {
                    val info = res.info
                    if (info != null && info.hasUpdate) {
                        _uiState.update { it.copy(availableUpdate = info, updateDialogDismissed = true) }
                    }
                    onResult(info, null)
                }
                is UpdateCheckResult.Failure -> onResult(null, res.message)
            }
        }
    }

    // --- Sondy Voice Pack Ecosystem ---

    fun selectVoicePack(packId: String) {
        val pack = _uiState.value.voicePacks.firstOrNull { it.id == packId } ?: return
        VoicePool.setActivePack(pack)
        viewModelScope.launch {
            app.prefsStore.setActiveVoicePackId(packId)
            showToast("已切换音色包：${pack.name}")
        }
    }

    fun createVoicePack(
        name: String,
        author: String,
        description: String,
        provider: String,
        compatibleModels: List<String>,
        onCreated: (String) -> Unit = {},
    ) {
        val cleanName = name.trim().ifBlank {
            showToast("请填写音色包名称")
            return
        }
        val id = "vp_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val starterVoice = VoicePackEntry(
            id = "narrator_default",
            providerVoiceId = if (provider == "openai") "onyx" else "longanfengyue",
            name = "默认旁白",
            category = "narrator_male",
            gender = "male",
            ageGroup = "青年",
            tier = "narrator",
            description = "默认旁白音色",
            tags = listOf("旁白", "叙事"),
            narratorEligible = true,
            autoCastEligible = false,
        )
        val pack = SondyVoicePack(
            id = id,
            name = cleanName,
            version = "1.0.0",
            author = author.trim().ifBlank { "本地创作者" },
            description = description.trim(),
            provider = SondyVoicePack.normalizeProvider(provider),
            compatibleModels = compatibleModels.map { it.trim() }.filter { it.isNotBlank() },
            voices = listOf(starterVoice),
        )
        persistCustomVoicePack(pack, activate = true) {
            showToast("已创建音色包「$cleanName」")
            onCreated(id)
        }
    }

    fun duplicateVoicePackAsCustom(sourcePackId: String, newName: String, onCreated: (String) -> Unit = {}) {
        val source = _uiState.value.voicePacks.firstOrNull { it.id == sourcePackId } ?: return
        val id = "vp_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val copy = source.copy(
            id = id,
            name = newName.trim().ifBlank { "${source.name}（副本）" },
            author = if (source.author == "Sondy") "本地自定义" else source.author,
        )
        persistCustomVoicePack(copy, activate = true) {
            showToast("已复制为可编辑音色包")
            onCreated(id)
        }
    }

    fun updateVoicePackMeta(
        packId: String,
        name: String,
        author: String,
        description: String,
        provider: String,
        compatibleModels: List<String>,
        onDone: () -> Unit = {},
    ) {
        if (isBuiltinPackId(packId)) {
            showToast("内置音色包不可直接修改，可先复制为自定义音色包")
            return
        }
        val existing = _uiState.value.voicePacks.firstOrNull { it.id == packId } ?: return
        val updated = existing.copy(
            name = name.trim().ifBlank { existing.name },
            author = author.trim().ifBlank { existing.author },
            description = description.trim(),
            provider = SondyVoicePack.normalizeProvider(provider),
            compatibleModels = compatibleModels.map { it.trim() }.filter { it.isNotBlank() },
        )
        persistCustomVoicePack(updated, activate = false) {
            showToast("音色包信息已更新")
            onDone()
        }
    }

    fun saveVoiceInPack(
        packId: String,
        existingVoiceId: String?,
        entry: VoicePackEntry,
        onDone: () -> Unit = {},
    ) {
        if (isBuiltinPackId(packId)) {
            showToast("内置音色包不可直接编辑，请先复制为自定义音色包")
            return
        }
        val pack = _uiState.value.voicePacks.firstOrNull { it.id == packId } ?: return
        val cleanEntry = entry.copy(
            id = existingVoiceId?.takeIf { it.isNotBlank() }
                ?: entry.id.trim().ifBlank { "v_${UUID.randomUUID().toString().take(8)}" },
            providerVoiceId = entry.providerVoiceId.trim(),
            name = entry.name.trim().ifBlank { entry.providerVoiceId.trim() },
            category = entry.category.trim().ifBlank { entry.id.trim().ifBlank { "custom" } },
        )
        val updatedVoices = if (existingVoiceId != null && pack.voices.any { it.id == existingVoiceId }) {
            pack.voices.map { if (it.id == existingVoiceId) cleanEntry else it }
        } else {
            pack.voices + cleanEntry
        }
        persistCustomVoicePack(pack.copy(voices = updatedVoices), activate = false) {
            showToast(if (existingVoiceId == null) "已添加音色「${cleanEntry.name}」" else "已更新音色")
            onDone()
        }
    }

    fun deleteVoiceInPack(packId: String, voiceId: String) {
        if (isBuiltinPackId(packId)) return
        val pack = _uiState.value.voicePacks.firstOrNull { it.id == packId } ?: return
        if (pack.voices.size <= 1) {
            showToast("音色包至少需要保留 1 个音色")
            return
        }
        val updatedVoices = pack.voices.filterNot { it.id == voiceId }
        persistCustomVoicePack(pack.copy(voices = updatedVoices), activate = false) {
            showToast("已移除音色")
        }
    }

    fun deleteVoicePack(packId: String) {
        if (isBuiltinPackId(packId)) {
            showToast("内置默认音色包不可删除")
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                app.database.voicePackDao().deleteCustomVoicePack(packId)
            }
            if (_uiState.value.activeVoicePackId == packId) {
                app.prefsStore.setActiveVoicePackId(SondyVoicePack.BUILTIN_QWEN_ID)
            }
            showToast("音色包已删除")
        }
    }

    fun importVoicePackFromUri(context: Context, uri: Uri, onImported: (SondyVoicePack) -> Unit = {}) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                        it.readText()
                    } ?: throw IllegalStateException("无法读取所选音色包文件")
                    VoicePackCodec.decodeAndValidate(raw).getOrThrow()
                }
            }
            result.onSuccess { decoded ->
                val safePack = if (isBuiltinPackId(decoded.id)) {
                    decoded.copy(id = "vp_${UUID.randomUUID().toString().replace("-", "").take(10)}")
                } else {
                    decoded
                }
                persistCustomVoicePack(safePack, activate = true) {
                    showToast("已导入音色包「${safePack.name}」（${safePack.voices.size} 款音色）")
                    onImported(safePack)
                }
            }.onFailure { err ->
                showToast(err.message ?: "音色包导入失败，请检查文件格式")
            }
        }
    }

    fun exportVoicePackToUri(context: Context, packId: String, destUri: Uri, onDone: (Boolean, String) -> Unit) {
        val pack = _uiState.value.voicePacks.firstOrNull { it.id == packId }
        if (pack == null) {
            onDone(false, "音色包不存在")
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val jsonText = VoicePackCodec.encode(pack)
                    context.contentResolver.openOutputStream(destUri)?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(jsonText)
                    } ?: throw IllegalStateException("无法写入目标文件")
                }
            }
            res.onSuccess {
                onDone(true, "已导出音色包「${pack.name}」")
            }.onFailure { err ->
                onDone(false, err.message ?: "导出音色包失败")
            }
        }
    }

    fun prepareShareVoicePackFile(packId: String, onReady: (File, SondyVoicePack) -> Unit) {
        val pack = _uiState.value.voicePacks.firstOrNull { it.id == packId } ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val jsonText = VoicePackCodec.encode(pack)
                    val target = app.storage.voicePackShareFile(pack.name)
                    app.storage.atomicWrite(target) { out ->
                        out.write(jsonText.toByteArray(Charsets.UTF_8))
                    }
                    target
                }
            }
            res.onSuccess { file -> onReady(file, pack) }
                .onFailure { showToast(it.message ?: "生成分享文件失败") }
        }
    }

    private fun persistCustomVoicePack(pack: SondyVoicePack, activate: Boolean, onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val encoded = VoicePackCodec.encode(pack)
                app.database.voicePackDao().upsertVoicePack(
                    VoicePackEntity(
                        packId = pack.id,
                        name = pack.name,
                        provider = pack.provider,
                        version = pack.version,
                        author = pack.author,
                        isBuiltin = false,
                        packJson = encoded,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
            if (activate) {
                app.prefsStore.setActiveVoicePackId(pack.id)
            }
            onDone()
        }
    }

    fun isBuiltinPackId(packId: String): Boolean =
        packId == SondyVoicePack.BUILTIN_QWEN_ID || packId == SondyVoicePack.BUILTIN_OPENAI_ID

    // --- TXT Import, Draft Editing & Generation Engine ---

    fun importTxtDirectly(
        context: Context,
        uri: Uri,
        charsetOption: TxtCharsetOption = TxtCharsetOption.AUTO,
        onBookCreated: (String) -> Unit,
        onEncodingFailure: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        showToast("正在导入小说…")
        viewModelScope.launch {
            try {
                val createdBookId = withContext(Dispatchers.IO) {
                    val name = resolveFileName(context, uri) ?: "novel.txt"
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("无法读取所选文件")
                    val rawResult = stream.use { input ->
                        TxtImportEngine.importFromStream(input, name, ownerId, app.storage, charsetOption)
                    }
                    val finalChapters = if (rawResult.needsManualSplitHint) {
                        TxtImportEngine.autoSplitByParagraphs(File(rawResult.sourcePath))
                    } else {
                        rawResult.chapters
                    }
                    val defaultVoice = _uiState.value.activeVoicePack.defaultNarrator()
                    val narratorVoiceId = defaultVoice?.providerVoiceId ?: VoicePool.NARRATOR_VOICE_ID
                    val narratorVoiceName = defaultVoice?.name ?: "朗霁 · 沉稳男旁白"
                    val cover = CoverGenerator.pickCover(rawResult.suggestedTitle, 0)
                    val now = System.currentTimeMillis()
                    val bookId = rawResult.bookId
                    val defaultMode = runCatching {
                        NarrationMode.valueOf(_uiState.value.prefs.defaultNarrationMode)
                    }.getOrDefault(NarrationMode.MULTI_ROLE)
                    val bookEntity = BookEntity(
                        bookId = bookId,
                        ownerId = ownerId,
                        title = rawResult.suggestedTitle.ifBlank { "未命名作品" },
                        sourcePath = rawResult.sourcePath,
                        sourceSha256 = rawResult.sourceSha256,
                        charCount = finalChapters.sumOf { it.charCount },
                        coverPalette = cover.paletteId,
                        coverLayout = cover.layoutId,
                        coverSalt = cover.salt,
                        coverImagePath = cover.imagePath,
                        narrationMode = defaultMode.name,
                        narratorVoiceId = narratorVoiceId,
                        narratorVoiceName = narratorVoiceName,
                        createdAt = now,
                        updatedAt = now,
                    )
                    val chapterEntities = finalChapters.map { ch ->
                        ChapterEntity(
                            chapterId = "${bookId}_ch_${ch.orderIndex}",
                            bookId = bookId,
                            orderIndex = ch.orderIndex,
                            title = ch.title,
                            sourceStartOffset = ch.startCharOffset,
                            sourceEndOffset = ch.endCharOffset,
                            charCount = ch.charCount,
                            state = "PENDING",
                            engineType = app.generationEngine.engineType.name,
                        )
                    }
                    app.database.upsertBookWithChapters(bookEntity, chapterEntities)
                    bookId
                }
                showToast("导入成功，点「立即听书」即可收听")
                onBookCreated(createdBookId)
            } catch (e: sondy.fasite.bluebridge.data.importer.TxtImportException) {
                if (e.isEncodingFailure) {
                    onEncodingFailure(e.message ?: "无法自动识别文件编码，请手动选择编码")
                } else {
                    onError(e.message ?: "导入失败")
                }
            } catch (e: Exception) {
                onError(e.message ?: "读取文件失败")
            }
        }
    }

    fun startSmartListen(
        bookId: String,
        targetChapterId: String? = null,
        onPlayNow: () -> Unit = {},
        onNeedModelConfig: () -> Unit = {},
    ) {
        val item = _uiState.value.books.firstOrNull { it.book.bookId == bookId } ?: return
        val target = when {
            targetChapterId != null -> item.chapters.firstOrNull { it.chapterId == targetChapterId }
            item.book.lastListenedChapterId != null -> item.chapters.firstOrNull { it.chapterId == item.book.lastListenedChapterId }
            else -> item.chapters.firstOrNull()
        } ?: item.chapters.firstOrNull() ?: return

        if (target.state == "DONE" && app.storage.isPlayableAudioFile(target.audioPath)) {
            pendingAutoPlay = null
            if (playBookChapter(bookId, target.chapterId)) {
                onPlayNow()
            }
            return
        }

        val narrationMode = runCatching { NarrationMode.valueOf(item.book.narrationMode) }
            .getOrDefault(NarrationMode.MULTI_ROLE)
        if (!checkModelsConfiguredFor(narrationMode, GenerationRunMode.FULL)) {
            onNeedModelConfig()
            return
        }

        val startIdx = item.chapters.indexOfFirst { it.chapterId == target.chapterId }.coerceAtLeast(0)
        val batch = item.chapters
            .drop(startIdx)
            .filter { it.state != "DONE" && it.state != "EXCLUDED" }
            .take(5)
            .map { it.chapterId }
            .ifEmpty { listOf(target.chapterId) }

        pendingAutoPlay = bookId to target.chapterId
        startCustomGeneration(
            bookId = bookId,
            chapterIds = batch,
            mode = GenerationRunMode.FULL,
            forceReparse = false,
            onStarted = {
                showToast("正在准备第 ${target.orderIndex} 章，完成后自动播放")
            },
            onNeedModelConfig = onNeedModelConfig,
        )
    }

    private fun checkModelsConfiguredFor(narrationMode: NarrationMode, runMode: GenerationRunMode): Boolean {
        val st = _uiState.value
        val needsLlm = narrationMode == NarrationMode.MULTI_ROLE && runMode != GenerationRunMode.RENDER_ONLY
        val needsTts = runMode != GenerationRunMode.PARSE_ONLY
        if (needsLlm && !st.hasReadyLlm) {
            showToast("请先在「模型管理」中配置语言模型（LLM）API 密钥")
            return false
        }
        if (needsTts && !st.hasReadyTts) {
            showToast("请先在「模型管理」中配置语音模型（TTS）API 密钥")
            return false
        }
        return true
    }

    fun updateBookNarrationMode(bookId: String, mode: NarrationMode) {
        val item = _uiState.value.books.firstOrNull { it.book.bookId == bookId } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            app.database.bookDao().upsertBook(
                item.book.copy(
                    narrationMode = mode.name,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            withContext(Dispatchers.Main) {
                showToast(if (mode == NarrationMode.MULTI_ROLE) "已切换为多角色演绎" else "已切换为单人朗读")
            }
        }
    }

    fun importTxtUri(
        context: Context,
        uri: Uri,
        charsetOption: TxtCharsetOption = TxtCharsetOption.AUTO,
        onImported: () -> Unit,
        onError: (String, Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val name = resolveFileName(context, uri) ?: "novel.txt"
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("无法读取所选文件")
                    stream.use { input ->
                        TxtImportEngine.importFromStream(input, name, ownerId, app.storage, charsetOption)
                    }
                }
                val defaultVoice = _uiState.value.activeVoicePack.defaultNarrator()
                val cover = CoverGenerator.pickCover(result.suggestedTitle, 0)
                val defaultMode = runCatching {
                    NarrationMode.valueOf(_uiState.value.prefs.defaultNarrationMode)
                }.getOrDefault(NarrationMode.MULTI_ROLE)
                _uiState.update {
                    it.copy(
                        draftImport = DraftImportState(
                            imported = result,
                            title = result.suggestedTitle,
                            cover = cover,
                            selectedIndices = result.chapters.map { ch -> ch.orderIndex }.toSet(),
                            narrationMode = defaultMode,
                            narratorVoiceId = defaultVoice?.providerVoiceId.orEmpty(),
                            narratorVoiceName = defaultVoice?.name ?: "自动选择",
                        ),
                    )
                }
                onImported()
            } catch (e: sondy.fasite.bluebridge.data.importer.TxtImportException) {
                onError(e.message ?: "导入失败", e.isEncodingFailure)
            } catch (e: Exception) {
                onError(e.message ?: "读取文件失败", false)
            }
        }
    }

    fun autoSplitDraftChapters() {
        val draft = _uiState.value.draftImport ?: return
        viewModelScope.launch {
            val split = withContext(Dispatchers.IO) {
                TxtImportEngine.autoSplitByParagraphs(File(draft.imported.sourcePath))
            }
            val updatedImported = draft.imported.copy(chapters = split, needsManualSplitHint = false)
            _uiState.update {
                it.copy(
                    draftImport = draft.copy(
                        imported = updatedImported,
                        selectedIndices = split.map { ch -> ch.orderIndex }.toSet(),
                    ),
                )
            }
            showToast("已自动分为 ${split.size} 章")
        }
    }

    fun updateDraftTitle(title: String) {
        _uiState.update { it.copy(draftImport = it.draftImport?.copy(title = title.take(30))) }
    }

    fun updateDraftSelection(indices: Set<Int>) {
        _uiState.update { it.copy(draftImport = it.draftImport?.copy(selectedIndices = indices)) }
    }

    fun updateDraftNarrationMode(mode: NarrationMode) {
        _uiState.update { it.copy(draftImport = it.draftImport?.copy(narrationMode = mode)) }
    }

    fun updateDraftNarratorVoice(voiceId: String, voiceName: String) {
        val resolved = _uiState.value.voices.firstOrNull { it.id == voiceId || it.providerVoiceId == voiceId }
            ?.providerVoiceId
            ?: voiceId
        _uiState.update {
            it.copy(draftImport = it.draftImport?.copy(narratorVoiceId = resolved, narratorVoiceName = voiceName))
        }
    }

    fun randomizeDraftCover() {
        val draft = _uiState.value.draftImport ?: return
        val next = CoverGenerator.randomize(draft.title.ifBlank { draft.imported.bookId }, draft.cover)
        _uiState.update { it.copy(draftImport = draft.copy(cover = next)) }
    }

    fun startCoverCrop(uri: Uri, targetBookId: String?) {
        _uiState.update { it.copy(pendingCoverCrop = PendingCoverCropState(sourceUri = uri, targetBookId = targetBookId)) }
    }

    fun cancelCoverCrop() {
        _uiState.update { it.copy(pendingCoverCrop = null) }
    }

    suspend fun decodeCoverCropBitmap(context: Context, uri: Uri): android.graphics.Bitmap =
        app.storage.decodeCoverSourceBitmap(context, uri, maxDimension = 1600)

    fun applyCroppedCover(
        sourceBitmap: android.graphics.Bitmap,
        leftFrac: Float,
        topFrac: Float,
        widthFrac: Float,
        heightFrac: Float,
        onDone: () -> Unit,
    ) {
        val pending = _uiState.value.pendingCoverCrop ?: return
        viewModelScope.launch {
            val targetId = pending.targetBookId ?: _uiState.value.draftImport?.imported?.bookId
            if (targetId.isNullOrBlank()) {
                _uiState.update { it.copy(pendingCoverCrop = null) }
                onDone()
                return@launch
            }
            runCatching {
                app.storage.saveCroppedCoverBitmap(
                    ownerId = ownerId,
                    bookId = targetId,
                    source = sourceBitmap,
                    leftFrac = leftFrac,
                    topFrac = topFrac,
                    widthFrac = widthFrac,
                    heightFrac = heightFrac,
                )
            }.onSuccess { file ->
                if (pending.targetBookId == null) {
                    _uiState.update { st ->
                        val draft = st.draftImport
                        st.copy(
                            pendingCoverCrop = null,
                            draftImport = draft?.copy(cover = draft.cover.copy(imagePath = file.absolutePath)),
                        )
                    }
                } else {
                    val book = _uiState.value.books.firstOrNull { it.book.bookId == pending.targetBookId }?.book
                    if (book != null) {
                        withContext(Dispatchers.IO) {
                            app.database.bookDao().updateCover(
                                pending.targetBookId,
                                ownerId,
                                book.coverPalette,
                                book.coverLayout,
                                book.coverSalt,
                                file.absolutePath,
                                System.currentTimeMillis(),
                            )
                        }
                    }
                    _uiState.update { it.copy(pendingCoverCrop = null) }
                }
                showToast("封面已更新")
                onDone()
            }.onFailure { err ->
                _uiState.update { it.copy(pendingCoverCrop = null) }
                showToast(err.message ?: "保存封面失败")
                onDone()
            }
        }
    }

    fun confirmCreateBook(
        onSavedAndQueued: (String) -> Unit,
        onSavedEngineDisabled: (String, String) -> Unit,
    ) {
        val draft = _uiState.value.draftImport ?: return
        if (draft.selectedIndices.isEmpty()) {
            showToast("请至少选择 1 个章节")
            return
        }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val bookId = draft.imported.bookId
            val cleanTitle = draft.title.trim().ifBlank { "未命名作品" }

            val bookEntity = BookEntity(
                bookId = bookId,
                ownerId = ownerId,
                title = cleanTitle,
                sourcePath = draft.imported.sourcePath,
                sourceSha256 = draft.imported.sourceSha256,
                charCount = draft.imported.totalChars,
                coverPalette = draft.cover.paletteId,
                coverLayout = draft.cover.layoutId,
                coverSalt = draft.cover.salt,
                coverImagePath = draft.cover.imagePath,
                narrationMode = draft.narrationMode.name,
                narratorVoiceId = draft.narratorVoiceId,
                narratorVoiceName = draft.narratorVoiceName,
                createdAt = now,
                updatedAt = now,
            )
            val chapters = draft.imported.chapters.map { ch ->
                val selected = ch.orderIndex in draft.selectedIndices
                ChapterEntity(
                    chapterId = "${bookId}_ch_${ch.orderIndex}",
                    bookId = bookId,
                    orderIndex = ch.orderIndex,
                    title = ch.title,
                    sourceStartOffset = ch.startCharOffset,
                    sourceEndOffset = ch.endCharOffset,
                    charCount = ch.charCount,
                    state = if (selected) "PENDING" else "EXCLUDED",
                    engineType = app.generationEngine.engineType.name,
                )
            }
            withContext(Dispatchers.IO) {
                app.database.upsertBookWithChapters(bookEntity, chapters)
            }

            _uiState.update { it.copy(draftImport = null) }

            if (!checkModelsConfiguredFor(draft.narrationMode, GenerationRunMode.FULL)) {
                onSavedEngineDisabled(bookId, "作品已导入至本地书库。请先在「模型管理」中配置 API 密钥后开始生成。")
                return@launch
            }

            val llm = _uiState.value.selectedLlmProfile
            val tts = _uiState.value.selectedTtsProfile
            val selectedChapterIds = chapters.filter { it.state == "PENDING" }.map { ChapterId(it.chapterId) }
            val request = GenerationRequest(
                bookId = bookId,
                ownerId = ownerId,
                chapterIds = selectedChapterIds,
                narrationMode = draft.narrationMode,
                llmProfileRef = ModelProfileRef(
                    profileId = llm?.profileId.orEmpty(),
                    displayName = llm?.name ?: "LLM",
                ),
                ttsProfileRef = ModelProfileRef(
                    profileId = tts?.profileId.orEmpty(),
                    displayName = tts?.name ?: "TTS",
                ),
                voicePolicyRef = _uiState.value.activeVoicePackId,
                configRevision = 1,
            )

            runCatching {
                app.generationEngine.enqueue(request)
            }.onSuccess {
                showToast("已开始后台生成")
                onSavedAndQueued(bookId)
            }.onFailure { err ->
                val msg = err.message ?: "作品已保存至本地书库"
                onSavedEngineDisabled(bookId, msg)
            }
        }
    }

    fun startCustomGeneration(
        bookId: String,
        chapterIds: List<String>,
        mode: GenerationRunMode = GenerationRunMode.FULL,
        forceReparse: Boolean = false,
        onStarted: () -> Unit = {},
        onNeedModelConfig: () -> Unit = {},
    ) {
        val item = _uiState.value.books.firstOrNull { it.book.bookId == bookId } ?: return
        if (chapterIds.isEmpty()) {
            showToast("请至少选择一个章节")
            return
        }
        val narrationMode = runCatching { NarrationMode.valueOf(item.book.narrationMode) }
            .getOrDefault(NarrationMode.MULTI_ROLE)
        if (!checkModelsConfiguredFor(narrationMode, mode)) {
            onNeedModelConfig()
            return
        }
        viewModelScope.launch {
            val llm = _uiState.value.selectedLlmProfile
            val tts = _uiState.value.selectedTtsProfile
            val request = GenerationRequest(
                bookId = bookId,
                ownerId = ownerId,
                chapterIds = chapterIds.map(::ChapterId),
                narrationMode = narrationMode,
                llmProfileRef = ModelProfileRef(
                    profileId = llm?.profileId.orEmpty(),
                    displayName = llm?.name ?: "LLM",
                ),
                ttsProfileRef = ModelProfileRef(
                    profileId = tts?.profileId.orEmpty(),
                    displayName = tts?.name ?: "TTS",
                ),
                voicePolicyRef = _uiState.value.activeVoicePackId,
                configRevision = 1,
            )
            runCatching {
                val realEngine = app.generationEngine as? RealGenerationEngine
                if (realEngine != null) {
                    realEngine.enqueueWithMode(request, mode = mode, forceReparse = forceReparse)
                } else {
                    app.generationEngine.enqueue(request)
                }
            }.onSuccess {
                showToast("已开始制作 ${chapterIds.size} 章")
                onStarted()
            }.onFailure { err ->
                showToast(err.message ?: "暂时无法开始处理")
            }
        }
    }

    // --- Transparent Chapter Workbench ---

    fun openChapterWorkbench(bookId: String, chapterId: String) {
        val realEngine = app.generationEngine as? RealGenerationEngine ?: return
        _uiState.update { it.copy(workbenchLoading = true) }
        viewModelScope.launch {
            val loaded = runCatching { realEngine.loadChapterWorkbench(ownerId, bookId, chapterId) }.getOrNull()
            _uiState.update { it.copy(chapterWorkbench = loaded, workbenchLoading = false) }
        }
    }

    private fun refreshChapterWorkbenchSilently(bookId: String, chapterId: String) {
        val realEngine = app.generationEngine as? RealGenerationEngine ?: return
        viewModelScope.launch {
            val loaded = runCatching { realEngine.loadChapterWorkbench(ownerId, bookId, chapterId) }.getOrNull()
            if (loaded != null && _uiState.value.chapterWorkbench?.chapterId == chapterId) {
                _uiState.update { it.copy(chapterWorkbench = loaded) }
            }
        }
    }

    fun closeChapterWorkbench() {
        app.audioPlayer.stopVoicePreview()
        _uiState.update { it.copy(chapterWorkbench = null, workbenchLoading = false, auditioningSegmentId = null) }
    }

    fun updateWorkbenchSegment(
        bookId: String,
        chapterId: String,
        segmentId: String,
        speakerId: String,
        emotion: String,
        newText: String?,
    ) {
        val realEngine = app.generationEngine as? RealGenerationEngine ?: return
        viewModelScope.launch {
            runCatching {
                realEngine.updateSegmentAssignment(ownerId, bookId, chapterId, segmentId, speakerId, emotion, newText)
            }.onSuccess { updated ->
                if (updated != null) {
                    _uiState.update { it.copy(chapterWorkbench = updated) }
                    showToast("已保存修改")
                }
            }.onFailure { err ->
                showToast(err.message ?: "保存台词分配失败")
            }
        }
    }

    fun addCharacterAndAssignSegment(
        bookId: String,
        chapterId: String,
        segmentId: String,
        name: String,
        voiceCategory: String,
        emotion: String,
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            showToast("角色名不能为空")
            return
        }
        val realEngine = app.generationEngine as? RealGenerationEngine ?: return
        viewModelScope.launch {
            runCatching {
                val created = realEngine.addBookCharacter(bookId, cleanName, voiceCategory)
                realEngine.updateSegmentAssignment(ownerId, bookId, chapterId, segmentId, created.stableId, emotion, null)
            }.onSuccess { updated ->
                if (updated != null) {
                    _uiState.update { it.copy(chapterWorkbench = updated) }
                    showToast("已新建角色「$cleanName」并完成分配")
                }
            }.onFailure { err ->
                showToast(err.message ?: "新建角色失败")
            }
        }
    }

    fun auditionWorkbenchSegment(
        bookId: String,
        chapterId: String,
        segmentId: String,
        forceRegen: Boolean = false,
    ) {
        val realEngine = app.generationEngine as? RealGenerationEngine ?: return
        val playKey = "seg::$chapterId::$segmentId"
        if (!forceRegen && app.audioPlayer.auditionVoiceId.value == playKey) {
            app.audioPlayer.stopVoicePreview()
            return
        }
        _uiState.update { it.copy(auditioningSegmentId = segmentId) }
        viewModelScope.launch {
            val res = realEngine.auditionSegment(ownerId, bookId, chapterId, segmentId, forceRegen)
            _uiState.update { it.copy(auditioningSegmentId = null) }
            res.onSuccess { audioFile ->
                refreshChapterWorkbenchSilently(bookId, chapterId)
                val ok = app.audioPlayer.playLocalSnippet(playKey, audioFile)
                if (!ok) showToast("试听音频播放失败")
            }.onFailure { err ->
                showToast(err.message ?: "逐句试听合成失败")
            }
        }
    }

    fun playWorkbenchCachedSegments(bookId: String, chapterId: String, startSegmentId: String? = null) {
        val wb = _uiState.value.chapterWorkbench ?: return
        val cached = wb.segments.mapNotNull { seg ->
            seg.cachedAudioPath?.let { path -> ("seg::$chapterId::${seg.segmentId}") to File(path) }
        }
        if (cached.isEmpty()) {
            showToast("当前还没有已合成的片段音频，点击单句播放按钮可即时逐句试听")
            return
        }
        val startIdx = if (startSegmentId != null) {
            cached.indexOfFirst { it.first == "seg::$chapterId::$startSegmentId" }.coerceAtLeast(0)
        } else {
            0
        }
        app.audioPlayer.playLocalSnippetQueue(cached, startIdx)
    }

    fun pauseTask(taskId: String) {
        viewModelScope.launch { app.generationEngine.pause(TaskId(taskId)) }
    }

    fun resumeTask(taskId: String) {
        viewModelScope.launch { app.generationEngine.resume(TaskId(taskId)) }
    }

    fun retryChapter(taskId: String, chapterId: String) {
        viewModelScope.launch {
            runCatching { app.generationEngine.retryFailedChapter(TaskId(taskId), ChapterId(chapterId)) }
                .onFailure { showToast(it.message ?: "暂不支持重试") }
        }
    }

    fun cancelTask(taskId: String) {
        viewModelScope.launch { app.generationEngine.cancel(TaskId(taskId)) }
    }

    // --- Book Operations & Local Audio ---

    fun renameBook(bookId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) {
            showToast("书名不能为空")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            app.database.bookDao().updateTitle(bookId, ownerId, clean.take(30), System.currentTimeMillis())
        }
    }

    fun reorderLibraryBooks(orderedBookIds: List<String>) {
        if (orderedBookIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            app.database.updateBookSortOrders(ownerId, orderedBookIds)
        }
    }

    fun randomizeBookCover(bookId: String) {
        val book = _uiState.value.books.firstOrNull { it.book.bookId == bookId }?.book ?: return
        val next = CoverGenerator.randomize(book.title, CoverSpec(book.coverPalette, book.coverLayout, book.coverSalt, null))
        viewModelScope.launch(Dispatchers.IO) {
            app.database.bookDao().updateCover(bookId, ownerId, next.paletteId, next.layoutId, next.salt, null, System.currentTimeMillis())
        }
    }

    fun deleteBook(bookId: String) {
        val target = _uiState.value.books.firstOrNull { it.book.bookId == bookId } ?: return
        if (playerState.value.bookId == bookId) {
            app.audioPlayer.stopAndClear()
        }
        viewModelScope.launch(Dispatchers.IO) {
            app.storage.deleteBookFiles(
                ownerId = ownerId,
                bookId = bookId,
                sourcePath = target.book.sourcePath,
                coverPath = target.book.coverImagePath,
                audioPaths = target.chapters.map { it.audioPath },
            )
            app.database.bookDao().deleteBook(bookId, ownerId)
            showToast("已删除作品")
        }
    }

    fun deleteAllBooks() {
        app.audioPlayer.stopAndClear()
        viewModelScope.launch(Dispatchers.IO) {
            app.database.bookDao().deleteAllBooks(ownerId)
            app.database.taskDao().deleteAllTasks(ownerId)
            app.database.playbackStateDao().clearPlaybackState(ownerId)
            app.storage.deleteAllForOwner(ownerId)
            showToast("已删除所有本地作品")
        }
    }

    fun clearLocalCache() {
        viewModelScope.launch(Dispatchers.IO) {
            val freed = app.storage.clearCacheForOwner(ownerId)
            showToast(if (freed > 0L) "已清理 ${LocalStorageManager.formatBytes(freed)}" else "没有可清理的缓存")
        }
    }

    fun playBookChapter(bookId: String, chapterId: String? = null): Boolean {
        val item = _uiState.value.books.firstOrNull { it.book.bookId == bookId } ?: return false
        val targetId = chapterId
            ?: item.book.lastListenedChapterId?.takeIf { id -> item.chapters.any { it.chapterId == id && it.state == "DONE" } }
            ?: item.chapters.firstOrNull { it.state == "DONE" }?.chapterId
            ?: run {
                showToast("该作品暂无可播放的本地音频")
                return false
            }
        val startPos = if (targetId == item.book.lastListenedChapterId) item.book.lastListenedPositionMs else 0L
        val ok = app.audioPlayer.playChapter(ownerId, item.book, item.chapters, targetId, startPos)
        if (!ok) {
            showToast("音频文件缺失或不可读，无法播放")
        }
        return ok
    }

    fun exportBookAudioToUri(
        context: Context,
        bookId: String,
        format: BookExportFormat,
        destUri: Uri,
        onDone: (Boolean, String) -> Unit,
    ) {
        val item = _uiState.value.books.firstOrNull { it.book.bookId == bookId }
        if (item == null) {
            onDone(false, "作品不存在")
            return
        }
        val chapters = item.chapters
            .filter { it.state == "DONE" && !it.audioPath.isNullOrBlank() }
            .sortedBy { it.orderIndex }
            .map { ExportChapterInput(title = it.title, audioFile = File(it.audioPath!!)) }
        if (chapters.isEmpty()) {
            onDone(false, "没有可导出的已完成章节音频")
            return
        }
        showToast("正在导出 ${format.extension.uppercase()}，请稍候…")
        viewModelScope.launch {
            runCatching {
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                    AndroidBookExporter.exportToStream(
                        bookTitle = item.book.title,
                        author = item.book.author,
                        chapters = chapters,
                        format = format,
                        workDir = app.storage.audioWorkDir(ownerId, bookId),
                        destination = out,
                    )
                } ?: throw IllegalStateException("无法写入目标导出文件")
            }.onSuccess { count ->
                val fmtLabel = if (format == BookExportFormat.M4B) "M4B 有声书" else "MP3 音频"
                onDone(true, "已导出 $count 章 $fmtLabel")
            }.onFailure { err ->
                onDone(false, err.message ?: "导出失败")
            }
        }
    }

    // --- Roles & Voices ---

    fun observeRolesForBook(bookId: String): Flow<List<RoleBindingEntity>> =
        app.database.roleBindingDao().observeRoles(bookId)

    fun assignNarratorVoice(bookId: String, voice: VoicePackEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            val resolvedVoiceId = voice.providerVoiceId.ifBlank { voice.id }
            app.database.bookDao().updateNarratorVoice(bookId, ownerId, resolvedVoiceId, voice.name, System.currentTimeMillis())
            app.database.chapterArtifactDao().invalidateUnfinishedPlans(bookId, System.currentTimeMillis())
            showToast("旁白音色已更换为 ${voice.name}（仅对未完成章节生效）")
        }
    }

    fun assignRoleVoice(bookId: String, bindingId: String, roleName: String, voice: VoicePackEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            val resolvedVoiceId = voice.providerVoiceId.ifBlank { voice.id }
            val categoryOrId = voice.category.ifBlank { resolvedVoiceId }
            val meta = "手动指定 · " + voice.tags.joinToString(" · ").ifBlank { voice.ageGroup }
            val realEngine = app.generationEngine as? RealGenerationEngine
            if (realEngine != null) {
                realEngine.overrideRoleVoice(
                    bookId = bookId,
                    bindingId = bindingId,
                    voiceCategoryOrId = categoryOrId,
                    providerVoiceId = resolvedVoiceId,
                    voiceName = voice.name,
                    voiceMeta = meta,
                )
            } else {
                app.database.roleBindingDao().updateRoleVoice(bindingId, resolvedVoiceId, voice.name, meta)
            }
            showToast("已为「$roleName」更换为 ${voice.name}（仅对未完成章节生效）")
        }
    }

    fun toggleVoiceAudition(voice: VoicePackEntry) {
        val playKey = voice.id
        if (app.audioPlayer.auditionVoiceId.value == playKey) {
            app.audioPlayer.stopVoicePreview()
            return
        }
        val url = voice.previewUrl
        if (!url.isNullOrBlank()) {
            app.audioPlayer.toggleVoicePreview(playKey, url)
            return
        }
        // Fallback: live TTS synthesis audition using the user's configured TTS model
        val realEngine = app.generationEngine as? RealGenerationEngine
        if (realEngine == null || !_uiState.value.hasReadyTts) {
            showToast("该音色未提供在线试听链接；配置语音模型后可即时合成试听")
            return
        }
        _uiState.update { it.copy(auditioningCustomVoiceId = voice.id) }
        viewModelScope.launch {
            val res = realEngine.synthesizeVoiceSample(
                ownerId = ownerId,
                providerVoiceId = voice.providerVoiceId,
                voiceCategory = voice.category,
            )
            _uiState.update { it.copy(auditioningCustomVoiceId = null) }
            res.onSuccess { audioFile ->
                val ok = app.audioPlayer.playLocalSnippet(playKey, audioFile)
                if (!ok) showToast("试听音频播放失败")
            }.onFailure { err ->
                showToast(err.message ?: "即时试听合成失败")
            }
        }
    }

    fun stopVoiceAudition() {
        app.audioPlayer.stopVoicePreview()
    }

    // --- Open Model Management (Zero Restrictions) ---

    fun selectModelProfile(kind: String, profileId: String) {
        val target = _uiState.value.modelProfiles.firstOrNull { it.profileId == profileId } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            app.database.modelProfileDao().selectProfile(ownerId, kind, profileId)
            showToast("已切换到「${target.name}」")
        }
    }

    fun saveCustomModelProfile(
        existingId: String?,
        kind: String,
        name: String,
        baseUrl: String,
        modelName: String,
        adapter: String,
        newApiKey: String?,
        tested: Boolean,
        testMessage: String,
        onDone: () -> Unit,
    ) {
        viewModelScope.launch {
            val id = existingId ?: "${kind.lowercase()}_${UUID.randomUUID().toString().take(10)}"
            val existingHasKey = app.modelKeyStore.hasApiKey(id)
            if (!newApiKey.isNullOrBlank()) {
                app.modelKeyStore.saveApiKey(id, newApiKey)
            }
            val entity = ModelProfileEntity(
                profileId = id,
                ownerId = ownerId,
                kind = kind,
                name = name.trim(),
                baseUrl = baseUrl.trim(),
                modelName = modelName.trim(),
                adapter = adapter,
                isBuiltin = false,
                hasApiKey = !newApiKey.isNullOrBlank() || existingHasKey,
                tested = tested,
                lastTestMessage = testMessage,
                selected = true,
                createdAt = System.currentTimeMillis(),
            )
            withContext(Dispatchers.IO) {
                app.database.modelProfileDao().upsertProfile(entity)
                app.database.modelProfileDao().selectProfile(ownerId, kind, id)
            }
            showToast(if (existingId == null) "配置已添加并设为当前使用" else "配置已更新")
            onDone()
        }
    }

    fun deleteCustomModelProfile(profileId: String, kind: String) {
        viewModelScope.launch(Dispatchers.IO) {
            app.modelKeyStore.deleteApiKey(profileId)
            app.database.modelProfileDao().deleteProfile(profileId, ownerId)
            val next = app.database.modelProfileDao().getProfilesByKind(ownerId, kind).firstOrNull()
            if (next != null) {
                app.database.modelProfileDao().selectProfile(ownerId, kind, next.profileId)
            }
            showToast("配置已删除")
        }
    }

    fun testCustomModelConnection(
        existingId: String?,
        kind: CustomModelKind,
        baseUrl: String,
        modelName: String,
        adapter: String,
        inputApiKey: String?,
        onResult: (ModelTestResult) -> Unit,
    ) {
        viewModelScope.launch {
            val effectiveKey = inputApiKey?.takeIf { it.isNotBlank() }
                ?: existingId?.let { app.modelKeyStore.readApiKey(it) }
            val result = app.modelTester.testConnection(
                kind = kind,
                baseUrl = baseUrl,
                modelName = modelName,
                adapter = adapter,
                apiKey = effectiveKey,
            )
            onResult(result)
        }
    }

    // --- Preferences & Debug Helpers ---

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            app.prefsStore.setThemeMode(mode)
            showToast("外观：${mode.label}")
        }
    }

    fun setLibraryViewMode(mode: LibraryViewMode) {
        viewModelScope.launch { app.prefsStore.setLibraryViewMode(mode) }
    }

    fun setDefaultNarrationMode(mode: NarrationMode) {
        viewModelScope.launch {
            app.prefsStore.setDefaultNarrationMode(mode.name)
            showToast(if (mode == NarrationMode.MULTI_ROLE) "默认模式：多角色演绎" else "默认模式：单人朗读")
        }
    }

    fun setAutoPlayOnReady(enabled: Boolean) {
        viewModelScope.launch {
            app.prefsStore.setAutoPlayOnReady(enabled)
        }
    }

    fun setDefaultPlaybackSpeed(speed: Float) {
        viewModelScope.launch {
            app.prefsStore.setPlaybackSpeed(speed)
            app.audioPlayer.setSpeed(speed)
        }
    }

    fun createDebugSampleBook(onCreated: (String) -> Unit) {
        if (!BuildConfig.ENABLE_DEBUG_TOOLS) return
        viewModelScope.launch {
            val bookId = EngineBindings.createDebugSampleNovel(ownerId, app.database, app.storage)
            if (bookId != null) {
                showToast("已载入调试测试样本（Engine=MOCK）")
                onCreated(bookId)
            }
        }
    }

    fun showToast(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun resolveFileName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment

    class Factory(private val app: SondyApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = SondyAppViewModel(app) as T
    }
}
