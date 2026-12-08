package sondy.fasite.bluebridge.coreengine

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec
import kotlin.math.PI
import kotlin.math.sin

class PlannerTtsAndAudioTest {

    @Test
    fun renderPlannerMergesRespectsParagraphsAndComputesExactPauses() {
        val reg = CharacterRegistry()
        val c1 = reg.registerNew("t001", "张三", "male", "protagonist", "male_lead_serious", emptyList(), chapterIndex = 0)
        val longDialogue = "这是一段非常非常长的台词，用于测试确定性切分而不是截断。".repeat(18)
        val segs = listOf(
            SegmentIR("s0001", "narration", "narr", "neutral", 0, 5, "夜色降临。", "夜色降临。"),
            SegmentIR("s0002", "narration", "narr", "neutral", 5, 11, "风声渐起。\n", "风声渐起。"),
            SegmentIR("s0003", "dialogue", c1, "angry", 11, 16, "“住手！”\n", "住手！"),
            SegmentIR("s0004", "dialogue", c1, "serious", 16, 16 + CharMap.cpLen(longDialogue), longDialogue, longDialogue),
        )
        val fullText = segs.joinToString("") { it.sourceText }
        val ir = ChapterIR(
            bookId = "b1",
            chapterIndex = 0,
            chapterTitle = "第一章",
            chapterSha256 = SourceIngest.sha256Hex(fullText.toByteArray()),
            textCpLen = CharMap.cpLen(fullText),
            segments = segs,
            coverage = IrCoverage(CharMap.cpLen(fullText), CharMap.cpLen(fullText), 0, 0, true),
        )
        val plan = RenderPlanner.buildPlan(ir, reg)
        // s0001 + s0002 merged into 1 narration unit (no paragraph break between them)
        assertEquals("夜色降临。风声渐起。", plan.units[0].text)
        assertEquals(RenderPlanner.PAUSE_NARRATION_TO_DIALOGUE_MS, plan.units[0].pauseAfterMs)
        // Qwen keeps novel text 100% pure (zero bracket tags injected) and moves emotion to native instruction
        assertEquals("住手！", plan.units[1].ttsText)
        assertTrue(!plan.units[1].instruction.isNullOrBlank())
        assertEquals(RenderPlanner.PAUSE_DIALOGUE_TO_DIALOGUE_MS, plan.units[1].pauseAfterMs)
        assertEquals(RenderPlanner.PAUSE_FINAL_MS, plan.units.last().pauseAfterMs)
        // Oversized dialogue split deterministically without losing a single character
        val rejoinedLong = plan.units.drop(2).joinToString("") { it.text }
        assertEquals(longDialogue, rejoinedLong)
        assertTrue(plan.units.all { CharMap.cpLen(it.text) <= RenderPlanner.MAX_UNIT_CHARS })
    }

    @Test
    fun fishTtsClientRetries429CachesVerifiedAudioAndRebuildsCorruptCache() = runTest {
        val workDir = Files.createTempDirectory("sondy-tts-test").toFile()
        val server = MockWebServer()
        server.start()
        try {
            // Generate a tiny real MP3 via Jump3r so verifier accepts it
            val realMp3 = File(workDir, "sample.mp3")
            val rawPcm = writeSinePcmFile(File(workDir, "sine.pcm"), 44100 / 2)
            Jump3rMp3Encoder().encodePcmFileToMp3(rawPcm, 44100L / 2, 1.0f, realMp3)
            val mp3Bytes = realMp3.readBytes()

            server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "0").setBody("rate limited"))
            server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(mp3Bytes)))

            val cacheDir = File(workDir, "cache")
            val client = FishTtsClient(
                endpointUrl = server.url("/v1/tts").toString(),
                modelName = FishTtsClient.DEFAULT_MODEL,
                apiKeyProvider = { "test-fish-key" },
                cacheDir = cacheDir,
                baseBackoffMs = 10L,
            )
            val unit = RenderUnit(
                unitId = "u0001",
                index = 0,
                segmentIds = listOf("s0001"),
                kind = "narration",
                speakerId = "narr",
                voiceId = VoicePool.NARRATOR_VOICE_ID,
                voiceCategory = VoicePool.NARRATOR_CATEGORY,
                emotion = "neutral",
                text = "你好世界",
                ttsText = "你好世界",
                utf8Bytes = "你好世界".toByteArray().size,
                pauseAfterMs = 300,
                cacheKey = RenderPlanner.computeCacheKey("你好世界", "neutral", VoicePool.NARRATOR_VOICE_ID, null, FishTtsClient.DEFAULT_MODEL),
            )

            val first = client.synthesize(unit)
            assertFalse(first.fromCache)
            assertEquals(2, first.attempts)
            assertTrue(first.audioFile.isFile)

            // Second call hits verified cache without HTTP request
            val second = client.synthesize(unit)
            assertTrue(second.fromCache)
            assertEquals(0, second.attempts)

            // Corrupt cache file -> automatically rebuilt on next call
            first.audioFile.writeBytes(byteArrayOf(0, 1, 2, 3))
            server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(mp3Bytes)))
            val rebuilt = client.synthesize(unit)
            assertFalse(rebuilt.fromCache)
            assertEquals(mp3Bytes.size.toLong(), rebuilt.bytes)
        } finally {
            server.shutdown()
            workDir.deleteRecursively()
        }
    }

    @Test
    fun leaseCryptoDecryptsEnvelopeRejectsTamperedAadAndClearsSecret() {
        val pair = LeaseCryptoClient.generateEphemeralRsaKeyPair()
        val aad = "sondy-lease-v1|usr_1|ses_1|lse_1|llm|2026-12-06T02:00:00Z"
        val secretApiKey = "sk-ephemeral-secret-test-999999"

        // Encrypt using identical RSA-OAEP-SHA256 + AES-256-GCM algorithm as Sondy Cloud Worker
        val rng = SecureRandom()
        val cek = ByteArray(32).also { rng.nextBytes(it) }
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val aes = Cipher.getInstance("AES/GCM/NoPadding")
        aes.init(Cipher.ENCRYPT_MODE, SecretKeySpec(cek, "AES"), GCMParameterSpec(128, iv))
        aes.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val ciphertext = aes.doFinal("""{"apiKey":"$secretApiKey"}""".toByteArray(Charsets.UTF_8))

        val rsa = Cipher.getInstance("RSA/ECB/OAEPPadding")
        rsa.init(
            Cipher.ENCRYPT_MODE,
            pair.keyPair.public,
            OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT),
        )
        val wrapped = rsa.doFinal(cek)
        val b64 = Base64.getUrlEncoder().withoutPadding()

        val secret = LeaseCryptoClient.decryptLeaseEnvelope(
            privateKeyPair = pair,
            wrappedKeyBase64Url = b64.encodeToString(wrapped),
            ivBase64Url = b64.encodeToString(iv),
            ciphertextBase64Url = b64.encodeToString(ciphertext),
            aad = aad,
        )
        assertEquals(secretApiKey, secret.asStringOrThrow())
        secret.close()
        assertTrue(secret.isCleared)

        // Tampered AAD must fail authentication
        var tamperFailed = false
        try {
            LeaseCryptoClient.decryptLeaseEnvelope(
                privateKeyPair = pair,
                wrappedKeyBase64Url = b64.encodeToString(wrapped),
                ivBase64Url = b64.encodeToString(iv),
                ciphertextBase64Url = b64.encodeToString(ciphertext),
                aad = aad.replace("usr_1", "usr_2"),
            )
        } catch (_: Exception) {
            tamperFailed = true
        }
        assertTrue(tamperFailed)
    }

    @Test
    fun audioAssemblerProducesNormalized128kMp3FromStitchedUnits() {
        val dir = Files.createTempDirectory("sondy-stitch-test").toFile()
        try {
            val wav1 = File(dir, "u1.wav")
            val wav2 = File(dir, "u2.wav")
            val pcm1 = writeSinePcmFile(File(dir, "u1.pcm"), 22050)
            val pcm2 = writeSinePcmFile(File(dir, "u2.pcm"), 22050)
            AudioAssembler.writeNormalizedWav(pcm1, 22050L, 1.0f, wav1)
            AudioAssembler.writeNormalizedWav(pcm2, 22050L, 1.0f, wav2)

            val outMp3 = File(dir, "chapter1.mp3")
            val stitched = AudioAssembler.stitchChapter(
                unitFiles = listOf(wav1, wav2),
                pausesAfterMs = listOf(350, 300),
                outputFile = outMp3,
                workDir = File(dir, "work"),
                decoder = AudioAssembler.WavPcmDecoder,
                mp3Encoder = Jump3rMp3Encoder(),
            )
            assertTrue(stitched.outputFile.isFile)
            assertTrue(stitched.sizeBytes > 1000L)
            // 500ms + 350ms + 500ms + 300ms = 1650ms
            assertEquals(1650L, stitched.durationMs)
            assertEquals(0L, stitched.clippedSamples)
            assertTrue(stitched.peakNormalized <= 0.90)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun m4bChapterMuxerInjectsChplAndPatchesStcoWithFaststart() {
        val dir = Files.createTempDirectory("sondy-m4b-test").toFile()
        try {
            // Build a minimal valid MP4 container: [ftyp(20)][mdat(16)][moov(trak/mdia/minf/stbl/stco)]
            val ftyp = ByteBuffer.allocate(20).order(ByteOrder.BIG_ENDIAN).apply {
                putInt(20); put("ftyp".toByteArray()); put("M4A ".toByteArray()); putInt(0); put("isom".toByteArray())
            }.array()
            val mdat = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN).apply {
                putInt(16); put("mdat".toByteArray()); putLong(0x0102030405060708L)
            }.array()
            val oldMdatPayloadOffset = ftyp.size + 8 // 28
            val stco = ByteBuffer.allocate(20).order(ByteOrder.BIG_ENDIAN).apply {
                putInt(20); put("stco".toByteArray()); putInt(0); putInt(1); putInt(oldMdatPayloadOffset)
            }.array()
            fun wrap(type: String, inner: ByteArray): ByteArray =
                ByteBuffer.allocate(8 + inner.size).order(ByteOrder.BIG_ENDIAN).apply {
                    putInt(8 + inner.size); put(type.toByteArray()); put(inner)
                }.array()
            val moov = wrap("moov", wrap("trak", wrap("mdia", wrap("minf", wrap("stbl", stco)))))
            val srcM4a = File(dir, "in.m4a").apply { writeBytes(ftyp + mdat + moov) }
            val outM4b = File(dir, "out.m4b")

            M4bChapterMuxer.muxChapters(
                sourceM4aFile = srcM4a,
                outputM4bFile = outM4b,
                chapters = listOf(
                    M4bChapterEntry("第一章 夜行", 0L, 1200L),
                    M4bChapterEntry("第二章 黎明", 1200L, 2500L),
                ),
                bookTitle = "测试有声书",
                author = "Sondy",
            )

            val outBytes = outM4b.readBytes()
            val outLatin = String(outBytes, Charsets.ISO_8859_1)
            assertTrue("Major brand upgraded to M4B ", outLatin.startsWith("M4B ", startIndex = 8))
            val moovPos = outLatin.indexOf("moov")
            val mdatPos = outLatin.indexOf("mdat")
            assertTrue("Faststart places moov before mdat", moovPos in 1 until mdatPos)
            assertTrue("chpl atom present", outLatin.contains("chpl"))
            assertTrue("UTF-8 chapter 1 title present", outBytes.toString(Charsets.UTF_8).contains("第一章 夜行"))
            assertTrue("UTF-8 chapter 2 title present", outBytes.toString(Charsets.UTF_8).contains("第二章 黎明"))

            // Verify stco chunk offset was patched to point exactly into the relocated mdat payload
            val stcoIdx = outLatin.indexOf("stco")
            val patchedOffset = ByteBuffer.wrap(outBytes, stcoIdx + 12, 4).order(ByteOrder.BIG_ENDIAN).int
            val expectedNewMdatPayloadOffset = (mdatPos - 4) + 8
            assertEquals(expectedNewMdatPayloadOffset, patchedOffset)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun voiceIdResolutionNormalizesCloudKeysAndSingleSegmentUnitMatchesPlanCacheKey() {
        assertEquals(VoicePool.NARRATOR_VOICE_ID, VoicePool.resolveFishVoiceId("sf_narrator_male"))
        assertEquals(VoicePool.NARRATOR_VOICE_ID, VoicePool.resolveFishVoiceId("narrator_male"))
        assertEquals(VoicePool.NARRATOR_VOICE_ID, VoicePool.resolveFishVoiceId("nonexistent_placeholder"))
        assertEquals(VoicePool.voiceIdFor("female_lead_gentle"), VoicePool.resolveFishVoiceId("sf_female_lead_gentle"))
        assertEquals("s2.1-pro-free", FishTtsClient.DEFAULT_MODEL)
        assertEquals("s3-pro-free", FishTtsClient.FALLBACK_MODEL)

        val reg = CharacterRegistry()
        val seg = SegmentIR("s0001", "narration", "narr", "neutral", 0, 5, "风起青萍。", "风起青萍。")
        val ir = ChapterIR(
            bookId = "b_norm",
            chapterIndex = 0,
            chapterTitle = "第一章",
            chapterSha256 = SourceIngest.sha256Hex("风起青萍。".toByteArray()),
            textCpLen = 5,
            segments = listOf(seg),
            coverage = IrCoverage(5, 5, 0, 0, true),
        )
        // Passing legacy Cloud DB PK "sf_narrator_male" must resolve to Qwen narrator voice ID
        val plan = RenderPlanner.buildPlan(ir, reg, narratorVoiceId = "sf_narrator_male")
        val single = RenderPlanner.buildSingleSegmentUnit(seg, reg, narratorVoiceId = "sf_narrator_male")!!
        assertEquals(VoicePool.NARRATOR_VOICE_ID, plan.units.first().voiceId)
        assertEquals(plan.units.first().voiceId, single.voiceId)
        assertEquals(plan.units.first().cacheKey, single.cacheKey)
    }

    @Test
    fun fishTtsClientFallsBackGracefullyOnReferenceNotFound400() = runTest {
        val workDir = Files.createTempDirectory("sondy-tts-ref-fallback").toFile()
        val server = MockWebServer()
        server.start()
        try {
            val realMp3 = File(workDir, "sample.mp3")
            val rawPcm = writeSinePcmFile(File(workDir, "sine.pcm"), 44100 / 2)
            Jump3rMp3Encoder().encodePcmFileToMp3(rawPcm, 44100L / 2, 1.0f, realMp3)
            val mp3Bytes = realMp3.readBytes()

            server.enqueue(MockResponse().setResponseCode(400).setBody("""{"status":400,"message":"Reference not found"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(mp3Bytes)))

            val client = FishTtsClient(
                endpointUrl = server.url("/v1/tts").toString(),
                modelName = FishTtsClient.DEFAULT_MODEL,
                apiKeyProvider = { "test-fish-key" },
                cacheDir = File(workDir, "cache"),
                baseBackoffMs = 10L,
            )
            val unit = RenderUnit(
                unitId = "u0002",
                index = 0,
                segmentIds = listOf("s0002"),
                kind = "dialogue",
                speakerId = "c001",
                voiceId = "6476d92f939b484699e083412138e08e",
                voiceCategory = "male_lead_young",
                emotion = "calm",
                text = "我一直都在等你。",
                ttsText = "[calm] 我一直都在等你。",
                utf8Bytes = 31,
                pauseAfterMs = 300,
                cacheKey = RenderPlanner.computeCacheKey("我一直都在等你。", "calm", "6476d92f939b484699e083412138e08e", null, FishTtsClient.DEFAULT_MODEL),
            )
            val result = client.synthesize(unit)
            assertFalse(result.fromCache)
            assertEquals(2, result.attempts)
            val firstReq = server.takeRequest().body.readUtf8()
            val secondReq = server.takeRequest().body.readUtf8()
            assertTrue(firstReq.contains("6476d92f939b484699e083412138e08e"))
            assertTrue(secondReq.contains("5c353fdb312f4888836a9a5680099ef0"))
        } finally {
            server.shutdown()
            workDir.deleteRecursively()
        }
    }

    private fun writeSinePcmFile(file: File, sampleCount: Int): File {
        val buf = ByteBuffer.allocate(sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount) {
            val v = (sin(2.0 * PI * 440.0 * i / 44100.0) * 12000.0).toInt().toShort()
            buf.putShort(v)
        }
        file.writeBytes(buf.array())
        return file
    }
}
