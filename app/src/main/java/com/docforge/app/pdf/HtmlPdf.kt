package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import android.print.PrintAttributes
import android.print.pdf.PrintedPdfDocument
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.max

/**
 * HTML to PDF with the native Android print engine: a WebView lays out the HTML and the result
 * is drawn onto the pages of a [PrintedPdfDocument], which is the same page model the print
 * pipeline uses (A4, 300 DPI). Everything is local; scripts and file access are disabled.
 *
 * Note on the print adapter: `PrintDocumentAdapter.LayoutResultCallback` and its write
 * counterpart have package-private constructors in the Android SDK, so an app cannot drive an
 * adapter directly. Drawing the laid-out WebView onto PrintedPdfDocument pages produces the same
 * document without leaving the public API.
 *
 * The WebView is never attached to a window; it is measured and laid out off-screen. A device
 * with a heavily modified WebView could refuse that, in which case the conversion reports a
 * clear error instead of saving a broken file.
 */
object HtmlPdf {

    private const val PAGE_DPI = 300

    /** Converts [html] to a PDF at [output]. Returns the page count. */
    suspend fun convert(context: Context, html: String, output: Uri): Int {
        val temp = File(context.cacheDir, "html_${System.nanoTime()}.pdf")
        try {
            val pages = withContext(Dispatchers.Main) { renderToFile(context, html, temp) }
            withContext(Dispatchers.IO) { PdfIo.saveTempToUri(context, temp, output) }
            return pages
        } finally {
            temp.delete()
        }
    }

    private suspend fun renderToFile(context: Context, html: String, target: File): Int =
        suspendCancellableCoroutine { cont ->
            val webView = WebView(context)
            var resumed = false

            fun finish(result: Result<Int>) {
                if (resumed) return
                resumed = true
                runCatching { webView.stopLoading() }
                runCatching { webView.destroy() }
                if (result.isSuccess) {
                    cont.resume(result.getOrThrow())
                } else {
                    cont.resumeWith(Result.failure(result.exceptionOrNull() ?: IllegalStateException("HTML rendering failed")))
                }
            }

            webView.settings.javaScriptEnabled = false
            webView.settings.loadsImagesAutomatically = true
            webView.settings.allowFileAccess = false
            webView.settings.allowContentAccess = false
            webView.setBackgroundColor(android.graphics.Color.WHITE)

            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    view.post {
                        val result = runCatching { drawToPdf(context, view, target) }
                        finish(result)
                    }
                }
            }

            cont.invokeOnCancellation { finish(Result.failure(IllegalStateException("Cancelled"))) }
            webView.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
        }

    /** Lays the WebView out at page width and copies its content into PDF pages. */
    private fun drawToPdf(context: Context, webView: WebView, target: File): Int {
        val attributes = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .setResolution(PrintAttributes.Resolution("docforge", "DocForge 300dpi", PAGE_DPI, PAGE_DPI))
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()
        val document = PrintedPdfDocument(context, attributes)
        try {
            val pageWidth = document.pageWidth
            val pageHeight = document.pageHeight
            if (pageWidth <= 0 || pageHeight <= 0) error("The print page size is not available")
            val margin = (pageWidth * 0.06f).toInt().coerceAtLeast(16)
            val contentWidth = pageWidth - margin * 2

            webView.measure(
                View.MeasureSpec.makeMeasureSpec(contentWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            webView.layout(0, 0, webView.measuredWidth, webView.measuredHeight)
            val contentHeight = max(webView.measuredHeight, webView.contentHeight).coerceAtLeast(1)
            if (contentWidth <= 0) error("The HTML page could not be laid out")

            val pageContentHeight = (pageHeight - margin * 2).coerceAtLeast(1)
            var top = 0
            var pages = 0
            while (top < contentHeight && pages < 200) {
                val page = document.startPage(pages)
                val canvas = page.canvas
                canvas.save()
                canvas.translate(margin.toFloat(), (margin - top).toFloat())
                webView.draw(canvas)
                canvas.restore()
                document.finishPage(page)
                pages++
                top += pageContentHeight
            }
            if (pages == 0) error("The HTML page produced no PDF pages")
            target.outputStream().use { document.writeTo(it) }
            return pages
        } finally {
            runCatching { document.close() }
        }
    }
}
