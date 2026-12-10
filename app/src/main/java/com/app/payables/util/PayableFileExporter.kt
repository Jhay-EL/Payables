package com.app.payables.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared file-system helper for exporting payables documents to the user's Downloads folder
 * or sharing temporary generated files via [FileProvider].
 */
object PayableFileExporter {

    private const val SHARED_EXPORTS_DIR = "exports"
    private const val MAX_CACHE_AGE_MS = 24L * 60L * 60L * 1000L

    /**
     * Builds a collision-free, filesystem-safe export filename (e.g., `discord_20261210_235500.pdf`).
     */
    fun buildSafeExportFilename(
        baseName: String,
        extension: String,
        date: Date = Date(),
    ): String {
        val slug = baseName
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(40)
            .ifBlank { "payable" }
        val cleanExt = extension.trim().trimStart('.').lowercase(Locale.US)
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(date)
        return "${slug}_$timestamp.$cleanExt"
    }

    /**
     * Writes an exported file into the public Downloads folder using MediaStore on Android 10+
     * (Scoped Storage) or direct file output on Android 8–9.
     */
    fun saveToDownloads(
        context: Context,
        filename: String,
        mimeType: String,
        writer: (OutputStream) -> Unit,
    ): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, filename)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
            try {
                resolver.openOutputStream(uri)?.use(writer) ?: run {
                    resolver.delete(uri, null, null)
                    return false
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadsDir.exists()) downloadsDir.mkdirs()
            val file = File(downloadsDir, filename)
            FileOutputStream(file).use(writer)
            true
        }
    }

    /**
     * Writes an exported file into cache (`cacheDir/exports/`), exposes it through [FileProvider],
     * and creates a chooser [Intent] ready to be launched on the main thread.
     */
    fun prepareShareIntent(
        context: Context,
        filename: String,
        mimeType: String,
        chooserTitle: String,
        subject: String,
        writer: (OutputStream) -> Unit,
    ): Intent {
        val exportsDir = File(context.cacheDir, SHARED_EXPORTS_DIR)
        if (!exportsDir.exists()) exportsDir.mkdirs()
        pruneStaleCacheFiles(exportsDir)

        val outFile = File(exportsDir, filename)
        FileOutputStream(outFile).use(writer)

        val contentUri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile,
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun pruneStaleCacheFiles(dir: File) {
        val cutoff = System.currentTimeMillis() - MAX_CACHE_AGE_MS
        dir.listFiles()?.forEach { file ->
            if (file.isFile && (file.lastModified() < cutoff)) {
                file.delete()
            }
        }
    }
}
