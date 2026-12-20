package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font

/** Numbering style for the printed page number. */
enum class NumberStyle(val key: String, val label: String) {
    ARABIC("arabic", "1, 2, 3"),
    ROMAN_UPPER("roman_upper", "I, II, III"),
    ROMAN_LOWER("roman_lower", "i, ii, iii"),
    ALPHA_UPPER("alpha_upper", "A, B, C"),
    ALPHA_LOWER("alpha_lower", "a, b, c");

    companion object {
        fun fromKey(key: String?): NumberStyle = entries.firstOrNull { it.key == key } ?: ARABIC
    }
}

/** Where the number is printed on the page. */
enum class NumberPosition(val label: String) {
    BOTTOM_CENTER("Bottom center"),
    BOTTOM_RIGHT("Bottom right"),
    TOP_CENTER("Top center"),
    TOP_RIGHT("Top right")
}

data class NumberSpec(
    val style: NumberStyle = NumberStyle.ARABIC,
    val startAt: Int = 1,
    /** Custom template. Empty means "use the style". Variables: {page}, {total}, {prefix}, {suffix}. */
    val format: String = "",
    val prefix: String = "",
    val suffix: String = "",
    val fontSize: Float = 11f,
    val position: NumberPosition = NumberPosition.BOTTOM_CENTER,
    val pageRange: String = ""
)

/**
 * Prints page numbers with a chosen style. The label is built from the style, or from the
 * custom format when one is given, and the number is drawn with the standard Helvetica face so
 * no extra font has to be embedded.
 */
object PageNumberTools {

    fun formatNumber(value: Int, style: NumberStyle): String = when (style) {
        NumberStyle.ARABIC -> value.toString()
        NumberStyle.ROMAN_UPPER -> roman(value)
        NumberStyle.ROMAN_LOWER -> roman(value).lowercase()
        NumberStyle.ALPHA_UPPER -> alpha(value)
        NumberStyle.ALPHA_LOWER -> alpha(value).lowercase()
    }

    /** Builds the printed label for one page. */
    fun label(spec: NumberSpec, pageIndex: Int, pageCount: Int, printedRange: List<Int>): String {
        val positionInRange = printedRange.indexOf(pageIndex)
        val value = spec.startAt + if (positionInRange >= 0) positionInRange else 0
        val total = spec.startAt + printedRange.size - 1
        if (spec.format.isNotBlank()) {
            return spec.format
                .replace("{page}", formatNumber(value, spec.style))
                .replace("{total}", formatNumber(total, spec.style))
                .replace("{prefix}", spec.prefix)
                .replace("{suffix}", spec.suffix)
        }
        val core = formatNumber(value, spec.style)
        return buildString {
            if (spec.prefix.isNotEmpty()) append(spec.prefix).append(' ')
            append(core)
            if (spec.suffix.isNotEmpty()) append(' ').append(spec.suffix)
        }
    }

    fun add(context: Context, source: Uri, output: Uri, spec: NumberSpec) {
        PdfIo.open(context, source).use { doc ->
            val count = doc.numberOfPages
            val range = parseRange(spec.pageRange, count)
            if (range.isEmpty()) error("The page range is empty.")
            range.forEach { index ->
                val page = doc.getPage(index)
                val label = label(spec, index, count, range)
                if (label.isBlank()) return@forEach
                val box = page.cropBox
                val textWidth = runCatching {
                    PDType1Font.HELVETICA.getStringWidth(label) / 1000f * spec.fontSize
                }.getOrDefault(30f)
                val margin = 28f
                val x = when (spec.position) {
                    NumberPosition.BOTTOM_CENTER, NumberPosition.TOP_CENTER -> (box.width - textWidth) / 2f
                    NumberPosition.BOTTOM_RIGHT, NumberPosition.TOP_RIGHT -> box.width - textWidth - margin
                }
                val y = when (spec.position) {
                    NumberPosition.BOTTOM_CENTER, NumberPosition.BOTTOM_RIGHT -> margin
                    NumberPosition.TOP_CENTER, NumberPosition.TOP_RIGHT -> box.height - margin
                }
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, spec.fontSize)
                    cs.newLineAtOffset(box.lowerLeftX + x, box.lowerLeftY + y)
                    cs.showText(label)
                    cs.endText()
                }
            }
            PdfIo.saveToUri(context, doc, output, "numbered")
        }
    }

    /** "1-3,5" style range. Empty means every page. Returns zero-based page indices. */
    fun parseRange(text: String, pageCount: Int): List<Int> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return (0 until pageCount).toList()
        val out = sortedSetOf<Int>()
        trimmed.split(',').forEach { piece ->
            val part = piece.trim()
            if (part.isEmpty()) return@forEach
            val dash = part.indexOf('-')
            if (dash > 0) {
                val from = part.substring(0, dash).trim().toIntOrNull() ?: return@forEach
                val to = part.substring(dash + 1).trim().toIntOrNull() ?: return@forEach
                for (page in minOf(from, to)..maxOf(from, to)) {
                    if (page in 1..pageCount) out += page - 1
                }
            } else {
                part.toIntOrNull()?.let { if (it in 1..pageCount) out += it - 1 }
            }
        }
        return out.toList()
    }

    private fun roman(value: Int): String {
        if (value <= 0 || value > 3999) return value.toString()
        val table = listOf(
            1000 to "M", 900 to "CM", 500 to "D", 400 to "CD",
            100 to "C", 90 to "XC", 50 to "L", 40 to "XL",
            10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I"
        )
        var remaining = value
        val out = StringBuilder()
        table.forEach { (amount, numeral) ->
            while (remaining >= amount) {
                out.append(numeral)
                remaining -= amount
            }
        }
        return out.toString()
    }

    private fun alpha(value: Int): String {
        if (value <= 0) return value.toString()
        val index = (value - 1) % 26
        val repeat = (value - 1) / 26 + 1
        return ('A'.code + index).toChar().toString().repeat(repeat)
    }
}
