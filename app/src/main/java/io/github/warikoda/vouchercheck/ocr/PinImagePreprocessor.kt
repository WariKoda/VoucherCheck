// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ocr

import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 8-bit grayscale image, row-major, no row padding. */
class GrayImage(val width: Int, val height: Int, val pixels: ByteArray) {
    init {
        require(width > 0 && height > 0) { "Image size must be positive: ${width}x$height" }
        require(pixels.size == width * height) { "Expected ${width * height} pixels, got ${pixels.size}" }
    }

    operator fun get(x: Int, y: Int): Int = pixels[y * width + x].toInt() and 0xFF

    fun toArgbPixels(): IntArray = IntArray(pixels.size) {
        val gray = pixels[it].toInt() and 0xFF
        (0xFF shl 24) or (gray shl 16) or (gray shl 8) or gray
    }

    override fun equals(other: Any?): Boolean =
        other is GrayImage && width == other.width && height == other.height && pixels.contentEquals(other.pixels)

    override fun hashCode(): Int = 31 * (31 * width + height) + pixels.contentHashCode()

    override fun toString(): String = "GrayImage(${width}x$height)"
}

/**
 * Pixel-buffer transforms that turn a camera luma crop into a binarized, dark-on-light image for
 * Tesseract. Scratch-off PINs sit on uneven, reflective foil. [prepareDarkInk] keeps only clearly
 * dark ink and so drops mid-tone foil residue; [prepare] thresholds against the local mean instead
 * and survives faint or uneven ink at the cost of more speckle, which component cleanup removes.
 */
object PinImagePreprocessor {
    const val TARGET_HEIGHT_PX = 96
    const val BORDER_PX = 10
    const val DEFAULT_SENSITIVITY = 0.36f
    const val DARK_INK_THRESHOLD = 95
    private const val MIN_COMPONENT_HEIGHT_PX = 10
    private const val MIN_COMPONENT_HEIGHT_RATIO = 0.55f
    private const val MAX_COMPONENT_ASPECT = 3.5f
    private const val MIN_SURVIVING_INK_RATIO = 0.15f
    private const val BLACK: Byte = 0
    private const val WHITE: Byte = -1

    /**
     * Copies [roi] (upright pixel coordinates) out of a camera Y plane. [rotationDegrees] is the
     * clockwise rotation that makes the camera buffer upright (`ImageInfo.getRotationDegrees`).
     */
    fun extractUprightCrop(
        buffer: ByteBuffer,
        rowStride: Int,
        pixelStride: Int,
        bufferWidth: Int,
        bufferHeight: Int,
        rotationDegrees: Int,
        roi: PixelRect,
    ): GrayImage {
        require(rotationDegrees in setOf(0, 90, 180, 270)) { "Unsupported rotation: $rotationDegrees" }
        val uprightWidth = if (rotationDegrees % 180 == 0) bufferWidth else bufferHeight
        val uprightHeight = if (rotationDegrees % 180 == 0) bufferHeight else bufferWidth
        require(roi.left >= 0 && roi.top >= 0 && roi.right <= uprightWidth && roi.bottom <= uprightHeight) {
            "ROI $roi outside ${uprightWidth}x$uprightHeight"
        }
        require(roi.width > 0 && roi.height > 0) { "ROI $roi is empty" }

        val out = ByteArray(roi.width * roi.height)
        for (y in 0 until roi.height) {
            val uy = roi.top + y
            for (x in 0 until roi.width) {
                val ux = roi.left + x
                val sx: Int
                val sy: Int
                when (rotationDegrees) {
                    0 -> { sx = ux; sy = uy }
                    90 -> { sx = uy; sy = bufferHeight - 1 - ux }
                    180 -> { sx = bufferWidth - 1 - ux; sy = bufferHeight - 1 - uy }
                    else -> { sx = bufferWidth - 1 - uy; sy = ux }
                }
                out[y * roi.width + x] = buffer.get(sy * rowStride + sx * pixelStride)
            }
        }
        return GrayImage(roi.width, roi.height, out)
    }

    fun rotateQuarterTurns(image: GrayImage, turns: Int): GrayImage {
        val normalized = Math.floorMod(turns, 4)
        if (normalized == 0) return image
        val w = image.width
        val h = image.height
        val outWidth = if (normalized == 2) w else h
        val outHeight = if (normalized == 2) h else w
        val out = ByteArray(w * h)
        for (dy in 0 until outHeight) {
            for (dx in 0 until outWidth) {
                val sx: Int
                val sy: Int
                when (normalized) {
                    1 -> { sx = dy; sy = h - 1 - dx }
                    2 -> { sx = w - 1 - dx; sy = h - 1 - dy }
                    else -> { sx = w - 1 - dy; sy = dx }
                }
                out[dy * outWidth + dx] = image.pixels[sy * w + sx]
            }
        }
        return GrayImage(outWidth, outHeight, out)
    }

    /** Bilinear resize; used both to enlarge small crops and to shrink large ones. */
    fun resize(image: GrayImage, outWidth: Int, outHeight: Int): GrayImage {
        require(outWidth > 0 && outHeight > 0) { "Output size must be positive: ${outWidth}x$outHeight" }
        if (outWidth == image.width && outHeight == image.height) return image
        val scaleX = image.width.toFloat() / outWidth
        val scaleY = image.height.toFloat() / outHeight
        val out = ByteArray(outWidth * outHeight)
        for (dy in 0 until outHeight) {
            val fy = ((dy + 0.5f) * scaleY - 0.5f).coerceIn(0f, (image.height - 1).toFloat())
            val y0 = fy.toInt()
            val y1 = min(y0 + 1, image.height - 1)
            val wy = fy - y0
            for (dx in 0 until outWidth) {
                val fx = ((dx + 0.5f) * scaleX - 0.5f).coerceIn(0f, (image.width - 1).toFloat())
                val x0 = fx.toInt()
                val x1 = min(x0 + 1, image.width - 1)
                val wx = fx - x0
                val top = image[x0, y0] * (1 - wx) + image[x1, y0] * wx
                val bottom = image[x0, y1] * (1 - wx) + image[x1, y1] * wx
                out[dy * outWidth + dx] = (top * (1 - wy) + bottom * wy + 0.5f).toInt().toByte()
            }
        }
        return GrayImage(outWidth, outHeight, out)
    }

    /** Scales to [targetHeight] keeping the aspect ratio, so glyph size reaching Tesseract does not depend on the crop size. */
    fun resizeToHeight(image: GrayImage, targetHeight: Int = TARGET_HEIGHT_PX): GrayImage {
        require(targetHeight > 0) { "targetHeight must be positive: $targetHeight" }
        val width = max(1, (image.width.toFloat() * targetHeight / image.height).roundToInt())
        return resize(image, width, targetHeight)
    }

    /**
     * Linear stretch between the [lowPercentile] and [highPercentile] gray levels. A flat image
     * (both percentiles equal) has no contrast to stretch and is returned unchanged.
     */
    fun stretchContrast(image: GrayImage, lowPercentile: Float = 0.02f, highPercentile: Float = 0.98f): GrayImage {
        require(lowPercentile in 0f..1f && highPercentile in 0f..1f && lowPercentile < highPercentile) {
            "Invalid percentiles: $lowPercentile..$highPercentile"
        }
        val histogram = IntArray(256)
        for (p in image.pixels) histogram[p.toInt() and 0xFF]++
        val total = image.pixels.size
        fun level(fraction: Float): Int {
            val target = (fraction * total).toInt()
            var cumulative = 0
            for (v in 0..255) {
                cumulative += histogram[v]
                if (cumulative > target) return v
            }
            return 255
        }
        val low = level(lowPercentile)
        val high = level(highPercentile)
        if (high <= low) return image
        val out = ByteArray(image.pixels.size) {
            val v = image.pixels[it].toInt() and 0xFF
            (((v - low).coerceIn(0, high - low)) * 255 / (high - low)).toByte()
        }
        return GrayImage(image.width, image.height, out)
    }

    /**
     * Bradley-Roth adaptive threshold: a pixel becomes black (0) when it is more than [sensitivity]
     * darker than the mean of its [windowSize] neighborhood, white (255) otherwise.
     */
    fun adaptiveThreshold(image: GrayImage, windowSize: Int, sensitivity: Float = DEFAULT_SENSITIVITY): GrayImage {
        require(windowSize >= 3) { "windowSize must be >= 3: $windowSize" }
        require(sensitivity in 0f..1f) { "sensitivity out of range: $sensitivity" }
        val w = image.width
        val h = image.height
        val integral = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var rowSum = 0L
            for (x in 0 until w) {
                rowSum += image[x, y]
                integral[(y + 1) * (w + 1) + x + 1] = integral[y * (w + 1) + x + 1] + rowSum
            }
        }
        val radius = windowSize / 2
        val out = ByteArray(w * h)
        for (y in 0 until h) {
            val y0 = max(0, y - radius)
            val y1 = min(h - 1, y + radius)
            for (x in 0 until w) {
                val x0 = max(0, x - radius)
                val x1 = min(w - 1, x + radius)
                val count = (x1 - x0 + 1) * (y1 - y0 + 1)
                val sum = integral[(y1 + 1) * (w + 1) + x1 + 1] - integral[y0 * (w + 1) + x1 + 1] -
                    integral[(y1 + 1) * (w + 1) + x0] + integral[y0 * (w + 1) + x0]
                out[y * w + x] = if (image[x, y] * count.toLong() < sum * (1f - sensitivity)) 0 else WHITE
            }
        }
        return GrayImage(w, h, out)
    }

    /**
     * Tesseract expects dark text on a light page. Text covers the minority of a PIN crop, so the
     * median gray level is the background; when it is dark the image is inverted. This has to happen
     * before thresholding: a local-mean threshold on light-on-dark text marks the background halo
     * around each stroke as foreground.
     */
    fun ensureDarkOnLight(image: GrayImage): GrayImage {
        val histogram = IntArray(256)
        for (p in image.pixels) histogram[p.toInt() and 0xFF]++
        var cumulative = 0
        var median = 255
        for (v in 0..255) {
            cumulative += histogram[v]
            if (cumulative * 2 >= image.pixels.size) {
                median = v
                break
            }
        }
        if (median >= 128) return image
        return GrayImage(image.width, image.height, ByteArray(image.pixels.size) { (255 - (image.pixels[it].toInt() and 0xFF)).toByte() })
    }

    /** Pixels darker than [threshold] become ink (0), everything else page (255). Expects dark-on-light input. */
    fun darkInkThreshold(image: GrayImage, threshold: Int = DARK_INK_THRESHOLD): GrayImage {
        require(threshold in 1..255) { "threshold out of range: $threshold" }
        return GrayImage(image.width, image.height, ByteArray(image.pixels.size) {
            if ((image.pixels[it].toInt() and 0xFF) < threshold) BLACK else WHITE
        })
    }

    /**
     * Removes foreground (black) components that cannot be PIN glyphs from a binarized image:
     * components touching the image border (card edge, neighbouring text), horizontal bars wider
     * than [MAX_COMPONENT_ASPECT] times their height (underlines), and specks shorter than
     * [MIN_COMPONENT_HEIGHT_RATIO] of the tallest remaining glyph.
     *
     * Dot-matrix digits fall apart into specks, so when cleanup would leave almost none of the ink
     * the input is returned as is instead of a blank page.
     */
    fun cleanComponents(binary: GrayImage): GrayImage {
        val w = binary.width
        val h = binary.height
        val labels = IntArray(w * h)
        val components = ArrayList<Component>()
        val stack = IntArray(w * h)
        for (start in 0 until w * h) {
            if (binary.pixels[start] != BLACK || labels[start] != 0) continue
            val id = components.size + 1
            val component = Component(id)
            var top = 0
            stack[top++] = start
            labels[start] = id
            while (top > 0) {
                val index = stack[--top]
                val x = index % w
                val y = index / w
                component.add(x, y)
                for (ny in max(0, y - 1)..min(h - 1, y + 1)) {
                    for (nx in max(0, x - 1)..min(w - 1, x + 1)) {
                        val neighbour = ny * w + nx
                        if (binary.pixels[neighbour] == BLACK && labels[neighbour] == 0) {
                            labels[neighbour] = id
                            stack[top++] = neighbour
                        }
                    }
                }
            }
            components += component
        }
        if (components.isEmpty()) return binary

        val inside = components.filter { !it.touchesBorder(w, h) && it.width <= it.height * MAX_COMPONENT_ASPECT }
        val tallest = inside.maxOfOrNull { it.height } ?: 0
        val minHeight = max(MIN_COMPONENT_HEIGHT_PX, (tallest * MIN_COMPONENT_HEIGHT_RATIO).toInt())
        val kept = inside.filter { it.height >= minHeight }.map { it.id }.toSet()

        val interiorInk = components.filter { !it.touchesBorder(w, h) }.sumOf { it.pixels }
        val keptInk = components.filter { it.id in kept }.sumOf { it.pixels }
        if (kept.isEmpty() || keptInk < interiorInk * MIN_SURVIVING_INK_RATIO) return binary

        return GrayImage(w, h, ByteArray(w * h) { if (labels[it] in kept) BLACK else WHITE })
    }

    private class Component(val id: Int) {
        var pixels = 0
        var minX = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE
        val width get() = maxX - minX + 1
        val height get() = maxY - minY + 1

        fun add(x: Int, y: Int) {
            pixels++
            minX = min(minX, x); maxX = max(maxX, x)
            minY = min(minY, y); maxY = max(maxY, y)
        }

        fun touchesBorder(imageWidth: Int, imageHeight: Int) =
            minX == 0 || minY == 0 || maxX == imageWidth - 1 || maxY == imageHeight - 1
    }

    fun pad(image: GrayImage, border: Int, value: Byte = WHITE): GrayImage {
        require(border >= 0) { "border must be >= 0: $border" }
        if (border == 0) return image
        val outWidth = image.width + 2 * border
        val outHeight = image.height + 2 * border
        val out = ByteArray(outWidth * outHeight) { value }
        for (y in 0 until image.height) {
            System.arraycopy(image.pixels, y * image.width, out, (y + border) * outWidth + border, image.width)
        }
        return GrayImage(outWidth, outHeight, out)
    }

    fun defaultWindowSize(width: Int, height: Int): Int {
        val size = max(15, min(width, height) / 3)
        return if (size % 2 == 0) size + 1 else size
    }

    /** Resize, contrast stretch and dark-on-light normalisation shared by both binarization paths. */
    private fun normalized(crop: GrayImage): GrayImage = ensureDarkOnLight(stretchContrast(resizeToHeight(crop)))

    fun prepareDarkInk(crop: GrayImage): GrayImage =
        pad(cleanComponents(darkInkThreshold(normalized(crop))), BORDER_PX)

    fun prepare(crop: GrayImage): GrayImage {
        val gray = normalized(crop)
        val binary = adaptiveThreshold(gray, defaultWindowSize(gray.width, gray.height))
        return pad(cleanComponents(binary), BORDER_PX)
    }
}
