package sondy.fasite.bluebridge.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.view.WindowCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.delay
import sondy.fasite.bluebridge.SondyAppViewModel
import sondy.fasite.bluebridge.SondyApplication
import sondy.fasite.bluebridge.designsystem.*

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
    const val SUBSCRIPTION = "subscription"
    const val CHECKOUT = "checkout"
    const val ORDERS = "orders"
    const val USAGE = "usage"
    const val REDEEM = "redeem"
    const val VOICES = "voices"
    const val MODELS = "models"
    const val SETTINGS = "settings"
    const val ANNOUNCEMENTS = "announcements"
    const val ABOUT = "about"
    const val TERMS = "terms"
    const val PRIVACY = "privacy"
    const val COVER_CROP = "cover_crop"

    fun book(bookId: String) = "book/$bookId"
    fun chapter(bookId: String, chapterId: String) = "chapter/$bookId/$chapterId"
    fun generating(bookId: String) = "generating/$bookId"
    fun roles(bookId: String) = "roles/$bookId"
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
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onAppForegrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showSplash by remember { mutableStateOf(true) }
    LaunchedEffect(uiState.isBooting) {
        if (!uiState.isBooting) {
            delay(280L)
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
        // Light (white) status bar icons whenever the top area is dark (Splash, Login hero, CoverCrop, or Dark Theme)
        val useLightStatusBarIcons = showSplash || !uiState.isSignedIn || forceDarkSystemBars || isDarkTheme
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
            if (!uiState.isSignedIn) {
                LaunchedEffect(Unit) { forceDarkSystemBars = false }
                WelcomeAuthScreen(
                    authBusy = uiState.authBusy,
                    awaitingBrowserOAuth = uiState.awaitingBrowserOAuth,
                    authError = uiState.authError,
                    onStartGitHubLogin = { viewModel.startGitHubOAuth(openCustomTab) },
                    onCancelWaiting = { viewModel.cancelWaitingOAuth() },
                    onDismissError = { viewModel.clearAuthError() },
                )
            } else {
                SignedInScaffold(
                    uiState = uiState,
                    playerState = playerState,
                    auditionVoiceId = auditionVoiceId,
                    viewModel = viewModel,
                    app = app,
                    openExternalHttps = openCustomTab,
                    onForceDarkSystemBarsChanged = { forceDarkSystemBars = it },
                )
            }

            if (uiState.authSuccessWelcomeName != null) {
                AuthWelcomeSuccessOverlay(
                    userName = uiState.authSuccessWelcomeName!!,
                    onDone = { viewModel.dismissAuthWelcome() },
                )
            }

            SondySplashOverlay(visible = showSplash)

            // Unseen Announcement Modal Dialog: non-dismissible scrim + 3s button lock
            val unseenAnnouncement = uiState.pendingPopupAnnouncement
            if (!showSplash && uiState.isSignedIn && unseenAnnouncement != null) {
                AnnouncementBlockingModal(
                    announcement = unseenAnnouncement,
                    dateLabel = viewModel.serverClock.formatDateCn(unseenAnnouncement.startAt),
                    onConfirmRead = { viewModel.markAnnouncementSeen(unseenAnnouncement.id) },
                )
            }

            // Automatic GitHub Releases Update Dialog (shown once per launch when newer version exists)
            val availableUpdate = uiState.availableUpdate
            if (!showSplash && unseenAnnouncement == null && availableUpdate != null && availableUpdate.hasUpdate && !uiState.updateDialogDismissed) {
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
                                    text = "新版本已发布，前往下载并安装更新。",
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

            // Toast Pill Overlay (snappy rise + fade)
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
private fun SignedInScaffold(
    uiState: sondy.fasite.bluebridge.SondyUiState,
    playerState: sondy.fasite.bluebridge.player.PlayerUiState,
    auditionVoiceId: String?,
    viewModel: SondyAppViewModel,
    app: SondyApplication,
    openExternalHttps: (String) -> Unit,
    onForceDarkSystemBarsChanged: (Boolean) -> Unit,
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val chapterLiveProgress by viewModel.chapterLiveProgress.collectAsState()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onAppForegrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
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

    // Direct 1-tap TXT file picker (skips empty ImportTxtScreen & heavy CreateConfirmScreen)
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

    val tabOrder: (String?) -> Int? = { r ->
        when (r) {
            SondyRoutes.HOME -> 0
            SondyRoutes.LIBRARY -> 1
            SondyRoutes.PROFILE -> 2
            else -> null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SondyTheme.colors.paper),
    ) {
        SondyPredictiveBackContainer(
            enabled = currentTab == null && navController.previousBackStackEntry != null,
            onBack = {
                if (currentRoute == SondyRoutes.CHECKOUT) {
                    viewModel.clearCheckout()
                } else if (currentRoute == SondyRoutes.COVER_CROP) {
                    viewModel.cancelCoverCrop()
                }
                navController.popBackStack()
            },
        ) {
            NavHost(
                navController = navController,
                startDestination = SondyRoutes.HOME,
                modifier = Modifier
                    .fillMaxSize()
                    .background(SondyTheme.colors.paper),
                enterTransition = {
                    val target = targetState.destination.route
                    val initial = initialState.destination.route
                    val fromIdx = tabOrder(initial)
                    val toIdx = tabOrder(target)
                    when {
                        target == SondyRoutes.PLAYER -> SondyMotion.modalEnter()
                        fromIdx != null && toIdx != null -> SondyMotion.tabSlideEnter(if (toIdx >= fromIdx) 1 else -1)
                        else -> SondyMotion.pushEnter()
                    }
                },
                exitTransition = {
                    val target = targetState.destination.route
                    val initial = initialState.destination.route
                    val fromIdx = tabOrder(initial)
                    val toIdx = tabOrder(target)
                    when {
                        target == SondyRoutes.PLAYER -> SondyMotion.pushExit()
                        fromIdx != null && toIdx != null -> SondyMotion.tabSlideExit(if (toIdx >= fromIdx) 1 else -1)
                        else -> SondyMotion.pushExit()
                    }
                },
                popEnterTransition = {
                    val initial = initialState.destination.route
                    val target = targetState.destination.route
                    val fromIdx = tabOrder(initial)
                    val toIdx = tabOrder(target)
                    when {
                        fromIdx != null && toIdx != null -> SondyMotion.tabSlideEnter(if (toIdx >= fromIdx) 1 else -1)
                        else -> SondyMotion.popEnter()
                    }
                },
                popExitTransition = {
                    val initial = initialState.destination.route
                    val target = targetState.destination.route
                    val fromIdx = tabOrder(initial)
                    val toIdx = tabOrder(target)
                    when {
                        initial == SondyRoutes.PLAYER -> SondyMotion.modalExit()
                        fromIdx != null && toIdx != null -> SondyMotion.tabSlideExit(if (toIdx >= fromIdx) 1 else -1)
                        else -> SondyMotion.popExit()
                    }
                },
            ) {
            composable(SondyRoutes.HOME) {
                HomeScreen(
                    uiState = uiState,
                    playerState = playerState,
                    serverClock = viewModel.serverClock,
                    onOpenImport = launchDirectImport,
                    onLoadDebugSample = {
                        viewModel.createDebugSampleBook { bookId ->
                            navController.navigate(SondyRoutes.book(bookId))
                        }
                    },
                    onOpenQuota = { navController.navigate(SondyRoutes.USAGE) },
                    onOpenGenerating = { bookId -> navController.navigate(SondyRoutes.generating(bookId)) },
                    onPauseTask = { viewModel.pauseTask(it) },
                    onResumeTask = { viewModel.resumeTask(it) },
                    onOpenBook = { bookId -> navController.navigate(SondyRoutes.book(bookId)) },
                    onOpenPlayer = { bookId ->
                        if (viewModel.playBookChapter(bookId)) {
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
                    onOpenAnnouncements = { navController.navigate(SondyRoutes.ANNOUNCEMENTS) },
                    onOpenVoices = { navController.navigate(SondyRoutes.VOICES) },
                    onOpenSubscription = { navController.navigate(SondyRoutes.SUBSCRIPTION) },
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
                    onOpenBook = { bookId -> navController.navigate(SondyRoutes.book(bookId)) },
                    onReorderBooks = { orderedIds -> viewModel.reorderLibraryBooks(orderedIds) },
                )
            }

            composable(SondyRoutes.PROFILE) {
                ProfileScreen(
                    uiState = uiState,
                    serverClock = viewModel.serverClock,
                    onOpenSubscription = { navController.navigate(SondyRoutes.SUBSCRIPTION) },
                    onOpenUsage = { navController.navigate(SondyRoutes.USAGE) },
                    onOpenRedeem = {
                        viewModel.loadOrders(false)
                        navController.navigate(SondyRoutes.REDEEM)
                    },
                    onOpenOrders = {
                        viewModel.loadOrders(false)
                        navController.navigate(SondyRoutes.ORDERS)
                    },
                    onOpenModels = { navController.navigate(SondyRoutes.MODELS) },
                    onOpenVoices = { navController.navigate(SondyRoutes.VOICES) },
                    onOpenAnnouncements = { navController.navigate(SondyRoutes.ANNOUNCEMENTS) },
                    onOpenSettings = { navController.navigate(SondyRoutes.SETTINGS) },
                    onRefresh = { viewModel.refreshAllRemoteData() },
                )
            }

            composable(SondyRoutes.IMPORT) {
                ImportTxtScreen(
                    onBack = { navController.popBackStack() },
                    onImportUri = { uri, charset, onOk, onErr ->
                        viewModel.importTxtUri(context, uri, charset, onOk, onErr)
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
                    onSelectVoice = { v -> viewModel.updateDraftNarratorVoice(v.providerVoiceId.ifBlank { v.voiceId }, v.name) },
                    onRandomizeCover = { viewModel.randomizeDraftCover() },
                    onImportCover = { uri ->
                        viewModel.startCoverCrop(uri, targetBookId = null)
                        navController.navigate(SondyRoutes.COVER_CROP)
                    },
                    onOpenModels = { navController.navigate(SondyRoutes.MODELS) },
                    onConfirmStart = {
                        viewModel.confirmCreateBook(
                            onSavedAndQueued = { bookId ->
                                navController.navigate(SondyRoutes.generating(bookId)) {
                                    popUpTo(SondyRoutes.HOME)
                                }
                            },
                            onSavedEngineDisabled = { bookId, msg ->
                                viewModel.showToast(msg)
                                navController.navigate(SondyRoutes.book(bookId)) {
                                    popUpTo(SondyRoutes.HOME)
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
                val roles by viewModel.observeRolesForBook(bookId).collectAsState(initial = emptyList())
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
                    onOpenChapterWorkbench = { bId, chId ->
                        viewModel.openChapterWorkbench(bId, chId)
                        navController.navigate(SondyRoutes.chapter(bId, chId))
                    },
                    onSmartListen = { bId, chId ->
                        viewModel.startSmartListen(bId, chId) {
                            navController.navigate(SondyRoutes.PLAYER)
                        }
                    },
                    onStartChapters = { targetBookId, chIds ->
                        viewModel.startCustomGeneration(
                            bookId = targetBookId,
                            chapterIds = chIds,
                            mode = sondy.fasite.bluebridge.engine.GenerationRunMode.FULL,
                            forceReparse = false,
                        )
                    },
                    onPauseTask = { viewModel.pauseTask(it) },
                    onResumeTask = { viewModel.resumeTask(it) },
                    onPlayChapter = { bId, chId ->
                        if (viewModel.playBookChapter(bId, chId)) {
                            navController.navigate(SondyRoutes.PLAYER)
                        }
                    },
                    onRetryChapter = { tId, chId -> viewModel.retryChapter(tId, chId) },
                    onOpenRoles = { navController.navigate(SondyRoutes.roles(it)) },
                    onUpdateNarrationMode = { bId, mode -> viewModel.updateBookNarrationMode(bId, mode) },
                    onAssignNarrator = { bId, v -> viewModel.assignNarratorVoice(bId, v) },
                    onToggleVoiceAudition = { v -> viewModel.toggleVoiceAudition(v) },
                    onRandomizeCover = { viewModel.randomizeBookCover(it) },
                    onImportCoverImage = { uri ->
                        viewModel.startCoverCrop(uri, targetBookId = bookId)
                        navController.navigate(SondyRoutes.COVER_CROP)
                    },
                    onRenameBook = { id, title -> viewModel.renameBook(id, title) },
                    onExportAudioToUri = { format, destUri ->
                        viewModel.exportBookAudioToUri(context, bookId, format, destUri) { _, msg ->
                            viewModel.showToast(msg)
                        }
                    },
                    onDeleteBook = { viewModel.deleteBook(it) },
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
                val bookItem = uiState.books.firstOrNull { it.book.bookId == bookId }
                val latestState = bookItem?.latestTask?.taskState
                val isBookBusy = latestState == sondy.fasite.bluebridge.engine.TaskState.RUNNING.name ||
                    latestState == sondy.fasite.bluebridge.engine.TaskState.QUEUED.name
                LaunchedEffect(bookId, chapterId) {
                    if (uiState.chapterWorkbench?.chapterId != chapterId) {
                        viewModel.openChapterWorkbench(bookId, chapterId)
                    }
                }
                DisposableEffect(chapterId) {
                    onDispose { viewModel.stopVoiceAudition() }
                }
                ChapterWorkbenchScreen(
                    workbench = uiState.chapterWorkbench?.takeIf { it.chapterId == chapterId },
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
                        )
                    },
                    onPlayWholeChapter = {
                        if (viewModel.playBookChapter(bookId, chapterId)) {
                            navController.navigate(SondyRoutes.PLAYER)
                        }
                    },
                    onPlayAllCachedSegments = {
                        viewModel.playWorkbenchCachedSegments(bookId, chapterId)
                    },
                    onAuditionSegment = { segId, forceRegen ->
                        viewModel.auditionWorkbenchSegment(bookId, chapterId, segId, forceRegen)
                    },
                    onSaveSegmentEdit = { segId, spkId, emo, txt ->
                        viewModel.updateWorkbenchSegment(bookId, chapterId, segId, spkId, emo, txt)
                    },
                    onAddCharacterAndAssign = { segId, name, cat, emo ->
                        viewModel.addCharacterAndAssignSegment(bookId, chapterId, segId, name, cat, emo)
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
                val roles by viewModel.observeRolesForBook(bookId).collectAsState(initial = emptyList())
                GeneratingTaskScreen(
                    item = item,
                    roles = roles,
                    chapterLiveProgress = chapterLiveProgress,
                    isOffline = uiState.isOffline,
                    serverClock = viewModel.serverClock,
                    onBack = { navController.popBackStack() },
                    onPause = { viewModel.pauseTask(it) },
                    onResume = { viewModel.resumeTask(it) },
                    onRetryChapter = { tId, chId -> viewModel.retryChapter(tId, chId) },
                    onCancel = { viewModel.cancelTask(it) },
                    onPlayChapter = { bId, chId ->
                        if (viewModel.playBookChapter(bId, chId)) {
                            navController.navigate(SondyRoutes.PLAYER)
                        }
                    },
                    onOpenBook = { navController.navigate(SondyRoutes.book(it)) },
                    onOpenChapterWorkbench = { bId, chId ->
                        viewModel.openChapterWorkbench(bId, chId)
                        navController.navigate(SondyRoutes.chapter(bId, chId))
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
                val roles by viewModel.observeRolesForBook(bookId).collectAsState(initial = emptyList())
                BookRolesScreen(
                    item = item,
                    roles = roles,
                    voices = uiState.voices,
                    auditionVoiceId = auditionVoiceId,
                    onBack = { navController.popBackStack() },
                    onAssignNarrator = { v -> viewModel.assignNarratorVoice(bookId, v) },
                    onAssignRole = { bindId, rName, v -> viewModel.assignRoleVoice(bookId, bindId, rName, v) },
                    onToggleVoiceAudition = { v -> viewModel.toggleVoiceAudition(v) },
                    onOpenVoicesLibrary = { navController.navigate(SondyRoutes.VOICES) },
                )
            }

            composable(SondyRoutes.PLAYER) {
                val activeBookChapters = uiState.books
                    .firstOrNull { it.book.bookId == playerState.bookId }
                    ?.chapters
                    .orEmpty()
                FullPlayerScreen(
                    playerState = playerState,
                    allBookChapters = activeBookChapters,
                    onDismiss = { navController.popBackStack() },
                    onOpenBook = { bId ->
                        navController.navigate(SondyRoutes.book(bId)) {
                            popUpTo(SondyRoutes.PLAYER) { inclusive = true }
                        }
                    },
                    onOpenRoles = { bId ->
                        navController.navigate(SondyRoutes.roles(bId))
                    },
                    onSmartListenChapter = { bId, chId ->
                        viewModel.startSmartListen(bId, chId)
                    },
                    onTogglePlay = { app.audioPlayer.togglePlayPause() },
                    onSeekTo = { app.audioPlayer.seekTo(it) },
                    onSeekBy = { app.audioPlayer.seekBy(it) },
                    onPrevChapter = { app.audioPlayer.previousChapter() },
                    onNextChapter = { app.audioPlayer.nextChapter() },
                    onSelectSpeed = {
                        app.audioPlayer.setSpeed(it)
                        viewModel.showToast("${it}× 倍速")
                    },
                    onSelectSleepTimer = { mins ->
                        app.audioPlayer.setSleepTimerMinutes(mins)
                        viewModel.showToast(if (mins == null) "已关闭定时" else "$mins 分钟后暂停")
                    },
                    onSelectQueueChapter = { app.audioPlayer.selectQueueChapter(it) },
                )
            }

            composable(SondyRoutes.SUBSCRIPTION) {
                LaunchedEffect(Unit) { viewModel.refreshQuotaFromServer() }
                SubscriptionCenterScreen(
                    uiState = uiState,
                    serverClock = viewModel.serverClock,
                    onBack = { navController.popBackStack() },
                    onRefresh = { viewModel.refreshCommerceData() },
                    onOpenUsage = { navController.navigate(SondyRoutes.USAGE) },
                    onOpenOrders = {
                        viewModel.loadOrders(false)
                        navController.navigate(SondyRoutes.ORDERS)
                    },
                    onOpenRedeem = {
                        viewModel.loadOrders(false)
                        navController.navigate(SondyRoutes.REDEEM)
                    },
                    onStartCheckout = { action, plan ->
                        viewModel.startCheckout(action, plan)
                        navController.navigate(SondyRoutes.CHECKOUT)
                    },
                )
            }

            composable(SondyRoutes.CHECKOUT) {
                CheckoutScreen(
                    uiState = uiState,
                    serverClock = viewModel.serverClock,
                    onBack = {
                        viewModel.clearCheckout()
                        navController.popBackStack()
                    },
                    onRetryQuote = {
                        uiState.checkout?.let { viewModel.startCheckout(it.action, it.targetPlan) }
                    },
                    onSubmitRedemption = { code, onCompleted ->
                        viewModel.submitRedemptionPayment(code, onCompleted)
                    },
                    onRefreshOrderStatus = { onCompleted ->
                        viewModel.refreshCheckoutOrderStatus(onCompleted)
                    },
                    onDone = {
                        viewModel.clearCheckout()
                        navController.popBackStack()
                    },
                )
            }

            composable(SondyRoutes.ORDERS) {
                OrdersHistoryScreen(
                    uiState = uiState,
                    serverClock = viewModel.serverClock,
                    onBack = { navController.popBackStack() },
                    onRefresh = { viewModel.loadOrders(false) },
                    onLoadMore = { viewModel.loadOrders(true) },
                    onResumeOrder = { ord ->
                        viewModel.resumeExistingOrderForPayment(ord)
                        navController.navigate(SondyRoutes.CHECKOUT)
                    },
                    onRefreshOrder = { viewModel.refreshSingleOrder(it) },
                    onCancelOrder = { viewModel.cancelPendingOrder(it) },
                )
            }

            composable(SondyRoutes.USAGE) {
                LaunchedEffect(Unit) { viewModel.refreshQuotaFromServer() }
                UsageQuotaScreen(
                    uiState = uiState,
                    serverClock = viewModel.serverClock,
                    onBack = { navController.popBackStack() },
                    onOpenSubscription = { navController.navigate(SondyRoutes.SUBSCRIPTION) },
                    onRefresh = {
                        viewModel.refreshQuotaFromServer()
                        viewModel.refreshAllRemoteData()
                    },
                )
            }

            composable(SondyRoutes.REDEEM) {
                RedeemEntryScreen(
                    uiState = uiState,
                    onBack = { navController.popBackStack() },
                    onRefresh = { viewModel.refreshCommerceData() },
                    onOpenSubscription = { navController.navigate(SondyRoutes.SUBSCRIPTION) },
                    onStartCheckout = { action, plan ->
                        viewModel.startCheckout(action, plan)
                        navController.navigate(SondyRoutes.CHECKOUT)
                    },
                    onOpenOrderCheckout = { ord ->
                        viewModel.resumeExistingOrderForPayment(ord)
                        navController.navigate(SondyRoutes.CHECKOUT)
                    },
                    onCancelOrder = { viewModel.cancelPendingOrder(it) },
                )
            }

            composable(SondyRoutes.VOICES) {
                DisposableEffect(Unit) {
                    onDispose { viewModel.stopVoiceAudition() }
                }
                VoicesScreen(
                    voices = uiState.voices,
                    auditionVoiceId = auditionVoiceId,
                    hasMore = !uiState.voicesNextCursor.isNullOrBlank(),
                    loadingMore = uiState.loadingMoreVoices,
                    onBack = { navController.popBackStack() },
                    onToggleAudition = { viewModel.toggleVoiceAudition(it) },
                    onRefresh = { viewModel.refreshPublicRemoteData() },
                    onLoadMore = { viewModel.loadMoreVoices() },
                )
            }

            composable(SondyRoutes.MODELS) {
                CustomModelsScreen(
                    uiState = uiState,
                    onBack = { navController.popBackStack() },
                    onOpenSubscription = { navController.navigate(SondyRoutes.SUBSCRIPTION) },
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

            composable(SondyRoutes.SETTINGS) {
                SettingsScreen(
                    uiState = uiState,
                    onBack = { navController.popBackStack() },
                    onSetTheme = { viewModel.setThemeMode(it) },
                    onClearCache = { viewModel.clearLocalCache() },
                    onDeleteAllBooks = { viewModel.deleteAllBooks() },
                    onCheckUpdates = { viewModel.checkForUpdates(it) },
                    onOpenDownloadUrl = openExternalHttps,
                    onOpenModels = { navController.navigate(SondyRoutes.MODELS) },
                    onOpenRedeem = {
                        viewModel.loadOrders(false)
                        navController.navigate(SondyRoutes.REDEEM)
                    },
                    onOpenAbout = { navController.navigate(SondyRoutes.ABOUT) },
                    onOpenPrivacy = { navController.navigate(SondyRoutes.PRIVACY) },
                    onOpenTerms = { navController.navigate(SondyRoutes.TERMS) },
                    onLogout = { viewModel.logout() },
                )
            }

            composable(SondyRoutes.ABOUT) {
                AboutScreen(
                    uiState = uiState,
                    onBack = { navController.popBackStack() },
                    onOpenTerms = { navController.navigate(SondyRoutes.TERMS) },
                    onOpenPrivacy = { navController.navigate(SondyRoutes.PRIVACY) },
                )
            }

            composable(SondyRoutes.TERMS) {
                LegalDocumentScreen(
                    document = SondyLegalDocuments.termsOfService,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(SondyRoutes.PRIVACY) {
                LegalDocumentScreen(
                    document = SondyLegalDocuments.privacyPolicy,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(SondyRoutes.ANNOUNCEMENTS) {
                AnnouncementsScreen(
                    uiState = uiState,
                    serverClock = viewModel.serverClock,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(SondyRoutes.COVER_CROP) {
                CoverCropScreen(
                    sourceUri = uiState.pendingCoverCrop?.sourceUri,
                    onDecodeBitmap = { uri -> viewModel.decodeCoverCropBitmap(context, uri) },
                    onCancel = {
                        viewModel.cancelCoverCrop()
                        navController.popBackStack()
                    },
                    onConfirmCrop = { bitmap, leftFrac, topFrac, widthFrac, heightFrac ->
                        viewModel.applyCroppedCover(
                            sourceBitmap = bitmap,
                            leftFrac = leftFrac,
                            topFrac = topFrac,
                            widthFrac = widthFrac,
                            heightFrac = heightFrac,
                        ) {
                            navController.popBackStack()
                        }
                    },
                )
            }
        }
        }

        // Mini-Player (smooth animated entrance/exit)
        AnimatedVisibility(
            visible = showMiniPlayer,
            enter = SondyMotion.dockEnter(),
            exit = SondyMotion.dockExit(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = if (showDock) 86.dp else 16.dp),
        ) {
            playerState.cover?.let { activeCover ->
                SondyMiniPlayer(
                    bookTitle = playerState.bookTitle,
                    chapterLabel = "第 ${playerState.chapterIndex} 章 · ${playerState.chapterTitle}",
                    cover = activeCover,
                    isPlaying = playerState.isPlaying,
                    progress = playerState.progress,
                    onOpenPlayer = { navController.navigate(SondyRoutes.PLAYER) },
                    onTogglePlay = { app.audioPlayer.togglePlayPause() },
                    onPrevious = {
                        if (app.audioPlayer.previousChapter()) viewModel.showToast("上一章")
                    },
                    onNext = {
                        if (app.audioPlayer.nextChapter()) viewModel.showToast("下一章")
                    },
                )
            }
        }

        // Floating M3 Expressive Dock (smooth spring entrance/exit on root tabs)
        var lastKnownTab by remember { mutableStateOf(MainTab.HOME) }
        if (currentTab != null) lastKnownTab = currentTab
        AnimatedVisibility(
            visible = showDock && currentTab != null,
            enter = SondyMotion.dockEnter(),
            exit = SondyMotion.dockExit(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            SondyFloatingDock(
                currentTab = lastKnownTab,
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

/**
 * Unseen Announcement Modal Dialog:
 * - Shown once per announcement ID.
 * - Background tap and back-press dismissal are disabled.
 * - Primary confirm button is locked for 3 seconds to prevent accidental instant skipping.
 */
@Composable
private fun AnnouncementBlockingModal(
    announcement: sondy.fasite.bluebridge.network.dto.AnnouncementDto,
    dateLabel: String,
    onConfirmRead: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography

    Dialog(
        onDismissRequest = onConfirmRead,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surface2,
            border = BorderStroke(1.dp, colors.line2),
            shadowElevation = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SondyBadge(text = "公告", tone = BadgeTone.ACCENT)
                    if (dateLabel.isNotBlank() && dateLabel != "—") {
                        Text(text = dateLabel, style = type.caption, color = colors.ink3)
                    }
                }

                Text(
                    text = announcement.title,
                    fontFamily = type.serifFamily,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.ink,
                )

                HorizontalDivider(color = colors.line)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = announcement.body,
                        style = type.body.copy(fontSize = 14.5.sp, lineHeight = 23.sp),
                        color = colors.ink2,
                    )
                }

                Spacer(Modifier.height(2.dp))

                SondyButton(
                    text = "我知道了",
                    style = ButtonStyle.PRIMARY,
                    height = 48.dp,
                    onClick = onConfirmRead,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
