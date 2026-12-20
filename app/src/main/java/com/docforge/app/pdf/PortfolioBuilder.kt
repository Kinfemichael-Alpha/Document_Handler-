package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.docforge.app.data.Portfolio
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Renders a portfolio as one PDF: cover page, table of contents, then each document behind a
 * caption page.
 *
 * Page numbers in the contents are computed first (each document contributes one caption page
 * plus its own pages), so the entries point at the right place. Sources are opened read-only and
 * their pages are imported into a fresh document.
 */
object PortfolioBuilder {

    fun build(context: Context, portfolio: Portfolio, output: Uri) {
        if (portfolio.documents.isEmpty()) error("Add at least one document to the portfolio.")
        val sources = portfolio.documents.map { doc ->
            runCatching { PdfIo.open(context, Uri.parse(doc.uri)) }.getOrNull()
        }
        try {
            val counts = sources.map { it?.numberOfPages ?: 0 }
            val starts = ArrayList<Int>()
            var running = 2 // cover + contents
            counts.forEach { count ->
                starts += running + 1 // caption page, then the document
                running += 1 + count
            }
            val temp = File(context.cacheDir, "portfolio_${System.nanoTime()}.pdf")
            try {
                PDDocument().use { doc ->
                    addCover(doc, portfolio)
                    addContents(doc, portfolio, starts)
                    portfolio.documents.forEachIndexed { index, entry ->
                        val source = sources.getOrNull(index)
                        addCaption(doc, entry.name, entry.caption)
                        if (source != null) {
                            for (page in 0 until source.numberOfPages) {
                                doc.importPage(source.getPage(page))
                            }
                        }
                    }
                    doc.save(temp)
                }
                PdfIo.saveTempToUri(context, temp, output)
            } finally {
                temp.delete()
            }
        } finally {
            sources.forEach { runCatching { it?.close() } }
        }
    }

    private fun addCover(doc: PDDocument, portfolio: Portfolio) {
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            val width = page.mediaBox.width
            cs.setNonStrokingColor(0.09f, 0.13f, 0.22f)
            cs.addRect(0f, page.mediaBox.height - 150f, width, 150f)
            cs.fill()
            cs.beginText()
            cs.setNonStrokingColor(1f, 1f, 1f)
            cs.setFont(PDType1Font.HELVETICA_BOLD, 26f)
            cs.newLineAtOffset(56f, page.mediaBox.height - 90f)
            cs.showText(portfolio.title.take(60).ifBlank { "Portfolio" })
            cs.endText()
            var y = page.mediaBox.height - 200f
            cs.beginText()
            cs.setNonStrokingColor(0.2f, 0.2f, 0.2f)
            cs.setFont(PDType1Font.HELVETICA, 12f)
            cs.newLineAtOffset(56f, y)
            wrap(portfolio.description, 90).forEach { line ->
                cs.showText(line)
                cs.newLineAtOffset(0f, -16f)
                y -= 16f
            }
            cs.endText()
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA, 10f)
            cs.newLineAtOffset(56f, 56f)
            cs.showText("${portfolio.documents.size} document(s) · " +
                SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()))
            cs.endText()
        }
    }

    private fun addContents(doc: PDDocument, portfolio: Portfolio, starts: List<Int>) {
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            var y = page.mediaBox.height - 90f
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA_BOLD, 18f)
            cs.newLineAtOffset(56f, y)
            cs.showText("Contents")
            cs.endText()
            y -= 32f
            portfolio.documents.forEachIndexed { index, entry ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(56f, y)
                cs.showText("${index + 1}. ${entry.name.take(70)}")
                cs.endText()
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 10f)
                cs.newLineAtOffset(page.mediaBox.width - 70f, y)
                cs.showText((starts.getOrNull(index) ?: 0).toString())
                cs.endText()
                y -= 18f
            }
        }
    }

    private fun addCaption(doc: PDDocument, name: String, caption: String) {
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            var y = page.mediaBox.height - 120f
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
            cs.newLineAtOffset(56f, y)
            cs.showText(name.take(70))
            cs.endText()
            y -= 26f
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA, 11f)
            cs.newLineAtOffset(56f, y)
            wrap(caption, 90).forEach { line ->
                cs.showText(line)
                cs.newLineAtOffset(0f, -15f)
            }
            cs.endText()
        }
    }

    private fun wrap(text: String, width: Int): List<String> {
        if (text.isBlank()) return emptyList()
        val out = ArrayList<String>()
        text.split('\n').forEach { paragraph ->
            var line = StringBuilder()
            paragraph.split(' ').forEach { word ->
                if (line.isNotEmpty() && line.length + word.length + 1 > width) {
                    out += line.toString()
                    line = StringBuilder()
                }
                if (line.isNotEmpty()) line.append(' ')
                line.append(word)
            }
            if (line.isNotEmpty()) out += line.toString()
        }
        return out
    }
}
