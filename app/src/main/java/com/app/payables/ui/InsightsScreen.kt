@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import java.time.LocalDate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.app.payables.PayablesApplication
import com.app.payables.data.ExchangeRate
import com.app.payables.theme.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Brush
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.animation.core.*
import androidx.compose.ui.text.TextStyle
import com.app.payables.data.SpendingTimeframe
import androidx.compose.material.icons.filled.MoreVert
import androidx.activity.compose.BackHandler
import com.app.payables.util.CurrencyFormatter
import com.app.payables.util.SettingsManager

@Composable
fun InsightsScreen(
    onBack: () -> Unit = {},
) {

    val context = LocalContext.current
    val payableRepository = (context.applicationContext as PayablesApplication).payableRepository
    val categoryRepository = (context.applicationContext as PayablesApplication).categoryRepository
    val currencyExchangeRepository = (context.applicationContext as PayablesApplication).currencyExchangeRepository
    val settingsManager = remember { SettingsManager(context) }
    val mainCurrency = settingsManager.getDefaultCurrency()

    var spendingTimeframe by remember { mutableStateOf(SpendingTimeframe.Monthly) }
    var avgCostTimeframe by remember { mutableStateOf(SpendingTimeframe.Monthly) }

    // Ensure exchange rates are loaded when screen opens
    LaunchedEffect(mainCurrency) {
        currencyExchangeRepository.ensureRatesUpdated(mainCurrency)
    }

    // Fetch exchange rates
    val exchangeRates by currencyExchangeRepository.getAllRates().collectAsState(initial = emptyList())
    val exchangeRatesByCode: Map<String, ExchangeRate> by remember(exchangeRates) {
        derivedStateOf { exchangeRates.associateBy { (currencyCode) -> currencyCode } }
    }

    val avgCost by remember(avgCostTimeframe, mainCurrency, exchangeRatesByCode) {
        payableRepository.getAverageCostConverted(avgCostTimeframe, mainCurrency, exchangeRatesByCode)
    }.collectAsState(initial = 0.0)

    val spendingPerCategory by remember(spendingTimeframe, mainCurrency, exchangeRatesByCode) {
        payableRepository.getSpendingPerCategoryConverted(spendingTimeframe, mainCurrency, exchangeRatesByCode)
    }.collectAsState(initial = null)
    val categories by categoryRepository.getAllCategories().collectAsState(initial = emptyList())

    // Get raw payables and enrich with converted amounts
    val rawActivePayables by payableRepository.getActivePayables().collectAsState(initial = emptyList())

    val activePayables: List<PayableItemData> by remember(rawActivePayables, mainCurrency, exchangeRatesByCode) {
        derivedStateOf {
            rawActivePayables.map { entity ->
                entity.toEnrichedPayableItemData(mainCurrency, exchangeRatesByCode)
            }
        }
    }

    val topFiveMostExpensive: List<PayableItemData> by remember(activePayables) {
        derivedStateOf {
            val ranked = activePayables.sortedByDescending(::estimatedAnnualOrRemainingCost)
            if (ranked.size <= 5) ranked else ranked.subList(0, 5)
        }
    }

    InsightsScreenContent(
        onBack = onBack,
        summaryTitle = "Average ${avgCostTimeframe.name} Cost",
        avgCost = avgCost,
        avgCostTimeframe = avgCostTimeframe,
        spendingPerCategory = spendingPerCategory,
        categories = categories,
        topFiveMostExpensive = topFiveMostExpensive,
        activePayables = activePayables,
        onTimeframeSelected = { spendingTimeframe = it },
        onAvgCostTimeframeSelected = { avgCostTimeframe = it },
        spendingTimeframe = spendingTimeframe,
        mainCurrency = mainCurrency,
    )
}

@Composable
fun InsightsScreenContent(
    onBack: () -> Unit,
    summaryTitle: String,
    avgCost: Double,
    avgCostTimeframe: SpendingTimeframe,
    spendingPerCategory: Map<String, Double>?,
    categories: List<CategoryData>,
    topFiveMostExpensive: List<PayableItemData>?,
    activePayables: List<PayableItemData> = emptyList(),
    onTimeframeSelected: (SpendingTimeframe) -> Unit,
    onAvgCostTimeframeSelected: (SpendingTimeframe) -> Unit,
    spendingTimeframe: SpendingTimeframe,
    mainCurrency: String = "EUR",
) {
    val (spacing) = LocalAppDimensions.current
    val listState = rememberLazyListState()
    val titleTransitionState = rememberTitleTransitionState(lazyListState = listState)
    rememberTitleMagnetEffect(lazyListState = listState)
    val titleFlingBehavior = rememberTitleFlingBehavior(lazyListState = listState)
    val scrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = scrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = "Insights",
                titleTransitionState = titleTransitionState,
                scrollBehavior = scrollBehavior,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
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
                    text = "Insights",
                    titleTransitionState = titleTransitionState,
                )
            }

            item {
                SummaryCard(
                    title = summaryTitle,
                    amount = avgCost,
                    mainCurrency = mainCurrency,
                )
            }

            item {
                AppConnectedButtonGroup(
                    options = SpendingTimeframe.entries,
                    selectedOption = avgCostTimeframe,
                    onOptionSelected = onAvgCostTimeframeSelected,
                    label = { it.name },
                    showCheckmarkOnSelected = false,
                    modifier = Modifier.padding(top = spacing.md),
                )
            }

            item {
                SpendingBreakdownCard(
                    spendingPerCategory = spendingPerCategory,
                    categories = categories,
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

            item {
                TopFiveCard(
                    topFivePayables = topFiveMostExpensive,
                    mainCurrency = mainCurrency,
                )
            }
        }
    }
}

private fun estimatedAnnualOrRemainingCost(payable: PayableItemData): Double {
    val amount = payable.convertedPrice ?: (payable.price.toDoubleOrNull() ?: 0.0)
    return if (payable.endDateMillis != null) {
        val endMillis = payable.endDateMillis
        // If end date is in the past, cost is 0 (should be finished, but active check)
        if (endMillis < System.currentTimeMillis()) {
            0.0
        } else {
            // Calculate total remaining cost based on actual future occurrences
            val endDate = LocalDate.ofEpochDay(endMillis / 86400000L)
            // Ensure we start counting from the next due date
            var currentDue = LocalDate.ofEpochDay(payable.nextDueDateMillis / 86400000L)

            var count = 0
            // Safety cap to prevent infinite loops logic errors, though unlikely
            val maxIterations = 1000

            while (!currentDue.isAfter(endDate) && (count < maxIterations)) {
                count++
                currentDue = when (payable.billingCycle) {
                    "Weekly" -> currentDue.plusWeeks(1)
                    "Monthly" -> currentDue.plusMonths(1)
                    "Quarterly" -> currentDue.plusMonths(3)
                    "Yearly" -> currentDue.plusYears(1)
                    else -> currentDue.plusMonths(1)
                }
            }
            amount * count
        }
    } else {
        // Standard annualized calculation for indefinite payables
        when (payable.billingCycle) {
            "Weekly" -> amount * 52.14285714 // 365.0 / 7.0
            "Monthly" -> amount * 12.0
            "Quarterly" -> amount * 4.0
            "Yearly" -> amount
            else -> amount
        }
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun InsightsScreenPreview() {
    AppTheme {
        InsightsScreenContent(
            onBack = {},
            summaryTitle = "Average Monthly Cost",
            avgCost = 123.45,
            avgCostTimeframe = SpendingTimeframe.Monthly,
            spendingPerCategory = mapOf(
                "Entertainment" to 50.0,
                "Utilities" to 73.45,
            ),
            categories = listOf(
                CategoryData("Entertainment", "2", Color(0xFFE91E63), Icons.Default.Movie),
                CategoryData("Utilities", "1", Color(0xFF4CAF50), Icons.Default.Lightbulb),
            ),
            topFiveMostExpensive = listOf(
                PayableItemData(
                    id = "1",
                    name = "Adobe Creative Cloud",
                    planType = "All Apps",
                    price = "52.99",
                    currency = "USD",
                    dueDate = "in 10 days",
                    icon = Icons.Default.Brush,
                    backgroundColor = Color(0xFFFF0000),
                    billingCycle = "Monthly",
                ),
                PayableItemData(
                    id = "2",
                    name = "Netflix",
                    planType = "Premium",
                    price = "19.99",
                    currency = "USD",
                    dueDate = "in 3 days",
                    icon = Icons.Default.Movie,
                    backgroundColor = Color(0xFFE50914),
                    billingCycle = "Monthly",
                ),
            ),
            activePayables = listOf(
                PayableItemData(
                    id = "1",
                    name = "Netflix",
                    planType = "Premium",
                    price = "19.99",
                    currency = "USD",
                    dueDate = "in 3 days",
                    icon = Icons.Default.Movie,
                    backgroundColor = Color(0xFFE50914),
                    billingCycle = "Monthly",
                ),
                PayableItemData(
                    id = "2",
                    name = "Spotify",
                    planType = "Family",
                    price = "14.99",
                    currency = "USD",
                    dueDate = "in 5 days",
                    icon = Icons.Default.MusicNote,
                    backgroundColor = Color(0xFF1DB954),
                    billingCycle = "Monthly",
                ),
            ),
            onTimeframeSelected = {},
            onAvgCostTimeframeSelected = {},
            spendingTimeframe = SpendingTimeframe.Monthly,
        )
    }
}

@Composable
private fun TopFiveCard(
    topFivePayables: List<PayableItemData>?,
    mainCurrency: String = "EUR",
) {
    val (spacing, _, _, cardDimensions) = LocalAppDimensions.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.section),
    ) {
        AppSectionHeader(
            text = "Top 5 Most Expensive",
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
                            text = "No data available.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
            else -> {
                Column(
                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    topFivePayables.forEachIndexed { index, payable ->
                        key(payable.id) {
                            EnhancedTopFiveItem(
                                payable = payable,
                                rank = index + 1,
                                delayMillis = index * 100,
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
private fun EnhancedTopFiveItem(
    payable: PayableItemData,
    rank: Int,
    delayMillis: Int,
    mainCurrency: String,
) {
    val (spacing, _, _, cardDimensions) = LocalAppDimensions.current
    
    // Animation
    val alpha = remember { Animatable(0f) }
    val slideY = remember { Animatable(20f) }
    
    LaunchedEffect(Unit) {
        delay(delayMillis.milliseconds)
        launch { alpha.animateTo(1f, tween(300, easing = LinearOutSlowInEasing)) }
        launch { slideY.animateTo(0f, tween(400, easing = LinearOutSlowInEasing)) }
    }
    
    // Rank Color Logic
    val rankColor = when (rank) {
        1 -> Color(0xFFFFD700) // Gold
        2 -> Color(0xFFC0C0C0) // Silver
        3 -> Color(0xFFCD7F32) // Bronze
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    
    val useFrostedGlass = LocalUseFrostedGlassCards.current
    val cardShape = MaterialTheme.shapes.largeIncreased
    Card(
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
            // Rank Badge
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
            
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = payable.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = payable.planType,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            
            val platformLocale = LocalLocale.current.platformLocale
            val displayAmount = payable.convertedPrice ?: (payable.price.toDoubleOrNull() ?: 0.0)
            val displayCurrency = if (payable.convertedPrice != null) mainCurrency else payable.currency
            Text(
                text = CurrencyFormatter.formatCurrency(displayAmount, displayCurrency, platformLocale),
                style = MaterialTheme.typography.titleMediumEmphasized.withTabularNumbers(),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun SpendingBreakdownCard(
    spendingPerCategory: Map<String, Double>?,
    categories: List<CategoryData>,
    onTimeframeSelected: (SpendingTimeframe) -> Unit,
    spendingTimeframe: SpendingTimeframe,
    mainCurrency: String = "EUR",
) {
    val (spacing, _, _, cardDimensions) = LocalAppDimensions.current
    var showMenu by remember { mutableStateOf(value = false) }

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
            Text(
                text = "Spending Breakdown",
                style = LocalDashboardTheme.current.sectionHeaderTextStyle,
            )
            Box {
                AppIconButton(
                    onClick = { showMenu = true },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More options")
                }
                AppOverflowMenu(
                    expanded = showMenu,
                    onDismissRequest = {
                        android.util.Log.d("InsightsDropdown", "onDismissRequest called")
                        showMenu = false
                    },
                ) {
                    SpendingTimeframe.entries.forEach { timeframeOption ->
                        AppOverflowMenuItem(
                            text = timeframeOption.name,
                            onClick = {
                                onTimeframeSelected(timeframeOption)
                                showMenu = false
                            },
                        )
                    }
                }
            }
        }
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
                spendingPerCategory == null -> {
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
                spendingPerCategory.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp)
                            .padding(spacing.card),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No spending data available.",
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
                            spendingPerCategory = spendingPerCategory,
                            categories = categories,
                            spendingTimeframe = spendingTimeframe,
                            mainCurrency = mainCurrency,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp),
                        )
                        Spacer(modifier = Modifier.height(spacing.lg))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            spendingPerCategory.keys.forEach { categoryName ->
                                val category = categories.find { (name) -> name == categoryName }
                                if (category != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .background(
                                                    category.color,
                                                    shape = MaterialTheme.shapes.extraSmall,
                                                ),
                                        )
                                        Spacer(modifier = Modifier.width(spacing.sm))
                                        Text(
                                            text = category.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f),
                                        )
                                        val platformLocale = LocalLocale.current.platformLocale
                                        Text(
                                            text = CurrencyFormatter.formatCurrency(
                                                amount = spendingPerCategory[categoryName] ?: 0.0,
                                                currencyCode = mainCurrency,
                                                locale = platformLocale,
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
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
    
    // Handle back button when menu is open (highest priority)
    BackHandler(enabled = showMenu) {
        android.util.Log.d("InsightsBackHandler", "Closing menu")
        showMenu = false
    }
}

@Composable
private fun ColumnChart(
    spendingPerCategory: Map<String, Double>,
    categories: List<CategoryData>,
    spendingTimeframe: SpendingTimeframe,
    modifier: Modifier = Modifier,
    mainCurrency: String = "EUR",
) {
    val platformLocale = LocalLocale.current.platformLocale
    val maxSpending = spendingPerCategory.values.maxOrNull() ?: 0.0
    val yAxisLabelCount = 5
    val yAxisLabels = List(yAxisLabelCount) { i ->
        val value = maxSpending * (i.toFloat() / (yAxisLabelCount - 1))
        CurrencyFormatter.formatCurrency(
            amount = value,
            currencyCode = mainCurrency,
            locale = platformLocale,
            showDecimals = false,
        )
    }

    val animatables = spendingPerCategory.keys.associateWith {
        remember(it) { Animatable(0f) }
    }

    LaunchedEffect(spendingTimeframe, spendingPerCategory) {
        // Reset all animations to 0 first
        animatables.values.forEach { animatable ->
            animatable.snapTo(0f)
        }
        
        // Then animate to target values
        spendingPerCategory.forEach { (categoryName, spending) ->
            val proportion = if (maxSpending > 0) (spending / maxSpending).toFloat() else 0f
            launch {
                animatables[categoryName]?.animateTo(
                    targetValue = proportion,
                    animationSpec = tween(durationMillis = 800),
                )
            }
        }
    }

    Row(modifier = modifier.fillMaxWidth()) {
        YAxis(
            labels = yAxisLabels,
            modifier = Modifier.padding(end = 8.dp),
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            val barCount = spendingPerCategory.size
            val barWidth = size.width / (barCount * 1.5f)
            val spacing = barWidth / 2

            spendingPerCategory.keys.forEachIndexed { index, categoryName ->
                val category = categories.find { (name) -> name == categoryName }
                if (category != null) {
                    val barHeight = size.height * (animatables[categoryName]?.value ?: 0f)
                    val x = (index * (barWidth + spacing)) + (spacing / 2)
                    drawRoundRect(
                        color = category.color,
                        topLeft = androidx.compose.ui.geometry.Offset(x, size.height - barHeight),
                        size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(x = 12f, y = 12f),
                    )
                }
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
            Text(text = label, style = style)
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
    payables: List<PayableItemData>,
    mainCurrency: String,
) {
    val (spacing, _, _, cardDimensions) = LocalAppDimensions.current
    
    // Calculate forecasts
    val monthlyTotal = remember(payables) {
        var total = 0.0
        for (payable in payables) {
            total += monthlyEquivalentCost(payable)
        }
        total
    }

    val forecast3m = monthlyTotal * 3
    val forecast6m = monthlyTotal * 6
    val forecast1y = monthlyTotal * 12

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.section),
    ) {
        AppSectionHeader(
            text = "Spending Forecast",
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
                if (payables.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No active subscriptions to forecast.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                } else {
                    ForecastBarChart(
                        value1 = forecast3m,
                        value2 = forecast6m,
                        value3 = forecast1y,
                    )
                    
                    Spacer(modifier = Modifier.height(spacing.lg))
                    
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        ForecastPeriodItem(
                            label = "Next 3 Months",
                            amount = forecast3m,
                            mainCurrency = mainCurrency,
                            trend = "Stable",
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                        ForecastPeriodItem(
                            label = "Next 6 Months",
                            amount = forecast6m,
                            mainCurrency = mainCurrency,
                            trend = "Stable",
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        ForecastPeriodItem(
                            label = "Next 1 Year",
                            amount = forecast1y,
                            mainCurrency = mainCurrency,
                            trend = "Stable",
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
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
    val maxValue = value3.coerceAtLeast(1.0)
    val anim1 = remember { Animatable(0f) }
    val anim2 = remember { Animatable(0f) }
    val anim3 = remember { Animatable(0f) }

    LaunchedEffect(value1, value2, value3) {
        anim1.animateTo((value1 / maxValue).toFloat(), tween(800, delayMillis = 0))
        anim2.animateTo((value2 / maxValue).toFloat(), tween(800, delayMillis = 200))
        anim3.animateTo((value3 / maxValue).toFloat(), tween(800, delayMillis = 400))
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
            label = "3M",
        )
        ForecastBar(
            progress = anim2.value,
            color = MaterialTheme.colorScheme.secondary,
            label = "6M",
        )
        ForecastBar(
            progress = anim3.value,
            color = MaterialTheme.colorScheme.primary,
            label = "1Y",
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
    trend: String,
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
        
        val icon = when (trend) {
            "Up" -> Icons.AutoMirrored.Filled.TrendingUp
            "Down" -> Icons.AutoMirrored.Filled.TrendingDown
            else -> Icons.AutoMirrored.Filled.TrendingFlat
        }
        
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        )
        
        Spacer(modifier = Modifier.width(8.dp))
        
        Text(
            text = CurrencyFormatter.formatCurrency(amount, mainCurrency, platformLocale),
            style = MaterialTheme.typography.bodyMediumEmphasized.withTabularNumbers(),
        )
    }
}

private fun monthlyEquivalentCost(payable: PayableItemData): Double {
    val amount = payable.convertedPrice ?: (payable.price.toDoubleOrNull() ?: 0.0)
    return when (payable.billingCycle) {
        "Weekly" -> amount * 4.345
        "Monthly" -> amount
        "Quarterly" -> amount / 3
        "Yearly" -> amount / 12
        else -> amount
    }
}
