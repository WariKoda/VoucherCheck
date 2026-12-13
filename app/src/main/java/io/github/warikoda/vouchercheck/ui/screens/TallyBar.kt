// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import io.github.warikoda.vouchercheck.R
import io.github.warikoda.vouchercheck.result.SessionTally
import io.github.warikoda.vouchercheck.ui.ResultFormatting

@Composable
internal fun tallyText(tally: SessionTally): String {
    val locale = LocalConfiguration.current.locales[0]
    val cards = pluralStringResource(R.plurals.tally_cards, tally.cardCount, tally.cardCount)
    val unreadable = tally.unreadableCount.takeIf { it > 0 }
        ?.let { pluralStringResource(R.plurals.tally_unreadable, it, it) }
    return ResultFormatting.tallyLine(cards, ResultFormatting.total(tally, locale), unreadable)
}
