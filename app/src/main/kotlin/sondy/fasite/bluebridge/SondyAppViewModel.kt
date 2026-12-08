package sondy.fasite.bluebridge

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sondy.fasite.bluebridge.data.cover.CoverGenerator
import sondy.fasite.bluebridge.data.cover.CoverSpec
import sondy.fasite.bluebridge.data.db.*
import sondy.fasite.bluebridge.data.importer.ImportedTxtResult
import sondy.fasite.bluebridge.data.importer.ParsedChapter
import sondy.fasite.bluebridge.data.importer.TxtCharsetOption
import sondy.fasite.bluebridge.data.importer.TxtImportEngine
import sondy.fasite.bluebridge.data.prefs.AppPreferences
import sondy.fasite.bluebridge.data.prefs.LibraryViewMode
import sondy.fasite.bluebridge.data.prefs.ThemeMode
import sondy.fasite.bluebridge.data.security.PendingOAuthState
import sondy.fasite.bluebridge.data.storage.LocalStorageManager
import sondy.fasite.bluebridge.data.storage.StorageStats
import sondy.fasite.bluebridge.engine.*
import sondy.fasite.bluebridge.network.*
import sondy.fasite.bluebridge.network.dto.*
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

data class CheckoutSessionState(
    val action: SubscriptionActionType,
    val targetPlan: PlanId,
    val quote: QuoteDto? = null,
    val order: OrderDto? = null,
    val orderIdempotencyKey: String = UUID.randomUUID().toString(),
    val payIdempotencyKey: String = UUID.randomUUID().toString(),
    val loadingQuote: Boolean = false,
    val submittingPayment: Boolean = false,
    val refreshingOrder: Boolean = false,
    val quoteNeedsRefresh: Boolean = false,
    val errorMessage: String? = null,
)

data class SondyUiState(
    val isBooting: Boolean = true,
    val isSignedIn: Boolean = false,
    val isOffline: Boolean = false,
    val accountBanned: Boolean = false,
    val authBusy: Boolean = false,
    val awaitingBrowserOAuth: Boolean = false,
    val authError: String? = null,
    val authSuccessWelcomeName: String? = null,
    val pendingOAuthUrl: String? = null,
    val user: UserDto? = null,
    val meta: MetaDto? = null,
    val appConfig: AppConfigDto? = null,
    val availableUpdate: AppUpdateInfo? = null,
    val updateDialogDismissed: Boolean = false,
    val announcements: List<AnnouncementDto> = emptyList(),
    val subscription: SubscriptionDto? = null,
    val plans: List<PlanOfferDto> = emptyList(),
    val quota: QuotaDto? = null,
    val quotaStale: Boolean = false,
    val voices: List<VoiceDto> = emptyList(),
    val voicesNextCursor: String? = null,
    val loadingMoreVoices: Boolean = false,
    val orders: List<OrderDto> = emptyList(),
    val ordersNextCursor: String? = null,
    val books: List<BookWithChapters> = emptyList(),
    val chapterArtifacts: Map<String, ChapterArtifactEntity> = emptyMap(),
    val chapterWorkbench: ChapterWorkbenchData? = null,
    val workbenchLoading: Boolean = false,
    val auditioningSegmentId: String? = null,
    val modelProfiles: List<ModelProfileEntity> = emptyList(),
    val storageStats: StorageStats = StorageStats(0, 0, 0, 0),
    val draftImport: DraftImportState? = null,
    val pendingCoverCrop: PendingCoverCropState? = null,
    val checkout: CheckoutSessionState? = null,
    val prefs: AppPreferences = AppPreferences(),
    val toastMessage: String? = null,
) {
    val activeOwnerId: String get() = user?.userId ?: ""

    val isAccountBanned: Boolean
        get() = accountBanned || user?.parsedStatus == UserStatus.BANNED

    val commerceEnabled: Boolean
        get() = (appConfig?.featureBool("commerceEnabled", meta?.features?.commerceEnabled ?: false)
            ?: meta?.features?.commerceEnabled
            ?: false) &&
            !(appConfig?.maintenance?.purchase ?: false) &&
            !(appConfig?.maintenance?.global ?: false) &&
            !isAccountBanned

    val builtinGenerationEnabled: Boolean
        get() = (appConfig?.featureBool("builtinGenerationEnabled", meta?.features?.builtinGenerationEnabled ?: false)
            ?: meta?.features?.builtinGenerationEnabled
            ?: false) &&
            !(appConfig?.maintenance?.global ?: false)

    val canCustomModels: Boolean
        get() = subscription?.entitlements?.canUseCustomModels == true

    val activeTaskBooks: List<BookWithChapters>
        get() = books.filter { b ->
            val st = b.latestTask?.taskState
            st == TaskState.QUEUED.name || st == TaskState.RUNNING.name ||
                st == TaskState.PAUSED.name || st == TaskState.WAITING_QUOTA.name ||
                st == TaskState.WAITING_NETWORK.name || st == TaskState.FAILED.name
        }

    val activeTaskBook: BookWithChapters?
        get() = activeTaskBooks.firstOrNull()

    /**
     * Custom-ordered books for the Library screen only.
     * Newly imported books (sortOrder == 0) appear first by recency, followed by manually arranged books (sortOrder > 0).
     * HomeScreen continues to use `books` (ordered strictly by `updatedAt DESC`), keeping Home independent.
     */
    val libraryBooks: List<BookWithChapters>
        get() = books.sortedWith(
            compareBy<BookWithChapters> { if (it.book.sortOrder > 0) 1 else 0 }
                .thenBy { it.book.sortOrder }
                .thenByDescending { it.book.updatedAt },
        )

    val exhaustedQuotaWindows: List<QuotaWindowDto>
        get() = quota?.windows?.filter { it.blocked || it.remainingIntPercent <= 0 }.orEmpty()

    val lowQuotaWindows: List<QuotaWindowDto>
        get() = quota?.windows?.filter { !it.blocked && it.remainingIntPercent in 1..20 }.orEmpty()

    val pendingPopupAnnouncement: AnnouncementDto?
        get() {
            val currentPlan = subscription?.parsedPlan ?: PlanId.FREE
            return announcements.firstOrNull { ann ->
                ann.id.isNotBlank() &&
                    ann.id !in prefs.seenAnnouncementIds &&
                    (ann.appliesToAll() || ann.targetPlanIds().isEmpty() || currentPlan in ann.targetPlanIds())
            }
        }
}

private data class QuadLocalState(
    val books: List<BookWithChapters>,
    val profiles: List<ModelProfileEntity>,
    val stats: StorageStats,
    val artifacts: Map<String, ChapterArtifactEntity>,
)

class SondyAppViewModel(private val app: SondyApplication) : ViewModel() {

    private val _uiState = MutableStateFlow(SondyUiState())
    val uiState: StateFlow<SondyUiState> = _uiState.asStateFlow()

    val playerState = app.audioPlayer.state
    val auditionVoiceId = app.audioPlayer.auditionVoiceId
    val chapterLiveProgress: StateFlow<Map<String, ChapterLiveProgress>> =
        (app.generationEngine as? RealGenerationEngine)?.chapterLiveProgress
            ?: MutableStateFlow(emptyMap())
    val serverClock: ServerClock get() = app.apiClient.serverClock

    private var ownerDataJob: kotlinx.coroutines.Job? = null
    @Volatile
    private var appLinkExchangeInFlight: Boolean = false
    private var lastForegroundSyncMs: Long = 0L
    @Volatile
    private var pendingAutoPlay: Pair<String, String>? = null

    init {
        app.audioPlayer.connect()
        observePreferences()
        observeSessionInvalidation()
        observeLiveQuotaUpdates()
        bootstrapSession()
    }

    private fun observeLiveQuotaUpdates() {
        viewModelScope.launch {
            app.quotaUpdateEvents.collect { freshQuota ->
                app.sessionStore.saveCachedQuota(freshQuota)
                _uiState.update { it.copy(quota = freshQuota, quotaStale = false) }
            }
        }
    }

    private fun observeSessionInvalidation() {
        viewModelScope.launch {
            app.sessionInvalidatedEvents.collect {
                if (_uiState.value.isSignedIn) {
                    (app.generationEngine as? RealGenerationEngine)?.clearSensitiveMemoryOnLogout()
                    app.audioPlayer.stopAndClear()
                    ownerDataJob?.cancel()
                    _uiState.update {
                        it.copy(
                            isSignedIn = false,
                            authBusy = false,
                            awaitingBrowserOAuth = false,
                            authError = "登录会话已过期或已在其他设备失效，请重新登录",
                        )
                    }
                }
            }
        }
    }

    private fun observePreferences() {
        viewModelScope.launch {
            app.prefsStore.preferences.collect { p ->
                _uiState.update { it.copy(prefs = p) }
            }
        }
    }

    private fun bootstrapSession() {
        viewModelScope.launch {
            val tokens = app.sessionStore.readTokens()
            val cachedUser = app.sessionStore.readCachedUser()
            val cachedSubscription = app.sessionStore.readCachedSubscription()
            val cachedQuota = app.sessionStore.readCachedQuota()
            if (appLinkExchangeInFlight) {
                return@launch
            }
            if (tokens != null && cachedUser != null) {
                _uiState.update {
                    it.copy(
                        isBooting = false,
                        isSignedIn = true,
                        user = cachedUser,
                        subscription = cachedSubscription,
                        quota = cachedQuota,
                        accountBanned = cachedUser.parsedStatus == UserStatus.BANNED,
                    )
                }
                bindOwnerLocalData(cachedUser.userId)
                refreshAllRemoteData()
            } else {
                _uiState.update { it.copy(isBooting = false, isSignedIn = false) }
                refreshPublicRemoteData()
            }
            checkForUpdatesOnLaunch()
        }
    }

    fun onAppForegrounded() {
        viewModelScope.launch {
            val st = _uiState.value
            if (!st.isSignedIn) {
                if (st.awaitingBrowserOAuth && !appLinkExchangeInFlight) {
                    // Brief grace window so an App Link intent delivered right alongside ON_RESUME wins cleanly
                    delay(1200L)
                    if (!_uiState.value.isSignedIn && !appLinkExchangeInFlight && _uiState.value.awaitingBrowserOAuth) {
                        _uiState.update { it.copy(awaitingBrowserOAuth = false, authBusy = false) }
                    }
                }
                return@launch
            }
            val now = System.currentTimeMillis()
            if (now - lastForegroundSyncMs >= 20_000L) {
                lastForegroundSyncMs = now
                refreshAllRemoteData()
            } else {
                refreshQuotaFromServer()
            }
        }
    }

    private fun bindOwnerLocalData(ownerId: String) {
        ownerDataJob?.cancel()
        ownerDataJob = viewModelScope.launch {
            ensureBuiltinModelProfiles(ownerId)
            reconcileMissingAudioFiles(ownerId)

            combine(
                app.database.bookDao().observeBooks(ownerId),
                app.database.chapterDao().observeAllChaptersForOwner(ownerId),
                app.database.taskDao().observeTasks(ownerId),
                app.database.modelProfileDao().observeProfiles(ownerId),
                app.database.chapterArtifactDao().observeAllArtifactsForOwner(ownerId),
            ) { books, allChapters, tasks, profiles, artifacts ->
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
                QuadLocalState(hydrated, profiles, stats, artifacts.associateBy { it.chapterId })
            }.collect { local ->
                val openWb = _uiState.value.chapterWorkbench
                _uiState.update {
                    it.copy(
                        books = local.books,
                        chapterArtifacts = local.artifacts,
                        modelProfiles = local.profiles,
                        storageStats = local.stats,
                    )
                }
                if (openWb != null) {
                    refreshChapterWorkbenchSilently(openWb.bookId, openWb.chapterId)
                }
                val autoTarget = pendingAutoPlay
                if (autoTarget != null) {
                    val (targetBookId, targetChapterId) = autoTarget
                    val readyBook = local.books.firstOrNull { it.book.bookId == targetBookId }
                    val readyChapter = readyBook?.chapters?.firstOrNull { it.chapterId == targetChapterId }
                    if (readyChapter?.state == "DONE" && app.storage.isPlayableAudioFile(readyChapter.audioPath)) {
                        pendingAutoPlay = null
                        if (playBookChapter(targetBookId, targetChapterId)) {
                            showToast("第 ${readyChapter.orderIndex} 章已就绪，开始播放")
                        }
                    } else if (readyChapter?.state == "FAILED") {
                        pendingAutoPlay = null
                    }
                }
            }
        }
    }

    private suspend fun ensureBuiltinModelProfiles(ownerId: String) = withContext(Dispatchers.IO) {
        val dao = app.database.modelProfileDao()
        val now = System.currentTimeMillis()
        if (dao.getProfilesByKind(ownerId, "LLM").none { it.isBuiltin }) {
            dao.upsertProfile(
                ModelProfileEntity(
                    profileId = "${ownerId}_builtin_llm",
                    ownerId = ownerId,
                    kind = "LLM",
                    name = "DeepSeek",
                    baseUrl = BuildConfig.CLOUD_BASE_URL,
                    modelName = _uiState.value.appConfig?.defaultModels?.llm?.ifBlank { "llm-deepseek" } ?: "llm-deepseek",
                    adapter = "builtin",
                    isBuiltin = true,
                    tested = true,
                    selected = true,
                    createdAt = now,
                ),
            )
        }
        val existingBuiltinTts = dao.getProfilesByKind(ownerId, "TTS").firstOrNull { it.isBuiltin }
        val targetTtsModel = _uiState.value.appConfig?.defaultModels?.tts
            ?.takeIf { it.isNotBlank() && !it.contains("fish", ignoreCase = true) }
            ?: "qwen-audio-3.0-tts-flash"
        if (existingBuiltinTts == null) {
            dao.upsertProfile(
                ModelProfileEntity(
                    profileId = "${ownerId}_builtin_tts",
                    ownerId = ownerId,
                    kind = "TTS",
                    name = "千问语音",
                    baseUrl = BuildConfig.CLOUD_BASE_URL,
                    modelName = targetTtsModel,
                    adapter = "builtin",
                    isBuiltin = true,
                    tested = true,
                    selected = true,
                    createdAt = now,
                ),
            )
        } else if (existingBuiltinTts.name.contains("Fish", ignoreCase = true) ||
            existingBuiltinTts.modelName.contains("fish", ignoreCase = true)
        ) {
            dao.upsertProfile(
                existingBuiltinTts.copy(
                    name = "千问语音",
                    modelName = targetTtsModel,
                ),
            )
        }
    }

    private suspend fun reconcileMissingAudioFiles(ownerId: String) = withContext(Dispatchers.IO) {
        val chapters = app.database.chapterDao().getAllChaptersForOwner(ownerId)
        chapters.filter { it.state == "DONE" && !app.storage.isPlayableAudioFile(it.audioPath) }
            .forEach { broken ->
                app.database.chapterDao().updateChapterStatus(
                    chapterId = broken.chapterId,
                    state = "PENDING",
                    progress = 0,
                    audioPath = null,
                    durationMs = 0L,
                    engineType = broken.engineType,
                    errorMessage = "本地音频文件缺失",
                )
            }
    }

    // --- Real Cloud OAuth (PKCE + Verified App Links) ---

    fun startGitHubOAuth(onLaunchUrl: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(authBusy = true, authError = null) }
            val pkce = PkceGenerator.generate()
            when (val res = app.apiClient.startMobileLogin(pkce.codeChallenge)) {
                is ApiResult.Success -> {
                    val url = res.data.authorizationUrl
                    if (!AppLinkCallbackParser.isTrustedAuthorizationUrl(url)) {
                        _uiState.update {
                            it.copy(authBusy = false, authError = "授权链接域名不受信任，已阻止打开")
                        }
                        return@launch
                    }
                    app.sessionStore.savePendingOAuth(
                        PendingOAuthState(
                            loginId = res.data.loginId,
                            codeVerifier = pkce.codeVerifier,
                            expiresAt = res.data.expiresAt,
                            createdAtMs = System.currentTimeMillis(),
                        ),
                    )
                    _uiState.update {
                        it.copy(
                            authBusy = false,
                            awaitingBrowserOAuth = true,
                            pendingOAuthUrl = url,
                        )
                    }
                    onLaunchUrl(url)
                }
                is ApiResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            authBusy = false,
                            authError = if (res.isNetworkError) "无法连接 GitHub 授权服务，请检查网络后重试" else res.userFacingMessage(),
                        )
                    }
                }
            }
        }
    }

    fun cancelWaitingOAuth() {
        viewModelScope.launch {
            app.sessionStore.clearPendingOAuth()
            _uiState.update {
                it.copy(
                    authBusy = false,
                    awaitingBrowserOAuth = false,
                    pendingOAuthUrl = null,
                    authError = null,
                )
            }
        }
    }

    fun handleAppLinkCallback(uri: Uri) {
        viewModelScope.launch {
            appLinkExchangeInFlight = true
            try {
                val pending = app.sessionStore.readPendingOAuth()
                val parsed = AppLinkCallbackParser.parse(
                    rawUri = uri.toString(),
                    expectedHost = BuildConfig.APP_LINK_HOST,
                    expectedPath = BuildConfig.APP_LINK_PATH,
                    pendingLoginId = pending?.loginId,
                )
                when (parsed) {
                    is AppLinkCallbackResult.OAuthFailed -> {
                        app.sessionStore.clearPendingOAuth()
                        _uiState.update {
                            it.copy(
                                isBooting = false,
                                authBusy = false,
                                awaitingBrowserOAuth = false,
                                authError = "GitHub 授权未完成或已取消，请重试",
                            )
                        }
                    }
                    is AppLinkCallbackResult.Rejected -> {
                        _uiState.update {
                            it.copy(
                                isBooting = false,
                                authBusy = false,
                                awaitingBrowserOAuth = false,
                                authError = parsed.reason,
                            )
                        }
                    }
                    is AppLinkCallbackResult.Success -> {
                        if (pending == null) {
                            _uiState.update {
                                it.copy(
                                    isBooting = false,
                                    authBusy = false,
                                    awaitingBrowserOAuth = false,
                                    authError = "登录状态已失效，请重新发起登录",
                                )
                            }
                            return@launch
                        }
                        // Always delegate handoff expiry validation to Cloud (avoids cold-start device clock skew)
                        _uiState.update {
                            it.copy(
                                isBooting = false,
                                authBusy = true,
                                awaitingBrowserOAuth = false,
                                authError = null,
                            )
                        }
                        // Consume pending state immediately so handoffCode is never replayed
                        app.sessionStore.clearPendingOAuth()
                        when (val ex = app.apiClient.exchangeMobileLogin(parsed.loginId, parsed.handoffCode, pending.codeVerifier)) {
                            is ApiResult.Success -> {
                                val user = ex.data.user
                                app.sessionStore.saveCachedUser(user)
                                lastForegroundSyncMs = System.currentTimeMillis()
                                _uiState.update {
                                    it.copy(
                                        isBooting = false,
                                        authBusy = false,
                                        awaitingBrowserOAuth = false,
                                        isSignedIn = true,
                                        user = user,
                                        accountBanned = user.parsedStatus == UserStatus.BANNED,
                                        authSuccessWelcomeName = user.githubLogin,
                                    )
                                }
                                bindOwnerLocalData(user.userId)
                                refreshAllRemoteData()
                            }
                            is ApiResult.Failure -> {
                                _uiState.update {
                                    it.copy(
                                        isBooting = false,
                                        authBusy = false,
                                        awaitingBrowserOAuth = false,
                                        authError = ex.userFacingMessage(),
                                    )
                                }
                            }
                        }
                    }
                }
            } finally {
                appLinkExchangeInFlight = false
            }
        }
    }

    fun dismissAuthWelcome() {
        _uiState.update { it.copy(authSuccessWelcomeName = null) }
    }

    fun clearAuthError() {
        _uiState.update { it.copy(authError = null) }
    }

    fun logout() {
        viewModelScope.launch {
            (app.generationEngine as? RealGenerationEngine)?.clearSensitiveMemoryOnLogout()
            app.audioPlayer.stopAndClear()
            val res = app.apiClient.logout()
            ownerDataJob?.cancel()
            _uiState.update {
                SondyUiState(
                    isBooting = false,
                    isSignedIn = false,
                    meta = it.meta,
                    appConfig = it.appConfig,
                    availableUpdate = it.availableUpdate,
                    updateDialogDismissed = it.updateDialogDismissed,
                    voices = it.voices,
                    prefs = it.prefs,
                    toastMessage = if (res is ApiResult.Failure && res.isNetworkError) {
                        "已退出本机登录，本地作品已保留"
                    } else {
                        "已退出登录，本地作品已保留"
                    },
                )
            }
        }
    }

    // --- Real Cloud Data Sync ---

    fun refreshPublicRemoteData() {
        viewModelScope.launch {
            val metaRes = app.apiClient.getMeta()
            val cfgRes = app.apiClient.getAppConfig(BuildConfig.VERSION_CODE)
            val voicesRes = app.apiClient.getVoices(limit = 100)

            val networkDown = listOf(metaRes, cfgRes).all { it is ApiResult.Failure && it.isNetworkError }
            val voicesSuccess = voicesRes as? ApiResult.Success
            val remoteEnabled = voicesSuccess?.data?.items?.filter { it.enabled }?.sortedBy { it.sortOrder }.orEmpty()
            val remoteQwen = remoteEnabled.filter {
                it.provider.equals("qwen_tts", ignoreCase = true) ||
                    it.providerVoiceId.startsWith("qwen-audio-", ignoreCase = true) ||
                    it.providerVoiceId.startsWith("long", ignoreCase = true)
            }.map { dto ->
                if (!dto.previewUrl.isNullOrBlank()) {
                    dto
                } else {
                    val fallbackUrl = sondy.fasite.bluebridge.coreengine.VoicePool.BY_VOICE_ID[dto.providerVoiceId]?.previewUrl
                    if (fallbackUrl != null) dto.copy(previewUrl = fallbackUrl) else dto
                }
            }
            val effectiveVoices = when {
                remoteQwen.isNotEmpty() -> remoteQwen
                _uiState.value.voices.isNotEmpty() -> _uiState.value.voices
                else -> builtinQwenVoiceDtos()
            }
            _uiState.update { st ->
                st.copy(
                    isOffline = networkDown,
                    meta = (metaRes as? ApiResult.Success)?.data ?: st.meta,
                    appConfig = (cfgRes as? ApiResult.Success)?.data ?: st.appConfig,
                    voices = effectiveVoices,
                    voicesNextCursor = if (remoteQwen.isNotEmpty() && voicesSuccess != null) voicesSuccess.data.nextCursor else null,
                )
            }
        }
    }

    private fun builtinQwenVoiceDtos(): List<VoiceDto> =
        sondy.fasite.bluebridge.coreengine.VoicePool.ALL.mapIndexed { idx, spec ->
            VoiceDto(
                voiceId = "voi_qw_${spec.category}",
                name = spec.displayName,
                provider = sondy.fasite.bluebridge.coreengine.VoicePool.PROVIDER_ID,
                providerVoiceId = spec.voiceId,
                locale = "zh-CN",
                tags = (listOf(spec.category) + spec.tags).distinct(),
                previewUrl = spec.previewUrl,
                narratorEligible = spec.narratorEligible,
                autoMatchEligible = spec.category != sondy.fasite.bluebridge.coreengine.VoicePool.NARRATOR_CATEGORY,
                sortOrder = 200 + idx,
                enabled = true,
            )
        }

    fun loadMoreVoices() {
        val cursor = _uiState.value.voicesNextCursor
        if (cursor.isNullOrBlank() || _uiState.value.loadingMoreVoices) return
        viewModelScope.launch {
            _uiState.update { it.copy(loadingMoreVoices = true) }
            when (val res = app.apiClient.getVoices(cursor = cursor, limit = 100)) {
                is ApiResult.Success -> {
                    _uiState.update { st ->
                        val existingIds = st.voices.mapTo(HashSet()) { it.voiceId }
                        val added = res.data.items.filter { it.enabled && it.voiceId !in existingIds }
                        st.copy(
                            voices = (st.voices + added).sortedBy { it.sortOrder },
                            voicesNextCursor = res.data.nextCursor,
                            loadingMoreVoices = false,
                        )
                    }
                }
                is ApiResult.Failure -> {
                    _uiState.update { it.copy(loadingMoreVoices = false) }
                    showToast(res.userFacingMessage())
                }
            }
        }
    }

    fun refreshQuotaFromServer() {
        if (!_uiState.value.isSignedIn) return
        viewModelScope.launch {
            when (val res = app.apiClient.getQuota()) {
                is ApiResult.Success -> {
                    app.sessionStore.saveCachedQuota(res.data)
                    _uiState.update { it.copy(quota = res.data, quotaStale = false, isOffline = false) }
                }
                is ApiResult.Failure -> {
                    if (res.isNetworkError) {
                        _uiState.update { it.copy(quotaStale = true, isOffline = true) }
                    }
                }
            }
        }
    }

    fun refreshAllRemoteData() {
        viewModelScope.launch {
            refreshPublicRemoteData()
            if (!_uiState.value.isSignedIn) return@launch

            val meRes = app.apiClient.getMe()
            val subRes = app.apiClient.getSubscription()
            val plansRes = app.apiClient.getPlans()
            val quotaRes = app.apiClient.getQuota()
            val annRes = app.apiClient.getAnnouncements()
            val ordersRes = app.apiClient.listOrders(limit = 25, cursor = null)

            val anyAuthExpired = listOf(meRes, subRes, quotaRes).any {
                it is ApiResult.Failure && (it.code == ApiErrorCode.SESSION_EXPIRED || it.code == ApiErrorCode.AUTH_REQUIRED)
            }
            if (anyAuthExpired && app.sessionStore.readTokens() == null) {
                _uiState.update { it.copy(isSignedIn = false, authError = "登录已过期，请重新登录") }
                return@launch
            }

            val anyBanned = listOf(meRes, subRes, plansRes, quotaRes).any {
                it is ApiResult.Failure && it.code == ApiErrorCode.ACCOUNT_BANNED
            } || ((meRes as? ApiResult.Success)?.data?.parsedStatus == UserStatus.BANNED)

            if (meRes is ApiResult.Success) {
                app.sessionStore.saveCachedUser(meRes.data)
            }
            if (subRes is ApiResult.Success) {
                app.sessionStore.saveCachedSubscription(subRes.data)
                if (!subRes.data.entitlements.canUseCustomModels) {
                    fallbackCustomModelsToBuiltin(_uiState.value.activeOwnerId)
                }
            }
            if (quotaRes is ApiResult.Success) {
                app.sessionStore.saveCachedQuota(quotaRes.data)
            }

            val isOfflineNow = listOf(meRes, subRes, quotaRes).all { it is ApiResult.Failure && it.isNetworkError }
            _uiState.update { st ->
                st.copy(
                    isOffline = isOfflineNow,
                    accountBanned = anyBanned,
                    user = (meRes as? ApiResult.Success)?.data ?: st.user,
                    subscription = (subRes as? ApiResult.Success)?.data ?: st.subscription,
                    plans = (plansRes as? ApiResult.Success)?.data?.items ?: st.plans,
                    quota = (quotaRes as? ApiResult.Success)?.data ?: st.quota,
                    quotaStale = quotaRes is ApiResult.Failure,
                    announcements = (annRes as? ApiResult.Success)?.data?.items ?: st.announcements,
                    orders = (ordersRes as? ApiResult.Success)?.data?.items ?: st.orders,
                    ordersNextCursor = if (ordersRes is ApiResult.Success) ordersRes.data.nextCursor else st.ordersNextCursor,
                )
            }
            if (!isOfflineNow) {
                app.prefsStore.setLastSyncEpochMs(System.currentTimeMillis())
            }
        }
    }

    private suspend fun fallbackCustomModelsToBuiltin(ownerId: String) = withContext(Dispatchers.IO) {
        if (ownerId.isBlank()) return@withContext
        val dao = app.database.modelProfileDao()
        listOf("LLM", "TTS").forEach { kind ->
            val profiles = dao.getProfilesByKind(ownerId, kind)
            val selected = profiles.firstOrNull { it.selected }
            val builtin = profiles.firstOrNull { it.isBuiltin }
            if (selected != null && !selected.isBuiltin && builtin != null) {
                dao.selectProfile(ownerId, kind, builtin.profileId)
            }
        }
    }

    private fun checkForUpdatesOnLaunch() {
        viewModelScope.launch {
            when (val res = app.releaseChecker.checkForUpdate(BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.Success -> {
                    val info = res.info
                    if (info != null && info.hasUpdate) {
                        _uiState.update {
                            it.copy(
                                availableUpdate = info,
                                updateDialogDismissed = false,
                            )
                        }
                    }
                }
                is UpdateCheckResult.Failure -> {
                    // Silent on automatic launch check
                }
            }
        }
    }

    fun checkForUpdates(onResult: (AppUpdateInfo?, String?) -> Unit) {
        viewModelScope.launch {
            when (val res = app.releaseChecker.checkForUpdate(BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.Success -> {
                    val info = res.info
                    if (info != null && info.hasUpdate) {
                        _uiState.update { it.copy(availableUpdate = info) }
                    }
                    onResult(info, null)
                }
                is UpdateCheckResult.Failure -> onResult(null, res.message)
            }
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(updateDialogDismissed = true) }
    }

    fun markAnnouncementSeen(announcementId: String) {
        viewModelScope.launch {
            app.prefsStore.markAnnouncementSeen(announcementId)
        }
    }

    // --- Commercial Orders & Redemption Payment ---

    fun refreshCommerceData() {
        viewModelScope.launch {
            refreshAllRemoteData()
            if (_uiState.value.isSignedIn) {
                loadOrders(loadMore = false)
            }
        }
    }

    fun startCheckout(action: SubscriptionActionType, targetPlan: PlanId) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    checkout = CheckoutSessionState(
                        action = action,
                        targetPlan = targetPlan,
                        loadingQuote = true,
                    ),
                )
            }
            when (val res = app.apiClient.quoteOrder(action, targetPlan)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            checkout = it.checkout?.copy(
                                quote = res.data,
                                loadingQuote = false,
                                errorMessage = null,
                            ),
                        )
                    }
                }
                is ApiResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            checkout = it.checkout?.copy(
                                loadingQuote = false,
                                errorMessage = res.userFacingMessage(),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun resumeExistingOrderForPayment(order: OrderDto) {
        _uiState.update {
            it.copy(
                checkout = CheckoutSessionState(
                    action = order.parsedAction,
                    targetPlan = order.parsedTargetPlan,
                    order = order,
                    loadingQuote = false,
                ),
            )
        }
    }

    fun submitRedemptionPayment(redemptionCode: String, onCompleted: (OrderDto) -> Unit) {
        val cleanCode = redemptionCode.trim()
        if (cleanCode.length < 8) {
            _uiState.update { it.copy(checkout = it.checkout?.copy(errorMessage = "请输入完整的兑换码（至少 8 位）")) }
            return
        }
        viewModelScope.launch {
            val session = _uiState.value.checkout ?: return@launch
            _uiState.update {
                it.copy(
                    checkout = session.copy(
                        submittingPayment = true,
                        quoteNeedsRefresh = false,
                        errorMessage = null,
                    ),
                )
            }

            // Step 1: Ensure order exists using stable idempotency key for this quote
            val order = session.order ?: run {
                val quote = session.quote
                if (quote == null) {
                    _uiState.update {
                        it.copy(
                            checkout = it.checkout?.copy(
                                submittingPayment = false,
                                quoteNeedsRefresh = true,
                                errorMessage = "请先获取最新报价",
                            ),
                        )
                    }
                    return@launch
                }
                when (val createRes = app.apiClient.createOrder(quote.quoteId, session.orderIdempotencyKey)) {
                    is ApiResult.Success -> {
                        _uiState.update { it.copy(checkout = it.checkout?.copy(order = createRes.data)) }
                        createRes.data
                    }
                    is ApiResult.Failure -> {
                        val stale = createRes.code == ApiErrorCode.QUOTE_EXPIRED ||
                            createRes.code == ApiErrorCode.QUOTE_STALE
                        _uiState.update {
                            it.copy(
                                checkout = it.checkout?.copy(
                                    submittingPayment = false,
                                    quoteNeedsRefresh = stale,
                                    errorMessage = createRes.userFacingMessage(),
                                ),
                            )
                        }
                        return@launch
                    }
                }
            }

            // Step 2: Pay order with redemption code using independent payment idempotency key
            val payKey = _uiState.value.checkout?.payIdempotencyKey ?: UUID.randomUUID().toString()
            when (val payRes = app.apiClient.payOrderWithRedemption(order.orderId, cleanCode, payKey)) {
                is ApiResult.Success -> handleOrderStateAfterPayment(payRes.data, allowAutoPoll = true, onCompleted = onCompleted)
                is ApiResult.Failure -> {
                    if (payRes.isNetworkError || payRes.code == ApiErrorCode.FULFILLMENT_PENDING || payRes.code == ApiErrorCode.IDEMPOTENCY_CONFLICT) {
                        // Unknown payment state: query original order rather than creating a new one
                        when (val pollRes = app.apiClient.getOrder(order.orderId)) {
                            is ApiResult.Success -> handleOrderStateAfterPayment(pollRes.data, allowAutoPoll = true, onCompleted = onCompleted)
                            is ApiResult.Failure -> {
                                _uiState.update {
                                    it.copy(
                                        checkout = it.checkout?.copy(
                                            submittingPayment = false,
                                            errorMessage = "支付结果确认中，请点击下方「刷新状态」或在订单记录中查看，请勿重复支付",
                                        ),
                                    )
                                }
                            }
                        }
                    } else if (payRes.code == ApiErrorCode.QUOTE_STALE || payRes.code == ApiErrorCode.QUOTE_EXPIRED) {
                        // Cloud rechecked subscription revision before redemption (f7160d8):
                        // require fresh quote and sync latest subscription/plans immediately.
                        refreshAllRemoteData()
                        _uiState.update {
                            it.copy(
                                checkout = it.checkout?.copy(
                                    order = null,
                                    quote = null,
                                    submittingPayment = false,
                                    quoteNeedsRefresh = true,
                                    orderIdempotencyKey = UUID.randomUUID().toString(),
                                    payIdempotencyKey = UUID.randomUUID().toString(),
                                    errorMessage = payRes.userFacingMessage(),
                                ),
                            )
                        }
                    } else {
                        // Rotate payment idempotency key only when invalid redemption code rejected cleanly
                        val nextKey = if (payRes.code == ApiErrorCode.REDEMPTION_INVALID) UUID.randomUUID().toString() else payKey
                        _uiState.update {
                            it.copy(
                                checkout = it.checkout?.copy(
                                    submittingPayment = false,
                                    payIdempotencyKey = nextKey,
                                    errorMessage = payRes.userFacingMessage(),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    fun refreshCheckoutOrderStatus(onCompleted: (OrderDto) -> Unit) {
        val orderId = _uiState.value.checkout?.order?.orderId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(checkout = it.checkout?.copy(refreshingOrder = true, errorMessage = null)) }
            when (val res = app.apiClient.getOrder(orderId)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(checkout = it.checkout?.copy(refreshingOrder = false)) }
                    handleOrderStateAfterPayment(res.data, allowAutoPoll = false, onCompleted = onCompleted)
                }
                is ApiResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            checkout = it.checkout?.copy(
                                refreshingOrder = false,
                                errorMessage = res.userFacingMessage(),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun refreshSingleOrder(orderId: String) {
        viewModelScope.launch {
            when (val res = app.apiClient.getOrder(orderId)) {
                is ApiResult.Success -> {
                    val updated = res.data
                    _uiState.update { st ->
                        st.copy(orders = st.orders.map { if (it.orderId == orderId) updated else it })
                    }
                    if (updated.parsedStatus == AppOrderStatus.COMPLETED) {
                        refreshAllRemoteData()
                        showToast("订单已完成")
                    } else {
                        showToast("当前状态：${updated.parsedStatus.displayLabel}")
                    }
                }
                is ApiResult.Failure -> showToast(res.userFacingMessage())
            }
        }
    }

    private suspend fun handleOrderStateAfterPayment(
        order: OrderDto,
        allowAutoPoll: Boolean,
        onCompleted: (OrderDto) -> Unit,
    ) {
        _uiState.update { it.copy(checkout = it.checkout?.copy(order = order, submittingPayment = false)) }
        when (order.parsedStatus) {
            AppOrderStatus.COMPLETED -> {
                refreshAllRemoteData()
                onCompleted(order)
            }
            AppOrderStatus.PAID_PENDING_FULFILLMENT, AppOrderStatus.PAYMENT_VERIFYING -> {
                if (allowAutoPoll) {
                    repeat(3) {
                        delay(2000L)
                        val latest = (app.apiClient.getOrder(order.orderId) as? ApiResult.Success)?.data
                        if (latest != null) {
                            _uiState.update { it.copy(checkout = it.checkout?.copy(order = latest)) }
                            if (latest.parsedStatus == AppOrderStatus.COMPLETED) {
                                refreshAllRemoteData()
                                onCompleted(latest)
                                return
                            }
                            if (latest.parsedStatus == AppOrderStatus.FULFILLMENT_ERROR) {
                                _uiState.update {
                                    it.copy(checkout = it.checkout?.copy(errorMessage = "权益开通遇到异常，请稍后在订单记录中刷新或联系支持处理"))
                                }
                                return
                            }
                        }
                    }
                }
                _uiState.update {
                    it.copy(checkout = it.checkout?.copy(errorMessage = "支付已确认，权益开通中，可点击下方「刷新状态」查看最新进度"))
                }
            }
            AppOrderStatus.FULFILLMENT_ERROR -> {
                _uiState.update {
                    it.copy(checkout = it.checkout?.copy(errorMessage = "权益开通遇到异常，请稍后在订单记录中刷新或联系支持处理"))
                }
            }
            else -> {
                _uiState.update {
                    it.copy(checkout = it.checkout?.copy(errorMessage = "当前订单状态：${order.parsedStatus.displayLabel}"))
                }
            }
        }
    }

    fun loadOrders(loadMore: Boolean = false) {
        viewModelScope.launch {
            val cursor = if (loadMore) _uiState.value.ordersNextCursor else null
            when (val res = app.apiClient.listOrders(limit = 25, cursor = cursor)) {
                is ApiResult.Success -> {
                    _uiState.update { st ->
                        val merged = if (loadMore) st.orders + res.data.items else res.data.items
                        st.copy(orders = merged, ordersNextCursor = res.data.nextCursor)
                    }
                }
                is ApiResult.Failure -> showToast(res.userFacingMessage())
            }
        }
    }

    fun cancelPendingOrder(orderId: String) {
        viewModelScope.launch {
            when (val res = app.apiClient.cancelOrder(orderId)) {
                is ApiResult.Success -> {
                    showToast("订单已取消")
                    loadOrders(loadMore = false)
                }
                is ApiResult.Failure -> showToast(res.userFacingMessage())
            }
        }
    }

    fun clearCheckout() {
        _uiState.update { it.copy(checkout = null) }
    }

    // --- TXT Import, Draft Editing & Generation Engine ---

    /**
     * One-tap zero-friction TXT import: parses, auto-splits if needed, persists directly to Room,
     * and returns the new bookId so the user lands straight on the Book Detail screen.
     */
    fun importTxtDirectly(
        context: Context,
        uri: Uri,
        charsetOption: TxtCharsetOption = TxtCharsetOption.AUTO,
        onBookCreated: (String) -> Unit,
        onEncodingFailure: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        val ownerId = _uiState.value.activeOwnerId
        if (ownerId.isBlank()) {
            onError("请先登录账号")
            return
        }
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
                    val defaultVoice = _uiState.value.voices.firstOrNull { it.narratorEligible }
                        ?: _uiState.value.voices.firstOrNull()
                    val narratorVoiceId = defaultVoice?.providerVoiceId?.ifBlank { defaultVoice.voiceId }
                        ?: sondy.fasite.bluebridge.coreengine.VoicePool.NARRATOR_VOICE_ID
                    val narratorVoiceName = defaultVoice?.name ?: "朗霁 · 沉稳男旁白"
                    val cover = CoverGenerator.pickCover(rawResult.suggestedTitle, 0)
                    val now = System.currentTimeMillis()
                    val bookId = rawResult.bookId
                    val bookEntity = BookEntity(
                        bookId = bookId,
                        ownerId = ownerId,
                        title = rawResult.suggestedTitle.ifBlank { "未命名作品" },
                        author = "",
                        sourcePath = rawResult.sourcePath,
                        sourceSha256 = rawResult.sourceSha256,
                        coverType = cover.type.name,
                        coverSeed = cover.seed,
                        coverStyle = cover.style.name,
                        coverImagePath = cover.imagePath,
                        narrationMode = NarrationMode.MULTI_ROLE.name,
                        narratorVoiceId = narratorVoiceId,
                        narratorVoiceName = narratorVoiceName,
                        charCount = finalChapters.sumOf { it.charCount },
                        createdAt = now,
                        updatedAt = now,
                    )
                    val chapterEntities = finalChapters.map { ch ->
                        ChapterEntity(
                            chapterId = "${bookId}_ch_${ch.orderIndex}",
                            bookId = bookId,
                            ownerId = ownerId,
                            orderIndex = ch.orderIndex,
                            title = ch.title,
                            startCharOffset = ch.startCharOffset,
                            endCharOffset = ch.endCharOffset,
                            charCount = ch.charCount,
                            state = "PENDING",
                        )
                    }
                    app.database.bookDao().upsertBook(bookEntity)
                    app.database.chapterDao().upsertChapters(chapterEntities)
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

    /**
     * Lazy-mode one-tap listen:
     * - If target chapter (or resume / first chapter) is already DONE, plays it immediately.
     * - Otherwise starts generating a smart batch (target + next 4 pending chapters) and
     *   automatically begins playback as soon as the target chapter finishes.
     */
    fun startSmartListen(
        bookId: String,
        targetChapterId: String? = null,
        onPlayNow: () -> Unit = {},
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
        )
    }

    fun updateBookNarrationMode(bookId: String, mode: NarrationMode) {
        val ownerId = _uiState.value.activeOwnerId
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
        val ownerId = _uiState.value.activeOwnerId
        if (ownerId.isBlank()) {
            onError("请先登录账号", false)
            return
        }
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
                val defaultVoice = _uiState.value.voices.firstOrNull { it.narratorEligible } ?: _uiState.value.voices.firstOrNull()
                val cover = CoverGenerator.pickCover(result.suggestedTitle, 0)
                _uiState.update {
                    it.copy(
                        draftImport = DraftImportState(
                            imported = result,
                            title = result.suggestedTitle,
                            cover = cover,
                            selectedIndices = result.chapters.map { ch -> ch.orderIndex }.toSet(),
                            narratorVoiceId = defaultVoice?.providerVoiceId?.ifBlank { defaultVoice.voiceId }.orEmpty(),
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
        val resolved = _uiState.value.voices.firstOrNull { it.voiceId == voiceId || it.providerVoiceId == voiceId }
            ?.let { it.providerVoiceId.ifBlank { it.voiceId } }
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
        val ownerId = _uiState.value.activeOwnerId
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

    fun importDraftCoverImage(context: Context, uri: Uri) {
        val ownerId = _uiState.value.activeOwnerId
        val draft = _uiState.value.draftImport ?: return
        viewModelScope.launch {
            runCatching {
                app.storage.importCoverImage(context, ownerId, draft.imported.bookId, uri)
            }.onSuccess { file ->
                _uiState.update {
                    it.copy(draftImport = draft.copy(cover = draft.cover.copy(imagePath = file.absolutePath)))
                }
                showToast("封面已更新")
            }.onFailure {
                showToast(it.message ?: "导入封面失败")
            }
        }
    }

    /**
     * Persists the imported book & chapters locally and submits a GenerationRequest to the bound engine.
     * In Release builds, DisabledGenerationEngine cleanly declines generation while preserving the saved local book.
     */
    fun confirmCreateBook(
        onSavedAndQueued: (String) -> Unit,
        onSavedEngineDisabled: (String, String) -> Unit,
    ) {
        val ownerId = _uiState.value.activeOwnerId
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

            val llm = _uiState.value.modelProfiles.firstOrNull { it.kind == "LLM" && it.selected }
            val tts = _uiState.value.modelProfiles.firstOrNull { it.kind == "TTS" && it.selected }
            val selectedChapterIds = chapters.filter { it.state == "PENDING" }.map { ChapterId(it.chapterId) }
            val request = GenerationRequest(
                bookId = bookId,
                ownerId = ownerId,
                chapterIds = selectedChapterIds,
                narrationMode = draft.narrationMode,
                llmProfileRef = ModelProfileRef(
                    profileId = llm?.profileId ?: "builtin-llm",
                    isBuiltin = llm?.isBuiltin ?: true,
                    displayName = llm?.name ?: "DeepSeek",
                ),
                ttsProfileRef = ModelProfileRef(
                    profileId = tts?.profileId ?: "builtin-tts",
                    isBuiltin = tts?.isBuiltin ?: true,
                    displayName = tts?.name ?: "千问语音",
                ),
                voicePolicyRef = _uiState.value.appConfig?.defaultVoicePolicy ?: "auto_match",
                configRevision = _uiState.value.appConfig?.configVersion ?: 0,
            )

            _uiState.update { it.copy(draftImport = null) }

            runCatching {
                app.generationEngine.enqueue(request)
            }.onSuccess {
                showToast("已开始后台生成")
                onSavedAndQueued(bookId)
            }.onFailure { err ->
                val msg = err.message ?: "生成服务暂未开放，作品已保存至本地书库"
                onSavedEngineDisabled(bookId, msg)
            }
        }
    }

    fun startGenerationForBook(bookId: String, onStarted: (String) -> Unit) {
        val item = _uiState.value.books.firstOrNull { it.book.bookId == bookId } ?: return
        val pendingIds = item.chapters
            .filter { it.state != "DONE" && it.state != "EXCLUDED" }
            .map { it.chapterId }
        if (pendingIds.isEmpty()) {
            showToast("全部章节已完成")
            return
        }
        startCustomGeneration(
            bookId = bookId,
            chapterIds = pendingIds,
            mode = GenerationRunMode.FULL,
            forceReparse = false,
            onStarted = { onStarted(bookId) },
        )
    }

    fun startCustomGeneration(
        bookId: String,
        chapterIds: List<String>,
        mode: GenerationRunMode = GenerationRunMode.FULL,
        forceReparse: Boolean = false,
        onStarted: () -> Unit = {},
    ) {
        val ownerId = _uiState.value.activeOwnerId
        val item = _uiState.value.books.firstOrNull { it.book.bookId == bookId } ?: return
        if (chapterIds.isEmpty()) {
            showToast("请至少选择一个章节")
            return
        }
        viewModelScope.launch {
            val llm = _uiState.value.modelProfiles.firstOrNull { it.kind == "LLM" && it.selected }
            val tts = _uiState.value.modelProfiles.firstOrNull { it.kind == "TTS" && it.selected }
            val narrationMode = runCatching { NarrationMode.valueOf(item.book.narrationMode) }
                .getOrDefault(NarrationMode.MULTI_ROLE)
            val request = GenerationRequest(
                bookId = bookId,
                ownerId = ownerId,
                chapterIds = chapterIds.map(::ChapterId),
                narrationMode = narrationMode,
                llmProfileRef = ModelProfileRef(
                    profileId = llm?.profileId ?: "builtin-llm",
                    isBuiltin = llm?.isBuiltin ?: true,
                    displayName = llm?.name ?: "DeepSeek",
                ),
                ttsProfileRef = ModelProfileRef(
                    profileId = tts?.profileId ?: "builtin-tts",
                    isBuiltin = tts?.isBuiltin ?: true,
                    displayName = tts?.name ?: "千问语音",
                ),
                voicePolicyRef = _uiState.value.appConfig?.defaultVoicePolicy ?: "auto_match",
                configRevision = _uiState.value.appConfig?.configVersion ?: 0,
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

    // --- Story Forge Transparent Chapter Workbench ---

    fun openChapterWorkbench(bookId: String, chapterId: String) {
        val ownerId = _uiState.value.activeOwnerId
        if (ownerId.isBlank()) return
        val realEngine = app.generationEngine as? RealGenerationEngine ?: return
        _uiState.update { it.copy(workbenchLoading = true) }
        viewModelScope.launch {
            val loaded = runCatching { realEngine.loadChapterWorkbench(ownerId, bookId, chapterId) }.getOrNull()
            _uiState.update { it.copy(chapterWorkbench = loaded, workbenchLoading = false) }
        }
    }

    private fun refreshChapterWorkbenchSilently(bookId: String, chapterId: String) {
        val ownerId = _uiState.value.activeOwnerId
        if (ownerId.isBlank()) return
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
        val ownerId = _uiState.value.activeOwnerId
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
        val ownerId = _uiState.value.activeOwnerId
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
        val ownerId = _uiState.value.activeOwnerId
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
        val ownerId = _uiState.value.activeOwnerId
        viewModelScope.launch(Dispatchers.IO) {
            app.database.bookDao().updateTitle(bookId, ownerId, clean.take(30), System.currentTimeMillis())
        }
    }

    fun reorderLibraryBooks(orderedBookIds: List<String>) {
        if (orderedBookIds.isEmpty()) return
        val ownerId = _uiState.value.activeOwnerId
        if (ownerId.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            app.database.updateBookSortOrders(ownerId, orderedBookIds)
        }
    }

    fun randomizeBookCover(bookId: String) {
        val ownerId = _uiState.value.activeOwnerId
        val book = _uiState.value.books.firstOrNull { it.book.bookId == bookId }?.book ?: return
        val next = CoverGenerator.randomize(book.title, CoverSpec(book.coverPalette, book.coverLayout, book.coverSalt, null))
        viewModelScope.launch(Dispatchers.IO) {
            app.database.bookDao().updateCover(bookId, ownerId, next.paletteId, next.layoutId, next.salt, null, System.currentTimeMillis())
        }
    }

    fun importBookCoverImage(context: Context, bookId: String, uri: Uri) {
        val ownerId = _uiState.value.activeOwnerId
        val book = _uiState.value.books.firstOrNull { it.book.bookId == bookId }?.book ?: return
        viewModelScope.launch {
            runCatching {
                app.storage.importCoverImage(context, ownerId, bookId, uri)
            }.onSuccess { file ->
                withContext(Dispatchers.IO) {
                    app.database.bookDao().updateCover(
                        bookId, ownerId, book.coverPalette, book.coverLayout, book.coverSalt, file.absolutePath, System.currentTimeMillis(),
                    )
                }
                showToast("封面已更新")
            }.onFailure {
                showToast(it.message ?: "导入封面失败")
            }
        }
    }

    fun deleteBook(bookId: String) {
        val ownerId = _uiState.value.activeOwnerId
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
        val ownerId = _uiState.value.activeOwnerId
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
        val ownerId = _uiState.value.activeOwnerId
        viewModelScope.launch(Dispatchers.IO) {
            val freed = app.storage.clearCacheForOwner(ownerId)
            showToast(if (freed > 0L) "已清理 ${LocalStorageManager.formatBytes(freed)}" else "没有可清理的缓存")
        }
    }

    fun playBookChapter(bookId: String, chapterId: String? = null): Boolean {
        val ownerId = _uiState.value.activeOwnerId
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
        val ownerId = _uiState.value.activeOwnerId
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

    fun assignNarratorVoice(bookId: String, voice: VoiceDto) {
        val ownerId = _uiState.value.activeOwnerId
        viewModelScope.launch(Dispatchers.IO) {
            val resolvedVoiceId = voice.providerVoiceId.ifBlank { voice.voiceId }
            app.database.bookDao().updateNarratorVoice(bookId, ownerId, resolvedVoiceId, voice.name, System.currentTimeMillis())
            app.database.chapterArtifactDao().invalidateUnfinishedPlans(bookId, System.currentTimeMillis())
            showToast("旁白音色已更换为 ${voice.name}（仅对未完成章节生效）")
        }
    }

    fun assignRoleVoice(bookId: String, bindingId: String, roleName: String, voice: VoiceDto) {
        viewModelScope.launch(Dispatchers.IO) {
            val resolvedVoiceId = voice.providerVoiceId.ifBlank { voice.voiceId }
            val categoryOrId = voice.tags.firstOrNull { it.contains("_") } ?: resolvedVoiceId
            val meta = "手动指定 · " + voice.tags.joinToString(" · ").ifBlank { voice.locale }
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

    fun toggleVoiceAudition(voice: VoiceDto) {
        if (voice.previewUrl.isNullOrBlank()) {
            showToast("该音色暂无试听音频")
            return
        }
        app.audioPlayer.toggleVoicePreview(voice.voiceId, voice.previewUrl)
    }

    fun stopVoiceAudition() {
        app.audioPlayer.stopVoicePreview()
    }

    // --- Custom Model Profiles (Go+ Entitlement Controlled) ---

    fun selectModelProfile(kind: String, profileId: String) {
        val ownerId = _uiState.value.activeOwnerId
        val target = _uiState.value.modelProfiles.firstOrNull { it.profileId == profileId } ?: return
        if (!target.isBuiltin && !_uiState.value.canCustomModels) {
            showToast("Go 及以上有效订阅可使用自定义模型")
            return
        }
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
        val ownerId = _uiState.value.activeOwnerId
        viewModelScope.launch {
            val id = existingId ?: "custom_${kind.lowercase()}_${UUID.randomUUID().toString().take(10)}"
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
                selected = _uiState.value.canCustomModels,
                createdAt = System.currentTimeMillis(),
            )
            withContext(Dispatchers.IO) {
                app.database.modelProfileDao().upsertProfile(entity)
                if (_uiState.value.canCustomModels) {
                    app.database.modelProfileDao().selectProfile(ownerId, kind, id)
                }
            }
            showToast(if (existingId == null) "配置已添加" else "配置已更新")
            onDone()
        }
    }

    fun deleteCustomModelProfile(profileId: String, kind: String) {
        val ownerId = _uiState.value.activeOwnerId
        viewModelScope.launch(Dispatchers.IO) {
            app.modelKeyStore.deleteApiKey(profileId)
            app.database.modelProfileDao().deleteCustomProfile(profileId, ownerId)
            val builtin = app.database.modelProfileDao().getProfilesByKind(ownerId, kind).firstOrNull { it.isBuiltin }
            if (builtin != null) {
                app.database.modelProfileDao().selectProfile(ownerId, kind, builtin.profileId)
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
        if (!_uiState.value.canCustomModels) {
            onResult(ModelTestResult(false, 403, "Go 及以上有效订阅才可执行自定义模型连接测试"))
            return
        }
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

    fun createDebugSampleBook(onCreated: (String) -> Unit) {
        if (!BuildConfig.ENABLE_DEBUG_TOOLS) return
        val ownerId = _uiState.value.activeOwnerId.ifBlank { return }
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
