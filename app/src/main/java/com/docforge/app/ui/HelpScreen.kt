package com.docforge.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** One part of the in-app user guide: a title, an icon and short numbered steps. */
data class HelpSection(
    val title: String,
    val icon: ImageVector,
    val intro: String,
    val steps: List<String>
)

object HelpContent {
    val sections: List<HelpSection> = listOf(
        HelpSection(
            "Extract content (v8)",
            Icons.Filled.Image,
            "Pull the parts out of a PDF: images, text, fonts and attachments.",
            listOf(
                "Open Tools and tap Extract. Pick the PDF once.",
                "Images: tap Find images, then choose the ones to keep and Save selected.",
                "Text: pick Plain text, Markdown or HTML, then Extract, then Save.",
                "Fonts: List fonts shows which fonts are embedded. Only embedded fonts can be extracted.",
                "Attachments: List attachments, then Save all into a folder."
            )
        ),
        HelpSection(
            "Measure and dimensions (v8)",
            Icons.Filled.Description,
            "Measure real distances and areas on a drawing, after one calibration.",
            listOf(
                "Annotate, then choose Measure in the toolbar.",
                "Tap Calibrate and tap two points on a length you know. Enter the real length.",
                "Distance: tap two points. Area: tap the outline, then tap the first point again.",
                "Angle: tap three points, the middle is the corner. Pick mm, cm or in at the top.",
                "Dimensions work the same way: choose the Dimension tool and drag a line."
            )
        ),
        HelpSection(
            "Callouts and stamps (v8)",
            Icons.Filled.Description,
            "Point at a detail, or put a seal on the page.",
            listOf(
                "Callout: choose Callout and drag a box, then type the text.",
                "Drag the box, not the pointer, to move the note.",
                "Stamp: choose Stamp, tap the page, then pick APPROVED, DRAFT and so on.",
                "Create your own stamp with New stamp. Saved stamps stay in the app."
            )
        ),
        HelpSection(
            "Tabs and split screen (v8)",
            Icons.Filled.Description,
            "Keep several documents open, or read two at once.",
            listOf(
                "Open more than one PDF: a tab strip appears above the page.",
                "Tap a tab to switch, tap the cross to close it, or swipe the strip left and right.",
                "Ctrl+Tab and Ctrl+W work with an external keyboard.",
                "Tools > Split screen shows two documents side by side, or above each other in portrait."
            )
        ),
        HelpSection(
            "Search modes and annotation files (v8)",
            Icons.Filled.Search,
            "Search with patterns, and move annotations between documents.",
            listOf(
                "In the viewer, Find text has Text, Regex, Boolean and Fuzzy modes.",
                "Regex example: \\d{4}-\\d{2}-\\d{2}. Boolean: invoice AND paid, NOT draft, and \"exact phrase\".",
                "Fuzzy finds invoice when you type invoce.",
                "Tools > Annotation files exports JSON or XML, imports a file, merges two sets and exports highlights."
            )
        ),
        HelpSection(
            "Getting started",
            Icons.Filled.Info,
            "DocForge works fully offline. You need no account and no internet.",
            listOf(
                "Tap Open PDF on Home to pick a file from your phone.",
                "Tap Recent or a tool card to start a task.",
                "Use the Tools tab to see every tool in one grid.",
                "Use Custom shortcuts to reorder tools and pin up to 3 on Home."
            )
        ),
        HelpSection(
            "Reading a document",
            Icons.AutoMirrored.Filled.MenuBook,
            "The viewer supports zoom, page jump, rotation and two page spread on tablets.",
            listOf(
                "Pinch to zoom. Drag to move the page.",
                "Use paged view or continuous scrolling from the top bar.",
                "Tap Find text to search inside the document.",
                "Tap Read aloud to listen offline. The current line is highlighted."
            )
        ),
        HelpSection(
            "Annotate and mark up",
            Icons.Filled.Edit,
            "Annotations are saved next to the file. The PDF stays unchanged until you export.",
            listOf(
                "Tap Annotate, then pick highlight, underline, note, shape, draw or text.",
                "Long press an item to select it. Drag handles to move, resize or rotate.",
                "Tap Export flattened to write the marks into a new PDF.",
                "Tap Export clean to keep the original PDF plus the annotation file."
            )
        ),
        HelpSection(
            "Pages, merge and split",
            Icons.Filled.Description,
            "Merge joins files. Split saves pages as separate files. Page manager edits pages.",
            listOf(
                "Merge PDFs: pick two or more files, set the order, then save.",
                "Split PDF: choose each page or a page range, then pick a folder.",
                "Page manager: drag to reorder. Long press for multi-select.",
                "Page manager actions: rotate, duplicate, delete, insert blank, extract, reverse."
            )
        ),
        HelpSection(
            "Compress, watermark and metadata",
            Icons.Filled.Image,
            "These tools change images, stamps or document info without touching the text.",
            listOf(
                "Compress PDF: pick High quality, Balanced or Small size. The app shows the new size.",
                "Watermark: add text or an image. Set size, color, rotation, position and page range.",
                "Metadata editor: change Title, Author, Subject and Keywords.",
                "Scrub metadata removes all info fields and the XMP block."
            )
        ),
        HelpSection(
            "OCR and Scan",
            Icons.Filled.Search,
            "OCR reads English text in scans on your phone. It never uses the network.",
            listOf(
                "OCR: pick a page range and wait for the progress bar.",
                "Review and correct the text when you need to.",
                "Save searchable PDF adds an invisible text layer.",
                "Scan: take a photo, drag the 4 corners, pick a look, then save one PDF."
            )
        ),
        HelpSection(
            "Convert files",
            Icons.Filled.SwapHoriz,
            "You can convert PDF to text, HTML, Markdown and images. Most formats convert back to PDF.",
            listOf(
                "PDF to Text, HTML or Markdown gives you the text, not the layout.",
                "PDF to Images saves PNG or JPEG pages at the chosen DPI.",
                "Images, Text, Markdown, HTML, EPUB and SVG can become PDF.",
                "PDF to SVG saves page pictures inside an SVG file. It is not vector art."
            )
        ),
        HelpSection(
            "Forms and signatures",
            Icons.Filled.Block,
            "Forms use real PDF form fields. Signatures can be drawn, typed or digital.",
            listOf(
                "PDF forms: open a file with fields, type the values, then save or flatten.",
                "Form builder: add text, checkbox, radio, dropdown and date fields.",
                "Signature: draw with a finger or type a name in a script font.",
                "Digital signatures: sign with a phone key, then verify the file. You can export the .cer file."
            )
        ),
        HelpSection(
            "Security and privacy",
            Icons.Filled.Security,
            "DocForge collects no data. All files stay on your phone.",
            listOf(
                "Password protection adds AES encryption. The same screen removes a password.",
                "Redaction removes hidden text and images, then checks the result.",
                "Security: turn on the biometric lock to open the app.",
                "Secure delete overwrites app files before they are removed."
            )
        ),
        HelpSection(
            "Library and smart tools",
            Icons.Filled.FolderOpen,
            "The Library keeps an index of your documents on the phone.",
            listOf(
                "Library: search by name or text, add tags, mark favorites and move files to trash.",
                "Open a PDF once to add it to the index.",
                "Duplicates: compare files by text to find copies.",
                "Keywords and tags are found on the phone with no server."
            )
        ),
        HelpSection(
            "Batch, print and automation",
            Icons.Filled.Build,
            "Do one action on many files. Print with the Android print service.",
            listOf(
                "Batch: pick many files, one action and one output folder.",
                "Print: send a PDF to a printer or save it as a print file.",
                "Automation: watch a folder or set a daily task with WorkManager.",
                "Tasks run only while the phone has power and is not low on battery."
            )
        ),
        HelpSection(
            "Settings and help",
            Icons.Filled.Settings,
            "Change the look and the reading aids in Settings pages.",
            listOf(
                "Home menu, Appearance: choose System, Light or Dark.",
                "Accessibility: high contrast, dyslexia font, text scale and color blind modes.",
                "Command palette: search for a tool by name.",
                "Keyboard shortcuts: Ctrl+O open, Ctrl+S save, Ctrl+F find, Ctrl+P print, Esc back."
            )
        )
    )
}

/**
 * In-app user guide. A short list of sections; tap one to open the steps. The search field
 * filters by title, intro and step text, so a user can find a feature by its name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(onBack: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var openTitle by remember { mutableStateOf<String?>(null) }
    val filtered = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) HelpContent.sections else HelpContent.sections.filter { section ->
            section.title.lowercase().contains(q) ||
                section.intro.lowercase().contains(q) ||
                section.steps.any { it.lowercase().contains(q) }
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("User guide") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )
    }) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    placeholder = { Text("Find a feature") }
                )
            }
            if (filtered.isEmpty()) {
                item {
                    Text(
                        "No match. Try another word.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            }
            items(filtered, key = { it.title }) { section ->
                HelpCard(
                    section = section,
                    open = openTitle == section.title,
                    onToggle = { openTitle = if (openTitle == section.title) null else section.title }
                )
            }
        }
    }
}

@Composable
private fun HelpCard(section: HelpSection, open: Boolean, onToggle: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Glass.cornerMedium),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        )
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    section.icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    section.title,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (open) "Collapse" else "Expand"
                )
            }
            AnimatedVisibility(visible = open) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        section.intro,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    section.steps.forEach { step ->
                        Text("• $step", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
