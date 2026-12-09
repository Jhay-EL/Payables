@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Api
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.app.payables.PayablesApplication
import com.app.payables.api.PayablesApiContentProvider
import com.app.payables.theme.*
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentApiSettingsScreen(
    onBack: () -> Unit = {},
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val queryService = app?.payablesQueryService
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var apiEnabled by remember { mutableStateOf(settingsManager.isExternalApiEnabled()) }
    var shareDetails by remember { mutableStateOf(settingsManager.isExternalApiShareDetails()) }
    var allowWrites by remember { mutableStateOf(settingsManager.isExternalApiAllowWrites()) }

    var previewJson by remember { mutableStateOf<String?>(null) }
    var isLoadingPreview by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        coroutineScope.launch {
            snackbarHostState.showSnackbar("Copied $label")
        }
    }

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            AppCollapsingTopBar(
                title = "AI Agents & API",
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
                text = "AI Agents & API",
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = "Control whether on-device OS AI agents (Android AppFunctions) and authorized 3rd-party apps can query your Payables data.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.lg),
            )

            // 1. Access & Privacy Controls
            AppSectionHeader(text = "Access Controls")
            AppGroupedCard(
                onClick = {
                    val next = !apiEnabled
                    apiEnabled = next
                    settingsManager.setExternalApiEnabled(next)
                },
                isFirst = true,
                isLast = false,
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
                            imageVector = Icons.Filled.Api,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(iconSizes.sm),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable External API & AI Agents", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Allow on-device assistants and permitted apps to read Payables data",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = apiEnabled,
                        onCheckedChange = { checked ->
                            apiEnabled = checked
                            settingsManager.setExternalApiEnabled(checked)
                        },
                    )
                }
            }

            AppGroupedCard(
                onClick = {
                    if (apiEnabled) {
                        val next = !shareDetails
                        shareDetails = next
                        settingsManager.setExternalApiShareDetails(next)
                    }
                },
                enabled = apiEnabled,
                isFirst = false,
                isLast = false,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.card),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    AppIconBadge(backgroundColor = MaterialTheme.colorScheme.secondaryContainer) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(iconSizes.sm),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow Full Subscription List", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (shareDetails) {
                                "Shares individual titles, amounts, and due dates (notes stay private)"
                            } else {
                                "Totals-Only mode: shares monthly/yearly totals and counts only"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = shareDetails,
                        enabled = apiEnabled,
                        onCheckedChange = { checked ->
                            shareDetails = checked
                            settingsManager.setExternalApiShareDetails(checked)
                        },
                    )
                }
            }

            AppGroupedCard(
                onClick = {
                    if (apiEnabled) {
                        val next = !allowWrites
                        allowWrites = next
                        settingsManager.setExternalApiAllowWrites(next)
                    }
                },
                enabled = apiEnabled,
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
                    AppIconBadge(backgroundColor = MaterialTheme.colorScheme.tertiaryContainer) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(iconSizes.sm),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow Agent Write Actions", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Let OS AI agents mark bills as paid, pause, or resume payables",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = allowWrites,
                        enabled = apiEnabled,
                        onCheckedChange = { checked ->
                            allowWrites = checked
                            settingsManager.setExternalApiAllowWrites(checked)
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.section))

            // 2. On-Device AI Agent Voice Examples (Android AppFunctions)
            AppSectionHeader(text = "On-Device AI Agent Examples")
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RecordVoiceOver,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Android AppFunctions (Android 16+)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = "• \"What is the total cost of my subscriptions this month in Payables?\"\n" +
                            "• \"What bills are due in the next 7 days in Payables?\"\n" +
                            "• \"How much will I save if I cancel Netflix and Spotify in Payables?\"\n" +
                            "• \"Mark Discord as paid in Payables\" (when write actions are enabled)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.section))

            // 3. 3rd-Party ContentProvider API Reference
            AppSectionHeader(text = "3rd-Party App API (Read-Only)")
            val endpoints = listOf(
                "Summary" to "content://${PayablesApiContentProvider.AUTHORITY}/v1/summary",
                "Payables" to "content://${PayablesApiContentProvider.AUTHORITY}/v1/payables",
                "Upcoming" to "content://${PayablesApiContentProvider.AUTHORITY}/v1/upcoming?days=30",
                "Categories" to "content://${PayablesApiContentProvider.AUTHORITY}/v1/categories",
            )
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
                        text = "Required Permission: com.app.payables.permission.READ_PAYABLES",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    endpoints.forEach { (label, uriStr) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = label, style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = uriStr,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { copyToClipboard(label, uriStr) },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = "Copy $label URI",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(spacing.xs))

                    AppButton(
                        onClick = {
                            if (queryService == null || isLoadingPreview) return@AppButton
                            isLoadingPreview = true
                            coroutineScope.launch {
                                previewJson = queryService.getPreviewJson()
                                isLoadingPreview = false
                            }
                        },
                        enabled = !isLoadingPreview,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Code,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isLoadingPreview) "Loading Preview…" else "Preview API JSON Output")
                    }

                    AnimatedVisibility(visible = !previewJson.isNullOrBlank()) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(spacing.sm),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Live API Output",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    AppTextButton(
                                        onClick = { copyToClipboard("API JSON", previewJson.orEmpty()) },
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        Text("Copy JSON")
                                    }
                                }
                                Text(
                                    text = previewJson.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }
}
