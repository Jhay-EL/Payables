package com.app.payables.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockSessionManagerTest {

    @Test
    fun initialize_locksOnColdStartOnlyWhenEnabled() {
        val disabledSession = AppLockSessionManager()
        disabledSession.initializeIfNeeded(isLockEnabled = false)
        assertFalse(disabledSession.isLocked.value)

        val enabledSession = AppLockSessionManager()
        enabledSession.initializeIfNeeded(isLockEnabled = true)
        assertTrue(enabledSession.isLocked.value)

        enabledSession.unlock()
        assertFalse(enabledSession.isLocked.value)
    }

    @Test
    fun timeout_locksOnlyAfterElapsedDelayAndIgnoresConfigChanges() {
        val session = AppLockSessionManager()
        session.initializeIfNeeded(isLockEnabled = true)
        session.unlock()

        // Config change should never lock
        session.onAppBackgrounded(elapsedRealtimeMs = 1_000L, isChangingConfigurations = true)
        session.onAppForegrounded(
            elapsedRealtimeMs = 100_000L,
            isLockEnabled = true,
            timeout = AppLockTimeout.Immediate,
        )
        assertFalse(session.isLocked.value)

        // Under 30s stays unlocked
        session.onAppBackgrounded(elapsedRealtimeMs = 10_000L, isChangingConfigurations = false)
        session.onAppForegrounded(
            elapsedRealtimeMs = 39_999L,
            isLockEnabled = true,
            timeout = AppLockTimeout.ThirtySeconds,
        )
        assertFalse(session.isLocked.value)

        // At/over 30s locks
        session.onAppBackgrounded(elapsedRealtimeMs = 40_000L, isChangingConfigurations = false)
        session.onAppForegrounded(
            elapsedRealtimeMs = 70_000L,
            isLockEnabled = true,
            timeout = AppLockTimeout.ThirtySeconds,
        )
        assertTrue(session.isLocked.value)
    }

    @Test
    fun suppressNextBackgroundLock_skipsOneExternalPickerCycle() {
        val session = AppLockSessionManager()
        session.initializeIfNeeded(isLockEnabled = true)
        session.unlock()

        session.suppressNextBackgroundLock()
        session.onAppBackgrounded(elapsedRealtimeMs = 5_000L, isChangingConfigurations = false)
        session.onAppForegrounded(
            elapsedRealtimeMs = 15_000L,
            isLockEnabled = true,
            timeout = AppLockTimeout.Immediate,
        )
        assertFalse(session.isLocked.value)

        // Next background transition without suppression locks normally
        session.onAppBackgrounded(elapsedRealtimeMs = 20_000L, isChangingConfigurations = false)
        session.onAppForegrounded(
            elapsedRealtimeMs = 20_500L,
            isLockEnabled = true,
            timeout = AppLockTimeout.Immediate,
        )
        assertTrue(session.isLocked.value)
    }
}
