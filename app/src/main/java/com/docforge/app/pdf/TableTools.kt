package com.docforge.app.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.StringWriter

data class Table(val rows: List<List<String>>)

object TableTools {

    /** Extract a simple table from a page using text positions. */
    fun extractTables(doc: PDDocument, pageIndex: Int): List<Table> {
        val stripper = object : PDFTextStripper() {
            val lines = mutableListOf<MutableList<TextPosition>>()
            var current: MutableList<TextPosition>? = null
            var lastY = Float.NaN
            override fun writeString(text: String, positions: List<TextPosition>) {
                val y = positions.firstOrNull()?.y ?: return
                if (current == null || kotlin.math.abs(y - lastY) > 4) {
                    current = mutableListOf(); lines.add(current!!)
                }
                current!!.addAll(positions)
                lastY = y
            }
        }
        stripper.startPage = pageIndex + 1
        stripper.endPage = pageIndex + 1
        stripper.getText(doc)
        val rows = stripper.lines.map { line ->
            // split into columns by x gaps
            val sorted = line.sortedBy { it.x }
            val cols = mutableListOf<StringBuilder>()
            var prevX = Float.NaN
            for (tp in sorted) {
                if (cols.isEmpty() || (tp.x - prevX) > 12) cols.add(StringBuilder())
                cols.last().append(tp.unicode)
                prevX = tp.x + tp.width
            }
            cols.map { it.toString().trim() }
        }.filter { it.any { c -> c.isNotBlank() } }
        return if (rows.isEmpty()) emptyList() else listOf(Table(rows))
    }

    fun toCsv(table: Table): String = table.rows.joinToString("\n") { row ->
        row.joinToString(",") { cell ->
            if (cell.contains(",") || cell.contains("\"") || cell.contains("\n"))
                "\"" + cell.replace("\"", "\"\"") + "\"" else cell
        }
    }

    /** Render CSV text into a simple PDF (one table). */
    fun csvToPdf(csv: String): PDDocument {
        val doc = PDDocument()
        val rows = csv.lines().filter { it.isNotBlank() }.map { parseCsvLine(it) }
        var page = com.tom_roush.pdfbox.pdmodel.PDPage()
        doc.addPage(page)
        var cs = com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page)
        cs.beginText()
        cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 9f)
        var y = 760f
        for (row in rows) {
            if (y < 60) {
                cs.endText(); cs.close()
                page = com.tom_roush.pdfbox.pdmodel.PDPage(); doc.addPage(page)
                cs = com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page)
                cs.beginText(); cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 9f); y = 760f
            }
            cs.newLineAtOffset(40f, 0f)
            // draw each cell separated by tab spacing
            var x = 40f
            cs.setTextMatrix(com.tom_roush.pdfbox.util.Matrix.getTranslateInstance(40f, y))
            for (cell in row) {
                cs.showText(cell.take(24))
                x += 120f
                cs.setTextMatrix(com.tom_roush.pdfbox.util.Matrix.getTranslateInstance(x, y))
            }
            y -= 12f
        }
        cs.endText(); cs.close()
        return doc
    }

    private fun parseCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQ = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (inQ) {
                if (c == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') { sb.append('"'); i++ } else inQ = false
                } else sb.append(c)
            } else {
                if (c == '"') inQ = true
                else if (c == ',') { out.add(sb.toString()); sb.clear() }
                else sb.append(c)
            }
            i++
        }
        out.add(sb.toString())
        return out
    }
}