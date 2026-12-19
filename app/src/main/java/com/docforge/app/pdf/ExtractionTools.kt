package com.docforge.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringWriter

/** One image found in a PDF, already decoded to a PNG byte array. */
data class ExtractedImage(
    val pageIndex: Int,
    val name: String,
    val width: Int,
    val height: Int,
    val png: ByteArray,
    val fileExtension: String = "png"
) {
    val displayName: String get() = "${name}.$fileExtension"
    val sizeLabel: String get() = "${width} × ${height}"
}

/** Result of an image extraction pass: what was decoded and what the format did not allow. */
data class ImageExtraction(
    val images: List<ExtractedImage>,
    val skipped: Int,
    val note: String
)

/** Text output formats for the layout-preserving text extraction. */
enum class TextOutputFormat(val key: String, val label: String, val extension: String, val mime: String) {
    TEXT("txt", "Plain text", "txt", "text/plain"),
    MARKDOWN("md", "Markdown", "md", "text/markdown"),
    HTML("html", "HTML", "html", "text/html")
}

/** One embedded font descriptor. */
data class FontInfo(
    val name: String,
    val subtype: String,
    val embedded: Boolean,
    val pageIndex: Int
)

/** One embedded file attachment. */
data class AttachmentInfo(
    val name: String,
    val sizeBytes: Long,
    val mimeType: String
)

/**
 * Read-only extraction tools: images, text with layout, fonts and attachments.
 *
 * Everything runs in PdfBox on the device. Nothing is uploaded and the source PDF is opened
 * read-only from the Uri the user picked.
 */
object ExtractionTools {

    // ---------------------------------------------------------------- images

    /**
     * Decodes every image XObject of every page. Images whose codec is not bundled (JBIG2 in some
     * builds, exotic JPX colour spaces) are counted in [ImageExtraction.skipped] instead of
     * silently producing a black box.
     */
    fun images(context: Context, uri: Uri): ImageExtraction {
        val doc = PdfIo.open(context, uri)
        try {
            val out = ArrayList<ExtractedImage>()
            var skipped = 0
            var unsupportedCodec = 0
            for (pageIndex in 0 until doc.numberOfPages) {
                val page = doc.getPage(pageIndex)
                val resources = page.resources ?: continue
                val names = resources.xObjectNames.toList()
                names.forEachIndexed { index, cosName ->
                    val xObject = runCatching { resources.getXObject(cosName) }.getOrNull()
                    if (xObject !is PDImageXObject) return@forEachIndexed
                    if (!xObject.isStencil) {
                        val bitmap = runCatching { xObject.image }.getOrNull()
                        if (bitmap == null) {
                            skipped++
                            unsupportedCodec++
                        } else {
                            val bytes = bitmap.toPng()
                            out += ExtractedImage(
                                pageIndex = pageIndex,
                                name = "p${pageIndex + 1}_img${index + 1}",
                                width = bitmap.width,
                                height = bitmap.height,
                                png = bytes
                            )
                        }
                    }
                }
            }
            val note = when {
                out.isEmpty() && unsupportedCodec == 0 -> "No embedded images were found in this PDF."
                unsupportedCodec > 0 -> "$unsupportedCodec image(s) use a format this build cannot decode (for example JBIG2). They were skipped."
                else -> "${out.size} image(s) found."
            }
            return ImageExtraction(out, skipped, note)
        } finally {
            doc.close()
        }
    }

    /** Writes the chosen images into a folder the user picked. Returns the number written. */
    fun saveImages(context: Context, images: List<ExtractedImage>, folder: Uri): Int {
        val dir = DocumentFile.fromTreeUri(context, folder) ?: error("Invalid folder")
        var written = 0
        images.forEach { image ->
            val target = dir.createFile("image/png", image.displayName) ?: return@forEach
            val sink = context.contentResolver.openOutputStream(target.uri, "wt") ?: return@forEach
            sink.use { it.write(image.png) }
            written++
        }
        return written
    }

    /** Writes one image to a single document Uri (CreateDocument). */
    fun saveImage(context: Context, image: ExtractedImage, target: Uri) {
        val sink = context.contentResolver.openOutputStream(target, "wt") ?: error("Cannot write output")
        sink.use { it.write(image.png) }
    }

    // ---------------------------------------------------------------- text

    /**
     * Layout-preserving text extraction. `sortByPosition` keeps reading order, and
     * `addMoreFormatting` keeps paragraph gaps; both together keep columns and tabs readable.
     */
    fun text(context: Context, uri: Uri, format: TextOutputFormat): String {
        val doc = PdfIo.open(context, uri)
        try {
            val pages = ArrayList<String>(doc.numberOfPages)
            for (index in 0 until doc.numberOfPages) {
                val stripper = PDFTextStripper().apply {
                    startPage = index + 1
                    endPage = index + 1
                    sortByPosition = true
                    addMoreFormatting = true
                    lineSeparator = "\n"
                }
                val writer = StringWriter()
                stripper.writeText(doc, writer)
                pages += writer.toString().replace("\r\n", "\n")
            }
            return when (format) {
                TextOutputFormat.TEXT -> pages.mapIndexed { i, page -> "--- Page ${i + 1} ---\n$page" }
                    .joinToString("\n\n")
                TextOutputFormat.MARKDOWN -> pages.mapIndexed { i, p ->
                    val body = p.lines().joinToString("\n") { line ->
                        // Keep indentation as a Markdown code block so columns survive.
                        if (line.startsWith("    ") || line.startsWith("\t")) "    $line" else line
                    }
                    "## Page ${i + 1}\n\n$body"
                }.joinToString("\n\n")
                TextOutputFormat.HTML -> buildString {
                    append("<!DOCTYPE html>\n<html><head><meta charset=\"utf-8\">")
                    append("<title>Extracted text</title>")
                    append("<style>body{font-family:sans-serif;max-width:52em;margin:2em auto;}")
                    append("pre{white-space:pre-wrap;border-bottom:1px solid #ddd;padding-bottom:1em;}")
                    append("h2{font-size:1em;color:#666;}</style></head><body>\n")
                    pages.forEachIndexed { i, page ->
                        append("<h2>Page ${i + 1}</h2><pre>")
                        append(escapeHtml(page))
                        append("</pre>\n")
                    }
                    append("</body></html>\n")
                }
            }
        } finally {
            doc.close()
        }
    }

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    // ---------------------------------------------------------------- fonts

    fun fonts(context: Context, uri: Uri): List<FontInfo> {
        val doc = PdfIo.open(context, uri)
        try {
            val out = ArrayList<FontInfo>()
            val seen = HashSet<String>()
            for (pageIndex in 0 until doc.numberOfPages) {
                val resources = doc.getPage(pageIndex).resources ?: continue
                resources.fontNames.toList().forEach { name ->
                    val font: PDFont = runCatching { resources.getFont(name) }.getOrNull() ?: return@forEach
                    val key = "${font.name}|${font.javaClass.simpleName}|$pageIndex"
                    if (seen.add(key)) {
                        out += FontInfo(
                            name = runCatching { font.name }.getOrDefault(name.name),
                            subtype = font.javaClass.simpleName.removePrefix("PD").removeSuffix("Font"),
                            embedded = font.isEmbedded,
                            pageIndex = pageIndex
                        )
                    }
                }
            }
            return out
        } finally {
            doc.close()
        }
    }

    /** Font file bytes for one embedded font, or null when it is not embedded. */
    fun fontFile(context: Context, uri: Uri, fontName: String): Pair<ByteArray, String>? {
        val doc = PdfIo.open(context, uri)
        try {
            for (pageIndex in 0 until doc.numberOfPages) {
                val resources = doc.getPage(pageIndex).resources ?: continue
                resources.fontNames.toList().forEach { name ->
                    val font = runCatching { resources.getFont(name) }.getOrNull() ?: return@forEach
                    val resolved = runCatching { font.name }.getOrNull() ?: name.name
                    if (resolved != fontName) return@forEach
                    if (!font.isEmbedded) return null
                    val descriptor = runCatching { font.fontDescriptor }.getOrNull() ?: return null
                    val stream = runCatching { descriptor.getFontFile2() }.getOrNull()
                        ?: runCatching { descriptor.getFontFile3() }.getOrNull()
                        ?: runCatching { descriptor.getFontFile() }.getOrNull()
                        ?: return null
                    val bytes = runCatching { stream.toByteArray() }.getOrNull() ?: return null
                    val subtype = runCatching {
                        stream.cosObject.getNameAsString(COSName.SUBTYPE)
                    }.getOrNull()
                    val extension = if (subtype.equals("OpenType", ignoreCase = true)) "otf" else "ttf"
                    return bytes to extension
                }
            }
            return null
        } finally {
            doc.close()
        }
    }

    // ---------------------------------------------------------------- attachments

    fun attachments(context: Context, uri: Uri): List<AttachmentInfo> {
        val doc = PdfIo.open(context, uri)
        try {
            val names = readAttachmentSpecs(doc) ?: return emptyList()
            return names.map { (name, spec) ->
                val embedded = runCatching { spec.embeddedFile }.getOrNull()
                val dict = runCatching { embedded?.cosObject }.getOrNull()
                val size = runCatching { dict?.getInt(COSName.LENGTH)?.toLong() ?: 0L }.getOrDefault(0L)
                val mime = runCatching { dict?.getNameAsString(COSName.SUBTYPE) }
                    .getOrNull()
                    ?: "application/octet-stream"
                AttachmentInfo(name, size, mime)
            }
        } finally {
            doc.close()
        }
    }

    /** Extracts every attachment into the folder the user picked. Returns the count written. */
    fun saveAttachments(context: Context, uri: Uri, names: Set<String>?, folder: Uri): Int {
        val doc = PdfIo.open(context, uri)
        try {
            val specs = readAttachmentSpecs(doc) ?: return 0
            val dir = DocumentFile.fromTreeUri(context, folder) ?: error("Invalid folder")
            var written = 0
            specs.forEach { (name, spec) ->
                if (names != null && name !in names) return@forEach
                val embedded = runCatching { spec.embeddedFile }.getOrNull() ?: return@forEach
                val bytes = runCatching { embedded.toByteArray() }.getOrNull() ?: return@forEach
                val mime = runCatching { embedded.cosObject.getNameAsString(COSName.SUBTYPE) }
                    .getOrNull() ?: "application/octet-stream"
                val target = dir.createFile(mime, name) ?: return@forEach
                context.contentResolver.openOutputStream(target.uri, "wt")?.use { it.write(bytes) }
                written++
            }
            return written
        } finally {
            doc.close()
        }
    }

    private fun readAttachmentSpecs(
        doc: PDDocument
    ): List<Pair<String, com.tom_roush.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification>>? {
        val catalog = doc.documentCatalog ?: return null
        val names = catalog.names ?: return null
        val embedded = names.embeddedFiles ?: return null
        val map = runCatching { embedded.names }.getOrNull() ?: return null
        return map.entries.map { it.key to it.value }
    }

    // ---------------------------------------------------------------- helpers

    private fun Bitmap.toPng(): ByteArray {
        val stream = ByteArrayOutputStream()
        compress(Bitmap.CompressFormat.PNG, 100, stream)
        return stream.toByteArray()
    }

    /** Writes bytes to a user-chosen destination Uri. */
    fun writeBytes(context: Context, target: Uri, bytes: ByteArray) {
        val sink = context.contentResolver.openOutputStream(target, "wt") ?: error("Cannot write output")
        sink.use { it.write(bytes) }
    }

    /** True when the document allows text extraction (some PDFs forbid it). */
    fun canExtractText(context: Context, uri: Uri): Boolean {
        val doc = PdfIo.open(context, uri)
        return try {
            doc.currentAccessPermission?.canExtractContent() ?: true
        } catch (_: Exception) {
            true
        } finally {
            doc.close()
        }
    }

    /** Reads the plain text of the whole document without layout preservation (for detection). */
    fun plainText(context: Context, uri: Uri): List<String> {
        val doc = PdfIo.open(context, uri)
        try {
            val stripper = PDFTextStripper().apply { sortByPosition = true }
            return (0 until doc.numberOfPages).map { index ->
                stripper.startPage = index + 1
                stripper.endPage = index + 1
                val writer = StringWriter()
                stripper.writeText(doc, writer)
                writer.toString()
            }
        } finally {
            doc.close()
        }
    }

    /** Temporary file helper used by the callers that need a local copy of a document. */
    fun cacheCopy(context: Context, uri: Uri): File {
        val file = File(context.cacheDir, "extract_${System.nanoTime()}.pdf")
        val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open the PDF")
        input.use { src -> file.outputStream().use { dst -> src.copyTo(dst) } }
        return file
    }
}
