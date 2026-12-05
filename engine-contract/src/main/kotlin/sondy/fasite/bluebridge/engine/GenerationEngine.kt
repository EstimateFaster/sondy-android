package sondy.fasite.bluebridge.engine

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@JvmInline
@Serializable
value class TaskId(val value: String)

@JvmInline
@Serializable
value class ChapterId(val value: String)

@Serializable
enum class EngineType {
    DISABLED,
    MOCK,
    FUTURE_REAL,
}

@Serializable
enum class NarrationMode {
    MULTI_ROLE,
    SINGLE_NARRATOR,
}

@Serializable
enum class GenerationStage(val stepIndex: Int, val displayLabel: String) {
    ANALYZE_TEXT(0, "分析文本"),
    ASSIGN_ROLES(1, "分配角色"),
    SYNTHESIZE_AUDIO(2, "合成语音"),
    MERGE_CHAPTER(3, "合并章节"),
}

@Serializable
enum class TaskState {
    QUEUED,
    RUNNING,
    PAUSED,
    WAITING_QUOTA,
    WAITING_NETWORK,
    WAITING_ENTITLEMENT,
    FAILED,
    COMPLETED,
    CANCELLED,
    ;

    fun isTerminal(): Boolean = this == COMPLETED || this == CANCELLED

    fun isActiveOrPending(): Boolean =
        this == QUEUED || this == RUNNING || this == PAUSED ||
            this == WAITING_QUOTA || this == WAITING_NETWORK || this == WAITING_ENTITLEMENT
}

@Serializable
data class ModelProfileRef(
    val profileId: String,
    val isBuiltin: Boolean,
    val displayName: String,
)

/**
 * Engine request contract. Contains only local identifiers and non-secret profile references.
 * Never carries cloud file IDs or raw API keys.
 */
@Serializable
data class GenerationRequest(
    val bookId: String,
    val ownerId: String,
    val chapterIds: List<ChapterId>,
    val narrationMode: NarrationMode,
    val llmProfileRef: ModelProfileRef,
    val ttsProfileRef: ModelProfileRef,
    val voicePolicyRef: String,
    val configRevision: Int,
) {
    init {
        require(bookId.isNotBlank()) { "bookId must not be blank" }
        require(ownerId.isNotBlank()) { "ownerId must not be blank" }
        require(chapterIds.isNotEmpty()) { "chapterIds must not be empty" }
        require(chapterIds.size == chapterIds.toSet().size) { "chapterIds must be unique" }
    }

    val usesBuiltinQuota: Boolean
        get() = llmProfileRef.isBuiltin || ttsProfileRef.isBuiltin
}

/**
 * Persistent-backed task snapshot.
 * progressFraction is derived strictly from completed work and nullable when indeterminate.
 */
@Serializable
data class GenerationSnapshot(
    val taskId: TaskId,
    val bookId: String,
    val ownerId: String,
    val taskState: TaskState,
    val completedChapters: Int,
    val totalChapters: Int,
    val currentChapterId: ChapterId? = null,
    val stage: GenerationStage? = null,
    val progressFraction: Float? = null,
    val blockedWindows: List<String> = emptyList(),
    val nextRecoveryAt: String? = null,
    val eligibleAt: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val engineType: EngineType,
    val updatedAt: Long,
) {
    val isManualResumeRequired: Boolean
        get() = taskState == TaskState.PAUSED ||
            taskState == TaskState.WAITING_QUOTA ||
            taskState == TaskState.WAITING_ENTITLEMENT
}

interface GenerationEngine {
    val engineType: EngineType
    val isAvailable: Boolean

    suspend fun enqueue(request: GenerationRequest): TaskId
    fun observe(taskId: TaskId): Flow<GenerationSnapshot?>
    fun observeAll(): Flow<List<GenerationSnapshot>>
    suspend fun pause(taskId: TaskId)
    suspend fun resume(taskId: TaskId)
    suspend fun retryFailedChapter(taskId: TaskId, chapterId: ChapterId)
    suspend fun cancel(taskId: TaskId)
}

class GenerationDisabledException(
    message: String = "有声书核心生成引擎暂未开放，当前版本仅提供本地书库、播放与账户服务。",
) : IllegalStateException(message)

class OverlappingChapterTaskException(
    val bookId: String,
    val overlappingChapterIds: Set<ChapterId>,
) : IllegalStateException("该作品已有进行中的重叠章节任务，不能同时覆盖写入。")
