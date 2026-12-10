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
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.EmailAccountConfig
import com.app.payables.data.EmailAccountStore
import com.app.payables.data.EmailAuthMode
import com.app.payables.data.GmailTestResult
import com.app.payables.data.ImapConnectionResult
import com.app.payables.data.NanoAvailability
import com.app.payables.theme.*
import com.app.payables.util.SettingsManager
import com.app.payables.util.suppressNextAppLock
import kotlinx.coroutines.launch

@Composable
fun EmailScannerSettingsScreen(
    onBack: () -> Unit = {},
    onOpenAiEngine: () -> Unit = {},
    onOpenConnectAccount: () -> Unit = {},
    onStartScan: () -> Unit = {},
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val geminiNanoService = remember { app?.geminiNanoSubscriptionService }
    val imapClient = remember { app?.imapEmailScannerClient }
    val gmailClient = remember { app?.gmailOAuthScannerClient }
    val outlookClient = remember { app?.outlookOAuthScannerClient }
    val coroutineScope = rememberCoroutineScope()

    var isOnDeviceMode by remember { mutableStateOf(settingsManager.isOnDeviceAiEnabled()) }
    var isLocalModelMode by remember { mutableStateOf(settingsManager.isLocalModelAiEnabled()) }
    var activeEngineLabel by remember { mutableStateOf(settingsManager.getActiveAiEngineDisplayName()) }
    var localModelReady by remember { mutableStateOf(settingsManager.hasReadyLocalAiModel()) }
    var nanoReady by remember { mutableStateOf(value = false) }
    var scanWindowMonths by remember { mutableIntStateOf(settingsManager.getEmailScanWindowMonths()) }
    var accounts by remember { mutableStateOf(EmailAccountStore.loadAccounts(settingsManager)) }

    var testingAccountId by remember { mutableStateOf<String?>(null) }
    var accountStatusById by remember { mutableStateOf<Map<String, Pair<Boolean, String>>>(emptyMap()) }
    var accountPendingDelete by remember { mutableStateOf<EmailAccountConfig?>(null) }
    var pendingConsentAccountId by remember { mutableStateOf<String?>(null) }

    fun refreshStateFromPrefs() {
        accounts = EmailAccountStore.loadAccounts(settingsManager)
        isOnDeviceMode = settingsManager.isOnDeviceAiEnabled()
        isLocalModelMode = settingsManager.isLocalModelAiEnabled()
        activeEngineLabel = settingsManager.getActiveAiEngineDisplayName()
        localModelReady = settingsManager.hasReadyLocalAiModel()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        refreshStateFromPrefs()
        if (isOnDeviceMode && (geminiNanoService != null)) {
            nanoReady = geminiNanoService.checkAvailability() is NanoAvailability.Available
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshStateFromPrefs()
                if (isOnDeviceMode && (geminiNanoService != null)) {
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

    val isAiReady = when {
        isLocalModelMode -> localModelReady
        isOnDeviceMode -> nanoReady
        else -> false
    }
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
        targetId?.let { id ->
            accountStatusById += (id to (true to resources.getString(R.string.email_scan_permission_approved)))
        }
    }

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.email_scan_title),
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
                text = stringResource(R.string.email_scan_title),
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = stringResource(R.string.email_scan_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.lg),
            )

            // 1. Active AI Engine Summary Card (links to standalone AI Engine page)
            AppSectionHeader(text = stringResource(R.string.email_scan_section_ai_engine))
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
                            imageVector = when {
                                isLocalModelMode -> Icons.Filled.Memory
                                isOnDeviceMode -> Icons.Filled.PhoneAndroid
                                else -> Icons.Filled.Cloud
                            },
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
                                isAiReady -> stringResource(R.string.email_scan_engine_ready)
                                isLocalModelMode -> stringResource(R.string.email_scan_engine_local_model_not_ready)
                                isOnDeviceMode -> stringResource(R.string.email_scan_engine_nano_not_ready)
                                else -> stringResource(R.string.email_scan_engine_on_device_only)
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
                        contentDescription = stringResource(R.string.email_scan_configure_ai_engine_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.section))

            // 2. Connected Email Accounts Section
            AppSectionHeader(text = stringResource(R.string.email_scan_section_accounts))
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
                                text = stringResource(R.string.email_scan_add_account),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.email_scan_add_account_subtitle),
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
                                                        false to resources.getString(R.string.email_scan_gmail_unavailable)
                                                    } else {
                                                        when (val res = gmailClient.testConnection(account.email)) {
                                                            is GmailTestResult.Success ->
                                                                true to resources.getString(R.string.email_scan_connected_google, res.totalMessages)
                                                            is GmailTestResult.NeedsConsent -> {
                                                                pendingConsentAccountId = account.id
                                                                context.suppressNextAppLock()
                                                                gmailConsentLauncher.launch(res.intent)
                                                                false to resources.getString(R.string.email_scan_approve_gmail_permission)
                                                            }
                                                            is GmailTestResult.Failure ->
                                                                false to res.message
                                                        }
                                                    }
                                                }
                                                EmailAuthMode.MICROSOFT_OAUTH -> {
                                                    if (outlookClient == null) {
                                                        false to resources.getString(R.string.email_scan_outlook_unavailable)
                                                    } else {
                                                        when (val res = outlookClient.testConnection(account, settingsManager)) {
                                                            is ImapConnectionResult.Success ->
                                                                true to resources.getString(R.string.email_scan_connected_microsoft, res.inboxMessageCount)
                                                            is ImapConnectionResult.AuthenticationFailed ->
                                                                false to res.message
                                                            is ImapConnectionResult.ConnectionError ->
                                                                false to res.message
                                                        }
                                                    }
                                                }
                                                EmailAuthMode.IMAP_PASSWORD -> {
                                                    if (imapClient == null) {
                                                        false to resources.getString(R.string.email_scan_imap_unavailable)
                                                    } else {
                                                        when (val res = imapClient.testConnection(account)) {
                                                            is ImapConnectionResult.Success ->
                                                                true to resources.getString(R.string.email_scan_connected_imap, res.inboxMessageCount)
                                                            is ImapConnectionResult.AuthenticationFailed ->
                                                                false to res.message
                                                            is ImapConnectionResult.ConnectionError ->
                                                                false to res.message
                                                        }
                                                    }
                                                }
                                            }
                                            accountStatusById += (account.id to entry)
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
                                        Text(stringResource(R.string.email_scan_testing))
                                    } else {
                                        Text(stringResource(R.string.email_scan_test_connection))
                                    }
                                }

                                IconButton(
                                    onClick = { accountPendingDelete = account },
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = stringResource(R.string.email_scan_remove_account_cd, account.email),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }

                            statusEntry?.let { (ok, message) ->
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (ok) {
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
                            text = stringResource(R.string.email_scan_add_another_account),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.section))

            // 3. Scan Window Section
            AppSectionHeader(text = stringResource(R.string.email_scan_section_scan_range))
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
                        text = stringResource(R.string.email_scan_range_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        listOf(
                            3 to R.string.email_scan_range_3_months,
                            6 to R.string.email_scan_range_6_months,
                            12 to R.string.email_scan_range_12_months,
                        ).forEach { (months, labelRes) ->
                            FilterChip(
                                selected = scanWindowMonths == months,
                                onClick = {
                                    scanWindowMonths = months
                                    settingsManager.setEmailScanWindowMonths(months)
                                },
                                label = { Text(stringResource(labelRes)) },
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
                            text = stringResource(R.string.email_scan_privacy_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(
                                if (isLocalModelMode) {
                                    R.string.email_scan_privacy_local_model
                                } else {
                                    R.string.email_scan_privacy_on_device
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.lg))

            // 5. Primary Scan CTA (100% On-Device AI only)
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
                Text(stringResource(R.string.email_scan_start_button))
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }

            if (!isAiReady || !hasEnabledAccount) {
                Text(
                    text = stringResource(
                        when {
                            !isOnDeviceMode && !isLocalModelMode -> R.string.email_scan_hint_on_device_only
                            !isAiReady -> R.string.email_scan_hint_configure_ai
                            else -> R.string.email_scan_hint_add_account
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = spacing.xs),
                )
            }

            Spacer(modifier = Modifier.height(spacing.md))

            Text(
                text = stringResource(R.string.email_scan_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(horizontal = spacing.xs),
            )

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }

    accountPendingDelete?.let { target ->
        AppAlertDialog(
            onDismissRequest = { accountPendingDelete = null },
            title = { Text(stringResource(R.string.email_scan_remove_dialog_title)) },
            text = { Text(stringResource(R.string.email_scan_remove_dialog_message, target.email)) },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        persistAccounts(accounts.filterNot { (id) -> id == target.id })
                        accountStatusById -= target.id
                        accountPendingDelete = null
                    },
                    shapes = ButtonDefaults.shapes(),
                    tintColor = MaterialTheme.colorScheme.errorContainer,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.email_scan_remove_confirm))
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = { accountPendingDelete = null },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.email_scan_cancel))
                }
            },
        )
    }
}
