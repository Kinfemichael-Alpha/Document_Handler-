package com.docforge.app.ocr

import android.content.Context
import android.graphics.Bitmap
import com.docforge.app.annotations.Bounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Handwriting capture built on the bundled ML Kit text recognizer.
 *
 * The digital-ink model (com.google.mlkit:digital-ink-recognition) downloads its language packs
 * from Google Play services on first use, which needs the INTERNET permission this app does not
 * request. So handwriting is read from a rendered bitmap with the on-device text recognizer that
 * the app already ships: it handles printed-looking handwriting well, joined-up cursive only
 * partly. No network call is made, and no extra model is bundled.
 */
object Handwriting {

    /** Recognizes the text drawn or photographed on [bitmap]. Returns the lines joined by newlines. */
    suspend fun recognize(context: Context, bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        if (bitmap.width < 8 || bitmap.height < 8) return@withContext ""
        val blocks = OcrEngine.recognizeBitmap(context, bitmap)
        blocks.map { it.text }.filter { it.isNotBlank() }.joinToString("\n")
    }

    /** Words of the recognition, so the page can be searched by the recognized words too. */
    suspend fun recognizeWords(context: Context, bitmap: Bitmap): List<Pair<String, Bounds>> =
        withContext(Dispatchers.IO) {
            OcrEngine.recognizeBitmap(context, bitmap)
                .flatMap { block -> block.lines.flatMap { line -> line.words.map { it.text to it.bounds } } }
        }

    /**
     * Stores the recognized handwriting as the page text of the OCR sidecar, so a searchable
     * PDF made from it carries the text even though the page holds a picture of writing.
     */
    fun saveToSidecar(context: Context, documentUri: String, pageIndex: Int, text: String) {
        if (text.isBlank()) return
        val store = OcrStore(context.applicationContext)
        val existing = store.load(documentUri) ?: OcrDocument.empty(documentUri)
        val merged = if (existing.pages.any { it.pageIndex == pageIndex }) {
            existing.pages.map { page ->
                if (page.pageIndex == pageIndex) {
                    page.withCorrectedText(listOfNotNull(page.correctedText, text).joinToString("\n").trim())
                } else {
                    page
                }
            }
        } else {
            existing.pages + OcrPage(
                pageIndex = pageIndex,
                widthPt = 595f,
                heightPt = 842f,
                blocks = emptyList(),
                correctedText = text
            )
        }
        store.save(documentUri, existing.copy(pages = merged.sortedBy { it.pageIndex }))
    }

    /** "Page 3" style label used by the scan screen counter. */
    fun counterLabel(pageCount: Int): String = "Page $pageCount"

    /** Page range string for the current scan session, used by the OCR shortcut. */
    fun rangeFor(pageCount: Int): String = "1-${pageCount.coerceAtLeast(1)}"
}
