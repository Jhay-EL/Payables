package com.app.payables.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Shape.kt
// Defines M3 Expressive 8-tier rounded corner shapes and shared stacked-card / sheet builders.

val cornerExtraSmall = 4.dp
val cornerSmall = 8.dp
val cornerMedium = 12.dp
val cornerLarge = 16.dp
val cornerLargeIncreased = 20.dp
val cornerExtraLarge = 28.dp
val cornerExtraLargeIncreased = 32.dp
val cornerExtraExtraLarge = 48.dp

// Design-system semantic radii aligned with M3 Expressive grouped containers
val cornerGroupOuter = 24.dp
val cornerGroupInner = 4.dp
val cornerGroupPressed = 12.dp
val cornerIconBadge = 16.dp
val cornerSheetTop = 36.dp
val cornerColorSwatch = 18.dp
val cornerChip = 8.dp

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(cornerExtraSmall),
    small = RoundedCornerShape(cornerSmall),
    medium = RoundedCornerShape(cornerMedium),
    large = RoundedCornerShape(cornerLarge),
    extraLarge = RoundedCornerShape(cornerExtraLarge),
    largeIncreased = RoundedCornerShape(cornerLargeIncreased),
    extraLargeIncreased = RoundedCornerShape(cornerExtraLargeIncreased),
    extraExtraLarge = RoundedCornerShape(cornerExtraExtraLarge),
)

/**
 * Returns the [RoundedCornerShape] for an item inside a stacked card group,
 * handling single-item (`isFirst && isLast`), top, middle, bottom, and pressed morph states.
 */
fun groupedCardShape(
    isFirst: Boolean,
    isLast: Boolean,
    topOuterRadius: Dp = cornerGroupOuter,
    bottomOuterRadius: Dp = cornerGroupOuter,
    innerRadius: Dp = cornerGroupInner,
): RoundedCornerShape = when {
    isFirst && isLast -> RoundedCornerShape(
        topStart = topOuterRadius,
        topEnd = topOuterRadius,
        bottomStart = bottomOuterRadius,
        bottomEnd = bottomOuterRadius,
    )
    isFirst -> RoundedCornerShape(
        topStart = topOuterRadius,
        topEnd = topOuterRadius,
        bottomStart = innerRadius,
        bottomEnd = innerRadius,
    )
    isLast -> RoundedCornerShape(
        topStart = innerRadius,
        topEnd = innerRadius,
        bottomStart = bottomOuterRadius,
        bottomEnd = bottomOuterRadius,
    )
    else -> RoundedCornerShape(innerRadius)
}

/** Expressive target corner radius when a grouped card is actively pressed. */
fun pressedGroupedCardShape(pressedRadius: Dp = cornerGroupPressed): RoundedCornerShape =
    RoundedCornerShape(pressedRadius)

/** Top-rounded sheet container shape used on detail views such as ViewPayableScreen. */
fun topSheetShape(topRadius: Dp = cornerSheetTop): RoundedCornerShape =
    RoundedCornerShape(
        topStart = topRadius,
        topEnd = topRadius,
        bottomStart = 0.dp,
        bottomEnd = 0.dp,
    )
