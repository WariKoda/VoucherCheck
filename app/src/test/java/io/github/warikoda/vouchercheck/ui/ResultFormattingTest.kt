// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui

import io.github.warikoda.vouchercheck.R
import io.github.warikoda.vouchercheck.card.BarcodeParser
import io.github.warikoda.vouchercheck.card.CardValidationResult
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.result.BalanceParser
import io.github.warikoda.vouchercheck.result.CardStatus
import io.github.warikoda.vouchercheck.result.SessionTally
import io.github.warikoda.vouchercheck.ui.theme.StatusTone
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultFormattingTest {
    private val card = (BarcodeParser.parse(ProviderId.LIDL, "013900000000000043", "4242") as CardValidationResult.Valid).card

    @Test fun balanceUsesGermanGroupingAndEuroSuffix() {
        val result = BalanceParser.parse(card, "1.234,56 €")
        assertEquals("1.234,56 €", ResultFormatting.balance(result, Locale.GERMANY))
    }

    @Test fun balanceUsesEnglishGroupingAndEuroPrefix() {
        val result = BalanceParser.parse(card, "1.234,56 €")
        assertEquals("€1,234.56", ResultFormatting.balance(result, Locale.US))
    }

    @Test fun unreadableAmountStaysVerbatim() {
        val result = BalanceParser.parse(card, "25 €")
        assertEquals("25 €", ResultFormatting.balance(result, Locale.GERMANY))
        assertEquals("25 €", ResultFormatting.balance(result, Locale.US))
    }

    @Test fun expiryFollowsTheLocale() {
        val date = LocalDate.of(2027, 1, 31)
        assertEquals("31.01.2027", ResultFormatting.expiry(date, Locale.GERMANY))
        assertEquals("Jan 31, 2027", ResultFormatting.expiry(date, Locale.US))
    }

    @Test fun expiryParsedFromThePageIsFormatted() {
        val result = BalanceParser.parse(card, "5,00 €", expiry = "Gültig bis: 31.12.2027")
        assertEquals("31.12.2027", ResultFormatting.expiry(checkNotNull(result.expiry), Locale.GERMANY))
    }

    @Test fun resultKeepsOnlyTheMaskedCardNumber() {
        val result = BalanceParser.parse(card, "5,00 €")
        assertEquals("•••• 0043", result.maskedNumber)
        assertFalse(result.toString().contains(card.number))
        assertFalse(result.toString().contains("4242"))
    }

    @Test fun tallyTotalAndLineJoinWithMiddleDot() {
        fun cardNumbered(number: String) =
            (BarcodeParser.parse(ProviderId.LIDL, number, "4242") as CardValidationResult.Valid).card
        val tally = SessionTally.EMPTY
            .add(BalanceParser.parse(card, "12,34 €"))
            .add(BalanceParser.parse(cardNumbered("999999999999999999"), "50,00 €"))
            .add(BalanceParser.parse(cardNumbered("888888888888888888"), "25 €"))
        assertEquals("62,34 €", ResultFormatting.total(tally, Locale.GERMANY))
        assertEquals("€62.34", ResultFormatting.total(tally, Locale.US))
        assertEquals("3 cards · €62.34 · 1 unreadable", ResultFormatting.tallyLine("3 cards", "€62.34", "1 unreadable"))
        assertEquals("1 Karte · 5,00 €", ResultFormatting.tallyLine("1 Karte", "5,00 €", null))
    }

    @Test fun unknownStatusIsRenderedVerbatimInANeutralPill() {
        val presentation = ResultFormatting.status(CardStatus.UNKNOWN("Ready, not redeemed"))
        assertEquals(StatusTone.NEUTRAL, presentation.tone)
        assertEquals(StatusLabel.Verbatim("Ready, not redeemed"), presentation.label)
    }

    @Test fun unknownStatusSurvivesParsingWithoutRewording() {
        val result = BalanceParser.parse(card, "5,00 €", status = "Ready, not redeemed")
        val presentation = ResultFormatting.status(checkNotNull(result.status))
        assertEquals(StatusLabel.Verbatim("Ready, not redeemed"), presentation.label)
    }

    @Test fun knownStatusesUseLocalizedLabelsAndSemanticTones() {
        val expected = mapOf(
            CardStatus.ACTIVE to (StatusTone.SUCCESS to R.string.status_active),
            CardStatus.INACTIVE to (StatusTone.NEUTRAL to R.string.status_inactive),
            CardStatus.EMPTY to (StatusTone.WARNING to R.string.status_empty),
            CardStatus.EXPIRED to (StatusTone.ERROR to R.string.status_expired),
            CardStatus.BLOCKED to (StatusTone.ERROR to R.string.status_blocked),
        )
        for ((status, pair) in expected) {
            val presentation = ResultFormatting.status(status)
            assertEquals(pair.first, presentation.tone)
            assertEquals(StatusLabel.Localized(pair.second), presentation.label)
        }
    }

    @Test fun germanStatusWordsMapToKnownStatuses() {
        assertEquals(CardStatus.ACTIVE, BalanceParser.parseStatus("Aktiv"))
        assertTrue(BalanceParser.parseStatus("Fast aufgebraucht") is CardStatus.UNKNOWN)
    }
}
