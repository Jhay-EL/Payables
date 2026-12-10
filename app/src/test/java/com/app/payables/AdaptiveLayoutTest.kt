package com.app.payables

import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.app.payables.theme.AppWindowHeightClass
import com.app.payables.theme.AppWindowWidthClass
import com.app.payables.theme.FoldablePosture
import com.app.payables.theme.computeAdaptiveLayoutInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {

    @Test
    fun regularPhonePortrait_andLandscape_staySinglePane() {
        val portrait = computeAdaptiveLayoutInfo(widthDp = 412.dp, heightDp = 915.dp)
        assertEquals(AppWindowWidthClass.Compact, portrait.widthClass)
        assertEquals(AppWindowHeightClass.Expanded, portrait.heightClass)
        assertFalse(portrait.isDualPane)
        assertFalse(portrait.isTabletop)

        // Regular phone rotated to landscape has Compact height (< 480dp) and must stay single-pane
        val landscape = computeAdaptiveLayoutInfo(widthDp = 915.dp, heightDp = 412.dp)
        assertEquals(AppWindowWidthClass.Expanded, landscape.widthClass)
        assertEquals(AppWindowHeightClass.Compact, landscape.heightClass)
        assertFalse(landscape.isDualPane)
        assertFalse(landscape.isTabletop)
    }

    @Test
    fun unfoldedFoldable_bookAndTabletopPostures_classifyCorrectly() {
        val flatUnfolded = computeAdaptiveLayoutInfo(widthDp = 700.dp, heightDp = 840.dp)
        assertEquals(AppWindowWidthClass.Medium, flatUnfolded.widthClass)
        assertEquals(FoldablePosture.Flat, flatUnfolded.posture)
        assertTrue(flatUnfolded.isDualPane)

        val book = computeAdaptiveLayoutInfo(
            widthDp = 580.dp,
            heightDp = 720.dp,
            hingeBoundsDp = DpRect(290.dp, 0.dp, 290.dp, 720.dp),
            isSeparating = true,
            isVerticalFold = true,
            isHalfOpened = true,
        )
        assertEquals(FoldablePosture.Book, book.posture)
        assertTrue(book.isDualPane)

        val tabletop = computeAdaptiveLayoutInfo(
            widthDp = 700.dp,
            heightDp = 720.dp,
            hingeBoundsDp = DpRect(0.dp, 360.dp, 700.dp, 360.dp),
            isSeparating = true,
            isHorizontalFold = true,
            isHalfOpened = true,
        )
        assertEquals(FoldablePosture.Tabletop, tabletop.posture)
        assertTrue(tabletop.isTabletop)
    }

    @Test
    fun tabletScreen_enablesExpandedDualPane() {
        val tablet = computeAdaptiveLayoutInfo(widthDp = 1024.dp, heightDp = 768.dp)
        assertEquals(AppWindowWidthClass.Expanded, tablet.widthClass)
        assertEquals(AppWindowHeightClass.Medium, tablet.heightClass)
        assertTrue(tablet.isExpandedWidth)
        assertTrue(tablet.isDualPane)
    }
}
