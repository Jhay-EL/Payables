@file:Suppress("AssignedValueIsNeverRead", "RemoveRedundantQualifierName")

package com.app.payables.ui.settings

import android.widget.ImageView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.theme.*
import com.app.payables.util.SettingsManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit = {},
    onOpenEraseData: () -> Unit = {},
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val isOnDeviceMode = remember { settingsManager.isAnyOnDeviceAiEnabled() }
    val activeEngine = remember { settingsManager.getEmailScannerAiEngine() }
    val activeEngineLabel = remember { settingsManager.getActiveAiEngineDisplayName() }
    val versionName = remember {
        try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (_: Exception) { "" }
    }
    val appIconDrawable = remember {
        try { context.packageManager.getApplicationIcon(context.packageName) } catch (_: Exception) { null }
    }

    var showPrivacyDialog by remember { mutableStateOf(value = false) }
    var showAiDisclosureSheet by remember { mutableStateOf(value = false) }

    if (showPrivacyDialog) {
        PrivacyPolicyDialog { showPrivacyDialog = false }
    }

    if (showAiDisclosureSheet) {
        AppModalBottomSheet(
            onDismissRequest = { showAiDisclosureSheet = false },
        ) {
            AiPrivacyDisclosureSheetContent(
                isOnDeviceMode = isOnDeviceMode,
                isLocalModelMode = activeEngine == SettingsManager.AI_ENGINE_LOCAL_MODEL,
                activeEngineLabel = activeEngineLabel,
            ) { showAiDisclosureSheet = false }
        }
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
                title = stringResource(R.string.about_title),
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
                text = stringResource(R.string.about_title),
                titleTransitionState = titleTransitionState,
            )

            // App identity (no card background)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = spacing.section + 30.dp),
            ) {
                if (appIconDrawable != null) {
                    @Suppress("COMPOSE_APPLIER_CALL_MISMATCH")
                    AndroidView(
                        factory = { ctx -> ImageView(ctx).apply { setImageDrawable(appIconDrawable) } },
                        update = { it.setImageDrawable(appIconDrawable) },
                        modifier = Modifier.size(iconSizes.aboutHeroIcon),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(iconSizes.aboutHeroIcon),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.about_app_name), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.about_version, versionName), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // App description (no section label)
            Text(
                text = stringResource(R.string.about_description),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = spacing.section),
            )

            AppSectionHeader(text = stringResource(R.string.about_section_key_features))
            Column {
                FeatureCard(
                    icon = Icons.AutoMirrored.Filled.ReceiptLong,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.about_feature_tracking_title),
                    description = stringResource(R.string.about_feature_tracking_desc),
                    isFirst = true,
                    isLast = false,
                )
                FeatureCard(
                    icon = Icons.Filled.AutoAwesome,
                    iconTint = MaterialTheme.colorScheme.tertiary,
                    title = stringResource(R.string.about_feature_ai_title),
                    description = stringResource(R.string.about_feature_ai_desc),
                    isFirst = false,
                    isLast = false,
                )
                FeatureCard(
                    icon = Icons.Filled.NotificationsActive,
                    iconTint = MaterialTheme.colorScheme.secondary,
                    title = stringResource(R.string.about_feature_alerts_title),
                    description = stringResource(R.string.about_feature_alerts_desc),
                    isFirst = false,
                    isLast = false,
                )
                FeatureCard(
                    icon = Icons.Filled.Insights,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.about_feature_insights_title),
                    description = stringResource(R.string.about_feature_insights_desc),
                    isFirst = false,
                    isLast = false,
                )
                FeatureCard(
                    icon = Icons.AutoMirrored.Filled.TrendingUp,
                    iconTint = MaterialTheme.colorScheme.error,
                    title = stringResource(R.string.about_feature_price_tracker_title),
                    description = stringResource(R.string.about_feature_price_tracker_desc),
                    isFirst = false,
                    isLast = false,
                )
                FeatureCard(
                    icon = Icons.Filled.Palette,
                    iconTint = MaterialTheme.colorScheme.tertiary,
                    title = stringResource(R.string.about_feature_widgets_title),
                    description = stringResource(R.string.about_feature_widgets_desc),
                    isFirst = false,
                    isLast = false,
                )
                FeatureCard(
                    icon = Icons.Filled.CloudSync,
                    iconTint = MaterialTheme.colorScheme.secondary,
                    title = stringResource(R.string.about_feature_backup_title),
                    description = stringResource(R.string.about_feature_backup_desc),
                    isFirst = false,
                    isLast = false,
                )
                FeatureCard(
                    icon = Icons.Filled.Shield,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.about_feature_privacy_title),
                    description = stringResource(R.string.about_feature_privacy_desc),
                    isFirst = false,
                    isLast = true,
                )
            }
            Spacer(Modifier.height(spacing.section))

            AppSectionHeader(text = stringResource(R.string.about_section_developer_privacy))
            Column {
                StackedInfoCard(
                    isFirst = true,
                    isLast = false,
                    content = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(stringResource(R.string.about_developer_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                                Spacer(Modifier.height(4.dp))
                                Text(stringResource(R.string.about_developer_name), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    onClick = {
                        uriHandler.openUri("https://github.com/Jhay-EL/Payables")
                    },
                )
                StackedInfoCard(
                    isFirst = false,
                    isLast = true,
                    content = {
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.about_privacy_merged_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(
                                        if (isOnDeviceMode) {
                                            R.string.about_privacy_merged_goal_on_device
                                        } else {
                                            R.string.about_privacy_merged_goal_cloud
                                        },
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(10.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.about_view_summary),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable { showPrivacyDialog = true },
                                    )
                                    Text(
                                        text = stringResource(R.string.about_ai_disclosure),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable { showAiDisclosureSheet = true },
                                    )
                                    Text(
                                        text = stringResource(R.string.about_full_policy),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable {
                                            uriHandler.openUri("https://github.com/Jhay-EL/Payables/blob/main/PRIVACY_POLICY.md")
                                        },
                                    )
                                }
                            }
                        }
                    },
                    onClick = null,
                )
            }

            Spacer(Modifier.height(spacing.section))

            AppSectionHeader(text = stringResource(R.string.about_section_danger_zone))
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
                        text = stringResource(R.string.about_erase_data_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.about_erase_data_title),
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
        title = { Text(stringResource(R.string.about_privacy_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.about_privacy_dialog_body, effectiveDate),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            AppTextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.about_privacy_dialog_close))
            }
        },
        icon = { Icon(Icons.Filled.Lock, contentDescription = null) },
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



