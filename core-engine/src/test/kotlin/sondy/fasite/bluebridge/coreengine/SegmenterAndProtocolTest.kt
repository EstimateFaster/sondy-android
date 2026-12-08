package sondy.fasite.bluebridge.coreengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmenterAndProtocolTest {

    @Test
    fun segmenterIsLosslessAcrossQuotesEmojisAndNonstandardSpacing() {
        val chapter = buildString {
            append("夜色如墨，张三推开木门。\n")
            append("他低声说道：“😀今晚风很大，我们走吧。”\n")
            append("李四皱眉道：你确定要现在出发？\n")
            append("「当然确定。」张三头也不回。\n")
            append("林间传来一阵脚步声   谁在那里   快出来\n")
            append("   \n")
            append("最后一句话。")
        }
        val segments = Segmenter.segmentChapter(chapter)
        val check = Segmenter.validatePartition(chapter, segments)
        assertTrue(check.errors.joinToString(), check.ok)
        assertEquals(0, check.gaps)
        assertEquals(0, check.overlaps)
        assertTrue(check.exactVerbatim)
        assertEquals(chapter, segments.joinToString("") { it.sourceText })

        // Verify dialogue quote stripping
        val dialogueSegs = segments.filter { it.preKind == "dialogue" }
        assertTrue(dialogueSegs.size >= 2)
        assertTrue(dialogueSegs.any { it.renderText == "😀今晚风很大，我们走吧。" })
        assertTrue(dialogueSegs.any { it.renderText == "当然确定。" })

        // Verify chunking on paragraph boundaries covers all core segments exactly once
        val chunks = Segmenter.makeChunks(segments, coreChars = 40, contextChars = 20)
        assertTrue(chunks.size >= 2)
        val allCoreIds = chunks.flatMap { it.coreSegments.map { s -> s.id } }
        assertEquals(segments.map { it.id }, allCoreIds)
    }

    @Test
    fun protocolV1DialogueWinsOverNoAndRejectsDuplicatesAndTruncation() {
        val coreIds = listOf("s0001", "s0002", "s0003", "s0004")

        // Dialogue + @NO on same id -> dialogue wins + warning (still ok!)
        val conflictOutput = """
            @V1
            @NEW t001|张三|male|protagonist|male_lead_serious|老张
            2|t001|serious
            @NO 2,3
            4|n|calm
            @END ck001
        """.trimIndent()
        val parsed = ProtocolV1.parseAndValidate(
            rawOutput = conflictOutput,
            expectedChunkId = "ck001",
            coreSegmentIds = coreIds,
            knownStableIds = emptySet(),
        )
        assertTrue(parsed.errors.joinToString(), parsed.ok)
        assertEquals(1, parsed.warnings.size)
        assertTrue("s0002" in parsed.dialogueAnnotations)
        assertFalse("s0002" in parsed.noDialogueIds)
        assertTrue("s0003" in parsed.noDialogueIds)
        assertEquals("narr", parsed.dialogueAnnotations["s0004"]?.speakerToken)

        // Duplicate dialogue annotation -> fatal error
        val dupOutput = """
            @V1
            @NEW t001|张三|male|protagonist|male_lead_serious|-
            2|t001|neutral
            2|t001|angry
            @END ck001
        """.trimIndent()
        val dupParsed = ProtocolV1.parseAndValidate(dupOutput, "ck001", coreIds, emptySet())
        assertFalse(dupParsed.ok)
        assertTrue(dupParsed.errors.any { it.contains("duplicate") })

        // Truncated output -> fatal error
        val truncParsed = ProtocolV1.parseAndValidate(conflictOutput, "ck001", coreIds, emptySet(), finishReason = "length")
        assertFalse(truncParsed.ok)
        assertTrue(truncParsed.errors.any { it.contains("truncated") })
    }

    @Test
    fun voicePoolHasExact54QwenCategoriesAndFallbackMapping() {
        assertEquals(54, VoicePool.ALL.size)
        assertEquals(53, VoicePool.CHARACTER_CATEGORIES.size)
        assertEquals("qwen-audio-3.0-tts-flash-longlangjiluan", VoicePool.NARRATOR_VOICE_ID)
        assertEquals(54, VoicePool.ALL.map { it.voiceId }.toSet().size)
        assertTrue(VoicePool.isValidCategory("male_brother")) // legacy Story Forge category maps cleanly
        assertTrue(VoicePool.isValidCategory(VoicePool.fallbackCategory("female", "protagonist")))
        assertTrue(VoicePool.isValidCategory(VoicePool.fallbackCategory("male", "minor")))
    }
}
