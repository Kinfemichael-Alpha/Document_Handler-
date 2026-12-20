package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Left, center and right text of one header or footer. Empty slots are simply not drawn. */
data class HeaderFooterSlot(val left: String = "", val center: String = "", val right: String = "")

data class HeaderFooterSpec(
    val header: HeaderFooterSlot = HeaderFooterSlot(),
    val footer: HeaderFooterSlot = HeaderFooterSlot(center = "{page} / {total}"),
    val fontSize: Float = 9f,
    val color: String = "#555555",
    val pageRange: String = "",
    val margin: Float = 24f
)

/**
 * Prints a header and a footer with variables. The values come from the document metadata and
 * the page position, so nothing leaves the device.
 *
 * Variables: {page}, {total}, {date}, {title}, {author}, {filename}.
 */
object HeaderFooterTools {

    fun variables(
        documentUri: String,
        title: String,
        author: String,
        pageIndex: Int,
        pageCount: Int
    ): Map<String, String> = mapOf(
        "page" to (pageIndex + 1).toString(),
        "total" to pageCount.toString(),
        "date" to SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()),
        "title" to title,
        "author" to author,
        "filename" to documentUri.substringAfterLast('/').substringBefore('?')
    )

    fun expand(text: String, values: Map<String, String>): String {
        var result = text
        values.forEach { (key, value) -> result = result.replace("{$key}", value) }
        return result
    }

    fun apply(context: Context, source: Uri, output: Uri, spec: HeaderFooterSpec) {
        PdfIo.open(context, source).use { doc ->
            val count = doc.numberOfPages
            val range = PageNumberTools.parseRange(spec.pageRange, count)
            if (range.isEmpty()) error("The page range is empty.")
            val info = runCatching { doc.documentInformation }.getOrNull()
            val title = info?.title.orEmpty()
            val author = info?.author.orEmpty()
            range.forEach { index ->
                val page = doc.getPage(index)
                val box = page.cropBox
                val values = variables(source.toString(), title, author, index, count)
                val header = HeaderFooterSlot(
                    expand(spec.header.left, values),
                    expand(spec.header.center, values),
                    expand(spec.header.right, values)
                )
                val footer = HeaderFooterSlot(
                    expand(spec.footer.left, values),
                    expand(spec.footer.center, values),
                    expand(spec.footer.right, values)
                )
                if (header == HeaderFooterSlot() && footer == HeaderFooterSlot()) return@forEach
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    drawRow(cs, header, box.width, box.height - spec.margin, spec)
                    drawRow(cs, footer, box.width, spec.margin, spec)
                }
            }
            PdfIo.saveToUri(context, doc, output, "headerfooter")
        }
    }

    private fun drawRow(
        cs: PDPageContentStream,
        row: HeaderFooterSlot,
        pageWidth: Float,
        y: Float,
        spec: HeaderFooterSpec
    ) {
        val color = runCatching { android.graphics.Color.parseColor(spec.color) }.getOrDefault(android.graphics.Color.DKGRAY)
        cs.setNonStrokingColor(
            android.graphics.Color.red(color) / 255f,
            android.graphics.Color.green(color) / 255f,
            android.graphics.Color.blue(color) / 255f
        )
        listOf(
            Triple(row.left, 0, 0f),
            Triple(row.center, 1, 0f),
            Triple(row.right, 2, 0f)
        ).forEach { (text, alignment, _) ->
            if (text.isBlank()) return@forEach
            val width = runCatching {
                com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA.getStringWidth(text) / 1000f * spec.fontSize
            }.getOrDefault(0f)
            val x = when (alignment) {
                0 -> spec.margin
                1 -> (pageWidth - width) / 2f
                else -> pageWidth - width - spec.margin
            }
            cs.beginText()
            cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, spec.fontSize)
            cs.newLineAtOffset(x, y)
            cs.showText(text)
            cs.endText()
        }
    }
}
