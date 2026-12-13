// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ocr

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PinImagePreprocessorTest {
    private fun image(width: Int, height: Int, fill: (Int, Int) -> Int) =
        GrayImage(width, height, ByteArray(width * height) { fill(it % width, it / width).toByte() })

    /** 4x3 sensor buffer, value = 10 * y + x, with 2 padding bytes per row. */
    private fun sensorBuffer(): ByteBuffer {
        val rowStride = 6
        val bytes = ByteArray(rowStride * 3) { 99 }
        for (y in 0 until 3) for (x in 0 until 4) bytes[y * rowStride + x] = (10 * y + x).toByte()
        return ByteBuffer.wrap(bytes)
    }

    private fun crop(rotation: Int, roi: PixelRect): GrayImage =
        PinImagePreprocessor.extractUprightCrop(sensorBuffer(), 6, 1, 4, 3, rotation, roi)

    private fun GrayImage.rows(): List<List<Int>> = (0 until height).map { y -> (0 until width).map { x -> this[x, y] } }

    @Test fun rotationZeroCopiesTheRoiAndSkipsRowPadding() {
        assertEquals(listOf(listOf(11, 12), listOf(21, 22)), crop(0, PixelRect(1, 1, 3, 3)).rows())
    }

    @Test fun rotation90ReadsTheBufferClockwise() {
        val upright = crop(90, PixelRect(0, 0, 3, 4))
        assertEquals(
            listOf(listOf(20, 10, 0), listOf(21, 11, 1), listOf(22, 12, 2), listOf(23, 13, 3)),
            upright.rows(),
        )
    }

    @Test fun rotation180ReversesTheBuffer() {
        assertEquals(
            listOf(listOf(23, 22, 21, 20), listOf(13, 12, 11, 10), listOf(3, 2, 1, 0)),
            crop(180, PixelRect(0, 0, 4, 3)).rows(),
        )
    }

    @Test fun rotation270ReadsTheBufferCounterClockwise() {
        assertEquals(
            listOf(listOf(3, 13, 23), listOf(2, 12, 22), listOf(1, 11, 21), listOf(0, 10, 20)),
            crop(270, PixelRect(0, 0, 3, 4)).rows(),
        )
    }

    @Test fun roiOutsideTheUprightImageFailsHard() {
        assertThrows(IllegalArgumentException::class.java) { crop(90, PixelRect(0, 0, 4, 3)) }
        assertThrows(IllegalArgumentException::class.java) { crop(0, PixelRect(2, 2, 2, 3)) }
        assertThrows(IllegalArgumentException::class.java) { crop(45, PixelRect(0, 0, 1, 1)) }
    }

    @Test fun extractUsesPixelStrideForInterleavedPlanes() {
        val bytes = byteArrayOf(1, 0, 2, 0, 3, 0, 4, 0)
        val result = PinImagePreprocessor.extractUprightCrop(ByteBuffer.wrap(bytes), 4, 2, 2, 2, 0, PixelRect(0, 0, 2, 2))
        assertEquals(listOf(listOf(1, 2), listOf(3, 4)), result.rows())
    }

    @Test fun rotateQuarterTurnsMatchesTheCameraRotations() {
        val source = image(3, 2) { x, y -> 10 * y + x }
        assertEquals(listOf(listOf(10, 0), listOf(11, 1), listOf(12, 2)), PinImagePreprocessor.rotateQuarterTurns(source, 1).rows())
        assertEquals(listOf(listOf(12, 11, 10), listOf(2, 1, 0)), PinImagePreprocessor.rotateQuarterTurns(source, 2).rows())
        assertEquals(listOf(listOf(2, 12), listOf(1, 11), listOf(0, 10)), PinImagePreprocessor.rotateQuarterTurns(source, 3).rows())
        assertSame(source, PinImagePreprocessor.rotateQuarterTurns(source, 4))
        assertEquals(PinImagePreprocessor.rotateQuarterTurns(source, 3), PinImagePreprocessor.rotateQuarterTurns(source, -1))
    }

    @Test fun fourQuarterTurnsAreTheIdentity() {
        val source = image(5, 3) { x, y -> x * 7 + y * 31 }
        var turned = source
        repeat(4) { turned = PinImagePreprocessor.rotateQuarterTurns(turned, 1) }
        assertEquals(source, turned)
    }

    @Test fun resizeKeepsFlatImagesFlatAndScalesDimensions() {
        val scaled = PinImagePreprocessor.resize(image(3, 2) { _, _ -> 77 }, 9, 6)
        assertEquals(9, scaled.width)
        assertEquals(6, scaled.height)
        assertTrue(scaled.pixels.all { (it.toInt() and 0xFF) == 77 })
    }

    @Test fun resizeInterpolatesBetweenPixels() {
        val scaled = PinImagePreprocessor.resize(image(2, 1) { x, _ -> if (x == 0) 0 else 200 }, 4, 1)
        assertEquals(listOf(0, 50, 150, 200), scaled.rows()[0])
    }

    @Test fun resizeToTheSameSizeReturnsTheInput() {
        val source = image(2, 2) { x, y -> x + y }
        assertSame(source, PinImagePreprocessor.resize(source, 2, 2))
    }

    @Test fun resizeToHeightShrinksTallCropsKeepingTheAspectRatio() {
        val scaled = PinImagePreprocessor.resizeToHeight(image(300, 192) { _, _ -> 50 })
        assertEquals(PinImagePreprocessor.TARGET_HEIGHT_PX, scaled.height)
        assertEquals(150, scaled.width)
    }

    @Test fun resizeToHeightEnlargesSmallCropsKeepingTheAspectRatio() {
        val scaled = PinImagePreprocessor.resizeToHeight(image(60, 24) { _, _ -> 50 })
        assertEquals(PinImagePreprocessor.TARGET_HEIGHT_PX, scaled.height)
        assertEquals(240, scaled.width)
    }

    @Test fun resizeToHeightNeverCollapsesTheWidth() {
        assertEquals(1, PinImagePreprocessor.resizeToHeight(image(1, 4000) { _, _ -> 0 }).width)
    }

    @Test fun stretchContrastSpreadsANarrowRangeOverTheFullScale() {
        val source = image(10, 10) { x, _ -> if (x < 5) 100 else 140 }
        val stretched = PinImagePreprocessor.stretchContrast(source)
        assertEquals(0, stretched[0, 0])
        assertEquals(255, stretched[9, 0])
    }

    @Test fun stretchContrastLeavesAFlatImageUnchanged() {
        val flat = image(4, 4) { _, _ -> 128 }
        assertEquals(flat, PinImagePreprocessor.stretchContrast(flat))
    }

    @Test fun stretchContrastIgnoresSingleOutlierPixels() {
        val source = image(20, 20) { x, y -> if (x == 0 && y == 0) 255 else 100 + (x % 2) * 40 }
        val stretched = PinImagePreprocessor.stretchContrast(source)
        assertEquals(0, stretched[2, 5])
        assertEquals(255, stretched[1, 5])
    }

    @Test fun adaptiveThresholdFindsDarkStrokesOnAnUnevenBackground() {
        val source = image(60, 30) { x, y ->
            val background = 120 + x * 2
            if (x in 20..23 && y in 5..24) background - 70 else background
        }
        val binary = PinImagePreprocessor.adaptiveThreshold(source, 15, sensitivity = 0.15f)
        assertEquals(0, binary[21, 15])
        assertEquals(255, binary[5, 15])
        assertEquals(255, binary[50, 15])
    }

    @Test fun adaptiveThresholdTurnsAFlatImageWhite() {
        val binary = PinImagePreprocessor.adaptiveThreshold(image(20, 20) { _, _ -> 90 }, 9)
        assertTrue(binary.pixels.all { it.toInt() == -1 })
    }

    @Test fun adaptiveThresholdRejectsTinyWindows() {
        assertThrows(IllegalArgumentException::class.java) {
            PinImagePreprocessor.adaptiveThreshold(image(4, 4) { _, _ -> 0 }, 1)
        }
    }

    @Test fun darkInkThresholdKeepsOnlyClearlyDarkPixels() {
        val source = image(4, 1) { x, _ -> intArrayOf(0, 94, 95, 255)[x] }
        assertEquals(listOf(0, 0, 255, 255), PinImagePreprocessor.darkInkThreshold(source).rows()[0])
    }

    @Test fun darkInkThresholdRejectsOutOfRangeThresholds() {
        assertThrows(IllegalArgumentException::class.java) { PinImagePreprocessor.darkInkThreshold(image(2, 2) { _, _ -> 0 }, 0) }
        assertThrows(IllegalArgumentException::class.java) { PinImagePreprocessor.darkInkThreshold(image(2, 2) { _, _ -> 0 }, 256) }
    }

    /** White page with black boxes given as (x range, y range) pairs. */
    private fun page(width: Int, height: Int, vararg boxes: Pair<IntRange, IntRange>) =
        image(width, height) { x, y -> if (boxes.any { x in it.first && y in it.second }) 0 else 255 }

    private fun GrayImage.isInk(x: Int, y: Int) = this[x, y] == 0

    @Test fun cleanComponentsKeepsGlyphsAndDropsComponentsTouchingTheBorder() {
        val cleaned = PinImagePreprocessor.cleanComponents(
            page(60, 40, (20..27) to (8..30), (0..5) to (10..16)),
        )
        assertTrue(cleaned.isInk(23, 20))
        assertFalse(cleaned.isInk(2, 12))
    }

    @Test fun cleanComponentsDropsSpecksShorterThanHalfTheTallestGlyph() {
        val cleaned = PinImagePreprocessor.cleanComponents(
            page(80, 60, (10..17) to (10..40), (30..37) to (10..40), (50..52) to (20..22)),
        )
        assertTrue(cleaned.isInk(13, 25))
        assertTrue(cleaned.isInk(33, 25))
        assertFalse(cleaned.isInk(51, 21))
    }

    @Test fun cleanComponentsDropsHorizontalUnderlines() {
        val cleaned = PinImagePreprocessor.cleanComponents(
            page(80, 60, (10..17) to (5..40), (30..37) to (5..40), (5..70) to (45..48)),
        )
        assertTrue(cleaned.isInk(13, 20))
        assertFalse(cleaned.isInk(40, 46))
    }

    @Test fun cleanComponentsKeepsDiagonallyConnectedStrokesTogether() {
        val diagonal = image(40, 40) { x, y -> if (x in 5..30 && (x - 5 - (y - 5)).let { it in -1..1 } && y in 5..30) 0 else 255 }
        val cleaned = PinImagePreprocessor.cleanComponents(diagonal)
        assertEquals(diagonal, cleaned)
    }

    @Test fun cleanComponentsFallsBackToTheInputWhenNothingWouldSurvive() {
        val dots = page(60, 40, (10..13) to (10..13), (25..28) to (10..13), (40..43) to (10..13))
        assertEquals(dots, PinImagePreprocessor.cleanComponents(dots))
    }

    @Test fun cleanComponentsFallsBackWhenAnOutsizedBorderBlobWasMostOfTheInk() {
        val source = page(80, 60, (0..79) to (0..40), (30..32) to (45..50))
        assertEquals(source, PinImagePreprocessor.cleanComponents(source))
    }

    @Test fun cleanComponentsDropsOutsizedBorderBlobWhileKeepingInteriorGlyphs() {
        val source = page(80, 60, (0..79) to (0..25), (20..25) to (32..50), (45..50) to (32..50))
        val cleaned = PinImagePreprocessor.cleanComponents(source)
        assertFalse(cleaned.isInk(40, 10))
        assertTrue(cleaned.isInk(22, 40))
        assertTrue(cleaned.isInk(47, 40))
    }

    @Test fun cleanComponentsLeavesABlankPageAlone() {
        val blank = page(20, 20)
        assertSame(blank, PinImagePreprocessor.cleanComponents(blank))
    }

    @Test fun lightTextOnDarkBackgroundIsInverted() {
        val source = image(10, 10) { x, _ -> if (x < 2) 220 else 30 }
        val fixed = PinImagePreprocessor.ensureDarkOnLight(source)
        assertEquals(35, fixed[0, 0])
        assertEquals(225, fixed[9, 0])
    }

    @Test fun darkTextOnLightBackgroundStaysAsIs() {
        val source = image(10, 10) { x, _ -> if (x < 2) 30 else 220 }
        assertSame(source, PinImagePreprocessor.ensureDarkOnLight(source))
    }

    @Test fun padAddsAWhiteBorder() {
        val padded = PinImagePreprocessor.pad(image(2, 2) { _, _ -> 0 }, 3)
        assertEquals(8, padded.width)
        assertEquals(8, padded.height)
        assertEquals(255, padded[0, 0])
        assertEquals(0, padded[3, 3])
        assertEquals(0, padded[4, 4])
        assertEquals(255, padded[5, 5])
    }

    @Test fun defaultWindowSizeIsOddAndHasAFloor() {
        assertEquals(15, PinImagePreprocessor.defaultWindowSize(20, 20))
        val large = PinImagePreprocessor.defaultWindowSize(400, 200)
        assertEquals(1, large % 2)
        assertTrue(large >= 15)
    }

    private val border = PinImagePreprocessor.BORDER_PX
    private val targetHeight = PinImagePreprocessor.TARGET_HEIGHT_PX

    private fun GrayImage.inkPixels() = pixels.count { it.toInt() == 0 }

    private fun assertBinary(image: GrayImage) =
        assertTrue(image.pixels.all { (it.toInt() and 0xFF) == 0 || (it.toInt() and 0xFF) == 255 })

    @Test fun prepareNormalizesTallCropsDownToTheTargetHeight() {
        val source = image(240, 192) { x, y -> if ((x in 60..72 || x in 120..132) && y in 30..150) 40 else 190 }
        val prepared = PinImagePreprocessor.prepare(source)
        assertEquals(120 + 2 * border, prepared.width)
        assertEquals(targetHeight + 2 * border, prepared.height)
        assertBinary(prepared)
        assertTrue(prepared.isInk(33 + border, 48 + border))
    }

    @Test fun prepareNormalizesSmallCropsUpToTheTargetHeight() {
        val source = image(60, 24) { x, y -> if ((x in 15..18 || x in 30..33) && y in 4..20) 40 else 190 }
        val prepared = PinImagePreprocessor.prepare(source)
        assertEquals(240 + 2 * border, prepared.width)
        assertEquals(targetHeight + 2 * border, prepared.height)
        assertTrue(prepared.isInk(16 * 4 + border, 48 + border))
    }

    @Test fun prepareProducesABinaryPaddedDarkOnLightImage() {
        val source = image(120, 50) { x, y -> if ((x in 30..36 || x in 60..66) && y in 10..40) 40 else 190 }
        val prepared = PinImagePreprocessor.prepare(source)
        assertEquals(230 + 2 * border, prepared.width)
        assertEquals(targetHeight + 2 * border, prepared.height)
        assertBinary(prepared)
        assertEquals(255, prepared[0, 0])
        assertTrue(prepared.isInk(63 + border, 48 + border))
    }

    @Test fun prepareInvertsLightStrokesOnDarkBackground() {
        val source = image(120, 120) { x, y -> if ((x in 30..36 || x in 60..66) && y in 10..100) 220 else 30 }
        val prepared = PinImagePreprocessor.prepare(source)
        assertTrue("text must be the black minority", prepared.inkPixels() * 2 < prepared.pixels.size)
        assertTrue(prepared.isInk(26 + border, 44 + border))
    }

    @Test fun prepareDropsAnUnderlineThatTheAdaptiveThresholdPicksUp() {
        val source = image(160, 96) { x, y ->
            when {
                (x in 30..40 || x in 70..80) && y in 12..70 -> 40
                x in 10..150 && y in 80..84 -> 40
                else -> 190
            }
        }
        val prepared = PinImagePreprocessor.prepare(source)
        assertTrue(prepared.isInk(35 + border, 40 + border))
        assertFalse(prepared.isInk(120 + border, 82 + border))
    }

    @Test fun prepareKeepsDotMatrixInkInsteadOfReturningABlankPage() {
        val dots = image(120, 96) { x, y -> if (x % 20 in 8..12 && y % 20 in 8..12 && x in 20..100 && y in 20..80) 40 else 190 }
        val prepared = PinImagePreprocessor.prepare(dots)
        assertTrue("fallback must keep the dots", prepared.inkPixels() > 0)
    }

    @Test fun prepareDarkInkIgnoresMidToneScratchFoilResidue() {
        val source = image(120, 96) { x, y ->
            when {
                (x in 20..28 || x in 50..58) && y in 20..76 -> 30
                x in 80..100 && y in 30..60 -> 150
                else -> 210
            }
        }
        val prepared = PinImagePreprocessor.prepareDarkInk(source)
        assertEquals(120 + 2 * border, prepared.width)
        assertEquals(targetHeight + 2 * border, prepared.height)
        assertBinary(prepared)
        assertTrue(prepared.isInk(24 + border, 48 + border))
        assertTrue(prepared.isInk(54 + border, 48 + border))
        assertFalse("foil residue must not become ink", prepared.isInk(90 + border, 45 + border))
    }

    @Test fun prepareDarkInkInvertsLightPrintOnDarkCards() {
        val source = image(120, 96) { x, y -> if ((x in 30..38 || x in 60..68) && y in 15..80) 230 else 20 }
        val prepared = PinImagePreprocessor.prepareDarkInk(source)
        assertTrue("text must be the black minority", prepared.inkPixels() * 2 < prepared.pixels.size)
        assertTrue(prepared.isInk(34 + border, 48 + border))
    }

    @Test fun grayImageConvertsToOpaqueArgb() {
        val argb = GrayImage(2, 1, byteArrayOf(0, -1)).toArgbPixels()
        assertArrayEquals(intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), argb)
    }

    @Test fun grayImageEqualityIsByContent() {
        assertEquals(image(2, 2) { x, y -> x + y }, image(2, 2) { x, y -> x + y })
        assertNotEquals(image(2, 2) { x, y -> x + y }, image(2, 2) { x, y -> x * y })
    }

    @Test fun grayImageRejectsMismatchedBuffers() {
        assertThrows(IllegalArgumentException::class.java) { GrayImage(2, 2, ByteArray(3)) }
        assertThrows(IllegalArgumentException::class.java) { GrayImage(0, 2, ByteArray(0)) }
    }
}
