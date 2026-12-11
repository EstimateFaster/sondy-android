package sondy.fasite.bluebridge.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.delay
import sondy.fasite.bluebridge.SondyAppViewModel
import sondy.fasite.bluebridge.SondyApplication
import sondy.fasite.bluebridge.SondyUiState
import sondy.fasite.bluebridge.coreengine.SondyVoicePack
import sondy.fasite.bluebridge.designsystem.*
import sondy.fasite.bluebridge.player.PlayerUiState

object SondyRoutes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val PROFILE = "profile"
    const val IMPORT = "import"
    const val CREATE = "create"
    const val BOOK = "book/{bookId}"
    const val CHAPTER = "chapter/{bookId}/{chapterId}"
    const val GENERATING = "generating/{bookId}"
    const val ROLES = "roles/{bookId}"
    const val PLAYER = "player"
    const val VOICES = "voices"
    const val VOICE_PACKS = "voice_packs"
    const val VOICE_PACK_DETAIL = "voice_pack/{packId}"
    const val MODELS = "models"
    const val GENERATION_SETTINGS = "generation_settings"
    const val STORAGE = "storage"
    const val HELP = "help"
    const val ABOUT = "about"
    const val CREDITS = "credits"
    const val PRIVACY = "privacy"
    const val COVER_CROP = "cover_crop"

    fun book(bookId: String) = "book/$bookId"
    fun chapter(bookId: String, chapterId: String) = "chapter/$bookId/$chapterId"
    fun generating(bookId: String) = "generating/$bookId"
    fun roles(bookId: String) = "roles/$bookId"
    fun voicePackDetail(packId: String) = "voice_pack/$packId"
}

@Composable
fun SondyAppRoot(
    viewModel: SondyAppViewModel,
    app: SondyApplication,
) {
    val uiState by viewModel.uiState.collectAsState()
    val playerState by viewModel.playerState.collectAsState()
    val auditionVoiceId by viewModel.auditionVoiceId.collectAsState()
    val context = LocalContext.current

    var showSplash by remember { mutableStateOf(true) }
    LaunchedEffect(uiState.isBooting) {
        if (!uiState.isBooting) {
            delay(260L)
            showSplash = false
        }
    }

    LaunchedEffect(uiState.toastMessage) {
        if (uiState.toastMessage != null) {
            delay(2600L)
            viewModel.clearToast()
        }
    }

    val openCustomTab: (String) -> Unit = { url ->
        runCatching {
            val customTabs = CustomTabsIntent.Builder().setShowTitle(true).build()
            customTabs.launchUrl(context, Uri.parse(url))
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
    }

    var forceDarkSystemBars by remember { mutableStateOf(false) }

    SondyAppTheme(themeMode = uiState.prefs.themeMode) {
        val isDarkTheme = SondyTheme.colors.isDark
        val view = LocalView.current
        val useLightStatusBarIcons = showSplash || uiState.showOnboarding || forceDarkSystemBars || isDarkTheme
        val useLightNavBarIcons = showSplash || forceDarkSystemBars || isDarkTheme
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useLightStatusBarIcons
            controller.isAppearanceLightNavigationBars = !useLightNavBarIcons
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SondyTheme.colors.paper),
        ) {
            if (uiState.showOnboarding) {
                LaunchedEffect(Unit) { forceDarkSystemBars = false }
                OnboardingScreen(
                    onComplete = { llmPreset, llmKey, ttsPreset, ttsKey ->
                        viewModel.completeOnboarding(
                            quickLlmPreset = llmPreset,
                            quickLlmApiKey = llmKey,
                            quickTtsPreset = ttsPreset,
                            quickTtsApiKey = ttsKey,
                        )
                    },
                )
            } else {
                MainAppScaffold(
                    uiState = uiState,
                    playerState = playerState,
                    auditionVoiceId = auditionVoiceId,
                    viewModel = viewModel,
                    app = app,
                    openExternalHttps = openCustomTab,
                    onForceDarkSystemBarsChanged = { forceDarkSystemBars = it },
                )
            }

            SondySplashOverlay(visible = showSplash)

            // Automatic GitHub Releases Update Dialog (shown once per launch when newer version exists)
            val availableUpdate = uiState.availableUpdate
            if (!showSplash && !uiState.showOnboarding && availableUpdate != null && availableUpdate.hasUpdate && !uiState.updateDialogDismissed) {
                val dialogColors = SondyTheme.colors
                val dialogType = SondyTheme.typography
                AlertDialog(
                    onDismissRequest = { viewModel.dismissUpdateDialog() },
                    containerColor = dialogColors.surface2,
                    title = {
                        Text(
                            text = "发现新版本 v${availableUpdate.versionName}",
                            fontFamily = dialogType.serifFamily,
                            fontSize = 21.sp,
                            color = dialogColors.ink,
                        )
                    },
                    text = {
                        Column(
                            modifier = Modifier
                                .heightIn(max = 280.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (availableUpdate.releaseNotes.isEmpty()) {
                                Text(
                                    text = "新版本已发布，前往 GitHub Releases 下载并安装更新。",
                                    style = dialogType.sub,
                                    color = dialogColors.ink2,
                                )
                            } else {
                                availableUpdate.releaseNotes.forEach { note ->
                                    Text(
                                        text = "• $note",
                                        style = dialogType.sub,
                                        color = dialogColors.ink2,
                                    )
                                }
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                            Text("稍后再说", color = dialogColors.ink3)
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                val url = availableUpdate.downloadUrl
                                viewModel.dismissUpdateDialog()
                                if (url.startsWith("https://")) {
                                    openCustomTab(url)
                                }
                            },
                        ) {
                            Text("立即下载", color = dialogColors.accent, fontWeight = FontWeight.SemiBold)
                        }
                    },
                )
            }

            // Toast Pill Overlay
            val colors = SondyTheme.colors
            AnimatedVisibility(
                visible = uiState.toastMessage != null,
                enter = fadeIn(tween(150, easing = SondyMotion.Emphasized)) +
                    slideInVertically(tween(200, easing = SondyMotion.ExpressiveSnap)) { it / 2 },
                exit = fadeOut(tween(140)) + slideOutVertically(tween(150)) { it / 3 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 104.dp, start = 24.dp, end = 24.dp),
            ) {
                uiState.toastMessage?.let { msg ->
                    Surface(
                        shape = CircleShape,
                        color = colors.ink,
                        shadowElevation = 6.dp,
                    ) {
                        Text(
                            text = msg,
                            color = colors.paper,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MainAppScaffold(
    uiState: SondyUiState,
    playerState: PlayerUiState,
    auditionVoiceId: String?,
    viewModel: SondyAppViewModel,
    app: SondyApplication,
    openExternalHttps: (String) -> Unit,
    onForceDarkSystemBarsChanged: (Boolean) -> Unit,
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val chapterLiveProgress by viewModel.chapterLiveProgress.collectAsState()

    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: SondyRoutes.HOME
    LaunchedEffect(currentRoute) {
        onForceDarkSystemBarsChanged(currentRoute == SondyRoutes.COVER_CROP)
    }

    val currentTab = when (currentRoute) {
        SondyRoutes.HOME -> MainTab.HOME
        SondyRoutes.LIBRARY -> MainTab.LIBRARY
        SondyRoutes.PROFILE -> MainTab.PROFILE
        else -> null
    }
    val showDock = currentTab != null
    val showMiniPlayer = playerState.hasActiveTrack && playerState.cover != null &&
        (currentRoute == SondyRoutes.HOME ||
            currentRoute == SondyRoutes.LIBRARY ||
            currentRoute == SondyRoutes.PROFILE ||
            currentRoute.startsWith("book/"))

    // 1-tap TXT file picker
    val directTxtPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importTxtDirectly(
                context = context,
                uri = uri,
                onBookCreated = { bookId ->
                    navController.navigate(SondyRoutes.book(bookId))
                },
                onEncodingFailure = { msg ->
                    viewModel.showToast(msg)
                    navController.navigate(SondyRoutes.IMPORT)
                },
                onError = { msg ->
                    viewModel.showToast(msg)
                },
            )
        }
    }
    val launchDirectImport: () -> Unit = {
        directTxtPicker.launch(arrayOf("text/plain", "*/*"))
    }

    // Voice Pack (.sondyvoice) Import & Export SAF launchers
    val voicePackImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importVoicePackFromUri(context, uri)
        }
    }
    var pendingExportVoicePack by remember { mutableStateOf<SondyVoicePack?>(null) }
    val voicePackExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { destUri ->
        val target = pendingExportVoicePack
        pendingExportVoicePack = null
        if (destUri != null && target != null) {
            viewModel.exportVoicePackToUri(context, target.id, destUri) { _, msg ->
                viewModel.showToast(msg)
            }
        }
    }

    val shareVoicePack: (SondyVoicePack) -> Unit = { pack ->
        viewModel.prepareShareVoicePackFile(pack.id) { file, p ->
            runCatching {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "${p.name}.sondyvoice")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "分享音色包「${p.name}」"))
            }.onFailure {
                viewModel.showToast("无法打开系统分享面板")
            }
        }
    }

    val tabOrder: (String?) -> Int? = { r ->
        when (r) {
            SondyRoutes.HOME -> 0
            SondyRoutes.LIBRARY -> 1
            SondyRoutes.PROFILE -> 2
            else -> null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = SondyRoutes.HOME,
            modifier = Modifier.fillMaxSize(),
            enterTransition = {
                val from = tabOrder(initialState.destination.route)
                val to = tabOrder(targetState.destination.route)
                if (from != null && to != null) {
                    fadeIn(tween(180))
                } else {
                    slideInHorizontally(tween(260, easing = SondyMotion.Emphasized)) { it / 5 } + fadeIn(tween(220))
                }
            },
            exitTransition = {
                val from = tabOrder(initialState.destination.route)
                val to = tabOrder(targetState.destination.route)
                if (from != null && to != null) {
                    fadeOut(tween(140))
                } else {
                    fadeOut(tween(180))
                }
            },
            popEnterTransition = {
                fadeIn(tween(200))
            },
            popExitTransition = {
                slideOutHorizontally(tween(220, easing = SondyMotion.Emphasized)) { it / 5 } + fadeOut(tween(180))
            },
        ) {
            composable(SondyRoutes.HOME) {
                HomeScreen(
                    uiState = uiState,
                    playerState = playerState,
                    onOpenImport = launchDirectImport,
                    onLoadDebugSample = {
                        viewModel.createDebugSampleBook { bookId ->
                            navController.navigate(SondyRoutes.book(bookId))
                        }
                    },
                    onOpenGenerating = { navController.navigate(SondyRoutes.generating(it)) },
                    onPauseTask = { viewModel.pauseTask(it) },
                    onResumeTask = { viewModel.resumeTask(it) },
                    onOpenBook = { navController.navigate(SondyRoutes.book(it)) },
                    onOpenPlayer = { bookId ->
                        if (playerState.bookId == bookId && playerState.hasActiveTrack) {
                            navController.navigate(SondyRoutes.PLAYER)
                        } else if (viewModel.playBookChapter(bookId)) {
                            navController.navigate(SondyRoutes.PLAYER)
                        }
                    },
                    onTogglePlayer = { app.audioPlayer.togglePlayPause() },
                    onOpenLibraryTab = {
                        navController.navigate(SondyRoutes.LIBRARY) {
                            popUpTo(SondyRoutes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenVoices = { navController.navigate(SondyRoutes.VOICES) },
                    onOpenModels = { navController.navigate(SondyRoutes.MODELS) },
                )
            }

            composable(SondyRoutes.LIBRARY) {
                LibraryScreen(
                    uiState = uiState,
                    hasMiniPlayer = showMiniPlayer,
                    onToggleViewMode = { viewModel.setLibraryViewMode(it) },
                    onOpenImport = launchDirectImport,
                    onLoadDebugSample = {
                        viewModel.createDebugSampleBook { bookId ->
                            navController.navigate(SondyRoutes.book(bookId))
                        }
                    },
                    onOpenBook = { navController.navigate(SondyRoutes.book(it)) },
                    onReorderBooks = { viewModel.reorderLibraryBooks(it) },
                )
            }

            composable(SondyRoutes.PROFILE) {
                ProfileHubScreen(
                    uiState = uiState,
                    onOpenModels = { navController.navigate(SondyRoutes.MODELS) },
                    onOpenVoices = { navController.navigate(SondyRoutes.VOICES) },
                    onOpenGenerationSettings = { navController.navigate(SondyRoutes.GENERATION_SETTINGS) },
                    onOpenStorage = { navController.navigate(SondyRoutes.STORAGE) },
                    onOpenHelp = { navController.navigate(SondyRoutes.HELP) },
                    onOpenAbout = { navController.navigate(SondyRoutes.ABOUT) },
                    onSetTheme = { viewModel.setThemeMode(it) },
                    onOpenExternalUrl = openExternalHttps,
                )
            }

            composable(SondyRoutes.IMPORT) {
                ImportTxtScreen(
                    onBack = { navController.popBackStack() },
                    onImportUri = { uri, charset, onSuccess, onError ->
                        viewModel.importTxtUri(
                            context = context,
                            uri = uri,
                            charsetOption = charset,
                            onImported = onSuccess,
                            onError = onError,
                        )
                    },
                    onLoadDebugSample = {
                        viewModel.createDebugSampleBook { bookId ->
                            navController.navigate(SondyRoutes.book(bookId)) {
                                popUpTo(SondyRoutes.IMPORT) { inclusive = true }
                            }
                        }
                    },
                    onImportedSuccess = { navController.navigate(SondyRoutes.CREATE) },
                )
            }

            composable(SondyRoutes.CREATE) {
                CreateConfirmScreen(
                    uiState = uiState,
                    onBack = { navController.popBackStack() },
                    onUpdateTitle = { viewModel.updateDraftTitle(it) },
                    onAutoSplit = { viewModel.autoSplitDraftChapters() },
                    onUpdateSelection = { viewModel.updateDraftSelection(it) },
                    onUpdateMode = { viewModel.updateDraftNarrationMode(it) },
                    onSelectVoice = { v -> viewModel.updateDraftNarratorVoice(v.providerVoiceId, v.name) },
                    onRandomizeCover = { viewModel.randomizeDraftCover() },
                    onImportCover = { uri ->
                        viewModel.startCoverCrop(uri, null)
                        navController.navigate(SondyRoutes.COVER_CROP)
                    },
                    onOpenModels = { navController.navigate(SondyRoutes.MODELS) },
                    onConfirmStart = {
                        viewModel.confirmCreateBook(
                            onSavedAndQueued = { bookId ->
                                navController.navigate(SondyRoutes.generating(bookId)) {
                                    popUpTo(SondyRoutes.HOME) { inclusive = false }
                                }
                            },
                            onSavedEngineDisabled = { bookId, msg ->
                                viewModel.showToast(msg)
                                navController.navigate(SondyRoutes.book(bookId)) {
                                    popUpTo(SondyRoutes.HOME) { inclusive = false }
                                }
                            },
                        )
                    },
                )
            }

            composable(
                route = SondyRoutes.BOOK,
                arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
            ) { entry ->
                val bookId = entry.arguments?.getString("bookId").orEmpty()
                val item = uiState.books.firstOrNull { it.book.bookId == bookId }
                val roles by remember(bookId) { viewModel.observeRolesForBook(bookId) }.collectAsState(initial = emptyList())
                BookDetailScreen(
                    item = item,
                    roles = roles,
                    voices = uiState.voices,
                    auditionVoiceId = auditionVoiceId,
                    chapterArtifacts = uiState.chapterArtifacts,
                    chapterLiveProgress = chapterLiveProgress,
                    playerState = playerState,
                    hasMiniPlayer = showMiniPlayer,
                    onBack = { navController.popBackStack() },
                    onOpenGenerating = { navController.navigate(SondyRoutes.generating(it)) },
                    onOpenChapterWorkbench = { bid, chId ->
                        viewModel.openChapterWorkbench(bid, chId)
                        navController.navigate(SondyRoutes.chapter(bid, chId))
                    },
                    onSmartListen = { bid, targetChapterId ->
                        viewModel.startSmartListen(
                            bookId = bid,
                            targetChapterId = targetChapterId,
                            onPlayNow = { navController.navigate(SondyRoutes.PLAYER) },
                            onNeedModelConfig = { navController.navigate(SondyRoutes.MODELS) },
                        )
                    },
                    onStartChapters = { bid, chapterIds ->
                        viewModel.startCustomGeneration(
                            bookId = bid,
                            chapterIds = chapterIds,
                            mode = sondy.fasite.bluebridge.engine.GenerationRunMode.FULL,
                            forceReparse = false,
                            onNeedModelConfig = { navController.navigate(SondyRoutes.MODELS) },
                        )
                    },
                    onPauseTask = { viewModel.pauseTask(it) },
                    onResumeTask = { viewModel.resumeTask(it) },
                    onPlayChapter = { bid, chId ->
                        if (viewModel.playBookChapter(bid, chId)) {
                            navController.navigate(SondyRoutes.PLAYER)
                        }
                    },
                    onRetryChapter = { taskId, chId -> viewModel.retryChapter(taskId, chId) },
                    onOpenRoles = { navController.navigate(SondyRoutes.roles(it)) },
                    onUpdateNarrationMode = { bid, mode -> viewModel.updateBookNarrationMode(bid, mode) },
                    onAssignNarrator = { bid, voice -> viewModel.assignNarratorVoice(bid, voice) },
                    onToggleVoiceAudition = { voice -> viewModel.toggleVoiceAudition(voice) },
                    onRandomizeCover = { viewModel.randomizeBookCover(it) },
                    onImportCoverImage = { uri ->
                        viewModel.startCoverCrop(uri, bookId)
                        navController.navigate(SondyRoutes.COVER_CROP)
                    },
                    onRenameBook = { bid, title -> viewModel.renameBook(bid, title) },
                    onExportAudioToUri = { format, destUri ->
                        viewModel.exportBookAudioToUri(context, bookId, format, destUri) { _, msg ->
                            viewModel.showToast(msg)
                        }
                    },
                    onDeleteBook = { bid ->
                        viewModel.deleteBook(bid)
                        navController.popBackStack()
                    },
                )
            }

            composable(
                route = SondyRoutes.CHAPTER,
                arguments = listOf(
                    navArgument("bookId") { type = NavType.StringType },
                    navArgument("chapterId") { type = NavType.StringType },
                ),
            ) { entry ->
                val bookId = entry.arguments?.getString("bookId").orEmpty()
                val chapterId = entry.arguments?.getString("chapterId").orEmpty()
                val isBookBusy = uiState.activeTaskBooks.any { it.book.bookId == bookId }
                LaunchedEffect(bookId, chapterId) {
                    if (uiState.chapterWorkbench?.chapterId != chapterId) {
                        viewModel.openChapterWorkbench(bookId, chapterId)
                    }
                }
                ChapterWorkbenchScreen(
                    workbench = uiState.chapterWorkbench,
                    loading = uiState.workbenchLoading,
                    liveProgress = chapterLiveProgress[chapterId],
                    auditionVoiceId = auditionVoiceId,
                    auditioningSegmentId = uiState.auditioningSegmentId,
                    isTaskBusyForBook = isBookBusy,
                    hasMiniPlayer = showMiniPlayer,
                    onBack = {
                        viewModel.closeChapterWorkbench()
                        navController.popBackStack()
                    },
                    onGenerateChapter = {
                        viewModel.startCustomGeneration(
                            bookId = bookId,
                            chapterIds = listOf(chapterId),
                            mode = sondy.fasite.bluebridge.engine.GenerationRunMode.FULL,
                            forceReparse = false,
                            onNeedModelConfig = { navController.navigate(SondyRoutes.MODELS) },
                        )
                    },
                    onPlayWholeChapter = {
                        if (viewModel.playBookChapter(bookId, chapterId)) {
                            navController.navigate(SondyRoutes.PLAYER)
                        }
                    },
                    onPlayAllCachedSegments = {
                        viewModel.playWorkbenchCachedSegments(bookId, chapterId, null)
                    },
                    onAuditionSegment = { segId, forceRegen ->
                        viewModel.auditionWorkbenchSegment(bookId, chapterId, segId, forceRegen)
                    },
                    onSaveSegmentEdit = { segId, speakerId, emotion, newText ->
                        viewModel.updateWorkbenchSegment(bookId, chapterId, segId, speakerId, emotion, newText)
                    },
                    onAddCharacterAndAssign = { segId, name, voiceCat, emotion ->
                        viewModel.addCharacterAndAssignSegment(bookId, chapterId, segId, name, voiceCat, emotion)
                    },
                    onOpenRoles = { navController.navigate(SondyRoutes.roles(bookId)) },
                )
            }

            composable(
                route = SondyRoutes.GENERATING,
                arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
            ) { entry ->
                val bookId = entry.arguments?.getString("bookId").orEmpty()
                val item = uiState.books.firstOrNull { it.book.bookId == bookId }
                val roles by remember(bookId) { viewModel.observeRolesForBook(bookId) }.collectAsState(initial = emptyList())
                GeneratingTaskScreen(
                    item = item,
                    roles = roles,
                    chapterLiveProgress = chapterLiveProgress,
                    onBack = { navController.popBackStack() },
                    onPause = { viewModel.pauseTask(it) },
                    onResume = { viewModel.resumeTask(it) },
                    onRetryChapter = { taskId, chId -> viewModel.retryChapter(taskId, chId) },
                    onCancel = { viewModel.cancelTask(it) },
                    onPlayChapter = { bid, chId ->
                        if (viewModel.playBookChapter(bid, chId)) {
                            navController.navigate(SondyRoutes.PLAYER)
                        }
                    },
                    onOpenBook = { navController.navigate(SondyRoutes.book(it)) },
                    onOpenChapterWorkbench = { bid, chId ->
                        viewModel.openChapterWorkbench(bid, chId)
                        navController.navigate(SondyRoutes.chapter(bid, chId))
                    },
                    onOpenRoles = { navController.navigate(SondyRoutes.roles(it)) },
                )
            }

            composable(
                route = SondyRoutes.ROLES,
                arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
            ) { entry ->
                val bookId = entry.arguments?.getString("bookId").orEmpty()
                val item = uiState.books.firstOrNull { it.book.bookId == bookId }
                val roles by remember(bookId) { viewModel.observeRolesForBook(bookId) }.collectAsState(initial = emptyList())
                BookRolesScreen(
                    item = item,
                    roles = roles,
                    voices = uiState.voices,
                    auditionVoiceId = auditionVoiceId,
                    onBack = { navController.popBackStack() },
                    onAssignNarrator = { viewModel.assignNarratorVoice(bookId, it) },
                    onAssignRole = { bindingId, roleName, voice ->
                        viewModel.assignRoleVoice(bookId, bindingId, roleName, voice)
                    },
                    onToggleVoiceAudition = { viewModel.toggleVoiceAudition(it) },
                    onOpenVoicesLibrary = { navController.navigate(SondyRoutes.VOICES) },
                )
            }

            composable(SondyRoutes.PLAYER) {
                val activeBookChapters = uiState.books.firstOrNull { it.book.bookId == playerState.bookId }?.chapters.orEmpty()
                FullPlayerScreen(
                    playerState = playerState,
                    onDismiss = { navController.popBackStack() },
                    onOpenBook = { bid -> navController.navigate(SondyRoutes.book(bid)) },
                    onTogglePlay = { app.audioPlayer.togglePlayPause() },
                    onSeekTo = { app.audioPlayer.seekTo(it) },
                    onSeekBy = { app.audioPlayer.seekBy(it) },
                    onPrevChapter = { app.audioPlayer.previousChapter() },
                    onNextChapter = { app.audioPlayer.nextChapter() },
                    onSelectSpeed = { app.audioPlayer.setSpeed(it) },
                    onSelectSleepTimer = { app.audioPlayer.setSleepTimerMinutes(it) },
                    onSelectQueueChapter = { chId ->
                        val bid = playerState.bookId
                        if (!bid.isNullOrBlank()) viewModel.playBookChapter(bid, chId)
                    },
                    allBookChapters = activeBookChapters,
                    onOpenRoles = { bid -> navController.navigate(SondyRoutes.roles(bid)) },
                    onSmartListenChapter = { bid, chId ->
                        viewModel.startSmartListen(
                            bookId = bid,
                            targetChapterId = chId,
                            onNeedModelConfig = { navController.navigate(SondyRoutes.MODELS) },
                        )
                    },
                )
            }

            composable(SondyRoutes.VOICES) {
                VoicesScreen(
                    activePack = uiState.activeVoicePack,
                    allPackCount = uiState.voicePacks.size,
                    selectedTtsAdapter = uiState.selectedTtsProfile?.adapter,
                    auditionVoiceId = auditionVoiceId,
                    auditioningCustomVoiceId = uiState.auditioningCustomVoiceId,
                    onBack = {
                        viewModel.stopVoiceAudition()
                        navController.popBackStack()
                    },
                    onToggleAudition = { viewModel.toggleVoiceAudition(it) },
                    onOpenVoicePacks = { navController.navigate(SondyRoutes.VOICE_PACKS) },
                )
            }

            composable(SondyRoutes.VOICE_PACKS) {
                VoicePacksScreen(
                    packs = uiState.voicePacks,
                    activePackId = uiState.activeVoicePackId,
                    isBuiltinPack = { viewModel.isBuiltinPackId(it) },
                    onBack = { navController.popBackStack() },
                    onSelectPack = { viewModel.selectVoicePack(it) },
                    onOpenPackDetail = { navController.navigate(SondyRoutes.voicePackDetail(it)) },
                    onCreatePack = { name, author, desc, provider, models ->
                        viewModel.createVoicePack(name, author, desc, provider, models) { newId ->
                            navController.navigate(SondyRoutes.voicePackDetail(newId))
                        }
                    },
                    onDuplicatePack = { srcId, newName ->
                        viewModel.duplicateVoicePackAsCustom(srcId, newName) { newId ->
                            navController.navigate(SondyRoutes.voicePackDetail(newId))
                        }
                    },
                    onDeletePack = { viewModel.deleteVoicePack(it) },
                    onImportVoicePack = {
                        voicePackImporter.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
                    },
                    onExportVoicePack = { pack ->
                        pendingExportVoicePack = pack
                        val safeName = pack.name.replace(Regex("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]"), "_").take(48)
                        voicePackExporter.launch("$safeName${SondyVoicePack.FILE_EXTENSION}")
                    },
                    onShareVoicePack = shareVoicePack,
                )
            }

            composable(
                route = SondyRoutes.VOICE_PACK_DETAIL,
                arguments = listOf(navArgument("packId") { type = NavType.StringType }),
            ) { entry ->
                val packId = entry.arguments?.getString("packId").orEmpty()
                val pack = uiState.voicePacks.firstOrNull { it.id == packId }
                VoicePackDetailScreen(
                    pack = pack,
                    isBuiltin = viewModel.isBuiltinPackId(packId),
                    auditionVoiceId = auditionVoiceId,
                    auditioningCustomVoiceId = uiState.auditioningCustomVoiceId,
                    onBack = {
                        viewModel.stopVoiceAudition()
                        navController.popBackStack()
                    },
                    onToggleAudition = { viewModel.toggleVoiceAudition(it) },
                    onUpdateMeta = { name, author, desc, provider, models ->
                        viewModel.updateVoicePackMeta(packId, name, author, desc, provider, models)
                    },
                    onSaveVoice = { existingId, voiceEntry ->
                        viewModel.saveVoiceInPack(packId, existingId, voiceEntry)
                    },
                    onDeleteVoice = { voiceId -> viewModel.deleteVoiceInPack(packId, voiceId) },
                    onDuplicatePack = {
                        if (pack != null) {
                            viewModel.duplicateVoicePackAsCustom(pack.id, "${pack.name} · 自定义") { newId ->
                                navController.navigate(SondyRoutes.voicePackDetail(newId)) {
                                    popUpTo(SondyRoutes.VOICE_PACKS) { inclusive = false }
                                }
                            }
                        }
                    },
                    onSharePack = { if (pack != null) shareVoicePack(pack) },
                )
            }

            composable(SondyRoutes.MODELS) {
                ModelsScreen(
                    uiState = uiState,
                    onBack = { navController.popBackStack() },
                    onSelectProfile = { kind, id -> viewModel.selectModelProfile(kind, id) },
                    onTestConnection = { id, kind, url, model, adapter, key, cb ->
                        viewModel.testCustomModelConnection(id, kind, url, model, adapter, key, cb)
                    },
                    onSaveProfile = { id, kind, name, url, model, adapter, key, tested, msg, done ->
                        viewModel.saveCustomModelProfile(id, kind, name, url, model, adapter, key, tested, msg, done)
                    },
                    onDeleteProfile = { id, kind -> viewModel.deleteCustomModelProfile(id, kind) },
                )
            }

            composable(SondyRoutes.GENERATION_SETTINGS) {
                GenerationSettingsScreen(
                    uiState = uiState,
                    onBack = { navController.popBackStack() },
                    onSetDefaultNarrationMode = { viewModel.setDefaultNarrationMode(it) },
                    onSetAutoPlayOnReady = { viewModel.setAutoPlayOnReady(it) },
                    onSetDefaultPlaybackSpeed = { viewModel.setDefaultPlaybackSpeed(it) },
                )
            }

            composable(SondyRoutes.STORAGE) {
                StorageManagementScreen(
                    uiState = uiState,
                    onBack = { navController.popBackStack() },
                    onClearCache = { viewModel.clearLocalCache() },
                    onDeleteAllBooks = { viewModel.deleteAllBooks() },
                )
            }

            composable(SondyRoutes.HELP) {
                HelpGuideScreen(
                    onBack = { navController.popBackStack() },
                    onOpenModels = { navController.navigate(SondyRoutes.MODELS) },
                    onOpenVoices = { navController.navigate(SondyRoutes.VOICE_PACKS) },
                    onReplayOnboarding = { viewModel.reopenOnboarding() },
                    onOpenExternalUrl = openExternalHttps,
                )
            }

            composable(SondyRoutes.ABOUT) {
                AboutScreen(
                    onBack = { navController.popBackStack() },
                    onOpenCredits = { navController.navigate(SondyRoutes.CREDITS) },
                    onOpenPrivacy = { navController.navigate(SondyRoutes.PRIVACY) },
                    onOpenExternalUrl = openExternalHttps,
                    onCheckUpdates = { cb -> viewModel.checkForUpdates(cb) },
                )
            }

            composable(SondyRoutes.CREDITS) {
                OpenSourceCreditsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenUrl = openExternalHttps,
                )
            }

            composable(SondyRoutes.PRIVACY) {
                LegalDocumentScreen(
                    document = SondyOpenSourceCatalog.privacyDocument,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(SondyRoutes.COVER_CROP) {
                val pending = uiState.pendingCoverCrop
                if (pending == null) {
                    LaunchedEffect(Unit) { navController.popBackStack() }
                } else {
                    CoverCropScreen(
                        sourceUri = pending.sourceUri,
                        onDecodeBitmap = { uri -> viewModel.decodeCoverCropBitmap(context, uri) },
                        onCancel = {
                            viewModel.cancelCoverCrop()
                            navController.popBackStack()
                        },
                        onConfirmCrop = { bitmap, left, top, width, height ->
                            viewModel.applyCroppedCover(bitmap, left, top, width, height) {
                                navController.popBackStack()
                            }
                        },
                    )
                }
            }
        }

        // Persistent Mini Player
        AnimatedVisibility(
            visible = showMiniPlayer,
            enter = fadeIn(tween(180)) + slideInVertically(tween(240, easing = SondyMotion.Emphasized)) { it },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (showDock) 82.dp else 14.dp, start = 16.dp, end = 16.dp),
        ) {
            playerState.cover?.let { cover ->
                SondyMiniPlayer(
                    bookTitle = playerState.bookTitle,
                    chapterLabel = playerState.chapterTitle.ifBlank { "第 ${playerState.chapterIndex} 章" },
                    cover = cover,
                    isPlaying = playerState.isPlaying,
                    progress = if (playerState.durationMs > 0L) {
                        (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f,
                    onOpenPlayer = { navController.navigate(SondyRoutes.PLAYER) },
                    onTogglePlay = { app.audioPlayer.togglePlayPause() },
                    onPrevious = { app.audioPlayer.previousChapter() },
                    onNext = { app.audioPlayer.nextChapter() },
                )
            }
        }

        // Floating Bottom Navigation Dock
        if (showDock && currentTab != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                SondyFloatingDock(
                    currentTab = currentTab,
                    onSelectTab = { tab ->
                        navController.navigate(tab.route) {
                            popUpTo(SondyRoutes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onCreateClick = launchDirectImport,
                )
            }
        }
    }
}
