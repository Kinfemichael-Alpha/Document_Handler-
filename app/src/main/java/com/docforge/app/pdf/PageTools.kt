package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle

/** Size choices for an inserted blank page. */
enum class BlankPageSize(val label: String) {
    MATCH("Match neighbours"),
    A4("A4"),
    LETTER("US Letter")
}

/**
 * Page-level edits on a working PDDocument. All functions mutate the document in place except
 * [extract], which writes selected pages to a new file. The caller saves the result with
 * [PdfIo.saveToUri] (through CreateDocument), so the original PDF is never altered.
 */
object PageTools {

    fun open(context: Context, uri: Uri): PDDocument = PdfIo.open(context, uri)

    fun save(context: Context, doc: PDDocument, output: Uri) {
        PdfIo.saveToUri(context, doc, output, "pages")
    }

    /** Rotates a page by 90 degrees clockwise or counter-clockwise. */
    fun rotate(page: PDPage, clockwise: Boolean) {
        val delta = if (clockwise) 90 else -90
        page.rotation = ((page.rotation + delta) % 360 + 360) % 360
    }

    /** Removes the pages at [indices] (0-based, any order). */
    fun delete(doc: PDDocument, indices: Collection<Int>) {
        indices.filter { it in 0 until doc.numberOfPages }.sortedDescending().forEach { doc.pages.remove(it) }
    }

    /** Inserts a copy of the page at [index] directly after it. */
    fun duplicate(doc: PDDocument, index: Int) {
        if (index !in 0 until doc.numberOfPages) return
        val source = doc.pages.get(index)
        val copy = doc.importPage(source)
        // importPage appends the copy at the end; move it next to its source.
        doc.pages.remove(copy)
        doc.pages.insertAfter(copy, source)
    }

    /** Moves the page at [from] to position [to] (both 0-based). */
    fun move(doc: PDDocument, from: Int, to: Int) {
        val count = doc.numberOfPages
        if (from !in 0 until count) return
        val target = to.coerceIn(0, count - 1)
        if (target == from) return
        val page = doc.pages.get(from)
        doc.pages.remove(from)
        val remaining = doc.numberOfPages
        when {
            remaining == 0 -> doc.pages.add(page)
            target <= 0 -> doc.pages.insertBefore(page, doc.pages.get(0))
            target >= remaining -> doc.pages.insertAfter(page, doc.pages.get(remaining - 1))
            else -> doc.pages.insertAfter(page, doc.pages.get(target - 1))
        }
    }

    /** Reverses the order of all pages. */
    fun reverse(doc: PDDocument) {
        val count = doc.numberOfPages
        if (count < 2) return
        val pages = (0 until count).map { doc.pages.get(it) }
        for (i in count - 1 downTo 0) doc.pages.remove(i)
        pages.reversed().forEach { doc.pages.add(it) }
    }

    /** Inserts a blank page directly after the page at [afterIndex] (or at the start for -1). */
    fun insertBlank(doc: PDDocument, afterIndex: Int, size: BlankPageSize) {
        val neighbour = doc.pages.let { tree ->
            val i = afterIndex.coerceIn(0, maxOf(tree.count - 1, 0))
            if (tree.count == 0) null else tree.get(i)
        }
        val rect = when (size) {
            BlankPageSize.A4 -> PDRectangle.A4
            BlankPageSize.LETTER -> PDRectangle.LETTER
            BlankPageSize.MATCH -> matchRectangle(neighbour)
        }
        val blank = PDPage(rect)
        when {
            doc.numberOfPages == 0 -> doc.pages.add(blank)
            afterIndex < 0 -> doc.pages.insertBefore(blank, doc.pages.get(0))
            afterIndex >= doc.numberOfPages - 1 -> doc.pages.insertAfter(blank, doc.pages.get(doc.numberOfPages - 1))
            else -> doc.pages.insertAfter(blank, doc.pages.get(afterIndex))
        }
    }

    /** Writes the pages at [indices] (in the given order) to a new PDF at [output]. */
    fun extract(context: Context, doc: PDDocument, indices: List<Int>, output: Uri) {
        val valid = indices.filter { it in 0 until doc.numberOfPages }
        if (valid.isEmpty()) error("Select at least one page to extract")
        PDDocument().use { part ->
            valid.forEach { part.importPage(doc.pages.get(it)) }
            PdfIo.saveToUri(context, part, output, "extract")
        }
    }

    /** Blank page size that matches the displayed (rotated) size of a neighbouring page. */
    private fun matchRectangle(neighbour: PDPage?): PDRectangle {
        if (neighbour == null) return PDRectangle.A4
        val crop = neighbour.cropBox
        val rot = ((neighbour.rotation % 360) + 360) % 360
        val w = if (rot == 90 || rot == 270) crop.height else crop.width
        val h = if (rot == 90 || rot == 270) crop.width else crop.height
        if (w <= 0f || h <= 0f) return PDRectangle.A4
        return PDRectangle(w, h)
    }

    /** Loads a saved temp copy for rendering previews (used by the page manager). */
    fun writeTempCopy(context: Context, doc: PDDocument): java.io.File {
        val temp = java.io.File(context.cacheDir, "pages_preview_${System.nanoTime()}.pdf")
        doc.save(temp)
        return temp
    }

    @Suppress("unused")
    private fun memorySetting() = MemoryUsageSetting.setupTempFileOnly()
}
