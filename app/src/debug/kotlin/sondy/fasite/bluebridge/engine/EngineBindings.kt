package sondy.fasite.bluebridge.engine

import android.content.Context
import sondy.fasite.bluebridge.data.cover.CoverGenerator
import sondy.fasite.bluebridge.data.db.BookEntity
import sondy.fasite.bluebridge.data.db.ChapterEntity
import sondy.fasite.bluebridge.data.db.RoleBindingEntity
import sondy.fasite.bluebridge.data.db.SondyDatabase
import sondy.fasite.bluebridge.data.importer.TxtImportEngine
import sondy.fasite.bluebridge.data.security.SecureModelKeyStore
import sondy.fasite.bluebridge.data.storage.LocalStorageManager
import sondy.fasite.bluebridge.network.SondyApiClient
import sondy.fasite.bluebridge.network.dto.QuotaDto
import java.io.ByteArrayInputStream

/**
 * Debug engine bindings & sample novel helper.
 * Uses RealGenerationEngine by default; mock engine only when explicitly requested.
 */
object EngineBindings {
    const val supportsMockEngine: Boolean = true

    fun createEngine(
        context: Context,
        database: SondyDatabase,
        storage: LocalStorageManager,
        apiClientProvider: () -> SondyApiClient,
        modelKeyStore: SecureModelKeyStore,
        onQuotaUpdated: (QuotaDto) -> Unit = {},
        useMockEngine: Boolean = false,
    ): GenerationEngine =
        if (useMockEngine) {
            DebugMockGenerationEngine(database, storage)
        } else {
            RealGenerationEngine(
                appContext = context.applicationContext,
                database = database,
                storage = storage,
                apiClientProvider = apiClientProvider,
                modelKeyStore = modelKeyStore,
                onQuotaUpdated = onQuotaUpdated,
            )
        }

    suspend fun createDebugSampleNovel(
        ownerId: String,
        database: SondyDatabase,
        storage: LocalStorageManager,
    ): String {
        val sampleText = """
            第一章 深夜来信
            十一点刚过，雾港旧邮局的黄铜门铃响了一声。林晚抬起头，窗外正飘着细雨。
            “这封信寄往哪里？”陈默把牛皮纸袋放在柜台上，声音低沉而克制。

            第二章 雨夜电车
            末班电车从石板街驶过，车灯照亮了橱窗里泛黄的旧书。老周收起雨伞，轻声叹了口气。

            第三章 褪色邮戳
            信封背面盖着十年前的邮戳，墨迹已经晕开，却仍能辨认出港口的名字。
        """.trimIndent()

        val imported = TxtImportEngine.importFromStream(
            inputStream = ByteArrayInputStream(sampleText.toByteArray(Charsets.UTF_8)),
            originalFileName = "月光下的旧邮局.txt",
            ownerId = ownerId,
            storage = storage,
        )
        val now = System.currentTimeMillis()
        val cover = CoverGenerator.pickCover(imported.suggestedTitle, 0)
        val book = BookEntity(
            bookId = imported.bookId,
            ownerId = ownerId,
            title = imported.suggestedTitle,
            author = "调试测试样本",
            sourcePath = imported.sourcePath,
            sourceSha256 = imported.sourceSha256,
            charCount = imported.totalChars,
            coverPalette = cover.paletteId,
            coverLayout = cover.layoutId,
            coverSalt = cover.salt,
            narrationMode = NarrationMode.MULTI_ROLE.name,
            narratorVoiceId = "debug-narrator",
            narratorVoiceName = "青岚",
            createdAt = now,
            updatedAt = now,
        )
        database.bookDao().upsertBook(book)
        val chapters = imported.chapters.mapIndexed { index, ch ->
            val chapId = "${imported.bookId}_ch_${ch.orderIndex}"
            // Generate real playable test WAV for chapter 1 so Media3 playback works immediately in debug
            if (index == 0) {
                val (wavFile, dur) = DebugTestAudioGenerator.generateChapterTestWav(
                    storage = storage,
                    ownerId = ownerId,
                    bookId = imported.bookId,
                    chapterId = chapId,
                    chapterIndex = ch.orderIndex,
                )
                ChapterEntity(
                    chapterId = chapId,
                    bookId = imported.bookId,
                    orderIndex = ch.orderIndex,
                    title = ch.title,
                    sourceStartOffset = ch.startCharOffset,
                    sourceEndOffset = ch.endCharOffset,
                    charCount = ch.charCount,
                    state = "DONE",
                    progressPercent = 100,
                    audioPath = wavFile.absolutePath,
                    durationMs = dur,
                    engineType = EngineType.MOCK.name,
                )
            } else {
                ChapterEntity(
                    chapterId = chapId,
                    bookId = imported.bookId,
                    orderIndex = ch.orderIndex,
                    title = ch.title,
                    sourceStartOffset = ch.startCharOffset,
                    sourceEndOffset = ch.endCharOffset,
                    charCount = ch.charCount,
                    state = "PENDING",
                    engineType = EngineType.MOCK.name,
                )
            }
        }
        database.chapterDao().upsertChapters(chapters)
        database.roleBindingDao().upsertRoles(
            listOf(
                RoleBindingEntity("${imported.bookId}_r1", imported.bookId, "林晚", 18, "mock_v1", "青岚", "女声 · 中低音"),
                RoleBindingEntity("${imported.bookId}_r2", imported.bookId, "陈默", 12, "mock_v2", "暮川", "男声 · 低音"),
            ),
        )
        return imported.bookId
    }
}
