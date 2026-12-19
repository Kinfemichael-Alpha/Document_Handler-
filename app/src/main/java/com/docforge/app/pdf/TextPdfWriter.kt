package com.docforge.app.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font

/** One styled piece of text inside a block. */
data class TextRunSpec(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val gray: Boolean = false
)

/**
 * One paragraph-like block. [bullet] is drawn in front of the first line ("•" or "1.").
 * [spaceBefore] adds a gap above the block, [indent] shifts every line to the right.
 */
data class TextBlockSpec(
    val runs: List<TextRunSpec>,
    val size: Float = 11f,
    val leading: Float = 15f,
    val indent: Float = 0f,
    val spaceBefore: Float = 0f,
    val bullet: String? = null
) {
    companion object {
        /** Plain paragraph helper. */
        fun paragraph(text: String): TextBlockSpec = TextBlockSpec(listOf(TextRunSpec(text)))
        /** Heading helper (larger, bold). */
        fun heading(text: String): TextBlockSpec = TextBlockSpec(listOf(TextRunSpec(text, bold = true)), size = 14f, spaceBefore = 10f)
        /** Code line helper (monospace). */
        fun code(text: String): TextBlockSpec = TextBlockSpec(listOf(TextRunSpec(text, code = true)), size = 9f)
    }
}

/**
 * A small text layout engine for the "to PDF" conversions. Standard PDF fonts are used, which
 * keeps the app fully offline and the output small. English text only, matching the app rule;
 * characters outside Latin-1 are replaced with "?" instead of failing.
 */
object TextPdfWriter {

    private const val MARGIN = 56f
    private const val SPACE_WIDTH_FACTOR = 0.28f

    /** Writes [blocks] into [doc], adding as many A4 (or [pageSize]) pages as needed. */
    fun write(doc: PDDocument, blocks: List<TextBlockSpec>, pageSize: PDRectangle) {
        var page = PDPage(pageSize)
        doc.addPage(page)
        var stream = PDPageContentStream(doc, page)
        var y = pageSize.height - MARGIN
        val usableWidth = pageSize.width - MARGIN * 2

        fun newPage() {
            stream.close()
            page = PDPage(pageSize)
            doc.addPage(page)
            stream = PDPageContentStream(doc, page)
            y = pageSize.height - MARGIN
        }

        try {
            blocks.forEach { block ->
                if (block.runs.all { it.text.isBlank() }) return@forEach
                if (y - block.spaceBefore - block.leading < MARGIN) newPage() else y -= block.spaceBefore

                val bulletWidth = if (block.bullet != null) {
                    measure("${block.bullet} ", PDType1Font.HELVETICA, block.size) + 4f
                } else 0f
                val lines = wrap(block.runs, block.size, usableWidth - block.indent - bulletWidth)
                lines.forEachIndexed { lineIndex, line ->
                    if (y - block.leading < MARGIN) newPage()
                    y -= block.leading
                    var x = MARGIN + block.indent
                    if (lineIndex == 0 && block.bullet != null) {
                        drawText(stream, block.bullet + " ", PDType1Font.HELVETICA, block.size, x, y, gray = false)
                        x += bulletWidth
                    }
                    line.forEach { word ->
                        val font = fontFor(word.run)
                        if (word.spaceBefore) {
                            x += measure(" ", font, block.size)
                        }
                        drawText(stream, word.text, font, block.size, x, y, word.run.gray)
                        x += measure(word.text, font, block.size)
                    }
                }
            }
        } finally {
            stream.close()
        }
    }

    private data class StyledWord(val text: String, val run: TextRunSpec, val spaceBefore: Boolean)

    private fun fontFor(run: TextRunSpec): PDType1Font = when {
        run.code -> PDType1Font.COURIER
        run.bold && run.italic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
        run.bold -> PDType1Font.HELVETICA_BOLD
        run.italic -> PDType1Font.HELVETICA_OBLIQUE
        else -> PDType1Font.HELVETICA
    }

    private fun drawText(
        stream: PDPageContentStream,
        text: String,
        font: PDType1Font,
        size: Float,
        x: Float,
        y: Float,
        gray: Boolean
    ) {
        val safe = sanitize(text, font)
        if (safe.isEmpty()) return
        stream.beginText()
        if (gray) stream.setNonStrokingColor(0.35f, 0.35f, 0.35f) else stream.setNonStrokingColor(0f, 0f, 0f)
        stream.setFont(font, size)
        stream.newLineAtOffset(x, y)
        stream.showText(safe)
        stream.endText()
    }

    private fun sanitize(text: String, font: PDFont): String {
        val sb = StringBuilder(text.length)
        text.forEach { ch ->
            sb.append(if (runCatching { font.getStringWidth(ch.toString()) }.isSuccess) ch else '?')
        }
        return sb.toString()
    }

    private fun measure(text: String, font: PDType1Font, size: Float): Float = runCatching {
        font.getStringWidth(sanitize(text, font)) / 1000f * size
    }.getOrDefault(text.length * size * SPACE_WIDTH_FACTOR)

    /** Greedy line wrap that keeps the style of each word. */
    private fun wrap(runs: List<TextRunSpec>, size: Float, maxWidth: Float): List<List<StyledWord>> {
        val words = ArrayList<StyledWord>()
        runs.forEach { run ->
            var first = true
            run.text.split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { token ->
                words += StyledWord(token, run, spaceBefore = !first)
                first = false
            }
        }
        if (words.isEmpty()) return emptyList()
        val lines = ArrayList<MutableList<StyledWord>>()
        var current = ArrayList<StyledWord>()
        var width = 0f
        words.forEach { word ->
            val font = fontFor(word.run)
            val wordWidth = measure(word.text, font, size)
            val spaceWidth = if (word.spaceBefore && current.isNotEmpty()) measure(" ", font, size) else 0f
            if (current.isNotEmpty() && width + spaceWidth + wordWidth > maxWidth) {
                lines += current
                current = ArrayList()
                width = 0f
            }
            val attached = word.copy(spaceBefore = word.spaceBefore && current.isNotEmpty())
            current += attached
            width += (if (attached.spaceBefore) spaceWidth else 0f) + wordWidth
        }
        if (current.isNotEmpty()) lines += current
        return lines
    }
}
