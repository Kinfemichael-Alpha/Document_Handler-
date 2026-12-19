package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.docforge.app.ocr.OcrStore
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.StringWriter

/** Where the searchable text of a document came from. */
enum class TextSource(val label: String) {
    OCR("OCR text"),
    PDF_TEXT("PDF text")
}

/** Searchable page texts plus the source they came from. */
data class SearchableDocument(
    val pages: List<String>,
    val source: TextSource
)

/** One search result: which page, where on the page, and a short readable snippet. */
data class SearchHit(
    val pageIndex: Int,
    val start: Int,
    val snippet: String
)

/**
 * Text search over the document. When the OCR sidecar exists, its reviewed text is used; that
 * makes scanned pages searchable. Pages without OCR text fall back to the real PDF text, which
 * keeps mixed documents (some pages scanned, some born digital) searchable end to end.
 */
object SearchTools {

    fun load(context: Context, uri: Uri): SearchableDocument {
        val key = uri.toString()
        val ocr = OcrStore(context.applicationContext).load(key)
        val pdfText = runCatching { extractPdfText(context, uri) }.getOrDefault(emptyList())
        val ocrPages = ocr?.pages?.associate { it.pageIndex to it.text }.orEmpty()
        if (ocrPages.values.none { it.isNotBlank() }) {
            return SearchableDocument(pdfText, TextSource.PDF_TEXT)
        }
        val count = maxOf(pdfText.size, (ocrPages.keys.maxOrNull() ?: -1) + 1)
        val pages = (0 until count).map { index ->
            ocrPages[index]?.takeIf { it.isNotBlank() } ?: pdfText.getOrNull(index).orEmpty()
        }
        return SearchableDocument(pages, TextSource.OCR)
    }

    /** Case-insensitive search. [limit] caps the result list so the UI stays responsive. */
    fun search(pages: List<String>, query: String, limit: Int = 150): List<SearchHit> {
        val needle = query.trim()
        if (needle.length < 2) return emptyList()
        val hits = ArrayList<SearchHit>()
        pages.forEachIndexed { pageIndex, text ->
            if (hits.size >= limit) return@forEachIndexed
            if (text.isBlank()) return@forEachIndexed
            var from = 0
            while (hits.size < limit) {
                val found = text.indexOf(needle, from, ignoreCase = true)
                if (found < 0) break
                hits += SearchHit(pageIndex, found, snippet(text, found, found + needle.length))
                from = found + needle.length.coerceAtLeast(1)
            }
        }
        return hits
    }

    private fun snippet(text: String, start: Int, end: Int): String {
        val from = (start - 40).coerceAtLeast(0)
        val to = (end + 60).coerceAtMost(text.length)
        val pieces = text.substring(from, to)
            .replace(Regex("\\s+"), " ")
            .trim()
        val prefix = if (from > 0) "…" else ""
        val suffix = if (to < text.length) "…" else ""
        return prefix + pieces + suffix
    }

    private fun extractPdfText(context: Context, uri: Uri): List<String> {
        val input = context.contentResolver.openInputStream(uri) ?: return emptyList()
        return input.use { stream ->
            PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                val stripper = PDFTextStripper().apply { sortByPosition = true }
                (0 until doc.numberOfPages).map { index ->
                    stripper.startPage = index + 1
                    stripper.endPage = index + 1
                    val writer = StringWriter()
                    stripper.writeText(doc, writer)
                    writer.toString()
                }
            }
        }
    }
}
