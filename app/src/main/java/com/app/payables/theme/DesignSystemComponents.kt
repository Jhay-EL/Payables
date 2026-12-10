@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.theme

import androidx.compose.animation.core.Spring
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DatePickerColors
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBoxScope
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemElevation
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ripple
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetDefaults
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TimePickerDialogDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay

// DesignSystemComponents.kt
// M3 Expressive UI primitives binding screens directly to `LocalAppDimensions`,
// `LocalDashboardTheme`, `AppShapes`, `AppTypography`, `MotionScheme`, and `Effects.kt`.

/** Returns clean bottom content clearance combining system navigation bar insets and edge spacing. */
@Composable
fun appBarScreenBottomPadding(
    extra: Dp = LocalAppDimensions.current.spacing.appBarBottomClearance,
): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + extra

/** Remembers a pinned single-row [TopAppBarScrollBehavior] that tracks scrolled overlap. */
@Composable
fun rememberPinnedTopBarScrollBehavior(): TopAppBarScrollBehavior =
    TopAppBarDefaults.pinnedScrollBehavior()

/**
 * Full-bleed edge-to-edge [Scaffold] hosting Material 3 Expressive Top App Bars cleanly above
 * scrollable content over the app's background or tonal surface fill without edge overlays.
 */
@Composable
fun AppTopBarScaffold(
    topBar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val scaffoldModifier = if (scrollBehavior != null) {
        modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
    } else {
        modifier
    }

    Scaffold(
        modifier = scaffoldModifier,
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            Box(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = spacing.md),
            ) {
                snackbarHost()
            }
        },
        topBar = topBar,
        content = content,
    )
}

/** Morphing M3 Expressive navigation button used inside Material 3 Top App Bars. */
@Composable
fun AppTopBarBackButton(
    onClick: () -> Unit,
    contentDescription: String = "Back",
    icon: ImageVector = Icons.AutoMirrored.Filled.ArrowBack,
) {
    AppIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
        )
    }
}

/**
 * Transparent Top App Bar color configuration keeping the bar's background steady over the adaptive
 * M3 backdrop at rest and when scrolled without shifting container color.
 */
@Composable
fun appTransparentTopAppBarColors(
    containerColor: Color = Color.Transparent,
    scrolledContainerColor: Color = containerColor,
    navigationIconContentColor: Color = MaterialTheme.colorScheme.onSurface,
    titleContentColor: Color = MaterialTheme.colorScheme.onSurface,
    actionIconContentColor: Color = MaterialTheme.colorScheme.onSurface,
    subtitleContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
): TopAppBarColors = TopAppBarDefaults.topAppBarColors(
    containerColor = containerColor,
    scrolledContainerColor = scrolledContainerColor,
    navigationIconContentColor = navigationIconContentColor,
    titleContentColor = titleContentColor,
    actionIconContentColor = actionIconContentColor,
    subtitleContentColor = subtitleContentColor,
)

@Stable
class CollapsingTitleState internal constructor(
    fadeProgressState: State<Float>,
    topBarAlphaState: State<Float>,
    val onWindowYChanged: (Int) -> Unit,
) {
    val fadeProgress: Float by fadeProgressState
    val topBarAlpha: Float by topBarAlphaState
}

/**
 * Remembers scroll-fade state linking a collapsing hero title ([AppHeroTitle]) with
 * [AppCollapsingTopBar], computing [CollapsingTitleState.fadeProgress] and
 * [CollapsingTitleState.topBarAlpha] lazily via `derivedStateOf` so scrolling outside the fade
 * window does not trigger recomposition.
 */
@Composable
fun rememberCollapsingTitleState(
    key: Any? = Unit,
    appearAfterFraction: Float = 0.9f,
    isScrolledPastTitle: Boolean = false,
): CollapsingTitleState {
    val titleInitialY = remember(key) { mutableStateOf<Int?>(null) }
    val titleWindowY = remember(key) { mutableIntStateOf(Int.MAX_VALUE) }
    val scrolledPastState = rememberUpdatedState(isScrolledPastTitle)
    val fadeRangePx = with(LocalDensity.current) { 48.dp.toPx() }.coerceAtLeast(1f)

    return remember(key, fadeRangePx, appearAfterFraction) {
        val fadeProgressState = derivedStateOf {
            if (scrolledPastState.value) {
                1f
            } else {
                val initialY = titleInitialY.value
                if (initialY == null) {
                    0f
                } else {
                    ((initialY.toFloat() - titleWindowY.intValue.toFloat()) / fadeRangePx)
                        .coerceIn(0f, 1f)
                }
            }
        }
        val topBarAlphaState = derivedStateOf {
            computeTopBarAlphaFromContentFade(
                contentFadeProgress = fadeProgressState.value,
                appearAfterFraction = appearAfterFraction,
            )
        }
        CollapsingTitleState(
            fadeProgressState = fadeProgressState,
            topBarAlphaState = topBarAlphaState,
        ) { y ->
            if (titleInitialY.value == null) titleInitialY.value = y
            if (titleWindowY.intValue != y) titleWindowY.intValue = y
        }
    }
}

/**
 * Classic Payables pinned single-row [TopAppBar] staying continuously transparent above [AppHeroTitle]
 * and revealing the [title] cleanly as content scrolls up without changing bar background color.
 */
@Composable
fun AppCollapsingTopBar(
    title: String,
    topBarAlpha: Float,
    scrollBehavior: TopAppBarScrollBehavior,
    onBack: (() -> Unit)? = null,
    backContentDescription: String = "Back",
    actions: @Composable RowScope.() -> Unit = {},
) {
    AppCollapsingTopBarImpl(
        title = title,
        isTitleVisible = topBarAlpha >= 0.5f,
        modifier = Modifier.graphicsLayer { alpha = topBarAlpha },
        scrollBehavior = scrollBehavior,
        onBack = onBack,
        backContentDescription = backContentDescription,
        actions = actions,
    )
}

/**
 * Scroll-coupled Material 3 collapsing [TopAppBar] matching the Dashboard's sequential
 * fade-through and shared-axis motion driven by [titleTransitionState].
 */
@Composable
fun AppCollapsingTopBar(
    title: String,
    titleTransitionState: State<DashboardTitleTransitionState>,
    scrollBehavior: TopAppBarScrollBehavior,
    onBack: (() -> Unit)? = null,
    backContentDescription: String = "Back",
    forceTitleVisible: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val isScrolledBarTitleVisible by remember(titleTransitionState) {
        derivedStateOf { titleTransitionState.value.topBarAlpha >= 0.5f }
    }
    AppCollapsingTopBarImpl(
        title = title,
        isTitleVisible = forceTitleVisible || isScrolledBarTitleVisible,
        modifier = Modifier.dashboardTopBarTitleMotion(
            transitionState = titleTransitionState,
            forceVisible = forceTitleVisible,
        ),
        scrollBehavior = scrollBehavior,
        onBack = onBack,
        backContentDescription = backContentDescription,
        actions = actions,
    )
}

@Composable
private fun AppCollapsingTopBarImpl(
    title: String,
    isTitleVisible: Boolean,
    modifier: Modifier,
    scrollBehavior: TopAppBarScrollBehavior,
    onBack: (() -> Unit)?,
    backContentDescription: String,
    actions: @Composable RowScope.() -> Unit,
) {
    TopAppBar(
        scrollBehavior = scrollBehavior,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .then(if (!isTitleVisible) Modifier.clearAndSetSemantics {} else Modifier)
                    .then(modifier),
            )
        },
        navigationIcon = {
            if (!LocalSuppressTopBarBackButton.current) {
                onBack?.let {
                    AppTopBarBackButton(
                        onClick = it,
                        contentDescription = backContentDescription,
                    )
                }
            }
        },
        actions = actions,
        colors = appTransparentTopAppBarColors(),
    )
}

/**
 * Large collapsing screen title positioned cleanly inside scrollable screen content (`32.dp` top /
 * `64.dp` bottom metrics) with scroll-position anchor (`windowYReporter`) and `fadeUpTransform`.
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
    val (titleTextStyle) = LocalDashboardTheme.current
    Column(modifier = modifier) {
        Box(modifier = Modifier.windowYReporter(onWindowYChanged))
        Column(modifier = Modifier.fadeUpTransform(progress = fadeProgress)) {
            Text(
                text = text,
                style = titleTextStyle,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 1f - fadeProgress),
                modifier = Modifier
                    .then(if (fadeProgress >= 0.95f) Modifier.clearAndSetSemantics {} else Modifier)
                    .padding(top = topPadding, bottom = bottomPadding),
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

/**
 * Large collapsing hero title matching the Dashboard's sequential fade-through, left-anchored
 * scale, and upward glide without recomposing on scroll frames.
 */
@Composable
fun AppHeroTitle(
    text: String,
    titleTransitionState: State<DashboardTitleTransitionState>,
    modifier: Modifier = Modifier,
    topPadding: Dp = LocalAppDimensions.current.titleDimensions.payablesTitleTopPadding,
    bottomPadding: Dp = LocalAppDimensions.current.titleDimensions.payablesTitleToOverviewSpacing,
) {
    val (titleTextStyle) = LocalDashboardTheme.current
    val hideHeroSemantics by remember(titleTransitionState) {
        derivedStateOf { titleTransitionState.value.heroAlpha < 0.05f }
    }
    Text(
        text = text,
        style = titleTextStyle,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .then(if (hideHeroSemantics) Modifier.clearAndSetSemantics {} else Modifier)
            .dashboardHeroTitleMotion(titleTransitionState)
            .padding(top = topPadding, bottom = bottomPadding),
    )
}

/**
 * Compact single-row Material 3 Expressive [TopAppBar] (`64.dp`) for contextual Edit/Selection
 * modes and tabbed workspaces.
 */
@Composable
fun AppCompactTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backContentDescription: String = "Back",
    backIcon: ImageVector = Icons.AutoMirrored.Filled.ArrowBack,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    colors: TopAppBarColors = appTransparentTopAppBarColors(),
    scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        modifier = modifier,
        navigationIcon = navigationIcon ?: onBack?.let { click ->
            {
                AppTopBarBackButton(
                    onClick = click,
                    contentDescription = backContentDescription,
                    icon = backIcon,
                )
            }
        } ?: {},
        actions = actions,
        colors = colors,
        scrollBehavior = scrollBehavior,
    )
}

/**
 * Compressed trailing Material 3 Expressive overflow menu button (`MoreVert` with morphing shapes)
 * anchoring an [AppOverflowMenu] list of choices on the top-right edge of a Top App Bar.
 */
@Composable
fun AppTopBarOverflowMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "More options",
    menuContent: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier = modifier) {
        AppIconButton(
            onClick = { onExpandedChange(!expanded) },
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = contentDescription,
            )
        }
        AppOverflowMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            content = menuContent,
        )
    }
}

/**
 * Morphing Material 3 Search Top App Bar replacing the standard top header cleanly when Search
 * mode activates, placing Back navigation, focused query input, and Clear/Submit actions on top.
 */
@Composable
fun AppSearchTopAppBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    closeContentDescription: String = "Close search",
    onSubmit: (() -> Unit)? = null,
    trailingActions: @Composable RowScope.() -> Unit = {},
) {
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        awaitFrame()
        focusRequester.requestFocus()
    }

    with(LocalAppDimensions.current) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = spacing.md, vertical = spacing.xs),
        ) {
            val frostedGlass = rememberFrostedCardsEnabled()
            Surface(
                shape = CircleShape,
                color = if (frostedGlass) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = if (frostedGlass) 0.dp else cardDimensions.topBarElevation,
                shadowElevation = if (frostedGlass) 0.dp else 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .then(
                        if (frostedGlass) {
                            Modifier.frostedGlassCard(shape = CircleShape, emphasized = true)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppTopBarBackButton(
                        onClick = onClose,
                        contentDescription = closeContentDescription,
                    )
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = spacing.xs)
                            .focusRequester(focusRequester),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { onSubmit?.invoke() },
                        ),
                        decorationBox = { innerTextField ->
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = placeholder,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                    if (query.isNotEmpty()) {
                        AppIconButton(
                            onClick = { onQueryChange("") },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Clear search",
                            )
                        }
                    }
                    trailingActions()
                }
            }
        }
    }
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
): ListItemShapes = with(LocalDashboardTheme.current) {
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
        topOuterRadius = groupTopCornerRadius,
        bottomOuterRadius = groupBottomCornerRadius,
        innerRadius = groupInnerCornerRadius,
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
 * Returns a [CardElevation] with zero elevation across all interaction states so translucent
 * frosted cards never show Material elevation shadows inside their clipped bounds.
 */
@Composable
fun zeroCardElevation(): CardElevation = CardDefaults.cardElevation(
    defaultElevation = 0.dp,
    pressedElevation = 0.dp,
    focusedElevation = 0.dp,
    hoveredElevation = 0.dp,
    draggedElevation = 0.dp,
    disabledElevation = 0.dp,
)

/** Returns a zero-elevation [ListItemElevation] across all interaction states for frosted rows. */
@Composable
private fun zeroListItemElevation(): ListItemElevation = ListItemDefaults.elevation(
    elevation = 0.dp,
    draggedElevation = 0.dp,
)

/**
 * Expressive uniform clickable row backed by M3 1.5.0 [SegmentedListItem], with grouped corner
 * morphing, frosted glass acrylic support, and standardized spacing.
 */
/**
 * CompositionLocal set to `true` while an enclosing card ([AppGroupedCard],
 * [AppSegmentedListItem], or [AppGroupedStaticCard]) is being tapped and held.
 * Consumed by [AppHoldMarqueeText] to smoothly scroll ellipsized sublabels.
 */
val LocalCardHeld = compositionLocalOf { false }

@Composable
private fun rememberCardHeldState(isPressed: Boolean): Boolean {
    var isHeld by remember { mutableStateOf(false) }
    LaunchedEffect(isPressed) {
        if (isPressed) {
            delay(250.milliseconds)
            isHeld = true
        } else {
            isHeld = false
        }
    }
    return isHeld
}

/**
 * Single-line text that truncates with `"..."` at rest and smoothly scrolls horizontally
 * (marquee animation) when its enclosing card is tapped and held so the user can read the
 * full text.
 */
@Composable
fun AppHoldMarqueeText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    isHeld: Boolean = LocalCardHeld.current,
) {
    var hasOverflow by remember(text) { mutableStateOf(false) }
    val animateMarquee = isHeld && hasOverflow

    Text(
        text = text,
        modifier = if (animateMarquee) {
            modifier.basicMarquee(
                iterations = Int.MAX_VALUE,
                repeatDelayMillis = 600,
                initialDelayMillis = 0,
                velocity = 56.dp,
            )
        } else {
            modifier
        },
        color = color,
        style = style,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = 1,
        softWrap = !animateMarquee,
        overflow = if (animateMarquee) TextOverflow.Clip else TextOverflow.Ellipsis,
        onTextLayout = { result ->
            if (!animateMarquee) {
                hasOverflow = result.hasVisualOverflow
            }
        },
    )
}

@Composable
fun AppSegmentedListItem(
    onClick: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean? = null,
    frostedGlass: Boolean = rememberFrostedCardsEnabled(),
    frostedTintColor: Color? = null,
    colors: ListItemColors = appSegmentedListItemColors(),
    leadingContent: @Composable (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
    supportingContent: @Composable (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(
        horizontal = LocalAppDimensions.current.spacing.card,
        vertical = LocalAppDimensions.current.spacing.md,
    ),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable () -> Unit,
) {
    val shapes = rememberSegmentedListItemShapes(isFirst = isFirst, isLast = isLast)
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHeld = rememberCardHeldState(isPressed)
    val frostedShape = if (frostedGlass) {
        rememberExpressiveGroupedCardShape(
            isFirst = isFirst,
            isLast = isLast,
            isPressed = isPressed,
            isSelected = selected == true,
        )
    } else {
        null
    }
    val resolvedShapes = if (frostedShape != null) {
        remember(shapes, frostedShape) {
            shapes.copy(
                shape = frostedShape,
                pressedShape = frostedShape,
                selectedShape = frostedShape,
                focusedShape = frostedShape,
                hoveredShape = frostedShape,
                draggedShape = frostedShape,
            )
        }
    } else {
        shapes
    }
    val resolvedColors = if (frostedGlass) {
        remember(colors) {
            ListItemColors(
                containerColor = Color.Transparent,
                contentColor = colors.contentColor,
                leadingContentColor = colors.leadingContentColor,
                trailingContentColor = colors.trailingContentColor,
                overlineContentColor = colors.overlineContentColor,
                supportingContentColor = colors.supportingContentColor,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = colors.disabledContentColor,
                disabledLeadingContentColor = colors.disabledLeadingContentColor,
                disabledTrailingContentColor = colors.disabledTrailingContentColor,
                disabledOverlineContentColor = colors.disabledOverlineContentColor,
                disabledSupportingContentColor = colors.disabledSupportingContentColor,
                selectedContainerColor = Color.Transparent,
                selectedContentColor = colors.selectedContentColor,
                selectedLeadingContentColor = colors.selectedLeadingContentColor,
                selectedTrailingContentColor = colors.selectedTrailingContentColor,
                selectedOverlineContentColor = colors.selectedOverlineContentColor,
                selectedSupportingContentColor = colors.selectedSupportingContentColor,
                draggedContainerColor = Color.Transparent,
                draggedContentColor = colors.draggedContentColor,
                draggedLeadingContentColor = colors.draggedLeadingContentColor,
                draggedTrailingContentColor = colors.draggedTrailingContentColor,
                draggedOverlineContentColor = colors.draggedOverlineContentColor,
                draggedSupportingContentColor = colors.draggedSupportingContentColor,
            )
        }
    } else {
        colors
    }
    val effectiveTint = frostedTintColor ?: if (selected == true) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        null
    }
    val bottomGap = if (isLast) 0.dp else ListItemDefaults.SegmentedGap
    val itemModifier = modifier
        .fillMaxWidth()
        .padding(bottom = bottomGap)
        .then(
            if (frostedGlass && (frostedShape != null)) {
                Modifier.frostedGlassCard(
                    shape = frostedShape,
                    customTintColor = effectiveTint,
                )
            } else {
                Modifier
            },
        )

    CompositionLocalProvider(LocalCardHeld provides isHeld) {
        if (selected != null) {
            SegmentedListItem(
                selected = selected,
                onClick = onClick,
                shapes = resolvedShapes,
                modifier = itemModifier,
                enabled = enabled,
                leadingContent = leadingContent,
                trailingContent = trailingContent,
                supportingContent = supportingContent,
                colors = resolvedColors,
                elevation = if (frostedGlass) zeroListItemElevation() else ListItemDefaults.elevation(),
                contentPadding = contentPadding,
                interactionSource = interactionSource,
                content = content,
            )
        } else {
            SegmentedListItem(
                onClick = onClick,
                shapes = resolvedShapes,
                modifier = itemModifier,
                enabled = enabled,
                leadingContent = leadingContent,
                trailingContent = trailingContent,
                supportingContent = supportingContent,
                colors = resolvedColors,
                elevation = if (frostedGlass) zeroListItemElevation() else ListItemDefaults.elevation(),
                contentPadding = contentPadding,
                interactionSource = interactionSource,
                content = content,
            )
        }
    }
}

/**
 * Interactive stacked custom-slot card with M3 Expressive corner shape morphing on press or drag,
 * tonal `surfaceContainer` background, and spring press/lift feedback.
 */
private val GroupedCardScaleSpec = spring<Float>(
    dampingRatio = 0.85f,
    stiffness = Spring.StiffnessMedium,
)

private val GroupedCardElevationSpec = spring<Dp>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMedium,
)

@Composable
fun AppGroupedCard(
    onClick: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    isDragging: Boolean = false,
    frostedGlass: Boolean = rememberFrostedCardsEnabled(),
    bottomGap: Dp? = null,
    containerColor: Color = LocalDashboardTheme.current.cardContainerColor,
    draggedContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    shape: Shape? = null,
    colors: CardColors? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = with(LocalAppDimensions.current) {
    val resolvedBottomGap = bottomGap ?: if (isLast) 0.dp else cardDimensions.stackedGap
    val isPressed by interactionSource.collectIsPressedAsState()
    var disabledPressed by remember { mutableStateOf(false) }
    val isHeld = rememberCardHeldState(if (enabled) isPressed else disabledPressed)
    val resolvedShape = shape ?: rememberExpressiveGroupedCardShape(
        isFirst = isFirst,
        isLast = isLast,
        isPressed = isPressed,
        isSelected = selected,
        isDragging = isDragging,
    )
    val animatedContainerColor by rememberLazyAnimatedColor(
        targetValue = if (isDragging) draggedContainerColor else containerColor,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    val cardScaleState = rememberLazyAnimatedFloat(
        targetValue = when {
            isDragging -> 1.02f
            enabled && isPressed -> 0.985f
            else -> 1f
        },
        animationSpec = GroupedCardScaleSpec,
    )
    val elevationState = rememberLazyAnimatedDp(
        targetValue = when {
            frostedGlass -> if (isDragging) 6.dp else 0.dp
            isDragging -> 10.dp
            else -> cardDimensions.elevation
        },
        animationSpec = GroupedCardElevationSpec,
    )
    val safeElevation = if (frostedGlass) {
        0.dp
    } else {
        elevationState.value.coerceAtLeast(0.dp)
    }
    val resolvedColors = colors ?: CardDefaults.cardColors(
        containerColor = if (frostedGlass) Color.Transparent else animatedContainerColor,
        contentColor = contentColor,
        disabledContainerColor = if (frostedGlass) Color.Transparent else animatedContainerColor,
        disabledContentColor = contentColor,
    )
    val resolvedElevation = if (frostedGlass) {
        zeroCardElevation()
    } else {
        CardDefaults.cardElevation(
            defaultElevation = safeElevation,
            disabledElevation = safeElevation,
        )
    }
    val baseCardModifier = modifier
        .fillMaxWidth()
        .padding(bottom = resolvedBottomGap)
        .graphicsLayer {
            val scale = cardScaleState.value
            scaleX = scale
            scaleY = scale
            if (frostedGlass) {
                val shadowPx = elevationState.value.coerceAtLeast(0.dp).toPx()
                if (shadowPx > 0f) {
                    shadowElevation = shadowPx
                    this.shape = resolvedShape
                    clip = false
                    ambientShadowColor = Color.Black.copy(alpha = 0.16f)
                    spotShadowColor = Color.Black.copy(alpha = 0.22f)
                }
            }
        }
        .then(
            if (frostedGlass) {
                Modifier.frostedGlassCard(
                    shape = resolvedShape,
                    isDragging = isDragging,
                )
            } else {
                Modifier
            },
        )

    CompositionLocalProvider(LocalCardHeld provides isHeld) {
        if (enabled) {
            Card(
                modifier = baseCardModifier,
                shape = resolvedShape,
                colors = resolvedColors,
                elevation = resolvedElevation,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            interactionSource = interactionSource,
                            indication = ripple(),
                            enabled = true,
                            onClick = onClick,
                            onLongClick = onLongClick ?: {},
                        ),
                    content = content,
                )
            }
        } else {
            Card(
                modifier = baseCardModifier.pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        disabledPressed = true
                        try {
                            waitForUpOrCancellation()
                        } finally {
                            disabledPressed = false
                        }
                    }
                },
                shape = resolvedShape,
                colors = resolvedColors,
                elevation = resolvedElevation,
                content = content,
            )
        }
    }
}

/** Non-clickable stacked container card matching [AppGroupedCard] frosted/tonal surface and corner geometry. */
@Composable
fun AppGroupedStaticCard(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    frostedGlass: Boolean = rememberFrostedCardsEnabled(),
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
) = with(LocalAppDimensions.current) {
    val bottomGap = if (isLast) 0.dp else cardDimensions.stackedGap
    val defaultContainer = LocalDashboardTheme.current.cardContainerColor
    val customTint = if (frostedGlass && (containerColor != defaultContainer)) containerColor else null
    var isPressed by remember { mutableStateOf(false) }
    val isHeld = rememberCardHeldState(isPressed)
    CompositionLocalProvider(LocalCardHeld provides isHeld) {
        Card(
            modifier = modifier
                .fillMaxWidth()
                .padding(bottom = bottomGap)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        isPressed = true
                        try {
                            waitForUpOrCancellation()
                        } finally {
                            isPressed = false
                        }
                    }
                }
                .then(
                    if (frostedGlass) {
                        Modifier.frostedGlassCard(
                            shape = shape,
                            customTintColor = customTint,
                        )
                    } else {
                        Modifier
                    },
                ),
            shape = shape,
            colors = CardDefaults.cardColors(
                containerColor = if (frostedGlass) Color.Transparent else containerColor,
                contentColor = contentColor,
            ),
            elevation = if (frostedGlass) {
                zeroCardElevation()
            } else {
                CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
            },
            content = content,
        )
    }
}

/** Standard rounded container badge for leading icons and symbols inside list cards. */
@Composable
fun AppIconBadge(
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = LocalAppDimensions.current.iconSizes.badgeContainer,
    cornerRadius: Dp = LocalAppDimensions.current.radii.badge,
    frostedGlass: Boolean = rememberFrostedCardIconsEnabled(),
    content: @Composable BoxScope.() -> Unit,
) {
    val badgeShape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (frostedGlass && backgroundColor != Color.Transparent) {
                    Modifier.frostedGlassIconBadge(
                        shape = badgeShape,
                        tintColor = backgroundColor,
                    )
                } else {
                    Modifier.background(backgroundColor, badgeShape)
                }
            ),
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
    optionEnabled: (T) -> Boolean = { true },
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            val checked = option == selectedOption
            val itemEnabled = optionEnabled(option)
            val shapes = when {
                options.size == 1 -> FilledTonalToggleButtonDefaults.shapesFor(FilledTonalToggleButtonDefaults.size)
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            AppToggleButton(
                checked = checked,
                onCheckedChange = {
                    if (itemEnabled) onOptionSelected(option)
                },
                enabled = itemEnabled,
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

/** Standardized overflow [DropdownMenu] adapting between frosted acrylic glass and tonal M3 Expressive styling. */
@Composable
fun AppOverflowMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    frostedGlass: Boolean = rememberFrostedMenusEnabled(),
    content: @Composable ColumnScope.() -> Unit,
) {
    with(LocalDashboardTheme.current) {
        AppDropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            offset = DpOffset(x = menuOffsetX, y = menuOffsetY),
            modifier = modifier.width(menuWidth),
            shape = MaterialTheme.shapes.large,
            frostedGlass = frostedGlass,
            content = content,
        )
    }
}

@Composable
private fun rememberCapturedBackdropBlur(
    active: Boolean,
    blurRadius: Dp = 48.dp,
): BlurredBackdropSnapshot? {
    val backdropState = LocalAcrylicBackdrop.current
    val isInInspectionMode = LocalInspectionMode.current
    val density = LocalDensity.current
    val blurPx = with(density) { blurRadius.toPx() }
    var snapshot by remember { mutableStateOf<BlurredBackdropSnapshot?>(null) }
    val pendingSeqRef = remember { intArrayOf(0) }

    SideEffect {
        if (active && !isInInspectionMode && (backdropState != null) && (snapshot == null) && (pendingSeqRef[0] == 0)) {
            pendingSeqRef[0] = backdropState.armCapture()
        }
    }

    LaunchedEffect(active, backdropState, blurPx, isInInspectionMode) {
        if (!active || isInInspectionMode || (backdropState == null)) {
            snapshot = null
            pendingSeqRef[0] = 0
        } else {
            val targetSeq = if (pendingSeqRef[0] > 0) {
                pendingSeqRef[0]
            } else {
                backdropState.armCapture()
            }
            snapshot = backdropState.captureBlurredBackdrop(blurPx, requestedSeq = targetSeq)
        }
    }
    return if (active) snapshot else null
}

/**
 * Standardized [DropdownMenu] adapting between frosted acrylic glass with strong localized backdrop
 * blur and tonal M3 Expressive styling.
 */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    shape: Shape = MaterialTheme.shapes.large,
    frostedGlass: Boolean = rememberFrostedMenusEnabled(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val menuContainerColor = LocalDashboardTheme.current.menuContainerColor
    val borderBrush = if (frostedGlass) rememberFrostedMenuBorderBrush() else null
    val blurredSnapshot = rememberCapturedBackdropBlur(
        active = frostedGlass && expanded,
        blurRadius = 48.dp,
    )
    val menuOriginState = remember { mutableStateOf(Offset.Zero) }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        offset = offset,
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    menuOriginState.value = coords.positionOnScreen()
                }
            }
            .then(
                if (frostedGlass) {
                    Modifier.frostedGlassMenu(
                        shape = shape,
                        blurredSnapshot = blurredSnapshot,
                    ) { menuOriginState.value }
                } else {
                    Modifier
                },
            ),
        shape = shape,
        containerColor = if (frostedGlass) Color.Transparent else menuContainerColor,
        tonalElevation = if (frostedGlass) 0.dp else MenuDefaults.TonalElevation,
        shadowElevation = if (frostedGlass) 0.dp else MenuDefaults.ShadowElevation,
        border = borderBrush?.let { BorderStroke(1.dp, it) },
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
        content = content,
    )
}

/**
 * Standardized [ExposedDropdownMenu] adapting between frosted acrylic glass with strong localized
 * backdrop blur and tonal M3 Expressive styling.
 */
@Composable
fun ExposedDropdownMenuBoxScope.AppExposedDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    frostedGlass: Boolean = rememberFrostedMenusEnabled(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val menuContainerColor = LocalDashboardTheme.current.menuContainerColor
    val borderBrush = if (frostedGlass) rememberFrostedMenuBorderBrush() else null
    val blurredSnapshot = rememberCapturedBackdropBlur(
        active = frostedGlass && expanded,
        blurRadius = 48.dp,
    )
    val menuOriginState = remember { mutableStateOf(Offset.Zero) }
    ExposedDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    menuOriginState.value = coords.positionOnScreen()
                }
            }
            .then(
                if (frostedGlass) {
                    Modifier.frostedGlassMenu(
                        shape = shape,
                        blurredSnapshot = blurredSnapshot,
                    ) { menuOriginState.value }
                } else {
                    Modifier
                },
            ),
        shape = shape,
        containerColor = if (frostedGlass) Color.Transparent else menuContainerColor,
        tonalElevation = if (frostedGlass) 0.dp else MenuDefaults.TonalElevation,
        shadowElevation = if (frostedGlass) 0.dp else MenuDefaults.ShadowElevation,
        border = borderBrush?.let { BorderStroke(1.dp, it) },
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
    with(LocalDashboardTheme.current) {
        DropdownMenuItem(
            text = { Text(text = text, style = menuItemTextStyle) },
            onClick = onClick,
            modifier = modifier,
            trailingIcon = trailingIcon,
            contentPadding = PaddingValues(
                horizontal = menuItemHorizontalPadding,
                vertical = menuItemVerticalPadding,
            ),
        )
    }
}

/**
 * Root container displaying the adaptive Material 3 atmospheric radial mesh backdrop behind a
 * transparent surface while preserving [colorScheme]'s `onBackground` as the default content
 * color for child composables.
 */
@Composable
fun AppBackdropSurface(
    modifier: Modifier = Modifier,
    useGradient: Boolean = true,
    gradientPreset: AppGradientPreset = AppGradientPreset.Adaptive,
    colorScheme: ColorScheme = MaterialTheme.colorScheme,
    isDarkTheme: Boolean = LocalIsDarkTheme.current,
    content: @Composable () -> Unit,
) {
    val palette = remember(colorScheme, isDarkTheme, gradientPreset) {
        resolveAppGradientPalette(
            colorScheme = colorScheme,
            isDarkTheme = isDarkTheme,
            preset = gradientPreset,
        )
    }
    val animatedPalette = rememberAnimatedBackdropPalette(
        enabled = useGradient,
        palette = palette,
    )
    val effectivePalette = if (isDarkTheme) {
        animatedPalette
            .copy(base = lerp(animatedPalette.base, Color(0xFF06070B), 0.55f))
            .withGlowIntensity(0.76f)
    } else {
        animatedPalette.copy(
            base = lerp(animatedPalette.base, colorScheme.surfaceDim, 0.25f),
        )
    }
    val acrylicBackdropState = rememberAcrylicBackdropState()
    val backdropLayer = rememberGraphicsLayer()
    val scaledCaptureLayer = rememberGraphicsLayer()
    val isInInspectionMode = LocalInspectionMode.current
    acrylicBackdropState.currentPalette = effectivePalette
    acrylicBackdropState.backdropLayer = backdropLayer
    acrylicBackdropState.scaledCaptureLayer = scaledCaptureLayer
    CompositionLocalProvider(LocalAcrylicBackdrop provides acrylicBackdropState) {
        Surface(
            modifier = modifier
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        acrylicBackdropState.surfaceOriginOnScreen = coords.positionOnScreen()
                        acrylicBackdropState.surfaceSize = IntSize(coords.size.width, coords.size.height)
                    }
                }
                .drawWithContent {
                    if (!isInInspectionMode &&
                        acrylicBackdropState.needsBackdropRecord &&
                        (size.width >= 1f) &&
                        (size.height >= 1f)
                    ) {
                        backdropLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(backdropLayer)
                        val dsW = (size.width / 8f).roundToInt()
                            .coerceIn(24, size.width.roundToInt().coerceAtLeast(1))
                        val dsH = (size.height / 8f).roundToInt()
                            .coerceIn(24, size.height.roundToInt().coerceAtLeast(1))
                        scaledCaptureLayer.record(size = IntSize(dsW, dsH)) {
                            scale(
                                scaleX = dsW.toFloat() / size.width,
                                scaleY = dsH.toFloat() / size.height,
                                pivot = Offset.Zero,
                            ) {
                                drawLayer(backdropLayer)
                            }
                        }
                        acrylicBackdropState.scaledCaptureWidth = dsW
                        acrylicBackdropState.scaledCaptureHeight = dsH
                        acrylicBackdropState.scaledSourceWidth = size.width.roundToInt()
                        acrylicBackdropState.scaledSourceHeight = size.height.roundToInt()
                        acrylicBackdropState.captureOriginOnScreen = acrylicBackdropState.surfaceOriginOnScreen
                        acrylicBackdropState.recordedSequence++
                    } else {
                        drawContent()
                    }
                }
                .cachedAppGradientBackgroundOrSolid(effectivePalette),
            color = Color.Transparent,
            contentColor = colorScheme.onBackground,
            content = content,
        )
    }
}

private class AnimatedMorphShape(
    private val restingShape: CornerBasedShape,
    private val activeShape: CornerBasedShape,
    private val fractionState: State<Float>,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val t = fractionState.value
        val lerpCorner = { start: CornerSize, end: CornerSize ->
            val a = start.toPx(size, density)
            val b = end.toPx(size, density)
            CornerSize(a + ((b - a) * t))
        }
        return RoundedCornerShape(
            topStart = lerpCorner(restingShape.topStart, activeShape.topStart),
            topEnd = lerpCorner(restingShape.topEnd, activeShape.topEnd),
            bottomEnd = lerpCorner(restingShape.bottomEnd, activeShape.bottomEnd),
            bottomStart = lerpCorner(restingShape.bottomStart, activeShape.bottomStart),
        ).createOutline(size, layoutDirection, density)
    }
}

@Composable
private fun rememberAnimatedMorphShape(
    restingShape: Shape,
    activeShape: Shape,
    active: Boolean,
): Shape {
    val fractionState = rememberLazyAnimatedFloat(
        targetValue = if (active) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    if ((restingShape is CornerBasedShape) && (activeShape is CornerBasedShape)) {
        return remember(restingShape, activeShape) {
            AnimatedMorphShape(
                restingShape = restingShape,
                activeShape = activeShape,
                fractionState = fractionState,
            )
        }
    }
    return if (active) activeShape else restingShape
}

@Composable
private fun FrostedPillSurface(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    shape: Shape,
    contentColor: Color,
    textStyle: TextStyle,
    minWidth: Dp,
    minHeight: Dp,
    contentPadding: PaddingValues,
    tintColor: Color?,
    emphasized: Boolean,
    subtle: Boolean,
    role: Role,
    interactionSource: MutableInteractionSource,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .semantics { this.role = role }
            .frostedGlassButton(
                shape = shape,
                tintColor = tintColor,
                emphasized = emphasized,
                subtle = subtle,
                enabled = enabled,
            ),
        enabled = enabled,
        shape = shape,
        color = Color.Transparent,
        contentColor = contentColor,
        shadowElevation = 0.dp,
        interactionSource = interactionSource,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            ProvideTextStyle(value = textStyle) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minWidth = minWidth, minHeight = minHeight)
                        .padding(contentPadding),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    content = content,
                )
            }
        }
    }
}

/**
 * Primary action button adapting between luminous frosted acrylic pill styling when
 * [frostedGlass] is enabled and Material 3 Expressive filled [Button] styling otherwise.
 */
@Composable
fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shapes: ButtonShapes = ButtonDefaults.shapes(),
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
    tintColor: Color? = null,
    frostedGlass: Boolean = rememberFrostedButtonsEnabled(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit,
) {
    if (!frostedGlass) {
        Button(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            shapes = shapes,
            colors = colors,
            elevation = elevation,
            border = border,
            contentPadding = contentPadding,
            interactionSource = interactionSource,
            content = content,
        )
        return
    }
    val pressed by interactionSource.collectIsPressedAsState()
    val animatedShape = rememberAnimatedMorphShape(
        restingShape = shapes.shape,
        activeShape = shapes.pressedShape,
        active = pressed,
    )
    val effectiveTint = tintColor ?: colors.containerColor
    val resolvedContentColor = if (enabled) colors.contentColor else colors.disabledContentColor
    FrostedPillSurface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = animatedShape,
        contentColor = resolvedContentColor,
        textStyle = MaterialTheme.typography.labelLarge,
        minWidth = ButtonDefaults.MinWidth,
        minHeight = ButtonDefaults.MinHeight,
        contentPadding = contentPadding,
        tintColor = effectiveTint,
        emphasized = true,
        subtle = false,
        role = Role.Button,
        interactionSource = interactionSource,
        content = content,
    )
}

/**
 * Action text button adapting between a subtle translucent frosted glass capsule and a standard
 * Material 3 Expressive [TextButton].
 */
@Composable
fun AppTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shapes: ButtonShapes = ButtonDefaults.shapes(),
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    tintColor: Color? = null,
    frostedGlass: Boolean = rememberFrostedButtonsEnabled(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit,
) {
    if (!frostedGlass) {
        TextButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            shapes = shapes,
            colors = colors,
            contentPadding = contentPadding,
            interactionSource = interactionSource,
            content = content,
        )
        return
    }
    val pressed by interactionSource.collectIsPressedAsState()
    val animatedShape = rememberAnimatedMorphShape(
        restingShape = shapes.shape,
        activeShape = shapes.pressedShape,
        active = pressed,
    )
    val resolvedContentColor = if (enabled) colors.contentColor else colors.disabledContentColor
    FrostedPillSurface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = animatedShape,
        contentColor = resolvedContentColor,
        textStyle = MaterialTheme.typography.labelLarge,
        minWidth = ButtonDefaults.MinWidth,
        minHeight = ButtonDefaults.MinHeight,
        contentPadding = contentPadding,
        tintColor = tintColor,
        emphasized = false,
        subtle = true,
        role = Role.Button,
        interactionSource = interactionSource,
        content = content,
    )
}

/**
 * Icon button adapting between a circular frosted glass bubble and Material 3 Expressive
 * [IconButton].
 */
@Composable
fun AppIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shapes: IconButtonShapes = IconButtonDefaults.shapes(),
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    tintColor: Color? = null,
    subtle: Boolean = true,
    frostedGlass: Boolean = rememberFrostedButtonsEnabled(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable () -> Unit,
) {
    if (!frostedGlass) {
        IconButton(
            onClick = onClick,
            shapes = shapes,
            modifier = modifier,
            enabled = enabled,
            colors = colors,
            interactionSource = interactionSource,
            content = content,
        )
        return
    }
    val pressed by interactionSource.collectIsPressedAsState()
    val animatedShape = rememberAnimatedMorphShape(
        restingShape = shapes.shape,
        activeShape = shapes.pressedShape,
        active = pressed,
    )
    val resolvedContentColor = if (enabled) colors.contentColor else colors.disabledContentColor
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { role = Role.Button },
        enabled = enabled,
        shape = animatedShape,
        color = Color.Transparent,
        contentColor = resolvedContentColor,
        shadowElevation = 0.dp,
        interactionSource = interactionSource,
    ) {
        Box(
            modifier = Modifier
                .size(IconButtonDefaults.smallContainerSize())
                .frostedGlassButton(
                    shape = animatedShape,
                    tintColor = tintColor,
                    emphasized = !subtle,
                    subtle = subtle,
                    enabled = enabled,
                ),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides resolvedContentColor) {
                content()
            }
        }
    }
}

/**
 * Filled tonal icon button adapting between an emphasized frosted glass bubble and Material 3
 * Expressive [FilledTonalIconButton].
 */
@Composable
fun AppFilledTonalIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shapes: IconButtonShapes = IconButtonDefaults.shapes(),
    colors: IconButtonColors = IconButtonDefaults.filledTonalIconButtonColors(),
    frostedGlass: Boolean = rememberFrostedButtonsEnabled(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable () -> Unit,
) {
    if (!frostedGlass) {
        FilledTonalIconButton(
            onClick = onClick,
            shapes = shapes,
            modifier = modifier,
            enabled = enabled,
            colors = colors,
            interactionSource = interactionSource,
            content = content,
        )
        return
    }
    AppIconButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shapes = shapes,
        colors = colors,
        tintColor = null,
        subtle = false,
        frostedGlass = true,
        interactionSource = interactionSource,
        content = content,
    )
}

/**
 * Toggle pill button adapting between frosted acrylic glass and Material 3 Expressive [ToggleButton].
 */
@Composable
fun AppToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shapes: ToggleButtonShapes = FilledTonalToggleButtonDefaults.shapesFor(FilledTonalToggleButtonDefaults.size),
    colors: ToggleButtonColors = FilledTonalToggleButtonDefaults.colors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    frostedGlass: Boolean = rememberFrostedButtonsEnabled(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit,
) {
    if (!frostedGlass) {
        ToggleButton(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
            shapes = shapes,
            colors = colors,
            contentPadding = contentPadding,
            interactionSource = interactionSource,
            content = content,
        )
        return
    }
    val pressed by interactionSource.collectIsPressedAsState()
    val targetShape = when {
        pressed -> shapes.pressedShape
        checked -> shapes.checkedShape
        else -> shapes.shape
    }
    val animatedShape = rememberAnimatedMorphShape(
        restingShape = shapes.shape,
        activeShape = targetShape,
        active = pressed || checked,
    )
    val resolvedContentColor = when {
        !enabled -> colors.disabledContentColor
        checked -> colors.checkedContentColor
        else -> colors.contentColor
    }
    FrostedPillSurface(
        onClick = { onCheckedChange(!checked) },
        modifier = modifier,
        enabled = enabled,
        shape = animatedShape,
        contentColor = resolvedContentColor,
        textStyle = MaterialTheme.typography.labelLarge,
        minWidth = ButtonDefaults.MinWidth,
        minHeight = ButtonDefaults.MinHeight,
        contentPadding = contentPadding,
        tintColor = if (checked) colors.checkedContainerColor else null,
        emphasized = checked,
        subtle = !checked,
        role = Role.Checkbox,
        interactionSource = interactionSource,
        content = content,
    )
}

@Stable
private class FrostedDialogBackdropState(
    val frostedGlass: Boolean,
    val blurredSnapshot: BlurredBackdropSnapshot?,
    val effectiveBlurredBehind: Boolean,
    val dialogOriginState: MutableState<Offset>,
    val onWindowBlurApplied: (Boolean) -> Unit,
) {
    @Composable
    fun Modifier.applyModifier(shape: Shape): Modifier =
        if (!frostedGlass) {
            this
        } else {
            this
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        dialogOriginState.value = coords.positionOnScreen()
                    }
                }
                .frostedGlassDialog(
                    shape = shape,
                    blurredBehind = effectiveBlurredBehind,
                    blurredSnapshot = blurredSnapshot,
                    overlayOriginProvider = { dialogOriginState.value },
                )
        }
}

@Composable
private fun rememberFrostedDialogBackdrop(
    frostedGlass: Boolean,
    blurRadius: Dp = 72.dp,
): FrostedDialogBackdropState {
    val crossWindowBlur = rememberCrossWindowBlurEnabled()
    val hasBackdropState = LocalAcrylicBackdrop.current != null
    val blurredSnapshot = rememberCapturedBackdropBlur(
        active = frostedGlass,
        blurRadius = blurRadius,
    )
    var windowBlurActive by remember(frostedGlass, crossWindowBlur) {
        mutableStateOf(frostedGlass && crossWindowBlur)
    }
    val dialogOriginState = remember { mutableStateOf(Offset.Zero) }
    val effectiveBlurredBehind = if (hasBackdropState) {
        blurredSnapshot != null
    } else {
        windowBlurActive
    }
    return FrostedDialogBackdropState(
        frostedGlass = frostedGlass,
        blurredSnapshot = blurredSnapshot,
        effectiveBlurredBehind = effectiveBlurredBehind,
        dialogOriginState = dialogOriginState,
        onWindowBlurApplied = { applied ->
            if (windowBlurActive != applied) {
                windowBlurActive = applied
            }
        },
    )
}

/**
 * Alert dialog adapting between frosted glass acrylic styling with specular border and standard
 * Material 3 [AlertDialog].
 */
@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties(),
    frostedGlass: Boolean = rememberFrostedSheetsAndDialogsEnabled(),
) {
    val dialogBackdrop = rememberFrostedDialogBackdrop(frostedGlass = frostedGlass)
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            val applied = rememberApplyDialogWindowBlur(enabled = frostedGlass, blurRadius = 64.dp)
            SideEffect {
                dialogBackdrop.onWindowBlurApplied(applied)
            }
            CompositionLocalProvider(LocalInFrostedOverlay provides frostedGlass) {
                confirmButton()
            }
        },
        modifier = with(dialogBackdrop) { modifier.applyModifier(shape) },
        dismissButton = dismissButton?.let { dismiss ->
            {
                CompositionLocalProvider(LocalInFrostedOverlay provides frostedGlass) {
                    dismiss()
                }
            }
        },
        icon = icon,
        title = title,
        text = text?.let { body ->
            {
                CompositionLocalProvider(LocalInFrostedOverlay provides frostedGlass) {
                    body()
                }
            }
        },
        shape = shape,
        containerColor = if (frostedGlass) Color.Transparent else containerColor,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = if (frostedGlass) 0.dp else tonalElevation,
        properties = properties,
    )
}

/**
 * Date picker dialog adapting between frosted glass acrylic styling and standard Material 3
 * [DatePickerDialog]. Callers should also pass `containerColor = Color.Transparent` inside
 * [DatePickerDefaults.colors] when frosted sheets/dialogs are enabled.
 */
@Composable
fun AppDatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    shape: Shape = DatePickerDefaults.shape,
    tonalElevation: Dp = DatePickerDefaults.TonalElevation,
    colors: DatePickerColors = DatePickerDefaults.colors(),
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    frostedGlass: Boolean = rememberFrostedSheetsAndDialogsEnabled(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val dialogBackdrop = rememberFrostedDialogBackdrop(frostedGlass = frostedGlass)
    DatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            val applied = rememberApplyDialogWindowBlur(enabled = frostedGlass, blurRadius = 64.dp)
            SideEffect {
                dialogBackdrop.onWindowBlurApplied(applied)
            }
            CompositionLocalProvider(LocalInFrostedOverlay provides frostedGlass) {
                confirmButton()
            }
        },
        modifier = with(dialogBackdrop) { modifier.applyModifier(shape) },
        dismissButton = dismissButton?.let { dismiss ->
            {
                CompositionLocalProvider(LocalInFrostedOverlay provides frostedGlass) {
                    dismiss()
                }
            }
        },
        shape = shape,
        tonalElevation = if (frostedGlass) 0.dp else tonalElevation,
        colors = if (frostedGlass) colors.copy(containerColor = Color.Transparent) else colors,
        properties = properties,
        content = {
            CompositionLocalProvider(LocalInFrostedOverlay provides frostedGlass) {
                content()
            }
        },
    )
}

/**
 * Time picker dialog adapting between frosted glass acrylic styling and standard Material 3
 * [TimePickerDialog].
 */
@Composable
fun AppTimePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    modeToggleButton: @Composable (() -> Unit)? = null,
    dismissButton: @Composable (() -> Unit)? = null,
    shape: Shape = TimePickerDialogDefaults.shape,
    containerColor: Color = TimePickerDialogDefaults.containerColor,
    frostedGlass: Boolean = rememberFrostedSheetsAndDialogsEnabled(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val dialogBackdrop = rememberFrostedDialogBackdrop(frostedGlass = frostedGlass)
    TimePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            val applied = rememberApplyDialogWindowBlur(enabled = frostedGlass, blurRadius = 64.dp)
            SideEffect {
                dialogBackdrop.onWindowBlurApplied(applied)
            }
            CompositionLocalProvider(LocalInFrostedOverlay provides frostedGlass) {
                confirmButton()
            }
        },
        title = {
            CompositionLocalProvider(LocalInFrostedOverlay provides frostedGlass) {
                title()
            }
        },
        modifier = with(dialogBackdrop) { modifier.applyModifier(shape) },
        properties = properties,
        modeToggleButton = modeToggleButton?.let { toggle ->
            {
                CompositionLocalProvider(LocalInFrostedOverlay provides frostedGlass) {
                    toggle()
                }
            }
        },
        dismissButton = dismissButton?.let { dismiss ->
            {
                CompositionLocalProvider(LocalInFrostedOverlay provides frostedGlass) {
                    dismiss()
                }
            }
        },
        shape = shape,
        containerColor = if (frostedGlass) Color.Transparent else containerColor,
        content = {
            CompositionLocalProvider(LocalInFrostedOverlay provides frostedGlass) {
                content()
            }
        },
    )
}

/**
 * Modal bottom sheet adapting between frosted glass acrylic styling with a top catchlight border
 * and standard Material 3 [ModalBottomSheet].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    ),
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    sheetGesturesEnabled: Boolean = true,
    shape: Shape = topSheetShape(LocalAppDimensions.current.radii.sheetTop),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    tonalElevation: Dp = 0.dp,
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.modalWindowInsets },
    properties: ModalBottomSheetProperties = ModalBottomSheetDefaults.properties,
    frostedGlass: Boolean = rememberFrostedSheetsAndDialogsEnabled(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val crossWindowBlur = rememberCrossWindowBlurEnabled()
    val fallbackBlurredSnapshot = rememberCapturedBackdropBlur(
        active = frostedGlass && !crossWindowBlur,
        blurRadius = 52.dp,
    )
    val sheetOriginState = remember { mutableStateOf(Offset.Zero) }
    val resolvedScrimColor = if (frostedGlass && crossWindowBlur) {
        Color.Black.copy(alpha = 0.46f)
    } else {
        scrimColor
    }
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        sheetMaxWidth = sheetMaxWidth,
        sheetGesturesEnabled = sheetGesturesEnabled,
        shape = shape,
        containerColor = if (frostedGlass) Color.Transparent else containerColor,
        contentColor = contentColor,
        tonalElevation = if (frostedGlass) 0.dp else tonalElevation,
        scrimColor = resolvedScrimColor,
        dragHandle = if (frostedGlass) null else dragHandle,
        contentWindowInsets = if (frostedGlass) {
            { WindowInsets(0, 0, 0, 0) }
        } else {
            contentWindowInsets
        },
        properties = properties,
    ) {
        if (frostedGlass) {
            val blurredBehind = rememberApplyDialogWindowBlur(enabled = true, blurRadius = 52.dp)
            CompositionLocalProvider(LocalInFrostedOverlay provides true) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                sheetOriginState.value = coords.positionOnScreen()
                            }
                        }
                        .frostedGlassSheet(
                            shape = shape,
                            blurredBehind = blurredBehind,
                            blurredSnapshot = if (!blurredBehind) fallbackBlurredSnapshot else null,
                        ) { sheetOriginState.value }
                        .windowInsetsPadding(contentWindowInsets()),
                ) {
                    if (dragHandle != null) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            dragHandle()
                        }
                    }
                    content()
                }
            }
        } else {
            content()
        }
    }
}
