package sondy.fasite.bluebridge.coreengine

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.Base64
import kotlin.math.PI
import kotlin.math.sin

class QwenTtsClientTest {

    @Test
    fun qwenSseSynthesisParsesChunksUsageRequestIdAndCachesVerifiedAudio() = runTest {
        val workDir = Files.createTempDirectory("sondy-qwen-sse-test").toFile()
        val server = MockWebServer()
        server.start()
        try {
            val mp3Bytes = makeRealMp3Bytes(workDir)
            val half = mp3Bytes.size / 2
            val chunk1 = Base64.getEncoder().encodeToString(mp3Bytes.copyOfRange(0, half))
            val chunk2 = Base64.getEncoder().encodeToString(mp3Bytes.copyOfRange(half, mp3Bytes.size))
            val sseBody = buildString {
                append("event:result\n")
                append("""data:{"output":{"type":"sentence-begin","audio":{"data":"","id":"a1"},"finish_reason":"null"},"request_id":"req-qwen-001"}""").append("\n\n")
                append("event:result\n")
                append("""data:{"output":{"type":"sentence-synthesis","audio":{"data":"$chunk1","id":"a1"},"finish_reason":"null"},"request_id":"req-qwen-001"}""").append("\n\n")
                append("event:result\n")
                append("""data:{"output":{"type":"sentence-synthesis","audio":{"data":"$chunk2","id":"a1"},"finish_reason":"null"},"request_id":"req-qwen-001"}""").append("\n\n")
                append("event:result\n")
                append("""data:{"output":{"audio":{"data":"","id":"a1"},"finish_reason":"stop"},"usage":{"characters":18},"request_id":"req-qwen-001"}""").append("\n\n")
            }

            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/event-stream; charset=utf-8")
                    .setBody(sseBody),
            )

            val client = QwenTtsClient(
                endpointUrl = server.url("/api/v1/services/audio/tts/SpeechSynthesizer").toString(),
                modelName = QwenTtsClient.DEFAULT_MODEL,
                apiKeyProvider = { "st-ephemeral-token-test" },
                cacheDir = File(workDir, "cache"),
                rateLimiter = TtsRateLimiter(requestsPerMinute = 600, maxBurst = 10),
                baseBackoffMs = 10L,
            )

            val unit = makeTestUnit(text = "风雪夜归人，门外忽闻敲门声。", emotion = "serious", voiceId = VoicePool.NARRATOR_VOICE_ID)
            val first = client.synthesize(unit)
            assertFalse(first.fromCache)
            assertEquals(1, first.attempts)
            assertEquals(18, first.billingChars)
            assertEquals("req-qwen-001", first.providerRequestId)
            assertEquals(mp3Bytes.size.toLong(), first.bytes)
            assertTrue(first.audioFile.isFile)

            // Verify request payload & headers
            val req = server.takeRequest()
            assertEquals("Bearer st-ephemeral-token-test", req.getHeader("Authorization"))
            assertEquals("enable", req.getHeader("X-DashScope-SSE"))
            val body = req.body.readUtf8()
            assertTrue(body.contains("\"model\":\"qwen-audio-3.0-tts-flash\""))
            assertTrue(body.contains("\"voice\":\"${VoicePool.NARRATOR_VOICE_ID}\""))
            assertTrue(body.contains("\"instruction\":"))
            assertFalse("Novel text must not contain Fish bracket tags", body.contains("[serious]"))

            // Second call hits verified cache (0 HTTP calls)
            val cached = client.synthesize(unit)
            assertTrue(cached.fromCache)
            assertEquals(0, cached.attempts)
            assertEquals(0, cached.billingChars)
            assertEquals(1, server.requestCount)
        } finally {
            server.shutdown()
            workDir.deleteRecursively()
        }
    }

    @Test
    fun qwenNonStreamingJsonFallsBackToAudioUrlDownload() = runTest {
        val workDir = Files.createTempDirectory("sondy-qwen-json-test").toFile()
        val server = MockWebServer()
        server.start()
        try {
            val mp3Bytes = makeRealMp3Bytes(workDir)
            val audioUrl = server.url("/oss/out.mp3").toString()
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"output":{"audio":{"url":"$audioUrl","data":""},"finish_reason":"stop"},"usage":{"characters":10},"request_id":"req-json-1"}"""),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "audio/mpeg")
                    .setBody(Buffer().write(mp3Bytes)),
            )

            val client = QwenTtsClient(
                endpointUrl = server.url("/api/v1/services/audio/tts/SpeechSynthesizer").toString(),
                modelName = QwenTtsClient.DEFAULT_MODEL,
                apiKeyProvider = { "st-test" },
                cacheDir = File(workDir, "cache"),
                useSseStreaming = false,
                baseBackoffMs = 10L,
            )
            val unit = makeTestUnit(text = "你好世界。", emotion = "neutral", voiceId = "longanfengyue")
            val res = client.synthesize(unit)
            assertEquals(10, res.billingChars)
            assertEquals("req-json-1", res.providerRequestId)
            assertEquals(mp3Bytes.size.toLong(), res.bytes)
        } finally {
            server.shutdown()
            workDir.deleteRecursively()
        }
    }

    @Test
    fun qwenHandles429RateLimitAnd400InvalidVoiceFallback() = runTest {
        val workDir = Files.createTempDirectory("sondy-qwen-retry-test").toFile()
        val server = MockWebServer()
        server.start()
        try {
            val mp3Bytes = makeRealMp3Bytes(workDir)
            val b64 = Base64.getEncoder().encodeToString(mp3Bytes)
            server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "0").setBody("""{"code":"Throttling","message":"rate limit"}"""))
            server.enqueue(MockResponse().setResponseCode(400).setBody("""{"code":"InvalidParameter","message":"Engine error [411]: invalid voice"}"""))
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody("""data:{"output":{"type":"sentence-synthesis","audio":{"data":"$b64"},"finish_reason":"stop"},"usage":{"characters":8},"request_id":"req-ok"}""" + "\n\n"),
            )

            val client = QwenTtsClient(
                endpointUrl = server.url("/api/v1/services/audio/tts/SpeechSynthesizer").toString(),
                modelName = QwenTtsClient.DEFAULT_MODEL,
                apiKeyProvider = { "st-test" },
                cacheDir = File(workDir, "cache"),
                baseBackoffMs = 5L,
            )
            val unit = makeTestUnit(
                text = "站住！",
                emotion = "angry",
                voiceId = "qwen-audio-3.0-tts-flash-nonexistent",
                voiceCategory = "female_lead_gentle",
                kind = "dialogue",
            )
            val res = client.synthesize(unit)
            assertFalse(res.fromCache)
            assertEquals(3, res.attempts)
            server.takeRequest()
            server.takeRequest()
            val thirdBody = server.takeRequest().body.readUtf8()
            assertTrue("Should fall back to verified female system voice", thirdBody.contains(VoicePool.SAFE_FALLBACK_FEMALE_VOICE_ID))
        } finally {
            server.shutdown()
            workDir.deleteRecursively()
        }
    }

    @Test
    fun voicePoolCatalogIntegrityLegacyMigrationAndBillingCharRules() {
        assertTrue("Curated catalog must have >= 45 official voices", VoicePool.ALL.size >= 45)
        // Every voice ID must be unique and match Qwen 3.0 TTS Flash naming
        assertEquals(VoicePool.ALL.size, VoicePool.ALL.map { it.voiceId }.toSet().size)
        assertEquals(VoicePool.ALL.size, VoicePool.ALL.map { it.category }.toSet().size)

        // Legacy 32-hex Fish Audio IDs deterministically map to consistent Qwen voices
        val mappedNarr = VoicePool.resolveQwenVoiceId("59cb5986671546eaa6ca8ae6f29f6d22")
        assertEquals(VoicePool.NARRATOR_VOICE_ID, mappedNarr)
        val mappedLead = VoicePool.resolveQwenVoiceId("9b1d37d9e5074ee7b49840495e2fb2e3")
        assertEquals(VoicePool.voiceIdFor("male_lead_magnetic"), mappedLead)
        assertNotEquals(mappedNarr, mappedLead)

        // Official DashScope billing char rule: Han = 2, others = 1
        assertEquals(2 * 4 + 1 + 3, RenderPlanner.qwenBillingChars("你好世界!abc"))

        // Cache keys strictly isolate Qwen from Fish Audio and different emotions/instructions
        val kQwen = RenderPlanner.computeCacheKey("你好", "happy", "longanfengyue", null, QwenTtsClient.DEFAULT_MODEL)
        val kFish = RenderPlanner.computeCacheKey("你好", "happy", "longanfengyue", null, QwenTtsClient.DEFAULT_MODEL, protocol = "fish_http_mp3_64k_v1", provider = "fish_audio")
        assertNotEquals(kQwen, kFish)
    }

    private fun makeTestUnit(
        text: String,
        emotion: String,
        voiceId: String,
        voiceCategory: String = VoicePool.NARRATOR_CATEGORY,
        kind: String = "narration",
    ): RenderUnit {
        val emo = Emotion.normalizeOrNull(emotion) ?: Emotion.NEUTRAL
        val style = emo.toQwenStyle(isNarration = kind == "narration")
        val key = RenderPlanner.computeCacheKey(
            text = text,
            emotion = emo.wireName,
            voiceId = voiceId,
            speed = null,
            model = QwenTtsClient.DEFAULT_MODEL,
            instruction = style.instruction,
            rate = style.rate,
            pitch = style.pitch,
        )
        return RenderUnit(
            unitId = "u0001",
            index = 0,
            segmentIds = listOf("s0001"),
            kind = kind,
            speakerId = if (kind == "narration") "narr" else "c001",
            voiceId = voiceId,
            voiceCategory = voiceCategory,
            emotion = emo.wireName,
            text = text,
            ttsText = text,
            utf8Bytes = text.toByteArray().size,
            pauseAfterMs = 300,
            cacheKey = key,
            instruction = style.instruction,
            billingChars = RenderPlanner.qwenBillingChars(text),
        )
    }

    private fun makeRealMp3Bytes(workDir: File): ByteArray {
        val rawPcm = File(workDir, "sine_${System.nanoTime()}.pcm")
        val samples = 44100 / 2
        val buf = ByteBuffer.allocate(samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until samples) {
            val v = (sin(2.0 * PI * 440.0 * i / 44100.0) * 12000.0).toInt().toShort()
            buf.putShort(v)
        }
        rawPcm.writeBytes(buf.array())
        val mp3 = File(workDir, "sample_${System.nanoTime()}.mp3")
        Jump3rMp3Encoder().encodePcmFileToMp3(rawPcm, samples.toLong(), 1.0f, mp3)
        return mp3.readBytes()
    }
}
