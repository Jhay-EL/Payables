@file:Suppress("AssignedValueIsNeverRead", "UseDestructuring")

package com.app.payables.ui

import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.data.PriceHikeImpactItem
import com.app.payables.data.PriceIncreaseAlert
import com.app.payables.data.PriceIncreaseAnalysisMode
import com.app.payables.data.SpendingInsightsCalculator
import com.app.payables.data.SpendingTimeframe
import com.app.payables.data.YtdComparisonSummary
import com.app.payables.data.YtdMonthComparisonPoint
import com.app.payables.theme.AdaptiveTabletopLayout
import com.app.payables.theme.AdaptiveTwoPaneLayout
import com.app.payables.theme.AppAlertDialog
import com.app.payables.theme.AppButton
import com.app.payables.theme.AppCollapsingTopBar
import com.app.payables.theme.AppFilledTonalIconButton
import com.app.payables.theme.AppGroupedCard
import com.app.payables.theme.AppGroupedStaticCard
import com.app.payables.theme.AppHeroTitle
import com.app.payables.theme.AppHoldMarqueeText
import com.app.payables.theme.AppIconBadge
import com.app.payables.theme.AppIconButton
import com.app.payables.theme.AppLoadingIndicator
import com.app.payables.theme.AppSectionHeader
import com.app.payables.theme.AppTextButton
import com.app.payables.theme.AppTopBarScaffold
import com.app.payables.theme.LocalAdaptiveLayoutInfo
import com.app.payables.theme.LocalAppDimensions
import com.app.payables.theme.LocalDashboardTheme
import com.app.payables.theme.LocalUseFrostedGlassCards
import com.app.payables.theme.appBarScreenBottomPadding
import com.app.payables.theme.contrastColorsFor
import com.app.payables.theme.frostedGlassCard
import com.app.payables.theme.rememberPinnedTopBarScrollBehavior
import com.app.payables.theme.rememberTitleFlingBehavior
import com.app.payables.theme.rememberTitleMagnetEffect
import com.app.payables.theme.rememberTitleTransitionState
import com.app.payables.theme.withTabularNumbers
import com.app.payables.theme.zeroCardElevation
import com.app.payables.util.CurrencyFormatter
import com.app.payables.util.LocalizedLabelMapper
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import kotlin.math.abs

private data class ProjectedNewsHikeBar(
    val title: String,
    val currentMonthlyMain: Double,
    val reportedMonthlyMain: Double,
    val percentIncrease: Double,
)

@Composable
fun PriceIncreaseTrackerScreen(
    onBack: () -> Unit = {},
    onOpenAiEngineSettings: () -> Unit = {},
) {
    val (spacing, radii, iconSizes, cardDimensions) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val platformLocale = LocalLocale.current.platformLocale
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val payableRepository = app?.payableRepository
    val categoryRepository = app?.categoryRepository
    val currencyExchangeRepository = app?.currencyExchangeRepository
    val trackerService = app?.priceIncreaseTrackerService
    val alertStore = app?.priceIncreaseAlertStore
    val coroutineScope = rememberCoroutineScope()

    var mainCurrency by remember { mutableStateOf(settingsManager.getDefaultCurrency()) }
    var lastScanMillis by remember { mutableLongStateOf(settingsManager.getPriceIncreaseLastScanMillis()) }
    var activeAnalysisMode by remember { mutableStateOf(PriceIncreaseAnalysisMode.LOCAL_HEURISTIC) }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        mainCurrency = settingsManager.getDefaultCurrency()
        lastScanMillis = settingsManager.getPriceIncreaseLastScanMillis()
        alertStore?.markAllRead()
        trackerService?.let {
            activeAnalysisMode = it.resolveAnalysisMode(settingsManager)
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                mainCurrency = settingsManager.getDefaultCurrency()
                lastScanMillis = settingsManager.getPriceIncreaseLastScanMillis()
                trackerService?.let { service ->
                    coroutineScope.launch {
                        activeAnalysisMode = service.resolveAnalysisMode(settingsManager)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val exchangeRates by remember(currencyExchangeRepository) {
        currencyExchangeRepository?.getAllRates() ?: flowOf(emptyList())
    }.collectAsState(initial = currencyExchangeRepository?.cachedRates ?: emptyList())
    val exchangeRatesByCode by remember(exchangeRates) {
        derivedStateOf { exchangeRates.associateBy(ExchangeRate::currencyCode) }
    }

    val rawAllPayables by remember(payableRepository) {
        payableRepository?.getAllPayables() ?: flowOf(emptyList())
    }.collectAsState(initial = payableRepository?.cachedPayables ?: emptyList())

    val allPayablesUi by remember(rawAllPayables, mainCurrency, exchangeRatesByCode) {
        derivedStateOf {
            rawAllPayables.map { it.toEnrichedPayableItemData(mainCurrency, exchangeRatesByCode) }
        }
    }

    val activeRecurringEntities by remember(rawAllPayables) {
        derivedStateOf {
            rawAllPayables.filter(::isActiveRecurringPayable)
        }
    }

    val storedAlerts by remember(alertStore) {
        alertStore?.alerts ?: flowOf(emptyList())
    }.collectAsState(initial = emptyList())

    val activeAlerts by remember(storedAlerts) {
        derivedStateOf { storedAlerts.filterNot(::isDismissedAlert) }
    }

    val ytdSummary by remember(allPayablesUi, mainCurrency) {
        derivedStateOf {
            SpendingInsightsCalculator.calculateYtdComparison(
                allPayables = allPayablesUi,
                mainCurrency = mainCurrency,
            )
        }
    }

    val recordedHikes by remember(allPayablesUi, mainCurrency) {
        derivedStateOf {
            SpendingInsightsCalculator.extractPriceHikeImpacts(
                allPayables = allPayablesUi,
                mainCurrency = mainCurrency,
            )
        }
    }

    val projectedNewsBars by remember(activeAlerts, allPayablesUi, mainCurrency, exchangeRatesByCode) {
        derivedStateOf {
            activeAlerts.asSequence()
                .mapNotNull { alert ->
                    buildProjectedNewsHikeBar(
                        alert = alert,
                        allPayablesUi = allPayablesUi,
                        mainCurrency = mainCurrency,
                        exchangeRatesByCode = exchangeRatesByCode,
                    )
                }
                .distinctBy(ProjectedNewsHikeBar::title)
                .toList()
        }
    }

    var isScanning by remember { mutableStateOf(value = false) }
    var scanProgressCurrent by remember { mutableIntStateOf(0) }
    var scanProgressTotal by remember { mutableIntStateOf(0) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var alertBeingApplied by remember { mutableStateOf<PriceIncreaseAlert?>(null) }
    var editPriceInput by remember { mutableStateOf("") }

    fun runScan() {
        if ((trackerService == null) || isScanning || rawAllPayables.isEmpty()) return
        isScanning = true
        scanProgressCurrent = 0
        scanProgressTotal = activeRecurringEntities.size
        statusMessage = null
        coroutineScope.launch {
            val (scannedServicesCount, _, newlyDiscoveredAlerts, analysisMode, scannedAtMillis) =
                trackerService.scanActivePayables(
                    allPayables = rawAllPayables,
                    settingsManager = settingsManager,
                ) { current, total ->
                    scanProgressCurrent = current
                    scanProgressTotal = total
                }
            lastScanMillis = scannedAtMillis
            activeAnalysisMode = analysisMode
            alertStore?.markAllRead()
            statusMessage = if (newlyDiscoveredAlerts.isEmpty()) {
                resources.getString(R.string.price_tracker_scan_complete_none, scannedServicesCount)
            } else {
                resources.getString(
                    R.string.price_tracker_scan_complete_found,
                    newlyDiscoveredAlerts.size,
                    scannedServicesCount,
                )
            }
            isScanning = false
        }
    }

    val scrollState = rememberScrollState()
    val secondaryScrollState = rememberScrollState()
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.price_tracker_title),
                titleTransitionState = titleTransitionState,
                scrollBehavior = topBarScrollBehavior,
                onBack = onBack,
                actions = {
                    AppIconButton(
                        onClick = onOpenAiEngineSettings,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = stringResource(R.string.advisor_cd_ai_engine_settings),
                        )
                    }
                    if (activeRecurringEntities.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(spacing.xs))
                        AppIconButton(
                            onClick = { runScan() },
                            enabled = !isScanning,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.price_tracker_cd_refresh),
                            )
                        }
                    }
                },
            )
        },
    ) { paddingValues ->
        val leftColumnContent: @Composable (Boolean) -> Unit = { showHeroTitle ->
            if (showHeroTitle) {
                AppHeroTitle(
                    text = stringResource(R.string.price_tracker_title),
                    titleTransitionState = titleTransitionState,
                )
            }

            // 1. Scanner Status & Trigger Card
            AppSectionHeader(text = stringResource(R.string.price_tracker_section_scanner))
            if (activeRecurringEntities.isEmpty()) {
                AppGroupedStaticCard(
                    isFirst = true,
                    isLast = true,
                ) {
                    Text(
                        text = stringResource(R.string.price_tracker_empty_payables),
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 23.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp),
                    )
                }
            } else {
                AppGroupedStaticCard(
                    isFirst = true,
                    isLast = true,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.card),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        val modeLabel = when (activeAnalysisMode) {
                            PriceIncreaseAnalysisMode.ON_DEVICE_NANO -> stringResource(R.string.price_tracker_mode_nano)
                            PriceIncreaseAnalysisMode.ON_DEVICE_LOCAL_MODEL -> stringResource(R.string.price_tracker_mode_local_model)
                            PriceIncreaseAnalysisMode.CLOUD_GEMINI -> stringResource(R.string.price_tracker_mode_cloud)
                            PriceIncreaseAnalysisMode.LOCAL_HEURISTIC -> stringResource(R.string.price_tracker_mode_local)
                        }
                        val lastScannedText = remember(lastScanMillis, platformLocale) {
                            if (lastScanMillis <= 0L) {
                                null
                            } else {
                                Instant.ofEpochMilli(lastScanMillis)
                                    .atZone(ZoneId.systemDefault())
                                    .format(DateTimeFormatter.ofPattern("MMM d, HH:mm", platformLocale))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppIconBadge(
                                backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Newspaper,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(iconSizes.sm),
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = modeLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                AppHoldMarqueeText(
                                    text = if (lastScannedText != null) {
                                        stringResource(R.string.price_tracker_last_scanned, lastScannedText)
                                    } else {
                                        stringResource(R.string.price_tracker_never_scanned)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (isScanning) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    AppLoadingIndicator(modifier = Modifier.size(28.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.price_tracker_scanning_progress,
                                            scanProgressCurrent.coerceAtLeast(1),
                                            scanProgressTotal.coerceAtLeast(1),
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                if (scanProgressTotal > 0) {
                                    LinearProgressIndicator(
                                        progress = {
                                            (scanProgressCurrent.toFloat() / scanProgressTotal.toFloat()).coerceIn(0f, 1f)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(CircleShape),
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(CircleShape),
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    )
                                }
                            }
                        } else {
                            AppButton(
                                onClick = { runScan() },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Newspaper,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (lastScanMillis > 0L) {
                                        stringResource(R.string.price_tracker_rescan)
                                    } else {
                                        stringResource(R.string.price_tracker_scan_now)
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }

                        if (!statusMessage.isNullOrBlank()) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                            ) {
                                Text(
                                    text = statusMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }

            // 2. Price Increase News Alerts
            Spacer(modifier = Modifier.height(spacing.section + 4.dp))
            AppSectionHeader(text = stringResource(R.string.price_tracker_section_alerts))
            if (activeAlerts.isEmpty()) {
                AppGroupedStaticCard(
                    isFirst = true,
                    isLast = true,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.card),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIconBadge(backgroundColor = MaterialTheme.colorScheme.primaryContainer) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(iconSizes.sm),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.price_tracker_no_alerts_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.price_tracker_no_alerts_subtitle),
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                activeAlerts.forEachIndexed { index, alert ->
                    val matchedPayable = remember(allPayablesUi, alert.payableId, alert.payableName) {
                        findPayableUiById(allPayablesUi, alert.payableId)
                            ?: allPayablesUi.firstOrNull { p -> p.name.equals(alert.payableName, ignoreCase = true) }
                    }
                    PriceIncreaseAlertCard(
                        alert = alert,
                        matchedPayable = matchedPayable,
                        isFirst = index == 0,
                        isLast = index == activeAlerts.lastIndex,
                        radiiBadge = radii.badge,
                        onOpenArticle = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, alert.sourceUrl.toUri()))
                            }
                        },
                        onApplyPrice = {
                            editPriceInput = alert.detectedNewPrice ?: alert.currentPrice
                            alertBeingApplied = alert
                        },
                    ) {
                        alertStore?.dismissAlert(alert.id)
                    }
                }
            }
        }

        val rightColumnContent: @Composable (Boolean) -> Unit = { addLeadingSpacer ->
            if (addLeadingSpacer) {
                Spacer(modifier = Modifier.height(spacing.section + 4.dp))
            }

            // 3. Price Hike Graph Card
            AppSectionHeader(text = stringResource(R.string.price_tracker_section_hike_graph))
            PriceHikeGraphCard(
                recordedHikes = recordedHikes,
                projectedNewsBars = projectedNewsBars,
                mainCurrency = mainCurrency,
                cardElevation = cardDimensions.elevation,
            )

            // 4. YTD Comparisons Card
            Spacer(modifier = Modifier.height(spacing.section + 4.dp))
            AppSectionHeader(text = stringResource(R.string.price_tracker_section_ytd))
            YtdComparisonCard(
                summary = ytdSummary,
                mainCurrency = mainCurrency,
                cardElevation = cardDimensions.elevation,
            )

            Spacer(modifier = Modifier.height(spacing.lg))
            Text(
                text = stringResource(R.string.price_tracker_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(horizontal = spacing.xs),
            )
            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }

        when {
            adaptiveInfo.isTabletop -> {
                AdaptiveTabletopLayout(
                    adaptiveInfo = adaptiveInfo,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = paddingValues.calculateTopPadding()),
                    topPane = {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = spacing.md)
                                .verticalScroll(scrollState),
                        ) {
                            Spacer(modifier = Modifier.height(spacing.sm))
                            leftColumnContent(false)
                            Spacer(modifier = Modifier.height(spacing.md))
                        }
                    },
                    bottomPane = {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = spacing.md)
                                .verticalScroll(secondaryScrollState),
                        ) {
                            Spacer(modifier = Modifier.height(spacing.sm))
                            rightColumnContent(false)
                        }
                    },
                )
            }
            adaptiveInfo.isDualPane -> {
                AdaptiveTwoPaneLayout(
                    adaptiveInfo = adaptiveInfo,
                    firstPaneWeight = 0.48f,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = paddingValues.calculateTopPadding()),
                    firstPane = {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = spacing.md)
                                .verticalScroll(
                                    state = scrollState,
                                    flingBehavior = titleFlingBehavior,
                                ),
                        ) {
                            leftColumnContent(true)
                            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
                        }
                    },
                    secondPane = {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = spacing.md)
                                .verticalScroll(secondaryScrollState),
                        ) {
                            Spacer(modifier = Modifier.height(spacing.md))
                            rightColumnContent(false)
                        }
                    },
                )
            }
            else -> {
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
                    leftColumnContent(true)
                    rightColumnContent(true)
                }
            }
        }
    }

    // Apply Detected Price Dialog
    val activeAlert = alertBeingApplied
    if (activeAlert != null) {
        val targetCurrency = activeAlert.detectedCurrency ?: activeAlert.currentCurrency
        AppAlertDialog(
            onDismissRequest = { alertBeingApplied = null },
            title = {
                Text(stringResource(R.string.price_tracker_apply_dialog_title, activeAlert.payableName))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(
                            R.string.price_tracker_apply_dialog_desc,
                            LocalizedLabelMapper.billingCycleLabel(context, activeAlert.billingCycle),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = editPriceInput,
                        onValueChange = { editPriceInput = it },
                        label = {
                            Text(stringResource(R.string.price_tracker_apply_amount_label, targetCurrency))
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        val targetPayable = findPayableById(rawAllPayables, activeAlert.payableId)
                        if ((targetPayable != null) && (trackerService != null) && (payableRepository != null)) {
                            coroutineScope.launch {
                                trackerService.applyDetectedPriceToPayable(
                                    payable = targetPayable,
                                    newAmountText = editPriceInput,
                                    newCurrency = targetCurrency,
                                    effectiveDate = LocalDate.now(),
                                    mainCurrency = mainCurrency,
                                    ratesByCode = exchangeRatesByCode,
                                    payableRepository = payableRepository,
                                    categoryRepository = categoryRepository,
                                )
                                alertStore?.dismissAlert(activeAlert.id)
                                alertBeingApplied = null
                            }
                        } else {
                            alertBeingApplied = null
                        }
                    },
                    enabled = (editPriceInput.toDoubleOrNull() ?: 0.0) > 0.0,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.price_tracker_apply_confirm))
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = { alertBeingApplied = null },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun PriceIncreaseAlertCard(
    alert: PriceIncreaseAlert,
    matchedPayable: PayableItemData?,
    isFirst: Boolean,
    isLast: Boolean,
    radiiBadge: androidx.compose.ui.unit.Dp,
    onOpenArticle: () -> Unit,
    onApplyPrice: () -> Unit,
    onDismiss: () -> Unit,
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val platformLocale = LocalLocale.current.platformLocale
    val publishedLabel = remember(alert.publishedAtMillis, platformLocale) {
        Instant.ofEpochMilli(alert.publishedAtMillis)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("MMM d, yyyy", platformLocale))
    }

    AppGroupedCard(
        onClick = onOpenArticle,
        isFirst = isFirst,
        isLast = isLast,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PayableAlertIconBadge(
                    matchedPayable = matchedPayable,
                    alertName = alert.payableName,
                    iconSize = iconSizes.sm,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = alert.payableName,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val metaLine = listOfNotNull(
                        alert.regionName?.takeIf { it.isNotBlank() },
                        alert.sourceName.takeIf { it.isNotBlank() },
                        publishedLabel,
                    ).joinToString(" · ")
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val currentFormatted = CurrencyFormatter.formatCurrency(
                    amountText = alert.currentPrice,
                    currencyCode = alert.currentCurrency,
                    locale = platformLocale,
                )
                val cycleShort = LocalizedLabelMapper.billingCycleShortLabel(alert.billingCycle)
                Box(
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.errorContainer,
                            RoundedCornerShape(radiiBadge),
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = if (alert.detectedNewPrice != null) {
                            val newFormatted = CurrencyFormatter.formatCurrency(
                                amountText = alert.detectedNewPrice,
                                currencyCode = alert.detectedCurrency ?: alert.currentCurrency,
                                locale = platformLocale,
                            )
                            "$currentFormatted -> $newFormatted"
                        } else {
                            stringResource(R.string.price_tracker_current_price, currentFormatted, cycleShort)
                        },
                        style = MaterialTheme.typography.labelSmall.withTabularNumbers(),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = alert.headline,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                if (alert.summary.isNotBlank() && !alert.summary.equals(alert.headline, ignoreCase = true)) {
                    Text(
                        text = alert.summary,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppButton(
                    onClick = onApplyPrice,
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    elevation = null,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.price_tracker_action_apply),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                AppButton(
                    onClick = onOpenArticle,
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.outlinedButtonColors(),
                    elevation = null,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.price_tracker_action_read),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                AppFilledTonalIconButton(
                    onClick = onDismiss,
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.price_tracker_cd_dismiss),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PayableAlertIconBadge(
    matchedPayable: PayableItemData?,
    alertName: String,
    iconSize: androidx.compose.ui.unit.Dp,
) {
    val customIconUri = matchedPayable?.customIconUri?.takeIf { it.isNotBlank() }
    var imageLoadFailed by remember(customIconUri) { mutableStateOf(false) }

    if ((matchedPayable != null) && (customIconUri != null) && !imageLoadFailed) {
        var imageModel by remember(customIconUri) { mutableStateOf<Any>(customIconUri.toUri()) }
        AppIconBadge(
            backgroundColor = matchedPayable.backgroundColor,
        ) {
            AsyncImage(
                model = imageModel,
                contentDescription = alertName,
                contentScale = ContentScale.Fit,
                onError = { _ ->
                    val currentModel = imageModel.toString()
                    when {
                        currentModel.contains("/symbol") -> {
                            imageModel = currentModel.replace("/symbol", "/icon")
                        }
                        currentModel.contains("/icon") -> {
                            imageModel = currentModel.replace("/icon", "/logo")
                        }
                        else -> {
                            imageLoadFailed = true
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
            )
        }
    } else if (matchedPayable != null) {
        val iconTint = contrastColorsFor(matchedPayable.backgroundColor).iconTint
        AppIconBadge(
            backgroundColor = matchedPayable.backgroundColor,
        ) {
            Icon(
                imageVector = matchedPayable.icon,
                contentDescription = alertName,
                tint = iconTint,
                modifier = Modifier.size(iconSize),
            )
        }
    } else {
        AppIconBadge(
            backgroundColor = MaterialTheme.colorScheme.errorContainer,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
private fun PriceHikeGraphCard(
    recordedHikes: List<PriceHikeImpactItem>,
    projectedNewsBars: List<ProjectedNewsHikeBar>,
    mainCurrency: String,
    cardElevation: androidx.compose.ui.unit.Dp,
) {
    val (spacing, radii) = LocalAppDimensions.current
    val platformLocale = LocalLocale.current.platformLocale
    val useFrostedGlass = LocalUseFrostedGlassCards.current
    val shape = MaterialTheme.shapes.largeIncreased

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (useFrostedGlass) Modifier.frostedGlassCard(shape = shape) else Modifier),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (useFrostedGlass) Color.Transparent else LocalDashboardTheme.current.cardContainerColor,
        ),
        elevation = if (useFrostedGlass) zeroCardElevation() else CardDefaults.cardElevation(defaultElevation = cardElevation),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Text(
                text = stringResource(R.string.price_tracker_hike_graph_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val hasRecorded = recordedHikes.isNotEmpty()
            val hasProjected = projectedNewsBars.isNotEmpty()

            if (!hasRecorded && !hasProjected) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.lg),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.price_tracker_hike_graph_empty),
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                val displayItems = remember(recordedHikes, projectedNewsBars) {
                    if (recordedHikes.isNotEmpty()) {
                        recordedHikes.asSequence().take(6).map { (payable, previousMonthlyMain, currentMonthlyMain, _, _, _, _, percentChange) ->
                            Triple(payable.name, previousMonthlyMain, currentMonthlyMain) to percentChange
                        }.toList()
                    } else {
                        projectedNewsBars.asSequence().take(6).map { (title, currentMonthlyMain, reportedMonthlyMain, percentIncrease) ->
                            Triple(title, currentMonthlyMain, reportedMonthlyMain) to percentIncrease
                        }.toList()
                    }
                }

                val beforeColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
                val afterColor = MaterialTheme.colorScheme.error
                val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)
                val animProgress = remember { Animatable(0f) }

                LaunchedEffect(displayItems) {
                    animProgress.snapTo(0f)
                    animProgress.animateTo(1f, tween(durationMillis = 750, easing = FastOutSlowInEasing))
                }

                // Legend
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LegendDot(
                        color = beforeColor,
                        label = stringResource(R.string.price_tracker_hike_legend_before),
                    )
                    LegendDot(
                        color = afterColor,
                        label = if (hasRecorded) {
                            stringResource(R.string.price_tracker_hike_legend_after)
                        } else {
                            stringResource(R.string.price_tracker_hike_legend_reported)
                        },
                    )
                }

                // Expressive horizontal Before-vs-After pill tracks (scales cleanly for 1..6 items)
                val maxCost = displayItems.maxOfOrNull { (triple) -> maxOf(triple.second, triple.third) }?.coerceAtLeast(1.0) ?: 1.0
                val progress = animProgress.value
                val cycleShortMonthly = LocalizedLabelMapper.billingCycleShortLabel("Monthly")

                Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                    displayItems.forEach { (triple, pct) ->
                        val (name, beforeMonthly, afterMonthly) = triple
                        val beforeFraction = ((beforeMonthly / maxCost).toFloat().coerceIn(0.06f, 1f)) * progress
                        val afterFraction = ((afterMonthly / maxCost).toFloat().coerceIn(0.06f, 1f)) * progress

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .background(
                                            MaterialTheme.colorScheme.errorContainer,
                                            RoundedCornerShape(radii.badge),
                                        )
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "+%.0f%%", pct),
                                        style = MaterialTheme.typography.labelSmall.withTabularNumbers(),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }

                            HikeComparisonPillRow(
                                fraction = beforeFraction,
                                amountText = "${CurrencyFormatter.formatCurrency(beforeMonthly, mainCurrency, platformLocale)}/$cycleShortMonthly",
                                trackColor = trackColor,
                                barBrush = Brush.horizontalGradient(
                                    colors = listOf(beforeColor.copy(alpha = 0.7f), beforeColor),
                                ),
                                amountColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            HikeComparisonPillRow(
                                fraction = afterFraction,
                                amountText = "${CurrencyFormatter.formatCurrency(afterMonthly, mainCurrency, platformLocale)}/$cycleShortMonthly",
                                trackColor = trackColor,
                                barBrush = Brush.horizontalGradient(
                                    colors = listOf(afterColor.copy(alpha = 0.75f), afterColor),
                                ),
                                amountColor = afterColor,
                            )
                        }
                    }
                }

                if (recordedHikes.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    val dateFmt = remember(platformLocale) {
                        DateTimeFormatter.ofPattern("MMM d, yyyy", platformLocale)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        recordedHikes.forEach { (payable, _, _, previousCycleRaw, previousCycleCurrency, currentCycleRaw, currentCycleCurrency, _, annualizedDeltaMain, effectiveDate) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = payable.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val prevStr = CurrencyFormatter.formatCurrency(previousCycleRaw, previousCycleCurrency, platformLocale)
                                    val currStr = CurrencyFormatter.formatCurrency(currentCycleRaw, currentCycleCurrency, platformLocale)
                                    Text(
                                        text = "$prevStr -> $currStr · ${effectiveDate.format(dateFmt)}",
                                        style = MaterialTheme.typography.bodySmall.withTabularNumbers(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = stringResource(
                                        R.string.price_tracker_annual_impact,
                                        CurrencyFormatter.formatCurrency(annualizedDeltaMain, mainCurrency, platformLocale),
                                    ),
                                    style = MaterialTheme.typography.labelMedium.withTabularNumbers(),
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HikeComparisonPillRow(
    fraction: Float,
    amountText: String,
    trackColor: Color,
    barBrush: Brush,
    amountColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(16.dp)
                .background(trackColor, MaterialTheme.shapes.medium),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(brush = barBrush, shape = MaterialTheme.shapes.medium),
            )
        }
        Text(
            text = amountText,
            style = MaterialTheme.typography.labelSmall.withTabularNumbers(),
            color = amountColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.End,
            modifier = Modifier.width(84.dp),
        )
    }
}

@Composable
private fun YtdComparisonCard(
    summary: YtdComparisonSummary,
    mainCurrency: String,
    cardElevation: androidx.compose.ui.unit.Dp,
) {
    val (spacing, radii) = LocalAppDimensions.current
    val platformLocale = LocalLocale.current.platformLocale
    val useFrostedGlass = LocalUseFrostedGlassCards.current
    val shape = MaterialTheme.shapes.largeIncreased

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (useFrostedGlass) Modifier.frostedGlassCard(shape = shape) else Modifier),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (useFrostedGlass) Color.Transparent else LocalDashboardTheme.current.cardContainerColor,
        ),
        elevation = if (useFrostedGlass) zeroCardElevation() else CardDefaults.cardElevation(defaultElevation = cardElevation),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                YtdMetricTile(
                    label = stringResource(R.string.price_tracker_ytd_current, summary.currentYear),
                    amount = summary.currentYearYtdTotal,
                    mainCurrency = mainCurrency,
                    modifier = Modifier.weight(1f),
                )
                YtdMetricTile(
                    label = stringResource(R.string.price_tracker_ytd_prior_same, summary.previousYear),
                    amount = summary.previousYearSamePeriodTotal,
                    mainCurrency = mainCurrency,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.price_tracker_ytd_prior_full,
                        summary.previousYear,
                        CurrencyFormatter.formatCurrency(summary.previousYearFullTotal, mainCurrency, platformLocale),
                    ),
                    style = MaterialTheme.typography.bodySmall.withTabularNumbers(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (summary.ytdDeltaPercent != null) {
                    val isUp = summary.ytdDeltaAmount > 0.0
                    val sign = if (summary.ytdDeltaAmount >= 0.0) "+" else "-"
                    val pillBg = if (isUp) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
                    val pillFg = if (isUp) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
                    Box(
                        modifier = Modifier
                            .background(pillBg, RoundedCornerShape(radii.badge))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = String.format(Locale.US, "%s%.1f%% YoY", sign, abs(summary.ytdDeltaPercent)),
                            style = MaterialTheme.typography.labelSmall.withTabularNumbers(),
                            color = pillFg,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // Run-Rate vs Original Baseline summary row
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.price_tracker_run_rate_baseline),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val currMo = CurrencyFormatter.formatCurrency(summary.currentMonthlyRunRate, mainCurrency, platformLocale)
                    val baseMo = CurrencyFormatter.formatCurrency(summary.originalMonthlyBaseline, mainCurrency, platformLocale)
                    Text(
                        text = "$baseMo -> $currMo/${LocalizedLabelMapper.billingCycleShortLabel("Monthly")}",
                        style = MaterialTheme.typography.titleSmall.withTabularNumbers(),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (summary.annualizedHikeImpact > 0.5) {
                            stringResource(
                                R.string.price_tracker_run_rate_impact_up,
                                CurrencyFormatter.formatCurrency(summary.annualizedHikeImpact, mainCurrency, platformLocale),
                            )
                        } else {
                            stringResource(R.string.price_tracker_run_rate_impact_even)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (summary.annualizedHikeImpact > 0.5) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            YtdMonthlyDualBarChart(
                points = summary.monthlyComparison,
                currentYear = summary.currentYear,
                previousYear = summary.previousYear,
                mainCurrency = mainCurrency,
            )
        }
    }
}

@Composable
private fun YtdMonthlyDualBarChart(
    points: List<YtdMonthComparisonPoint>,
    currentYear: Int,
    previousYear: Int,
    mainCurrency: String,
) {
    val platformLocale = LocalLocale.current.platformLocale
    val density = LocalDensity.current
    val currentColor = MaterialTheme.colorScheme.primary
    val previousColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val maxVal = points.maxOfOrNull { (_, currentYearAmount, previousYearAmount) ->
        maxOf(currentYearAmount, previousYearAmount)
    }?.coerceAtLeast(1.0) ?: 1.0
    val peakPoint = remember(points) {
        points.maxByOrNull { (_, currentYearAmount, _) -> currentYearAmount }
    }
    val animProgress = remember { Animatable(0f) }

    LaunchedEffect(points) {
        animProgress.snapTo(0f)
        animProgress.animateTo(1f, tween(durationMillis = 750, easing = FastOutSlowInEasing))
    }

    val yAxisLabels = remember(maxVal, mainCurrency, platformLocale) {
        val count = 4
        val showDecimals = maxVal < 10.0
        List(count) { idx ->
            val value = maxVal * (idx.toFloat() / (count - 1))
            CurrencyFormatter.formatCurrency(
                amount = value,
                currencyCode = mainCurrency,
                locale = platformLocale,
                showDecimals = showDecimals,
            )
        }
    }
    var yAxisWidthPx by remember { mutableIntStateOf(0) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(
                    R.string.price_tracker_ytd_monthly_chart_title,
                    currentYear,
                    previousYear,
                ),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            if ((peakPoint != null) && (peakPoint.currentYearAmount > 0.0)) {
                val peakMonth = remember(peakPoint.monthNumber, platformLocale) {
                    Month.of(peakPoint.monthNumber).getDisplayName(JavaTextStyle.SHORT, platformLocale)
                }
                Text(
                    text = stringResource(
                        R.string.price_tracker_ytd_peak,
                        peakMonth,
                        CurrencyFormatter.formatCurrency(peakPoint.currentYearAmount, mainCurrency, platformLocale),
                    ),
                    style = MaterialTheme.typography.labelSmall.withTabularNumbers(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LegendDot(color = currentColor, label = currentYear.toString())
            LegendDot(color = previousColor, label = previousYear.toString())
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp),
        ) {
            YtdChartYAxis(
                labels = yAxisLabels,
                modifier = Modifier
                    .onSizeChanged { yAxisWidthPx = it.width }
                    .padding(end = 8.dp),
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                val gridLines = 3
                for (i in 0..gridLines) {
                    val y = size.height * (i.toFloat() / gridLines)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = if (i < gridLines) dashEffect else null,
                    )
                }

                val slotWidth = size.width / points.size.coerceAtLeast(1)
                val pairWidth = (slotWidth * 0.72f).coerceAtMost(24.dp.toPx())
                val barWidth = (pairWidth - 2.dp.toPx()) / 2f
                val progress = animProgress.value

                points.forEachIndexed { idx, (_, currentYearAmount, previousYearAmount) ->
                    val prevH = if (previousYearAmount > 0.0) {
                        (previousYearAmount / maxVal).toFloat().coerceIn(0.04f, 1f) * size.height * progress
                    } else {
                        0f
                    }
                    val currH = if (currentYearAmount > 0.0) {
                        (currentYearAmount / maxVal).toFloat().coerceIn(0.04f, 1f) * size.height * progress
                    } else {
                        0f
                    }
                    val startX = (idx * slotWidth) + ((slotWidth - pairWidth) / 2f)

                    if (prevH > 0f) {
                        drawRoundRect(
                            color = previousColor,
                            topLeft = Offset(startX, size.height - prevH),
                            size = Size(barWidth, prevH),
                            cornerRadius = CornerRadius(6f, 6f),
                        )
                    }
                    if (currH > 0f) {
                        drawRoundRect(
                            color = currentColor,
                            topLeft = Offset(startX + barWidth + 2.dp.toPx(), size.height - currH),
                            size = Size(barWidth, currH),
                            cornerRadius = CornerRadius(6f, 6f),
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = with(density) { yAxisWidthPx.toDp() }),
        ) {
            points.forEach { (monthNumber) ->
                val monthLabel = remember(monthNumber, platformLocale) {
                    Month.of(monthNumber).getDisplayName(JavaTextStyle.NARROW, platformLocale)
                }
                Text(
                    text = monthLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun YtdChartYAxis(
    labels: List<String>,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelSmall,
) {
    Column(
        modifier = modifier.fillMaxHeight(),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.End,
    ) {
        labels.reversed().forEach { label ->
            Text(
                text = label,
                style = style.withTabularNumbers(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun YtdMetricTile(
    label: String,
    amount: Double,
    mainCurrency: String,
    modifier: Modifier = Modifier,
) {
    val platformLocale = LocalLocale.current.platformLocale
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = CurrencyFormatter.formatCurrency(amount, mainCurrency, platformLocale),
                style = MaterialTheme.typography.titleMediumEmphasized.withTabularNumbers(),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LegendDot(
    color: Color,
    label: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(color, MaterialTheme.shapes.extraSmall),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun buildProjectedNewsHikeBar(
    alert: PriceIncreaseAlert,
    allPayablesUi: List<PayableItemData>,
    mainCurrency: String,
    exchangeRatesByCode: Map<String, ExchangeRate>,
): ProjectedNewsHikeBar? {
    val newPriceStr = alert.detectedNewPrice ?: return null
    val newAmount = newPriceStr.toDoubleOrNull() ?: return null
    val payable = findPayableUiById(allPayablesUi, alert.payableId) ?: return null
    val currentMonthly = SpendingInsightsCalculator.monthlyEquivalentCost(payable)
    if (currentMonthly <= 0.0) return null

    val targetCurrency = (alert.detectedCurrency ?: payable.currency).trim().uppercase()
    if (!targetCurrency.equals(payable.currency.trim(), ignoreCase = true)) {
        return null
    }
    val convertedNew = if (targetCurrency == mainCurrency.trim().uppercase()) {
        newAmount
    } else {
        Payable.resolveCurrencyConversion(
            amount = newAmount,
            fromCurrency = targetCurrency,
            mainCurrency = mainCurrency,
            ratesByCode = exchangeRatesByCode,
        )?.convertedPrice ?: return null
    }
    val newMonthly = SpendingInsightsCalculator.scaleAmountForTimeframe(
        amountValue = convertedNew,
        billingCycle = payable.billingCycle,
        timeframe = SpendingTimeframe.Monthly,
        isRecurring = true,
    )
    if (newMonthly <= (currentMonthly + 0.01)) return null
    val pct = ((newMonthly - currentMonthly) / currentMonthly) * 100.0
    return ProjectedNewsHikeBar(
        title = payable.name,
        currentMonthlyMain = currentMonthly,
        reportedMonthlyMain = newMonthly,
        percentIncrease = pct,
    )
}

private fun isActiveRecurringPayable(payable: Payable): Boolean =
    !payable.isPaused && !payable.isFinished && payable.isRecurring

private fun isDismissedAlert(alert: PriceIncreaseAlert): Boolean = alert.isDismissed

private fun findPayableById(payables: List<Payable>, id: String): Payable? {
    for (payable in payables) {
        if (payable.id == id) return payable
    }
    return null
}

private fun findPayableUiById(payables: List<PayableItemData>, id: String): PayableItemData? {
    for (payable in payables) {
        if (payable.id == id) return payable
    }
    return null
}
