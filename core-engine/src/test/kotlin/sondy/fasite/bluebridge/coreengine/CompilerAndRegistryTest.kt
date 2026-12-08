package sondy.fasite.bluebridge.coreengine

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompilerAndRegistryTest {

    @Test
    fun registryLocksVoicesEnforcesProtagonistDistinctnessAndSupportsMergeAndManualOverride() {
        val reg = CharacterRegistry()
        val c1 = reg.registerNew("t001", "林尘", "male", "protagonist", "male_lead_serious", listOf("小尘"), chapterIndex = 0)
        val c2 = reg.registerNew("t002", "陆寒", "male", "protagonist", "male_lead_serious", emptyList(), chapterIndex = 0)
        assertEquals("c001", c1)
        assertEquals("c002", c2)

        val r1 = reg.get(c1)!!
        val r2 = reg.get(c2)!!
        assertNotEquals("Protagonists must receive distinct voices", r1.providerVoiceId, r2.providerVoiceId)

        // Idempotent re-registration preserves locked voice
        val c1Again = reg.registerNew("t003", "林尘", "male", "protagonist", "male_villain", listOf("尘哥"), chapterIndex = 1)
        assertEquals(c1, c1Again)
        assertEquals(r1.providerVoiceId, reg.get(c1)!!.providerVoiceId)
        assertTrue("尘哥" in reg.get(c1)!!.aliases)

        // Explicit alias_of merges and creates redirect
        val mergedInto = reg.registerNew("t004", "黑衣剑客", "male", "supporting", "male_assassin", emptyList(), aliasOf = c1, chapterIndex = 2)
        assertEquals(c1, mergedInto)
        assertEquals(c1, reg.resolve("黑衣剑客"))

        // Manual override has highest priority (legacy category auto-canonicalizes to Qwen category)
        val overridden = reg.bindVoice(c1, "male_gentle_young")
        assertTrue(overridden.manualOverride)
        assertEquals("male_support_gentle", reg.get(c1)!!.voiceCategory)
        // Subsequent LLM re-register must NOT overwrite manual override
        reg.registerNew("t005", "林尘", "male", "protagonist", "male_lead_warm", emptyList(), chapterIndex = 3)
        assertEquals("male_support_gentle", reg.get(c1)!!.voiceCategory)

        // Prompt block strictly respects budget
        val block = reg.promptBlock(budgetChars = 80, recentIds = listOf(c2), chunkText = "林尘拔剑")
        assertTrue(block.length <= 80)
        assertTrue(block.contains("林尘"))
    }

    @Test
    fun compilerRepairsInvalidFirstPassAndSplitsWhenNeededAndNeverSilentlyDowngrades() = runTest {
        val text = "张三推开门。\n“你来了？”\n李四点头道：\n“我来了。”"
        val segments = Segmenter.segmentChapter(text)
        val dialogueIds = segments.filter { it.preKind == "dialogue" }.map { it.id.removePrefix("s").toInt() }
        assertEquals(2, dialogueIds.size)

        // 1. Repair attempt 2 succeeds after bad attempt 1
        var callCount = 0
        val repairClient = object : LlmAnnotationClient {
            override suspend fun chat(systemPrompt: String, userPrompt: String, maxTokens: Int, temperature: Double): LlmChatResponse {
                callCount++
                val body = if (callCount == 1) {
                    "BAD GARBAGE WITHOUT HEADER"
                } else {
                    """
                    @V1
                    @NEW t001|张三|male|protagonist|male_lead_serious|-
                    @NEW t002|李四|female|protagonist|female_lead_warm|-
                    ${dialogueIds[0]}|t001|surprised
                    ${dialogueIds[1]}|t002|calm
                    @END ck001
                    """.trimIndent()
                }
                return LlmChatResponse(body, "stop", LlmUsage(100, 20, 40), "deepseek-flash", "req-$callCount", 50, 1)
            }
        }
        val reg = CharacterRegistry()
        val ir = ChapterCompiler(repairClient).compileChapter(
            bookId = "b1",
            bookTitle = "测试小说",
            chapterIndex = 0,
            chapterTitle = "第一章",
            chapterText = text,
            registry = reg,
        )
        assertEquals(2, callCount)
        assertTrue(ir.coverage.exactVerbatimMatch)
        assertEquals(0, ir.coverage.gaps)
        assertEquals(0, ir.coverage.overlaps)
        assertTrue(ir.chunkStats.first().repaired)
        assertEquals(2, ir.segments.count { it.kind == "dialogue" })

        // 2. Persistent invalid output throws ChapterCompileException (NEVER silent all-narration!)
        val alwaysBadClient = object : LlmAnnotationClient {
            override suspend fun chat(systemPrompt: String, userPrompt: String, maxTokens: Int, temperature: Double): LlmChatResponse =
                LlmChatResponse("NOT PROTOCOL", "stop", LlmUsage(10, 0, 5), "deepseek-flash", "bad", 10, 1)
        }
        var failedExplicitly = false
        try {
            ChapterCompiler(alwaysBadClient, ChapterCompileConfig(maxSplitDepth = 1)).compileChapter(
                bookId = "b1",
                bookTitle = "测试小说",
                chapterIndex = 0,
                chapterTitle = "第一章",
                chapterText = text,
                registry = CharacterRegistry(),
            )
        } catch (_: ChapterCompileException) {
            failedExplicitly = true
        }
        assertTrue("Compiler must fail explicitly instead of silently downgrading", failedExplicitly)
    }
}
