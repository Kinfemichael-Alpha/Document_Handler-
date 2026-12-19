package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.StringWriter
import kotlin.math.max

/** What a diff line means. */
enum class DiffKind { SAME, ADDED, REMOVED, PAGE }

/** One line of the comparison result. [PAGE] lines mark page headers in the report. */
data class DiffLine(val kind: DiffKind, val text: String)

/** The whole comparison: page counts, aligned diff lines and the change counters. */
data class CompareResult(
    val aPages: Int,
    val bPages: Int,
    val lines: List<DiffLine>,
    val added: Int,
    val removed: Int
) {
    val aligned: Boolean get() = aPages == bPages
    val isIdentical: Boolean get() = added == 0 && removed == 0
}

/**
 * Text comparison of two PDFs.
 *
 * Both documents are read with PdfBox and cut into lines. Pages are aligned by index: page 1 of A
 * with page 1 of B, and so on. When the page counts differ, the extra pages are reported as fully
 * added or removed, and the summary says how many pages each file has. Lines inside one page pair
 * are aligned with a longest-common-subsequence diff, so a moved paragraph shows as an addition
 * plus a removal instead of marking the rest of the page different.
 */
object CompareTools {

    private const val MAX_DIFF_LINES = 4000
    private const val MAX_CELLS = 4_000_000

    fun compare(context: Context, a: Uri, b: Uri): CompareResult {
        val (aCount, aPages) = pageLines(context, a)
        val (bCount, bPages) = pageLines(context, b)

        val result = ArrayList<DiffLine>()
        var added = 0
        var removed = 0
        result += DiffLine(
            DiffKind.PAGE,
            "PDF A: $aCount page(s) · PDF B: $bCount page(s)"
        )
        if (aCount != bCount) {
            result += DiffLine(
                DiffKind.PAGE,
                "Page counts differ. Pages are aligned by number; extra pages are shown in full."
            )
        }

        val pageTotal = max(aCount, bCount)
        for (index in 0 until pageTotal) {
            if (result.size > MAX_DIFF_LINES) {
                result += DiffLine(DiffKind.PAGE, "Comparison stopped after $MAX_DIFF_LINES lines.")
                break
            }
            val pageA = aPages.getOrNull(index)
            val pageB = bPages.getOrNull(index)
            val note = when {
                pageA == null -> "Page ${index + 1} · only in PDF B"
                pageB == null -> "Page ${index + 1} · only in PDF A"
                else -> "Page ${index + 1}"
            }
            result += DiffLine(DiffKind.PAGE, note)
            when {
                pageA == null && pageB != null -> pageB.forEach {
                    result += DiffLine(DiffKind.ADDED, it); added++
                }
                pageB == null && pageA != null -> pageA.forEach {
                    result += DiffLine(DiffKind.REMOVED, it); removed++
                }
                pageA != null && pageB != null -> {
                    if (pageA == pageB) {
                        // Identical page: keep one summary line instead of repeating the text.
                        result += DiffLine(DiffKind.SAME, "${pageA.size} identical line(s)")
                    } else {
                        diffLines(pageA, pageB).forEach { line ->
                            result += line
                            when (line.kind) {
                                DiffKind.ADDED -> added++
                                DiffKind.REMOVED -> removed++
                                else -> Unit
                            }
                        }
                    }
                }
            }
        }
        return CompareResult(aCount, bCount, result, added, removed)
    }

    /** Line diff with a longest-common-subsequence table. Falls back to a set diff for huge pages. */
    fun diffLines(a: List<String>, b: List<String>): List<DiffLine> {
        val n = a.size
        val m = b.size
        if (n == 0 && m == 0) return emptyList()
        if (n.toLong() * m.toLong() > MAX_CELLS) return setDiff(a, b)

        // table[i][j] = LCS length of a[i..] and b[j..]
        val table = IntArray((n + 1) * (m + 1))
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                table[i * (m + 1) + j] = if (a[i] == b[j]) {
                    table[(i + 1) * (m + 1) + (j + 1)] + 1
                } else {
                    max(table[(i + 1) * (m + 1) + j], table[i * (m + 1) + (j + 1)])
                }
            }
        }
        val out = ArrayList<DiffLine>()
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                a[i] == b[j] -> {
                    out += DiffLine(DiffKind.SAME, a[i])
                    i++; j++
                }
                table[(i + 1) * (m + 1) + j] >= table[i * (m + 1) + (j + 1)] -> {
                    out += DiffLine(DiffKind.REMOVED, a[i])
                    i++
                }
                else -> {
                    out += DiffLine(DiffKind.ADDED, b[j])
                    j++
                }
            }
        }
        while (i < n) {
            out += DiffLine(DiffKind.REMOVED, a[i]); i++
        }
        while (j < m) {
            out += DiffLine(DiffKind.ADDED, b[j]); j++
        }
        return out
    }

    private fun setDiff(a: List<String>, b: List<String>): List<DiffLine> {
        val onlyA = a.toSet() - b.toSet()
        val onlyB = b.toSet() - a.toSet()
        val out = ArrayList<DiffLine>()
        a.forEach { line -> out += DiffLine(if (line in onlyA) DiffKind.REMOVED else DiffKind.SAME, line) }
        b.forEach { line -> if (line in onlyB) out += DiffLine(DiffKind.ADDED, line) }
        return out
    }

    /** Writes the comparison to a PDF report at [output]. Returns the number of report pages. */
    fun exportReport(
        context: Context,
        result: CompareResult,
        nameA: String,
        nameB: String,
        output: Uri
    ): Int {
        val doc = PDDocument()
        try {
            val size = PDRectangle.A4
            val margin = 48f
            val bodySize = 8.5f
            val leading = 11f
            val titleFont = PDType1Font.HELVETICA_BOLD
            val bodyFont = PDType1Font.HELVETICA
            var page = PDPage(size)
            doc.addPage(page)
            var stream = PDPageContentStream(doc, page)
            var y = size.height - margin

            fun newPage() {
                stream.close()
                page = PDPage(size)
                doc.addPage(page)
                stream = PDPageContentStream(doc, page)
                y = size.height - margin
            }

            fun line(
                text: String,
                font: PDType1Font,
                textSize: Float,
                color: FloatArray,
                indent: Float = 0f
            ) {
                if (y - leading < margin) newPage()
                y -= leading
                drawText(stream, font, textSize, margin + indent, y, text, color)
            }

            fun wrapped(
                text: String,
                font: PDType1Font,
                textSize: Float,
                color: FloatArray,
                indent: Float = 0f
            ) {
                val width = size.width - margin * 2 - indent
                var current = ""
                text.split(' ').forEach { word ->
                    val candidate = if (current.isEmpty()) word else "$current $word"
                    if (measure(candidate, font, textSize) > width && current.isNotEmpty()) {
                        line(current, font, textSize, color, indent)
                        current = word
                    } else {
                        current = candidate
                    }
                }
                if (current.isNotEmpty()) line(current, font, textSize, color, indent)
            }

            line("PDF comparison report", titleFont, 16f, INK)
            line("A: $nameA", bodyFont, 9f, MUTED)
            line("B: $nameB", bodyFont, 9f, MUTED)
            line(
                "${result.aPages} page(s) vs ${result.bPages} page(s) · " +
                    "${result.added} addition(s) · ${result.removed} deletion(s)",
                bodyFont, 9f, MUTED
            )
            line(
                if (result.isIdentical) "No text differences found." else "Changes are listed by page.",
                bodyFont, 9f, GREEN
            )
            y -= leading / 2f

            result.lines.forEach { diff ->
                when (diff.kind) {
                    DiffKind.PAGE -> {
                        y -= leading * 0.5f
                        wrapped(diff.text, PDType1Font.HELVETICA_BOLD, 10f, INK)
                    }
                    DiffKind.ADDED -> wrapped("+ ${diff.text}", bodyFont, bodySize, GREEN, indent = 8f)
                    DiffKind.REMOVED -> wrapped("- ${diff.text}", bodyFont, bodySize, RED, indent = 8f)
                    DiffKind.SAME -> wrapped("  ${diff.text}", bodyFont, bodySize, MUTED, indent = 8f)
                }
            }
            stream.close()

            val temp = java.io.File(context.cacheDir, "compare_${System.nanoTime()}.pdf")
            try {
                doc.save(temp)
                PdfIo.saveTempToUri(context, temp, output)
            } finally {
                temp.delete()
            }
            return doc.numberOfPages
        } finally {
            doc.close()
        }
    }

    // ---------------------------------------------------------------- drawing

    // Diff colours: green for additions, red for deletions, gray for unchanged text.
    private val INK = floatArrayOf(0.10f, 0.10f, 0.12f)
    private val MUTED = floatArrayOf(0.35f, 0.35f, 0.38f)
    private val GREEN = floatArrayOf(0.00f, 0.42f, 0.20f)
    private val RED = floatArrayOf(0.72f, 0.10f, 0.10f)

    private fun drawText(
        stream: PDPageContentStream,
        font: PDType1Font,
        size: Float,
        x: Float,
        y: Float,
        text: String,
        color: FloatArray
    ) {
        val safe = sanitize(text, font)
        if (safe.isEmpty()) return
        stream.beginText()
        stream.setNonStrokingColor(
            color[0].coerceIn(0f, 1f),
            color[1].coerceIn(0f, 1f),
            color[2].coerceIn(0f, 1f)
        )
        stream.setFont(font, size)
        stream.newLineAtOffset(x, y)
        stream.showText(safe)
        stream.endText()
    }

    private fun measure(text: String, font: PDType1Font, size: Float): Float = runCatching {
        font.getStringWidth(sanitize(text, font)) / 1000f * size
    }.getOrDefault(text.length * size * 0.5f)

    private fun sanitize(text: String, font: PDType1Font): String {
        val sb = StringBuilder(text.length)
        text.forEach { ch ->
            sb.append(if (runCatching { font.getStringWidth(ch.toString()) }.isSuccess) ch else '?')
        }
        return sb.toString()
    }

    private fun pageLines(context: Context, uri: Uri): Pair<Int, List<List<String>>> {
        val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open the PDF")
        return input.use { stream ->
            PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                val stripper = PDFTextStripper().apply { sortByPosition = true }
                val count = doc.numberOfPages
                val pages = (0 until count).map { index ->
                    stripper.startPage = index + 1
                    stripper.endPage = index + 1
                    val writer = StringWriter()
                    stripper.writeText(doc, writer)
                    writer.toString()
                        .lines()
                        .map { it.trim().replace(Regex("\\s+"), " ") }
                        .filter { it.isNotEmpty() }
                }
                count to pages
            }
        }
    }
}
