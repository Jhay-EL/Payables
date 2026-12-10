package com.app.payables.ui.security

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.app.payables.util.SecurityCredentialHasher
import kotlin.math.hypot

@Composable
fun PatternLockGrid(
    onPatternCompleted: (List<Int>) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    resetKey: Any? = Unit,
) {
    val haptic = LocalHapticFeedback.current
    val selectedNodes = remember(resetKey) { mutableStateListOf<Int>() }
    var currentPointer by remember(resetKey) { mutableStateOf<Offset?>(null) }
    val latestOnPatternCompleted by rememberUpdatedState(onPatternCompleted)

    val activeColor = if (isError) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val idleDotColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val haloColor = activeColor.copy(alpha = 0.2f)
    val lineColor = activeColor.copy(alpha = 0.72f)

    Canvas(
        modifier = modifier
            .widthIn(max = 280.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .pointerInput(enabled, resetKey) {
                if (!enabled) return@pointerInput

                fun nodeCenter(index: Int): Offset {
                    val row = index / 3
                    val col = index % 3
                    val cellW = size.width / 3f
                    val cellH = size.height / 3f
                    return Offset(
                        x = (col + 0.5f) * cellW,
                        y = (row + 0.5f) * cellH,
                    )
                }

                val hitRadiusPx = (minOf(size.width, size.height) / 3f) * 0.34f

                fun findHitNode(pos: Offset): Int? {
                    for (index in 0..8) {
                        val center = nodeCenter(index)
                        if (hypot(pos.x - center.x, pos.y - center.y) <= hitRadiusPx) {
                            return index
                        }
                    }
                    return null
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    selectedNodes.clear()
                    currentPointer = down.position

                    findHitNode(down.position)?.let { first ->
                        selectedNodes.add(first)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }

                    drag(down.id) { change ->
                        change.consume()
                        currentPointer = change.position
                        val hit = findHitNode(change.position)
                        if ((hit != null) && (hit !in selectedNodes)) {
                            val visited = selectedNodes.toSet()
                            val last = selectedNodes.lastOrNull()
                            val toAdd = if (last != null) {
                                SecurityCredentialHasher.expandPatternSegment(last, hit, visited)
                            } else {
                                listOf(hit)
                            }
                            if (toAdd.isNotEmpty()) {
                                selectedNodes.addAll(toAdd)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }

                    currentPointer = null
                    if (selectedNodes.isNotEmpty()) {
                        latestOnPatternCompleted(selectedNodes.toList())
                    }
                }
            },
    ) {
        val cellW = size.width / 3f
        val cellH = size.height / 3f
        val dotRadius = 7.dp.toPx()
        val selectedDotRadius = 9.dp.toPx()
        val haloRadius = 22.dp.toPx()
        val lineStroke = 6.dp.toPx()

        fun centerOf(index: Int): Offset {
            val row = index / 3
            val col = index % 3
            return Offset(
                x = (col + 0.5f) * cellW,
                y = (row + 0.5f) * cellH,
            )
        }

        // Connecting lines
        if (selectedNodes.size >= 2) {
            for (i in 0 until selectedNodes.lastIndex) {
                drawLine(
                    color = lineColor,
                    start = centerOf(selectedNodes[i]),
                    end = centerOf(selectedNodes[i + 1]),
                    strokeWidth = lineStroke,
                    cap = StrokeCap.Round,
                )
            }
        }

        // Trailing active segment to finger
        val dragPos = currentPointer
        val lastSelected = selectedNodes.lastOrNull()
        if ((dragPos != null) && (lastSelected != null)) {
            drawLine(
                color = lineColor.copy(alpha = 0.45f),
                start = centerOf(lastSelected),
                end = dragPos,
                strokeWidth = lineStroke,
                cap = StrokeCap.Round,
            )
        }

        // Dots
        for (index in 0..8) {
            val center = centerOf(index)
            val isSelected = index in selectedNodes
            if (isSelected) {
                drawCircle(
                    color = haloColor,
                    radius = haloRadius,
                    center = center,
                )
                drawCircle(
                    color = activeColor,
                    radius = selectedDotRadius,
                    center = center,
                )
            } else {
                drawCircle(
                    color = idleDotColor,
                    radius = dotRadius,
                    center = center,
                )
            }
        }
    }
}
