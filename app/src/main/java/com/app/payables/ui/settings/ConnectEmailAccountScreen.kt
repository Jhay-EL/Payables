@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.EmailAccountConfig
import com.app.payables.data.EmailAccountStore
import com.app.payables.data.EmailAuthMode
import com.app.payables.data.EmailProvider
import com.app.payables.data.GmailSignInResult
import com.app.payables.data.ImapConnectionResult
import com.app.payables.data.OutlookSignInResult
import com.app.payables.theme.*
import com.app.payables.util.SettingsManager
import com.app.payables.util.suppressNextAppLock
import kotlinx.coroutines.launch

@Composable
fun ConnectEmailAccountScreen(
    onBack: () -> Unit = {},
    onAccountConnected: () -> Unit = onBack,
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val gmailClient = remember { app?.gmailOAuthScannerClient }
    val outlookClient = remember { app?.outlookOAuthScannerClient }
    val imapClient = remember { app?.imapEmailScannerClient }
    val coroutineScope = rememberCoroutineScope()

    val defaultOutlookClientId = remember(outlookClient) { outlookClient?.defaultClientId().orEmpty() }

    var selectedProvider by remember { mutableStateOf(EmailProvider.GMAIL) }
    var useManualImap by remember { mutableStateOf(value = false) }
    var outlookClientId by remember { mutableStateOf(defaultOutlookClientId) }

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(value = false) }
    var customHost by remember { mutableStateOf(EmailProvider.GMAIL.defaultHost) }
    var customPort by remember { mutableStateOf(EmailProvider.GMAIL.defaultPort.toString()) }

    var isConnecting by remember { mutableStateOf(value = false) }
    var isTestingImap by remember { mutableStateOf(value = false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusSuccess by remember { mutableStateOf<Boolean?>(null) }
    var showGmailConsentDialog by remember { mutableStateOf(value = false) }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    fun saveAndFinish(newAccount: EmailAccountConfig) {
        val existingAccounts = EmailAccountStore.loadAccounts(settingsManager)
        val existingIdx = existingAccounts.indexOfFirst { (_, existingProvider, existingEmail) ->
            (existingEmail.equals(newAccount.email, ignoreCase = true)) && (existingProvider == newAccount.provider)
        }
        val updated = if (existingIdx >= 0) {
            existingAccounts.mapIndexed { idx, existing ->
                if (idx == existingIdx) newAccount.copy(id = existing.id, enabled = true) else existing
            }
        } else {
            existingAccounts + newAccount
        }
        EmailAccountStore.saveAccounts(settingsManager, updated)
        onAccountConnected()
    }

    // Official Google Sign-In launcher for Gmail read-only OAuth
    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (gmailClient == null) {
            isConnecting = false
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            when (val signIn = gmailClient.handleSignInResult(result.data)) {
                is GmailSignInResult.Success -> {
                    isConnecting = false
                    statusMessage = null
                    saveAndFinish(
                        EmailAccountConfig(
                            provider = EmailProvider.GMAIL,
                            email = signIn.email,
                            authMode = EmailAuthMode.GOOGLE_OAUTH,
                        ),
                    )
                }
                is GmailSignInResult.Failure -> {
                    isConnecting = false
                    statusSuccess = false
                    statusMessage = signIn.message
                }
            }
        }
    }

    fun launchGoogleOAuthPicker() {
        val client = gmailClient ?: return
        isConnecting = true
        statusMessage = null
        coroutineScope.launch {
            val intent = client.prepareAccountPickerIntent()
            context.suppressNextAppLock()
            googleSignInLauncher.launch(intent)
        }
    }

    // Listen for Microsoft OAuth PKCE redirect (com.app.payables://oauth/outlook)
    LaunchedEffect(outlookClient) {
        outlookClient?.redirectUris?.collect { uri ->
            when (val signIn = outlookClient.completeAuthorization(uri)) {
                is OutlookSignInResult.Success -> {
                    isConnecting = false
                    statusMessage = null
                    saveAndFinish(signIn.account)
                }
                is OutlookSignInResult.Failure -> {
                    isConnecting = false
                    statusSuccess = false
                    statusMessage = signIn.message
                }
            }
        }
    }

    if (showGmailConsentDialog) {
        ProminentDisclosureDialog(
            titleRes = R.string.gmail_oauth_consent_title,
            bodyRes = R.string.gmail_oauth_consent_body,
            agreeRes = R.string.gmail_oauth_consent_agree,
            cancelRes = R.string.gmail_oauth_consent_cancel,
            icon = Icons.Filled.Security,
            onAgree = {
                settingsManager.setGmailOAuthDisclosureConsent(true)
                showGmailConsentDialog = false
                launchGoogleOAuthPicker()
            },
            onDismiss = { showGmailConsentDialog = false },
        )
    }

    val supportsDirectOAuth = selectedProvider == EmailProvider.GMAIL ||
        selectedProvider == EmailProvider.OUTLOOK
    val showImapForm = !supportsDirectOAuth || useManualImap
    val canSaveImap = email.trim().contains("@") &&
        password.isNotBlank() &&
        ((selectedProvider != EmailProvider.CUSTOM_IMAP) || customHost.trim().isNotEmpty())

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.connect_email_title),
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
                text = stringResource(R.string.connect_email_title),
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = stringResource(R.string.connect_email_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.lg),
            )

            // 1. Provider Selection Section
            AppSectionHeader(text = stringResource(R.string.connect_email_section_provider))
            val providers = EmailProvider.entries
            providers.forEachIndexed { index, provider ->
                val isSelected = selectedProvider == provider
                val subtitle = when (provider) {
                    EmailProvider.GMAIL -> stringResource(R.string.connect_email_provider_gmail_subtitle)
                    EmailProvider.OUTLOOK -> stringResource(R.string.connect_email_provider_outlook_subtitle)
                    EmailProvider.CUSTOM_IMAP -> stringResource(R.string.connect_email_provider_imap_subtitle)
                }

                AppGroupedCard(
                    onClick = {
                        selectedProvider = provider
                        useManualImap = false
                        customHost = provider.defaultHost
                        customPort = provider.defaultPort.toString()
                        statusMessage = null
                        statusSuccess = null
                    },
                    selected = isSelected,
                    isFirst = index == 0,
                    isLast = index == providers.lastIndex,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.card),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        AppIconBadge(
                            backgroundColor = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Email,
                                contentDescription = null,
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(iconSizes.sm),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            AppHoldMarqueeText(
                                text = provider.displayName,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            AppHoldMarqueeText(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = if (isSelected) {
                                Icons.Filled.CheckCircle
                            } else {
                                Icons.Filled.RadioButtonUnchecked
                            },
                            contentDescription = if (isSelected) stringResource(R.string.connect_email_selected_cd) else null,
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.section))

            // 2. Provider Setup & Authentication Section
            AppSectionHeader(
                text = stringResource(
                    if (showImapForm) R.string.connect_email_section_imap else R.string.connect_email_section_direct_signin,
                ),
            )

            AnimatedContent(
                targetState = Pair(selectedProvider, showImapForm),
                transitionSpec = { AppTransitions.contentFade() },
                label = "connectEmailProviderSetup",
            ) { (provider, manualImap) ->
                Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                    if (!manualImap && provider == EmailProvider.GMAIL) {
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
                                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Security,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = stringResource(R.string.connect_email_google_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }

                                Text(
                                    text = stringResource(R.string.connect_email_google_bullets),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                AppButton(
                                    onClick = {
                                        if (gmailClient == null) {
                                            statusSuccess = false
                                            statusMessage = resources.getString(R.string.connect_email_google_unavailable)
                                            return@AppButton
                                        }
                                        if (!settingsManager.hasGmailOAuthDisclosureConsent()) {
                                            showGmailConsentDialog = true
                                        } else {
                                            launchGoogleOAuthPicker()
                                        }
                                    },
                                    enabled = !isConnecting,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (isConnecting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.connect_email_opening_google))
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Email,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.connect_email_continue_google))
                                    }
                                }

                                AppTextButton(
                                    onClick = {
                                        useManualImap = true
                                        statusMessage = null
                                    },
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.align(Alignment.End),
                                ) {
                                    Text(stringResource(R.string.connect_email_use_app_password))
                                }
                            }
                        }
                    } else if (!manualImap && (provider == EmailProvider.OUTLOOK)) {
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
                                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Security,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = stringResource(R.string.connect_email_microsoft_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }

                                Text(
                                    text = stringResource(R.string.connect_email_microsoft_bullets),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                if (defaultOutlookClientId.isBlank()) {
                                    OutlinedTextField(
                                        value = outlookClientId,
                                        onValueChange = { outlookClientId = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        label = { Text(stringResource(R.string.connect_email_ms_client_id_label)) },
                                        placeholder = { Text(stringResource(R.string.connect_email_ms_client_id_placeholder)) },
                                        supportingText = {
                                            Text(stringResource(R.string.connect_email_ms_client_id_support))
                                        },
                                    )
                                    AppTextButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(
                                                        Intent.ACTION_VIEW,
                                                        "https://portal.azure.com/#view/Microsoft_AAD_RegisteredApps/ApplicationsListBlade".toUri(),
                                                    ),
                                                )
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
                                        Text(stringResource(R.string.connect_email_open_azure))
                                    }
                                }

                                AppButton(
                                    onClick = {
                                        val intent = outlookClient?.buildAuthorizationIntent(outlookClientId)
                                        if (intent != null) {
                                            isConnecting = true
                                            statusMessage = null
                                            context.suppressNextAppLock()
                                            runCatching { context.startActivity(intent) }
                                                .onFailure {
                                                    isConnecting = false
                                                    statusSuccess = false
                                                    statusMessage = resources.getString(R.string.connect_email_ms_browser_error)
                                                }
                                        } else {
                                            statusSuccess = false
                                            statusMessage = resources.getString(R.string.connect_email_ms_unavailable)
                                        }
                                    },
                                    enabled = outlookClientId.trim().isNotEmpty() && !isConnecting,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.connect_email_continue_microsoft))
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
                                if (supportsDirectOAuth) {
                                    AppTextButton(
                                        onClick = {
                                            useManualImap = false
                                            statusMessage = null
                                        },
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        Text(stringResource(R.string.connect_email_switch_to_oauth))
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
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
                                            text = stringResource(R.string.connect_email_how_to_connect, provider.displayName),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = provider.setupHint,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = email,
                                    onValueChange = {
                                        email = it
                                        statusMessage = null
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.connect_email_address_label)) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                )

                                OutlinedTextField(
                                    value = password,
                                    onValueChange = {
                                        password = it
                                        statusMessage = null
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.connect_email_app_password_label)) },
                                    visualTransformation = if (showPassword) {
                                        VisualTransformation.None
                                    } else {
                                        PasswordVisualTransformation()
                                    },
                                    trailingIcon = {
                                        IconButton(
                                            onClick = { showPassword = !showPassword },
                                            shapes = IconButtonDefaults.shapes(),
                                        ) {
                                            Icon(
                                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = stringResource(
                                                    if (showPassword) R.string.connect_email_hide_password_cd else R.string.connect_email_show_password_cd,
                                                ),
                                            )
                                        }
                                    },
                                )

                                if (provider == EmailProvider.CUSTOM_IMAP) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                    ) {
                                        OutlinedTextField(
                                            value = customHost,
                                            onValueChange = { customHost = it },
                                            modifier = Modifier.weight(2f),
                                            singleLine = true,
                                            label = { Text(stringResource(R.string.connect_email_imap_host_label)) },
                                            placeholder = { Text("imap.example.com") },
                                        )
                                        OutlinedTextField(
                                            value = customPort,
                                            onValueChange = { customPort = it.filter(Char::isDigit).take(5) },
                                            modifier = Modifier.weight(1f),
                                            singleLine = true,
                                            label = { Text(stringResource(R.string.connect_email_imap_port_label)) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AppTextButton(
                                        onClick = {
                                            if (imapClient == null) return@AppTextButton
                                            isTestingImap = true
                                            statusMessage = null
                                            val port = customPort.toIntOrNull()?.takeIf { it in 1..65535 }
                                                ?: provider.defaultPort
                                            val candidate = EmailAccountConfig(
                                                provider = provider,
                                                email = email.trim(),
                                                password = password,
                                                authMode = EmailAuthMode.IMAP_PASSWORD,
                                                imapHost = customHost.trim().ifEmpty { provider.defaultHost },
                                                imapPort = port,
                                            )
                                            coroutineScope.launch {
                                                when (val res = imapClient.testConnection(candidate)) {
                                                    is ImapConnectionResult.Success -> {
                                                        statusSuccess = true
                                                        statusMessage = resources.getString(R.string.connect_email_connection_verified, res.inboxMessageCount)
                                                    }
                                                    is ImapConnectionResult.AuthenticationFailed -> {
                                                        statusSuccess = false
                                                        statusMessage = res.message
                                                    }
                                                    is ImapConnectionResult.ConnectionError -> {
                                                        statusSuccess = false
                                                        statusMessage = res.message
                                                    }
                                                }
                                                isTestingImap = false
                                            }
                                        },
                                        enabled = canSaveImap && !isTestingImap,
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        if (isTestingImap) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp,
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(stringResource(R.string.connect_email_testing))
                                        } else {
                                            Text(stringResource(R.string.connect_email_test_connection))
                                        }
                                    }

                                    AppButton(
                                        onClick = {
                                            val port = customPort.toIntOrNull()?.takeIf { it in 1..65535 }
                                                ?: provider.defaultPort
                                            saveAndFinish(
                                                EmailAccountConfig(
                                                    provider = provider,
                                                    email = email.trim(),
                                                    password = password,
                                                    authMode = EmailAuthMode.IMAP_PASSWORD,
                                                    imapHost = customHost.trim().ifEmpty { provider.defaultHost },
                                                    imapPort = port,
                                                ),
                                            )
                                        },
                                        enabled = canSaveImap && !isTestingImap,
                                    ) {
                                        Text(stringResource(R.string.connect_email_connect_account))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Status / error feedback banner
            AnimatedVisibility(visible = !statusMessage.isNullOrBlank()) {
                val isOk = statusSuccess == true
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = spacing.md),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isOk) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                        },
                    ),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.card),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (isOk) Icons.Filled.CheckCircle else Icons.Filled.Error,
                            contentDescription = null,
                            tint = if (isOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = statusMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isOk) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }
}
