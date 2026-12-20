package com.docforge.app.annotations

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Undo and redo history that survives a restart.
 *
 * Each snapshot is one full annotation list. Undo stacks are stored as two JSON arrays
 * (undo, redo) in app-private storage, one file per document, capped at 50 snapshots. The PDF
 * is never touched.
 */
class AnnotationHistoryStore(context: Context) {

    private val appContext = context.applicationContext

    private val dir: File
        get() = File(appContext.filesDir, "history").apply { if (!exists()) mkdirs() }

    data class History(
        val undo: List<List<Annotation>> = emptyList(),
        val redo: List<List<Annotation>> = emptyList()
    )

    fun load(documentUri: String): History {
        val file = fileFor(documentUri)
        if (!file.exists()) return History()
        return runCatching {
            val root = JSONObject(file.readText())
            History(
                undo = decodeStack(root.optJSONArray("undo")),
                redo = decodeStack(root.optJSONArray("redo"))
            )
        }.getOrDefault(History())
    }

    fun save(documentUri: String, undo: List<List<Annotation>>, redo: List<List<Annotation>>) {
        runCatching {
            val root = JSONObject()
                .put("schemaVersion", 1)
                .put("undo", encodeStack(undo))
                .put("redo", encodeStack(redo))
            fileFor(documentUri).writeText(root.toString())
        }
    }

    fun clear(documentUri: String) {
        runCatching { fileFor(documentUri).delete() }
    }

    private fun encodeStack(stack: List<List<Annotation>>): JSONArray {
        val array = JSONArray()
        stack.takeLast(MAX_STEPS).forEach { snapshot ->
            val items = JSONArray()
            snapshot.forEach { items.put(it.toJson()) }
            array.put(items)
        }
        return array
    }

    private fun decodeStack(array: JSONArray?): List<List<Annotation>> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val items = array.optJSONArray(index) ?: return@mapNotNull null
            (0 until items.length()).mapNotNull { i -> Annotation.fromJson(items.optJSONObject(i)) }
        }
    }

    private fun fileFor(documentUri: String): File =
        File(dir, MessageDigest.getInstance("SHA-256").digest(documentUri.toByteArray()).joinToString("") { "%02x".format(it) } + ".json")

    private companion object {
        const val MAX_STEPS = 50
    }
}
