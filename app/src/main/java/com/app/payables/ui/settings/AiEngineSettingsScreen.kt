@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingUp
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
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.app.payables.data.NanoAvailability
import com.app.payables.theme.*
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.launch

/**
 * Dedicated settings screen controlling Payables' shared AI engine
 * (On-Device Gemini Nano via Android AICore vs. Cloud Gemini API Key).
 * Used across AI Subscription Advisor, AI Email Scanner, and Price Increase Tracker.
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
    val coroutineScope = rememberCoroutineScope()

    var selectedAiEngine by remember { mutableStateOf(settingsManager.getEmailScannerAiEngine()) }
    var geminiApiKey by remember { mutableStateOf(settingsManager.getGeminiApiKey()) }
    var selectedModel by remember { mutableStateOf(settingsManager.getGeminiModel()) }
    var modelDropdownExpanded by remember { mutableStateOf(value = false) }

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
    val isOnDeviceMode = (selectedAiEngine == SettingsManager.AI_ENGINE_ON_DEVICE) && !isNanoUnsupported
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
            nanoAvailability = NanoAvailability.Unavailable(resources.getString(R.string.ai_eng_nano_not_supported))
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

            // 1. Engine Mode & Configuration
            AppSectionHeader(text = stringResource(R.string.ai_eng_section_inference_mode))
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
                            label = { Text(stringResource(R.string.ai_eng_mode_cloud)) },
                        )
                        FilterChip(
                            selected = isOnDeviceMode,
                            onClick = {
                                if (isNanoUnsupported) {
                                    coroutineScope.launch {
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        snackbarHostState.showSnackbar(
                                            message = resources.getString(R.string.ai_eng_nano_not_supported),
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
                            label = { Text(stringResource(R.string.ai_eng_mode_on_device_nano)) },
                        )
                    }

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

                poweredFeatures.forEachIndexed { index, feature ->
                    AppGroupedCard(
                        onClick = feature.onClick,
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
                            AppIconBadge(backgroundColor = feature.badgeContainer) {
                                Icon(
                                    imageVector = feature.icon,
                                    contentDescription = null,
                                    tint = feature.badgeContent,
                                    modifier = Modifier.size(iconSizes.sm),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(feature.titleRes), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = stringResource(feature.subtitleRes),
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
                isFirst = true,
                isLast = true,
                onClick = { showPrivacyDisclosureSheet = true },
            )

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }

    if (showPrivacyDisclosureSheet) {
        AppModalBottomSheet(
            onDismissRequest = { showPrivacyDisclosureSheet = false },
        ) {
            AiPrivacyDisclosureSheetContent(
                isOnDeviceMode = isOnDeviceMode,
                activeEngineLabel = settingsManager.getActiveAiEngineDisplayName(),
                onDismiss = { showPrivacyDisclosureSheet = false },
            )
        }
    }
}

@Composable
internal fun EncryptedAndPrivateCard(
    isOnDeviceMode: Boolean,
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
                        if (isOnDeviceMode) R.string.ai_eng_privacy_on_device else R.string.ai_eng_privacy_cloud,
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
        DisclosureStepCard(
            title = stringResource(R.string.ai_eng_disclosure_engine_nano_title),
            body = stringResource(R.string.ai_eng_disclosure_engine_nano_body),
            icon = Icons.Filled.PhoneAndroid,
            badgeBg = if (isOnDeviceMode) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            badgeTint = if (isOnDeviceMode) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            isFirst = true,
            isLast = false,
        )
        DisclosureStepCard(
            title = stringResource(R.string.ai_eng_disclosure_engine_cloud_title),
            body = stringResource(R.string.ai_eng_disclosure_engine_cloud_body),
            icon = Icons.Filled.Cloud,
            badgeBg = if (!isOnDeviceMode) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            badgeTint = if (!isOnDeviceMode) {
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
private fun DisclosureStepCard(
    title: String,
    body: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val badgeContainer: androidx.compose.ui.graphics.Color,
    val badgeContent: androidx.compose.ui.graphics.Color,
    val onClick: () -> Unit,
)
