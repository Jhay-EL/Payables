@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.app.payables.BuildConfig
import com.app.payables.PayablesApplication
import com.app.payables.data.CurrencyApiService
import com.app.payables.data.CurrencyFetchResult
import com.app.payables.data.GeminiResult
import com.app.payables.data.GeminiSubscriptionService
import com.app.payables.theme.*
import com.app.payables.util.BrandSearchOutcome
import com.app.payables.util.LogoKitService
import com.app.payables.util.SettingsManager
import com.app.payables.widget.WidgetUtils
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
fun AppApiSettingsScreen(
    onBack: () -> Unit = {},
) {
    val (spacing) = LocalAppDimensions.current
    val context = LocalContext.current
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
    var showGeminiKey by remember { mutableStateOf(false) }
    var showBrandfetchKey by remember { mutableStateOf(false) }
    var showFreecurrencyKey by remember { mutableStateOf(false) }
    var geminiError by remember { mutableStateOf<String?>(null) }
    var brandfetchError by remember { mutableStateOf<String?>(null) }
    var freecurrencyError by remember { mutableStateOf<String?>(null) }
    var isValidating by remember { mutableStateOf(false) }

    val hasBuiltInBrandfetch = remember { LogoKitService.sanitizeApiKey(BuildConfig.BRANDFETCH_API_KEY).isNotEmpty() }
    val hasBuiltInFreecurrency = remember { CurrencyApiService.sanitizeApiKey(BuildConfig.FREECURRENCY_API_KEY).isNotEmpty() }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = "App API",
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
                text = "App API",
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = "Manage all API keys used across Payables. All keys are stored locally with AES-256 encryption. Leave Brandfetch or FreecurrencyAPI blank to use the built-in default.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.lg),
            )

            AppSectionHeader(text = "Google Gemini (AI)")
            AppGroupedStaticCard(
                isFirst = true,
                isLast = true,
            ) {
                ApiKeyConfigSection(
                    description = "Powers Cloud AI for Subscription Advisor, AI Email Scanner, and AI Summaries.",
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
                    linkText = "Get a free key at aistudio.google.com",
                    onLinkClick = { uriHandler.openUri("https://aistudio.google.com/apikey") },
                    modifier = Modifier.padding(spacing.card),
                )
            }

            Spacer(modifier = Modifier.height(spacing.section))

            AppSectionHeader(text = "Brandfetch (Logos)")
            AppGroupedStaticCard(
                isFirst = true,
                isLast = true,
            ) {
                ApiKeyConfigSection(
                    description = "Used to search and download brand logos for your payables.",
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
                    linkText = "Get a free key at developers.brandfetch.com",
                    onLinkClick = { uriHandler.openUri("https://developers.brandfetch.com/") },
                    modifier = Modifier.padding(spacing.card),
                )
            }

            Spacer(modifier = Modifier.height(spacing.section))

            AppSectionHeader(text = "FreecurrencyAPI (Rates)")
            AppGroupedStaticCard(
                isFirst = true,
                isLast = true,
            ) {
                ApiKeyConfigSection(
                    description = "Used to convert currency values to your main currency.",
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
                    linkText = "Get a free key at freecurrencyapi.com",
                    onLinkClick = { uriHandler.openUri("https://app.freecurrencyapi.com/register") },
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
                            val geminiDeferred = if (cleanGemini.isNotEmpty() && cleanGemini != savedGeminiKey) {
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

                        val nextGeminiError = geminiOutcome?.let(::mapGeminiValidationError)
                        val nextBrandfetchError = bfOutcome?.let(::mapBrandfetchValidationError)
                        val nextFreecurrencyError = fcOutcome?.let(::mapFreecurrencyValidationError)

                        if (nextGeminiError != null || nextBrandfetchError != null || nextFreecurrencyError != null) {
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

                        if (cleanFreecurrency.isNotEmpty()) {
                            WidgetUtils.notifyAllWidgetsUpdated(context)
                            Toast.makeText(
                                context,
                                "API settings saved & rates updated",
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else if (hadSavedFreecurrency) {
                            val repo = app?.currencyExchangeRepository
                            if (repo != null) {
                                app.applicationScope.launch {
                                    if (repo.refreshForUpdatedApiKey(mainCurrency) is CurrencyFetchResult.Success) {
                                        WidgetUtils.notifyAllWidgetsUpdated(app)
                                    }
                                }
                            }
                            Toast.makeText(
                                context,
                                "Reverted to default API settings",
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            Toast.makeText(context, "API settings saved", Toast.LENGTH_SHORT).show()
                        }

                        isValidating = false
                    }
                },
            ) {
                if (isValidating) {
                    AppLoadingIndicator(modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Validating...")
                } else {
                    Text("Save")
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
            label = { Text("API Key") },
            placeholder = {
                Text(if (hasBuiltInDefault) "Using default (paste to override)" else "Paste your key here")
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
                            Icon(Icons.Filled.Close, contentDescription = "Clear API key")
                        }
                    }
                    IconButton(
                        onClick = onToggleVisibility,
                        shapes = IconButtonDefaults.shapes(),
                        enabled = enabled,
                    ) {
                        Icon(
                            imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (showKey) "Hide API key" else "Show API key",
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
    }
}

private fun resolveApiKeyStatusText(
    currentKey: String,
    hadSavedCustomKey: Boolean,
    hasBuiltInDefault: Boolean,
): String {
    return when {
        currentKey.isNotBlank() -> "Custom key configured"
        hadSavedCustomKey -> if (hasBuiltInDefault) {
            "Cleared — will revert to built-in default on Save"
        } else {
            "Cleared — custom key will be removed on Save"
        }
        hasBuiltInDefault -> "Using built-in default key"
        else -> "No key configured — add a key to enable"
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

private fun mapGeminiValidationError(result: GeminiResult<Unit>): String? {
    return when (result) {
        is GeminiResult.Success -> null
        is GeminiResult.MissingApiKey ->
            "Gemini API key cannot be empty."
        is GeminiResult.InvalidApiKey ->
            result.detail ?: "Invalid Gemini API key (rejected by Google AI Studio)."
        is GeminiResult.RateLimitExceeded ->
            "Rate limit reached for this Gemini API key. Try again shortly."
        is GeminiResult.HttpError ->
            "Gemini verification failed (HTTP ${result.statusCode}): ${result.detail ?: "Check key/model"}"
        is GeminiResult.NetworkError ->
            "Could not verify Gemini key (network error). Check your internet connection."
        is GeminiResult.ParseError ->
            "Unexpected response from Gemini API."
    }
}

private fun mapBrandfetchValidationError(outcome: BrandSearchOutcome): String? {
    return when (outcome) {
        is BrandSearchOutcome.Success,
        is BrandSearchOutcome.NotFound -> null
        is BrandSearchOutcome.InvalidApiKey ->
            "Invalid Brandfetch API key (rejected by server). Check your key or clear it to use default."
        is BrandSearchOutcome.RateLimitExceeded ->
            "Rate limit reached (429) for this Brandfetch key. Try again later or clear to use default."
        is BrandSearchOutcome.NetworkError ->
            "Could not verify Brandfetch key (network error). Check your internet connection."
        is BrandSearchOutcome.HttpError ->
            "Brandfetch verification failed (HTTP ${outcome.statusCode})."
        is BrandSearchOutcome.MissingApiKey ->
            "Brandfetch API key cannot be empty."
    }
}

private fun mapFreecurrencyValidationError(result: CurrencyFetchResult): String? {
    return when (result) {
        is CurrencyFetchResult.Success -> null
        is CurrencyFetchResult.InvalidApiKey ->
            "Invalid FreecurrencyAPI key (rejected by server). Check your key or clear it to use default."
        is CurrencyFetchResult.RateLimitExceeded ->
            "Rate limit reached (429) for this FreecurrencyAPI key. Try again later or clear to use default."
        is CurrencyFetchResult.NetworkError ->
            "Could not verify FreecurrencyAPI key (network error). Check your internet connection."
        is CurrencyFetchResult.HttpError ->
            "FreecurrencyAPI verification failed (HTTP ${result.statusCode})."
        is CurrencyFetchResult.UnsupportedCurrency ->
            "Validation failed: currency ${result.currencyCode} is unsupported."
        is CurrencyFetchResult.MissingApiKey ->
            "FreecurrencyAPI key cannot be empty."
    }
}

@Preview(showBackground = true)
@Composable
private fun AppApiSettingsScreenPreview() {
    AppTheme {
        AppApiSettingsScreen()
    }
}
