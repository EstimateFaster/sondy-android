package sondy.fasite.bluebridge.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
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
    val lastSyncEpochMs: Long = 0L,
    val seenAnnouncementIds: Set<String> = emptySet(),
)

class AppPreferencesStore(private val context: Context) {

    val preferences: Flow<AppPreferences> = context.sondyPrefsDataStore.data.map { prefs ->
        AppPreferences(
            themeMode = ThemeMode.fromRaw(prefs[KEY_THEME]),
            libraryViewMode = LibraryViewMode.fromRaw(prefs[KEY_LIBRARY_VIEW]),
            playbackSpeed = prefs[KEY_SPEED] ?: 1.0f,
            lastSyncEpochMs = prefs[KEY_LAST_SYNC] ?: 0L,
            seenAnnouncementIds = prefs[KEY_SEEN_ANNOUNCEMENTS] ?: emptySet(),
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

    suspend fun setLastSyncEpochMs(epochMs: Long) {
        context.sondyPrefsDataStore.edit { it[KEY_LAST_SYNC] = epochMs }
    }

    suspend fun markAnnouncementSeen(announcementId: String) {
        if (announcementId.isBlank()) return
        context.sondyPrefsDataStore.edit { prefs ->
            val current = prefs[KEY_SEEN_ANNOUNCEMENTS] ?: emptySet()
            prefs[KEY_SEEN_ANNOUNCEMENTS] = current + announcementId
        }
    }

    companion object {
        private val KEY_THEME = stringPreferencesKey("theme_mode")
        private val KEY_LIBRARY_VIEW = stringPreferencesKey("library_view_mode")
        private val KEY_SPEED = floatPreferencesKey("playback_speed")
        private val KEY_LAST_SYNC = longPreferencesKey("last_sync_epoch_ms")
        private val KEY_SEEN_ANNOUNCEMENTS = stringSetPreferencesKey("seen_announcement_ids")
    }
}
