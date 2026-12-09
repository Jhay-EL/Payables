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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.app.payables.PayablesApplication
import com.app.payables.data.EmailAccountConfig
import com.app.payables.data.EmailAccountStore
import com.app.payables.data.EmailAuthMode
import com.app.payables.data.EmailProvider
import com.app.payables.data.GmailSignInResult
import com.app.payables.data.ImapConnectionResult
import com.app.payables.data.OutlookSignInResult
import com.app.payables.theme.*
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectEmailAccountScreen(
    onBack: () -> Unit = {},
    onAccountConnected: () -> Unit = onBack,
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val gmailClient = remember { app?.gmailOAuthScannerClient }
    val outlookClient = remember { app?.outlookOAuthScannerClient }
    val imapClient = remember { app?.imapEmailScannerClient }
    val coroutineScope = rememberCoroutineScope()

    val defaultOutlookClientId = remember(outlookClient) { outlookClient?.defaultClientId().orEmpty() }

    var selectedProvider by remember { mutableStateOf(EmailProvider.GMAIL) }
    var useManualImap by remember { mutableStateOf(false) }
    var outlookClientId by remember { mutableStateOf(defaultOutlookClientId) }

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var customHost by remember { mutableStateOf(EmailProvider.GMAIL.defaultHost) }
    var customPort by remember { mutableStateOf(EmailProvider.GMAIL.defaultPort.toString()) }

    var isConnecting by remember { mutableStateOf(false) }
    var isTestingImap by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusSuccess by remember { mutableStateOf<Boolean?>(null) }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    fun saveAndFinish(newAccount: EmailAccountConfig) {
        val existingAccounts = EmailAccountStore.loadAccounts(settingsManager)
        val existingIdx = existingAccounts.indexOfFirst {
            it.email.equals(newAccount.email, ignoreCase = true) && it.provider == newAccount.provider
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

    val supportsDirectOAuth = selectedProvider == EmailProvider.GMAIL ||
        selectedProvider == EmailProvider.OUTLOOK
    val showImapForm = !supportsDirectOAuth || useManualImap
    val canSaveImap = email.trim().contains("@") &&
        password.isNotBlank() &&
        (selectedProvider != EmailProvider.CUSTOM_IMAP || customHost.trim().isNotEmpty())

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = "Connect Email",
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
                text = "Connect Email",
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = "Choose your email provider to sign in and approve read-only access for detecting subscriptions and bills.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.lg),
            )

            // 1. Provider Selection Section
            AppSectionHeader(text = "Choose Provider")
            val providers = EmailProvider.entries
            providers.forEachIndexed { index, provider ->
                val isSelected = selectedProvider == provider
                val subtitle = when (provider) {
                    EmailProvider.GMAIL -> "Direct Google Sign-In · Read-only Gmail access"
                    EmailProvider.OUTLOOK -> "Direct Microsoft Sign-In · Outlook & Hotmail"
                    EmailProvider.CUSTOM_IMAP -> "Yahoo, iCloud, or any custom IMAP SSL server"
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
                            Text(
                                text = provider.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = if (isSelected) {
                                Icons.Filled.CheckCircle
                            } else {
                                Icons.Filled.RadioButtonUnchecked
                            },
                            contentDescription = if (isSelected) "Selected" else null,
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
            AppSectionHeader(text = if (showImapForm) "IMAP Credentials" else "Direct Sign-In")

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
                                        text = "Official Google Account Sign-In",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }

                                Text(
                                    text = "• Opens Google's official sign-in & consent screen.\n" +
                                        "• Requests read-only Gmail access (gmail.readonly) — Payables can never send, modify, or delete emails.\n" +
                                        "• No password is typed or stored in the app.\n" +
                                        "• You can revoke access anytime from your Google Account security settings.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                AppButton(
                                    onClick = {
                                        if (gmailClient == null) {
                                            statusSuccess = false
                                            statusMessage = "Google Sign-In is unavailable on this device."
                                            return@AppButton
                                        }
                                        isConnecting = true
                                        statusMessage = null
                                        coroutineScope.launch {
                                            val intent = gmailClient.prepareAccountPickerIntent()
                                            googleSignInLauncher.launch(intent)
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
                                        Text("Opening Google Sign-In…")
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Email,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Continue with Google")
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
                                    Text("Use App Password instead")
                                }
                            }
                        }
                    } else if (!manualImap && provider == EmailProvider.OUTLOOK) {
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
                                        text = "Official Microsoft Account Sign-In",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }

                                Text(
                                    text = "• Microsoft requires OAuth 2.0 for personal Outlook/Hotmail accounts (App Passwords are no longer supported for IMAP).\n" +
                                        "• Opens Microsoft's official login page in your browser and requests read-only Mail.Read access.\n" +
                                        "• Tokens are encrypted locally on your device and refreshed automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                if (defaultOutlookClientId.isBlank()) {
                                    OutlinedTextField(
                                        value = outlookClientId,
                                        onValueChange = { outlookClientId = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        label = { Text("Microsoft App Client ID") },
                                        placeholder = { Text("Paste Application (client) ID") },
                                        supportingText = {
                                            Text("Free Azure App Registration -> Mobile & desktop redirect URI: com.app.payables://oauth/outlook")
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
                                        Text("Open Azure App Registrations")
                                    }
                                }

                                AppButton(
                                    onClick = {
                                        val intent = outlookClient?.buildAuthorizationIntent(outlookClientId)
                                        if (intent != null) {
                                            isConnecting = true
                                            statusMessage = null
                                            runCatching { context.startActivity(intent) }
                                                .onFailure {
                                                    isConnecting = false
                                                    statusSuccess = false
                                                    statusMessage = "Could not open browser for Microsoft sign-in."
                                                }
                                        } else {
                                            statusSuccess = false
                                            statusMessage = "Microsoft Sign-In is unavailable."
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
                                    Text("Continue with Microsoft")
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
                                        Text("Switch back to direct OAuth sign-in")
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
                                            text = "How to connect ${provider.displayName}",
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
                                    label = { Text("Email Address") },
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
                                    label = { Text("App Password") },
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
                                                contentDescription = if (showPassword) "Hide password" else "Show password",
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
                                            label = { Text("IMAP Host") },
                                            placeholder = { Text("imap.example.com") },
                                        )
                                        OutlinedTextField(
                                            value = customPort,
                                            onValueChange = { customPort = it.filter(Char::isDigit).take(5) },
                                            modifier = Modifier.weight(1f),
                                            singleLine = true,
                                            label = { Text("Port") },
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
                                                        statusMessage = "Connection verified (${res.inboxMessageCount} messages in Inbox)."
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
                                            Text("Testing…")
                                        } else {
                                            Text("Test Connection")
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
                                        Text("Connect Account")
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
