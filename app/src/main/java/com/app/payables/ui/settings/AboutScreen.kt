@file:Suppress("AssignedValueIsNeverRead", "RemoveRedundantQualifierName")

package com.app.payables.ui.settings

import android.widget.ImageView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.app.payables.theme.*

@Composable
fun AboutScreen(
    onBack: () -> Unit = {},
    onOpenEraseData: () -> Unit = {},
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

    var showPrivacyDialog by remember { mutableStateOf(false) }

    if (showPrivacyDialog) {
        PrivacyPolicyDialog(onDismiss = { showPrivacyDialog = false })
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
                title = "About Payables",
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
                .padding(horizontal = dims.spacing.md)
                .verticalScroll(
                    state = scrollState,
                    flingBehavior = titleFlingBehavior,
                )
        ) {
            AppHeroTitle(
                text = "About Payables",
                titleTransitionState = titleTransitionState,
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
                text = "Payables is a privacy-first companion built to give you complete clarity and control over every recurring bill, subscription, and upcoming payment. Everything stays encrypted on your device while smart reminders, spending insights, and optional AI tools help you stay ahead of due dates and cut unnecessary costs.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = dims.spacing.section)
            )

            AppSectionHeader(text = "Key Features")
            Column {
                FeatureCard(
                    icon = Icons.Filled.ReceiptLong,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = "Smart Bill & Subscription Tracking",
                    description = "Manage recurring and one-time payables with price history, custom categories, payment methods, and brand logos.",
                    isFirst = true,
                    isLast = false,
                )
                FeatureCard(
                    icon = Icons.Filled.AutoAwesome,
                    iconTint = MaterialTheme.colorScheme.tertiary,
                    title = "AI Advisor & Email Scanner",
                    description = "Discover subscriptions from Gmail, Outlook, or IMAP, spot overlaps, and simulate savings with On-Device Gemini Nano or Cloud Gemini.",
                    isFirst = false,
                    isLast = false,
                )
                FeatureCard(
                    icon = Icons.Filled.NotificationsActive,
                    iconTint = MaterialTheme.colorScheme.secondary,
                    title = "Flexible Alerts & AI Summaries",
                    description = "Choose standard, urgent, or silent due-date notifications with Mark as Paid and Snooze actions, plus weekly and monthly AI recaps.",
                    isFirst = false,
                    isLast = false,
                )
                FeatureCard(
                    icon = Icons.Filled.Insights,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = "Spending Insights & Multi-Currency",
                    description = "View monthly and yearly forecasts, category breakdowns, price changes, and automatic currency conversion.",
                    isFirst = false,
                    isLast = false,
                )
                FeatureCard(
                    icon = Icons.Filled.Palette,
                    iconTint = MaterialTheme.colorScheme.tertiary,
                    title = "Customizable Widgets & Themes",
                    description = "Personalize home screen widgets, dynamic or custom color palettes, frosted glass styling, and light or dark mode.",
                    isFirst = false,
                    isLast = false,
                )
                FeatureCard(
                    icon = Icons.Filled.CloudSync,
                    iconTint = MaterialTheme.colorScheme.secondary,
                    title = "Backup & Formatted Exports",
                    description = "Sync automatically with Google Drive or export locally to JSON, formatted Excel (.xlsx) workbooks, and PDF reports.",
                    isFirst = false,
                    isLast = false,
                )
                FeatureCard(
                    icon = Icons.Filled.Shield,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = "Privacy-First & Agent-Ready",
                    description = "Encrypted local storage with zero tracking, plus opt-in access controls for on-device AI agents and 3rd-party apps.",
                    isFirst = false,
                    isLast = true,
                )
            }
            Spacer(Modifier.height(dims.spacing.section))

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
                    isLast = true,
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
            }

            Spacer(Modifier.height(dims.spacing.section))

            AppSectionHeader(text = "Danger Zone")
            AppSegmentedListItem(
                onClick = onOpenEraseData,
                isFirst = true,
                isLast = true,
                leadingContent = {
                    AppIconBadge(backgroundColor = MaterialTheme.colorScheme.errorContainer) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                },
                trailingContent = {},
                supportingContent = {
                    AppHoldMarqueeText(
                        text = "Remove all data from the app",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
            ) {
                Text(
                    text = "Erase data",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }
}

@Composable
private fun PrivacyPolicyDialog(onDismiss: () -> Unit) {
    val effectiveDate = remember {
        java.text.SimpleDateFormat("MMMM dd, yyyy", java.util.Locale.getDefault()).format(java.util.Date())
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Data Protection & Privacy") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "Effective Date: $effectiveDate\n\n" +
                            "Payables is built with a strict \"Privacy First\" and self-hosted philosophy. We do NOT collect, harvest, or send any of your personal or financial data to any developer server.\n\n" +
                            "1. 100% Local Encrypted Storage\n" +
                            "All payables, categories, payment methods, and preferences stay locally on your device. Sensitive settings, API keys, and email credentials are encrypted with AES-256-GCM.\n\n" +
                            "2. Self-Hosted & Bring-Your-Own-Key (BYOK) Features\n" +
                            "All AI and connected features are strictly opt-in and run directly from your device using your own keys or accounts — never through a Payables server:\n" +
                            "- On-Device AI (Gemini Nano): Runs 100% locally via Android AICore; nothing leaves your device.\n" +
                            "- Cloud AI & Summaries: Optional; connects directly to Google's Gemini API using your own API key.\n" +
                            "- AI Email Scanner: Connects directly from your device to your Gmail, Outlook, or self-hosted IMAP inbox.\n" +
                            "- App APIs (Logos & Currency): Sends only brand domains or currency codes, and supports your own API keys.\n" +
                            "- Google Drive Backup: Saves backups directly to your personal Google Drive app folder.\n\n" +
                            "3. On-Device Agents & 3rd-Party API\n" +
                            "Disabled by default. When enabled, access is strictly local on-device and protected by custom permissions and granular read/write controls.\n\n" +
                            "4. Zero Tracking & Source Transparency\n" +
                            "No analytics, no ads, and no data brokers. You can audit the source code anytime on GitHub.\n\n" +
                            "5. Your Rights (GDPR)\n" +
                            "- Access & Portability: View or export your data locally as JSON, Excel (.xlsx), or PDF.\n" +
                            "- Erasure: Delete individual items or wipe all data anytime via About Payables → Erase data.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            AppTextButton(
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
private fun StackedInfoCard(
    isFirst: Boolean,
    isLast: Boolean,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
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
private fun FeatureCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    description: String,
    isFirst: Boolean,
    isLast: Boolean,
) {
    AppGroupedStaticCard(
        isFirst = isFirst,
        isLast = isLast,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LocalAppDimensions.current.spacing.card),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.padding(top = 2.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun AboutScreenPreview() {
    AppTheme {
        AboutScreen()
    }
}



