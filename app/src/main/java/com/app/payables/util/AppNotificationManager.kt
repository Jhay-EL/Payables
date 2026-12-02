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

@SuppressLint("MissingPermission")
class AppNotificationManager(private val context: Context) {

    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    companion object {
        private const val TAG = "AppNotificationManager"
        const val CHANNEL_ID = "payable_reminders"
        private const val CHANNEL_NAME = "Payable Reminders"
    }

    fun createNotificationChannel() {
        try {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications for upcoming payable due dates"
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                setShowBadge(true)
                enableLights(true)
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(channel)
            Log.d(TAG, "Notification channel created successfully")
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
        val hasPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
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

    /**
     * Sends a due payable notification.
     * @return true if posted to NotificationManager, false if blocked by missing permission/settings
     */
    fun sendDuePayableNotification(
        payable: Payable,
        showOnLockscreen: Boolean = true,
        daysBeforeDue: Int = 0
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

            // Ensure channel exists even if notifications were granted via system settings
            createNotificationChannel()
            if (!isNotificationChannelEnabled()) {
                Log.w(TAG, "Cannot send notification - reminder channel is disabled by user")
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
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val contentText = NotificationScheduleCalculator.buildDueContentText(
                title = payable.title,
                daysUntilDue = daysBeforeDue
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle("Payable Due: ${payable.title}")
                .setContentText(contentText)
                .setSmallIcon(R.drawable.ic_notification)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(visibility)
                .setAutoCancel(true)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(pendingIntent)
                .build()

            notificationManager.notify(payable.id.hashCode(), notification)
            Log.d(TAG, "Notification sent successfully for: ${payable.title}")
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
}
