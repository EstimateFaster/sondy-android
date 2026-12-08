package sondy.fasite.bluebridge.coreengine

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Deterministic render planner transforming [ChapterIR] + [CharacterRegistry] into
 * merged/split TTS [RenderUnit]s with pause timings, native Qwen expression controls,
 * official DashScope billing character counts, and provider-isolated content-addressed cache keys.
 *
 * Rules:
 * - Merge adjacent non-whitespace segments sharing `(voiceId, speed, emotion, kind, speakerId)`
 *   up to 360 code points (optimized for Qwen 3.0 TTS Flash 180 RPM throughput & natural prosody),
 *   NEVER crossing paragraph breaks (`\n`) or pause boundaries.
 * - Split oversized segments (> maxUnitChars) deterministically at sentence/clause punctuation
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
    val instruction: String? = null,
    val billingChars: Int = 0,
)

@Serializable
data class ChapterRenderPlan(
    val schema: String = "sondy.render_plan.v2",
    val bookId: String,
    val chapterIndex: Int,
    val chapterSha256: String,
    val ttsModel: String,
    val ttsProtocol: String = TTS_PROTOCOL_VERSION,
    val units: List<RenderUnit>,
) {
    val totalUtf8Bytes: Int get() = units.sumOf { it.utf8Bytes }
    val totalBillingChars: Int get() = units.sumOf { if (it.billingChars > 0) it.billingChars else RenderPlanner.qwenBillingChars(it.text) }

    fun toJson(): String = PlanJson.encodeToString(this)

    companion object {
        const val TTS_PROTOCOL_VERSION = "qwen_http_sse_mp3_44k_v2"
        private val PlanJson = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        fun fromJson(raw: String): ChapterRenderPlan = PlanJson.decodeFromString(raw)
    }
}

object RenderPlanner {

    const val MAX_UNIT_CHARS = 360
    const val PAUSE_DIALOGUE_TO_NARRATION_MS = 350
    const val PAUSE_NARRATION_TO_NARRATION_MS = 700
    const val PAUSE_DIALOGUE_TO_DIALOGUE_MS = 250
    const val PAUSE_NARRATION_TO_DIALOGUE_MS = 200
    const val PAUSE_FINAL_MS = 300

    private val SPLIT_PUNCT = setOf('。', '！', '？', '!', '?', '…', '；', ';', '，', ',', '、', '：', ':')

    /**
     * Official Alibaba Cloud Model Studio `qwen-audio-3.0-tts-flash` billing character counter:
     * - Each CJK Unified Ideograph (Simplified/Traditional/Kanji/Hanja) = 2 billing characters
     * - Every other Unicode code point (Latin, digits, punctuation, spaces, kana, hangul) = 1 billing character
     */
    fun qwenBillingChars(text: String): Int {
        var total = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            total += if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN) 2 else 1
            i += Character.charCount(cp)
        }
        return total
    }

    fun pauseBetween(prevKind: String, nextKind: String): Int = when {
        prevKind == "dialogue" && nextKind == "narration" -> PAUSE_DIALOGUE_TO_NARRATION_MS
        prevKind == "narration" && nextKind == "narration" -> PAUSE_NARRATION_TO_NARRATION_MS
        prevKind == "dialogue" && nextKind == "dialogue" -> PAUSE_DIALOGUE_TO_DIALOGUE_MS
        prevKind == "narration" && nextKind == "dialogue" -> PAUSE_NARRATION_TO_DIALOGUE_MS
        else -> PAUSE_NARRATION_TO_NARRATION_MS
    }

    /**
     * Provider-, model-, voice-, emotion-, instruction-, and prosody-isolated cache key
     * preventing any accidental reuse of legacy Fish Audio or mismatched-parameter cache entries.
     */
    fun computeCacheKey(
        text: String,
        emotion: String,
        voiceId: String,
        speed: Float?,
        model: String,
        protocol: String = ChapterRenderPlan.TTS_PROTOCOL_VERSION,
        provider: String = VoicePool.PROVIDER_ID,
        instruction: String? = null,
        rate: Float = 1.0f,
        pitch: Float = 1.0f,
    ): String {
        val canonical = buildJsonObject {
            put("provider", provider)
            put("protocol", protocol)
            put("model", model)
            put("voice_id", voiceId)
            put("emotion", emotion)
            put("instruction", instruction ?: "")
            put("speed", speed?.let { "%.3f".format(java.util.Locale.US, it) } ?: "null")
            put("rate", "%.2f".format(java.util.Locale.US, rate))
            put("pitch", "%.2f".format(java.util.Locale.US, pitch))
            put("text", text.trim())
        }.toString()
        return SourceIngest.sha256Hex(canonical.toByteArray(Charsets.UTF_8))
    }

    fun buildPlan(
        ir: ChapterIR,
        registry: CharacterRegistry,
        narratorVoiceId: String = VoicePool.NARRATOR_VOICE_ID,
        singleNarratorMode: Boolean = false,
        ttsModel: String = QwenTtsClient.DEFAULT_MODEL,
        maxUnitChars: Int = MAX_UNIT_CHARS,
        ttsProvider: String = VoicePool.PROVIDER_ID,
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

        val safeNarratorVoiceId = VoicePool.resolveQwenVoiceId(narratorVoiceId, VoicePool.NARRATOR_VOICE_ID)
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
                val fallbackCat = VoicePool.fallbackCategory("unknown", "minor")
                val cat = VoicePool.canonicalCategory(rec?.voiceCategory) ?: fallbackCat
                val vid = VoicePool.resolveQwenVoiceId(
                    raw = rec?.providerVoiceId,
                    fallback = VoicePool.voiceIdFor(cat),
                    hintCategory = rec?.voiceCategory,
                )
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
            val style = draft.emotion.toQwenStyle(isNarration = draft.kind == "narration", baseSpeed = draft.speed)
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
                provider = ttsProvider,
                instruction = style.instruction,
                rate = style.rate,
                pitch = style.pitch,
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
                ttsText = plain,
                utf8Bytes = plain.toByteArray(Charsets.UTF_8).size,
                pauseAfterMs = pauseAfter,
                cacheKey = key,
                instruction = style.instruction,
                billingChars = qwenBillingChars(plain),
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
     * sharing the exact same voice resolution, Qwen instruction style, and cache key formula as [buildPlan].
     */
    fun buildSingleSegmentUnit(
        seg: SegmentIR,
        registry: CharacterRegistry,
        narratorVoiceId: String = VoicePool.NARRATOR_VOICE_ID,
        singleNarratorMode: Boolean = false,
        ttsModel: String = QwenTtsClient.DEFAULT_MODEL,
        ttsProvider: String = VoicePool.PROVIDER_ID,
    ): RenderUnit? {
        val clean = seg.renderText.trim()
        if (clean.isEmpty()) return null
        val safeNarrator = VoicePool.resolveQwenVoiceId(narratorVoiceId, VoicePool.NARRATOR_VOICE_ID)
        val (kind, speakerId, voiceId, voiceCat, speed, emotion) = if (singleNarratorMode || seg.kind == "narration") {
            val emo = if (singleNarratorMode) Emotion.NEUTRAL else (Emotion.normalizeOrNull(seg.emotion) ?: Emotion.NEUTRAL)
            SixTuple("narration", "narr", safeNarrator, VoicePool.NARRATOR_CATEGORY, null, emo)
        } else {
            val rec = if (seg.speakerId.startsWith("c")) registry.get(seg.speakerId) else null
            val fallbackCat = VoicePool.fallbackCategory("unknown", "minor")
            val cat = VoicePool.canonicalCategory(rec?.voiceCategory) ?: fallbackCat
            val vid = VoicePool.resolveQwenVoiceId(
                raw = rec?.providerVoiceId,
                fallback = VoicePool.voiceIdFor(cat),
                hintCategory = rec?.voiceCategory,
            )
            val emo = Emotion.normalizeOrNull(seg.emotion) ?: Emotion.NEUTRAL
            SixTuple("dialogue", seg.speakerId, vid, cat, rec?.speed, emo)
        }
        val firstChunk = splitTextDeterministically(clean, MAX_UNIT_CHARS).firstOrNull() ?: clean
        val style = emotion.toQwenStyle(isNarration = kind == "narration", baseSpeed = speed)
        val key = computeCacheKey(
            text = firstChunk,
            emotion = emotion.wireName,
            voiceId = voiceId,
            speed = speed,
            model = ttsModel,
            provider = ttsProvider,
            instruction = style.instruction,
            rate = style.rate,
            pitch = style.pitch,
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
            ttsText = firstChunk,
            utf8Bytes = firstChunk.toByteArray(Charsets.UTF_8).size,
            pauseAfterMs = PAUSE_FINAL_MS,
            cacheKey = key,
            instruction = style.instruction,
            billingChars = qwenBillingChars(firstChunk),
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
