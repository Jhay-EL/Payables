package com.app.payables.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties

// DesignSystemComponents.kt
// M3 Expressive UI primitives binding screens directly to `LocalAppDimensions`,
// `LocalDashboardTheme`, `AppShapes`, `AppTypography`, `MotionScheme`, and `Effects.kt`.

@Stable
class CollapsingTitleState internal constructor(
    initialFadeProgress: Float,
    initialTopBarAlpha: Float,
    val onWindowYChanged: (Int) -> Unit,
) {
    var fadeProgress by mutableFloatStateOf(initialFadeProgress)
        internal set
    var topBarAlpha by mutableFloatStateOf(initialTopBarAlpha)
        internal set
}

/**
 * Remembers scroll-fade state linking a collapsing hero title ([AppHeroTitle]) with
 * [AppCollapsingTopBar].
 */
@Composable
fun rememberCollapsingTitleState(
    key: Any? = Unit,
    appearAfterFraction: Float = 0.9f,
    isScrolledPastTitle: Boolean = false,
): CollapsingTitleState {
    var titleInitialY by remember(key) { mutableStateOf<Int?>(null) }
    var titleWindowY by remember(key) { mutableIntStateOf(Int.MAX_VALUE) }

    val fadeProgress = rememberFadeToTopBarProgress(
        initialWindowY = titleInitialY,
        currentWindowY = titleWindowY,
        isScrolledPastTitle = isScrolledPastTitle,
    )
    val topBarAlpha = computeTopBarAlphaFromContentFade(
        contentFadeProgress = fadeProgress,
        appearAfterFraction = appearAfterFraction,
    )

    val state = remember(key) {
        CollapsingTitleState(
            initialFadeProgress = fadeProgress,
            initialTopBarAlpha = topBarAlpha,
            onWindowYChanged = { y ->
                if (titleInitialY == null) titleInitialY = y
                titleWindowY = y
            },
        )
    }
    state.fadeProgress = fadeProgress
    state.topBarAlpha = topBarAlpha
    return state
}

/** Standard pinned [TopAppBar] with M3 Expressive morphing [IconButton] navigation and tonal fade. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppCollapsingTopBar(
    title: String,
    topBarAlpha: Float,
    scrollBehavior: TopAppBarScrollBehavior,
    onBack: (() -> Unit)? = null,
    backContentDescription: String = "Back",
    actions: @Composable RowScope.() -> Unit = {},
) {
    val topBarContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = topBarAlpha)

    TopAppBar(
        scrollBehavior = scrollBehavior,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = topBarAlpha },
            )
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = backContentDescription,
                    )
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = topBarContainerColor,
            scrolledContainerColor = topBarContainerColor,
        ),
    )
}

/**
 * Large collapsing screen title with scroll-position anchor (`windowYReporter`),
 * fade-up transform (`fadeUpTransform`), emphasized typography, and standardized 32.dp/64.dp metrics.
 */
@Composable
fun AppHeroTitle(
    text: String,
    fadeProgress: Float,
    onWindowYChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    topPadding: Dp = LocalAppDimensions.current.titleDimensions.payablesTitleTopPadding,
    bottomPadding: Dp = LocalAppDimensions.current.titleDimensions.payablesTitleToOverviewSpacing,
) {
    val dashboardTheme = LocalDashboardTheme.current
    Column(modifier = modifier) {
        Box(modifier = Modifier.windowYReporter(onWindowYChanged))
        Column(modifier = Modifier.fadeUpTransform(progress = fadeProgress)) {
            Text(
                text = text,
                style = dashboardTheme.titleTextStyle,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 1f - fadeProgress),
                modifier = Modifier.padding(top = topPadding, bottom = bottomPadding),
            )
        }
    }
}

/** Overload accepting a [CollapsingTitleState] from [rememberCollapsingTitleState]. */
@Composable
fun AppHeroTitle(
    text: String,
    state: CollapsingTitleState,
    modifier: Modifier = Modifier,
    topPadding: Dp = LocalAppDimensions.current.titleDimensions.payablesTitleTopPadding,
    bottomPadding: Dp = LocalAppDimensions.current.titleDimensions.payablesTitleToOverviewSpacing,
) {
    AppHeroTitle(
        text = text,
        fadeProgress = state.fadeProgress,
        onWindowYChanged = state.onWindowYChanged,
        modifier = modifier,
        topPadding = topPadding,
        bottomPadding = bottomPadding,
    )
}

/** Standard section heading styled from [LocalDashboardTheme] emphasized typography and [LocalAppDimensions]. */
@Composable
fun AppSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = LocalAppDimensions.current.spacing.cardToHeader,
) {
    Text(
        text = text,
        style = LocalDashboardTheme.current.sectionHeaderTextStyle,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(bottom = bottomPadding),
    )
}

/**
 * Returns [ListItemShapes] aligned with the app's grouped outer/inner corner hierarchy
 * while keeping M3 Expressive press/selection corner morphing intact.
 */
@Composable
fun rememberSegmentedListItemShapes(
    isFirst: Boolean,
    isLast: Boolean,
): ListItemShapes {
    val dashboardTheme = LocalDashboardTheme.current
    val index = when {
        isFirst && isLast -> 0
        isFirst -> 0
        isLast -> 2
        else -> 1
    }
    val count = if (isFirst && isLast) 1 else 3
    val base = ListItemDefaults.segmentedShapes(index = index, count = count)
    val restShape = groupedCardShape(
        isFirst = isFirst,
        isLast = isLast,
        topOuterRadius = dashboardTheme.groupTopCornerRadius,
        bottomOuterRadius = dashboardTheme.groupBottomCornerRadius,
        innerRadius = dashboardTheme.groupInnerCornerRadius,
    )
    return remember(base, restShape) {
        base.copy(shape = restShape)
    }
}

/** Standard tonal color configuration for [AppSegmentedListItem]. */
@Composable
fun appSegmentedListItemColors(
    containerColor: Color = LocalDashboardTheme.current.cardContainerColor,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    supportingContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    selectedContainerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    selectedContentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
): ListItemColors = ListItemDefaults.segmentedColors(
    containerColor = containerColor,
    contentColor = contentColor,
    supportingContentColor = supportingContentColor,
    disabledContainerColor = containerColor.copy(alpha = 0.6f),
    disabledContentColor = contentColor.copy(alpha = 0.5f),
    disabledSupportingContentColor = supportingContentColor.copy(alpha = 0.5f),
    selectedContainerColor = selectedContainerColor,
    selectedContentColor = selectedContentColor,
    selectedSupportingContentColor = selectedContentColor.copy(alpha = 0.85f),
)

/**
 * Expressive uniform clickable row backed by M3 1.5.0 [SegmentedListItem], with grouped corner
 * morphing, tonal surface container colors, and standardized spacing.
 */
@Composable
fun AppSegmentedListItem(
    onClick: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean? = null,
    colors: ListItemColors = appSegmentedListItemColors(),
    leadingContent: @Composable (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
    supportingContent: @Composable (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(
        horizontal = LocalAppDimensions.current.spacing.card,
        vertical = LocalAppDimensions.current.spacing.md,
    ),
    content: @Composable () -> Unit,
) {
    val shapes = rememberSegmentedListItemShapes(isFirst = isFirst, isLast = isLast)
    val bottomGap = if (isLast) 0.dp else ListItemDefaults.SegmentedGap
    val itemModifier = modifier
        .fillMaxWidth()
        .padding(bottom = bottomGap)

    if (selected != null) {
        SegmentedListItem(
            selected = selected,
            onClick = onClick,
            shapes = shapes,
            modifier = itemModifier,
            enabled = enabled,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            supportingContent = supportingContent,
            colors = colors,
            contentPadding = contentPadding,
            content = content,
        )
    } else {
        SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            modifier = itemModifier,
            enabled = enabled,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            supportingContent = supportingContent,
            colors = colors,
            contentPadding = contentPadding,
            content = content,
        )
    }
}

/**
 * Interactive stacked custom-slot card with M3 Expressive corner shape morphing on press or drag,
 * tonal `surfaceContainer` background, and spring press/lift feedback.
 */
@Composable
fun AppGroupedCard(
    onClick: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    isDragging: Boolean = false,
    bottomGap: Dp? = null,
    containerColor: Color = LocalDashboardTheme.current.cardContainerColor,
    draggedContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    shape: Shape? = null,
    colors: CardColors? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable ColumnScope.() -> Unit,
) {
    val dims = LocalAppDimensions.current
    val resolvedBottomGap = bottomGap ?: if (isLast) 0.dp else dims.cardDimensions.stackedGap
    val isPressed by interactionSource.collectIsPressedAsState()
    val resolvedShape = shape ?: rememberExpressiveGroupedCardShape(
        isFirst = isFirst,
        isLast = isLast,
        isPressed = isPressed,
        isSelected = selected,
        isDragging = isDragging,
    )
    val animatedContainerColor by animateColorAsState(
        targetValue = if (isDragging) draggedContainerColor else containerColor,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "groupedCardContainerColor",
    )
    val cardScale by animateFloatAsState(
        targetValue = when {
            isDragging -> 1.02f
            enabled && isPressed -> 0.985f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = 0.85f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "groupedCardScale",
    )
    val animatedElevation by animateDpAsState(
        targetValue = if (isDragging) 10.dp else dims.cardDimensions.elevation,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "groupedCardDragElevation",
    )
    val safeElevation = animatedElevation.coerceAtLeast(0.dp)
    val resolvedColors = colors ?: CardDefaults.cardColors(
        containerColor = animatedContainerColor,
        contentColor = contentColor,
        disabledContainerColor = animatedContainerColor,
        disabledContentColor = contentColor,
    )

    Card(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = resolvedBottomGap)
            .graphicsLayer {
                scaleX = cardScale
                scaleY = cardScale
            },
        shape = resolvedShape,
        colors = resolvedColors,
        elevation = CardDefaults.cardElevation(
            defaultElevation = safeElevation,
            disabledElevation = safeElevation,
        ),
        interactionSource = interactionSource,
        content = content,
    )
}

/** Non-clickable stacked container card matching [AppGroupedCard] tonal surface and corner geometry. */
@Composable
fun AppGroupedStaticCard(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    containerColor: Color = LocalDashboardTheme.current.cardContainerColor,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    shape: Shape = groupedCardShape(
        isFirst = isFirst,
        isLast = isLast,
        topOuterRadius = LocalDashboardTheme.current.groupTopCornerRadius,
        bottomOuterRadius = LocalDashboardTheme.current.groupBottomCornerRadius,
        innerRadius = LocalDashboardTheme.current.groupInnerCornerRadius,
    ),
    content: @Composable ColumnScope.() -> Unit,
) {
    val dims = LocalAppDimensions.current
    val bottomGap = if (isLast) 0.dp else dims.cardDimensions.stackedGap
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = bottomGap),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = dims.cardDimensions.elevation),
        content = content,
    )
}

/** Standard rounded container badge for leading icons and symbols inside list cards. */
@Composable
fun AppIconBadge(
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = LocalAppDimensions.current.iconSizes.badgeContainer,
    cornerRadius: Dp = LocalAppDimensions.current.radii.badge,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .size(size)
            .background(backgroundColor, RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** Expressive shape-morphing [LoadingIndicator] replacing generic circular progress spinners. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    LoadingIndicator(
        modifier = modifier,
        color = color,
    )
}

/** Contained variant of M3 Expressive [LoadingIndicator] for surface-highlighted busy states. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppContainedLoadingIndicator(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    indicatorColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    ContainedLoadingIndicator(
        modifier = modifier,
        containerColor = containerColor,
        indicatorColor = indicatorColor,
    )
}

/**
 * M3 1.5.0 Expressive connected single-selection button group built on [ToggleButton] and
 * [ButtonGroupDefaults] connected morphing shapes.
 */
@Composable
fun <T> AppConnectedButtonGroup(
    options: List<T>,
    selectedOption: T,
    onOptionSelected: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable (T, Boolean) -> Unit)? = null,
    showCheckmarkOnSelected: Boolean = true,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            val checked = option == selectedOption
            val shapes = when {
                options.size == 1 -> FilledTonalToggleButtonDefaults.shapesFor(FilledTonalToggleButtonDefaults.size)
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            ToggleButton(
                checked = checked,
                onCheckedChange = { onOptionSelected(option) },
                modifier = Modifier
                    .weight(1f)
                    .semantics { role = Role.RadioButton },
                shapes = shapes,
                colors = FilledTonalToggleButtonDefaults.colors(),
                contentPadding = PaddingValues(
                    horizontal = if (options.size >= 4) 6.dp else 10.dp,
                    vertical = 8.dp,
                ),
            ) {
                if (leadingIcon != null) {
                    leadingIcon(option, checked)
                } else if (checked && showCheckmarkOnSelected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .size(FilledTonalToggleButtonDefaults.IconSize),
                    )
                }
                Text(
                    text = label(option),
                    style = if (checked) {
                        MaterialTheme.typography.labelLargeEmphasized
                    } else {
                        MaterialTheme.typography.labelLarge
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** M3 Expressive [Switch] displaying a check icon inside the thumb when checked. */
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = if (checked) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                )
            }
        } else {
            null
        },
    )
}

/** Standardized overflow [DropdownMenu] with tonal M3 Expressive container styling. */
@Composable
fun AppOverflowMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dashboardTheme = LocalDashboardTheme.current
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        offset = DpOffset(x = dashboardTheme.menuOffsetX, y = dashboardTheme.menuOffsetY),
        modifier = modifier.width(dashboardTheme.menuWidth),
        shape = MaterialTheme.shapes.large,
        containerColor = dashboardTheme.menuContainerColor,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
        content = content,
    )
}

/** Standardized overflow [DropdownMenuItem] reading padding and text style from [LocalDashboardTheme]. */
@Composable
fun AppOverflowMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val dashboardTheme = LocalDashboardTheme.current
    DropdownMenuItem(
        text = { Text(text = text, style = dashboardTheme.menuItemTextStyle) },
        onClick = onClick,
        modifier = modifier,
        trailingIcon = trailingIcon,
        contentPadding = PaddingValues(
            horizontal = dashboardTheme.menuItemHorizontalPadding,
            vertical = dashboardTheme.menuItemVerticalPadding,
        ),
    )
}
