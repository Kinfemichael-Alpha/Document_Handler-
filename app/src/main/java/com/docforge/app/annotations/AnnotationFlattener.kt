package com.docforge.app.annotations

import android.content.Context
import android.graphics.Color
import android.net.Uri
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Burns annotations into a copy of the PDF with PdfBox.
 *
 *  - Highlights go into a *prepended* content stream so they sit behind the page text.
 *  - Everything else goes into an *appended* content stream.
 *  - Text uses the bundled fonts from assets/fonts (embedded as Type0 subsets).
 *  - The source PDF is never modified: the result is written to a temporary file and copied to
 *    the destination Uri chosen by the user.
 */
object AnnotationFlattener {

    fun flatten(context: Context, source: Uri, annotations: List<Annotation>, output: Uri) {
        val temp = File(context.cacheDir, "flatten_${System.nanoTime()}.pdf")
        try {
            val input = context.contentResolver.openInputStream(source) ?: error("Cannot open the PDF")
            input.use { stream ->
                PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    val fonts = HashMap<String, PDType0Font>()
                    val byPage = annotations.filter { it.pageIndex in 0 until doc.numberOfPages }
                        .groupBy { it.pageIndex }
                    for ((pageIndex, list) in byPage) {
                        val page = doc.getPage(pageIndex)
                        val highlights = list.filter { it.type == AnnotationType.HIGHLIGHT }
                        if (highlights.isNotEmpty()) {
                            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.PREPEND, true, true)
                                .use { cs -> highlights.forEach { draw(context, doc, page, cs, it, fonts) } }
                        }
                        val rest = list.filter { it.type != AnnotationType.HIGHLIGHT }
                        if (rest.isNotEmpty()) {
                            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true)
                                .use { cs -> rest.forEach { draw(context, doc, page, cs, it, fonts) } }
                        }
                    }
                    doc.save(temp)
                }
            }
            val sink = context.contentResolver.openOutputStream(output, "wt") ?: error("Cannot write output")
            sink.use { out -> temp.inputStream().use { it.copyTo(out) } }
        } finally {
            temp.delete()
        }
    }

    // ---------------------------------------------------------------- drawing

    private fun draw(
        context: Context,
        doc: PDDocument,
        page: PDPage,
        cs: PDPageContentStream,
        annotation: Annotation,
        fonts: MutableMap<String, PDType0Font>
    ) {
        val box = page.cropBox
        val pageRot = normalizeRotation(page.rotation)
        val geo = Geometry(box, pageRot)

        cs.saveGraphicsState()
        applyAlpha(cs, annotation.style.opacity.coerceIn(0.05f, 1f))

        // Rotate around the bounds center when the annotation carries its own rotation.
        val ownRotation = annotation.rotation()
        if (abs(ownRotation) > 0.01f) {
            val center = geo.point(annotation.bounds.centerX, annotation.bounds.centerY)
            rotateAround(cs, center.first, center.second, ownRotation)
        }

        when (annotation.type) {
            AnnotationType.HIGHLIGHT -> {
                cs.setFill(color(annotation.style.color))
                annotation.quads().forEach { q ->
                    val r = geo.rect(q.x, q.y, q.x + q.w, q.y + q.h)
                    cs.addRect(r[0], r[1], r[2], r[3])
                }
                cs.fill()
            }
            AnnotationType.UNDERLINE, AnnotationType.STRIKETHROUGH -> {
                cs.setStroke(color(annotation.style.color))
                cs.setLineWidth(annotation.style.strokeWidth.coerceAtLeast(0.5f))
                annotation.quads().forEach { q ->
                    val r = geo.rect(q.x, q.y, q.x + q.w, q.y + q.h)
                    val y = if (annotation.type == AnnotationType.UNDERLINE) {
                        r[1] + r[3] * 0.08f
                    } else {
                        r[1] + r[3] * 0.45f
                    }
                    cs.moveTo(r[0], y)
                    cs.lineTo(r[0] + r[2], y)
                }
                cs.stroke()
            }
            AnnotationType.STICKY_NOTE -> drawStickyNote(cs, geo, annotation)
            AnnotationType.FREEHAND -> drawFreehand(cs, geo, annotation)
            AnnotationType.TEXT_BOX -> drawTextBox(context, doc, cs, geo, annotation, fonts)
            AnnotationType.RECTANGLE -> drawRectangle(cs, geo, annotation)
            AnnotationType.ELLIPSE -> drawEllipse(cs, geo, annotation)
            AnnotationType.LINE, AnnotationType.ARROW -> drawLineOrArrow(cs, geo, annotation)
            AnnotationType.SIGNATURE -> drawSignature(context, doc, cs, geo, annotation, fonts)
            AnnotationType.REDACTION -> drawRedaction(cs, geo, annotation)
            AnnotationType.CALLOUT -> drawCallout(context, doc, cs, geo, annotation, fonts)
            AnnotationType.STAMP -> drawStamp(context, doc, cs, geo, annotation, fonts)
            AnnotationType.DIMENSION -> drawDimension(context, doc, cs, geo, annotation, fonts)
            AnnotationType.MEASURE -> drawMeasure(context, doc, cs, geo, annotation, fonts)
        }
        cs.restoreGraphicsState()
    }

    private fun drawStickyNote(cs: PDPageContentStream, geo: Geometry, a: Annotation) {
        val b = a.bounds
        val r = geo.rect(b.x, b.y, b.x + b.w, b.y + b.h)
        val fold = min(r[2], r[3]) * 0.28f
        val fill = color(a.style.color)
        // Main shape (square with a folded bottom-right corner in display space, top-right in PDF).
        cs.setFill(fill)
        cs.setStroke(Color.parseColor("#5D4037"))
        cs.setLineWidth(1f)
        cs.moveTo(r[0], r[1])
        cs.lineTo(r[0] + r[2], r[1])
        cs.lineTo(r[0] + r[2], r[1] + r[3] - fold)
        cs.lineTo(r[0] + r[2] - fold, r[1] + r[3])
        cs.lineTo(r[0], r[1] + r[3])
        cs.closePath()
        cs.fillAndStroke()
        // Fold triangle.
        cs.moveTo(r[0] + r[2] - fold, r[1] + r[3])
        cs.lineTo(r[0] + r[2] - fold, r[1] + r[3] - fold)
        cs.lineTo(r[0] + r[2], r[1] + r[3] - fold)
        cs.closePath()
        val shaded = Color.rgb((Color.red(fill) * 0.85f).toInt(), (Color.green(fill) * 0.85f).toInt(), (Color.blue(fill) * 0.85f).toInt())
        cs.setFill(shaded)
        cs.fill()
    }

    /** Solid black box for a redaction annotation (the viewer shows the same while editing). */
    private fun drawRedaction(cs: PDPageContentStream, geo: Geometry, a: Annotation) {
        val b = a.bounds
        val r = geo.rect(b.x, b.y, b.x + b.w, b.y + b.h)
        cs.setFill(Color.BLACK)
        cs.addRect(r[0], r[1], r[2], r[3])
        cs.fill()
    }

    /**
     * Signature annotations: drawn signatures use their stored strokes (scaled into the bounds),
     * typed signatures use the bundled script font sized to fit the bounds.
     */
    private fun drawSignature(
        context: Context,
        doc: PDDocument,
        cs: PDPageContentStream,
        geo: Geometry,
        a: Annotation,
        fonts: MutableMap<String, PDType0Font>
    ) {
        val b = a.bounds
        val r = geo.rect(b.x, b.y, b.x + b.w, b.y + b.h)
        val left = r[0]
        val bottom = r[1]
        val width = r[2]
        val height = r[3]
        val strokes = a.strokes()
        val colorHex = a.style.color
        if (strokes.isNotEmpty()) {
            cs.setStroke(color(colorHex))
            cs.setLineWidth(a.style.strokeWidth.coerceAtLeast(0.5f))
            cs.setLineCapStyle(1)
            cs.setLineJoinStyle(1)
            strokes.forEach { stroke ->
                if (stroke.size < 2) return@forEach
                val first = geo.point(b.x + stroke[0].x * b.w, b.y + stroke[0].y * b.h)
                cs.moveTo(first.first, first.second)
                for (i in 1 until stroke.size) {
                    val p = geo.point(b.x + stroke[i].x * b.w, b.y + stroke[i].y * b.h)
                    cs.lineTo(p.first, p.second)
                }
                cs.stroke()
            }
            return
        }
        val text = a.content.trim()
        if (text.isEmpty()) return
        val family = if (a.style.fontFamily == FontCatalog.DEFAULT) FontCatalog.GREAT_VIBES else a.style.fontFamily
        val font = fontFor(context, doc, fonts, family, false, false)
        val clean = sanitize(text, font)
        if (clean.isBlank()) return
        val widthAtOne = runCatching { font.getStringWidth(clean) / 1000f }.getOrDefault(1f).coerceAtLeast(0.01f)
        // Fit the text inside the bounds: never wider than the box, never taller than ~85%.
        val sizeByWidth = width * 0.97f / widthAtOne
        val size = minOf(sizeByWidth, height * 0.85f).coerceAtLeast(4f)
        cs.setFill(color(colorHex))
        cs.beginText()
        cs.setFont(font, size)
        cs.newLineAtOffset(left, bottom + height * 0.18f)
        cs.showText(clean)
        cs.endText()
    }

    /** Callout: filled rounded box plus a pointer line to its target point. */
    private fun drawCallout(
        context: Context,
        doc: PDDocument,
        cs: PDPageContentStream,
        geo: Geometry,
        a: Annotation,
        fonts: MutableMap<String, PDType0Font>
    ) {
        val b = a.bounds
        val r = geo.rect(b.x, b.y, b.right, b.bottom)
        val target = a.points().firstOrNull() ?: NormPoint(b.x, b.bottom)
        val t = geo.point(target.x, target.y)
        val cx = r[0] + r[2] / 2f
        val cy = r[1] + r[3] / 2f
        val dx = t.first - cx
        val dy = t.second - cy
        val halfW = r[2] / 2f
        val halfH = r[3] / 2f
        val kx = if (abs(dx) > 0.01f) halfW / abs(dx) else Float.MAX_VALUE
        val ky = if (abs(dy) > 0.01f) halfH / abs(dy) else Float.MAX_VALUE
        val k = minOf(kx, ky, 1f)
        // Pointer line first so the box covers its start.
        cs.setStroke(color(a.style.color))
        cs.setLineWidth(a.style.strokeWidth.coerceAtLeast(0.5f))
        cs.moveTo(cx + dx * k, cy + dy * k)
        cs.lineTo(t.first, t.second)
        cs.stroke()
        cs.setFill(color(a.style.fillColor ?: "#FFFFFF"))
        cs.addRect(r[0], r[1], r[2], r[3])
        cs.fillAndStroke()
        val text = a.content.trim()
        if (text.isEmpty()) return
        val font = fontFor(context, doc, fonts, a.style.fontFamily, a.style.bold, a.style.italic)
        val size = a.style.fontSize.coerceAtLeast(6f)
        val lines = wrapText(sanitize(text, font), font, size, (r[2] - 8f).coerceAtLeast(12f))
        cs.setFill(color(a.style.color))
        var baseline = r[1] + r[3] - size
        lines.forEach { line ->
            cs.beginText()
            cs.setFont(font, size)
            cs.newLineAtOffset(r[0] + 4f, baseline)
            cs.showText(line)
            cs.endText()
            baseline -= size * 1.2f
        }
    }

    /** Stamp: bold seal-style text in a box, already rotated by the generic rotation step. */
    private fun drawStamp(
        context: Context,
        doc: PDDocument,
        cs: PDPageContentStream,
        geo: Geometry,
        a: Annotation,
        fonts: MutableMap<String, PDType0Font>
    ) {
        val b = a.bounds
        val r = geo.rect(b.x, b.y, b.right, b.bottom)
        val text = a.content.trim()
        if (text.isEmpty()) return
        val font = runCatching { fontFor(context, doc, fonts, FontCatalog.DEFAULT, true, false) }
            .getOrElse { fontFor(context, doc, fonts, FontCatalog.DEFAULT, false, false) }
        val clean = sanitize(text, font)
        if (clean.isBlank()) return
        val widthAtOne = runCatching { font.getStringWidth(clean) / 1000f }.getOrDefault(1f).coerceAtLeast(0.01f)
        val size = minOf((r[2] - 10f) / widthAtOne, (r[3] - 8f) * 0.72f).coerceAtLeast(5f)
        val textWidth = widthAtOne * size
        cs.setStroke(color(a.style.color))
        cs.setLineWidth(a.style.strokeWidth.coerceAtLeast(1f))
        if (a.metadata.optBoolean("border", true)) {
            cs.addRect(r[0], r[1], r[2], r[3])
            cs.stroke()
            cs.setLineWidth(a.style.strokeWidth.coerceAtLeast(1f) * 0.5f)
            cs.addRect(r[0] + 3f, r[1] + 3f, (r[2] - 6f).coerceAtLeast(1f), (r[3] - 6f).coerceAtLeast(1f))
            cs.stroke()
        }
        cs.setFill(color(a.style.color))
        cs.beginText()
        cs.setFont(font, size)
        cs.newLineAtOffset(r[0] + (r[2] - textWidth) / 2f, r[1] + r[3] / 2f - size * 0.34f)
        cs.showText(clean)
        cs.endText()
    }

    /** Dimension line with extension lines, arrowheads and its measured value. */
    private fun drawDimension(
        context: Context,
        doc: PDDocument,
        cs: PDPageContentStream,
        geo: Geometry,
        a: Annotation,
        fonts: MutableMap<String, PDType0Font>
    ) {
        val pts = a.points()
        if (pts.size < 2) return
        val start = geo.point(pts[0].x, pts[0].y)
        val end = geo.point(pts[1].x, pts[1].y)
        val stroke = a.style.strokeWidth.coerceAtLeast(0.7f)
        cs.setStroke(color(a.style.color))
        cs.setLineWidth(stroke)
        // Extension lines are perpendicular caps at both ends.
        val angle = atan2((end.second - start.second).toDouble(), (end.first - start.first).toDouble())
        val ext = 8f
        val ex = cos(angle + Math.PI / 2).toFloat() * ext
        val ey = sin(angle + Math.PI / 2).toFloat() * ext
        cs.moveTo(start.first - ex, start.second - ey)
        cs.lineTo(start.first + ex, start.second + ey)
        cs.moveTo(end.first - ex, end.second - ey)
        cs.lineTo(end.first + ex, end.second + ey)
        cs.stroke()
        cs.moveTo(start.first, start.second)
        cs.lineTo(end.first, end.second)
        cs.stroke()
        val head = 6f + stroke * 2f
        val spread = Math.toRadians(22.0)
        listOf(start to angle, end to angle + Math.PI).forEach { (point, dir) ->
            val x1 = point.first + head * cos(dir - spread).toFloat()
            val y1 = point.second + head * sin(dir - spread).toFloat()
            val x2 = point.first + head * cos(dir + spread).toFloat()
            val y2 = point.second + head * sin(dir + spread).toFloat()
            cs.moveTo(x1, y1)
            cs.lineTo(point.first, point.second)
            cs.lineTo(x2, y2)
            cs.stroke()
        }
        val label = a.metaString(Annotation.META_VALUE)
        if (label.isBlank()) return
        val font = fontFor(context, doc, fonts, FontCatalog.DEFAULT, false, false)
        val clean = sanitize(label, font)
        if (clean.isBlank()) return
        val size = a.style.fontSize.coerceIn(6f, 24f)
        val textWidth = runCatching { font.getStringWidth(clean) / 1000f * size }.getOrDefault(0f)
        cs.setFill(color(a.style.color))
        cs.beginText()
        cs.setFont(font, size)
        cs.newLineAtOffset(
            (start.first + end.first) / 2f - textWidth / 2f,
            (start.second + end.second) / 2f + 4f
        )
        cs.showText(clean)
        cs.endText()
    }

    /** Measurement: polygon or path plus its value label. */
    private fun drawMeasure(
        context: Context,
        doc: PDDocument,
        cs: PDPageContentStream,
        geo: Geometry,
        a: Annotation,
        fonts: MutableMap<String, PDType0Font>
    ) {
        val pts = a.points()
        if (pts.size < 2) return
        val kind = a.metaString(Annotation.META_MEASURE_KIND, "distance")
        val page = pts.map { geo.point(it.x, it.y) }
        cs.setStroke(color(a.style.color))
        cs.setLineWidth(a.style.strokeWidth.coerceAtLeast(0.7f))
        if (kind == "area" && page.size >= 3) {
            cs.setFill(color(a.style.color))
            cs.moveTo(page[0].first, page[0].second)
            page.drop(1).forEach { cs.lineTo(it.first, it.second) }
            cs.closePath()
            cs.fillAndStroke()
        } else {
            cs.moveTo(page[0].first, page[0].second)
            page.drop(1).forEach { cs.lineTo(it.first, it.second) }
            cs.stroke()
        }
        // Small squares at every measured point, so the geometry stays readable when printed.
        page.forEach { p ->
            cs.addRect(p.first - 1.5f, p.second - 1.5f, 3f, 3f)
            cs.stroke()
        }
        val label = a.metaString(Annotation.META_VALUE)
        if (label.isBlank()) return
        val font = fontFor(context, doc, fonts, FontCatalog.DEFAULT, false, false)
        val clean = sanitize(label, font)
        if (clean.isBlank()) return
        val size = a.style.fontSize.coerceIn(6f, 24f)
        cs.setFill(color(a.style.color))
        cs.beginText()
        cs.setFont(font, size)
        cs.newLineAtOffset(page.last().first + 4f, page.last().second + 4f)
        cs.showText(clean)
        cs.endText()
    }

    private fun drawFreehand(cs: PDPageContentStream, geo: Geometry, a: Annotation) {
        val points = a.points()
        if (points.size < 2) return
        cs.setStroke(color(a.style.color))
        cs.setLineWidth(a.style.strokeWidth.coerceAtLeast(0.5f))
        // 1 == round cap, 1 == round join.
        cs.setLineCapStyle(1)
        cs.setLineJoinStyle(1)
        val first = geo.point(points[0].x, points[0].y)
        cs.moveTo(first.first, first.second)
        for (i in 1 until points.size) {
            val p = geo.point(points[i].x, points[i].y)
            cs.lineTo(p.first, p.second)
        }
        cs.stroke()
    }

    private fun drawRectangle(cs: PDPageContentStream, geo: Geometry, a: Annotation) {
        val b = a.bounds
        val r = geo.rect(b.x, b.y, b.x + b.w, b.y + b.h)
        cs.addRect(r[0], r[1], r[2], r[3])
        paintShape(cs, a)
    }

    private fun drawEllipse(cs: PDPageContentStream, geo: Geometry, a: Annotation) {
        val b = a.bounds
        val r = geo.rect(b.x, b.y, b.x + b.w, b.y + b.h)
        val k = 0.5522848f
        val cx = r[0] + r[2] / 2f
        val cy = r[1] + r[3] / 2f
        val rx = r[2] / 2f
        val ry = r[3] / 2f
        cs.moveTo(cx + rx, cy)
        cs.curveTo(cx + rx, cy + k * ry, cx + k * rx, cy + ry, cx, cy + ry)
        cs.curveTo(cx - k * rx, cy + ry, cx - rx, cy + k * ry, cx - rx, cy)
        cs.curveTo(cx - rx, cy - k * ry, cx - k * rx, cy - ry, cx, cy - ry)
        cs.curveTo(cx + k * rx, cy - ry, cx + rx, cy - k * ry, cx + rx, cy)
        cs.closePath()
        paintShape(cs, a)
    }

    private fun paintShape(cs: PDPageContentStream, a: Annotation) {
        val fillHex = a.style.fillColor
        cs.setStroke(color(a.style.color))
        cs.setLineWidth(a.style.strokeWidth.coerceAtLeast(0.5f))
        if (fillHex != null && a.style.fillColor != "none") {
            cs.setFill(color(fillHex))
            cs.fillAndStroke()
        } else {
            cs.stroke()
        }
    }

    private fun drawLineOrArrow(cs: PDPageContentStream, geo: Geometry, a: Annotation) {
        val pts = a.points().take(2)
        val start: Pair<Float, Float>
        val end: Pair<Float, Float>
        if (pts.size == 2) {
            start = geo.point(pts[0].x, pts[0].y)
            end = geo.point(pts[1].x, pts[1].y)
        } else {
            start = geo.point(a.bounds.x, a.bounds.y)
            end = geo.point(a.bounds.right, a.bounds.bottom)
        }
        cs.setStroke(color(a.style.color))
        cs.setLineWidth(a.style.strokeWidth.coerceAtLeast(0.5f))
        cs.setLineCapStyle(1)
        cs.moveTo(start.first, start.second)
        cs.lineTo(end.first, end.second)
        cs.stroke()
        if (a.type == AnnotationType.ARROW) {
            val angle = atan2((end.second - start.second).toDouble(), (end.first - start.first).toDouble())
            val head = (10f + a.style.strokeWidth * 2f).coerceAtLeast(8f)
            val spread = Math.toRadians(26.0)
            val x1 = end.first - head * cos(angle - spread).toFloat()
            val y1 = end.second - head * sin(angle - spread).toFloat()
            val x2 = end.first - head * cos(angle + spread).toFloat()
            val y2 = end.second - head * sin(angle + spread).toFloat()
            cs.moveTo(x1, y1)
            cs.lineTo(end.first, end.second)
            cs.lineTo(x2, y2)
            cs.stroke()
        }
    }

    private fun drawTextBox(
        context: Context,
        doc: PDDocument,
        cs: PDPageContentStream,
        geo: Geometry,
        a: Annotation,
        fonts: MutableMap<String, PDType0Font>
    ) {
        val text = a.content
        if (text.isEmpty()) return
        val style = a.style
        val font = fontFor(context, doc, fonts, style.fontFamily, style.bold, style.italic)
        val size = style.fontSize.coerceAtLeast(4f)
        val b = a.bounds
        val r = geo.rect(b.x, b.y, b.x + b.w, b.y + b.h)
        val left = r[0]
        val top = r[1] + r[3]
        val maxWidth = if (r[2] > 1f) r[2] else Float.MAX_VALUE
        val lineHeight = size * 1.25f
        val lines = wrapText(sanitize(text, font), font, size, maxWidth)

        cs.setFill(color(style.color))
        cs.setStroke(color(style.color))
        cs.setLineWidth(1f)
        var baseline = top - size * 0.85f
        for (line in lines) {
            cs.beginText()
            cs.setFont(font, size)
            cs.newLineAtOffset(left, baseline)
            cs.showText(line)
            cs.endText()
            if (style.underline) {
                val w = runCatching { font.getStringWidth(line) / 1000f * size }.getOrDefault(0f)
                val uy = baseline - size * 0.12f
                cs.moveTo(left, uy)
                cs.lineTo(left + w, uy)
                cs.stroke()
            }
            baseline -= lineHeight
        }
    }

    private fun wrapText(text: String, font: PDType0Font, size: Float, maxWidth: Float): List<String> {
        val out = ArrayList<String>()
        for (paragraph in text.split('\n')) {
            if (paragraph.isEmpty()) {
                out.add("")
                continue
            }
            val words = paragraph.split(' ')
            var line = StringBuilder()
            for (word in words) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                val width = runCatching { font.getStringWidth(candidate) / 1000f * size }.getOrDefault(0f)
                if (width <= maxWidth || line.isEmpty()) {
                    line = StringBuilder(candidate)
                } else {
                    out.add(line.toString())
                    line = StringBuilder(word)
                }
            }
            out.add(line.toString())
        }
        return out
    }

    /** Removes code points the embedded Latin font cannot encode (showText would throw). */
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

    // ---------------------------------------------------------------- helpers

    /**
     * Loads the font for [family]. A family the catalog does not know is looked up in the user's
     * imported fonts; if neither has it, the default family is used so export never fails.
     *
     * Imported fonts are embedded as a subset, exactly like the bundled ones, which keeps the
     * output small while the glyphs used by the annotations are preserved.
     */
    private fun fontFor(
        context: Context,
        doc: PDDocument,
        fonts: MutableMap<String, PDType0Font>,
        family: String,
        bold: Boolean,
        italic: Boolean
    ): PDType0Font {
        val store = com.docforge.app.data.UserFontStore(context)
        val custom = if (family in FontCatalog.families) null else store.fileFor(family)
        if (custom != null) {
            val key = "file:${custom.absolutePath}"
            return fonts.getOrPut(key) {
                custom.inputStream().use { stream -> PDType0Font.load(doc, stream, true) }
            }
        }
        val asset = FontCatalog.assetPath(family, bold, italic)
        return fonts.getOrPut(asset) {
            runCatching {
                context.assets.open(asset).use { stream -> PDType0Font.load(doc, stream, true) }
            }.getOrElse {
                context.assets.open(FontCatalog.assetPath(FontCatalog.DEFAULT, false, false)).use { stream ->
                    PDType0Font.load(doc, stream, true)
                }
            }
        }
    }

    private fun applyAlpha(cs: PDPageContentStream, alpha: Float) {
        val gs = PDExtendedGraphicsState()
        gs.setNonStrokingAlphaConstant(alpha)
        gs.setStrokingAlphaConstant(alpha)
        cs.setGraphicsStateParameters(gs)
    }

    /** Rotates subsequent drawing clockwise on screen by [degrees] around (cx, cy) in PDF space. */
    private fun rotateAround(cs: PDPageContentStream, cx: Float, cy: Float, degrees: Float) {
        // Screen clockwise = negative angle in PDF (y-up) space.
        val rad = Math.toRadians(-degrees.toDouble())
        val a = cos(rad).toFloat()
        val b = sin(rad).toFloat()
        val c = -sin(rad).toFloat()
        val d = cos(rad).toFloat()
        val e = cx - (a * cx + c * cy)
        val f = cy - (b * cx + d * cy)
        cs.transform(Matrix(a, b, c, d, e, f))
    }

    private fun color(hex: String): Int = runCatching { Color.parseColor(hex) }.getOrDefault(Color.BLACK)

    private fun PDPageContentStream.setFill(c: Int) {
        setNonStrokingColor(Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)
    }

    private fun PDPageContentStream.setStroke(c: Int) {
        setStrokingColor(Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)
    }

    private fun normalizeRotation(degrees: Int): Int = ((degrees % 360) + 360) % 360

    /**
     * Maps normalized display coordinates (top-left origin, as shown by PdfRenderer) into PDF
     * user space, taking the page /Rotate value into account.
     */
    private class Geometry(private val box: PDRectangle, private val pageRotation: Int) {

        /** PDF point for a normalized display point. */
        fun point(nx: Float, ny: Float): Pair<Float, Float> {
            // Inverse of the display rotation: display (nx, ny) -> unrotated (u from left, v from top).
            val u: Float
            val v: Float
            when (pageRotation) {
                90 -> { u = ny; v = 1f - nx }
                180 -> { u = 1f - nx; v = 1f - ny }
                270 -> { u = 1f - ny; v = nx }
                else -> { u = nx; v = ny }
            }
            val x = box.lowerLeftX + u * box.width
            val y = box.upperRightY - v * box.height
            return x to y
        }

        /** Returns {x, y, width, height} in PDF space for a display-space rectangle. */
        fun rect(nx: Float, ny: Float, nx2: Float, ny2: Float): FloatArray {
            val p1 = point(nx, ny)
            val p2 = point(nx2, ny2)
            val x0 = minOf(p1.first, p2.first)
            val y0 = minOf(p1.second, p2.second)
            return floatArrayOf(x0, y0, abs(p2.first - p1.first), abs(p2.second - p1.second))
        }
    }
}
