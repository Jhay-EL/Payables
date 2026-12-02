package com.app.payables.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Moves the element at [fromIndex] to [toIndex] if both indices are valid and distinct. */
internal fun <T> MutableList<T>.moveItem(fromIndex: Int, toIndex: Int): Boolean {
    if (fromIndex == toIndex) return false
    if (fromIndex !in indices || toIndex !in indices) return false
    add(toIndex, removeAt(fromIndex))
    return true
}

/**
 * Given [draggingVisiblePos] and [draggingCenter] against ordered (offset, size) pairs of visible
 * reorderable items, returns the adjacent neighbor's position if the dragged center has crossed it.
 */
internal fun findReorderSwapTargetPosition(
    draggingCenter: Float,
    draggingVisiblePos: Int,
    itemBounds: List<Pair<Int, Int>>,
): Int? {
    if (draggingVisiblePos !in itemBounds.indices) return null
    val prevIdx = draggingVisiblePos - 1
    if (prevIdx >= 0) {
        val (prevOffset, prevSize) = itemBounds[prevIdx]
        val prevCenter = prevOffset + prevSize / 2f
        if (draggingCenter < prevCenter) return prevIdx
    }
    val nextIdx = draggingVisiblePos + 1
    if (nextIdx < itemBounds.size) {
        val (nextOffset, nextSize) = itemBounds[nextIdx]
        val nextCenter = nextOffset + nextSize / 2f
        if (draggingCenter > nextCenter) return nextIdx
    }
    return null
}

/**
 * Computes frame-rate-normalized viewport auto-scroll delta when the dragged card enters
 * the top or bottom edge zones, respecting optional start/end bounds for scoped list sections.
 */
internal fun computeAutoScrollDelta(
    draggedStart: Float,
    draggedEnd: Float,
    viewportStart: Int,
    viewportEnd: Int,
    edgeThresholdPx: Float,
    canScrollBackward: Boolean = true,
    canScrollForward: Boolean = true,
    maxSpeedPx: Float = 20f,
    frameScale: Float = 1f,
): Float {
    if (edgeThresholdPx <= 0f) return 0f
    val topOverscroll = (viewportStart + edgeThresholdPx) - draggedStart
    val bottomOverscroll = draggedEnd - (viewportEnd - edgeThresholdPx)

    val rawSpeed = when {
        topOverscroll > 0f && canScrollBackward -> {
            val fraction = (topOverscroll / edgeThresholdPx).coerceIn(0f, 1f)
            -maxSpeedPx * fraction
        }
        bottomOverscroll > 0f && canScrollForward -> {
            val fraction = (bottomOverscroll / edgeThresholdPx).coerceIn(0f, 1f)
            maxSpeedPx * fraction
        }
        else -> 0f
    }
    return rawSpeed * frameScale.coerceIn(0.5f, 2f)
}

/**
 * Coordinates scoped hold-and-drag reordering within a `LazyColumn`, with finger-locked
 * drag offsets, spring settle animations, M3 haptics, and viewport-edge auto-scrolling.
 */
@Stable
class LazyListReorderState internal constructor(
    val listState: LazyListState,
    private val scope: CoroutineScope,
    internal var hapticFeedback: HapticFeedback,
    private val edgeThresholdPx: Float,
    internal var settleSpec: FiniteAnimationSpec<Float>,
    private val isReorderableKey: (Any) -> Boolean,
    private val sectionHeaderKey: Any?,
    private val onMoveKeys: (fromKey: Any, toKey: Any) -> Boolean,
    private val onCommit: () -> Unit,
) {
    var draggingItemKey by mutableStateOf<Any?>(null)
        private set

    var previousDraggedItemKey by mutableStateOf<Any?>(null)
        private set

    internal val isDragging: Boolean
        get() = draggingItemKey != null

    private var draggingItemDraggedDelta by mutableFloatStateOf(0f)
    private var draggingItemInitialOffset by mutableIntStateOf(0)
    internal var pendingExpectedIndex by mutableStateOf<Int?>(null)
        private set
    internal val autoScrollTriggerChannel = Channel<Unit>(Channel.CONFLATED)
    private val previousDraggedItemOffset = Animatable(0f)
    private var settleJob: Job? = null

    private val draggingItemLayoutInfo: LazyListItemInfo?
        get() = draggingItemKey?.let { key ->
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
        }

    private val draggingItemOffset: Float
        get() = draggingItemLayoutInfo?.let { item ->
            (draggingItemInitialOffset + draggingItemDraggedDelta) - item.offset
        } ?: 0f

    fun isItemDragging(key: Any): Boolean = key == draggingItemKey

    fun isItemDraggedOrSettling(key: Any): Boolean =
        key == draggingItemKey || key == previousDraggedItemKey

    fun verticalOffsetForKey(key: Any): Float = when (key) {
        draggingItemKey -> draggingItemOffset
        previousDraggedItemKey -> previousDraggedItemOffset.value
        else -> 0f
    }

    internal fun onDragStart(key: Any) {
        val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        if (!isReorderableKey(key)) return

        val resumeDelta = if (key == previousDraggedItemKey) previousDraggedItemOffset.value else 0f
        settleJob?.cancel()
        settleJob = null
        previousDraggedItemKey = null
        pendingExpectedIndex = null
        while (autoScrollTriggerChannel.tryReceive().isSuccess) {
            // Drain any stale trigger left from an earlier drag
        }
        draggingItemKey = key
        draggingItemInitialOffset = itemInfo.offset
        draggingItemDraggedDelta = resumeDelta
        hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }

    internal fun onDragDelta(dragAmount: Offset) {
        if (draggingItemKey == null) return
        draggingItemDraggedDelta += dragAmount.y
        checkForSwap()
        if (computeCurrentAutoScrollDelta(frameScale = 1f) != 0f) {
            autoScrollTriggerChannel.trySend(Unit)
        }
    }

    internal fun onDragInterrupted() {
        val droppedKey = draggingItemKey ?: return
        val remainingOffset = draggingItemOffset

        draggingItemKey = null
        draggingItemDraggedDelta = 0f
        draggingItemInitialOffset = 0
        pendingExpectedIndex = null
        hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)

        if (abs(remainingOffset) > 0.5f) {
            previousDraggedItemKey = droppedKey
            settleJob?.cancel()
            settleJob = scope.launch {
                previousDraggedItemOffset.snapTo(remainingOffset)
                previousDraggedItemOffset.animateTo(0f, settleSpec)
                if (previousDraggedItemKey == droppedKey) {
                    previousDraggedItemKey = null
                }
            }
        }
        onCommit()
    }

    internal fun cancelWithoutCommit() {
        if (draggingItemKey == null) return
        draggingItemKey = null
        draggingItemDraggedDelta = 0f
        draggingItemInitialOffset = 0
        pendingExpectedIndex = null
    }

    internal fun checkForSwap() {
        val currentItem = draggingItemLayoutInfo ?: return
        val expected = pendingExpectedIndex
        if (expected != null) {
            if (currentItem.index == expected) {
                pendingExpectedIndex = null
            } else {
                // Wait until LazyColumn relayout reflects the previous swap
                return
            }
        }

        val reorderableVisible = listState.layoutInfo.visibleItemsInfo
            .filter { isReorderableKey(it.key) }
        val visiblePos = reorderableVisible.indexOfFirst { it.key == currentItem.key }
        if (visiblePos < 0) return

        val draggedStart = draggingItemInitialOffset + draggingItemDraggedDelta
        val draggedCenter = draggedStart + currentItem.size / 2f

        val targetPos = findReorderSwapTargetPosition(
            draggingCenter = draggedCenter,
            draggingVisiblePos = visiblePos,
            itemBounds = reorderableVisible.map { it.offset to it.size },
        ) ?: return

        val targetItem = reorderableVisible[targetPos]
        if (onMoveKeys(currentItem.key, targetItem.key)) {
            if (targetItem.index != currentItem.index) {
                pendingExpectedIndex = targetItem.index
            }
            hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }
    }

    internal fun computeCurrentAutoScrollDelta(frameScale: Float): Float {
        val currentItem = draggingItemLayoutInfo ?: return 0f
        val layoutInfo = listState.layoutInfo
        val viewportStart = layoutInfo.viewportStartOffset
        val viewportEnd = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
        val draggedStart = draggingItemInitialOffset + draggingItemDraggedDelta
        val draggedEnd = draggedStart + currentItem.size

        val headerInfo = sectionHeaderKey?.let { hk ->
            layoutInfo.visibleItemsInfo.firstOrNull { it.key == hk }
        }
        val reorderableVisible = layoutInfo.visibleItemsInfo.filter { isReorderableKey(it.key) }
        val firstVisible = reorderableVisible.firstOrNull()
        val lastVisible = reorderableVisible.lastOrNull()

        val canScrollBackward = listState.canScrollBackward &&
            (headerInfo == null || headerInfo.offset < viewportStart) &&
            (firstVisible == null || firstVisible.offset < viewportStart + edgeThresholdPx)
        val canScrollForward = listState.canScrollForward &&
            (lastVisible == null || (lastVisible.offset + lastVisible.size) > viewportEnd)

        return computeAutoScrollDelta(
            draggedStart = draggedStart,
            draggedEnd = draggedEnd,
            viewportStart = viewportStart,
            viewportEnd = viewportEnd,
            edgeThresholdPx = edgeThresholdPx,
            canScrollBackward = canScrollBackward,
            canScrollForward = canScrollForward,
            frameScale = frameScale,
        )
    }
}

/**
 * Remembers a [LazyListReorderState] and drives continuous vsync-paced auto-scrolling
 * when holding a dragged card near the viewport boundaries.
 */
@Composable
fun rememberLazyListReorderState(
    listState: LazyListState,
    isReorderableKey: (Any) -> Boolean,
    sectionHeaderKey: Any? = null,
    autoScrollEdgeThreshold: Dp = 72.dp,
    onMoveKeys: (fromKey: Any, toKey: Any) -> Boolean,
    onCommit: () -> Unit,
): LazyListReorderState {
    val scope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current
    val edgeThresholdPx = with(LocalDensity.current) { autoScrollEdgeThreshold.toPx() }
    val settleSpec = remember {
        spring<Float>(
            dampingRatio = 0.92f,
            stiffness = Spring.StiffnessMedium,
        )
    }

    val currentIsReorderable by rememberUpdatedState(isReorderableKey)
    val currentOnMove by rememberUpdatedState(onMoveKeys)
    val currentOnCommit by rememberUpdatedState(onCommit)

    val state = remember(listState, edgeThresholdPx, sectionHeaderKey) {
        LazyListReorderState(
            listState = listState,
            scope = scope,
            hapticFeedback = hapticFeedback,
            edgeThresholdPx = edgeThresholdPx,
            settleSpec = settleSpec,
            isReorderableKey = { currentIsReorderable(it) },
            sectionHeaderKey = sectionHeaderKey,
            onMoveKeys = { fromKey, toKey -> currentOnMove(fromKey, toKey) },
            onCommit = { currentOnCommit() },
        )
    }
    state.hapticFeedback = hapticFeedback
    state.settleSpec = settleSpec

    // Finish any pending multi-slot swap right after LazyColumn commits relayout
    LaunchedEffect(state, state.isDragging) {
        if (!state.isDragging) return@LaunchedEffect
        snapshotFlow {
            val key = state.draggingItemKey ?: return@snapshotFlow null
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.index
        }
            .distinctUntilChanged()
            .collect {
                if (state.pendingExpectedIndex != null) {
                    state.checkForSwap()
                }
            }
    }

    // Demand-driven vsync auto-scroll loop: active only while dragged card is inside an edge zone
    LaunchedEffect(state, state.isDragging) {
        if (!state.isDragging) return@LaunchedEffect
        while (state.isDragging) {
            if (state.computeCurrentAutoScrollDelta(frameScale = 1f) == 0f) {
                state.autoScrollTriggerChannel.receive()
            }
            listState.scroll {
                var lastFrameNanos = 0L
                while (state.isDragging) {
                    var keepScrolling = false
                    withFrameNanos { frameNanos ->
                        val frameScale = if (lastFrameNanos == 0L) {
                            1f
                        } else {
                            ((frameNanos - lastFrameNanos) / 16_666_667f)
                        }
                        lastFrameNanos = frameNanos
                        val scrollDelta = state.computeCurrentAutoScrollDelta(frameScale)
                        if (scrollDelta != 0f) {
                            val consumed = scrollBy(scrollDelta)
                            if (consumed != 0f) {
                                state.checkForSwap()
                                keepScrolling = true
                            }
                        }
                    }
                    if (!keepScrolling) break
                }
            }
        }
    }

    return state
}

/**
 * Attaches long-press drag detection to a reorderable card keyed by [key].
 * Normal short taps pass through to child controls (e.g., Edit/Delete icon buttons).
 */
fun Modifier.reorderableDragHandle(
    reorderState: LazyListReorderState,
    key: Any,
    enabled: Boolean,
): Modifier = if (!enabled) {
    this
} else {
    this.pointerInput(reorderState, key) {
        detectDragGesturesAfterLongPress(
            onDragStart = { reorderState.onDragStart(key) },
            onDrag = { change, dragAmount ->
                change.consume()
                reorderState.onDragDelta(dragAmount)
            },
            onDragEnd = { reorderState.onDragInterrupted() },
            onDragCancel = { reorderState.onDragInterrupted() },
        )
    }
}
