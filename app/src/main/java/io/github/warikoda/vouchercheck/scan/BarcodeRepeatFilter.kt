// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.scan

/**
 * Accepts a barcode only after it was seen in [requiredRepeats] consecutive frames, and reports each
 * accepted value once. A frame without a valid barcode breaks the run, so a single glitchy decode of
 * a neighboring card cannot lock.
 */
class BarcodeRepeatFilter(private val requiredRepeats: Int = 2) {
    init {
        require(requiredRepeats >= 1) { "requiredRepeats must be >= 1: $requiredRepeats" }
    }

    private var candidate: String? = null
    private var repeats = 0
    private var emitted: String? = null

    /** Returns the newly stable value, or null. */
    fun offer(raw: String?): String? {
        if (raw == null) {
            candidate = null
            repeats = 0
            return null
        }
        if (raw == candidate) repeats++ else {
            candidate = raw
            repeats = 1
        }
        if (repeats >= requiredRepeats && raw != emitted) {
            emitted = raw
            return raw
        }
        return null
    }

    /** Forgets the emitted value so the same card locks again after the user switched modes. */
    fun reset() {
        candidate = null
        repeats = 0
        emitted = null
    }
}
