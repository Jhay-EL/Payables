@file:Suppress("unused")

package com.app.payables.util

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.http.ByteArrayContent
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import com.google.api.services.drive.model.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import java.io.ByteArrayOutputStream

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
        return account != null && GoogleSignIn.hasPermissions(account, Scope(DriveScopes.DRIVE_APPDATA))
    }

    /**
     * Get the signed-in user's email address.
     */
    fun getSignedInEmail(): String? {
        return getSignedInAccount()?.email
    }

    /**
     * Get the sign-in intent to launch from an Activity.
     */
    fun getSignInIntent(): Intent {
        return signInClient.signInIntent
    }

    /**
     * Handle the sign-in result from Activity.onActivityResult.
     * Returns a [SignInResult] with the account on success, or a user-friendly error message on failure.
     */
    suspend fun handleSignInResult(data: Intent?): SignInResult {
        return withContext(Dispatchers.IO) {
            try {
                val task = GoogleSignIn.getSignedInAccountFromIntent(data)
                SignInResult.Success(task.result)
            } catch (e: Exception) {
                android.util.Log.e("GoogleDriveManager", "Sign-in failed", e)
                val message = when {
                    e is ApiException && e.statusCode == CommonStatusCodes.NETWORK_ERROR ->
                        "Network error. Please check your internet connection and try again."
                    e is ApiException && e.statusCode == CommonStatusCodes.SIGN_IN_REQUIRED ->
                        "Sign-in is required. Please try again."
                    e is ApiException && (e.statusCode == CommonStatusCodes.CANCELED || e.statusCode == 12501) ->
                        "Sign-in was cancelled."
                    e is ApiException ->
                        "Sign-in failed (error ${e.statusCode}). Please try again."
                    else ->
                        "Sign-in failed: ${e.localizedMessage ?: "Unknown error"}. Please try again."
                }
                SignInResult.Failure(message)
            }
        }
    }

    /**
     * Sign out of Google account.
     */
    suspend fun signOut() {
        withContext(Dispatchers.IO) {
            try {
                signInClient.signOut()
            } catch (e: Exception) {
                android.util.Log.e("GoogleDriveManager", "Sign-out failed", e)
            }
        }
    }

    /**
     * Get a configured Drive service instance for the signed-in account.
     */
    private fun getDriveService(): Drive? {
        val account = getSignedInAccount() ?: return null
        
        val credential = GoogleAccountCredential.usingOAuth2(
            context,
            listOf(DriveScopes.DRIVE_APPDATA)
        )
        credential.selectedAccount = account.account

        return Drive.Builder(
            NetHttpTransport(),
            GsonFactory.getDefaultInstance(),
            credential
        )
            .setApplicationName("Payables")
            .build()
    }

    /**
     * Upload backup data to Google Drive app data folder.
     * Creates a new backup file or updates existing one.
     * Returns true on success, false on failure.
     */
    suspend fun uploadBackup(jsonData: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val driveService = getDriveService() ?: return@withContext false

                // Check if backup file already exists
                val existingFileId = findBackupFile(driveService)

                val fileMetadata = File().apply {
                    name = BACKUP_FILE_NAME
                    if (existingFileId == null) {
                        parents = listOf("appDataFolder")
                    }
                }

                val contentStream = ByteArrayContent.fromString(BACKUP_MIME_TYPE, jsonData)

                if (existingFileId != null) {
                    // Update existing file
                    driveService.files()
                        .update(existingFileId, fileMetadata, contentStream)
                        .execute()
                } else {
                    // Create new file
                    driveService.files()
                        .create(fileMetadata, contentStream)
                        .setFields("id")
                        .execute()
                }

                android.util.Log.i("GoogleDriveManager", "Backup uploaded successfully")
                true
            } catch (e: Exception) {
                android.util.Log.e("GoogleDriveManager", "Backup upload failed", e)
                false
            }
        }
    }

    /**
     * Download the most recent backup from Google Drive.
     * Returns the JSON string on success, null on failure or if no backup exists.
     */
    suspend fun downloadBackup(): String? {
        return withContext(Dispatchers.IO) {
            try {
                val driveService = getDriveService() ?: return@withContext null

                val fileId = findBackupFile(driveService) ?: return@withContext null

                val outputStream = ByteArrayOutputStream()
                driveService.files()
                    .get(fileId)
                    .executeMediaAndDownloadTo(outputStream)

                val jsonData = outputStream.toString("UTF-8")
                android.util.Log.i("GoogleDriveManager", "Backup downloaded successfully")
                jsonData
            } catch (e: Exception) {
                android.util.Log.e("GoogleDriveManager", "Backup download failed", e)
                null
            }
        }
    }

    /**
     * Get info about the last backup (if any).
     * Returns a pair of (file ID, modified time) or null if no backup exists.
     */
    suspend fun getBackupInfo(): BackupInfo? {
        return withContext(Dispatchers.IO) {
            try {
                val driveService = getDriveService() ?: return@withContext null

                val result = driveService.files().list()
                    .setSpaces("appDataFolder")
                    .setFields("files(id, name, modifiedTime)")
                    .setQ("name = '$BACKUP_FILE_NAME'")
                    .execute()

                val file = result.files?.firstOrNull() ?: return@withContext null
                
                BackupInfo(
                    fileId = file.id,
                    modifiedTime = file.modifiedTime?.value ?: 0L
                )
            } catch (e: Exception) {
                android.util.Log.e("GoogleDriveManager", "Failed to get backup info", e)
                null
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
                val fileId = findBackupFile(driveService) ?: return@withContext true // No file = success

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
     * Find the backup file ID in app data folder.
     */
    private fun findBackupFile(driveService: Drive): String? {
        val result = driveService.files().list()
            .setSpaces("appDataFolder")
            .setFields("files(id, name)")
            .setQ("name = '$BACKUP_FILE_NAME'")
            .execute()

        return result.files?.firstOrNull()?.id
    }

    /**
     * Info about a backup file on Google Drive.
     */
    data class BackupInfo(
        val fileId: String,
        val modifiedTime: Long
    )
}
