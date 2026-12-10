package com.app.payables.util

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.app.payables.MainActivity
import com.app.payables.R
import com.app.payables.data.Payable
import com.app.payables.data.PriceIncreaseAlert
import com.app.payables.work.NotificationBroadcastReceiver
import java.io.File
import java.time.LocalDate

@SuppressLint("MissingPermission")
class AppNotificationManager(private val context: Context) {

    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val settingsManager = SettingsManager(context)

    companion object {
        private const val TAG = "AppNotificationManager"
        const val CHANNEL_ID = "payable_reminders"
        const val URGENT_CHANNEL_ID = "payable_reminders_urgent"
        const val SILENT_CHANNEL_ID = "payable_reminders_silent"
        const val SUMMARY_CHANNEL_ID = "ai_payable_summaries"
        const val PRICE_ALERT_CHANNEL_ID = "price_increase_alerts"
        private const val WEEKLY_SUMMARY_NOTIFICATION_ID = 9001
        private const val MONTHLY_SUMMARY_NOTIFICATION_ID = 9002
        private const val AGENT_REVIEW_NOTIFICATION_ID = 9003
        private const val PRICE_ALERT_NOTIFICATION_ID = 9004
        private const val MARK_PAID_ACTION_SALT = 0x2c1b3c6d
        private const val SNOOZE_ACTION_SALT = 0x4a5b6c7d
        private const val ADVANCE_REMINDER_NOTIF_SALT = 0x1f2e3d4c
        private const val CUSTOM_SOUNDS_DIR = "notification_sounds"

        @Volatile
        private var activePreviewRingtone: Ringtone? = null
    }

    fun getDefaultPayablesSoundUri(): Uri {
        return "android.resource://${context.packageName}/${R.raw.payables_default}".toUri()
    }

    fun resolveActiveNotificationSoundUri(): Uri? {
        return when (settingsManager.getNotificationSoundMode()) {
            SettingsManager.NOTIFICATION_SOUND_SYSTEM_DEFAULT -> {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            }
            SettingsManager.NOTIFICATION_SOUND_SILENT -> null
            SettingsManager.NOTIFICATION_SOUND_CUSTOM -> {
                settingsManager.getNotificationSoundUri()?.toUri()
                    ?: getDefaultPayablesSoundUri()
            }
            else -> getDefaultPayablesSoundUri()
        }
    }

    fun getActiveReminderChannelId(): String {
        return "${CHANNEL_ID}_v${settingsManager.getNotificationChannelVersion()}"
    }

    fun getActiveUrgentChannelId(): String {
        return "${URGENT_CHANNEL_ID}_v${settingsManager.getNotificationChannelVersion()}"
    }

    fun getActiveSummaryChannelId(): String {
        return "${SUMMARY_CHANNEL_ID}_v${settingsManager.getNotificationChannelVersion()}"
    }

    fun getActivePriceAlertChannelId(): String {
        return "${PRICE_ALERT_CHANNEL_ID}_v${settingsManager.getNotificationChannelVersion()}"
    }

    private fun grantSystemUiReadPermissionIfNeeded(uri: Uri?) {
        if ((uri == null) || (uri.scheme != "content")) return
        try {
            context.grantUriPermission(
                "com.android.systemui",
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not grant SystemUI read permission for $uri", e)
        }
    }

    fun importCustomNotificationSound(sourceUri: Uri): Pair<String, String>? {
        return try {
            val locCtx = AppLanguageManager.localizedContext(context)
            var rawDisplayName = locCtx.getString(R.string.notif_custom_tone)
            context.contentResolver.query(sourceUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) rawDisplayName = name
                    }
                }
            }
            val extension = rawDisplayName.substringAfterLast('.', missingDelimiterValue = "mp3")
                .lowercase()
                .filter { it.isLetterOrDigit() }
                .ifBlank { "mp3" }
            val cleanTitle = rawDisplayName.substringBeforeLast('.').ifBlank { locCtx.getString(R.string.notif_custom_tone) }

            val soundsDir = File(context.filesDir, CUSTOM_SOUNDS_DIR).apply { mkdirs() }
            soundsDir.listFiles()?.forEach { oldFile ->
                runCatching { oldFile.delete() }
            }
            val destFile = File(soundsDir, "custom_tone_${System.currentTimeMillis()}.$extension")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            val fileProviderUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                destFile,
            )
            grantSystemUiReadPermissionIfNeeded(fileProviderUri)
            fileProviderUri.toString() to cleanTitle
        } catch (e: Exception) {
            Log.e(TAG, "Failed to import custom notification sound from $sourceUri", e)
            null
        }
    }

    fun playNotificationSoundPreview(uri: Uri?) {
        try {
            activePreviewRingtone?.stop()
            activePreviewRingtone = null
            if (uri == null) return
            val ringtone = RingtoneManager.getRingtone(context, uri)
            activePreviewRingtone = ringtone
            ringtone?.play()
        } catch (e: Exception) {
            Log.w(TAG, "Could not play notification sound preview for $uri", e)
        }
    }

    private fun deleteObsoleteChannels(
        activeReminderId: String,
        activeUrgentId: String,
        activeSummaryId: String,
        activePriceAlertId: String,
    ) {
        try {
            val existing = notificationManager.notificationChannels ?: return
            for (channel in existing) {
                val id = channel.id ?: continue
                val isObsoleteReminder = (id == CHANNEL_ID) || (id.startsWith("${CHANNEL_ID}_v") && (id != activeReminderId))
                val isObsoleteUrgent = (id == URGENT_CHANNEL_ID) || (id.startsWith("${URGENT_CHANNEL_ID}_v") && (id != activeUrgentId))
                val isObsoleteSummary = (id == SUMMARY_CHANNEL_ID) || (id.startsWith("${SUMMARY_CHANNEL_ID}_v") && (id != activeSummaryId))
                val isObsoletePriceAlert = (id == PRICE_ALERT_CHANNEL_ID) || (id.startsWith("${PRICE_ALERT_CHANNEL_ID}_v") && (id != activePriceAlertId))
                if (isObsoleteReminder || isObsoleteUrgent || isObsoleteSummary || isObsoletePriceAlert) {
                    notificationManager.deleteNotificationChannel(id)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to clean up obsolete notification channels", e)
        }
    }

    fun createNotificationChannel() {
        try {
            val activeReminderId = getActiveReminderChannelId()
            val activeUrgentId = getActiveUrgentChannelId()
            val activeSummaryId = getActiveSummaryChannelId()
            val activePriceAlertId = getActivePriceAlertChannelId()
            val soundUri = resolveActiveNotificationSoundUri()
            grantSystemUiReadPermissionIfNeeded(soundUri)
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            deleteObsoleteChannels(
                activeReminderId = activeReminderId,
                activeUrgentId = activeUrgentId,
                activeSummaryId = activeSummaryId,
                activePriceAlertId = activePriceAlertId,
            )

            val locCtx = AppLanguageManager.localizedContext(context)
            val channel = NotificationChannel(
                activeReminderId,
                locCtx.getString(R.string.notif_channel_reminders_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = locCtx.getString(R.string.notif_channel_reminders_desc)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                setShowBadge(true)
                enableLights(true)
                enableVibration(true)
                setSound(soundUri, if (soundUri != null) audioAttributes else null)
            }
            notificationManager.createNotificationChannel(channel)

            val urgentChannel = NotificationChannel(
                activeUrgentId,
                locCtx.getString(R.string.notif_channel_urgent_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = locCtx.getString(R.string.notif_channel_urgent_desc)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                setShowBadge(true)
                enableLights(true)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 150, 300)
                setSound(soundUri, if (soundUri != null) audioAttributes else null)
            }
            notificationManager.createNotificationChannel(urgentChannel)

            val silentChannel = NotificationChannel(
                SILENT_CHANNEL_ID,
                locCtx.getString(R.string.notif_channel_silent_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = locCtx.getString(R.string.notif_channel_silent_desc)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                setShowBadge(true)
                enableVibration(false)
                setSound(null, null)
            }
            notificationManager.createNotificationChannel(silentChannel)

            val summaryChannel = NotificationChannel(
                activeSummaryId,
                locCtx.getString(R.string.notif_channel_summary_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = locCtx.getString(R.string.notif_channel_summary_desc)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                setShowBadge(true)
                setSound(soundUri, if (soundUri != null) audioAttributes else null)
            }
            notificationManager.createNotificationChannel(summaryChannel)

            val priceAlertChannel = NotificationChannel(
                activePriceAlertId,
                locCtx.getString(R.string.notif_channel_price_alert_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = locCtx.getString(R.string.notif_channel_price_alert_desc)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                setShowBadge(true)
                enableLights(true)
                enableVibration(true)
                setSound(soundUri, if (soundUri != null) audioAttributes else null)
            }
            notificationManager.createNotificationChannel(priceAlertChannel)
            Log.d(TAG, "Notification channels created successfully (version=${settingsManager.getNotificationChannelVersion()}, sound=$soundUri)")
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
            val channel = notificationManager.getNotificationChannel(getActiveReminderChannelId()) ?: return true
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
            notificationManager.cancel(payableId.hashCode() xor ADVANCE_REMINDER_NOTIF_SALT)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to cancel notification for $payableId", e)
        }
    }

    private fun canPostToChannel(channelId: String): Boolean {
        if (!hasNotificationPermission()) {
            Log.w(TAG, "Cannot send notification - POST_NOTIFICATIONS permission not granted")
            return false
        }
        if (!areSystemNotificationsEnabled()) {
            Log.w(TAG, "Cannot send notification - system notifications disabled for app")
            return false
        }
        createNotificationChannel()
        if (!isChannelEnabled(channelId)) {
            Log.w(TAG, "Cannot send notification - channel $channelId is disabled by user")
            return false
        }
        return true
    }

    private fun createPayableContentPendingIntent(payable: Payable, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("PAYABLE_ID", payable.id)
            putExtra("OPEN_PAYABLE", true)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun formatAmountAndMethod(payable: Payable, showAmount: Boolean): Pair<String?, String> {
        val locCtx = AppLanguageManager.localizedContext(context)
        val activeLocale = AppLanguageManager.getEffectiveLocale(locCtx)
        val formattedAmount = if (showAmount) {
            payable.amount.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { amountVal ->
                CurrencyFormatter.formatCurrency(amountVal, payable.currency, activeLocale)
            }
        } else {
            null
        }
        val methodSuffix = if (showAmount && payable.paymentMethod.isNotBlank() && (payable.paymentMethod != "Not set")) {
            val methodLabel = LocalizedLabelMapper.paymentMethodLabel(locCtx, payable.paymentMethod)
            locCtx.getString(R.string.notif_via_method, methodLabel)
        } else {
            ""
        }
        return formattedAmount to methodSuffix
    }

    /**
     * Sends an advance reminder notification ahead of [dueDate] on a separate notification ID so it
     * never overwrites or gets confused with the actual due-date notification.
     */
    fun sendAdvanceReminderNotification(
        payable: Payable,
        dueDate: LocalDate,
        daysUntilDue: Int,
        showOnLockscreen: Boolean = true,
        showAmount: Boolean = true,
    ): Boolean {
        return try {
            val activeChannelId = getActiveReminderChannelId()
            if (!canPostToChannel(activeChannelId)) return false

            val soundUri = resolveActiveNotificationSoundUri()
            val visibility = if (showOnLockscreen) {
                NotificationCompat.VISIBILITY_PUBLIC
            } else {
                NotificationCompat.VISIBILITY_SECRET
            }
            val notificationId = payable.id.hashCode() xor ADVANCE_REMINDER_NOTIF_SALT
            val pendingIntent = createPayableContentPendingIntent(payable, notificationId)
            val (formattedAmount, methodSuffix) = formatAmountAndMethod(payable, showAmount)

            val contentTitle = NotificationScheduleCalculator.buildAdvanceReminderTitle(
                title = payable.title,
                daysUntilDue = daysUntilDue,
                context = context,
            )
            val contentText = NotificationScheduleCalculator.buildAdvanceReminderContentText(
                title = payable.title,
                dueDate = dueDate,
                daysUntilDue = daysUntilDue,
                formattedAmount = formattedAmount,
                methodSuffix = methodSuffix,
                context = context,
            )

            val builder = NotificationCompat.Builder(context, activeChannelId)
                .setContentTitle(contentTitle)
                .setContentText(contentText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
                .setSmallIcon(R.drawable.ic_notification)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_VIBRATE or NotificationCompat.DEFAULT_LIGHTS)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setVisibility(visibility)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)

            if (soundUri != null) {
                builder.setSound(soundUri)
            } else {
                builder.setSilent(true)
            }

            notificationManager.notify(notificationId, builder.build())
            Log.d(TAG, "Advance reminder notification sent for: ${payable.title} (due $dueDate)")
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "Security exception sending advance reminder for ${payable.title}", e)
            NotificationErrorHandler.handleNotificationSendError(payable.title, e)
            false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send advance reminder for ${payable.title}", e)
            NotificationErrorHandler.handleNotificationSendError(payable.title, e)
            false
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
            val targetChannelId = when (alertStyle) {
                SettingsManager.DUE_STYLE_URGENT -> getActiveUrgentChannelId()
                SettingsManager.DUE_STYLE_SILENT -> SILENT_CHANNEL_ID
                else -> getActiveReminderChannelId()
            }
            if (!canPostToChannel(targetChannelId)) return false
            val soundUri = if (alertStyle == SettingsManager.DUE_STYLE_SILENT) null else resolveActiveNotificationSoundUri()

            val visibility = if (showOnLockscreen) {
                NotificationCompat.VISIBILITY_PUBLIC
            } else {
                NotificationCompat.VISIBILITY_SECRET
            }

            val pendingIntent = createPayableContentPendingIntent(payable, payable.id.hashCode())

            val locCtx = AppLanguageManager.localizedContext(context)
            val contentTitle = when {
                daysBeforeDue < 0 -> locCtx.getString(R.string.notif_title_overdue, payable.title)
                daysBeforeDue == 0 -> locCtx.getString(R.string.notif_title_due_today, payable.title)
                daysBeforeDue == 1 -> locCtx.getString(R.string.notif_title_due_tomorrow, payable.title)
                else -> locCtx.getString(R.string.notif_title_upcoming, payable.title)
            }

            val (formattedAmount, methodSuffix) = formatAmountAndMethod(payable, showAmount)
            val contentText = if (formattedAmount != null) {
                when {
                    daysBeforeDue < 0 -> locCtx.getString(R.string.notif_body_amount_overdue, formattedAmount, methodSuffix)
                    daysBeforeDue == 0 -> locCtx.getString(R.string.notif_body_amount_due_today, formattedAmount, methodSuffix)
                    daysBeforeDue == 1 -> locCtx.getString(R.string.notif_body_amount_due_tomorrow, formattedAmount, methodSuffix)
                    else -> locCtx.getString(R.string.notif_body_amount_due_in_days, formattedAmount, daysBeforeDue, methodSuffix)
                }
            } else {
                NotificationScheduleCalculator.buildDueContentText(
                    title = payable.title,
                    daysUntilDue = daysBeforeDue,
                    context = context,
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
                        .setDefaults(NotificationCompat.DEFAULT_VIBRATE or NotificationCompat.DEFAULT_LIGHTS)
                        .setCategory(NotificationCompat.CATEGORY_ALARM)
                        .setOngoing(true)
                    if (soundUri != null) builder.setSound(soundUri) else builder.setSilent(true)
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
                        .setDefaults(NotificationCompat.DEFAULT_VIBRATE or NotificationCompat.DEFAULT_LIGHTS)
                        .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    if (soundUri != null) builder.setSound(soundUri) else builder.setSilent(true)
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
                builder.addAction(0, locCtx.getString(R.string.notif_action_mark_paid), markPaidPendingIntent)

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
                builder.addAction(0, locCtx.getString(R.string.notif_action_snooze_1h), snoozePendingIntent)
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
            val channel = notificationManager.getNotificationChannel(getActiveSummaryChannelId()) ?: return true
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

            val activeSummaryChannelId = getActiveSummaryChannelId()
            val soundUri = resolveActiveNotificationSoundUri()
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

            val builder = NotificationCompat.Builder(context, activeSummaryChannelId)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setSmallIcon(R.drawable.ic_notification)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(visibility)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setContentIntent(pendingIntent)

            if (soundUri != null) {
                builder.setSound(soundUri)
            } else {
                builder.setSilent(true)
            }

            notificationManager.notify(notificationId, builder.build())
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

    /**
     * Posts a notification prompting the user to review and confirm a payable drafted by an external AI agent.
     */
    fun sendAgentPayableReviewNotification(
        payableTitle: String,
        amountText: String,
        billingCycle: String,
        dueDateIso: String,
    ): Boolean {
        return try {
            if (!hasNotificationPermission() || !areSystemNotificationsEnabled()) {
                return false
            }
            createNotificationChannel()
            val locCtx = AppLanguageManager.localizedContext(context)
            val channelId = getActiveReminderChannelId()
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_OPEN_AGENT_REVIEW, true)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                AGENT_REVIEW_NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val title = locCtx.getString(R.string.agent_review_notif_title, payableTitle)
            val body = locCtx.getString(R.string.agent_review_notif_body, amountText, billingCycle, dueDateIso)
            val builder = NotificationCompat.Builder(context, channelId)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setSmallIcon(R.drawable.ic_notification)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
            notificationManager.notify(AGENT_REVIEW_NOTIFICATION_ID, builder.build())
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to post AI agent payable review notification", e)
            false
        }
    }

    fun isPriceAlertChannelEnabled(): Boolean {
        return try {
            val channel = notificationManager.getNotificationChannel(getActivePriceAlertChannelId()) ?: return true
            channel.importance != NotificationManager.IMPORTANCE_NONE
        } catch (e: Exception) {
            Log.w(TAG, "Could not inspect price alert notification channel", e)
            true
        }
    }

    /**
     * Posts a notification summarizing newly discovered subscription price-increase news alerts.
     */
    fun sendPriceIncreaseAlertNotification(
        alerts: List<PriceIncreaseAlert>,
        showOnLockscreen: Boolean = true,
    ): Boolean {
        return alerts.isNotEmpty() && try {
            if (!hasNotificationPermission() || !areSystemNotificationsEnabled()) {
                return false
            }
            createNotificationChannel()
            if (!isPriceAlertChannelEnabled()) {
                return false
            }

            val locCtx = AppLanguageManager.localizedContext(context)
            val channelId = getActivePriceAlertChannelId()
            val soundUri = resolveActiveNotificationSoundUri()
            val visibility = if (showOnLockscreen) {
                NotificationCompat.VISIBILITY_PUBLIC
            } else {
                NotificationCompat.VISIBILITY_SECRET
            }

            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_OPEN_PRICE_TRACKER, true)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                PRICE_ALERT_NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val (_, _, payableName, _, _, _, headline, summary) = alerts.first()
            val title = if (alerts.size == 1) {
                locCtx.getString(R.string.price_alert_notif_title_one, payableName)
            } else {
                locCtx.getString(R.string.price_alert_notif_title_other, alerts.size)
            }
            val body = if (alerts.size == 1) {
                summary.ifBlank { headline }
            } else {
                val names = alerts
                    .asSequence()
                    .map(PriceIncreaseAlert::payableName)
                    .distinct()
                    .take(3)
                    .joinToString(", ")
                locCtx.getString(R.string.price_alert_notif_body_other, names)
            }

            val builder = NotificationCompat.Builder(context, channelId)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setSmallIcon(R.drawable.ic_notification)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(visibility)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setContentIntent(pendingIntent)

            if (soundUri != null) {
                builder.setSound(soundUri)
            } else {
                builder.setSilent(true)
            }

            notificationManager.notify(PRICE_ALERT_NOTIFICATION_ID, builder.build())
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "Security exception sending price increase alert notification", e)
            false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send price increase alert notification", e)
            false
        }
    }
}
