package sondy.fasite.bluebridge.coreengine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Production Alibaba Cloud Model Studio (DashScope) `qwen-audio-3.0-tts-flash` HTTP client.
 *
 * Transport & Performance Design:
 * - Primary mode: HTTP/2 SSE (`X-DashScope-SSE: enable`) to `/api/v1/services/audio/tts/SpeechSynthesizer`,
 *   receiving Base64 MP3 chunks (`output.audio.data`) + authoritative `usage.characters` + `request_id`
 *   in a single round-trip with zero secondary OSS download hop.
 * - Automatic non-streaming fallback: if an endpoint or custom gateway returns `application/json`,
 *   seamlessly extracts `output.audio.url` and downloads the full audio file.
 * - Persistent OkHttp HTTP/2 connection pooling (`ConnectionPool(8, 5m)`) shared across concurrent units.
 * - Shared process-wide [TtsRateLimiter] (default 150 RPM under 180 RPM ceiling) with adaptive 429 cooldown.
 * - Strict boundary between novel `text` and natural-language `instruction` / `rate` / `pitch`.
 * - Content-addressed verified disk cache (`commitVerifiedAudio`) with atomic replace & integrity verification.
 * - Cooperative coroutine cancellation (`call.cancel()` immediately aborts in-flight requests).
 */
class QwenTtsClient(
    private val endpointUrl: String = DEFAULT_ENDPOINT,
    override val modelName: String = DEFAULT_MODEL,
    private val apiKeyProvider: () -> String,
    private val cacheDir: File,
    private val verifier: AudioFileVerifier = AudioFileVerifier { FishTtsClient.hasValidAudioHeader(it) },
    private val rateLimiter: TtsRateLimiter? = null,
    private val useSseStreaming: Boolean = true,
    private val sampleRate: Int = DEFAULT_SAMPLE_RATE,
    private val format: String = DEFAULT_FORMAT,
    private val maxAttempts: Int = 5,
    private val baseBackoffMs: Long = 1_000L,
    private val client: OkHttpClient = sharedPooledClient,
) : TtsSynthesizer {

    @Serializable
    private data class CacheMeta(
        val cacheKey: String,
        val protocol: String,
        val provider: String,
        val model: String,
        val voiceId: String,
        val audioSha256: String,
        val bytes: Long,
        val billingChars: Int,
        val verified: Boolean,
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun cachedAudioFileIfValid(unit: RenderUnit): File? {
        val key = unit.cacheKey
        val shardDir = File(cacheDir, key.take(2))
        val audioFile = File(shardDir, "$key.mp3")
        val metaFile = File(shardDir, "$key.json")
        return if (loadVerifiedCache(audioFile, metaFile, key) != null) audioFile else null
    }

    fun invalidateCache(unit: RenderUnit) {
        val key = unit.cacheKey
        val shardDir = File(cacheDir, key.take(2))
        File(shardDir, "$key.mp3").delete()
        File(shardDir, "$key.json").delete()
    }

    override suspend fun synthesize(unit: RenderUnit): TtsSynthResult {
        val started = System.currentTimeMillis()
        val key = unit.cacheKey
        val shardDir = File(cacheDir, key.take(2)).apply { mkdirs() }
        val audioFile = File(shardDir, "$key.mp3")
        val metaFile = File(shardDir, "$key.json")

        // 1. Verified content-addressed cache hit (zero network, zero quota)
        loadVerifiedCache(audioFile, metaFile, key)?.let { cached ->
            return TtsSynthResult(
                audioFile = audioFile,
                cacheKey = key,
                audioSha256 = cached.audioSha256,
                bytes = cached.bytes,
                utf8BytesSent = 0,
                fromCache = true,
                attempts = 0,
                latencyMs = System.currentTimeMillis() - started,
                modelUsed = cached.model,
                billingChars = 0,
                providerRequestId = "",
            )
        }

        // 2. Direct HTTPS synthesis to Alibaba Cloud Model Studio
        val url = normalizeEndpoint(endpointUrl)
        var currentVoiceOverride: String? = null
        var disableInstruction = false
        var lastError: Exception? = null
        var totalAttempts = 0

        for (attempt in 1..maxAttempts) {
            currentCoroutineContext().ensureActive()
            totalAttempts++

            val apiKey = apiKeyProvider()
            if (apiKey.isBlank()) {
                throw TtsPermanentException(401, "千问语音 API 凭据为空或已失效")
            }

            rateLimiter?.acquire()
            currentCoroutineContext().ensureActive()

            val payload = buildRequestPayload(
                unit = unit,
                activeModel = modelName,
                overrideVoiceId = currentVoiceOverride,
                includeInstruction = !disableInstruction,
            )
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .header("Accept", if (useSseStreaming) "text/event-stream, application/json" else "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            if (useSseStreaming) {
                reqBuilder.header("X-DashScope-SSE", "enable")
            }

            val call = client.newCall(reqBuilder.build())
            var retryImmediately = false

            try {
                call.execute().use { resp ->
                    val code = resp.code
                    if (code == 200) {
                        val contentType = resp.header("Content-Type").orEmpty().lowercase()
                        val parsed = if (contentType.contains("text/event-stream")) {
                            parseSseResponse(resp.body?.charStream()?.buffered())
                        } else {
                            parseNonStreamingResponse(resp.body?.string().orEmpty())
                        }

                        if (parsed.errorCode != null) {
                            val errMsg = "${parsed.errorCode}: ${parsed.errorMessage.orEmpty()}".trim()
                            if (isThrottlingError(parsed.errorCode)) {
                                rateLimiter?.notifyRateLimited(null)
                                lastError = TtsRateLimitedException(429, null, "千问语音限流: $errMsg")
                                if (attempt < maxAttempts) delay(backoffMs(attempt, null))
                                return@use
                            }
                            if (isVoiceOrParamError(parsed.errorCode, parsed.errorMessage)) {
                                if (!disableInstruction && !unit.instruction.isNullOrBlank()) {
                                    disableInstruction = true
                                    retryImmediately = true
                                    return@use
                                }
                                if (currentVoiceOverride == null) {
                                    val fallback = safeFallbackVoiceFor(unit)
                                    val orig = VoicePool.resolveQwenVoiceId(unit.voiceId, hintCategory = unit.voiceCategory)
                                    if (fallback != orig) {
                                        currentVoiceOverride = fallback
                                        retryImmediately = true
                                        return@use
                                    }
                                }
                            }
                            throw TtsPermanentException(400, "千问语音返回错误: $errMsg")
                        }

                        val audioBytes = when {
                            parsed.audioBytes.isNotEmpty() -> parsed.audioBytes
                            !parsed.audioUrl.isNullOrBlank() -> downloadAudioUrl(parsed.audioUrl)
                            else -> ByteArray(0)
                        }

                        if (audioBytes.isEmpty()) {
                            lastError = IOException("千问语音返回空音频数据")
                            if (attempt < maxAttempts) delay(backoffMs(attempt, null))
                            return@use
                        }

                        val effectiveBillingChars = parsed.usageCharacters?.takeIf { it > 0 }
                            ?: unit.billingChars.takeIf { it > 0 }
                            ?: RenderPlanner.qwenBillingChars(unit.text)

                        return commitVerifiedAudio(
                            bytes = audioBytes,
                            shardDir = shardDir,
                            audioFile = audioFile,
                            metaFile = metaFile,
                            key = key,
                            activeModel = modelName,
                            voiceId = currentVoiceOverride ?: unit.voiceId,
                            utf8BytesSent = unit.utf8Bytes,
                            billingChars = effectiveBillingChars,
                            providerRequestId = parsed.requestId.orEmpty(),
                            attempts = totalAttempts,
                            latencyMs = System.currentTimeMillis() - started,
                        )
                    }

                    val snippet = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                        .replace('\n', ' ').take(280)
                    val parsedErr = parseErrorEnvelope(snippet)
                    val errCode = parsedErr?.first
                    val errMessage = parsedErr?.second ?: snippet

                    if (code == 429 || isThrottlingError(errCode)) {
                        val retryAfter = resp.header("Retry-After")?.trim()?.toLongOrNull()
                        rateLimiter?.notifyRateLimited(retryAfter)
                        lastError = TtsRateLimitedException(429, retryAfter, "千问语音限流（HTTP $code）: $errMessage")
                        if (attempt < maxAttempts) delay(backoffMs(attempt, retryAfter))
                        return@use
                    }

                    if (code in PERMANENT_STATUS || (code in 400..499 && code !in TRANSIENT_STATUS)) {
                        if (code == 400 || code == 422) {
                            if (!disableInstruction && !unit.instruction.isNullOrBlank() &&
                                errMessage.contains("instruction", ignoreCase = true)
                            ) {
                                disableInstruction = true
                                retryImmediately = true
                                return@use
                            }
                            if (currentVoiceOverride == null && isVoiceOrParamError(errCode, errMessage)) {
                                val fallback = safeFallbackVoiceFor(unit)
                                val orig = VoicePool.resolveQwenVoiceId(unit.voiceId, hintCategory = unit.voiceCategory)
                                if (fallback != orig) {
                                    currentVoiceOverride = fallback
                                    retryImmediately = true
                                    return@use
                                }
                            }
                        }
                        throw TtsPermanentException(code, "千问语音 HTTP $code: $errMessage")
                    }

                    val retryAfter = resp.header("Retry-After")?.trim()?.toLongOrNull()
                    lastError = IOException("千问语音临时异常 HTTP $code: $errMessage")
                    if (attempt < maxAttempts) {
                        delay(backoffMs(attempt, retryAfter))
                    }
                }
                if (retryImmediately) continue
            } catch (e: CancellationException) {
                call.cancel()
                throw e
            } catch (e: TtsPermanentException) {
                throw e
            } catch (e: TtsRateLimitedException) {
                lastError = e
                if (attempt < maxAttempts) delay(backoffMs(attempt, e.retryAfterSeconds))
            } catch (e: IOException) {
                lastError = e
                if (attempt < maxAttempts) delay(backoffMs(attempt, null))
            }
        }

        throw lastError ?: IOException("千问语音合成在 $totalAttempts 次重试后失败")
    }

    private data class ParsedSynthesisResponse(
        val audioBytes: ByteArray,
        val audioUrl: String? = null,
        val usageCharacters: Int? = null,
        val requestId: String? = null,
        val errorCode: String? = null,
        val errorMessage: String? = null,
    )

    private fun parseSseResponse(reader: java.io.BufferedReader?): ParsedSynthesisResponse {
        if (reader == null) return ParsedSynthesisResponse(ByteArray(0))
        val out = ByteArrayOutputStream(32 * 1024)
        var audioUrl: String? = null
        var usageChars: Int? = null
        var requestId: String? = null
        var errorCode: String? = null
        var errorMessage: String? = null

        reader.useLines { lines ->
            for (rawLine in lines) {
                val line = rawLine.trim()
                if (!line.startsWith("data:")) continue
                val payload = line.removePrefix("data:").trim()
                if (payload.isEmpty() || payload == "[DONE]") continue
                val obj = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: continue

                obj["request_id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { requestId = it }
                val topCode = obj["code"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                if (topCode != null) {
                    errorCode = topCode
                    errorMessage = obj["message"]?.jsonPrimitive?.contentOrNull
                    break
                }

                val usageObj = obj["usage"] as? JsonObject
                usageObj?.get("characters")?.jsonPrimitive?.intOrNull?.let { usageChars = it }

                val outputObj = obj["output"] as? JsonObject ?: continue
                val audioObj = outputObj["audio"] as? JsonObject
                val b64 = audioObj?.get("data")?.jsonPrimitive?.contentOrNull
                if (!b64.isNullOrBlank()) {
                    val decoded = Base64.getDecoder().decode(b64)
                    if (decoded.isNotEmpty()) out.write(decoded)
                }
                audioObj?.get("url")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let {
                    audioUrl = it
                }
                val finishReason = outputObj["finish_reason"]?.jsonPrimitive?.contentOrNull
                if (finishReason == "stop") {
                    break
                }
            }
        }

        return ParsedSynthesisResponse(
            audioBytes = out.toByteArray(),
            audioUrl = audioUrl,
            usageCharacters = usageChars,
            requestId = requestId,
            errorCode = errorCode,
            errorMessage = errorMessage,
        )
    }

    private fun parseNonStreamingResponse(rawJson: String): ParsedSynthesisResponse {
        val obj = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return ParsedSynthesisResponse(ByteArray(0), errorCode = "InvalidResponse", errorMessage = rawJson.take(200))
        val requestId = obj["request_id"]?.jsonPrimitive?.contentOrNull
        val topCode = obj["code"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        if (topCode != null) {
            return ParsedSynthesisResponse(
                audioBytes = ByteArray(0),
                requestId = requestId,
                errorCode = topCode,
                errorMessage = obj["message"]?.jsonPrimitive?.contentOrNull,
            )
        }
        val usageChars = (obj["usage"] as? JsonObject)?.get("characters")?.jsonPrimitive?.intOrNull
        val outputObj = obj["output"] as? JsonObject
        val audioObj = outputObj?.get("audio") as? JsonObject
        val b64 = audioObj?.get("data")?.jsonPrimitive?.contentOrNull
        val bytes = if (!b64.isNullOrBlank()) Base64.getDecoder().decode(b64) else ByteArray(0)
        val url = audioObj?.get("url")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        return ParsedSynthesisResponse(
            audioBytes = bytes,
            audioUrl = url,
            usageCharacters = usageChars,
            requestId = requestId,
        )
    }

    private fun downloadAudioUrl(audioUrl: String): ByteArray {
        val req = Request.Builder()
            .url(audioUrl)
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("下载千问合成音频失败（HTTP ${resp.code}）")
            }
            return resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun buildRequestPayload(
        unit: RenderUnit,
        activeModel: String,
        overrideVoiceId: String? = null,
        includeInstruction: Boolean = true,
    ): String {
        val resolvedVoice = overrideVoiceId ?: VoicePool.resolveQwenVoiceId(
            raw = unit.voiceId,
            fallback = VoicePool.NARRATOR_VOICE_ID,
            hintCategory = unit.voiceCategory,
        )
        val emotion = Emotion.normalizeOrNull(unit.emotion) ?: Emotion.NEUTRAL
        val style = emotion.toQwenStyle(isNarration = unit.kind == "narration", baseSpeed = unit.speed)
        val effectiveInstruction = if (includeInstruction) {
            unit.instruction?.takeIf { it.isNotBlank() } ?: style.instruction
        } else {
            null
        }

        return buildJsonObject {
            put("model", activeModel.ifBlank { DEFAULT_MODEL })
            put(
                "input",
                buildJsonObject {
                    put("text", unit.text)
                    put("voice", resolvedVoice)
                    put("format", format)
                    put("sample_rate", sampleRate)
                    put("volume", 50)
                    put("rate", round2(style.rate))
                    put("pitch", round2(style.pitch))
                    put("language_hints", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("zh")) })
                    if (!effectiveInstruction.isNullOrBlank()) {
                        put("instruction", effectiveInstruction)
                    }
                },
            )
        }.toString()
    }

    private fun safeFallbackVoiceFor(unit: RenderUnit): String {
        val cat = unit.voiceCategory.lowercase()
        return when {
            unit.kind == "narration" || cat == VoicePool.NARRATOR_CATEGORY -> VoicePool.NARRATOR_VOICE_ID
            cat.contains("female") || cat.contains("girl") || cat.contains("woman") || cat.contains("grandma") ->
                VoicePool.SAFE_FALLBACK_FEMALE_VOICE_ID
            else -> VoicePool.SAFE_FALLBACK_MALE_VOICE_ID
        }
    }

    private fun parseErrorEnvelope(snippet: String): Pair<String, String>? {
        val candidate = if (snippet.contains("data:")) {
            snippet.substringAfter("data:").trim()
        } else {
            snippet.trim()
        }
        val obj = runCatching { json.parseToJsonElement(candidate).jsonObject }.getOrNull() ?: return null
        val code = obj["code"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val message = obj["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
        return code to message
    }

    private fun isThrottlingError(code: String?): Boolean {
        val c = code?.lowercase().orEmpty()
        return c.contains("throttl") || c.contains("rate") || c.contains("limit")
    }

    private fun isVoiceOrParamError(code: String?, message: String?): Boolean {
        val c = code?.lowercase().orEmpty()
        val m = message?.lowercase().orEmpty()
        return c.contains("invalidparameter") || m.contains("voice") || m.contains("411")
    }

    private fun loadVerifiedCache(audioFile: File, metaFile: File, key: String): CacheMeta? {
        if (!audioFile.isFile || !metaFile.isFile) return null
        val meta = runCatching { json.decodeFromString<CacheMeta>(metaFile.readText()) }.getOrNull() ?: return null
        if (!meta.verified || meta.cacheKey != key || meta.protocol != ChapterRenderPlan.TTS_PROTOCOL_VERSION) {
            return null
        }
        val sha = runCatching { SourceIngest.sha256Hex(audioFile.readBytes()) }.getOrNull() ?: return null
        if (sha != meta.audioSha256) return null
        if (!verifier.isValidAudioFile(audioFile)) return null
        return meta
    }

    private fun commitVerifiedAudio(
        bytes: ByteArray,
        shardDir: File,
        audioFile: File,
        metaFile: File,
        key: String,
        activeModel: String,
        voiceId: String,
        utf8BytesSent: Int,
        billingChars: Int,
        providerRequestId: String,
        attempts: Int,
        latencyMs: Long,
    ): TtsSynthResult {
        val tag = UUID.randomUUID().toString().take(8)
        val tmpAudio = File(shardDir, ".$key-$tag.mp3.tmp")
        val tmpMeta = File(shardDir, ".$key-$tag.json.tmp")
        try {
            tmpAudio.writeBytes(bytes)
            if (!verifier.isValidAudioFile(tmpAudio)) {
                throw IOException("千问合成音频未通过完整性校验（${bytes.size} bytes）")
            }
            val sha = SourceIngest.sha256Hex(bytes)
            atomicReplace(tmpAudio, audioFile)
            val meta = CacheMeta(
                cacheKey = key,
                protocol = ChapterRenderPlan.TTS_PROTOCOL_VERSION,
                provider = VoicePool.PROVIDER_ID,
                model = activeModel,
                voiceId = voiceId,
                audioSha256 = sha,
                bytes = bytes.size.toLong(),
                billingChars = billingChars,
                verified = true,
            )
            tmpMeta.writeText(json.encodeToString(meta))
            atomicReplace(tmpMeta, metaFile)
            return TtsSynthResult(
                audioFile = audioFile,
                cacheKey = key,
                audioSha256 = sha,
                bytes = bytes.size.toLong(),
                utf8BytesSent = utf8BytesSent,
                fromCache = false,
                attempts = attempts,
                latencyMs = latencyMs,
                modelUsed = activeModel,
                billingChars = billingChars,
                providerRequestId = providerRequestId,
            )
        } finally {
            tmpAudio.delete()
            tmpMeta.delete()
        }
    }

    private fun atomicReplace(src: File, dst: File) {
        if (!src.renameTo(dst)) {
            src.copyTo(dst, overwrite = true)
            src.delete()
        }
    }

    private fun backoffMs(attempt: Int, retryAfterSec: Long?): Long {
        val exp = (baseBackoffMs * (1L shl (attempt - 1))).coerceAtMost(20_000L)
        val jitter = Random.nextLong(0L, 350L)
        return if (retryAfterSec != null && retryAfterSec > 0) {
            maxOf(exp, (retryAfterSec * 1000L).coerceAtMost(30_000L)) + jitter
        } else {
            exp + jitter
        }
    }

    private fun round2(v: Float): Double = kotlin.math.round(v.toDouble() * 100.0) / 100.0

    companion object {
        const val DEFAULT_ENDPOINT = "https://dashscope.aliyuncs.com/api/v1/services/audio/tts/SpeechSynthesizer"
        const val DEFAULT_MODEL = "qwen-audio-3.0-tts-flash"
        const val DEFAULT_FORMAT = "mp3"
        const val DEFAULT_SAMPLE_RATE = 44100
        const val SPEECH_SYNTH_PATH = "/api/v1/services/audio/tts/SpeechSynthesizer"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val PERMANENT_STATUS = setOf(400, 401, 402, 403, 404, 422)
        private val TRANSIENT_STATUS = setOf(408, 409, 425, 429, 500, 502, 503, 504)

        val sharedPooledClient: OkHttpClient by lazy { buildPooledClient() }

        /**
         * Normalizes a Model Studio workspace host, base `/api/v1`, or full SpeechSynthesizer URL
         * into the exact HTTP synthesis endpoint.
         */
        fun normalizeEndpoint(baseUrlOrEndpoint: String): String {
            val trimmed = baseUrlOrEndpoint.trim().trimEnd('/')
            if (trimmed.isEmpty()) return DEFAULT_ENDPOINT
            return when {
                trimmed.endsWith("/SpeechSynthesizer") -> trimmed
                trimmed.endsWith("/api/v1") -> "$trimmed/services/audio/tts/SpeechSynthesizer"
                trimmed.endsWith("/services/audio/tts") -> "$trimmed/SpeechSynthesizer"
                else -> "$trimmed$SPEECH_SYNTH_PATH"
            }
        }

        fun buildPooledClient(timeoutSeconds: Long = 90): OkHttpClient =
            OkHttpClient.Builder()
                .cache(null)
                .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
    }
}
