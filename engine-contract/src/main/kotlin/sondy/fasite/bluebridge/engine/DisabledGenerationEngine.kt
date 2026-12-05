package sondy.fasite.bluebridge.engine

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Strict transition rules for the Sondy generation state machine.
 */
object GenerationStateMachine {

    fun canPause(state: TaskState): Boolean =
        state == TaskState.QUEUED ||
            state == TaskState.RUNNING ||
            state == TaskState.WAITING_QUOTA ||
            state == TaskState.WAITING_NETWORK

    fun canResume(state: TaskState): Boolean =
        state == TaskState.PAUSED ||
            state == TaskState.WAITING_QUOTA ||
            state == TaskState.WAITING_ENTITLEMENT

    fun canRetryFailedChapter(state: TaskState): Boolean =
        state == TaskState.FAILED

    fun canCancel(state: TaskState): Boolean =
        !state.isTerminal()

    /**
     * Quota recovery NEVER auto-resumes a waiting task; the user must explicitly invoke resume().
     * Similarly, background network recovery NEVER overrides a manual PAUSED state.
     */
    fun onNetworkRestored(current: TaskState): TaskState = when (current) {
        TaskState.WAITING_NETWORK -> TaskState.RUNNING
        else -> current
    }

    fun onQuotaRecovered(current: TaskState): TaskState = current

    fun validateNoChapterOverlap(
        bookId: String,
        requestedChapters: Collection<ChapterId>,
        activeBookChapterIds: Set<ChapterId>,
    ) {
        val overlap = requestedChapters.toSet().intersect(activeBookChapterIds)
        if (overlap.isNotEmpty()) {
            throw OverlappingChapterTaskException(bookId, overlap)
        }
    }
}

/**
 * Default production/release engine implementation.
 * Real LLM/TTS/FFmpeg generation is intentionally disabled in Foundation (F05-F06).
 */
class DisabledGenerationEngine : GenerationEngine {
    override val engineType: EngineType = EngineType.DISABLED
    override val isAvailable: Boolean = false

    override suspend fun enqueue(request: GenerationRequest): TaskId {
        throw GenerationDisabledException()
    }

    override fun observe(taskId: TaskId): Flow<GenerationSnapshot?> = flowOf(null)

    override fun observeAll(): Flow<List<GenerationSnapshot>> = flowOf(emptyList())

    override suspend fun pause(taskId: TaskId) = Unit

    override suspend fun resume(taskId: TaskId) = Unit

    override suspend fun retryFailedChapter(taskId: TaskId, chapterId: ChapterId) {
        throw GenerationDisabledException()
    }

    override suspend fun cancel(taskId: TaskId) = Unit
}
