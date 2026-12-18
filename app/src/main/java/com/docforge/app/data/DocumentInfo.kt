package com.docforge.app.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument

/** Basic information shown in the document info sheet of the viewer. */
data class DocumentInfo(
    val name: String,
    val pageCount: Int?,
    val sizeBytes: Long?,
    val createdAt: Long?,
    val title: String?,
    val author: String?
)

object DocumentInfoLoader {

    fun load(context: Context, uri: Uri, fallbackName: String): DocumentInfo {
        val docFile = runCatching { DocumentFile.fromSingleUri(context, uri) }.getOrNull()
        val name = docFile?.name?.takeIf { it.isNotBlank() } ?: fallbackName
        val size = docFile?.length()?.takeIf { it > 0L }
        val modified = docFile?.lastModified()?.takeIf { it > 0L }
        var pages: Int? = null
        var title: String? = null
        var author: String? = null
        runCatching {
            val stream = context.contentResolver.openInputStream(uri) ?: return@runCatching
            stream.use { input ->
                PDDocument.load(input, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    pages = doc.numberOfPages
                    val info = doc.documentInformation
                    title = info?.title?.trim()?.takeIf { it.isNotEmpty() }
                    author = info?.author?.trim()?.takeIf { it.isNotEmpty() }
                }
            }
        }
        return DocumentInfo(
            name = name,
            pageCount = pages,
            sizeBytes = size,
            createdAt = modified,
            title = title,
            author = author
        )
    }
}
