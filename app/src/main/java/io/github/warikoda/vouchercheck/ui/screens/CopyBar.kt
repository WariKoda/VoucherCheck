// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.warikoda.vouchercheck.R
import io.github.warikoda.vouchercheck.card.CardData
import io.github.warikoda.vouchercheck.security.SensitiveClipboard
import kotlinx.coroutines.delay

private const val COPIED_FEEDBACK_MS = 2_000L

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CopyBar(
    card: CardData,
    requiresPin: Boolean,
    clipboard: SensitiveClipboard,
    modifier: Modifier = Modifier,
) {
    var copyCount by remember { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copyCount) {
        if (copyCount == 0) return@LaunchedEffect
        copied = true
        delay(COPIED_FEEDBACK_MS)
        copied = false
    }

    fun copy(action: () -> Unit) {
        action()
        copyCount++
    }

    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (card.part2 != null) {
                    CopyChip(stringResource(R.string.copy_part, 1)) { copy { clipboard.copyNumberPart(card, 0) } }
                    CopyChip(stringResource(R.string.copy_part, 2)) { copy { clipboard.copyNumberPart(card, 1) } }
                } else {
                    CopyChip(stringResource(R.string.copy_card, card.maskedNumber)) { copy { clipboard.copyFullNumber(card) } }
                }
                if (requiresPin) CopyChip(stringResource(R.string.copy_pin)) { copy { clipboard.copyPin(card) } }
            }
            Text(
                text = stringResource(if (copied) R.string.copy_done else R.string.copy_bar_hint),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun FillAgainBar(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            AssistChip(
                onClick = onClick,
                label = { Text(stringResource(R.string.check_fill_again), style = MaterialTheme.typography.labelLarge) },
                leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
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
