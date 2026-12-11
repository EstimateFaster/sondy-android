package sondy.fasite.bluebridge

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import sondy.fasite.bluebridge.data.db.SondyDatabase
import sondy.fasite.bluebridge.data.prefs.AppPreferencesStore
import sondy.fasite.bluebridge.data.security.SecureModelKeyStore
import sondy.fasite.bluebridge.data.storage.LocalStorageManager
import sondy.fasite.bluebridge.engine.EngineBindings
import sondy.fasite.bluebridge.engine.GenerationEngine
import sondy.fasite.bluebridge.network.CustomModelConnectionTester
import sondy.fasite.bluebridge.network.GitHubReleaseChecker
import sondy.fasite.bluebridge.player.SondyAudioPlayer

class SondyApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: SondyDatabase
        private set
    lateinit var storage: LocalStorageManager
        private set
    lateinit var modelKeyStore: SecureModelKeyStore
        private set
    lateinit var prefsStore: AppPreferencesStore
        private set
    lateinit var releaseChecker: GitHubReleaseChecker
        private set
    lateinit var modelTester: CustomModelConnectionTester
        private set
    lateinit var audioPlayer: SondyAudioPlayer
        private set
    lateinit var generationEngine: GenerationEngine
        private set

    override fun onCreate() {
        super.onCreate()
        database = SondyDatabase.create(this)
        storage = LocalStorageManager(this)
        modelKeyStore = SecureModelKeyStore(this)
        prefsStore = AppPreferencesStore(this)
        modelTester = CustomModelConnectionTester()
        audioPlayer = SondyAudioPlayer(this, database, storage)

        generationEngine = EngineBindings.createEngine(
            context = this,
            database = database,
            storage = storage,
            modelKeyStore = modelKeyStore,
            useMockEngine = false,
        )
        releaseChecker = GitHubReleaseChecker(
            appVersion = BuildConfig.VERSION_NAME,
        )

        appScope.launch {
            storage.cleanupOrphanTempFiles()
        }
    }
}
