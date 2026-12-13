// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.warikoda.vouchercheck.R
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import io.github.warikoda.vouchercheck.result.BalanceResult
import io.github.warikoda.vouchercheck.result.SessionTally
import io.github.warikoda.vouchercheck.ui.ResultFormatting
import io.github.warikoda.vouchercheck.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultScreen(
    result: BalanceResult,
    wasDuplicate: Boolean,
    previousResult: BalanceResult?,
    tally: SessionTally,
    onScanNext: () -> Unit,
    onSwitchProvider: () -> Unit,
    onEndSession: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val provider = ProviderRegistry[result.providerId]

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(provider.displayName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = onScanNext, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                        Text(stringResource(R.string.result_scan_next), style = MaterialTheme.typography.titleMedium)
                    }
                    OutlinedButton(onClick = onSwitchProvider, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        Text(stringResource(R.string.result_switch_provider))
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (wasDuplicate) DuplicateBanner(previousResult, locale)
            BalanceCard(result, locale)
            SessionCard(tally, onEndSession, locale)
        }
    }
}

@Composable
private fun DuplicateBanner(previous: BalanceResult?, locale: java.util.Locale) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.result_duplicate_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.result_duplicate_body), style = MaterialTheme.typography.bodyMedium)
            previous?.let {
                Text(
                    stringResource(R.string.result_duplicate_previous, ResultFormatting.balance(it, locale)),
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                )
            }
        }
    }
}

@Composable
private fun BalanceCard(result: BalanceResult, locale: java.util.Locale) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.result_balance_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(ResultFormatting.balance(result, locale), style = MaterialTheme.typography.displayLarge)
            if (result.amount == null) {
                Text(
                    stringResource(R.string.result_amount_unreadable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            result.status?.let { StatusPill(ResultFormatting.status(it)) }
            HorizontalDivider()
            result.expiry?.let { DetailRow(stringResource(R.string.result_expiry_label), ResultFormatting.expiry(it, locale)) }
            DetailRow(stringResource(R.string.result_card_label), result.maskedNumber)
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.titleMedium.tabular())
    }
}

@Composable
private fun SessionCard(tally: SessionTally, onEndSession: () -> Unit, locale: java.util.Locale) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.result_session_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(tallyText(tally), style = MaterialTheme.typography.titleLarge.tabular())
            HorizontalDivider()
            tally.results.asReversed().forEach { entry ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(entry.maskedNumber, style = MaterialTheme.typography.bodyLarge.tabular())
                        Text(
                            ProviderRegistry[entry.providerId].displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(ResultFormatting.balance(entry, locale), style = MaterialTheme.typography.bodyLarge.tabular())
                }
            }
            TextButton(onClick = onEndSession) { Text(stringResource(R.string.tally_end_session)) }
        }
    }
}
