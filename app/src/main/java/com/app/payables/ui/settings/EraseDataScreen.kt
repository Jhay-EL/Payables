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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.app.payables.PayablesApplication
import com.app.payables.data.ImportedIconsStore
import com.app.payables.theme.*
import kotlinx.coroutines.launch

@Composable
fun EraseDataScreen(
    onBack: () -> Unit = {},
) {
    val (spacing) = LocalAppDimensions.current
    val context = LocalContext.current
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
                title = "Erase Data",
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
                text = "Erase Data",
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = "Select what to remove. This action cannot be undone.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.section),
            )

            Column {
                SectionHeader("Subscriptions & Bills")
                EraseOptionCard(
                    title = "Remove Active Payables",
                    subtitle = "Delete all payables currently marked as Active.",
                    isFirst = true,
                    isLast = false,
                    onClick = {
                        dialogTitle = "Remove Active Payables"
                        dialogText = "Are you sure you want to remove all active payables? This action cannot be undone."
                        onConfirm = {
                            coroutineScope.launch {
                                payableRepository?.deleteActivePayables(categoryRepository)
                            }
                        }
                        showDialog = true
                    },
                )
                EraseOptionCard(
                    title = "Remove Finished Payables",
                    subtitle = "Delete all payables marked as Finished/Completed.",
                    isFirst = false,
                    isLast = false,
                    onClick = {
                        dialogTitle = "Remove Finished Payables"
                        dialogText = "Are you sure you want to remove all finished payables? This action cannot be undone."
                        onConfirm = {
                            coroutineScope.launch {
                                payableRepository?.deleteFinishedPayables(categoryRepository)
                            }
                        }
                        showDialog = true
                    },
                )
                EraseOptionCard(
                    title = "Remove Paused Payables",
                    subtitle = "Delete all payables currently paused.",
                    isFirst = false,
                    isLast = true,
                    onClick = {
                        dialogTitle = "Remove Paused Payables"
                        dialogText = "Are you sure you want to remove all paused payables? This action cannot be undone."
                        onConfirm = {
                            coroutineScope.launch {
                                payableRepository?.deletePausedPayables(categoryRepository)
                            }
                        }
                        showDialog = true
                    },
                )

                Spacer(modifier = Modifier.height(spacing.section))

                SectionHeader("Resources & Metadata")
                EraseOptionCard(
                    title = "Remove payment methods",
                    subtitle = "Delete all saved cards, banks, and other payment methods.",
                    isFirst = true,
                    isLast = false,
                    onClick = {
                        dialogTitle = "Remove Payment Methods"
                        dialogText = "Are you sure you want to remove all saved payment methods? This action cannot be undone."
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
                    title = "Remove custom categories",
                    subtitle = "Delete categories you created manually.",
                    isFirst = false,
                    isLast = false,
                    onClick = {
                        dialogTitle = "Remove Custom Categories"
                        dialogText = "Are you sure you want to remove all custom categories? This action cannot be undone."
                        onConfirm = {
                            coroutineScope.launch {
                                categoryRepository?.deleteAllCustomCategories()
                            }
                        }
                        showDialog = true
                    },
                )
                EraseOptionCard(
                    title = "Remove custom icons",
                    subtitle = "Delete any custom icons you've added.",
                    isFirst = false,
                    isLast = true,
                    onClick = {
                        dialogTitle = "Remove Custom Icons"
                        dialogText = "Are you sure you want to remove all custom icons? This action cannot be undone."
                        onConfirm = {
                            coroutineScope.launch {
                                ImportedIconsStore.clearAllIcons(context)
                            }
                        }
                        showDialog = true
                    },
                )

                Spacer(modifier = Modifier.height(spacing.section))

                SectionHeader("Danger Zone")
                EraseOptionCard(
                    title = "Remove All Data",
                    subtitle = "Delete EVERYTHING: payables, methods, categories, icons (irreversible).",
                    isFirst = true,
                    isLast = true,
                    onClick = {
                        dialogTitle = "Remove All Data"
                        dialogText = "Are you absolutely sure you want to remove ALL data from this app? This action cannot be undone."
                        onConfirm = {
                            coroutineScope.launch {
                                payableRepository?.deleteAllPayables(categoryRepository)
                                customPaymentMethodRepository?.deleteAllCustomPaymentMethods()
                                categoryRepository?.deleteAllCustomCategories()
                                ImportedIconsStore.clearAllIcons(context)
                                application?.settingsManager?.clearEmailScannerData()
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
                    Text("Confirm")
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = { showDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Cancel")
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
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
    ) {
        Text(
            text = title,
            style = if (emphasize) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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



