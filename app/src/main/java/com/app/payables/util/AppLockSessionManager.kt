package com.app.payables.util

import android.content.Context
import com.app.payables.PayablesApplication
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide in-memory coordinator for Payables' app lock state.
 * Surviving configuration changes while resetting on cold process start.
 */
class AppLockSessionManager {
    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private var initialized = false
    private var hasUnlockedThisSession = false
    private var lastBackgroundedAtElapsedMs: Long? = null
    private var suppressNextBackgroundLock = false

    fun initializeIfNeeded(isLockEnabled: Boolean) {
        if (initialized) return
        initialized = true
        _isLocked.value = isLockEnabled
        hasUnlockedThisSession = !isLockEnabled
    }

    fun onAppBackgrounded(elapsedRealtimeMs: Long, isChangingConfigurations: Boolean) {
        if (isChangingConfigurations) return
        lastBackgroundedAtElapsedMs = elapsedRealtimeMs
    }

    fun onAppForegrounded(
        elapsedRealtimeMs: Long,
        isLockEnabled: Boolean,
        timeout: AppLockTimeout,
    ) {
        if (!isLockEnabled) {
            _isLocked.value = false
            hasUnlockedThisSession = true
            lastBackgroundedAtElapsedMs = null
            suppressNextBackgroundLock = false
            return
        }

        if (suppressNextBackgroundLock) {
            suppressNextBackgroundLock = false
            lastBackgroundedAtElapsedMs = null
            if (!hasUnlockedThisSession) {
                _isLocked.value = true
            }
            return
        }

        if (!hasUnlockedThisSession) {
            _isLocked.value = true
            return
        }

        val backgroundedAt = lastBackgroundedAtElapsedMs
        lastBackgroundedAtElapsedMs = null
        if ((backgroundedAt != null) && ((elapsedRealtimeMs - backgroundedAt).coerceAtLeast(0L) >= timeout.delayMs)) {
            _isLocked.value = true
        }
    }

    fun suppressNextBackgroundLock() {
        suppressNextBackgroundLock = true
    }

    fun unlock() {
        initialized = true
        hasUnlockedThisSession = true
        lastBackgroundedAtElapsedMs = null
        suppressNextBackgroundLock = false
        _isLocked.value = false
    }

    fun onSecuritySettingUpdated(isLockEnabled: Boolean) {
        initialized = true
        hasUnlockedThisSession = true
        lastBackgroundedAtElapsedMs = null
        suppressNextBackgroundLock = false
        if (!isLockEnabled) {
            _isLocked.value = false
        }
    }
}

fun Context.suppressNextAppLock() {
    (applicationContext as? PayablesApplication)?.appLockSessionManager?.suppressNextBackgroundLock()
}
