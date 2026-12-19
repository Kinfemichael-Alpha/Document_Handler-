package com.docforge.app.ocr

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * Sidecar storage for OCR results: files/ocr/<sha256(document URI)>.json.
 *
 * The sidecar is separate from the annotation sidecar so OCR text can be rebuilt or deleted
 * without touching the user's annotations. The PDF itself is never modified by OCR unless the
 * user exports a searchable copy.
 */
class OcrStore(private val context: Context) {

    private val dir: File
        get() = File(context.filesDir, "ocr").apply { if (!exists()) mkdirs() }

    fun fileFor(documentUri: String): File = File(dir, hash(documentUri) + ".json")

    fun exists(documentUri: String): Boolean = fileFor(documentUri).let { it.exists() && it.length() > 0 }

    fun load(documentUri: String): OcrDocument? {
        val file = fileFor(documentUri)
        if (!file.exists()) return null
        val raw = runCatching { file.readText() }.getOrNull() ?: return null
        return OcrCodec.decode(raw)
    }

    /** Writes the sidecar atomically enough for app use: temp file first, then rename. */
    fun save(documentUri: String, document: OcrDocument) {
        val target = fileFor(documentUri)
        val temp = File(target.parentFile, target.name + ".tmp")
        runCatching {
            temp.writeText(OcrCodec.encode(document.copy(documentUri = documentUri)))
            if (target.exists()) target.delete()
            temp.renameTo(target)
        }
    }

    fun delete(documentUri: String) {
        runCatching { fileFor(documentUri).delete() }
    }

    private fun hash(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
