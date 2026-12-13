// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ocr

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Tesseract reads `<dataPath>/tessdata/<lang>.traineddata` from the file system, not from assets.
 * This copies the bundled file there once. The copy goes to a temporary file first and is moved
 * into place atomically after its size matches [expectedSize], so a killed process never leaves a
 * truncated traineddata that Tesseract would load and fail on.
 */
class TessDataInstaller(
    private val openAsset: () -> InputStream,
    private val dataPath: File,
    private val expectedSize: Long = PINNED_ENG_SIZE_BYTES,
) {
    init {
        require(expectedSize > 0) { "expectedSize must be positive: $expectedSize" }
    }

    /** Returns the directory to pass to `TessBaseAPI.init` (the parent of `tessdata/`). */
    fun ensureInstalled(): File {
        val tessdata = File(dataPath, TESSDATA_DIR)
        check(tessdata.isDirectory || tessdata.mkdirs()) { "Cannot create ${tessdata.path}" }
        val target = File(tessdata, ENG_FILE)
        if (target.isFile && target.length() == expectedSize) return dataPath

        val temp = File(tessdata, "$ENG_FILE.tmp")
        try {
            val written = openAsset().use { input -> temp.outputStream().use { input.copyTo(it) } }
            check(written > 0) { "Bundled $ENG_FILE is empty" }
            check(written == expectedSize && temp.length() == expectedSize) {
                "Bundled $ENG_FILE has $written bytes, expected $expectedSize"
            }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
        return dataPath
    }

    companion object {
        const val TESSDATA_DIR = "tessdata"
        const val ENG_FILE = "eng.traineddata"
        const val ASSET_PATH = "$TESSDATA_DIR/$ENG_FILE"

        /** Size of the pinned `tessdata_fast` `eng.traineddata` (commit 923915d4, see docs/design.md). */
        const val PINNED_ENG_SIZE_BYTES = 4_113_088L
    }
}
