@file:Suppress("AssignedValueIsNeverRead", "unused")

package com.app.payables.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.app.payables.theme.*
import androidx.compose.ui.tooling.preview.Preview

@Composable
fun SettingsScreen(
    onBack: () -> Unit = {},
    selectedItemKey: String? = null,
    onOpenNotifications: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onOpenCurrency: () -> Unit = {},
    onOpenWidget: () -> Unit = {},
    onOpenAiEngine: () -> Unit = {},
    onOpenEmailScanner: () -> Unit = {},
    onOpenAgentApi: () -> Unit = {},
    onOpenAppApi: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onOpenRestore: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
) {
    val (spacing) = LocalAppDimensions.current
    val listState = rememberLazyListState()
    val titleTransitionState = rememberTitleTransitionState(lazyListState = listState)
    rememberTitleMagnetEffect(lazyListState = listState)
    val titleFlingBehavior = rememberTitleFlingBehavior(lazyListState = listState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = "Settings",
                titleTransitionState = titleTransitionState,
                scrollBehavior = topBarScrollBehavior,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
        val contentPadding = PaddingValues(
            start = spacing.md,
            end = spacing.md,
            top = spacing.default,
            bottom = appBarScreenBottomPadding(),
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
            contentPadding = contentPadding,
            state = listState,
            flingBehavior = titleFlingBehavior,
        ) {
            // General section
            item {
                AppHeroTitle(
                    text = "Settings",
                    titleTransitionState = titleTransitionState,
                )

                SectionHeader(text = "General")
                SettingsItemStack {
                    SettingsCard(
                        title = "Notifications",
                        subtitle = "Enable/Disable app notifications",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Notifications) },
                        trailing = {},
                        isFirst = true,
                        isLast = false,
                        selected = selectedItemKey == "Notifications",
                        onClick = onOpenNotifications,
                    )
                    SettingsCard(
                        title = "Appearance",
                        subtitle = "Change app color appearance",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Palette) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        selected = selectedItemKey == "Appearance",
                        onClick = onOpenAppearance,
                    )
                    SettingsCard(
                        title = "Currency",
                        subtitle = "Change default app currency",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.AttachMoney) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        selected = selectedItemKey == "Currency",
                        onClick = onOpenCurrency,
                    )
                    SettingsCard(
                        title = "Widget",
                        subtitle = "Customize home screen widgets",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.GridView) },
                        trailing = {},
                        isFirst = false,
                        isLast = true,
                        selected = selectedItemKey == "Widget",
                        onClick = onOpenWidget,
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(spacing.section)) }

            // AI & Integrations section
            item {
                SectionHeader(text = "AI & Integrations")
                SettingsItemStack {
                    SettingsCard(
                        title = "AI Engine",
                        subtitle = "Choose On-Device Gemini Nano or Cloud Gemini model",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Memory) },
                        trailing = {},
                        isFirst = true,
                        isLast = false,
                        selected = selectedItemKey == "AiEngine",
                        onClick = onOpenAiEngine,
                    )
                    SettingsCard(
                        title = "AI Email Scanner",
                        subtitle = "Scan emails for subscriptions and bills",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.AutoAwesome) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        selected = selectedItemKey == "EmailScanner",
                        onClick = onOpenEmailScanner,
                    )
                    SettingsCard(
                        title = "AI Agents & External API",
                        subtitle = "Manage access for on-device agents & 3rd-party apps",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Api) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        selected = selectedItemKey == "AgentApi",
                        onClick = onOpenAgentApi,
                    )
                    SettingsCard(
                        title = "App API",
                        subtitle = "Configure API keys for Gemini AI, logos, and currency",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.VpnKey) },
                        trailing = {},
                        isFirst = false,
                        isLast = true,
                        selected = selectedItemKey == "AppApi",
                        onClick = onOpenAppApi,
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(spacing.section)) }

            // Data Management section
            item {
                SectionHeader(text = "Data Management")
                SettingsItemStack {
                    SettingsCard(
                        title = "Backup",
                        subtitle = "Backup all your payables",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.CloudUpload) },
                        trailing = {},
                        isFirst = true,
                        isLast = false,
                        selected = selectedItemKey == "Backup",
                        onClick = onOpenBackup,
                    )
                    SettingsCard(
                        title = "Restore",
                        subtitle = "Restore all your payables",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Restore) },
                        trailing = {},
                        isFirst = false,
                        isLast = true,
                        selected = selectedItemKey == "Restore",
                        onClick = onOpenRestore,
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(spacing.section)) }

            // Support & Info
            item {
                SectionHeader(text = "Support & Info")
                SettingsItemStack {
                    SettingsCard(
                        title = "About Payables",
                        subtitle = "Information and privacy policy",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Info) },
                        trailing = {},
                        isFirst = true,
                        isLast = true,
                        selected = selectedItemKey == "About",
                        onClick = onOpenAbout,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    AppSectionHeader(text = text)
}

@Composable
private fun SettingsCard(
    title: String,
    subtitle: String,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    AppSegmentedListItem(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        selected = selected,
        leadingContent = leading,
        trailingContent = trailing,
        supportingContent = {
            AppHoldMarqueeText(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SettingsLeadingBadge(
    icon: ImageVector,
) {
    AppIconBadge(backgroundColor = MaterialTheme.colorScheme.secondaryContainer) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}
@Composable
private fun SettingsItemStack(content: @Composable ColumnScope.() -> Unit) {
    Column { content() }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
fun SettingsScreenPreview() {
    AppTheme {
        SettingsScreen()
    }
}