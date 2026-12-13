// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ocr

import io.github.warikoda.vouchercheck.provider.RelativeRect
import io.github.warikoda.vouchercheck.provider.ScanLayoutSpec
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PinRoiMapperTest {
    private fun corners(left: Float, top: Float, right: Float, bottom: Float) = BarcodeCorners(
        ImagePoint(left, top), ImagePoint(right, top), ImagePoint(right, bottom), ImagePoint(left, bottom),
    )

    private fun assertNear(expected: Int, actual: Int, message: String) =
        assertTrue("$message: expected ~$expected, was $actual", abs(expected - actual) <= 1)

    @Test fun aboveBarcodeRightPutsPinAboveTheRightHalfOfTheBarcode() {
        val roi = PinRoiMapper.map(ScanLayoutSpec.ABOVE_BARCODE_RIGHT, corners(200f, 400f, 800f, 440f), 1000, 800)!!
        assertNear(634, roi.rect.left, "left")
        assertNear(275, roi.rect.top, "top")
        assertNear(816, roi.rect.right, "right")
        assertNear(356, roi.rect.bottom, "bottom")
        assertEquals(0, roi.quarterTurns)
        assertTrue(roi.rect.bottom <= 400)
    }

    @Test fun belowBarcodePutsPinUnderTheLeftSideOfTheBarcode() {
        val roi = PinRoiMapper.map(ScanLayoutSpec.BELOW_BARCODE, corners(200f, 300f, 800f, 340f), 1000, 800)!!
        assertNear(200, roi.rect.left, "left")
        assertNear(565, roi.rect.right, "right")
        assertTrue("PIN region starts below the barcode", roi.rect.top > 340)
        assertEquals(0, roi.quarterTurns)
    }

    @Test fun cardTurnedUpsideDownMirrorsTheRegionAndNeedsTwoTurns() {
        val upsideDown = BarcodeCorners(
            ImagePoint(800f, 440f), ImagePoint(200f, 440f), ImagePoint(200f, 400f), ImagePoint(800f, 400f),
        )
        val roi = PinRoiMapper.map(ScanLayoutSpec.ABOVE_BARCODE_RIGHT, upsideDown, 1000, 800)!!
        assertNear(184, roi.rect.left, "left")
        assertNear(366, roi.rect.right, "right")
        assertTrue("PIN region lies below the upside-down barcode", roi.rect.top > 440 - 5)
        assertEquals(2, roi.quarterTurns)
    }

    @Test fun cardTurnedNinetyDegreesClockwiseNeedsThreeTurns() {
        val rotated = BarcodeCorners(
            ImagePoint(500f, 100f), ImagePoint(500f, 700f), ImagePoint(460f, 700f), ImagePoint(460f, 100f),
        )
        val roi = PinRoiMapper.map(ScanLayoutSpec.ABOVE_BARCODE_RIGHT, rotated, 1000, 800)!!
        assertEquals(3, roi.quarterTurns)
        assertTrue("PIN region lies to the right of a barcode whose 'above' points right", roi.rect.left >= 480)
    }

    @Test fun cardTurnedNinetyDegreesCounterClockwiseNeedsOneTurn() {
        val rotated = BarcodeCorners(
            ImagePoint(500f, 700f), ImagePoint(500f, 100f), ImagePoint(540f, 100f), ImagePoint(540f, 700f),
        )
        assertEquals(1, PinRoiMapper.map(ScanLayoutSpec.ABOVE_BARCODE_RIGHT, rotated, 1000, 800)!!.quarterTurns)
    }

    @Test fun regionPartlyOutsideTheImageIsClamped() {
        val roi = PinRoiMapper.map(ScanLayoutSpec.ABOVE_BARCODE_RIGHT, corners(200f, 400f, 800f, 440f), 700, 800)!!
        assertEquals(700, roi.rect.right)
        assertTrue(roi.rect.left in 0 until 700)
        assertTrue(roi.rect.width >= PinRoiMapper.MIN_ROI_PX)
    }

    @Test fun regionAboveTheImageTopIsClamped() {
        val roi = PinRoiMapper.map(ScanLayoutSpec.ABOVE_BARCODE_RIGHT, corners(200f, 120f, 800f, 160f), 1000, 800)!!
        assertEquals(0, roi.rect.top)
        assertTrue(roi.rect.bottom > 0)
    }

    @Test fun regionCompletelyOutsideTheImageGivesNull() {
        assertNull(PinRoiMapper.map(ScanLayoutSpec.ABOVE_BARCODE_RIGHT, corners(2000f, 400f, 2600f, 440f), 300, 300))
    }

    @Test fun clampedRegionThinnerThanTheMinimumGivesNull() {
        val barcode = corners(200f, 400f, 800f, 440f)
        assertNull(PinRoiMapper.map(ScanLayoutSpec.ABOVE_BARCODE_RIGHT, barcode, 570, 800))
    }

    @Test fun freeCropDefaultsToThePinRegionOfTheLayout() {
        val roi = PinRoiMapper.map(ScanLayoutSpec.FREE_CROP, null, 1000, 800)!!
        assertEquals(PixelRect(300, 280, 700, 520), roi.rect)
        assertEquals(0, roi.quarterTurns)
    }

    @Test fun freeCropUsesTheUserRegionAndIgnoresTheBarcode() {
        val roi = PinRoiMapper.map(
            ScanLayoutSpec.FREE_CROP, corners(0f, 0f, 10f, 10f), 1000, 800,
            freeCrop = RelativeRect(.1f, .2f, .5f, .6f),
        )!!
        assertEquals(PixelRect(100, 160, 500, 480), roi.rect)
    }

    @Test fun freeCropOutsideTheImageIsClampedToTheImage() {
        val roi = PinRoiMapper.map(ScanLayoutSpec.FREE_CROP, null, 1000, 800, RelativeRect(-.2f, -.5f, 1.4f, 2f))!!
        assertEquals(PixelRect(0, 0, 1000, 800), roi.rect)
    }

    @Test fun emptyFreeCropGivesNull() {
        assertNull(PinRoiMapper.map(ScanLayoutSpec.FREE_CROP, null, 1000, 800, RelativeRect(.5f, .5f, .5f, .5f)))
        assertNull(PinRoiMapper.map(ScanLayoutSpec.FREE_CROP, null, 1000, 800, RelativeRect(.6f, .3f, .4f, .7f)))
    }

    @Test fun layoutWithoutPinGivesNull() {
        assertNull(PinRoiMapper.map(ScanLayoutSpec.NONE, corners(200f, 400f, 800f, 440f), 1000, 800))
    }

    @Test fun barcodeRelativeLayoutWithoutBarcodeFailsHard() {
        assertThrows(IllegalArgumentException::class.java) {
            PinRoiMapper.map(ScanLayoutSpec.BELOW_BARCODE, null, 1000, 800)
        }
    }

    @Test fun degenerateBarcodeFailsHard() {
        assertThrows(IllegalArgumentException::class.java) {
            PinRoiMapper.map(ScanLayoutSpec.BELOW_BARCODE, corners(100f, 100f, 100f, 140f), 1000, 800)
        }
    }

    @Test fun nonPositiveImageSizeFailsHard() {
        assertThrows(IllegalArgumentException::class.java) { PinRoiMapper.map(ScanLayoutSpec.FREE_CROP, null, 0, 800) }
    }

    @Test fun pixelRectNormalizesAgainstTheImage() {
        val normalized = PixelRect(100, 200, 500, 400).toNormalized(1000, 800)
        assertEquals(RelativeRect(.1f, .25f, .5f, .5f), normalized)
    }

    @Test fun viewRectOfEqualAspectMapsOneToOne() {
        val mapped = PinRoiMapper.viewRectToImage(RelativeRect(.1f, .2f, .6f, .7f), 500, 1000, 1000, 2000)
        assertEquals(.1f, mapped.left, 1e-4f)
        assertEquals(.2f, mapped.top, 1e-4f)
        assertEquals(.6f, mapped.right, 1e-4f)
        assertEquals(.7f, mapped.bottom, 1e-4f)
    }

    @Test fun fillCenterCropsTheImageSidesWhenTheViewIsNarrower() {
        val mapped = PinRoiMapper.viewRectToImage(RelativeRect(0f, 0f, 1f, 1f), 1000, 2000, 1500, 2000)
        assertEquals(250f / 1500f, mapped.left, 1e-4f)
        assertEquals(1250f / 1500f, mapped.right, 1e-4f)
        assertEquals(0f, mapped.top, 1e-4f)
        assertEquals(1f, mapped.bottom, 1e-4f)
    }

    @Test fun fillCenterCropsTheImageTopAndBottomWhenTheViewIsWider() {
        val mapped = PinRoiMapper.viewRectToImage(RelativeRect(0f, 0f, 1f, 1f), 2000, 1000, 2000, 2000)
        assertEquals(.25f, mapped.top, 1e-4f)
        assertEquals(.75f, mapped.bottom, 1e-4f)
        assertEquals(0f, mapped.left, 1e-4f)
        assertEquals(1f, mapped.right, 1e-4f)
    }

    @Test fun viewRectOutsideTheViewIsClampedToTheImage() {
        val mapped = PinRoiMapper.viewRectToImage(RelativeRect(-1f, -1f, 2f, 2f), 500, 1000, 1000, 2000)
        assertEquals(RelativeRect(0f, 0f, 1f, 1f), mapped)
    }

    @Test fun portraitViewGetsALimitedByWidthCardFrame() {
        val frame = PinRoiMapper.cardFrameInView(1000, 2000)
        assertEquals(.05f, frame.left, 1e-4f)
        assertEquals(.95f, frame.right, 1e-4f)
        val widthPx = (frame.right - frame.left) * 1000
        val heightPx = (frame.bottom - frame.top) * 2000
        assertEquals(PinRoiMapper.CARD_ASPECT, widthPx / heightPx, 1e-3f)
        assertEquals(1f - frame.bottom, frame.top, 1e-4f)
    }

    @Test fun landscapeViewGetsALimitedByHeightCardFrame() {
        val frame = PinRoiMapper.cardFrameInView(2000, 1000)
        assertEquals(.05f, frame.top, 1e-4f)
        assertEquals(.95f, frame.bottom, 1e-4f)
        val widthPx = (frame.right - frame.left) * 2000
        val heightPx = (frame.bottom - frame.top) * 1000
        assertEquals(PinRoiMapper.CARD_ASPECT, widthPx / heightPx, 1e-3f)
        assertEquals(1f - frame.right, frame.left, 1e-4f)
    }

    @Test fun regionInFrameComposesCardAndViewFractions() {
        val region = PinRoiMapper.regionInFrame(RelativeRect(.1f, .2f, .9f, .6f), RelativeRect(.5f, .25f, 1f, .75f))
        assertEquals(.5f, region.left, 1e-4f)
        assertEquals(.3f, region.top, 1e-4f)
        assertEquals(.9f, region.right, 1e-4f)
        assertEquals(.5f, region.bottom, 1e-4f)
        assertNotNull(region)
    }

    @Test fun invalidViewSizeAndMarginFailHard() {
        assertThrows(IllegalArgumentException::class.java) { PinRoiMapper.cardFrameInView(0, 100) }
        assertThrows(IllegalArgumentException::class.java) { PinRoiMapper.cardFrameInView(100, 100, margin = 0.6f) }
        assertThrows(IllegalArgumentException::class.java) {
            PinRoiMapper.viewRectToImage(RelativeRect(0f, 0f, 1f, 1f), 0, 100, 100, 100)
        }
    }
}
