// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui.theme

import io.github.warikoda.vouchercheck.settings.ThemeMode
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    private fun channel(value: Long, shift: Int): Double {
        val srgb = ((value shr shift) and 0xFF) / 255.0
        return if (srgb <= 0.04045) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Long) = 0.2126 * channel(color, 16) + 0.7152 * channel(color, 8) + 0.0722 * channel(color, 0)

    private fun contrast(a: Long, b: Long): Double {
        val (high, low) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (high + 0.05) / (low + 0.05)
    }

    @Test fun lightPalettePairsMeetWcagAaForText() = assertAllPairsReadable(VoucherPalette.light)

    @Test fun darkPalettePairsMeetWcagAaForText() = assertAllPairsReadable(VoucherPalette.dark)

    private fun assertAllPairsReadable(palette: ThemePalette) {
        for ((name, pair) in palette.textPairs) {
            val ratio = contrast(pair.first, pair.second)
            assertTrue("$name has contrast ${"%.2f".format(ratio)}", ratio >= 4.5)
        }
    }

    @Test fun surfaceAndPrimaryFollowTheDesign() {
        assertEquals(0xFFFAF8F4, VoucherPalette.light.surface)
        assertEquals(0xFF121417, VoucherPalette.dark.surface)
        assertEquals(0xFF0D6E5E, VoucherPalette.light.primary)
        assertEquals(0xFF5CD6BE, VoucherPalette.dark.primary)
    }

    @Test fun themeModeResolvesAgainstTheSystemOnlyWhenAuto() {
        assertEquals(true, ThemeMode.AUTO.resolveDark(true))
        assertEquals(false, ThemeMode.AUTO.resolveDark(false))
        assertEquals(false, ThemeMode.LIGHT.resolveDark(true))
        assertEquals(true, ThemeMode.DARK.resolveDark(false))
    }

    @Test fun tabularNumeralsUseTheTnumFeature() {
        assertEquals("tnum", TABULAR_NUMERALS)
        assertEquals("tnum", VoucherTypography.displayLarge.fontFeatureSettings)
    }
}
