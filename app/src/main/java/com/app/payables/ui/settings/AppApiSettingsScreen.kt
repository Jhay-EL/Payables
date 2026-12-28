@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.content.res.Resources
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.app.payables.BuildConfig
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.ApiCallStatus
import com.app.payables.data.ApiProvider
import com.app.payables.data.CurrencyApiService
import com.app.payables.data.CurrencyFetchResult
import com.app.payables.data.CurrencyQuotaResult
import com.app.payables.data.CurrencyRateSource
import com.app.payables.data.GeminiResult
import com.app.payables.data.GeminiSubscriptionService
import com.app.payables.data.GeminiUsageFeature
import com.app.payables.data.ProviderUsageStats
import com.app.payables.theme.*
import com.app.payables.util.AppShortcutManager
import com.app.payables.util.BrandSearchOutcome
import com.app.payables.util.BrandfetchQuotaResult
import com.app.payables.util.LogoKitService
import com.app.payables.util.SettingsManager
import com.app.payables.widget.WidgetUtils
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
fun AppApiSettingsScreen(
    onBack: () -> Unit = {},
    onOpenBrandLogos: (() -> Unit)? = null,
) {
    val (spacing) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val uriHandler = LocalUriHandler.current
    val coroutineScope = rememberCoroutineScope()
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember(app, context) { app?.settingsManager ?: SettingsManager(context) }

    var savedGeminiKey by remember { mutableStateOf(settingsManager.getGeminiApiKey()) }
    var savedBrandfetchKey by remember { mutableStateOf(settingsManager.getCustomBrandfetchKey()) }
    var savedFreecurrencyKey by remember { mutableStateOf(settingsManager.getCustomFreecurrencyKey()) }

    var geminiKey by remember { mutableStateOf(savedGeminiKey) }
    var brandfetchKey by remember { mutableStateOf(savedBrandfetchKey) }
    var freecurrencyKey by remember { mutableStateOf(savedFreecurrencyKey) }
    var showGeminiKey by remember { mutableStateOf(value = false) }
    var showBrandfetchKey by remember { mutableStateOf(value = false) }
    var showFreecurrencyKey by remember { mutableStateOf(value = false) }
    var geminiError by remember { mutableStateOf<String?>(null) }
    var brandfetchError by remember { mutableStateOf<String?>(null) }
    var freecurrencyError by remember { mutableStateOf<String?>(null) }
    var isValidating by remember { mutableStateOf(value = false) }

    val hasBuiltInBrandfetch = remember { LogoKitService.sanitizeApiKey(BuildConfig.BRANDFETCH_API_KEY).isNotEmpty() }
    val hasBuiltInFreecurrency = remember { CurrencyApiService.sanitizeApiKey(BuildConfig.FREECURRENCY_API_KEY).isNotEmpty() }

    val usageTracker = remember(app) { app?.apiUsageTracker }
    val usageStatsMap by (usageTracker?.statsFlow?.collectAsState() ?: remember { mutableStateOf(emptyMap()) })
    var lastRateSource by remember { mutableStateOf(settingsManager.getLastCurrencyRateSource()) }
    var lastRateUpdatedAtMs by remember { mutableLongStateOf(settingsManager.getLastCurrencyRateUpdatedAtMs()) }

    val effectiveBrandfetchKey = savedBrandfetchKey.ifEmpty {
        LogoKitService.sanitizeApiKey(BuildConfig.BRANDFETCH_API_KEY)
    }
    val effectiveFreecurrencyKey = savedFreecurrencyKey.ifEmpty {
        CurrencyApiService.sanitizeApiKey(BuildConfig.FREECURRENCY_API_KEY)
    }

    val geminiStats = remember(usageStatsMap, savedGeminiKey) {
        usageTracker?.getStatsForKey(ApiProvider.GEMINI, savedGeminiKey) ?: ProviderUsageStats()
    }
    val brandfetchStats = remember(usageStatsMap, effectiveBrandfetchKey) {
        usageTracker?.getStatsForKey(ApiProvider.BRANDFETCH, effectiveBrandfetchKey) ?: ProviderUsageStats()
    }
    val freecurrencyStats = remember(usageStatsMap, effectiveFreecurrencyKey) {
        usageTracker?.getStatsForKey(ApiProvider.FREECURRENCY, effectiveFreecurrencyKey) ?: ProviderUsageStats()
    }

    var isRefreshingBrandfetchQuota by remember { mutableStateOf(value = false) }
    var isRefreshingFreecurrencyQuota by remember { mutableStateOf(value = false) }
    var brandfetchQuotaError by remember { mutableStateOf<String?>(null) }
    var freecurrencyQuotaError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(effectiveBrandfetchKey, effectiveFreecurrencyKey) {
        val now = System.currentTimeMillis()
        if (effectiveBrandfetchKey.isNotEmpty()) {
            val remote = brandfetchStats.remoteQuota
            if (remote == null || (now - remote.fetchedAtMs) > QUOTA_AUTO_REFRESH_MS) {
                launch {
                    isRefreshingBrandfetchQuota = true
                    LogoKitService.fetchQuotaStatus(context)
                    isRefreshingBrandfetchQuota = false
                }
            }
        }
        if (effectiveFreecurrencyKey.isNotEmpty() && app != null) {
            val remote = freecurrencyStats.remoteQuota
            if (remote == null || (now - remote.fetchedAtMs) > QUOTA_AUTO_REFRESH_MS) {
                launch {
                    isRefreshingFreecurrencyQuota = true
                    app.currencyApiService.fetchQuotaStatus(savedFreecurrencyKey)
                    isRefreshingFreecurrencyQuota = false
                }
            }
        }
    }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.app_api_title),
                titleTransitionState = titleTransitionState,
                scrollBehavior = topBarScrollBehavior,
                onBack = { if (!isValidating) onBack() },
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
                text = stringResource(R.string.app_api_title),
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = stringResource(R.string.app_api_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.lg),
            )

            AppSectionHeader(text = stringResource(R.string.app_api_section_gemini))
            AppGroupedStaticCard(
                isFirst = true,
                isLast = true,
            ) {
                ApiKeyConfigSection(
                    description = stringResource(R.string.app_api_gemini_desc),
                    key = geminiKey,
                    onKeyChange = {
                        geminiKey = it
                        geminiError = null
                    },
                    showKey = showGeminiKey,
                    onToggleVisibility = { showGeminiKey = !showGeminiKey },
                    errorMessage = geminiError,
                    statusText = resolveApiKeyStatusText(
                        currentKey = geminiKey,
                        hadSavedCustomKey = savedGeminiKey.isNotEmpty(),
                        hasBuiltInDefault = false,
                    ),
                    statusColor = resolveApiKeyStatusColor(
                        currentKey = geminiKey,
                        hasBuiltInDefault = false,
                    ),
                    hasBuiltInDefault = false,
                    enabled = !isValidating,
                    linkText = stringResource(R.string.app_api_gemini_link),
                    onLinkClick = { uriHandler.openUri("https://aistudio.google.com/apikey") },
                    usageContent = {
                        ApiUsagePanel(
                            provider = ApiProvider.GEMINI,
                            stats = geminiStats,
                            hasActiveKey = savedGeminiKey.isNotEmpty(),
                            isCustomKeyActive = savedGeminiKey.isNotEmpty(),
                            supportsRemoteQuota = false,
                            isRefreshingQuota = false,
                            quotaError = null,
                            onRefreshQuota = null,
                            onResetStats = {
                                usageTracker?.resetProvider(ApiProvider.GEMINI)
                                Toast.makeText(
                                    context,
                                    resources.getString(R.string.app_api_usage_toast_reset),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                        )
                    },
                    modifier = Modifier.padding(spacing.card),
                )
            }

            Spacer(modifier = Modifier.height(spacing.section))

            AppSectionHeader(text = stringResource(R.string.app_api_section_brandfetch))
            AppGroupedStaticCard(
                isFirst = true,
                isLast = true,
            ) {
                ApiKeyConfigSection(
                    description = stringResource(R.string.app_api_brandfetch_desc),
                    key = brandfetchKey,
                    onKeyChange = {
                        brandfetchKey = it
                        brandfetchError = null
                    },
                    showKey = showBrandfetchKey,
                    onToggleVisibility = { showBrandfetchKey = !showBrandfetchKey },
                    errorMessage = brandfetchError,
                    statusText = resolveApiKeyStatusText(
                        currentKey = brandfetchKey,
                        hadSavedCustomKey = savedBrandfetchKey.isNotEmpty(),
                        hasBuiltInDefault = hasBuiltInBrandfetch,
                    ),
                    statusColor = resolveApiKeyStatusColor(
                        currentKey = brandfetchKey,
                        hasBuiltInDefault = hasBuiltInBrandfetch,
                    ),
                    hasBuiltInDefault = hasBuiltInBrandfetch,
                    enabled = !isValidating,
                    linkText = stringResource(R.string.app_api_brandfetch_link),
                    onLinkClick = { uriHandler.openUri("https://developers.brandfetch.com/") },
                    secondaryLinkText = if (onOpenBrandLogos != null) {
                        stringResource(R.string.app_api_brandfetch_manage_source)
                    } else {
                        null
                    },
                    onSecondaryLinkClick = onOpenBrandLogos,
                    usageContent = {
                        ApiUsagePanel(
                            provider = ApiProvider.BRANDFETCH,
                            stats = brandfetchStats,
                            hasActiveKey = effectiveBrandfetchKey.isNotEmpty(),
                            isCustomKeyActive = savedBrandfetchKey.isNotEmpty(),
                            supportsRemoteQuota = true,
                            isRefreshingQuota = isRefreshingBrandfetchQuota,
                            quotaError = brandfetchQuotaError,
                            onRefreshQuota = {
                                if (!isRefreshingBrandfetchQuota) {
                                    brandfetchQuotaError = null
                                    isRefreshingBrandfetchQuota = true
                                    coroutineScope.launch {
                                        when (val quotaRes = LogoKitService.fetchQuotaStatus(context)) {
                                            is BrandfetchQuotaResult.Success -> Unit
                                            is BrandfetchQuotaResult.MissingApiKey ->
                                                brandfetchQuotaError = resources.getString(R.string.app_api_usage_quota_no_key)
                                            is BrandfetchQuotaResult.InvalidApiKey ->
                                                brandfetchQuotaError = resources.getString(R.string.app_api_error_brandfetch_invalid)
                                            is BrandfetchQuotaResult.HttpError ->
                                                brandfetchQuotaError = resources.getString(R.string.app_api_error_brandfetch_http, quotaRes.statusCode)
                                            is BrandfetchQuotaResult.NetworkError ->
                                                brandfetchQuotaError = resources.getString(R.string.app_api_error_brandfetch_network)
                                        }
                                        isRefreshingBrandfetchQuota = false
                                    }
                                }
                            },
                            onResetStats = {
                                usageTracker?.resetProvider(ApiProvider.BRANDFETCH)
                                Toast.makeText(
                                    context,
                                    resources.getString(R.string.app_api_usage_toast_reset),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                        )
                    },
                    modifier = Modifier.padding(spacing.card),
                )
            }

            Spacer(modifier = Modifier.height(spacing.section))

            AppSectionHeader(text = stringResource(R.string.app_api_section_freecurrency))
            AppGroupedStaticCard(
                isFirst = true,
                isLast = true,
            ) {
                ApiKeyConfigSection(
                    description = stringResource(R.string.app_api_freecurrency_desc),
                    key = freecurrencyKey,
                    onKeyChange = {
                        freecurrencyKey = it
                        freecurrencyError = null
                    },
                    showKey = showFreecurrencyKey,
                    onToggleVisibility = { showFreecurrencyKey = !showFreecurrencyKey },
                    errorMessage = freecurrencyError,
                    statusText = resolveApiKeyStatusText(
                        currentKey = freecurrencyKey,
                        hadSavedCustomKey = savedFreecurrencyKey.isNotEmpty(),
                        hasBuiltInDefault = hasBuiltInFreecurrency,
                    ),
                    statusColor = resolveApiKeyStatusColor(
                        currentKey = freecurrencyKey,
                        hasBuiltInDefault = hasBuiltInFreecurrency,
                    ),
                    hasBuiltInDefault = hasBuiltInFreecurrency,
                    enabled = !isValidating,
                    linkText = stringResource(R.string.app_api_freecurrency_link),
                    onLinkClick = { uriHandler.openUri("https://app.freecurrencyapi.com/register") },
                    usageContent = {
                        ApiUsagePanel(
                            provider = ApiProvider.FREECURRENCY,
                            stats = freecurrencyStats,
                            hasActiveKey = effectiveFreecurrencyKey.isNotEmpty(),
                            isCustomKeyActive = savedFreecurrencyKey.isNotEmpty(),
                            supportsRemoteQuota = true,
                            isRefreshingQuota = isRefreshingFreecurrencyQuota,
                            quotaError = freecurrencyQuotaError,
                            onRefreshQuota = {
                                if (!isRefreshingFreecurrencyQuota) {
                                    freecurrencyQuotaError = null
                                    isRefreshingFreecurrencyQuota = true
                                    coroutineScope.launch {
                                        val service = app?.currencyApiService ?: CurrencyApiService(usageTracker)
                                        try {
                                            when (val quotaRes = service.fetchQuotaStatus(savedFreecurrencyKey)) {
                                                is CurrencyQuotaResult.Success -> Unit
                                                is CurrencyQuotaResult.MissingApiKey ->
                                                    freecurrencyQuotaError = resources.getString(R.string.app_api_usage_quota_no_key)
                                                is CurrencyQuotaResult.InvalidApiKey ->
                                                    freecurrencyQuotaError = resources.getString(R.string.app_api_error_freecurrency_invalid)
                                                is CurrencyQuotaResult.HttpError ->
                                                    freecurrencyQuotaError = resources.getString(R.string.app_api_error_freecurrency_http, quotaRes.statusCode)
                                                is CurrencyQuotaResult.NetworkError ->
                                                    freecurrencyQuotaError = resources.getString(R.string.app_api_error_freecurrency_network)
                                            }
                                        } finally {
                                            if (app == null) service.close()
                                        }
                                        isRefreshingFreecurrencyQuota = false
                                    }
                                }
                            },
                            onResetStats = {
                                usageTracker?.resetProvider(ApiProvider.FREECURRENCY)
                                Toast.makeText(
                                    context,
                                    resources.getString(R.string.app_api_usage_toast_reset),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            activeRateSource = lastRateSource,
                            activeRateUpdatedAtMs = lastRateUpdatedAtMs,
                        )
                    },
                    modifier = Modifier.padding(spacing.card),
                )
            }

            Spacer(modifier = Modifier.height(spacing.section))

            AppButton(
                enabled = !isValidating,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val cleanGemini = GeminiSubscriptionService.sanitizeApiKey(geminiKey)
                    val cleanBrandfetch = LogoKitService.sanitizeApiKey(brandfetchKey)
                    val cleanFreecurrency = CurrencyApiService.sanitizeApiKey(freecurrencyKey)
                    geminiKey = cleanGemini
                    brandfetchKey = cleanBrandfetch
                    freecurrencyKey = cleanFreecurrency
                    geminiError = null
                    brandfetchError = null
                    freecurrencyError = null

                    isValidating = true
                    coroutineScope.launch {
                        val mainCurrency = settingsManager.getDefaultCurrency()
                        val selectedModel = settingsManager.getGeminiModel()
                        val (geminiOutcome, bfOutcome, fcOutcome) = coroutineScope {
                            val geminiDeferred = if (cleanGemini.isNotEmpty() && (cleanGemini != savedGeminiKey)) {
                                async {
                                    (app?.geminiSubscriptionService ?: GeminiSubscriptionService())
                                        .validateApiKey(cleanGemini, selectedModel)
                                }
                            } else null

                            val bfDeferred = if (cleanBrandfetch.isNotEmpty()) {
                                async { LogoKitService.validateApiKey(cleanBrandfetch) }
                            } else null

                            val fcDeferred = if (cleanFreecurrency.isNotEmpty()) {
                                async {
                                    app?.currencyExchangeRepository?.validateAndRefreshWithKey(
                                        apiKey = cleanFreecurrency,
                                        mainCurrency = mainCurrency,
                                    ) ?: CurrencyApiService().let { tempService ->
                                        try {
                                            tempService.validateApiKey(cleanFreecurrency, mainCurrency)
                                        } finally {
                                            tempService.close()
                                        }
                                    }
                                }
                            } else null

                            Triple(geminiDeferred?.await(), bfDeferred?.await(), fcDeferred?.await())
                        }

                        val nextGeminiError = geminiOutcome?.let { mapGeminiValidationError(resources, it) }
                        val nextBrandfetchError = bfOutcome?.let { mapBrandfetchValidationError(resources, it) }
                        val nextFreecurrencyError = fcOutcome?.let { mapFreecurrencyValidationError(resources, it) }

                        if ((nextGeminiError != null) || (nextBrandfetchError != null) || (nextFreecurrencyError != null)) {
                            geminiError = nextGeminiError
                            brandfetchError = nextBrandfetchError
                            freecurrencyError = nextFreecurrencyError
                            isValidating = false
                            return@launch
                        }

                        val hadSavedFreecurrency = savedFreecurrencyKey.isNotEmpty()
                        settingsManager.setGeminiApiKey(cleanGemini)
                        settingsManager.setCustomBrandfetchKey(cleanBrandfetch)
                        settingsManager.setCustomFreecurrencyKey(cleanFreecurrency)
                        savedGeminiKey = cleanGemini
                        savedBrandfetchKey = cleanBrandfetch
                        savedFreecurrencyKey = cleanFreecurrency
                        AppShortcutManager.syncShortcutsAsync(context)
                        brandfetchQuotaError = null
                        freecurrencyQuotaError = null

                        if (cleanFreecurrency.isNotEmpty()) {
                            lastRateSource = settingsManager.getLastCurrencyRateSource()
                            lastRateUpdatedAtMs = settingsManager.getLastCurrencyRateUpdatedAtMs()
                            WidgetUtils.notifyAllWidgetsUpdated(context)
                            Toast.makeText(
                                context,
                                resources.getString(R.string.app_api_toast_saved_rates_updated),
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else if (hadSavedFreecurrency) {
                            val repo = app?.currencyExchangeRepository
                            if (repo != null) {
                                app.applicationScope.launch {
                                    if (repo.refreshForUpdatedApiKey(mainCurrency) is CurrencyFetchResult.Success) {
                                        lastRateSource = settingsManager.getLastCurrencyRateSource()
                                        lastRateUpdatedAtMs = settingsManager.getLastCurrencyRateUpdatedAtMs()
                                        WidgetUtils.notifyAllWidgetsUpdated(app)
                                    }
                                }
                            }
                            Toast.makeText(
                                context,
                                resources.getString(R.string.app_api_toast_reverted_default),
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            Toast.makeText(
                                context,
                                resources.getString(R.string.app_api_toast_saved),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }

                        isValidating = false
                    }
                },
            ) {
                if (isValidating) {
                    AppLoadingIndicator(modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.app_api_validating))
                } else {
                    Text(stringResource(R.string.app_api_save))
                }
            }

            Spacer(modifier = Modifier.height(spacing.section))

            AppSectionHeader(text = stringResource(R.string.app_api_section_transparency))
            val connectedServices = listOf(
                R.string.app_api_svc_gemini_title to R.string.app_api_svc_gemini_desc,
                R.string.app_api_svc_brandfetch_title to R.string.app_api_svc_brandfetch_desc,
                R.string.app_api_svc_currency_title to R.string.app_api_svc_currency_desc,
            )
            AppGroupedStaticCard(
                isFirst = true,
                isLast = false,
            ) {
                Text(
                    text = stringResource(R.string.app_api_transparency_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.card),
                )
            }
            connectedServices.forEachIndexed { index, (titleRes, descRes) ->
                AppGroupedStaticCard(
                    isFirst = false,
                    isLast = index == connectedServices.lastIndex,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.card),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(titleRes),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(descRes),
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

@Composable
private fun ApiKeyConfigSection(
    description: String,
    key: String,
    onKeyChange: (String) -> Unit,
    showKey: Boolean,
    onToggleVisibility: () -> Unit,
    errorMessage: String?,
    statusText: String,
    statusColor: Color,
    hasBuiltInDefault: Boolean,
    enabled: Boolean,
    linkText: String,
    onLinkClick: () -> Unit,
    secondaryLinkText: String? = null,
    onSecondaryLinkClick: (() -> Unit)? = null,
    usageContent: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelMedium,
            color = statusColor,
        )
        OutlinedTextField(
            value = key,
            onValueChange = onKeyChange,
            label = { Text(stringResource(R.string.app_api_key_label)) },
            placeholder = {
                Text(
                    stringResource(
                        if (hasBuiltInDefault) R.string.app_api_key_placeholder_default else R.string.app_api_key_placeholder_empty,
                    ),
                )
            },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            enabled = enabled,
            isError = errorMessage != null,
            supportingText = errorMessage?.let { msg -> { Text(msg) } },
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Password,
            ),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (key.isNotEmpty()) {
                        IconButton(
                            onClick = { onKeyChange("") },
                            shapes = IconButtonDefaults.shapes(),
                            enabled = enabled,
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.app_api_clear_key_cd))
                        }
                    }
                    IconButton(
                        onClick = onToggleVisibility,
                        shapes = IconButtonDefaults.shapes(),
                        enabled = enabled,
                    ) {
                        Icon(
                            imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(
                                if (showKey) R.string.app_api_hide_key_cd else R.string.app_api_show_key_cd,
                            ),
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = linkText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clickable(enabled = enabled, onClick = onLinkClick)
                .padding(vertical = 4.dp),
        )
        if (secondaryLinkText != null && onSecondaryLinkClick != null) {
            Text(
                text = secondaryLinkText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier
                    .clickable(enabled = enabled, onClick = onSecondaryLinkClick)
                    .padding(vertical = 4.dp),
            )
        }
        if (usageContent != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            usageContent()
        }
    }
}

private const val QUOTA_AUTO_REFRESH_MS = 5 * 60 * 1000L

@Composable
private fun ApiUsagePanel(
    provider: ApiProvider,
    stats: ProviderUsageStats,
    hasActiveKey: Boolean,
    isCustomKeyActive: Boolean,
    supportsRemoteQuota: Boolean,
    isRefreshingQuota: Boolean,
    quotaError: String?,
    onRefreshQuota: (() -> Unit)?,
    onResetStats: () -> Unit,
    activeRateSource: CurrencyRateSource? = null,
    activeRateUpdatedAtMs: Long = 0L,
) {
    val integerFormatter = remember { NumberFormat.getIntegerInstance() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.app_api_usage_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (supportsRemoteQuota && hasActiveKey) {
                Text(
                    text = stringResource(
                        if (isCustomKeyActive) R.string.app_api_usage_key_custom else R.string.app_api_usage_key_default,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isCustomKeyActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (supportsRemoteQuota) {
            val remote = stats.remoteQuota
            val limit = remote?.limit
            val used = remote?.used
            val remaining = remote?.remaining

            when {
                remote != null && limit != null && limit > 0L && used != null -> {
                    val fraction = (used.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val progressText = if (remote.isApproximate || remaining == null) {
                        stringResource(
                            R.string.app_api_usage_quota_approx,
                            integerFormatter.format(used),
                            integerFormatter.format(limit),
                        )
                    } else {
                        stringResource(
                            R.string.app_api_usage_quota_progress,
                            integerFormatter.format(used),
                            integerFormatter.format(limit),
                            integerFormatter.format(remaining),
                        )
                    }
                    Text(
                        text = progressText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    val metaParts = buildList {
                        remote.planName?.takeIf { it.isNotBlank() }?.let { plan ->
                            add(stringResource(R.string.app_api_usage_quota_plan, plan))
                        }
                        remote.renewsAt?.takeIf { it.isNotBlank() }?.let { renews ->
                            add(stringResource(R.string.app_api_usage_quota_renews, formatIsoDate(renews)))
                        }
                        if (remote.fetchedAtMs > 0L) {
                            add(stringResource(R.string.app_api_usage_quota_updated, formatRelativeTime(remote.fetchedAtMs)))
                        }
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                hasActiveKey -> {
                    Text(
                        text = stringResource(R.string.app_api_usage_quota_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    Text(
                        text = stringResource(R.string.app_api_usage_quota_no_key),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (quotaError != null) {
                Text(
                    text = quotaError,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        Text(
            text = stringResource(
                R.string.app_api_usage_local_requests,
                stats.requestsThisMonth,
                stats.requestsToday,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (provider == ApiProvider.GEMINI) {
            Text(
                text = stringResource(
                    R.string.app_api_usage_tokens_month,
                    formatCompactCount(stats.totalTokensThisMonth),
                    formatCompactCount(stats.promptTokensThisMonth),
                    formatCompactCount(stats.outputTokensThisMonth),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (stats.thoughtTokensThisMonth > 0L) {
                Text(
                    text = stringResource(
                        R.string.app_api_usage_tokens_thinking,
                        formatCompactCount(stats.thoughtTokensThisMonth),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val advisorCount = stats.geminiFeatureCountsThisMonth[GeminiUsageFeature.ADVISOR.storageKey] ?: 0
            val trackerCount = stats.geminiFeatureCountsThisMonth[GeminiUsageFeature.PRICE_TRACKER.storageKey] ?: 0
            val featureParts = buildList {
                if (advisorCount > 0) add(stringResource(R.string.app_api_usage_gemini_feature_advisor, advisorCount))
                if (trackerCount > 0) add(stringResource(R.string.app_api_usage_gemini_feature_tracker, trackerCount))
            }
            if (featureParts.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.app_api_usage_gemini_features, featureParts.joinToString(" · ")),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(R.string.app_api_usage_gemini_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (stats.rateLimitHitsThisMonth > 0) {
            Text(
                text = stringResource(R.string.app_api_usage_rate_limit_hits, stats.rateLimitHitsThisMonth),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        if (provider == ApiProvider.FREECURRENCY && activeRateSource != null && activeRateUpdatedAtMs > 0L) {
            val sourceRes = when (activeRateSource) {
                CurrencyRateSource.FREECURRENCY -> R.string.app_api_rate_source_freecurrency
                CurrencyRateSource.FAWAZAHMED0 -> R.string.app_api_rate_source_fawazahmed0
                CurrencyRateSource.FRANKFURTER -> R.string.app_api_rate_source_frankfurter
            }
            Text(
                text = stringResource(sourceRes, formatRelativeTime(activeRateUpdatedAtMs)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        val lastTimestamp = stats.lastRequestAtMs
        val lastStatus = stats.lastStatus
        if (lastTimestamp != null && lastStatus != null) {
            val statusLabel = when (lastStatus) {
                ApiCallStatus.OK -> stringResource(R.string.app_api_usage_status_ok)
                ApiCallStatus.NOT_FOUND -> stringResource(R.string.app_api_usage_status_not_found)
                ApiCallStatus.RATE_LIMITED -> stringResource(R.string.app_api_usage_status_rate_limited)
                ApiCallStatus.INVALID_KEY -> stringResource(R.string.app_api_usage_status_invalid_key)
                ApiCallStatus.ERROR -> stringResource(R.string.app_api_usage_status_error)
            }
            Text(
                text = stringResource(
                    R.string.app_api_usage_last_status,
                    statusLabel,
                    formatRelativeTime(lastTimestamp),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = if (lastStatus == ApiCallStatus.RATE_LIMITED || lastStatus == ApiCallStatus.INVALID_KEY) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        val hasLocalUsage = (stats.totalRequests > 0) || (stats.totalTokensAllTime > 0L)
        if ((supportsRemoteQuota && hasActiveKey && onRefreshQuota != null) || hasLocalUsage) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (supportsRemoteQuota && hasActiveKey && onRefreshQuota != null) {
                    AppTextButton(
                        onClick = onRefreshQuota,
                        enabled = !isRefreshingQuota,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        if (isRefreshingQuota) {
                            AppLoadingIndicator(modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.app_api_usage_refreshing))
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.app_api_usage_refresh))
                        }
                    }
                }
                if (hasLocalUsage) {
                    AppTextButton(
                        onClick = onResetStats,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    ) {
                        Text(stringResource(R.string.app_api_usage_reset))
                    }
                }
            }
        }
    }
}

private fun formatRelativeTime(timestampMs: Long): String {
    return DateUtils.getRelativeTimeSpanString(
        timestampMs,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
    ).toString()
}

private fun formatIsoDate(raw: String): String {
    return try {
        val instant = Instant.parse(raw.trim())
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withZone(ZoneId.systemDefault())
            .format(instant)
    } catch (_: Exception) {
        raw.trim().take(10)
    }
}

private fun formatCompactCount(count: Long): String {
    return when {
        count >= 1_000_000L -> String.format(Locale.getDefault(), "%.1fM", count / 1_000_000.0)
        count >= 1_000L -> String.format(Locale.getDefault(), "%.1fK", count / 1_000.0)
        else -> count.toString()
    }
}

@Composable
private fun resolveApiKeyStatusText(
    currentKey: String,
    hadSavedCustomKey: Boolean,
    hasBuiltInDefault: Boolean,
): String {
    return when {
        currentKey.isNotBlank() -> stringResource(R.string.app_api_status_custom)
        hadSavedCustomKey -> stringResource(
            if (hasBuiltInDefault) R.string.app_api_status_cleared_default else R.string.app_api_status_cleared_removed,
        )
        hasBuiltInDefault -> stringResource(R.string.app_api_status_using_default)
        else -> stringResource(R.string.app_api_status_not_configured)
    }
}

@Composable
private fun resolveApiKeyStatusColor(
    currentKey: String,
    hasBuiltInDefault: Boolean,
): Color {
    return when {
        currentKey.isNotBlank() -> MaterialTheme.colorScheme.primary
        hasBuiltInDefault -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.error
    }
}

private fun mapGeminiValidationError(resources: Resources, result: GeminiResult<Unit>): String? {
    return when (result) {
        is GeminiResult.Success -> null
        is GeminiResult.MissingApiKey ->
            resources.getString(R.string.app_api_error_gemini_empty)
        is GeminiResult.InvalidApiKey ->
            result.detail ?: resources.getString(R.string.app_api_error_gemini_invalid)
        is GeminiResult.RateLimitExceeded ->
            resources.getString(R.string.app_api_error_gemini_rate_limit)
        is GeminiResult.HttpError ->
            resources.getString(
                R.string.app_api_error_gemini_http,
                result.statusCode,
                result.detail ?: resources.getString(R.string.app_api_error_gemini_check_key_model),
            )
        is GeminiResult.NetworkError ->
            resources.getString(R.string.app_api_error_gemini_network)
        is GeminiResult.ParseError ->
            resources.getString(R.string.app_api_error_gemini_parse)
    }
}

private fun mapBrandfetchValidationError(resources: Resources, outcome: BrandSearchOutcome): String? {
    return when (outcome) {
        is BrandSearchOutcome.Success,
        is BrandSearchOutcome.NotFound,
        -> null
        is BrandSearchOutcome.InvalidApiKey ->
            resources.getString(R.string.app_api_error_brandfetch_invalid)
        is BrandSearchOutcome.RateLimitExceeded ->
            resources.getString(R.string.app_api_error_brandfetch_rate_limit)
        is BrandSearchOutcome.NetworkError ->
            resources.getString(R.string.app_api_error_brandfetch_network)
        is BrandSearchOutcome.HttpError ->
            resources.getString(R.string.app_api_error_brandfetch_http, outcome.statusCode)
        is BrandSearchOutcome.MissingApiKey ->
            resources.getString(R.string.app_api_error_brandfetch_empty)
    }
}

private fun mapFreecurrencyValidationError(resources: Resources, result: CurrencyFetchResult): String? {
    return when (result) {
        is CurrencyFetchResult.Success -> null
        is CurrencyFetchResult.InvalidApiKey ->
            resources.getString(R.string.app_api_error_freecurrency_invalid)
        is CurrencyFetchResult.RateLimitExceeded ->
            resources.getString(R.string.app_api_error_freecurrency_rate_limit)
        is CurrencyFetchResult.NetworkError ->
            resources.getString(R.string.app_api_error_freecurrency_network)
        is CurrencyFetchResult.HttpError ->
            resources.getString(R.string.app_api_error_freecurrency_http, result.statusCode)
        is CurrencyFetchResult.UnsupportedCurrency ->
            resources.getString(R.string.app_api_error_freecurrency_unsupported_currency, result.currencyCode)
        is CurrencyFetchResult.MissingApiKey ->
            resources.getString(R.string.app_api_error_freecurrency_empty)
    }
}

@Preview(showBackground = true)
@Composable
private fun AppApiSettingsScreenPreview() {
    AppTheme {
        AppApiSettingsScreen()
    }
}
