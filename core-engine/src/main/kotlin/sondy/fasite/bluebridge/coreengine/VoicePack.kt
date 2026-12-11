package sondy.fasite.bluebridge.coreengine

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URI

/**
 * Sondy Voice Pack (`.sondyvoice`) — Open, versioned JSON standard for sharing
 * TTS voice catalogs across the Sondy community.
 *
 * Security guarantee:
 * A `.sondyvoice` file contains ONLY public voice identifiers, role-casting descriptors,
 * and optional performance parameters. It NEVER contains API keys or personal library data.
 */
@Serializable
data class VoicePerformanceParams(
    val speed: Float? = null,
    val pitch: Float? = null,
    val emotionStyle: String? = null,
)

@Serializable
data class VoicePackEntry(
    val id: String,
    val providerVoiceId: String,
    val name: String,
    val category: String,
    val gender: String = "female", // "male" | "female" | "neutral"
    val ageGroup: String = "青年", // "儿童" | "少年" | "青年" | "中年" | "老年"
    val tier: String = "supporting", // "narrator" | "protagonist" | "supporting" | "minor"
    val description: String = "",
    val tags: List<String> = emptyList(),
    val narratorEligible: Boolean = false,
    val autoCastEligible: Boolean = true,
    val previewUrl: String? = null,
    val params: VoicePerformanceParams = VoicePerformanceParams(),
) {
    fun toCategorySpec(): VoiceCategorySpec = VoiceCategorySpec(
        category = category.ifBlank { id },
        voiceId = providerVoiceId,
        displayName = name,
        label = description.ifBlank { "【$tier】$gender·$ageGroup·$name" },
        gender = gender,
        ageGroup = ageGroup,
        tier = tier,
        tags = tags,
        previewUrl = previewUrl,
        narratorEligible = narratorEligible,
        speed = params.speed,
    )
}

@Serializable
data class SondyVoicePack(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val format: String = FORMAT_ID,
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val author: String = "Sondy",
    val description: String = "",
    val provider: String = "qwen", // "qwen" | "openai" | "fish" | "custom"
    val compatibleModels: List<String> = emptyList(),
    val locale: String = "zh-CN",
    val voices: List<VoicePackEntry>,
) {
    fun matchesAdapter(adapter: String): Boolean {
        val normPack = normalizeProvider(provider)
        val normAdapter = normalizeProvider(adapter)
        return normPack == "custom" || normAdapter == "custom" || normPack == normAdapter
    }

    fun defaultNarrator(): VoicePackEntry? =
        voices.firstOrNull { it.narratorEligible } ?: voices.firstOrNull()

    fun autoCastVoices(): List<VoicePackEntry> =
        voices.filter { it.autoCastEligible }.ifEmpty { voices }

    fun toLlmPoolPrompt(): String =
        autoCastVoices().joinToString("\n") { entry ->
            val desc = entry.description.ifBlank {
                "【${entry.ageGroup}·${if (entry.gender == "male") "男" else "女"}】${entry.tags.joinToString("·").ifBlank { entry.name }}"
            }
            "${entry.category.ifBlank { entry.id }}: $desc"
        }

    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 1
        const val FORMAT_ID: String = "sondy.voicepack"
        const val FILE_EXTENSION: String = ".sondyvoice"
        const val BUILTIN_QWEN_ID: String = "builtin_qwen_default"
        const val BUILTIN_OPENAI_ID: String = "builtin_openai_default"

        fun normalizeProvider(raw: String): String = when (raw.trim().lowercase()) {
            "qwen", "qwen_tts", "dashscope", "aliyun" -> "qwen"
            "openai", "openai_tts" -> "openai"
            "fish", "fish_audio" -> "fish"
            else -> "custom"
        }
    }
}

object VoicePackCodec {

    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private val strictReadJson = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    fun encode(pack: SondyVoicePack): String {
        val sanitized = pack.copy(
            schemaVersion = SondyVoicePack.CURRENT_SCHEMA_VERSION,
            format = SondyVoicePack.FORMAT_ID,
            voices = pack.voices.map { v ->
                v.copy(previewUrl = v.previewUrl?.takeIf { isSafeHttpsUrl(it) })
            },
        )
        return prettyJson.encodeToString(sanitized)
    }

    fun decodeAndValidate(rawJson: String): Result<SondyVoicePack> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.isNotEmpty()) { "音色包文件内容为空" }
        val decoded = strictReadJson.decodeFromString(SondyVoicePack.serializer(), trimmed)
        require(decoded.format == SondyVoicePack.FORMAT_ID) {
            "不支持的文件格式（缺少 format = \"${SondyVoicePack.FORMAT_ID}\"）"
        }
        require(decoded.schemaVersion in 1..SondyVoicePack.CURRENT_SCHEMA_VERSION) {
            "不支持的音色包协议版本（v${decoded.schemaVersion}），请升级 Sondy 后重试"
        }
        require(decoded.name.isNotBlank()) { "音色包名称不能为空" }
        require(decoded.voices.isNotEmpty()) { "音色包至少需要包含 1 个有效音色" }

        val validVoices = decoded.voices.mapIndexed { idx, v ->
            require(v.providerVoiceId.isNotBlank()) { "第 ${idx + 1} 个音色缺少 providerVoiceId" }
            val safeId = v.id.trim().ifBlank { "voice_${idx + 1}" }
            val safeCategory = v.category.trim().ifBlank { safeId }
            v.copy(
                id = safeId,
                providerVoiceId = v.providerVoiceId.trim(),
                name = v.name.trim().ifBlank { v.providerVoiceId.trim() },
                category = safeCategory,
                gender = v.gender.trim().lowercase().takeIf { it in setOf("male", "female", "neutral") } ?: "female",
                ageGroup = v.ageGroup.trim().ifBlank { "青年" },
                tier = v.tier.trim().lowercase().takeIf { it in setOf("narrator", "protagonist", "supporting", "minor") } ?: "supporting",
                previewUrl = v.previewUrl?.trim()?.takeIf { isSafeHttpsUrl(it) },
                params = VoicePerformanceParams(
                    speed = v.params.speed?.coerceIn(0.5f, 2.0f),
                    pitch = v.params.pitch?.coerceIn(0.5f, 2.0f),
                    emotionStyle = v.params.emotionStyle?.trim()?.takeIf { it.isNotBlank() },
                ),
            )
        }

        decoded.copy(
            id = decoded.id.trim().ifBlank { "pack_${System.currentTimeMillis()}" },
            name = decoded.name.trim(),
            version = decoded.version.trim().ifBlank { "1.0.0" },
            author = decoded.author.trim().ifBlank { "社区创作者" },
            provider = SondyVoicePack.normalizeProvider(decoded.provider),
            voices = validVoices,
        )
    }

    fun isSafeHttpsUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        val host = runCatching { URI(trimmed).host }.getOrNull()
        return !host.isNullOrBlank()
    }

    /**
     * Built-in default pack: Curated 54-voice Alibaba Cloud Model Studio Qwen Audio 3.0 TTS Flash catalog.
     */
    fun builtinQwenDefault(): SondyVoicePack = SondyVoicePack(
        schemaVersion = SondyVoicePack.CURRENT_SCHEMA_VERSION,
        format = SondyVoicePack.FORMAT_ID,
        id = SondyVoicePack.BUILTIN_QWEN_ID,
        name = "千问百炼精选 · 默认音色包",
        version = "1.0.0",
        author = "Sondy",
        description = "精选 54 款阿里云百炼千问有声书音色，覆盖旁白、男女主、配角、童声、长者、反派与特色角色，支持在线试听与自动选角。",
        provider = "qwen",
        compatibleModels = listOf("qwen-audio-3.0-tts-flash", "qwen-audio-3.0-tts-plus"),
        locale = "zh-CN",
        voices = VoicePool.ALL.map { spec ->
            VoicePackEntry(
                id = spec.category,
                providerVoiceId = spec.voiceId,
                name = spec.displayName,
                category = spec.category,
                gender = spec.gender,
                ageGroup = spec.ageGroup,
                tier = spec.tier,
                description = spec.label,
                tags = spec.tags,
                narratorEligible = spec.narratorEligible,
                autoCastEligible = spec.category != VoicePool.NARRATOR_CATEGORY,
                previewUrl = spec.previewUrl,
                params = VoicePerformanceParams(speed = spec.speed),
            )
        },
    )

    /**
     * Built-in starter pack for OpenAI-compatible TTS APIs (`tts-1`, `tts-1-hd`, `gpt-4o-mini-tts`).
     */
    fun builtinOpenAiDefault(): SondyVoicePack = SondyVoicePack(
        schemaVersion = SondyVoicePack.CURRENT_SCHEMA_VERSION,
        format = SondyVoicePack.FORMAT_ID,
        id = SondyVoicePack.BUILTIN_OPENAI_ID,
        name = "OpenAI TTS 通用音色包",
        version = "1.0.0",
        author = "Sondy",
        description = "适配 OpenAI 及兼容 `/v1/audio/speech` 接口的 6 款标准音色，适合快速体验多角色对话。",
        provider = "openai",
        compatibleModels = listOf("tts-1", "tts-1-hd", "gpt-4o-mini-tts"),
        locale = "zh-CN",
        voices = listOf(
            VoicePackEntry(
                id = "narrator_male",
                providerVoiceId = "onyx",
                name = "Onyx · 沉稳旁白",
                category = "narrator_male",
                gender = "male",
                ageGroup = "中年",
                tier = "narrator",
                description = "【旁白】低沉稳重·叙事旁白",
                tags = listOf("男声", "旁白", "叙事", "沉稳"),
                narratorEligible = true,
                autoCastEligible = false,
            ),
            VoicePackEntry(
                id = "male_lead_steady",
                providerVoiceId = "echo",
                name = "Echo · 青年男主",
                category = "male_lead_steady",
                gender = "male",
                ageGroup = "青年",
                tier = "protagonist",
                description = "【男主】青年·清晰温润",
                tags = listOf("男声", "男主", "对白"),
                narratorEligible = true,
                autoCastEligible = true,
            ),
            VoicePackEntry(
                id = "male_support_bright",
                providerVoiceId = "fable",
                name = "Fable · 叙事男配",
                category = "male_support_bright",
                gender = "male",
                ageGroup = "青年",
                tier = "supporting",
                description = "【男配】表现力丰富·戏剧感强",
                tags = listOf("男声", "男配", "特色"),
                narratorEligible = true,
                autoCastEligible = true,
            ),
            VoicePackEntry(
                id = "female_lead_gentle",
                providerVoiceId = "nova",
                name = "Nova · 灵动女主",
                category = "female_lead_gentle",
                gender = "female",
                ageGroup = "青年",
                tier = "protagonist",
                description = "【女主】青年·明亮自然",
                tags = listOf("女声", "女主", "对白"),
                narratorEligible = true,
                autoCastEligible = true,
            ),
            VoicePackEntry(
                id = "female_sweet",
                providerVoiceId = "shimmer",
                name = "Shimmer · 温柔女配",
                category = "female_sweet",
                gender = "female",
                ageGroup = "青年",
                tier = "supporting",
                description = "【女配】柔和清澈·温柔女声",
                tags = listOf("女声", "女配", "温柔"),
                narratorEligible = true,
                autoCastEligible = true,
            ),
            VoicePackEntry(
                id = "male_passersby",
                providerVoiceId = "alloy",
                name = "Alloy · 中性均衡",
                category = "male_passersby",
                gender = "neutral",
                ageGroup = "青年",
                tier = "minor",
                description = "【通用】中性平衡·配角与旁白皆宜",
                tags = listOf("旁白", "通用", "龙套"),
                narratorEligible = true,
                autoCastEligible = true,
            ),
        ),
    )

    fun builtinPacks(): List<SondyVoicePack> = listOf(
        builtinQwenDefault(),
        builtinOpenAiDefault(),
    )
}
