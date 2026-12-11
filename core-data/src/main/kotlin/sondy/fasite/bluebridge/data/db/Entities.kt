package sondy.fasite.bluebridge.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "books",
    indices = [Index(value = ["ownerId", "updatedAt"])],
)
data class BookEntity(
    @PrimaryKey val bookId: String,
    val ownerId: String,
    val title: String,
    val author: String = "",
    val sourcePath: String,
    val sourceSha256: String,
    val charCount: Int,
    val coverPalette: String,
    val coverLayout: String,
    val coverSalt: Int = 0,
    val coverImagePath: String? = null,
    val narrationMode: String = "MULTI_ROLE",
    val narratorVoiceId: String = "",
    val narratorVoiceName: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val lastListenedChapterId: String? = null,
    val lastListenedPositionMs: Long = 0L,
    val lastListenedAt: Long? = null,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["bookId"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["bookId", "orderIndex"])],
)
data class ChapterEntity(
    @PrimaryKey val chapterId: String,
    val bookId: String,
    val orderIndex: Int,
    val title: String,
    val sourceStartOffset: Long,
    val sourceEndOffset: Long,
    val charCount: Int,
    val state: String, // PENDING, GENERATING, DONE, FAILED, EXCLUDED
    val progressPercent: Int = 0,
    val audioPath: String? = null,
    val durationMs: Long = 0L,
    val engineType: String = "DISABLED",
    val errorMessage: String? = null,
)

@Entity(
    tableName = "tasks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["bookId"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["ownerId", "updatedAt"]), Index(value = ["bookId"])],
)
data class TaskEntity(
    @PrimaryKey val taskId: String,
    val bookId: String,
    val ownerId: String,
    val engineType: String,
    val taskState: String,
    val completedChapters: Int,
    val totalChapters: Int,
    val currentChapterId: String? = null,
    val stage: String? = null,
    val progressFraction: Float? = null,
    val blockedWindowsJson: String = "[]",
    val nextRecoveryAt: String? = null,
    val eligibleAt: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val chapterIdsJson: String = "[]",
    val llmProfileName: String = "DeepSeek",
    val ttsProfileName: String = "Fish Audio",
    val usesBuiltinQuota: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "role_bindings",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["bookId"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["bookId"])],
)
data class RoleBindingEntity(
    @PrimaryKey val bindingId: String,
    val bookId: String,
    val roleName: String,
    val lineCount: Int? = null,
    val voiceId: String,
    val voiceName: String,
    val voiceMeta: String = "",
)

/**
 * Stores ONLY non-secret model profile metadata.
 * Private API keys are stored exclusively in SecureModelKeyStore backed by Android Keystore.
 */
@Entity(
    tableName = "model_profiles",
    indices = [Index(value = ["ownerId", "kind"])],
)
data class ModelProfileEntity(
    @PrimaryKey val profileId: String,
    val ownerId: String,
    val kind: String, // LLM or TTS
    val name: String,
    val baseUrl: String,
    val modelName: String = "",
    val adapter: String = "openai",
    val isBuiltin: Boolean = false,
    val hasApiKey: Boolean = false,
    val tested: Boolean = false,
    val lastTestMessage: String = "",
    val selected: Boolean = false,
    val createdAt: Long,
)

@Entity(tableName = "playback_state")
data class PlaybackStateEntity(
    @PrimaryKey val ownerId: String,
    val bookId: String,
    val chapterId: String,
    val positionMs: Long,
    val speed: Float = 1.0f,
    val updatedAt: Long,
)

/**
 * Per-book persisted character registry snapshot (stable cNNN IDs, aliases, locked voices,
 * merge redirects, manual overrides). Stored locally only; never uploaded to Cloud.
 */
@Entity(
    tableName = "character_registry",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["bookId"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class CharacterRegistryEntity(
    @PrimaryKey val bookId: String,
    val snapshotJson: String,
    val updatedAt: Long,
)

/**
 * Per-chapter script IR, render plan, and chunk checkpoint persistence for crash recovery
 * and failed-chapter-only retries without re-compiling completed chunks.
 */
@Entity(
    tableName = "chapter_artifacts",
    foreignKeys = [
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["chapterId"],
            childColumns = ["chapterId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["bookId"])],
)
data class ChapterArtifactEntity(
    @PrimaryKey val chapterId: String,
    val bookId: String,
    val chapterSha256: String = "",
    val irPath: String? = null,
    val planPath: String? = null,
    val checkpointsJson: String = "{}",
    val parseStatus: String = "PENDING", // PENDING, COMPILING, DONE, FAILED
    val audioStatus: String = "PENDING", // PENDING, SYNTHESIZING, DONE, FAILED
    val updatedAt: Long,
)

/**
 * Local persisted Sondy Voice Pack (`.sondyvoice` JSON).
 * Stores ONLY voice metadata and provider voice IDs — never API keys or library data.
 */
@Entity(tableName = "voice_packs")
data class VoicePackEntity(
    @PrimaryKey val packId: String,
    val name: String,
    val provider: String,
    val version: String,
    val author: String,
    val isBuiltin: Boolean = false,
    val packJson: String,
    val updatedAt: Long,
)
