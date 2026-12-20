package com.docforge.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import com.docforge.app.annotations.FontCatalog
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix

/** Where the watermark is placed on each page. */
enum class WatermarkPosition(val label: String) {
    CENTER("Center"),
    TILED("Tiled"),
    CORNER("Corner")
}

/** Page selection mode for the watermark. */
enum class WatermarkPageMode(val label: String) {
    ALL("All"),
    CUSTOM("Custom")
}

/** All watermark settings. Either [text] (text watermark) or [imageUri] (image watermark) is set. */
data class WatermarkSpec(
    val text: String = "CONFIDENTIAL",
    val imageUri: Uri? = null,
    val fontFamily: String = FontCatalog.DEFAULT,
    val fontSize: Float = 48f,
    val color: String = "#808080",
    val opacity: Float = 0.3f,
    val rotation: Float = 45f,
    val position: WatermarkPosition = WatermarkPosition.CENTER,
    val pageMode: WatermarkPageMode = WatermarkPageMode.ALL,
    val pageRange: String = "",
    val imageWidthFraction: Float = 0.4f
)

/**
 * Draws text or image watermarks over existing page content.
 *
 * Geometry is handled in *display space* (points, origin top-left, y down) and mapped into PDF
 * user space with one matrix per page that respects the crop box and the page /Rotate value.
 * Watermarks are appended as a new content stream, so the original page content is preserved.
 */
object WatermarkTools {

    /** Returns the number of pages that received the watermark. */
    fun apply(context: Context, source: Uri, output: Uri, spec: WatermarkSpec): Int {
        val imageBitmap: Bitmap? = spec.imageUri?.let { uri ->
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }
        if (spec.imageUri != null && imageBitmap == null) error("Cannot read the watermark image")
        if (spec.imageUri == null && spec.text.isBlank()) error("Enter watermark text")

        val doc = PdfIo.open(context, source)
        try {
            val targets = targetPages(doc.numberOfPages, spec)
            if (targets.isEmpty()) error("The page range does not match any page")
            val fonts = HashMap<String, PDType0Font>()
            val image = imageBitmap?.let { LosslessFactory.createFromImage(doc, it) }
            for (pageIndex in targets) {
                val page = doc.pages.get(pageIndex)
                val box = page.cropBox
                val rot = ((page.rotation % 360) + 360) % 360
                val boxW = box.width.coerceAtLeast(1f)
                val boxH = box.height.coerceAtLeast(1f)
                val displayW = if (rot == 90 || rot == 270) boxH else boxW
                val displayH = if (rot == 90 || rot == 270) boxW else boxH
                val matrix = displayToPdf(box, rot)

                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.saveGraphicsState()
                    cs.transform(matrix)
                    val gs = PDExtendedGraphicsState()
                    gs.setNonStrokingAlphaConstant(spec.opacity.coerceIn(0.02f, 1f))
                    gs.setStrokingAlphaConstant(spec.opacity.coerceIn(0.02f, 1f))
                    cs.setGraphicsStateParameters(gs)

                    if (image != null) {
                        drawImageWatermark(cs, image, spec, displayW, displayH)
                    } else {
                        // Imported fonts are embedded as a subset, like the bundled ones.
                        val custom = if (spec.fontFamily in FontCatalog.families) {
                            null
                        } else {
                            com.docforge.app.data.UserFontStore(context).fileFor(spec.fontFamily)
                        }
                        val font = if (custom != null) {
                            fonts.getOrPut("file:${custom.absolutePath}") {
                                custom.inputStream().use { PDType0Font.load(doc, it, true) }
                            }
                        } else {
                            fonts.getOrPut(FontCatalog.assetPath(spec.fontFamily, false, false)) {
                                context.assets.open(FontCatalog.assetPath(spec.fontFamily, false, false))
                                    .use { PDType0Font.load(doc, it, true) }
                            }
                        }
                        drawTextWatermark(cs, font, spec, displayW, displayH)
                    }
                    cs.restoreGraphicsState()
                }
            }
            PdfIo.saveToUri(context, doc, output, "watermark")
            return targets.size
        } finally {
            doc.close()
            imageBitmap?.recycle()
        }
    }

    /** Parses "1-3,5" into 0-based page indices. */
    fun targetPages(pageCount: Int, spec: WatermarkSpec): List<Int> {
        if (spec.pageMode == WatermarkPageMode.ALL) return (0 until pageCount).toList()
        return parsePageRange(spec.pageRange, pageCount)
    }

    /** Parses a page range string such as "1-3,5" into sorted 0-based indices. */
    fun parsePageRange(range: String, pageCount: Int): List<Int> {
        val result = sortedSetOf<Int>()
        range.split(',').forEach { rawPart ->
            val part = rawPart.trim()
            if (part.isEmpty()) return@forEach
            val dash = part.indexOf('-')
            if (dash > 0) {
                val start = part.substring(0, dash).trim().toIntOrNull() ?: return@forEach
                val end = part.substring(dash + 1).trim().toIntOrNull() ?: return@forEach
                val lo = minOf(start, end).coerceAtLeast(1)
                val hi = maxOf(start, end).coerceAtMost(pageCount)
                for (p in lo..hi) result.add(p - 1)
            } else {
                val p = part.toIntOrNull() ?: return@forEach
                if (p in 1..pageCount) result.add(p - 1)
            }
        }
        return result.toList()
    }

    // ---------------------------------------------------------------- drawing

    private fun drawTextWatermark(
        cs: PDPageContentStream,
        font: PDType0Font,
        spec: WatermarkSpec,
        displayW: Float,
        displayH: Float
    ) {
        val color = parseColor(spec.color)
        cs.setNonStrokingColor(Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f)
        val size = spec.fontSize.coerceIn(6f, 300f)
        val text = sanitize(spec.text, font)
        if (text.isBlank()) return
        val textWidth = runCatching { font.getStringWidth(text) / 1000f * size }.getOrDefault(size * text.length * 0.5f)

        when (spec.position) {
            WatermarkPosition.CENTER -> {
                drawText(cs, font, text, size, displayW / 2f, displayH / 2f, textWidth, spec.rotation)
            }
            WatermarkPosition.CORNER -> {
                val margin = 20f
                val cx = displayW - margin - textWidth * 0.5f
                val cy = displayH - margin - size * 0.5f
                drawText(cs, font, text, size, cx.coerceAtLeast(textWidth / 2f + 4f), cy, textWidth, spec.rotation)
            }
            WatermarkPosition.TILED -> {
                val stepX = (textWidth * 1.6f + size * 2f).coerceAtLeast(60f)
                val stepY = (size * 4.5f).coerceAtLeast(40f)
                var y = stepY / 2f
                var row = 0
                while (y < displayH + stepY) {
                    var x = if (row % 2 == 0) stepX / 2f else stepX
                    while (x < displayW + stepX) {
                        drawText(cs, font, text, size, x, y, textWidth, spec.rotation)
                        x += stepX
                    }
                    y += stepY
                    row++
                }
            }
        }
    }

    private fun drawImageWatermark(
        cs: PDPageContentStream,
        image: com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject,
        spec: WatermarkSpec,
        displayW: Float,
        displayH: Float
    ) {
        val w = (displayW * spec.imageWidthFraction.coerceIn(0.05f, 1f)).coerceAtLeast(12f)
        val h = w * image.height / image.width.coerceAtLeast(1)
        when (spec.position) {
            WatermarkPosition.CENTER -> drawImage(cs, image, displayW / 2f, displayH / 2f, w, h, spec.rotation)
            WatermarkPosition.CORNER -> {
                val margin = 20f
                drawImage(cs, image, displayW - margin - w / 2f, displayH - margin - h / 2f, w, h, spec.rotation)
            }
            WatermarkPosition.TILED -> {
                val stepX = w * 1.8f
                val stepY = h * 2.2f
                var y = stepY / 2f
                while (y < displayH + stepY) {
                    var x = stepX / 2f
                    while (x < displayW + stepX) {
                        drawImage(cs, image, x, y, w, h, spec.rotation)
                        x += stepX
                    }
                    y += stepY
                }
            }
        }
    }

    /** Draws text centered on (cx, cy) in display space, rotated clockwise by [degrees]. */
    private fun drawText(
        cs: PDPageContentStream,
        font: PDType0Font,
        text: String,
        size: Float,
        cx: Float,
        cy: Float,
        textWidth: Float,
        degrees: Float
    ) {
        val rad = Math.toRadians(degrees.toDouble())
        val a = kotlin.math.cos(rad).toFloat()
        val b = kotlin.math.sin(rad).toFloat()
        val c = -kotlin.math.sin(rad).toFloat()
        val d = kotlin.math.cos(rad).toFloat()
        // Text starts at (tx, ty) so the middle of the run lands on (cx, cy) after rotation.
        val localX = -textWidth / 2f
        val localY = -size * 0.35f
        val tx = cx + a * localX + c * localY
        val ty = cy + b * localX + d * localY
        cs.beginText()
        cs.setFont(font, size)
        cs.setTextMatrix(Matrix(a, b, c, d, tx, ty))
        cs.showText(text)
        cs.endText()
    }

    /** Draws an image centered on (cx, cy) in display space, rotated clockwise by [degrees]. */
    private fun drawImage(
        cs: PDPageContentStream,
        image: com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        degrees: Float
    ) {
        cs.saveGraphicsState()
        cs.transform(Matrix.getTranslateInstance(cx, cy))
        if (degrees != 0f) cs.transform(Matrix.getRotateInstance(Math.toRadians(degrees.toDouble()), 0f, 0f))
        // Flip vertically inside the y-down display space so the image is upright.
        cs.transform(Matrix.getTranslateInstance(-w / 2f, h / 2f))
        cs.transform(Matrix.getScaleInstance(1f, -1f))
        cs.drawImage(image, 0f, 0f, w, h)
        cs.restoreGraphicsState()
    }

    // ---------------------------------------------------------------- helpers

    /** Matrix that maps display points (top-left origin, y down) into PDF user space. */
    fun displayToPdf(box: com.tom_roush.pdfbox.pdmodel.common.PDRectangle, rotation: Int): Matrix {
        val llx = box.lowerLeftX
        val lly = box.lowerLeftY
        val urx = box.upperRightX
        val ury = box.upperRightY
        return when (rotation) {
            90 -> Matrix(0f, 1f, 1f, 0f, llx, lly)
            180 -> Matrix(-1f, 0f, 0f, 1f, urx, lly)
            270 -> Matrix(0f, -1f, -1f, 0f, urx, ury)
            else -> Matrix(1f, 0f, 0f, -1f, llx, ury)
        }
    }

    private fun sanitize(text: String, font: PDType0Font): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val s = String(Character.toChars(cp))
            if (runCatching { font.getStringWidth(s) }.isSuccess) sb.append(s)
            i += Character.charCount(cp)
        }
        return sb.toString()
    }

    private fun parseColor(hex: String): Int = runCatching { Color.parseColor(hex) }.getOrDefault(Color.GRAY)
}
