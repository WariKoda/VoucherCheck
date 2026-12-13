package io.github.warikoda.vouchercheck.result

import io.github.warikoda.vouchercheck.card.BarcodeParser
import io.github.warikoda.vouchercheck.card.CardValidationResult
import io.github.warikoda.vouchercheck.provider.ProviderId
import org.junit.Assert.*
import org.junit.Test

class CardFingerprintTest {
    private val number = "999999999999999999"

    @Test fun sameNumberYieldsSameSha256Hex() {
        val fingerprint = checkNotNull(CardFingerprint.of(ProviderId.LIDL, number))
        assertEquals(fingerprint, CardFingerprint.of(ProviderId.LIDL, number))
        assertTrue(Regex("[0-9a-f]{64}").matches(fingerprint))
        assertFalse(fingerprint.contains(number))
    }

    @Test fun whitespaceAndSeparatorsAreIgnored() {
        assertEquals(
            CardFingerprint.of(ProviderId.LIDL, number),
            CardFingerprint.of(ProviderId.LIDL, " 9999 9999-9999\u001D9999 99 "),
        )
    }

    @Test fun differentNumbersDiffer() {
        assertNotEquals(CardFingerprint.of(ProviderId.LIDL, number), CardFingerprint.of(ProviderId.LIDL, "999999999999999998"))
    }

    @Test fun providerScopesTheFingerprint() {
        assertNotEquals(CardFingerprint.of(ProviderId.LIDL, number), CardFingerprint.of(ProviderId.ALDI, number))
    }

    @Test fun lettersStayDistinctForFreeTextNumbers() {
        assertNotEquals(CardFingerprint.of(ProviderId.ACTION, "AB12345678"), CardFingerprint.of(ProviderId.ACTION, "CD12345678"))
        assertEquals(CardFingerprint.of(ProviderId.ACTION, "AB12345678"), CardFingerprint.of(ProviderId.ACTION, "ab12 3456 78"))
    }

    @Test fun numbersWithoutDigitsHaveNoFingerprint() {
        assertNull(CardFingerprint.of(ProviderId.LIDL, ""))
        assertNull(CardFingerprint.of(ProviderId.LIDL, "   "))
        assertNull(CardFingerprint.of(ProviderId.ACTION, "ABCD-EFGH"))
    }

    @Test fun cardDataOverloadMatchesTheNumberOverload() {
        val card = (BarcodeParser.parse(ProviderId.LIDL, number, "0000") as CardValidationResult.Valid).card
        assertEquals(CardFingerprint.of(ProviderId.LIDL, number), CardFingerprint.of(card))
        assertFalse(BalanceParser.parse(card, "1,00 €").toString().contains("0000"))
    }
}
