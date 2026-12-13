// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.os.LocaleListCompat
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.warikoda.vouchercheck.bridge.WebViewHolder
import io.github.warikoda.vouchercheck.flow.VoucherCheckViewModel
import io.github.warikoda.vouchercheck.flow.WebSessionViewModel
import io.github.warikoda.vouchercheck.security.SensitiveClipboard
import io.github.warikoda.vouchercheck.security.applySecureWindowFlag
import io.github.warikoda.vouchercheck.security.shouldEnableFlagSecure
import io.github.warikoda.vouchercheck.settings.AppLanguage
import io.github.warikoda.vouchercheck.settings.AppSettings
import io.github.warikoda.vouchercheck.settings.DataStoreAppSettingsStore
import io.github.warikoda.vouchercheck.settings.ThemeMode
import io.github.warikoda.vouchercheck.ui.VoucherCheckApp
import io.github.warikoda.vouchercheck.ui.theme.VoucherCheckTheme
import io.github.warikoda.vouchercheck.ui.theme.resolveDark

private val android.content.Context.settingsDataStore by preferencesDataStore(name = "app_settings")

class MainActivity : AppCompatActivity() {
    private val webSession: WebSessionViewModel by viewModels()
    private val viewModel: VoucherCheckViewModel by viewModels {
        viewModelFactory { initializer { VoucherCheckViewModel(webSession::wipe) } }
    }
    private val settingsStore by lazy { DataStoreAppSettingsStore(applicationContext.settingsDataStore) }
    private lateinit var webViewHolder: WebViewHolder

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        webViewHolder = WebViewHolder(this)
        webSession.attach(webViewHolder)
        val clipboard = SensitiveClipboard(this)

        setContent {
            val settings: AppSettings? by settingsStore.settings.collectAsStateWithLifecycle(initialValue = null)
            val state by viewModel.state.collectAsStateWithLifecycle()
            val loaded = settings
            val themeMode = loaded?.themeMode ?: ThemeMode.AUTO
            val dark = themeMode.resolveDark(isSystemInDarkTheme())

            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_NAV_SCRIM, DARK_NAV_SCRIM) { dark },
                )
                onDispose {}
            }
            val secure = loaded != null && shouldEnableFlagSecure(state.route, loaded.flagSecureEnabled)
            SideEffect {
                applySecureWindowFlag(this, secure)
            }
            LaunchedEffect(loaded?.language) { loaded?.let { applyLanguage(it.language) } }

            VoucherCheckTheme(themeMode) {
                if (loaded == null) {
                    Surface(Modifier.fillMaxSize()) {}
                } else {
                    VoucherCheckApp(
                        state = state,
                        settings = loaded,
                        viewModel = viewModel,
                        settingsStore = settingsStore,
                        webViewHolder = webViewHolder,
                        clipboard = clipboard,
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        webSession.detach(webViewHolder)
        super.onDestroy()
    }

    private fun applyLanguage(language: AppLanguage) {
        val desired = if (language == AppLanguage.AUTO) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(language.languageTags)
        }
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != desired.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(desired)
        }
    }

    private companion object {
        val LIGHT_NAV_SCRIM = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
        val DARK_NAV_SCRIM = Color.argb(0x80, 0x1B, 0x1B, 0x1B)
    }
}
