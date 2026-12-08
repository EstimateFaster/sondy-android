package sondy.fasite.bluebridge.coreengine

/**
 * Native Qwen Audio 3.0 TTS Flash performance parameters derived from [Emotion].
 * Keeps novel `text` 100% pure (zero bracket tags injected into prose) while leveraging
 * Qwen's native `instruction` + `rate` + `pitch` controls.
 */
data class QwenVoiceStyle(
    val instruction: String?,
    val rate: Float = 1.0f,
    val pitch: Float = 1.0f,
)

/**
 * Closed 11-emotion vocabulary for Sondy sparse-annotation protocol (`PROTOCOL_V1`),
 * mapped to Alibaba Cloud Model Studio `qwen-audio-3.0-tts-flash` native natural-language
 * `instruction` + prosody controls (`rate`, `pitch`).
 */
enum class Emotion(
    val wireName: String,
    val fishMarker: String?,
    val qwenDialogueInstruction: String?,
    val qwenNarrationInstruction: String?,
    val qwenRate: Float = 1.0f,
    val qwenPitch: Float = 1.0f,
) {
    NEUTRAL(
        wireName = "neutral",
        fishMarker = null,
        qwenDialogueInstruction = null,
        qwenNarrationInstruction = "请用自然平静的中文有声书旁白语气朗读，吐字清晰，节奏舒缓自然。",
        qwenRate = 1.0f,
        qwenPitch = 1.0f,
    ),
    HAPPY(
        wireName = "happy",
        fishMarker = "happy",
        qwenDialogueInstruction = "请用开心愉悦、轻松明快的中文语气朗读。",
        qwenNarrationInstruction = "请用温和愉悦、轻快明朗的中文叙事语气朗读。",
        qwenRate = 1.03f,
        qwenPitch = 1.03f,
    ),
    SAD(
        wireName = "sad",
        fishMarker = "sad",
        qwenDialogueInstruction = "请用悲伤低落、略带哽咽和克制的中文语气缓缓朗读。",
        qwenNarrationInstruction = "请用低沉哀伤、缓慢沉重的中文叙事语气朗读。",
        qwenRate = 0.92f,
        qwenPitch = 0.96f,
    ),
    ANGRY(
        wireName = "angry",
        fishMarker = "angry",
        qwenDialogueInstruction = "请用愤怒严厉、情绪激动有力的中文语气朗读。",
        qwenNarrationInstruction = "请用凌厉紧张、富有冲突张力的中文叙事语气朗读。",
        qwenRate = 1.06f,
        qwenPitch = 1.02f,
    ),
    ANXIOUS(
        wireName = "anxious",
        fishMarker = "anxious",
        qwenDialogueInstruction = "请用紧张焦急、略带不安和急促的中文语气朗读。",
        qwenNarrationInstruction = "请用紧张悬疑、节奏略微紧凑的中文叙事语气朗读。",
        qwenRate = 1.05f,
        qwenPitch = 1.02f,
    ),
    EXCITED(
        wireName = "excited",
        fishMarker = "excited",
        qwenDialogueInstruction = "请用兴奋激动、充满热情和张力的中文语气朗读。",
        qwenNarrationInstruction = "请用昂扬振奋、富有感染力的中文叙事语气朗读。",
        qwenRate = 1.07f,
        qwenPitch = 1.04f,
    ),
    SURPRISED(
        wireName = "surprised",
        fishMarker = "surprised",
        qwenDialogueInstruction = "请用惊讶错愕、语气微微上扬的中文语气朗读。",
        qwenNarrationInstruction = "请用略带惊异和转折感的中文叙事语气朗读。",
        qwenRate = 1.03f,
        qwenPitch = 1.04f,
    ),
    SOFT_TONE(
        wireName = "soft_tone",
        fishMarker = "soft tone",
        qwenDialogueInstruction = "请用轻柔温和、细腻贴心的中文语气缓缓朗读。",
        qwenNarrationInstruction = "请用轻柔舒缓、温暖细腻的中文叙事语气缓缓朗读。",
        qwenRate = 0.94f,
        qwenPitch = 0.99f,
    ),
    SERIOUS(
        wireName = "serious",
        fishMarker = "serious",
        qwenDialogueInstruction = "请用严肃庄重、沉稳笃定的中文语气朗读。",
        qwenNarrationInstruction = "请用肃穆庄重、沉稳有力的中文叙事语气朗读。",
        qwenRate = 0.96f,
        qwenPitch = 0.97f,
    ),
    CALM(
        wireName = "calm",
        fishMarker = "calm",
        qwenDialogueInstruction = "请用平静沉着、从容不迫的中文语气朗读。",
        qwenNarrationInstruction = "请用平和舒缓、从容沉静的中文叙事语气朗读。",
        qwenRate = 0.97f,
        qwenPitch = 0.99f,
    ),
    WHISPERING(
        wireName = "whispering",
        fishMarker = "whispering",
        qwenDialogueInstruction = "请用极轻的低声耳语、压低嗓音的气声中文语气悄声朗读。",
        qwenNarrationInstruction = "请用压低嗓音、轻声低语般的中文叙事语气缓缓朗读。",
        qwenRate = 0.92f,
        qwenPitch = 0.96f,
    ),
    ;

    fun toQwenStyle(isNarration: Boolean, baseSpeed: Float? = null): QwenVoiceStyle {
        val effectiveRate = ((baseSpeed ?: 1.0f) * qwenRate).coerceIn(0.5f, 2.0f)
        val instruction = if (isNarration) qwenNarrationInstruction else qwenDialogueInstruction
        return QwenVoiceStyle(
            instruction = instruction,
            rate = effectiveRate,
            pitch = qwenPitch.coerceIn(0.5f, 2.0f),
        )
    }

    companion object {
        val ALL_WIRE_NAMES: Set<String> = entries.map { it.wireName }.toSet()

        private val BY_WIRE: Map<String, Emotion> = entries.associateBy { it.wireName }

        private val LEGACY_ALIASES: Map<String, Emotion> = mapOf(
            "soft tone" to SOFT_TONE,
            "soft-tone" to SOFT_TONE,
            "soft" to SOFT_TONE,
            "gentle" to SOFT_TONE,
            "whisper" to WHISPERING,
            "fearful" to ANXIOUS,
            "afraid" to ANXIOUS,
            "nervous" to ANXIOUS,
            "worried" to ANXIOUS,
            "joyful" to HAPPY,
            "cheerful" to HAPPY,
            "furious" to ANGRY,
            "mad" to ANGRY,
            "shocked" to SURPRISED,
            "solemn" to SERIOUS,
            "peaceful" to CALM,
            "normal" to NEUTRAL,
            "none" to NEUTRAL,
            "default" to NEUTRAL,
        )

        /**
         * Normalizes [raw] to a closed [Emotion], returning `null` if unknown.
         */
        fun normalizeOrNull(raw: String?): Emotion? {
            if (raw.isNullOrBlank()) return NEUTRAL
            val cleaned = raw.trim().lowercase().replace(Regex("\\s+"), " ")
            BY_WIRE[cleaned]?.let { return it }
            BY_WIRE[cleaned.replace(' ', '_').replace('-', '_')]?.let { return it }
            return LEGACY_ALIASES[cleaned]
        }

        fun normalizeOrNeutral(raw: String?): Pair<Emotion, Boolean> {
            if (raw.isNullOrBlank()) return NEUTRAL to false
            val parsed = normalizeOrNull(raw)
            return if (parsed != null) parsed to false else NEUTRAL to true
        }

        /**
         * Legacy Fish Audio inline marker formatter, preserved only for custom Fish Audio adapters.
         */
        fun formatWithFishMarker(text: String, emotion: Emotion): String {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return ""
            val marker = emotion.fishMarker ?: return trimmed
            return "[$marker] $trimmed"
        }
    }
}
