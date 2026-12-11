package com.app.payables.util

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import com.app.payables.PayablesApplication
import com.app.payables.data.Payable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneOffset

sealed class CalendarSyncResult {
    data class Success(val syncedCount: Int) : CalendarSyncResult()
    data object MissingPermission : CalendarSyncResult()
    data object NoWritableCalendar : CalendarSyncResult()
    data class Error(val message: String) : CalendarSyncResult()
}

/**
 * Opt-in local device calendar synchronization via Android's [CalendarContract].
 * Writes upcoming active payable due dates to a dedicated local "Payables" calendar
 * (or tagged events on the primary writable calendar as fallback) so they surface
 * natively in Samsung Calendar, Google Calendar, and Samsung Galaxy Now Brief ("Events and tasks").
 */
object CalendarSyncManager {
    private const val TAG = "CalendarSyncManager"
    private const val LOCAL_ACCOUNT_NAME = "Payables"
    private const val CALENDAR_DISPLAY_NAME = "Payables"
    private const val EVENT_MARKER_PREFIX = "[Payables:"
    private const val EVENT_MARKER_SQL_LIKE = "%[Payables:%"
    private const val SYNC_HORIZON_DAYS = 60L
    private const val MAX_OCCURRENCES_PER_PAYABLE = 6
    private const val PAYABLES_CALENDAR_COLOR = 0xFF2196F3.toInt()

    private val syncMutex = Mutex()

    fun hasCalendarPermissions(context: Context): Boolean {
        val readGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED
        val writeGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED
        return readGranted && writeGranted
    }

    /**
     * Enqueues a non-blocking calendar sync if Calendar Sync is enabled and permissions are granted.
     */
    fun enqueueSyncIfEnabled(context: Context) {
        val app = context.applicationContext as? PayablesApplication ?: return
        if (!app.settingsManager.isCalendarSyncEnabled()) return
        if (!hasCalendarPermissions(app)) return
        app.applicationScope.launch(Dispatchers.IO) {
            runCatching {
                val payables = app.payableRepository.getAllPayablesList()
                syncPayables(app, payables)
            }.onFailure { e ->
                Log.w(TAG, "Background calendar sync failed: ${e.message}")
            }
        }
    }

    /**
     * Synchronizes active payables to the device calendar if the user has enabled Calendar Sync.
     */
    suspend fun syncIfEnabled(context: Context): CalendarSyncResult {
        val appContext = context.applicationContext
        val app = appContext as? PayablesApplication ?: return CalendarSyncResult.Error("Application unavailable.")
        if (!app.settingsManager.isCalendarSyncEnabled()) {
            return CalendarSyncResult.Success(0)
        }
        val payables = app.payableRepository.getAllPayablesList()
        return syncPayables(appContext, payables)
    }

    /**
     * Replaces all Payables-managed calendar events with the current upcoming schedule for [payables].
     */
    suspend fun syncPayables(
        context: Context,
        payables: List<Payable>,
    ): CalendarSyncResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        if (!hasCalendarPermissions(appContext)) {
            return@withContext CalendarSyncResult.MissingPermission
        }

        syncMutex.withLock {
            try {
                val settingsManager = (appContext as? PayablesApplication)?.settingsManager
                    ?: SettingsManager(appContext)
                val targetCalendarId = resolveOrCreateTargetCalendarId(appContext, settingsManager)
                    ?: return@withLock CalendarSyncResult.NoWritableCalendar

                // Clear previously synced Payables events before inserting updated occurrences
                deletePayablesTaggedEvents(appContext)

                val today = LocalDate.now()
                val horizonEnd = today.plusDays(SYNC_HORIZON_DAYS)
                val locale = AppLanguageManager.getEffectiveLocale(appContext)
                val resolver = appContext.contentResolver

                var insertedCount = 0
                val activePayables = payables.filter { !it.isPaused && !it.isFinished }

                for (payable in activePayables) {
                    val upcomingDates = collectUpcomingDueDates(
                        payable = payable,
                        today = today,
                        horizonEnd = horizonEnd,
                    )
                    if (upcomingDates.isEmpty()) continue

                    val amountDouble = payable.amount.toDoubleOrNull()
                    val formattedPrice = if (amountDouble != null) {
                        CurrencyFormatter.formatCurrency(amountDouble, payable.currency, locale)
                    } else {
                        "${payable.amount} ${payable.currency}".trim()
                    }

                    val eventTitle = "${payable.title} · $formattedPrice"
                    val description = buildEventDescription(payable, formattedPrice)

                    for (dueDate in upcomingDates) {
                        val startUtcMillis = dueDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                        val endUtcMillis = dueDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

                        val values = ContentValues().apply {
                            put(CalendarContract.Events.CALENDAR_ID, targetCalendarId)
                            put(CalendarContract.Events.TITLE, eventTitle)
                            put(CalendarContract.Events.DESCRIPTION, description)
                            put(CalendarContract.Events.DTSTART, startUtcMillis)
                            put(CalendarContract.Events.DTEND, endUtcMillis)
                            put(CalendarContract.Events.ALL_DAY, 1)
                            put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
                            put(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_FREE)
                            put(CalendarContract.Events.CUSTOM_APP_PACKAGE, appContext.packageName)
                        }
                        val inserted = resolver.insert(CalendarContract.Events.CONTENT_URI, values)
                        if (inserted != null) {
                            insertedCount++
                        }
                    }
                }

                settingsManager.setCalendarSyncStatus(
                    timestampMillis = System.currentTimeMillis(),
                    syncedCount = insertedCount,
                )
                CalendarSyncResult.Success(insertedCount)
            } catch (e: SecurityException) {
                Log.w(TAG, "Calendar permission revoked during sync: ${e.message}")
                CalendarSyncResult.MissingPermission
            } catch (e: Exception) {
                Log.e(TAG, "Calendar sync failed: ${e.message}", e)
                CalendarSyncResult.Error(e.message ?: "Calendar sync failed.")
            }
        }
    }

    /**
     * Removes all Payables-synced events and deletes the dedicated local "Payables" calendar if present.
     */
    suspend fun clearSyncedEvents(context: Context): Unit = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val settingsManager = (appContext as? PayablesApplication)?.settingsManager
            ?: SettingsManager(appContext)
        if (!hasCalendarPermissions(appContext)) {
            settingsManager.setCalendarSyncStatus(0L, 0)
            return@withContext
        }

        syncMutex.withLock {
            runCatching {
                deletePayablesTaggedEvents(appContext)
                deleteDedicatedLocalCalendar(appContext, settingsManager)
                settingsManager.setCalendarSyncStatus(0L, 0)
            }.onFailure { e ->
                Log.w(TAG, "Failed clearing synced calendar events: ${e.message}")
            }
        }
    }

    internal fun collectUpcomingDueDates(
        payable: Payable,
        today: LocalDate,
        horizonEnd: LocalDate,
    ): List<LocalDate> {
        val billingDate = LocalDate.ofEpochDay(payable.billingDateMillis / Payable.MILLIS_PER_DAY)
        val endDate = payable.endDateMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
        val paidThrough = payable.paidThroughMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }

        val firstDue = Payable.resolveDisplayDueDate(
            billingDate = billingDate,
            cycle = payable.billingCycle,
            isRecurring = payable.isRecurring,
            endDate = endDate,
            today = today,
            paidThroughDate = paidThrough,
        )

        if (endDate != null && firstDue.isAfter(endDate)) return emptyList()
        if (firstDue.isAfter(today.plusDays(365))) return emptyList()

        val dates = mutableListOf(firstDue)
        if (!payable.isRecurring) return dates

        var current = firstDue
        while (dates.size < MAX_OCCURRENCES_PER_PAYABLE) {
            val next = Payable.advanceDueDateByCycle(current, payable.billingCycle)
            if (!next.isAfter(current)) break
            if (next.isAfter(horizonEnd)) break
            if (endDate != null && next.isAfter(endDate)) break
            dates.add(next)
            current = next
        }
        return dates
    }

    private fun buildEventDescription(payable: Payable, formattedPrice: String): String {
        return buildString {
            append("Amount: ")
            append(formattedPrice)
            append("\nCycle: ")
            append(if (payable.isRecurring) payable.billingCycle else "One-time")
            if (payable.category.isNotBlank() && !payable.category.equals("Not set", ignoreCase = true)) {
                append("\nCategory: ")
                append(payable.category)
            }
            if (payable.paymentMethod.isNotBlank() && !payable.paymentMethod.equals("Not set", ignoreCase = true)) {
                append("\nPayment: ")
                append(payable.paymentMethod)
            }
            append("\n")
            append(EVENT_MARKER_PREFIX)
            append(payable.id)
            append("]")
        }
    }

    private fun resolveOrCreateTargetCalendarId(
        context: Context,
        settingsManager: SettingsManager,
    ): Long? {
        val savedId = settingsManager.getCalendarSyncDedicatedId()
        if (savedId > 0L && calendarExists(context, savedId)) {
            return savedId
        }

        findExistingDedicatedCalendarId(context)?.let { existingId ->
            settingsManager.setCalendarSyncDedicatedId(existingId)
            return existingId
        }

        createDedicatedLocalCalendar(context)?.let { createdId ->
            settingsManager.setCalendarSyncDedicatedId(createdId)
            return createdId
        }

        // Fallback if OEM blocks creating a local calendar: use the first visible writable calendar
        return findFallbackWritableCalendarId(context)
    }

    private fun calendarExists(context: Context, calendarId: Long): Boolean {
        val projection = arrayOf(CalendarContract.Calendars._ID)
        val selection = "${CalendarContract.Calendars._ID} = ?"
        val args = arrayOf(calendarId.toString())
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            selection,
            args,
            null,
        )?.use { cursor ->
            return cursor.moveToFirst()
        }
        return false
    }

    private fun findExistingDedicatedCalendarId(context: Context): Long? {
        val projection = arrayOf(CalendarContract.Calendars._ID)
        val selection = "${CalendarContract.Calendars.ACCOUNT_NAME} = ? AND ${CalendarContract.Calendars.ACCOUNT_TYPE} = ?"
        val args = arrayOf(LOCAL_ACCOUNT_NAME, CalendarContract.ACCOUNT_TYPE_LOCAL)
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            selection,
            args,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                return cursor.getLong(0)
            }
        }
        return null
    }

    private fun createDedicatedLocalCalendar(context: Context): Long? {
        return runCatching {
            val uri: Uri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT_NAME)
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                .build()

            val values = ContentValues().apply {
                put(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT_NAME)
                put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                put(CalendarContract.Calendars.NAME, CALENDAR_DISPLAY_NAME)
                put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CALENDAR_DISPLAY_NAME)
                put(CalendarContract.Calendars.CALENDAR_COLOR, PAYABLES_CALENDAR_COLOR)
                put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
                put(CalendarContract.Calendars.OWNER_ACCOUNT, LOCAL_ACCOUNT_NAME)
                put(CalendarContract.Calendars.VISIBLE, 1)
                put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            }

            val insertedUri = context.contentResolver.insert(uri, values)
            insertedUri?.lastPathSegment?.toLongOrNull()
        }.getOrNull()
    }

    private fun findFallbackWritableCalendarId(context: Context): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
        )
        val selection = "${CalendarContract.Calendars.VISIBLE} = 1 AND ${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val args = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        val sortOrder = "${CalendarContract.Calendars.IS_PRIMARY} DESC"
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            selection,
            args,
            sortOrder,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                return cursor.getLong(0)
            }
        }
        return null
    }

    private fun deletePayablesTaggedEvents(context: Context) {
        val selection = "${CalendarContract.Events.DESCRIPTION} LIKE ?"
        val args = arrayOf(EVENT_MARKER_SQL_LIKE)
        context.contentResolver.delete(CalendarContract.Events.CONTENT_URI, selection, args)
    }

    private fun deleteDedicatedLocalCalendar(
        context: Context,
        settingsManager: SettingsManager,
    ) {
        val uri: Uri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT_NAME)
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            .build()
        val selection = "${CalendarContract.Calendars.ACCOUNT_NAME} = ? AND ${CalendarContract.Calendars.ACCOUNT_TYPE} = ?"
        val args = arrayOf(LOCAL_ACCOUNT_NAME, CalendarContract.ACCOUNT_TYPE_LOCAL)
        context.contentResolver.delete(uri, selection, args)
        settingsManager.setCalendarSyncDedicatedId(-1L)
    }
}
