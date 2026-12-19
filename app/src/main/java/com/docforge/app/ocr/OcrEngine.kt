package com.docforge.app.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.docforge.app.annotations.Bounds
import com.docforge.app.pdf.PdfIo
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * On-device OCR built on the bundled ML Kit Latin model (com.google.mlkit:text-recognition).
 *
 * The model ships inside the APK, so recognition never touches the network and no Google Play
 * Services model download is needed. English (Latin script) only, which matches the app rule.
 *
 * Pipeline:
 *  1. Render each requested page with PdfRenderer at [RENDER_DPI].
 *  2. Recognize the bitmap and normalize every word/line/block box to page coordinates (0..1).
 *  3. Store the result in the OCR sidecar; optionally burn an invisible text layer into a copy
 *     so the PDF itself becomes searchable and selectable in other readers.
 */
object OcrEngine {

    /** Render resolution used for recognition. High enough for body text, low enough for RAM. */
    const val RENDER_DPI = 220

    /** Longest bitmap side handed to ML Kit; keeps memory use flat on large pages. */
    private const val MAX_RENDER_SIDE = 2600

    /** Renders and recognizes [pageIndices]. [onProgress] reports (done, total). */
    suspend fun recognizePdf(
        context: Context,
        uri: Uri,
        pageIndices: List<Int>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): OcrDocument = withContext(Dispatchers.IO) {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: error("Cannot open the PDF")
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            PdfRenderer(pfd).use { renderer ->
                val pages = ArrayList<OcrPage>(pageIndices.size)
                pageIndices.forEachIndexed { position, requested ->
                    val index = requested.coerceIn(0, renderer.pageCount - 1)
                    val page = renderer.openPage(index)
                    val pageWidth: Int
                    val pageHeight: Int
                    val bitmap: Bitmap
                    try {
                        pageWidth = page.width
                        pageHeight = page.height
                        bitmap = renderBitmap(page)
                    } finally {
                        page.close()
                    }
                    val blocks = try {
                        recognizeBitmap(recognizer, bitmap, pageWidth, pageHeight)
                    } finally {
                        bitmap.recycle()
                    }
                    pages += OcrPage(
                        pageIndex = index,
                        widthPt = pageWidth.toFloat(),
                        heightPt = pageHeight.toFloat(),
                        blocks = blocks
                    )
                    onProgress(position + 1, pageIndices.size)
                }
                OcrDocument(uri.toString(), pages)
            }
        } finally {
            pfd.close()
            recognizer.close()
        }
    }

    /** Recognizes one already rendered page bitmap (used by the scan flow). */
    suspend fun recognizeBitmap(
        context: Context,
        bitmap: Bitmap
    ): List<OcrBlock> = withContext(Dispatchers.IO) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            recognizeBitmap(recognizer, bitmap, bitmap.width, bitmap.height)
        } finally {
            recognizer.close()
        }
    }

    /** Renders one page of an open [PdfRenderer] as a white-backed bitmap at [RENDER_DPI]. */
    fun renderBitmap(page: PdfRenderer.Page): Bitmap {
        val scale = min(
            RENDER_DPI / 72f,
            MAX_RENDER_SIDE.toFloat() / max(page.width, page.height).coerceAtLeast(1)
        )
        val width = (page.width * scale).roundToInt().coerceAtLeast(1)
        val height = (page.height * scale).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bitmap
    }

    /**
     * Writes a copy of [source] with an invisible text layer built from [ocr]. The layer uses
     * render mode 3 (neither fill nor stroke), so the page looks unchanged while text can be
     * selected and searched. Returns the number of pages that received a layer.
     */
    fun makeSearchable(context: Context, source: Uri, ocr: OcrDocument, output: Uri): Int {
        val doc = PdfIo.open(context, source)
        try {
            val font = PDType1Font.HELVETICA
            var written = 0
            ocr.pages.sortedBy { it.pageIndex }.forEach { ocrPage ->
                if (ocrPage.pageIndex !in 0 until doc.numberOfPages) return@forEach
                val words = wordsForLayer(ocrPage)
                if (words.isEmpty()) return@forEach
                val page = doc.getPage(ocrPage.pageIndex)
                val crop = page.cropBox
                val rotation = normalizeRotation(page.rotation)
                val boxW = crop.width.coerceAtLeast(1f)
                val boxH = crop.height.coerceAtLeast(1f)
                val displayW = if (rotation == 90 || rotation == 270) boxH else boxW
                val displayH = if (rotation == 90 || rotation == 270) boxW else boxH

                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                ).use { cs ->
                    cs.setRenderingMode(RenderingMode.NEITHER)
                    cs.beginText()
                    var drewAny = false
                    words.forEach { word ->
                        val text = sanitize(word.text, font)
                        if (text.isBlank()) return@forEach
                        val b = word.bounds
                        val size = (b.h * displayH * 0.95f).coerceIn(0.5f, 400f)
                        val natural = runCatching { font.getStringWidth(text) / 1000f * size }.getOrDefault(0f)
                        if (natural <= 0.01f) return@forEach
                        val targetWidth = (b.w * displayW).coerceAtLeast(0.5f)
                        val sx = (targetWidth / natural).coerceIn(0.15f, 6f)
                        // Baseline sits slightly above the bottom of the word box.
                        val (px, py) = displayPointToPdf(
                            crop,
                            rotation,
                            b.x * displayW,
                            (b.y + b.h * 0.86f).coerceAtMost(1f) * displayH
                        )
                        val theta = Math.toRadians(rotation.toDouble())
                        val cos = kotlin.math.cos(theta).toFloat()
                        val sin = kotlin.math.sin(theta).toFloat()
                        cs.setFont(font, size)
                        cs.setTextMatrix(Matrix(sx * cos, sx * sin, -sin, cos, px, py))
                        cs.showText(text)
                        drewAny = true
                    }
                    cs.endText()
                    if (drewAny) written++
                }
            }
            PdfIo.saveToUri(context, doc, output, "searchable")
            return written
        } finally {
            doc.close()
        }
    }

    /** Text of one OCR page prepared for display in the viewer search. */
    fun searchText(page: OcrPage?): String = page?.text.orEmpty()

    // ---------------------------------------------------------------- internals

    private suspend fun recognizeBitmap(
        recognizer: TextRecognizer,
        bitmap: Bitmap,
        pageWidth: Int,
        pageHeight: Int
    ): List<OcrBlock> = suspendCancellableCoroutine { cont ->
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { text -> cont.resume(text.toBlocks(bitmap.width, bitmap.height)) }
            .addOnFailureListener { error -> cont.resumeWithException(error) }
    }

    /**
     * Converts ML Kit text to normalized blocks. ML Kit boxes are pixels of the rendered
     * bitmap, and the bitmap has the same orientation as the displayed page, so dividing by the
     * bitmap size gives the page-relative 0..1 coordinates used everywhere else.
     */
    private fun Text.toBlocks(width: Int, height: Int): List<OcrBlock> {
        if (width <= 0 || height <= 0) return emptyList()
        return textBlocks.mapNotNull { block ->
            val lines = block.lines.mapNotNull { line ->
                val lineBounds = line.boundingBox?.normalize(width, height) ?: return@mapNotNull null
                val words = line.elements.mapNotNull { element ->
                    val box = element.boundingBox?.normalize(width, height) ?: return@mapNotNull null
                    if (element.text.isBlank()) return@mapNotNull null
                    OcrWord(element.text, box)
                }
                OcrLine(line.text, lineBounds, words)
            }
            if (lines.isEmpty()) return@mapNotNull null
            val blockBounds = block.boundingBox?.normalize(width, height)
                ?: lines.map { it.bounds }.reduce { a, b -> a.union(b) }
            OcrBlock(block.text, blockBounds, lines)
        }
    }

    private fun Rect.normalize(width: Int, height: Int): Bounds = Bounds(
        (left.toFloat() / width).coerceIn(0f, 1f),
        (top.toFloat() / height).coerceIn(0f, 1f),
        (width().toFloat() / width).coerceIn(0f, 1f),
        (height().toFloat() / height).coerceIn(0f, 1f)
    )

    /**
     * Word boxes used for the invisible text layer. A corrected page replaces the recognized
     * words: corrected words are laid onto the original word rectangles in reading order, so
     * the text that is searchable is exactly the text the user reviewed.
     */
    internal fun wordsForLayer(page: OcrPage): List<OcrWord> {
        val original = page.blocks.flatMap { it.lines }.flatMap { it.words }.filter { it.text.isNotBlank() }
        val corrected = page.correctedText
        if (corrected == null || corrected.isBlank() || original.isEmpty()) return original
        val correctedWords = corrected.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (correctedWords.isEmpty()) return emptyList()
        val lastBox = original.last().bounds
        return correctedWords.mapIndexed { index, text ->
            val box = if (index < original.size) original[index].bounds else lastBox
            OcrWord(text, box)
        }
    }

    /** Maps a point of the displayed page (points, origin top-left, y down) to PDF user space. */
    internal fun displayPointToPdf(
        box: PDRectangle,
        rotation: Int,
        dx: Float,
        dy: Float
    ): Pair<Float, Float> {
        val llx = box.lowerLeftX
        val lly = box.lowerLeftY
        val urx = box.upperRightX
        val ury = box.upperRightY
        return when (normalizeRotation(rotation)) {
            90 -> (llx + dy) to (lly + dx)
            180 -> (urx - dx) to (lly + dy)
            270 -> (urx - dy) to (ury - dx)
            else -> (llx + dx) to (ury - dy)
        }
    }

    private fun normalizeRotation(degrees: Int): Int = ((degrees % 360) + 360) % 360

    /** Drops characters the standard Helvetica font cannot show. English text passes as-is. */
    private fun sanitize(text: String, font: PDType1Font): String {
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
}
