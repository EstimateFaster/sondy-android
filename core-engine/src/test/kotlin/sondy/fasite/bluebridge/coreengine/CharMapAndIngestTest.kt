package sondy.fasite.bluebridge.coreengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class CharMapAndIngestTest {

    private data class Vector(val name: String, val text: String, val cpIndex: Int, val utf16Index: Int, val codepoint: Int)

    /**
     * All 24 golden coordinate vectors pinned from Sondy Engine Lab `tests/vectors/text_vectors.json`.
     */
    private val goldenVectors = listOf(
        Vector("ascii_single", "A", 0, 0, 65),
        Vector("ascii_word", "Chapter", 3, 3, 112),
        Vector("cjk_bmp_single", "中", 0, 0, 20013),
        Vector("cjk_title_line", "第一章 夜行", 4, 4, 22812),
        Vector("cjk_title_line_end", "第一章 夜行", 5, 5, 34892),
        Vector("cjk_ideographic_space", "中　文", 1, 1, 12288),
        Vector("cjk_ext_b_single", "\uD840\uDC00", 0, 0, 131072),
        Vector("cjk_ext_b_after_ascii", "A\uD840\uDC00B", 2, 3, 66),
        Vector("emoji_single", "\uD83D\uDE00", 0, 0, 128512),
        Vector("emoji_after_ascii", "a\uD83D\uDE00b", 2, 3, 98),
        Vector("emoji_between_cjk", "中\uD83D\uDE00文", 2, 3, 25991),
        Vector("kangxi_radical", "\u2F00中", 0, 0, 12032),
        Vector("kangxi_radical_after", "中\u2F00", 1, 1, 12032),
        Vector("combining_acute", "e\u0301", 1, 1, 769),
        Vector("combining_acute_after_ascii", "a\u0301\u0302b", 3, 3, 98),
        Vector("precomposed_e_acute", "é", 0, 0, 233),
        Vector("bom_char_first", "\uFEFFA", 0, 0, 65279),
        Vector("bom_char_then_ascii", "\uFEFFA", 1, 1, 65),
        Vector("zwsp_char", "a\u200Bb", 1, 1, 8203),
        Vector("zwsp_after", "a\u200Bb", 2, 2, 98),
        Vector("crlf_lf_char", "a\r\nb", 2, 2, 10),
        Vector("crlf_after", "a\r\nb", 3, 3, 98),
        Vector("mixed_sentence_emoji", "他说：“\uD83D\uDE00好。”", 4, 4, 128512),
        Vector("mixed_sentence_after_emoji", "他说：“\uD83D\uDE00好。”", 5, 6, 22909),
    )

    @Test
    fun all24GoldenCharMapVectorsMatchExactly() {
        for (v in goldenVectors) {
            assertEquals("${v.name} utf16Offset", v.utf16Index, CharMap.utf16Offset(v.text, v.cpIndex))
            assertEquals("${v.name} cpOffset", v.cpIndex, CharMap.cpOffset(v.text, v.utf16Index))
            assertEquals("${v.name} codepoint", v.codepoint, CharMap.codePointAtCp(v.text, v.cpIndex))
            val table = CharMap.Table(v.text)
            assertEquals("${v.name} table.toUtf16", v.utf16Index, table.toUtf16(v.cpIndex))
            assertEquals("${v.name} table.toCp", v.cpIndex, table.toCp(v.utf16Index))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun cpOffsetRejectsLowSurrogateSplit() {
        CharMap.cpOffset("a\uD83D\uDE00b", 2) // index 2 is low surrogate of 😀
    }

    @Test
    fun sourceIngestNormalizesBomAndCrlfAndPartitionsChaptersLosslessly() {
        val rawText = "\uFEFF序章 启程\r\n这是楔子内容。\r\n第一章 风起\r\n张三说道：“你好！”\r\n第二章 云涌\r\n李四冷笑一声。\r\n"
        val book = SourceIngest.ingestBytes(rawText.toByteArray(Charsets.UTF_8), "test.txt")
        assertFalse(book.text.startsWith("\uFEFF"))
        assertFalse(book.text.contains("\r"))
        assertTrue(book.transformations.any { it.op == "bom_strip" })
        assertTrue(book.transformations.any { it.op == "crlf_to_lf" })
        assertEquals(64, book.rawSha256.length)
        assertEquals(64, book.normSha256.length)

        val chapters = SourceIngest.splitChapters(book)
        assertEquals(3, chapters.size)
        val validation = SourceIngest.validateBook(book, chapters)
        assertTrue(validation.covered)
        assertEquals(0, validation.gaps)
        assertEquals(0, validation.overlaps)
    }

    @Test
    fun sourceIngestDetectsGb18030Correctly() {
        val sample = "第一章 夜色\n这是一个中文测试章节，用来验证编码检测是否能够准确识别简体中文文本内容。"
        val gbBytes = sample.toByteArray(Charset.forName("GB18030"))
        val book = SourceIngest.ingestBytes(gbBytes, "gb.txt")
        assertEquals("GB18030", book.encoding)
        assertEquals(sample, book.text)
    }
}
