package sondy.fasite.bluebridge.coreengine

import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

data class TtsSynthResult(
    val audioFile: File,
    val cacheKey: String,
    val audioSha256: String,
    val bytes: Long,
    val utf8BytesSent: Int,
    val fromCache: Boolean,
    val attempts: Int,
    val latencyMs: Long,
    val modelUsed: String,
    val billingChars: Int = utf8BytesSent,
    val providerRequestId: String = "",
)

class TtsPermanentException(
    val httpStatus: Int,
    message: String,
) : IOException(message)

class TtsRateLimitedException(
    val httpStatus: Int,
    val retryAfterSeconds: Long?,
    message: String,
) : IOException(message)

/**
 * Verifies that a freshly downloaded or cached TTS audio file is non-empty and
 * decodable before committing it to the content-addressed disk cache.
 */
fun interface AudioFileVerifier {
    fun isValidAudioFile(file: File): Boolean
}

interface TtsSynthesizer {
    val modelName: String
    suspend fun synthesize(unit: RenderUnit): TtsSynthResult
}

/**
 * Direct Fish Audio free TTS client (`s3-pro-free` with optional fallback `s2.1-pro-free`)
 * + OpenAI-compatible custom TTS adapter, backed by a content-addressed verified disk cache.
 *
 * Security & reliability invariants:
 * - Zero OkHttp disk cache; zero header/key logging.
 * - Atomic cache commit: write temp -> verify decodability -> atomic rename -> verified meta JSON.
 * - Corrupt or mismatched cache entries are automatically rebuilt.
 * - Bounded exponential backoff honoring HTTP `Retry-After`.
 */
class FishTtsClient(
    private val endpointUrl: String = DEFAULT_ENDPOINT,
    override val modelName: String = DEFAULT_MODEL,
    private val fallbackModel: String? = FALLBACK_MODEL,
    private val adapter: String = "fish", // "fish" | "openai" | "custom"
    private val apiKeyProvider: () -> String,
    private val cacheDir: File,
    private val verifier: AudioFileVerifier = AudioFileVerifier { hasValidAudioHeader(it) },
    private val maxAttempts: Int = 5,
    private val baseBackoffMs: Long = 1_200L,
    private val client: OkHttpClient = buildIsolatedClient(),
) : TtsSynthesizer {

    @Serializable
    private data class CacheMeta(
        val cacheKey: String,
        val protocol: String,
        val model: String,
        val audioSha256: String,
        val bytes: Long,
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

        // 1. Verified cache hit check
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
            )
        }

        // 2. Direct HTTPS request to provider
        val modelsToTry = buildList {
            add(modelName)
            if (adapter == "fish" && !fallbackModel.isNullOrBlank() && fallbackModel != modelName) {
                add(fallbackModel)
            }
        }

        var lastError: Exception? = null
        var totalAttempts = 0

        for (activeModel in modelsToTry) {
            val url = normalizeEndpoint(endpointUrl, adapter)
            var currentVoiceOverride: String? = null

            for (attempt in 1..maxAttempts) {
                totalAttempts++
                val apiKey = apiKeyProvider()
                if (apiKey.isBlank()) {
                    throw TtsPermanentException(401, "TTS API key is empty or cleared")
                }

                val payload = buildRequestPayload(unit, activeModel, currentVoiceOverride)
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $apiKey")
                    .header("Content-Type", "application/json")
                    .header("Accept", "audio/mpeg")
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                if (adapter == "fish") {
                    reqBuilder.header("model", activeModel)
                }

                var switchModel = false
                var retryWithFallbackVoice = false
                try {
                    client.newCall(reqBuilder.build()).execute().use { resp ->
                        val code = resp.code
                        if (code == 200) {
                            val bytes = resp.body?.bytes() ?: ByteArray(0)
                            if (bytes.isEmpty()) {
                                lastError = IOException("TTS returned empty audio body")
                                if (attempt < maxAttempts) delay(backoffMs(attempt, null))
                                return@use
                            }
                            return commitVerifiedAudio(
                                bytes = bytes,
                                shardDir = shardDir,
                                audioFile = audioFile,
                                metaFile = metaFile,
                                key = key,
                                activeModel = activeModel,
                                utf8BytesSent = unit.utf8Bytes,
                                attempts = totalAttempts,
                                latencyMs = System.currentTimeMillis() - started,
                            )
                        }
                        val snippet = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                            .replace('\n', ' ').take(240)
                        if (code in PERMANENT_STATUS || (code in 400..499 && code !in TRANSIENT_STATUS)) {
                            // If a community Fish Audio voice was removed upstream (400 Reference not found),
                            // recover gracefully with a verified same-gender fallback voice instead of failing!
                            if (adapter == "fish" && code == 400 && currentVoiceOverride == null &&
                                snippet.contains("reference", ignoreCase = true)
                            ) {
                                val fallbackVoice = safeFallbackVoiceFor(unit)
                                val originalResolved = VoicePool.resolveFishVoiceId(unit.voiceId)
                                if (fallbackVoice != originalResolved) {
                                    currentVoiceOverride = fallbackVoice
                                    retryWithFallbackVoice = true
                                    return@use
                                }
                            }
                            // If Fish primary model fails with 400/404, try fallbackModel if configured
                            if (activeModel != modelsToTry.last() && (code == 400 || code == 404)) {
                                lastError = TtsPermanentException(code, "TTS model $activeModel HTTP $code: $snippet")
                                switchModel = true
                                return@use
                            }
                            throw TtsPermanentException(code, "TTS HTTP $code: $snippet")
                        }
                        val retryAfter = resp.header("Retry-After")?.trim()?.toLongOrNull()
                        lastError = if (code == 429) {
                            TtsRateLimitedException(code, retryAfter, "TTS HTTP 429: $snippet")
                        } else {
                            IOException("TTS transient HTTP $code: $snippet")
                        }
                        if (attempt < maxAttempts) {
                            delay(backoffMs(attempt, retryAfter))
                        }
                    }
                    if (retryWithFallbackVoice) continue
                    if (switchModel) break
                } catch (e: TtsPermanentException) {
                    if (activeModel == modelsToTry.last()) throw e
                    lastError = e
                    break
                } catch (e: IOException) {
                    lastError = e
                    if (attempt < maxAttempts) {
                        delay(backoffMs(attempt, null))
                    }
                }
            }
        }
        throw lastError ?: IOException("TTS synthesis failed after $totalAttempts attempts")
    }

    private fun safeFallbackVoiceFor(unit: RenderUnit): String {
        val cat = unit.voiceCategory.lowercase()
        return when {
            unit.kind == "narration" || cat == VoicePool.NARRATOR_CATEGORY ->
                "59cb5986671546eaa6ca8ae6f29f6d22" // narrator_male (Fish 32-hex)
            cat.contains("female") || cat.contains("girl") || cat.contains("woman") || cat.contains("lady") ->
                "03397b4c4be74759b72533b663fbd001" // female_lead_gentle (Fish 32-hex)
            else ->
                "5c353fdb312f4888836a9a5680099ef0" // male_lead_steady (Fish 32-hex)
        }
    }

    private fun buildRequestPayload(unit: RenderUnit, activeModel: String, overrideVoiceId: String? = null): String {
        return when (adapter) {
            "openai" -> buildJsonObject {
                put("model", activeModel.ifBlank { "tts-1" })
                put("input", unit.text)
                put("voice", unit.voiceId.ifBlank { "alloy" })
                put("response_format", "mp3")
                if (unit.speed != null) put("speed", unit.speed.toDouble())
            }.toString()
            else -> buildJsonObject {
                put("text", unit.ttsText)
                val candidate = overrideVoiceId ?: unit.voiceId
                val resolvedRef = if (adapter == "fish") {
                    if (FISH_HEX_RE.matches(candidate.trim())) candidate.trim() else safeFallbackVoiceFor(unit)
                } else {
                    candidate.ifBlank { VoicePool.resolveFishVoiceId(unit.voiceId) }
                }
                if (resolvedRef.isNotBlank()) put("reference_id", resolvedRef)
                put("format", "mp3")
                put("mp3_bitrate", 64)
                put("normalize", true)
                if (unit.speed != null) {
                    put("prosody", buildJsonObject { put("speed", unit.speed.toDouble()) })
                }
            }.toString()
        }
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
        utf8BytesSent: Int,
        attempts: Int,
        latencyMs: Long,
    ): TtsSynthResult {
        val tag = UUID.randomUUID().toString().take(8)
        val tmpAudio = File(shardDir, ".$key-$tag.mp3.tmp")
        val tmpMeta = File(shardDir, ".$key-$tag.json.tmp")
        try {
            tmpAudio.writeBytes(bytes)
            if (!verifier.isValidAudioFile(tmpAudio)) {
                throw IOException("Synthesized audio failed integrity verification (${bytes.size} bytes)")
            }
            val sha = SourceIngest.sha256Hex(bytes)
            atomicReplace(tmpAudio, audioFile)
            val meta = CacheMeta(
                cacheKey = key,
                protocol = ChapterRenderPlan.TTS_PROTOCOL_VERSION,
                model = activeModel,
                audioSha256 = sha,
                bytes = bytes.size.toLong(),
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
        return if (retryAfterSec != null && retryAfterSec > 0) {
            maxOf(exp, (retryAfterSec * 1000L).coerceAtMost(30_000L))
        } else {
            exp
        }
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://api.fish.audio/v1/tts"
        const val DEFAULT_MODEL = "s2.1-pro-free"
        const val FALLBACK_MODEL = "s3-pro-free"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val FISH_HEX_RE = Regex("^[0-9a-fA-F]{32}$")
        private val PERMANENT_STATUS = setOf(400, 401, 402, 403, 404, 422)
        private val TRANSIENT_STATUS = setOf(408, 409, 425, 429, 500, 502, 503, 504)

        fun normalizeEndpoint(baseUrlOrEndpoint: String, adapter: String): String {
            val trimmed = baseUrlOrEndpoint.trim().trimEnd('/')
            return when (adapter) {
                "openai" -> if (trimmed.endsWith("/audio/speech")) trimmed else "$trimmed/audio/speech"
                "fish" -> if (trimmed.endsWith("/tts")) trimmed else "$trimmed/tts"
                else -> trimmed
            }
        }

        fun buildIsolatedClient(timeoutSeconds: Long = 120): OkHttpClient =
            OkHttpClient.Builder()
                .cache(null)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()

        /**
         * Fast structural sanity check for MP3/WAV/M4A headers (used as fallback when a full
         * codec probe is unavailable; on Android, MediaExtractor decodability verifier is wired).
         */
        fun hasValidAudioHeader(file: File): Boolean {
            if (!file.isFile || file.length() < 64) return false
            val head = ByteArray(16)
            file.inputStream().use { it.read(head) }
            // ID3 tag ("ID3") or MPEG frame sync (0xFF 0xE0..0xFF) or RIFF WAV or ISO BMFF ftyp
            val isId3 = head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()
            val isMpegSync = (head[0].toInt() and 0xFF) == 0xFF && ((head[1].toInt() and 0xE0) == 0xE0)
            val isWav = head[0] == 'R'.code.toByte() && head[1] == 'I'.code.toByte() && head[2] == 'F'.code.toByte() && head[3] == 'F'.code.toByte()
            val isFtyp = head[4] == 'f'.code.toByte() && head[5] == 't'.code.toByte() && head[6] == 'y'.code.toByte() && head[7] == 'p'.code.toByte()
            return isId3 || isMpegSync || isWav || isFtyp
        }
    }
}
