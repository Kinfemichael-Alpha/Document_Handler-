package com.docforge.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.text.Html
import androidx.documentfile.provider.DocumentFile
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringWriter
import java.util.zip.ZipFile
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Output paper size for the "to PDF" conversions. */
enum class PageSizeOption(val label: String) {
    A4("A4"),
    LETTER("US Letter");

    val rect: PDRectangle
        get() = if (this == A4) PDRectangle.A4 else PDRectangle.LETTER
}

/** Kinds of text blocks recovered from a PDF page. */
enum class ExtractedKind { HEADING, PARAGRAPH }

/** One structural block of extracted PDF text. */
data class ExtractedBlock(val kind: ExtractedKind, val text: String)

/** The extracted blocks of one page. */
data class ExtractedPage(val pageIndex: Int, val blocks: List<ExtractedBlock>)

/** What a PDF to image export writes. */
enum class ImageFormat(val label: String, val mime: String, val extension: String) {
    PNG("PNG", "image/png", "png"),
    JPEG("JPEG", "image/jpeg", "jpg")
}

/**
 * All offline format conversions of the Convert screen. Everything here is local: PdfBox for
 * reading and writing PDF, android.graphics.pdf.PdfRenderer for rendering pages, standard PDF
 * fonts for text output and java.util.zip for EPUB. Nothing needs a network connection.
 *
 * Not included on purpose: DOCX creation and DOCX to PDF. A correct DOCX writer needs a large
 * office-format library (Apache POI / docx4j) that also drags in many dependencies; it is kept
 * as a v4.1 item instead of shipping a half-working exporter.
 */
object ConversionTools {

    private const val MARGIN = 56f
    private const val MAX_IMAGE_SIDE = 2600

    // ------------------------------------------------------------ PDF to text formats

    /** Extracts the text of every page as one string, pages separated by a form feed. */
    fun pdfToPlainText(context: Context, source: Uri): String = extractText(context, source)

    /** Writes a .txt file with the text of all pages. Returns the page count. */
    fun exportPlainText(context: Context, source: Uri, output: Uri): Int {
        val text = extractText(context, source)
        writeBytes(context, output, text.toByteArray(Charsets.UTF_8))
        return text.count { it == '\u000C' } + 1
    }

    /** Writes a .html or .md file. Returns the page count. */
    fun exportMarkup(context: Context, source: Uri, output: Uri, markdown: Boolean, title: String): Int {
        val pages = extractStructure(context, source)
        val body = if (markdown) toMarkdown(pages) else toHtml(pages, title)
        writeBytes(context, output, body.toByteArray(Charsets.UTF_8))
        return pages.size
    }

    /**
     * Splits the PDF text into heading and paragraph blocks.
     *
     * The heuristic: a short line with few words and no sentence-ending punctuation becomes a
     * heading, and a paragraph ends at a line that ends a sentence or is clearly short. This is
     * a recovery aid, not a layout analysis, and it is documented as such in the Convert screen.
     */
    fun extractStructure(context: Context, source: Uri): List<ExtractedPage> {
        val input = context.contentResolver.openInputStream(source) ?: error("Cannot open the PDF")
        return input.use { stream ->
            PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                val pages = ArrayList<ExtractedPage>(doc.numberOfPages)
                val stripper = PDFTextStripper().apply { sortByPosition = true }
                for (index in 0 until doc.numberOfPages) {
                    stripper.startPage = index + 1
                    stripper.endPage = index + 1
                    val writer = StringWriter()
                    stripper.writeText(doc, writer)
                    pages += ExtractedPage(index, structureOf(writer.toString()))
                }
                pages
            }
        }
    }

    private fun structureOf(pageText: String): List<ExtractedBlock> {
        val lines = pageText.replace("\r\n", "\n").replace('\r', '\n')
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val blocks = ArrayList<ExtractedBlock>()
        val paragraph = StringBuilder()

        fun flush() {
            val text = paragraph.toString().trim()
            paragraph.setLength(0)
            if (text.isNotEmpty()) blocks += ExtractedBlock(ExtractedKind.PARAGRAPH, text)
        }

        lines.forEach { line ->
            val wordCount = line.split(Regex("\\s+")).count { it.isNotBlank() }
            val isHeading = line.length <= 70 && wordCount in 1..9 &&
                line.any { it.isLetter() } &&
                !line.endsWith(".") && !line.endsWith(",") && !line.endsWith(";") &&
                !line.endsWith(":") && !line.endsWith("!") && !line.endsWith("?")
            if (isHeading) {
                flush()
                blocks += ExtractedBlock(ExtractedKind.HEADING, line)
            } else {
                if (paragraph.isNotEmpty()) paragraph.append(' ')
                paragraph.append(line)
                val endsSentence = line.endsWith(".") || line.endsWith("!") || line.endsWith("?") ||
                    line.endsWith(":") || line.endsWith(";")
                if (endsSentence) flush()
            }
        }
        flush()
        return blocks
    }

    private fun toMarkdown(pages: List<ExtractedPage>): String {
        val out = StringBuilder()
        pages.forEach { page ->
            page.blocks.forEach { block ->
                when (block.kind) {
                    ExtractedKind.HEADING -> out.append("## ").append(block.text).append("\n\n")
                    ExtractedKind.PARAGRAPH -> out.append(block.text).append("\n\n")
                }
            }
        }
        return out.toString().trimEnd() + "\n"
    }

    private fun toHtml(pages: List<ExtractedPage>, title: String): String {
        val out = StringBuilder()
        out.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n")
        out.append("<title>").append(escapeHtml(title)).append("</title>\n")
        out.append("<style>body{font-family:serif;line-height:1.5;max-width:46em;margin:2em auto;padding:0 1em;}")
        out.append("h2{font-family:sans-serif;margin-top:1.6em;}</style>\n</head>\n<body>\n")
        pages.forEach { page ->
            out.append("<section data-page=\"").append(page.pageIndex + 1).append("\">\n")
            page.blocks.forEach { block ->
                when (block.kind) {
                    ExtractedKind.HEADING -> out.append("<h2>").append(escapeHtml(block.text)).append("</h2>\n")
                    ExtractedKind.PARAGRAPH -> out.append("<p>").append(escapeHtml(block.text)).append("</p>\n")
                }
            }
            out.append("</section>\n")
        }
        out.append("</body>\n</html>\n")
        return out.toString()
    }

    /** Reads the plain text of the document with PdfBox. */
    private fun extractText(context: Context, source: Uri): String {
        val input = context.contentResolver.openInputStream(source) ?: error("Cannot open the PDF")
        return input.use { stream ->
            PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                PDFTextStripper().apply { sortByPosition = true }.getText(doc)
            }
        }
    }

    // ------------------------------------------------------------ PDF to images

    /** Renders [pageIndices] at [dpi] into [folder] and returns the number of written files. */
    fun pdfToImages(
        context: Context,
        source: Uri,
        folder: Uri,
        pageIndices: List<Int>,
        dpi: Int,
        format: ImageFormat,
        quality: Int,
        baseName: String
    ): Int {
        if (pageIndices.isEmpty()) error("The page range does not match any page")
        val dir = DocumentFile.fromTreeUri(context, folder) ?: error("Invalid output folder")
        val pfd = context.contentResolver.openFileDescriptor(source, "r") ?: error("Cannot open the PDF")
        var written = 0
        try {
            PdfRenderer(pfd).use { renderer ->
                pageIndices.forEach { requested ->
                    val index = requested.coerceIn(0, renderer.pageCount - 1)
                    val page = renderer.openPage(index)
                    val bitmap: Bitmap
                    try {
                        val scale = min(dpi / 72f, MAX_IMAGE_SIDE.toFloat() / max(page.width, page.height).coerceAtLeast(1))
                        val width = (page.width * scale).roundToInt().coerceAtLeast(1)
                        val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                        bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    } finally {
                        page.close()
                    }
                    val name = "${baseName}_page_${index + 1}.${format.extension}"
                    val target = dir.createFile(format.mime, name) ?: error("Cannot create $name")
                    val sink = context.contentResolver.openOutputStream(target.uri, "wt") ?: error("Cannot write $name")
                    sink.use { out ->
                        if (format == ImageFormat.PNG) {
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        } else {
                            bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(30, 100), out)
                        }
                    }
                    bitmap.recycle()
                    written++
                }
            }
        } finally {
            pfd.close()
        }
        return written
    }

    // ------------------------------------------------------------ to PDF

    /** Puts each image on its own page of a new PDF and returns the page count. */
    fun imagesToPdf(context: Context, images: List<Uri>, pageSize: PageSizeOption, output: Uri): Int {
        if (images.isEmpty()) error("Pick at least one image")
        PDDocument().use { doc ->
            images.forEach { uri ->
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                if (options.outWidth <= 0 || options.outHeight <= 0) return@forEach
                var sample = 1
                while (max(options.outWidth, options.outHeight) / (sample * 2) >= MAX_IMAGE_SIDE) sample *= 2
                val bitmap = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: return@forEach
                try {
                    val page = PDPage(pageSize.rect)
                    doc.addPage(page)
                    val availableW = page.mediaBox.width - MARGIN
                    val availableH = page.mediaBox.height - MARGIN
                    val scale = min(availableW / bitmap.width, availableH / bitmap.height)
                    val drawW = bitmap.width * scale
                    val drawH = bitmap.height * scale
                    val x = (page.mediaBox.width - drawW) / 2f
                    val y = (page.mediaBox.height - drawH) / 2f
                    val image = if (bitmap.hasAlpha()) {
                        LosslessFactory.createFromImage(doc, bitmap)
                    } else {
                        JPEGFactory.createFromImage(doc, bitmap, 0.9f)
                    }
                    PDPageContentStream(doc, page).use { cs -> cs.drawImage(image, x, y, drawW, drawH) }
                } finally {
                    bitmap.recycle()
                }
            }
            if (doc.numberOfPages == 0) error("None of the picked images could be read")
            PdfIo.saveToUri(context, doc, output, "images")
            return doc.numberOfPages
        }
    }

    /** Writes a plain text file as a PDF. Paragraphs are separated by blank lines. */
    fun textToPdf(context: Context, text: String, pageSize: PageSizeOption, output: Uri): Int {
        val blocks = ArrayList<TextBlockSpec>()
        val paragraphs = text.replace("\r\n", "\n").replace('\r', '\n').split(Regex("\n\\s*\n"))
        paragraphs.forEach { raw ->
            val joined = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
            if (joined.isNotEmpty()) blocks += TextBlockSpec(listOf(TextRunSpec(joined)), spaceBefore = 6f)
        }
        if (blocks.isEmpty()) blocks += TextBlockSpec.paragraph(" ")
        PDDocument().use { doc ->
            TextPdfWriter.write(doc, blocks, pageSize.rect)
            PdfIo.saveToUri(context, doc, output, "text")
            return doc.numberOfPages
        }
    }

    /** Reads a .txt file (UTF-8 with a Latin-1 fallback) and writes it as a PDF. */
    fun textFileToPdf(context: Context, source: Uri, pageSize: PageSizeOption, output: Uri): Int {
        val bytes = context.contentResolver.openInputStream(source)?.use { it.readBytes() }
            ?: error("Cannot open the text file")
        val text = decodeText(bytes)
        return textToPdf(context, text, pageSize, output)
    }

    /** Converts Markdown to PDF. */
    fun markdownToPdf(context: Context, markdown: String, pageSize: PageSizeOption, output: Uri): Int {
        val blocks = MarkdownParser.parse(markdown)
        PDDocument().use { doc ->
            TextPdfWriter.write(doc, blocks.ifEmpty { listOf(TextBlockSpec.paragraph(" ")) }, pageSize.rect)
            PdfIo.saveToUri(context, doc, output, "markdown")
            return doc.numberOfPages
        }
    }

    /** Reads a Markdown file from a Uri with the same decoding rules as plain text. */
    fun markdownFileToPdf(context: Context, source: Uri, pageSize: PageSizeOption, output: Uri): Int {
        val bytes = context.contentResolver.openInputStream(source)?.use { it.readBytes() }
            ?: error("Cannot open the Markdown file")
        return markdownToPdf(context, decodeText(bytes), pageSize, output)
    }

    /** Text file decoding: UTF-8 first, Latin-1 when the bytes are not valid UTF-8. */
    fun decodeText(bytes: ByteArray): String {
        val utf8 = Charsets.UTF_8.newDecoder()
        return runCatching { utf8.decode(java.nio.ByteBuffer.wrap(bytes)).toString() }
            .getOrElse { String(bytes, Charsets.ISO_8859_1) }
    }

    // ------------------------------------------------------------ EPUB to text

    /**
     * Extracts the reading order text of an EPUB 2/3 file into a .txt output. EPUB is a ZIP
     * container: META-INF/container.xml points at the OPF package, the package lists the
     * XHTML chapters in spine order. Returns the number of chapters read.
     */
    fun epubToText(context: Context, source: Uri, output: Uri): Int {
        val temp = File(context.cacheDir, "epub_${System.nanoTime()}.epub")
        try {
            context.contentResolver.openInputStream(source)?.use { input ->
                temp.outputStream().use { out -> input.copyTo(out) }
            } ?: error("Cannot open the EPUB file")
            ZipFile(temp).use { zip ->
                val containerPath = "META-INF/container.xml"
                val containerEntry = zip.getEntry(containerPath) ?: error("This file is not an EPUB (no container.xml)")
                val containerXml = zip.getInputStream(containerEntry).use { it.readBytes().toString(Charsets.UTF_8) }
                val rootPath = parseContainer(containerXml) ?: error("The EPUB package path is missing")
                val baseDir = rootPath.substringBeforeLast('/', "")
                val opfEntry = zip.getEntry(rootPath) ?: error("The EPUB package file is missing")
                val opfXml = zip.getInputStream(opfEntry).use { it.readBytes().toString(Charsets.UTF_8) }
                val packageInfo = parsePackage(opfXml)
                if (packageInfo.spine.isEmpty()) error("The EPUB has no reading order")

                val text = StringBuilder()
                var chapters = 0
                packageInfo.spine.forEach { idRef ->
                    val href = packageInfo.manifest[idRef] ?: return@forEach
                    val path = joinPath(baseDir, href)
                    val entry = zip.getEntry(path) ?: zip.getEntry(path.substringAfterLast('/')) ?: return@forEach
                    val html = zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                    val plain = htmlToPlainText(html)
                    if (plain.isNotBlank()) {
                        text.append(plain.trim()).append("\n\n\n")
                        chapters++
                    }
                }
                if (chapters == 0) error("No readable chapters were found in this EPUB")
                writeBytes(context, output, text.toString().trimEnd().toByteArray(Charsets.UTF_8))
                return chapters
            }
        } finally {
            temp.delete()
        }
    }

    private data class EpubPackage(val manifest: Map<String, String>, val spine: List<String>)

    private fun parseContainer(xml: String): String? = runCatching {
        val parser = newParser(xml)
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "rootfile") {
                val path = parser.getAttributeValue(null, "full-path")
                if (!path.isNullOrBlank()) return path
            }
            parser.next()
        }
        null
    }.getOrNull()

    private fun parsePackage(xml: String): EpubPackage = runCatching {
        val parser = newParser(xml)
        val manifest = LinkedHashMap<String, String>()
        val spine = ArrayList<String>()
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "item" -> {
                        val id = parser.getAttributeValue(null, "id")
                        val href = parser.getAttributeValue(null, "href")
                        val mediaType = parser.getAttributeValue(null, "media-type").orEmpty()
                        if (id != null && href != null &&
                            (mediaType.contains("html") || href.endsWith(".html") || href.endsWith(".xhtml"))
                        ) {
                            manifest[id] = href
                        }
                    }
                    "itemref" -> parser.getAttributeValue(null, "idref")?.let { spine += it }
                }
            }
            parser.next()
        }
        EpubPackage(manifest, spine)
    }.getOrElse { EpubPackage(emptyMap(), emptyList()) }

    private fun newParser(xml: String): XmlPullParser = XmlPullParserFactory.newInstance().newPullParser().apply {
        setInput(xml.reader())
    }

    private fun joinPath(baseDir: String, href: String): String =
        if (baseDir.isEmpty()) href else "$baseDir/$href"

    /** Turns chapter XHTML into readable text with the Android HTML parser. */
    private fun htmlToPlainText(html: String): String {
        val body = html.substringAfter("<body", "").let { if (it.isEmpty()) html else "<body$it" }
        val plain = Html.fromHtml(body, Html.FROM_HTML_MODE_LEGACY).toString()
        return plain.replace("\r\n", "\n")
            .replace(Regex("[ \\t]+\\n"), "\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    // ------------------------------------------------------------ v6 conversions

    /** EPUB to PDF: extract chapters and render as a structured document. */
    suspend fun epubToPdf(context: Context, source: Uri, pageSize: PageSizeOption, output: Uri): Int {
        val temp = java.io.File(context.cacheDir, "epub_${System.nanoTime()}.epub")
        try {
            context.contentResolver.openInputStream(source)?.use { input -> temp.outputStream().use { out -> input.copyTo(out) } }
                ?: error("Cannot open the EPUB file")
            val blocks = ArrayList<TextBlockSpec>()
            var chapters = 0
            java.util.zip.ZipFile(temp).use { zip ->
                val containerXml = zip.getInputStream(zip.getEntry("META-INF/container.xml")).use { it.readBytes().toString(Charsets.UTF_8) }
                val rootPath = parseContainer(containerXml) ?: error("Missing package")
                val baseDir = rootPath.substringBeforeLast('/', "")
                val opfXml = zip.getInputStream(zip.getEntry(rootPath)).use { it.readBytes().toString(Charsets.UTF_8) }
                val info = parsePackage(opfXml)
                info.spine.forEach { idRef ->
                    val href = info.manifest[idRef] ?: return@forEach
                    val path = joinPath(baseDir, href)
                    val entry = zip.getEntry(path) ?: zip.getEntry(path.substringAfterLast('/')) ?: return@forEach
                    val html = zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                    val plain = htmlToPlainText(html)
                    if (plain.isNotBlank()) {
                        blocks += TextBlockSpec.heading(plain.lines().firstOrNull()?.take(80) ?: "Chapter")
                        blocks += TextBlockSpec.paragraph(plain)
                        chapters++
                    }
                }
            }
            if (blocks.isEmpty()) blocks += TextBlockSpec.paragraph(" ")
            PDDocument().use { doc ->
                TextPdfWriter.write(doc, blocks, pageSize.rect)
                PdfIo.saveToUri(context, doc, output, "epub")
                return doc.numberOfPages
            }
        } finally { temp.delete() }
    }

    /** SVG to PDF via the WebView print pipeline (inline SVG in HTML). */
    suspend fun svgToPdf(context: Context, source: Uri, output: Uri): Int {
        val svg = context.contentResolver.openInputStream(source)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("Cannot open SVG")
        val html = "<!DOCTYPE html><html><body style=\"margin:0\">$svg</body></html>"
        return HtmlPdf.convert(context, html, output)
    }

    /** Pretty-print JSON as a code-style PDF. */
    fun jsonToPdf(context: Context, json: String, pageSize: PageSizeOption, output: Uri): Int {
        val pretty = runCatching { org.json.JSONObject(json).toString(2) }.getOrElse { runCatching { org.json.JSONArray(json).toString(2) }.getOrDefault(json) }
        val blocks = pretty.lines().map { TextBlockSpec.code(it) }
        PDDocument().use { doc ->
            TextPdfWriter.write(doc, blocks.ifEmpty { listOf(TextBlockSpec.paragraph(" ")) }, pageSize.rect)
            PdfIo.saveToUri(context, doc, output, "json")
            return doc.numberOfPages
        }
    }

    /** Extract PDF structure to a JSON string. */
    fun pdfToJson(context: Context, source: Uri): String {
        val pages = extractStructure(context, source)
        val arr = org.json.JSONArray()
        pages.forEach { p ->
            val o = org.json.JSONObject()
            o.put("page", p.pageIndex + 1)
            val b = org.json.JSONArray()
            p.blocks.forEach { blk -> b.put(org.json.JSONObject().put("type", blk.kind.name.lowercase()).put("text", blk.text)) }
            o.put("blocks", b)
            arr.put(o)
        }
        return arr.toString(2)
    }

    /** Wrap each PDF page render as an SVG file (page image embedded as base64). */
    fun pdfToSvg(context: Context, source: Uri, folder: Uri, baseName: String): Int {
        val dir = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, folder) ?: error("Invalid folder")
        val pfd = context.contentResolver.openFileDescriptor(source, "r") ?: error("Cannot open PDF")
        var written = 0
        try {
            android.graphics.pdf.PdfRenderer(pfd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    val page = renderer.openPage(i)
                    val bmp = android.graphics.Bitmap.createBitmap(page.width, page.height, android.graphics.Bitmap.Config.ARGB_8888)
                    page.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    page.close()
                    val baos = java.io.ByteArrayOutputStream()
                    bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, baos)
                    bmp.recycle()
                    val b64 = android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP)
                    val svg = """<?xml version="1.0" encoding="UTF-8"?><svg xmlns="http://www.w3.org/2000/svg" width="${page.width}" height="${page.height}"><image href="data:image/png;base64,$b64" width="${page.width}" height="${page.height}"/></svg>"""
                    val f = dir.createFile("image/svg+xml", "${baseName}_page_${i + 1}.svg") ?: continue
                    context.contentResolver.openOutputStream(f.uri)?.use { it.write(svg.toByteArray()) }
                    written++
                }
            }
        } finally { pfd.close() }
        return written
    }

    // ------------------------------------------------------------ shared helpers

    fun writeBytes(context: Context, output: Uri, bytes: ByteArray) {
        val sink = context.contentResolver.openOutputStream(output, "wt") ?: error("Cannot write output")
        sink.use { it.write(bytes) }
    }

    /** Converts a PDF page range string to 0-based indices. Empty means all pages. */
    fun pageIndices(range: String, pageCount: Int): List<Int> {
        val trimmed = range.trim()
        if (trimmed.isEmpty()) return (0 until pageCount).toList()
        return WatermarkTools.parsePageRange(trimmed, pageCount)
    }

    private fun escapeHtml(text: String): String = buildString(text.length) {
        text.forEach { ch ->
            when (ch) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                else -> append(ch)
            }
        }
    }
}
