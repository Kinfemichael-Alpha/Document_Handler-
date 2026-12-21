package com.docforge.app.workflow

import android.content.Context
import android.net.Uri
import com.docforge.app.annotations.Annotation
import com.docforge.app.annotations.AnnotationStore
import com.docforge.app.annotations.AnnotationType
import com.docforge.app.annotations.Bounds
import com.docforge.app.pdf.PdfIo
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File

/** What the in-app cross-document clipboard holds. Separate from the system clipboard. */
sealed class CrossClip {
    data class Page(
        val documentUri: String,
        val documentName: String,
        val pageIndex: Int,
        val pageCount: Int
    ) : CrossClip()

    data class Item(val documentUri: String, val annotation: Annotation) : CrossClip()

    data class Text(val text: String, val sourceDocumentUri: String) : CrossClip()

    fun label(): String = when (this) {
        is Page -> "Page ${pageIndex + 1} of $documentName"
        is Item -> "Annotation on page ${annotation.pageIndex + 1}"
        is Text -> "Text: " + text.take(40).replace('\n', ' ')
    }
}

/**
 * The in-app clipboard. It never touches the OS clipboard, so copying a page does not overwrite
 * what the user copied in another app, and pasting is explicit inside DocForge.
 */
object CrossClipboard {
    @Volatile
    var clip: CrossClip? = null
        private set

    fun set(value: CrossClip?) {
        clip = value
    }

    fun clear() {
        clip = null
    }
}

/**
 * Page and annotation moves between documents.
 *
 * Page operations produce a new PDF in the cache; the caller saves it to a location the user
 * picks. The source document is only read, except for [sendPages] where the caller keeps the
 * trimmed source separately.
 */
object CrossDocumentTools {

    /** Copies one page of [from] into [target] so it becomes page [position] (1-based). */
    fun insertPage(
        context: Context,
        from: Uri,
        pageIndex: Int,
        target: Uri,
        position: Int
    ): File {
        val temp = File(context.cacheDir, "cross_${System.nanoTime()}.pdf")
        val source = PdfIo.open(context, from)
        try {
            PDDocument().use { doc ->
                val count = source.numberOfPages
                if (count == 0) error("The source document has no pages")
                val targetCount = runCatching { PdfIo.open(context, target).use { it.numberOfPages } }.getOrDefault(0)
                val insertAt = (position - 1).coerceIn(0, targetCount)
                repeat(insertAt) { index ->
                    if (index < targetCount) {
                        PdfIo.open(context, target).use { targetDoc ->
                            if (index < targetDoc.numberOfPages) doc.importPage(targetDoc.getPage(index))
                        }
                    }
                }
                doc.importPage(source.getPage(pageIndex.coerceIn(0, count - 1)))
                for (index in insertAt until targetCount) {
                    PdfIo.open(context, target).use { targetDoc ->
                        if (index < targetDoc.numberOfPages) doc.importPage(targetDoc.getPage(index))
                    }
                }
                doc.save(temp)
            }
            return temp
        } finally {
            source.close()
        }
    }

    /** Appends the selected pages of [from] to a copy of [target]. */
    fun appendPages(context: Context, from: Uri, indices: List<Int>, target: Uri): File {
        val temp = File(context.cacheDir, "append_${System.nanoTime()}.pdf")
        val source = PdfIo.open(context, from)
        try {
            PDDocument().use { doc ->
                PdfIo.open(context, target).use { targetDoc ->
                    for (page in 0 until targetDoc.numberOfPages) doc.importPage(targetDoc.getPage(page))
                }
                indices.filter { it in 0 until source.numberOfPages }.forEach { index ->
                    doc.importPage(source.getPage(index))
                }
                if (doc.numberOfPages == 0) error("Nothing to save")
                doc.save(temp)
            }
            return temp
        } finally {
            source.close()
        }
    }

    /** Writes a PDF that holds only the selected pages of [source]. */
    fun extractPages(context: Context, source: Uri, indices: List<Int>): File {
        val temp = File(context.cacheDir, "extract_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            PdfIo.open(context, source).use { sourceDoc ->
                indices.filter { it in 0 until sourceDoc.numberOfPages }.forEach { index ->
                    doc.importPage(sourceDoc.getPage(index))
                }
            }
            if (doc.numberOfPages == 0) error("Select at least one page")
            doc.save(temp)
        }
        return temp
    }

    /** Removes the selected pages from [source], keeping the rest. */
    fun removePages(context: Context, source: Uri, indices: List<Int>): File {
        val temp = File(context.cacheDir, "trim_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            PdfIo.open(context, source).use { sourceDoc ->
                val count = sourceDoc.numberOfPages
                for (index in 0 until count) {
                    if (index !in indices) doc.importPage(sourceDoc.getPage(index))
                }
            }
            if (doc.numberOfPages == 0) error("A PDF needs at least one page")
            doc.save(temp)
        }
        return temp
    }

    /**
     * Copies an annotation (or a text box built from a text selection) into the target document's
     * sidecar. Returns the new annotation.
     */
    fun pasteAnnotation(
        context: Context,
        clip: CrossClip,
        targetDocumentUri: String,
        pageIndex: Int,
        bounds: Bounds
    ): Annotation {
        val store = AnnotationStore(context)
        val existing = store.load(targetDocumentUri)
        val annotation = when (clip) {
            is CrossClip.Item -> clip.annotation.copy(
                id = java.util.UUID.randomUUID().toString(),
                pageIndex = pageIndex,
                bounds = bounds
            )
            is CrossClip.Text -> Annotation(
                type = AnnotationType.TEXT_BOX,
                pageIndex = pageIndex,
                bounds = bounds,
                content = clip.text
            )
            is CrossClip.Page -> error("A page cannot be pasted as an annotation")
        }
        store.save(targetDocumentUri, existing + annotation)
        return annotation
    }
}
