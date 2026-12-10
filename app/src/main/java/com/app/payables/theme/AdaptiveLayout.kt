package com.app.payables.theme

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import androidx.window.layout.WindowMetricsCalculator
import kotlinx.coroutines.CancellationException

// AdaptiveLayout.kt
// Centralized window size class and Jetpack WindowManager folding posture detection.

enum class AppWindowWidthClass {
    /** < 600dp (phones and folded foldable cover screens). */
    Compact,

    /** 600dp.and .839dp (unfolded foldables in portrait and small tablets). */
    Medium,

    /** >= 840dp (unfolded foldables in landscape and large tablets). */
    Expanded,
}

enum class AppWindowHeightClass {
    /** < 480dp (landscape phones and short split windows). */
    Compact,

    /** 480dp. and .899dp (standard portrait phones and unfolded foldables). */
    Medium,

    /** >= 900dp (tall portrait unfolded screens and tablets). */
    Expanded,
}

enum class FoldablePosture {
    Flat,

    /** Half-opened or separating along a vertical crease (left / right panes). */
    Book,

    /** Half-opened or separating along a horizontal crease (top / bottom panes). */
    Tabletop,
}

@Immutable
data class HingeGeometry(
    val boundsDp: DpRect = DpRect(0.dp, 0.dp, 0.dp, 0.dp),
    val isSeparating: Boolean = false,
    val isVertical: Boolean = false,
    val isHorizontal: Boolean = false,
    val isOccluding: Boolean = false,
) {
    val widthDp: Dp get() = (boundsDp.right - boundsDp.left).coerceAtLeast(0.dp)
    val heightDp: Dp get() = (boundsDp.bottom - boundsDp.top).coerceAtLeast(0.dp)
}

@Immutable
data class AdaptiveLayoutInfo(
    val widthDp: Dp = 412.dp,
    val heightDp: Dp = 915.dp,
    val widthClass: AppWindowWidthClass = AppWindowWidthClass.Compact,
    val heightClass: AppWindowHeightClass = AppWindowHeightClass.Medium,
    val posture: FoldablePosture = FoldablePosture.Flat,
    val hinge: HingeGeometry = HingeGeometry(),
) {
    val isCompactWidth: Boolean get() = widthClass == AppWindowWidthClass.Compact

    /**
     * True when the screen can comfortably host a two-pane master-detail layout (unfolded
     * foldables and tablets). Excludes Compact-height windows such as regular phones in landscape.
     */
    val isDualPane: Boolean
        get() = (heightClass != AppWindowHeightClass.Compact) && (
            (widthClass != AppWindowWidthClass.Compact) ||
                ((posture == FoldablePosture.Book) && (widthDp >= 500.dp))
            )

    val isExpandedWidth: Boolean get() = widthClass == AppWindowWidthClass.Expanded

    /** True when the device is half-opened horizontally in tabletop posture with valid hinge bounds. */
    val isTabletop: Boolean
        get() = (posture == FoldablePosture.Tabletop) &&
            hinge.isHorizontal &&
            (hinge.boundsDp.top > 120.dp) &&
            ((heightDp - hinge.boundsDp.bottom) > 120.dp)
}

val LocalAdaptiveLayoutInfo = compositionLocalOf { AdaptiveLayoutInfo() }

/**
 * When true, [AppCollapsingTopBar] omits its navigation back button (used for top-level
 * detail panes in two-pane layouts where the master pane already provides navigation).
 */
val LocalSuppressTopBarBackButton = compositionLocalOf { false }

/**
 * Classifies window dimensions and folding features into [AdaptiveLayoutInfo].
 * Extracted as a pure helper so it can be unit-tested independently of Android UI.
 */
fun computeAdaptiveLayoutInfo(
    widthDp: Dp,
    heightDp: Dp,
    hingeBoundsDp: DpRect? = null,
    isSeparating: Boolean = false,
    isVerticalFold: Boolean = false,
    isHorizontalFold: Boolean = false,
    isHalfOpened: Boolean = false,
    isOccluding: Boolean = false,
): AdaptiveLayoutInfo {
    val widthClass = when {
        widthDp < 600.dp -> AppWindowWidthClass.Compact
        widthDp < 840.dp -> AppWindowWidthClass.Medium
        else -> AppWindowWidthClass.Expanded
    }
    val heightClass = when {
        heightDp < 480.dp -> AppWindowHeightClass.Compact
        heightDp < 900.dp -> AppWindowHeightClass.Medium
        else -> AppWindowHeightClass.Expanded
    }

    val posture = when {
        (isHalfOpened || isSeparating) && isVerticalFold -> FoldablePosture.Book
        (isHalfOpened || isSeparating) && isHorizontalFold -> FoldablePosture.Tabletop
        else -> FoldablePosture.Flat
    }

    val hinge = hingeBoundsDp?.let {
        HingeGeometry(
            boundsDp = it,
            isSeparating = isSeparating,
            isVertical = isVerticalFold,
            isHorizontal = isHorizontalFold,
            isOccluding = isOccluding,
        )
    } ?: HingeGeometry()

    return AdaptiveLayoutInfo(
        widthDp = widthDp,
        heightDp = heightDp,
        widthClass = widthClass,
        heightClass = heightClass,
        posture = posture,
        hinge = hinge,
    )
}

@Composable
fun rememberAdaptiveLayoutInfo(activity: ComponentActivity): AdaptiveLayoutInfo {
    val density = LocalDensity.current
    val containerSize = LocalWindowInfo.current.containerSize
    val fallbackBounds = remember(activity, containerSize) {
        if ((containerSize.width > 0) && (containerSize.height > 0)) {
            null
        } else {
            WindowMetricsCalculator.getOrCreate().computeCurrentWindowMetrics(activity).bounds
        }
    }
    val widthDp = if (containerSize.width > 0) {
        with(density) { containerSize.width.toDp() }
    } else {
        with(density) { (fallbackBounds?.width() ?: 0).toDp() }
    }
    val heightDp = if (containerSize.height > 0) {
        with(density) { containerSize.height.toDp() }
    } else {
        with(density) { (fallbackBounds?.height() ?: 0).toDp() }
    }

    val windowLayoutInfo by produceState<WindowLayoutInfo?>(
        initialValue = null,
        key1 = activity,
    ) {
        try {
            WindowInfoTracker.getOrCreate(activity)
                .windowLayoutInfo(activity)
                .collect { info -> value = info }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            value = null
        }
    }

    val foldingFeature = remember(windowLayoutInfo) {
        windowLayoutInfo?.displayFeatures?.firstNotNullOfOrNull { it as? FoldingFeature }
    }

    return remember(widthDp, heightDp, foldingFeature, density) {
        val hingeBoundsDp = foldingFeature?.bounds?.let { rect ->
            with(density) {
                DpRect(
                    left = rect.left.toDp(),
                    top = rect.top.toDp(),
                    right = rect.right.toDp(),
                    bottom = rect.bottom.toDp(),
                )
            }
        }
        computeAdaptiveLayoutInfo(
            widthDp = widthDp,
            heightDp = heightDp,
            hingeBoundsDp = hingeBoundsDp,
            isSeparating = foldingFeature?.isSeparating == true,
            isVerticalFold = foldingFeature?.orientation == FoldingFeature.Orientation.VERTICAL,
            isHorizontalFold = foldingFeature?.orientation == FoldingFeature.Orientation.HORIZONTAL,
            isHalfOpened = foldingFeature?.state == FoldingFeature.State.HALF_OPENED,
            isOccluding = foldingFeature?.occlusionType == FoldingFeature.OcclusionType.FULL,
        )
    }
}
