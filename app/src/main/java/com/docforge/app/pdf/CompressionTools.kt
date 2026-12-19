package com.docforge.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.min
import kotlin.math.roundToInt

/** One ready-made compression profile. */
data class CompressionPreset(
    val key: String,
    val label: String,
    val description: String,
    val dpi: Int,
    val quality: Int
)

/**
 * Image-stream compression for PDFs. Only raster images inside page resources are touched:
 * each image is decoded to a Bitmap, downscaled when it is larger than the DPI target, and
 * re-encoded (JPEG for opaque images, PNG when the image carries a soft mask/alpha).
 * Text, vector graphics, fonts and the page structure stay untouched.
 */
object CompressionTools {

    val presets: List<CompressionPreset> = listOf(
        CompressionPreset("high", "High quality", "Keeps fine detail, moderate savings", 220, 88),
        CompressionPreset("balanced", "Balanced", "Good quality with a smaller file", 150, 72),
        CompressionPreset("small", "Small size", "Smallest file, lower image detail", 96, 50)
    )

    data class Result(
        val beforeBytes: Long,
        val afterBytes: Long,
        val imagesReencoded: Int,
        val unusedImagesRemoved: Int
    )

    fun compress(
        context: Context,
        source: Uri,
        output: Uri,
        dpi: Int,
        jpegQuality: Int
    ): Result {
        val before = PdfIo.sizeOf(context, source)
        val sourceCache = File(context.cacheDir, "compress_src_${System.nanoTime()}.pdf")
        try {
            val input = context.contentResolver.openInputStream(source) ?: error("Cannot open the PDF")
            input.use { src -> sourceCache.outputStream().use { dst -> src.copyTo(dst) } }

            var reencoded = 0
            var droppedUnused = 0
            var after = 0L
            PDDocument.load(sourceCache, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                val pageCount = doc.numberOfPages
                // Images shared between pages are processed only once.
                val processed = Collections.newSetFromMap(IdentityHashMap<COSNameKey, Boolean>())
                for (index in 0 until pageCount) {
                    val page = doc.pages.get(index)
                    val resources = page.resources ?: continue
                    val used = usedXObjects(page)
                    val shared = (0 until pageCount).any { other ->
                        other != index && runCatching {
                            doc.pages.get(other).resources?.cosObject === resources.cosObject
                        }.getOrDefault(false)
                    }
                    val imageNames = resources.xObjectNames.filter { name ->
                        runCatching { resources.getXObject(name) is PDImageXObject }.getOrDefault(false)
                    }

                    // Drop image XObjects that the page content stream never draws.
                    if (!shared) {
                        imageNames.filter { it !in used }.forEach { name ->
                            val dict = resources.cosObject.getDictionaryObject(COSName.XOBJECT) as? com.tom_roush.pdfbox.cos.COSDictionary
                            if (dict != null) {
                                dict.removeItem(name)
                                droppedUnused++
                            }
                        }
                    }

                    val targetWidth = (page.cropBox.width.coerceAtLeast(1f) / 72f * dpi.coerceIn(72, 300)).roundToInt()
                        .coerceAtLeast(16)
                    for (name in imageNames) {
                        val image = runCatching { resources.getXObject(name) as? PDImageXObject }.getOrNull() ?: continue
                        if (image.isStencil) continue
                        if (used.isNotEmpty() && name !in used) continue
                        val key = COSNameKey(image.cosObject as? com.tom_roush.pdfbox.cos.COSDictionary ?: continue)
                        if (!processed.add(key)) continue
                        val oldLength = runCatching { image.cosObject.getInt(COSName.LENGTH, 0) }.getOrDefault(0)
                        val bitmap = runCatching { image.image }.getOrNull() ?: continue
                        val replaced = reencode(doc, bitmap, targetWidth, jpegQuality, oldLength)
                        if (replaced != null) {
                            val dict = resources.cosObject.getDictionaryObject(COSName.XOBJECT) as? com.tom_roush.pdfbox.cos.COSDictionary
                            dict?.setItem(name, replaced.cosObject)
                            reencoded++
                        }
                    }
                }
                val temp = File(context.cacheDir, "compress_out_${System.nanoTime()}.pdf")
                try {
                    doc.save(temp)
                    after = temp.length()
                    val sink = context.contentResolver.openOutputStream(output, "wt") ?: error("Cannot write output")
                    sink.use { out -> temp.inputStream().use { it.copyTo(out) } }
                } finally {
                    temp.delete()
                }
            }
            return Result(before, after, reencoded, droppedUnused)
        } finally {
            sourceCache.delete()
        }
    }

    /**
     * Returns a new image XObject, or null when re-encoding would not help (the new stream is
     * not smaller than the old one and no downscaling happened).
     */
    private fun reencode(
        doc: PDDocument,
        bitmap: Bitmap,
        targetWidth: Int,
        quality: Int,
        oldLength: Int
    ): PDImageXObject? {
        val scale = min(1f, targetWidth.toFloat() / bitmap.width.coerceAtLeast(1))
        val newW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val newH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val downscaled = scale < 0.98f
        val scaled = if (downscaled) Bitmap.createScaledBitmap(bitmap, newW, newH, true) else bitmap
        // Keep transparency when the decoded bitmap has an alpha channel.
        val hasAlpha = scaled.hasAlpha()
        val bytes = ByteArrayOutputStream()
        if (hasAlpha) {
            scaled.compress(Bitmap.CompressFormat.PNG, 100, bytes)
        } else {
            scaled.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(30, 100), bytes)
        }
        if (scaled !== bitmap) scaled.recycle()
        val data = bytes.toByteArray()
        if (data.isEmpty()) return null
        if (!downscaled && oldLength > 0 && data.size >= oldLength) return null
        return runCatching { PDImageXObject.createFromByteArray(doc, data, "img") }.getOrNull()
    }

    /** Names of XObjects drawn by the page content stream (the operands of `Do`). */
    private fun usedXObjects(page: PDPage): Set<COSName> {
        val names = HashSet<COSName>()
        runCatching {
            val tokens = PDFStreamParser(page).tokens
            var pending: COSName? = null
            for (token in tokens) {
                when (token) {
                    is COSName -> pending = token
                    is Operator -> {
                        if (token.name == "Do" && pending != null) names.add(pending)
                        pending = null
                    }
                    else -> Unit
                }
            }
        }
        return names
    }

    /** Identity wrapper so image dictionaries are compared by reference, not by content. */
    private class COSNameKey(val dict: Any) {
        override fun equals(other: Any?): Boolean = other is COSNameKey && other.dict === dict
        override fun hashCode(): Int = System.identityHashCode(dict)
    }
}
