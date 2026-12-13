// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import io.github.warikoda.vouchercheck.bridge.WebViewHolder
import io.github.warikoda.vouchercheck.flow.AppRoute
import io.github.warikoda.vouchercheck.flow.VoucherCheckState
import io.github.warikoda.vouchercheck.flow.VoucherCheckViewModel
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import io.github.warikoda.vouchercheck.scan.ScannerScreen
import io.github.warikoda.vouchercheck.security.SensitiveClipboard
import io.github.warikoda.vouchercheck.settings.AppSettings
import io.github.warikoda.vouchercheck.settings.AppSettingsStore
import io.github.warikoda.vouchercheck.ui.screens.CheckScreen
import io.github.warikoda.vouchercheck.ui.screens.ProviderListScreen
import io.github.warikoda.vouchercheck.ui.screens.ResultScreen
import io.github.warikoda.vouchercheck.ui.screens.SettingsScreen
import kotlinx.coroutines.launch

// A second tap can land after the first already moved the flow on; such calls must not reach the strict ViewModel.
private inline fun <reified R : AppRoute> VoucherCheckViewModel.ifOn(action: VoucherCheckViewModel.() -> Unit) {
    if (state.value.route is R) action()
}

@Composable
fun VoucherCheckApp(
    state: VoucherCheckState,
    settings: AppSettings,
    viewModel: VoucherCheckViewModel,
    settingsStore: AppSettingsStore,
    webViewHolder: WebViewHolder,
    clipboard: SensitiveClipboard,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val route = state.route

    BackHandler(enabled = route != AppRoute.ProviderList) { viewModel.back() }
    LaunchedEffect(route == AppRoute.ProviderList) {
        if (route == AppRoute.ProviderList) webViewHolder.releaseController()
    }

    when (route) {
        AppRoute.ProviderList -> ProviderListScreen(
            providers = settings.activeProfiles(),
            tally = state.tally,
            onChoose = { id -> viewModel.ifOn<AppRoute.ProviderList> { chooseProvider(id) } },
            onOpenSettings = { viewModel.ifOn<AppRoute.ProviderList> { openSettings() } },
            onEndSession = viewModel::endSession,
            modifier = modifier,
        )
        is AppRoute.Scanner -> ScannerScreen(
            provider = ProviderRegistry[route.providerId],
            autoPinOcrEnabled = settings.autoPinOcrEnabled,
            tally = state.tally,
            onCaptured = { card -> viewModel.ifOn<AppRoute.Scanner> { captured(card) } },
            onBack = { viewModel.ifOn<AppRoute.Scanner> { back() } },
            modifier = modifier,
        )
        is AppRoute.Check -> CheckScreen(
            route = route,
            webViewHolder = webViewHolder,
            clipboard = clipboard,
            onStepChange = { step -> viewModel.updateCheckStep(route.checkId, step) },
            onResult = { balance, status, expiry -> viewModel.resultReceived(route.checkId, balance, status, expiry) },
            onBack = { viewModel.ifOn<AppRoute.Check> { back() } },
            modifier = modifier,
        )
        is AppRoute.Result -> ResultScreen(
            result = route.balance,
            wasDuplicate = route.wasDuplicate,
            previousResult = route.previousResult,
            tally = state.tally,
            onScanNext = { viewModel.ifOn<AppRoute.Result> { scanNext() } },
            onSwitchProvider = { viewModel.ifOn<AppRoute.Result> { switchProvider() } },
            onEndSession = viewModel::endSession,
            onBack = { viewModel.ifOn<AppRoute.Result> { back() } },
            modifier = modifier,
        )
        AppRoute.Settings -> SettingsScreen(
            settings = settings,
            onThemeChange = { scope.launch { settingsStore.setThemeMode(it) } },
            onLanguageChange = { scope.launch { settingsStore.setLanguage(it) } },
            onToggleProvider = { id, enabled -> scope.launch { settingsStore.setProviderEnabled(id, enabled) } },
            onScreenProtectionChange = { scope.launch { settingsStore.setFlagSecureEnabled(it) } },
            onAutoReadPinOcrChange = { scope.launch { settingsStore.setAutoPinOcrEnabled(it) } },
            onClearWebViewData = { viewModel.ifOn<AppRoute.Settings> { clearWebViewData() } },
            onBack = { viewModel.ifOn<AppRoute.Settings> { back() } },
            modifier = modifier,
        )
    }
}
