package sondy.fasite.bluebridge.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sondyPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "sondy_app_prefs")

enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
    ;

    companion object {
        fun fromRaw(raw: String?): ThemeMode = entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

enum class LibraryViewMode {
    GRID,
    LIST,
    ;

    companion object {
        fun fromRaw(raw: String?): LibraryViewMode = entries.firstOrNull { it.name == raw } ?: GRID
    }
}

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val libraryViewMode: LibraryViewMode = LibraryViewMode.GRID,
    val playbackSpeed: Float = 1.0f,
    val onboardingCompleted: Boolean = false,
    val activeVoicePackId: String = DEFAULT_VOICE_PACK_ID,
    val defaultNarrationMode: String = "MULTI_ROLE",
    val autoPlayOnReady: Boolean = true,
) {
    companion object {
        const val DEFAULT_VOICE_PACK_ID = "builtin_qwen_default"
    }
}

class AppPreferencesStore(private val context: Context) {

    val preferences: Flow<AppPreferences> = context.sondyPrefsDataStore.data.map { prefs ->
        AppPreferences(
            themeMode = ThemeMode.fromRaw(prefs[KEY_THEME]),
            libraryViewMode = LibraryViewMode.fromRaw(prefs[KEY_LIBRARY_VIEW]),
            playbackSpeed = prefs[KEY_SPEED] ?: 1.0f,
            onboardingCompleted = prefs[KEY_ONBOARDING_DONE] ?: false,
            activeVoicePackId = prefs[KEY_ACTIVE_VOICE_PACK]?.takeIf { it.isNotBlank() }
                ?: AppPreferences.DEFAULT_VOICE_PACK_ID,
            defaultNarrationMode = prefs[KEY_DEFAULT_NARRATION_MODE]?.takeIf { it.isNotBlank() }
                ?: "MULTI_ROLE",
            autoPlayOnReady = prefs[KEY_AUTO_PLAY_ON_READY] ?: true,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.sondyPrefsDataStore.edit { it[KEY_THEME] = mode.name }
    }

    suspend fun setLibraryViewMode(mode: LibraryViewMode) {
        context.sondyPrefsDataStore.edit { it[KEY_LIBRARY_VIEW] = mode.name }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.sondyPrefsDataStore.edit { it[KEY_SPEED] = speed }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.sondyPrefsDataStore.edit { it[KEY_ONBOARDING_DONE] = completed }
    }

    suspend fun setActiveVoicePackId(packId: String) {
        context.sondyPrefsDataStore.edit { it[KEY_ACTIVE_VOICE_PACK] = packId }
    }

    suspend fun setDefaultNarrationMode(mode: String) {
        context.sondyPrefsDataStore.edit { it[KEY_DEFAULT_NARRATION_MODE] = mode }
    }

    suspend fun setAutoPlayOnReady(enabled: Boolean) {
        context.sondyPrefsDataStore.edit { it[KEY_AUTO_PLAY_ON_READY] = enabled }
    }

    companion object {
        private val KEY_THEME = stringPreferencesKey("theme_mode")
        private val KEY_LIBRARY_VIEW = stringPreferencesKey("library_view_mode")
        private val KEY_SPEED = floatPreferencesKey("playback_speed")
        private val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_completed")
        private val KEY_ACTIVE_VOICE_PACK = stringPreferencesKey("active_voice_pack_id")
        private val KEY_DEFAULT_NARRATION_MODE = stringPreferencesKey("default_narration_mode")
        private val KEY_AUTO_PLAY_ON_READY = booleanPreferencesKey("auto_play_on_ready")
    }
}
