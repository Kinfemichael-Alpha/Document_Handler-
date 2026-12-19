package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File

/**
 * Merge with a user-chosen order, and optional page interleaving.
 *
 * Normal merge keeps whole documents in the order the user set. Interleave takes one page from
 * each document in turn (A1, B1, C1, A2, …), which is what "put the same page of both scans next
 * to each other" needs. Both paths import pages into a fresh document, so no source file is
 * modified.
 */
object MergeOrderTools {

    fun sourcePageCounts(context: Context, inputs: List<Uri>): List<Int> = inputs.map { uri ->
        runCatching {
            val doc = PdfIo.open(context, uri)
            try {
                doc.numberOfPages
            } finally {
                doc.close()
            }
        }.getOrDefault(0)
    }

    fun merge(context: Context, inputs: List<Uri>, output: Uri, interleave: Boolean) {
        if (inputs.size < 2) error("Pick at least two PDFs.")
        val docs = inputs.map { PdfIo.open(context, it) }
        try {
            PDDocument().use { result ->
                if (interleave) {
                    val max = docs.maxOf { it.numberOfPages }
                    for (page in 0 until max) {
                        docs.forEach { doc ->
                            if (page < doc.numberOfPages) result.importPage(doc.getPage(page))
                        }
                    }
                } else {
                    docs.forEach { doc ->
                        for (page in 0 until doc.numberOfPages) result.importPage(doc.getPage(page))
                    }
                }
                val temp = File(context.cacheDir, "mergeorder_${System.nanoTime()}.pdf")
                try {
                    result.save(temp)
                    PdfIo.saveTempToUri(context, temp, output)
                } finally {
                    temp.delete()
                }
            }
        } finally {
            docs.forEach { runCatching { it.close() } }
        }
    }
}
