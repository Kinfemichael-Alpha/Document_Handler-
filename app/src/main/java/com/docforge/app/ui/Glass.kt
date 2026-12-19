package com.docforge.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The "liquid glass" look: translucent surfaces, 20-24 dp corners and a thin light border over a
 * soft gradient. Alpha values stay moderate so text keeps its contrast in light and dark mode.
 */
object Glass {
    const val SURFACE_ALPHA = 0.72f
    val cornerLarge: Dp = 24.dp
    val cornerMedium: Dp = 20.dp
    val cornerSmall: Dp = 16.dp

    /** Content colour for glass cards: the theme surface at a readable alpha. */
    fun container(dark: Boolean): Color =
        if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = SURFACE_ALPHA)

    /** Thin border that reads as a glass edge in both themes. */
    fun border(dark: Boolean): Color =
        if (dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.85f)
}

/** Gradient background used behind dashboards. Falls back to theme colours in both themes. */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val top = if (dark) scheme.surface.copy(alpha = 1f) else scheme.primary.copy(alpha = 0.10f)
    val bottom = if (dark) scheme.background else scheme.background
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(top, bottom, bottom))),
        content = content
    )
}

/** Translucent rounded container for cards and bars. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    corner: Dp = Glass.cornerMedium,
    content: @Composable () -> Unit
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        modifier = modifier.clip(RoundedCornerShape(corner)),
        shape = RoundedCornerShape(corner),
        color = Glass.container(dark),
        border = BorderStroke(1.dp, Glass.border(dark)),
        content = content
    )
}

/** Rounded border modifier for cards that manage their own colour. */
@Composable
fun Modifier.glassBorder(corner: Dp = Glass.cornerMedium): Modifier {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return this
        .clip(RoundedCornerShape(corner))
        .border(1.dp, Glass.border(dark), RoundedCornerShape(corner))
}

private fun Color.luminance(): Float = 0.299f * red + 0.587f * green + 0.114f * blue
