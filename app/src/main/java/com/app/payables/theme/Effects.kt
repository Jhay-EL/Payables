package com.app.payables.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Applies M3 Expressive spring press feedback driven by [MaterialTheme.motionScheme]'s
 * `fastSpatialSpec()` to cards sharing [interactionSource].
 */
@Composable
fun Modifier.pressableCard(
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    pressedScale: Float = 0.985f,
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "cardScale",
    )

    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Animates the corner radii of a grouped card using [MaterialTheme.motionScheme]'s
 * `fastSpatialSpec()`, morphing corners when pressed or selected.
 */
@Composable
fun rememberExpressiveGroupedCardShape(
    isFirst: Boolean,
    isLast: Boolean,
    isPressed: Boolean,
    isSelected: Boolean = false,
    isDragging: Boolean = false,
    topOuterRadius: Dp = LocalDashboardTheme.current.groupTopCornerRadius,
    bottomOuterRadius: Dp = LocalDashboardTheme.current.groupBottomCornerRadius,
    innerRadius: Dp = LocalDashboardTheme.current.groupInnerCornerRadius,
    pressedRadius: Dp = LocalAppDimensions.current.radii.groupPressed,
    selectedRadius: Dp = LocalAppDimensions.current.radii.lg,
): RoundedCornerShape {
    val cornerSpec = remember {
        spring<Dp>(
            dampingRatio = 0.92f,
            stiffness = Spring.StiffnessMedium,
        )
    }

    val targetTop = when {
        isDragging -> topOuterRadius
        isPressed -> pressedRadius
        isSelected -> selectedRadius
        isFirst -> topOuterRadius
        else -> innerRadius
    }
    val targetBottom = when {
        isDragging -> bottomOuterRadius
        isPressed -> pressedRadius
        isSelected -> selectedRadius
        isLast -> bottomOuterRadius
        else -> innerRadius
    }

    val topRadius by animateDpAsState(
        targetValue = targetTop,
        animationSpec = cornerSpec,
        label = "groupedCardTopCorner",
    )
    val bottomRadius by animateDpAsState(
        targetValue = targetBottom,
        animationSpec = cornerSpec,
        label = "groupedCardBottomCorner",
    )
    val safeTop = topRadius.coerceAtLeast(0.dp)
    val safeBottom = bottomRadius.coerceAtLeast(0.dp)

    return RoundedCornerShape(
        topStart = safeTop,
        topEnd = safeTop,
        bottomStart = safeBottom,
        bottomEnd = safeBottom,
    )
}

private data class RadialGlowBrushes(
    val topStartBrush: Brush,
    val upperEndBrush: Brush,
    val bottomEndBrush: Brush,
)

internal fun hasVisibleBackdropGlow(palette: AppGradientPalette): Boolean =
    palette.topStartGlow.alpha > 0.001f ||
        palette.upperEndGlow.alpha > 0.001f ||
        palette.bottomEndGlow.alpha > 0.001f

private fun createMeshBrushes(
    palette: AppGradientPalette,
    meshSize: Size,
    layoutDirection: LayoutDirection,
): RadialGlowBrushes {
    val maxDim = maxOf(meshSize.width, meshSize.height)
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val topStartX = meshSize.width * if (isRtl) 0.86f else 0.14f
    val upperEndX = meshSize.width * if (isRtl) 0.08f else 0.92f
    val bottomEndX = meshSize.width * if (isRtl) 0.24f else 0.76f
    return RadialGlowBrushes(
        topStartBrush = createRadialMeshGlowBrush(
            color = palette.topStartGlow,
            center = Offset(topStartX, meshSize.height * 0.06f),
            radius = maxDim * 0.85f,
        ),
        upperEndBrush = createRadialMeshGlowBrush(
            color = palette.upperEndGlow,
            center = Offset(upperEndX, meshSize.height * 0.24f),
            radius = maxDim * 0.72f,
        ),
        bottomEndBrush = createRadialMeshGlowBrush(
            color = palette.bottomEndGlow,
            center = Offset(bottomEndX, meshSize.height * 0.96f),
            radius = maxDim * 0.68f,
        ),
    )
}

/**
 * Renders the app-wide Material 3 atmospheric radial mesh backdrop using [palette].
 * Smooth four-stop radial falloffs are cached with [drawWithCache] to avoid Mach banding
 * and eliminate per-frame allocations across screen transitions and scrolling.
 */
fun Modifier.appGradientBackground(
    palette: AppGradientPalette,
): Modifier = this.drawWithCache {
    val maxDim = maxOf(size.width, size.height)
    if (maxDim <= 0f || !hasVisibleBackdropGlow(palette)) {
        return@drawWithCache onDrawBehind {
            drawRect(color = palette.base)
        }
    }

    val brushes = createMeshBrushes(palette, size, layoutDirection)
    onDrawBehind {
        drawRect(color = palette.base)
        drawRect(brush = brushes.topStartBrush)
        drawRect(brush = brushes.upperEndBrush)
        drawRect(brush = brushes.bottomEndBrush)
    }
}

private fun createRadialMeshGlowBrush(
    color: Color,
    center: Offset,
    radius: Float,
): Brush = Brush.radialGradient(
    colorStops = arrayOf(
        0.0f to color,
        0.35f to color.copy(alpha = color.alpha * 0.56f),
        0.68f to color.copy(alpha = color.alpha * 0.18f),
        1.0f to Color.Transparent,
    ),
    center = center,
    radius = radius,
)

/**
 * Animates and remembers the effective [AppGradientPalette], scaling glows smoothly to zero
 * when [enabled] is `false`.
 */
@Composable
fun rememberAnimatedBackdropPalette(
    enabled: Boolean,
    palette: AppGradientPalette,
    label: String = "backdropGlowIntensity",
): AppGradientPalette {
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val colorSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val glowIntensity by animateFloatAsState(
        targetValue = if (enabled) 1f else 0f,
        animationSpec = effectsSpec,
        label = label,
    )
    val animatedBase by animateColorAsState(
        targetValue = palette.base,
        animationSpec = colorSpec,
        label = "${label}Base",
    )
    val animatedTopStart by animateColorAsState(
        targetValue = palette.topStartGlow,
        animationSpec = colorSpec,
        label = "${label}TopStart",
    )
    val animatedUpperEnd by animateColorAsState(
        targetValue = palette.upperEndGlow,
        animationSpec = colorSpec,
        label = "${label}UpperEnd",
    )
    val animatedBottomEnd by animateColorAsState(
        targetValue = palette.bottomEndGlow,
        animationSpec = colorSpec,
        label = "${label}BottomEnd",
    )
    if (glowIntensity <= 0.001f) {
        return remember(animatedBase) {
            AppGradientPalette(
                base = animatedBase,
                topStartGlow = Color.Transparent,
                upperEndGlow = Color.Transparent,
                bottomEndGlow = Color.Transparent,
            )
        }
    }
    val animatedPalette = remember(animatedBase, animatedTopStart, animatedUpperEnd, animatedBottomEnd) {
        AppGradientPalette(
            base = animatedBase,
            topStartGlow = animatedTopStart,
            upperEndGlow = animatedUpperEnd,
            bottomEndGlow = animatedBottomEnd,
        )
    }
    return remember(animatedPalette, glowIntensity) {
        if (glowIntensity >= 0.999f) animatedPalette else animatedPalette.withGlowIntensity(glowIntensity)
    }
}

/**
 * Applies [palette] via [appGradientBackground] when glow stops are visible, or falls back to
 * a plain background fill when settled off so no gradient shader work runs.
 */
fun Modifier.appGradientBackgroundOrSolid(palette: AppGradientPalette): Modifier =
    if (hasVisibleBackdropGlow(palette)) {
        this.appGradientBackground(palette)
    } else {
        this.background(palette.base)
    }

/**
 * Animates between [palette]'s adaptive radial mesh gradient when [enabled] is `true` and a solid
 * [AppGradientPalette.base] fill when [enabled] is `false`, skipping gradient shader work once
 * settled off.
 */
@Composable
fun Modifier.animatedAppGradientBackground(
    enabled: Boolean,
    palette: AppGradientPalette,
    label: String = "backdropGlowIntensity",
): Modifier {
    val effectivePalette = rememberAnimatedBackdropPalette(
        enabled = enabled,
        palette = palette,
        label = label,
    )
    return this.appGradientBackgroundOrSolid(effectivePalette)
}

/**
 * Reports the current window Y position of the composable on every global positioning pass.
 * Drives scroll-position-aware [AppHeroTitle] and [AppCollapsingTopBar] fade transitions.
 */
fun Modifier.windowYReporter(onPositionChanged: (Int) -> Unit): Modifier =
    this.onGloballyPositioned { coordinates ->
        onPositionChanged(coordinates.positionInWindow().y.toInt())
    }

/**
 * Computes a `0..1` fade progress for a hero content title as the screen scrolls toward the top bar.
 */
@Composable
fun rememberFadeToTopBarProgress(
    initialWindowY: Int?,
    currentWindowY: Int,
    appBarThresholdDp: Dp? = null,
    fadeDistanceDp: Dp = 48.dp,
    isScrolledPastTitle: Boolean = false,
): Float {
    if (isScrolledPastTitle) return 1f
    if (initialWindowY == null) return 0f
    val density = LocalDensity.current
    val fadeStartPx = initialWindowY.toFloat()
    val fadeRangePx = if (appBarThresholdDp != null) {
        val appBarThresholdPx = with(density) { appBarThresholdDp.toPx() }
        (fadeStartPx - appBarThresholdPx).coerceAtLeast(1f)
    } else {
        with(density) { fadeDistanceDp.toPx() }.coerceAtLeast(1f)
    }
    val clamped = (fadeStartPx - currentWindowY.toFloat()) / fadeRangePx
    return clamped.coerceIn(0f, 1f)
}

/**
 * Maps the content fade progress to the top app bar title alpha so that the bar title appears
 * only after [appearAfterFraction] of the content title has faded.
 */
fun computeTopBarAlphaFromContentFade(
    contentFadeProgress: Float,
    appearAfterFraction: Float = 0.9f,
): Float {
    val start = appearAfterFraction.coerceIn(0f, 0.9999f)
    val t = (contentFadeProgress - start) / (1f - start)
    return t.coerceIn(0f, 1f)
}

/**
 * Applies a subtle "fade up" transform: slight downward translation in dp and scale reduction
 * driven by a `0..1` [progress] value.
 */
@Composable
fun Modifier.fadeUpTransform(
    progress: Float,
    maxTranslationY: Dp = 12.dp,
    maxScaleReduction: Float = 0.02f,
): Modifier {
    val density = LocalDensity.current
    val maxTranslationPx = with(density) { maxTranslationY.toPx() }
    val clampedProgress = progress.coerceIn(0f, 1f)
    return this.graphicsLayer {
        translationY = maxTranslationPx * clampedProgress
        val scale = 1f - (maxScaleReduction * clampedProgress)
        scaleX = scale
        scaleY = scale
    }
}
