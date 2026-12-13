// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.warikoda.vouchercheck.ui.StatusLabel
import io.github.warikoda.vouchercheck.ui.StatusPresentation
import io.github.warikoda.vouchercheck.ui.theme.statusColors

@Composable
fun StatusPill(presentation: StatusPresentation, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.statusColors
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = colors.container(presentation.tone),
        contentColor = colors.content(presentation.tone),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(presentation.tone.icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = when (val label = presentation.label) {
                    is StatusLabel.Localized -> stringResource(label.resId)
                    is StatusLabel.Verbatim -> label.text
                },
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
