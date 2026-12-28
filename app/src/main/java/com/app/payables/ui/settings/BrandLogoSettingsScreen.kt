@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.app.payables.BuildConfig
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.ApiProvider
import com.app.payables.data.TheSVGCatalogService
import com.app.payables.data.TheSVGCatalogStats
import com.app.payables.data.TheSVGUpdateCheckResult
import com.app.payables.data.TheSVGUpdateOutcome
import com.app.payables.theme.*
import com.app.payables.util.BrandLogoProvider
import com.app.payables.util.LogoKitService
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat

@Composable
fun BrandLogoSettingsScreen(
    onBack: () -> Unit = {},
    onOpenAppApi: (() -> Unit)? = null,
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val uriHandler = LocalUriHandler.current
    val coroutineScope = rememberCoroutineScope()

    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember(app, context) { app?.settingsManager ?: SettingsManager(context) }
    val catalogService = remember(app, context, settingsManager) {
        app?.theSvgCatalogService ?: TheSVGCatalogService(context, settingsManager)
    }
    val integerFormatter = remember { NumberFormat.getIntegerInstance() }

    var selectedProvider by remember { mutableStateOf(settingsManager.getBrandLogoProvider()) }
    var catalogStats by remember { mutableStateOf(TheSVGCatalogStats()) }
    var isLoadingStats by remember { mutableStateOf(true) }

    var isCheckingUpdates by remember { mutableStateOf(false) }
    var isDownloadingUpdates by remember { mutableStateOf(false) }
    var downloadCompleted by remember { mutableIntStateOf(0) }
    var downloadTotal by remember { mutableIntStateOf(0) }
    var updateCheckResult by remember { mutableStateOf<TheSVGUpdateCheckResult?>(null) }
    var catalogStatusMessage by remember { mutableStateOf<String?>(null) }
    var catalogErrorMessage by remember { mutableStateOf<String?>(null) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    val savedCustomBrandfetchKey = remember { settingsManager.getCustomBrandfetchKey() }
    val hasBuiltInBrandfetch = remember {
        LogoKitService.sanitizeApiKey(BuildConfig.BRANDFETCH_API_KEY).isNotEmpty()
    }
    val effectiveBrandfetchKey = savedCustomBrandfetchKey.ifEmpty {
        LogoKitService.sanitizeApiKey(BuildConfig.BRANDFETCH_API_KEY)
    }
    val hasBrandfetchKey = effectiveBrandfetchKey.isNotEmpty()

    val usageTracker = remember(app) { app?.apiUsageTracker }
    val usageStatsMap by (usageTracker?.statsFlow?.collectAsState() ?: remember { mutableStateOf(emptyMap()) })
    val brandfetchStats = remember(usageStatsMap, effectiveBrandfetchKey) {
        usageTracker?.getStatsForKey(ApiProvider.BRANDFETCH, effectiveBrandfetchKey)
    }

    LaunchedEffect(catalogService) {
        val loaded = withContext(Dispatchers.IO) { catalogService.stats() }
        catalogStats = loaded
        isLoadingStats = false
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
                title = stringResource(R.string.brand_logos_title),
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
                text = stringResource(R.string.brand_logos_title),
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = stringResource(R.string.brand_logos_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.lg),
            )

            // 1. Default Icon Source
            AppSectionHeader(text = stringResource(R.string.brand_logos_section_source))
            BrandSourceOptionCard(
                title = stringResource(R.string.brand_logos_source_thesvg_title),
                subtitle = stringResource(R.string.brand_logos_source_thesvg_subtitle),
                icon = Icons.Filled.GridView,
                selected = selectedProvider == BrandLogoProvider.THE_SVG,
                isFirst = true,
                isLast = false,
                onClick = {
                    selectedProvider = BrandLogoProvider.THE_SVG
                    settingsManager.setBrandLogoProvider(BrandLogoProvider.THE_SVG)
                },
            )
            BrandSourceOptionCard(
                title = stringResource(R.string.brand_logos_source_brandfetch_title),
                subtitle = if (hasBrandfetchKey) {
                    stringResource(R.string.brand_logos_source_brandfetch_subtitle_ready)
                } else {
                    stringResource(R.string.brand_logos_source_brandfetch_subtitle_unconfigured)
                },
                icon = Icons.Filled.Cloud,
                selected = selectedProvider == BrandLogoProvider.BRANDFETCH,
                isFirst = false,
                isLast = true,
                onClick = {
                    selectedProvider = BrandLogoProvider.BRANDFETCH
                    settingsManager.setBrandLogoProvider(BrandLogoProvider.BRANDFETCH)
                },
            )

            Text(
                text = stringResource(R.string.brand_logos_source_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = spacing.sm),
            )

            Spacer(modifier = Modifier.height(spacing.section))

            // 2. Offline Brand Catalog (theSVG)
            AppSectionHeader(text = stringResource(R.string.brand_logos_section_offline_catalog))
            AppGroupedStaticCard(
                isFirst = true,
                isLast = true,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.card),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    if (catalogStats.totalBrandCount > 0 || isLoadingStats) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                ),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isLoadingStats) {
                                    stringResource(R.string.brand_logos_catalog_loading)
                                } else {
                                    stringResource(
                                        R.string.brand_logos_catalog_count_title,
                                        integerFormatter.format(catalogStats.totalBrandCount),
                                    )
                                },
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (!isLoadingStats) {
                                Text(
                                    text = if (catalogStats.updatedOverlayBrandCount > 0) {
                                        stringResource(
                                            R.string.brand_logos_catalog_count_with_updates,
                                            integerFormatter.format(catalogStats.bundledBrandCount),
                                            integerFormatter.format(catalogStats.updatedOverlayBrandCount),
                                            integerFormatter.format(catalogStats.totalVariantCount),
                                        )
                                    } else {
                                        stringResource(
                                            R.string.brand_logos_catalog_count_bundled,
                                            integerFormatter.format(catalogStats.totalVariantCount),
                                        )
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    if (catalogStats.lastCheckedAtMs > 0L) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.brand_logos_last_checked),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = formatCatalogTimestamp(catalogStats.lastCheckedAtMs),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    if (catalogStats.lastUpdatedAtMs > 0L) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.brand_logos_last_updated),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = formatCatalogTimestamp(catalogStats.lastUpdatedAtMs),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    if (isDownloadingUpdates && downloadTotal > 0) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.brand_logos_downloading_updates),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "$downloadCompleted / $downloadTotal",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            LinearProgressIndicator(
                                progress = {
                                    (downloadCompleted.toFloat() / downloadTotal.toFloat()).coerceIn(0f, 1f)
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    catalogErrorMessage?.let { errorMsg ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }

                    catalogStatusMessage?.let { statusMsg ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = statusMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    val pending = updateCheckResult
                    if (pending != null && pending.hasUpdates && !isDownloadingUpdates) {
                        AppButton(
                            onClick = {
                                isDownloadingUpdates = true
                                catalogErrorMessage = null
                                catalogStatusMessage = null
                                downloadCompleted = 0
                                downloadTotal = pending.newVariantCount
                                coroutineScope.launch {
                                    val downloaded = catalogService.downloadUpdates(pending) { done, total ->
                                        withContext(Dispatchers.Main) {
                                            downloadCompleted = done
                                            downloadTotal = total
                                        }
                                    }
                                    val updatedStats = withContext(Dispatchers.IO) { catalogService.stats() }
                                    isDownloadingUpdates = false
                                    catalogStats = updatedStats
                                    updateCheckResult = null
                                    if (downloaded > 0) {
                                        catalogStatusMessage = resources.getString(
                                            R.string.brand_logos_downloaded_success,
                                            downloaded,
                                        )
                                    } else {
                                        catalogErrorMessage = resources.getString(
                                            R.string.brand_logos_download_failed,
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (pending.newBrandCount > 0) {
                                    stringResource(
                                        R.string.brand_logos_download_new_brands,
                                        pending.newBrandCount,
                                        pending.newVariantCount,
                                    )
                                } else {
                                    stringResource(
                                        R.string.brand_logos_download_new_variants,
                                        pending.newVariantCount,
                                    )
                                },
                            )
                        }
                    }

                    AppButton(
                        onClick = {
                            isCheckingUpdates = true
                            catalogErrorMessage = null
                            catalogStatusMessage = null
                            updateCheckResult = null
                            coroutineScope.launch {
                                when (val outcome = catalogService.checkForUpdates()) {
                                    is TheSVGUpdateOutcome.Success -> {
                                        val refreshedStats = withContext(Dispatchers.IO) { catalogService.stats() }
                                        catalogStats = refreshedStats
                                        updateCheckResult = outcome.result
                                        catalogStatusMessage = when {
                                            !outcome.result.hasUpdates -> resources.getString(
                                                R.string.brand_logos_up_to_date,
                                                integerFormatter.format(refreshedStats.totalBrandCount),
                                            )
                                            outcome.result.newBrandCount > 0 -> resources.getString(
                                                R.string.brand_logos_found_new_brands,
                                                outcome.result.newBrandCount,
                                                outcome.result.newVariantCount,
                                            )
                                            else -> resources.getString(
                                                R.string.brand_logos_found_new_variants,
                                                outcome.result.newVariantCount,
                                            )
                                        }
                                    }
                                    is TheSVGUpdateOutcome.HttpError -> {
                                        catalogErrorMessage = resources.getString(
                                            R.string.brand_logos_update_error_http,
                                            outcome.statusCode,
                                        )
                                    }
                                    is TheSVGUpdateOutcome.DecodingFailed -> {
                                        catalogErrorMessage = resources.getString(
                                            R.string.brand_logos_update_error_parse,
                                        )
                                    }
                                    is TheSVGUpdateOutcome.NetworkError -> {
                                        catalogErrorMessage = resources.getString(
                                            R.string.brand_logos_update_error_network,
                                        )
                                    }
                                }
                                isCheckingUpdates = false
                            }
                        },
                        enabled = !isCheckingUpdates && !isDownloadingUpdates,
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (isCheckingUpdates) {
                            AppLoadingIndicator(modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.brand_logos_checking_updates))
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.brand_logos_check_updates))
                        }
                    }

                    if (catalogStats.updatedOverlayBrandCount > 0) {
                        AppTextButton(
                            onClick = { showResetConfirmDialog = true },
                            enabled = !isCheckingUpdates && !isDownloadingUpdates,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.brand_logos_reset_updates))
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { uriHandler.openUri(TheSVGCatalogService.GITHUB_CATALOG_URL) }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.brand_logos_thesvg_link),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.brand_logos_offline_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = spacing.sm),
            )

            Spacer(modifier = Modifier.height(spacing.section))

            // 3. Brandfetch API (Fallback / Secondary)
            AppSectionHeader(text = stringResource(R.string.brand_logos_section_brandfetch))
            AppGroupedStaticCard(
                isFirst = true,
                isLast = true,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.card),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    if (hasBrandfetchKey) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    },
                                ),
                        )
                        Text(
                            text = when {
                                savedCustomBrandfetchKey.isNotEmpty() ->
                                    stringResource(R.string.brand_logos_brandfetch_status_custom)
                                hasBuiltInBrandfetch ->
                                    stringResource(R.string.brand_logos_brandfetch_status_builtin)
                                else ->
                                    stringResource(R.string.brand_logos_brandfetch_status_none)
                            },
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    Text(
                        text = stringResource(R.string.brand_logos_brandfetch_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    val remoteQuota = brandfetchStats?.remoteQuota
                    if (hasBrandfetchKey && remoteQuota != null && remoteQuota.used != null && remoteQuota.limit != null && remoteQuota.limit > 0L) {
                        val used = remoteQuota.used
                        val limit = remoteQuota.limit
                        val remaining = remoteQuota.remaining
                        Text(
                            text = if (remaining != null && !remoteQuota.isApproximate) {
                                stringResource(
                                    R.string.app_api_usage_quota_progress,
                                    integerFormatter.format(used),
                                    integerFormatter.format(limit),
                                    integerFormatter.format(remaining),
                                )
                            } else {
                                stringResource(
                                    R.string.app_api_usage_quota_approx,
                                    integerFormatter.format(used),
                                    integerFormatter.format(limit),
                                )
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (onOpenAppApi != null) {
                        AppButton(
                            onClick = onOpenAppApi,
                            colors = ButtonDefaults.filledTonalButtonColors(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VpnKey,
                                contentDescription = null,
                                modifier = Modifier.size(iconSizes.xs),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (hasBrandfetchKey) {
                                        R.string.brand_logos_manage_in_app_api
                                    } else {
                                        R.string.brand_logos_add_key_in_app_api
                                    },
                                ),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }

    if (showResetConfirmDialog) {
        AppAlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = { Text(stringResource(R.string.brand_logos_reset_dialog_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.brand_logos_reset_dialog_message,
                        integerFormatter.format(catalogStats.bundledBrandCount),
                    ),
                )
            },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        showResetConfirmDialog = false
                        coroutineScope.launch {
                            val updatedStats = withContext(Dispatchers.IO) {
                                catalogService.resetDownloadedUpdates()
                                catalogService.stats()
                            }
                            catalogStats = updatedStats
                            updateCheckResult = null
                            catalogErrorMessage = null
                            catalogStatusMessage = resources.getString(R.string.brand_logos_reset_done)
                        }
                    },
                    tintColor = MaterialTheme.colorScheme.errorContainer,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.brand_logos_reset_confirm))
                }
            },
            dismissButton = {
                AppTextButton(onClick = { showResetConfirmDialog = false }) {
                    Text(stringResource(R.string.custom_icon_cancel))
                }
            },
        )
    }
}

@Composable
private fun BrandSourceOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    AppGroupedCard(
        onClick = onClick,
        selected = selected,
        isFirst = isFirst,
        isLast = isLast,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            AppIconBadge(
                backgroundColor = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(iconSizes.sm),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = if (selected) {
                        MaterialTheme.typography.titleMediumEmphasized
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RadioButton(
                selected = selected,
                onClick = null,
            )
        }
    }
}

private fun formatCatalogTimestamp(timestampMs: Long): String {
    return DateUtils.getRelativeTimeSpanString(
        timestampMs,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
}
