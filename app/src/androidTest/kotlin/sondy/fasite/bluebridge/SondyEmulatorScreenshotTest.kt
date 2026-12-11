package sondy.fasite.bluebridge

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import sondy.fasite.bluebridge.coreengine.VoicePackCodec
import sondy.fasite.bluebridge.data.cover.CoverGenerator
import sondy.fasite.bluebridge.data.db.BookEntity
import sondy.fasite.bluebridge.data.db.ChapterEntity
import sondy.fasite.bluebridge.data.db.ModelProfileEntity
import sondy.fasite.bluebridge.data.db.TaskEntity
import sondy.fasite.bluebridge.data.prefs.ThemeMode
import sondy.fasite.bluebridge.data.storage.StorageStats
import sondy.fasite.bluebridge.designsystem.MainTab
import sondy.fasite.bluebridge.designsystem.SondyAppTheme
import sondy.fasite.bluebridge.designsystem.SondyFloatingDock
import sondy.fasite.bluebridge.engine.GenerationStage
import sondy.fasite.bluebridge.engine.TaskState
import sondy.fasite.bluebridge.player.PlayerUiState
import sondy.fasite.bluebridge.ui.*

/**
 * Full-screen Compose rendering & visual screenshot capture suite run on Android 12+ Emulator in CI.
 * Captures every major Sondy Open Source screen in Light and Dark Resonance themes.
 */
@RunWith(AndroidJUnit4::class)
class SondyEmulatorScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun fixtureUiState(): SondyUiState {
        val now = 1796459520000L
        val c1 = CoverGenerator.pickCover("雨夜书店", 0)
        val c2 = CoverGenerator.pickCover("雾港来信", 1)
        val c3 = CoverGenerator.pickCover("长明灯", 2)

        val b1 = BookEntity("b1", "local", "雨夜书店", "沈青", "/tmp/b1.txt", "sha1", 96400, c1.paletteId, c1.layoutId, 0, createdAt = now, updatedAt = now)
        val b2 = BookEntity("b2", "local", "雾港来信", "林远", "/tmp/b2.txt", "sha2", 186200, c2.paletteId, c2.layoutId, 1, createdAt = now, updatedAt = now, lastListenedChapterId = "b2_c1", lastListenedPositionMs = 142000L)
        val b3 = BookEntity("b3", "local", "长明灯", "陆川", "/tmp/b3.txt", "sha3", 64100, c3.paletteId, c3.layoutId, 2, createdAt = now, updatedAt = now)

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
            taskId = "t1", bookId = "b1", ownerId = "local", engineType = "MOCK",
            taskState = TaskState.RUNNING.name, completedChapters = 7, totalChapters = 12,
            currentChapterId = "b1_c8", stage = GenerationStage.SYNTHESIZE_AUDIO.name,
            progressFraction = 0.64f, createdAt = now, updatedAt = now,
        )

        return SondyUiState(
            isBooting = false,
            showOnboarding = false,
            voicePacks = VoicePackCodec.builtinPacks(),
            books = listOf(
                BookWithChapters(b1, b1Chaps, task1),
                BookWithChapters(b2, b2Chaps, null),
                BookWithChapters(b3, b3Chaps, null),
            ),
            modelProfiles = listOf(
                ModelProfileEntity("m1", "local", "LLM", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", "openai", false, true, true, "连接成功", true, now),
                ModelProfileEntity("m2", "local", "TTS", "阿里云百炼 · 千问语音", "https://dashscope.aliyuncs.com/api/v1/services/audio/tts/SpeechSynthesizer", "qwen-audio-3.0-tts-flash", "qwen", false, true, true, "连接成功", true, now),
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
    fun captureAllOpenSourceScreens() {
        val ui = fixtureUiState()
        val player = fixturePlayer(ui)
        var screenIdx by mutableIntStateOf(0)
        var theme by androidx.compose.runtime.mutableStateOf(ThemeMode.LIGHT)

        composeRule.setContent {
            SondyAppTheme(themeMode = theme) {
                Box(modifier = Modifier.fillMaxSize()) {
                    when (screenIdx) {
                        0 -> OnboardingScreen(onComplete = { _, _, _, _ -> })
                        1 -> {
                            HomeScreen(
                                uiState = ui,
                                playerState = player,
                                onOpenImport = {},
                                onLoadDebugSample = {},
                                onOpenGenerating = {},
                                onPauseTask = {},
                                onResumeTask = {},
                                onOpenBook = {},
                                onOpenPlayer = {},
                                onTogglePlayer = {},
                                onOpenLibraryTab = {},
                                onOpenVoices = {},
                                onOpenModels = {},
                            )
                            Box(modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp)) {
                                SondyFloatingDock(currentTab = MainTab.HOME, onSelectTab = {}, onCreateClick = {})
                            }
                        }
                        2 -> {
                            ProfileHubScreen(
                                uiState = ui,
                                onOpenModels = {},
                                onOpenVoices = {},
                                onOpenGenerationSettings = {},
                                onOpenStorage = {},
                                onOpenHelp = {},
                                onOpenAbout = {},
                                onSetTheme = {},
                                onOpenExternalUrl = {},
                            )
                            Box(modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp)) {
                                SondyFloatingDock(currentTab = MainTab.PROFILE, onSelectTab = {}, onCreateClick = {})
                            }
                        }
                        3 -> ModelsScreen(
                            uiState = ui,
                            onBack = {},
                            onSelectProfile = { _, _ -> },
                            onTestConnection = { _, _, _, _, _, _, _ -> },
                            onSaveProfile = { _, _, _, _, _, _, _, _, _, _ -> },
                            onDeleteProfile = { _, _ -> },
                        )
                        4 -> VoicesScreen(
                            activePack = ui.activeVoicePack,
                            allPackCount = ui.voicePacks.size,
                            selectedTtsAdapter = "qwen",
                            auditionVoiceId = null,
                            auditioningCustomVoiceId = null,
                            onBack = {},
                            onToggleAudition = {},
                            onOpenVoicePacks = {},
                        )
                        5 -> VoicePacksScreen(
                            packs = ui.voicePacks,
                            activePackId = ui.activeVoicePackId,
                            isBuiltinPack = { true },
                            onBack = {},
                            onSelectPack = {},
                            onOpenPackDetail = {},
                            onCreatePack = { _, _, _, _, _ -> },
                            onDuplicatePack = { _, _ -> },
                            onDeletePack = {},
                            onImportVoicePack = {},
                            onExportVoicePack = {},
                            onShareVoicePack = {},
                        )
                        6 -> AboutScreen(
                            onBack = {},
                            onOpenCredits = {},
                            onOpenPrivacy = {},
                            onOpenExternalUrl = {},
                            onCheckUpdates = {},
                        )
                        7 -> OpenSourceCreditsScreen(onBack = {}, onOpenUrl = {})
                        else -> FullPlayerScreen(
                            playerState = player,
                            onDismiss = {},
                            onOpenBook = {},
                            onTogglePlay = {},
                            onSeekTo = {},
                            onSeekBy = {},
                            onPrevChapter = {},
                            onNextChapter = {},
                            onSelectSpeed = {},
                            onSelectSleepTimer = {},
                            onSelectQueueChapter = {},
                        )
                    }
                }
            }
        }

        val names = listOf(
            "01_onboarding_welcome",
            "02_home_light",
            "03_profile_hub_light",
            "04_models_light",
            "05_voices_light",
            "06_voice_packs_light",
            "07_about_light",
            "08_credits_light",
            "09_player_light",
        )
        names.forEachIndexed { idx, name ->
            screenIdx = idx
            saveRootScreenshot(name)
        }
        theme = ThemeMode.DARK
        screenIdx = 1
        saveRootScreenshot("10_home_dark")
        screenIdx = 2
        saveRootScreenshot("11_profile_hub_dark")
    }
}
