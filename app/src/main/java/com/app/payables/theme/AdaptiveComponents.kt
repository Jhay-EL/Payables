package com.app.payables.theme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// AdaptiveComponents.kt
// Hinge-aware two-pane, tabletop, centered-width, and responsive two-column primitives.

/**
 * Splits available width into two panes:
 * - In Book / vertical-separating fold posture, aligns [firstPane] strictly left of the hinge
 *   and [secondPane] strictly right of the hinge so no content crosses the crease.
 * - On flat Medium/Expanded screens, uses [firstPaneWeight] with a subtle vertical divider.
 */
@Composable
fun AdaptiveTwoPaneLayout(
    firstPane: @Composable BoxScope.() -> Unit,
    secondPane: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    adaptiveInfo: AdaptiveLayoutInfo = LocalAdaptiveLayoutInfo.current,
    firstPaneWeight: Float = 0.5f,
    showDivider: Boolean = true,
) {
    val hinge = adaptiveInfo.hinge
    val useVerticalHingeSplit = hinge.isVertical &&
        (hinge.isSeparating || adaptiveInfo.posture == FoldablePosture.Book) &&
        hinge.boundsDp.left >= 240.dp &&
        (adaptiveInfo.widthDp - hinge.boundsDp.right) >= 240.dp

    if (useVerticalHingeSplit) {
        val hingeGap = hinge.widthDp.coerceAtLeast(16.dp)
        val extraPad = ((hingeGap - hinge.widthDp) / 2f).coerceAtLeast(0.dp)
        val leftWidth = (hinge.boundsDp.left - extraPad).coerceAtLeast(240.dp)
        Row(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .width(leftWidth)
                    .fillMaxHeight(),
                content = firstPane,
            )
            Box(
                modifier = Modifier
                    .width(hingeGap)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                if (showDivider && !hinge.isOccluding) {
                    VerticalDivider(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(vertical = 24.dp),
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                content = secondPane,
            )
        }
    } else {
        val clampedFirstWeight = firstPaneWeight.coerceIn(0.25f, 0.75f)
        val secondWeight = 1f - clampedFirstWeight
        val centerGutter = if (adaptiveInfo.isExpandedWidth) 8.dp else 0.dp
        Row(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(clampedFirstWeight)
                    .fillMaxHeight()
                    .padding(end = centerGutter),
                content = firstPane,
            )
            if (showDivider) {
                VerticalDivider(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 16.dp),
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                )
            }
            Box(
                modifier = Modifier
                    .weight(secondWeight)
                    .fillMaxHeight()
                    .padding(start = centerGutter),
                content = secondPane,
            )
        }
    }
}

/**
 * Splits available height around a horizontal hinge in Tabletop posture:
 * [topPane] renders strictly above the crease; [bottomPane] renders strictly below the crease.
 */
@Composable
fun AdaptiveTabletopLayout(
    topPane: @Composable BoxScope.() -> Unit,
    bottomPane: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    adaptiveInfo: AdaptiveLayoutInfo = LocalAdaptiveLayoutInfo.current,
    showDivider: Boolean = true,
) {
    val hinge = adaptiveInfo.hinge
    val hingeGap = hinge.heightDp.coerceAtLeast(16.dp)
    val extraPad = ((hingeGap - hinge.heightDp) / 2f).coerceAtLeast(0.dp)
    val topHeight = (hinge.boundsDp.top - extraPad).coerceAtLeast(160.dp)

    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(topHeight),
            content = topPane,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(hingeGap),
            contentAlignment = Alignment.Center,
        ) {
            if (showDivider && !hinge.isOccluding) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            content = bottomPane,
        )
    }
}

/**
 * Centers single-column forms and focused detail views within a readable [maxWidth]
 * on Medium and Expanded screens while remaining full-bleed on Compact screens.
 */
@Composable
fun AdaptiveCenteredContainer(
    modifier: Modifier = Modifier,
    maxWidth: Dp = 680.dp,
    adaptiveInfo: AdaptiveLayoutInfo = LocalAdaptiveLayoutInfo.current,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = if (adaptiveInfo.isCompactWidth) {
                Modifier.fillMaxWidth()
            } else {
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = maxWidth)
            },
            content = content,
        )
    }
}

/**
 * Arranges two related cards/sections side-by-side on Medium/Expanded screens (respecting
 * vertical hinge clearance) and stacked vertically on Compact screens.
 */
@Composable
fun AdaptiveTwoColumnRow(
    first: @Composable BoxScope.() -> Unit,
    second: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    adaptiveInfo: AdaptiveLayoutInfo = LocalAdaptiveLayoutInfo.current,
    horizontalSpacing: Dp = 16.dp,
    verticalSpacing: Dp = 16.dp,
) {
    if (adaptiveInfo.isDualPane) {
        val gap = if (adaptiveInfo.hinge.isVertical && adaptiveInfo.hinge.isSeparating) {
            adaptiveInfo.hinge.widthDp.coerceAtLeast(horizontalSpacing)
        } else {
            horizontalSpacing
        }
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.Top,
        ) {
            Box(modifier = Modifier.weight(1f), content = first)
            Box(modifier = Modifier.weight(1f), content = second)
        }
    } else {
        Column(modifier = modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth(), content = first)
            Spacer(modifier = Modifier.height(verticalSpacing))
            Box(modifier = Modifier.fillMaxWidth(), content = second)
        }
    }
}
