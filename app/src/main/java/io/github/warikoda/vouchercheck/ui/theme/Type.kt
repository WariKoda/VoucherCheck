// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

const val TABULAR_NUMERALS = "tnum"

fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = TABULAR_NUMERALS)

private val base = Typography()

val VoucherTypography = Typography(
    displayLarge = base.displayLarge.copy(fontSize = 48.sp, lineHeight = 56.sp, fontWeight = FontWeight.SemiBold).tabular(),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)
