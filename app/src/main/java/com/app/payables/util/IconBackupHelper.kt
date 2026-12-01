package com.app.payables.util

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.core.net.toUri
import com.app.payables.data.ImportedIconsStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Utility class for backing up and restoring icon files.
 * Handles encoding icons to Base64 for cloud backup and decoding them on restore.
 */
object IconBackupHelper {
    private const val TAG = "IconBackupHelper"
    private const val BRAND_LOGOS_DIR = "brand_logos"

    /**
     * Collects all icon files from the brand_logos directory and encodes them as Base64.
     * @return Map of filename to Base64 encoded content
     */
    fun collectIconFiles(context: Context): Map<String, String> {
        val iconFiles = mutableMapOf<String, String>()
        val logosDir = File(context.filesDir, BRAND_LOGOS_DIR)
        
        if (!logosDir.exists() || !logosDir.isDirectory) {
            Log.d(TAG, "brand_logos directory does not exist")
            return emptyMap()
        }

        logosDir.listFiles()?.forEach { file ->
            if (file.isFile) {
                try {
                    val bytes = FileInputStream(file).use { it.readBytes() }
                    val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    iconFiles[file.name] = base64
                    Log.d(TAG, "Encoded icon: ${file.name} (${bytes.size} bytes)")
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to encode icon: ${file.name}", e)
                }
            }
        }

        Log.i(TAG, "Collected ${iconFiles.size} icon files for backup")
        return iconFiles
    }

    /**
     * Gets the list of icon URIs from ImportedIconsStore.
     * These are the URIs that need to be restored to the ImportedIconsStore after restore.
     */
    fun getImportedIconsList(context: Context): List<String> {
        return ImportedIconsStore.getIcons(context)
    }

    /**
     * Restores icon files from Base64 encoded data.
     * @param iconFiles Map of filename to Base64 encoded content
     * @param importedIconsList List of icon URIs to restore to ImportedIconsStore
     */
    fun restoreIconFiles(
        context: Context,
        iconFiles: Map<String, String>,
        importedIconsList: List<String>
    ) {
        if (iconFiles.isEmpty()) {
            Log.d(TAG, "No icon files to restore")
            return
        }

        val logosDir = File(context.filesDir, BRAND_LOGOS_DIR)
        if (!logosDir.exists()) {
            logosDir.mkdirs()
        }
        val canonicalLogosDir = logosDir.canonicalFile

        // Restore each icon file safely inside brand_logos (prevent path traversal)
        iconFiles.forEach { (rawFilename, base64Content) ->
            try {
                val safeName = File(rawFilename).name
                if (safeName.isBlank() || safeName == "." || safeName == "..") {
                    Log.w(TAG, "Skipping invalid icon filename: $rawFilename")
                    return@forEach
                }
                val outputFile = File(canonicalLogosDir, safeName).canonicalFile
                if (outputFile.parentFile != canonicalLogosDir) {
                    Log.w(TAG, "Blocked path traversal attempt for icon: $rawFilename")
                    return@forEach
                }
                val bytes = Base64.decode(base64Content, Base64.NO_WRAP)
                FileOutputStream(outputFile).use { it.write(bytes) }
                Log.d(TAG, "Restored icon: $safeName (${bytes.size} bytes)")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to restore icon: $rawFilename", e)
            }
        }

        // Restore ImportedIconsStore entries
        // First clear existing entries, then add the restored ones
        ImportedIconsStore.clearAllIcons(context)

        importedIconsList.forEach { uriString ->
            try {
                val uri = uriString.toUri()
                val candidatePath = when (uri.scheme) {
                    "file" -> uri.path
                    null -> uriString
                    else -> null
                }
                if (candidatePath != null) {
                    val directFile = File(candidatePath)
                    val resolvedFile = if (directFile.exists()) {
                        directFile
                    } else {
                        // Support cross-device restores where app data path prefix changed
                        File(canonicalLogosDir, directFile.name)
                    }
                    if (resolvedFile.exists()) {
                        val normalizedUri = if (uri.scheme == "file" || directFile != resolvedFile) {
                            Uri.fromFile(resolvedFile).toString()
                        } else {
                            uriString
                        }
                        ImportedIconsStore.addIcon(context, normalizedUri)
                        Log.d(TAG, "Restored ImportedIconsStore entry: $normalizedUri")
                    } else {
                        Log.w(TAG, "Icon file does not exist: $candidatePath")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to restore ImportedIconsStore entry: $uriString", e)
            }
        }

        Log.i(TAG, "Restored ${iconFiles.size} icon files")
    }
}
