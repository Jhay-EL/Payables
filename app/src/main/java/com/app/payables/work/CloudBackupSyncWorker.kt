@file:Suppress("unused")

package com.app.payables.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.app.payables.PayablesApplication
import com.app.payables.data.BackupRestoreManager
import com.app.payables.util.GoogleDriveManager
import com.app.payables.util.SettingsManager

/**
 * WorkManager worker that performs automatic cloud backups to Google Drive.
 * Runs according to the configured backup frequency (daily/weekly/on_change).
 */
class CloudBackupSyncWorker(
    context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    companion object {
        const val WORK_NAME = "cloud-backup-sync-worker"
        private const val ON_CHANGE_WORK_NAME = "cloud-backup-on-change"

        fun enqueueOnChange(context: Context) {
            val settingsManager = SettingsManager(context)
            if (settingsManager.getCloudBackupFrequency() != SettingsManager.BACKUP_FREQUENCY_ON_CHANGE) {
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val backupRequest = OneTimeWorkRequestBuilder<CloudBackupSyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                ON_CHANGE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                backupRequest
            )
        }
    }

    override suspend fun doWork(): Result {
        val context = applicationContext
        val settingsManager = SettingsManager(context)
        val googleDriveManager = GoogleDriveManager(context)

        // Check if cloud backup is enabled and user is signed in
        val frequency = settingsManager.getCloudBackupFrequency()
        if (frequency == SettingsManager.BACKUP_FREQUENCY_NEVER) {
            android.util.Log.d("CloudBackupSyncWorker", "Cloud backup is disabled, skipping")
            return Result.success()
        }

        // Enforce weekly interval on the daily periodic worker
        val lastBackup = settingsManager.getLastCloudBackup()
        if (frequency == SettingsManager.BACKUP_FREQUENCY_WEEKLY && lastBackup > 0L) {
            val elapsedMs = System.currentTimeMillis() - lastBackup
            val weeklyIntervalMs = java.util.concurrent.TimeUnit.DAYS.toMillis(7) - java.util.concurrent.TimeUnit.HOURS.toMillis(2)
            if (elapsedMs < weeklyIntervalMs) {
                android.util.Log.d("CloudBackupSyncWorker", "Weekly backup not due yet, skipping")
                return Result.success()
            }
        }

        if (!googleDriveManager.isSignedIn()) {
            android.util.Log.d("CloudBackupSyncWorker", "Not signed in to Google, skipping backup")
            return Result.success()
        }

        return try {
            val application = context as PayablesApplication
            val json = BackupRestoreManager.createBackupJson(
                context = context,
                payableRepository = application.payableRepository,
                categoryRepository = application.categoryRepository,
                customPaymentMethodRepository = application.customPaymentMethodRepository
            )

            when (val uploadResult = googleDriveManager.uploadBackup(json)) {
                is GoogleDriveManager.UploadResult.Success -> {
                    settingsManager.setLastCloudBackup(System.currentTimeMillis())
                    android.util.Log.i("CloudBackupSyncWorker", "Cloud backup completed successfully")
                    Result.success()
                }
                is GoogleDriveManager.UploadResult.NeedsConsent,
                is GoogleDriveManager.UploadResult.NotSignedIn -> {
                    android.util.Log.w("CloudBackupSyncWorker", "Cloud backup skipped: auth/consent required")
                    Result.failure()
                }
                is GoogleDriveManager.UploadResult.Failure -> {
                    android.util.Log.e("CloudBackupSyncWorker", "Cloud backup failed: ${uploadResult.message}")
                    if (uploadResult.isTransient) Result.retry() else Result.failure()
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("CloudBackupSyncWorker", "Cloud backup error", e)
            Result.retry()
        }
    }
}
