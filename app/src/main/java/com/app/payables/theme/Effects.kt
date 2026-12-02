package com.app.payables.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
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

/**
 * Reports the current window Y position of the composable on every global positioning pass.
 * Useful for driving scroll-position-aware hero title and top-bar fade transitions.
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
