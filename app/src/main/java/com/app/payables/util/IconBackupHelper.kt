package com.app.payables.util

import android.content.Context
import android.util.Base64
import android.util.Log
import com.app.payables.data.ImportedIconsStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URI

/**
 * Utility class for backing up and restoring icon files.
 * Handles encoding icons to Base64 for cloud backup and decoding them on restore.
 */
object IconBackupHelper {
    private const val TAG = "IconBackupHelper"
    private const val BRAND_LOGOS_DIR = "brand_logos"

    fun getBrandLogosDir(context: Context): File {
        return File(context.filesDir, BRAND_LOGOS_DIR)
    }

    /**
     * Collects all icon files from the brand_logos directory and encodes them as Base64.
     * @return Map of filename to Base64 encoded content
     */
    fun collectIconFiles(context: Context): Map<String, String> {
        val iconFiles = mutableMapOf<String, String>()
        val logosDir = getBrandLogosDir(context)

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
     * Resolves a backed-up icon URI string against [localLogosDir] so cross-device or
     * cross-profile restores where the app data path prefix changed still point to the
     * restored file inside `brand_logos`. Non-file URIs (e.g. `https://`) are returned unchanged.
     */
    internal fun resolveRestoredIconUri(rawUri: String?, localLogosDir: File): String? {
        if (rawUri.isNullOrBlank()) return rawUri

        val parsed = try {
            URI(rawUri)
        } catch (_: Exception) {
            null
        }
        val candidatePath: String? = when {
            parsed?.scheme != null -> {
                if (!parsed.scheme.equals("file", ignoreCase = true)) {
                    return rawUri
                }
                parsed.path
            }
            rawUri.startsWith("file://") -> rawUri.removePrefix("file://")
            else -> rawUri
        }

        if (candidatePath.isNullOrBlank()) return rawUri

        val directFile = File(candidatePath)
        val fileName = directFile.name
        val canonicalDir = localLogosDir.canonicalFile
        val localFile = if (fileName.isNotBlank() && (fileName != ".") && (fileName != "..")) {
            val candidate = File(canonicalDir, fileName).canonicalFile
            if (candidate.parentFile == canonicalDir) candidate else null
        } else {
            null
        }

        val resolvedFile = when {
            (localFile != null) && localFile.exists() -> localFile
            directFile.exists() -> directFile
            else -> null
        } ?: return rawUri

        return resolvedFile.toURI().toString().let { uriStr ->
            // File.toURI() produces "file:/path", whereas Android Uri.fromFile() produces "file:///path"
            if (uriStr.startsWith("file:/") && !uriStr.startsWith("file:///")) {
                "file:///" + uriStr.removePrefix("file:/")
            } else {
                uriStr
            }
        }
    }

    /**
     * Restores icon files from Base64 encoded data.
     * @param iconFiles Map of filename to Base64 encoded content
     * @param importedIconsList List of icon URIs to restore to ImportedIconsStore
     * @param clearExisting When true (replace mode), clears existing ImportedIconsStore entries first;
     * when false (merge mode), preserves existing local icons and merges restored entries.
     */
    fun restoreIconFiles(
        context: Context,
        iconFiles: Map<String, String>,
        importedIconsList: List<String>,
        clearExisting: Boolean = false,
    ) {
        val logosDir = getBrandLogosDir(context)
        if (iconFiles.isNotEmpty() && !logosDir.exists()) {
            logosDir.mkdirs()
        }
        val canonicalLogosDir = logosDir.canonicalFile

        // Restore each icon file safely inside brand_logos (prevent path traversal)
        iconFiles.forEach { (rawFilename, base64Content) ->
            try {
                val safeName = File(rawFilename).name
                if (safeName.isBlank() || (safeName == ".") || (safeName == "..")) {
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

        if (clearExisting) {
            ImportedIconsStore.clearAllIcons(context)
        }

        importedIconsList.forEach { uriString ->
            try {
                val resolvedUri = resolveRestoredIconUri(uriString, canonicalLogosDir) ?: return@forEach
                val parsed = try {
                    URI(resolvedUri)
                } catch (_: Exception) {
                    null
                }
                val isFileUri = parsed?.scheme?.equals("file", ignoreCase = true) == true
                val fileExists = if (isFileUri) {
                    parsed.path?.let { File(it).exists() } == true
                } else {
                    val direct = File(resolvedUri)
                    direct.exists() ||
                        (parsed?.scheme?.equals("http", ignoreCase = true) == true) ||
                        (parsed?.scheme?.equals("https", ignoreCase = true) == true)
                }
                if (fileExists) {
                    ImportedIconsStore.addIcon(context, resolvedUri)
                    Log.d(TAG, "Restored ImportedIconsStore entry: $resolvedUri")
                } else {
                    Log.w(TAG, "Icon file does not exist: $uriString")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to restore ImportedIconsStore entry: $uriString", e)
            }
        }

        Log.i(TAG, "Restored ${iconFiles.size} icon files")
    }
}
