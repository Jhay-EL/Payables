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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.app.payables.theme.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview

@Composable
fun SettingsScreen(
    onBack: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onOpenCurrency: () -> Unit = {},
    onOpenWidget: () -> Unit = {},
    onOpenEmailScanner: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onOpenRestore: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenEraseData: () -> Unit = {},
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
                        onClick = onOpenNotifications,
                    )
                    SettingsCard(
                        title = "Appearance",
                        subtitle = "Change app color appearance",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Palette) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        onClick = onOpenAppearance,
                    )
                    SettingsCard(
                        title = "Currency",
                        subtitle = "Change default app currency",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.AttachMoney) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        onClick = onOpenCurrency,
                    )
                    SettingsCard(
                        title = "Widget",
                        subtitle = "Customize home screen widgets",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.GridView) },
                        trailing = {},
                        isFirst = false,
                        isLast = true,
                        onClick = onOpenWidget,
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(spacing.section)) }

            // Data Management section
            item {
                SectionHeader(text = "Data Management")
                SettingsItemStack {
                    SettingsCard(
                        title = "AI Email Scanner",
                        subtitle = "Scan emails for subscriptions with Gemini",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.AutoAwesome) },
                        trailing = {},
                        isFirst = true,
                        isLast = false,
                        onClick = onOpenEmailScanner,
                    )
                    SettingsCard(
                        title = "Backup",
                        subtitle = "Backup all your payables",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.CloudUpload) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        onClick = onOpenBackup,
                    )
                    SettingsCard(
                        title = "Restore",
                        subtitle = "Restore all your payables",
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Restore) },
                        trailing = {},
                        isFirst = false,
                        isLast = true,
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
                        isLast = false,
                        onClick = onOpenAbout,
                    )
                    SettingsCard(
                        title = "Erase data",
                        subtitle = "Remove all data from the app",
                        titleColor = MaterialTheme.colorScheme.error,
                        leading = {
                            SettingsLeadingBadge(
                                icon = Icons.Filled.Delete,
                                background = MaterialTheme.colorScheme.errorContainer,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        },
                        trailing = {},
                        isFirst = false,
                        isLast = true,
                        onClick = onOpenEraseData,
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
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    AppSegmentedListItem(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        leadingContent = leading,
        trailingContent = trailing,
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = titleColor,
        )
    }
}

@Composable
private fun SettingsLeadingBadge(
    icon: ImageVector,
    background: Color = MaterialTheme.colorScheme.secondaryContainer,
    tint: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    AppIconBadge(backgroundColor = background) {
        Icon(imageVector = icon, contentDescription = null, tint = tint)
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