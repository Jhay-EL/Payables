@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.BreakdownDimension
import com.app.payables.data.CustomPaymentMethod
import com.app.payables.data.ExchangeRate
import com.app.payables.data.ForecastTrend
import com.app.payables.data.HistoricalSpendSummary
import com.app.payables.data.MonthlyCashFlowPoint
import com.app.payables.data.PausedAndExpiringSummary
import com.app.payables.data.Payable
import com.app.payables.data.PriceChangeInsight
import com.app.payables.data.RankedCostType
import com.app.payables.data.RankedPayable
import com.app.payables.data.SpendingInsightsCalculator
import com.app.payables.data.SpendingTimeframe
import com.app.payables.theme.AdaptiveCenteredContainer
import com.app.payables.theme.AdaptiveTabletopLayout
import com.app.payables.theme.AdaptiveTwoColumnRow
import com.app.payables.theme.AdaptiveTwoPaneLayout
import com.app.payables.theme.AppCollapsingTopBar
import com.app.payables.theme.AppConnectedButtonGroup
import com.app.payables.theme.AppHeroTitle
import com.app.payables.theme.AppHoldMarqueeText
import com.app.payables.theme.AppIconButton
import com.app.payables.theme.AppLoadingIndicator
import com.app.payables.theme.AppOverflowMenu
import com.app.payables.theme.AppOverflowMenuItem
import com.app.payables.theme.AppSectionHeader
import com.app.payables.theme.AppTextButton
import com.app.payables.theme.AppTheme
import com.app.payables.theme.AppTopBarScaffold
import com.app.payables.theme.AppTransitions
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
import com.app.payables.util.storedColorToComposeColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

private enum class InsightsSubScreen {
    Overview,
    ViewPayable,
    EditPayable,
}

private data class BreakdownDisplayItem(
    val key: String,
    val displayName: String,
    val amount: Double,
    val color: Color,
    val percentage: Int,
)

private val fallbackPalette = listOf(
    Color(0xFF42A5F5),
    Color(0xFF66BB6A),
    Color(0xFFFFA726),
    Color(0xFFAB47BC),
    Color(0xFF26A69A),
    Color(0xFFEC407A),
    Color(0xFF7E57C2),
)

@Composable
fun InsightsScreen(
    onBack: () -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as PayablesApplication
    val payableRepository = app.payableRepository
    val categoryRepository = app.categoryRepository
    val customPaymentMethodRepository = app.customPaymentMethodRepository
    val currencyExchangeRepository = app.currencyExchangeRepository
    val settingsManager = remember { SettingsManager(context) }
    val mainCurrency = settingsManager.getDefaultCurrency()
    val coroutineScope = rememberCoroutineScope()

    var spendingTimeframe by rememberSaveable { mutableStateOf(SpendingTimeframe.Monthly) }
    var avgCostTimeframe by rememberSaveable { mutableStateOf(SpendingTimeframe.Monthly) }
    var breakdownDimension by rememberSaveable { mutableStateOf(BreakdownDimension.Category) }
    var isRefreshingRates by remember { mutableStateOf(false) }

    var selectedPayableId by rememberSaveable { mutableStateOf<String?>(null) }
    var showEditPayable by rememberSaveable { mutableStateOf(false) }
    var editPayableSessionId by rememberSaveable { mutableIntStateOf(0) }

    // Ensure exchange rates are loaded when screen opens
    LaunchedEffect(mainCurrency) {
        currencyExchangeRepository.ensureRatesUpdated(mainCurrency)
    }

    val exchangeRates by currencyExchangeRepository.getAllRates().collectAsState(initial = emptyList())
    val exchangeRatesByCode: Map<String, ExchangeRate> by remember(exchangeRates) {
        derivedStateOf { exchangeRates.associateBy { (currencyCode) -> currencyCode } }
    }

    val avgCost by remember(avgCostTimeframe, mainCurrency, exchangeRatesByCode) {
        payableRepository.getAverageCostConverted(avgCostTimeframe, mainCurrency, exchangeRatesByCode)
    }.collectAsState(initial = 0.0)

    val categories by categoryRepository.getAllCategories().collectAsState(initial = emptyList())
    val customPaymentMethods by customPaymentMethodRepository.getAllCustomPaymentMethods().collectAsState(initial = emptyList())

    // Observe all payables (null until initial emission) so history, paused savings, and active metrics share one source
    val rawAllPayables by payableRepository.getAllPayables().collectAsState(initial = null)

    val allPayables: List<PayableItemData>? by remember(rawAllPayables, mainCurrency, exchangeRatesByCode) {
        derivedStateOf {
            rawAllPayables?.map { entity ->
                entity.toEnrichedPayableItemData(mainCurrency, exchangeRatesByCode)
            }
        }
    }

    val activePayables: List<PayableItemData>? by remember(allPayables) {
        derivedStateOf {
            allPayables?.filter { !it.isPaused && !it.isFinished }
        }
    }

    val breakdownMap: Map<String, Double>? by remember(activePayables, breakdownDimension, spendingTimeframe) {
        derivedStateOf {
            activePayables?.let {
                SpendingInsightsCalculator.calculateBreakdown(it, breakdownDimension, spendingTimeframe)
            }
        }
    }

    val topFiveMostExpensive: List<RankedPayable>? by remember(activePayables) {
        derivedStateOf {
            activePayables?.let { SpendingInsightsCalculator.topExpensivePayables(it, limit = 5) }
        }
    }

    val historicalSummary: HistoricalSpendSummary? by remember(allPayables) {
        derivedStateOf {
            allPayables?.let { SpendingInsightsCalculator.calculateHistoricalSpend(it) }
        }
    }

    val recentPriceChanges: List<PriceChangeInsight> by remember(allPayables, mainCurrency) {
        derivedStateOf {
            allPayables?.let {
                SpendingInsightsCalculator.extractRecentPriceChanges(it, mainCurrency = mainCurrency, limit = 5)
            } ?: emptyList()
        }
    }

    val pausedAndExpiring: PausedAndExpiringSummary? by remember(allPayables) {
        derivedStateOf {
            allPayables?.let { SpendingInsightsCalculator.calculatePausedAndExpiring(it) }
        }
    }

    val unconvertedCount by remember(activePayables, mainCurrency) {
        derivedStateOf {
            activePayables?.let { SpendingInsightsCalculator.countUnconvertedPayables(it, mainCurrency) } ?: 0
        }
    }

    val selectedPayable by remember(allPayables, selectedPayableId) {
        derivedStateOf {
            selectedPayableId?.let { id -> allPayables?.find { it.id == id } }
        }
    }
    var lastViewedPayable by remember { mutableStateOf<PayableItemData?>(null) }
    SideEffect {
        val current = selectedPayable
        if (current != null) {
            lastViewedPayable = current
        }
    }

    val activeSubScreen = when {
        showEditPayable && (selectedPayableId != null) -> InsightsSubScreen.EditPayable
        selectedPayableId != null -> InsightsSubScreen.ViewPayable
        else -> InsightsSubScreen.Overview
    }

    BackHandler(enabled = activeSubScreen != InsightsSubScreen.Overview) {
        if (showEditPayable) {
            showEditPayable = false
        } else {
            selectedPayableId = null
        }
    }

    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val subScreenSaveableStateHolder = rememberSaveableStateHolder()

    LaunchedEffect(activeSubScreen) {
        delay(350.milliseconds)
        if (activeSubScreen != InsightsSubScreen.EditPayable) {
            subScreenSaveableStateHolder.removeState(InsightsSubScreen.EditPayable)
        }
    }

    val overviewContent: @Composable (Boolean) -> Unit = { forceSingleColumn ->
        val summaryTitle = when (avgCostTimeframe) {
            SpendingTimeframe.Daily -> stringResource(R.string.insights_average_daily_cost)
            SpendingTimeframe.Weekly -> stringResource(R.string.insights_average_weekly_cost)
            SpendingTimeframe.Monthly -> stringResource(R.string.insights_average_monthly_cost)
            SpendingTimeframe.Yearly -> stringResource(R.string.insights_average_yearly_cost)
        }
        InsightsScreenContent(
            onBack = onBack,
            summaryTitle = summaryTitle,
            avgCost = avgCost,
            avgCostTimeframe = avgCostTimeframe,
            breakdownMap = breakdownMap,
            breakdownDimension = breakdownDimension,
            onBreakdownDimensionSelected = { breakdownDimension = it },
            categories = categories,
            customPaymentMethods = customPaymentMethods,
            topFiveMostExpensive = topFiveMostExpensive,
            activePayables = activePayables,
            historicalSummary = historicalSummary,
            recentPriceChanges = recentPriceChanges,
            pausedAndExpiring = pausedAndExpiring,
            unconvertedCount = unconvertedCount,
            isRefreshingRates = isRefreshingRates,
            onRefreshRates = {
                if (!isRefreshingRates) {
                    isRefreshingRates = true
                    coroutineScope.launch {
                        try {
                            currencyExchangeRepository.refreshRates(mainCurrency)
                        } finally {
                            isRefreshingRates = false
                        }
                    }
                }
            },
            onPayableClick = { payable ->
                lastViewedPayable = payable
                selectedPayableId = payable.id
            },
            onTimeframeSelected = { spendingTimeframe = it },
            onAvgCostTimeframeSelected = { avgCostTimeframe = it },
            spendingTimeframe = spendingTimeframe,
            mainCurrency = mainCurrency,
            forceSingleColumn = forceSingleColumn,
        )
    }

    val detailSubScreenContent: @Composable (InsightsSubScreen) -> Unit = { subScreen ->
        when (subScreen) {
            InsightsSubScreen.Overview -> overviewContent(false)
            InsightsSubScreen.ViewPayable -> {
                val displayPayable = selectedPayable ?: lastViewedPayable
                if (displayPayable != null) {
                    ViewPayableScreen(
                        payable = displayPayable,
                        customPaymentMethodRepository = customPaymentMethodRepository,
                        onBack = { selectedPayableId = null },
                        onEdit = {
                            editPayableSessionId++
                            showEditPayable = true
                        },
                        onDuplicate = {
                            coroutineScope.launch {
                                payableRepository.duplicatePayable(displayPayable.id, categoryRepository)?.let { duplicated ->
                                    lastViewedPayable = duplicated.toEnrichedPayableItemData(mainCurrency, exchangeRatesByCode)
                                    selectedPayableId = duplicated.id
                                }
                            }
                        },
                        onMarkAsPaid = {
                            coroutineScope.launch {
                                payableRepository.markAsPaid(displayPayable.id, categoryRepository)?.let { updated ->
                                    lastViewedPayable = updated.toEnrichedPayableItemData(mainCurrency, exchangeRatesByCode)
                                }
                            }
                        },
                        onMarkAsUnpaid = {
                            coroutineScope.launch {
                                payableRepository.markAsUnpaid(displayPayable.id, categoryRepository)?.let { updated ->
                                    lastViewedPayable = updated.toEnrichedPayableItemData(mainCurrency, exchangeRatesByCode)
                                }
                            }
                        },
                        onPause = {
                            selectedPayableId = null
                            coroutineScope.launch {
                                payableRepository.pausePayable(displayPayable.id, categoryRepository)
                            }
                        },
                        onUnpause = {
                            selectedPayableId = null
                            coroutineScope.launch {
                                payableRepository.unpausePayable(displayPayable.id, categoryRepository)
                            }
                        },
                        onFinish = {
                            selectedPayableId = null
                            coroutineScope.launch {
                                payableRepository.finishPayable(displayPayable.id, categoryRepository)
                            }
                        },
                        onUnfinish = {
                            selectedPayableId = null
                            coroutineScope.launch {
                                payableRepository.unfinishPayable(displayPayable.id, categoryRepository)
                            }
                        },
                        onDelete = {
                            selectedPayableId = null
                            coroutineScope.launch {
                                payableRepository.deletePayable(displayPayable.id, categoryRepository)
                            }
                        },
                    )
                } else {
                    LaunchedEffect(Unit) {
                        selectedPayableId = null
                    }
                }
            }
            InsightsSubScreen.EditPayable -> {
                val editingPayable = selectedPayable ?: lastViewedPayable
                AddPayableScreen(
                    onBack = { showEditPayable = false },
                    onSave = { savedPayable ->
                        if (savedPayable != null) {
                            lastViewedPayable = savedPayable.toEnrichedPayableItemData(mainCurrency, exchangeRatesByCode)
                            selectedPayableId = savedPayable.id
                        }
                        showEditPayable = false
                    },
                    payableRepository = payableRepository,
                    categoryRepository = categoryRepository,
                    customPaymentMethodRepository = customPaymentMethodRepository,
                    editingPayable = editingPayable,
                    formKey = "${editingPayable?.id ?: selectedPayableId ?: "new"}_$editPayableSessionId",
                )
            }
        }
    }

    if (adaptiveInfo.isDualPane && activeSubScreen != InsightsSubScreen.Overview) {
        AdaptiveTwoPaneLayout(
            adaptiveInfo = adaptiveInfo,
            firstPaneWeight = 0.5f,
            firstPane = { overviewContent(true) },
            secondPane = {
                AnimatedContent(
                    targetState = activeSubScreen,
                    transitionSpec = AppTransitions.subScreenSharedAxisHorizontal(
                        isForward = { initial, target -> target.ordinal > initial.ordinal },
                    ),
                    contentKey = { it },
                    modifier = Modifier.fillMaxSize(),
                    label = "InsightsRightPaneTransition",
                ) { subScreen ->
                    subScreenSaveableStateHolder.SaveableStateProvider(subScreen) {
                        detailSubScreenContent(subScreen)
                    }
                }
            },
        )
    } else {
        AnimatedContent(
            targetState = activeSubScreen,
            transitionSpec = AppTransitions.subScreenSharedAxisHorizontal(
                isForward = { initial, target -> target.ordinal > initial.ordinal },
            ),
            contentKey = { it },
            modifier = Modifier.fillMaxSize(),
            label = "InsightsSubScreenTransition",
        ) { subScreen ->
            subScreenSaveableStateHolder.SaveableStateProvider(subScreen) {
                detailSubScreenContent(subScreen)
            }
        }
    }
}

@Composable
fun InsightsScreenContent(
    onBack: () -> Unit,
    summaryTitle: String,
    avgCost: Double,
    avgCostTimeframe: SpendingTimeframe,
    breakdownMap: Map<String, Double>?,
    breakdownDimension: BreakdownDimension = BreakdownDimension.Category,
    onBreakdownDimensionSelected: (BreakdownDimension) -> Unit = {},
    categories: List<CategoryData>,
    customPaymentMethods: List<CustomPaymentMethod> = emptyList(),
    topFiveMostExpensive: List<RankedPayable>?,
    activePayables: List<PayableItemData>? = emptyList(),
    historicalSummary: HistoricalSpendSummary? = null,
    recentPriceChanges: List<PriceChangeInsight> = emptyList(),
    pausedAndExpiring: PausedAndExpiringSummary? = null,
    unconvertedCount: Int = 0,
    isRefreshingRates: Boolean = false,
    onRefreshRates: () -> Unit = {},
    onPayableClick: (PayableItemData) -> Unit = {},
    onTimeframeSelected: (SpendingTimeframe) -> Unit,
    onAvgCostTimeframeSelected: (SpendingTimeframe) -> Unit,
    spendingTimeframe: SpendingTimeframe,
    mainCurrency: String = "EUR",
    forceSingleColumn: Boolean = false,
) {
    val (spacing) = LocalAppDimensions.current
    val context = LocalContext.current
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val useTwoColumnCards = adaptiveInfo.isDualPane && !forceSingleColumn
    val listState = rememberLazyListState()
    val titleTransitionState = rememberTitleTransitionState(lazyListState = listState)
    rememberTitleMagnetEffect(lazyListState = listState)
    val titleFlingBehavior = rememberTitleFlingBehavior(lazyListState = listState)
    val scrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = scrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.insights_title),
                titleTransitionState = titleTransitionState,
                scrollBehavior = scrollBehavior,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
        if (adaptiveInfo.isTabletop) {
            AdaptiveTabletopLayout(
                adaptiveInfo = adaptiveInfo,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = paddingValues.calculateTopPadding()),
                topPane = {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = spacing.md, vertical = spacing.sm),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        SummaryCard(
                            title = summaryTitle,
                            amount = avgCost,
                            mainCurrency = mainCurrency,
                        )
                        AppConnectedButtonGroup(
                            options = SpendingTimeframe.entries,
                            selectedOption = avgCostTimeframe,
                            onOptionSelected = onAvgCostTimeframeSelected,
                            label = { LocalizedLabelMapper.billingCycleLabel(context, it.name) },
                            showCheckmarkOnSelected = false,
                            modifier = Modifier.padding(top = spacing.md),
                        )
                    }
                },
                bottomPane = {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = spacing.md,
                            end = spacing.md,
                            top = spacing.sm,
                            bottom = appBarScreenBottomPadding(),
                        ),
                    ) {
                        if (unconvertedCount > 0) {
                            item {
                                UnconvertedRatesBanner(
                                    unconvertedCount = unconvertedCount,
                                    isRefreshingRates = isRefreshingRates,
                                    onRefreshRates = onRefreshRates,
                                )
                            }
                        }
                        item {
                            SpendingBreakdownCard(
                                breakdownMap = breakdownMap,
                                breakdownDimension = breakdownDimension,
                                onBreakdownDimensionSelected = onBreakdownDimensionSelected,
                                categories = categories,
                                customPaymentMethods = customPaymentMethods,
                                activePayables = activePayables.orEmpty(),
                                onPayableClick = onPayableClick,
                                onTimeframeSelected = onTimeframeSelected,
                                spendingTimeframe = spendingTimeframe,
                                mainCurrency = mainCurrency,
                            )
                        }
                        item {
                            SpendingForecastCard(
                                payables = activePayables,
                                mainCurrency = mainCurrency,
                            )
                        }
                        if (historicalSummary != null) {
                            item {
                                SpendingHistoryCard(
                                    summary = historicalSummary,
                                    recentPriceChanges = recentPriceChanges,
                                    mainCurrency = mainCurrency,
                                    onPayableClick = onPayableClick,
                                )
                            }
                        }
                        if ((pausedAndExpiring != null) && ((pausedAndExpiring.pausedCount > 0) || pausedAndExpiring.expiringSoon.isNotEmpty())) {
                            item {
                                PausedAndExpiringCard(
                                    summary = pausedAndExpiring,
                                    mainCurrency = mainCurrency,
                                    onPayableClick = onPayableClick,
                                )
                            }
                        }
                        item {
                            TopFiveCard(
                                topFivePayables = topFiveMostExpensive,
                                mainCurrency = mainCurrency,
                                onPayableClick = onPayableClick,
                            )
                        }
                    }
                },
            )
        } else {
            LazyColumn(
                state = listState,
                flingBehavior = titleFlingBehavior,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = paddingValues.calculateTopPadding()),
                contentPadding = PaddingValues(
                    start = spacing.md,
                    end = spacing.md,
                    top = spacing.default,
                    bottom = appBarScreenBottomPadding(),
                ),
            ) {
                item {
                    AppHeroTitle(
                        text = stringResource(R.string.insights_title),
                        titleTransitionState = titleTransitionState,
                    )
                }

                item {
                    AdaptiveCenteredContainer(maxWidth = 720.dp) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SummaryCard(
                                title = summaryTitle,
                                amount = avgCost,
                                mainCurrency = mainCurrency,
                            )
                            AppConnectedButtonGroup(
                                options = SpendingTimeframe.entries,
                                selectedOption = avgCostTimeframe,
                                onOptionSelected = onAvgCostTimeframeSelected,
                                label = { LocalizedLabelMapper.billingCycleLabel(context, it.name) },
                                showCheckmarkOnSelected = false,
                                modifier = Modifier.padding(top = spacing.md),
                            )
                        }
                    }
                }

                if (unconvertedCount > 0) {
                    item {
                        UnconvertedRatesBanner(
                            unconvertedCount = unconvertedCount,
                            isRefreshingRates = isRefreshingRates,
                            onRefreshRates = onRefreshRates,
                        )
                    }
                }

                if (useTwoColumnCards) {
                    item {
                        AdaptiveTwoColumnRow(
                            adaptiveInfo = adaptiveInfo,
                            first = {
                                SpendingBreakdownCard(
                                    breakdownMap = breakdownMap,
                                    breakdownDimension = breakdownDimension,
                                    onBreakdownDimensionSelected = onBreakdownDimensionSelected,
                                    categories = categories,
                                    customPaymentMethods = customPaymentMethods,
                                    activePayables = activePayables.orEmpty(),
                                    onPayableClick = onPayableClick,
                                    onTimeframeSelected = onTimeframeSelected,
                                    spendingTimeframe = spendingTimeframe,
                                    mainCurrency = mainCurrency,
                                )
                            },
                            second = {
                                SpendingForecastCard(
                                    payables = activePayables,
                                    mainCurrency = mainCurrency,
                                )
                            },
                        )
                    }

                    item {
                        AdaptiveTwoColumnRow(
                            adaptiveInfo = adaptiveInfo,
                            first = {
                                Column {
                                    if (historicalSummary != null) {
                                        SpendingHistoryCard(
                                            summary = historicalSummary,
                                            recentPriceChanges = recentPriceChanges,
                                            mainCurrency = mainCurrency,
                                            onPayableClick = onPayableClick,
                                        )
                                    }
                                    if ((pausedAndExpiring != null) && ((pausedAndExpiring.pausedCount > 0) || pausedAndExpiring.expiringSoon.isNotEmpty())) {
                                        PausedAndExpiringCard(
                                            summary = pausedAndExpiring,
                                            mainCurrency = mainCurrency,
                                            onPayableClick = onPayableClick,
                                        )
                                    }
                                }
                            },
                            second = {
                                TopFiveCard(
                                    topFivePayables = topFiveMostExpensive,
                                    mainCurrency = mainCurrency,
                                    onPayableClick = onPayableClick,
                                )
                            },
                        )
                    }
                } else {
                    item {
                        SpendingBreakdownCard(
                            breakdownMap = breakdownMap,
                            breakdownDimension = breakdownDimension,
                            onBreakdownDimensionSelected = onBreakdownDimensionSelected,
                            categories = categories,
                            customPaymentMethods = customPaymentMethods,
                            activePayables = activePayables.orEmpty(),
                            onPayableClick = onPayableClick,
                            onTimeframeSelected = onTimeframeSelected,
                            spendingTimeframe = spendingTimeframe,
                            mainCurrency = mainCurrency,
                        )
                    }

                    item {
                        SpendingForecastCard(
                            payables = activePayables,
                            mainCurrency = mainCurrency,
                        )
                    }

                    if (historicalSummary != null) {
                        item {
                            SpendingHistoryCard(
                                summary = historicalSummary,
                                recentPriceChanges = recentPriceChanges,
                                mainCurrency = mainCurrency,
                                onPayableClick = onPayableClick,
                            )
                        }
                    }

                    if ((pausedAndExpiring != null) && ((pausedAndExpiring.pausedCount > 0) || pausedAndExpiring.expiringSoon.isNotEmpty())) {
                        item {
                            PausedAndExpiringCard(
                                summary = pausedAndExpiring,
                                mainCurrency = mainCurrency,
                                onPayableClick = onPayableClick,
                            )
                        }
                    }

                    item {
                        TopFiveCard(
                            topFivePayables = topFiveMostExpensive,
                            mainCurrency = mainCurrency,
                            onPayableClick = onPayableClick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnconvertedRatesBanner(
    unconvertedCount: Int,
    isRefreshingRates: Boolean,
    onRefreshRates: () -> Unit,
) {
    val (spacing, _, _, cardDimensions) = LocalAppDimensions.current
    val useFrostedGlass = LocalUseFrostedGlassCards.current
    val shape = MaterialTheme.shapes.largeIncreased

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.md)
            .then(
                if (useFrostedGlass) {
                    Modifier.frostedGlassCard(shape = shape)
                } else {
                    Modifier
                },
            ),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (useFrostedGlass) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
            },
        ),
        elevation = if (useFrostedGlass) {
            zeroCardElevation()
        } else {
            CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.md, vertical = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(spacing.sm))
            Text(
                text = if (unconvertedCount == 1) {
                    stringResource(R.string.insights_unconverted_rates_one, unconvertedCount)
                } else {
                    stringResource(R.string.insights_unconverted_rates_other, unconvertedCount)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            AppTextButton(
                onClick = onRefreshRates,
                enabled = !isRefreshingRates,
            ) {
                Text(
                    text = if (isRefreshingRates) {
                        stringResource(R.string.insights_refreshing)
                    } else {
                        stringResource(R.string.common_retry)
                    },
                )
            }
        }
    }
}

@Preview(showBackground = true, heightDp = 1900)
@Composable
private fun InsightsScreenPreview() {
    val todayMillis = LocalDate.now().plusDays(3).toEpochDay() * Payable.MILLIS_PER_DAY
    val samplePayables = listOf(
        PayableItemData(
            id = "1",
            name = "Adobe Creative Cloud",
            planType = "All Apps",
            price = "52.99",
            currency = "EUR",
            dueDate = "in 3 days",
            icon = Icons.Default.Brush,
            backgroundColor = Color(0xFFFF0000),
            category = "Utilities",
            billingCycle = "Monthly",
            nextDueDateMillis = todayMillis,
            billingDateMillis = LocalDate.now().minusMonths(4).toEpochDay() * Payable.MILLIS_PER_DAY,
        ),
        PayableItemData(
            id = "2",
            name = "Netflix",
            planType = "Premium",
            price = "19.99",
            currency = "EUR",
            dueDate = "in 3 days",
            icon = Icons.Default.Movie,
            backgroundColor = Color(0xFFE50914),
            category = "Entertainment",
            billingCycle = "Monthly",
            nextDueDateMillis = todayMillis,
            billingDateMillis = LocalDate.now().minusMonths(8).toEpochDay() * Payable.MILLIS_PER_DAY,
        ),
        PayableItemData(
            id = "3",
            name = "Spotify",
            planType = "Family",
            price = "14.99",
            currency = "EUR",
            dueDate = "in 5 days",
            icon = Icons.Default.MusicNote,
            backgroundColor = Color(0xFF1DB954),
            category = "Entertainment",
            billingCycle = "Monthly",
            nextDueDateMillis = todayMillis,
            billingDateMillis = LocalDate.now().minusMonths(6).toEpochDay() * Payable.MILLIS_PER_DAY,
        ),
    )
    AppTheme {
        InsightsScreenContent(
            onBack = {},
            summaryTitle = "Average Monthly Cost",
            avgCost = 87.97,
            avgCostTimeframe = SpendingTimeframe.Monthly,
            breakdownMap = mapOf(
                "Entertainment" to 34.98,
                "Utilities" to 52.99,
            ),
            categories = listOf(
                CategoryData("Entertainment", "2", Color(0xFFE91E63), Icons.Default.Movie),
                CategoryData("Utilities", "1", Color(0xFF4CAF50), Icons.Default.Lightbulb),
            ),
            topFiveMostExpensive = SpendingInsightsCalculator.topExpensivePayables(samplePayables),
            activePayables = samplePayables,
            historicalSummary = SpendingInsightsCalculator.calculateHistoricalSpend(samplePayables),
            onTimeframeSelected = {},
            onAvgCostTimeframeSelected = {},
            spendingTimeframe = SpendingTimeframe.Monthly,
        )
    }
}

@Composable
private fun TopFiveCard(
    topFivePayables: List<RankedPayable>?,
    mainCurrency: String = "EUR",
    onPayableClick: (PayableItemData) -> Unit = {},
) {
    val (spacing, _, _, cardDimensions) = LocalAppDimensions.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.section),
    ) {
        AppSectionHeader(
            text = stringResource(R.string.insights_top_five_title),
            bottomPadding = spacing.md,
        )

        when {
            topFivePayables == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .padding(spacing.card),
                    contentAlignment = Alignment.Center,
                ) {
                    AppLoadingIndicator()
                }
            }
            topFivePayables.isEmpty() -> {
                val useFrostedGlass = LocalUseFrostedGlassCards.current
                val emptyCardShape = MaterialTheme.shapes.largeIncreased
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (useFrostedGlass) {
                                Modifier.frostedGlassCard(shape = emptyCardShape)
                            } else {
                                Modifier
                            },
                        ),
                    shape = emptyCardShape,
                    colors = CardDefaults.cardColors(
                        containerColor = if (useFrostedGlass) {
                            Color.Transparent
                        } else {
                            LocalDashboardTheme.current.cardContainerColor
                        },
                    ),
                    elevation = if (useFrostedGlass) {
                        zeroCardElevation()
                    } else {
                        CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
                    },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp)
                            .padding(spacing.card),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.insights_no_data),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
            else -> {
                Column(
                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    topFivePayables.forEachIndexed { index, ranked ->
                        key(ranked.payable.id) {
                            EnhancedTopFiveItem(
                                ranked = ranked,
                                rank = index + 1,
                                delayMillis = index * 100,
                                mainCurrency = mainCurrency,
                                onClick = { onPayableClick(ranked.payable) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EnhancedTopFiveItem(
    ranked: RankedPayable,
    rank: Int,
    delayMillis: Int,
    mainCurrency: String,
    onClick: () -> Unit,
) {
    val payable = ranked.payable
    val (spacing, _, _, cardDimensions) = LocalAppDimensions.current

    val alpha = remember { Animatable(0f) }
    val slideY = remember { Animatable(20f) }

    LaunchedEffect(Unit) {
        delay(delayMillis.milliseconds)
        launch { alpha.animateTo(1f, tween(300, easing = LinearOutSlowInEasing)) }
        launch { slideY.animateTo(0f, tween(400, easing = LinearOutSlowInEasing)) }
    }

    val rankColor = when (rank) {
        1 -> Color(0xFFFFD700)
        2 -> Color(0xFFC0C0C0)
        3 -> Color(0xFFCD7F32)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val useFrostedGlass = LocalUseFrostedGlassCards.current
    val cardShape = MaterialTheme.shapes.largeIncreased
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                this.alpha = alpha.value
                this.translationY = slideY.value
            }
            .then(
                if (useFrostedGlass) {
                    Modifier.frostedGlassCard(shape = cardShape)
                } else {
                    Modifier
                },
            ),
        colors = CardDefaults.cardColors(
            containerColor = if (useFrostedGlass) {
                Color.Transparent
            } else {
                LocalDashboardTheme.current.cardContainerColor
            },
        ),
        shape = cardShape,
        elevation = if (useFrostedGlass) {
            zeroCardElevation()
        } else {
            CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
        },
    ) {
        Row(
            modifier = Modifier
                .padding(spacing.md)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(rankColor.copy(alpha = 0.1f), CircleShape)
                    .border(1.dp, rankColor.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "#$rank",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = rankColor,
                )
            }

            Spacer(modifier = Modifier.width(spacing.md))

            val context = LocalContext.current
            val subtitleText = buildTopFiveSubtitle(context, payable)
            Column(modifier = Modifier.weight(1f)) {
                AppHoldMarqueeText(
                    text = payable.name,
                    style = MaterialTheme.typography.titleMedium,
                )
                AppHoldMarqueeText(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.width(spacing.sm))

            val platformLocale = LocalLocale.current.platformLocale
            val cycleAmount = payable.convertedPrice ?: SpendingInsightsCalculator.parseAmount(payable.price)
            val displayCurrency = if (payable.convertedPrice != null) mainCurrency else payable.currency
            val formattedRankedCost = CurrencyFormatter.formatCurrency(ranked.rankedCost, displayCurrency, platformLocale)
            val rankedCostText = when (ranked.costType) {
                RankedCostType.Annualized -> stringResource(R.string.insights_cost_per_year, formattedRankedCost)
                RankedCostType.Remaining -> stringResource(R.string.insights_cost_remaining, formattedRankedCost)
                RankedCostType.OneTime -> stringResource(R.string.insights_cost_one_time, formattedRankedCost)
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = rankedCostText,
                    style = MaterialTheme.typography.titleMediumEmphasized.withTabularNumbers(),
                    color = MaterialTheme.colorScheme.primary,
                )
                if (payable.isRecurring && (ranked.costType != RankedCostType.Annualized || !payable.billingCycle.equals("Yearly", ignoreCase = true))) {
                    val shortCycle = LocalizedLabelMapper.billingCycleShortLabel(payable.billingCycle)
                    Text(
                        text = stringResource(
                            R.string.insights_cost_per_cycle,
                            CurrencyFormatter.formatCurrency(cycleAmount, displayCurrency, platformLocale),
                            shortCycle,
                        ),
                        style = MaterialTheme.typography.bodySmall.withTabularNumbers(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun localizedDimensionLabel(context: Context, dimension: BreakdownDimension): String = when (dimension) {
    BreakdownDimension.Category -> context.getString(R.string.insights_dimension_category)
    BreakdownDimension.PaymentMethod -> context.getString(R.string.insights_dimension_payment)
    BreakdownDimension.BillingCycle -> context.getString(R.string.insights_dimension_cycle)
}

private fun buildTopFiveSubtitle(context: Context, payable: PayableItemData): String {
    if (!payable.isRecurring) {
        val desc = payable.rawDescription?.takeIf { it.isNotBlank() }
        val oneTimeLabel = LocalizedLabelMapper.billingCycleLabel(context, "One-time")
        return if (desc != null) {
            context.getString(R.string.insights_subtitle_two_parts, desc, oneTimeLabel)
        } else {
            oneTimeLabel
        }
    }
    val plan = payable.planType.trim()
    val cycle = payable.billingCycle.trim()
    val localizedCycle = LocalizedLabelMapper.billingCycleLabel(context, cycle)
    return if (plan.isEmpty() || plan.equals(cycle, ignoreCase = true)) {
        localizedCycle
    } else {
        context.getString(R.string.insights_subtitle_two_parts, plan, localizedCycle)
    }
}

@Composable
private fun SpendingBreakdownCard(
    breakdownMap: Map<String, Double>?,
    breakdownDimension: BreakdownDimension,
    onBreakdownDimensionSelected: (BreakdownDimension) -> Unit,
    categories: List<CategoryData>,
    customPaymentMethods: List<CustomPaymentMethod>,
    activePayables: List<PayableItemData>,
    onPayableClick: (PayableItemData) -> Unit,
    onTimeframeSelected: (SpendingTimeframe) -> Unit,
    spendingTimeframe: SpendingTimeframe,
    mainCurrency: String = "EUR",
) {
    val (spacing, _, _, cardDimensions) = LocalAppDimensions.current
    val context = LocalContext.current
    val currentLocale = LocalLocale.current
    var showMenu by remember { mutableStateOf(value = false) }
    var expandedKey by remember(breakdownDimension, spendingTimeframe) { mutableStateOf<String?>(null) }

    val fallbackColor = MaterialTheme.colorScheme.outline
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary

    val breakdownItems by remember(
        breakdownMap,
        breakdownDimension,
        categories,
        customPaymentMethods,
        fallbackColor,
        primaryColor,
        secondaryColor,
        tertiaryColor,
        currentLocale,
    ) {
        derivedStateOf {
            if (breakdownMap.isNullOrEmpty()) {
                emptyList()
            } else {
                val sorted = breakdownMap.entries
                    .filter { it.value > 0.0 }
                    .sortedByDescending { it.value }
                val total = sorted.sumOf { it.value }
                sorted.mapIndexed { index, (rawKey, amount) ->
                    val (displayName, color) = resolveBreakdownDisplay(
                        context = context,
                        rawKey = rawKey,
                        index = index,
                        dimension = breakdownDimension,
                        categories = categories,
                        customPaymentMethods = customPaymentMethods,
                        fallbackColor = fallbackColor,
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                        tertiaryColor = tertiaryColor,
                    )
                    val percentage = if (total > 0.0) ((amount / total) * 100.0).roundToInt() else 0
                    BreakdownDisplayItem(
                        key = rawKey,
                        displayName = displayName,
                        amount = amount,
                        color = color,
                        percentage = percentage,
                    )
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.section),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = stringResource(R.string.insights_breakdown_title),
                    style = LocalDashboardTheme.current.sectionHeaderTextStyle,
                )
                Text(
                    text = stringResource(
                        R.string.insights_breakdown_subtitle,
                        LocalizedLabelMapper.billingCycleLabel(spendingTimeframe.name),
                        localizedDimensionLabel(context, breakdownDimension),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                AppIconButton(
                    onClick = { showMenu = true },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.insights_more_options))
                }
                AppOverflowMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                ) {
                    SpendingTimeframe.entries.forEach { timeframeOption ->
                        AppOverflowMenuItem(
                            text = LocalizedLabelMapper.billingCycleLabel(timeframeOption.name),
                            onClick = {
                                onTimeframeSelected(timeframeOption)
                                showMenu = false
                            },
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(spacing.sm))

        AppConnectedButtonGroup(
            options = BreakdownDimension.entries,
            selectedOption = breakdownDimension,
            onOptionSelected = onBreakdownDimensionSelected,
            label = { localizedDimensionLabel(context, it) },
            showCheckmarkOnSelected = false,
        )

        Spacer(modifier = Modifier.height(spacing.md))

        val useFrostedGlass = LocalUseFrostedGlassCards.current
        val breakdownShape = MaterialTheme.shapes.largeIncreased
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (useFrostedGlass) {
                        Modifier.frostedGlassCard(shape = breakdownShape)
                    } else {
                        Modifier
                    },
                ),
            shape = breakdownShape,
            colors = CardDefaults.cardColors(
                containerColor = if (useFrostedGlass) {
                    Color.Transparent
                } else {
                    LocalDashboardTheme.current.cardContainerColor
                },
            ),
            elevation = if (useFrostedGlass) {
                zeroCardElevation()
            } else {
                CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
            },
        ) {
            when {
                breakdownMap == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp)
                            .padding(spacing.card),
                        contentAlignment = Alignment.Center,
                    ) {
                        AppLoadingIndicator()
                    }
                }
                breakdownItems.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp)
                            .padding(spacing.card),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.insights_no_recurring_data),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.card),
                    ) {
                        ColumnChart(
                            items = breakdownItems,
                            spendingTimeframe = spendingTimeframe,
                            mainCurrency = mainCurrency,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(spacing.lg))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            val platformLocale = LocalLocale.current.platformLocale
                            breakdownItems.forEach { item ->
                                val isExpanded = expandedKey == item.key
                                val matchingPayables = remember(activePayables, breakdownDimension, item.key, isExpanded) {
                                    if (isExpanded) {
                                        SpendingInsightsCalculator.payablesMatchingBreakdownKey(
                                            payables = activePayables,
                                            dimension = breakdownDimension,
                                            key = item.key,
                                        )
                                    } else {
                                        emptyList()
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.medium)
                                        .clickable {
                                            expandedKey = if (isExpanded) null else item.key
                                        }
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .background(
                                                    item.color,
                                                    shape = MaterialTheme.shapes.extraSmall,
                                                ),
                                        )
                                        Spacer(modifier = Modifier.width(spacing.sm))
                                        Text(
                                            text = item.displayName,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(modifier = Modifier.width(spacing.sm))
                                        Text(
                                            text = "${CurrencyFormatter.formatCurrency(item.amount, mainCurrency, platformLocale)} (${item.percentage}%)",
                                            style = MaterialTheme.typography.bodySmall.withTabularNumbers(),
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = if (isExpanded) {
                                                stringResource(R.string.insights_collapse)
                                            } else {
                                                stringResource(R.string.insights_expand)
                                            },
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    AnimatedVisibility(
                                        visible = isExpanded && matchingPayables.isNotEmpty(),
                                        enter = expandVertically() + fadeIn(),
                                        exit = shrinkVertically() + fadeOut(),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 20.dp, top = 6.dp, end = 4.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            matchingPayables.forEach { payable ->
                                                val pAmount = payable.convertedPrice ?: SpendingInsightsCalculator.parseAmount(payable.price)
                                                val scaledAmount = SpendingInsightsCalculator.scaleAmountForTimeframe(
                                                    amountValue = pAmount,
                                                    billingCycle = payable.billingCycle,
                                                    timeframe = spendingTimeframe,
                                                    isRecurring = payable.isRecurring,
                                                )
                                                val displayCurrency = if (payable.convertedPrice != null) mainCurrency else payable.currency
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(MaterialTheme.shapes.small)
                                                        .clickable { onPayableClick(payable) }
                                                        .padding(vertical = 4.dp, horizontal = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        text = payable.name,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    Text(
                                                        text = CurrencyFormatter.formatCurrency(
                                                            amount = if (payable.convertedPrice != null) scaledAmount else pAmount,
                                                            currencyCode = displayCurrency,
                                                            locale = platformLocale,
                                                        ),
                                                        style = MaterialTheme.typography.bodySmall.withTabularNumbers(),
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(14.dp),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    BackHandler(enabled = showMenu) {
        showMenu = false
    }
}

private fun resolveBreakdownDisplay(
    context: Context,
    rawKey: String,
    index: Int,
    dimension: BreakdownDimension,
    categories: List<CategoryData>,
    customPaymentMethods: List<CustomPaymentMethod>,
    fallbackColor: Color,
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
): Pair<String, Color> = when (dimension) {
    BreakdownDimension.Category -> {
        val matched = categories.find { it.name == rawKey }
        val label = when {
            matched != null -> LocalizedLabelMapper.categoryLabel(context, matched.name)
            rawKey == "Not set" -> context.getString(R.string.label_uncategorized)
            else -> LocalizedLabelMapper.categoryLabel(context, rawKey)
        }
        label to (matched?.color ?: fallbackColor)
    }
    BreakdownDimension.PaymentMethod -> {
        if (rawKey == "Not set") {
            context.getString(R.string.insights_unassigned) to fallbackColor
        } else {
            val matched = customPaymentMethods.find { it.name == rawKey }
            val color = matched?.let { storedColorToComposeColor(it.colorValue) }
                ?: fallbackPalette[index % fallbackPalette.size]
            LocalizedLabelMapper.paymentMethodLabel(context, rawKey) to color
        }
    }
    BreakdownDimension.BillingCycle -> {
        val color = when (rawKey) {
            "Monthly" -> primaryColor
            "Yearly" -> secondaryColor
            "Quarterly" -> tertiaryColor
            "Weekly" -> fallbackPalette[0]
            else -> fallbackPalette[index % fallbackPalette.size]
        }
        LocalizedLabelMapper.billingCycleLabel(context, rawKey) to color
    }
}

@Composable
private fun ColumnChart(
    items: List<BreakdownDisplayItem>,
    spendingTimeframe: SpendingTimeframe,
    modifier: Modifier = Modifier,
    mainCurrency: String = "EUR",
) {
    val platformLocale = LocalLocale.current.platformLocale
    val maxSpending = items.maxOfOrNull { it.amount } ?: 0.0
    val yAxisLabelCount = 5
    val showDecimals = (maxSpending > 0.0) && (maxSpending < 10.0)
    val yAxisLabels = List(yAxisLabelCount) { i ->
        val value = maxSpending * (i.toFloat() / (yAxisLabelCount - 1))
        CurrencyFormatter.formatCurrency(
            amount = value,
            currencyCode = mainCurrency,
            locale = platformLocale,
            showDecimals = showDecimals,
        )
    }

    val itemKeys = remember(items) { items.map { it.key } }
    val animatables: Map<String, Animatable<Float, AnimationVector1D>> = remember(itemKeys) {
        itemKeys.associateWith { Animatable(0f) }
    }

    LaunchedEffect(spendingTimeframe, items) {
        animatables.values.forEach { it.snapTo(0f) }
        items.forEach { item ->
            val proportion = if (maxSpending > 0.0) (item.amount / maxSpending).toFloat() else 0f
            launch {
                animatables[item.key]?.animateTo(
                    targetValue = proportion,
                    animationSpec = tween(durationMillis = 800),
                )
            }
        }
    }

    var yAxisWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp),
        ) {
            YAxis(
                labels = yAxisLabels,
                modifier = Modifier
                    .onSizeChanged { yAxisWidthPx = it.width }
                    .padding(end = 8.dp),
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val barCount = items.size.coerceAtLeast(1)
                val slotWidth = size.width / barCount
                val barWidth = (slotWidth * 0.58f).coerceAtMost(44.dp.toPx())

                items.forEachIndexed { index, item ->
                    val barHeight = size.height * (animatables[item.key]?.value ?: 0f)
                    val x = (index * slotWidth) + ((slotWidth - barWidth) / 2f)
                    drawRoundRect(
                        color = item.color,
                        topLeft = Offset(x, size.height - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(x = 12f, y = 12f),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = with(density) { yAxisWidthPx.toDp() }),
        ) {
            items.forEach { item ->
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun YAxis(
    labels: List<String>,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodySmall,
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
private fun SummaryCard(
    title: String,
    amount: Double,
    mainCurrency: String = "EUR",
) {
    val (spacing) = LocalAppDimensions.current
    val platformLocale = LocalLocale.current.platformLocale
    Column(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = LocalDashboardTheme.current.sectionHeaderTextStyle,
        )
        Spacer(modifier = Modifier.height(spacing.xs))
        Text(
            text = CurrencyFormatter.formatCurrency(amount, mainCurrency, platformLocale),
            style = MaterialTheme.typography.displayMediumEmphasized.withTabularNumbers(),
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun SpendingForecastCard(
    payables: List<PayableItemData>?,
    mainCurrency: String,
) {
    val (spacing, _, _, cardDimensions) = LocalAppDimensions.current
    val platformLocale = LocalLocale.current.platformLocale

    val forecast = remember(payables) {
        payables?.let { SpendingInsightsCalculator.calculateSpendingForecast(it) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.section),
    ) {
        AppSectionHeader(
            text = stringResource(R.string.insights_forecast_title),
            bottomPadding = spacing.md,
        )

        val useFrostedGlass = LocalUseFrostedGlassCards.current
        val forecastShape = MaterialTheme.shapes.largeIncreased
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (useFrostedGlass) {
                        Modifier.frostedGlassCard(shape = forecastShape)
                    } else {
                        Modifier
                    },
                ),
            shape = forecastShape,
            colors = CardDefaults.cardColors(
                containerColor = if (useFrostedGlass) {
                    Color.Transparent
                } else {
                    LocalDashboardTheme.current.cardContainerColor
                },
            ),
            elevation = if (useFrostedGlass) {
                zeroCardElevation()
            } else {
                CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.card),
            ) {
                when {
                    payables == null || forecast == null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            AppLoadingIndicator()
                        }
                    }
                    payables.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.insights_no_forecast_data),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                    else -> {
                        val today = remember { LocalDate.now() }
                        val thisMonthShort = remember(today, platformLocale) {
                            today.month.getDisplayName(JavaTextStyle.SHORT, platformLocale)
                        }
                        val thisMonthLabel = stringResource(R.string.insights_rest_of_month, thisMonthShort)
                        val nextMonthLabel = remember(today, platformLocale) {
                            today.plusMonths(1).month.getDisplayName(JavaTextStyle.FULL, platformLocale)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            CashFlowCalloutTile(
                                label = thisMonthLabel,
                                amount = forecast.dueRemainingThisMonth,
                                mainCurrency = mainCurrency,
                                modifier = Modifier.weight(1f),
                            )
                            CashFlowCalloutTile(
                                label = nextMonthLabel,
                                amount = forecast.dueNextMonth,
                                mainCurrency = mainCurrency,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Spacer(modifier = Modifier.height(spacing.lg))

                        ForecastBarChart(
                            value1 = forecast.forecast3Months,
                            value2 = forecast.forecast6Months,
                            value3 = forecast.forecast1Year,
                        )

                        Spacer(modifier = Modifier.height(spacing.lg))

                        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            ForecastPeriodItem(
                                label = stringResource(R.string.insights_next_3_months),
                                amount = forecast.forecast3Months,
                                mainCurrency = mainCurrency,
                                trend = forecast.trend3Months,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                            ForecastPeriodItem(
                                label = stringResource(R.string.insights_next_6_months),
                                amount = forecast.forecast6Months,
                                mainCurrency = mainCurrency,
                                trend = forecast.trend6Months,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            ForecastPeriodItem(
                                label = stringResource(R.string.insights_next_1_year),
                                amount = forecast.forecast1Year,
                                mainCurrency = mainCurrency,
                                trend = forecast.trend1Year,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        if (forecast.monthlyTimeline.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(spacing.lg))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Spacer(modifier = Modifier.height(spacing.md))
                            MonthlyCashFlowTimeline(
                                timeline = forecast.monthlyTimeline,
                                mainCurrency = mainCurrency,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CashFlowCalloutTile(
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
            )
        }
    }
}

@Composable
private fun MonthlyCashFlowTimeline(
    timeline: List<MonthlyCashFlowPoint>,
    mainCurrency: String,
) {
    val platformLocale = LocalLocale.current.platformLocale
    val maxAmount = timeline.maxOfOrNull { it.amount } ?: 0.0
    val peakPoint = remember(timeline) { timeline.maxByOrNull { it.amount } }
    val primaryColor = MaterialTheme.colorScheme.primary
    val mutedColor = primaryColor.copy(alpha = 0.4f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.insights_cash_flow_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )
            if ((peakPoint != null) && (peakPoint.amount > 0.0)) {
                val peakMonth = peakPoint.month.month.getDisplayName(JavaTextStyle.SHORT, platformLocale)
                Text(
                    text = stringResource(
                        R.string.insights_cash_flow_peak,
                        peakMonth,
                        CurrencyFormatter.formatCurrency(peakPoint.amount, mainCurrency, platformLocale),
                    ),
                    style = MaterialTheme.typography.labelSmall.withTabularNumbers(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            timeline.forEach { point ->
                val isPeak = (peakPoint != null) && (point.month == peakPoint.month) && (point.amount > 0.0)
                val fraction = if (maxAmount > 0.0) (point.amount / maxAmount).toFloat().coerceIn(0.06f, 1f) else 0.06f
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.72f)
                                .fillMaxHeight(fraction)
                                .background(
                                    color = if (isPeak) primaryColor else mutedColor,
                                    shape = MaterialTheme.shapes.extraSmall,
                                ),
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = point.month.month.getDisplayName(JavaTextStyle.NARROW, platformLocale),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isPeak) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isPeak) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun ForecastBarChart(
    value1: Double,
    value2: Double,
    value3: Double,
) {
    val maxValue = maxOf(value1, value2, value3, 1.0)
    val anim1 = remember { Animatable(0f) }
    val anim2 = remember { Animatable(0f) }
    val anim3 = remember { Animatable(0f) }

    LaunchedEffect(value1, value2, value3) {
        launch { anim1.animateTo((value1 / maxValue).toFloat(), tween(700, delayMillis = 0)) }
        launch { anim2.animateTo((value2 / maxValue).toFloat(), tween(700, delayMillis = 150)) }
        launch { anim3.animateTo((value3 / maxValue).toFloat(), tween(700, delayMillis = 300)) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        ForecastBar(
            progress = anim1.value,
            color = MaterialTheme.colorScheme.tertiary,
            label = stringResource(R.string.insights_forecast_short_3m),
        )
        ForecastBar(
            progress = anim2.value,
            color = MaterialTheme.colorScheme.secondary,
            label = stringResource(R.string.insights_forecast_short_6m),
        )
        ForecastBar(
            progress = anim3.value,
            color = MaterialTheme.colorScheme.primary,
            label = stringResource(R.string.insights_forecast_short_1y),
        )
    }
}

@Composable
private fun ForecastBar(
    progress: Float,
    color: Color,
    label: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.width(28.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
                .background(
                    color = LocalDashboardTheme.current.cardContainerColor,
                    shape = MaterialTheme.shapes.medium,
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                color.copy(alpha = 0.7f),
                                color,
                            ),
                        ),
                        shape = MaterialTheme.shapes.medium,
                    ),
            )
        }
    }
}

@Composable
private fun ForecastPeriodItem(
    label: String,
    amount: Double,
    mainCurrency: String,
    trend: ForecastTrend,
    color: Color,
) {
    val platformLocale = LocalLocale.current.platformLocale
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(color, MaterialTheme.shapes.extraSmall),
        )
        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )

        val (icon, tint) = when (trend) {
            ForecastTrend.Up -> Icons.AutoMirrored.Filled.TrendingUp to MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
            ForecastTrend.Down -> Icons.AutoMirrored.Filled.TrendingDown to MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
            ForecastTrend.Stable -> Icons.AutoMirrored.Filled.TrendingFlat to MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        }

        val trendContentDescription = when (trend) {
            ForecastTrend.Up -> stringResource(R.string.insights_trend_up)
            ForecastTrend.Down -> stringResource(R.string.insights_trend_down)
            ForecastTrend.Stable -> stringResource(R.string.insights_trend_stable)
        }

        Icon(
            imageVector = icon,
            contentDescription = trendContentDescription,
            modifier = Modifier.size(16.dp),
            tint = tint,
        )

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = CurrencyFormatter.formatCurrency(amount, mainCurrency, platformLocale),
            style = MaterialTheme.typography.bodyMediumEmphasized.withTabularNumbers(),
        )
    }
}

@Composable
private fun SpendingHistoryCard(
    summary: HistoricalSpendSummary,
    recentPriceChanges: List<PriceChangeInsight>,
    mainCurrency: String,
    onPayableClick: (PayableItemData) -> Unit,
) {
    val (spacing, _, _, cardDimensions) = LocalAppDimensions.current
    val platformLocale = LocalLocale.current.platformLocale
    val useFrostedGlass = LocalUseFrostedGlassCards.current
    val shape = MaterialTheme.shapes.largeIncreased

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.section),
    ) {
        AppSectionHeader(
            text = stringResource(R.string.insights_history_title),
            bottomPadding = spacing.md,
        )

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (useFrostedGlass) {
                        Modifier.frostedGlassCard(shape = shape)
                    } else {
                        Modifier
                    },
                ),
            shape = shape,
            colors = CardDefaults.cardColors(
                containerColor = if (useFrostedGlass) {
                    Color.Transparent
                } else {
                    LocalDashboardTheme.current.cardContainerColor
                },
            ),
            elevation = if (useFrostedGlass) {
                zeroCardElevation()
            } else {
                CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.card),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    HistoryMetricTile(
                        label = stringResource(R.string.insights_history_this_month),
                        amount = summary.paidThisMonth,
                        mainCurrency = mainCurrency,
                        modifier = Modifier.weight(1f),
                    )
                    HistoryMetricTile(
                        label = stringResource(R.string.insights_history_ytd),
                        amount = summary.paidYearToDate,
                        mainCurrency = mainCurrency,
                        modifier = Modifier.weight(1f),
                    )
                    HistoryMetricTile(
                        label = stringResource(R.string.insights_history_all_time),
                        amount = summary.paidAllTime,
                        mainCurrency = mainCurrency,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(spacing.sm))

                Text(
                    text = if (summary.totalPaymentsCount == 1) {
                        stringResource(R.string.insights_history_payments_one, summary.totalPaymentsCount)
                    } else {
                        stringResource(R.string.insights_history_payments_other, summary.totalPaymentsCount)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (recentPriceChanges.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(spacing.md))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Spacer(modifier = Modifier.height(spacing.md))

                    Text(
                        text = stringResource(R.string.insights_recent_price_changes),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(modifier = Modifier.height(spacing.sm))

                    val dateFmt = remember(platformLocale) {
                        DateTimeFormatter.ofPattern("MMM d, yyyy", platformLocale)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        recentPriceChanges.forEach { change ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium)
                                    .clickable { onPayableClick(change.payable) }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = change.payable.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val prevText = CurrencyFormatter.formatCurrency(change.previousAmount, change.previousCurrency, platformLocale)
                                    val newText = CurrencyFormatter.formatCurrency(change.newAmount, change.newCurrency, platformLocale)
                                    Text(
                                        text = "$prevText -> $newText · ${change.effectiveDate.format(dateFmt)}",
                                        style = MaterialTheme.typography.bodySmall.withTabularNumbers(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                change.deltaInMainCurrency?.let { delta ->
                                    val sign = if (delta >= 0.0) "+" else "-"
                                    val deltaColor = if (delta >= 0.0) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    }
                                    val formattedDelta = CurrencyFormatter.formatCurrency(abs(delta), mainCurrency, platformLocale)
                                    val shortCycle = LocalizedLabelMapper.billingCycleShortLabel(change.billingCycle)
                                    Text(
                                        text = stringResource(
                                            R.string.insights_cost_per_cycle,
                                            "$sign$formattedDelta",
                                            shortCycle,
                                        ),
                                        style = MaterialTheme.typography.labelMedium.withTabularNumbers(),
                                        fontWeight = FontWeight.SemiBold,
                                        color = deltaColor,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryMetricTile(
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
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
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
                style = MaterialTheme.typography.titleSmall.withTabularNumbers(),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PausedAndExpiringCard(
    summary: PausedAndExpiringSummary,
    mainCurrency: String,
    onPayableClick: (PayableItemData) -> Unit,
) {
    val (spacing, _, _, cardDimensions) = LocalAppDimensions.current
    val platformLocale = LocalLocale.current.platformLocale
    val useFrostedGlass = LocalUseFrostedGlassCards.current
    val shape = MaterialTheme.shapes.largeIncreased

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.section),
    ) {
        AppSectionHeader(
            text = stringResource(R.string.insights_savings_expiring_title),
            bottomPadding = spacing.md,
        )

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (useFrostedGlass) {
                        Modifier.frostedGlassCard(shape = shape)
                    } else {
                        Modifier
                    },
                ),
            shape = shape,
            colors = CardDefaults.cardColors(
                containerColor = if (useFrostedGlass) {
                    Color.Transparent
                } else {
                    LocalDashboardTheme.current.cardContainerColor
                },
            ),
            elevation = if (useFrostedGlass) {
                zeroCardElevation()
            } else {
                CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.card),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                if (summary.pausedCount > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.PauseCircleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(spacing.sm))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.insights_saved_by_pausing, summary.pausedCount),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            val monthlyText = CurrencyFormatter.formatCurrency(summary.monthlySavedFromPaused, mainCurrency, platformLocale)
                            val yearlyText = CurrencyFormatter.formatCurrency(summary.yearlySavedFromPaused, mainCurrency, platformLocale)
                            Text(
                                text = stringResource(R.string.insights_saved_monthly_yearly, monthlyText, yearlyText),
                                style = MaterialTheme.typography.bodySmall.withTabularNumbers(),
                                color = MaterialTheme.colorScheme.tertiary,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                if ((summary.pausedCount > 0) && summary.expiringSoon.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }

                if (summary.expiringSoon.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(spacing.xs))
                            Text(
                                text = stringResource(R.string.insights_ending_within_90_days),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        summary.expiringSoon.forEach { expiring ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium)
                                    .clickable { onPayableClick(expiring.payable) }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = expiring.payable.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val daysLabel = when (expiring.daysRemaining) {
                                        0L -> stringResource(R.string.insights_ends_today)
                                        1L -> stringResource(R.string.insights_ends_tomorrow)
                                        else -> stringResource(R.string.insights_ends_in_days, expiring.daysRemaining)
                                    }
                                    Text(
                                        text = daysLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (expiring.monthlyDropOff > 0.0) {
                                    Text(
                                        text = stringResource(
                                            R.string.insights_monthly_dropoff,
                                            CurrencyFormatter.formatCurrency(expiring.monthlyDropOff, mainCurrency, platformLocale),
                                        ),
                                        style = MaterialTheme.typography.bodySmall.withTabularNumbers(),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
