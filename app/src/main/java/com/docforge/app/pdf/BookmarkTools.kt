package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitWidthDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/** One bookmark (outline entry). Nesting is a plain tree, matching the PDF outline. */
data class BookmarkNode(
    val title: String,
    val pageIndex: Int,
    val children: List<BookmarkNode> = emptyList()
)

/** One auto-detected table of contents entry. */
data class TocEntry(val title: String, val pageIndex: Int, val level: Int)

/**
 * Reads and writes the PDF outline (bookmarks).
 *
 * Reading walks the outline tree in document order. Writing rebuilds the outline from a
 * [BookmarkNode] tree: every node becomes a [PDOutlineItem] with a fit-width destination on its
 * page, and children are added below their parent.
 */
object BookmarkTools {

    // ---------------------------------------------------------------- read

    fun read(context: Context, uri: Uri): List<BookmarkNode> {
        val doc = PdfIo.open(context, uri)
        try {
            return readFrom(doc)
        } finally {
            doc.close()
        }
    }

    fun readFrom(doc: PDDocument): List<BookmarkNode> {
        val outline = doc.documentCatalog?.documentOutline ?: return emptyList()
        val first = runCatching { outline.firstChild }.getOrNull() ?: return emptyList()
        return readSiblings(first, doc)
    }

    private fun readSiblings(first: PDOutlineItem, doc: PDDocument): List<BookmarkNode> {
        val out = ArrayList<BookmarkNode>()
        var current: PDOutlineItem? = first
        var guard = 0
        while (current != null && guard++ < MAX_BOOKMARKS) {
            val item = current
            val pageIndex: Int = runCatching {
                val destination = item.destination
                if (destination is com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination) {
                    destination.page?.let { page -> doc.pages.indexOf(page) } ?: 0
                } else {
                    0
                }
            }.getOrDefault(0).coerceAtLeast(0)
            out += BookmarkNode(
                title = runCatching { item.title }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Untitled",
                pageIndex = pageIndex,
                children = runCatching { item.firstChild }.getOrNull()
                    ?.let { readSiblings(it, doc) } ?: emptyList()
            )
            current = runCatching { item.nextSibling }.getOrNull()
        }
        return out
    }

    // ---------------------------------------------------------------- write

    fun writeTo(doc: PDDocument, nodes: List<BookmarkNode>) {
        val pageCount = doc.numberOfPages
        val outline = PDDocumentOutline()
        addSiblings(doc, outline, nodes, 0, pageCount)
        doc.documentCatalog?.setDocumentOutline(outline)
    }

    /** Adds [nodes] below [outline] (and below their parents), skipping anything past the depth cap. */
    private fun addSiblings(
        doc: PDDocument,
        outline: com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode,
        nodes: List<BookmarkNode>,
        depth: Int,
        pageCount: Int
    ) {
        if (depth > MAX_DEPTH) return
        nodes.forEach { node ->
            val item = PDOutlineItem()
            item.title = node.title.take(200).ifBlank { "Untitled" }
            val page = node.pageIndex.coerceIn(0, maxOf(pageCount - 1, 0))
            if (pageCount > 0) {
                item.destination = PDPageFitWidthDestination().apply { this.page = doc.getPage(page) }
            }
            outline.addLast(item)
            if (node.children.isNotEmpty()) addSiblings(doc, item, node.children, depth + 1, pageCount)
        }
    }

    /** Writes a copy of [uri] with the new outline to [output]. */
    fun saveWithBookmarks(context: Context, uri: Uri, nodes: List<BookmarkNode>, output: Uri) {
        val doc = PdfIo.open(context, uri)
        try {
            writeTo(doc, nodes)
            PdfIo.saveToUri(context, doc, output, "bookmarks")
        } finally {
            doc.close()
        }
    }

    // ---------------------------------------------------------------- split

    /**
     * Splits a PDF at bookmark boundaries. [topLevelOnly] keeps the nesting rules of the outline
     * tool: only first-level bookmarks start a new file.
     */
    fun splitByBookmarks(
        context: Context,
        uri: Uri,
        folder: Uri,
        topLevelOnly: Boolean,
        baseName: String
    ): List<String> {
        val doc = PdfIo.open(context, uri)
        try {
            val all = readFrom(doc)
            val flat = flatten(all, topLevelOnly)
            if (flat.isEmpty()) error("This PDF has no bookmarks.")
            val starts = flat.map { it.second.coerceIn(0, doc.numberOfPages - 1) }.distinct().sorted()
            val dir = DocumentFile.fromTreeUri(context, folder) ?: error("Invalid folder")
            val written = ArrayList<String>()
            starts.forEachIndexed { index, start ->
                val end = if (index + 1 < starts.size) starts[index + 1] - 1 else doc.numberOfPages - 1
                if (end < start) return@forEachIndexed
                val title = flat.first { it.second == start }.first
                val name = "${sanitize(title)}_p${start + 1}-${end + 1}.pdf"
                val target = dir.createFile("application/pdf", name) ?: return@forEachIndexed
                PDDocument().use { part ->
                    for (i in start..end) part.importPage(doc.getPage(i))
                    val sink = context.contentResolver.openOutputStream(target.uri, "wt")
                        ?: error("Cannot write $name")
                    sink.use { part.save(it) }
                }
                written += name
            }
            return written
        } finally {
            doc.close()
        }
    }

    private fun flatten(nodes: List<BookmarkNode>, topLevelOnly: Boolean, depth: Int = 0): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        nodes.forEach { node ->
            out += node.title to node.pageIndex
            if (!topLevelOnly) out += flatten(node.children, false, depth + 1)
        }
        return out
    }

    private fun sanitize(name: String): String {
        val cleaned = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(60)
        return cleaned.ifBlank { "section" }
    }

    private const val MAX_BOOKMARKS = 5000
    private const val MAX_DEPTH = 12
}

/**
 * Auto table of contents: finds heading-looking lines, builds [TocEntry]s and can write them as
 * bookmarks, with an optional generated TOC page at the front.
 *
 * Detection uses three signals that offline PdfBox gives for free: a larger font than the body
 * text, a bold font, and a numbering pattern ("1.", "2.3", "Chapter 4").
 */
object AutoToc {

    private val NUMBERED = Regex("^(\\d+(\\.\\d+){0,4})\\.?\\s+\\S")
    private val NAMED = Regex("^(chapter|section|part|appendix|introduction|conclusion|summary)\\b", RegexOption.IGNORE_CASE)

    /** Detects the headings of a document, in reading order. */
    fun detect(context: Context, uri: Uri): List<TocEntry> {
        val doc = PdfIo.open(context, uri)
        try {
            val collector = LineCollector()
            collector.startPage = 1
            collector.endPage = doc.numberOfPages
            collector.sortByPosition = true
            runCatching { collector.getText(doc) }
            val lines = collector.lines
            if (lines.isEmpty()) return emptyList()
            val bodySize = median(lines.map { it.size })
            if (bodySize <= 0f) return emptyList()
            return lines.mapNotNull { line -> classify(line, bodySize) }
                .sortedWith(compareBy({ it.pageIndex }, { it.order }))
                .map { TocEntry(it.title, it.pageIndex, it.level) }
        } finally {
            doc.close()
        }
    }

    private data class Candidate(val title: String, val pageIndex: Int, val level: Int, val order: Int)

    private fun classify(line: CollectedLine, bodySize: Float): Candidate? {
        val text = line.text.trim()
        if (text.length < 3 || text.length > 90) return null
        if (text.count { it.isDigit() } > text.length / 2) return null
        val numbered = NUMBERED.find(text)
        val named = NAMED.containsMatchIn(text)
        val bigger = line.size >= bodySize * 1.12f
        val boldHeading = line.bold && line.size >= bodySize * 0.98f
        if (!(numbered != null || named || bigger || boldHeading)) return null
        val level = when {
            numbered != null -> minOf(numbered.groupValues[1].count { it == '.' } + 1, 4)
            named -> 1
            line.size >= bodySize * 1.45f -> 1
            else -> 2
        }
        return Candidate(text, line.pageIndex, level, line.order)
    }

    private fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    /** Writes a copy with the bookmarks, and optionally a generated TOC page at the front. */
    fun apply(
        context: Context,
        uri: Uri,
        entries: List<TocEntry>,
        prependTocPage: Boolean,
        title: String,
        output: Uri
    ) {
        if (entries.isEmpty()) error("No headings were detected.")
        val nodes = buildTree(entries)
        val source = PdfIo.open(context, uri)
        try {
            val pageOffset = if (prependTocPage) 1 else 0
            val nodesWithOffset = shift(nodes, pageOffset)
            if (!prependTocPage) {
                BookmarkTools.writeTo(source, nodesWithOffset)
                PdfIo.saveToUri(context, source, output, "toc")
                return
            }
            val tocDoc = PDDocument()
            try {
                val page = PDPage(PDRectangle.LETTER)
                tocDoc.addPage(page)
                PDPageContentStream(tocDoc, page).use { cs ->
                    val top = page.mediaBox.height - 72f
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 20f)
                    cs.newLineAtOffset(56f, top)
                    cs.showText("Contents")
                    cs.endText()
                    var y = top - 28f
                    entries.take(MAX_TOC_LINES).forEach { entry ->
                        val indent = "    ".repeat((entry.level - 1).coerceIn(0, 3))
                        val label = (indent + entry.title).take(80)
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 11f)
                        cs.newLineAtOffset(56f, y)
                        cs.showText(label)
                        cs.endText()
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 9f)
                        cs.newLineAtOffset(492f, y)
                        cs.showText("${entry.pageIndex + 2}")
                        cs.endText()
                        y -= 15f
                    }
                }
                val temp = File(context.cacheDir, "toc_${System.nanoTime()}.pdf")
                tocDoc.save(temp)
                val merged = File(context.cacheDir, "tocmerged_${System.nanoTime()}.pdf")
                try {
                    val merger = PDFMergerUtility()
                    merger.addSource(temp)
                    val original = File(context.cacheDir, "tocsrc_${System.nanoTime()}.pdf")
                    source.save(original)
                    try {
                        merger.addSource(original)
                        merger.destinationFileName = merged.absolutePath
                        merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
                        PDDocument.load(merged).use { result ->
                            BookmarkTools.writeTo(result, nodesWithOffset)
                            PdfIo.saveToUri(context, result, output, "toc")
                        }
                    } finally {
                        original.delete()
                    }
                } finally {
                    temp.delete()
                    merged.delete()
                }
            } finally {
                tocDoc.close()
            }
        } finally {
            source.close()
        }
    }

    private fun shift(nodes: List<BookmarkNode>, offset: Int): List<BookmarkNode> =
        nodes.map { it.copy(pageIndex = it.pageIndex + offset, children = shift(it.children, offset)) }

    private fun buildTree(entries: List<TocEntry>): List<BookmarkNode> {
        data class Builder(val entry: TocEntry, val children: MutableList<Builder> = mutableListOf())
        val roots = mutableListOf<Builder>()
        val stack = ArrayList<Builder>()
        entries.forEach { entry ->
            val builder = Builder(entry)
            while (stack.isNotEmpty() && stack.last().entry.level >= entry.level) stack.removeAt(stack.size - 1)
            if (stack.isEmpty()) roots += builder else stack.last().children += builder
            stack += builder
        }
        fun convert(list: List<Builder>): List<BookmarkNode> = list.map {
            BookmarkNode(it.entry.title, it.entry.pageIndex, convert(it.children))
        }
        return convert(roots)
    }

    private const val MAX_TOC_LINES = 60

    /** Collects text lines with their font size and weight for the heading detector. */
    private class LineCollector : PDFTextStripper() {
        data class Raw(val pageIndex: Int, val text: String, val size: Float, val bold: Boolean)

        private val raw = ArrayList<Raw>()
        val lines: List<CollectedLine> by lazy {
            raw.mapIndexed { index, r -> CollectedLine(r.pageIndex, r.text, r.size, r.bold, index) }
        }

        private val builder = StringBuilder()
        private var maxSize = 0f
        private var bold = false
        private var lastY = -1f
        private var pageIndex = 0

        override fun startPage(page: PDPage) {
            flush()
            pageIndex = currentPageNo - 1
            super.startPage(page)
        }

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            if (text.isBlank() || textPositions.isEmpty()) return
            val last = textPositions.last()
            if (builder.isNotEmpty() && abs(last.y - lastY) > max(2f, last.fontSizeInPt * 0.6f)) flush()
            builder.append(text)
            lastY = last.y
            maxSize = max(maxSize, last.fontSizeInPt)
            val fontName = runCatching { last.font.name }.getOrNull().orEmpty()
            if (fontName.contains("Bold", ignoreCase = true) || fontName.contains("Black", ignoreCase = true)) {
                bold = true
            }
        }

        override fun endPage(page: PDPage?) {
            flush()
            super.endPage(page)
        }

        private fun flush() {
            val text = builder.toString().trim()
            if (text.isNotEmpty()) raw += Raw(pageIndex, text, maxSize, bold)
            builder.setLength(0)
            maxSize = 0f
            bold = false
            lastY = -1f
        }
    }

    private data class CollectedLine(
        val pageIndex: Int,
        val text: String,
        val size: Float,
        val bold: Boolean,
        val order: Int
    )
}
