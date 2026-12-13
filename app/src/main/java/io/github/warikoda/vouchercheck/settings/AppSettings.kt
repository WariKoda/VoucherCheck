package io.github.warikoda.vouchercheck.settings

import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import kotlinx.serialization.Serializable

@Serializable
data class AppSettings(
    val enabledProviders: List<ProviderId> = ProviderId.entries.toList(),
    val flagSecureEnabled: Boolean = true,
    val autoPinOcrEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.AUTO,
    val language: AppLanguage = AppLanguage.AUTO,
) {
    fun activeProfiles() = ProviderRegistry.all.filter { it.id in enabledProviders }
}
