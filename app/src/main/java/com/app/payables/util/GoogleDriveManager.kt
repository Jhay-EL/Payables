@file:Suppress("unused", "DEPRECATION")

package com.app.payables.util

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException
import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.google.api.client.http.ByteArrayContent
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import com.google.api.services.drive.model.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Manager class for Google Drive backup operations.
 * Handles authentication, backup upload, and restore download.
 */
class GoogleDriveManager(private val context: Context) {

    companion object {
        private const val BACKUP_FILE_NAME = "payables_backup.json"
        private const val BACKUP_MIME_TYPE = "application/json"
    }

    /**
     * Represents the result of a Google Sign-In attempt.
     */
    sealed class SignInResult {
        data class Success(val account: GoogleSignInAccount) : SignInResult()
        data class Failure(val message: String) : SignInResult()
    }

    sealed class UploadResult {
        data object Success : UploadResult()
        data object NotSignedIn : UploadResult()
        data class NeedsConsent(val intent: Intent) : UploadResult()
        data class Failure(val message: String, val isTransient: Boolean = false) : UploadResult()
    }

    sealed class DownloadResult {
        data class Success(val jsonData: String) : DownloadResult()
        data object NotFound : DownloadResult()
        data object NotSignedIn : DownloadResult()
        data class NeedsConsent(val intent: Intent) : DownloadResult()
        data class Failure(val message: String) : DownloadResult()
    }

    sealed class BackupInfoResult {
        data class Found(val info: BackupInfo) : BackupInfoResult()
        data object NotFound : BackupInfoResult()
        data object NotSignedIn : BackupInfoResult()
        data class NeedsConsent(val intent: Intent) : BackupInfoResult()
        data class Failure(val message: String) : BackupInfoResult()
    }

    private val gso: GoogleSignInOptions by lazy {
        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(DriveScopes.DRIVE_APPDATA))
            .build()
    }

    private val signInClient: GoogleSignInClient by lazy {
        GoogleSignIn.getClient(context, gso)
    }

    /**
     * Get the currently signed-in Google account, if any.
     */
    fun getSignedInAccount(): GoogleSignInAccount? {
        return GoogleSignIn.getLastSignedInAccount(context)
    }

    /**
     * Check if user is currently signed in with required Drive scope.
     */
    fun isSignedIn(): Boolean {
        val account = getSignedInAccount()
        return (account != null) && GoogleSignIn.hasPermissions(account, Scope(DriveScopes.DRIVE_APPDATA))
    }

    /**
     * Get the signed-in user's email address (only when Drive scope is granted).
     */
    fun getSignedInEmail(): String? {
        return if (isSignedIn()) getSignedInAccount()?.email else null
    }

    /**
     * Get the sign-in intent to launch from an Activity.
     */
    fun getSignInIntent(): Intent {
        return signInClient.signInIntent
    }

    /**
     * Handle the sign-in result from Activity.onActivityResult.
     * Verifies that the Drive appData scope was actually granted.
     */
    suspend fun handleSignInResult(data: Intent?): SignInResult {
        return withContext(Dispatchers.IO) {
            try {
                val task = GoogleSignIn.getSignedInAccountFromIntent(data)
                val account = task.result
                if (!GoogleSignIn.hasPermissions(account, Scope(DriveScopes.DRIVE_APPDATA))) {
                    return@withContext SignInResult.Failure(
                        "Google Drive permission was not granted. Please allow Drive access to use cloud backup.",
                    )
                }
                SignInResult.Success(account)
            } catch (e: Exception) {
                android.util.Log.e("GoogleDriveManager", "Sign-in failed", e)
                val message = when (e) {
                    is ApiException -> when (e.statusCode) {
                        CommonStatusCodes.NETWORK_ERROR ->
                            "Network error. Please check your internet connection and try again."
                        CommonStatusCodes.SIGN_IN_REQUIRED ->
                            "Sign-in is required. Please try again."
                        CommonStatusCodes.CANCELED, 12501 ->
                            "Sign-in was cancelled."
                        else ->
                            "Sign-in failed (error ${e.statusCode}). Please try again."
                    }
                    else ->
                        "Sign-in failed: ${e.localizedMessage ?: "Unknown error"}. Please try again."
                }
                SignInResult.Failure(message)
            }
        }
    }

    /**
     * Sign out of Google account and await completion.
     */
    suspend fun signOut() {
        withContext(Dispatchers.IO) {
            try {
                suspendCancellableCoroutine<Unit> { cont ->
                    signInClient.signOut().addOnCompleteListener {
                        if (cont.isActive) cont.resume(Unit)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("GoogleDriveManager", "Sign-out failed", e)
            }
        }
    }

    /**
     * Get a configured Drive service instance for the signed-in account with Drive scope.
     */
    private fun getDriveService(): Drive? {
        val account = getSignedInAccount() ?: return null
        if (!GoogleSignIn.hasPermissions(account, Scope(DriveScopes.DRIVE_APPDATA))) {
            return null
        }

        val credential = GoogleAccountCredential.usingOAuth2(
            context,
            listOf(DriveScopes.DRIVE_APPDATA),
        )
        credential.selectedAccount = account.account

        return Drive.Builder(
            NetHttpTransport(),
            GsonFactory.getDefaultInstance(),
            credential,
        )
            .setApplicationName("Payables")
            .build()
    }

    private fun describeDriveError(e: Exception): String {
        return when (e) {
            is GoogleJsonResponseException -> {
                val apiMsg = e.details?.message
                if (!apiMsg.isNullOrBlank()) "$apiMsg (HTTP ${e.statusCode})"
                else "Google Drive error (HTTP ${e.statusCode})"
            }
            is IOException -> "Network error: ${e.localizedMessage ?: "Check your connection"}"
            else -> e.localizedMessage ?: "Unknown error"
        }
    }

    /**
     * Upload backup data to Google Drive app data folder.
     * Creates a new backup file or updates the most recent existing one.
     */
    suspend fun uploadBackup(jsonData: String): UploadResult {
        return withContext(Dispatchers.IO) {
            try {
                val driveService = getDriveService() ?: return@withContext UploadResult.NotSignedIn

                val existingFileId = findBackupFile(driveService)

                val fileMetadata = File().apply {
                    name = BACKUP_FILE_NAME
                    if (existingFileId == null) {
                        parents = listOf("appDataFolder")
                    }
                }

                val contentStream = ByteArrayContent.fromString(BACKUP_MIME_TYPE, jsonData)

                if (existingFileId != null) {
                    driveService.files()
                        .update(existingFileId, fileMetadata, contentStream)
                        .execute()
                } else {
                    driveService.files()
                        .create(fileMetadata, contentStream)
                        .setFields("id")
                        .execute()
                }

                android.util.Log.i("GoogleDriveManager", "Backup uploaded successfully")
                UploadResult.Success
            } catch (e: UserRecoverableAuthIOException) {
                android.util.Log.w("GoogleDriveManager", "Drive upload needs consent", e)
                UploadResult.NeedsConsent(e.intent)
            } catch (e: Exception) {
                android.util.Log.e("GoogleDriveManager", "Backup upload failed", e)
                val isTransient = when (e) {
                    is GoogleJsonResponseException -> (e.statusCode >= 500) || (e.statusCode == 429)
                    is IOException -> true
                    else -> false
                }
                UploadResult.Failure(describeDriveError(e), isTransient = isTransient)
            }
        }
    }

    /**
     * Download the most recent backup from Google Drive.
     */
    suspend fun downloadBackup(): DownloadResult {
        return withContext(Dispatchers.IO) {
            try {
                val driveService = getDriveService() ?: return@withContext DownloadResult.NotSignedIn

                val fileId = findBackupFile(driveService) ?: return@withContext DownloadResult.NotFound

                val outputStream = ByteArrayOutputStream()
                driveService.files()[fileId]
                    .executeMediaAndDownloadTo(outputStream)

                val jsonData = outputStream.toString("UTF-8")
                android.util.Log.i("GoogleDriveManager", "Backup downloaded successfully")
                DownloadResult.Success(jsonData)
            } catch (e: UserRecoverableAuthIOException) {
                android.util.Log.w("GoogleDriveManager", "Drive download needs consent", e)
                DownloadResult.NeedsConsent(e.intent)
            } catch (e: Exception) {
                android.util.Log.e("GoogleDriveManager", "Backup download failed", e)
                DownloadResult.Failure(describeDriveError(e))
            }
        }
    }

    /**
     * Get info about the most recent backup (if any).
     */
    suspend fun getBackupInfo(): BackupInfoResult {
        return withContext(Dispatchers.IO) {
            try {
                val driveService = getDriveService() ?: return@withContext BackupInfoResult.NotSignedIn

                val result = driveService.files().list()
                    .setSpaces("appDataFolder")
                    .setOrderBy("modifiedTime desc")
                    .setFields("files(id, name, modifiedTime)")
                    .setQ("name = '$BACKUP_FILE_NAME' and trashed = false")
                    .execute()

                val file = result.files?.firstOrNull() ?: return@withContext BackupInfoResult.NotFound

                BackupInfoResult.Found(
                    BackupInfo(
                        fileId = file.id,
                        modifiedTime = file.modifiedTime?.value ?: 0L,
                    ),
                )
            } catch (e: UserRecoverableAuthIOException) {
                android.util.Log.w("GoogleDriveManager", "Drive backup info needs consent", e)
                BackupInfoResult.NeedsConsent(e.intent)
            } catch (e: Exception) {
                android.util.Log.e("GoogleDriveManager", "Failed to get backup info", e)
                BackupInfoResult.Failure(describeDriveError(e))
            }
        }
    }

    /**
     * Delete the backup file from Google Drive.
     * Returns true on success.
     */
    suspend fun deleteBackup(): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val driveService = getDriveService() ?: return@withContext false
                val fileId = findBackupFile(driveService) ?: return@withContext true

                driveService.files().delete(fileId).execute()
                android.util.Log.i("GoogleDriveManager", "Backup deleted successfully")
                true
            } catch (e: Exception) {
                android.util.Log.e("GoogleDriveManager", "Backup deletion failed", e)
                false
            }
        }
    }

    /**
     * Find the most recent backup file ID in app data folder.
     */
    private fun findBackupFile(driveService: Drive): String? {
        val result = driveService.files().list()
            .setSpaces("appDataFolder")
            .setOrderBy("modifiedTime desc")
            .setFields("files(id, name, modifiedTime)")
            .setQ("name = '$BACKUP_FILE_NAME' and trashed = false")
            .execute()

        return result.files?.firstOrNull()?.id
    }

    /**
     * Info about a backup file on Google Drive.
     */
    data class BackupInfo(
        val fileId: String,
        val modifiedTime: Long,
    )
}
