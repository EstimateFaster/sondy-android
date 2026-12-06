package sondy.fasite.bluebridge.engine

import android.content.Context
import sondy.fasite.bluebridge.data.db.SondyDatabase
import sondy.fasite.bluebridge.data.security.SecureModelKeyStore
import sondy.fasite.bluebridge.data.storage.LocalStorageManager
import sondy.fasite.bluebridge.network.SondyApiClient
import sondy.fasite.bluebridge.network.dto.QuotaDto

/**
 * Release engine binding: pure Kotlin native RealGenerationEngine only.
 * No mock engine, demo sample data, or synthetic test audio is compiled into release builds.
 */
object EngineBindings {
    const val supportsMockEngine: Boolean = false

    fun createEngine(
        context: Context,
        database: SondyDatabase,
        storage: LocalStorageManager,
        apiClientProvider: () -> SondyApiClient,
        modelKeyStore: SecureModelKeyStore,
        onQuotaUpdated: (QuotaDto) -> Unit = {},
        useMockEngine: Boolean = false,
    ): GenerationEngine = RealGenerationEngine(
        appContext = context.applicationContext,
        database = database,
        storage = storage,
        apiClientProvider = apiClientProvider,
        modelKeyStore = modelKeyStore,
        onQuotaUpdated = onQuotaUpdated,
    )

    suspend fun createDebugSampleNovel(
        ownerId: String,
        database: SondyDatabase,
        storage: LocalStorageManager,
    ): String? = null
}
