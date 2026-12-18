package com.docforge.app.annotations

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition

/** One run of text (usually a word) with its rectangle in normalized display coordinates. */
data class TextBox(val text: String, val quad: Quad)

/** All text boxes of one page, plus the displayed page size in points. */
data class PageText(
    val pageIndex: Int,
    val widthPt: Float,
    val heightPt: Float,
    val boxes: List<TextBox>
)

/**
 * Extracts real text bounds with PdfBox so highlights, underlines and strikethroughs hug the
 * actual glyphs instead of a freeform rectangle.
 *
 * TextPosition.getX()/getY()/getWidth()/getHeight() are page-rotation adjusted with 0,0 at the
 * upper-left of the displayed page, which matches what PdfRenderer draws and what the overlay
 * expects. Coordinates are normalized by the displayed page size.
 */
object PdfTextLayout {

    fun extract(context: Context, uri: Uri): List<PageText> {
        val stream = context.contentResolver.openInputStream(uri) ?: error("Cannot open the PDF")
        stream.use { input ->
            PDDocument.load(input, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                val collector = Collector()
                collector.startPage = 1
                collector.endPage = doc.numberOfPages
                collector.getText(doc)
                val result = ArrayList<PageText>(doc.numberOfPages)
                for (i in 0 until doc.numberOfPages) {
                    val page = doc.getPage(i)
                    val crop = page.cropBox
                    val rot = normalizeRotation(page.rotation)
                    val w = if (rot == 90 || rot == 270) crop.height else crop.width
                    val h = if (rot == 90 || rot == 270) crop.width else crop.height
                    val boxes = synchronized(collector.boxesByPage) {
                        collector.boxesByPage.remove(i + 1) ?: emptyList()
                    }
                    result.add(PageText(i, w, h, boxes))
                }
                return result
            }
        }
    }

    /** Returns the text quads that intersect [rect] (normalized), one per touched word/run. */
    fun quadsIn(page: PageText?, rect: Bounds, pad: Float = 0.004f): List<Quad> {
        if (page == null) return emptyList()
        return page.boxes
            .filter { it.quad.toBounds().intersects(rect, pad) }
            .map { it.quad }
    }

    private fun normalizeRotation(degrees: Int): Int = ((degrees % 360) + 360) % 360

    private class Collector : PDFTextStripper() {
        val boxesByPage = HashMap<Int, MutableList<TextBox>>()
        private var pageWidth = 1f
        private var pageHeight = 1f

        override fun startPage(page: PDPage) {
            val crop = page.cropBox
            val rot = normalizeRotation(page.rotation)
            pageWidth = if (rot == 90 || rot == 270) crop.height else crop.width
            pageHeight = if (rot == 90 || rot == 270) crop.width else crop.height
            if (pageWidth <= 0f) pageWidth = 1f
            if (pageHeight <= 0f) pageHeight = 1f
            synchronized(boxesByPage) { boxesByPage[currentPageNo] = mutableListOf() }
        }

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            if (text.isBlank() || textPositions.isEmpty()) return
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (tp in textPositions) {
                val w = tp.width
                val h = tp.height
                if (!w.isFinite() || !h.isFinite() || w <= 0f || h <= 0f) continue
                val x = tp.x
                val y = tp.y
                if (!x.isFinite() || !y.isFinite()) continue
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x + w > maxX) maxX = x + w
                if (y + h > maxY) maxY = y + h
            }
            if (maxX <= minX || maxY <= minY) return
            val x0 = (minX / pageWidth).coerceIn(0f, 1f)
            val x1 = (maxX / pageWidth).coerceIn(0f, 1f)
            val y0 = (minY / pageHeight).coerceIn(0f, 1f)
            val y1 = (maxY / pageHeight).coerceIn(0f, 1f)
            if (x1 - x0 <= 0f || y1 - y0 <= 0f) return
            val quad = Quad(x0, y0, x1 - x0, y1 - y0)
            synchronized(boxesByPage) {
                boxesByPage[currentPageNo]?.add(TextBox(text.trim(), quad))
            }
        }
    }
}
