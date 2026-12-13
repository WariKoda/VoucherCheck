// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ui

import io.github.warikoda.vouchercheck.card.BarcodeParser
import io.github.warikoda.vouchercheck.card.CardValidationResult
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.result.BalanceParser
import io.github.warikoda.vouchercheck.result.CardStatus
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualResultInputTest {
    private val card = (BarcodeParser.parse(ProviderId.LIDL, "013900000000000043", "4242") as CardValidationResult.Valid).card

    @Test fun acceptsCommaAndDotDecimals() {
        assertEquals("25,50 €", ManualResultInput(balance = "25,50").toResult()?.balance)
        assertEquals("25,50 €", ManualResultInput(balance = "25.5").toResult()?.balance)
        assertEquals("25,00 €", ManualResultInput(balance = " 25 ").toResult()?.balance)
        assertEquals("0,00 €", ManualResultInput(balance = "0").toResult()?.balance)
    }

    @Test fun rejectsAmountsThatCannotBeRead() {
        for (text in listOf("", "abc", "1.234,56", "-5,00", "5,001", "5 €")) {
            assertNull(text, ManualResultInput(balance = text).toResult())
        }
    }

    @Test fun expiryIsOptionalButMustBeAValidDate() {
        assertTrue(ManualResultInput(balance = "5", expiry = "").expiryValid)
        assertEquals("31.12.2027", ManualResultInput(balance = "5", expiry = " 31.12.2027 ").toResult()?.expiry)
        assertFalse(ManualResultInput(balance = "5", expiry = "31.02.2027").expiryValid)
        assertNull(ManualResultInput(balance = "5", expiry = "morgen").toResult())
    }

    @Test fun resultFeedsTheBalanceParserLikeAPageResult() {
        val manual = checkNotNull(ManualResultInput("25,50", ManualStatus.EXPIRED, "31.12.2027").toResult())
        val balance = BalanceParser.parse(card, manual.balance, manual.status, manual.expiry)
        assertEquals(2550L, balance.amount?.cents)
        assertEquals(CardStatus.EXPIRED, balance.status)
        assertEquals(LocalDate.of(2027, 12, 31), balance.expiry)
    }

    @Test fun everyManualStatusMapsToTheMatchingCardStatus() {
        val expected = mapOf(
            ManualStatus.ACTIVE to CardStatus.ACTIVE,
            ManualStatus.EMPTY to CardStatus.EMPTY,
            ManualStatus.EXPIRED to CardStatus.EXPIRED,
            ManualStatus.BLOCKED to CardStatus.BLOCKED,
        )
        assertEquals(expected.keys, ManualStatus.entries.toSet())
        for ((manual, status) in expected) assertEquals(status, BalanceParser.parseStatus(manual.raw))
    }

    @Test fun statusIsOptional() {
        assertNull(ManualResultInput(balance = "5").toResult()?.status)
    }
}
