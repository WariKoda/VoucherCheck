// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.warikoda.vouchercheck.R
import io.github.warikoda.vouchercheck.result.MoneyAmount
import io.github.warikoda.vouchercheck.ui.ManualResult
import io.github.warikoda.vouchercheck.ui.ManualResultInput
import io.github.warikoda.vouchercheck.ui.ManualStatus
import io.github.warikoda.vouchercheck.ui.theme.tabular

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManualResultDialog(onDismiss: () -> Unit, onConfirm: (ManualResult) -> Unit) {
    var input by remember { mutableStateOf(ManualResultInput()) }
    val result = input.toResult()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.manual_result_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.manual_result_body), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = input.balance,
                    onValueChange = { input = input.copy(balance = it) },
                    label = { Text(stringResource(R.string.manual_result_balance_label)) },
                    suffix = { Text(MoneyAmount(0).currency) },
                    isError = input.balance.isNotEmpty() && !input.balanceValid,
                    supportingText = {
                        if (input.balance.isNotEmpty() && !input.balanceValid) {
                            Text(stringResource(R.string.manual_result_balance_error))
                        }
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleMedium.tabular(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text(stringResource(R.string.manual_result_status_label), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ManualStatus.entries.forEach { status ->
                        FilterChip(
                            selected = input.status == status,
                            onClick = { input = input.copy(status = status.takeIf { input.status != it }) },
                            label = { Text(stringResource(status.labelRes)) },
                        )
                    }
                }
                OutlinedTextField(
                    value = input.expiry,
                    onValueChange = { input = input.copy(expiry = it) },
                    label = { Text(stringResource(R.string.manual_result_expiry_label)) },
                    placeholder = { Text(stringResource(R.string.manual_result_expiry_hint)) },
                    isError = !input.expiryValid,
                    supportingText = { if (!input.expiryValid) Text(stringResource(R.string.manual_result_expiry_error)) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.tabular(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { result?.let(onConfirm) }, enabled = result != null) {
                Text(stringResource(R.string.manual_result_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}
