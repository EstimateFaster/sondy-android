package sondy.fasite.bluebridge.coreengine

/**
 * Deterministic chapter text sanitizer filtering novel-site advertisements, piracy watermarks,
 * invisible/special control characters, decorative divider lines, and redundant blank lines.
 *
 * Applied identically before:
 * 1. Client-side 原文预览 (Chapter Studio preview)
 * 2. Sparse-annotation LLM compilation & TTS rendering
 *
 * Design rule: High precision — only removes unambiguous ads/watermarks/garbage symbols so
 * legitimate Chinese prose, dialogue, numbers, and literary punctuation remain 100% intact.
 */
object TextSanitizer {

    data class SanitizeResult(
        val text: String,
        val removedLines: Int,
        val removedChars: Int,
    )

    // Invisible, zero-width, bidi override, soft-hyphen, replacement, private-use, box/symbol spam
    private val GARBAGE_CHARS_REGEX = Regex(
        "[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F-\u009F\u00AD\u200B-\u200F\u202A-\u202E\u2060-\u206F\uFEFF\uFFFC\uFFFD\uE000-\uF8FF\u2500-\u259F\u25A0-\u27BF]",
    )

    // Exotic horizontal whitespace (NBSP, ideographic space, en/em quad, etc.)
    private val EXOTIC_SPACE_REGEX = Regex("[\u00A0\u1680\u2000-\u200A\u202F\u205F\u3000]")

    // Inline bracketed watermarks inside an otherwise normal sentence
    private val INLINE_WATERMARK_REGEX = Regex(
        """[（(\[【][^）)\]】]{0,100}(?:https?://|www\.|笔趣阁|笔趣看|顶点小说|飘天文学|笔下文学|铅笔小说|奇书网|知轩藏书|宝书网|书包网|久久小说|完本神站|首发域名|最新章节|最新地址|最新网址|记住网址|无弹窗|未完待续|本章未完|本章尚未结束|请点击下一页|请翻页|本章完|求月票|求推荐票?|求收藏|求打赏|求订阅|求追读|求首订|求全订|求催更|求鲜花|求评价票|QQ群|书友群|读者群|粉丝群|微信公众号|微信搜索|免费阅读|手机阅读|正版订阅|精校版|手打版|防盗章|章节报错|加入书架|推荐阅读|小主，这个章节后面还有哦|\d+\s*/\s*\d+)[^）)\]】]{0,100}[）)\]】]""",
        RegexOption.IGNORE_CASE,
    )

    // URL or bare domain (e.g., www.biquge.com, m.xs.la, https://..., or spaced-out piracy domains)
    private val URL_OR_DOMAIN_REGEX = Regex(
        """(?:https?://\S+|(?:www|m)\.[a-z0-9-]+\.[a-z]{2,}|\b[a-z0-9-]{2,}\.(?:com|cn|net|org|cc|la|vip|icu|top|xyz|tv|tw|hk|info|me|io|co|pw|uk)\b)""",
        RegexOption.IGNORE_CASE,
    )

    // Unambiguous novel-site piracy/platform/ad keywords (whole-line match)
    private val SITE_AD_LINE_REGEX = Regex(
        """(?:笔趣阁|新笔趣阁|笔趣看|顶点小说|飘天文学|笔下文学|铅笔小说|奇书网|知轩藏书|宝书网|炫书网|书包网|久久小说|九桃小说|完本神站|八一中文|UU看书|起点中文网|起点读书|纵横中文网|晋江文学城|飞卢小说|七猫免费|七猫小说|番茄小说|番茄免费|番茄畅听|书旗小说|红袖添香|潇湘书院|刺猬猫|菠萝包轻小说|掌阅|咪咕阅读|米读小说|微信读书|QQ阅读|TXT下载|txt小说|全本下载|精校版|校对版|手打版|无错版|请记住本书首发域名|本书首发|首发于|最新章节请访问|手机用户请浏览|无弹窗小说|全文免费阅读|最快更新.*最新章节|一秒记住|天才一秒记住|记住本站|收藏本站|永久地址|最新网址|备用网址|本章未完.*下一页|点击下一页继续阅读|小主，这个章节后面还有哦|后面更精彩|本章尚未结束|请翻页|喜欢.{1,20}请大家收藏|更新速度全网最快|扫码关注|微信公众号|微信搜索.{0,12}公众号|下载.{1,16}(?:App|客户端).{0,10}免费|更多精彩小说请访问|本书由.{1,24}(?:整理|制作|下载|收集)|附[:：]?【?本作品来自互联网|版权归原作者所有|仅供试阅|请支持正版|支持正版阅读|正版订阅|章节报错|加入书架|返回目录|返回书页|上一章.*下一章|推荐阅读[:：])""",
        RegexOption.IGNORE_CASE,
    )

    // Standalone short promo / author housekeeping / metadata lines (only when not quoted story dialogue)
    private val STANDALONE_PROMO_REGEX = Regex(
        """^(?:[（(\[【\s]*)(?:未完待续|本章完|全书完|完结感言|上架感言|番外预告|求月票|求推荐票?|求收藏|求打赏|求订阅|求追读|求首订|求全订|求催更|求鲜花|求评价票|求五星|求好评|加更规则|作者有话说|作者的话|作者菌|书友群|QQ群|读者群|粉丝群|全订群|验证群|群号[:：]?|感谢.{1,24}(?:打赏|月票|推荐票|订阅|舵主|盟主|白银|黄金|催更)|PS[:：]|P\.S\.[:：]|ps[:：]|本章字数[:：]|更新时间[:：]|发布时间[:：]|上一章|下一章|目录|返回目录|免责声明|版权声明|特别声明).*$""",
        RegexOption.IGNORE_CASE,
    )

    // Standalone page numbers like "1/2", "(1/3)", "第1页"
    private val STANDALONE_PAGING_REGEX = Regex(
        """^[（(\[【\s]*(?:\d+\s*/\s*\d+|第\s*\d+\s*页)[）)\]】\s]*$""",
    )

    // Contains at least one CJK character, Latin letter, or digit
    private val HAS_CONTENT_CHAR_REGEX = Regex("""[\p{IsHan}A-Za-z0-9]""")

    // Repeated single-symbol divider line (e.g. "======", "------", "******", "——————")
    private val DECORATIVE_DIVIDER_REGEX = Regex("""^[\s=\-*~_+#/\\<>|·•●○■□◆◇★☆▲△※—─━….,:;!?！？。、~]{3,}$""")

    private fun foldForAdCheck(line: String): String {
        val sb = StringBuilder(line.length)
        for (ch in line) {
            when {
                ch in '\uFF01'..'\uFF5E' -> sb.append((ch.code - 0xFEE0).toChar())
                ch == '。' || ch == '．' -> sb.append('.')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Cleans a chapter's raw text for both UI preview and LLM/TTS processing.
     */
    fun sanitizeChapter(rawText: String): String = sanitizeDetailed(rawText).text

    fun sanitizeDetailed(rawText: String): SanitizeResult {
        if (rawText.isEmpty()) return SanitizeResult("", 0, 0)

        val normalized = rawText
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        val rawLines = normalized.split('\n')
        val keptLines = ArrayList<String>(rawLines.size)
        var removedLines = 0

        for (rawLine in rawLines) {
            var line = GARBAGE_CHARS_REGEX.replace(rawLine, "")
            line = EXOTIC_SPACE_REGEX.replace(line, " ")
            line = line.trim()

            if (line.isEmpty()) {
                removedLines++
                continue
            }

            // Strip inline bracketed watermarks before checking line emptiness
            line = INLINE_WATERMARK_REGEX.replace(line, "").trim()
            if (line.isEmpty()) {
                removedLines++
                continue
            }

            // Drop pure decorative symbol / divider / standalone pagination lines
            if (!HAS_CONTENT_CHAR_REGEX.containsMatchIn(line) ||
                DECORATIVE_DIVIDER_REGEX.matches(line) ||
                STANDALONE_PAGING_REGEX.matches(line)
            ) {
                removedLines++
                continue
            }

            // Drop lines containing URLs/domains or piracy site ads (also check fullwidth-folded form)
            val folded = foldForAdCheck(line)
            val foldedNoSpace = folded.replace(" ", "")
            if (URL_OR_DOMAIN_REGEX.containsMatchIn(folded) ||
                URL_OR_DOMAIN_REGEX.containsMatchIn(foldedNoSpace) ||
                SITE_AD_LINE_REGEX.containsMatchIn(folded)
            ) {
                removedLines++
                continue
            }

            // Drop short standalone promo / author-note lines (skip if line looks like quoted dialogue)
            val looksLikeDialogue = line.startsWith("“") || line.startsWith("「") || line.startsWith("\"")
            if (!looksLikeDialogue && line.length <= 100 && STANDALONE_PROMO_REGEX.matches(folded)) {
                removedLines++
                continue
            }

            // Collapse repeated interior horizontal spaces (3+ spaces -> single space)
            line = line.replace(Regex(" {2,}"), " ")
            keptLines += line
        }

        val clean = keptLines.joinToString("\n")
        val removedChars = (normalized.length - clean.length).coerceAtLeast(0)
        return SanitizeResult(text = clean, removedLines = removedLines, removedChars = removedChars)
    }

    /**
     * Lightweight single-line cleaner for chapter titles.
     */
    fun sanitizeTitle(rawTitle: String): String {
        var t = GARBAGE_CHARS_REGEX.replace(rawTitle, "")
        t = EXOTIC_SPACE_REGEX.replace(t, " ")
        t = INLINE_WATERMARK_REGEX.replace(t, "")
        return t.replace(Regex(" {2,}"), " ").trim()
    }
}
