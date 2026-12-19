package com.docforge.app.ocr

import com.docforge.app.annotations.Bounds
import org.json.JSONArray
import org.json.JSONObject

/**
 * One recognized word and its rectangle in normalized page coordinates (0..1, origin at the
 * top-left corner of the page as it is displayed). The same normalized space is used by the
 * annotation overlay, so OCR boxes and PDF user space only need one conversion.
 */
data class OcrWord(val text: String, val bounds: Bounds)

/** One recognized text line. Its text is the words joined with single spaces. */
data class OcrLine(val text: String, val bounds: Bounds, val words: List<OcrWord>)

/** One recognized text block. Its text is the lines joined with line breaks. */
data class OcrBlock(val text: String, val bounds: Bounds, val lines: List<OcrLine>)

/**
 * OCR result for a single page.
 *
 * [correctedText] holds a user-edited version of the page text. When it is set, it replaces the
 * text built from the blocks everywhere the OCR text is read: the viewer search and the
 * invisible text layer of the searchable PDF. The word rectangles from the original
 * recognition stay in place and corrected words are laid onto them in reading order.
 */
data class OcrPage(
    val pageIndex: Int,
    val widthPt: Float,
    val heightPt: Float,
    val blocks: List<OcrBlock>,
    val correctedText: String? = null
) {
    /** Searchable text of the page: the correction when present, otherwise the block text. */
    val text: String
        get() = correctedText ?: blocks.joinToString("\n\n") { it.text }

    fun withCorrectedText(value: String?): OcrPage =
        copy(correctedText = value?.takeIf { it.isNotBlank() })
}

/** All OCR pages that belong to one document URI. */
data class OcrDocument(val documentUri: String, val pages: List<OcrPage>) {
    fun page(index: Int): OcrPage? = pages.firstOrNull { it.pageIndex == index }

    /** Page indices that have at least one recognized block, in ascending order. */
    fun recognizedPages(): List<Int> = pages.filter { it.text.isNotBlank() }.map { it.pageIndex }.sorted()

    /** Text of the whole document, page by page, separated by a form feed like PdfBox does. */
    fun fullText(): String = pages.sortedBy { it.pageIndex }
        .joinToString("\u000C") { it.text }

    companion object {
        fun empty(documentUri: String): OcrDocument = OcrDocument(documentUri, emptyList())
    }
}

/** JSON sidecar format for OCR results. Schema version 1. */
object OcrCodec {
    const val SCHEMA_VERSION = 1

    fun encode(document: OcrDocument): String {
        val root = JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("documentUri", document.documentUri)
        val pageArray = JSONArray()
        document.pages.sortedBy { it.pageIndex }.forEach { page ->
            pageArray.put(
                JSONObject()
                    .put("pageIndex", page.pageIndex)
                    .put("widthPt", page.widthPt.toDouble())
                    .put("heightPt", page.heightPt.toDouble())
                    .put("correctedText", page.correctedText ?: JSONObject.NULL)
                    .put("blocks", JSONArray().apply { page.blocks.forEach { put(it.toJson()) } })
            )
        }
        root.put("pages", pageArray)
        return root.toString(2)
    }

    fun decode(raw: String): OcrDocument? = runCatching {
        val root = JSONObject(raw)
        val uri = root.optString("documentUri", "")
        val pages = root.optJSONArray("pages") ?: JSONArray()
        val list = (0 until pages.length()).mapNotNull { i ->
            pages.optJSONObject(i)?.let { decodePage(it) }
        }
        OcrDocument(uri, list)
    }.getOrNull()

    private fun decodePage(o: JSONObject): OcrPage? = runCatching {
        val blocks = o.optJSONArray("blocks") ?: JSONArray()
        OcrPage(
            pageIndex = o.optInt("pageIndex", 0),
            widthPt = o.optDouble("widthPt", 0.0).toFloat(),
            heightPt = o.optDouble("heightPt", 0.0).toFloat(),
            blocks = (0 until blocks.length()).mapNotNull { i -> blocks.optJSONObject(i)?.let { decodeBlock(it) } },
            correctedText = if (o.has("correctedText") && !o.isNull("correctedText")) o.optString("correctedText") else null
        )
    }.getOrNull()

    private fun decodeBlock(o: JSONObject): OcrBlock? = runCatching {
        val lines = o.optJSONArray("lines") ?: JSONArray()
        OcrBlock(
            text = o.optString("text", ""),
            bounds = o.optJSONObject("bounds")?.let { Bounds.fromJson(it) } ?: return null,
            lines = (0 until lines.length()).mapNotNull { i -> lines.optJSONObject(i)?.let { decodeLine(it) } }
        )
    }.getOrNull()

    private fun decodeLine(o: JSONObject): OcrLine? = runCatching {
        val words = o.optJSONArray("words") ?: JSONArray()
        OcrLine(
            text = o.optString("text", ""),
            bounds = o.optJSONObject("bounds")?.let { Bounds.fromJson(it) } ?: return null,
            words = (0 until words.length()).mapNotNull { i -> words.optJSONObject(i)?.let { decodeWord(it) } }
        )
    }.getOrNull()

    private fun decodeWord(o: JSONObject): OcrWord? = runCatching {
        OcrWord(
            text = o.optString("text", ""),
            bounds = o.optJSONObject("bounds")?.let { Bounds.fromJson(it) } ?: return null
        )
    }.getOrNull()

    private fun OcrBlock.toJson(): JSONObject = JSONObject()
        .put("text", text)
        .put("bounds", bounds.toJson())
        .put("lines", JSONArray().apply { lines.forEach { put(it.toJson()) } })

    private fun OcrLine.toJson(): JSONObject = JSONObject()
        .put("text", text)
        .put("bounds", bounds.toJson())
        .put("words", JSONArray().apply { words.forEach { put(it.toJson()) } })

    private fun OcrWord.toJson(): JSONObject = JSONObject()
        .put("text", text)
        .put("bounds", bounds.toJson())
}
