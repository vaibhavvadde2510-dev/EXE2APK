package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "exe2apk_settings")

data class UserSettings(
    val darkMode: Boolean = true,
    val maxUploadMb: Int = 50,
    val enforceHttpsByDefault: Boolean = true,
    val disableJsByDefault: Boolean = true,
    val appLanguage: String = "en"
)

class SettingsDataStore(private val context: Context) {
    private val keyDarkMode = booleanPreferencesKey("dark_mode")
    private val keyMaxUploadMb = intPreferencesKey("max_upload_mb")
    private val keyEnforceHttps = booleanPreferencesKey("enforce_https_default")
    private val keyDisableJs = booleanPreferencesKey("disable_js_default")
    private val keyAppLanguage = stringPreferencesKey("app_language")

    val settings: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        UserSettings(
            darkMode = prefs[keyDarkMode] ?: true,
            maxUploadMb = (prefs[keyMaxUploadMb] ?: 50).coerceIn(10, 200),
            enforceHttpsByDefault = prefs[keyEnforceHttps] ?: true,
            disableJsByDefault = prefs[keyDisableJs] ?: true,
            appLanguage = prefs[keyAppLanguage] ?: "en"
        )
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyDarkMode] = enabled }
    }

    suspend fun setMaxUploadMb(mb: Int) {
        context.settingsDataStore.edit { it[keyMaxUploadMb] = mb.coerceIn(10, 200) }
    }

    suspend fun setEnforceHttpsDefault(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyEnforceHttps] = enabled }
    }

    suspend fun setDisableJsDefault(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyDisableJs] = enabled }
    }

    suspend fun setAppLanguage(code: String) {
        val safe = if (code in setOf("en", "es", "hi")) code else "en"
        context.settingsDataStore.edit { it[keyAppLanguage] = safe }
    }
}
