package com.docforge.app.data

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream

object DocumentIndexer {

    /** Returns the file's last-modified time if available, else 0. */
    fun lastModified(context: Context, uri: Uri): Long {
        return try {
            androidx.documentfile.provider.DocumentFile.fromSingleUri(context, uri)?.lastModified() ?: 0L
        } catch (e: Exception) {
            0L
        }
    }

    /** Indexes a document if its modification time changed since last index. */
    suspend fun index(context: Context, uri: Uri, name: String, folder: String = ""): IndexedDoc? =
        withContext(Dispatchers.IO) {
            val db = SearchIndex.get(context)
            val dao = db.dao()
            val snippetsDao = db.pageSnippets()
            val lm = lastModified(context, uri)
            val existing = dao.get(uri.toString())
            if (existing != null && existing.lastModified == lm && lm != 0L) {
                return@withContext existing
            }
            var doc: PDDocument? = null
            try {
                val input: InputStream = context.contentResolver.openInputStream(uri) ?: return@withContext null
                doc = PDDocument.load(input)
                val pages = doc.numberOfPages
                val sb = StringBuilder()
                for (i in 1..pages) {
                    val stripper = PDFTextStripper()
                    stripper.startPage = i
                    stripper.endPage = i
                    val pageText = runCatching { stripper.getText(doc) }.getOrDefault("")
                    sb.append(pageText).append('\n')
                    snippetsDao.upsert(PageSnippet(uri = uri.toString(), pageIndex = i - 1, text = pageText.take(1000)))
                }
                val fullText = sb.toString()
                val indexed = IndexedDoc(
                    uri = uri.toString(),
                    name = name,
                    folder = folder,
                    text = fullText.take(200_000),
                    lastModified = lm,
                    pageCount = pages,
                    indexedAt = System.currentTimeMillis()
                )
                snippetsDao.deleteForUri(uri.toString())
                for (i in 1..pages) {
                    // re-upsert already done above; ensure cleanup done before
                }
                dao.upsert(indexed)
                indexed
            } catch (e: Exception) {
                null
            } finally {
                try { doc?.close() } catch (e: Exception) { }
            }
        }

    suspend fun scanRecents(context: Context, recents: List<Pair<Uri, String>>) {
        for ((uri, name) in recents) {
            index(context, uri, name)
        }
    }
}