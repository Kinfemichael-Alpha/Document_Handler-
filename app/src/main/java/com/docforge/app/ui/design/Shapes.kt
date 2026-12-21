package com.docforge.app.ui.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Corner radius tokens.
 *
 * Small for chips and tags, Medium for cards and inputs, Large for sheets and dialogs,
 * ExtraLarge for full-screen modals, Pill for floating controls.
 */
object DocForgeShapes {
    val small = RoundedCornerShape(8.dp)
    val medium = RoundedCornerShape(16.dp)
    val large = RoundedCornerShape(24.dp)
    val extraLarge = RoundedCornerShape(28.dp)
    val pill = RoundedCornerShape(999.dp)

    /** Sheet corner: rounded on top only. */
    val sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

    val material = Shapes(
        extraSmall = small,
        small = small,
        medium = medium,
        large = large,
        extraLarge = extraLarge
    )
}
