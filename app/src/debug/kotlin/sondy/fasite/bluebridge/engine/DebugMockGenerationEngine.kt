package sondy.fasite.bluebridge.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import sondy.fasite.bluebridge.data.db.RoleBindingEntity
import sondy.fasite.bluebridge.data.db.SondyDatabase
import sondy.fasite.bluebridge.data.db.TaskEntity
import sondy.fasite.bluebridge.data.storage.LocalStorageManager
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Debug-only isolated mock generation engine.
 * - Explicitly tags every task and generated chapter as EngineType.MOCK
 * - Persists all transitions into Room (tasks & chapters)
 * - Never calls paid upstream LLM/TTS or Cloud quota endpoints
 * - Strictly excluded from release builds via Android debug sourceSet
 */
class DebugMockGenerationEngine(
    private val database: SondyDatabase,
    private val storage: LocalStorageManager,
) : GenerationEngine {

    override val engineType: EngineType = EngineType.MOCK
    override val isAvailable: Boolean = true

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runningJobs = ConcurrentHashMap<String, Job>()
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun enqueue(request: GenerationRequest): TaskId {
        val activeTasks = database.taskDao().getActiveTasksForBook(request.bookId)
        val activeChapters = activeTasks.flatMap { task ->
            runCatching { json.decodeFromString<List<String>>(task.chapterIdsJson) }.getOrDefault(emptyList())
        }.map { ChapterId(it) }.toSet()
        GenerationStateMachine.validateNoChapterOverlap(request.bookId, request.chapterIds, activeChapters)

        val now = System.currentTimeMillis()
        val taskId = TaskId("mock_task_" + UUID.randomUUID().toString().replace("-", "").take(12))
        val entity = TaskEntity(
            taskId = taskId.value,
            bookId = request.bookId,
            ownerId = request.ownerId,
            engineType = EngineType.MOCK.name,
            taskState = TaskState.QUEUED.name,
            completedChapters = 0,
            totalChapters = request.chapterIds.size,
            currentChapterId = request.chapterIds.first().value,
            stage = GenerationStage.ANALYZE_TEXT.name,
            progressFraction = 0f,
            chapterIdsJson = json.encodeToString(request.chapterIds.map { it.value }),
            llmProfileName = request.llmProfileRef.displayName,
            ttsProfileName = request.ttsProfileRef.displayName,
            usesBuiltinQuota = request.usesBuiltinQuota,
            createdAt = now,
            updatedAt = now,
        )
        database.taskDao().upsertTask(entity)
        startWorker(taskId.value)
        return taskId
    }

    override fun observe(taskId: TaskId): Flow<GenerationSnapshot?> =
        database.taskDao().observeTask(taskId.value).map { it?.toSnapshot(json) }

    override fun observeAll(): Flow<List<GenerationSnapshot>> =
        database.taskDao().observeTasks("").map { emptyList() }

    fun observeAllForOwner(ownerId: String): Flow<List<GenerationSnapshot>> =
        database.taskDao().observeTasks(ownerId).map { list -> list.map { it.toSnapshot(json) } }

    override suspend fun pause(taskId: TaskId) {
        runningJobs.remove(taskId.value)?.cancel()
        val current = database.taskDao().getTask(taskId.value) ?: return
        val state = runCatching { TaskState.valueOf(current.taskState) }.getOrDefault(TaskState.PAUSED)
        if (GenerationStateMachine.canPause(state)) {
            database.taskDao().upsertTask(
                current.copy(taskState = TaskState.PAUSED.name, updatedAt = System.currentTimeMillis()),
            )
        }
    }

    override suspend fun resume(taskId: TaskId) {
        val current = database.taskDao().getTask(taskId.value) ?: return
        val state = runCatching { TaskState.valueOf(current.taskState) }.getOrDefault(TaskState.PAUSED)
        if (GenerationStateMachine.canResume(state)) {
            database.taskDao().upsertTask(
                current.copy(
                    taskState = TaskState.RUNNING.name,
                    blockedWindowsJson = "[]",
                    errorCode = null,
                    errorMessage = null,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            startWorker(taskId.value)
        }
    }

    override suspend fun retryFailedChapter(taskId: TaskId, chapterId: ChapterId) {
        val current = database.taskDao().getTask(taskId.value) ?: return
        database.chapterDao().updateChapterStatus(
            chapterId = chapterId.value,
            state = "PENDING",
            progress = 0,
            audioPath = null,
            durationMs = 0L,
            engineType = EngineType.MOCK.name,
            errorMessage = null,
        )
        database.taskDao().upsertTask(
            current.copy(
                taskState = TaskState.RUNNING.name,
                currentChapterId = chapterId.value,
                errorCode = null,
                errorMessage = null,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        startWorker(taskId.value)
    }

    override suspend fun cancel(taskId: TaskId) {
        runningJobs.remove(taskId.value)?.cancel()
        val current = database.taskDao().getTask(taskId.value) ?: return
        database.taskDao().upsertTask(
            current.copy(taskState = TaskState.CANCELLED.name, updatedAt = System.currentTimeMillis()),
        )
    }

    suspend fun simulateWaitingQuota(taskId: TaskId, blockedWindows: List<String>, nextRecoveryAt: String?) {
        runningJobs.remove(taskId.value)?.cancel()
        val current = database.taskDao().getTask(taskId.value) ?: return
        database.taskDao().upsertTask(
            current.copy(
                taskState = TaskState.WAITING_QUOTA.name,
                blockedWindowsJson = json.encodeToString(blockedWindows),
                nextRecoveryAt = nextRecoveryAt,
                eligibleAt = nextRecoveryAt,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun simulateChapterFailure(taskId: TaskId, reason: String = "调试模拟单章合成失败") {
        runningJobs.remove(taskId.value)?.cancel()
        val current = database.taskDao().getTask(taskId.value) ?: return
        val chapId = current.currentChapterId ?: return
        database.chapterDao().updateChapterStatus(
            chapterId = chapId,
            state = "FAILED",
            progress = 0,
            audioPath = null,
            durationMs = 0L,
            engineType = EngineType.MOCK.name,
            errorMessage = reason,
        )
        database.taskDao().upsertTask(
            current.copy(
                taskState = TaskState.FAILED.name,
                errorCode = "MOCK_CHAPTER_ERROR",
                errorMessage = reason,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private fun startWorker(taskId: String) {
        runningJobs.remove(taskId)?.cancel()
        runningJobs[taskId] = scope.launch {
            val task = database.taskDao().getTask(taskId) ?: return@launch
            val chapterIds = runCatching { json.decodeFromString<List<String>>(task.chapterIdsJson) }
                .getOrDefault(emptyList())
            if (chapterIds.isEmpty()) return@launch

            database.taskDao().upsertTask(
                task.copy(taskState = TaskState.RUNNING.name, updatedAt = System.currentTimeMillis()),
            )

            // Seed debug role bindings once chapter analysis finishes
            val existingRoles = database.roleBindingDao()
            existingRoles.upsertRoles(
                listOf(
                    RoleBindingEntity("${task.bookId}_r1", task.bookId, "林晚", 28, "mock_v1", "青岚", "女声 · 中低音"),
                    RoleBindingEntity("${task.bookId}_r2", task.bookId, "陈默", 19, "mock_v2", "暮川", "男声 · 低音"),
                ),
            )

            for ((idx, chapId) in chapterIds.withIndex()) {
                val freshTask = database.taskDao().getTask(taskId) ?: return@launch
                if (freshTask.taskState != TaskState.RUNNING.name) return@launch
                val ch = database.chapterDao().getChapter(chapId) ?: continue
                if (ch.state == "DONE" && storage.isPlayableAudioFile(ch.audioPath)) continue

                for (stage in GenerationStage.entries) {
                    val check = database.taskDao().getTask(taskId) ?: return@launch
                    if (check.taskState != TaskState.RUNNING.name) return@launch

                    val stepPct = ((stage.stepIndex + 1) * 25).coerceAtMost(95)
                    database.chapterDao().updateChapterStatus(
                        chapterId = chapId,
                        state = "GENERATING",
                        progress = stepPct,
                        audioPath = null,
                        durationMs = 0L,
                        engineType = EngineType.MOCK.name,
                        errorMessage = null,
                    )
                    val overall = (idx.toFloat() + (stage.stepIndex + 1) / 4f) / chapterIds.size.toFloat()
                    database.taskDao().upsertTask(
                        check.copy(
                            currentChapterId = chapId,
                            stage = stage.name,
                            progressFraction = overall.coerceIn(0f, 0.99f),
                            updatedAt = System.currentTimeMillis(),
                        ),
                    )
                    delay(450)
                }

                val (wavFile, durationMs) = DebugTestAudioGenerator.generateChapterTestWav(
                    storage = storage,
                    ownerId = task.ownerId,
                    bookId = task.bookId,
                    chapterId = chapId,
                    chapterIndex = ch.orderIndex,
                )
                database.chapterDao().updateChapterStatus(
                    chapterId = chapId,
                    state = "DONE",
                    progress = 100,
                    audioPath = wavFile.absolutePath,
                    durationMs = durationMs,
                    engineType = EngineType.MOCK.name,
                    errorMessage = null,
                )
                val updatedTask = database.taskDao().getTask(taskId) ?: return@launch
                val doneCount = database.chapterDao().getChaptersSync(task.bookId)
                    .count { it.chapterId in chapterIds && it.state == "DONE" }
                val isDone = doneCount >= chapterIds.size
                database.taskDao().upsertTask(
                    updatedTask.copy(
                        completedChapters = doneCount,
                        taskState = if (isDone) TaskState.COMPLETED.name else TaskState.RUNNING.name,
                        stage = GenerationStage.MERGE_CHAPTER.name,
                        progressFraction = doneCount.toFloat() / chapterIds.size.toFloat(),
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
            runningJobs.remove(taskId)
        }
    }
}

private fun TaskEntity.toSnapshot(json: Json): GenerationSnapshot = GenerationSnapshot(
    taskId = TaskId(taskId),
    bookId = bookId,
    ownerId = ownerId,
    taskState = runCatching { TaskState.valueOf(taskState) }.getOrDefault(TaskState.PAUSED),
    completedChapters = completedChapters,
    totalChapters = totalChapters,
    currentChapterId = currentChapterId?.let { ChapterId(it) },
    stage = stage?.let { runCatching { GenerationStage.valueOf(it) }.getOrNull() },
    progressFraction = progressFraction,
    blockedWindows = runCatching { json.decodeFromString<List<String>>(blockedWindowsJson) }.getOrDefault(emptyList()),
    nextRecoveryAt = nextRecoveryAt,
    eligibleAt = eligibleAt,
    errorCode = errorCode,
    errorMessage = errorMessage,
    engineType = runCatching { EngineType.valueOf(engineType) }.getOrDefault(EngineType.MOCK),
    updatedAt = updatedAt,
)
