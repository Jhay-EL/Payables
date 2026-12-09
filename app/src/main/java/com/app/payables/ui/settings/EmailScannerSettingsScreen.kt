@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.payables.PayablesApplication
import com.app.payables.data.EmailAccountConfig
import com.app.payables.data.EmailAccountStore
import com.app.payables.data.EmailAuthMode
import com.app.payables.data.GeminiResult
import com.app.payables.data.GmailTestResult
import com.app.payables.data.ImapConnectionResult
import com.app.payables.theme.*
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmailScannerSettingsScreen(
    onBack: () -> Unit = {},
    onOpenConnectAccount: () -> Unit = {},
    onStartScan: () -> Unit = {},
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val geminiService = remember { app?.geminiSubscriptionService }
    val imapClient = remember { app?.imapEmailScannerClient }
    val gmailClient = remember { app?.gmailOAuthScannerClient }
    val outlookClient = remember { app?.outlookOAuthScannerClient }
    val coroutineScope = rememberCoroutineScope()

    var geminiApiKey by remember { mutableStateOf(settingsManager.getGeminiApiKey()) }
    var showApiKey by remember { mutableStateOf(false) }
    var selectedModel by remember { mutableStateOf(settingsManager.getGeminiModel()) }
    var scanWindowMonths by remember { mutableIntStateOf(settingsManager.getEmailScanWindowMonths()) }
    var accounts by remember { mutableStateOf(EmailAccountStore.loadAccounts(settingsManager)) }

    var isTestingKey by remember { mutableStateOf(false) }
    var keyStatusMessage by remember { mutableStateOf<String?>(null) }
    var keyStatusSuccess by remember { mutableStateOf<Boolean?>(null) }

    var testingAccountId by remember { mutableStateOf<String?>(null) }
    var accountStatusById by remember { mutableStateOf<Map<String, Pair<Boolean, String>>>(emptyMap()) }

    var accountPendingDelete by remember { mutableStateOf<EmailAccountConfig?>(null) }
    var pendingConsentAccountId by remember { mutableStateOf<String?>(null) }

    // Refresh connected accounts whenever this screen becomes active or resumes
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        accounts = EmailAccountStore.loadAccounts(settingsManager)
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accounts = EmailAccountStore.loadAccounts(settingsManager)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    val hasKey = geminiApiKey.trim().isNotEmpty()
    val hasEnabledAccount = accounts.any { it.enabled }

    fun persistAccounts(updated: List<EmailAccountConfig>) {
        accounts = updated
        EmailAccountStore.saveAccounts(settingsManager, updated)
    }

    // Consent launcher if Gmail token requires user re-approval
    val gmailConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        val targetId = pendingConsentAccountId
        pendingConsentAccountId = null
        if (targetId != null) {
            accountStatusById = accountStatusById + (targetId to (true to "Permission approved. Tap Test Connection to verify."))
        }
    }

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = "AI Email Scanner",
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
                text = "AI Email Scanner",
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = "Connect your own Gemini API key and email accounts to automatically detect recurring subscriptions and bills.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.lg),
            )

            // 1. Gemini API Section
            AppSectionHeader(text = "Gemini API Key")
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
                    OutlinedTextField(
                        value = geminiApiKey,
                        onValueChange = { newValue ->
                            geminiApiKey = newValue
                            settingsManager.setGeminiApiKey(newValue)
                            keyStatusMessage = null
                            keyStatusSuccess = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Gemini API Key") },
                        placeholder = { Text("AIza...") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Key,
                                contentDescription = null,
                                modifier = Modifier.size(iconSizes.sm),
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { showApiKey = !showApiKey },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showApiKey) "Hide API key" else "Show API key",
                                )
                            }
                        },
                        visualTransformation = if (showApiKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                    )

                    // Model selector chips
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        Text(
                            text = "Gemini Model",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            FilterChip(
                                selected = selectedModel == SettingsManager.DEFAULT_GEMINI_MODEL,
                                onClick = {
                                    selectedModel = SettingsManager.DEFAULT_GEMINI_MODEL
                                    settingsManager.setGeminiModel(selectedModel)
                                },
                                label = { Text("4 Hydrogen") },
                            )
                            FilterChip(
                                selected = selectedModel == SettingsManager.GEMINI_MODEL_FLASH_LITE,
                                onClick = {
                                    selectedModel = SettingsManager.GEMINI_MODEL_FLASH_LITE
                                    settingsManager.setGeminiModel(selectedModel)
                                },
                                label = { Text("3.5 Flash-Lite") },
                            )
                        }
                    }

                    // Test key + Get key row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppTextButton(
                            onClick = {
                                runCatching {
                                    val intent = Intent(
                                        Intent.ACTION_VIEW,
                                        "https://aistudio.google.com/apikey".toUri(),
                                    )
                                    context.startActivity(intent)
                                }
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Get API Key")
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

            Spacer(modifier = Modifier.height(spacing.section))

            // 2. Connected Email Accounts Section
            AppSectionHeader(text = "Email Accounts")
            if (accounts.isEmpty()) {
                AppGroupedCard(
                    onClick = onOpenConnectAccount,
                    isFirst = true,
                    isLast = true,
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
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(iconSizes.sm),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Add Email Account",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Gmail, Outlook, or Custom IMAP",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                accounts.forEachIndexed { index, account ->
                    val statusEntry = accountStatusById[account.id]
                    val isTestingThis = testingAccountId == account.id
                    AppGroupedCard(
                        onClick = {},
                        enabled = false,
                        isFirst = index == 0,
                        isLast = false,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(spacing.card),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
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
                                    Text(
                                        text = account.provider.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${account.email} · ${account.authBadge}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Switch(
                                    checked = account.enabled,
                                    onCheckedChange = { checked ->
                                        persistAccounts(
                                            accounts.map {
                                                if (it.id == account.id) it.copy(enabled = checked) else it
                                            },
                                        )
                                    },
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AppTextButton(
                                    onClick = {
                                        testingAccountId = account.id
                                        coroutineScope.launch {
                                            val entry: Pair<Boolean, String> = when (account.authMode) {
                                                EmailAuthMode.GOOGLE_OAUTH -> {
                                                    if (gmailClient == null) {
                                                        false to "Gmail client unavailable."
                                                    } else {
                                                        when (val res = gmailClient.testConnection(account.email)) {
                                                            is GmailTestResult.Success ->
                                                                true to "Connected via Google (${res.totalMessages} messages)"
                                                            is GmailTestResult.NeedsConsent -> {
                                                                pendingConsentAccountId = account.id
                                                                gmailConsentLauncher.launch(res.intent)
                                                                false to "Please approve Gmail read-only permission…"
                                                            }
                                                            is GmailTestResult.Failure ->
                                                                false to res.message
                                                        }
                                                    }
                                                }
                                                EmailAuthMode.MICROSOFT_OAUTH -> {
                                                    if (outlookClient == null) {
                                                        false to "Outlook client unavailable."
                                                    } else {
                                                        when (val res = outlookClient.testConnection(account, settingsManager)) {
                                                            is ImapConnectionResult.Success ->
                                                                true to "Connected via Microsoft (${res.inboxMessageCount} messages in Inbox)"
                                                            is ImapConnectionResult.AuthenticationFailed ->
                                                                false to res.message
                                                            is ImapConnectionResult.ConnectionError ->
                                                                false to res.message
                                                        }
                                                    }
                                                }
                                                EmailAuthMode.IMAP_PASSWORD -> {
                                                    if (imapClient == null) {
                                                        false to "IMAP client unavailable."
                                                    } else {
                                                        when (val res = imapClient.testConnection(account)) {
                                                            is ImapConnectionResult.Success ->
                                                                true to "Connected (${res.inboxMessageCount} messages in Inbox)"
                                                            is ImapConnectionResult.AuthenticationFailed ->
                                                                false to res.message
                                                            is ImapConnectionResult.ConnectionError ->
                                                                false to res.message
                                                        }
                                                    }
                                                }
                                            }
                                            accountStatusById = accountStatusById + (account.id to entry)
                                            testingAccountId = null
                                        }
                                    },
                                    enabled = !isTestingThis,
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    if (isTestingThis) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Testing…")
                                    } else {
                                        Text("Test Connection")
                                    }
                                }

                                IconButton(
                                    onClick = { accountPendingDelete = account },
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Remove ${account.email}",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }

                            if (statusEntry != null) {
                                Text(
                                    text = statusEntry.second,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (statusEntry.first) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                )
                            }
                        }
                    }
                }

                // Add another account row
                AppGroupedCard(
                    onClick = onOpenConnectAccount,
                    isFirst = false,
                    isLast = true,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.card),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Add another email account",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.section))

            // 3. Scan Window Section
            AppSectionHeader(text = "Scan Range")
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
                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    Text(
                        text = "How far back to search for receipts & renewals",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        listOf(3 to "3 Months", 6 to "6 Months", 12 to "12 Months").forEach { (months, label) ->
                            FilterChip(
                                selected = scanWindowMonths == months,
                                onClick = {
                                    scanWindowMonths = months
                                    settingsManager.setEmailScanWindowMonths(months)
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.section))

            // 4. Privacy Disclosure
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
                            text = "Private & On-Device",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Your Gemini API key and email credentials are encrypted locally on this device. Only matched billing snippets (with card numbers, IBANs, and OTP codes redacted) are sent directly to Gemini using your own key. Nothing is added without your approval.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.lg))

            // 5. Primary Scan CTA
            AppButton(
                onClick = onStartScan,
                enabled = hasKey && hasEnabledAccount,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Scan Emails for Subscriptions")
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }

            if (!hasKey || !hasEnabledAccount) {
                Text(
                    text = when {
                        !hasKey -> "Add your Gemini API key above to enable scanning."
                        else -> "Add and enable at least one email account to start scanning."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = spacing.xs),
                )
            }

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }

    accountPendingDelete?.let { target ->
        AppAlertDialog(
            onDismissRequest = { accountPendingDelete = null },
            title = { Text("Remove Email Account") },
            text = { Text("Remove ${target.email} from AI Email Scanner? Your imported payables will not be deleted.") },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        persistAccounts(accounts.filterNot { it.id == target.id })
                        accountStatusById = accountStatusById - target.id
                        accountPendingDelete = null
                    },
                    shapes = ButtonDefaults.shapes(),
                    tintColor = MaterialTheme.colorScheme.errorContainer,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = { accountPendingDelete = null },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}
