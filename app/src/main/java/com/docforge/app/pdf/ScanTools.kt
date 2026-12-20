package com.docforge.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import java.io.File
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One corner of the page quad, normalized to the captured image (0..1). */
data class ScanCorner(val x: Float, val y: Float)

/** Post-processing applied to a scanned page before it is written into the PDF. */
enum class ScanEnhance(val label: String) {
    COLOR("Color"),
    ENHANCED("Enhanced"),
    GRAYSCALE("Grayscale"),
    BW("B & W"),
    // v8b filters. MAGIC_SHARP is a preset combination, so one tap gives both looks.
    MAGIC_COLOR("Magic color"),
    UNSHARP("Unsharp mask"),
    DENOISE("Denoise"),
    SHADOW_REMOVAL("Shadow removal"),
    MAGIC_SHARP("Magic + sharp")
}

/**
 * One page of a scan session. [file] is a capture in the app cache; [corners] is the crop quad
 * in normalized image coordinates in the order top-left, top-right, bottom-right, bottom-left.
 */
data class ScanPage(
    val file: File,
    val corners: List<ScanCorner> = fullFrame(),
    val enhance: ScanEnhance = ScanEnhance.ENHANCED
) {
    companion object {
        /** The whole image, used until the user moves a corner. */
        fun fullFrame(): List<ScanCorner> = listOf(
            ScanCorner(0f, 0f),
            ScanCorner(1f, 0f),
            ScanCorner(1f, 1f),
            ScanCorner(0f, 1f)
        )
    }
}

/**
 * Camera scanning without OpenCV or any native dependency.
 *
 * - Edge detection is a deliberately simple heuristic: the captured frame is downscaled, turned
 *   into a foreground mask of the brightest/darkest region (depending on the polarity around the
 *   border), and the mask bounding box becomes the starting quad. It is a starting point, not a
 *   promise: the user can drag all four corners.
 * - Perspective correction uses android.graphics.Matrix.setPolyToPoly with four point pairs,
 *   which is a real projective transform, then draws the source into the destination rectangle.
 * - Enhancement is a percentile brightness/contrast stretch, grayscale, or a local-mean
 *   threshold for black and white.
 */
object ScanTools {

    /** Longest side used for the preview bitmap in the crop UI. */
    const val PREVIEW_MAX_SIDE = 1400

    /** Longest side written into the PDF. Keeps memory and file size reasonable. */
    const val OUTPUT_MAX_SIDE = 2200

    /** Decodes a capture, downsampled so its longest side is at most [maxSide]. */
    fun load(file: File, maxSide: Int = PREVIEW_MAX_SIDE): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(file.absolutePath, options)
    }.getOrNull()

    /**
     * Guesses the page quad. Returns the full frame when the guess is weak, so the result is
     * always usable as a starting point.
     */
    fun detectCorners(bitmap: Bitmap): List<ScanCorner> {
        val targetWidth = 200
        val scale = targetWidth.toFloat() / bitmap.width.coerceAtLeast(1)
        val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(bitmap, targetWidth, height, false)
        val pixels = IntArray(targetWidth * height)
        small.getPixels(pixels, 0, targetWidth, 0, 0, targetWidth, height)
        small.recycle()

        fun luminance(index: Int): Int {
            val p = pixels[index]
            return (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000
        }

        // Polarity: compare the mean brightness of the outer border with the whole frame.
        var borderSum = 0L
        var borderCount = 0
        for (x in 0 until targetWidth) {
            borderSum += luminance(x)
            borderSum += luminance((height - 1) * targetWidth + x)
            borderCount += 2
        }
        for (y in 0 until height) {
            borderSum += luminance(y * targetWidth)
            borderSum += luminance(y * targetWidth + targetWidth - 1)
            borderCount += 2
        }
        val borderMean = borderSum.toFloat() / borderCount.coerceAtLeast(1)
        var centerSum = 0L
        var centerCount = 0
        for (y in height / 3 until height * 2 / 3) {
            for (x in targetWidth / 3 until targetWidth * 2 / 3) {
                centerSum += luminance(y * targetWidth + x)
                centerCount++
            }
        }
        val centerMean = centerSum.toFloat() / centerCount.coerceAtLeast(1)
        val pageIsBright = centerMean >= borderMean
        val threshold = (borderMean + centerMean) / 2f

        fun isPage(index: Int): Boolean {
            val value = luminance(index)
            return if (pageIsBright) value >= threshold else value <= threshold
        }

        // Keep only rows/columns with enough page pixels; that rejects thin border noise.
        val minFraction = 0.35f
        var top = -1
        var bottom = -1
        var left = -1
        var right = -1
        for (y in 0 until height) {
            var count = 0
            for (x in 0 until targetWidth) if (isPage(y * targetWidth + x)) count++
            if (count >= targetWidth * minFraction) {
                if (top < 0) top = y
                bottom = y
            }
        }
        for (x in 0 until targetWidth) {
            var count = 0
            for (y in 0 until height) if (isPage(y * targetWidth + x)) count++
            if (count >= height * minFraction) {
                if (left < 0) left = x
                right = x
            }
        }
        if (top < 0 || left < 0 || right <= left || bottom <= top) return ScanPage.fullFrame()
        val boxW = (right - left).toFloat() / targetWidth
        val boxH = (bottom - top).toFloat() / height
        // A guess that is tiny or covers almost everything adds no information.
        if (boxW < 0.35f || boxH < 0.35f || (boxW > 0.98f && boxH > 0.98f)) return ScanPage.fullFrame()
        val x0 = left.toFloat() / targetWidth
        val x1 = (right + 1).toFloat() / targetWidth
        val y0 = top.toFloat() / height
        val y1 = (bottom + 1).toFloat() / height
        return listOf(
            ScanCorner(x0, y0),
            ScanCorner(x1, y0),
            ScanCorner(x1, y1),
            ScanCorner(x0, y1)
        )
    }

    /** True when [corners] is the untouched full frame. */
    fun isFullFrame(corners: List<ScanCorner>): Boolean {
        if (corners.size != 4) return true
        val reference = ScanPage.fullFrame()
        return corners.indices.all { i ->
            kotlin.math.abs(corners[i].x - reference[i].x) < 0.002f &&
                kotlin.math.abs(corners[i].y - reference[i].y) < 0.002f
        }
    }

    /**
     * Applies a perspective transform that maps the [corners] quad onto a rectangle, and
     * downscales the result so its longest side is at most [maxSide].
     */
    fun warp(source: Bitmap, corners: List<ScanCorner>, maxSide: Int = OUTPUT_MAX_SIDE): Bitmap {
        if (corners.size != 4 || isFullFrame(corners)) {
            return scaleToFit(source, maxSide)
        }
        val w = source.width.toFloat()
        val h = source.height.toFloat()
        val points = floatArrayOf(
            corners[0].x * w, corners[0].y * h,
            corners[1].x * w, corners[1].y * h,
            corners[2].x * w, corners[2].y * h,
            corners[3].x * w, corners[3].y * h
        )
        val widthTop = hypot(points[2] - points[0], points[3] - points[1])
        val widthBottom = hypot(points[6] - points[4], points[7] - points[5])
        val heightLeft = hypot(points[4] - points[0], points[5] - points[1])
        val heightRight = hypot(points[6] - points[2], points[7] - points[3])
        var outW = ((widthTop + widthBottom) / 2f).roundToInt().coerceAtLeast(16)
        var outH = ((heightLeft + heightRight) / 2f).roundToInt().coerceAtLeast(16)
        val longest = max(outW, outH)
        if (longest > maxSide) {
            val f = maxSide.toFloat() / longest
            outW = (outW * f).roundToInt().coerceAtLeast(16)
            outH = (outH * f).roundToInt().coerceAtLeast(16)
        }
        val destination = floatArrayOf(0f, 0f, outW.toFloat(), 0f, outW.toFloat(), outH.toFloat(), 0f, outH.toFloat())
        val matrix = Matrix()
        if (!matrix.setPolyToPoly(points, 0, destination, 0, 4)) return scaleToFit(source, maxSide)
        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        output.eraseColor(Color.WHITE)
        val canvas = Canvas(output)
        canvas.drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return output
    }

    /** Applies the [mode] look. Returns the same bitmap when no change is needed. */
    fun enhance(source: Bitmap, mode: ScanEnhance): Bitmap = when (mode) {
        ScanEnhance.COLOR -> source
        ScanEnhance.ENHANCED -> applyColorMatrix(source, autoLevelMatrix(source))
        ScanEnhance.GRAYSCALE -> applyColorMatrix(source, ColorMatrix().apply { setSaturation(0f) })
        ScanEnhance.BW -> binarize(source)
        ScanEnhance.MAGIC_COLOR -> magicColor(source)
        ScanEnhance.UNSHARP -> unsharp(source)
        ScanEnhance.DENOISE -> denoise(source)
        ScanEnhance.SHADOW_REMOVAL -> removeShadows(source)
        ScanEnhance.MAGIC_SHARP -> unsharp(magicColor(source))
    }

    /**
     * Magic color: pushes near-white pixels to pure white and lifts the remaining colour, so a
     * grey paper background disappears while coloured ink and stamps stay readable.
     */
    private fun magicColor(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val output = source.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(width * height)
        output.getPixels(pixels, 0, width, 0, 0, width, height)
        val white = 190
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val luma = (r * 299 + g * 587 + b * 114) / 1000
            pixels[i] = if (luma >= white) {
                0xFFFFFFFF.toInt()
            } else {
                val boost = 1.25f
                val nr = (r * boost).toInt().coerceAtMost(255)
                val ng = (g * boost).toInt().coerceAtMost(255)
                val nb = (b * boost).toInt().coerceAtMost(255)
                (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        output.setPixels(pixels, 0, width, 0, 0, width, height)
        return output
    }

    /** 3x3 unsharp mask: centre 5, neighbours -1, clamped. Edges only need one pass. */
    private fun unsharp(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        if (width < 3 || height < 3) return source
        val input = IntArray(width * height)
        source.getPixels(input, 0, width, 0, 0, width, height)
        val output = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val index = y * width + x
                val c = input[index]
                var nr = (c shr 16 and 0xFF) * 5
                var ng = (c shr 8 and 0xFF) * 5
                var nb = (c and 0xFF) * 5
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = (x + dx).coerceIn(0, width - 1)
                    val ny = (y + dy).coerceIn(0, height - 1)
                    val n = input[ny * width + nx]
                    nr -= n shr 16 and 0xFF
                    ng -= n shr 8 and 0xFF
                    nb -= n and 0xFF
                }
                val r = nr.coerceIn(0, 255)
                val g = ng.coerceIn(0, 255)
                val b = nb.coerceIn(0, 255)
                output[index] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(output, width, height, Bitmap.Config.ARGB_8888)
    }

    /** 3x3 median filter: removes speckles without blurring letters like a mean filter would. */
    private fun denoise(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        if (width < 3 || height < 3) return source
        val input = IntArray(width * height)
        source.getPixels(input, 0, width, 0, 0, width, height)
        val output = IntArray(width * height)
        val window = IntArray(9)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var k = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = (x + dx).coerceIn(0, width - 1)
                    val ny = (y + dy).coerceIn(0, height - 1)
                    val c = input[ny * width + nx]
                    window[k++] = (c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114
                }
                window.sort()
                val median = window[4] / 1000
                output[y * width + x] = (0xFF shl 24) or (median shl 16) or (median shl 8) or median
            }
        }
        return Bitmap.createBitmap(output, width, height, Bitmap.Config.ARGB_8888)
    }

    /**
     * Shadow removal: divides each pixel by the local brightest value of its 32 px tile, so a
     * gradient shadow across the page becomes an even white background.
     */
    private fun removeShadows(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val output = source.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(width * height)
        output.getPixels(pixels, 0, width, 0, 0, width, height)
        val tile = 32
        val tilesX = (width + tile - 1) / tile
        val tilesY = (height + tile - 1) / tile
        val brightest = IntArray(tilesX * tilesY)
        for (ty in 0 until tilesY) {
            for (tx in 0 until tilesX) {
                var max = 1
                for (y in ty * tile until minOf((ty + 1) * tile, height)) {
                    for (x in tx * tile until minOf((tx + 1) * tile, width)) {
                        val c = pixels[y * width + x]
                        val luma = ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
                        if (luma > max) max = luma
                    }
                }
                brightest[ty * tilesX + tx] = max
            }
        }
        for (y in 0 until height) {
            for (x in 0 until width) {
                val reference = brightest[(y / tile) * tilesX + (x / tile)].coerceAtLeast(1)
                val index = y * width + x
                val c = pixels[index]
                fun scale(channel: Int): Int = (channel * 255 / reference).coerceIn(0, 255)
                val r = scale(c shr 16 and 0xFF)
                val g = scale(c shr 8 and 0xFF)
                val b = scale(c and 0xFF)
                pixels[index] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        output.setPixels(pixels, 0, width, 0, 0, width, height)
        return output
    }

    /** Full pipeline for one scan page: crop, then enhance. */
    fun renderPage(page: ScanPage, maxSide: Int = OUTPUT_MAX_SIDE): Bitmap {
        val source = load(page.file, maxSide) ?: error("Cannot read the captured image")
        val warped = warp(source, page.corners, maxSide)
        if (warped !== source) source.recycle()
        val enhanced = enhance(warped, page.enhance)
        if (enhanced !== warped) warped.recycle()
        return enhanced
    }

    /**
     * Builds a PDF from the scan pages, one page per capture, A4 portrait with a small margin.
     * Returns the number of written pages.
     */
    fun createPdf(context: Context, pages: List<ScanPage>, output: Uri): Int {
        if (pages.isEmpty()) error("There are no scanned pages")
        PDDocument().use { doc ->
            pages.forEach { scanPage ->
                val bitmap = renderPage(scanPage)
                try {
                    val page = PDPage(PDRectangle.A4)
                    doc.addPage(page)
                    val margin = 18f
                    val availableW = page.mediaBox.width - margin * 2
                    val availableH = page.mediaBox.height - margin * 2
                    val scale = min(availableW / bitmap.width, availableH / bitmap.height)
                    val drawW = bitmap.width * scale
                    val drawH = bitmap.height * scale
                    val x = (page.mediaBox.width - drawW) / 2f
                    val y = (page.mediaBox.height - drawH) / 2f
                    val image = if (scanPage.enhance == ScanEnhance.BW) {
                        LosslessFactory.createFromImage(doc, bitmap)
                    } else {
                        JPEGFactory.createFromImage(doc, bitmap, 0.85f)
                    }
                    PDPageContentStream(doc, page).use { cs -> cs.drawImage(image, x, y, drawW, drawH) }
                } finally {
                    bitmap.recycle()
                }
            }
            PdfIo.saveToUri(context, doc, output, "scan")
            return pages.size
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun scaleToFit(source: Bitmap, maxSide: Int): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxSide) return source
        val scale = maxSide.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
            source,
            (source.width * scale).roundToInt().coerceAtLeast(1),
            (source.height * scale).roundToInt().coerceAtLeast(1),
            true
        )
        return scaled
    }

    private fun applyColorMatrix(source: Bitmap, matrix: ColorMatrix): Bitmap {
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }

    /**
     * Builds a linear brightness/contrast matrix from the 2nd and 98th brightness percentiles,
     * which brightens dull captures without clipping the white paper.
     */
    private fun autoLevelMatrix(source: Bitmap): ColorMatrix {
        val histogram = IntArray(256)
        var samples = 0
        val step = max(1, max(source.width, source.height) / 300)
        var y = 0
        while (y < source.height) {
            var x = 0
            while (x < source.width) {
                val pixel = source.getPixel(x, y)
                val value = (Color.red(pixel) * 299 + Color.green(pixel) * 587 + Color.blue(pixel) * 114) / 1000
                histogram[value]++
                samples++
                x += step
            }
            y += step
        }
        if (samples == 0) return ColorMatrix()
        val lowTarget = (samples * 0.02).toInt()
        val highTarget = (samples * 0.98).toInt()
        var cumulative = 0
        var low = 0
        var high = 255
        for (i in 0..255) {
            cumulative += histogram[i]
            if (cumulative <= lowTarget) low = i
            if (cumulative <= highTarget) high = i
        }
        if (high - low < 24) return ColorMatrix()
        val scale = 255f / (high - low)
        val offset = -low * scale
        // A small extra contrast boost makes text edges cleaner on phone captures.
        val boosted = (scale * 1.08f).coerceAtMost(3f)
        val boostedOffset = offset - 4f
        return ColorMatrix(
            floatArrayOf(
                boosted, 0f, 0f, 0f, boostedOffset,
                0f, boosted, 0f, 0f, boostedOffset,
                0f, 0f, boosted, 0f, boostedOffset,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    /**
     * Black and white with a local mean threshold (integral image). This keeps faint pencil
     * strokes and uneven lighting usable, where a single global threshold would fail.
     */
    private fun binarize(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        if (width < 2 || height < 2) return source
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        val integral = LongArray((width + 1) * (height + 1))
        for (y in 0 until height) {
            var rowSum = 0L
            for (x in 0 until width) {
                val p = pixels[y * width + x]
                rowSum += (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000
                integral[(y + 1) * (width + 1) + (x + 1)] = integral[y * (width + 1) + (x + 1)] + rowSum
            }
        }
        val radius = max(6, width / 28)
        val out = IntArray(width * height)
        for (y in 0 until height) {
            val y0 = (y - radius).coerceAtLeast(0)
            val y1 = (y + radius + 1).coerceAtMost(height)
            for (x in 0 until width) {
                val x0 = (x - radius).coerceAtLeast(0)
                val x1 = (x + radius + 1).coerceAtMost(width)
                val area = (x1 - x0) * (y1 - y0)
                val sum = integral[y1 * (width + 1) + x1] -
                    integral[y0 * (width + 1) + x1] -
                    integral[y1 * (width + 1) + x0] +
                    integral[y0 * (width + 1) + x0]
                val localMean = sum.toFloat() / area
                val p = pixels[y * width + x]
                val value = (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000
                out[y * width + x] = if (value < localMean * 0.93f) Color.BLACK else Color.WHITE
            }
        }
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        output.setPixels(out, 0, width, 0, 0, width, height)
        return output
    }
}
