package com.app.payables.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.OpenableColumns
import android.util.Log
import com.app.payables.util.SettingsManager
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

data class ImportedLocalModel(
    val path: String,
    val displayName: String,
    val sizeBytes: Long,
)

/**
 * On-device LLM inference service powered by LiteRT-LM for user-imported `.litertlm` model files
 * (such as Gemma, Qwen, or Phi models exported/downloaded for Android).
 */
class LocalLlmSubscriptionService(
    context: Context,
) {
    companion object {
        private const val TAG = "LocalLlmSubService"
        private const val MODELS_DIR_NAME = "local_ai_models"
        private const val COPY_BUFFER_BYTES = 256 * 1024
        private const val MIN_STORAGE_HEADROOM_BYTES = 64L * 1024L * 1024L
        const val EDGE_GALLERY_PACKAGE = "com.google.ai.edge.gallery"

        fun isEdgeGalleryInstalled(context: Context): Boolean {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(
                        EDGE_GALLERY_PACKAGE,
                        PackageManager.PackageInfoFlags.of(0),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(EDGE_GALLERY_PACKAGE, 0)
                }
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            } catch (_: Throwable) {
                false
            }
        }

        fun launchEdgeGallery(context: Context): Boolean {
            return try {
                val launchIntent = context.packageManager.getLaunchIntentForPackage(EDGE_GALLERY_PACKAGE)
                    ?: return false
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                true
            } catch (_: Throwable) {
                false
            }
        }

        fun clearAllImportedModels(context: Context) {
            runCatching {
                File(context.filesDir, MODELS_DIR_NAME).deleteRecursively()
            }
        }

        internal fun sanitizeModelFileName(rawName: String): String {
            val base = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
            val cleaned = base.replace(Regex("[^A-Za-z0-9._-]"), "_")
            return cleaned.ifBlank { "local_model.litertlm" }
        }
    }

    private val appContext = context.applicationContext
    private val inferenceMutex = Mutex()
    private val engineLock = Any()

    @Volatile
    private var logSeverityConfigured = false

    @Volatile
    private var activeEngine: Engine? = null

    @Volatile
    private var activeModelPath: String? = null

    @Volatile
    private var activeBackendKey: String? = null

    private val _isEngineLoaded = MutableStateFlow(false)
    val isEngineLoaded: StateFlow<Boolean> = _isEngineLoaded.asStateFlow()

    private fun modelsDir(): File = File(appContext.filesDir, MODELS_DIR_NAME).apply { mkdirs() }

    fun isModelReady(settingsManager: SettingsManager): Boolean = settingsManager.hasReadyLocalAiModel()

    fun getLoadedModelInfo(settingsManager: SettingsManager): ImportedLocalModel? {
        val path = settingsManager.getLocalAiModelPath()
        if (path.isBlank()) return null
        val file = File(path)
        if ((!file.isFile) || (file.length() <= 0L)) return null
        val name = settingsManager.getLocalAiModelName().ifBlank { file.name }
        val size = settingsManager.getLocalAiModelSizeBytes().takeIf { it > 0L } ?: file.length()
        return ImportedLocalModel(
            path = file.absolutePath,
            displayName = name,
            sizeBytes = size,
        )
    }

    /**
     * Copies a user-selected `.litertlm` model file into Payables' private internal storage.
     */
    suspend fun importModelFromUri(
        uri: Uri,
        settingsManager: SettingsManager,
        onProgress: (bytesCopied: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Result<ImportedLocalModel> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        try {
            val (rawDisplayName, reportedSize) = queryDisplayNameAndSize(uri)
            val displayName = rawDisplayName?.trim().orEmpty()
                .ifBlank { uri.lastPathSegment?.substringAfterLast('/') ?: "local_model.litertlm" }

            if (!displayName.lowercase(Locale.ROOT).endsWith(".litertlm")) {
                return@withContext Result.failure(
                    IllegalArgumentException("Unsupported format. Please select a .litertlm model file."),
                )
            }

            val targetDir = modelsDir()
            if (reportedSize > 0L) {
                val availableBytes = StatFs(targetDir.absolutePath).availableBytes
                if (availableBytes < (reportedSize + MIN_STORAGE_HEADROOM_BYTES)) {
                    return@withContext Result.failure(
                        IllegalStateException("Not enough free internal storage to import this model."),
                    )
                }
            }

            tempFile = File(targetDir, "importing_${System.currentTimeMillis()}.tmp")
            val totalCopied = appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    var copied = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        onProgress(copied, reportedSize)
                    }
                    output.fd.sync()
                    copied
                }
            } ?: return@withContext Result.failure(
                IllegalStateException("Could not open the selected model file."),
            )

            if (totalCopied <= 0L) {
                tempFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("The selected model file is empty."),
                )
            }

            closeActiveEngine()
            // Remove older imported models so we don't keep unused multi-GB files
            targetDir.listFiles()?.forEach { existing ->
                if (existing.absolutePath != tempFile.absolutePath) {
                    existing.deleteRecursively()
                }
            }

            val finalFile = File(targetDir, sanitizeModelFileName(displayName))
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }

            val finalSize = finalFile.length()
            settingsManager.setLocalAiModel(
                path = finalFile.absolutePath,
                displayName = displayName,
                sizeBytes = finalSize,
            )

            Result.success(
                ImportedLocalModel(
                    path = finalFile.absolutePath,
                    displayName = displayName,
                    sizeBytes = finalSize,
                ),
            )
        } catch (e: CancellationException) {
            tempFile?.delete()
            throw e
        } catch (e: Throwable) {
            tempFile?.delete()
            safeLogWarn("Model import failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun removeLoadedModel(settingsManager: SettingsManager) = withContext(Dispatchers.IO) {
        closeActiveEngine()
        clearAllImportedModels(appContext)
        settingsManager.clearLocalAiModel()
    }

    suspend fun unloadModel() = withContext(Dispatchers.IO) {
        inferenceMutex.withLock {
            closeActiveEngine()
        }
    }

    fun closeActiveEngine() {
        synchronized(engineLock) {
            runCatching { activeEngine?.close() }
            activeEngine = null
            activeModelPath = null
            activeBackendKey = null
            _isEngineLoaded.value = false
        }
    }

    suspend fun loadModel(settingsManager: SettingsManager): GeminiResult<Unit> = withContext(Dispatchers.IO) {
        val (modelPath) = getLoadedModelInfo(settingsManager)
            ?: return@withContext GeminiResult.NetworkError(
                "No local .litertlm model imported. Import one in Settings → AI Engine.",
            )

        inferenceMutex.withLock {
            try {
                currentCoroutineContext().ensureActive()
                getOrInitEngine(
                    modelPath = modelPath,
                    backendKey = settingsManager.getLocalAiModelBackend(),
                )
                GeminiResult.Success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                safeLogWarn("Local model load failed: ${e.message}")
                GeminiResult.NetworkError(
                    e.message?.takeIf { it.isNotBlank() } ?: "Could not load local model.",
                )
            }
        }
    }

    suspend fun generateText(
        prompt: String,
        settingsManager: SettingsManager,
        temperature: Double = 0.2,
    ): GeminiResult<String> = withContext(Dispatchers.IO) {
        val (modelPath) = getLoadedModelInfo(settingsManager)
            ?: return@withContext GeminiResult.NetworkError(
                "No local .litertlm model imported. Import one in Settings → AI Engine.",
            )

        inferenceMutex.withLock {
            try {
                currentCoroutineContext().ensureActive()
                val engine = getOrInitEngine(
                    modelPath = modelPath,
                    backendKey = settingsManager.getLocalAiModelBackend(),
                )
                val conversationConfig = ConversationConfig(
                    samplerConfig = SamplerConfig(
                        topK = 40,
                        topP = 0.95,
                        temperature = temperature.coerceIn(0.0, 1.5),
                        seed = 0,
                    ),
                )
                val rawText = engine.createConversation(conversationConfig).use { conversation ->
                    val response = conversation.sendMessage(prompt)
                    response.contents.contents
                        .asSequence()
                        .filterIsInstance<Content.Text>()
                        .joinToString(separator = "", transform = Content.Text::text)
                        .ifBlank { response.toString() }
                        .trim()
                }
                if (rawText.isEmpty()) {
                    GeminiResult.ParseError("Local model returned an empty response.")
                } else {
                    GeminiResult.Success(rawText)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                safeLogWarn("Local model inference failed: ${e.message}")
                GeminiResult.NetworkError(
                    e.message?.takeIf { it.isNotBlank() } ?: "Local model inference failed.",
                )
            }
        }
    }

    suspend fun extractSubscriptions(
        emails: List<FilteredEmailMessage>,
        existingCategoryNames: List<String>,
        settingsManager: SettingsManager,
        existingPaymentMethods: List<String> = emptyList(),
        defaultCurrency: String = "EUR",
        onEmailProgress: (emailIndex: Int, totalEmails: Int) -> Unit = { _, _ -> },
    ): GeminiResult<List<DetectedSubscription>> = withContext(Dispatchers.IO) {
        if (emails.isEmpty()) return@withContext GeminiResult.Success(emptyList())
        if (!isModelReady(settingsManager)) {
            return@withContext GeminiResult.NetworkError(
                "No local .litertlm model imported. Import one in Settings → AI Engine.",
            )
        }

        GeminiNanoSubscriptionService.extractSubscriptionsOneByOne(
            emails = emails,
            existingCategoryNames = existingCategoryNames,
            existingPaymentMethods = existingPaymentMethods,
            defaultCurrency = defaultCurrency,
            logLabel = "Local LiteRT-LM",
            onEmailProgress = onEmailProgress,
        ) { prompt ->
            (generateText(prompt = prompt, settingsManager = settingsManager, temperature = 0.1) as? GeminiResult.Success)?.value
        }
    }

    private fun getOrInitEngine(modelPath: String, backendKey: String): Engine {
        synchronized(engineLock) {
            val existing = activeEngine
            if ((existing != null) &&
                existing.isInitialized() &&
                (activeModelPath == modelPath) &&
                (activeBackendKey == backendKey)
            ) {
                return existing
            }

            runCatching { existing?.close() }
            activeEngine = null
            activeModelPath = null
            activeBackendKey = null
            _isEngineLoaded.value = false

            if (!logSeverityConfigured) {
                runCatching { Engine.setNativeMinLogSeverity(LogSeverity.ERROR) }
                logSeverityConfigured = true
            }

            val preferGpu = backendKey == SettingsManager.LOCAL_AI_BACKEND_GPU
            val cacheDirPath = appContext.cacheDir.absolutePath

            val engine = if (preferGpu) {
                try {
                    createAndInitializeEngine(modelPath, Backend.GPU(), cacheDirPath)
                } catch (gpuError: Throwable) {
                    safeLogWarn("GPU backend init failed (${gpuError.message}); falling back to CPU.")
                    createAndInitializeEngine(modelPath, Backend.CPU(), cacheDirPath)
                }
            } else {
                createAndInitializeEngine(modelPath, Backend.CPU(), cacheDirPath)
            }

            activeEngine = engine
            activeModelPath = modelPath
            activeBackendKey = backendKey
            _isEngineLoaded.value = true
            return engine
        }
    }

    private fun createAndInitializeEngine(
        modelPath: String,
        backend: Backend,
        cacheDirPath: String,
    ): Engine {
        val config = EngineConfig(
            modelPath = modelPath,
            backend = backend,
            cacheDir = cacheDirPath,
        )
        val engine = Engine(config)
        return try {
            engine.initialize()
            engine
        } catch (e: Throwable) {
            runCatching { engine.close() }
            throw e
        }
    }

    private fun queryDisplayNameAndSize(uri: Uri): Pair<String?, Long> {
        var displayName: String? = null
        var size = -1L
        runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if ((sizeIdx >= 0) && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return displayName to size
    }

    private fun safeLogWarn(message: String) {
        try {
            Log.w(TAG, message)
        } catch (_: Throwable) {
            // Safe no-op in pure JVM unit tests
        }
    }
}
