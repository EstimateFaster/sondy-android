package sondy.fasite.bluebridge.coreengine

/**
 * Deterministic, lossless chapter text segmenter and chunker.
 *
 * Ported faithfully from Sondy Engine Lab `segmenter.py`:
 * - Exact lossless code-point partition of `[0, cpLen(text))` (0 gaps, 0 overlaps,
 *   `segments.joinToString("") { it.sourceText } == text`).
 * - Quote pairs (`“”`, `「」`, `『』`, `""`, `''`) isolated as `dialogue` with
 *   `renderOps = ["strip_quotes", "ws_collapse"]`, split at > 300 chars.
 * - Narration split at sentence punctuation & speech-cue punctuation, marking risk
 *   candidates (`speech_cue_tail`, `speech_cue_follows`, `speech_cue_cont`,
 *   `quote_in_narration`) and greedily merged up to 80 chars without mixing risk classes.
 * - Nonstandard space-delimited paragraphs handled cleanly.
 * - Chunks split strictly on paragraph boundaries (`coreChars = 6000`, `contextChars = 300`).
 */
data class Segment(
    val id: String,
    val paraIdx: Int,
    val cpStart: Int,
    val cpEnd: Int,
    val sourceText: String,
    val renderText: String,
    val renderOps: List<String>,
    val preKind: String, // "narration" | "dialogue"
    val risk: Boolean = false,
    val riskReason: String? = null,
)

data class Chunk(
    val id: String,
    val index: Int,
    val contextSegments: List<Segment>,
    val coreSegments: List<Segment>,
    val coreCpStart: Int,
    val coreCpEnd: Int,
) {
    val coreIds: Set<String> get() = coreSegments.map { it.id }.toSet()
    val coreCharCount: Int get() = coreSegments.sumOf { it.cpEnd - it.cpStart }
}

data class PartitionValidation(
    val ok: Boolean,
    val gaps: Int,
    val overlaps: Int,
    val exactVerbatim: Boolean,
    val errors: List<String>,
)

object Segmenter {

    const val DEFAULT_CORE_CHARS = 6000
    const val DEFAULT_CONTEXT_CHARS = 300
    const val MAX_DIALOGUE_CHARS = 300
    const val MAX_NARRATION_MERGE_CHARS = 80

    private val QUOTE_PAIRS: Map<Char, Char> = mapOf(
        '“' to '”',
        '「' to '」',
        '『' to '』',
        '"' to '"',
        '\'' to '\'',
    )
    private val CLOSING_QUOTES: Set<Char> = setOf('”', '」', '』', '"', '\'')
    private val SENTENCE_END: Set<Char> = setOf('。', '！', '？', '!', '?', '…')
    private val PAUSE_PUNCT: Set<Char> = setOf('，', '、', '；', '：', ',', ';', ':')
    private val SPEECH_CUE_RE = Regex(
        """(?:说道|笑道|冷笑道|怒道|喝道|问道|答道|喊道|叫道|低声道|沉声道|叹道|轻声道|冷声道|大声道|急道|忙道|说|道|问|答|喊|叫|骂|吼|嚷|喃喃|自语|开口|接话|插嘴|冷哼)[：:，,]?\s*$""",
    )
    private val WS_RE = Regex("\\s+")

    fun applyRenderOps(sourceText: String, ops: List<String>): String {
        var out = sourceText
        for (op in ops) {
            out = when (op) {
                "strip_quotes" -> stripOuterQuotes(out)
                "ws_collapse" -> WS_RE.replace(out.trim(), " ")
                else -> out
            }
        }
        return out
    }

    private fun stripOuterQuotes(s: String): String {
        val t = s.trim()
        if (t.length < 2) return t
        val open = t.first()
        val close = QUOTE_PAIRS[open]
        return if (close != null && t.last() == close) {
            t.substring(1, t.length - 1).trim()
        } else {
            t
        }
    }

    fun segmentChapter(text: String): List<Segment> {
        if (text.isEmpty()) return emptyList()
        val table = CharMap.Table(text)
        val totalCp = table.cpLength

        // 1. Split into lossless paragraph spans (UTF-16 indices) covering [0, text.length)
        val paraSpans = splitParagraphSpans(text)
        val segments = mutableListOf<Segment>()
        var nextId = 1

        for ((paraIdx, span) in paraSpans.withIndex()) {
            val (uStart, uEnd) = span
            val paraText = text.substring(uStart, uEnd)
            if (paraText.isBlank()) {
                val cpS = table.toCp(uStart)
                val cpE = table.toCp(uEnd)
                segments += Segment(
                    id = "s%04d".format(nextId++),
                    paraIdx = paraIdx,
                    cpStart = cpS,
                    cpEnd = cpE,
                    sourceText = paraText,
                    renderText = "",
                    renderOps = emptyList(),
                    preKind = "narration",
                )
                continue
            }

            // 2. Partition paragraph into dialogue-quote atoms & narration atoms (lossless)
            val atoms = splitQuoteAtoms(paraText)
            val taggedAtoms = mutableListOf<Atom>()
            for (atom in atoms) {
                if (atom.isDialogue) {
                    taggedAtoms += splitOversizedDialogue(atom, paraText)
                } else {
                    taggedAtoms += splitAndMergeNarration(atom, paraText)
                }
            }

            // Mark risk cues across adjacent narration atoms
            var cueFollowRemaining = 0
            for (i in taggedAtoms.indices) {
                val a = taggedAtoms[i]
                val slice = paraText.substring(a.relStart, a.relEnd)
                if (a.isDialogue) {
                    cueFollowRemaining = 0
                    continue
                }
                if (slice.isBlank()) continue
                var risk = a.risk
                var reason = a.riskReason
                if (cueFollowRemaining > 0) {
                    risk = true
                    reason = reason ?: if (cueFollowRemaining == 2) "speech_cue_follows" else "speech_cue_cont"
                    cueFollowRemaining--
                }
                if (SPEECH_CUE_RE.containsMatchIn(slice.trimEnd())) {
                    risk = true
                    reason = reason ?: "speech_cue_tail"
                    cueFollowRemaining = 2
                }
                if (!risk && (slice.contains('“') || slice.contains('”') || slice.contains('「') || slice.contains('」'))) {
                    risk = true
                    reason = "quote_in_narration"
                }
                taggedAtoms[i] = a.copy(risk = risk, riskReason = reason)
            }

            for (atom in taggedAtoms) {
                val absUStart = uStart + atom.relStart
                val absUEnd = uStart + atom.relEnd
                if (absUStart == absUEnd) continue
                val src = text.substring(absUStart, absUEnd)
                val ops = if (atom.isDialogue) {
                    listOf("strip_quotes", "ws_collapse")
                } else if (src.isBlank()) {
                    emptyList()
                } else {
                    listOf("ws_collapse")
                }
                segments += Segment(
                    id = "s%04d".format(nextId++),
                    paraIdx = paraIdx,
                    cpStart = table.toCp(absUStart),
                    cpEnd = table.toCp(absUEnd),
                    sourceText = src,
                    renderText = applyRenderOps(src, ops),
                    renderOps = ops,
                    preKind = if (atom.isDialogue) "dialogue" else "narration",
                    risk = atom.risk,
                    riskReason = atom.riskReason,
                )
            }
        }

        // Verify exact partition invariants defensively
        val check = validatePartition(text, segments)
        require(check.ok) { "Segmenter invariant violation: ${check.errors.joinToString("; ")}" }
        require(segments.last().cpEnd == totalCp) { "Segmenter trailing mismatch" }
        return segments
    }

    private data class Atom(
        val relStart: Int,
        val relEnd: Int,
        val isDialogue: Boolean,
        val risk: Boolean = false,
        val riskReason: String? = null,
    )

    private fun splitParagraphSpans(text: String): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()
        var i = 0
        val n = text.length
        while (i < n) {
            val nl = text.indexOf('\n', i)
            val end = if (nl == -1) n else nl + 1
            result += i to end
            i = end
        }
        return result
    }

    private fun splitQuoteAtoms(para: String): List<Atom> {
        val atoms = mutableListOf<Atom>()
        val n = para.length
        var cursor = 0
        var i = 0
        while (i < n) {
            val ch = para[i]
            val closing = QUOTE_PAIRS[ch]
            // Avoid matching ASCII apostrophe inside English contractions like don't / it's
            val validQuoteStart = closing != null && !(ch == '\'' && i > 0 && para[i - 1].isLetter())
            if (validQuoteStart) {
                val closeIdx = findClosingQuote(para, i + 1, closing!!)
                if (closeIdx != -1) {
                    val content = para.substring(i + 1, closeIdx).trim()
                    // Treat genuine dialogue quotes (non-empty and not tiny 1-char inline emphasis unless ended with punct)
                    val looksLikeDialogue = content.isNotEmpty() && (
                        content.length >= 2 || content.any { it in SENTENCE_END || it in PAUSE_PUNCT }
                        )
                    if (looksLikeDialogue) {
                        if (i > cursor) {
                            atoms += Atom(cursor, i, isDialogue = false)
                        }
                        atoms += Atom(i, closeIdx + 1, isDialogue = true)
                        cursor = closeIdx + 1
                        i = cursor
                        continue
                    }
                }
            }
            i++
        }
        if (cursor < n) {
            atoms += Atom(cursor, n, isDialogue = false)
        }
        return atoms
    }

    private fun findClosingQuote(s: String, from: Int, closing: Char): Int {
        var i = from
        while (i < s.length) {
            if (s[i] == closing) {
                if (closing == '\'' && i + 1 < s.length && s[i + 1].isLetter()) {
                    i++
                    continue
                }
                return i
            }
            i++
        }
        return -1
    }

    private fun splitOversizedDialogue(atom: Atom, para: String): List<Atom> {
        val sub = para.substring(atom.relStart, atom.relEnd)
        if (CharMap.cpLen(sub) <= MAX_DIALOGUE_CHARS) return listOf(atom)

        val out = mutableListOf<Atom>()
        var start = atom.relStart
        val end = atom.relEnd
        while (start < end) {
            val remaining = para.substring(start, end)
            if (CharMap.cpLen(remaining) <= MAX_DIALOGUE_CHARS) {
                out += Atom(start, end, isDialogue = true)
                break
            }
            val limitU = start + CharMap.utf16Offset(remaining, MAX_DIALOGUE_CHARS)
            var splitAt = -1
            for (k in limitU downTo start + 1) {
                val prev = para[k - 1]
                if (prev in SENTENCE_END || prev in PAUSE_PUNCT) {
                    splitAt = k
                    break
                }
            }
            if (splitAt <= start) {
                splitAt = limitU
            }
            // Never split inside surrogate pair
            if (splitAt < end && Character.isLowSurrogate(para[splitAt])) {
                splitAt--
            }
            out += Atom(start, splitAt, isDialogue = true)
            start = splitAt
        }
        return out
    }

    private fun splitAndMergeNarration(atom: Atom, para: String): List<Atom> {
        val text = para.substring(atom.relStart, atom.relEnd)
        if (text.isBlank()) return listOf(atom)

        // Handle nonstandard space-delimited runs (3+ spaces or full-width spaces separating clauses)
        val rawPieces = mutableListOf<Atom>()
        var start = atom.relStart
        var i = atom.relStart
        val end = atom.relEnd
        while (i < end) {
            val ch = para[i]
            val atSentenceEnd = ch in SENTENCE_END && (i + 1 >= end || para[i + 1] !in CLOSING_QUOTES)
            val atSpaceRun = (ch == '　' && i + 1 < end && para[i + 1] == '　') ||
                (ch == ' ' && i + 2 < end && para[i + 1] == ' ' && para[i + 2] == ' ')
            if (atSentenceEnd) {
                var cut = i + 1
                while (cut < end && para[cut] in SENTENCE_END) cut++
                rawPieces += Atom(start, cut, isDialogue = false)
                start = cut
                i = cut
                continue
            }
            if (atSpaceRun && i > start) {
                rawPieces += Atom(start, i, isDialogue = false)
                start = i
                while (i < end && (para[i] == ' ' || para[i] == '　')) i++
                continue
            }
            i++
        }
        if (start < end) {
            rawPieces += Atom(start, end, isDialogue = false)
        }

        // Greedy merge short adjacent narration pieces up to MAX_NARRATION_MERGE_CHARS without mixing speech cues
        val merged = mutableListOf<Atom>()
        for (piece in rawPieces) {
            val pText = para.substring(piece.relStart, piece.relEnd)
            val pHasCue = SPEECH_CUE_RE.containsMatchIn(pText.trimEnd())
            if (merged.isEmpty()) {
                merged += piece
                continue
            }
            val prev = merged.last()
            val prevText = para.substring(prev.relStart, prev.relEnd)
            val prevHasCue = SPEECH_CUE_RE.containsMatchIn(prevText.trimEnd())
            val combinedLen = CharMap.cpLen(prevText) + CharMap.cpLen(pText)
            if (!prevHasCue && !pHasCue && combinedLen <= MAX_NARRATION_MERGE_CHARS && prevText.isNotBlank() && pText.isNotBlank()) {
                merged[merged.lastIndex] = prev.copy(relEnd = piece.relEnd)
            } else {
                merged += piece
            }
        }
        return merged
    }

    fun validatePartition(chapterText: String, segments: List<Segment>): PartitionValidation {
        val errors = mutableListOf<String>()
        val table = CharMap.Table(chapterText)
        val n = table.cpLength
        var pos = 0
        var gaps = 0
        var overlaps = 0
        val rebuilt = StringBuilder(chapterText.length)

        for (seg in segments) {
            if (seg.cpStart < 0 || seg.cpEnd > n || seg.cpStart > seg.cpEnd) {
                errors += "out of bounds ${seg.id}: [${seg.cpStart}, ${seg.cpEnd})"
                continue
            }
            if (seg.cpStart < pos) {
                overlaps += minOf(pos, seg.cpEnd) - seg.cpStart
                errors += "overlap at ${seg.id}"
            } else if (seg.cpStart > pos) {
                gaps += seg.cpStart - pos
                errors += "gap before ${seg.id}"
            }
            val expected = table.slice(seg.cpStart, seg.cpEnd)
            if (seg.sourceText != expected) {
                errors += "source mismatch at ${seg.id}"
            }
            rebuilt.append(seg.sourceText)
            if (seg.cpEnd > pos) pos = seg.cpEnd
        }
        if (pos < n) {
            gaps += n - pos
            errors += "uncovered tail [$pos, $n)"
        }
        val exact = rebuilt.toString() == chapterText
        if (!exact) errors += "rebuilt text mismatch"
        return PartitionValidation(
            ok = errors.isEmpty(),
            gaps = gaps,
            overlaps = overlaps,
            exactVerbatim = exact,
            errors = errors,
        )
    }

    /**
     * Groups segments into LLM annotation chunks on paragraph boundaries.
     * Each chunk has read-only preceding [contextSegments] (~[contextChars]) and
     * writable [coreSegments] (~[coreChars]).
     */
    fun makeChunks(
        segments: List<Segment>,
        coreChars: Int = DEFAULT_CORE_CHARS,
        contextChars: Int = DEFAULT_CONTEXT_CHARS,
    ): List<Chunk> {
        if (segments.isEmpty()) return emptyList()
        require(coreChars > 0) { "coreChars must be > 0" }

        // Group segments by paraIdx preserving exact order
        val paras = mutableListOf<List<Segment>>()
        var curPara = mutableListOf<Segment>()
        var lastParaIdx = segments.first().paraIdx
        for (seg in segments) {
            if (seg.paraIdx != lastParaIdx && curPara.isNotEmpty()) {
                paras += curPara
                curPara = mutableListOf()
                lastParaIdx = seg.paraIdx
            }
            curPara += seg
        }
        if (curPara.isNotEmpty()) paras += curPara

        val coreGroups = mutableListOf<List<Segment>>()
        var acc = mutableListOf<Segment>()
        var accLen = 0
        for (para in paras) {
            val paraLen = para.sumOf { it.cpEnd - it.cpStart }
            if (acc.isNotEmpty() && accLen + paraLen > coreChars) {
                coreGroups += acc
                acc = mutableListOf()
                accLen = 0
            }
            acc += para
            accLen += paraLen
        }
        if (acc.isNotEmpty()) coreGroups += acc

        val chunks = mutableListOf<Chunk>()
        val seenSoFar = mutableListOf<Segment>()
        for ((idx, core) in coreGroups.withIndex()) {
            val ctx = mutableListOf<Segment>()
            var ctxLen = 0
            for (k in seenSoFar.lastIndex downTo 0) {
                val s = seenSoFar[k]
                val sLen = s.cpEnd - s.cpStart
                if (ctx.isNotEmpty() && ctxLen + sLen > contextChars) break
                ctx.add(0, s)
                ctxLen += sLen
            }
            chunks += Chunk(
                id = "ck%03d".format(idx + 1),
                index = idx,
                contextSegments = ctx,
                coreSegments = core,
                coreCpStart = core.first().cpStart,
                coreCpEnd = core.last().cpEnd,
            )
            seenSoFar += core
        }
        return chunks
    }
}
