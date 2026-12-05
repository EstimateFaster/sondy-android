package sondy.fasite.bluebridge.engine

import sondy.fasite.bluebridge.data.db.SondyDatabase
import sondy.fasite.bluebridge.data.storage.LocalStorageManager

/**
 * Release engine binding: strictly DisabledGenerationEngine only.
 * No mock engine, demo sample data, or synthetic test audio is compiled into release builds.
 */
object EngineBindings {
    const val supportsMockEngine: Boolean = false

    fun createEngine(
        database: SondyDatabase,
        storage: LocalStorageManager,
        useMockEngine: Boolean = false,
    ): GenerationEngine = DisabledGenerationEngine()

    suspend fun createDebugSampleNovel(
        ownerId: String,
        database: SondyDatabase,
        storage: LocalStorageManager,
    ): String? = null
}
