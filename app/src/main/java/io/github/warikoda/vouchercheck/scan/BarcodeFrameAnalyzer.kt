// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.scan

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import io.github.warikoda.vouchercheck.ocr.BarcodeCorners
import io.github.warikoda.vouchercheck.ocr.GrayImage
import io.github.warikoda.vouchercheck.ocr.ImagePoint
import io.github.warikoda.vouchercheck.ocr.PinImagePreprocessor
import io.github.warikoda.vouchercheck.ocr.PinOcrCandidate
import io.github.warikoda.vouchercheck.ocr.PinRoiMapper
import io.github.warikoda.vouchercheck.ocr.PinStabilizer
import io.github.warikoda.vouchercheck.ocr.TesseractPinOcrEngine
import io.github.warikoda.vouchercheck.provider.ProviderConfig
import io.github.warikoda.vouchercheck.provider.RelativeRect
import io.github.warikoda.vouchercheck.provider.ScanLayoutSpec
import zxingcpp.BarcodeReader

/** A region drawn on the preview, as fractions of the [viewWidth] x [viewHeight] view. */
data class ViewGuide(val rect: RelativeRect, val viewWidth: Int, val viewHeight: Int)

/**
 * Reads barcodes from every camera frame and, once a barcode valid for [provider] is stable and PIN
 * auto-read applies, reads the PIN from the region the provider's scan layout predicts.
 *
 * Runs on the single analysis thread; [reset] and [pinReadingWanted] may be set from any thread.
 * Frame content, card numbers and PINs are never logged.
 */
class BarcodeFrameAnalyzer(
    private val provider: ProviderConfig,
    private val autoPinOcrEnabled: Boolean,
    private val ocrEngine: () -> TesseractPinOcrEngine?,
    private val viewGuide: () -> ViewGuide?,
    private val onEvent: (ScanEvent) -> Unit,
    private val reader: BarcodeReader = BarcodeReader(defaultOptions()),
    private val nanoClock: () -> Long = System::nanoTime,
) : ImageAnalysis.Analyzer {
    /** The UI clears this once the user types a PIN, which stops the OCR work. */
    @Volatile var pinReadingWanted: Boolean = true

    @Volatile private var resetRequested = false

    private val repeatFilter = BarcodeRepeatFilter()
    private val stabilizer = PinStabilizer()
    private var stableRaw: String? = null
    private var pinLocked = false
    private var lastOcrNanos = 0L
    private var lastFailure: ScanFailureKind? = null

    private val pinOcrApplicable =
        autoPinOcrEnabled && provider.requiresPin && provider.scanLayout != ScanLayoutSpec.NONE

    /** Forgets the locked barcode and PIN so the next frame can lock again. */
    fun reset() {
        resetRequested = true
    }

    override fun analyze(image: ImageProxy) {
        try {
            applyPendingReset()
            val hit = readBarcode(image)
            clearFailure(ScanFailureKind.BARCODE_READ)
            repeatFilter.offer(hit?.text)?.let { raw ->
                if (raw != stableRaw) {
                    stableRaw = raw
                    stabilizer.reset()
                    pinLocked = false
                }
                onEvent(ScanEvent.BarcodeStable(raw))
            }
            if (pinOcrApplicable && pinReadingWanted && !pinLocked && stableRaw != null) readPin(image, hit)
        } catch (e: Exception) {
            reportFailure(ScanFailureKind.BARCODE_READ)
        } finally {
            image.close()
        }
    }

    private fun applyPendingReset() {
        if (!resetRequested) return
        resetRequested = false
        repeatFilter.reset()
        stabilizer.reset()
        stableRaw = null
        pinLocked = false
    }

    private fun readBarcode(image: ImageProxy): BarcodeReader.Result? {
        val crop = image.cropRect
        check(crop.left == 0 && crop.top == 0 && crop.width() == image.width && crop.height() == image.height) {
            "Barcode positions assume the full frame"
        }
        return reader.read(image).firstOrNull { result ->
            val text = result.text
            result.error == null && text != null && BarcodeNumberProbe.isValid(provider, text)
        }
    }

    private fun readPin(image: ImageProxy, hit: BarcodeReader.Result?) {
        val now = nanoClock()
        if (now - lastOcrNanos < OCR_INTERVAL_NANOS) return
        val engine = ocrEngine() ?: return
        val pinLength = checkNotNull(provider.pinLength)

        val rotation = image.imageInfo.rotationDegrees
        val sideways = rotation % 180 != 0
        val uprightWidth = if (sideways) image.height else image.width
        val uprightHeight = if (sideways) image.width else image.height

        val layout = provider.scanLayout
        val freeCrop: RelativeRect?
        if (layout == ScanLayoutSpec.FREE_CROP) {
            val guide = viewGuide() ?: return
            freeCrop = PinRoiMapper.viewRectToImage(guide.rect, guide.viewWidth, guide.viewHeight, uprightWidth, uprightHeight)
        } else {
            if (hit == null) return
            freeCrop = null
        }

        val roi = PinRoiMapper.map(layout, hit?.position?.toCorners(), uprightWidth, uprightHeight, freeCrop) ?: return

        lastOcrNanos = now
        val candidate: PinOcrCandidate? = try {
            val plane = image.planes[0]
            val crop = PinImagePreprocessor.extractUprightCrop(
                plane.buffer, plane.rowStride, plane.pixelStride, image.width, image.height, rotation, roi.rect,
            )
            val upright = PinImagePreprocessor.rotateQuarterTurns(crop, roi.quarterTurns)
            recognizeBest(engine, upright, pinLength).also { clearFailure(ScanFailureKind.PIN_OCR) }
        } catch (e: Exception) {
            reportFailure(ScanFailureKind.PIN_OCR)
            return
        }

        stabilizer.offer(candidate)?.let {
            pinLocked = true
            onEvent(ScanEvent.PinRead(it))
        }
    }

    /**
     * Dark-ink binarization isolates printed digits from mid-tone scratch foil but can lose faint ink;
     * the adaptive variant covers that. The more confident reading wins.
     */
    private fun recognizeBest(engine: TesseractPinOcrEngine, upright: GrayImage, pinLength: Int): PinOcrCandidate? {
        val darkInk = engine.recognize(PinImagePreprocessor.prepareDarkInk(upright), pinLength)
        if (darkInk != null && darkInk.meanConfidence >= FALLBACK_CONFIDENCE) return darkInk
        val adaptive = engine.recognize(PinImagePreprocessor.prepare(upright), pinLength)
        return listOfNotNull(darkInk, adaptive).maxByOrNull { it.meanConfidence }
    }

    private fun clearFailure(kind: ScanFailureKind) {
        if (lastFailure == kind) lastFailure = null
    }

    private fun reportFailure(kind: ScanFailureKind) {
        if (lastFailure == kind) return
        lastFailure = kind
        onEvent(ScanEvent.Failure(kind))
    }

    private fun BarcodeReader.Position.toCorners() = BarcodeCorners(
        ImagePoint(topLeft.x.toFloat(), topLeft.y.toFloat()),
        ImagePoint(topRight.x.toFloat(), topRight.y.toFloat()),
        ImagePoint(bottomRight.x.toFloat(), bottomRight.y.toFloat()),
        ImagePoint(bottomLeft.x.toFloat(), bottomLeft.y.toFloat()),
    )

    companion object {
        private const val OCR_INTERVAL_NANOS = 250_000_000L
        private const val FALLBACK_CONFIDENCE = 60

        val SUPPORTED_FORMATS = setOf(
            BarcodeReader.Format.CODE_128,
            BarcodeReader.Format.EAN_13,
            BarcodeReader.Format.ITF,
            BarcodeReader.Format.QR_CODE,
            BarcodeReader.Format.DATA_MATRIX,
            BarcodeReader.Format.CODE_39,
        )

        fun defaultOptions() = BarcodeReader.Options().apply {
            formats = SUPPORTED_FORMATS
            tryHarder = true
            tryRotate = true
        }
    }
}
