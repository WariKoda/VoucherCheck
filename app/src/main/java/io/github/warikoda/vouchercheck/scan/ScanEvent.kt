// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.scan

import io.github.warikoda.vouchercheck.ocr.PinOcrCandidate

/** Results of frame analysis. None of them prints card digits or PIN digits. */
sealed interface ScanEvent {
    /** A barcode valid for the provider was seen in consecutive frames. [raw] stays in memory only. */
    class BarcodeStable(val raw: String) : ScanEvent {
        override fun toString(): String = "BarcodeStable(•••)"
    }

    /** OCR agreed on a PIN across frames. */
    data class PinRead(val candidate: PinOcrCandidate) : ScanEvent

    data class Failure(val kind: ScanFailureKind) : ScanEvent
}

enum class ScanFailureKind { BARCODE_READ, PIN_OCR }
