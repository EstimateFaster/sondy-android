package sondy.fasite.bluebridge.coreengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSanitizerTest {

    @Test
    fun stripsPiracyAdsUrlsSpecialCharsDividersAndBlankLines() {
        val dirty = buildString {
            appendLine("\uFEFF\u200B第一章 初入青石巷")
            appendLine("")
            appendLine("")
            appendLine("   　　  ")
            appendLine("============")
            appendLine("请记住本书首发域名：www.biquge.la，笔趣阁手机版阅读网址：m.biquge.la")
            appendLine("　　暮色\u200B压低了青石巷（本章未完，请点击下一页继续阅读）。")
            appendLine("“你终于来了。”沈清浅握紧伞柄，低声说道。")
            appendLine("★☆◆◇■□━━━")
            appendLine("喜欢本书请大家收藏，更新速度全网最快！")
            appendLine("求月票，求推荐票，求收藏！")
            appendLine("书友群：123456789")
            appendLine("“我一直都在等你。”陆行舟平静地回答。(未完待续。)")
            appendLine("PS：明天加更两章！")
            appendLine("（本章完）")
            appendLine("")
            appendLine("   ")
        }

        val result = TextSanitizer.sanitizeDetailed(dirty)
        val lines = result.text.split('\n')

        assertEquals(
            listOf(
                "第一章 初入青石巷",
                "暮色压低了青石巷。",
                "“你终于来了。”沈清浅握紧伞柄，低声说道。",
                "“我一直都在等你。”陆行舟平静地回答。",
            ),
            lines,
        )
        assertFalse(result.text.contains("笔趣阁"))
        assertFalse(result.text.contains("www."))
        assertFalse(result.text.contains("\u200B"))
        assertFalse(result.text.contains("\uFEFF"))
        assertFalse(result.text.contains("求月票"))
        assertTrue(result.removedLines >= 10)
    }

    @Test
    fun preservesLegitimateDialogueNumbersAndLiteraryPunctuation() {
        val prose = """
            “明天上午九点，我们在302室见面。”她顿了顿，“别迟到——否则后果自负……”
            窗外雨声淅沥，时钟指向23:45，他轻轻叹了口气。
            “你说什么？求收藏？不，那是古董店的藏品！”
        """.trimIndent()

        val cleaned = TextSanitizer.sanitizeChapter(prose)
        assertEquals(prose, cleaned)
    }
}
