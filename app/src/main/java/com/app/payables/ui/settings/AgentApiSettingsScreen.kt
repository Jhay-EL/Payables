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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Api
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.api.PayablesApiContentProvider
import com.app.payables.theme.*
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.launch

@Composable
fun AgentApiSettingsScreen(
    onBack: () -> Unit = {},
    onOpenPendingReview: () -> Unit = {},
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val queryService = app?.payablesQueryService
    val pendingStore = app?.agentPendingPayableStore
    val pendingDrafts by (pendingStore?.drafts?.collectAsState() ?: remember { mutableStateOf(emptyList()) })
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        pendingStore?.reload()
    }

    var apiEnabled by remember { mutableStateOf(settingsManager.isExternalApiEnabled()) }
    var shareDetails by remember { mutableStateOf(settingsManager.isExternalApiShareDetails()) }
    var allowWrites by remember { mutableStateOf(settingsManager.isExternalApiAllowWrites()) }

    var previewJson by remember { mutableStateOf<String?>(null) }
    var isLoadingPreview by remember { mutableStateOf(value = false) }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    @Suppress("UsePropertyAccessSyntax")
    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        coroutineScope.launch {
            snackbarHostState.showSnackbar(resources.getString(R.string.agent_api_copied_snackbar, label))
        }
    }

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.agent_api_title),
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
                text = stringResource(R.string.agent_api_title),
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = stringResource(R.string.agent_api_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.lg),
            )

            // Pending AI Agent Payable Reviews (shown when external agents have staged drafts)
            AnimatedVisibility(visible = pendingDrafts.isNotEmpty()) {
                Column(modifier = Modifier.padding(bottom = spacing.section)) {
                    AppSectionHeader(text = stringResource(R.string.agent_api_section_pending_reviews))
                    AppGroupedCard(
                        onClick = onOpenPendingReview,
                        isFirst = true,
                        isLast = true,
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
                                    imageVector = Icons.Filled.PendingActions,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(iconSizes.sm),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.agent_api_pending_reviews_title, pendingDrafts.size),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = stringResource(R.string.agent_api_pending_reviews_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 1. Access & Privacy Controls
            AppSectionHeader(text = stringResource(R.string.agent_api_section_access_controls))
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
                        Text(stringResource(R.string.agent_api_enable_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = stringResource(R.string.agent_api_enable_subtitle),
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
                        Text(stringResource(R.string.agent_api_share_details_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = stringResource(
                                if (shareDetails) R.string.agent_api_share_details_on else R.string.agent_api_share_details_off,
                            ),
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
                        Text(stringResource(R.string.agent_api_allow_writes_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = stringResource(R.string.agent_api_allow_writes_subtitle),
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
            AppSectionHeader(text = stringResource(R.string.agent_api_section_examples))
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
                            text = stringResource(R.string.agent_api_appfunctions_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = stringResource(R.string.agent_api_appfunctions_examples),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.section))

            // 3. 3rd-Party ContentProvider API Reference
            AppSectionHeader(text = stringResource(R.string.agent_api_section_third_party))
            val endpoints = listOf(
                stringResource(R.string.agent_api_endpoint_summary) to "content://${PayablesApiContentProvider.AUTHORITY}/v1/summary",
                stringResource(R.string.agent_api_endpoint_payables) to "content://${PayablesApiContentProvider.AUTHORITY}/v1/payables",
                stringResource(R.string.agent_api_endpoint_upcoming) to "content://${PayablesApiContentProvider.AUTHORITY}/v1/upcoming?days=30",
                stringResource(R.string.agent_api_endpoint_categories) to "content://${PayablesApiContentProvider.AUTHORITY}/v1/categories",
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
                        text = stringResource(R.string.agent_api_required_permission, "com.app.payables.permission.READ_PAYABLES"),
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
                                    contentDescription = stringResource(R.string.agent_api_copy_uri_cd, label),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(spacing.xs))

                    AppButton(
                        onClick = {
                            if ((queryService == null) || isLoadingPreview) return@AppButton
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
                        Text(
                            stringResource(
                                if (isLoadingPreview) R.string.agent_api_loading_preview else R.string.agent_api_preview_button,
                            ),
                        )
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
                                        text = stringResource(R.string.agent_api_live_output_title),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    AppTextButton(
                                        onClick = {
                                            copyToClipboard(
                                                resources.getString(R.string.agent_api_json_clip_label),
                                                previewJson.orEmpty(),
                                            )
                                        },
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        Text(stringResource(R.string.agent_api_copy_json))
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
