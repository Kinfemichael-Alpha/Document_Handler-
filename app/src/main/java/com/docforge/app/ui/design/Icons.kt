package com.docforge.app.ui.design

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GetApp
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Named icons. One icon per meaning, one icon set (Material), so nothing looks out of place.
 *
 * Sizes come from [Dimens]: 16, 20, 24, 32, 48 dp.
 */
object DocForgeIcons {
    // Navigation
    val home: ImageVector = Icons.Filled.Home
    val docs: ImageVector = Icons.Filled.Folder
    val inbox: ImageVector = Icons.Filled.Inbox
    val tools: ImageVector = Icons.Filled.Build
    val more: ImageVector = Icons.Filled.MoreHoriz
    val overflow: ImageVector = Icons.Filled.MoreVert
    val search: ImageVector = Icons.Filled.Search
    val settings: ImageVector = Icons.Filled.Settings

    // Tools
    val compress: ImageVector = Icons.Filled.Compress
    val encrypt: ImageVector = Icons.Filled.Lock
    val redact: ImageVector = Icons.Filled.Block
    val merge: ImageVector = Icons.Filled.Merge
    val split: ImageVector = Icons.Filled.ContentCut
    val pages: ImageVector = Icons.Filled.Rotate90DegreesCw
    val scan: ImageVector = Icons.Filled.DocumentScanner
    val ocr: ImageVector = Icons.AutoMirrored.Filled.TextSnippet
    val convert: ImageVector = Icons.Filled.SwapHoriz
    val extract: ImageVector = Icons.Filled.GetApp
    val metadata: ImageVector = Icons.Filled.DriveFileRenameOutline
    val watermark: ImageVector = Icons.Filled.Image
    val template: ImageVector = Icons.Filled.Dashboard
    val read: ImageVector = Icons.AutoMirrored.Filled.MenuBook
    val annotate: ImageVector = Icons.Filled.Create
    val edit: ImageVector = Icons.Filled.Edit
    val compare: ImageVector = Icons.Filled.Difference
    val layers: ImageVector = Icons.Filled.Layers
    val print: ImageVector = Icons.Filled.Print
    val share: ImageVector = Icons.Filled.Share
    val save: ImageVector = Icons.Filled.Save
    val delete: ImageVector = Icons.Filled.Delete
    val favourite: ImageVector = Icons.Filled.Star
    val favouriteOff: ImageVector = Icons.Filled.StarBorder
    val folder: ImageVector = Icons.Filled.Folder
    val folderOpen: ImageVector = Icons.Filled.FolderOpen
    val document: ImageVector = Icons.Filled.Description
    val add: ImageVector = Icons.Filled.Add
    val play: ImageVector = Icons.Filled.PlayArrow
    val refresh: ImageVector = Icons.Filled.Refresh
    val appearance: ImageVector = Icons.Filled.Palette

    // Status
    val success: ImageVector = Icons.Filled.CheckCircle
    val warning: ImageVector = Icons.Filled.Warning
    val error: ImageVector = Icons.Filled.ErrorOutline
    val info: ImageVector = Icons.Filled.Info
    val offline: ImageVector = Icons.Filled.CloudOff
}

/** Tool category icons, one per category in the Tools tab. */
object CategoryIcons {
    val extract: ImageVector = DocForgeIcons.extract
    val convert: ImageVector = DocForgeIcons.convert
    val edit: ImageVector = DocForgeIcons.edit
    val annotate: ImageVector = DocForgeIcons.annotate
    val security: ImageVector = DocForgeIcons.encrypt
    val organize: ImageVector = DocForgeIcons.folder
    val automate: ImageVector = DocForgeIcons.refresh
}
