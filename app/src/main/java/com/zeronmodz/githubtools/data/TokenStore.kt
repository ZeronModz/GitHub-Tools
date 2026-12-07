package com.zeronmodz.githubtools.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys

/**
 * The GitHub token, stored in EncryptedSharedPreferences
 * (AES-256-GCM, key in the Android Keystore). The token never goes
 * into plain SharedPreferences, DataStore, logs or backups
 * (backup_rules.xml excludes sharedpref entirely).
 *
 * This uses the security-crypto 1.0.0 API (MasterKeys + the
 * String-alias create() overload) — verified against the real
 * 1.0.0 aar with javap: the MasterKey class and the MasterKey
 * create() overload only exist in 1.1.0-alpha+, so they are NOT
 * used here. The 1.0.0 API is stable and does the same job.
 *
 * Any token type works: classic PAT, fine-grained PAT, OAuth token
 * from the device flow, or a GitHub App installation token — they
 * are all Bearer tokens as far as api.github.com is concerned.
 * What the token can do is decided by its scopes, not by this app.
 */
class TokenStore(context: Context) {

    private val prefs: SharedPreferences by lazy {
        val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
        EncryptedSharedPreferences.create(
            PREFS_NAME,
            masterKeyAlias,
            context,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    var token: String?
        get() = prefs.getString(KEY_TOKEN, null)?.ifBlank { null }
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrBlank()) remove(KEY_TOKEN) else putString(KEY_TOKEN, value.trim())
            }.apply()
        }

    /** "pat" | "fine-grained" | "device" | "app" — only shown in Settings for clarity. */
    var tokenKind: String
        get() = prefs.getString(KEY_TOKEN_KIND, "pat") ?: "pat"
        set(value) { prefs.edit().putString(KEY_TOKEN_KIND, value).apply() }

    fun clear() {
        prefs.edit().remove(KEY_TOKEN).remove(KEY_TOKEN_KIND).apply()
    }

    companion object {
        private const val PREFS_NAME = "github_tools_secure"
        private const val KEY_TOKEN = "github_token"
        private const val KEY_TOKEN_KIND = "github_token_kind"
    }
}
