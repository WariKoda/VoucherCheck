package io.github.warikoda.vouchercheck.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.warikoda.vouchercheck.provider.ProviderId
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

class DataStoreAppSettingsStore(private val dataStore: DataStore<Preferences>) : AppSettingsStore {
    override val settings = dataStore.data.map(::readSettings)

    override suspend fun setProviderEnabled(id: ProviderId, enabled: Boolean) = update { settings ->
        val providers = settings.enabledProviders.toSet()
        val updated = if (enabled) providers + id else providers - id
        settings.copy(enabledProviders = ProviderId.entries.filter { it in updated })
    }

    override suspend fun setFlagSecureEnabled(enabled: Boolean) = update { it.copy(flagSecureEnabled = enabled) }
    override suspend fun setAutoPinOcrEnabled(enabled: Boolean) = update { it.copy(autoPinOcrEnabled = enabled) }
    override suspend fun setThemeMode(mode: ThemeMode) = update { it.copy(themeMode = mode) }
    override suspend fun setLanguage(language: AppLanguage) = update { it.copy(language = language) }

    private fun readSettings(preferences: Preferences): AppSettings =
        preferences[key]?.let { Json.decodeFromString<AppSettings>(it) } ?: AppSettings()

    private suspend fun update(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { preferences ->
            preferences[key] = Json.encodeToString(transform(readSettings(preferences)))
        }
    }

    private companion object {
        val key = stringPreferencesKey("app_settings")
    }
}
