// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.warikoda.vouchercheck.R
import io.github.warikoda.vouchercheck.card.CardData
import io.github.warikoda.vouchercheck.security.SensitiveClipboard

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CopyBar(
    card: CardData,
    requiresPin: Boolean,
    clipboard: SensitiveClipboard,
    onCopied: () -> Unit,
    onRefill: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    fun copy(action: () -> Unit) {
        action()
        onCopied()
    }

    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        FlowRow(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            if (card.part2 != null) {
                CopyChip(stringResource(R.string.copy_part, 1)) { copy { clipboard.copyNumberPart(card, 0) } }
                CopyChip(stringResource(R.string.copy_part, 2)) { copy { clipboard.copyNumberPart(card, 1) } }
            } else {
                CopyChip(stringResource(R.string.copy_card)) { copy { clipboard.copyFullNumber(card) } }
            }
            if (requiresPin) CopyChip(stringResource(R.string.copy_pin)) { copy { clipboard.copyPin(card) } }
            if (onRefill != null) {
                AssistChip(
                    onClick = onRefill,
                    label = { Text(stringResource(R.string.check_fill_again), style = MaterialTheme.typography.labelLarge) },
                    leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
            }
        }
    }
}

@Composable
private fun CopyChip(label: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        leadingIcon = {
            Icon(painterResource(R.drawable.ic_content_copy), contentDescription = null, modifier = Modifier.size(18.dp))
        },
    )
}
