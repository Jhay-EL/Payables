@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.ImportedIconsStore
import com.app.payables.data.LocalLlmSubscriptionService
import com.app.payables.theme.*
import com.app.payables.util.AppShortcutManager
import com.app.payables.util.CalendarSyncManager
import kotlinx.coroutines.launch

@Composable
fun EraseDataScreen(
    onBack: () -> Unit = {},
) {
    val (spacing) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val coroutineScope = rememberCoroutineScope()
    val application = context.applicationContext as? PayablesApplication
    val payableRepository = application?.payableRepository
    val categoryRepository = application?.categoryRepository
    val customPaymentMethodRepository = application?.customPaymentMethodRepository

    var showDialog by remember { mutableStateOf(value = false) }
    var dialogTitle by remember { mutableStateOf("") }
    var dialogText by remember { mutableStateOf("") }
    var onConfirm by remember { mutableStateOf({}) }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.erase_title),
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
                text = stringResource(R.string.erase_title),
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = stringResource(R.string.erase_description),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.section),
            )

            Column {
                SectionHeader(stringResource(R.string.erase_section_subscriptions_bills))
                EraseOptionCard(
                    title = stringResource(R.string.erase_active_title),
                    subtitle = stringResource(R.string.erase_active_subtitle),
                    isFirst = true,
                    isLast = false,
                    onClick = {
                        dialogTitle = resources.getString(R.string.erase_active_title)
                        dialogText = resources.getString(R.string.erase_active_confirm_message)
                        onConfirm = {
                            coroutineScope.launch {
                                payableRepository?.deleteActivePayables(categoryRepository)
                            }
                        }
                        showDialog = true
                    },
                )
                EraseOptionCard(
                    title = stringResource(R.string.erase_finished_title),
                    subtitle = stringResource(R.string.erase_finished_subtitle),
                    isFirst = false,
                    isLast = false,
                    onClick = {
                        dialogTitle = resources.getString(R.string.erase_finished_title)
                        dialogText = resources.getString(R.string.erase_finished_confirm_message)
                        onConfirm = {
                            coroutineScope.launch {
                                payableRepository?.deleteFinishedPayables(categoryRepository)
                            }
                        }
                        showDialog = true
                    },
                )
                EraseOptionCard(
                    title = stringResource(R.string.erase_paused_title),
                    subtitle = stringResource(R.string.erase_paused_subtitle),
                    isFirst = false,
                    isLast = true,
                    onClick = {
                        dialogTitle = resources.getString(R.string.erase_paused_title)
                        dialogText = resources.getString(R.string.erase_paused_confirm_message)
                        onConfirm = {
                            coroutineScope.launch {
                                payableRepository?.deletePausedPayables(categoryRepository)
                            }
                        }
                        showDialog = true
                    },
                )

                Spacer(modifier = Modifier.height(spacing.section))

                SectionHeader(stringResource(R.string.erase_section_resources_metadata))
                EraseOptionCard(
                    title = stringResource(R.string.erase_payment_methods_title),
                    subtitle = stringResource(R.string.erase_payment_methods_subtitle),
                    isFirst = true,
                    isLast = false,
                    onClick = {
                        dialogTitle = resources.getString(R.string.erase_payment_methods_dialog_title)
                        dialogText = resources.getString(R.string.erase_payment_methods_confirm_message)
                        onConfirm = {
                            coroutineScope.launch {
                                payableRepository?.resetAllPaymentMethods()
                                customPaymentMethodRepository?.deleteAllCustomPaymentMethods()
                            }
                        }
                        showDialog = true
                    },
                )
                EraseOptionCard(
                    title = stringResource(R.string.erase_custom_categories_title),
                    subtitle = stringResource(R.string.erase_custom_categories_subtitle),
                    isFirst = false,
                    isLast = false,
                    onClick = {
                        dialogTitle = resources.getString(R.string.erase_custom_categories_dialog_title)
                        dialogText = resources.getString(R.string.erase_custom_categories_confirm_message)
                        onConfirm = {
                            coroutineScope.launch {
                                categoryRepository?.deleteAllCustomCategories()
                            }
                        }
                        showDialog = true
                    },
                )
                EraseOptionCard(
                    title = stringResource(R.string.erase_custom_icons_title),
                    subtitle = stringResource(R.string.erase_custom_icons_subtitle),
                    isFirst = false,
                    isLast = true,
                    onClick = {
                        dialogTitle = resources.getString(R.string.erase_custom_icons_dialog_title)
                        dialogText = resources.getString(R.string.erase_custom_icons_confirm_message)
                        onConfirm = {
                            coroutineScope.launch {
                                ImportedIconsStore.clearAllIcons(context)
                            }
                        }
                        showDialog = true
                    },
                )

                Spacer(modifier = Modifier.height(spacing.section))

                SectionHeader(stringResource(R.string.erase_section_danger_zone))
                EraseOptionCard(
                    title = stringResource(R.string.erase_all_title),
                    subtitle = stringResource(R.string.erase_all_subtitle),
                    isFirst = true,
                    isLast = true,
                    onClick = {
                        dialogTitle = resources.getString(R.string.erase_all_title)
                        dialogText = resources.getString(R.string.erase_all_confirm_message)
                        onConfirm = {
                            coroutineScope.launch {
                                payableRepository?.deleteAllPayables(categoryRepository)
                                customPaymentMethodRepository?.deleteAllCustomPaymentMethods()
                                categoryRepository?.deleteAllCustomCategories()
                                ImportedIconsStore.clearAllIcons(context)
                                application?.theSvgCatalogService?.resetDownloadedUpdates()
                                application?.settingsManager?.resetBrandLogoProvider()
                                application?.localLlmSubscriptionService?.closeActiveEngine()
                                LocalLlmSubscriptionService.clearAllImportedModels(context)
                                CalendarSyncManager.clearSyncedEvents(context)
                                application?.settingsManager?.clearCalendarSyncData()
                                application?.settingsManager?.clearEmailScannerData()
                                application?.apiUsageTracker?.resetAll()
                                application?.resolveDefaultAiEngineIfNeeded()
                                application?.let { AppShortcutManager.syncShortcuts(it) }
                            }
                        }
                        showDialog = true
                    },
                    emphasize = true,
                )

                Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
            }
        }
    }

    if (showDialog) {
        AppAlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(text = dialogTitle) },
            text = { Text(text = dialogText) },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        onConfirm()
                        showDialog = false
                    },
                    shapes = ButtonDefaults.shapes(),
                    tintColor = MaterialTheme.colorScheme.errorContainer,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.erase_confirm))
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = { showDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.erase_cancel))
                }
            },
        )
    }
}

// SectionHeader
@Composable
private fun SectionHeader(text: String) {
    AppSectionHeader(text = text)
}

@Composable
private fun EraseOptionCard(
    title: String,
    subtitle: String,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
    emphasize: Boolean = false,
) {
    val titleColor = if (emphasize) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val badgeBg = MaterialTheme.colorScheme.errorContainer
    val badgeTint = MaterialTheme.colorScheme.onErrorContainer

    AppSegmentedListItem(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        frostedTintColor = if (emphasize) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f) else null,
        colors = if (emphasize) {
            appSegmentedListItemColors(
                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f),
                contentColor = titleColor,
            )
        } else {
            appSegmentedListItemColors()
        },
        leadingContent = {
            AppIconBadge(backgroundColor = badgeBg) {
                Icon(Icons.Filled.Delete, contentDescription = null, tint = badgeTint)
            }
        },
        supportingContent = {
            AppHoldMarqueeText(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
    ) {
        AppHoldMarqueeText(
            text = title,
            style = if (emphasize) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
            color = titleColor,
        )
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun EraseDataScreenPreview() {
    AppTheme {
        EraseDataScreen()
    }
}



