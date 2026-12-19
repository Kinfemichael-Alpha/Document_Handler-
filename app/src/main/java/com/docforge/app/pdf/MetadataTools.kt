package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import java.text.DateFormat
import java.util.Date

/** Document information dictionary fields shown in the metadata editor. */
data class PdfMetadata(
    val title: String = "",
    val author: String = "",
    val subject: String = "",
    val keywords: String = "",
    val creator: String = "",
    val producer: String = "",
    val creationDate: String = "",
    val modificationDate: String = ""
)

/** Reads, edits and scrubs the PDF document information dictionary. */
object MetadataTools {

    fun read(context: Context, uri: Uri): PdfMetadata {
        PdfIo.open(context, uri).use { doc ->
            val info = doc.documentInformation
            return PdfMetadata(
                title = info?.title.orEmpty(),
                author = info?.author.orEmpty(),
                subject = info?.subject.orEmpty(),
                keywords = info?.keywords.orEmpty(),
                creator = info?.creator.orEmpty(),
                producer = info?.producer.orEmpty(),
                creationDate = formatDate(info?.creationDate),
                modificationDate = formatDate(info?.modificationDate)
            )
        }
    }

    /** Writes the four editable fields and keeps the other fields as they are. */
    fun write(context: Context, source: Uri, output: Uri, title: String, author: String, subject: String, keywords: String) {
        PdfIo.open(context, source).use { doc ->
            val info = doc.documentInformation ?: PDDocumentInformation()
            info.title = title.trim().takeIf { it.isNotEmpty() }
            info.author = author.trim().takeIf { it.isNotEmpty() }
            info.subject = subject.trim().takeIf { it.isNotEmpty() }
            info.keywords = keywords.trim().takeIf { it.isNotEmpty() }
            doc.documentInformation = info
            PdfIo.saveToUri(context, doc, output, "metadata")
        }
    }

    /** Removes every metadata field, XMP metadata and the info dictionary itself. */
    fun scrub(context: Context, source: Uri, output: Uri) {
        PdfIo.open(context, source).use { doc ->
            // Replace the info dictionary with an empty one, then drop its trailer entry.
            doc.documentInformation = PDDocumentInformation()
            doc.document.trailer.removeItem(COSName.INFO)
            // XMP metadata (document catalog /Metadata) can carry author and title too.
            runCatching { doc.documentCatalog.metadata = null }
            PdfIo.saveToUri(context, doc, output, "metadata")
        }
    }

    private fun formatDate(date: java.util.Calendar?): String {
        if (date == null) return ""
        return runCatching { DateFormat.getDateTimeInstance().format(Date(date.timeInMillis)) }.getOrDefault("")
    }
}
