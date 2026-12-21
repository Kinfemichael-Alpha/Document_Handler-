package com.docforge.app.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Everything the Tools grid and the Home quick actions can show.
 *
 * The key is what AppSettings stores (order and pins), so keys must stay stable. [route] is null
 * for the two tools that need a file picker first; the Tools screen handles them directly.
 */
data class ToolEntry(
    val key: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val route: String?
)

object ToolCatalog {

    val tools: List<ToolEntry> = listOf(
        ToolEntry("merge", "Merge PDFs", "Combine two or more files into one", Icons.Filled.Merge, null),
        ToolEntry("split", "Split PDF", "Save each page as its own file", Icons.Filled.ContentCut, null),
        ToolEntry("pages", "Page manager", "Rotate, reorder, duplicate, delete, insert and extract", Icons.Filled.Rotate90DegreesCw, Routes.PAGES),
        ToolEntry("compress", "Compress PDF", "Shrink images with presets or a custom DPI", Icons.Filled.Compress, Routes.COMPRESS),
        ToolEntry("watermark", "Watermark", "Text or image watermark with live preview", Icons.Filled.Image, Routes.WATERMARK),
        ToolEntry("metadata", "Metadata editor", "View, edit or scrub document info", Icons.Filled.DriveFileRenameOutline, Routes.METADATA),
        ToolEntry("encrypt", "Password protection", "Encrypt with a password or remove one", Icons.Filled.Lock, Routes.ENCRYPT),
        ToolEntry("redact", "Redaction", "Remove hidden text and images for good", Icons.Filled.Block, Routes.REDACT),
        ToolEntry("ocr", "OCR (searchable scans)", "Read scanned pages, correct text, save searchable PDF", Icons.AutoMirrored.Filled.TextSnippet, Routes.OCR),
        ToolEntry("scan", "Scan", "Capture pages, fix corners, enhance, save one PDF", Icons.Filled.DocumentScanner, Routes.SCAN),
        ToolEntry("convert", "Convert", "PDF to text, HTML, Markdown or images and back", Icons.Filled.SwapHoriz, Routes.CONVERT),
        ToolEntry("compare", "Compare PDFs", "Text and visual diff between two files", Icons.Filled.Difference, Routes.COMPARE),
        ToolEntry("batch", "Batch operations", "Apply one operation to many files at once", Icons.Filled.Layers, Routes.BATCH),
        ToolEntry("templates", "Templates", "Blank, lined, grid, notes, invoice and more", Icons.Filled.Dashboard, Routes.TEMPLATES),
        ToolEntry("read", "Read aloud", "Open a PDF and listen to it offline", Icons.AutoMirrored.Filled.MenuBook, null),
        ToolEntry("forms", "PDF forms", "Fill, create and flatten forms", Icons.Filled.Description, Routes.FORM_FILL),
        ToolEntry("formbuild", "Form builder", "Build a new fillable form", Icons.Filled.Description, Routes.FORM_BUILD),
        ToolEntry("digitalsig", "Digital signatures", "Sign and verify with X.509", Icons.Filled.Description, Routes.DIGITAL_SIG),
        ToolEntry("doceditor", "Document editor", "Create documents and export PDF", Icons.Filled.Description, Routes.DOC_EDITOR),
        ToolEntry("tables", "Tables", "Extract tables and CSV to PDF", Icons.Filled.Description, Routes.TABLES),
        ToolEntry("findreplace", "Find & replace", "Search and replace in PDFs", Icons.Filled.Description, Routes.FINDREPLACE),
        ToolEntry("library", "Library", "Search, tag, favorite, trash", Icons.Filled.Description, Routes.LIBRARY),
        ToolEntry("print", "Print", "Print via Android print framework", Icons.Filled.Description, Routes.PRINT),
        ToolEntry("security", "Security", "Biometric lock and secure delete", Icons.Filled.Description, Routes.SECURITY),
        ToolEntry("accessibility", "Accessibility", "High contrast, fonts, scales", Icons.Filled.Description, Routes.ACCESSIBILITY),
        ToolEntry("automation", "Automation", "Watch folders and scheduled tasks", Icons.Filled.Description, Routes.AUTOMATION),
        ToolEntry("barcode", "Barcode & QR", "Generate and scan codes", Icons.Filled.Description, Routes.BARCODE),
        // v8a
        ToolEntry("extract", "Extract", "Images, text, fonts and attachments", Icons.Filled.Image, Routes.EXTRACT),
        ToolEntry("bookmarks", "Bookmarks", "Edit the outline and build a TOC", Icons.AutoMirrored.Filled.MenuBook, Routes.BOOKMARKS),
        ToolEntry("layers", "PDF layers", "Show, hide and rename layers", Icons.Filled.Layers, Routes.LAYERS),
        ToolEntry("compare3", "Compare three", "Three documents side by side", Icons.Filled.Difference, Routes.COMPARE3),
        ToolEntry("mergeorder", "Merge in order", "Reorder and interleave pages", Icons.Filled.Merge, Routes.MERGE_ORDER),
        ToolEntry("splitbookmarks", "Split by bookmarks", "One file per bookmark", Icons.Filled.ContentCut, Routes.SPLIT_BOOKMARKS),
        ToolEntry("transfer", "Annotation files", "Export, import and merge annotations", Icons.Filled.Description, Routes.TRANSFER),
        ToolEntry("splitview", "Split screen", "Two documents at the same time", Icons.Filled.Dashboard, Routes.SPLIT_VIEW),
        // v8b
        ToolEntry("smartredact", "Smart redaction", "Find and remove private data with patterns", Icons.Filled.Block, Routes.SMART_REDACT),
        ToolEntry("pagenumbers", "Page numbers", "Arabic, Roman, letters or a custom format", Icons.Filled.Description, Routes.PAGE_NUMBERS),
        ToolEntry("headerfooter", "Header & footer", "Running text with page and title variables", Icons.Filled.Description, Routes.HEADER_FOOTER),
        ToolEntry("readinglist", "Reading list", "A queue of documents to read next", Icons.AutoMirrored.Filled.MenuBook, Routes.READING_LIST),
        ToolEntry("portfolio", "Portfolios", "Collections with a cover and contents page", Icons.Filled.Dashboard, Routes.PORTFOLIO),
        ToolEntry("fonts", "Fonts", "Import TTF and OTF fonts from the device", Icons.Filled.DriveFileRenameOutline, Routes.FONTS),
        ToolEntry("stats", "Reading stats", "Pages read and time spent, last 30 days", Icons.Filled.Description, Routes.STATS),
        ToolEntry("batchocr", "Batch OCR", "OCR a whole folder into searchable copies", Icons.AutoMirrored.Filled.TextSnippet, Routes.BATCH_OCR),
        ToolEntry("handwriting", "Handwriting OCR", "Write on a pad and read the text", Icons.Filled.DriveFileRenameOutline, Routes.HANDWRITING),
        // v9
        ToolEntry("recipes", "Workflow recipes", "Record once, replay on any document", Icons.Filled.Merge, Routes.RECIPES),
        ToolEntry("inbox", "Inbox", "New documents waiting for a decision", Icons.Filled.Description, Routes.INBOX),
        ToolEntry("bundles", "Bundles", "Collections with a cover and contents page", Icons.Filled.Layers, Routes.BUNDLES),
        ToolEntry("crossdoc", "Move between documents", "Copy pages, annotations and text", Icons.Filled.SwapHoriz, Routes.CROSSDOC),
        ToolEntry("operations", "Background operations", "Running tasks and their results", Icons.Filled.Dashboard, Routes.OPERATIONS),
        ToolEntry("quickaccess", "Quick access", "Recent actions, gestures and voice", Icons.Filled.Dashboard, Routes.QUICK_ACCESS),
        ToolEntry("autonaming", "Auto-naming", "Names, batch rename and folder rules", Icons.Filled.DriveFileRenameOutline, Routes.AUTONAMING),
        ToolEntry("suggestions", "Smart suggestions", "What the app notices and may suggest", Icons.Filled.Description, Routes.SUGGESTIONS),
        ToolEntry("workflowsettings", "Workflow settings", "Inbox, recovery and diagnostic bundle", Icons.Filled.Description, Routes.WORKFLOW_SETTINGS)
    )

    fun byKey(key: String): ToolEntry? = tools.firstOrNull { it.key == key }

    /** Tools in the saved order; tools added by an update are appended at the end. */
    fun ordered(order: List<String>): List<ToolEntry> {
        if (order.isEmpty()) return tools
        val known = order.mapNotNull { byKey(it) }.distinctBy { it.key }
        val rest = tools.filter { tool -> known.none { it.key == tool.key } }
        return known + rest
    }
}
