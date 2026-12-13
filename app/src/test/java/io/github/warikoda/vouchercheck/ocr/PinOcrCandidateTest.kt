// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PinOcrCandidateTest {
    @Test fun exactDigitsBecomeACandidate() =
        assertEquals(PinOcrCandidate("4242", 85), PinOcrCandidate.fromRecognizedText("4242", 85, 4))

    @Test fun whitespaceAndNewlinesAreIgnored() =
        assertEquals("4242", PinOcrCandidate.fromRecognizedText(" 42 42\n", 85, 4)!!.digits)

    @Test fun wrongLengthGivesNull() {
        assertNull(PinOcrCandidate.fromRecognizedText("42421", 90, 4))
        assertNull(PinOcrCandidate.fromRecognizedText("424", 90, 4))
        assertNull(PinOcrCandidate.fromRecognizedText("", 90, 4))
    }

    @Test fun nonDigitsGiveNull() {
        assertNull(PinOcrCandidate.fromRecognizedText("42O2", 90, 4))
        assertNull(PinOcrCandidate.fromRecognizedText("42-2", 90, 4))
    }

    @Test fun confidenceIsClampedIntoRange() {
        assertEquals(100, PinOcrCandidate.fromRecognizedText("4242", 140, 4)!!.meanConfidence)
        assertEquals(0, PinOcrCandidate.fromRecognizedText("4242", -1, 4)!!.meanConfidence)
    }

    @Test fun otherPinLengthsWork() =
        assertEquals("123456", PinOcrCandidate.fromRecognizedText("123 456", 70, 6)!!.digits)

    @Test fun invalidExpectedLengthFailsHard() {
        assertThrows(IllegalArgumentException::class.java) { PinOcrCandidate.fromRecognizedText("4242", 80, 0) }
    }

    @Test fun invalidCandidateFailsHard() {
        assertThrows(IllegalArgumentException::class.java) { PinOcrCandidate("42a2", 80) }
        assertThrows(IllegalArgumentException::class.java) { PinOcrCandidate("", 80) }
        assertThrows(IllegalArgumentException::class.java) { PinOcrCandidate("4242", 101) }
    }
}
