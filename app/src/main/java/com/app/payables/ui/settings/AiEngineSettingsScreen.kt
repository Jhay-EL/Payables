@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Eject
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.GeminiResult
import com.app.payables.data.LocalLlmSubscriptionService
import com.app.payables.data.NanoAvailability
import com.app.payables.theme.*
import com.app.payables.util.AppShortcutManager
import com.app.payables.util.SettingsManager
import com.app.payables.util.suppressNextAppLock
import kotlinx.coroutines.launch

/**
 * Dedicated settings screen controlling Payables' shared AI engine
 * (On-Device Gemini Nano via Android AICore, Local `.litertlm` Model via LiteRT-LM,
 * or Cloud Gemini API Key).
 * Used across AI Subscription Advisor, AI Email Scanner, Price Increase Tracker, and AI Summaries.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiEngineSettingsScreen(
    onBack: () -> Unit = {},
    onOpenEmailScanner: (() -> Unit)? = null,
    onOpenAiAdvisor: (() -> Unit)? = null,
    onOpenPriceTracker: (() -> Unit)? = null,
    onOpenAppApi: (() -> Unit)? = null,
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val geminiService = remember { app?.geminiSubscriptionService }
    val geminiNanoService = remember { app?.geminiNanoSubscriptionService }
    val localLlmService = remember { app?.localLlmSubscriptionService ?: LocalLlmSubscriptionService(context) }
    val coroutineScope = rememberCoroutineScope()

    var selectedAiEngine by remember { mutableStateOf(settingsManager.getEmailScannerAiEngine()) }
    var userChangedEngine by remember { mutableStateOf(value = false) }
    var geminiApiKey by remember { mutableStateOf(settingsManager.getGeminiApiKey()) }
    var selectedModel by remember { mutableStateOf(settingsManager.getGeminiModel()) }
    var modelDropdownExpanded by remember { mutableStateOf(value = false) }

    var isEdgeGalleryInstalled by remember {
        mutableStateOf(LocalLlmSubscriptionService.isEdgeGalleryInstalled(context))
    }
    var loadedLocalModel by remember { mutableStateOf(localLlmService.getLoadedModelInfo(settingsManager)) }
    var localBackend by remember { mutableStateOf(settingsManager.getLocalAiModelBackend()) }
    var isImportingLocalModel by remember { mutableStateOf(value = false) }
    var localImportCopiedBytes by remember { mutableLongStateOf(0L) }
    var localImportTotalBytes by remember { mutableLongStateOf(0L) }
    var localModelError by remember { mutableStateOf<String?>(null) }
    var isLoadingLocalModel by remember { mutableStateOf(value = false) }
    var isUnloadingLocalModel by remember { mutableStateOf(value = false) }
    var localLoadStatusMessage by remember { mutableStateOf<String?>(null) }
    var localLoadStatusSuccess by remember { mutableStateOf<Boolean?>(null) }
    var showRemoveLocalModelDialog by remember { mutableStateOf(value = false) }
    val isLocalEngineLoaded by localLlmService.isEngineLoaded.collectAsState()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                geminiApiKey = settingsManager.getGeminiApiKey()
                isEdgeGalleryInstalled = LocalLlmSubscriptionService.isEdgeGalleryInstalled(context)
                loadedLocalModel = localLlmService.getLoadedModelInfo(settingsManager)
                localBackend = settingsManager.getLocalAiModelBackend()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var isTestingKey by remember { mutableStateOf(value = false) }
    var keyStatusMessage by remember { mutableStateOf<String?>(null) }
    var keyStatusSuccess by remember { mutableStateOf<Boolean?>(null) }

    var nanoAvailability by remember { mutableStateOf<NanoAvailability?>(null) }
    var isCheckingNano by remember { mutableStateOf(value = false) }
    var isDownloadingNano by remember { mutableStateOf(value = false) }
    var nanoDownloadProgress by remember { mutableFloatStateOf(0f) }
    var nanoStatusError by remember { mutableStateOf<String?>(null) }
    var showPrivacyDisclosureSheet by remember { mutableStateOf(value = false) }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }

    val isNanoUnsupported = nanoAvailability is NanoAvailability.Unavailable
    val isLocalModelMode = selectedAiEngine == SettingsManager.AI_ENGINE_LOCAL_MODEL
    val isOnDeviceMode = (selectedAiEngine == SettingsManager.AI_ENGINE_ON_DEVICE) && !isNanoUnsupported
    val isCloudMode = !isOnDeviceMode && !isLocalModelMode
    val hasKey = geminiApiKey.trim().isNotEmpty()

    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isImportingLocalModel = true
        localImportCopiedBytes = 0L
        localImportTotalBytes = 0L
        localModelError = null
        localLoadStatusMessage = null
        localLoadStatusSuccess = null
        coroutineScope.launch {
            val result = localLlmService.importModelFromUri(
                uri = uri,
                settingsManager = settingsManager,
            ) { copied, total ->
                localImportCopiedBytes = copied
                localImportTotalBytes = total
            }
            isImportingLocalModel = false
            result.fold(
                onSuccess = { imported ->
                    loadedLocalModel = imported
                    AppShortcutManager.syncShortcutsAsync(context)
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.ai_eng_local_import_success, imported.displayName),
                        duration = SnackbarDuration.Short,
                    )
                },
            ) { error ->
                localModelError = error.message ?: resources.getString(R.string.ai_eng_local_import_error)
            }
        }
    }

    LaunchedEffect(geminiNanoService) {
        if (geminiNanoService != null) {
            isCheckingNano = true
            nanoStatusError = null
            val status = geminiNanoService.checkAvailability()
            nanoAvailability = status
            isCheckingNano = false
            if (!userChangedEngine) {
                if (!settingsManager.hasExplicitAiEngineSelection()) {
                    val defaultEngine = if (!settingsManager.hasGeminiApiKey() && (status !is NanoAvailability.Unavailable)) {
                        SettingsManager.AI_ENGINE_ON_DEVICE
                    } else {
                        SettingsManager.AI_ENGINE_CLOUD
                    }
                    selectedAiEngine = defaultEngine
                    settingsManager.setEmailScannerAiEngine(defaultEngine)
                    AppShortcutManager.syncShortcutsAsync(context)
                } else {
                    selectedAiEngine = settingsManager.getEmailScannerAiEngine()
                }
            }
            if ((status is NanoAvailability.Unavailable) && (selectedAiEngine == SettingsManager.AI_ENGINE_ON_DEVICE)) {
                selectedAiEngine = SettingsManager.AI_ENGINE_CLOUD
                settingsManager.setEmailScannerAiEngine(selectedAiEngine)
                AppShortcutManager.syncShortcutsAsync(context)
            }
        } else {
            nanoAvailability = NanoAvailability.Unavailable(resources.getString(R.string.ai_eng_nano_not_supported))
            if (!settingsManager.hasExplicitAiEngineSelection() || (selectedAiEngine == SettingsManager.AI_ENGINE_ON_DEVICE)) {
                selectedAiEngine = SettingsManager.AI_ENGINE_CLOUD
                settingsManager.setEmailScannerAiEngine(selectedAiEngine)
                AppShortcutManager.syncShortcutsAsync(context)
            }
        }
    }

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.ai_eng_title),
                titleTransitionState = titleTransitionState,
                scrollBehavior = topBarScrollBehavior,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .padding(horizontal = spacing.md)
                .verticalScroll(
                    state = scrollState,
                    flingBehavior = titleFlingBehavior,
                ),
        ) {
            AppHeroTitle(
                text = stringResource(R.string.ai_eng_title),
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = stringResource(R.string.ai_eng_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.lg),
            )

            // 1. Inference Mode Selector
            AppSectionHeader(text = stringResource(R.string.ai_eng_section_inference_mode))
            val selectedCloudLabel = SettingsManager.SUPPORTED_GEMINI_MODELS
                .firstOrNull { (id) -> id == selectedModel }
                ?.second
                ?: selectedModel
            val cloudSubtitle = if (hasKey) {
                stringResource(R.string.ai_eng_mode_cloud_subtitle_ready, selectedCloudLabel)
            } else {
                stringResource(R.string.ai_eng_mode_cloud_subtitle_missing)
            }
            val nanoSubtitle = when (nanoAvailability) {
                null -> if (isCheckingNano) {
                    stringResource(R.string.ai_eng_mode_nano_subtitle_checking)
                } else {
                    stringResource(R.string.ai_eng_mode_nano_subtitle_unsupported)
                }
                is NanoAvailability.Available -> stringResource(R.string.ai_eng_mode_nano_subtitle_ready)
                is NanoAvailability.Downloadable,
                is NanoAvailability.Downloading,
                -> stringResource(R.string.ai_eng_mode_nano_subtitle_download)
                is NanoAvailability.Unavailable -> stringResource(R.string.ai_eng_mode_nano_subtitle_unsupported)
            }
            val currentLoadedModel = loadedLocalModel
            val localSubtitle = if (currentLoadedModel != null) {
                val sizeLabel = Formatter.formatShortFileSize(context, currentLoadedModel.sizeBytes)
                stringResource(R.string.ai_eng_mode_local_subtitle_ready, currentLoadedModel.displayName, sizeLabel)
            } else {
                stringResource(R.string.ai_eng_mode_local_subtitle_empty)
            }

            InferenceModeOptionCard(
                title = stringResource(R.string.ai_eng_mode_on_device_nano),
                subtitle = nanoSubtitle,
                icon = Icons.Filled.PhoneAndroid,
                selected = isOnDeviceMode,
                enabled = !isNanoUnsupported,
                isFirst = true,
                isLast = false,
            ) {
                if (isNanoUnsupported) {
                    coroutineScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.ai_eng_nano_not_supported),
                            duration = SnackbarDuration.Short,
                        )
                    }
                } else {
                    userChangedEngine = true
                    selectedAiEngine = SettingsManager.AI_ENGINE_ON_DEVICE
                    settingsManager.setEmailScannerAiEngine(selectedAiEngine)
                    AppShortcutManager.syncShortcutsAsync(context)
                }
            }
            InferenceModeOptionCard(
                title = stringResource(R.string.ai_eng_mode_cloud),
                subtitle = cloudSubtitle,
                icon = Icons.Filled.Cloud,
                selected = isCloudMode,
                enabled = true,
                isFirst = false,
                isLast = false,
            ) {
                userChangedEngine = true
                selectedAiEngine = SettingsManager.AI_ENGINE_CLOUD
                settingsManager.setEmailScannerAiEngine(selectedAiEngine)
                AppShortcutManager.syncShortcutsAsync(context)
            }
            InferenceModeOptionCard(
                title = stringResource(R.string.ai_eng_mode_local_model),
                subtitle = localSubtitle,
                icon = Icons.Filled.Memory,
                selected = isLocalModelMode,
                enabled = true,
                isFirst = false,
                isLast = true,
            ) {
                userChangedEngine = true
                selectedAiEngine = SettingsManager.AI_ENGINE_LOCAL_MODEL
                settingsManager.setEmailScannerAiEngine(selectedAiEngine)
                AppShortcutManager.syncShortcutsAsync(context)
            }

            Spacer(modifier = Modifier.height(spacing.section))

            // 2. Active Engine Configuration
            AppSectionHeader(
                text = stringResource(
                    when {
                        isLocalModelMode -> R.string.ai_eng_section_local_setup
                        isOnDeviceMode -> R.string.ai_eng_section_nano_setup
                        else -> R.string.ai_eng_section_cloud_setup
                    },
                ),
            )

            if (isLocalModelMode) {
                // 2a. Local Model Import / Active Model Controls
                AppGroupedCard(
                    onClick = {},
                    enabled = false,
                    isFirst = true,
                    isLast = false,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.card),
                        verticalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        Text(
                            text = stringResource(R.string.ai_eng_local_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        if (isImportingLocalModel) {
                            val copiedText = Formatter.formatShortFileSize(context, localImportCopiedBytes)
                            val importLabel = if (localImportTotalBytes > 0L) {
                                val totalText = Formatter.formatShortFileSize(context, localImportTotalBytes)
                                stringResource(R.string.ai_eng_local_importing_progress, copiedText, totalText)
                            } else if (localImportCopiedBytes > 0L) {
                                stringResource(R.string.ai_eng_local_importing_bytes, copiedText)
                            } else {
                                stringResource(R.string.ai_eng_local_importing)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                                Text(
                                    text = importLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (localImportTotalBytes > 0L) {
                                    LinearProgressIndicator(
                                        progress = {
                                            (localImportCopiedBytes.toFloat() / localImportTotalBytes.toFloat()).coerceIn(0f, 1f)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        } else if (currentLoadedModel != null) {
                            val sizeLabel = Formatter.formatShortFileSize(context, currentLoadedModel.sizeBytes)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.ai_eng_local_model_ready),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.ai_eng_local_model_meta,
                                            currentLoadedModel.displayName,
                                            sizeLabel,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = stringResource(
                                            if (isLocalEngineLoaded) {
                                                R.string.ai_eng_local_status_in_memory
                                            } else {
                                                R.string.ai_eng_local_status_on_disk
                                            },
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isLocalEngineLoaded) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }

                            // Hardware Accelerator connected selector
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                Text(
                                    text = stringResource(R.string.ai_eng_local_backend_label),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                AppConnectedButtonGroup(
                                    options = listOf(
                                        SettingsManager.LOCAL_AI_BACKEND_CPU,
                                        SettingsManager.LOCAL_AI_BACKEND_GPU,
                                    ),
                                    selectedOption = localBackend,
                                    onOptionSelected = { chosen ->
                                        if (localBackend != chosen) {
                                            localBackend = chosen
                                            settingsManager.setLocalAiModelBackend(chosen)
                                            localLlmService.closeActiveEngine()
                                            localLoadStatusMessage = null
                                            localLoadStatusSuccess = null
                                        }
                                    },
                                    label = { backend ->
                                        if (backend == SettingsManager.LOCAL_AI_BACKEND_GPU) {
                                            resources.getString(R.string.ai_eng_local_backend_gpu)
                                        } else {
                                            resources.getString(R.string.ai_eng_local_backend_cpu)
                                        }
                                    },
                                )
                                if (localBackend == SettingsManager.LOCAL_AI_BACKEND_GPU) {
                                    Text(
                                        text = stringResource(R.string.ai_eng_local_backend_gpu_note),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(spacing.sm),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AppButton(
                                        onClick = {
                                            isLoadingLocalModel = true
                                            localLoadStatusMessage = null
                                            localLoadStatusSuccess = null
                                            localModelError = null
                                            coroutineScope.launch {
                                                when (val res = localLlmService.loadModel(settingsManager)) {
                                                    is GeminiResult.Success -> {
                                                        localLoadStatusSuccess = true
                                                        localLoadStatusMessage = resources.getString(R.string.ai_eng_local_load_success)
                                                    }
                                                    is GeminiResult.NetworkError -> {
                                                        localLoadStatusSuccess = false
                                                        localLoadStatusMessage = resources.getString(
                                                            R.string.ai_eng_local_load_failed,
                                                            res.message ?: resources.getString(R.string.ai_eng_local_import_error),
                                                        )
                                                    }
                                                    else -> {
                                                        localLoadStatusSuccess = false
                                                        localLoadStatusMessage = resources.getString(R.string.ai_eng_local_import_error)
                                                    }
                                                }
                                                isLoadingLocalModel = false
                                            }
                                        },
                                        enabled = !isLocalEngineLoaded && !isLoadingLocalModel && !isUnloadingLocalModel,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        if (isLoadingLocalModel) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(stringResource(R.string.ai_eng_local_loading))
                                        } else {
                                            Text(stringResource(R.string.ai_eng_local_load_button))
                                        }
                                    }

                                    AppButton(
                                        onClick = {
                                            isUnloadingLocalModel = true
                                            localLoadStatusMessage = null
                                            localLoadStatusSuccess = null
                                            coroutineScope.launch {
                                                localLlmService.unloadModel()
                                                isUnloadingLocalModel = false
                                                snackbarHostState.currentSnackbarData?.dismiss()
                                                snackbarHostState.showSnackbar(
                                                    message = resources.getString(R.string.ai_eng_local_unloaded_snackbar),
                                                    duration = SnackbarDuration.Short,
                                                )
                                            }
                                        },
                                        enabled = isLocalEngineLoaded && !isLoadingLocalModel && !isUnloadingLocalModel,
                                        colors = ButtonDefaults.filledTonalButtonColors(),
                                    ) {
                                        if (isUnloadingLocalModel) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(stringResource(R.string.ai_eng_local_unloading))
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.Eject,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(stringResource(R.string.ai_eng_local_unload_button))
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AppTextButton(
                                        onClick = {
                                            context.suppressNextAppLock()
                                            modelPickerLauncher.launch(arrayOf("*/*"))
                                        },
                                        enabled = !isLoadingLocalModel && !isUnloadingLocalModel,
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        Text(stringResource(R.string.ai_eng_local_replace_button))
                                    }
                                    AppTextButton(
                                        onClick = { showRemoveLocalModelDialog = true },
                                        enabled = !isLoadingLocalModel && !isUnloadingLocalModel,
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Delete,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(stringResource(R.string.ai_eng_local_remove_button))
                                    }
                                }
                            }

                            AnimatedVisibility(visible = localLoadStatusMessage != null) {
                                val isOk = localLoadStatusSuccess == true
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                                ) {
                                    Icon(
                                        imageVector = if (isOk) Icons.Filled.CheckCircle else Icons.Filled.Error,
                                        contentDescription = null,
                                        tint = if (isOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = localLoadStatusMessage.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.ai_eng_local_model_not_imported),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }

                            AppButton(
                                onClick = {
                                    context.suppressNextAppLock()
                                    modelPickerLauncher.launch(arrayOf("*/*"))
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.ai_eng_local_import_button))
                            }
                        }

                        if (!localModelError.isNullOrBlank()) {
                            Text(
                                text = localModelError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                // 2b. Google AI Edge Gallery companion / model source card
                AppGroupedCard(
                    onClick = {},
                    enabled = false,
                    isFirst = false,
                    isLast = false,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.card),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        verticalAlignment = Alignment.Top,
                    ) {
                        AppIconBadge(
                            backgroundColor = if (isEdgeGalleryInstalled) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                        ) {
                            Icon(
                                imageVector = if (isEdgeGalleryInstalled) Icons.Filled.CheckCircle else Icons.Filled.FolderOpen,
                                contentDescription = null,
                                tint = if (isEdgeGalleryInstalled) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(iconSizes.sm),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    if (isEdgeGalleryInstalled) {
                                        R.string.ai_eng_local_edge_gallery_detected
                                    } else {
                                        R.string.ai_eng_local_import_source_title
                                    },
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(
                                    if (isEdgeGalleryInstalled) {
                                        R.string.ai_eng_local_edge_gallery_note
                                    } else {
                                        R.string.ai_eng_local_import_hint
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (isEdgeGalleryInstalled) {
                                AppTextButton(
                                    onClick = {
                                        LocalLlmSubscriptionService.launchEdgeGallery(context)
                                    },
                                    shapes = ButtonDefaults.shapes(),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.ai_eng_local_edge_gallery_open))
                                }
                            }
                        }
                    }
                }

                // 2c. Battery Usage Disclaimer card
                AppGroupedCard(
                    onClick = {},
                    enabled = false,
                    isFirst = false,
                    isLast = true,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.card),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        verticalAlignment = Alignment.Top,
                    ) {
                        AppIconBadge(
                            backgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BatteryAlert,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(iconSizes.sm),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.ai_eng_local_battery_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.ai_eng_local_battery_disclaimer),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                AppGroupedCard(
                    onClick = {},
                    enabled = false,
                    isFirst = true,
                    isLast = true,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.card),
                        verticalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        if (isOnDeviceMode) {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            Text(
                                text = stringResource(R.string.ai_eng_nano_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            when (val status = nanoAvailability) {
                                null -> {
                                    if (isCheckingNano) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                            )
                                            Text(
                                                text = stringResource(R.string.ai_eng_nano_checking),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                is NanoAvailability.Available -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.ai_eng_nano_ready),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                is NanoAvailability.Downloadable,
                                is NanoAvailability.Downloading,
                                -> {
                                    if (isDownloadingNano || (status is NanoAvailability.Downloading)) {
                                        Text(
                                            text = stringResource(R.string.ai_eng_nano_downloading),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (nanoDownloadProgress > 0f) {
                                            LinearProgressIndicator(
                                                progress = { nanoDownloadProgress.coerceIn(0f, 1f) },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        } else {
                                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                        }
                                    } else {
                                        AppButton(
                                            onClick = {
                                                if (geminiNanoService == null) return@AppButton
                                                isDownloadingNano = true
                                                nanoDownloadProgress = 0f
                                                nanoStatusError = null
                                                coroutineScope.launch {
                                                    val res = geminiNanoService.downloadModel { downloaded, total ->
                                                        if (total > 0L) {
                                                            nanoDownloadProgress = downloaded.toFloat() / total.toFloat()
                                                        }
                                                    }
                                                    isDownloadingNano = false
                                                    if (res.isSuccess) {
                                                        nanoAvailability = geminiNanoService.checkAvailability()
                                                        AppShortcutManager.syncShortcutsAsync(context)
                                                    } else {
                                                        nanoStatusError = res.exceptionOrNull()?.message
                                                            ?: resources.getString(R.string.ai_eng_nano_download_error)
                                                    }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Download,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(stringResource(R.string.ai_eng_nano_download_button))
                                        }
                                    }
                                }
                                is NanoAvailability.Unavailable -> {
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Error,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = status.reason,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }

                            if (!nanoStatusError.isNullOrBlank()) {
                                Text(
                                    text = nanoStatusError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            Icon(
                                imageVector = if (hasKey) Icons.Filled.CheckCircle else Icons.Filled.Key,
                                contentDescription = null,
                                tint = if (hasKey) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (hasKey) R.string.ai_eng_key_configured else R.string.ai_eng_key_not_set,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (hasKey) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            val selectedModelLabel = SettingsManager.SUPPORTED_GEMINI_MODELS
                                .firstOrNull { (id) -> id == selectedModel }
                                ?.second
                                ?.let { stringResource(R.string.ai_eng_gemini_model_name, it) }
                                ?: selectedModel

                            ExposedDropdownMenuBox(
                                expanded = modelDropdownExpanded,
                                onExpandedChange = { modelDropdownExpanded = it },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OutlinedTextField(
                                    value = selectedModelLabel,
                                    onValueChange = {},
                                    readOnly = true,
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.ai_eng_model_label)) },
                                    shape = MaterialTheme.shapes.large,
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = modelDropdownExpanded)
                                    },
                                    modifier = Modifier
                                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                        .fillMaxWidth(),
                                )
                                AppExposedDropdownMenu(
                                    expanded = modelDropdownExpanded,
                                    onDismissRequest = { modelDropdownExpanded = false },
                                ) {
                                    SettingsManager.SUPPORTED_GEMINI_MODELS.forEach { (modelId, label) ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(
                                                        text = stringResource(R.string.ai_eng_gemini_model_name, label),
                                                        style = MaterialTheme.typography.bodyLarge,
                                                    )
                                                    Text(
                                                        text = modelId,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            },
                                            trailingIcon = if (selectedModel == modelId) {
                                                { Icon(Icons.Filled.Check, contentDescription = null) }
                                            } else {
                                                null
                                            },
                                            onClick = {
                                                selectedModel = modelId
                                                settingsManager.setGeminiModel(modelId)
                                                keyStatusMessage = null
                                                keyStatusSuccess = null
                                                modelDropdownExpanded = false
                                            },
                                        )
                                    }
                                }
                            }

                            Text(
                                text = geminiModelSupportNote(selectedModel),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = spacing.xs),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (onOpenAppApi != null) {
                                AppTextButton(
                                    onClick = onOpenAppApi,
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Key,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        stringResource(
                                            if (hasKey) R.string.ai_eng_manage_in_app_api else R.string.ai_eng_add_key_in_app_api,
                                        ),
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.width(1.dp))
                            }

                            AppButton(
                                onClick = {
                                    if (geminiService == null) return@AppButton
                                    isTestingKey = true
                                    keyStatusMessage = null
                                    keyStatusSuccess = null
                                    coroutineScope.launch {
                                        settingsManager.setGeminiApiKey(geminiApiKey)
                                        AppShortcutManager.syncShortcutsAsync(context)
                                        when (val result = geminiService.validateApiKey(geminiApiKey, selectedModel)) {
                                            is GeminiResult.Success -> {
                                                keyStatusSuccess = true
                                                keyStatusMessage = resources.getString(R.string.ai_eng_key_verified, selectedModel)
                                            }
                                            is GeminiResult.MissingApiKey -> {
                                                keyStatusSuccess = false
                                                keyStatusMessage = resources.getString(R.string.ai_eng_key_enter_first)
                                            }
                                            is GeminiResult.InvalidApiKey -> {
                                                keyStatusSuccess = false
                                                keyStatusMessage = result.detail ?: resources.getString(R.string.ai_eng_key_invalid)
                                            }
                                            is GeminiResult.RateLimitExceeded -> {
                                                keyStatusSuccess = false
                                                keyStatusMessage = resources.getString(R.string.ai_eng_key_rate_limit)
                                            }
                                            is GeminiResult.HttpError -> {
                                                keyStatusSuccess = false
                                                keyStatusMessage = resources.getString(
                                                    R.string.ai_eng_key_http_error,
                                                    result.statusCode,
                                                    result.detail ?: resources.getString(R.string.ai_eng_key_check_model_key),
                                                )
                                            }
                                            is GeminiResult.NetworkError -> {
                                                keyStatusSuccess = false
                                                keyStatusMessage = resources.getString(
                                                    R.string.ai_eng_key_network_error,
                                                    result.message ?: resources.getString(R.string.ai_eng_key_check_internet),
                                                )
                                            }
                                            is GeminiResult.ParseError -> {
                                                keyStatusSuccess = false
                                                keyStatusMessage = resources.getString(R.string.ai_eng_key_parse_error)
                                            }
                                        }
                                        isTestingKey = false
                                    }
                                },
                                enabled = hasKey && !isTestingKey,
                            ) {
                                if (isTestingKey) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.ai_eng_testing))
                                } else {
                                    Text(stringResource(R.string.ai_eng_test_key))
                                }
                            }
                        }

                        AnimatedVisibility(visible = keyStatusMessage != null) {
                            val isOk = keyStatusSuccess == true
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                            ) {
                                Icon(
                                    imageVector = if (isOk) Icons.Filled.CheckCircle else Icons.Filled.Error,
                                    contentDescription = null,
                                    tint = if (isOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = keyStatusMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
                }
            }

            val poweredFeatures = buildList {
                onOpenAiAdvisor?.let { openAdvisor ->
                    add(
                        PoweredFeatureEntry(
                            titleRes = R.string.ai_eng_feature_advisor_title,
                            subtitleRes = R.string.ai_eng_feature_advisor_subtitle,
                            icon = Icons.Filled.AutoAwesome,
                            badgeContainer = MaterialTheme.colorScheme.primaryContainer,
                            badgeContent = MaterialTheme.colorScheme.onPrimaryContainer,
                            onClick = openAdvisor,
                        ),
                    )
                }
                onOpenEmailScanner?.let { openScanner ->
                    add(
                        PoweredFeatureEntry(
                            titleRes = R.string.ai_eng_feature_scanner_title,
                            subtitleRes = R.string.ai_eng_feature_scanner_subtitle,
                            icon = Icons.Filled.Email,
                            badgeContainer = MaterialTheme.colorScheme.secondaryContainer,
                            badgeContent = MaterialTheme.colorScheme.onSecondaryContainer,
                            onClick = openScanner,
                        ),
                    )
                }
                onOpenPriceTracker?.let { openTracker ->
                    add(
                        PoweredFeatureEntry(
                            titleRes = R.string.ai_eng_feature_price_tracker_title,
                            subtitleRes = R.string.ai_eng_feature_price_tracker_subtitle,
                            icon = Icons.AutoMirrored.Filled.TrendingUp,
                            badgeContainer = MaterialTheme.colorScheme.tertiaryContainer,
                            badgeContent = MaterialTheme.colorScheme.onTertiaryContainer,
                            onClick = openTracker,
                        ),
                    )
                }
            }

            if (poweredFeatures.isNotEmpty()) {
                Spacer(modifier = Modifier.height(spacing.section))
                AppSectionHeader(text = stringResource(R.string.ai_eng_section_powered_features))

                poweredFeatures.forEachIndexed { index, (titleRes, subtitleRes, icon, badgeContainer, badgeContent, onClick) ->
                    AppGroupedCard(
                        onClick = onClick,
                        isFirst = index == 0,
                        isLast = index == poweredFeatures.lastIndex,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(spacing.card),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        ) {
                            AppIconBadge(backgroundColor = badgeContainer) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = badgeContent,
                                    modifier = Modifier.size(iconSizes.sm),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(titleRes), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = stringResource(subtitleRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.section))

            EncryptedAndPrivateCard(
                isOnDeviceMode = isOnDeviceMode,
                isLocalModelMode = isLocalModelMode,
                isFirst = true,
                isLast = true,
            ) { showPrivacyDisclosureSheet = true }

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }

    if (showRemoveLocalModelDialog) {
        val modelToDelete = loadedLocalModel
        if (modelToDelete != null) {
            val sizeLabel = Formatter.formatShortFileSize(context, modelToDelete.sizeBytes)
            AppAlertDialog(
                onDismissRequest = { showRemoveLocalModelDialog = false },
                title = { Text(stringResource(R.string.ai_eng_local_remove_dialog_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.ai_eng_local_remove_dialog_message,
                            modelToDelete.displayName,
                            sizeLabel,
                        ),
                    )
                },
                confirmButton = {
                    AppTextButton(
                        onClick = {
                            showRemoveLocalModelDialog = false
                            coroutineScope.launch {
                                localLlmService.removeLoadedModel(settingsManager)
                                loadedLocalModel = null
                                localLoadStatusMessage = null
                                localLoadStatusSuccess = null
                                localModelError = null
                                AppShortcutManager.syncShortcutsAsync(context)
                            }
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.ai_eng_local_remove_confirm),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    AppTextButton(onClick = { showRemoveLocalModelDialog = false }) {
                        Text(stringResource(R.string.ai_eng_local_cancel))
                    }
                },
            )
        }
    }

    if (showPrivacyDisclosureSheet) {
        AppModalBottomSheet(
            onDismissRequest = { showPrivacyDisclosureSheet = false },
        ) {
            AiPrivacyDisclosureSheetContent(
                isOnDeviceMode = isOnDeviceMode,
                isLocalModelMode = isLocalModelMode,
                activeEngineLabel = settingsManager.getActiveAiEngineDisplayName(),
            ) { showPrivacyDisclosureSheet = false }
        }
    }
}

@Composable
private fun InferenceModeOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    AppGroupedCard(
        onClick = onClick,
        selected = selected,
        isFirst = isFirst,
        isLast = isLast,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.48f)
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            AppIconBadge(
                backgroundColor = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(iconSizes.sm),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = if (selected) {
                        MaterialTheme.typography.titleMediumEmphasized
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = if (selected) {
                    Icons.Filled.CheckCircle
                } else {
                    Icons.Filled.RadioButtonUnchecked
                },
                contentDescription = if (selected) stringResource(R.string.connect_email_selected_cd) else null,
                tint = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
internal fun EncryptedAndPrivateCard(
    isOnDeviceMode: Boolean,
    isLocalModelMode: Boolean = false,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    AppGroupedCard(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(iconSizes.sm),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.ai_eng_privacy_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(
                        when {
                            isLocalModelMode -> R.string.ai_eng_privacy_local_model
                            isOnDeviceMode -> R.string.ai_eng_privacy_on_device
                            else -> R.string.ai_eng_privacy_cloud
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.ai_eng_privacy_tap_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun AiPrivacyDisclosureSheetContent(
    isOnDeviceMode: Boolean,
    isLocalModelMode: Boolean = false,
    activeEngineLabel: String,
    onDismiss: () -> Unit,
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    val sheetScrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(sheetScrollState)
            .padding(horizontal = spacing.md)
            .padding(bottom = spacing.lg),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(backgroundColor = MaterialTheme.colorScheme.primaryContainer) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(iconSizes.sm),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.ai_eng_disclosure_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Box(
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            RoundedCornerShape(radii.badge),
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = activeEngineLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(spacing.sm))

        Text(
            text = stringResource(R.string.ai_eng_disclosure_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(spacing.lg))

        // 1. Inference & Encryption
        AppSectionHeader(
            text = stringResource(R.string.ai_eng_disclosure_section_engine),
            bottomPadding = spacing.sm,
        )
        val isCloudActive = !isOnDeviceMode && !isLocalModelMode
        DisclosureStepCard(
            title = stringResource(R.string.ai_eng_disclosure_engine_nano_title),
            body = stringResource(R.string.ai_eng_disclosure_engine_nano_body),
            icon = Icons.Filled.PhoneAndroid,
            badgeBg = if (isOnDeviceMode && !isLocalModelMode) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            badgeTint = if (isOnDeviceMode && !isLocalModelMode) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            isFirst = true,
            isLast = false,
        )
        DisclosureStepCard(
            title = stringResource(R.string.ai_eng_disclosure_engine_local_title),
            body = stringResource(R.string.ai_eng_disclosure_engine_local_body),
            icon = Icons.Filled.Memory,
            badgeBg = if (isLocalModelMode) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            badgeTint = if (isLocalModelMode) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            isFirst = false,
            isLast = false,
        )
        DisclosureStepCard(
            title = stringResource(R.string.ai_eng_disclosure_engine_cloud_title),
            body = stringResource(R.string.ai_eng_disclosure_engine_cloud_body),
            icon = Icons.Filled.Cloud,
            badgeBg = if (isCloudActive) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            badgeTint = if (isCloudActive) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            isFirst = false,
            isLast = true,
        )

        Spacer(modifier = Modifier.height(spacing.lg))

        // 2. Feature-by-Feature Data Processing
        AppSectionHeader(
            text = stringResource(R.string.ai_eng_disclosure_section_features),
            bottomPadding = spacing.sm,
        )
        DisclosureStepCard(
            title = stringResource(R.string.ai_eng_feature_advisor_title),
            body = stringResource(R.string.ai_eng_disclosure_advisor_body),
            icon = Icons.Filled.AutoAwesome,
            badgeBg = MaterialTheme.colorScheme.primaryContainer,
            badgeTint = MaterialTheme.colorScheme.onPrimaryContainer,
            isFirst = true,
            isLast = false,
        )
        DisclosureStepCard(
            title = stringResource(R.string.ai_eng_feature_scanner_title),
            body = stringResource(R.string.ai_eng_disclosure_scanner_body),
            icon = Icons.Filled.Email,
            badgeBg = MaterialTheme.colorScheme.secondaryContainer,
            badgeTint = MaterialTheme.colorScheme.onSecondaryContainer,
            isFirst = false,
            isLast = false,
        )
        DisclosureStepCard(
            title = stringResource(R.string.ai_eng_feature_price_tracker_title),
            body = stringResource(R.string.ai_eng_disclosure_price_tracker_body),
            icon = Icons.AutoMirrored.Filled.TrendingUp,
            badgeBg = MaterialTheme.colorScheme.tertiaryContainer,
            badgeTint = MaterialTheme.colorScheme.onTertiaryContainer,
            isFirst = false,
            isLast = true,
        )

        Spacer(modifier = Modifier.height(spacing.lg))

        // 3. Storage & Control
        AppSectionHeader(
            text = stringResource(R.string.ai_eng_disclosure_section_retention),
            bottomPadding = spacing.sm,
        )
        DisclosureStepCard(
            title = stringResource(R.string.ai_eng_privacy_title),
            body = stringResource(R.string.ai_eng_disclosure_retention_body),
            icon = Icons.Filled.Storage,
            badgeBg = MaterialTheme.colorScheme.surfaceContainerHighest,
            badgeTint = MaterialTheme.colorScheme.onSurfaceVariant,
            isFirst = true,
            isLast = true,
        )

        Spacer(modifier = Modifier.height(spacing.lg))

        AppButton(
            onClick = onDismiss,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text(stringResource(R.string.ai_eng_disclosure_close))
        }
    }
}

@Composable
fun ProminentDisclosureDialog(
    @StringRes titleRes: Int,
    @StringRes bodyRes: Int,
    @StringRes agreeRes: Int,
    @StringRes cancelRes: Int,
    icon: ImageVector = Icons.Filled.Lock,
    onAgree: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(imageVector = icon, contentDescription = null) },
        title = { Text(text = stringResource(titleRes)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(bodyRes),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            AppButton(
                onClick = onAgree,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(agreeRes))
            }
        },
        dismissButton = {
            AppTextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(cancelRes))
            }
        },
    )
}

@Composable
private fun DisclosureStepCard(
    title: String,
    body: String,
    icon: ImageVector,
    badgeBg: androidx.compose.ui.graphics.Color,
    badgeTint: androidx.compose.ui.graphics.Color,
    isFirst: Boolean,
    isLast: Boolean,
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    AppGroupedStaticCard(
        isFirst = isFirst,
        isLast = isLast,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            AppIconBadge(backgroundColor = badgeBg) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = badgeTint,
                    modifier = Modifier.size(iconSizes.sm),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun geminiModelSupportNote(modelId: String): String = when (modelId) {
    SettingsManager.DEFAULT_GEMINI_MODEL ->
        stringResource(R.string.ai_eng_model_note_default)
    SettingsManager.GEMINI_MODEL_FLASH_LITE ->
        stringResource(R.string.ai_eng_model_note_flash_lite)
    SettingsManager.GEMINI_MODEL_38_FLASH ->
        stringResource(R.string.ai_eng_model_note_38_flash)
    SettingsManager.GEMINI_MODEL_31_FLASH_LITE ->
        stringResource(R.string.ai_eng_model_note_31_flash_lite)
    SettingsManager.GEMINI_MODEL_4_NEON ->
        stringResource(R.string.ai_eng_model_note_4_neon)
    SettingsManager.GEMINI_MODEL_4_CARBON ->
        stringResource(R.string.ai_eng_model_note_4_carbon)
    else ->
        stringResource(R.string.ai_eng_model_note_fallback)
}

private data class PoweredFeatureEntry(
    val titleRes: Int,
    val subtitleRes: Int,
    val icon: ImageVector,
    val badgeContainer: androidx.compose.ui.graphics.Color,
    val badgeContent: androidx.compose.ui.graphics.Color,
    val onClick: () -> Unit,
)
