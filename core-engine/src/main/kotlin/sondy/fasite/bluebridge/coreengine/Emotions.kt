package sondy.fasite.bluebridge.coreengine

/**
 * Closed 11-emotion vocabulary and Fish Audio inline marker mapping,
 * inherited verbatim from Sondy Engine Lab `emotions.py`.
 */
enum class Emotion(val wireName: String, val fishMarker: String?) {
    NEUTRAL("neutral", null),
    HAPPY("happy", "happy"),
    SAD("sad", "sad"),
    ANGRY("angry", "angry"),
    ANXIOUS("anxious", "anxious"),
    EXCITED("excited", "excited"),
    SURPRISED("surprised", "surprised"),
    SOFT_TONE("soft_tone", "soft tone"),
    SERIOUS("serious", "serious"),
    CALM("calm", "calm"),
    WHISPERING("whispering", "whispering"),
    ;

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
         * Prepends the Fish Audio inline marker (`[marker] text`) for non-neutral emotions.
         */
        fun formatWithFishMarker(text: String, emotion: Emotion): String {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return ""
            val marker = emotion.fishMarker ?: return trimmed
            return "[$marker] $trimmed"
        }
    }
}
