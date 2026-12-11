package sondy.fasite.bluebridge.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

enum class CustomModelKind { LLM, TTS }

data class ModelProviderPreset(
    val id: String,
    val kind: CustomModelKind,
    val displayName: String,
    val subtitle: String,
    val baseUrl: String,
    val defaultModel: String,
    val adapter: String,
    val requiresApiKey: Boolean = true,
)

object ModelProviderPresets {
    val LLM_PRESETS: List<ModelProviderPreset> = listOf(
        ModelProviderPreset(
            id = "preset_deepseek",
            kind = CustomModelKind.LLM,
            displayName = "DeepSeek",
            subtitle = "性价比高，中文小说剧本标注表现稳定",
            baseUrl = "https://api.deepseek.com/v1",
            defaultModel = "deepseek-chat",
            adapter = "openai",
        ),
        ModelProviderPreset(
            id = "preset_dashscope_llm",
            kind = CustomModelKind.LLM,
            displayName = "阿里云百炼 · 通义千问",
            subtitle = "与千问语音同平台，一个密钥即可同时驱动",
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            defaultModel = "qwen-plus",
            adapter = "openai",
        ),
        ModelProviderPreset(
            id = "preset_siliconflow",
            kind = CustomModelKind.LLM,
            displayName = "硅基流动 SiliconFlow",
            subtitle = "OpenAI 兼容接口，支持多种开源模型",
            baseUrl = "https://api.siliconflow.cn/v1",
            defaultModel = "deepseek-ai/DeepSeek-V3",
            adapter = "openai",
        ),
        ModelProviderPreset(
            id = "preset_openai_llm",
            kind = CustomModelKind.LLM,
            displayName = "OpenAI",
            subtitle = "官方 Chat Completions API",
            baseUrl = "https://api.openai.com/v1",
            defaultModel = "gpt-4o-mini",
            adapter = "openai",
        ),
        ModelProviderPreset(
            id = "preset_ollama",
            kind = CustomModelKind.LLM,
            displayName = "本地 Ollama",
            subtitle = "局域网/本机开源大模型，无需云端密钥",
            baseUrl = "http://localhost:11434/v1",
            defaultModel = "qwen2.5:7b",
            adapter = "openai",
            requiresApiKey = false,
        ),
    )

    val TTS_PRESETS: List<ModelProviderPreset> = listOf(
        ModelProviderPreset(
            id = "preset_qwen_tts",
            kind = CustomModelKind.TTS,
            displayName = "阿里云百炼 · 千问语音",
            subtitle = "内置 54 款精选有声书音色，多情感表现优秀",
            baseUrl = "https://dashscope.aliyuncs.com/api/v1/services/audio/tts/SpeechSynthesizer",
            defaultModel = "qwen-audio-3.0-tts-flash",
            adapter = "qwen",
        ),
        ModelProviderPreset(
            id = "preset_openai_tts",
            kind = CustomModelKind.TTS,
            displayName = "OpenAI TTS",
            subtitle = "兼容标准 /v1/audio/speech 语音接口",
            baseUrl = "https://api.openai.com/v1",
            defaultModel = "tts-1",
            adapter = "openai",
        ),
        ModelProviderPreset(
            id = "preset_fish_tts",
            kind = CustomModelKind.TTS,
            displayName = "Fish Audio",
            subtitle = "高表现力多语种语音合成服务",
            baseUrl = "https://api.fish.audio/v1/tts",
            defaultModel = "s1",
            adapter = "fish",
        ),
    )
}

data class ModelTestResult(
    val success: Boolean,
    val httpStatus: Int,
    val message: String,
)

/**
 * Direct-to-provider bounded connectivity tester for user-configured custom LLM/TTS profiles.
 * - Requires HTTPS by default (only permits http:// for loopback localhost/127.0.0.1)
 * - Disables HTTP redirects to prevent leaking user API keys to another origin
 * - Never forwards private API keys to Sondy Cloud
 * - Sends only a tiny bounded probe (never sends novel text)
 */
class CustomModelConnectionTester(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build(),
) {
    fun validateBaseUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return "请填写 API 地址"
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return "API 地址格式不正确"
        val scheme = uri.scheme?.lowercase() ?: return "API 地址需要以 https:// 开头"
        val host = uri.host?.lowercase() ?: return "API 地址缺少有效主机名"
        if (scheme == "https") return null
        if (scheme == "http" && (host == "localhost" || host == "127.0.0.1")) return null
        return "出于安全要求，远程地址必须使用 https://（仅本机 localhost 允许 http://）"
    }

    suspend fun testConnection(
        kind: CustomModelKind,
        baseUrl: String,
        modelName: String,
        adapter: String,
        apiKey: String?,
        allowHttpOverride: Boolean = false,
    ): ModelTestResult = withContext(Dispatchers.IO) {
        if (!allowHttpOverride) {
            validateBaseUrl(baseUrl)?.let { err ->
                return@withContext ModelTestResult(false, 0, err)
            }
        }
        val base = baseUrl.trim().trimEnd('/')
        val requestBuilder = when (kind) {
            CustomModelKind.LLM -> {
                val url = if (base.endsWith("/models")) base else "$base/models"
                Request.Builder().url(url).get()
            }
            CustomModelKind.TTS -> {
                when (adapter) {
                    "qwen" -> {
                        val endpoint = when {
                            base.endsWith("/SpeechSynthesizer") -> base
                            base.endsWith("/api/v1") -> "$base/services/audio/tts/SpeechSynthesizer"
                            base.endsWith("/services/audio/tts") -> "$base/SpeechSynthesizer"
                            else -> "$base/api/v1/services/audio/tts/SpeechSynthesizer"
                        }
                        val effectiveModel = modelName.ifBlank { "qwen-audio-3.0-tts-flash" }
                        val payload =
                            """{"model":"$effectiveModel","input":{"text":"测试","voice":"longanfengyue","format":"mp3","sample_rate":24000}}"""
                        Request.Builder()
                            .url(endpoint)
                            .post(payload.toRequestBody(JSON_TYPE))
                    }
                    "openai" -> {
                        val payload = """{"model":"${modelName.ifBlank { "tts-1" }}","voice":"alloy","input":"你好"}"""
                        Request.Builder()
                            .url("$base/audio/speech")
                            .post(payload.toRequestBody(JSON_TYPE))
                    }
                    else -> {
                        val payload = """{"text":"你好"}"""
                        Request.Builder()
                            .url(base)
                            .post(payload.toRequestBody(JSON_TYPE))
                    }
                }
            }
        }
        requestBuilder.header("Accept", "application/json")
        if (!apiKey.isNullOrBlank()) {
            requestBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
        }

        try {
            client.newCall(requestBuilder.build()).execute().use { resp ->
                when {
                    resp.isSuccessful -> ModelTestResult(true, resp.code, "连接成功")
                    resp.code in 300..399 -> ModelTestResult(
                        false,
                        resp.code,
                        "已拦截重定向（HTTP ${resp.code}），请填写最终 API 地址以保护密钥安全",
                    )
                    resp.code == 401 || resp.code == 403 -> ModelTestResult(
                        false,
                        resp.code,
                        "鉴权失败（HTTP ${resp.code}），请检查 API 密钥",
                    )
                    else -> ModelTestResult(false, resp.code, "连接失败（HTTP ${resp.code}）")
                }
            }
        } catch (e: IOException) {
            ModelTestResult(false, 0, "网络不可用或无法连接到服务商")
        } catch (e: Exception) {
            ModelTestResult(false, 0, "连接测试失败")
        }
    }

    companion object {
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
