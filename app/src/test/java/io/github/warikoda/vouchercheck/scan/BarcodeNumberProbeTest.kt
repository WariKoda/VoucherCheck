// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.scan

import io.github.warikoda.vouchercheck.card.CardValidationReason
import io.github.warikoda.vouchercheck.provider.ProviderId
import io.github.warikoda.vouchercheck.provider.ProviderRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class BarcodeNumberProbeTest {
    private fun valid(id: ProviderId, raw: String) =
        BarcodeNumberProbe.probe(ProviderRegistry[id], raw) as NumberProbeResult.Valid

    @Test fun lidlGs1BarcodeYieldsTheSerial() {
        val result = valid(ProviderId.LIDL, "(01)04067534010000(90)013900000000000043")
        assertEquals("013900000000000043", result.number.number)
        assertEquals("•••• 0043", result.number.maskedNumber)
    }

    @Test fun edekaBarcodeYieldsBothPartsEvenThoughAPinIsRequired() {
        val result = valid(ProviderId.EDEKA, "01040415781234562112345678901234")
        assertEquals("123456", result.number.part1)
        assertEquals("12345678901234", result.number.part2)
    }

    @Test fun budniNeedsNoPin() {
        assertEquals("12345", valid(ProviderId.BUDNI, "(01)04041578112345(21)12345678901234").number.part1)
    }

    @Test fun foreignEanIsRejected() {
        val result = BarcodeNumberProbe.probe(ProviderRegistry[ProviderId.LIDL], "4006381333931")
        assertEquals(NumberProbeResult.Invalid(CardValidationReason.WRONG_LENGTH), result)
        assertFalse(BarcodeNumberProbe.isValid(ProviderRegistry[ProviderId.LIDL], "4006381333931"))
    }

    @Test fun nonDigitPayloadIsRejectedWithItsReason() {
        assertEquals(
            NumberProbeResult.Invalid(CardValidationReason.INVALID_CHARACTERS),
            BarcodeNumberProbe.probe(ProviderRegistry[ProviderId.LIDL], "https://example.com/card"),
        )
    }

    @Test fun emptyPayloadIsRejected() {
        assertEquals(
            NumberProbeResult.Invalid(CardValidationReason.EMPTY_NUMBER),
            BarcodeNumberProbe.probe(ProviderRegistry[ProviderId.LIDL], "  "),
        )
    }

    @Test fun singlePartNumbersHaveNoSecondPart() {
        assertNull(valid(ProviderId.LIDL, "013900000000000043").number.part2)
    }
}
