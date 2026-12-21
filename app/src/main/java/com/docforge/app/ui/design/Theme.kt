package com.docforge.app.ui.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

/**
 * The one theme wrapper for the whole app.
 *
 * It installs the type scale, the spacing-independent shape set, the semantic colours and the
 * optional v6 accessibility variants: dyslexia font, text scale and high contrast. Screens read
 * tokens through [MaterialTheme] and [DocForgeTheme.colors]; no screen hardcodes a size or a hue.
 */
@Composable
fun DocForgeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    highContrast: Boolean = false,
    textScale: Float = 1f,
    fontFamily: FontFamily? = null,
    content: @Composable () -> Unit
) {
    val base = if (darkTheme) darkScheme() else lightScheme()
    val scheme = if (highContrast) {
        base.copy(
            onSurface = if (darkTheme) Color.White else Color.Black,
            onBackground = if (darkTheme) Color.White else Color.Black,
            onSurfaceVariant = if (darkTheme) Color(0xFFEDF2F7) else Color(0xFF1F2937),
            outline = if (darkTheme) Color(0xFFAAB6C5) else Color(0xFF475569),
            surfaceVariant = if (darkTheme) Color(0xFF232C36) else Color(0xFFEDF1F7)
        )
    } else {
        base
    }
    CompositionLocalProvider(LocalSemanticColors provides semanticColors(darkTheme, highContrast)) {
        MaterialTheme(
            colorScheme = scheme,
            typography = DocForgeTypography.typography(fontFamily, textScale),
            shapes = DocForgeShapes.material,
            content = content
        )
    }
}
