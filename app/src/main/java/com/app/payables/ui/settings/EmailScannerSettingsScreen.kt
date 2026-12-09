@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.payables.PayablesApplication
import com.app.payables.data.EmailAccountConfig
import com.app.payables.data.EmailAccountStore
import com.app.payables.data.EmailAuthMode
import com.app.payables.data.GmailTestResult
import com.app.payables.data.ImapConnectionResult
import com.app.payables.data.NanoAvailability
import com.app.payables.theme.*
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmailScannerSettingsScreen(
    onBack: () -> Unit = {},
    onOpenAiEngine: () -> Unit = {},
    onOpenConnectAccount: () -> Unit = {},
    onStartScan: () -> Unit = {},
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val geminiNanoService = remember { app?.geminiNanoSubscriptionService }
    val imapClient = remember { app?.imapEmailScannerClient }
    val gmailClient = remember { app?.gmailOAuthScannerClient }
    val outlookClient = remember { app?.outlookOAuthScannerClient }
    val coroutineScope = rememberCoroutineScope()

    var isOnDeviceMode by remember { mutableStateOf(settingsManager.isOnDeviceAiEnabled()) }
    var activeEngineLabel by remember { mutableStateOf(settingsManager.getActiveAiEngineDisplayName()) }
    var hasApiKey by remember { mutableStateOf(settingsManager.hasGeminiApiKey()) }
    var nanoReady by remember { mutableStateOf(false) }
    var scanWindowMonths by remember { mutableIntStateOf(settingsManager.getEmailScanWindowMonths()) }
    var accounts by remember { mutableStateOf(EmailAccountStore.loadAccounts(settingsManager)) }

    var testingAccountId by remember { mutableStateOf<String?>(null) }
    var accountStatusById by remember { mutableStateOf<Map<String, Pair<Boolean, String>>>(emptyMap()) }
    var accountPendingDelete by remember { mutableStateOf<EmailAccountConfig?>(null) }
    var pendingConsentAccountId by remember { mutableStateOf<String?>(null) }

    fun refreshStateFromPrefs() {
        accounts = EmailAccountStore.loadAccounts(settingsManager)
        isOnDeviceMode = settingsManager.isOnDeviceAiEnabled()
        activeEngineLabel = settingsManager.getActiveAiEngineDisplayName()
        hasApiKey = settingsManager.hasGeminiApiKey()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        refreshStateFromPrefs()
        if (isOnDeviceMode && geminiNanoService != null) {
            nanoReady = geminiNanoService.checkAvailability() is NanoAvailability.Available
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshStateFromPrefs()
                if (isOnDeviceMode && geminiNanoService != null) {
                    coroutineScope.launch {
                        nanoReady = geminiNanoService.checkAvailability() is NanoAvailability.Available
                    }
                }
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

    val isAiReady = if (isOnDeviceMode) nanoReady else hasApiKey
    val hasEnabledAccount = accounts.any { it.enabled }

    fun persistAccounts(updated: List<EmailAccountConfig>) {
        accounts = updated
        EmailAccountStore.saveAccounts(settingsManager, updated)
    }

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
                text = "Connect your email accounts to scan receipts and renewals using your configured AI Engine.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.lg),
            )

            // 1. Active AI Engine Summary Card (links to standalone AI Engine page)
            AppSectionHeader(text = "AI Engine")
            AppGroupedCard(
                onClick = onOpenAiEngine,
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
                    AppIconBadge(
                        backgroundColor = if (isAiReady) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                    ) {
                        Icon(
                            imageVector = if (isOnDeviceMode) Icons.Filled.PhoneAndroid else Icons.Filled.Cloud,
                            contentDescription = null,
                            tint = if (isAiReady) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            },
                            modifier = Modifier.size(iconSizes.sm),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        AppHoldMarqueeText(
                            text = activeEngineLabel,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = when {
                                isAiReady -> "Ready · Tap to switch engine or model"
                                isOnDeviceMode -> "Gemini Nano not ready · Tap to configure"
                                else -> "API key not set · Tap to add key or switch to Nano"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isAiReady) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = "Configure AI Engine",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                                    AppHoldMarqueeText(
                                        text = account.provider.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    AppHoldMarqueeText(
                                        text = "${account.email} · ${account.authBadge}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            text = if (isOnDeviceMode) {
                                "Your email credentials are encrypted locally on this device. With On-Device Gemini Nano enabled, matched billing snippets are analyzed 100% locally via Android AICore. Nothing is added without your approval."
                            } else {
                                "Your email credentials and API key are encrypted locally on this device. Only matched billing snippets (with card numbers, IBANs, and OTP codes redacted) are sent to Gemini using your own key. Nothing is added without your approval."
                            },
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
                enabled = isAiReady && hasEnabledAccount,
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

            if (!isAiReady || !hasEnabledAccount) {
                Text(
                    text = when {
                        !isAiReady -> "Configure your AI Engine above to enable scanning."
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
