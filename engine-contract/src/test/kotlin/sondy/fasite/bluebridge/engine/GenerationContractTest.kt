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
            ownerId = "local",
            chapterIds = chapters.map { ChapterId(it) },
            narrationMode = NarrationMode.MULTI_ROLE,
            llmProfileRef = ModelProfileRef("llm-deepseek", displayName = "DeepSeek"),
            ttsProfileRef = ModelProfileRef("tts-qwen", displayName = "阿里云百炼千问"),
            voicePolicyRef = "builtin_qwen_default",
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
    fun networkRecoveryNeverOverridesManualPause() {
        assertEquals(TaskState.PAUSED, GenerationStateMachine.onNetworkRestored(TaskState.PAUSED))
        assertEquals(TaskState.RUNNING, GenerationStateMachine.onNetworkRestored(TaskState.WAITING_NETWORK))
        assertTrue(GenerationStateMachine.canResume(TaskState.PAUSED))
        assertTrue(GenerationStateMachine.canResume(TaskState.WAITING_NETWORK))
        assertTrue(GenerationStateMachine.canPause(TaskState.RUNNING))
        assertFalse(GenerationStateMachine.canRetryFailedChapter(TaskState.PAUSED))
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
}
