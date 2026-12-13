package io.github.warikoda.vouchercheck.settings

import io.github.warikoda.vouchercheck.provider.ProviderId
import kotlinx.coroutines.flow.Flow

interface AppSettingsStore {
    val settings: Flow<AppSettings>
    suspend fun setProviderEnabled(id: ProviderId, enabled: Boolean)
    suspend fun setFlagSecureEnabled(enabled: Boolean)
    suspend fun setAutoPinOcrEnabled(enabled: Boolean)
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setLanguage(language: AppLanguage)
}
