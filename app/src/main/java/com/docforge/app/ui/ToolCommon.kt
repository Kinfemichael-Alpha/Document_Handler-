package com.docforge.app.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.documentfile.provider.DocumentFile

/** Shared scaffold for the standalone PDF tool screens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding -> content(padding) }
}

/** Button that opens the system PDF picker. */
@Composable
fun PickPdfButton(label: String, modifier: Modifier = Modifier, onPick: (Uri) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPick(uri)
    }
    Button(
        onClick = { picker.launch(arrayOf("application/pdf")) },
        modifier = modifier.fillMaxWidth()
    ) {
        Text(label)
    }
}

/** Resolves a display name for a picked Uri (falls back to the last path segment). */
fun documentName(context: Context, uri: Uri): String {
    val fromFile = runCatching { DocumentFile.fromSingleUri(context, uri)?.name }.getOrNull()
    return fromFile?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "document.pdf"
}

/** Compose-friendly display name for the picked document. */
@Composable
fun rememberDocumentName(uri: Uri?): String {
    val context = LocalContext.current
    val name by produceState("", uri) {
        value = if (uri == null) "" else documentName(context.applicationContext, uri)
    }
    return name
}
