package com.docforge.app.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.docforge.app.annotations.Annotation
import com.docforge.app.annotations.AnnotationFlattener
import com.docforge.app.annotations.PageText
import com.docforge.app.annotations.PdfTextLayout
import com.docforge.app.pdf.PdfTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DocumentRepository(private val context: Context) {

    suspend fun displayName(uri: Uri): String = withContext(Dispatchers.IO) {
        DocumentFile.fromSingleUri(context, uri)?.name ?: "Document"
    }

    suspend fun merge(inputs: List<Uri>, output: Uri) = withContext(Dispatchers.IO) {
        PdfTools.merge(context, inputs, output)
    }

    suspend fun split(input: Uri, pagesPerFile: Int, folder: Uri, baseName: String): Int =
        withContext(Dispatchers.IO) { PdfTools.split(context, input, pagesPerFile, folder, baseName) }

    /** Extracts real text bounds for all pages (used by text-hugging annotations). */
    suspend fun textLayout(uri: Uri): List<PageText> = withContext(Dispatchers.IO) {
        PdfTextLayout.extract(context, uri)
    }

    /** Burns annotations into a new PDF without modifying the source document. */
    suspend fun flatten(source: Uri, annotations: List<Annotation>, output: Uri) =
        withContext(Dispatchers.IO) { AnnotationFlattener.flatten(context, source, annotations, output) }

    /** Copies the original PDF unchanged to a user-chosen destination. */
    suspend fun copyDocument(source: Uri, output: Uri) = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(source) ?: error("Cannot open the PDF")
        val sink = context.contentResolver.openOutputStream(output, "wt") ?: error("Cannot write output")
        input.use { src -> sink.use { dst -> src.copyTo(dst) } }
    }

    /** Writes the annotation sidecar JSON to a user-chosen destination. */
    suspend fun writeText(output: Uri, text: String) = withContext(Dispatchers.IO) {
        val sink = context.contentResolver.openOutputStream(output, "wt") ?: error("Cannot write output")
        sink.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    suspend fun documentInfo(uri: Uri, fallbackName: String): DocumentInfo = withContext(Dispatchers.IO) {
        DocumentInfoLoader.load(context, uri, fallbackName)
    }
}
