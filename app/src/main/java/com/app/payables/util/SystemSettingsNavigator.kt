package com.app.payables.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.net.toUri

/**
 * Launches Android System Settings screens with AOSP / One UI fragment-highlight extras
 * (`:settings:fragment_args_key` and `:settings:show_fragment_args`) so Android automatically
 * scrolls to and highlights Payables (or the target preference row) when opening permissions
 * or battery restriction screens.
 */
object SystemSettingsNavigator {

    const val EXTRA_SETTINGS_FRAGMENT_ARGS_KEY = ":settings:fragment_args_key"
    const val EXTRA_SETTINGS_SHOW_FRAGMENT_ARGS = ":settings:show_fragment_args"

    const val APP_INFO_KEY_BATTERY = "battery"
    const val APP_INFO_KEY_NOTIFICATIONS = "notification_settings"
    const val APP_INFO_KEY_PERMISSIONS = "permission_settings"

    fun Intent.withSettingsHighlight(highlightKey: String): Intent = apply {
        putExtra(EXTRA_SETTINGS_FRAGMENT_ARGS_KEY, highlightKey)
        putExtra(
            EXTRA_SETTINGS_SHOW_FRAGMENT_ARGS,
            Bundle().apply { putString(EXTRA_SETTINGS_FRAGMENT_ARGS_KEY, highlightKey) },
        )
    }

    /**
     * Opens Payables' own App Info screen directly and highlights the Battery row so the user
     * can switch to Unrestricted immediately (avoiding `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`,
     * which hides optimized apps behind a "Not optimized" filter by default).
     */
    fun openBatteryRestrictionsSettings(context: Context) {
        val appInfoIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            withSettingsHighlight(APP_INFO_KEY_BATTERY)
        }
        if (!launchSafely(context, appInfoIntent)) {
            val fallbackIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .withSettingsHighlight(context.packageName)
            launchSafely(context, fallbackIntent)
        }
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = "package:${context.packageName}".toUri()
                withSettingsHighlight(context.packageName)
            }
            if (launchSafely(context, intent)) return
        }
        openAppDetailsSettings(context, highlightKey = APP_INFO_KEY_PERMISSIONS)
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            withSettingsHighlight(context.packageName)
        }
        if (!launchSafely(context, intent)) {
            openAppDetailsSettings(context, highlightKey = APP_INFO_KEY_NOTIFICATIONS)
        }
    }

    fun openNotificationChannelSettings(context: Context, channelId: String) {
        val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            withSettingsHighlight(channelId)
        }
        if (!launchSafely(context, intent)) {
            openAppNotificationSettings(context)
        }
    }

    fun openAppDetailsSettings(context: Context, highlightKey: String? = null) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            if (highlightKey != null) {
                withSettingsHighlight(highlightKey)
            }
        }
        launchSafely(context, intent)
    }

    fun openSecuritySettings(context: Context) {
        val intent = Intent(Settings.ACTION_SECURITY_SETTINGS)
        if (!launchSafely(context, intent)) {
            launchSafely(context, Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun launchSafely(context: Context, intent: Intent): Boolean {
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.suppressNextAppLock()
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
