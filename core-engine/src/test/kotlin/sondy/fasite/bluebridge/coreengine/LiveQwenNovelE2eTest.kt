package sondy.fasite.bluebridge.coreengine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * Real end-to-end Kotlin engine test against live Alibaba Cloud Model Studio (`qwen-audio-3.0-tts-flash`).
 *
 * Automatically skipped in CI when `DASHSCOPE_API_KEY` is not provided.
 * Never embeds or logs any secret key.
 */
class LiveQwenNovelE2eTest {

    private val novelChapter1 = """
        第一章 夜雨青岚

        夜色如墨，山风卷着细雨掠过青石台阶。檐角铜铃在寒风中轻轻摇晃，发出清脆而孤寂的声响。
        沈清风按住腰间长剑，缓步走入空旷的偏殿，目光冷静地扫过四周。
        “师父，青岚峰外的阵法已经松动，今夜恐怕会有不速之客。”
        殿内烛火微微一颤，玄冥长老缓缓睁开双眼，眉头紧锁，语气里透着几分焦急：
        “清风，你立刻去后山藏书阁，把那卷残图取出来！若是落入魔教之手，后果不堪设想！”
        暗影之中，一道清冷的身影悄然现身，苏晚晴压低声音，几乎像在耳畔低语：
        “嘘，别出声，屋顶上已经来了三个人，呼吸声很沉。”
        话音未落，殿门轰然震开！黑袍男子魏无忌踏雨而入，冷笑一声，怒喝道：
        “老东西，交出残图，今日我还可以留你们青岚宗一个全尸！”
        沈清风长剑出鞘，剑光如霜，沉声道：
        “魏无忌，想要残图，先过我这一关！”
        刹那间剑气纵横，雨幕被无形气浪撕开一道雪亮的裂口，一场恶战就此爆发。
    """.trimIndent()

    private val novelChapter2 = """
        第二章 剑出无悔

        雨势越发急促，青石地面溅起层层水花。沈清风与魏无忌交手十余合，剑光与掌风在廊下激烈碰撞。
        苏晚晴眸光一凝，轻声提醒道：
        “清风小心，他的左手袖中藏着毒针！”
        魏无忌闻言大笑，神色张狂：
        “小丫头眼力倒是不错，可惜已经太晚了！”
        沈清风不退反进，长剑划出一道凌厉的弧线，将袭来的寒芒尽数震落，微笑道：
        “雕虫小技，也敢在青岚峰班门弄斧？”
        风停雨歇之时，东方天际已泛起一抹微白，青岚峰迎来了新的黎明。
    """.trimIndent()

    @Test
    fun realMultiChapterNovelEndToEndThroughKotlinEngine() = runBlocking {
        val permanentKey = System.getenv("DASHSCOPE_API_KEY")?.trim().orEmpty()
        if (permanentKey.isBlank()) {
            // Skip cleanly in secret-free CI environments
            return@runBlocking
        }

        val outRoot = System.getenv("SONDY_E2E_OUT_DIR")?.takeIf { it.isNotBlank() }?.let(::File)
            ?: Files.createTempDirectory("sondy-live-qwen-e2e-").toFile()
        outRoot.mkdirs()
        val cacheDir = File(outRoot, "tts_cache").apply { mkdirs() }
        val workDir = File(outRoot, "work").apply { mkdirs() }

        // 1. Mint real short-term st-... token from DashScope (same flow as Sondy Cloud)
        val shortTermToken = mintShortTermToken(permanentKey)
        assertTrue("Expected st- short-term token", shortTermToken.startsWith("st-"))

        // 2. Run actual Kotlin Segmenter + CharacterRegistry + ProtocolV1 across 2 chapters
        val registry = CharacterRegistry()
        val ch1Segments = Segmenter.segmentChapter(novelChapter1)
        val ch2Segments = Segmenter.segmentChapter(novelChapter2)
        assertTrue(ch1Segments.size >= 10)
        assertTrue(ch2Segments.size >= 6)

        // Build realistic sparse annotations matching DeepSeek PROTOCOL_V1 output for Chapter 1
        val ch1Ir = buildAnnotatedIr(
            bookId = "book_e2e_qinglan",
            chapterIndex = 0,
            chapterTitle = "第一章 夜雨青岚",
            chapterText = novelChapter1,
            segments = ch1Segments,
            registry = registry,
            annotations = mapOf(
                "师父，青岚峰外的阵法已经松动，今夜恐怕会有不速之客。" to Triple("沈清风", "male_lead_steady", "calm"),
                "清风，你立刻去后山藏书阁，把那卷残图取出来！若是落入魔教之手，后果不堪设想！" to Triple("玄冥长老", "male_elder", "anxious"),
                "嘘，别出声，屋顶上已经来了三个人，呼吸声很沉。" to Triple("苏晚晴", "female_lead_cool", "whispering"),
                "老东西，交出残图，今日我还可以留你们青岚宗一个全尸！" to Triple("魏无忌", "male_villain_scheming", "angry"),
                "魏无忌，想要残图，先过我这一关！" to Triple("沈清风", "male_lead_steady", "serious"),
            ),
        )

        // Chapter 2 reuses the exact same CharacterRegistry (verifying cross-chapter voice locking!)
        val ch2Ir = buildAnnotatedIr(
            bookId = "book_e2e_qinglan",
            chapterIndex = 1,
            chapterTitle = "第二章 剑出无悔",
            chapterText = novelChapter2,
            segments = ch2Segments,
            registry = registry,
            annotations = mapOf(
                "清风小心，他的左手袖中藏着毒针！" to Triple("苏晚晴", "female_lead_cool", "anxious"),
                "小丫头眼力倒是不错，可惜已经太晚了！" to Triple("魏无忌", "male_villain_scheming", "excited"),
                "雕虫小技，也敢在青岚峰班门弄斧？" to Triple("沈清风", "male_lead_steady", "happy"),
            ),
        )

        assertEquals(4, registry.listCharacters().size)

        // 3. Build RenderPlans using actual Kotlin RenderPlanner
        val plan1 = RenderPlanner.buildPlan(ch1Ir, registry, narratorVoiceId = VoicePool.NARRATOR_VOICE_ID)
        val plan2 = RenderPlanner.buildPlan(ch2Ir, registry, narratorVoiceId = VoicePool.NARRATOR_VOICE_ID)
        assertTrue(plan1.units.isNotEmpty())
        assertTrue(plan2.units.isNotEmpty())

        // 4. Synthesize BOTH chapters via actual Kotlin QwenTtsClient + TtsRateLimiter + Semaphore(4)
        val rateLimiter = TtsRateLimiter(
            requestsPerMinute = TtsRateLimiter.DEFAULT_RPM,
            maxBurst = TtsRateLimiter.DEFAULT_BURST,
        )
        val ttsClient = QwenTtsClient(
            endpointUrl = QwenTtsClient.DEFAULT_ENDPOINT,
            modelName = QwenTtsClient.DEFAULT_MODEL,
            apiKeyProvider = { shortTermToken },
            cacheDir = cacheDir,
            rateLimiter = rateLimiter,
        )
        val gate = Semaphore(permits = 4)

        val startedAll = System.currentTimeMillis()
        val ch1Results = plan1.units.map { unit ->
            async(Dispatchers.IO) { gate.withPermit { ttsClient.synthesize(unit) } }
        }.awaitAll()
        val ch2Results = plan2.units.map { unit ->
            async(Dispatchers.IO) { gate.withPermit { ttsClient.synthesize(unit) } }
        }.awaitAll()
        val synthElapsedMs = System.currentTimeMillis() - startedAll

        val totalChars = (ch1Results + ch2Results).sumOf { it.billingChars }
        assertTrue("Expected positive DashScope billingChars", totalChars > 200)
        assertTrue((ch1Results + ch2Results).all { it.audioFile.isFile && it.bytes > 1000 })

        // 5. Verify cache hit on re-synthesis (0 network, 0 billing)
        val cachedHit = ttsClient.synthesize(plan1.units.first())
        assertTrue("Expected verified disk cache hit", cachedHit.fromCache)
        assertEquals(0, cachedHit.billingChars)
        assertEquals(0, cachedHit.attempts)

        // 6. Stitch chapters with actual Kotlin AudioAssembler + Jump3rMp3Encoder
        val ffmpegDecoder = Pcm44100MonoDecoder { file, onChunk -> decodeMp3WithFfmpeg(file, onChunk) }
        val mp3Encoder = Jump3rMp3Encoder()
        val ch1Mp3 = File(outRoot, "chapter_01_kotlin_e2e.mp3")
        val ch2Mp3 = File(outRoot, "chapter_02_kotlin_e2e.mp3")

        val stitched1 = AudioAssembler.stitchChapter(
            unitFiles = ch1Results.map { it.audioFile },
            pausesAfterMs = plan1.units.map { it.pauseAfterMs },
            outputFile = ch1Mp3,
            workDir = workDir,
            decoder = ffmpegDecoder,
            mp3Encoder = mp3Encoder,
            normalizeLoudness = true,
        )
        val stitched2 = AudioAssembler.stitchChapter(
            unitFiles = ch2Results.map { it.audioFile },
            pausesAfterMs = plan2.units.map { it.pauseAfterMs },
            outputFile = ch2Mp3,
            workDir = workDir,
            decoder = ffmpegDecoder,
            mp3Encoder = mp3Encoder,
            normalizeLoudness = true,
        )

        assertTrue("Chapter 1 MP3 must exist and be playable", stitched1.outputFile.length() > 50_000)
        assertTrue("Chapter 2 MP3 must exist and be playable", stitched2.outputFile.length() > 30_000)
        assertTrue("Chapter 1 duration should be > 25s", stitched1.durationMs > 25_000)
        assertTrue("Chapter 2 duration should be > 15s", stitched2.durationMs > 15_000)

        println(
            "LIVE_KOTLIN_E2E_PASS: ch1=${stitched1.durationMs}ms (${stitched1.outputFile.length()}B), " +
                "ch2=${stitched2.durationMs}ms (${stitched2.outputFile.length()}B), " +
                "units=${ch1Results.size + ch2Results.size}, synthWall=${synthElapsedMs}ms, " +
                "billingChars=$totalChars, estCostCNY=${"%.4f".format(totalChars / 10000.0)}",
        )
    }

    private fun buildAnnotatedIr(
        bookId: String,
        chapterIndex: Int,
        chapterTitle: String,
        chapterText: String,
        segments: List<Segment>,
        registry: CharacterRegistry,
        annotations: Map<String, Triple<String, String, String>>,
    ): ChapterIR {
        val irSegments = segments.map { seg ->
            val match = annotations[seg.renderText.trim()]
            if (match != null) {
                val (charName, voiceCat, emotion) = match
                val gender = if (voiceCat.startsWith("female")) "female" else "male"
                val imp = if (voiceCat.contains("lead")) "protagonist" else "supporting"
                val stableId = registry.registerNew(
                    tmpId = null,
                    name = charName,
                    gender = gender,
                    importance = imp,
                    voiceCategory = voiceCat,
                    chapterIndex = chapterIndex,
                )
                SegmentIR(
                    id = seg.id,
                    kind = "dialogue",
                    speakerId = stableId,
                    emotion = emotion,
                    cpStart = seg.cpStart,
                    cpEnd = seg.cpEnd,
                    sourceText = seg.sourceText,
                    renderText = seg.renderText,
                    renderOps = seg.renderOps,
                    chunkId = "ch${chapterIndex + 1}-001",
                    origin = "llm",
                )
            } else {
                SegmentIR(
                    id = seg.id,
                    kind = "narration",
                    speakerId = "narr",
                    emotion = "neutral",
                    cpStart = seg.cpStart,
                    cpEnd = seg.cpEnd,
                    sourceText = seg.sourceText,
                    renderText = seg.renderText,
                    renderOps = seg.renderOps,
                    chunkId = "ch${chapterIndex + 1}-001",
                    origin = "default",
                )
            }
        }
        val cpLen = CharMap.cpLen(chapterText)
        return ChapterIR(
            bookId = bookId,
            chapterIndex = chapterIndex,
            chapterTitle = chapterTitle,
            chapterSha256 = SourceIngest.sha256Hex(chapterText.toByteArray(Charsets.UTF_8)),
            textCpLen = cpLen,
            segments = irSegments,
            coverage = IrCoverage(cpLen, cpLen, 0, 0, true),
            model = "live-e2e-test",
        )
    }

    private fun mintShortTermToken(permanentApiKey: String): String {
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        val req = Request.Builder()
            .url("https://dashscope.aliyuncs.com/api/v1/tokens?expire_in_seconds=600")
            .header("Authorization", "Bearer $permanentApiKey")
            .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            assertEquals("DashScope /api/v1/tokens must succeed", 200, resp.code)
            val body = resp.body?.string().orEmpty()
            val obj = Json.parseToJsonElement(body).jsonObject
            return obj["token"]?.jsonPrimitive?.content.orEmpty()
        }
    }

    private fun decodeMp3WithFfmpeg(file: File, onChunk: (ShortArray, Int) -> Unit): Long {
        val ffmpegBin = listOf("/home/faster/.local/bin/ffmpeg", "/usr/bin/ffmpeg", "ffmpeg")
            .firstOrNull { it == "ffmpeg" || File(it).canExecute() } ?: "ffmpeg"
        val proc = ProcessBuilder(
            ffmpegBin,
            "-v", "error",
            "-i", file.absolutePath,
            "-f", "s16le",
            "-acodec", "pcm_s16le",
            "-ac", "1",
            "-ar", "44100",
            "pipe:1",
        ).start()
        val baos = ByteArrayOutputStream()
        proc.inputStream.copyTo(baos)
        val exit = proc.waitFor()
        assertEquals("ffmpeg decode failed for ${file.name}", 0, exit)
        val raw = baos.toByteArray()
        val samples = ShortArray(raw.size / 2)
        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
        onChunk(samples, samples.size)
        return samples.size.toLong()
    }
}
