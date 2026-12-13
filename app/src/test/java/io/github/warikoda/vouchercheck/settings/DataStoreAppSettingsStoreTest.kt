package io.github.warikoda.vouchercheck.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataStoreAppSettingsStoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun defaultsAndUpdatesRoundTripThroughPreferences() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            folder.root.resolve("settings.preferences_pb")
        }
        val store = DataStoreAppSettingsStore(dataStore)
        val ids = ProviderRegistry.all.map { it.id }
        assertEquals(AppSettings(), store.settings.first())
        assertEquals(ids, store.settings.first().enabledProviders)
        for (id in ids) store.setProviderEnabled(id, false)
        assertTrue(store.settings.first().enabledProviders.isEmpty())
        store.setProviderEnabled(ids.last(), true)
        store.setProviderEnabled(ids.first(), true)
        store.setLanguage(AppLanguage.DE)
        store.setThemeMode(ThemeMode.DARK)
        store.setFlagSecureEnabled(false)
        store.setAutoPinOcrEnabled(false)
        assertEquals(AppSettings(listOf(ids.first(), ids.last()), false, false, ThemeMode.DARK, AppLanguage.DE),
            DataStoreAppSettingsStore(dataStore).settings.first())
        assertEquals(setOf("app_settings"), dataStore.data.first().asMap().keys.map { it.name }.toSet())
    }
}
