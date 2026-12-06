package sondy.fasite.bluebridge.coreengine

import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class LlmUsage(
    val inputTokens: Int = 0,
    val cachedInputTokens: Int = 0,
    val outputTokens: Int = 0,
)

data class LlmChatResponse(
    val text: String,
    val finishReason: String,
    val usage: LlmUsage,
    val model: String,
    val requestId: String,
    val latencyMs: Long,
    val attempts: Int,
)

class LlmPermanentException(
    val httpStatus: Int,
    message: String,
) : IOException(message)

class LlmRateLimitedException(
    val httpStatus: Int,
    val retryAfterSeconds: Long?,
    message: String,
) : IOException(message)

/**
 * Abstract LLM annotation transport so both direct DeepSeek/OpenAI HTTP calls and
 * deterministic test doubles share the exact same [ChapterCompiler].
 */
interface LlmAnnotationClient {
    suspend fun chat(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 8192,
        temperature: Double = 0.0,
    ): LlmChatResponse
}

/**
 * Direct HTTPS client for DeepSeek V4.1 Flash (`deepseek-flash`) and OpenAI-compatible
 * custom LLM endpoints.
 *
 * Security & privacy invariants:
 * - Zero disk cache (`cache(null)`) and zero header/body logging.
 * - Uses `thinking: {"type":"disabled"}`, `temperature: 0`, `max_tokens: 8192`, `stream: false`
 *   for DeepSeek V4.1 Flash (configurable for generic OpenAI-compatible custom providers).
 */
class DirectOpenAiLlmClient(
    private val endpointUrl: String,
    private val model: String,
    private val apiKeyProvider: () -> String,
    private val sendDeepSeekThinkingDisable: Boolean = true,
    private val maxAttempts: Int = 4,
    private val baseBackoffMs: Long = 1_500L,
    private val client: OkHttpClient = buildIsolatedClient(),
) : LlmAnnotationClient {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun chat(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Double,
    ): LlmChatResponse {
        val url = normalizeChatEndpoint(endpointUrl)
        val payload = buildJsonObject {
            put("model", model)
            put("stream", false)
            put("max_tokens", maxTokens)
            put("temperature", temperature)
            if (sendDeepSeekThinkingDisable) {
                put("thinking", buildJsonObject { put("type", "disabled") })
            }
            put(
                "messages",
                buildJsonArray {
                    add(buildJsonObject {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", userPrompt)
                    })
                },
            )
        }.toString()

        var lastError: Exception? = null
        for (attempt in 1..maxAttempts) {
            val apiKey = apiKeyProvider()
            if (apiKey.isBlank()) {
                throw LlmPermanentException(401, "API key is empty or cleared")
            }
            val started = System.currentTimeMillis()
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            try {
                client.newCall(req).execute().use { resp ->
                    val latency = System.currentTimeMillis() - started
                    val code = resp.code
                    val bodyStr = resp.body?.string().orEmpty()

                    if (code == 200) {
                        return parseSuccess(bodyStr, resp.header("x-request-id"), latency, attempt)
                    }
                    val snippet = bodyStr.replace('\n', ' ').take(240)
                    if (code == 401 || code == 402 || code == 403 || code == 400) {
                        throw LlmPermanentException(code, "LLM HTTP $code: $snippet")
                    }
                    if (code in RETRYABLE_STATUS || code >= 500) {
                        val retryAfter = resp.header("Retry-After")?.trim()?.toLongOrNull()
                        lastError = if (code == 429) {
                            LlmRateLimitedException(code, retryAfter, "LLM HTTP 429: $snippet")
                        } else {
                            IOException("LLM transient HTTP $code: $snippet")
                        }
                        if (attempt < maxAttempts) {
                            delay(backoffDelayMs(attempt, retryAfter))
                        }
                        return@use
                    }
                    throw LlmPermanentException(code, "LLM unexpected HTTP $code: $snippet")
                }
            } catch (e: LlmPermanentException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (attempt < maxAttempts) {
                    delay(backoffDelayMs(attempt, null))
                }
            }
        }
        throw lastError ?: IOException("LLM request failed after $maxAttempts attempts")
    }

    private fun parseSuccess(
        bodyStr: String,
        headerReqId: String?,
        latencyMs: Long,
        attempt: Int,
    ): LlmChatResponse {
        val root = json.parseToJsonElement(bodyStr).jsonObject
        val choices = root["choices"]?.jsonArray
        val firstChoice = choices?.firstOrNull()?.jsonObject
        val message = firstChoice?.get("message")?.jsonObject
        val text = message?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()
        val finishReason = firstChoice?.get("finish_reason")?.jsonPrimitive?.contentOrNull.orEmpty()
        val rawUsage = root["usage"]?.jsonObject
        val inputTok = rawUsage?.get("prompt_tokens")?.jsonPrimitive?.intOrNull ?: 0
        val cachedTok = rawUsage?.get("prompt_cache_hit_tokens")?.jsonPrimitive?.intOrNull
            ?: rawUsage?.get("prompt_tokens_details")?.jsonObject?.get("cached_tokens")?.jsonPrimitive?.intOrNull
            ?: 0
        val outputTok = rawUsage?.get("completion_tokens")?.jsonPrimitive?.intOrNull ?: 0
        val reqId = headerReqId
            ?: root["id"]?.jsonPrimitive?.contentOrNull
            ?: root["request_id"]?.jsonPrimitive?.contentOrNull
            ?: ""
        val respModel = root["model"]?.jsonPrimitive?.contentOrNull ?: model
        return LlmChatResponse(
            text = text,
            finishReason = finishReason,
            usage = LlmUsage(inputTok, cachedTok, outputTok),
            model = respModel,
            requestId = reqId,
            latencyMs = latencyMs,
            attempts = attempt,
        )
    }

    private fun backoffDelayMs(attempt: Int, retryAfterSec: Long?): Long {
        val exp = (baseBackoffMs * (1L shl (attempt - 1))).coerceAtMost(30_000L)
        return if (retryAfterSec != null && retryAfterSec > 0) {
            maxOf(exp, (retryAfterSec * 1000L).coerceAtMost(60_000L))
        } else {
            exp
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val RETRYABLE_STATUS = setOf(408, 409, 425, 429, 500, 502, 503, 504)

        fun normalizeChatEndpoint(baseUrlOrEndpoint: String): String {
            val trimmed = baseUrlOrEndpoint.trim().trimEnd('/')
            return if (trimmed.endsWith("/chat/completions")) trimmed else "$trimmed/chat/completions"
        }

        fun buildIsolatedClient(timeoutSeconds: Long = 120): OkHttpClient =
            OkHttpClient.Builder()
                .cache(null)
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
    }
}
