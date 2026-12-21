package com.docforge.app.ui.design

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * DocForge type scale (v10).
 *
 * Seven tokens only. Every screen uses one of them through [Typography], so the hierarchy stays
 * the same everywhere:
 *
 * | Token     | Size | Weight   | Line height | Use                        |
 * |-----------|------|----------|-------------|----------------------------|
 * | Display   | 32   | Bold     | 40          | Dashboard hero             |
 * | Headline  | 24   | SemiBold | 32          | Screen titles              |
 * | Title     | 20   | Medium   | 28          | Section headers            |
 * | BodyLarge | 16   | Regular  | 24          | Primary content            |
 * | Body      | 14   | Regular  | 20          | Secondary content          |
 * | Label     | 14   | Medium   | 20          | Form labels, buttons       |
 * | Caption   | 12   | Regular  | 16          | Hints, metadata            |
 */
object DocForgeTypography {

    val display = TextStyle(
        fontSize = 32.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 40.sp,
        letterSpacing = (-0.5).sp
    )
    val headline = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 32.sp
    )
    val title = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 28.sp
    )
    val bodyLarge = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 24.sp
    )
    val body = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 20.sp
    )
    val label = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 20.sp
    )
    val caption = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 16.sp
    )

    private fun TextStyle.scaled(factor: Float): TextStyle = copy(
        fontSize = (fontSize.value * factor).sp,
        lineHeight = (lineHeight.value * factor).sp
    )

    /**
     * Builds the Material [Typography] from the tokens.
     *
     * [fontFamily] is the optional dyslexia-friendly family from v6, [scale] is the v6 text size
     * setting. Both apply to every token, so no screen can drift away from the scale.
     */
    fun typography(fontFamily: FontFamily? = null, scale: Float = 1f): Typography {
        fun TextStyled(base: TextStyle) = base.scaled(scale).let {
            if (fontFamily != null) it.copy(fontFamily = fontFamily) else it
        }
        return Typography(
            displayLarge = TextStyled(display),
            displayMedium = TextStyled(display).copy(fontSize = (32 * scale).sp),
            displaySmall = TextStyled(headline),
            headlineLarge = TextStyled(headline),
            headlineMedium = TextStyled(headline).copy(fontSize = (24 * scale).sp),
            headlineSmall = TextStyled(title),
            titleLarge = TextStyled(title),
            titleMedium = TextStyled(title).copy(fontSize = (16 * scale).sp, lineHeight = (24 * scale).sp),
            titleSmall = TextStyled(label),
            bodyLarge = TextStyled(bodyLarge),
            bodyMedium = TextStyled(body),
            bodySmall = TextStyled(caption),
            labelLarge = TextStyled(label),
            labelMedium = TextStyled(label).copy(fontSize = (12 * scale).sp),
            labelSmall = TextStyled(caption)
        )
    }
}
