package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.io.InputStream

object PdfTools {

    fun merge(context: Context, inputs: List<Uri>, output: Uri) {
        val temp = File(context.cacheDir, "merge_${System.nanoTime()}.pdf")
        val streams = mutableListOf<InputStream>()
        try {
            val merger = PDFMergerUtility()
            inputs.forEach { uri ->
                val stream = context.contentResolver.openInputStream(uri) ?: error("Cannot open $uri")
                streams += stream
                merger.addSource(stream)
            }
            merger.destinationFileName = temp.absolutePath
            merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
            copy(context, temp, output)
        } finally {
            streams.forEach { it.close() }
            temp.delete()
        }
    }

    fun split(context: Context, input: Uri, pagesPerFile: Int, folder: Uri, baseName: String): Int {
        val dir = DocumentFile.fromTreeUri(context, folder) ?: error("Invalid folder")
        val source = context.contentResolver.openInputStream(input) ?: error("Cannot open $input")
        var written = 0
        source.use { stream ->
            PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                val total = doc.numberOfPages
                for (start in 0 until total step pagesPerFile) {
                    val end = minOf(start + pagesPerFile, total)
                    val name = "${baseName}_${start + 1}-$end.pdf"
                    val target = dir.createFile("application/pdf", name) ?: error("Cannot create $name")
                    val sink = context.contentResolver.openOutputStream(target.uri, "wt") ?: error("Cannot write $name")
                    PDDocument().use { part ->
                        for (i in start until end) part.importPage(doc.getPage(i))
                        sink.use { part.save(it) }
                    }
                    written++
                }
            }
        }
        return written
    }

    private fun copy(context: Context, source: File, target: Uri) {
        val sink = context.contentResolver.openOutputStream(target, "wt") ?: error("Cannot write to $target")
        sink.use { out -> source.inputStream().use { it.copyTo(out) } }
    }
}
