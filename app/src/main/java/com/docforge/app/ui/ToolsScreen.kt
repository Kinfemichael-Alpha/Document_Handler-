package com.docforge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

@Composable
fun ToolsScreen(vm: DocumentViewModel, onOpenTool: (String) -> Unit = {}) {
    val status by vm.status.collectAsState()
    var pendingMerge by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var pendingSplit by remember { mutableStateOf<Uri?>(null) }

    val createMerged = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        if (out != null) vm.merge(pendingMerge, out)
    }
    val pickMerge = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        when {
            uris.size >= 2 -> {
                pendingMerge = uris
                createMerged.launch("merged.pdf")
            }
            uris.isNotEmpty() -> vm.setStatus("Select at least two PDFs to merge.")
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { folder ->
        val input = pendingSplit
        if (folder != null && input != null) vm.split(input, folder)
    }
    val pickSplit = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingSplit = uri
            folderPicker.launch(null)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ToolCard(
            icon = Icons.Filled.Merge,
            title = "Merge PDFs",
            subtitle = "Combine two or more files into one"
        ) { pickMerge.launch(arrayOf("application/pdf")) }

        ToolCard(
            icon = Icons.Filled.ContentCut,
            title = "Split PDF",
            subtitle = "Save each page as its own file in a folder you choose"
        ) { pickSplit.launch(arrayOf("application/pdf")) }

        ToolCard(
            icon = Icons.Filled.Rotate90DegreesCw,
            title = "Page manager",
            subtitle = "Rotate, reorder, duplicate, delete, insert blank pages and extract"
        ) { onOpenTool(Routes.PAGES) }

        ToolCard(
            icon = Icons.Filled.Compress,
            title = "Compress PDF",
            subtitle = "Shrink images with quality presets or a custom DPI and quality"
        ) { onOpenTool(Routes.COMPRESS) }

        ToolCard(
            icon = Icons.Filled.Image,
            title = "Watermark",
            subtitle = "Add a text or image watermark with live preview"
        ) { onOpenTool(Routes.WATERMARK) }

        ToolCard(
            icon = Icons.Filled.DriveFileRenameOutline,
            title = "Metadata editor",
            subtitle = "View and edit document info, or scrub all metadata"
        ) { onOpenTool(Routes.METADATA) }

        ToolCard(
            icon = Icons.Filled.Lock,
            title = "Password protection",
            subtitle = "Encrypt with a password or remove an existing password"
        ) { onOpenTool(Routes.ENCRYPT) }

        ToolCard(
            icon = Icons.Filled.Block,
            title = "Redaction",
            subtitle = "Remove hidden text and images under redaction boxes for good"
        ) { onOpenTool(Routes.REDACT) }

        ToolCard(
            icon = Icons.AutoMirrored.Filled.TextSnippet,
            title = "OCR (searchable scans)",
            subtitle = "Read scanned pages on device, correct the text and save a searchable PDF"
        ) { onOpenTool(Routes.OCR) }

        ToolCard(
            icon = Icons.Filled.DocumentScanner,
            title = "Scan",
            subtitle = "Capture pages, fix the corners, enhance and save one PDF"
        ) { onOpenTool(Routes.SCAN) }

        ToolCard(
            icon = Icons.Filled.SwapHoriz,
            title = "Convert",
            subtitle = "PDF to text, HTML, Markdown or images and back, all offline"
        ) { onOpenTool(Routes.CONVERT) }

        if (status.isNotEmpty()) {
            Spacer(Modifier.size(4.dp))
            Text(status, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ToolCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
