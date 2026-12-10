package com.app.payables.work

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.app.payables.PayablesApplication
import com.app.payables.util.AppNotificationManager
import com.app.payables.util.SettingsManager
import java.util.concurrent.TimeUnit

/**
 * Periodic worker that scans active recurring payables against Google News RSS feeds
 * (analyzed via On-Device Gemini Nano, Cloud Gemini, or local heuristic fallback) and posts
 * a notification when new subscription price-increase news is detected.
 */
class PriceIncreaseScanWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {

    companion object {
        private const val TAG = "PriceIncreaseScanWorker"
        const val WORK_NAME = "price-increase-scan-worker"

        fun syncScheduling(context: Context) {
            val settingsManager = SettingsManager(context)
            val shouldRun = settingsManager.isPushNotificationsEnabled() &&
                settingsManager.isPriceIncreaseNotificationsEnabled()

            val workManager = WorkManager.getInstance(context)
            if (shouldRun) {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.UNMETERED)
                    .setRequiresBatteryNotLow(true)
                    .build()
                val request = PeriodicWorkRequestBuilder<PriceIncreaseScanWorker>(
                    24,
                    TimeUnit.HOURS,
                )
                    .setConstraints(constraints)
                    .setInitialDelay(2, TimeUnit.HOURS)
                    .build()
                workManager.enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request,
                )
            } else {
                workManager.cancelUniqueWork(WORK_NAME)
            }
        }
    }

    override suspend fun doWork(): Result {
        val context = applicationContext
        val app = context as? PayablesApplication ?: return Result.success()
        val settingsManager = app.settingsManager

        if (!settingsManager.isPushNotificationsEnabled() ||
            !settingsManager.isPriceIncreaseNotificationsEnabled()
        ) {
            return Result.success()
        }

        val allPayables = app.payableRepository.getAllPayablesList()
        val hasRecurring = allPayables.any { !it.isPaused && !it.isFinished && it.isRecurring }
        if (!hasRecurring) {
            return Result.success()
        }

        return try {
            val scanResult = app.priceIncreaseTrackerService.scanActivePayables(
                allPayables = allPayables,
                settingsManager = settingsManager,
            )
            if (scanResult.newlyDiscoveredAlerts.isNotEmpty()) {
                val notificationManager = AppNotificationManager(context)
                notificationManager.sendPriceIncreaseAlertNotification(
                    alerts = scanResult.newlyDiscoveredAlerts,
                    showOnLockscreen = settingsManager.getShowOnLockscreen(),
                )
            }
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "Price increase background scan failed: ${e.message}")
            Result.retry()
        }
    }
}
