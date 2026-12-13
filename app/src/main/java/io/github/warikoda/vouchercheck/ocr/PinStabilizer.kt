// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ocr

/**
 * Turns noisy per-frame OCR readings into one stable PIN. Single frames misread digits
 * (8 vs 3, 1 vs 7), so a reading only locks when it repeats.
 *
 * A reading counts when its confidence is at least [minConfidence]; weaker readings and frames
 * without a reading count as misses. The last [windowSize] frames are kept. The PIN locks when the
 * same digits occur [requiredAgreeingFrames] times in the window, or immediately when one reading
 * reaches [strongConfidence]. After locking, further offers return the locked value until [reset].
 */
class PinStabilizer(
    private val requiredAgreeingFrames: Int = 2,
    private val minConfidence: Int = 60,
    private val strongConfidence: Int = 95,
    private val windowSize: Int = 5,
) {
    init {
        require(requiredAgreeingFrames >= 1) { "requiredAgreeingFrames must be >= 1" }
        require(minConfidence in 0..100 && strongConfidence in minConfidence..100) { "Invalid confidence thresholds" }
        require(windowSize >= requiredAgreeingFrames) { "windowSize must hold at least requiredAgreeingFrames" }
    }

    private val window = ArrayDeque<PinOcrCandidate?>()
    private var locked: PinOcrCandidate? = null

    /** Returns the locked PIN, or null while undecided. */
    fun offer(candidate: PinOcrCandidate?): PinOcrCandidate? {
        locked?.let { return it }
        val accepted = candidate?.takeIf { it.meanConfidence >= minConfidence }
        window.addLast(accepted)
        while (window.size > windowSize) window.removeFirst()
        if (accepted == null) return null

        if (accepted.meanConfidence >= strongConfidence) return lock(accepted)

        val matching = window.filterNotNull().filter { it.digits == accepted.digits }
        if (matching.size >= requiredAgreeingFrames) {
            return lock(PinOcrCandidate(accepted.digits, matching.sumOf { it.meanConfidence } / matching.size))
        }
        return null
    }

    fun reset() {
        window.clear()
        locked = null
    }

    private fun lock(candidate: PinOcrCandidate): PinOcrCandidate {
        locked = candidate
        window.clear()
        return candidate
    }
}
