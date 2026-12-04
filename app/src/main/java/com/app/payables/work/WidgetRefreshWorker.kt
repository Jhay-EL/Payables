package com.app.payables.work

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.app.payables.widget.WidgetBootReceiver
import com.app.payables.widget.WidgetUtils
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Keeps home-screen widgets refreshed periodically and on expedited one-off runs
 * so widgets stay active even after the user closes or swipes the app away.
 */
class WidgetRefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "WidgetRefreshWorker"
        private const val PERIODIC_WORK_NAME = "widget-periodic-refresh"
        private const val IMMEDIATE_WORK_NAME = "widget-immediate-refresh"
        private const val MIDNIGHT_REQUEST_CODE = 9001

        fun computeDelayUntilNextMidnightMillis(now: ZonedDateTime = ZonedDateTime.now()): Long {
            val nextMidnight = now.toLocalDate()
                .plusDays(1)
                .atTime(0, 1)
                .atZone(now.zone)
            return Duration.between(now, nextMidnight).toMillis().coerceAtLeast(60_000L)
        }

        fun schedulePeriodic(context: Context) {
            val appContext = context.applicationContext
            val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(30, TimeUnit.MINUTES)
                .build()

            WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun enqueueImmediate(context: Context) {
            val appContext = context.applicationContext
            val builder = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            val request = builder.build()

            WorkManager.getInstance(appContext).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(PERIODIC_WORK_NAME)
        }

        fun scheduleMidnightRefresh(context: Context) {
            val appContext = context.applicationContext
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val triggerAtMillis = System.currentTimeMillis() + computeDelayUntilNextMidnightMillis()
            val pendingIntent = buildMidnightPendingIntent(appContext)
            try {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to schedule midnight widget refresh: ${e.message}")
            }
        }

        fun cancelMidnightRefresh(context: Context) {
            val appContext = context.applicationContext
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            alarmManager.cancel(buildMidnightPendingIntent(appContext))
        }

        fun syncSchedulingWithActiveWidgets(context: Context) {
            val appContext = context.applicationContext
            if (WidgetUtils.hasAnyActiveWidgets(appContext)) {
                schedulePeriodic(appContext)
                scheduleMidnightRefresh(appContext)
            } else {
                cancelPeriodic(appContext)
                cancelMidnightRefresh(appContext)
            }
        }

        private fun buildMidnightPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, WidgetBootReceiver::class.java).apply {
                action = WidgetUtils.ACTION_MIDNIGHT_WIDGET_REFRESH
            }
            return PendingIntent.getBroadcast(
                context,
                MIDNIGHT_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    override suspend fun doWork(): Result {
        return try {
            if (WidgetUtils.hasAnyActiveWidgets(applicationContext)) {
                WidgetUtils.updateAllWidgetProviders(applicationContext)
                scheduleMidnightRefresh(applicationContext)
            }
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Widget refresh failed", e)
            Result.retry()
        }
    }
}
