package com.docforge.app.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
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
}
