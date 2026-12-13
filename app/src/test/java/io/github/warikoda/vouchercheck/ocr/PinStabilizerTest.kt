// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PinStabilizerTest {
    private fun reading(digits: String, confidence: Int) = PinOcrCandidate(digits, confidence)

    @Test fun sameReadingTwiceLocks() {
        val stabilizer = PinStabilizer()
        assertNull(stabilizer.offer(reading("4242", 80)))
        assertEquals(reading("4242", 80), stabilizer.offer(reading("4242", 80)))
    }

    @Test fun lockedConfidenceIsTheMeanOfTheAgreeingFrames() {
        val stabilizer = PinStabilizer()
        stabilizer.offer(reading("4242", 70))
        assertEquals(reading("4242", 80), stabilizer.offer(reading("4242", 90)))
    }

    @Test fun differentReadingsDoNotLock() {
        val stabilizer = PinStabilizer()
        assertNull(stabilizer.offer(reading("4242", 80)))
        assertNull(stabilizer.offer(reading("4248", 80)))
    }

    @Test fun agreementCountsInsideTheSlidingWindowEvenWithAMisreadBetween() {
        val stabilizer = PinStabilizer()
        assertNull(stabilizer.offer(reading("4242", 80)))
        assertNull(stabilizer.offer(reading("4248", 80)))
        assertEquals("4242", stabilizer.offer(reading("4242", 80))!!.digits)
    }

    @Test fun readingsThatFellOutOfTheWindowNoLongerCount() {
        val stabilizer = PinStabilizer(windowSize = 3)
        assertNull(stabilizer.offer(reading("4242", 80)))
        assertNull(stabilizer.offer(reading("1111", 80)))
        assertNull(stabilizer.offer(reading("2222", 80)))
        assertNull(stabilizer.offer(reading("4242", 80)))
    }

    @Test fun missingFramesAreMissesButKeepEarlierAgreement() {
        val stabilizer = PinStabilizer()
        stabilizer.offer(reading("4242", 80))
        assertNull(stabilizer.offer(null))
        assertEquals("4242", stabilizer.offer(reading("4242", 80))!!.digits)
    }

    @Test fun readingsBelowTheMinimumConfidenceNeverCount() {
        val stabilizer = PinStabilizer()
        assertNull(stabilizer.offer(reading("4242", 49)))
        assertNull(stabilizer.offer(reading("4242", 49)))
        assertNull(stabilizer.offer(reading("4242", 50)))
        assertEquals("4242", stabilizer.offer(reading("4242", 50))!!.digits)
    }

    @Test fun veryConfidentReadingLocksImmediately() {
        val stabilizer = PinStabilizer()
        assertEquals(reading("4242", 92), stabilizer.offer(reading("4242", 92)))
    }

    @Test fun strongReadingJustBelowTheThresholdNeedsAConfirmation() {
        val stabilizer = PinStabilizer()
        assertNull(stabilizer.offer(reading("4242", 91)))
    }

    @Test fun lockHoldsUntilReset() {
        val stabilizer = PinStabilizer()
        stabilizer.offer(reading("4242", 96))
        assertEquals("4242", stabilizer.offer(reading("9999", 99))!!.digits)
        assertEquals("4242", stabilizer.offer(null)!!.digits)
    }

    @Test fun resetForgetsTheLockAndThePartialAgreement() {
        val stabilizer = PinStabilizer()
        stabilizer.offer(reading("4242", 80))
        stabilizer.reset()
        assertNull(stabilizer.offer(reading("4242", 80)))

        val locked = PinStabilizer()
        locked.offer(reading("4242", 96))
        locked.reset()
        assertEquals("1234", locked.offer(reading("1234", 96))!!.digits)
    }

    @Test fun threeRequiredFramesNeedThreeAgreeingReadings() {
        val stabilizer = PinStabilizer(requiredAgreeingFrames = 3)
        assertNull(stabilizer.offer(reading("4242", 80)))
        assertNull(stabilizer.offer(reading("4242", 80)))
        assertEquals("4242", stabilizer.offer(reading("4242", 80))!!.digits)
    }

    @Test fun invalidConfigurationFailsHard() {
        assertThrows(IllegalArgumentException::class.java) { PinStabilizer(requiredAgreeingFrames = 0) }
        assertThrows(IllegalArgumentException::class.java) { PinStabilizer(minConfidence = 80, strongConfidence = 70) }
        assertThrows(IllegalArgumentException::class.java) { PinStabilizer(requiredAgreeingFrames = 4, windowSize = 3) }
    }

    @Test fun candidateStringHidesTheDigits() {
        assertEquals("PinOcrCandidate(••••, confidence=80)", reading("4242", 80).toString())
    }
}
