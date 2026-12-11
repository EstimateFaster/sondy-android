package sondy.fasite.bluebridge.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    fun observeBooks(ownerId: String): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE bookId = :bookId AND ownerId = :ownerId LIMIT 1")
    fun observeBook(bookId: String, ownerId: String): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE bookId = :bookId AND ownerId = :ownerId LIMIT 1")
    suspend fun getBook(bookId: String, ownerId: String): BookEntity?

    @Query("SELECT * FROM books WHERE ownerId = :ownerId")
    suspend fun getBooksSync(ownerId: String): List<BookEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBook(book: BookEntity)

    @Update
    suspend fun updateBook(book: BookEntity)

    @Query("UPDATE books SET title = :title, updatedAt = :updatedAt WHERE bookId = :bookId AND ownerId = :ownerId")
    suspend fun updateTitle(bookId: String, ownerId: String, title: String, updatedAt: Long)

    @Query("UPDATE books SET coverPalette = :palette, coverLayout = :layout, coverSalt = :salt, coverImagePath = :imagePath, updatedAt = :updatedAt WHERE bookId = :bookId AND ownerId = :ownerId")
    suspend fun updateCover(
        bookId: String,
        ownerId: String,
        palette: String,
        layout: String,
        salt: Int,
        imagePath: String?,
        updatedAt: Long,
    )

    @Query("UPDATE books SET narratorVoiceId = :voiceId, narratorVoiceName = :voiceName, updatedAt = :updatedAt WHERE bookId = :bookId AND ownerId = :ownerId")
    suspend fun updateNarratorVoice(bookId: String, ownerId: String, voiceId: String, voiceName: String, updatedAt: Long)

    @Query("UPDATE books SET lastListenedChapterId = :chapterId, lastListenedPositionMs = :positionMs, lastListenedAt = :listenedAt, updatedAt = :listenedAt WHERE bookId = :bookId AND ownerId = :ownerId")
    suspend fun updateLastListened(bookId: String, ownerId: String, chapterId: String, positionMs: Long, listenedAt: Long)

    @Query("UPDATE books SET sortOrder = :sortOrder WHERE bookId = :bookId AND ownerId = :ownerId")
    suspend fun updateSortOrder(bookId: String, ownerId: String, sortOrder: Int)

    @Query("DELETE FROM books WHERE bookId = :bookId AND ownerId = :ownerId")
    suspend fun deleteBook(bookId: String, ownerId: String)

    @Query("DELETE FROM books WHERE ownerId = :ownerId")
    suspend fun deleteAllBooks(ownerId: String)
}

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY orderIndex ASC")
    fun observeChapters(bookId: String): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY orderIndex ASC")
    suspend fun getChaptersSync(bookId: String): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE chapterId = :chapterId LIMIT 1")
    fun observeChapter(chapterId: String): Flow<ChapterEntity?>

    @Query("SELECT * FROM chapters WHERE chapterId = :chapterId LIMIT 1")
    suspend fun getChapter(chapterId: String): ChapterEntity?

    @Query("SELECT c.* FROM chapters c INNER JOIN books b ON c.bookId = b.bookId WHERE b.ownerId = :ownerId ORDER BY c.orderIndex ASC")
    fun observeAllChaptersForOwner(ownerId: String): Flow<List<ChapterEntity>>

    @Query("SELECT c.* FROM chapters c INNER JOIN books b ON c.bookId = b.bookId WHERE b.ownerId = :ownerId")
    suspend fun getAllChaptersForOwner(ownerId: String): List<ChapterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapters(chapters: List<ChapterEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapter(chapter: ChapterEntity)

    @Query("UPDATE chapters SET state = :state, progressPercent = :progress, audioPath = :audioPath, durationMs = :durationMs, engineType = :engineType, errorMessage = :errorMessage WHERE chapterId = :chapterId")
    suspend fun updateChapterStatus(
        chapterId: String,
        state: String,
        progress: Int,
        audioPath: String?,
        durationMs: Long,
        engineType: String,
        errorMessage: String?,
    )
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY updatedAt DESC")
    fun observeAllTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    fun observeTasks(ownerId: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE taskId = :taskId LIMIT 1")
    fun observeTask(taskId: String): Flow<TaskEntity?>

    @Query("SELECT * FROM tasks WHERE bookId = :bookId ORDER BY updatedAt DESC LIMIT 1")
    fun observeLatestTaskForBook(bookId: String): Flow<TaskEntity?>

    @Query("SELECT * FROM tasks WHERE taskId = :taskId LIMIT 1")
    suspend fun getTask(taskId: String): TaskEntity?

    @Query("SELECT * FROM tasks WHERE bookId = :bookId AND taskState IN ('QUEUED','RUNNING','PAUSED','WAITING_NETWORK')")
    suspend fun getActiveTasksForBook(bookId: String): List<TaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE ownerId = :ownerId")
    suspend fun deleteAllTasks(ownerId: String)
}

@Dao
interface RoleBindingDao {
    @Query("SELECT * FROM role_bindings WHERE bookId = :bookId ORDER BY lineCount DESC, roleName ASC")
    fun observeRoles(bookId: String): Flow<List<RoleBindingEntity>>

    @Query("SELECT * FROM role_bindings WHERE bookId = :bookId ORDER BY lineCount DESC, roleName ASC")
    suspend fun getRolesSync(bookId: String): List<RoleBindingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoles(roles: List<RoleBindingEntity>)

    @Query("UPDATE role_bindings SET voiceId = :voiceId, voiceName = :voiceName, voiceMeta = :voiceMeta WHERE bindingId = :bindingId")
    suspend fun updateRoleVoice(bindingId: String, voiceId: String, voiceName: String, voiceMeta: String)

    @Query("DELETE FROM role_bindings WHERE bookId = :bookId")
    suspend fun deleteRolesForBook(bookId: String)
}

@Dao
interface CharacterRegistryDao {
    @Query("SELECT * FROM character_registry WHERE bookId = :bookId LIMIT 1")
    suspend fun getSnapshot(bookId: String): CharacterRegistryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshot(entity: CharacterRegistryEntity)

    @Query("DELETE FROM character_registry WHERE bookId = :bookId")
    suspend fun deleteSnapshot(bookId: String)
}

@Dao
interface ChapterArtifactDao {
    @Query("SELECT * FROM chapter_artifacts WHERE chapterId = :chapterId LIMIT 1")
    fun observeArtifact(chapterId: String): Flow<ChapterArtifactEntity?>

    @Query("SELECT * FROM chapter_artifacts WHERE bookId = :bookId")
    fun observeArtifactsForBook(bookId: String): Flow<List<ChapterArtifactEntity>>

    @Query("SELECT a.* FROM chapter_artifacts a INNER JOIN books b ON a.bookId = b.bookId WHERE b.ownerId = :ownerId")
    fun observeAllArtifactsForOwner(ownerId: String): Flow<List<ChapterArtifactEntity>>

    @Query("SELECT * FROM chapter_artifacts WHERE chapterId = :chapterId LIMIT 1")
    suspend fun getArtifact(chapterId: String): ChapterArtifactEntity?

    @Query("SELECT * FROM chapter_artifacts WHERE bookId = :bookId")
    suspend fun getArtifactsForBook(bookId: String): List<ChapterArtifactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtifact(artifact: ChapterArtifactEntity)

    @Query("UPDATE chapter_artifacts SET planPath = NULL, audioStatus = 'PENDING', updatedAt = :updatedAt WHERE bookId = :bookId AND audioStatus != 'DONE'")
    suspend fun invalidateUnfinishedPlans(bookId: String, updatedAt: Long)

    @Query("DELETE FROM chapter_artifacts WHERE chapterId = :chapterId")
    suspend fun deleteArtifact(chapterId: String)
}

@Dao
interface ModelProfileDao {
    @Query("SELECT * FROM model_profiles WHERE ownerId = :ownerId ORDER BY isBuiltin DESC, createdAt ASC")
    fun observeProfiles(ownerId: String): Flow<List<ModelProfileEntity>>

    @Query("SELECT * FROM model_profiles WHERE ownerId = :ownerId AND kind = :kind ORDER BY isBuiltin DESC, createdAt ASC")
    suspend fun getProfilesByKind(ownerId: String, kind: String): List<ModelProfileEntity>

    @Query("SELECT * FROM model_profiles WHERE profileId = :profileId LIMIT 1")
    suspend fun getProfile(profileId: String): ModelProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: ModelProfileEntity)

    @Query("UPDATE model_profiles SET selected = (profileId = :selectedId) WHERE ownerId = :ownerId AND kind = :kind")
    suspend fun selectProfile(ownerId: String, kind: String, selectedId: String)

    @Query("DELETE FROM model_profiles WHERE profileId = :profileId AND ownerId = :ownerId")
    suspend fun deleteProfile(profileId: String, ownerId: String)

    @Query("DELETE FROM model_profiles WHERE profileId = :profileId AND ownerId = :ownerId AND isBuiltin = 0")
    suspend fun deleteCustomProfile(profileId: String, ownerId: String)
}

@Dao
interface VoicePackDao {
    @Query("SELECT * FROM voice_packs ORDER BY isBuiltin DESC, updatedAt DESC")
    fun observeVoicePacks(): Flow<List<VoicePackEntity>>

    @Query("SELECT * FROM voice_packs ORDER BY isBuiltin DESC, updatedAt DESC")
    suspend fun getVoicePacksSync(): List<VoicePackEntity>

    @Query("SELECT * FROM voice_packs WHERE packId = :packId LIMIT 1")
    suspend fun getVoicePack(packId: String): VoicePackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVoicePack(entity: VoicePackEntity)

    @Query("DELETE FROM voice_packs WHERE packId = :packId AND isBuiltin = 0")
    suspend fun deleteCustomVoicePack(packId: String)
}

@Dao
interface PlaybackStateDao {
    @Query("SELECT * FROM playback_state WHERE ownerId = :ownerId LIMIT 1")
    fun observePlaybackState(ownerId: String): Flow<PlaybackStateEntity?>

    @Query("SELECT * FROM playback_state WHERE ownerId = :ownerId LIMIT 1")
    suspend fun getPlaybackState(ownerId: String): PlaybackStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePlaybackState(state: PlaybackStateEntity)

    @Query("DELETE FROM playback_state WHERE ownerId = :ownerId")
    suspend fun clearPlaybackState(ownerId: String)
}

@Database(
    entities = [
        BookEntity::class,
        ChapterEntity::class,
        TaskEntity::class,
        RoleBindingEntity::class,
        ModelProfileEntity::class,
        PlaybackStateEntity::class,
        CharacterRegistryEntity::class,
        ChapterArtifactEntity::class,
        VoicePackEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class SondyDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun taskDao(): TaskDao
    abstract fun roleBindingDao(): RoleBindingDao
    abstract fun modelProfileDao(): ModelProfileDao
    abstract fun playbackStateDao(): PlaybackStateDao
    abstract fun characterRegistryDao(): CharacterRegistryDao
    abstract fun chapterArtifactDao(): ChapterArtifactDao
    abstract fun voicePackDao(): VoicePackDao

    /**
     * Atomically inserts a book and all its chapters in a single SQLite transaction so
     * Flow observers never observe a newly created book with 0 chapters before chapter insertion finishes.
     */
    suspend fun upsertBookWithChapters(book: BookEntity, chapters: List<ChapterEntity>) {
        withTransaction {
            bookDao().upsertBook(book)
            if (chapters.isNotEmpty()) {
                chapterDao().upsertChapters(chapters)
            }
        }
    }

    /**
     * Persists custom Library shelf ordering without touching `updatedAt`,
     * so Home screen's recency-ordered shelf remains completely independent.
     */
    suspend fun updateBookSortOrders(ownerId: String, orderedBookIds: List<String>) {
        withTransaction {
            val dao = bookDao()
            orderedBookIds.forEachIndexed { idx, bookId ->
                dao.updateSortOrder(bookId = bookId, ownerId = ownerId, sortOrder = idx + 1)
            }
        }
    }

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `character_registry` (
                        `bookId` TEXT NOT NULL,
                        `snapshotJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`bookId`),
                        FOREIGN KEY(`bookId`) REFERENCES `books`(`bookId`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chapter_artifacts` (
                        `chapterId` TEXT NOT NULL,
                        `bookId` TEXT NOT NULL,
                        `chapterSha256` TEXT NOT NULL DEFAULT '',
                        `irPath` TEXT,
                        `planPath` TEXT,
                        `checkpointsJson` TEXT NOT NULL DEFAULT '{}',
                        `parseStatus` TEXT NOT NULL DEFAULT 'PENDING',
                        `audioStatus` TEXT NOT NULL DEFAULT 'PENDING',
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`chapterId`),
                        FOREIGN KEY(`chapterId`) REFERENCES `chapters`(`chapterId`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_chapter_artifacts_bookId` ON `chapter_artifacts` (`bookId`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Create voice_packs table for open Sondy Voice Pack (.sondyvoice) ecosystem
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `voice_packs` (
                        `packId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `version` TEXT NOT NULL,
                        `author` TEXT NOT NULL,
                        `isBuiltin` INTEGER NOT NULL DEFAULT 0,
                        `packJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`packId`)
                    )
                    """.trimIndent(),
                )
                // 2. Preserve all existing books, tasks, and custom model profiles by migrating ownerId -> 'local'
                db.execSQL("UPDATE books SET ownerId = 'local' WHERE ownerId != 'local'")
                db.execSQL("UPDATE tasks SET ownerId = 'local' WHERE ownerId != 'local'")
                db.execSQL(
                    "UPDATE tasks SET taskState = 'PAUSED', errorMessage = '请检查模型配置后继续生成' " +
                        "WHERE taskState IN ('WAITING_QUOTA','WAITING_ENTITLEMENT')",
                )
                // Remove legacy Sondy Cloud-leased builtin profiles; keep user-configured custom profiles
                db.execSQL("DELETE FROM model_profiles WHERE isBuiltin = 1")
                db.execSQL("UPDATE model_profiles SET ownerId = 'local' WHERE ownerId != 'local'")
                // Preserve most recent playback_state under ownerId = 'local'
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playback_state_tmp` (
                        `ownerId` TEXT NOT NULL,
                        `bookId` TEXT NOT NULL,
                        `chapterId` TEXT NOT NULL,
                        `positionMs` INTEGER NOT NULL,
                        `speed` REAL NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`ownerId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO playback_state_tmp (ownerId, bookId, chapterId, positionMs, speed, updatedAt)
                    SELECT 'local', bookId, chapterId, positionMs, speed, updatedAt
                    FROM playback_state
                    ORDER BY updatedAt DESC
                    LIMIT 1
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE playback_state")
                db.execSQL("ALTER TABLE playback_state_tmp RENAME TO playback_state")
            }
        }

        fun create(context: Context): SondyDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                SondyDatabase::class.java,
                "sondy_local.db",
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
    }
}
