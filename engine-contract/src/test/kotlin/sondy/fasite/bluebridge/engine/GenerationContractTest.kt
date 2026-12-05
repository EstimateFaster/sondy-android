package sondy.fasite.bluebridge.engine

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationContractTest {

    private fun sampleRequest(chapters: List<String> = listOf("ch-1", "ch-2")): GenerationRequest =
        GenerationRequest(
            bookId = "book-1",
            ownerId = "user-1",
            chapterIds = chapters.map { ChapterId(it) },
            narrationMode = NarrationMode.MULTI_ROLE,
            llmProfileRef = ModelProfileRef("builtin-llm", isBuiltin = true, displayName = "DeepSeek"),
            ttsProfileRef = ModelProfileRef("builtin-tts", isBuiltin = true, displayName = "Fish Audio"),
            voicePolicyRef = "auto_match",
            configRevision = 1,
        )

    @Test
    fun disabledEngineRejectsEnqueueAndEmitsEmpty() = runTest {
        val engine = DisabledGenerationEngine()
        assertEquals(EngineType.DISABLED, engine.engineType)
        assertFalse(engine.isAvailable)
        assertTrue(engine.observeAll().first().isEmpty())
        assertNull(engine.observe(TaskId("t-1")).first())

        val result = runCatching { engine.enqueue(sampleRequest()) }
        assertTrue(result.exceptionOrNull() is GenerationDisabledException)
    }

    @Test
    fun quotaRecoveryNeverAutoResumesAndNetworkNeverOverridesManualPause() {
        assertEquals(TaskState.WAITING_QUOTA, GenerationStateMachine.onQuotaRecovered(TaskState.WAITING_QUOTA))
        assertEquals(TaskState.PAUSED, GenerationStateMachine.onNetworkRestored(TaskState.PAUSED))
        assertEquals(TaskState.RUNNING, GenerationStateMachine.onNetworkRestored(TaskState.WAITING_NETWORK))
        assertTrue(GenerationStateMachine.canResume(TaskState.WAITING_QUOTA))
        assertTrue(GenerationStateMachine.canPause(TaskState.WAITING_QUOTA))
        assertFalse(GenerationStateMachine.canRetryFailedChapter(TaskState.WAITING_QUOTA))
        assertTrue(GenerationStateMachine.canRetryFailedChapter(TaskState.FAILED))
    }

    @Test(expected = OverlappingChapterTaskException::class)
    fun overlappingChapterTasksAreRejected() {
        GenerationStateMachine.validateNoChapterOverlap(
            bookId = "book-1",
            requestedChapters = listOf(ChapterId("ch-2"), ChapterId("ch-3")),
            activeBookChapterIds = setOf(ChapterId("ch-1"), ChapterId("ch-2")),
        )
    }

    @Test
    fun usesBuiltinQuotaReflectsProfileCombination() {
        val allBuiltin = sampleRequest()
        assertTrue(allBuiltin.usesBuiltinQuota)

        val allCustom = allBuiltin.copy(
            llmProfileRef = ModelProfileRef("custom-llm", isBuiltin = false, displayName = "Local"),
            ttsProfileRef = ModelProfileRef("custom-tts", isBuiltin = false, displayName = "Fish Custom"),
        )
        assertFalse(allCustom.usesBuiltinQuota)
    }
}
