package com.app.payables.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppShortcutManagerTest {

    @Test
    fun `resolveShortcutIds omits Ask AI when AI engine is not configured`() {
        val ids = AppShortcutManager.resolveShortcutIds(isAiConfigured = false)
        assertEquals(
            listOf(
                AppShortcutManager.SHORTCUT_ID_ADD_PAYABLE,
                AppShortcutManager.SHORTCUT_ID_SPENDING_INSIGHTS,
            ),
            ids,
        )
        assertFalse(ids.contains(AppShortcutManager.SHORTCUT_ID_ASK_AI))
    }

    @Test
    fun `resolveShortcutIds includes Ask AI when AI engine is configured`() {
        val ids = AppShortcutManager.resolveShortcutIds(isAiConfigured = true)
        assertEquals(
            listOf(
                AppShortcutManager.SHORTCUT_ID_ADD_PAYABLE,
                AppShortcutManager.SHORTCUT_ID_SPENDING_INSIGHTS,
                AppShortcutManager.SHORTCUT_ID_ASK_AI,
            ),
            ids,
        )
        assertTrue(ids.contains(AppShortcutManager.SHORTCUT_ID_ASK_AI))
    }
}
