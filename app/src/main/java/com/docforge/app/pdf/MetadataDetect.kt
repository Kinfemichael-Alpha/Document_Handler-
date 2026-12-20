package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.docforge.app.data.DocumentInfo

/**
 * Derives missing metadata from the document itself. Nothing is written to the PDF unless the
 * user accepts; the info sheet shows the values with a "(detected)" label.
 */
data class DetectedMetadata(
    val title: String?,
    val author: String?,
    val createdAt: Long?,
    val titleDetected: Boolean,
    val authorDetected: Boolean,
    val dateDetected: Boolean
) {
    val hasAnything: Boolean get() = titleDetected || authorDetected || dateDetected
}

object MetadataDetect {

    private val BY_LINE = Regex("^\\s*(?:by|prepared by|author:?)\\s+(.{2,60})$", RegexOption.IGNORE_CASE)

    fun detect(context: Context, uri: Uri, info: DocumentInfo): DetectedMetadata {
        var title: String? = info.title?.takeIf { it.isNotBlank() }
        var author: String? = info.author?.takeIf { it.isNotBlank() }
        var titleDetected = false
        var authorDetected = false

        if (title == null || author == null) {
            val lines = runCatching { ExtractionTools.plainText(context, uri) }
                .getOrDefault(emptyList())
                .firstOrNull()
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.take(12)
                .orEmpty()
            if (title == null) {
                val candidate = lines.firstOrNull { it.length in 4..60 && it.count { ch -> ch.isDigit() } < it.length / 2 }
                if (candidate != null) {
                    title = candidate
                    titleDetected = true
                }
            }
            if (author == null) {
                val candidate = lines.take(6).mapNotNull { BY_LINE.find(it)?.groupValues?.getOrNull(1)?.trim() }.firstOrNull()
                if (candidate != null) {
                    author = candidate.take(60)
                    authorDetected = true
                }
            }
        }

        val createdAt = info.createdAt
        return DetectedMetadata(
            title = title,
            author = author,
            createdAt = createdAt,
            titleDetected = titleDetected,
            authorDetected = authorDetected,
            dateDetected = false
        )
    }

    /** Writes the accepted metadata into a copy of the document. */
    fun apply(context: Context, source: Uri, output: Uri, title: String, author: String) {
        MetadataTools.write(context, source, output, title, author, "", "")
    }
}
