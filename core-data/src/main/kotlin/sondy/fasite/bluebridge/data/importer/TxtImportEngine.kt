package sondy.fasite.bluebridge.data.importer

import sondy.fasite.bluebridge.data.storage.LocalStorageManager
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.UUID

enum class TxtCharsetOption(val displayName: String, val charsetName: String) {
    AUTO("自动识别", "AUTO"),
    UTF_8("UTF-8", "UTF-8"),
    GB18030("GB18030 / GBK", "GB18030"),
    UTF_16LE("UTF-16 LE", "UTF-16LE"),
    UTF_16BE("UTF-16 BE", "UTF-16BE"),
}

data class ParsedChapter(
    val orderIndex: Int,
    val title: String,
    val startCharOffset: Long,
    val endCharOffset: Long,
    val charCount: Int,
)

data class ImportedTxtResult(
    val bookId: String,
    val suggestedTitle: String,
    val sourcePath: String,
    val sourceSha256: String,
    val detectedCharset: String,
    val totalChars: Int,
    val chapters: List<ParsedChapter>,
    val needsManualSplitHint: Boolean,
)

class TxtImportException(message: String, val isEncodingFailure: Boolean = false) : IOException(message)

/**
 * Streaming TXT importer & chapter recognizer.
 * - Detects UTF-8 BOM, UTF-16 LE/BE BOM, strict UTF-8, and GB18030/GBK
 * - Rejects empty or binary/corrupt files cleanly
 * - Never loads huge novels into Compose UI state; stores normalized text in private app storage
 * - Preserves novel ordering, handles duplicate chapter headings, ultra-long paragraphs, and no-heading novels
 */
object TxtImportEngine {

    private val CHAPTER_HEADING_REGEX = Regex(
        """^\s*(?:第\s*[零一二三四五六七八九十百千万两0-9]+\s*[章节回卷部篇集].*|(?i:chapter)\s+\d+.*|[0-9]{1,3}\s*[.、]\s*\S.*)$""",
    )

    private val IMPORT_AD_URL_REGEX = Regex(
        """(?:https?://\S+|(?:www|m)\.[a-z0-9-]+\.[a-z]{2,}|\b[a-z0-9-]{2,}\.(?:com|cn|net|org|cc|la|vip|icu|top|xyz|tv|tw|hk|info)\b)""",
        RegexOption.IGNORE_CASE,
    )

    private val IMPORT_SITE_AD_REGEX = Regex(
        """(?:笔趣阁|新笔趣阁|笔趣看|顶点小说|飘天文学|笔下文学|铅笔小说|奇书网|知轩藏书|宝书网|炫书网|书包网|久久小说|九桃小说|完本神站|八一中文|UU看书|起点中文网|纵横中文网|晋江文学城|飞卢小说|七猫免费|番茄小说|番茄免费|书旗小说|红袖添香|潇湘书院|TXT下载|txt小说|全本下载|精校版|校对版|手打版|请记住本书首发域名|本书首发|最新章节请访问|手机用户请浏览|无弹窗小说|全文免费阅读|一秒记住|天才一秒记住|记住本站|收藏本站|永久地址|最新网址|备用网址|本章未完.*下一页|点击下一页继续阅读|小主，这个章节后面还有哦|后面更精彩|本章尚未结束|喜欢.{1,20}请大家收藏|更新速度全网最快|扫码关注|微信公众号|本书由.{1,24}(?:整理|制作|下载|收集)|附：?【?本作品来自互联网|版权归原作者所有|仅供试阅|请支持正版|正版订阅|章节报错|返回书页|上一章.*下一章)""",
        RegexOption.IGNORE_CASE,
    )

    private val IMPORT_DECORATIVE_REGEX = Regex("""^[\s=\-*~_+#/\\<>|·•●○■□◆◇★☆▲△※—─━…]{4,}$""")

    private fun isObviousAdLine(trimmed: String): Boolean {
        if (trimmed.isEmpty()) return false
        if (IMPORT_DECORATIVE_REGEX.matches(trimmed)) return true
        if (IMPORT_AD_URL_REGEX.containsMatchIn(trimmed)) return true
        if (IMPORT_SITE_AD_REGEX.containsMatchIn(trimmed)) return true
        return false
    }

    private const val MAX_HEADING_LENGTH = 44
    private const val DEFAULT_CHUNK_CHARS = 2600
    private const val MAX_FILE_BYTES = 64L * 1024L * 1024L // 64 MB safety guard

    fun detectCharset(sampleBytes: ByteArray, isTruncatedSample: Boolean = false): Charset {
        if (sampleBytes.size >= 3 &&
            sampleBytes[0] == 0xEF.toByte() &&
            sampleBytes[1] == 0xBB.toByte() &&
            sampleBytes[2] == 0xBF.toByte()
        ) {
            return Charsets.UTF_8
        }
        if (sampleBytes.size >= 2 &&
            sampleBytes[0] == 0xFF.toByte() &&
            sampleBytes[1] == 0xFE.toByte()
        ) {
            return Charsets.UTF_16LE
        }
        if (sampleBytes.size >= 2 &&
            sampleBytes[0] == 0xFE.toByte() &&
            sampleBytes[1] == 0xFF.toByte()
        ) {
            return Charsets.UTF_16BE
        }

        // Heuristic check for UTF-16 without BOM (frequent NUL bytes)
        val zeroCount = sampleBytes.count { it == 0.toByte() }
        if (sampleBytes.size >= 16 && zeroCount > sampleBytes.size / 4) {
            val oddZeros = sampleBytes.indices.count { it % 2 == 1 && sampleBytes[it] == 0.toByte() }
            val evenZeros = sampleBytes.indices.count { it % 2 == 0 && sampleBytes[it] == 0.toByte() }
            if (oddZeros > evenZeros * 2) return Charsets.UTF_16LE
            if (evenZeros > oddZeros * 2) return Charsets.UTF_16BE
            throw TxtImportException("文件似乎不是纯文本（包含异常二进制内容）", isEncodingFailure = true)
        }

        // Try strict UTF-8 decoding
        if (canDecodeStrictly(sampleBytes, Charsets.UTF_8, isTruncatedSample)) {
            return Charsets.UTF_8
        }

        // Try GB18030 (superset of GBK / GB2312)
        val gb18030 = runCatching { Charset.forName("GB18030") }.getOrElse { Charset.forName("GBK") }
        if (canDecodeStrictly(sampleBytes, gb18030, isTruncatedSample)) {
            return gb18030
        }

        throw TxtImportException("无法自动识别文件编码，请手动选择 UTF-8、GB18030 或 UTF-16", isEncodingFailure = true)
    }

    private fun canDecodeStrictly(bytes: ByteArray, charset: Charset, isTruncatedSample: Boolean): Boolean {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val inBuf = ByteBuffer.wrap(bytes)
        val outBuf = java.nio.CharBuffer.allocate(bytes.size + 16)
        val result = decoder.decode(inBuf, outBuf, !isTruncatedSample)
        return result.isUnderflow
    }

    fun importFromStream(
        inputStream: InputStream,
        originalFileName: String,
        ownerId: String,
        storage: LocalStorageManager,
        charsetOption: TxtCharsetOption = TxtCharsetOption.AUTO,
    ): ImportedTxtResult {
        val bookId = "book_" + UUID.randomUUID().toString().replace("-", "").take(16)
        val rawFile = File(storage.tempDir(ownerId), "$bookId.raw.tmp")
        val shaDigest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L

        try {
            val buf = ByteArray(16 * 1024)
            rawFile.outputStream().use { out ->
                while (true) {
                    val n = inputStream.read(buf)
                    if (n <= 0) break
                    totalBytes += n
                    if (totalBytes > MAX_FILE_BYTES) {
                        throw TxtImportException("文件超过 64 MB 上限，无法导入")
                    }
                    shaDigest.update(buf, 0, n)
                    out.write(buf, 0, n)
                }
            }

            if (totalBytes == 0L) {
                throw TxtImportException("文件内容为空，没有读取到正文")
            }

            val sampleLen = minOf(totalBytes.toInt(), 32 * 1024)
            val sample = ByteArray(sampleLen)
            FileInputStream(rawFile).use { fis ->
                var off = 0
                while (off < sampleLen) {
                    val r = fis.read(sample, off, sampleLen - off)
                    if (r <= 0) break
                    off += r
                }
            }

            val charset = when (charsetOption) {
                TxtCharsetOption.AUTO -> detectCharset(sample, isTruncatedSample = totalBytes > sampleLen)
                else -> Charset.forName(charsetOption.charsetName)
            }

            val targetFile = File(storage.booksDir(ownerId), "$bookId.txt")
            val parsed = parseAndNormalizeToFile(rawFile, targetFile, charset, storage)
            val shaHex = shaDigest.digest().joinToString("") { "%02x".format(it) }

            val cleanTitle = originalFileName
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .replace(Regex("\\.txt$", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { "未命名作品" }
                .take(30)

            return ImportedTxtResult(
                bookId = bookId,
                suggestedTitle = cleanTitle,
                sourcePath = targetFile.absolutePath,
                sourceSha256 = shaHex,
                detectedCharset = charset.name(),
                totalChars = parsed.totalChars,
                chapters = parsed.chapters,
                needsManualSplitHint = parsed.needsManualSplitHint,
            )
        } finally {
            rawFile.delete()
        }
    }

    private data class NormalizedParseOutput(
        val totalChars: Int,
        val chapters: List<ParsedChapter>,
        val needsManualSplitHint: Boolean,
    )

    private fun parseAndNormalizeToFile(
        rawFile: File,
        targetFile: File,
        charset: Charset,
        storage: LocalStorageManager,
    ): NormalizedParseOutput {
        val detectedChapters = mutableListOf<ParsedChapter>()
        var currentTitle: String? = null
        var currentStart = 0L
        var currentChars = 0
        var totalChars = 0L
        var isFirstLine = true
        var headingCount = 0

        storage.atomicWrite(targetFile) { out ->
            val writer = out.bufferedWriter(Charsets.UTF_8)
            BufferedReader(InputStreamReader(FileInputStream(rawFile), charset), 16 * 1024).use { reader ->
                while (true) {
                    var line = reader.readLine() ?: break
                    if (isFirstLine) {
                        line = line.removePrefix("\uFEFF")
                        isFirstLine = false
                    }
                    val trimmed = line.replace(Regex("[\u200B-\u200F\u2060\uFEFF\u00AD\u3000]"), " ").trim()
                    if (isObviousAdLine(trimmed)) {
                        continue
                    }
                    val isHeading = trimmed.isNotEmpty() &&
                        trimmed.length <= MAX_HEADING_LENGTH &&
                        CHAPTER_HEADING_REGEX.matches(trimmed)

                    if (isHeading) {
                        if (currentTitle != null && currentChars > 0) {
                            detectedChapters.add(
                                ParsedChapter(
                                    orderIndex = detectedChapters.size + 1,
                                    title = currentTitle!!,
                                    startCharOffset = currentStart,
                                    endCharOffset = totalChars,
                                    charCount = currentChars,
                                ),
                            )
                        } else if (currentTitle == null && currentChars > 0) {
                            detectedChapters.add(
                                ParsedChapter(
                                    orderIndex = detectedChapters.size + 1,
                                    title = "序章",
                                    startCharOffset = 0L,
                                    endCharOffset = totalChars,
                                    charCount = currentChars,
                                ),
                            )
                        }
                        headingCount += 1
                        currentTitle = trimmed
                        currentStart = totalChars
                        currentChars = 0
                    }

                    writer.write(line)
                    writer.write("\n")
                    val visibleCount = trimmed.length
                    currentChars += visibleCount
                    totalChars += line.length + 1
                }
            }
            writer.flush()
        }

        if (totalChars == 0L || (detectedChapters.isEmpty() && currentChars == 0)) {
            targetFile.delete()
            throw TxtImportException("文件中没有读取到有效正文")
        }

        if (currentTitle != null) {
            detectedChapters.add(
                ParsedChapter(
                    orderIndex = detectedChapters.size + 1,
                    title = currentTitle!!,
                    startCharOffset = currentStart,
                    endCharOffset = totalChars,
                    charCount = currentChars,
                ),
            )
        } else {
            // No headings found: return single chapter + hint so user can auto-split by paragraphs
            detectedChapters.add(
                ParsedChapter(
                    orderIndex = 1,
                    title = "全文",
                    startCharOffset = 0L,
                    endCharOffset = totalChars,
                    charCount = currentChars,
                ),
            )
        }

        val totalVisibleChars = detectedChapters.sumOf { it.charCount }
        return NormalizedParseOutput(
            totalChars = totalVisibleChars,
            chapters = detectedChapters,
            needsManualSplitHint = headingCount == 0 && totalVisibleChars > DEFAULT_CHUNK_CHARS,
        )
    }

    /**
     * Paragraph-aware auto-splitter for novels without chapter headings.
     * Streams from the normalized UTF-8 file so ultra-long paragraphs never cause OOM.
     */
    fun autoSplitByParagraphs(
        normalizedFile: File,
        targetCharsPerChapter: Int = DEFAULT_CHUNK_CHARS,
    ): List<ParsedChapter> {
        val result = mutableListOf<ParsedChapter>()
        var chunkStart = 0L
        var chunkVisibleChars = 0
        var offset = 0L

        normalizedFile.bufferedReader(Charsets.UTF_8).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                val lineLen = line.length + 1L
                val visible = line.trim().length

                if (visible > targetCharsPerChapter * 2 && chunkVisibleChars == 0) {
                    // Ultra-long single paragraph: split into bounded slices
                    var slicePos = 0
                    while (slicePos < line.length) {
                        val end = minOf(line.length, slicePos + targetCharsPerChapter)
                        val sliceChars = line.substring(slicePos, end).trim().length
                        result.add(
                            ParsedChapter(
                                orderIndex = result.size + 1,
                                title = "第 ${result.size + 1} 章",
                                startCharOffset = offset + slicePos,
                                endCharOffset = offset + end,
                                charCount = maxOf(1, sliceChars),
                            ),
                        )
                        slicePos = end
                    }
                    offset += lineLen
                    chunkStart = offset
                    continue
                }

                chunkVisibleChars += visible
                offset += lineLen

                if (chunkVisibleChars >= targetCharsPerChapter) {
                    result.add(
                        ParsedChapter(
                            orderIndex = result.size + 1,
                            title = "第 ${result.size + 1} 章",
                            startCharOffset = chunkStart,
                            endCharOffset = offset,
                            charCount = chunkVisibleChars,
                        ),
                    )
                    chunkStart = offset
                    chunkVisibleChars = 0
                }
            }
        }

        if (chunkVisibleChars > 0) {
            result.add(
                ParsedChapter(
                    orderIndex = result.size + 1,
                    title = "第 ${result.size + 1} 章",
                    startCharOffset = chunkStart,
                    endCharOffset = offset,
                    charCount = chunkVisibleChars,
                ),
            )
        }
        return result
    }
}
