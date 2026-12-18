package com.docforge.app.annotations

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * Sidecar storage for annotations. Each document URI maps to one JSON file in app-private
 * storage: files/annotations/<sha256(uri)>.json. The original PDF is never touched.
 */
class AnnotationStore(private val context: Context) {

    private val dir: File
        get() = File(context.filesDir, "annotations").apply { if (!exists()) mkdirs() }

    fun fileFor(documentUri: String): File = File(dir, hash(documentUri) + ".json")

    fun exists(documentUri: String): Boolean = fileFor(documentUri).let { it.exists() && it.length() > 0 }

    fun load(documentUri: String): List<Annotation> {
        val file = fileFor(documentUri)
        if (!file.exists()) return emptyList()
        val raw = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        return AnnotationCodec.decode(raw)?.annotations ?: emptyList()
    }

    fun save(documentUri: String, annotations: List<Annotation>) {
        val file = fileFor(documentUri)
        val json = AnnotationCodec.encode(documentUri, annotations)
        runCatching { file.writeText(json) }
    }

    /** Serialized sidecar JSON for "Export clean". */
    fun exportJson(documentUri: String, annotations: List<Annotation>): String =
        AnnotationCodec.encode(documentUri, annotations)

    private fun hash(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
