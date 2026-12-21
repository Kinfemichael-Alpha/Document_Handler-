package com.docforge.app.ui.design

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Semantic colour tokens, on top of the Material 3 scheme.
 *
 * Colour carries meaning: green is success, amber is a warning, red is an error, blue is
 * information. Nothing else uses those hues.
 */
object DocForgeColors {
    // Light theme
    val success = Color(0xFF16A34A)
    val successDark = Color(0xFF4ADE80)
    val warning = Color(0xFFD97706)
    val warningDark = Color(0xFFFBBF24)
    val error = Color(0xFFDC2626)
    val errorDark = Color(0xFFF87171)
    val info = Color(0xFF0284C7)
    val infoDark = Color(0xFF38BDF8)

    // Brand
    val brand = Color(0xFF2563EB)
    val brandDark = Color(0xFF60A5FA)

    // Light surfaces
    val surfaceCardLight = Color(0xFFFFFFFF)
    val surfaceElevatedLight = Color(0xFFF6F8FB)
    val dividerSubtleLight = Color(0xFFE2E8F0)
    val textPrimaryLight = Color(0xFF0F172A)
    val textSecondaryLight = Color(0xFF475569)
    val textTertiaryLight = Color(0xFF64748B)

    // Dark surfaces
    val surfaceCardDark = Color(0xFF171E27)
    val surfaceElevatedDark = Color(0xFF1F2833)
    val dividerSubtleDark = Color(0xFF2B3542)
    val textPrimaryDark = Color(0xFFF1F5F9)
    val textSecondaryDark = Color(0xFFCBD5E1)
    val textTertiaryDark = Color(0xFFA9B6C6)
}

/** The semantic colours of the active theme. */
@Immutable
data class SemanticColors(
    val success: Color,
    val warning: Color,
    val error: Color,
    val info: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val dividerSubtle: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color
)

private val LightSemantic = SemanticColors(
    success = DocForgeColors.success,
    warning = DocForgeColors.warning,
    error = DocForgeColors.error,
    info = DocForgeColors.info,
    surfaceCard = DocForgeColors.surfaceCardLight,
    surfaceElevated = DocForgeColors.surfaceElevatedLight,
    dividerSubtle = DocForgeColors.dividerSubtleLight,
    textPrimary = DocForgeColors.textPrimaryLight,
    textSecondary = DocForgeColors.textSecondaryLight,
    textTertiary = DocForgeColors.textTertiaryLight
)

private val DarkSemantic = SemanticColors(
    success = DocForgeColors.successDark,
    warning = DocForgeColors.warningDark,
    error = DocForgeColors.errorDark,
    info = DocForgeColors.infoDark,
    surfaceCard = DocForgeColors.surfaceCardDark,
    surfaceElevated = DocForgeColors.surfaceElevatedDark,
    dividerSubtle = DocForgeColors.dividerSubtleDark,
    textPrimary = DocForgeColors.textPrimaryDark,
    textSecondary = DocForgeColors.textSecondaryDark,
    textTertiary = DocForgeColors.textTertiaryDark
)

/** Very high contrast variants for the v6 high contrast setting. */
private val LightSemanticHighContrast = LightSemantic.copy(
    textPrimary = Color.Black,
    textSecondary = Color(0xFF1F2937),
    textTertiary = Color(0xFF374151),
    dividerSubtle = Color(0xFF332F2F),
    success = Color(0xFF15803D),
    warning = Color(0xFF92400E),
    error = Color(0xFFB91C1C),
    info = Color(0xFF075985)
)

private val DarkSemanticHighContrast = DarkSemantic.copy(
    textPrimary = Color.White,
    textSecondary = Color(0xFFF1F5F9),
    textTertiary = Color(0xFFE2E8F0),
    dividerSubtle = Color(0xFF5A6675),
    success = Color(0xFF86EFAC),
    warning = Color(0xFFFDE047),
    error = Color(0xFFFCA5A5),
    info = Color(0xFF7DD3FC)
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemantic }

/** Access to the semantic colours from any composable: `DocForgeTheme.colors.success`. */
object DocForgeTheme {
    val colors: SemanticColors
        @Composable get() = LocalSemanticColors.current
}

fun lightScheme(): ColorScheme = lightColorScheme(
    primary = DocForgeColors.brand,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF475569),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8EEF6),
    onSecondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color.White,
    background = Color(0xFFF8FAFC),
    onBackground = DocForgeColors.textPrimaryLight,
    surface = Color(0xFFF8FAFC),
    onSurface = DocForgeColors.textPrimaryLight,
    surfaceVariant = Color(0xFFEDF1F7),
    onSurfaceVariant = DocForgeColors.textSecondaryLight,
    outline = Color(0xFF94A3B8),
    outlineVariant = DocForgeColors.dividerSubtleLight,
    error = DocForgeColors.error,
    onError = Color.White
)

fun darkScheme(): ColorScheme = darkColorScheme(
    primary = DocForgeColors.brandDark,
    onPrimary = Color(0xFF0B1B33),
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0B1220),
    secondaryContainer = Color(0xFF243040),
    onSecondaryContainer = Color(0xFFE2E8F0),
    tertiary = Color(0xFF5EEAD4),
    onTertiary = Color(0xFF04201C),
    background = Color(0xFF10161C),
    onBackground = DocForgeColors.textPrimaryDark,
    surface = Color(0xFF10161C),
    onSurface = DocForgeColors.textPrimaryDark,
    surfaceVariant = Color(0xFF1B242E),
    onSurfaceVariant = DocForgeColors.textSecondaryDark,
    outline = Color(0xFF64748B),
    outlineVariant = DocForgeColors.dividerSubtleDark,
    error = DocForgeColors.errorDark,
    onError = Color(0xFF3B0A0A)
)

fun semanticColors(dark: Boolean, highContrast: Boolean): SemanticColors = when {
    dark && highContrast -> DarkSemanticHighContrast
    dark -> DarkSemantic
    highContrast -> LightSemanticHighContrast
    else -> LightSemantic
}
