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
        """[（(\[【][^）)\]】]{0,80}(?:https?://|www\.|笔趣阁|顶点小说|飘天文学|首发域名|最新章节|无弹窗|未完待续|本章未完|请点击下一页|本章完|求月票|求推荐票?|求收藏|求打赏|求订阅|QQ群|书友群|微信公众号|免费阅读|手机阅读)[^）)\]】]{0,80}[）)\]】]""",
        RegexOption.IGNORE_CASE,
    )

    // URL or bare domain (e.g., www.biquge.com, m.xs.la, https://...)
    private val URL_OR_DOMAIN_REGEX = Regex(
        """(?:https?://\S+|(?:www|m)\.[a-z0-9-]+\.[a-z]{2,}|\b[a-z0-9-]{2,}\.(?:com|cn|net|org|cc|la|vip|icu|top|xyz|tv|tw|hk|info)\b)""",
        RegexOption.IGNORE_CASE,
    )

    // Unambiguous novel-site piracy/ad keywords (whole-line match)
    private val SITE_AD_LINE_REGEX = Regex(
        """(?:笔趣阁|顶点小说|飘天文学|八一中文|UU看书|起点中文网|纵横中文网|晋江文学城|飞卢小说|七猫免费|番茄小说|书旗小说|请记住本书首发域名|最新章节请访问|手机用户请浏览|无弹窗小说|全文免费阅读|最快更新.*最新章节|一秒记住|天才一秒记住|本章未完.*下一页|点击下一页继续阅读|喜欢.{1,20}请大家收藏|更新速度全网最快|扫码关注|微信公众号|下载.{1,16}(?:App|客户端).{0,10}免费|更多精彩小说请访问|本书由.{1,24}整理|版权归原作者所有|仅供试阅|请支持正版)""",
        RegexOption.IGNORE_CASE,
    )

    // Standalone short promo / housekeeping lines (only when not quoted story dialogue)
    private val STANDALONE_PROMO_REGEX = Regex(
        """^(?:[（(\[【\s]*)(?:未完待续|本章完|全书完|完结感言|求月票|求推荐票?|求收藏|求打赏|求订阅|加更规则|作者有话说|书友群|QQ群|粉丝群|PS[:：]|P\.S\.[:：]).*$""",
        RegexOption.IGNORE_CASE,
    )

    // Contains at least one CJK character, Latin letter, or digit
    private val HAS_CONTENT_CHAR_REGEX = Regex("""[\p{IsHan}A-Za-z0-9]""")

    // Repeated single-symbol divider line (e.g. "======", "------", "******", "——————")
    private val DECORATIVE_DIVIDER_REGEX = Regex("""^[\s=\-*~_+#/\\<>|·•●○■□◆◇★☆▲△※—─━….,:;!?！？。、~]{3,}$""")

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

            // Drop pure decorative symbol / divider lines with zero prose characters
            if (!HAS_CONTENT_CHAR_REGEX.containsMatchIn(line) || DECORATIVE_DIVIDER_REGEX.matches(line)) {
                removedLines++
                continue
            }

            // Drop lines containing URLs/domains or piracy site ads
            if (URL_OR_DOMAIN_REGEX.containsMatchIn(line) || SITE_AD_LINE_REGEX.containsMatchIn(line)) {
                removedLines++
                continue
            }

            // Drop short standalone promo / author-note lines (skip if line looks like quoted dialogue)
            val looksLikeDialogue = line.startsWith("“") || line.startsWith("「") || line.startsWith("\"")
            if (!looksLikeDialogue && line.length <= 80 && STANDALONE_PROMO_REGEX.matches(line)) {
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
