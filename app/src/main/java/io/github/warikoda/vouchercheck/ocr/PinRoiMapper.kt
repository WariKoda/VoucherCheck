// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ocr

import io.github.warikoda.vouchercheck.provider.RelativeRect
import io.github.warikoda.vouchercheck.provider.ScanLayoutSpec
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ImagePoint(val x: Float, val y: Float)

/** Corners of a detected barcode in reading order (as reported by zxing-cpp), in upright image pixels. */
data class BarcodeCorners(
    val topLeft: ImagePoint,
    val topRight: ImagePoint,
    val bottomRight: ImagePoint,
    val bottomLeft: ImagePoint,
) {
    val center: ImagePoint
        get() = ImagePoint(
            (topLeft.x + topRight.x + bottomRight.x + bottomLeft.x) / 4f,
            (topLeft.y + topRight.y + bottomRight.y + bottomLeft.y) / 4f,
        )

    val width: Float
        get() = (hypot(topRight.x - topLeft.x, topRight.y - topLeft.y) +
            hypot(bottomRight.x - bottomLeft.x, bottomRight.y - bottomLeft.y)) / 2f
}

/** Half-open pixel rectangle: [left, right) x [top, bottom). */
data class PixelRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top

    fun toNormalized(imageWidth: Int, imageHeight: Int) = RelativeRect(
        left.toFloat() / imageWidth,
        top.toFloat() / imageHeight,
        right.toFloat() / imageWidth,
        bottom.toFloat() / imageHeight,
    )
}

/**
 * [rect] is in upright image pixels. [quarterTurns] is the number of clockwise 90 degree turns that
 * make the cropped text upright when the card is held rotated in front of the camera.
 */
data class PinRoi(val rect: PixelRect, val quarterTurns: Int)

object PinRoiMapper {
    const val CARD_WIDTH_MM = 85.60f
    const val CARD_HEIGHT_MM = 53.98f
    const val CARD_ASPECT = CARD_WIDTH_MM / CARD_HEIGHT_MM
    const val MIN_ROI_PX = 8

    /** Float products such as 0.6f * 800 land a hair above the exact pixel edge; this keeps floor/ceil from adding a pixel. */
    private const val FLOAT_NOISE_PX = 1e-3f

    /**
     * Maps the PIN region of [layout] into the upright image of [imageWidth] x [imageHeight].
     *
     * `ABOVE_BARCODE_RIGHT` and `BELOW_BARCODE` use the geometry of the detected [barcode]: its width
     * fixes the card scale (the barcode spans `layout.barcodeRegion` horizontally) and its edge
     * direction fixes the card rotation. `FREE_CROP` ignores the barcode and uses [freeCrop]
     * (normalized image coordinates), falling back to `layout.pinRegion`. `NONE` has no PIN.
     *
     * Returns null when the layout has no PIN or when the clamped region is smaller than
     * [MIN_ROI_PX] in either direction (region entirely outside the image).
     */
    fun map(
        layout: ScanLayoutSpec,
        barcode: BarcodeCorners?,
        imageWidth: Int,
        imageHeight: Int,
        freeCrop: RelativeRect? = null,
    ): PinRoi? {
        require(imageWidth > 0 && imageHeight > 0) { "Image size must be positive: ${imageWidth}x$imageHeight" }
        val pinRegion = layout.pinRegion ?: return null

        if (layout == ScanLayoutSpec.FREE_CROP) {
            val region = freeCrop ?: pinRegion
            val rect = clamp(
                region.left * imageWidth, region.top * imageHeight,
                region.right * imageWidth, region.bottom * imageHeight,
                imageWidth, imageHeight,
            ) ?: return null
            return PinRoi(rect, 0)
        }

        requireNotNull(barcode) { "Layout $layout needs the detected barcode" }
        val barcodeRegion = layout.barcodeRegion
        val barcodeWidth = barcode.width
        require(barcodeWidth > 0f) { "Barcode width must be positive" }

        val edgeX = barcode.topRight.x - barcode.topLeft.x
        val edgeY = barcode.topRight.y - barcode.topLeft.y
        val edgeLength = hypot(edgeX, edgeY)
        require(edgeLength > 0f) { "Barcode top edge must have a direction" }
        val ux = edgeX / edgeLength
        val uy = edgeY / edgeLength
        val vx = -uy
        val vy = ux

        val cardWidthPx = barcodeWidth / (barcodeRegion.right - barcodeRegion.left)
        val cardHeightPx = cardWidthPx * CARD_HEIGHT_MM / CARD_WIDTH_MM
        val anchorX = (barcodeRegion.left + barcodeRegion.right) / 2f
        val anchorY = (barcodeRegion.top + barcodeRegion.bottom) / 2f
        val center = barcode.center

        val corners = listOf(
            pinRegion.left to pinRegion.top, pinRegion.right to pinRegion.top,
            pinRegion.right to pinRegion.bottom, pinRegion.left to pinRegion.bottom,
        ).map { (cardX, cardY) ->
            val du = (cardX - anchorX) * cardWidthPx
            val dv = (cardY - anchorY) * cardHeightPx
            ImagePoint(center.x + ux * du + vx * dv, center.y + uy * du + vy * dv)
        }

        val rect = clamp(
            corners.minOf { it.x }, corners.minOf { it.y },
            corners.maxOf { it.x }, corners.maxOf { it.y },
            imageWidth, imageHeight,
        ) ?: return null

        val angleDegrees = Math.toDegrees(atan2(uy, ux).toDouble())
        val quarterTurns = Math.floorMod(-(angleDegrees / 90.0).roundToInt(), 4)
        return PinRoi(rect, quarterTurns)
    }

    /**
     * Converts a rectangle given relative to a view (0..1) into normalized image coordinates for a
     * preview scaled with `PreviewView.ScaleType.FILL_CENTER` (uniform scale, centered, overflow cropped).
     */
    fun viewRectToImage(
        viewRect: RelativeRect,
        viewWidth: Int,
        viewHeight: Int,
        imageWidth: Int,
        imageHeight: Int,
    ): RelativeRect {
        require(viewWidth > 0 && viewHeight > 0 && imageWidth > 0 && imageHeight > 0) {
            "Sizes must be positive: view ${viewWidth}x$viewHeight, image ${imageWidth}x$imageHeight"
        }
        val scale = max(viewWidth.toFloat() / imageWidth, viewHeight.toFloat() / imageHeight)
        val offsetX = (imageWidth * scale - viewWidth) / 2f
        val offsetY = (imageHeight * scale - viewHeight) / 2f
        fun x(relative: Float) = ((relative * viewWidth + offsetX) / scale / imageWidth).coerceIn(0f, 1f)
        fun y(relative: Float) = ((relative * viewHeight + offsetY) / scale / imageHeight).coerceIn(0f, 1f)
        return RelativeRect(x(viewRect.left), y(viewRect.top), x(viewRect.right), y(viewRect.bottom))
    }

    /**
     * ID-1 card frame centered in a view, as fractions of the view. The frame fills `1 - 2 * margin`
     * of the limiting dimension.
     */
    fun cardFrameInView(viewWidth: Int, viewHeight: Int, margin: Float = 0.05f): RelativeRect {
        require(viewWidth > 0 && viewHeight > 0) { "View size must be positive: ${viewWidth}x$viewHeight" }
        require(margin in 0f..0.45f) { "margin out of range: $margin" }
        val availableWidth = viewWidth * (1f - 2f * margin)
        val availableHeight = viewHeight * (1f - 2f * margin)
        val frameWidth = min(availableWidth, availableHeight * CARD_ASPECT)
        val frameHeight = frameWidth / CARD_ASPECT
        val left = (viewWidth - frameWidth) / 2f / viewWidth
        val top = (viewHeight - frameHeight) / 2f / viewHeight
        return RelativeRect(left, top, left + frameWidth / viewWidth, top + frameHeight / viewHeight)
    }

    /** Composes a card-relative [region] with a [frame] that is itself relative to the view. */
    fun regionInFrame(frame: RelativeRect, region: RelativeRect): RelativeRect {
        val width = frame.right - frame.left
        val height = frame.bottom - frame.top
        return RelativeRect(
            frame.left + region.left * width, frame.top + region.top * height,
            frame.left + region.right * width, frame.top + region.bottom * height,
        )
    }

    private fun clamp(
        left: Float, top: Float, right: Float, bottom: Float,
        imageWidth: Int, imageHeight: Int,
    ): PixelRect? {
        val rect = PixelRect(
            floor(left + FLOAT_NOISE_PX).toInt().coerceIn(0, imageWidth),
            floor(top + FLOAT_NOISE_PX).toInt().coerceIn(0, imageHeight),
            ceil(right - FLOAT_NOISE_PX).toInt().coerceIn(0, imageWidth),
            ceil(bottom - FLOAT_NOISE_PX).toInt().coerceIn(0, imageHeight),
        )
        return rect.takeIf { it.width >= MIN_ROI_PX && it.height >= MIN_ROI_PX }
    }
}
