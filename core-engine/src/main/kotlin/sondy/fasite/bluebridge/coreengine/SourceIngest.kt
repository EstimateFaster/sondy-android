package sondy.fasite.bluebridge.coreengine

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest

data class TextTransformation(
    val op: String,
    val detail: Map<String, String> = emptyMap(),
)

data class IngestedBook(
    val path: String,
    val encoding: String,
    val rawSha256: String,
    val normSha256: String,
    val text: String,
    val transformations: List<TextTransformation>,
)

data class IngestedChapter(
    val idx: Int,
    val title: String,
    val titleSpan: IntRange, // half-open [start, endExclusive) in Unicode code points
    val bodySpan: IntRange,  // half-open [start, endExclusive) in Unicode code points
) {
    val titleStart: Int get() = titleSpan.first
    val titleEnd: Int get() = titleSpan.last + 1
    val bodyStart: Int get() = bodySpan.first
    val bodyEnd: Int get() = bodySpan.last + 1
}

data class BookValidationResult(
    val covered: Boolean,
    val gaps: Int,
    val overlaps: Int,
    val outOfBounds: Int,
    val orderViolations: Int,
    val chapters: Int,
    val cpLen: Int,
)

/**
 * Lossless source text ingestion, encoding detection, BOM/CRLF normalization,
 * dual SHA-256 hashing, and chapter splitting (code-point coordinates).
 */
object SourceIngest {

    private const val CN_DIGITS = "零〇一二三四五六七八九十百千万两"

    private val CHAPTER_RE = Regex(
        """^\s*(?:第\s*[$CN_DIGITS\d]+\s*[章卷节回部]|Chapter\s+\d+|(?:序章|楔子|引子|后记|番外(?:\s*[$CN_DIGITS\d]+)?))""",
        RegexOption.IGNORE_CASE,
    )
    private val SENTENCE_PUNCT_RE = Regex("[。！？]")

    private val COMMON_HANZI: Set<Char> = (
        "的一是不了在人有我他这个们中来上大为和国地到以说时要就出会可也你对生能而子那得于着下" +
            "自之年过发后作里用道行所然家种事成方多经么去法学如都同现当没动面起看定天分还进好小部" +
            "其些主样理心她本前开但因只从想实日军者意无力它与长把机十民第公此已工使情明性知全三又" +
            "关点正业外将两高间由问很最重并物手应战向头文体政美相见被利什二等产或新己制身果加西斯" +
            "月话合回特代内信表化老给世位次度门任常先海通教儿原东声提立及比员解水名真论处走义各入" +
            "几口认条平系气题活尔更别打女变四神总何电数安少报才结反受目太量再感建务做接必场件计管" +
            "這們來時會對過發後裡麼學國說當沒動還進樣開從實軍與長機關點業將兩間問戰頭體見員論處義" +
            "認條氣題電數報結場計區隊馬書則聽難權設記邊張該規萬覺術領確傳師觀讓識帶導爭運飛風親極"
        ).toSet()

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun detectEncoding(raw: ByteArray): Pair<String, Int> {
        if (raw.size >= 4 && raw[0] == 0xFF.toByte() && raw[1] == 0xFE.toByte() && raw[2] == 0x00.toByte() && raw[3] == 0x00.toByte()) {
            return "UTF-32LE" to 4
        }
        if (raw.size >= 4 && raw[0] == 0x00.toByte() && raw[1] == 0x00.toByte() && raw[2] == 0xFE.toByte() && raw[3] == 0xFF.toByte()) {
            return "UTF-32BE" to 4
        }
        if (raw.size >= 3 && raw[0] == 0xEF.toByte() && raw[1] == 0xBB.toByte() && raw[2] == 0xBF.toByte()) {
            return "UTF-8-SIG" to 3
        }
        if (raw.size >= 2 && raw[0] == 0xFF.toByte() && raw[1] == 0xFE.toByte()) {
            return "UTF-16LE" to 2
        }
        if (raw.size >= 2 && raw[0] == 0xFE.toByte() && raw[1] == 0xFF.toByte()) {
            return "UTF-16BE" to 2
        }
        if (tryDecodeStrict(raw, Charsets.UTF_8) != null) {
            return "UTF-8" to 0
        }
        val chineseCandidates = listOf("GB18030", "Big5").mapNotNull { name ->
            val cs = runCatching { Charset.forName(name) }.getOrNull() ?: return@mapNotNull null
            val decoded = tryDecodeStrict(raw, cs) ?: return@mapNotNull null
            if (cjkRatio(decoded) <= 0.15) return@mapNotNull null
            Triple(commonHanziDensity(decoded), name == "GB18030", name)
        }
        if (chineseCandidates.isNotEmpty()) {
            val best = chineseCandidates.maxWith(compareBy<Triple<Double, Boolean, String>> { it.first }.thenBy { it.second })
            return best.third to 0
        }
        return "GB18030" to 0
    }

    private fun tryDecodeStrict(raw: ByteArray, charset: Charset): String? {
        return runCatching {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(raw)).toString()
        }.getOrNull()
    }

    private fun cjkRatio(text: String, sample: Int = 20_000): Double {
        val len = minOf(text.length, sample)
        if (len == 0) return 0.0
        var cjk = 0
        for (i in 0 until len) {
            val c = text[i]
            if (c in '\u4E00'..'\u9FFF') cjk++
        }
        return cjk.toDouble() / len
    }

    private fun commonHanziDensity(text: String, sample: Int = 20_000): Double {
        val len = minOf(text.length, sample)
        if (len == 0) return 0.0
        var hits = 0
        for (i in 0 until len) {
            if (text[i] in COMMON_HANZI) hits++
        }
        return hits.toDouble() / len
    }

    fun ingestBytes(raw: ByteArray, path: String = "<bytes>"): IngestedBook {
        val (encoding, bomBytes) = detectEncoding(raw)
        val charsetName = if (encoding == "UTF-8-SIG") "UTF-8" else encoding
        val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
        val payload = if (bomBytes > 0) raw.copyOfRange(bomBytes, raw.size) else raw
        val transformations = mutableListOf<TextTransformation>()

        var decodedError: String? = null
        var text = tryDecodeStrict(payload, charset) ?: run {
            decodedError = "replaced_invalid_bytes"
            String(payload, charset)
        }
        transformations += TextTransformation(
            op = "decode",
            detail = buildMap {
                put("encoding", encoding)
                put("raw_bytes", raw.size.toString())
                if (decodedError != null) put("decode_error", decodedError!!)
            },
        )
        if (bomBytes > 0) {
            transformations += TextTransformation(
                op = "bom_strip",
                detail = mapOf("encoding" to encoding, "bytes" to bomBytes.toString()),
            )
        } else if (text.startsWith('\uFEFF')) {
            text = text.substring(1)
            transformations += TextTransformation(
                op = "bom_strip",
                detail = mapOf("source" to "decoded_text", "chars" to "1"),
            )
        }

        val crlfCount = Regex("\r\n").findAll(text).count()
        if (crlfCount > 0) {
            text = text.replace("\r\n", "\n")
        }
        val loneCrCount = text.count { it == '\r' }
        if (loneCrCount > 0) {
            text = text.replace('\r', '\n')
        }
        if (crlfCount > 0 || loneCrCount > 0) {
            transformations += TextTransformation(
                op = "crlf_to_lf",
                detail = mapOf("crlf_pairs" to crlfCount.toString(), "lone_cr" to loneCrCount.toString()),
            )
        }

        return IngestedBook(
            path = path,
            encoding = encoding,
            rawSha256 = sha256Hex(raw),
            normSha256 = sha256Hex(text.toByteArray(Charsets.UTF_8)),
            text = text,
            transformations = transformations,
        )
    }

    fun isChapterHeading(line: String): Boolean {
        val stripped = line.trim()
        if (stripped.isEmpty() || CharMap.cpLen(stripped) >= 50) return false
        if (!CHAPTER_RE.containsMatchIn(line)) return false
        if (SENTENCE_PUNCT_RE.containsMatchIn(stripped)) return false
        return true
    }

    fun splitChapters(book: IngestedBook): List<IngestedChapter> {
        val text = book.text
        if (text.isEmpty()) return emptyList()
        val table = CharMap.Table(text)
        val totalCp = table.cpLength

        data class Heading(val cpStart: Int, val cpEndWithLf: Int, val title: String)
        val headings = mutableListOf<Heading>()

        var u = 0
        while (u < text.length) {
            val nl = text.indexOf('\n', u)
            val contentEnd = if (nl == -1) text.length else nl
            val lineEnd = if (nl == -1) text.length else nl + 1
            val line = text.substring(u, contentEnd)
            if (isChapterHeading(line)) {
                headings += Heading(table.toCp(u), table.toCp(lineEnd), line.trim())
            }
            u = lineEnd
        }

        if (headings.isEmpty()) {
            return listOf(
                IngestedChapter(
                    idx = 0,
                    title = "",
                    titleSpan = 0 until 0,
                    bodySpan = 0 until totalCp,
                ),
            )
        }

        val chapters = mutableListOf<IngestedChapter>()
        var idx = 0
        val prefixEnd = headings[0].cpStart
        val prefix = table.slice(0, prefixEnd)
        val foldPrefix = prefix.isNotEmpty() && prefix.isBlank()
        if (prefix.isNotBlank()) {
            chapters += IngestedChapter(
                idx = 0,
                title = "",
                titleSpan = 0 until 0,
                bodySpan = 0 until prefixEnd,
            )
            idx = 1
        }

        for (n in headings.indices) {
            val h = headings[n]
            val titleStart = if (n == 0 && foldPrefix) 0 else h.cpStart
            val bodyEnd = if (n + 1 < headings.size) headings[n + 1].cpStart else totalCp
            chapters += IngestedChapter(
                idx = idx++,
                title = h.title,
                titleSpan = titleStart until h.cpEndWithLf,
                bodySpan = h.cpEndWithLf until bodyEnd,
            )
        }
        return chapters
    }

    fun chapterText(book: IngestedBook, chapter: IngestedChapter): String =
        CharMap.cpSubstring(book.text, chapter.bodyStart, chapter.bodyEnd)

    fun validateBook(book: IngestedBook, chapters: List<IngestedChapter>): BookValidationResult {
        val n = CharMap.cpLen(book.text)
        var gaps = 0
        var overlaps = 0
        var outOfBounds = 0
        var orderViolations = 0
        var pos = 0
        var prevStart = -1

        for (ch in chapters) {
            val spans = listOf(ch.titleStart to ch.titleEnd, ch.bodyStart to ch.bodyEnd)
            for ((s, e) in spans) {
                if (s < 0 || e > n || s > e) {
                    outOfBounds++
                    continue
                }
                if (s < prevStart) orderViolations++
                prevStart = s
                if (s < pos) overlaps += minOf(pos, e) - s
                else if (s > pos) gaps += s - pos
                if (e > pos) pos = e
            }
        }
        if (pos < n) gaps += n - pos
        val covered = gaps == 0 && overlaps == 0 && outOfBounds == 0 && orderViolations == 0
        return BookValidationResult(covered, gaps, overlaps, outOfBounds, orderViolations, chapters.size, n)
    }
}
