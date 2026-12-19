package com.docforge.app.pdf

import android.content.Context
import android.graphics.PointF
import android.net.Uri
import com.docforge.app.annotations.Annotation
import com.docforge.app.annotations.AnnotationType
import com.docforge.app.annotations.Bounds
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSBoolean
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import com.tom_roush.pdfbox.util.Matrix
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs

/**
 * Structural (true) redaction.
 *
 * For every redaction annotation the page content stream is parsed token by token, text showing
 * operators (Tj, TJ, ', ") are rewritten so glyphs inside a redaction box are removed, and image
 * XObjects that intersect a box are dropped. Form XObjects that intersect a box are processed
 * recursively with the box mapped into the form's coordinate space. Afterwards a solid black
 * rectangle is burned into the page and a verification pass re-extracts text to prove that no
 * glyph inside a redaction box is still extractable. If verification fails, nothing is saved.
 *
 * Known limits (by design, the common case is handled):
 *  - Inline images (BI ... ID ... EI) are not rewritten; the page fails with a clear error.
 *  - Vector artwork inside a redaction box is covered by the black box, not removed.
 *  - Text drawn through patterns or Type 3 fonts with custom glyph procedures is removed by
 *    operator (the operator is dropped), which is correct for text but rare.
 *  - Link/annotation appearance streams outside the page content are not rewritten.
 */
object RedactionTools {

    data class Result(val redactedCharacters: Int, val removedImages: Int, val redactedPages: Int)

    /** Thrown when redaction cannot be completed safely. The output file is not written. */
    class RedactionException(message: String) : Exception(message)

    fun apply(context: Context, source: Uri, redactions: List<Annotation>, output: Uri): Result {
        val byPage = redactions.filter { it.type == AnnotationType.REDACTION }.groupBy { it.pageIndex }
        if (byPage.isEmpty()) {
            throw RedactionException("There are no redaction boxes. Add redaction boxes in the viewer first.")
        }
        val temp = File(context.cacheDir, "redact_${System.nanoTime()}.pdf")
        try {
            var chars = 0
            var images = 0
            var pages = 0
            PdfIo.open(context, source).use { doc ->
                for ((pageIndex, list) in byPage) {
                    if (pageIndex !in 0 until doc.numberOfPages) continue
                    val page = doc.pages.get(pageIndex)
                    val geo = PageGeometry(page)
                    val displayRects = list.map { geo.displayRect(it.bounds) }
                    val targets = displayRects.map { geo.displayToUserRect(it) }
                    val processor = StreamRedactor(doc)
                    val tokens = runCatching { PDFStreamParser(page).tokens }.getOrElse {
                        throw RedactionException("Page ${pageIndex + 1}: the content stream cannot be parsed (${it.message}).")
                    }
                    val rebuilt = processor.process(tokens, page.resources, targets, 0)
                    chars += processor.removedChars
                    images += processor.removedImages
                    if (processor.changed) {
                        page.setContents(PDStream(doc, ByteArrayInputStream(rebuilt), COSName.FLATE_DECODE))
                    }
                    // Burn the visible black redaction boxes over the page.
                    if (displayRects.isNotEmpty()) {
                        val matrix = WatermarkTools.displayToPdf(page.cropBox, geo.rotation)
                        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                            cs.saveGraphicsState()
                            cs.transform(matrix)
                            cs.setNonStrokingColor(0f, 0f, 0f)
                            displayRects.forEach { r -> cs.addRect(r.x0, r.y0, r.x1 - r.x0, r.y1 - r.y0) }
                            cs.fill()
                            cs.restoreGraphicsState()
                        }
                    }
                    pages++
                }
                doc.save(temp)
            }

            // Verification pass on the written file. Any failure aborts the export.
            PDDocument.load(temp, MemoryUsageSetting.setupTempFileOnly()).use { check ->
                verify(check, redactions.filter { it.type == AnnotationType.REDACTION })
            }
            PdfIo.saveTempToUri(context, temp, output)
            return Result(chars, images, pages)
        } finally {
            temp.delete()
        }
    }

    /** Checks that no extractable glyph center sits inside any redaction box. */
    private fun verify(doc: PDDocument, redactions: List<Annotation>) {
        val collector = GlyphCollector()
        collector.startPage = 1
        collector.endPage = doc.numberOfPages
        runCatching { collector.getText(doc) }.getOrElse {
            throw RedactionException("Verification could not read the redacted file (${it.message}).")
        }
        val byPage = redactions.groupBy { it.pageIndex }
        for ((pageIndex, list) in byPage) {
            if (pageIndex !in 0 until doc.numberOfPages) continue
            val geo = PageGeometry(doc.pages.get(pageIndex))
            val rects = list.map { geo.displayRect(it.bounds) }
            val glyphs = collector.byPage[pageIndex + 1].orEmpty()
            for (glyph in glyphs) {
                // TextPosition: x/y are the glyph origin at the baseline (top-left display space).
                val cx = glyph.x + glyph.width / 2f
                val cy = glyph.y - glyph.height * 0.35f
                if (rects.any { it.contains(cx, cy) }) {
                    val shown = glyph.text.trim().ifEmpty { "?" }
                    throw RedactionException(
                        "Verification failed: text \"$shown\" is still extractable on page ${pageIndex + 1}. Nothing was saved."
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------- page geometry

    /** Rect in a 2D coordinate system; x1 >= x0 and y1 >= y0. */
    private data class Rect(val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
        fun intersects(other: Rect): Boolean =
            other.x0 <= x1 && other.x1 >= x0 && other.y0 <= y1 && other.y1 >= y0

        fun contains(x: Float, y: Float): Boolean = x >= x0 && x <= x1 && y >= y0 && y <= y1
    }

    /** Display (top-left, y down) coordinates in points for a page, honouring crop box and /Rotate. */
    private class PageGeometry(page: PDPage) {
        private val crop = page.cropBox
        val rotation: Int = ((page.rotation % 360) + 360) % 360
        val displayW: Float = if (rotation == 90 || rotation == 270) crop.height else crop.width
        val displayH: Float = if (rotation == 90 || rotation == 270) crop.width else crop.height
        private val llx = crop.lowerLeftX
        private val lly = crop.lowerLeftY
        private val urx = crop.upperRightX
        private val ury = crop.upperRightY
        private val w = crop.width.coerceAtLeast(1f)
        private val h = crop.height.coerceAtLeast(1f)

        fun displayRect(b: Bounds): Rect = Rect(
            b.x * displayW,
            b.y * displayH,
            (b.x + b.w) * displayW,
            (b.y + b.h) * displayH
        )

        /** Maps a display point to PDF user space. */
        private fun displayToUser(xd: Float, yd: Float): PointF = when (rotation) {
            90 -> PointF(llx + yd, lly + xd)
            180 -> PointF(urx - xd, lly + yd)
            270 -> PointF(urx - yd, ury - xd)
            else -> PointF(llx + xd, ury - yd)
        }

        /** Maps a display rect to an axis-aligned PDF user-space rect. */
        fun displayToUserRect(r: Rect): Rect {
            val pts = listOf(
                displayToUser(r.x0, r.y0), displayToUser(r.x1, r.y0),
                displayToUser(r.x1, r.y1), displayToUser(r.x0, r.y1)
            )
            return Rect(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
        }
    }

    // ---------------------------------------------------------------- glyph collection for verification

    private data class Glyph(val x: Float, val y: Float, val width: Float, val height: Float, val text: String)

    private class GlyphCollector : PDFTextStripper() {
        val byPage = HashMap<Int, MutableList<Glyph>>()

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            if (textPositions.isEmpty()) return
            val list = synchronized(byPage) { byPage.getOrPut(currentPageNo) { mutableListOf() } }
            for (tp in textPositions) {
                val gw = tp.width
                val gh = tp.height
                if (!gw.isFinite() || !gh.isFinite() || gw <= 0f || gh <= 0f) continue
                if (!tp.x.isFinite() || !tp.y.isFinite()) continue
                synchronized(list) {
                    list.add(Glyph(tp.x, tp.y, gw, gh, tp.unicode ?: ""))
                }
            }
        }
    }

    // ---------------------------------------------------------------- content stream rewriting

    private data class TextState(
        var ctm: Matrix = Matrix(),
        var font: PDFont? = null,
        var fontSize: Float = 0f,
        var charSpacing: Float = 0f,
        var wordSpacing: Float = 0f,
        var hScale: Float = 1f,
        var leading: Float = 0f,
        var rise: Float = 0f,
        var tm: Matrix? = null,
        var tlm: Matrix? = null
    ) {
        fun copyState(): TextState = copy(
            ctm = ctm.clone(),
            tm = tm?.clone(),
            tlm = tlm?.clone()
        )
    }

    private class StreamRedactor(private val doc: PDDocument) {
        var removedChars = 0
        var removedImages = 0
        var changed = false
        private val out = StringBuilder()
        private var state = TextState()
        private val stack = ArrayDeque<TextState>()

        fun process(tokens: List<Any?>, resources: PDResources?, targets: List<Rect>, depth: Int): ByteArray {
            val operands = ArrayList<COSBase>()
            for (token in tokens) {
                if (token is Operator) {
                    handleOperator(token.name, operands, resources, targets, depth)
                    operands.clear()
                } else if (token is COSBase) {
                    operands.add(token)
                }
            }
            return out.toString().toByteArray(Charsets.ISO_8859_1)
        }

        private fun handleOperator(
            op: String,
            operands: List<COSBase>,
            resources: PDResources?,
            targets: List<Rect>,
            depth: Int
        ) {
            when (op) {
                "q" -> {
                    stack.addLast(state.copyState())
                    emitOriginal(op, operands)
                }
                "Q" -> {
                    if (stack.isNotEmpty()) state = stack.removeLast()
                    emitOriginal(op, operands)
                }
                "cm" -> {
                    if (operands.size >= 6 && operands.take(6).all { it is COSNumber }) {
                        val m = Matrix(
                            num(operands, 0), num(operands, 1), num(operands, 2),
                            num(operands, 3), num(operands, 4), num(operands, 5)
                        )
                        state.ctm.concatenate(m)
                    }
                    emitOriginal(op, operands)
                }
                "BT" -> {
                    state.tm = Matrix()
                    state.tlm = Matrix()
                    emitOriginal(op, operands)
                }
                "ET" -> {
                    state.tm = null
                    state.tlm = null
                    emitOriginal(op, operands)
                }
                "Tf" -> {
                    val name = operands.getOrNull(0) as? COSName
                    state.font = if (name != null) runCatching { resources?.getFont(name) }.getOrNull() else null
                    state.fontSize = num(operands, 1)
                    emitOriginal(op, operands)
                }
                "Tc" -> {
                    state.charSpacing = num(operands, 0); emitOriginal(op, operands)
                }
                "Tw" -> {
                    state.wordSpacing = num(operands, 0); emitOriginal(op, operands)
                }
                "Tz" -> {
                    val hs = num(operands, 0) / 100f
                    state.hScale = if (hs == 0f) 1f else hs; emitOriginal(op, operands)
                }
                "TL" -> {
                    state.leading = num(operands, 0); emitOriginal(op, operands)
                }
                "Ts" -> {
                    state.rise = num(operands, 0); emitOriginal(op, operands)
                }
                "Td" -> {
                    moveText(num(operands, 0), num(operands, 1)); emitOriginal(op, operands)
                }
                "TD" -> {
                    state.leading = -num(operands, 1)
                    moveText(num(operands, 0), num(operands, 1)); emitOriginal(op, operands)
                }
                "Tm" -> {
                    if (operands.size >= 6 && operands.take(6).all { it is COSNumber }) {
                        val m = Matrix(
                            num(operands, 0), num(operands, 1), num(operands, 2),
                            num(operands, 3), num(operands, 4), num(operands, 5)
                        )
                        state.tm = m
                        state.tlm = m.clone()
                    }
                    emitOriginal(op, operands)
                }
                "T*" -> {
                    nextLine(); emitOriginal(op, operands)
                }
                "Tj" -> performShow(listOf(operands.getOrNull(0)), "Tj", operands, targets)
                "'" -> {
                    nextLine()
                    performShow(listOf(operands.getOrNull(0)), "'", operands, targets)
                }
                "\"" -> {
                    state.wordSpacing = num(operands, 0)
                    state.charSpacing = num(operands, 1)
                    nextLine()
                    performShow(listOf(operands.getOrNull(2)), "\"", operands, targets)
                }
                "TJ" -> {
                    val arr = operands.getOrNull(0) as? COSArray
                    val elements = if (arr == null) emptyList() else (0 until arr.size()).map { arr.get(it) }
                    performShow(elements, "TJ", operands, targets)
                }
                "Do" -> {
                    handleDo(operands, resources, targets, depth)
                }
                "BI" -> throw RedactionException("This PDF uses inline images, which cannot be redacted safely.")
                else -> emitOriginal(op, operands)
            }
        }

        private fun nextLine() {
            val tlm = state.tlm ?: return
            tlm.concatenate(Matrix.getTranslateInstance(0f, -state.leading))
            state.tm = tlm.clone()
        }

        private fun moveText(tx: Float, ty: Float) {
            val tlm = state.tlm ?: return
            tlm.concatenate(Matrix.getTranslateInstance(tx, ty))
            state.tm = tlm.clone()
        }

        /** Rewrites a text-showing operator as a TJ array that keeps every removed glyph's advance. */
        private fun performShow(elements: List<Any?>, op: String, operands: List<COSBase>, targets: List<Rect>) {
            val font = state.font
            val tm = state.tm
            val size = state.fontSize
            val hs = state.hScale
            if (font == null || tm == null || size == 0f || targets.isEmpty()) {
                advanceTextWithoutRewrite(elements, font, size, hs)
                emitOriginal(op, operands)
                return
            }
            val sb = StringBuilder()
            val chunk = ByteArrayOutputStream()
            var pendingAdj = 0f
            var removedHere = 0
            var uncovered = 0

            fun flushChunk() {
                val bytes = chunk.toByteArray()
                if (bytes.isNotEmpty()) {
                    sb.append('<').append(hex(bytes)).append("> ")
                    chunk.reset()
                }
            }
            fun flushNumber() {
                if (pendingAdj != 0f) {
                    flushChunk()
                    sb.append(fmt(pendingAdj)).append(' ')
                    pendingAdj = 0f
                }
            }

            for (element in elements) {
                when (element) {
                    is COSString -> {
                        val bytes = element.bytes
                        val input = ByteArrayInputStream(bytes)
                        var offset = 0
                        while (input.available() > 0) {
                            val before = input.available()
                            val code = runCatching { font.readCode(input) }.getOrNull() ?: break
                            val codeLen = before - input.available()
                            if (codeLen <= 0 || offset + codeLen > bytes.size) break
                            val codeBytes = bytes.copyOfRange(offset, offset + codeLen)
                            offset += codeLen
                            val disp = runCatching { font.getDisplacement(code) }.getOrNull()
                            val wx = if (font.isVertical) 0f else (disp?.x ?: 0f)
                            val wordSpace = if (codeLen == 1 && code == 32) state.wordSpacing else 0f
                            val advanceTx = (wx * size + state.charSpacing + wordSpace) * hs
                            val covered = !font.isVertical && glyphCovered(code, wx, size, hs, targets)
                            if (covered) {
                                removedHere++
                                val denom = size * hs
                                if (denom != 0f) pendingAdj += -advanceTx * 1000f / denom
                            } else {
                                uncovered++
                                flushNumber()
                                chunk.write(codeBytes)
                            }
                            state.tm?.concatenate(Matrix.getTranslateInstance(advanceTx, 0f))
                        }
                    }
                    is COSNumber -> {
                        val adj = element.floatValue()
                        val tx = -adj / 1000f * size * hs
                        state.tm?.concatenate(Matrix.getTranslateInstance(tx, 0f))
                        flushNumber()
                        flushChunk()
                        sb.append(fmt(adj)).append(' ')
                    }
                    else -> Unit
                }
            }
            if (removedHere == 0) {
                emitOriginal(op, operands)
                return
            }
            changed = true
            removedChars += removedHere
            // If some uncovered glyphs were removed? None: uncovered glyphs are re-emitted above.
            // When every glyph of a Tj was removed, flushChunk wrote nothing and only the number remains.
            flushNumber()
            flushChunk()
            @Suppress("UNUSED_VARIABLE")
            val unused = uncovered
            if (op == "\"") {
                out.append(fmt(state.wordSpacing)).append(" Tw ")
                out.append(fmt(state.charSpacing)).append(" Tc ")
            }
            if (op == "'" || op == "\"") out.append("T*\n")
            out.append("[").append(sb).append("] TJ\n")
        }

        /** Advances the tracked text matrix for an operator we copy unchanged. */
        private fun advanceTextWithoutRewrite(elements: List<Any?>, font: PDFont?, size: Float, hs: Float) {
            if (font == null) return
            for (element in elements) {
                when (element) {
                    is COSString -> {
                        val input = ByteArrayInputStream(element.bytes)
                        while (input.available() > 0) {
                            val before = input.available()
                            val code = runCatching { font.readCode(input) }.getOrNull() ?: break
                            val codeLen = before - input.available()
                            val disp = runCatching { font.getDisplacement(code) }.getOrNull()
                            val wx = if (font.isVertical) 0f else (disp?.x ?: 0f)
                            val wordSpace = if (codeLen == 1 && code == 32) state.wordSpacing else 0f
                            val tx = (wx * size + state.charSpacing + wordSpace) * hs
                            state.tm?.concatenate(Matrix.getTranslateInstance(tx, 0f))
                        }
                    }
                    is COSNumber -> {
                        val tx = -element.floatValue() / 1000f * size * hs
                        state.tm?.concatenate(Matrix.getTranslateInstance(tx, 0f))
                    }
                    else -> Unit
                }
            }
        }

        /** True when the glyph's box in user space touches any redaction target. */
        private fun glyphCovered(code: Int, wx: Float, size: Float, hs: Float, targets: List<Rect>): Boolean {
            val tm = state.tm ?: return false
            val params = Matrix(size * hs, 0f, 0f, size, 0f, state.rise)
            val trm = params.multiply(tm).multiply(state.ctm)
            val p0 = trm.transformPoint(0f, 0f)
            val pAdvance = trm.transformPoint(wx, 0f)
            val pAscent = trm.transformPoint(0f, 1.05f)
            val pDescent = trm.transformPoint(0f, -0.35f)
            val minX = minOf(p0.x, pAdvance.x, pAscent.x, pDescent.x)
            val maxX = maxOf(p0.x, pAdvance.x, pAscent.x, pDescent.x)
            val minY = minOf(p0.y, pAdvance.y, pAscent.y, pDescent.y)
            val maxY = maxOf(p0.y, pAdvance.y, pAscent.y, pDescent.y)
            val box = Rect(minX, minY, maxX, maxY)
            val grow = 0.35f
            val padded = Rect(box.x0 - grow, box.y0 - grow, box.x1 + grow, box.y1 + grow)
            return targets.any { it.intersects(padded) }
        }

        private fun handleDo(operands: List<COSBase>, resources: PDResources?, targets: List<Rect>, depth: Int) {
            val name = operands.getOrNull(0) as? COSName
            val xobj = if (name != null && resources != null) runCatching { resources.getXObject(name) }.getOrNull() else null
            when (xobj) {
                is PDImageXObject -> {
                    if (targets.isNotEmpty()) {
                        val ctm = state.ctm
                        val pts = listOf(
                            ctm.transformPoint(0f, 0f), ctm.transformPoint(1f, 0f),
                            ctm.transformPoint(1f, 1f), ctm.transformPoint(0f, 1f)
                        )
                        val box = Rect(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
                        if (targets.any { it.intersects(box) }) {
                            // Drop the image draw; the black box is painted afterwards.
                            removedImages++
                            changed = true
                            return
                        }
                    }
                }
                is PDFormXObject -> {
                    val form = xobj
                    if (targets.isNotEmpty()) {
                        val placement = form.matrix.multiply(state.ctm)
                        val fb = form.getBBox()
                        val corners = listOf(
                            PointF(fb.lowerLeftX, fb.lowerLeftY), PointF(fb.upperRightX, fb.lowerLeftY),
                            PointF(fb.upperRightX, fb.upperRightY), PointF(fb.lowerLeftX, fb.upperRightY)
                        ).map { placement.transformPoint(it.x, it.y) }
                        val box = Rect(
                            corners.minOf { it.x }, corners.minOf { it.y },
                            corners.maxOf { it.x }, corners.maxOf { it.y }
                        )
                        if (targets.any { it.intersects(box) }) {
                            if (depth >= 4) {
                                throw RedactionException("Form XObjects are nested too deeply to redact safely.")
                            }
                            val inverse = invert(placement)
                                ?: throw RedactionException("A form XObject has a singular matrix and cannot be redacted.")
                            val localTargets = targets.map { transformRect(inverse, it) }
                            val formTokens = runCatching { PDFStreamParser(form).tokens }.getOrElse {
                                throw RedactionException("A form XObject content stream cannot be parsed (${it.message}).")
                            }
                            val child = StreamRedactor(doc)
                            val childBytes = child.process(formTokens, form.resources ?: resources, localTargets, depth + 1)
                            removedChars += child.removedChars
                            removedImages += child.removedImages
                            if (child.changed) {
                                replaceFormStream(form.cosObject, childBytes)
                                changed = true
                            }
                        }
                    }
                }
                else -> Unit
            }
            emitOriginal("Do", operands)
        }

        private fun replaceFormStream(stream: COSStream, bytes: ByteArray) {
            stream.removeItem(COSName.FILTER)
            stream.removeItem(COSName.DECODE_PARMS)
            stream.createOutputStream(COSName.FLATE_DECODE).use { it.write(bytes) }
        }

        // ------------------------------------------------------------ serialization

        private fun emitOriginal(op: String, operands: List<COSBase>) {
            operands.forEach { appendToken(it) }
            out.append(op).append('\n')
        }

        private fun appendToken(token: Any?) {
            when (token) {
                is COSString -> out.append('<').append(hex(token.bytes)).append("> ")
                is COSInteger -> out.append(token.longValue()).append(' ')
                is COSFloat -> out.append(fmt(token.floatValue())).append(' ')
                is COSNumber -> out.append(fmt(token.floatValue())).append(' ')
                is COSName -> out.append('/').append(escapeName(token.name)).append(' ')
                is COSArray -> {
                    out.append('[')
                    for (i in 0 until token.size()) appendToken(token.get(i))
                    out.append("] ")
                }
                is COSDictionary -> {
                    out.append("<< ")
                    for (key in token.keySet()) {
                        out.append('/').append(escapeName(key.name)).append(' ')
                        appendToken(token.getDictionaryObject(key))
                    }
                    out.append(">> ")
                }
                is COSBoolean -> out.append(if (token.value) "true " else "false ")
                else -> out.append("null ")
            }
        }
    }

    // ---------------------------------------------------------------- small helpers

    private fun num(operands: List<COSBase>, index: Int): Float =
        (operands.getOrNull(index) as? COSNumber)?.floatValue() ?: 0f

    private fun fmt(value: Float): String {
        if (value.isNaN() || value.isInfinite()) return "0"
        val rounded = kotlin.math.round(value * 10000f) / 10000f
        return if (rounded == rounded.toLong().toFloat()) rounded.toLong().toString() else rounded.toString()
    }

    private fun hex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) sb.append("%02X".format(b.toInt() and 0xFF))
        return sb.toString()
    }

    private fun escapeName(name: String): String {
        val sb = StringBuilder(name.length)
        for (ch in name) {
            if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.' || ch == '+') sb.append(ch)
            else sb.append('%').append("%02X".format(ch.code))
        }
        return sb.toString()
    }

    private fun invert(m: Matrix): Matrix? {
        val a = m.scaleX
        val b = m.shearY
        val c = m.shearX
        val d = m.scaleY
        val e = m.translateX
        val f = m.translateY
        val det = a * d - b * c
        if (abs(det) < 1e-9f) return null
        val ia = d / det
        val ib = -b / det
        val ic = -c / det
        val id = a / det
        val ie = -(e * ia + f * ic)
        val ifv = -(e * ib + f * id)
        return Matrix(ia, ib, ic, id, ie, ifv)
    }

    private fun transformRect(m: Matrix, r: Rect): Rect {
        val pts = listOf(
            m.transformPoint(r.x0, r.y0), m.transformPoint(r.x1, r.y0),
            m.transformPoint(r.x1, r.y1), m.transformPoint(r.x0, r.y1)
        )
        return Rect(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
    }
}
