package com.app.payables

import com.app.payables.theme.computeAutoScrollDelta
import com.app.payables.theme.findReorderSwapTargetPosition
import com.app.payables.theme.moveItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryReorderLogicTest {

    @Test
    fun moveItem_reordersValidIndicesAndGuardsInvalidIndices() {
        val list = mutableListOf("a", "b", "c", "d")

        assertTrue(list.moveItem(fromIndex = 0, toIndex = 2))
        assertEquals(listOf("b", "c", "a", "d"), list)

        assertTrue(list.moveItem(fromIndex = 3, toIndex = 1))
        assertEquals(listOf("b", "d", "c", "a"), list)

        assertFalse(list.moveItem(fromIndex = 1, toIndex = 1))
        assertFalse(list.moveItem(fromIndex = -1, toIndex = 2))
        assertFalse(list.moveItem(fromIndex = 0, toIndex = 99))
        assertEquals(listOf("b", "d", "c", "a"), list)
    }

    @Test
    fun findReorderSwapTargetPosition_detectsCenterCrossingWithoutOscillation() {
        // 3 equal-height cards: [0..100], [102..202], [204..304]
        val bounds = listOf(
            0 to 100,
            102 to 100,
            204 to 100,
        )

        // Card 0 center at 150 hasn't crossed card 1 center (152) -> no swap
        assertNull(findReorderSwapTargetPosition(draggingCenter = 151f, draggingVisiblePos = 0, itemBounds = bounds))
        // Card 0 center crosses card 1 center (152) -> swap down to index 1
        assertEquals(1, findReorderSwapTargetPosition(draggingCenter = 153f, draggingVisiblePos = 0, itemBounds = bounds))

        // After swap, card is at index 1 (draggingCenter = 153f). Prev item is now [0..100] (center = 50).
        // Verify zero ping-pong back to index 0.
        assertNull(findReorderSwapTargetPosition(draggingCenter = 153f, draggingVisiblePos = 1, itemBounds = bounds))

        // Card 2 dragged up past card 1 center (152) -> swap up to index 1
        assertEquals(1, findReorderSwapTargetPosition(draggingCenter = 151f, draggingVisiblePos = 2, itemBounds = bounds))
    }

    @Test
    fun findReorderSwapTargetPosition_handlesVariableHeightsWithoutOscillation() {
        // Large card (height 140 at 0..140, center 70), small card (height 80 at 142..222, center 182)
        val initialBounds = listOf(0 to 140, 142 to 80)
        // Must cross small card center (182)
        assertNull(findReorderSwapTargetPosition(draggingCenter = 180f, draggingVisiblePos = 0, itemBounds = initialBounds))
        assertEquals(1, findReorderSwapTargetPosition(draggingCenter = 183f, draggingVisiblePos = 0, itemBounds = initialBounds))

        // After swap: small card at [0..80] (center 40), large card at [82..222]
        val swappedBounds = listOf(0 to 80, 82 to 140)
        // Dragging large card still has draggingCenter = 183f > 40f -> must NOT swap back up
        assertNull(findReorderSwapTargetPosition(draggingCenter = 183f, draggingVisiblePos = 1, itemBounds = swappedBounds))
    }

    @Test
    fun computeAutoScrollDelta_respectsEdgeZonesSectionBoundsAndFrameScale() {
        // Middle of viewport -> 0 scroll
        assertEquals(
            0f,
            computeAutoScrollDelta(
                draggedStart = 500f,
                draggedEnd = 650f,
                viewportStart = 0,
                viewportEnd = 1000,
                edgeThresholdPx = 100f,
            ),
            0.001f,
        )

        // Near bottom edge -> positive scroll step
        val bottomDelta = computeAutoScrollDelta(
            draggedStart = 850f,
            draggedEnd = 960f,
            viewportStart = 0,
            viewportEnd = 1000,
            edgeThresholdPx = 100f,
            maxSpeedPx = 20f,
            frameScale = 1f,
        )
        assertTrue(bottomDelta > 0f)
        assertEquals(12f, bottomDelta, 0.001f)

        // When section end reached -> clamped to 0
        assertEquals(
            0f,
            computeAutoScrollDelta(
                draggedStart = 850f,
                draggedEnd = 960f,
                viewportStart = 0,
                viewportEnd = 1000,
                edgeThresholdPx = 100f,
                canScrollForward = false,
            ),
            0.001f,
        )

        // Near top edge -> negative scroll step scaled for 120Hz (frameScale = 0.5f)
        val topDelta = computeAutoScrollDelta(
            draggedStart = 25f,
            draggedEnd = 175f,
            viewportStart = 0,
            viewportEnd = 1000,
            edgeThresholdPx = 100f,
            maxSpeedPx = 20f,
            frameScale = 0.5f,
        )
        assertEquals(-7.5f, topDelta, 0.001f)
    }

    @Test
    fun findReorderSwapTargetPosition_advancesAcrossMultiStepUniformDragWithoutOscillation() {
        val uniformBounds = listOf(
            0 to 120,
            120 to 120,
            240 to 120,
            360 to 120,
        )

        // Start dragging card 0 -> cross card 1 center (180)
        assertEquals(1, findReorderSwapTargetPosition(draggingCenter = 185f, draggingVisiblePos = 0, itemBounds = uniformBounds))
        // Still at center 185 in new pos 1: next center is 300, prev center is 60 -> must remain stable
        assertNull(findReorderSwapTargetPosition(draggingCenter = 185f, draggingVisiblePos = 1, itemBounds = uniformBounds))
        // Continue downward past card 2 center (300)
        assertEquals(2, findReorderSwapTargetPosition(draggingCenter = 305f, draggingVisiblePos = 1, itemBounds = uniformBounds))
        // Reverse upward back above card 1 center (180) -> swap cleanly back to pos 1
        assertEquals(1, findReorderSwapTargetPosition(draggingCenter = 175f, draggingVisiblePos = 2, itemBounds = uniformBounds))
    }
}
