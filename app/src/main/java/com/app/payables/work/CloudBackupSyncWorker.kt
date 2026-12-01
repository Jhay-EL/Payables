@file:Suppress("unused")

package com.app.payables.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.app.payables.PayablesApplication
import com.app.payables.data.BackupData
import com.app.payables.util.GoogleDriveManager
import com.app.payables.util.IconBackupHelper
import com.app.payables.util.SettingsManager
import com.google.gson.Gson

/**
 * WorkManager worker that performs automatic cloud backups to Google Drive.
 * Runs according to the configured backup frequency (daily/weekly).
 */
class CloudBackupSyncWorker(
    context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    companion object {
        const val WORK_NAME = "cloud-backup-sync-worker"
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

        // Enforce weekly interval on the daily periodic worker (skip if not triggered explicitly on change)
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
            val payableRepository = application.payableRepository
            val categoryRepository = application.categoryRepository
            val customPaymentMethodRepository = application.customPaymentMethodRepository

            val payables = payableRepository.getAllPayablesList()
            val categories = categoryRepository.getNonDefaultCategoriesList()
            val customPaymentMethods = customPaymentMethodRepository.getAllCustomPaymentMethodsList()
            
            // Collect icon files for backup
            val iconFiles = IconBackupHelper.collectIconFiles(context)
            val importedIconsList = IconBackupHelper.getImportedIconsList(context)

            val backupData = BackupData(
                payables = payables,
                categories = categories,
                customPaymentMethods = customPaymentMethods,
                iconFiles = iconFiles,
                importedIconsList = importedIconsList
            )
            val json = Gson().toJson(backupData)

            // Upload to Google Drive
            val success = googleDriveManager.uploadBackup(json)
            
            if (success) {
                settingsManager.setLastCloudBackup(System.currentTimeMillis())
                android.util.Log.i("CloudBackupSyncWorker", "Cloud backup completed successfully")
                Result.success()
            } else {
                android.util.Log.e("CloudBackupSyncWorker", "Cloud backup failed")
                Result.retry()
            }
        } catch (e: Exception) {
            android.util.Log.e("CloudBackupSyncWorker", "Cloud backup error", e)
            Result.retry()
        }
    }
}
