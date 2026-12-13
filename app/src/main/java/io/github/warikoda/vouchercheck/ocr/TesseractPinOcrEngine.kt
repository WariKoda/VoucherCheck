// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ocr

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI

/**
 * Reads a PIN of fixed length from a preprocessed crop. Digits only (`tessedit_char_whitelist`),
 * one text line (`PSM_SINGLE_LINE`), LSTM engine. Calls are serialized because `TessBaseAPI` is
 * not thread-safe and [close] may arrive from the UI thread while the analysis thread is reading.
 */
class TesseractPinOcrEngine private constructor(private val api: TessBaseAPI) : AutoCloseable {
    private var closed = false

    @Synchronized
    fun recognize(image: GrayImage, expectedLength: Int): PinOcrCandidate? {
        check(!closed) { "Engine is closed" }
        val bitmap = Bitmap.createBitmap(image.toArgbPixels(), image.width, image.height, Bitmap.Config.ARGB_8888)
        try {
            api.setImage(bitmap)
            val text = api.getUTF8Text() ?: return null
            return PinOcrCandidate.fromRecognizedText(text, api.meanConfidence(), expectedLength)
        } finally {
            api.clear()
            bitmap.recycle()
        }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        api.recycle()
    }

    companion object {
        const val DIGIT_WHITELIST = "0123456789"
        private const val LANGUAGE = "eng"

        /** Installs the bundled traineddata if needed and initializes Tesseract. Throws when either step fails. */
        fun create(context: Context): TesseractPinOcrEngine {
            val appContext = context.applicationContext
            val dataPath = TessDataInstaller(
                openAsset = { appContext.assets.open(TessDataInstaller.ASSET_PATH) },
                dataPath = appContext.filesDir,
            ).ensureInstalled()

            val api = TessBaseAPI()
            try {
                check(api.init(dataPath.absolutePath, LANGUAGE, TessBaseAPI.OEM_LSTM_ONLY)) {
                    "Tesseract init failed for $LANGUAGE in ${dataPath.path}"
                }
                check(api.setVariable(TessBaseAPI.VAR_CHAR_WHITELIST, DIGIT_WHITELIST)) {
                    "Tesseract rejected the digit whitelist"
                }
                api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
            } catch (e: Throwable) {
                api.recycle()
                throw e
            }
            return TesseractPinOcrEngine(api)
        }
    }
}
