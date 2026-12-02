@file:Suppress("AssignedValueIsNeverRead", "unused")

package com.app.payables.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.app.payables.theme.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onOpenCurrency: () -> Unit = {},
    onOpenWidget: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onOpenRestore: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenEraseData: () -> Unit = {}
) {
    val dims = LocalAppDimensions.current
    val listState = rememberLazyListState()
    val isScrolledPastTitle by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 }
    }
    val titleState = rememberCollapsingTitleState(isScrolledPastTitle = isScrolledPastTitle)
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AppCollapsingTopBar(
                title = "Settings",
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = contentPadding,
            state = listState
        ) {
            // General section
            item {
                AppHeroTitle(
                    text = "Settings",
                    state = titleState,
                )

                SectionHeader(text = "General")
                SettingsItemStack {
                    SettingsCard(
                        title = "Notifications",
                        subtitle = "Enable/Disable app notifications",
                        leading = { BadgeIcon(background = MaterialTheme.colorScheme.primaryContainer) { Icon(Icons.Filled.Notifications, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) } },
                        trailing = {},
                        isFirst = true,
                        isLast = false,
                        onClick = onOpenNotifications
                    )
                    SettingsCard(
                        title = "Appearance",
                        subtitle = "Change app color appearance",
                        leading = { BadgeIcon(background = MaterialTheme.colorScheme.tertiaryContainer) { Icon(Icons.Filled.Palette, null, tint = MaterialTheme.colorScheme.onTertiaryContainer) } },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        onClick = onOpenAppearance
                    )
                    SettingsCard(
                        title = "Currency",
                        subtitle = "Change default app currency",
                        leading = { BadgeIcon(background = MaterialTheme.colorScheme.secondaryContainer) { Icon(Icons.Filled.AttachMoney, null, tint = MaterialTheme.colorScheme.onSecondaryContainer) } },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        onClick = onOpenCurrency
                    )
                    SettingsCard(
                        title = "Widget",
                        subtitle = "Customize home screen widgets",
                        leading = { BadgeIcon(background = MaterialTheme.colorScheme.primaryContainer) { Icon(Icons.Filled.GridView, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) } },
                        trailing = {},
                        isFirst = false,
                        isLast = true,
                        onClick = onOpenWidget
                    )
            }
            }

            item { Spacer(modifier = Modifier.height(dims.spacing.section)) }

            // Data Management section
            item {
                SectionHeader(text = "Data Management")
                SettingsItemStack {
                    SettingsCard(
                        title = "Backup",
                        subtitle = "Backup all your payables",
                        leading = { BadgeIcon(background = MaterialTheme.colorScheme.primaryContainer) { Icon(Icons.Filled.CloudUpload, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) } },
                        trailing = {},
                        isFirst = true,
                        isLast = false,
                        onClick = onOpenBackup
                    )
                    SettingsCard(
                        title = "Restore",
                        subtitle = "Restore all your payables",
                        leading = { BadgeIcon(background = MaterialTheme.colorScheme.tertiaryContainer) { Icon(Icons.Filled.Restore, null, tint = MaterialTheme.colorScheme.onTertiaryContainer) } },
                        trailing = {},
                        isFirst = false,
                        isLast = true,
                        onClick = onOpenRestore
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(dims.spacing.section)) }

            // Support & Info
            item {
                SectionHeader(text = "Support & Info")
                SettingsItemStack {
                    SettingsCard(
                        title = "About Payables",
                        subtitle = "Information and privacy policy",
                        leading = { BadgeIcon(background = MaterialTheme.colorScheme.secondaryContainer) { Icon(Icons.Filled.Info, null, tint = MaterialTheme.colorScheme.onSecondaryContainer) } },
                        trailing = {},
                        isFirst = true,
                        isLast = false,
                        onClick = onOpenAbout
                    )
                    SettingsCard(
                        title = "Erase data",
                        subtitle = "Remove all data from the app",
                        titleColor = MaterialTheme.colorScheme.error,
                        leading = { BadgeIcon(background = MaterialTheme.colorScheme.errorContainer) { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.onErrorContainer) } },
                        trailing = {},
                        isFirst = false,
                        isLast = true,
                        onClick = onOpenEraseData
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
private fun BadgeIcon(
    background: Color,
    content: @Composable () -> Unit
) {
    AppIconBadge(backgroundColor = background) { content() }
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