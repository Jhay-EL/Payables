@file:Suppress("AssignedValueIsNeverRead", "UseDestructuring")

package com.app.payables.ui

import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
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
import com.app.payables.theme.AppGroupedCard
import com.app.payables.theme.AppHeroTitle
import com.app.payables.theme.AppIconBadge
import com.app.payables.theme.AppIconButton
import com.app.payables.theme.AppSectionHeader
import com.app.payables.theme.AppTextButton
import com.app.payables.theme.AppTopBarScaffold
import com.app.payables.theme.LocalAdaptiveLayoutInfo
import com.app.payables.theme.LocalAppDimensions
import com.app.payables.theme.LocalDashboardTheme
import com.app.payables.theme.LocalUseFrostedGlassCards
import com.app.payables.theme.appBarScreenBottomPadding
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
                AppGroupedCard(
                    onClick = {},
                    enabled = false,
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
                AppGroupedCard(
                    onClick = {},
                    enabled = false,
                    isFirst = true,
                    isLast = true,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        val modeLabel = when (activeAnalysisMode) {
                            PriceIncreaseAnalysisMode.ON_DEVICE_NANO -> stringResource(R.string.price_tracker_mode_nano)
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
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(
                                        MaterialTheme.colorScheme.primaryContainer,
                                        RoundedCornerShape(radii.badge),
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = modeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Text(
                                text = if (lastScannedText != null) {
                                    stringResource(R.string.price_tracker_last_scanned, lastScannedText)
                                } else {
                                    stringResource(R.string.price_tracker_never_scanned)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (isScanning) {
                            val pulseTransition = rememberInfiniteTransition(label = "scanPulse")
                            val pulseScale by pulseTransition.animateFloat(
                                initialValue = 0.92f,
                                targetValue = 1.12f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(750, easing = FastOutSlowInEasing),
                                    repeatMode = RepeatMode.Reverse,
                                ),
                                label = "scanIconScale",
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Newspaper,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .graphicsLayer {
                                                scaleX = pulseScale
                                                scaleY = pulseScale
                                            },
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.price_tracker_scanning_progress,
                                            scanProgressCurrent.coerceAtLeast(1),
                                            scanProgressTotal.coerceAtLeast(1),
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                }
                                if (scanProgressTotal > 0) {
                                    LinearProgressIndicator(
                                        progress = {
                                            (scanProgressCurrent.toFloat() / scanProgressTotal.toFloat()).coerceIn(0f, 1f)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(CircleShape),
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(CircleShape),
                                    )
                                }
                            }
                        } else {
                            AppButton(
                                onClick = { runScan() },
                                modifier = Modifier.fillMaxWidth(),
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
                                )
                            }
                        }

                        if (!statusMessage.isNullOrBlank()) {
                            Text(
                                text = statusMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 2. Price Increase News Alerts
            Spacer(modifier = Modifier.height(spacing.section + 4.dp))
            AppSectionHeader(text = stringResource(R.string.price_tracker_section_alerts))
            if (activeAlerts.isEmpty()) {
                AppGroupedCard(
                    onClick = {},
                    enabled = false,
                    isFirst = true,
                    isLast = true,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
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
                    PriceIncreaseAlertCard(
                        alert = alert,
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
    isFirst: Boolean,
    isLast: Boolean,
    radiiBadge: androidx.compose.ui.unit.Dp,
    onOpenArticle: () -> Unit,
    onApplyPrice: () -> Unit,
    onDismiss: () -> Unit,
) {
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
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = alert.payableName,
                        style = MaterialTheme.typography.titleMedium,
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
                        .padding(horizontal = 10.dp, vertical = 4.dp),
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
                    )
                }
            }

            Text(
                text = alert.headline,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (alert.summary.isNotBlank() && !alert.summary.equals(alert.headline, ignoreCase = true)) {
                Text(
                    text = alert.summary,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = "${alert.sourceName} · $publishedLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppTextButton(
                    onClick = onApplyPrice,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.price_tracker_action_apply))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppTextButton(
                        onClick = onOpenArticle,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.price_tracker_action_read))
                    }
                    AppTextButton(
                        onClick = onDismiss,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.price_tracker_action_dismiss))
                    }
                }
            }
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
    val (spacing) = LocalAppDimensions.current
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

                val beforeColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
                val afterColor = MaterialTheme.colorScheme.error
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

                // Grouped Vertical Canvas Bar Chart
                val maxCost = displayItems.maxOfOrNull { (triple) -> maxOf(triple.second, triple.third) }?.coerceAtLeast(1.0) ?: 1.0
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp),
                ) {
                    val slotWidth = size.width / displayItems.size.coerceAtLeast(1)
                    val pairWidth = (slotWidth * 0.62f).coerceAtMost(56.dp.toPx())
                    val singleBarWidth = (pairWidth - 4.dp.toPx()) / 2f
                    val progress = animProgress.value

                    displayItems.forEachIndexed { idx, (triple) ->
                        val beforeH = ((triple.second / maxCost).toFloat().coerceIn(0.04f, 1f)) * size.height * progress
                        val afterH = ((triple.third / maxCost).toFloat().coerceIn(0.04f, 1f)) * size.height * progress
                        val startX = (idx * slotWidth) + ((slotWidth - pairWidth) / 2f)

                        drawRoundRect(
                            color = beforeColor,
                            topLeft = Offset(startX, size.height - beforeH),
                            size = Size(singleBarWidth, beforeH),
                            cornerRadius = CornerRadius(10f, 10f),
                        )
                        drawRoundRect(
                            color = afterColor,
                            topLeft = Offset(startX + singleBarWidth + 4.dp.toPx(), size.height - afterH),
                            size = Size(singleBarWidth, afterH),
                            cornerRadius = CornerRadius(10f, 10f),
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth()) {
                    displayItems.forEach { (triple, pct) ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = triple.first,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = String.format(Locale.US, "+%.0f%%", pct),
                                style = MaterialTheme.typography.labelSmall.withTabularNumbers(),
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold,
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.price_tracker_run_rate_baseline),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val currMo = CurrencyFormatter.formatCurrency(summary.currentMonthlyRunRate, mainCurrency, platformLocale)
                        val baseMo = CurrencyFormatter.formatCurrency(summary.originalMonthlyBaseline, mainCurrency, platformLocale)
                        Text(
                            text = "$baseMo -> $currMo/mo",
                            style = MaterialTheme.typography.labelMedium.withTabularNumbers(),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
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

            Text(
                text = stringResource(
                    R.string.price_tracker_ytd_monthly_chart_title,
                    summary.currentYear,
                    summary.previousYear,
                ),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )

            YtdMonthlyDualBarChart(
                points = summary.monthlyComparison,
                currentYear = summary.currentYear,
                previousYear = summary.previousYear,
            )
        }
    }
}

@Composable
private fun YtdMonthlyDualBarChart(
    points: List<YtdMonthComparisonPoint>,
    currentYear: Int,
    previousYear: Int,
) {
    val platformLocale = LocalLocale.current.platformLocale
    val currentColor = MaterialTheme.colorScheme.primary
    val previousColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
    val maxVal = points.maxOfOrNull { (_, currentYearAmount, previousYearAmount) ->
        maxOf(currentYearAmount, previousYearAmount)
    }?.coerceAtLeast(1.0) ?: 1.0
    val animProgress = remember { Animatable(0f) }

    LaunchedEffect(points) {
        animProgress.snapTo(0f)
        animProgress.animateTo(1f, tween(durationMillis = 750, easing = FastOutSlowInEasing))
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LegendDot(color = currentColor, label = currentYear.toString())
            LegendDot(color = previousColor, label = previousYear.toString())
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp),
        ) {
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

        Row(modifier = Modifier.fillMaxWidth()) {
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
