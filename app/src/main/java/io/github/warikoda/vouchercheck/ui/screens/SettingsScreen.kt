// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.warikoda.vouchercheck.BuildConfig
import io.github.warikoda.vouchercheck.R
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import io.github.warikoda.vouchercheck.settings.AppLanguage
import io.github.warikoda.vouchercheck.settings.AppSettings
import io.github.warikoda.vouchercheck.settings.ThemeMode
import kotlinx.coroutines.launch

private const val REPOSITORY_URL = "https://github.com/WariKoda/VoucherCheck"

private val themeLabels = mapOf(
    ThemeMode.AUTO to R.string.theme_auto,
    ThemeMode.LIGHT to R.string.theme_light,
    ThemeMode.DARK to R.string.theme_dark,
)

private val languageLabels = mapOf(
    AppLanguage.AUTO to R.string.language_auto,
    AppLanguage.EN to R.string.language_en,
    AppLanguage.DE to R.string.language_de,
)

private val noticeResources = listOf(
    R.string.notice_zxing_cpp,
    R.string.notice_tesseract4android,
    R.string.notice_tessdata_fast,
    R.string.notice_androidx,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onThemeChange: (ThemeMode) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onToggleProvider: (ProviderId, Boolean) -> Unit,
    onScreenProtectionChange: (Boolean) -> Unit,
    onAutoReadPinOcrChange: (Boolean) -> Unit,
    onClearWebViewData: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val clearedMessage = stringResource(R.string.settings_webview_cleared)
    val noBrowserMessage = stringResource(R.string.external_no_browser)
    var noticesOpen by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SectionTitle(R.string.settings_theme_title)
            ChoiceRow(ThemeMode.entries, settings.themeMode, themeLabels, onThemeChange)

            SectionTitle(R.string.settings_language_title)
            ChoiceRow(AppLanguage.entries, settings.language, languageLabels, onLanguageChange)

            SectionTitle(R.string.settings_providers_title)
            Text(
                stringResource(R.string.settings_providers_subtitle),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ProviderRegistry.all.forEach { provider ->
                SwitchRow(
                    title = provider.displayName,
                    subtitle = null,
                    checked = provider.id in settings.enabledProviders,
                    onCheckedChange = { onToggleProvider(provider.id, it) },
                )
            }

            SectionTitle(R.string.settings_privacy_title)
            SwitchRow(
                title = stringResource(R.string.settings_flag_secure_title),
                subtitle = stringResource(R.string.settings_flag_secure_subtitle),
                checked = settings.flagSecureEnabled,
                onCheckedChange = onScreenProtectionChange,
            )
            SwitchRow(
                title = stringResource(R.string.settings_ocr_title),
                subtitle = stringResource(R.string.settings_ocr_subtitle),
                checked = settings.autoPinOcrEnabled,
                onCheckedChange = onAutoReadPinOcrChange,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_webview_title), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.settings_webview_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = {
                    onClearWebViewData()
                    scope.launch { snackbar.showSnackbar(clearedMessage) }
                }) { Text(stringResource(R.string.settings_webview_clear)) }
            }

            SectionTitle(R.string.settings_about_title)
            InfoRow(stringResource(R.string.settings_version_label), BuildConfig.VERSION_NAME)
            InfoRow(stringResource(R.string.settings_license_label), stringResource(R.string.settings_license_value))
            InfoRow(
                label = stringResource(R.string.settings_repository_label),
                value = stringResource(R.string.settings_repository_value),
                onClick = {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(REPOSITORY_URL)).addCategory(Intent.CATEGORY_BROWSABLE))
                    } catch (_: ActivityNotFoundException) {
                        scope.launch { snackbar.showSnackbar(noBrowserMessage) }
                    }
                },
            )
            InfoRow(
                label = stringResource(R.string.settings_notices_label),
                value = null,
                onClick = { noticesOpen = true },
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.settings_disclaimer),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (noticesOpen) NoticesDialog(onDismiss = { noticesOpen = false })
}

@Composable
private fun SectionTitle(@StringRes titleRes: Int) {
    Text(
        stringResource(titleRes),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun <T> ChoiceRow(entries: List<T>, selected: T, labels: Map<T, Int>, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        entries.forEachIndexed { index, entry ->
            SegmentedButton(
                selected = entry == selected,
                onClick = { onSelect(entry) },
                shape = SegmentedButtonDefaults.itemShape(index, entries.size),
            ) {
                Text(stringResource(checkNotNull(labels[entry]) { "no label for $entry" }))
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun InfoRow(label: String, value: String?, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (value != null) {
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NoticesDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.notices_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.notices_intro), style = MaterialTheme.typography.bodyMedium)
                noticeResources.forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
                Text(
                    stringResource(R.string.notices_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } },
    )
}
