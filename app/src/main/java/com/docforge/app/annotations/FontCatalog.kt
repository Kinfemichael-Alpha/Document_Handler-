package com.docforge.app.annotations

/**
 * Bundled open-license font families (SIL Open Font License) stored in assets/fonts.
 * Keep names in sync with the asset file names.
 */
object FontCatalog {
    const val INTER = "Inter"
    const val SOURCE_SERIF = "Source Serif"
    const val JETBRAINS_MONO = "JetBrains Mono"
    const val DEFAULT = INTER

    val families: List<String> = listOf(INTER, SOURCE_SERIF, JETBRAINS_MONO)

    fun assetPath(family: String, bold: Boolean, italic: Boolean): String {
        val file = when (family) {
            SOURCE_SERIF -> "SourceSerif"
            JETBRAINS_MONO -> "JetBrainsMono"
            else -> "Inter"
        }
        return "fonts/$file-${suffix(bold, italic)}.ttf"
    }

    private fun suffix(bold: Boolean, italic: Boolean): String = when {
        bold && italic -> "BoldItalic"
        bold -> "Bold"
        italic -> "Italic"
        else -> "Regular"
    }
}
