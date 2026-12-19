package com.docforge.app.annotations

/**
 * Bundled open-license font families (SIL Open Font License) stored in assets/fonts.
 * Keep names in sync with the asset file names.
 *
 * Great Vibes is the script face used for typed signatures. It ships as a single regular
 * weight, so every style variation maps to the same file.
 */
object FontCatalog {
    const val INTER = "Inter"
    const val SOURCE_SERIF = "Source Serif"
    const val JETBRAINS_MONO = "JetBrains Mono"
    const val GREAT_VIBES = "Great Vibes"
    const val DEFAULT = INTER

    val families: List<String> = listOf(INTER, SOURCE_SERIF, JETBRAINS_MONO, GREAT_VIBES)

    fun assetPath(family: String, bold: Boolean, italic: Boolean): String = when (family) {
        GREAT_VIBES -> "fonts/GreatVibes-Regular.ttf"
        SOURCE_SERIF -> "fonts/SourceSerif-${suffix(bold, italic)}.ttf"
        JETBRAINS_MONO -> "fonts/JetBrainsMono-${suffix(bold, italic)}.ttf"
        else -> "fonts/Inter-${suffix(bold, italic)}.ttf"
    }

    private fun suffix(bold: Boolean, italic: Boolean): String = when {
        bold && italic -> "BoldItalic"
        bold -> "Bold"
        italic -> "Italic"
        else -> "Regular"
    }
}
