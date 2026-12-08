package com.zeronmodz.githubtools.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "github_tools_settings"
)

/** Theme mode chosen in Settings. */
enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }

/** Seed colour choices for the Material 3 theme. CUSTOM uses the
    colour picked from a wallpaper image (customSeedArgb). */
enum class SeedColor(val label: String, val argb: Long) {
    GREEN("Green", 0xFF2E7D32),
    PURPLE("Purple", 0xFF6750A4),
    BLUE("Blue", 0xFF1565C0),
    ORANGE("Orange", 0xFFE65100),
    TEAL("Teal", 0xFF00695C),
    ROSE("Rose", 0xFFC2185B),
    SKY("Sky", 0xFF0288D1),
    LIME("Lime", 0xFF689F38),
    AMBER("Amber", 0xFFFF8F00),
    CUSTOM("Custom", 0xFF6750A4)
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

    /** Seed colour picked from a wallpaper image (used when the seed
        is CUSTOM). Stored as a 0xAARRGGBB long. */
    val customSeedArgb: Flow<Long> = dataStore.data.map { prefs ->
        prefs[KEY_CUSTOM_SEED_ARGB] ?: SeedColor.PURPLE.argb
    }

    /** Wallpaper image the custom theme was made from (content://
        uri string, for the preview in Settings). */
    val customThemeImageUri: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_CUSTOM_THEME_IMAGE_URI].orEmpty()
    }

    /** Fast uploads: 8 parallel blobs instead of 5. */
    val fastUploads: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_FAST_UPLOADS] ?: true
    }

    /** GitHub OAuth App client ID for the device flow (Settings). Empty = device flow hidden. */
    val oauthClientId: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_OAUTH_CLIENT_ID].orEmpty()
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

    suspend fun setCustomSeedColor(argb: Long, imageUri: String?) {
        dataStore.edit { prefs ->
            prefs[KEY_CUSTOM_SEED_ARGB] = argb
            if (imageUri != null) prefs[KEY_CUSTOM_THEME_IMAGE_URI] = imageUri
            prefs[KEY_SEED_COLOR] = SeedColor.CUSTOM.ordinal
        }
    }

    suspend fun clearCustomTheme() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_CUSTOM_THEME_IMAGE_URI)
            prefs[KEY_SEED_COLOR] = SeedColor.GREEN.ordinal
        }
    }

    suspend fun setFastUploads(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_FAST_UPLOADS] = enabled }
    }

    /** Last upload method the user picked (v1.10) — remembered so
        the choice sticks, but changeable on every upload. */
    val uploadMethod: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_UPLOAD_METHOD] ?: UploadMethod.STANDARD.name
    }

    suspend fun setUploadMethod(method: UploadMethod) {
        dataStore.edit { prefs -> prefs[KEY_UPLOAD_METHOD] = method.name }
    }

    suspend fun setOauthClientId(clientId: String) {
        dataStore.edit { prefs -> prefs[KEY_OAUTH_CLIENT_ID] = clientId.trim() }
    }

    companion object {
        private val KEY_THEME_MODE = intPreferencesKey("theme_mode")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val KEY_SEED_COLOR = intPreferencesKey("seed_color")
        private val KEY_CUSTOM_SEED_ARGB = longPreferencesKey("custom_seed_argb")
        private val KEY_CUSTOM_THEME_IMAGE_URI = stringPreferencesKey("custom_theme_image_uri")
        private val KEY_FAST_UPLOADS = booleanPreferencesKey("fast_uploads")
        private val KEY_UPLOAD_METHOD = stringPreferencesKey("upload_method")
        private val KEY_OAUTH_CLIENT_ID = stringPreferencesKey("oauth_client_id")
    }
}
