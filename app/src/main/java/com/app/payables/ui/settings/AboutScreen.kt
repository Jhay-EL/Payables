@file:Suppress("AssignedValueIsNeverRead", "RemoveRedundantQualifierName")

package com.app.payables.ui.settings

import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.annotation.StringRes
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
    var activeCreditsSheet by remember { mutableStateOf<CreditsSheetCategory?>(value = null) }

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

    activeCreditsSheet?.let { category ->
        AppModalBottomSheet(
            onDismissRequest = { activeCreditsSheet = null },
        ) {
            CreditsSheetContent(
                category = category,
                onOpenUrl = { url -> uriHandler.openUri(url) },
                onDismiss = { activeCreditsSheet = null },
            )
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

            AppSectionHeader(text = stringResource(R.string.about_section_credits))
            Column {
                AppSegmentedListItem(
                    onClick = { activeCreditsSheet = CreditsSheetCategory.THIRD_PARTY_APIS },
                    isFirst = true,
                    isLast = false,
                    leadingContent = {
                        AppIconBadge(backgroundColor = MaterialTheme.colorScheme.primaryContainer) {
                            Icon(
                                imageVector = Icons.Filled.Public,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    supportingContent = {
                        AppHoldMarqueeText(
                            text = stringResource(R.string.about_credits_apis_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                ) {
                    Text(
                        text = stringResource(R.string.about_credits_apis_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                AppSegmentedListItem(
                    onClick = { activeCreditsSheet = CreditsSheetCategory.OPEN_SOURCE },
                    isFirst = false,
                    isLast = true,
                    leadingContent = {
                        AppIconBadge(backgroundColor = MaterialTheme.colorScheme.secondaryContainer) {
                            Icon(
                                imageVector = Icons.Filled.Extension,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    supportingContent = {
                        AppHoldMarqueeText(
                            text = stringResource(R.string.about_credits_oss_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                ) {
                    Text(
                        text = stringResource(R.string.about_credits_oss_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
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

private enum class CreditsSheetCategory {
    THIRD_PARTY_APIS,
    OPEN_SOURCE,
}

private data class CreditEntry(
    val name: String,
    val sourceLabel: String,
    val badge: String,
    @param:StringRes val descriptionRes: Int,
    val url: String,
)

private val ThirdPartyApiCredits = listOf(
    CreditEntry(
        name = "theSVG Registry API",
        sourceLabel = "thesvg.org",
        badge = "MIT",
        descriptionRes = R.string.about_credit_api_thesvg_desc,
        url = "https://thesvg.org",
    ),
    CreditEntry(
        name = "Brandfetch Brand API",
        sourceLabel = "api.brandfetch.io",
        badge = "BYOK",
        descriptionRes = R.string.about_credit_api_brandfetch_desc,
        url = "https://brandfetch.com",
    ),
    CreditEntry(
        name = "FreeCurrencyAPI",
        sourceLabel = "api.freecurrencyapi.com",
        badge = "FX · Primary",
        descriptionRes = R.string.about_credit_api_freecurrency_desc,
        url = "https://freecurrencyapi.com",
    ),
    CreditEntry(
        name = "fawazahmed0/currency-api",
        sourceLabel = "jsDelivr · Cloudflare Pages",
        badge = "CC0 1.0",
        descriptionRes = R.string.about_credit_api_fawazahmed_desc,
        url = "https://github.com/fawazahmed0/currency-api",
    ),
    CreditEntry(
        name = "Frankfurter API (ECB)",
        sourceLabel = "api.frankfurter.dev",
        badge = "MIT",
        descriptionRes = R.string.about_credit_api_frankfurter_desc,
        url = "https://frankfurter.dev",
    ),
    CreditEntry(
        name = "Google Gemini API",
        sourceLabel = "generativelanguage.googleapis.com",
        badge = "BYOK",
        descriptionRes = R.string.about_credit_api_gemini_desc,
        url = "https://ai.google.dev",
    ),
    CreditEntry(
        name = "Google News RSS",
        sourceLabel = "news.google.com",
        badge = "RSS",
        descriptionRes = R.string.about_credit_api_google_news_desc,
        url = "https://news.google.com",
    ),
    CreditEntry(
        name = "Google Drive API",
        sourceLabel = "drive.googleapis.com",
        badge = "OAuth",
        descriptionRes = R.string.about_credit_api_google_drive_desc,
        url = "https://developers.google.com/drive",
    ),
    CreditEntry(
        name = "Gmail API",
        sourceLabel = "gmail.googleapis.com",
        badge = "Read-Only",
        descriptionRes = R.string.about_credit_api_gmail_desc,
        url = "https://developers.google.com/gmail/api",
    ),
    CreditEntry(
        name = "Microsoft Graph API",
        sourceLabel = "graph.microsoft.com",
        badge = "Read-Only",
        descriptionRes = R.string.about_credit_api_microsoft_graph_desc,
        url = "https://learn.microsoft.com/graph",
    ),
)

private val OpenSourceProjectCredits = listOf(
    CreditEntry(
        name = "theSVG Brand Icon Catalog",
        sourceLabel = "GLINCKER/thesvg",
        badge = "MIT",
        descriptionRes = R.string.about_credit_oss_thesvg_desc,
        url = "https://github.com/GLINCKER/thesvg",
    ),
    CreditEntry(
        name = "AndroidSVG",
        sourceLabel = "com.caverock:androidsvg-aar",
        badge = "Apache-2.0",
        descriptionRes = R.string.about_credit_oss_androidsvg_desc,
        url = "https://github.com/BigBadaboom/androidsvg",
    ),
    CreditEntry(
        name = "Coil & Coil SVG",
        sourceLabel = "io.coil-kt:coil-compose",
        badge = "Apache-2.0",
        descriptionRes = R.string.about_credit_oss_coil_desc,
        url = "https://github.com/coil-kt/coil",
    ),
    CreditEntry(
        name = "Kotlin & Kotlinx Serialization",
        sourceLabel = "JetBrains",
        badge = "Apache-2.0",
        descriptionRes = R.string.about_credit_oss_kotlin_desc,
        url = "https://github.com/Kotlin/kotlinx.serialization",
    ),
    CreditEntry(
        name = "Jetpack Compose & Material 3",
        sourceLabel = "androidx.compose",
        badge = "Apache-2.0",
        descriptionRes = R.string.about_credit_oss_compose_desc,
        url = "https://developer.android.com/jetpack/compose",
    ),
    CreditEntry(
        name = "AndroidX Jetpack Libraries",
        sourceLabel = "Window · Biometric · Security · WorkManager · AppFunctions",
        badge = "Apache-2.0",
        descriptionRes = R.string.about_credit_oss_androidx_desc,
        url = "https://developer.android.com/jetpack",
    ),
    CreditEntry(
        name = "AndroidX Room",
        sourceLabel = "androidx.room",
        badge = "Apache-2.0",
        descriptionRes = R.string.about_credit_oss_room_desc,
        url = "https://developer.android.com/training/data-storage/room",
    ),
    CreditEntry(
        name = "Material Components for Android",
        sourceLabel = "com.google.android.material",
        badge = "Apache-2.0",
        descriptionRes = R.string.about_credit_oss_material_desc,
        url = "https://github.com/material-components/material-components-android",
    ),
    CreditEntry(
        name = "Ktor Client",
        sourceLabel = "io.ktor:ktor-client-cio",
        badge = "Apache-2.0",
        descriptionRes = R.string.about_credit_oss_ktor_desc,
        url = "https://github.com/ktorio/ktor",
    ),
    CreditEntry(
        name = "Google Gson",
        sourceLabel = "com.google.code.gson",
        badge = "Apache-2.0",
        descriptionRes = R.string.about_credit_oss_gson_desc,
        url = "https://github.com/google/gson",
    ),
    CreditEntry(
        name = "LiteRT-LM",
        sourceLabel = "com.google.ai.edge.litertlm",
        badge = "Apache-2.0",
        descriptionRes = R.string.about_credit_oss_litertlm_desc,
        url = "https://github.com/google-ai-edge/LiteRT-LM",
    ),
    CreditEntry(
        name = "ML Kit GenAI Prompt API",
        sourceLabel = "com.google.mlkit:genai-prompt",
        badge = "Google APIs",
        descriptionRes = R.string.about_credit_oss_mlkit_desc,
        url = "https://developers.google.com/ml-kit/genai",
    ),
    CreditEntry(
        name = "Eclipse Angus Mail / Jakarta Mail",
        sourceLabel = "org.eclipse.angus:jakarta.mail",
        badge = "EPL-2.0",
        descriptionRes = R.string.about_credit_oss_angus_desc,
        url = "https://github.com/eclipse-ee4j/angus-mail",
    ),
    CreditEntry(
        name = "Google API Client & Drive Services",
        sourceLabel = "com.google.api-client · play-services-auth",
        badge = "Apache-2.0",
        descriptionRes = R.string.about_credit_oss_google_api_desc,
        url = "https://github.com/googleapis/google-api-java-client",
    ),
)

@Composable
private fun CreditsSheetContent(
    category: CreditsSheetCategory,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    val sheetScrollState = rememberScrollState()
    val isApiCategory = category == CreditsSheetCategory.THIRD_PARTY_APIS
    val items = if (isApiCategory) ThirdPartyApiCredits else OpenSourceProjectCredits

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(sheetScrollState)
            .padding(horizontal = spacing.md)
            .padding(bottom = spacing.lg),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(
                backgroundColor = if (isApiCategory) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
            ) {
                Icon(
                    imageVector = if (isApiCategory) Icons.Filled.Public else Icons.Filled.Extension,
                    contentDescription = null,
                    tint = if (isApiCategory) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                    modifier = Modifier.size(iconSizes.sm),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(
                        if (isApiCategory) {
                            R.string.about_credits_apis_title
                        } else {
                            R.string.about_credits_oss_title
                        },
                    ),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Box(
                    modifier = Modifier
                        .background(
                            if (isApiCategory) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                            },
                            RoundedCornerShape(radii.badge),
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (isApiCategory) {
                                R.string.about_credits_count_apis
                            } else {
                                R.string.about_credits_count_oss
                            },
                            items.size,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isApiCategory) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(spacing.sm))

        Text(
            text = stringResource(
                if (isApiCategory) {
                    R.string.about_credits_apis_sheet_desc
                } else {
                    R.string.about_credits_oss_sheet_desc
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(spacing.md))

        Column {
            items.forEachIndexed { index, entry ->
                AppGroupedCard(
                    onClick = { onOpenUrl(entry.url) },
                    isFirst = index == 0,
                    isLast = index == items.lastIndex,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.card),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .background(
                                        MaterialTheme.colorScheme.surfaceContainerHighest,
                                        RoundedCornerShape(radii.badge),
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = entry.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = stringResource(R.string.about_credits_open_link_cd, entry.name),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = entry.sourceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(entry.descriptionRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(spacing.md))

        Text(
            text = stringResource(R.string.about_credits_trademark_notice),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(spacing.md))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            AppTextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.about_privacy_dialog_close))
            }
        }
    }
}



