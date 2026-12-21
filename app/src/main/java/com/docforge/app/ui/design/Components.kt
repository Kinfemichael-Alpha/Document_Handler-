package com.docforge.app.ui.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import com.docforge.app.data.AppSettings

/**
 * The shared components. Every screen builds from these, which is what makes the app look like
 * one app instead of 100 separate screens.
 */

/** The one top bar. Back arrow (or nothing on a top-level screen), title, at most two actions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocForgeTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = {
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = DocForgeTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            titleContentColor = MaterialTheme.colorScheme.onSurface
        )
    )
}

/** A section title with an optional "See all" style action on the right. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** The standard card: 16 dp radius, 2 dp elevation, theme surface. */
@Composable
fun DocForgeCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    raised: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = CardDefaults.cardColors(
        containerColor = DocForgeTheme.colors.surfaceCard
    )
    val elevation = CardDefaults.cardElevation(
        defaultElevation = if (raised) Elevations.raised else Elevations.card
    )
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier,
            shape = DocForgeShapes.medium,
            colors = colors,
            elevation = elevation
        ) { content() }
    } else {
        Card(
            modifier = modifier,
            shape = DocForgeShapes.medium,
            colors = colors,
            elevation = elevation
        ) { content() }
    }
}

enum class DocForgeButtonVariant { Primary, Secondary, Text, Destructive }

/** Styled button. Pressing scales to 0.96 and gives a light haptic. */
@Composable
fun DocForgeButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: DocForgeButtonVariant = DocForgeButtonVariant.Primary,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val haptics = rememberHaptics()
    val animations = rememberAnimationsEnabled()
    val scale by animateFloatAsState(
        targetValue = if (pressed && animations) 0.96f else 1f,
        animationSpec = tween(Motion.buttonPressMs),
        label = "buttonScale"
    )
    val content: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(Dimens.icon))
            Spacer(Modifier.width(Dimens.sm))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
    val click = {
        haptics.tap()
        onClick()
    }
    when (variant) {
        DocForgeButtonVariant.Primary -> Button(
            onClick = click,
            modifier = modifier.heightIn(min = Dimens.touchTarget).scale(scale),
            enabled = enabled,
            shape = DocForgeShapes.small,
            interactionSource = interactions,
            content = content
        )
        DocForgeButtonVariant.Secondary -> OutlinedButton(
            onClick = click,
            modifier = modifier.heightIn(min = Dimens.touchTarget).scale(scale),
            enabled = enabled,
            shape = DocForgeShapes.small,
            interactionSource = interactions,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            content = content
        )
        DocForgeButtonVariant.Text -> TextButton(
            onClick = click,
            modifier = modifier.heightIn(min = Dimens.touchTarget),
            enabled = enabled,
            interactionSource = interactions,
            content = content
        )
        DocForgeButtonVariant.Destructive -> Button(
            onClick = click,
            modifier = modifier.heightIn(min = Dimens.touchTarget).scale(scale),
            enabled = enabled,
            shape = DocForgeShapes.small,
            interactionSource = interactions,
            colors = ButtonDefaults.buttonColors(
                containerColor = DocForgeTheme.colors.error,
                contentColor = Color.White
            ),
            content = content
        )
    }
}

/** Filter chip with the shared radius and a 48 dp touch target. */
@Composable
fun DocForgeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        modifier = modifier.heightIn(min = Dimens.touchTarget),
        shape = DocForgeShapes.small,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    )
}

/**
 * The empty-state template: icon, one-line headline, one-line body, one action.
 * Every list screen uses it, so "nothing here" always looks the same.
 */
@Composable
fun EmptyState(
    icon: ImageVector,
    headline: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.lg, vertical = Dimens.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.sm)
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
        )
        Text(
            headline,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = DocForgeTheme.colors.textSecondary,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(Dimens.sm))
            DocForgeButton(text = actionLabel, onClick = onAction)
        }
    }
}

/** Segmented mode control: Read | Annotate | Edit. */
@Composable
fun ModeToggle(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.height(40.dp),
        shape = DocForgeShapes.pill,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, label ->
                val isSelected = index == selectedIndex
                Surface(
                    onClick = { onSelect(index) },
                    shape = DocForgeShapes.pill,
                    color = if (isSelected) MaterialTheme.colorScheme.primary
                    else Color.Transparent,
                    contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .height(36.dp)
                        .semantics {
                            contentDescription = "$label mode"
                            selected = isSelected
                        }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = Dimens.md),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Skeleton loader: three soft bars while a list loads. */
@Composable
fun LoadingSkeleton(modifier: Modifier = Modifier, rows: Int = 3) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Dimens.sm)
    ) {
        repeat(rows) { index ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (index == 0) 88.dp else 64.dp),
                shape = DocForgeShapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            ) {}
        }
    }
}

/** One-line help sheet behind the ⓘ icon in a tool header. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InfoSheet(title: String, text: String, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = DocForgeShapes.sheet
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.lg, vertical = Dimens.md),
            verticalArrangement = Arrangement.spacedBy(Dimens.sm)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = DocForgeTheme.colors.textSecondary
            )
            Spacer(Modifier.height(Dimens.sm))
            DocForgeButton(
                text = "Got it",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * A single-line hint shown the first time a tool is opened. It never blocks the tool: the hint
 * sits above the form and goes away for good after "Got it".
 */
@Composable
fun FirstUseHint(
    hintKey: String,
    text: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context.applicationContext) }
    var seen by remember(hintKey) { mutableStateOf(settings.hintSeen(hintKey)) }
    if (seen) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = DocForgeShapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Dimens.md, vertical = Dimens.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                settings.markHintSeen(hintKey)
                seen = true
            }) { Text("Got it") }
        }
    }
}

/** Consistent snackbar host. */
@Composable
fun DocForgeSnackbarHost(hostState: SnackbarHostState) {
    SnackbarHost(
        hostState = hostState,
        modifier = Modifier.padding(Dimens.md)
    )
}

/** Thin divider in the shared subtle colour. */
@Composable
fun DocForgeDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 1.dp,
        color = DocForgeTheme.colors.dividerSubtle
    )
}

/** Small pill used for badges and counters. */
@Composable
fun DocForgeBadge(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = DocForgeShapes.pill,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
        )
    }
}

/** A list row: icon, title, optional subtitle, trailing chevron or action. */
@Composable
fun DocForgeRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: String? = null,
    onClick: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color.Transparent,
        onClick = onClick ?: {}
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Dimens.touchTarget)
                .padding(horizontal = Dimens.md, vertical = Dimens.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.md)
        ) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(Dimens.iconMedium),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = DocForgeTheme.colors.textTertiary
                    )
                }
            }
            if (trailing != null) {
                Text(
                    trailing,
                    style = MaterialTheme.typography.labelMedium,
                    color = DocForgeTheme.colors.textSecondary
                )
            }
        }
    }
}

/** Grouped settings section: a small caps label over a rounded card of rows. */
@Composable
fun SettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.bodySmall,
            color = DocForgeTheme.colors.textTertiary,
            modifier = Modifier.padding(start = Dimens.xs, bottom = Dimens.xs)
        )
        DocForgeCard { Column { content() } }
    }
}

/** Remembers a toggle state that runs an action when it changes. */
@Composable
fun <T> rememberKeyed(value: T): T {
    var state by remember(value) { mutableStateOf(value) }
    LaunchedEffect(value) { state = value }
    return state
}

/** Local shape helper for screens that mix corners. */
val pillShape = RoundedCornerShape(999.dp)
