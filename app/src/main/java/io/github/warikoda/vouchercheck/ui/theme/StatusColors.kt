// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

enum class StatusTone(val icon: ImageVector) {
    SUCCESS(Icons.Filled.CheckCircle),
    WARNING(Icons.Filled.Warning),
    ERROR(Icons.Filled.Close),
    NEUTRAL(Icons.Filled.Info),
}

@ConsistentCopyVisibility
data class StatusColors internal constructor(
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val neutralContainer: Color,
    val onNeutralContainer: Color,
) {
    fun container(tone: StatusTone): Color = when (tone) {
        StatusTone.SUCCESS -> successContainer
        StatusTone.WARNING -> warningContainer
        StatusTone.ERROR -> errorContainer
        StatusTone.NEUTRAL -> neutralContainer
    }

    fun content(tone: StatusTone): Color = when (tone) {
        StatusTone.SUCCESS -> onSuccessContainer
        StatusTone.WARNING -> onWarningContainer
        StatusTone.ERROR -> onErrorContainer
        StatusTone.NEUTRAL -> onNeutralContainer
    }

    companion object {
        fun from(palette: ThemePalette) = StatusColors(
            successContainer = Color(palette.successContainer),
            onSuccessContainer = Color(palette.onSuccessContainer),
            warningContainer = Color(palette.warningContainer),
            onWarningContainer = Color(palette.onWarningContainer),
            errorContainer = Color(palette.errorContainer),
            onErrorContainer = Color(palette.onErrorContainer),
            neutralContainer = Color(palette.surfaceVariant),
            onNeutralContainer = Color(palette.onSurfaceVariant),
        )
    }
}

internal val LocalStatusColors = staticCompositionLocalOf<StatusColors> {
    error("VoucherCheckTheme is missing")
}

val MaterialTheme.statusColors: StatusColors
    @Composable @ReadOnlyComposable get() = LocalStatusColors.current
