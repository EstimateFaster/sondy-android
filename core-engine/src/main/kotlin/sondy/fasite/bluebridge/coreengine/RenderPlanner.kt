package sondy.fasite.bluebridge.coreengine

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Deterministic render planner transforming [ChapterIR] + [CharacterRegistry] into
 * merged/split TTS [RenderUnit]s with pause timings and content-addressed cache keys.
 *
 * Inherited rules from Sondy Engine Lab `plan.py`:
 * - Merge adjacent non-whitespace segments sharing `(voiceId, speed, emotion, kind, speakerId)`
 *   up to 200 code points, NEVER crossing paragraph breaks (`\n`) or pause boundaries.
 * - Split oversized segments (> 200 code points) deterministically at sentence/clause punctuation
 *   (NEVER truncating text).
 * - Pause durations:
 *   - dialogue -> narration: 350ms
 *   - narration -> narration: 700ms
 *   - dialogue -> dialogue: 250ms
 *   - narration -> dialogue: 200ms
 *   - final trailing pause: 300ms
 */
@Serializable
data class RenderUnit(
    val unitId: String,
    val index: Int,
    val segmentIds: List<String>,
    val kind: String, // "narration" | "dialogue"
    val speakerId: String,
    val voiceId: String,
    val voiceCategory: String,
    val emotion: String,
    val speed: Float? = null,
    val text: String,
    val ttsText: String,
    val utf8Bytes: Int,
    val pauseAfterMs: Int,
    val cacheKey: String,
)

@Serializable
data class ChapterRenderPlan(
    val schema: String = "sondy.render_plan.v1",
    val bookId: String,
    val chapterIndex: Int,
    val chapterSha256: String,
    val ttsModel: String,
    val ttsProtocol: String = TTS_PROTOCOL_VERSION,
    val units: List<RenderUnit>,
) {
    val totalUtf8Bytes: Int get() = units.sumOf { it.utf8Bytes }

    fun toJson(): String = PlanJson.encodeToString(this)

    companion object {
        const val TTS_PROTOCOL_VERSION = "fish_http_mp3_64k_v1"
        private val PlanJson = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        fun fromJson(raw: String): ChapterRenderPlan = PlanJson.decodeFromString(raw)
    }
}

object RenderPlanner {

    const val MAX_UNIT_CHARS = 200
    const val PAUSE_DIALOGUE_TO_NARRATION_MS = 350
    const val PAUSE_NARRATION_TO_NARRATION_MS = 700
    const val PAUSE_DIALOGUE_TO_DIALOGUE_MS = 250
    const val PAUSE_NARRATION_TO_DIALOGUE_MS = 200
    const val PAUSE_FINAL_MS = 300

    private val SPLIT_PUNCT = setOf('。', '！', '？', '!', '?', '…', '；', ';', '，', ',', '、', '：', ':')

    fun pauseBetween(prevKind: String, nextKind: String): Int = when {
        prevKind == "dialogue" && nextKind == "narration" -> PAUSE_DIALOGUE_TO_NARRATION_MS
        prevKind == "narration" && nextKind == "narration" -> PAUSE_NARRATION_TO_NARRATION_MS
        prevKind == "dialogue" && nextKind == "dialogue" -> PAUSE_DIALOGUE_TO_DIALOGUE_MS
        prevKind == "narration" && nextKind == "dialogue" -> PAUSE_NARRATION_TO_DIALOGUE_MS
        else -> PAUSE_NARRATION_TO_NARRATION_MS
    }

    fun computeCacheKey(
        text: String,
        emotion: String,
        voiceId: String,
        speed: Float?,
        model: String,
        protocol: String = ChapterRenderPlan.TTS_PROTOCOL_VERSION,
    ): String {
        val canonical = buildJsonObject {
            put("text", text.trim())
            put("emotion", emotion)
            put("voice_id", voiceId)
            put("speed", speed?.let { "%.3f".format(java.util.Locale.US, it) } ?: "null")
            put("model", model)
            put("protocol", protocol)
        }.toString()
        return SourceIngest.sha256Hex(canonical.toByteArray(Charsets.UTF_8))
    }

    fun buildPlan(
        ir: ChapterIR,
        registry: CharacterRegistry,
        narratorVoiceId: String = VoicePool.NARRATOR_VOICE_ID,
        singleNarratorMode: Boolean = false,
        ttsModel: String = FishTtsClient.DEFAULT_MODEL,
        maxUnitChars: Int = MAX_UNIT_CHARS,
    ): ChapterRenderPlan {
        data class RawPiece(
            val segId: String,
            val kind: String,
            val speakerId: String,
            val voiceId: String,
            val voiceCategory: String,
            val emotion: Emotion,
            val speed: Float?,
            val text: String,
            val endsParagraph: Boolean,
        )

        val safeNarratorVoiceId = VoicePool.resolveFishVoiceId(narratorVoiceId)
        val pieces = mutableListOf<RawPiece>()
        for (seg in ir.segments) {
            val clean = seg.renderText.trim()
            if (clean.isEmpty()) continue

            val endsPara = seg.sourceText.contains('\n')
            val (kind, speakerId, voiceId, voiceCat, speed, emotion) = if (singleNarratorMode || seg.kind == "narration") {
                val emo = if (singleNarratorMode) Emotion.NEUTRAL else (Emotion.normalizeOrNull(seg.emotion) ?: Emotion.NEUTRAL)
                SixTuple(
                    "narration",
                    "narr",
                    safeNarratorVoiceId,
                    VoicePool.NARRATOR_CATEGORY,
                    null,
                    emo,
                )
            } else {
                val rec = if (seg.speakerId.startsWith("c")) registry.get(seg.speakerId) else null
                val rawVid = rec?.providerVoiceId ?: VoicePool.voiceIdFor(VoicePool.fallbackCategory("unknown", "minor"))
                val vid = VoicePool.resolveFishVoiceId(rawVid, safeNarratorVoiceId)
                val cat = rec?.voiceCategory ?: VoicePool.fallbackCategory("unknown", "minor")
                val emo = Emotion.normalizeOrNull(seg.emotion) ?: Emotion.NEUTRAL
                SixTuple("dialogue", seg.speakerId, vid, cat, rec?.speed, emo)
            }

            val splitTexts = splitTextDeterministically(clean, maxUnitChars)
            for ((idx, sub) in splitTexts.withIndex()) {
                pieces += RawPiece(
                    segId = seg.id,
                    kind = kind,
                    speakerId = speakerId,
                    voiceId = voiceId,
                    voiceCategory = voiceCat,
                    emotion = emotion,
                    speed = speed,
                    text = sub,
                    endsParagraph = endsPara && idx == splitTexts.lastIndex,
                )
            }
        }

        // Merge adjacent pieces with identical voice/speed/emotion/kind/speakerId up to maxUnitChars
        // without crossing paragraph boundaries.
        data class MergedDraft(
            val segIds: MutableList<String>,
            val kind: String,
            val speakerId: String,
            val voiceId: String,
            val voiceCategory: String,
            val emotion: Emotion,
            val speed: Float?,
            val text: StringBuilder,
            var endsParagraph: Boolean,
        )

        val merged = mutableListOf<MergedDraft>()
        for (p in pieces) {
            val prev = merged.lastOrNull()
            val canMerge = prev != null &&
                !prev.endsParagraph &&
                prev.voiceId == p.voiceId &&
                prev.speed == p.speed &&
                prev.emotion == p.emotion &&
                prev.kind == p.kind &&
                prev.speakerId == p.speakerId &&
                CharMap.cpLen(prev.text.toString()) + CharMap.cpLen(p.text) <= maxUnitChars

            if (canMerge && prev != null) {
                if (prev.segIds.lastOrNull() != p.segId) prev.segIds += p.segId
                prev.text.append(p.text)
                prev.endsParagraph = p.endsParagraph
            } else {
                merged += MergedDraft(
                    segIds = mutableListOf(p.segId),
                    kind = p.kind,
                    speakerId = p.speakerId,
                    voiceId = p.voiceId,
                    voiceCategory = p.voiceCategory,
                    emotion = p.emotion,
                    speed = p.speed,
                    text = StringBuilder(p.text),
                    endsParagraph = p.endsParagraph,
                )
            }
        }

        val units = merged.mapIndexed { idx, draft ->
            val plain = draft.text.toString().trim()
            val ttsText = Emotion.formatWithFishMarker(plain, draft.emotion)
            val pauseAfter = if (idx + 1 < merged.size) {
                pauseBetween(draft.kind, merged[idx + 1].kind)
            } else {
                PAUSE_FINAL_MS
            }
            val key = computeCacheKey(
                text = plain,
                emotion = draft.emotion.wireName,
                voiceId = draft.voiceId,
                speed = draft.speed,
                model = ttsModel,
            )
            RenderUnit(
                unitId = "u%04d".format(idx + 1),
                index = idx,
                segmentIds = draft.segIds.toList(),
                kind = draft.kind,
                speakerId = draft.speakerId,
                voiceId = draft.voiceId,
                voiceCategory = draft.voiceCategory,
                emotion = draft.emotion.wireName,
                speed = draft.speed,
                text = plain,
                ttsText = ttsText,
                utf8Bytes = ttsText.toByteArray(Charsets.UTF_8).size,
                pauseAfterMs = pauseAfter,
                cacheKey = key,
            )
        }

        return ChapterRenderPlan(
            bookId = ir.bookId,
            chapterIndex = ir.chapterIndex,
            chapterSha256 = ir.chapterSha256,
            ttsModel = ttsModel,
            units = units,
        )
    }

    /**
     * Builds a single [RenderUnit] for per-sentence audition/preview in the Chapter Workbench,
     * sharing the exact same voice resolution, emotion marker, and cache key formula as [buildPlan].
     */
    fun buildSingleSegmentUnit(
        seg: SegmentIR,
        registry: CharacterRegistry,
        narratorVoiceId: String = VoicePool.NARRATOR_VOICE_ID,
        singleNarratorMode: Boolean = false,
        ttsModel: String = FishTtsClient.DEFAULT_MODEL,
    ): RenderUnit? {
        val clean = seg.renderText.trim()
        if (clean.isEmpty()) return null
        val safeNarrator = VoicePool.resolveFishVoiceId(narratorVoiceId)
        val (kind, speakerId, voiceId, voiceCat, speed, emotion) = if (singleNarratorMode || seg.kind == "narration") {
            val emo = if (singleNarratorMode) Emotion.NEUTRAL else (Emotion.normalizeOrNull(seg.emotion) ?: Emotion.NEUTRAL)
            SixTuple("narration", "narr", safeNarrator, VoicePool.NARRATOR_CATEGORY, null, emo)
        } else {
            val rec = if (seg.speakerId.startsWith("c")) registry.get(seg.speakerId) else null
            val rawVid = rec?.providerVoiceId ?: VoicePool.voiceIdFor(VoicePool.fallbackCategory("unknown", "minor"))
            val vid = VoicePool.resolveFishVoiceId(rawVid, safeNarrator)
            val cat = rec?.voiceCategory ?: VoicePool.fallbackCategory("unknown", "minor")
            val emo = Emotion.normalizeOrNull(seg.emotion) ?: Emotion.NEUTRAL
            SixTuple("dialogue", seg.speakerId, vid, cat, rec?.speed, emo)
        }
        val firstChunk = splitTextDeterministically(clean, MAX_UNIT_CHARS).firstOrNull() ?: clean
        val ttsText = Emotion.formatWithFishMarker(firstChunk, emotion)
        val key = computeCacheKey(
            text = firstChunk,
            emotion = emotion.wireName,
            voiceId = voiceId,
            speed = speed,
            model = ttsModel,
        )
        return RenderUnit(
            unitId = "seg_${seg.id}",
            index = 0,
            segmentIds = listOf(seg.id),
            kind = kind,
            speakerId = speakerId,
            voiceId = voiceId,
            voiceCategory = voiceCat,
            emotion = emotion.wireName,
            speed = speed,
            text = firstChunk,
            ttsText = ttsText,
            utf8Bytes = ttsText.toByteArray(Charsets.UTF_8).size,
            pauseAfterMs = PAUSE_FINAL_MS,
            cacheKey = key,
        )
    }

    /**
     * Deterministically splits [text] into chunks of at most [maxChars] code points
     * at natural punctuation boundaries, NEVER truncating a single character.
     */
    fun splitTextDeterministically(text: String, maxChars: Int = MAX_UNIT_CHARS): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (CharMap.cpLen(trimmed) <= maxChars) return listOf(trimmed)

        val out = mutableListOf<String>()
        var remaining = trimmed
        while (remaining.isNotEmpty()) {
            if (CharMap.cpLen(remaining) <= maxChars) {
                out += remaining
                break
            }
            val limitU = CharMap.utf16Offset(remaining, maxChars)
            var splitU = -1
            for (k in limitU downTo 1) {
                if (remaining[k - 1] in SPLIT_PUNCT) {
                    splitU = k
                    break
                }
            }
            if (splitU <= 0) splitU = limitU
            if (splitU < remaining.length && Character.isLowSurrogate(remaining[splitU])) {
                splitU--
            }
            val head = remaining.substring(0, splitU).trim()
            if (head.isNotEmpty()) out += head
            remaining = remaining.substring(splitU).trimStart()
        }
        return out
    }

    private data class SixTuple<A, B, C, D, E, F>(
        val a: A, val b: B, val c: C, val d: D, val e: E, val f: F,
    )
}
