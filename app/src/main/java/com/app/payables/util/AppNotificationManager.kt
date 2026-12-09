package com.app.payables.util

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.app.payables.MainActivity
import com.app.payables.R
import com.app.payables.data.Payable
import com.app.payables.work.NotificationBroadcastReceiver

@SuppressLint("MissingPermission")
class AppNotificationManager(private val context: Context) {

    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    companion object {
        private const val TAG = "AppNotificationManager"
        const val CHANNEL_ID = "payable_reminders"
        private const val CHANNEL_NAME = "Payable Reminders"
        const val URGENT_CHANNEL_ID = "payable_reminders_urgent"
        private const val URGENT_CHANNEL_NAME = "Urgent Payable Alerts"
        const val SILENT_CHANNEL_ID = "payable_reminders_silent"
        private const val SILENT_CHANNEL_NAME = "Silent Payable Reminders"
        const val SUMMARY_CHANNEL_ID = "ai_payable_summaries"
        private const val SUMMARY_CHANNEL_NAME = "AI Payable Summaries"
        private const val WEEKLY_SUMMARY_NOTIFICATION_ID = 9001
        private const val MONTHLY_SUMMARY_NOTIFICATION_ID = 9002
        private const val MARK_PAID_ACTION_SALT = 0x2c1b3c6d
        private const val SNOOZE_ACTION_SALT = 0x4a5b6c7d
    }

    fun createNotificationChannel() {
        try {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Notifications for upcoming payable due dates"
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                setShowBadge(true)
                enableLights(true)
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(channel)

            val urgentChannel = NotificationChannel(
                URGENT_CHANNEL_ID,
                URGENT_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "High-priority persistent alerts for due payables"
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                setShowBadge(true)
                enableLights(true)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 150, 300)
            }
            notificationManager.createNotificationChannel(urgentChannel)

            val silentChannel = NotificationChannel(
                SILENT_CHANNEL_ID,
                SILENT_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Quiet notifications for due payables without sound or pop-ups"
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                setShowBadge(true)
                enableVibration(false)
                setSound(null, null)
            }
            notificationManager.createNotificationChannel(silentChannel)

            val summaryChannel = NotificationChannel(
                SUMMARY_CHANNEL_ID,
                SUMMARY_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "AI-powered weekly and monthly summaries of your payables"
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                setShowBadge(true)
            }
            notificationManager.createNotificationChannel(summaryChannel)
            Log.d(TAG, "Notification channels created successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create notification channel", e)
        }
    }

    fun requestNotificationPermission(permissionLauncher: ActivityResultLauncher<String>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "Requesting notification permission")
                permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    fun hasNotificationPermission(): Boolean {
        val hasPermission = (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) ||
            (ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        Log.d(TAG, "Notification permission status: $hasPermission")
        return hasPermission
    }

    /**
     * Checks whether system-level notifications are enabled for the app overall.
     */
    fun areSystemNotificationsEnabled(): Boolean {
        return try {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } catch (e: Exception) {
            Log.w(TAG, "Could not verify system notifications state", e)
            true
        }
    }

    /**
     * Checks whether the reminder notification channel exists and has not been muted by the user.
     */
    fun isNotificationChannelEnabled(): Boolean {
        return try {
            val channel = notificationManager.getNotificationChannel(CHANNEL_ID) ?: return true
            channel.importance != NotificationManager.IMPORTANCE_NONE
        } catch (e: Exception) {
            Log.w(TAG, "Could not inspect notification channel", e)
            true
        }
    }

    /**
     * Checks whether exact alarms are currently permitted by the OS.
     */
    fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun isChannelEnabled(channelId: String): Boolean {
        return try {
            val channel = notificationManager.getNotificationChannel(channelId) ?: return true
            channel.importance != NotificationManager.IMPORTANCE_NONE
        } catch (e: Exception) {
            Log.w(TAG, "Could not inspect notification channel $channelId", e)
            true
        }
    }

    fun cancelPayableNotification(payableId: String) {
        try {
            notificationManager.cancel(payableId.hashCode())
        } catch (e: Exception) {
            Log.w(TAG, "Failed to cancel notification for $payableId", e)
        }
    }

    /**
     * Sends a due payable notification styled according to the user's preferences.
     * @return true if posted to NotificationManager, false if blocked by missing permission/settings
     */
    fun sendDuePayableNotification(
        payable: Payable,
        showOnLockscreen: Boolean = true,
        daysBeforeDue: Int = 0,
        alertStyle: String = SettingsManager.DUE_STYLE_STANDARD,
        showAmount: Boolean = true,
        showQuickActions: Boolean = true,
    ): Boolean {
        return try {
            if (!hasNotificationPermission()) {
                Log.w(TAG, "Cannot send notification - POST_NOTIFICATIONS permission not granted")
                return false
            }

            if (!areSystemNotificationsEnabled()) {
                Log.w(TAG, "Cannot send notification - system notifications disabled for app")
                return false
            }

            // Ensure channels exist even if notifications were granted via system settings
            createNotificationChannel()
            val targetChannelId = when (alertStyle) {
                SettingsManager.DUE_STYLE_URGENT -> URGENT_CHANNEL_ID
                SettingsManager.DUE_STYLE_SILENT -> SILENT_CHANNEL_ID
                else -> CHANNEL_ID
            }
            if (!isChannelEnabled(targetChannelId)) {
                Log.w(TAG, "Cannot send notification - channel $targetChannelId is disabled by user")
                return false
            }

            val visibility = if (showOnLockscreen) {
                NotificationCompat.VISIBILITY_PUBLIC
            } else {
                NotificationCompat.VISIBILITY_SECRET
            }

            // Create intent to open app and navigate to specific payable
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("PAYABLE_ID", payable.id)
                putExtra("OPEN_PAYABLE", true)
            }

            val pendingIntent = PendingIntent.getActivity(
                context,
                payable.id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val contentTitle = when {
                daysBeforeDue < 0 -> "Overdue: ${payable.title}"
                daysBeforeDue == 0 -> "Due Today: ${payable.title}"
                daysBeforeDue == 1 -> "Due Tomorrow: ${payable.title}"
                else -> "Upcoming: ${payable.title}"
            }

            val formattedAmount = if (showAmount) {
                payable.amount.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { amountVal ->
                    CurrencyFormatter.formatCurrency(amountVal, payable.currency)
                }
            } else {
                null
            }
            val methodSuffix = if (showAmount && payable.paymentMethod.isNotBlank() && payable.paymentMethod != "Not set") {
                " via ${payable.paymentMethod}"
            } else {
                ""
            }
            val contentText = if (formattedAmount != null) {
                when {
                    daysBeforeDue < 0 -> "$formattedAmount is overdue$methodSuffix."
                    daysBeforeDue == 0 -> "$formattedAmount is due today$methodSuffix."
                    daysBeforeDue == 1 -> "$formattedAmount is due tomorrow$methodSuffix."
                    else -> "$formattedAmount is due in $daysBeforeDue days$methodSuffix."
                }
            } else {
                NotificationScheduleCalculator.buildDueContentText(
                    title = payable.title,
                    daysUntilDue = daysBeforeDue,
                )
            }

            val builder = NotificationCompat.Builder(context, targetChannelId)
                .setContentTitle(contentTitle)
                .setContentText(contentText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
                .setSmallIcon(R.drawable.ic_notification)
                .setVisibility(visibility)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)

            when (alertStyle) {
                SettingsManager.DUE_STYLE_URGENT -> {
                    builder
                        .setPriority(NotificationCompat.PRIORITY_MAX)
                        .setDefaults(NotificationCompat.DEFAULT_ALL)
                        .setCategory(NotificationCompat.CATEGORY_ALARM)
                        .setOngoing(true)
                }
                SettingsManager.DUE_STYLE_SILENT -> {
                    builder
                        .setPriority(NotificationCompat.PRIORITY_LOW)
                        .setSilent(true)
                        .setCategory(NotificationCompat.CATEGORY_REMINDER)
                }
                else -> {
                    builder
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setDefaults(NotificationCompat.DEFAULT_ALL)
                        .setCategory(NotificationCompat.CATEGORY_REMINDER)
                }
            }

            if (showQuickActions) {
                val markPaidIntent = Intent(context, NotificationBroadcastReceiver::class.java).apply {
                    action = NotificationBroadcastReceiver.ACTION_MARK_AS_PAID
                    putExtra("payable_id", payable.id)
                }
                val markPaidPendingIntent = PendingIntent.getBroadcast(
                    context,
                    payable.id.hashCode() xor MARK_PAID_ACTION_SALT,
                    markPaidIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                builder.addAction(0, "Mark as Paid", markPaidPendingIntent)

                val snoozeIntent = Intent(context, NotificationBroadcastReceiver::class.java).apply {
                    action = NotificationBroadcastReceiver.ACTION_SNOOZE_1H
                    putExtra("payable_id", payable.id)
                }
                val snoozePendingIntent = PendingIntent.getBroadcast(
                    context,
                    payable.id.hashCode() xor SNOOZE_ACTION_SALT,
                    snoozeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                builder.addAction(0, "Snooze 1h", snoozePendingIntent)
            }

            notificationManager.notify(payable.id.hashCode(), builder.build())
            Log.d(TAG, "Notification sent successfully for: ${payable.title} (style=$alertStyle)")
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "Security exception sending notification for ${payable.title}", e)
            NotificationErrorHandler.handleNotificationSendError(payable.title, e)
            false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send notification for ${payable.title}", e)
            NotificationErrorHandler.handleNotificationSendError(payable.title, e)
            false
        }
    }

    fun isSummaryChannelEnabled(): Boolean {
        return try {
            val channel = notificationManager.getNotificationChannel(SUMMARY_CHANNEL_ID) ?: return true
            channel.importance != NotificationManager.IMPORTANCE_NONE
        } catch (e: Exception) {
            Log.w(TAG, "Could not inspect summary notification channel", e)
            true
        }
    }

    /**
     * Sends an AI-generated weekly or monthly summary notification for the user's payables.
     */
    fun sendAiSummaryNotification(
        title: String,
        message: String,
        isMonthly: Boolean,
        showOnLockscreen: Boolean = true,
    ): Boolean {
        return try {
            if (!hasNotificationPermission() || !areSystemNotificationsEnabled()) {
                Log.w(TAG, "Cannot send AI summary notification - permission or system notifications disabled")
                return false
            }

            createNotificationChannel()
            if (!isSummaryChannelEnabled()) {
                Log.w(TAG, "Cannot send AI summary notification - summary channel disabled by user")
                return false
            }

            val visibility = if (showOnLockscreen) {
                NotificationCompat.VISIBILITY_PUBLIC
            } else {
                NotificationCompat.VISIBILITY_SECRET
            }

            val notificationId = if (isMonthly) MONTHLY_SUMMARY_NOTIFICATION_ID else WEEKLY_SUMMARY_NOTIFICATION_ID
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val notification = NotificationCompat.Builder(context, SUMMARY_CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setSmallIcon(R.drawable.ic_notification)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(visibility)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setContentIntent(pendingIntent)
                .build()

            notificationManager.notify(notificationId, notification)
            Log.d(TAG, "AI summary notification sent: $title")
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "Security exception sending AI summary notification", e)
            false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send AI summary notification", e)
            false
        }
    }
}
