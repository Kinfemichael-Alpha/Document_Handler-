package com.docforge.app.pdf

import android.content.Context
import android.net.Uri

/** One row of the three-way comparison: the same line position in A, B and C. */
data class TriRow(val a: String?, val b: String?, val c: String?) {
    val same: Boolean get() = a == b && b == c
}

/** One compared page. [rows] only holds rows where at least one document differs. */
data class TriPage(val pageIndex: Int, val rows: List<TriRow>)

data class TriResult(
    val pages: List<TriPage>,
    val pageCounts: Triple<Int, Int, Int>
) {
    val differingPages: Int get() = pages.count { it.rows.isNotEmpty() }
    val differingRows: Int get() = pages.sumOf { it.rows.size }
}

/**
 * Three-way text comparison.
 *
 * The three documents are compared page by page, line by line by position. Positional alignment
 * is deliberate: it is fast, predictable and works on documents exported from the same source.
 * It does not detect moved blocks (a line inserted at the top shifts every later row), and the
 * honesty notes say so. Page counts are not padded, so extra pages show as all-new rows.
 */
object Compare3Tools {

    fun compare(context: Context, a: Uri, b: Uri, c: Uri): TriResult {
        val textsA = ExtractionTools.plainText(context, a)
        val textsB = ExtractionTools.plainText(context, b)
        val textsC = ExtractionTools.plainText(context, c)
        val pages = maxOf(textsA.size, textsB.size, textsC.size)
        val result = ArrayList<TriPage>(pages)
        for (index in 0 until pages) {
            val linesA = lines(textsA.getOrNull(index))
            val linesB = lines(textsB.getOrNull(index))
            val linesC = lines(textsC.getOrNull(index))
            val rows = maxOf(linesA.size, linesB.size, linesC.size)
            val pageRows = ArrayList<TriRow>()
            for (row in 0 until rows) {
                val la = linesA.getOrNull(row)
                val lb = linesB.getOrNull(row)
                val lc = linesC.getOrNull(row)
                if (la == lb && lb == lc) continue
                pageRows += TriRow(la, lb, lc)
            }
            result += TriPage(index, pageRows)
        }
        return TriResult(result, Triple(textsA.size, textsB.size, textsC.size))
    }

    private fun lines(text: String?): List<String> =
        text?.split('\n')?.map { it.trimEnd() }?.dropLastWhile { it.isBlank() } ?: emptyList()

    /** Plain-text diff report the user can save or share. */
    fun report(result: TriResult, names: List<String>): String = buildString {
        appendLine("Three-way comparison")
        appendLine("A: ${names.getOrElse(0) { "A" }} (${result.pageCounts.first} pages)")
        appendLine("B: ${names.getOrElse(1) { "B" }} (${result.pageCounts.second} pages)")
        appendLine("C: ${names.getOrElse(2) { "C" }} (${result.pageCounts.third} pages)")
        appendLine("Differing pages: ${result.differingPages}, differing lines: ${result.differingRows}")
        appendLine()
        result.pages.filter { it.rows.isNotEmpty() }.forEach { page ->
            appendLine("=== Page ${page.pageIndex + 1} ===")
            page.rows.forEach { row ->
                appendLine("A: ${row.a ?: "(missing)"}")
                appendLine("B: ${row.b ?: "(missing)"}")
                appendLine("C: ${row.c ?: "(missing)"}")
                appendLine()
            }
        }
    }
}
