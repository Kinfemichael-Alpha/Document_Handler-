package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument

/** One optional content group (PDF layer). */
data class LayerInfo(
    val index: Int,
    val name: String,
    val visible: Boolean
)

/**
 * Reads and writes PDF layers (Optional Content Groups, "OCG").
 *
 * Both directions work on the raw catalog entries: `OCProperties` holds the array `OCGs` with
 * one dictionary per layer (its `Name` is the layer name), and the default configuration `D`
 * lists the layers that start `ON` and `OFF`.
 *
 * Renaming writes the `Name` entry in place. Visibility writes the `ON`/`OFF` arrays. The
 * content streams and their `/OC` markers are never rewritten, so the layer content stays
 * exactly as the producer wrote it.
 */
object LayerTools {

    fun read(context: Context, uri: Uri): List<LayerInfo> {
        val doc = PdfIo.open(context, uri)
        try {
            return readFrom(doc)
        } finally {
            doc.close()
        }
    }

    fun readFrom(doc: PDDocument): List<LayerInfo> {
        val properties = properties(doc) ?: return emptyList()
        val groups = ocgs(properties) ?: return emptyList()
        val config = properties.getCOSDictionary(COSName.D)
        val on = config?.getCOSArray(COSName.ON)
        val off = config?.getCOSArray(COSName.OFF)
        return (0 until groups.size()).mapNotNull { index ->
            val group = groups.getObject(index) as? COSDictionary ?: return@mapNotNull null
            val name = group.getString(COSName.NAME, "Layer ${index + 1}")
            val visible = when {
                listed(off, group) -> false
                listed(on, group) -> true
                else -> true
            }
            LayerInfo(index, name, visible)
        }
    }

    /** Writes renamed layers and their default visibility into a copy of [uri]. */
    fun save(context: Context, uri: Uri, layers: List<LayerInfo>, output: Uri) {
        val doc = PdfIo.open(context, uri)
        try {
            applyTo(doc, layers)
            PdfIo.saveToUri(context, doc, output, "layers")
        } finally {
            doc.close()
        }
    }

    fun applyTo(doc: PDDocument, layers: List<LayerInfo>) {
        val properties = properties(doc) ?: error("This PDF has no layers.")
        val groups = ocgs(properties) ?: error("This PDF has no layers.")
        val config = properties.getCOSDictionary(COSName.D) ?: COSDictionary().also {
            properties.setItem(COSName.D, it)
        }
        val on = COSArray()
        val off = COSArray()
        layers.forEach { layer ->
            val group = groups.getObject(layer.index) as? COSDictionary ?: return@forEach
            if (layer.name.isNotBlank()) group.setString(COSName.NAME, layer.name.take(120))
            if (layer.visible) on.add(group) else off.add(group)
        }
        config.setItem(COSName.ON, on)
        config.setItem(COSName.OFF, off)
    }

    private fun properties(doc: PDDocument): COSDictionary? =
        doc.documentCatalog?.cosObject?.getCOSDictionary(COSName.OCPROPERTIES)

    private fun ocgs(properties: COSDictionary): COSArray? = properties.getCOSArray(COSName.OCGS)

    private fun listed(array: COSArray?, group: COSDictionary): Boolean {
        if (array == null) return false
        for (i in 0 until array.size()) {
            val entry: COSBase = array.getObject(i)
            if (entry === group) return true
            if (entry is COSDictionary && entry.getString(COSName.NAME) == group.getString(COSName.NAME)) return true
        }
        return false
    }
}
