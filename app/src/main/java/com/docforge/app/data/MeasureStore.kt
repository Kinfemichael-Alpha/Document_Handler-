package com.docforge.app.data

import android.content.Context
import com.docforge.app.annotations.Calibration
import com.docforge.app.annotations.MeasureUnit
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Per-document measurement settings: the calibration scale and the unit the user picked.
 *
 * Stored in app-private storage as one JSON file per document URI, next to the annotation
 * sidecars. The PDF is never touched, and a missing file simply means "no calibration yet".
 */
class MeasureStore(context: Context) {

    private val appContext = context.applicationContext

    private val dir: File
        get() = File(appContext.filesDir, "measure").apply { if (!exists()) mkdirs() }

    private fun fileFor(documentUri: String): File = File(dir, hash(documentUri) + ".json")

    fun load(documentUri: String): Calibration {
        val file = fileFor(documentUri)
        if (!file.exists()) return Calibration()
        return runCatching {
            val o = JSONObject(file.readText())
            Calibration(
                unitsPerPoint = o.optDouble("unitsPerPoint", 1.0).toFloat(),
                unit = MeasureUnit.fromKey(o.optString("unit", MeasureUnit.POINTS.key))
            )
        }.getOrDefault(Calibration())
    }

    fun save(documentUri: String, calibration: Calibration) {
        runCatching {
            val json = JSONObject()
                .put("unitsPerPoint", calibration.unitsPerPoint.toDouble())
                .put("unit", calibration.unit.key)
            fileFor(documentUri).writeText(json.toString())
        }
    }

    fun clear(documentUri: String) {
        runCatching { fileFor(documentUri).delete() }
    }

    private fun hash(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
