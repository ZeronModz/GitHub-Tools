package com.zeronmodz.githubtools.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "github_tools_settings"
)

/** Theme mode chosen in Settings. */
enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }

/** Seed colour choices for the Material 3 theme. */
enum class SeedColor(val label: String, val argb: Long) {
    GREEN("Green", 0xFF2E7D32),
    PURPLE("Purple", 0xFF6750A4),
    BLUE("Blue", 0xFF1565C0),
    ORANGE("Orange", 0xFFE65100),
    TEAL("Teal", 0xFF00695C)
}

/** App settings (theme, seed, OAuth client id). Plain DataStore — no secrets here. */
class SettingsStore(context: Context) {

    private val dataStore = context.settingsDataStore

    val themeMode: Flow<ThemeMode> = dataStore.data.map { prefs ->
        ThemeMode.entries.getOrNull(prefs[KEY_THEME_MODE] ?: 0) ?: ThemeMode.SYSTEM
    }

    val dynamicColor: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_DYNAMIC_COLOR] ?: true
    }

    val seedColor: Flow<SeedColor> = dataStore.data.map { prefs ->
        SeedColor.entries.getOrNull(prefs[KEY_SEED_COLOR] ?: 0) ?: SeedColor.GREEN
    }

    /** GitHub OAuth App client ID for the device flow (Settings). Empty = device flow hidden. */
    val oauthClientId: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_OAUTH_CLIENT_ID].orEmpty()
    }

    /** Whether the user wants the optional Shizuku folder-read path offered. */
    val shizukuEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_SHIZUKU_ENABLED] ?: false
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs -> prefs[KEY_THEME_MODE] = mode.ordinal }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setSeedColor(seed: SeedColor) {
        dataStore.edit { prefs -> prefs[KEY_SEED_COLOR] = seed.ordinal }
    }

    suspend fun setOauthClientId(clientId: String) {
        dataStore.edit { prefs -> prefs[KEY_OAUTH_CLIENT_ID] = clientId.trim() }
    }

    suspend fun setShizukuEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_SHIZUKU_ENABLED] = enabled }
    }

    companion object {
        private val KEY_THEME_MODE = intPreferencesKey("theme_mode")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val KEY_SEED_COLOR = intPreferencesKey("seed_color")
        private val KEY_OAUTH_CLIENT_ID = stringPreferencesKey("oauth_client_id")
        private val KEY_SHIZUKU_ENABLED = booleanPreferencesKey("shizuku_enabled")
    }
}
