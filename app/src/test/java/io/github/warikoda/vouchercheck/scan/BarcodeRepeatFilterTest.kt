// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BarcodeRepeatFilterTest {
    @Test fun twoConsecutiveFramesLock() {
        val filter = BarcodeRepeatFilter()
        assertNull(filter.offer("A"))
        assertEquals("A", filter.offer("A"))
    }

    @Test fun lockIsReportedOnlyOnce() {
        val filter = BarcodeRepeatFilter()
        filter.offer("A")
        filter.offer("A")
        assertNull(filter.offer("A"))
    }

    @Test fun aFrameWithoutBarcodeBreaksTheRun() {
        val filter = BarcodeRepeatFilter()
        filter.offer("A")
        filter.offer(null)
        assertNull(filter.offer("A"))
        assertEquals("A", filter.offer("A"))
    }

    @Test fun changingValueRestartsTheRunAndLocksTheNewOne() {
        val filter = BarcodeRepeatFilter()
        filter.offer("A")
        assertNull(filter.offer("B"))
        assertEquals("B", filter.offer("B"))
    }

    @Test fun nextCardLocksAfterThePreviousOne() {
        val filter = BarcodeRepeatFilter()
        filter.offer("A"); filter.offer("A")
        filter.offer(null)
        filter.offer("B")
        assertEquals("B", filter.offer("B"))
    }

    @Test fun resetAllowsTheSameCardToLockAgain() {
        val filter = BarcodeRepeatFilter()
        filter.offer("A"); filter.offer("A")
        filter.reset()
        assertNull(filter.offer("A"))
        assertEquals("A", filter.offer("A"))
    }

    @Test fun singleFrameLockWhenConfigured() {
        assertEquals("A", BarcodeRepeatFilter(requiredRepeats = 1).offer("A"))
    }

    @Test fun invalidConfigurationFailsHard() {
        assertThrows(IllegalArgumentException::class.java) { BarcodeRepeatFilter(0) }
    }
}
