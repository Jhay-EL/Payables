@file:Suppress("AssignedValueIsNeverRead", "RemoveRedundantQualifierName")

package com.app.payables.ui.settings

import android.widget.ImageView
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import com.app.payables.BuildConfig
import com.app.payables.PayablesApplication
import com.app.payables.data.CurrencyApiService
import com.app.payables.data.CurrencyFetchResult
import com.app.payables.theme.*
import com.app.payables.util.BrandSearchOutcome
import com.app.payables.util.LogoKitService
import com.app.payables.util.SettingsManager
import com.app.payables.widget.WidgetUtils
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit = {}
) {
    val dims = LocalAppDimensions.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val versionName = remember {
        try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (_: Exception) { "" }
    }
    val appIconDrawable = remember {
        try { context.packageManager.getApplicationIcon(context.packageName) } catch (_: Exception) { null }
    }
    val titleState = rememberCollapsingTitleState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    var showPrivacyDialog by remember { mutableStateOf(false) }

    if (showPrivacyDialog) {
        PrivacyPolicyDialog(onDismiss = { showPrivacyDialog = false })
    }

    var showApiDialog by remember { mutableStateOf(false) }
    if (showApiDialog) {
        ApiConfigDialog(onDismiss = { showApiDialog = false })
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AppCollapsingTopBar(
                title = "About",
                topBarAlpha = titleState.topBarAlpha,
                scrollBehavior = scrollBehavior,
                onBack = onBack,
            )
        }
    ) { paddingValues ->
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val contentPadding = PaddingValues(
            start = dims.spacing.md,
            end = dims.spacing.md,
            top = dims.spacing.default,
            bottom = bottomInset + dims.spacing.navBarContentBottomMargin
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
        ) {
            AppHeroTitle(
                text = "About Payables",
                state = titleState,
            )

            // App identity (no card background)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = dims.spacing.section + 30.dp)
            ) {
                if (appIconDrawable != null) {
                    @Suppress("COMPOSE_APPLIER_CALL_MISMATCH")
                    AndroidView(
                        factory = { ctx -> ImageView(ctx).apply { setImageDrawable(appIconDrawable) } },
                        update = { it.setImageDrawable(appIconDrawable) },
                        modifier = Modifier.size(dims.iconSizes.aboutHeroIcon)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(dims.iconSizes.aboutHeroIcon)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text("Payables", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("Version $versionName", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // App description (no section label)
            Text(
                text = "Payables helps you track and manage recurring payments so you never miss a due date. Customize widgets, set reminders, and stay on top of your subscriptions.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = dims.spacing.section + 8.dp)
            )

            Text(
                text = "Key features:",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = LocalAppDimensions.current.spacing.cardToHeader),
                fontWeight = FontWeight.Normal
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FeatureRow("Track upcoming and recurring payments")
                FeatureRow("Customizable home widgets")
                FeatureRow("Currency selection and search")
                FeatureRow("Light, Dark, and System themes")
                FeatureRow("Backup and restore your data")
            }
            Spacer(Modifier.height(dims.spacing.section + 20.dp))

            AppSectionHeader(text = "Developer & Privacy")
            Column {
                StackedInfoCard(
                    isFirst = true,
                    isLast = false,
                    content = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Developer", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                                Spacer(Modifier.height(4.dp))
                                Text("Jhay EL", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    onClick = {
                        uriHandler.openUri("https://github.com/Jhay-EL/Payables")
                    }
                )
                StackedInfoCard(
                    isFirst = false,
                    isLast = false,
                    content = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Privacy Policy", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                                Spacer(Modifier.height(4.dp))
                                Text("We respect your privacy. Tap to read our policy.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    Text(
                                        text = "View Summary",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable { showPrivacyDialog = true }
                                    )
                                    Text(
                                        text = "Full Policy ↗",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable { 
                                            uriHandler.openUri("https://github.com/Jhay-EL/Payables/blob/main/PRIVACY_POLICY.md")
                                        }
                                    )
                                }
                            }
                        }
                    },
                    onClick = null
                )
                StackedInfoCard(
                    isFirst = false,
                    isLast = true,
                    content = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.VpnKey, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("App API", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                                Spacer(Modifier.height(4.dp))
                                Text("Configure custom API keys for Logos and Currency.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    onClick = { showApiDialog = true }
                )
            }
        }
    }
}

@Composable
private fun PrivacyPolicyDialog(onDismiss: () -> Unit) {
    val effectiveDate = remember {
        java.text.SimpleDateFormat("MMMM dd, yyyy", java.util.Locale.getDefault()).format(java.util.Date())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Data Protection & Privacy") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "Effective Date: $effectiveDate\n\n" +
                            "At Payables, we are committed to protecting your privacy. This application is designed with a \"Privacy First\" approach, ensuring that your financial data remains solely in your control.\n\n" +
                            "1. Data Collection & Storage\n" +
                            "Payables does NOT collect, transmit, or store any of your personal data on external servers. All data, including your payment details, categories, and settings, is stored locally on your device using encrypted storage.\n\n" +
                            "2. No Third-Party Tracking\n" +
                            "We do not use any third-party analytics, tracking scripts, or advertising SDKs. Your usage patterns and financial data are never shared with advertisers or data brokers.\n\n" +
                            "3. Open Source Transparency\n" +
                            "Payables is an open-source project. This means the source code is publicly available for anyone to audit. You can verify exactly how your data is handled by visiting our GitHub repository.\n\n" +
                            "4. User Rights (GDPR)\n" +
                            "In alignment with GDPR principles, you have full control over your data:\n" +
                            "- Right to Access: You can view all your stored data within the app.\n" +
                            "- Right to Erasure: You can delete individual payments or wipe all app data via Android settings.\n" +
                            "- Right to Portability: You can export your data using the Backup feature (if available) to transfer it elsewhere.\n\n" +
                            "5. Internet Permissions\n" +
                            "The app requests internet access solely for fetching current currency exchange rates and ensuring functionality. No personal data is sent during these requests.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Close")
            }
        },
        icon = { Icon(Icons.Filled.Lock, contentDescription = null) }
    )
}

@Composable
private fun ApiConfigDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val coroutineScope = rememberCoroutineScope()
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember(app, context) { app?.settingsManager ?: SettingsManager(context) }

    val initialBrandfetchKey = remember { settingsManager.getCustomBrandfetchKey() }
    val initialFreecurrencyKey = remember { settingsManager.getCustomFreecurrencyKey() }

    var brandfetchKey by remember { mutableStateOf(initialBrandfetchKey) }
    var freecurrencyKey by remember { mutableStateOf(initialFreecurrencyKey) }
    var showBrandfetchKey by remember { mutableStateOf(false) }
    var showFreecurrencyKey by remember { mutableStateOf(false) }
    var brandfetchError by remember { mutableStateOf<String?>(null) }
    var freecurrencyError by remember { mutableStateOf<String?>(null) }
    var isValidating by remember { mutableStateOf(false) }

    val hasBuiltInBrandfetch = remember { LogoKitService.sanitizeApiKey(BuildConfig.BRANDFETCH_API_KEY).isNotEmpty() }
    val hasBuiltInFreecurrency = remember { CurrencyApiService.sanitizeApiKey(BuildConfig.FREECURRENCY_API_KEY).isNotEmpty() }

    AlertDialog(
        onDismissRequest = { if (!isValidating) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isValidating,
            dismissOnClickOutside = !isValidating
        ),
        title = { Text("App API Configuration") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "You can use your own API keys to bypass the shared default limits. Leave a field blank to use the built-in default.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                ApiKeyConfigSection(
                    title = "1. Brandfetch (Logos)",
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
                        hadSavedCustomKey = initialBrandfetchKey.isNotEmpty(),
                        hasBuiltInDefault = hasBuiltInBrandfetch
                    ),
                    statusColor = resolveApiKeyStatusColor(
                        currentKey = brandfetchKey,
                        hasBuiltInDefault = hasBuiltInBrandfetch
                    ),
                    hasBuiltInDefault = hasBuiltInBrandfetch,
                    enabled = !isValidating,
                    linkText = "Get a free key at brandfetch.com",
                    onLinkClick = { uriHandler.openUri("https://brandfetch.com/developers") }
                )

                HorizontalDivider()

                ApiKeyConfigSection(
                    title = "2. FreecurrencyAPI (Rates)",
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
                        hadSavedCustomKey = initialFreecurrencyKey.isNotEmpty(),
                        hasBuiltInDefault = hasBuiltInFreecurrency
                    ),
                    statusColor = resolveApiKeyStatusColor(
                        currentKey = freecurrencyKey,
                        hasBuiltInDefault = hasBuiltInFreecurrency
                    ),
                    hasBuiltInDefault = hasBuiltInFreecurrency,
                    enabled = !isValidating,
                    linkText = "Get a free key at freecurrencyapi.com",
                    onLinkClick = { uriHandler.openUri("https://app.freecurrencyapi.com/register") }
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isValidating,
                onClick = {
                    val cleanBrandfetch = LogoKitService.sanitizeApiKey(brandfetchKey)
                    val cleanFreecurrency = CurrencyApiService.sanitizeApiKey(freecurrencyKey)
                    brandfetchKey = cleanBrandfetch
                    freecurrencyKey = cleanFreecurrency
                    brandfetchError = null
                    freecurrencyError = null

                    isValidating = true
                    coroutineScope.launch {
                        val mainCurrency = settingsManager.getDefaultCurrency()
                        val (bfOutcome, fcOutcome) = coroutineScope {
                            val bfDeferred = if (cleanBrandfetch.isNotEmpty()) {
                                async { LogoKitService.validateApiKey(cleanBrandfetch) }
                            } else null

                            val fcDeferred = if (cleanFreecurrency.isNotEmpty()) {
                                async {
                                    app?.currencyExchangeRepository?.validateAndRefreshWithKey(
                                        apiKey = cleanFreecurrency,
                                        mainCurrency = mainCurrency
                                    ) ?: CurrencyApiService().let { tempService ->
                                        try {
                                            tempService.validateApiKey(cleanFreecurrency, mainCurrency)
                                        } finally {
                                            tempService.close()
                                        }
                                    }
                                }
                            } else null

                            bfDeferred?.await() to fcDeferred?.await()
                        }

                        val nextBrandfetchError = bfOutcome?.let(::mapBrandfetchValidationError)
                        val nextFreecurrencyError = fcOutcome?.let(::mapFreecurrencyValidationError)

                        if (nextBrandfetchError != null || nextFreecurrencyError != null) {
                            brandfetchError = nextBrandfetchError
                            freecurrencyError = nextFreecurrencyError
                            isValidating = false
                            return@launch
                        }

                        settingsManager.setCustomBrandfetchKey(cleanBrandfetch)
                        settingsManager.setCustomFreecurrencyKey(cleanFreecurrency)

                        if (cleanFreecurrency.isNotEmpty()) {
                            WidgetUtils.notifyAllWidgetsUpdated(context)
                            Toast.makeText(
                                context,
                                "API settings saved & rates updated",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else if (initialFreecurrencyKey.isNotEmpty()) {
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
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(context, "API settings saved", Toast.LENGTH_SHORT).show()
                        }

                        isValidating = false
                        onDismiss()
                    }
                }
            ) {
                if (isValidating) {
                    AppLoadingIndicator(modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Validating...")
                } else {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isValidating,
                shapes = ButtonDefaults.shapes(),
                onClick = onDismiss
            ) {
                Text("Cancel")
            }
        },
        icon = { Icon(Icons.Filled.VpnKey, contentDescription = null) }
    )
}

@Composable
private fun ApiKeyConfigSection(
    title: String,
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
    onLinkClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelSmall,
            color = statusColor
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
                keyboardType = KeyboardType.Password
            ),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (key.isNotEmpty()) {
                        IconButton(
                            onClick = { onKeyChange("") },
                            shapes = IconButtonDefaults.shapes(),
                            enabled = enabled
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear API key")
                        }
                    }
                    IconButton(
                        onClick = onToggleVisibility,
                        shapes = IconButtonDefaults.shapes(),
                        enabled = enabled
                    ) {
                        Icon(
                            imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (showKey) "Hide API key" else "Show API key"
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = linkText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clickable(enabled = enabled, onClick = onLinkClick)
                .padding(vertical = 4.dp)
        )
    }
}

private fun resolveApiKeyStatusText(
    currentKey: String,
    hadSavedCustomKey: Boolean,
    hasBuiltInDefault: Boolean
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
    hasBuiltInDefault: Boolean
): Color {
    return when {
        currentKey.isNotBlank() -> MaterialTheme.colorScheme.primary
        hasBuiltInDefault -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.error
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


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StackedInfoCard(
    isFirst: Boolean,
    isLast: Boolean,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) {
    if (onClick != null) {
        AppGroupedCard(
            onClick = onClick,
            isFirst = isFirst,
            isLast = isLast,
        ) {
            Row(modifier = Modifier.padding(LocalAppDimensions.current.spacing.card), verticalAlignment = Alignment.CenterVertically) {
                content()
            }
        }
    } else {
        AppGroupedStaticCard(
            isFirst = isFirst,
            isLast = isLast,
        ) {
            Row(modifier = Modifier.padding(LocalAppDimensions.current.spacing.card), verticalAlignment = Alignment.CenterVertically) {
                content()
            }
        }
    }
}

@Composable
private fun FeatureRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val bulletStyle = MaterialTheme.typography.bodyLarge.copy(
            fontSize = MaterialTheme.typography.bodyLarge.fontSize
        )
        Text("\u2022", style = bulletStyle, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(10.dp))
        Text(text = text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Normal)
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun AboutScreenPreview() {
    AppTheme {
        AboutScreen()
    }
}



