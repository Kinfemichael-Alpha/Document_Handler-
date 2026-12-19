package com.docforge.app.pdf

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.MultiFormatWriter
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject

object BarcodeTools {

    /** Render a code (QR or barcode) to a Bitmap. */
    fun generate(content: String, format: BarcodeFormat, size: Int = 256): Bitmap? {
        return try {
            val matrix: BitMatrix = MultiFormatWriter().encode(content, format, size, size)
            val w = matrix.width
            val h = matrix.height
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            for (y in 0 until h) for (x in 0 until w) {
                bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
            bmp
        } catch (e: Exception) { null }
    }

    /** Decode the first code found in a bitmap. */
    fun decode(bitmap: Bitmap): String? {
        return try {
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val binary = BinaryBitmap(HybridBinarizer(source))
            MultiFormatReader().decode(binary).text
        } catch (e: Exception) { null }
    }

    /** Stamp a code onto a PDF page at normalized (0..1) position/size. */
    fun stamp(
        doc: PDDocument,
        pageIndex: Int,
        bitmap: Bitmap,
        xNorm: Float,
        yNorm: Float,
        sizeNorm: Float
    ) {
        val page = doc.getPage(pageIndex)
        val media = page.mediaBox
        val pw = media.width
        val ph = media.height
        val s = sizeNorm * minOf(pw, ph)
        val x = xNorm * pw
        val y = ph - (yNorm * ph) - s
        val img = LosslessFactory.createFromImage(doc, bitmap)
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
            cs.drawImage(img, x, y, s, s)
        }
    }
}