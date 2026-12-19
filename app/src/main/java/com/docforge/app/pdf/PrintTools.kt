package com.docforge.app.pdf

import android.content.Context
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import java.io.File

object PrintTools {

    fun print(context: Context, uri: Uri, jobName: String = "DocForge") {
        val pm = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        pm.print(jobName, object : PrintDocumentAdapter() {
            private var pfd: ParcelFileDescriptor? = null
            private var renderer: PdfRenderer? = null
            override fun onLayout(oldAttributes: PrintAttributes?, newAttributes: PrintAttributes?, cancellationSignal: android.os.CancellationSignal?, callback: LayoutResultCallback?, extras: android.os.Bundle?) {
                try {
                    pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    renderer = PdfRenderer(pfd!!)
                    val info = PrintDocumentInfo.Builder(jobName).setPageCount(renderer!!.pageCount).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build()
                    callback?.onLayoutFinished(info, true)
                } catch (e: Exception) {
                    callback?.onLayoutFailed(e.message)
                }
            }
            override fun onWrite(pages: Array<out android.print.PageRange>?, destination: ParcelFileDescriptor?, cancellationSignal: android.os.CancellationSignal?, callback: WriteResultCallback?) {
                val r = renderer ?: return
                val out = PdfDocument()
                try {
                    for (i in 0 until r.pageCount) {
                        val src = r.openPage(i)
                        val bitmap = android.graphics.Bitmap.createBitmap(src.width, src.height, android.graphics.Bitmap.Config.ARGB_8888)
                        src.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val pageInfo = PdfDocument.PageInfo.Builder(src.width, src.height, i + 1).create()
                        val page = out.startPage(pageInfo)
                        page.canvas.drawBitmap(bitmap, 0f, 0f, null)
                        out.finishPage(page)
                        bitmap.recycle()
                        src.close()
                    }
                    out.writeTo(java.io.FileOutputStream(destination!!.fileDescriptor))
                    callback?.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                } finally {
                    out.close()
                }
            }
            override fun onFinish() {
                runCatching { renderer?.close() }
                runCatching { pfd?.close() }
            }
        }, null)
    }
}