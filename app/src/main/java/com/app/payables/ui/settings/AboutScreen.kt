@file:Suppress("AssignedValueIsNeverRead", "RemoveRedundantQualifierName")

package com.app.payables.ui.settings

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.ImageView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.app.payables.theme.AppTheme
import com.app.payables.theme.LocalAppDimensions
import com.app.payables.theme.LocalDashboardTheme
import com.app.payables.theme.computeTopBarAlphaFromContentFade
import com.app.payables.theme.fadeUpTransform
import com.app.payables.theme.rememberFadeToTopBarProgress
import com.app.payables.theme.windowYReporter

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
    var titleInitialY by remember { mutableStateOf<Int?>(null) }
    var titleWindowY by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val fadeProgress = rememberFadeToTopBarProgress(titleInitialY, titleWindowY)
    val topBarAlpha = computeTopBarAlphaFromContentFade(fadeProgress, appearAfterFraction = 0.9f)
    val topBarContainerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp).copy(alpha = topBarAlpha)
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
            TopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text(text = "About", modifier = Modifier.graphicsLayer(alpha = topBarAlpha)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = topBarContainerColor,
                    scrolledContainerColor = topBarContainerColor
                )
            )
        }
    ) { paddingValues ->
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val contentPadding = PaddingValues(
            start = dims.spacing.md,
            end = dims.spacing.md,
            top = 0.dp,
            bottom = bottomInset + dims.spacing.navBarContentBottomMargin
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
        ) {
            // Anchor for fade to top bar
            Box(modifier = Modifier.windowYReporter { currentY ->
                if (titleInitialY == null) titleInitialY = currentY
                titleWindowY = currentY
            })

            // Title
            Column(modifier = Modifier.fadeUpTransform(progress = fadeProgress)) {
                Text(
                    text = "About Payables",
                    style = LocalDashboardTheme.current.titleTextStyle,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 1f - fadeProgress),
                    modifier = Modifier.padding(
                        top = dims.titleDimensions.payablesTitleTopPadding,
                        bottom = dims.titleDimensions.payablesTitleToOverviewSpacing
                    )
                )
            }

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
                        modifier = Modifier.size(88.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(88.dp)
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

            Text(
                text = "Developer & Privacy",
                style = LocalDashboardTheme.current.sectionHeaderTextStyle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = LocalAppDimensions.current.spacing.cardToHeader)
            )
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
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
        icon = { Icon(Icons.Filled.Lock, contentDescription = null) }
    )
}

@Composable
private fun ApiConfigDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val settingsManager = remember { com.app.payables.util.SettingsManager(context) }
    
    var brandfetchKey by remember { mutableStateOf(settingsManager.getCustomBrandfetchKey()) }
    var freecurrencyKey by remember { mutableStateOf(settingsManager.getCustomFreecurrencyKey()) }
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App API Configuration") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "You can use your own API keys to bypass the shared default limits.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                
                // Brandfetch Section
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "1. Brandfetch (Logos)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Used to search and download brand logos for your payables.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = brandfetchKey,
                        onValueChange = { brandfetchKey = it },
                        label = { Text("API Key") },
                        placeholder = { Text("Paste your key here") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Get a free key at brandfetch.com",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable { uriHandler.openUri("https://brandfetch.com/developers/register") }
                            .padding(vertical = 4.dp)
                    )
                }

                HorizontalDivider()
                
                // FreecurrencyAPI Section
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "2. FreecurrencyAPI (Rates)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Used to convert currency values to your main currency.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = freecurrencyKey,
                        onValueChange = { freecurrencyKey = it },
                        label = { Text("API Key") },
                        placeholder = { Text("Paste your key here") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Get a free key at freecurrencyapi.com",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable { uriHandler.openUri("https://freecurrencyapi.com/register") }
                            .padding(vertical = 4.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    settingsManager.setCustomBrandfetchKey(brandfetchKey.trim())
                    settingsManager.setCustomFreecurrencyKey(freecurrencyKey.trim())
                    onDismiss()
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        icon = { Icon(Icons.Filled.VpnKey, contentDescription = null) }
    )
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StackedInfoCard(
    isFirst: Boolean,
    isLast: Boolean,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) {
    val corners = when {
        isFirst -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 5.dp, bottomEnd = 5.dp)
        isLast -> RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
        else -> RoundedCornerShape(5.dp)
    }
    Card(
        onClick = onClick ?: {},
        enabled = onClick != null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp),
        shape = corners,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(modifier = Modifier.padding(LocalAppDimensions.current.spacing.card), verticalAlignment = Alignment.CenterVertically) {
            content()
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



