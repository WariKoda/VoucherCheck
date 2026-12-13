package io.github.warikoda.vouchercheck.result

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class BalanceParserTest {
    @Test fun amountsParseExactlyInCents() {
        for (raw in listOf("12,34 €", "12.34 EUR", "EUR 12,34", "Restguthaben: 12,34\u00a0€")) {
            assertEquals(MoneyAmount(1234), BalanceParser.parseAmount(raw))
        }
        assertEquals(MoneyAmount(123456), BalanceParser.parseAmount("1.234,56 €"))
        assertEquals("12,34 €", MoneyAmount(1234).format(Locale.GERMANY).replace('\u00a0', ' '))
        for (raw in listOf("12.34 USD", "12,3", "", "1.23.456,78 €", "92233720368547758,08")) {
            assertNull(BalanceParser.parseAmount(raw))
        }
    }

    @Test fun datesRequireARealCalendarDate() {
        val date = LocalDate.of(2028, 2, 29)
        assertEquals(date, BalanceParser.parseExpiry("Gültig bis: 29.02.2028"))
        assertEquals(date, BalanceParser.parseExpiry("2028-02-29"))
        assertNull(BalanceParser.parseExpiry("29.02.2027"))
    }

    @Test fun statusUsesKnownLabelsAndPreservesUnknownInputVerbatim() {
        assertEquals(CardStatus.ACTIVE, BalanceParser.parseStatus("Status: Aktiv"))
        assertEquals(CardStatus.EMPTY, BalanceParser.parseStatus("Leer"))
        assertEquals(CardStatus.BLOCKED, BalanceParser.parseStatus("Gesperrt"))
        assertEquals(CardStatus.EXPIRED, BalanceParser.parseStatus("Abgelaufen"))
        assertEquals(CardStatus.UNKNOWN(" Ready, not redeemed "), BalanceParser.parseStatus(" Ready, not redeemed "))
    }
}
