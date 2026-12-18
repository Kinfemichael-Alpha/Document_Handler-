package com.docforge.app.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.docforge.app.annotations.FontCatalog
import java.io.File

/**
 * Loads the bundled open-license font families from assets into Compose FontFamilies.
 * Assets are copied once into app-private storage because Compose's file-based Font needs a File.
 */
@Composable
fun rememberDocFonts(context: Context): Map<String, FontFamily> = remember {
    val dir = File(context.filesDir, "fonts").apply { mkdirs() }
    FontCatalog.families.associateWith { family ->
        val regular = fontFile(context, dir, family, false, false)
        val bold = fontFile(context, dir, family, true, false)
        val italic = fontFile(context, dir, family, false, true)
        val boldItalic = fontFile(context, dir, family, true, true)
        FontFamily(
            Font(regular, FontWeight.Normal, FontStyle.Normal),
            Font(bold, FontWeight.Bold, FontStyle.Normal),
            Font(italic, FontWeight.Normal, FontStyle.Italic),
            Font(boldItalic, FontWeight.Bold, FontStyle.Italic)
        )
    }
}

private fun fontFile(context: Context, dir: File, family: String, bold: Boolean, italic: Boolean): File {
    val asset = FontCatalog.assetPath(family, bold, italic)
    val out = File(dir, asset.substringAfter("fonts/"))
    if (!out.exists() || out.length() == 0L) {
        context.assets.open(asset).use { input -> out.outputStream().use { input.copyTo(it) } }
    }
    return out
}
