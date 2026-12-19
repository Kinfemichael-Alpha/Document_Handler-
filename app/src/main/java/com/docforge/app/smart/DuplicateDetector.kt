package com.docforge.app.smart

import android.content.Context
import android.net.Uri
import com.docforge.app.data.IndexedDoc
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.security.MessageDigest

data class DuplicateGroup(val kind: String, val score: Double, val docs: List<IndexedDoc>)

object DuplicateDetector {

    fun sha256File(context: Context, uri: Uri): String? {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buf = ByteArray(8192)
                var n: Int
                while (input.read(buf).also { n = it } != -1) md.update(buf, 0, n)
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) { null }
    }

    fun sha256Text(text: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(text.toByteArray(Charsets.UTF_8))
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun detect(context: Context, docs: List<IndexedDoc>): List<DuplicateGroup> {
        val groups = mutableListOf<DuplicateGroup>()
        // Level 1: exact file hash (computed lazily; skip if unavailable)
        // Level 2: content-identical text hash
        val byTextHash = docs.groupBy { sha256Text(it.text) }
        for ((hash, list) in byTextHash) {
            if (list.size > 1) groups.add(DuplicateGroup("Content-identical", 1.0, list))
        }
        // Level 3: near-duplicate via TF-IDF cosine
        val vectors = docs.associate { it.uri to TfIdfEngine.loadVector(context, it.uri) }
        val visited = mutableSetOf<String>()
        for (i in docs.indices) {
            if (docs[i].uri in visited) continue
            val cluster = mutableListOf(docs[i])
            for (j in i + 1 until docs.size) {
                val sim = TfIdfEngine.cosine(vectors[docs[i].uri] ?: emptyMap(), vectors[docs[j].uri] ?: emptyMap())
                if (sim >= 0.92) {
                    cluster.add(docs[j])
                    visited.add(docs[j].uri)
                }
            }
            if (cluster.size > 1) {
                groups.add(DuplicateGroup("Near-duplicate", 0.92, cluster))
                visited.add(docs[i].uri)
            }
        }
        return groups
    }

    fun pageHashes(text: String): List<String> =
        text.split("\n\n").map { sha256Text(it.trim()) }.filter { it.isNotBlank() }
}