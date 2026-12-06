package sondy.fasite.bluebridge.coreengine

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class SegmentIR(
    val id: String,
    val kind: String, // "narration" | "dialogue"
    val speakerId: String, // "narr" | "cNNN" | "unknown"
    val emotion: String, // closed 11-emotion wireName
    val cpStart: Int,
    val cpEnd: Int,
    val sourceText: String,
    val renderText: String,
    val renderOps: List<String> = emptyList(),
    val chunkId: String = "",
    val origin: String = "default", // "default" | "llm" | "no_dialogue"
    val flags: List<String> = emptyList(),
)

@Serializable
data class IrCoverage(
    val sourceCpLen: Int,
    val segmentCpSum: Int,
    val gaps: Int,
    val overlaps: Int,
    val exactVerbatimMatch: Boolean,
)

@Serializable
data class ChunkCompileStat(
    val chunkId: String,
    val attempts: Int,
    val repaired: Boolean,
    val split: Boolean,
    val firstPassOk: Boolean,
    val inputTokens: Int = 0,
    val cachedInputTokens: Int = 0,
    val outputTokens: Int = 0,
    val latencyMs: Long = 0,
    val errors: List<String> = emptyList(),
)

@Serializable
data class ChapterIR(
    val schema: String = "sondy.ir.v1",
    val bookId: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val chapterSha256: String,
    val textCpLen: Int,
    val segments: List<SegmentIR>,
    val coverage: IrCoverage,
    val chunkStats: List<ChunkCompileStat> = emptyList(),
    val diagnostics: List<String> = emptyList(),
    val pipelineVersion: String = PromptTemplates.ENGINE_VERSION,
    val promptVersion: String = PromptTemplates.PROMPT_VERSION,
    val protocolVersion: String = PromptTemplates.PROTOCOL_VERSION,
    val model: String = "",
    val speakerNames: Map<String, String> = emptyMap(),
) {
    fun toJson(): String = IrJson.encodeToString(this)

    companion object {
        val IrJson = Json {
            prettyPrint = false
            encodeDefaults = true
            ignoreUnknownKeys = true
        }

        fun fromJson(raw: String): ChapterIR = IrJson.decodeFromString(raw)
    }
}

data class IrValidationResult(
    val ok: Boolean,
    val coverage: IrCoverage,
    val errors: List<String>,
)

/**
 * Strict IR_V1 validator verifying 100% lossless source recovery, 0 gaps, 0 overlaps,
 * code-point span integrity, closed emotion vocabulary, and speaker ID format.
 */
object IrValidator {

    private val SPEAKER_RE = Regex("^(?:narr|unknown|c\\d{3,})$")

    fun validate(chapterText: String, ir: ChapterIR): IrValidationResult {
        val errors = mutableListOf<String>()
        val table = CharMap.Table(chapterText)
        val n = table.cpLength

        val expectedSha = SourceIngest.sha256Hex(chapterText.toByteArray(Charsets.UTF_8))
        if (ir.chapterSha256 != expectedSha) {
            errors += "chapter_sha256 mismatch"
        }
        if (ir.textCpLen != n) {
            errors += "text_cp_len ${ir.textCpLen} != actual $n"
        }

        var pos = 0
        var gaps = 0
        var overlaps = 0
        var cpSum = 0
        val seenIds = HashSet<String>(ir.segments.size)
        val rebuilt = StringBuilder(chapterText.length)

        for (seg in ir.segments) {
            if (!seenIds.add(seg.id)) {
                errors += "duplicate segment id: ${seg.id}"
            }
            if (seg.kind != "narration" && seg.kind != "dialogue") {
                errors += "invalid kind ${seg.kind} on ${seg.id}"
            }
            if (!SPEAKER_RE.matches(seg.speakerId)) {
                errors += "invalid speaker_id ${seg.speakerId} on ${seg.id}"
            }
            if (seg.kind == "narration" && seg.speakerId != "narr") {
                errors += "narration segment ${seg.id} must use speaker narr, got ${seg.speakerId}"
            }
            if (seg.emotion !in Emotion.ALL_WIRE_NAMES) {
                errors += "invalid emotion ${seg.emotion} on ${seg.id}"
            }
            if (seg.cpStart < 0 || seg.cpEnd > n || seg.cpStart > seg.cpEnd) {
                errors += "out-of-bounds span [${seg.cpStart}, ${seg.cpEnd}) on ${seg.id}"
                continue
            }
            if (seg.cpStart < pos) {
                overlaps += minOf(pos, seg.cpEnd) - seg.cpStart
                errors += "overlap at ${seg.id}: start ${seg.cpStart} < pos $pos"
            } else if (seg.cpStart > pos) {
                gaps += seg.cpStart - pos
                errors += "gap before ${seg.id}: pos $pos .. ${seg.cpStart}"
            }
            val expectedSlice = table.slice(seg.cpStart, seg.cpEnd)
            if (seg.sourceText != expectedSlice) {
                errors += "source_text mismatch on ${seg.id}"
            }
            rebuilt.append(seg.sourceText)
            cpSum += (seg.cpEnd - seg.cpStart)
            if (seg.cpEnd > pos) pos = seg.cpEnd
        }

        if (pos < n) {
            gaps += n - pos
            errors += "trailing uncovered text [$pos, $n)"
        }
        val exact = rebuilt.toString() == chapterText
        if (!exact) {
            errors += "concatenated segment source_text != chapterText"
        }

        val coverage = IrCoverage(
            sourceCpLen = n,
            segmentCpSum = cpSum,
            gaps = gaps,
            overlaps = overlaps,
            exactVerbatimMatch = exact,
        )
        return IrValidationResult(ok = errors.isEmpty(), coverage = coverage, errors = errors)
    }
}
