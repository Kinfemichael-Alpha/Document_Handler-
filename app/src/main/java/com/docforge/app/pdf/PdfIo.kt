package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File

/**
 * Shared file plumbing for the PDF tools: open a Uri as a PdfBox document, save a document to a
 * temporary file and copy it to the user-chosen output Uri. The source document is never modified.
 */
internal object PdfIo {

    fun open(context: Context, uri: Uri): PDDocument {
        val cache = File(context.cacheDir, "src_${System.nanoTime()}.pdf")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open the PDF")
            input.use { src -> cache.outputStream().use { dst -> src.copyTo(dst) } }
            return PDDocument.load(cache, MemoryUsageSetting.setupTempFileOnly())
        } finally {
            cache.delete()
        }
    }

    fun openWithPassword(context: Context, uri: Uri, password: String): PDDocument {
        val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open the PDF")
        return input.use { PDDocument.load(it, password, MemoryUsageSetting.setupTempFileOnly()) }
    }

    /** Saves [doc] to a temp file and copies the bytes to [output]. Returns the saved byte size. */
    fun saveToUri(context: Context, doc: PDDocument, output: Uri, namePrefix: String = "out"): Long {
        val temp = File(context.cacheDir, "${namePrefix}_${System.nanoTime()}.pdf")
        try {
            doc.save(temp)
            val sink = context.contentResolver.openOutputStream(output, "wt") ?: error("Cannot write output")
            sink.use { out -> temp.inputStream().use { it.copyTo(out) } }
            return temp.length()
        } finally {
            temp.delete()
        }
    }

    /** Copies an already saved temporary PDF file to [output]. */
    fun saveTempToUri(context: Context, temp: File, output: Uri) {
        val sink = context.contentResolver.openOutputStream(output, "wt") ?: error("Cannot write output")
        sink.use { out -> temp.inputStream().use { it.copyTo(out) } }
    }

    /** Size of a Uri in bytes, or 0 when it cannot be measured. */
    fun sizeOf(context: Context, uri: Uri): Long {
        val input = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull() ?: return 0L
        return input.use { stream ->
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                total += read
            }
            total
        }
    }
}

/** Formats a byte count as a short human readable string. */
fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
