package sondy.fasite.bluebridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import sondy.fasite.bluebridge.data.cover.CoverGenerator
import sondy.fasite.bluebridge.data.importer.TxtImportEngine
import sondy.fasite.bluebridge.data.importer.TxtImportException
import sondy.fasite.bluebridge.data.storage.LocalStorageManager
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.Charset

class CoreDataUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newStorage(): LocalStorageManager = LocalStorageManager(tempFolder.newFolder("sondy_root"))

    @Test
    fun importsUtf8WithBomAndRecognizesChineseChaptersIncludingDuplicates() {
        val storage = newStorage()
        val text = "\uFEFF引子内容在这里。\n第一章 雨夜\n雨一直下着。\n第一章 雨夜\n重复章节名也应保留顺序。\n第2章 黎明\n天亮了。"
        val res = TxtImportEngine.importFromStream(
            inputStream = ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)),
            originalFileName = "雨夜书店.txt",
            ownerId = "user_1",
            storage = storage,
        )
        assertEquals("雨夜书店", res.suggestedTitle)
        assertEquals("UTF-8", res.detectedCharset)
        assertEquals(4, res.chapters.size) // 序章 + 第一章 + 第一章 + 第2章
        assertEquals("序章", res.chapters[0].title)
        assertEquals("第一章 雨夜", res.chapters[1].title)
        assertEquals("第一章 雨夜", res.chapters[2].title)
        assertEquals("第2章 黎明", res.chapters[3].title)
        assertFalse(res.needsManualSplitHint)
        assertTrue(File(res.sourcePath).exists())
    }

    @Test
    fun importsUtf16LeAndGb18030Files() {
        val storage = newStorage()
        val sample = "Chapter 1 Start\n这是中文测试内容。\nChapter 2 End\n结束段落。"

        val utf16Bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + sample.toByteArray(Charsets.UTF_16LE)
        val utf16Res = TxtImportEngine.importFromStream(
            ByteArrayInputStream(utf16Bytes),
            "utf16_novel.txt",
            "user_1",
            storage,
        )
        assertEquals("UTF-16LE", utf16Res.detectedCharset)
        assertEquals(2, utf16Res.chapters.size)

        val gbCharset = Charset.forName("GB18030")
        val gbBytes = "第一回 缘起\n这是一段简体中文小说内容。\n第二回 相逢\n故事继续发展。".toByteArray(gbCharset)
        val gbRes = TxtImportEngine.importFromStream(
            ByteArrayInputStream(gbBytes),
            "gb_novel.txt",
            "user_1",
            storage,
        )
        assertEquals("GB18030", gbRes.detectedCharset)
        assertEquals(2, gbRes.chapters.size)
        assertEquals("第一回 缘起", gbRes.chapters[0].title)
    }

    @Test
    fun handlesNoHeadingAndUltraLongParagraphAutoSplit() {
        val storage = newStorage()
        val hugeParagraph = "风穿过旧邮局的木窗，吹起桌上泛黄的信纸。".repeat(350) // ~7000 chars
        val res = TxtImportEngine.importFromStream(
            ByteArrayInputStream(hugeParagraph.toByteArray(Charsets.UTF_8)),
            "no_headings.txt",
            "user_1",
            storage,
        )
        assertEquals(1, res.chapters.size)
        assertTrue(res.needsManualSplitHint)

        val split = TxtImportEngine.autoSplitByParagraphs(File(res.sourcePath), targetCharsPerChapter = 2000)
        assertTrue(split.size >= 3)
        assertEquals("第 1 章", split.first().title)
    }

    @Test(expected = TxtImportException::class)
    fun rejectsEmptyTxtFile() {
        TxtImportEngine.importFromStream(
            ByteArrayInputStream(ByteArray(0)),
            "empty.txt",
            "user_1",
            newStorage(),
        )
    }

    @Test
    fun atomicWriteAndOrphanTempCleanupAndAccountIsolation() {
        val storage = newStorage()
        val u1 = storage.booksDir("user_alpha")
        val u2 = storage.booksDir("user_beta")
        assertNotEquals(u1.canonicalPath, u2.canonicalPath)

        val target = File(u1, "safe_id.txt")
        storage.atomicWrite(target) { out -> out.write("hello".toByteArray()) }
        assertEquals("hello", target.readText())

        val orphan = File(u1, "orphan.123.tmp").apply { writeText("leftover") }
        assertTrue(orphan.exists())
        storage.cleanupOrphanTempFiles()
        assertFalse(orphan.exists())
        assertTrue(target.exists())
    }

    @Test(expected = SecurityException::class)
    fun rejectsPathTraversalOutsideControlledRoot() {
        val storage = newStorage()
        val outside = File(tempFolder.root, "escaped.txt")
        storage.assertControlledPath(outside)
    }

    @Test
    fun coverGeneratorIsDeterministicAndRandomizeChangesSelection() {
        val c1 = CoverGenerator.pickCover("雨夜书店", 0)
        val c2 = CoverGenerator.pickCover("雨夜书店", 0)
        assertEquals(c1, c2)
        val c3 = CoverGenerator.randomize("雨夜书店", c1)
        assertTrue(c3.paletteId != c1.paletteId || c3.layoutId != c1.layoutId)
    }
}
