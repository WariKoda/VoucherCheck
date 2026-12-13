// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui

import androidx.annotation.StringRes
import io.github.warikoda.vouchercheck.R
import io.github.warikoda.vouchercheck.result.BalanceResult
import io.github.warikoda.vouchercheck.result.CardStatus
import io.github.warikoda.vouchercheck.result.MoneyAmount
import io.github.warikoda.vouchercheck.result.SessionTally
import io.github.warikoda.vouchercheck.ui.theme.StatusTone
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

sealed interface StatusLabel {
    data class Localized(@StringRes val resId: Int) : StatusLabel
    data class Verbatim(val text: String) : StatusLabel
}

data class StatusPresentation(val tone: StatusTone, val label: StatusLabel)

object ResultFormatting {
    const val TALLY_SEPARATOR = " · "

    fun balance(result: BalanceResult, locale: Locale): String =
        result.amount?.format(locale) ?: checkNotNull(result.unreadableAmount) { "result has neither amount nor raw text" }

    fun total(tally: SessionTally, locale: Locale): String = MoneyAmount(tally.totalCents).format(locale)

    fun expiry(date: LocalDate, locale: Locale): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)

    fun tallyLine(cards: String, total: String, unreadable: String?): String =
        listOfNotNull(cards, total, unreadable).joinToString(TALLY_SEPARATOR)

    fun status(status: CardStatus): StatusPresentation = when (status) {
        CardStatus.ACTIVE -> StatusPresentation(StatusTone.SUCCESS, StatusLabel.Localized(R.string.status_active))
        CardStatus.INACTIVE -> StatusPresentation(StatusTone.NEUTRAL, StatusLabel.Localized(R.string.status_inactive))
        CardStatus.EMPTY -> StatusPresentation(StatusTone.WARNING, StatusLabel.Localized(R.string.status_empty))
        CardStatus.EXPIRED -> StatusPresentation(StatusTone.ERROR, StatusLabel.Localized(R.string.status_expired))
        CardStatus.BLOCKED -> StatusPresentation(StatusTone.ERROR, StatusLabel.Localized(R.string.status_blocked))
        is CardStatus.UNKNOWN -> StatusPresentation(StatusTone.NEUTRAL, StatusLabel.Verbatim(status.rawLabel))
    }
}
