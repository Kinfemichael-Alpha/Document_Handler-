package com.docforge.app.ui

import androidx.compose.ui.graphics.vector.ImageVector
import com.docforge.app.ui.design.DocForgeIcons

/**
 * The eight tool categories of the Tools tab.
 *
 * Every tool in [ToolCatalog] belongs to exactly one category. The order inside a category is the
 * order the user sees. If a tool is added later and not listed here, [ToolCategories.uncategorised]
 * returns it and the Tools screen shows it under Advanced, so no tool can become unreachable.
 */
data class ToolCategory(
    val key: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val toolKeys: List<String>
) {
    val count: Int get() = tools().size
    fun tools(): List<ToolEntry> = toolKeys.mapNotNull { ToolCatalog.byKey(it) }
}

object ToolCategories {

    val all: List<ToolCategory> = listOf(
        ToolCategory(
            key = "extract",
            title = "Extract",
            description = "Pull text, images, tables and data out of a PDF",
            icon = DocForgeIcons.extract,
            toolKeys = listOf("extract", "ocr", "batchocr", "handwriting", "tables", "compare", "compare3", "metadata")
        ),
        ToolCategory(
            key = "convert",
            title = "Convert",
            description = "Change a PDF into another format, or build a new one",
            icon = DocForgeIcons.convert,
            toolKeys = listOf("convert", "templates", "doceditor", "print", "barcode", "fonts", "portfolio")
        ),
        ToolCategory(
            key = "edit",
            title = "Edit",
            description = "Change pages, text, numbers, forms and signatures",
            icon = DocForgeIcons.edit,
            toolKeys = listOf("pages", "findreplace", "pagenumbers", "headerfooter", "forms", "formbuild", "digitalsig")
        ),
        ToolCategory(
            key = "annotate",
            title = "Annotate",
            description = "Mark up, bookmark, measure and read",
            icon = DocForgeIcons.annotate,
            toolKeys = listOf("read", "bookmarks", "layers", "transfer", "splitview", "readinglist")
        ),
        ToolCategory(
            key = "security",
            title = "Security",
            description = "Protect, redact and make the app easier to use",
            icon = DocForgeIcons.encrypt,
            toolKeys = listOf("encrypt", "redact", "smartredact", "security", "accessibility")
        ),
        ToolCategory(
            key = "organize",
            title = "Organize",
            description = "Merge, split, compress, scan and file documents",
            icon = DocForgeIcons.folder,
            toolKeys = listOf("merge", "split", "batch", "mergeorder", "splitbookmarks", "compress", "watermark", "library", "scan")
        ),
        ToolCategory(
            key = "automate",
            title = "Automate",
            description = "Repeat work once and let the app do it again",
            icon = DocForgeIcons.refresh,
            toolKeys = listOf("recipes", "inbox", "bundles", "crossdoc", "operations", "automation")
        ),
        ToolCategory(
            key = "advanced",
            title = "Advanced",
            description = "Quick access, naming rules, learning and statistics",
            icon = DocForgeIcons.appearance,
            toolKeys = listOf("quickaccess", "autonaming", "suggestions", "workflowsettings", "stats")
        )
    )

    fun byKey(key: String): ToolCategory? = all.firstOrNull { it.key == key }

    /** Tools that no category lists. The Tools screen appends them to Advanced. */
    fun uncategorised(): List<ToolEntry> {
        val known = all.flatMap { it.toolKeys }.toSet()
        return ToolCatalog.tools.filterNot { it.key in known }
    }

    /** Every category with the leftovers added to Advanced. */
    fun resolved(): List<ToolCategory> {
        val rest = uncategorised()
        if (rest.isEmpty()) return all
        return all.map { category ->
            if (category.key == "advanced") {
                category.copy(toolKeys = category.toolKeys + rest.map { it.key })
            } else {
                category
            }
        }
    }
}
