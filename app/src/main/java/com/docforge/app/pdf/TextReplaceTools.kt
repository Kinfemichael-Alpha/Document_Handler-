package com.docforge.app.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.contentstream.PDContentStream
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import java.io.ByteArrayOutputStream

data class TextMatch(val pageIndex: Int, val snippet: String)

object TextReplaceTools {

    fun find(doc: PDDocument, query: String, regex: Boolean = false): List<TextMatch> {
        val out = mutableListOf<TextMatch>()
        if (query.isBlank()) return out
        if (regex) {
            val pattern = runCatching { Regex(query) }.getOrNull() ?: return out
            val stripper = com.tom_roush.pdfbox.text.PDFTextStripper()
            for (i in 0 until doc.numberOfPages) {
                stripper.startPage = i + 1
                stripper.endPage = i + 1
                val text = stripper.getText(doc)
                pattern.findAll(text).take(200).forEach { match ->
                    if (match.range.isEmpty()) return@forEach
                    val start = (match.range.first - 40).coerceAtLeast(0)
                    val end = (match.range.last + 40).coerceAtMost(text.length).coerceAtLeast(start)
                    out.add(TextMatch(i, text.substring(start, end).replace('\n', ' ')))
                }
            }
            return out
        }
        val stripper = com.tom_roush.pdfbox.text.PDFTextStripper()
        for (i in 0 until doc.numberOfPages) {
            stripper.startPage = i + 1
            stripper.endPage = i + 1
            val text = stripper.getText(doc)
            var idx = 0
            while (true) {
                val pos = text.indexOf(query, idx, ignoreCase = true)
                if (pos < 0) break
                val start = (pos - 40).coerceAtLeast(0)
                val end = (pos + query.length + 40).coerceAtMost(text.length)
                out.add(TextMatch(i, text.substring(start, end).replace('\n', ' ')))
                idx = pos + query.length
            }
        }
        return out
    }

    /** Replace all occurrences in content streams. Returns number of pages touched. */
    fun replaceAll(doc: PDDocument, query: String, replacement: String, regex: Boolean = false): Int {
        if (query.isBlank()) return 0
        val pattern = if (regex) runCatching { Regex(query) }.getOrNull() ?: return 0 else null
        var touched = 0
        for (i in 0 until doc.numberOfPages) {
            val page = doc.getPage(i)
            val contents = page.contents ?: continue
            val bytes = contents.readAllBytes()
            val text = String(bytes, Charsets.ISO_8859_1)
            val newText = replaceInContentStream(text, query, replacement, pattern)
            if (newText != text) {
                val arr = newText.toByteArray(Charsets.ISO_8859_1)
                val stream = com.tom_roush.pdfbox.pdmodel.common.PDStream(doc, java.io.ByteArrayInputStream(arr), COSName.FLATE_DECODE)
                page.setContents(stream)
                touched++
            }
        }
        return touched
    }

    private fun replaceInContentStream(
        src: String,
        query: String,
        replacement: String,
        pattern: Regex? = null
    ): String {
        // Replace inside literal strings ( ... ) that are operands of Tj/TJ/'/".
        val sb = StringBuilder()
        var i = 0
        while (i < src.length) {
            val c = src[i]
            if (c == '(') {
                // find matching close paren (handle escapes)
                var j = i + 1
                val buf = StringBuilder()
                buf.append('(')
                var depth = 1
                while (j < src.length && depth > 0) {
                    val ch = src[j]
                    if (ch == '\\') { buf.append(ch); if (j + 1 < src.length) { buf.append(src[j + 1]); j += 2; continue } }
                    if (ch == '(') depth++
                    if (ch == ')') depth--
                    buf.append(ch)
                    j++
                    if (depth == 0) break
                }
                val inner = buf.substring(1, buf.length - 1)
                // Regex mode supports $1, $2 backreferences in the replacement.
                val replaced = if (pattern != null) {
                    runCatching { pattern.replace(inner, replacement) }.getOrDefault(inner)
                } else {
                    inner.replace(query, replacement)
                }
                // Preserve approximate width: scale down horizontally if replacement is longer.
                val out = if (replaced != inner && replacement.length > query.length) {
                    val origW = com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA.getStringWidth(query)
                    val newW = com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA.getStringWidth(replacement)
                    if (newW > origW && origW > 0) {
                        val ratio = (origW.toDouble() / newW.toDouble() * 100.0).coerceIn(50.0, 100.0)
                        "$ratio Tz ($replaced) 100 Tz"
                    } else {
                        "($replaced)"
                    }
                } else {
                    "($replaced)"
                }
                sb.append(out)
                i = j
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
}