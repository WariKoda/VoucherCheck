package io.github.warikoda.vouchercheck.card

import io.github.warikoda.vouchercheck.provider.ProviderId.*
import org.junit.Assert.*
import org.junit.Test

class BarcodeParserTest {
    @Test fun lidlAcceptsBothGenerationsWithOrWithoutGs1() {
        val samples = listOf("90" to "013900000000000043", "91" to "80000120123456789012")
        for ((ai, number) in samples) {
            for (raw in listOf(number, ai + number, "($ai)$number",
                "(01)04067534010000($ai)$number", "0104067534010000\u001D$ai$number",
                "\u001D$ai\u001D$number")) {
                assertEquals(number, (BarcodeParser.parse(LIDL, raw) as CardValidationResult.Valid).card.number)
            }
        }
        assertTrue(BarcodeParser.parse(LIDL, "(90)80000120123456789012") is CardValidationResult.Invalid)
    }

    @Test fun edekaAcceptsBarcodePrintedAndPrefixlessNumbers() {
        for (raw in listOf("01040415781234562112345678901234", "(01)04041578123456\u001D (21)12345678901234",
            "404157812345612345678901234", "12345612345678901234")) {
            val card = (BarcodeParser.parse(EDEKA, raw, "4242") as CardValidationResult.Valid).card
            assertEquals("123456", card.part1)
            assertEquals("12345678901234", card.part2)
            assertEquals("12345612345678901234", card.number)
        }
        assertTrue(BarcodeParser.parse(EDEKA, "01040415781234562212345678901234", "4242") is CardValidationResult.Invalid)
    }

    @Test fun budniExtractsTwoPartsWithoutPin() {
        val card = (BarcodeParser.parse(BUDNI, "(01)04041578112345(21)12345678901234") as CardValidationResult.Valid).card
        assertEquals("12345", card.part1)
        assertEquals("12345678901234", card.part2)
        assertNull(card.pin)
        assertTrue(BarcodeParser.parse(BUDNI, card.number, "4242") is CardValidationResult.Invalid)
    }

    @Test fun documentsDetermineOtherFormats() {
        for ((id, raw, pin) in listOf(
            Triple(ALDI, "10000000003502512880000000117100001519", "1234"),
            Triple(ALDI_NORD_EINKAUF, "AB12 CD34", "1234"),
            Triple(DM, "12345678", "1234"),
            Triple(DM, "905100123456789012345678", "1234"),
            Triple(ACTION, "AB12CD34", null),
            Triple(WOOLWORTH, "AB12", null),
            Triple(MUELLER, "1234567890123456", "1234"),
        )) {
            assertTrue(id.name, BarcodeParser.parse(id, raw, pin) is CardValidationResult.Valid)
            assertTrue(id.name, BarcodeParser.parse(id, raw.take(2), pin) is CardValidationResult.Invalid)
        }
    }

    @Test fun pinValidationRequiresAsciiDigitsAndEnforcesProviderPolicy() {
        for (pin in listOf("123", "12345", "１２３４", "12 34", "12a4", "")) {
            assertEquals(CardValidationResult.Invalid(CardValidationReason.INVALID_PIN),
                BarcodeParser.parse(LIDL, "013900000000000043", pin))
        }
        assertEquals(CardValidationResult.Invalid(CardValidationReason.MISSING_PIN),
            BarcodeParser.parse(EDEKA, "12345612345678901234"))
        assertTrue(BarcodeParser.parse(DM, "１２３４５６７８", "4242") is CardValidationResult.Invalid)
        assertEquals("4242", BarcodeParser.formatPin(" 4242 "))
    }

    @Test fun maskingHidesShortNumbersAndPin() {
        assertEquals("••••", CardMasker.mask("1234"))
        assertEquals("••••", CardMasker.mask(""))
        val result = BarcodeParser.parse(LIDL, "013900000000000043", "4242")
        assertTrue(result.toString().contains("•••• 0043"))
        assertFalse(result.toString().contains("4242"))
        assertFalse(result.toString().contains("013900"))
    }
}
