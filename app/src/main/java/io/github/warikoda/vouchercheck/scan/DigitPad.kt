// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.scan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.warikoda.vouchercheck.R
import io.github.warikoda.vouchercheck.card.CardValidationReason
import io.github.warikoda.vouchercheck.card.NumberFormat
import io.github.warikoda.vouchercheck.provider.ProviderConfig

private val KEY_HEIGHT = 64.dp
private val BOX_HEIGHT = 72.dp
private const val MAX_MANUAL_INPUT = 64

/** Digit boxes plus keypad. Tapping a box selects it; the next key replaces that digit. */
@Composable
fun DigitPad(
    state: PinEntryState,
    onStateChange: (PinEntryState) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PinDigitBoxes(state, onSelect = { onStateChange(state.select(it)) })
        NumericKeypad(
            onDigit = { onStateChange(state.inputDigit(it)) },
            onBackspace = { onStateChange(state.backspace()) },
            onClear = { onStateChange(state.clear()) },
        )
    }
}

@Composable
fun PinDigitBoxes(state: PinEntryState, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val emptyLabel = stringResource(R.string.scanner_pin_digit_empty)
    val selectedLabel = stringResource(R.string.scanner_pin_digit_selected)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (index in 0 until state.length) {
            val digit = state.digitAt(index)
            val selected = state.selectedIndex == index
            val description = stringResource(
                R.string.scanner_pin_digit_description, index + 1, state.length,
                digit?.toString() ?: emptyLabel,
            ) + if (selected) ", $selectedLabel" else ""
            Surface(
                onClick = { onSelect(index) },
                modifier = Modifier
                    .weight(1f)
                    .height(BOX_HEIGHT)
                    .clearAndSetSemantics { contentDescription = description },
                shape = RoundedCornerShape(12.dp),
                color = when {
                    selected -> MaterialTheme.colorScheme.primaryContainer
                    state.suggested -> MaterialTheme.colorScheme.tertiaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                },
                border = BorderStroke(
                    if (selected) 3.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                ),
            ) {
                Text(
                    text = digit?.toString().orEmpty(),
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
fun NumericKeypad(
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in listOf("123", "456", "789")) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (digit in row) KeypadButton(digit.toString(), Modifier.weight(1f), onClick = { onDigit(digit) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeypadButton(stringResource(R.string.scanner_keypad_clear), Modifier.weight(1f), onClick = onClear)
            KeypadButton("0", Modifier.weight(1f), onClick = { onDigit('0') })
            val backspaceDescription = stringResource(R.string.scanner_keypad_backspace)
            KeypadButton("⌫", Modifier.weight(1f), onClick = onBackspace, description = backspaceDescription)
        }
    }
}

@Composable
private fun KeypadButton(label: String, modifier: Modifier, onClick: () -> Unit, description: String? = null) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier
            .height(KEY_HEIGHT)
            .then(if (description != null) Modifier.clearAndSetSemantics { contentDescription = description } else Modifier),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(0.dp),
    ) {
        Text(label, style = MaterialTheme.typography.titleLarge, maxLines = 1)
    }
}

/**
 * Card number input for damaged barcodes. Providers with two-part numbers (EDEKA, Budni) get one
 * field per part; the parts concatenate into the raw number `BarcodeParser` accepts. Other
 * providers get one field for the printed number or a GS1 string.
 */
@Composable
fun ManualNumberEntry(
    provider: ProviderConfig,
    part1: String,
    part2: String,
    onChange: (part1: String, part2: String) -> Unit,
    modifier: Modifier = Modifier,
    singleFieldLabel: String = stringResource(R.string.scanner_manual_number_label),
) {
    val format = provider.numberFormat
    val numeric = format !is NumberFormat.FreeText
    val keyboard = KeyboardOptions(
        keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
        autoCorrectEnabled = false,
    )

    val raw = part1 + part2
    val probe = if (raw.isBlank()) null else BarcodeNumberProbe.probe(provider, raw)
    val reason = (probe as? NumberProbeResult.Invalid)?.reason
    val error = when (reason) {
        CardValidationReason.INVALID_CHARACTERS -> stringResource(R.string.scanner_manual_error_chars)
        CardValidationReason.WRONG_PREFIX -> stringResource(R.string.scanner_manual_error_prefix)
        else -> null
    }
    val valid = probe is NumberProbeResult.Valid
    val validDescription = stringResource(R.string.scanner_manual_valid)
    val validIcon: @Composable (() -> Unit)? = if (valid) {
        { Icon(Icons.Default.Check, contentDescription = validDescription) }
    } else null

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (format is NumberFormat.FixedPrefixSplit) {
            OutlinedTextField(
                value = part1,
                onValueChange = { onChange(it.digitsOnly(), part2) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.scanner_manual_part1_label, format.firstLength)) },
                singleLine = true,
                keyboardOptions = keyboard,
                isError = error != null,
            )
            OutlinedTextField(
                value = part2,
                onValueChange = { onChange(part1, it.digitsOnly()) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.scanner_manual_part2_label, format.secondLength)) },
                singleLine = true,
                keyboardOptions = keyboard,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                trailingIcon = validIcon,
            )
        } else {
            OutlinedTextField(
                value = part1,
                onValueChange = { onChange(if (numeric) it.numberInput() else it.take(MAX_MANUAL_INPUT), "") },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(singleFieldLabel) },
                singleLine = true,
                keyboardOptions = keyboard,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                trailingIcon = validIcon,
            )
        }
    }
}

private fun String.digitsOnly() = filter { it in '0'..'9' }.take(MAX_MANUAL_INPUT)

/** Digits plus the parentheses and spaces of a printed GS1 string. */
private fun String.numberInput() = filter { it in '0'..'9' || it == '(' || it == ')' || it == ' ' }.take(MAX_MANUAL_INPUT)
