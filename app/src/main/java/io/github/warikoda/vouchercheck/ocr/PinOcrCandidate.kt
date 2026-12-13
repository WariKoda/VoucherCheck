// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ocr

/** One OCR reading of a PIN. [meanConfidence] is Tesseract's 0..100 mean word confidence. */
data class PinOcrCandidate(val digits: String, val meanConfidence: Int) {
    init {
        require(digits.isNotEmpty() && digits.all { it in '0'..'9' }) { "PIN candidate must be digits only" }
        require(meanConfidence in 0..100) { "Confidence out of range: $meanConfidence" }
    }

    override fun toString(): String = "PinOcrCandidate(${"•".repeat(digits.length)}, confidence=$meanConfidence)"

    companion object {
        /**
         * Accepts recognized text only when, after removing whitespace, it consists of exactly
         * [expectedLength] digits. Anything else (extra digits, letters, a different length) is a
         * misread of the region and yields null rather than a partial PIN.
         */
        fun fromRecognizedText(text: String, meanConfidence: Int, expectedLength: Int): PinOcrCandidate? {
            require(expectedLength > 0) { "expectedLength must be positive: $expectedLength" }
            val compact = text.filterNot { it.isWhitespace() }
            if (compact.length != expectedLength || compact.any { it !in '0'..'9' }) return null
            return PinOcrCandidate(compact, meanConfidence.coerceIn(0, 100))
        }
    }
}
