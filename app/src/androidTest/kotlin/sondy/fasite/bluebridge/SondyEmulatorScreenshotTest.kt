package sondy.fasite.bluebridge

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sondy.fasite.bluebridge.data.cover.CoverGenerator
import sondy.fasite.bluebridge.data.db.BookEntity
import sondy.fasite.bluebridge.data.db.ChapterEntity
import sondy.fasite.bluebridge.data.db.ModelProfileEntity
import sondy.fasite.bluebridge.data.db.RoleBindingEntity
import sondy.fasite.bluebridge.data.db.TaskEntity
import sondy.fasite.bluebridge.data.prefs.ThemeMode
import sondy.fasite.bluebridge.data.storage.StorageStats
import sondy.fasite.bluebridge.designsystem.MainTab
import sondy.fasite.bluebridge.designsystem.SondyAppTheme
import sondy.fasite.bluebridge.designsystem.SondyFloatingDock
import sondy.fasite.bluebridge.designsystem.SondyMiniPlayer
import sondy.fasite.bluebridge.engine.GenerationStage
import sondy.fasite.bluebridge.engine.TaskState
import sondy.fasite.bluebridge.network.ServerClock
import sondy.fasite.bluebridge.network.dto.*
import sondy.fasite.bluebridge.player.PlayerUiState
import sondy.fasite.bluebridge.ui.*
import java.io.File
import java.io.FileOutputStream

/**
 * Full-screen Compose rendering & visual screenshot capture suite run on Android 12+ Emulator in CI.
 * Captures every major Sondy screen in both Light and Dark Resonance themes.
 */
@RunWith(AndroidJUnit4::class)
class SondyEmulatorScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val clock = ServerClock { 1796459520000L } // 2026-12-05T08:32:00Z

    private fun fixtureUiState(): SondyUiState {
        val now = 1796459520000L
        val c1 = CoverGenerator.pickCover("雨夜书店", 0)
        val c2 = CoverGenerator.pickCover("雾港来信", 1)
        val c3 = CoverGenerator.pickCover("长明灯", 2)

        val b1 = BookEntity("b1", "u1", "雨夜书店", "沈青", "/tmp/b1.txt", "sha1", 96400, c1.paletteId, c1.layoutId, 0, createdAt = now, updatedAt = now)
        val b2 = BookEntity("b2", "u1", "雾港来信", "林远", "/tmp/b2.txt", "sha2", 186200, c2.paletteId, c2.layoutId, 1, createdAt = now, updatedAt = now, lastListenedChapterId = "b2_c1", lastListenedPositionMs = 142000L)
        val b3 = BookEntity("b3", "u1", "长明灯", "陆川", "/tmp/b3.txt", "sha3", 64100, c3.paletteId, c3.layoutId, 2, createdAt = now, updatedAt = now)

        val b1Chaps = (1..12).map { i ->
            ChapterEntity("b1_c$i", "b1", i, "第 $i 章 · 细雨将至", 0, 1000, 8000, if (i <= 7) "DONE" else if (i == 8) "GENERATING" else "PENDING", if (i == 8) 64 else 100, null, 320_000L)
        }
        val b2Chaps = (1..8).map { i ->
            ChapterEntity("b2_c$i", "b2", i, "第 $i 章 · 港湾旧事", 0, 1000, 9000, "DONE", 100, null, 410_000L)
        }
        val b3Chaps = (1..6).map { i ->
            ChapterEntity("b3_c$i", "b3", i, "第 $i 章 · 渡口灯光", 0, 1000, 7200, "DONE", 100, null, 290_000L)
        }
        val task1 = TaskEntity(
            taskId = "t1", bookId = "b1", ownerId = "u1", engineType = "MOCK",
            taskState = TaskState.RUNNING.name, completedChapters = 7, totalChapters = 12,
            currentChapterId = "b1_c8", stage = GenerationStage.SYNTHESIZE_AUDIO.name,
            progressFraction = 0.64f, createdAt = now, updatedAt = now,
        )

        return SondyUiState(
            isBooting = false,
            isSignedIn = true,
            user = UserDto("u1", "1001", "EstimateFaster", null, "ACTIVE", "2026-01-01T00:00:00Z"),
            meta = MetaDto("v1", "0.1.0+14a99462", "production", "2026-12-05T08:32:00Z", MetaFeaturesDto(commerceEnabled = true, builtinGenerationEnabled = false, customLlmEnabled = true, customTtsEnabled = true, ownerAuthConfigured = true)),
            subscription = SubscriptionDto(
                plan = "plus",
                status = "ACTIVE",
                validUntil = "2027-01-08T00:00:00Z",
                revision = 3,
                entitlements = EntitlementsDto(builtinLlm = true, builtinTts = true, customLlm = true, customTts = true),
            ),
            plans = listOf(
                PlanOfferDto("plus", "renew", 1500, "CNY", EntitlementsDto(true, true, true, true), "v1"),
                PlanOfferDto("pro", "purchase", 2500, "CNY", EntitlementsDto(true, true, true, true), "v1"),
            ),
            quota = QuotaDto(
                plan = "plus",
                policyVersion = "v1",
                windows = listOf(
                    QuotaWindowDto("rolling_5h", 45.0, 55.0, "2026-12-05T04:00:00Z", "2026-12-05T09:00:00Z", "2026-12-05T09:00:00Z", null, false),
                    QuotaWindowDto("week", 33.0, 67.0, "2026-12-01T00:00:00Z", "2026-12-08T00:00:00Z", "2026-12-08T00:00:00Z", null, false),
                    QuotaWindowDto("month", 31.0, 69.0, "2026-12-01T00:00:00Z", "2027-01-01T00:00:00Z", "2027-01-01T00:00:00Z", null, false),
                ),
            ),
            voices = listOf(
                VoiceDto("v1", "青岚", "fish", "f1", "zh-CN", listOf("女声", "叙事", "温润"), null, true, true, 1, true),
                VoiceDto("v2", "暮川", "fish", "f2", "zh-CN", listOf("男声", "旁白", "低沉"), null, true, true, 2, true),
                VoiceDto("v3", "拾光", "fish", "f3", "zh-CN", listOf("女声", "对白", "轻盈"), null, false, true, 3, true),
            ),
            books = listOf(
                BookWithChapters(b1, b1Chaps, task1),
                BookWithChapters(b2, b2Chaps, null),
                BookWithChapters(b3, b3Chaps, null),
            ),
            modelProfiles = listOf(
                ModelProfileEntity("m1", "u1", "LLM", "DeepSeek", "https://sondy.fasite.cc", "llm-deepseek", "builtin", true, false, true, "", true, now),
                ModelProfileEntity("m2", "u1", "LLM", "本地 Ollama", "http://127.0.0.1:11434/v1", "qwen2.5:14b", "openai", false, false, true, "连接成功", false, now),
                ModelProfileEntity("m3", "u1", "TTS", "Fish Audio", "https://sondy.fasite.cc", "tts-fish-audio", "builtin", true, false, true, "", true, now),
            ),
            storageStats = StorageStats(totalBytes = 128_000_000L, audioBytes = 120_000_000L, cacheBytes = 4_200_000L, playableChapterCount = 21),
        )
    }

    private fun fixturePlayer(ui: SondyUiState): PlayerUiState {
        val b = ui.books[1]
        return PlayerUiState(
            bookId = b.book.bookId,
            bookTitle = b.book.title,
            cover = b.coverSpec,
            chapterId = b.chapters.first().chapterId,
            chapterIndex = 1,
            chapterTitle = b.chapters.first().title,
            queue = b.chapters,
            isPlaying = true,
            positionMs = 142_000L,
            durationMs = 410_000L,
            speed = 1.0f,
        )
    }

    private fun saveRootScreenshot(fileName: String) {
        composeRule.waitForIdle()
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$fileName.png")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/SondyScreenshots")
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        assertTrue("MediaStore URI must be created for $fileName", uri != null)
        resolver.openOutputStream(uri!!)?.use { out ->
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 95, out))
        }
    }

    @Test
    fun renderAndCaptureAllMajorScreensLightAndDark() {
        val ui = fixtureUiState()
        val player = fixturePlayer(ui)
        val roles = listOf(
            RoleBindingEntity("r1", "b1", "林晚", 28, "v1", "青岚", "女声 · 叙事"),
            RoleBindingEntity("r2", "b1", "陈默", 19, "v2", "暮川", "男声 · 低沉"),
        )

        val cases: List<Triple<String, ThemeMode, @Composable () -> Unit>> = listOf(
            Triple("01_login_light", ThemeMode.LIGHT) {
                WelcomeAuthScreen(authBusy = false, authError = null, onStartGitHubLogin = {}, onDismissError = {})
            },
            Triple("02_login_dark", ThemeMode.DARK) {
                WelcomeAuthScreen(authBusy = false, authError = null, onStartGitHubLogin = {}, onDismissError = {})
            },
            Triple("03_home_light", ThemeMode.LIGHT) {
                Box(Modifier.fillMaxSize()) {
                    HomeScreen(ui, player, clock, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
                    SondyFloatingDock(MainTab.HOME, {}, {}, Modifier.align(Alignment.BottomCenter))
                }
            },
            Triple("04_home_dark", ThemeMode.DARK) {
                Box(Modifier.fillMaxSize()) {
                    HomeScreen(ui, player, clock, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
                    SondyFloatingDock(MainTab.HOME, {}, {}, Modifier.align(Alignment.BottomCenter))
                }
            },
            Triple("05_library_light", ThemeMode.LIGHT) {
                Box(Modifier.fillMaxSize()) {
                    LibraryScreen(ui, hasMiniPlayer = true, onToggleViewMode = {}, onOpenImport = {}, onLoadDebugSample = {}, onOpenBook = {})
                    SondyMiniPlayer(player.bookTitle, "第 1 章 · 港湾旧事", player.cover!!, true, 0.35f, {}, {}, {}, {}, Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).padding(bottom = 86.dp))
                    SondyFloatingDock(MainTab.LIBRARY, {}, {}, Modifier.align(Alignment.BottomCenter))
                }
            },
            Triple("06_book_detail_light", ThemeMode.LIGHT) {
                BookDetailScreen(
                    item = ui.books[1],
                    roles = roles,
                    playerState = player,
                    hasMiniPlayer = false,
                    onBack = {},
                    onOpenGenerating = {},
                    onPlayChapter = { _, _ -> },
                    onRetryChapter = { _, _ -> },
                    onOpenRoles = {},
                    onRandomizeCover = {},
                    onImportCoverImage = {},
                    onRenameBook = { _, _ -> },
                    onExportAudioToUri = { _, _ -> },
                    onDeleteBook = {},
                )
            },
            Triple("07_generating_light", ThemeMode.LIGHT) {
                GeneratingTaskScreen(
                    item = ui.books[0],
                    roles = roles,
                    isOffline = false,
                    serverClock = clock,
                    onBack = {},
                    onPause = {},
                    onResume = {},
                    onRetryChapter = { _, _ -> },
                    onCancel = {},
                    onPlayChapter = { _, _ -> },
                    onOpenBook = {},
                    onOpenRoles = {},
                )
            },
            Triple("08_player_light", ThemeMode.LIGHT) {
                FullPlayerScreen(player, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
            },
            Triple("09_profile_light", ThemeMode.LIGHT) {
                Box(Modifier.fillMaxSize()) {
                    ProfileScreen(ui, clock, {}, {}, {}, {}, {}, {}, {}, {}, {})
                    SondyFloatingDock(MainTab.PROFILE, {}, {}, Modifier.align(Alignment.BottomCenter))
                }
            },
            Triple("10_subscription_ticket_light", ThemeMode.LIGHT) {
                SubscriptionCenterScreen(
                    uiState = ui,
                    serverClock = clock,
                    onBack = {},
                    onOpenUsage = {},
                    onOpenOrders = {},
                    onStartCheckout = { _, _ -> },
                )
            },
            Triple("11_subscription_ticket_dark", ThemeMode.DARK) {
                SubscriptionCenterScreen(
                    uiState = ui,
                    serverClock = clock,
                    onBack = {},
                    onOpenUsage = {},
                    onOpenOrders = {},
                    onStartCheckout = { _, _ -> },
                )
            },
            Triple("12_quota_light", ThemeMode.LIGHT) {
                UsageQuotaScreen(ui, clock, {}, {}, {})
            },
            Triple("13_voices_light", ThemeMode.LIGHT) {
                VoicesScreen(
                    voices = ui.voices,
                    auditionVoiceId = null,
                    onBack = {},
                    onToggleAudition = {},
                    onRefresh = {},
                )
            },
            Triple("14_custom_models_light", ThemeMode.LIGHT) {
                CustomModelsScreen(ui, {}, {}, { _, _ -> }, { _, _, _, _, _, _, _ -> }, { _, _, _, _, _, _, _, _, _, _ -> }, { _, _ -> })
            },
            Triple("15_settings_light", ThemeMode.LIGHT) {
                SettingsScreen(
                    uiState = ui,
                    onBack = {},
                    onSetTheme = {},
                    onClearCache = {},
                    onDeleteAllBooks = {},
                    onCheckUpdates = {},
                    onOpenDownloadUrl = {},
                    onOpenRedeem = {},
                    onLogout = {},
                )
            },
            Triple("16_import_light", ThemeMode.LIGHT) {
                ImportTxtScreen({}, { _, _, _, _ -> }, {}, {})
            },
        )

        var currentIndex by mutableIntStateOf(0)
        composeRule.setContent {
            val (_, mode, screen) = cases[currentIndex]
            SondyAppTheme(themeMode = mode) {
                screen()
            }
        }

        cases.indices.forEach { idx ->
            composeRule.runOnIdle { currentIndex = idx }
            saveRootScreenshot(cases[idx].first)
        }
    }
}
