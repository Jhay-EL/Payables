@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.payables.PayablesApplication
import com.app.payables.data.GeminiResult
import com.app.payables.data.NanoAvailability
import com.app.payables.theme.*
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.launch

/**
 * Dedicated settings screen controlling Payables' shared AI engine
 * (On-Device Gemini Nano via Android AICore vs. Cloud Gemini API Key).
 * Used across both AI Subscription Advisor and AI Email Scanner.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiEngineSettingsScreen(
    onBack: () -> Unit = {},
    onOpenEmailScanner: (() -> Unit)? = null,
    onOpenAiAdvisor: (() -> Unit)? = null,
    onOpenAppApi: (() -> Unit)? = null,
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val geminiService = remember { app?.geminiSubscriptionService }
    val geminiNanoService = remember { app?.geminiNanoSubscriptionService }
    val coroutineScope = rememberCoroutineScope()

    var selectedAiEngine by remember { mutableStateOf(settingsManager.getEmailScannerAiEngine()) }
    var geminiApiKey by remember { mutableStateOf(settingsManager.getGeminiApiKey()) }
    var selectedModel by remember { mutableStateOf(settingsManager.getGeminiModel()) }
    var modelDropdownExpanded by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                geminiApiKey = settingsManager.getGeminiApiKey()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var isTestingKey by remember { mutableStateOf(false) }
    var keyStatusMessage by remember { mutableStateOf<String?>(null) }
    var keyStatusSuccess by remember { mutableStateOf<Boolean?>(null) }

    var nanoAvailability by remember { mutableStateOf<NanoAvailability?>(null) }
    var isCheckingNano by remember { mutableStateOf(false) }
    var isDownloadingNano by remember { mutableStateOf(false) }
    var nanoDownloadProgress by remember { mutableFloatStateOf(0f) }
    var nanoStatusError by remember { mutableStateOf<String?>(null) }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }

    val isNanoUnsupported = nanoAvailability is NanoAvailability.Unavailable
    val isOnDeviceMode = selectedAiEngine == SettingsManager.AI_ENGINE_ON_DEVICE && !isNanoUnsupported
    val hasKey = geminiApiKey.trim().isNotEmpty()

    LaunchedEffect(geminiNanoService) {
        if (geminiNanoService != null) {
            isCheckingNano = true
            nanoStatusError = null
            val status = geminiNanoService.checkAvailability()
            nanoAvailability = status
            isCheckingNano = false
            if (status is NanoAvailability.Unavailable && selectedAiEngine == SettingsManager.AI_ENGINE_ON_DEVICE) {
                selectedAiEngine = SettingsManager.AI_ENGINE_CLOUD
                settingsManager.setEmailScannerAiEngine(selectedAiEngine)
            }
        } else {
            nanoAvailability = NanoAvailability.Unavailable("On-Device Gemini Nano is not supported on this device.")
            if (selectedAiEngine == SettingsManager.AI_ENGINE_ON_DEVICE) {
                selectedAiEngine = SettingsManager.AI_ENGINE_CLOUD
                settingsManager.setEmailScannerAiEngine(selectedAiEngine)
            }
        }
    }

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            AppCollapsingTopBar(
                title = "AI Engine",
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
                text = "AI Engine",
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = "Choose how Payables runs AI analysis for your Subscription Advisor and AI Email Scanner.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.lg),
            )

            // 1. Engine Mode & Configuration
            AppSectionHeader(text = "Inference Mode")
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        FilterChip(
                            selected = !isOnDeviceMode,
                            onClick = {
                                selectedAiEngine = SettingsManager.AI_ENGINE_CLOUD
                                settingsManager.setEmailScannerAiEngine(selectedAiEngine)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Cloud,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text("Cloud (API Key)") },
                        )
                        FilterChip(
                            selected = isOnDeviceMode,
                            onClick = {
                                if (isNanoUnsupported) {
                                    coroutineScope.launch {
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        snackbarHostState.showSnackbar(
                                            message = "On-Device Gemini Nano is not supported on this device.",
                                            duration = SnackbarDuration.Short,
                                        )
                                    }
                                } else {
                                    selectedAiEngine = SettingsManager.AI_ENGINE_ON_DEVICE
                                    settingsManager.setEmailScannerAiEngine(selectedAiEngine)
                                }
                            },
                            colors = if (isNanoUnsupported) {
                                FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                                    labelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                    iconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                )
                            } else {
                                FilterChipDefaults.filterChipColors()
                            },
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = !isNanoUnsupported,
                                selected = isOnDeviceMode,
                            ),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.PhoneAndroid,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text("On-Device Nano") },
                        )
                    }

                    if (isOnDeviceMode) {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            Text(
                                text = "Runs Gemini Nano locally through Android AICore — no API key required, works offline, and keeps all subscription and email data on your device.",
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
                                                text = "Checking Gemini Nano availability…",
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
                                            text = "Gemini Nano is ready on this device.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                is NanoAvailability.Downloadable,
                                is NanoAvailability.Downloading,
                                -> {
                                    if (isDownloadingNano || status is NanoAvailability.Downloading) {
                                        Text(
                                            text = "Downloading Gemini Nano via Android AICore…",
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
                                                    } else {
                                                        nanoStatusError = res.exceptionOrNull()?.message
                                                            ?: "Could not download Gemini Nano."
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
                                            Text("Download Gemini Nano")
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
                                text = if (hasKey) {
                                    "Gemini API key configured in App API"
                                } else {
                                    "No Gemini API key set — add one in App API"
                                },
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
                                .firstOrNull { it.first == selectedModel }
                                ?.second
                                ?.let { "Gemini $it" }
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
                                    label = { Text("Gemini Model") },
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
                                                        text = "Gemini $label",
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
                                    Text(if (hasKey) "Manage in App API" else "Add Key in App API")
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
                                        when (val result = geminiService.validateApiKey(geminiApiKey, selectedModel)) {
                                            is GeminiResult.Success -> {
                                                keyStatusSuccess = true
                                                keyStatusMessage = "Gemini API key verified ($selectedModel)."
                                            }
                                            is GeminiResult.MissingApiKey -> {
                                                keyStatusSuccess = false
                                                keyStatusMessage = "Enter a Gemini API key first."
                                            }
                                            is GeminiResult.InvalidApiKey -> {
                                                keyStatusSuccess = false
                                                keyStatusMessage = result.detail ?: "Invalid Gemini API key."
                                            }
                                            is GeminiResult.RateLimitExceeded -> {
                                                keyStatusSuccess = false
                                                keyStatusMessage = "Rate limit exceeded. Try again shortly."
                                            }
                                            is GeminiResult.HttpError -> {
                                                keyStatusSuccess = false
                                                keyStatusMessage = "API error (${result.statusCode}): ${result.detail ?: "Check model/key"}"
                                            }
                                            is GeminiResult.NetworkError -> {
                                                keyStatusSuccess = false
                                                keyStatusMessage = "Network error: ${result.message ?: "Check internet connection"}"
                                            }
                                            is GeminiResult.ParseError -> {
                                                keyStatusSuccess = false
                                                keyStatusMessage = "Unexpected response from Gemini."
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
                                    Text("Testing…")
                                } else {
                                    Text("Test Key")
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

            if (onOpenAiAdvisor != null || onOpenEmailScanner != null) {
                Spacer(modifier = Modifier.height(spacing.section))
                AppSectionHeader(text = "Powered Features")

                if (onOpenAiAdvisor != null) {
                    AppGroupedCard(
                        onClick = onOpenAiAdvisor,
                        isFirst = true,
                        isLast = onOpenEmailScanner == null,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(spacing.card),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        ) {
                            AppIconBadge(backgroundColor = MaterialTheme.colorScheme.primaryContainer) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(iconSizes.sm),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("AI Subscription Advisor", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Analyze spending, spot overlaps & simulate cancellation savings",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (onOpenEmailScanner != null) {
                    AppGroupedCard(
                        onClick = onOpenEmailScanner,
                        isFirst = onOpenAiAdvisor == null,
                        isLast = true,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(spacing.card),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        ) {
                            AppIconBadge(backgroundColor = MaterialTheme.colorScheme.secondaryContainer) {
                                Icon(
                                    imageVector = Icons.Filled.Email,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(iconSizes.sm),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("AI Email Scanner", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Scan Gmail, Outlook, or IMAP inboxes for receipts & renewals",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.section))

            AppGroupedCard(
                onClick = {},
                enabled = false,
                isFirst = true,
                isLast = true,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.card),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Encrypted & Private",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (isOnDeviceMode) {
                                "On-Device Gemini Nano runs locally on your phone's NPU/GPU via Android AICore. No prompts or subscription data ever leave your device."
                            } else {
                                "Your Gemini API key is stored with AES-256 encryption on this device. Cloud requests go directly from your device to Google's Gemini API using your own key."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }
}

private fun geminiModelSupportNote(modelId: String): String = when (modelId) {
    SettingsManager.DEFAULT_GEMINI_MODEL ->
        "Recommended default. Supported through your Google AI Studio API key (free or paid tier) — balanced speed and accuracy for email scanning, AI summaries, and advisor insights. Tap \"Test Key\" to confirm access."
    SettingsManager.GEMINI_MODEL_FLASH_LITE ->
        "Lightweight & fast. Supported through your Google AI Studio API key — ideal for high-volume email scanning and quick summaries with lower quota usage. Tap \"Test Key\" to confirm access."
    SettingsManager.GEMINI_MODEL_38_FLASH ->
        "Fast general-purpose model. Supported through your Google AI Studio API key — reliable quality for subscription analysis and Q&A. Tap \"Test Key\" to confirm access."
    SettingsManager.GEMINI_MODEL_31_FLASH_LITE ->
        "Legacy lightweight model. Supported through your Google AI Studio API key — use if your project specifically relies on the 3.1 Flash-Lite endpoint. Tap \"Test Key\" to confirm access."
    SettingsManager.GEMINI_MODEL_4_NEON ->
        "Advanced reasoning model. Supported via Google AI Studio API key (may require a billing-enabled tier depending on region) — best for deeper spending insights and advisor Q&A. Tap \"Test Key\" to confirm access."
    SettingsManager.GEMINI_MODEL_4_CARBON ->
        "Flagship high-capability model. Supported via Google AI Studio API key (may require a paid/billing-enabled tier and uses higher quota) — best for maximum reasoning accuracy. Tap \"Test Key\" to confirm access."
    else ->
        "Supported through your Google AI Studio API key. Tap \"Test Key\" below to verify that your key has access to this model."
}
