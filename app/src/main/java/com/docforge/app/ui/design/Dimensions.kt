package com.docforge.app.ui.design

import androidx.compose.ui.unit.dp

/**
 * Spacing scale. All padding and gaps come from here, so screens line up with each other.
 */
object Dimens {
    val xs = 4.dp
    val sm = 8.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
    val xxl = 48.dp

    val screenPadding = 16.dp
    val cardPadding = 16.dp
    val sectionGap = 24.dp
    val listItemGap = 8.dp

    /** Minimum tap target, from the accessibility rules. */
    val touchTarget = 48.dp

    /** Icon sizes. Never use a size outside this list. */
    val iconSmall = 16.dp
    val icon = 20.dp
    val iconMedium = 24.dp
    val iconLarge = 32.dp
    val iconHero = 48.dp
}
