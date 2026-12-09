@file:Suppress("AssignedValueIsNeverRead", "UseDestructuring")

package com.app.payables.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.payables.PayablesApplication
import com.app.payables.data.AiFlagType
import com.app.payables.data.AiQuestionAnswer
import com.app.payables.data.AiSubscriptionAdvisorService
import com.app.payables.data.ExchangeRate
import com.app.payables.data.GeminiResult
import com.app.payables.data.NanoAvailability
import com.app.payables.data.SpendingInsightsCalculator
import com.app.payables.theme.*
import com.app.payables.util.CurrencyFormatter
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.util.Locale

private enum class AdvisorAnalysisUiState {
    Idle,
    Analyzing,
    Ready,
}

@Suppress("UseDestructuring")
@Composable
fun AiAdvisorScreen(
    onBack: () -> Unit = {},
    onOpenAiEngineSettings: () -> Unit = {},
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val platformLocale = LocalLocale.current.platformLocale
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val payableRepository = app?.payableRepository
    val currencyExchangeRepository = app?.currencyExchangeRepository
    val advisorService = app?.aiSubscriptionAdvisorService
    val geminiNanoService = app?.geminiNanoSubscriptionService
    val coroutineScope = rememberCoroutineScope()

    var mainCurrency by remember { mutableStateOf(settingsManager.getDefaultCurrency()) }
    var activeEngineLabel by remember { mutableStateOf(settingsManager.getActiveAiEngineDisplayName()) }
    var isOnDeviceMode by remember { mutableStateOf(settingsManager.isOnDeviceAiEnabled()) }
    var hasApiKey by remember { mutableStateOf(settingsManager.hasGeminiApiKey()) }
    var nanoReady by remember { mutableStateOf(value = false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        mainCurrency = settingsManager.getDefaultCurrency()
        activeEngineLabel = settingsManager.getActiveAiEngineDisplayName()
        isOnDeviceMode = settingsManager.isOnDeviceAiEnabled()
        hasApiKey = settingsManager.hasGeminiApiKey()
        if (isOnDeviceMode && (geminiNanoService != null)) {
            nanoReady = geminiNanoService.checkAvailability() is NanoAvailability.Available
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                mainCurrency = settingsManager.getDefaultCurrency()
                activeEngineLabel = settingsManager.getActiveAiEngineDisplayName()
                isOnDeviceMode = settingsManager.isOnDeviceAiEnabled()
                hasApiKey = settingsManager.hasGeminiApiKey()
                if (isOnDeviceMode && (geminiNanoService != null)) {
                    coroutineScope.launch {
                        nanoReady = geminiNanoService.checkAvailability() is NanoAvailability.Available
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isAiReady = if (isOnDeviceMode) nanoReady else hasApiKey

    val exchangeRates by remember(currencyExchangeRepository) {
        currencyExchangeRepository?.getAllRates() ?: flowOf(emptyList())
    }.collectAsState(initial = currencyExchangeRepository?.cachedRates ?: emptyList())
    val exchangeRatesByCode by remember(exchangeRates) {
        derivedStateOf { exchangeRates.associateBy(ExchangeRate::currencyCode) }
    }

    val rawAllPayables by remember(payableRepository) {
        payableRepository?.getAllPayables() ?: flowOf(emptyList())
    }.collectAsState(initial = payableRepository?.cachedPayables ?: emptyList())

    val allPayables by remember(rawAllPayables, mainCurrency, exchangeRatesByCode) {
        derivedStateOf {
            rawAllPayables.map { it.toEnrichedPayableItemData(mainCurrency, exchangeRatesByCode) }
        }
    }
    @Suppress("UseDestructuring")
    val activePayables by remember(allPayables) {
        derivedStateOf {
            allPayables.asSequence()
                .filter(fun(it) = !it.isPaused && !it.isFinished)
                .sortedByDescending { SpendingInsightsCalculator.monthlyEquivalentCost(it) }
                .toList()
        }
    }
    @Suppress("UseDestructuring")
    val activeRecurring by remember(activePayables) {
        derivedStateOf { activePayables.filter(fun(it) = it.isRecurring) }
    }

    var report by remember {
        mutableStateOf(
            if ((advisorService != null) && activePayables.isNotEmpty()) {
                advisorService.loadCachedReport(settingsManager, activePayables, mainCurrency)
            } else {
                null
            },
        )
    }
    var isAnalyzing by remember { mutableStateOf(value = false) }
    var analysisError by remember { mutableStateOf<String?>(null) }

    // Interactive What-If Cancel Simulator state
    var simulatedCancelIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    @Suppress("UseDestructuring")
    val whatIfResult by remember(activePayables, simulatedCancelIds) {
        derivedStateOf {
            AiSubscriptionAdvisorService.calculateWhatIfSavings(activePayables, simulatedCancelIds)
        }
    }

    // Animated simulator metrics for fluid feedback
    val animatedMonthlySavings by animateFloatAsState(
        targetValue = whatIfResult.monthlySavings.toFloat(),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "whatIfMonthlySavings",
    )
    val animatedYearlySavings by animateFloatAsState(
        targetValue = whatIfResult.yearlySavings.toFloat(),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "whatIfYearlySavings",
    )
    val animatedProjectedTotal by animateFloatAsState(
        targetValue = whatIfResult.projectedMonthlyTotal.toFloat(),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "whatIfProjectedTotal",
    )
    val animatedReductionFraction by animateFloatAsState(
        targetValue = (whatIfResult.percentReduction / 100.0).toFloat().coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "whatIfReductionFraction",
    )

    // Ask AI Q&A state
    var questionText by remember { mutableStateOf("") }
    var isAsking by remember { mutableStateOf(value = false) }
    var askError by remember { mutableStateOf<String?>(null) }
    var qaHistory by remember { mutableStateOf<List<AiQuestionAnswer>>(emptyList()) }

    LaunchedEffect(activePayables, mainCurrency, activeEngineLabel) {
        if ((advisorService != null) && activePayables.isNotEmpty() && (report == null)) {
            advisorService.loadCachedReport(settingsManager, activePayables, mainCurrency)?.let { cached ->
                report = cached
            }
        }
    }

    fun runAiAnalysis() {
        if ((advisorService == null) || isAnalyzing || activePayables.isEmpty()) return
        isAnalyzing = true
        analysisError = null
        coroutineScope.launch {
            when (
                val res = advisorService.generateReport(
                    activePayables = activePayables,
                    allPayables = allPayables,
                    mainCurrency = mainCurrency,
                    settingsManager = settingsManager,
                )
            ) {
                is GeminiResult.Success -> {
                    report = res.value
                    if (simulatedCancelIds.isEmpty()) {
                        val aiIds = res.value.flaggedSubscriptions.asSequence()
                            .mapNotNull { (payableId) -> payableId.takeIf(String::isNotBlank) }
                            .toSet()
                        if (aiIds.isNotEmpty()) {
                            simulatedCancelIds = aiIds
                        }
                    }
                }
                is GeminiResult.MissingApiKey ->
                    analysisError = "Configure your Gemini API key or switch to On-Device Nano in AI Engine settings."
                is GeminiResult.InvalidApiKey ->
                    analysisError = res.detail ?: "Invalid Gemini API key."
                is GeminiResult.RateLimitExceeded ->
                    analysisError = "Gemini rate limit reached. Try again shortly or switch model in AI Engine."
                is GeminiResult.HttpError ->
                    analysisError = "Gemini API error (${res.statusCode}): ${res.detail.orEmpty()}"
                is GeminiResult.NetworkError ->
                    analysisError = res.message ?: "Network error contacting AI engine."
                is GeminiResult.ParseError ->
                    analysisError = res.message ?: "Could not parse AI analysis response."
            }
            isAnalyzing = false
        }
    }

    fun submitQuestion(prompt: String) {
        val cleaned = prompt.trim()
        if (cleaned.isEmpty() || (advisorService == null) || isAsking || activePayables.isEmpty()) return
        questionText = ""
        isAsking = true
        askError = null
        coroutineScope.launch {
            when (
                val res = advisorService.askQuestion(
                    question = cleaned,
                    activePayables = activePayables,
                    allPayables = allPayables,
                    mainCurrency = mainCurrency,
                    settingsManager = settingsManager,
                )
            ) {
                is GeminiResult.Success -> {
                    qaHistory = listOf(res.value) + qaHistory.take(4)
                }
                is GeminiResult.MissingApiKey ->
                    askError = "Configure your AI Engine first."
                is GeminiResult.InvalidApiKey ->
                    askError = res.detail ?: "Invalid Gemini API key."
                is GeminiResult.RateLimitExceeded ->
                    askError = "Rate limit exceeded. Try again shortly."
                is GeminiResult.HttpError ->
                    askError = "API error (${res.statusCode}): ${res.detail.orEmpty()}"
                is GeminiResult.NetworkError ->
                    askError = res.message ?: "Network error."
                is GeminiResult.ParseError ->
                    askError = res.message ?: "Could not generate an answer."
            }
            isAsking = false
        }
    }

    val scrollState = rememberScrollState()
    val secondaryScrollState = rememberScrollState()
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    val aiFlaggedIds = remember(report) {
        report?.flaggedSubscriptions?.asSequence()?.mapNotNull { (payableId) -> payableId.takeIf(String::isNotBlank) }?.toSet() ?: emptySet()
    }

    val analysisUiState = when {
        isAnalyzing -> AdvisorAnalysisUiState.Analyzing
        report != null -> AdvisorAnalysisUiState.Ready
        else -> AdvisorAnalysisUiState.Idle
    }

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = "AI Advisor",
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
                            contentDescription = "AI Engine Settings",
                        )
                    }
                    if (isAiReady && activePayables.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(spacing.xs))
                        AppIconButton(
                            onClick = { runAiAnalysis() },
                            enabled = !isAnalyzing,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Refresh AI Analysis",
                            )
                        }
                    }
                },
            )
        },
    ) { paddingValues ->
        val analysisContent: @Composable (Boolean) -> Unit = { showHeroTitle ->
            if (showHeroTitle) {
                AppHeroTitle(
                    text = "AI Advisor",
                    titleTransitionState = titleTransitionState,
                )
            }

            // 1. AI Spending Analysis
            AppSectionHeader(text = "AI Spending Analysis")

            if (activePayables.isEmpty()) {
                AppGroupedCard(
                    onClick = {},
                    enabled = false,
                    isFirst = true,
                    isLast = true,
                ) {
                    Text(
                        text = "Add at least one active subscription to unlock AI savings insights.",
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
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        when (analysisUiState) {
                                AdvisorAnalysisUiState.Analyzing -> {
                                    val pulseTransition = rememberInfiniteTransition(label = "aiSparklePulse")
                                    val pulseScale by pulseTransition.animateFloat(
                                        initialValue = 0.92f,
                                        targetValue = 1.12f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(750, easing = FastOutSlowInEasing),
                                            repeatMode = RepeatMode.Reverse,
                                        ),
                                        label = "sparkleScale",
                                    )
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.AutoAwesome,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .graphicsLayer {
                                                        scaleX = pulseScale
                                                        scaleY = pulseScale
                                                    },
                                            )
                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = "Analyzing ${activePayables.size} subscriptions…",
                                                    style = MaterialTheme.typography.titleMedium,
                                                )
                                                Text(
                                                    text = activeEngineLabel,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        LinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(CircleShape),
                                        )
                                    }
                                }

                                AdvisorAnalysisUiState.Ready -> {
                                    val currentReport = report
                                    if (currentReport != null) {
                                        val animatedPotentialMonthly by animateFloatAsState(
                                            targetValue = currentReport.potentialMonthlySavings.toFloat(),
                                            animationSpec = spring(
                                                dampingRatio = 0.85f,
                                                stiffness = Spring.StiffnessLow,
                                            ),
                                            label = "potentialMonthlySavings",
                                        )
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            // Minimal verdict pill
                                            Box(
                                                modifier = Modifier
                                                    .background(
                                                        MaterialTheme.colorScheme.primaryContainer,
                                                        RoundedCornerShape(radii.badge),
                                                    )
                                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                            ) {
                                                Text(
                                                    text = currentReport.spendingVerdict,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    fontWeight = FontWeight.Medium,
                                                )
                                            }

                                            // Hero potential savings callout
                                            if (currentReport.potentialMonthlySavings > 0.0) {
                                                val monthlyStr = CurrencyFormatter.formatCurrency(
                                                    animatedPotentialMonthly.toDouble(),
                                                    mainCurrency,
                                                    platformLocale,
                                                )
                                                val yearlyStr = CurrencyFormatter.formatCurrency(
                                                    animatedPotentialMonthly.toDouble() * 12.0,
                                                    mainCurrency,
                                                    platformLocale,
                                                )
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(
                                                        text = "Up to $monthlyStr / mo",
                                                        style = MaterialTheme.typography.headlineMedium,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                    Text(
                                                        text = "$yearlyStr potential annual savings",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }

                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                            )

                                            Text(
                                                text = currentReport.executiveSummary,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    lineHeight = 22.sp,
                                                    letterSpacing = 0.15.sp,
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }

                                AdvisorAnalysisUiState.Idle -> {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        Text(
                                            text = "Spot overlapping services, recent price hikes, and personalized ways to reduce your recurring spend.",
                                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (!isAiReady) {
                                            AppButton(
                                                onClick = onOpenAiEngineSettings,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Tune,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text("Set Up AI Engine")
                                            }
                                        } else {
                                            AppButton(
                                                onClick = { runAiAnalysis() },
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.AutoAwesome,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text("Analyze My Subscriptions")
                                            }
                                        }
                                    }
                                }
                        }

                        if (!analysisError.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Error,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = analysisError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Subscriptions to Review
            val flags = report?.flaggedSubscriptions.orEmpty()
            if (flags.isNotEmpty()) {
                Column {
                    Spacer(modifier = Modifier.height(spacing.section + 4.dp))
                    AppSectionHeader(text = "Subscriptions to Review")
                    for ((index, flag) in flags.withIndex()) {
                        val monthlyStr = CurrencyFormatter.formatCurrency(flag.monthlySavings, mainCurrency, platformLocale)
                        val yearlyStr = CurrencyFormatter.formatCurrency(flag.yearlySavings, mainCurrency, platformLocale)
                        val isSimulated = flag.payableId.isNotBlank() && (flag.payableId in simulatedCancelIds)
                        val pillContainerColor by animateColorAsState(
                            targetValue = if (isSimulated) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            animationSpec = tween(220),
                            label = "flagSimPillBg",
                        )
                        val pillTextColor by animateColorAsState(
                            targetValue = if (isSimulated) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            animationSpec = tween(220),
                            label = "flagSimPillFg",
                        )

                        AppGroupedCard(
                            onClick = {
                                if (flag.payableId.isNotBlank()) {
                                    simulatedCancelIds = if (isSimulated) {
                                        simulatedCancelIds - flag.payableId
                                    } else {
                                        simulatedCancelIds + flag.payableId
                                    }
                                }
                            },
                            isFirst = index == 0,
                            isLast = index == flags.lastIndex,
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
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Warning,
                                            contentDescription = null,
                                            tint = when (flag.flagType) {
                                                AiFlagType.PRICE_HIKE -> MaterialTheme.colorScheme.error
                                                else -> MaterialTheme.colorScheme.tertiary
                                            },
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = flag.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .background(
                                                MaterialTheme.colorScheme.tertiaryContainer,
                                                RoundedCornerShape(radii.badge),
                                            )
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = flag.flagType.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        )
                                    }
                                }

                                Text(
                                    text = flag.reason,
                                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Saves $monthlyStr/mo · $yearlyStr/yr",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    if (flag.payableId.isNotBlank()) {
                                        Row(
                                            modifier = Modifier
                                                .background(pillContainerColor, RoundedCornerShape(radii.badge))
                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            if (isSimulated) {
                                                Icon(
                                                    imageVector = Icons.Filled.Check,
                                                    contentDescription = null,
                                                    tint = pillTextColor,
                                                    modifier = Modifier.size(13.dp),
                                                )
                                            }
                                            Text(
                                                text = if (isSimulated) "In simulator" else "Simulate",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = pillTextColor,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Ways to Save Money
            val tips = report?.savingTips.orEmpty()
            if (tips.isNotEmpty()) {
                Column {
                    Spacer(modifier = Modifier.height(spacing.section + 4.dp))
                    AppSectionHeader(text = "Ways to Save Money")
                    tips.forEachIndexed { index, tip ->
                        AppGroupedCard(
                            onClick = {},
                            enabled = false,
                            isFirst = index == 0,
                            isLast = index == tips.lastIndex,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                AppIconBadge(backgroundColor = MaterialTheme.colorScheme.secondaryContainer) {
                                    Icon(
                                        imageVector = Icons.Filled.Lightbulb,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(iconSizes.sm),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = tip.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = tip.detail,
                                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (tip.estimatedMonthlySavings > 0.0) {
                                        val estStr = CurrencyFormatter.formatCurrency(
                                            tip.estimatedMonthlySavings,
                                            mainCurrency,
                                            platformLocale,
                                        )
                                        Box(
                                            modifier = Modifier
                                                .background(
                                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                                    RoundedCornerShape(radii.badge),
                                                )
                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                        ) {
                                            Text(
                                                text = "Est. ~$estStr / month",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Interactive What-If Cancellation Simulator
        }

        val interactiveToolsContent: @Composable (Boolean) -> Unit = { addLeadingSpacer ->
            if (activeRecurring.isNotEmpty()) {
                if (addLeadingSpacer) {
                    Spacer(modifier = Modifier.height(spacing.section + 4.dp))
                }
                AppSectionHeader(text = "What-If Cancellation Simulator")

                AppGroupedCard(
                    onClick = {},
                    enabled = false,
                    isFirst = true,
                    isLast = false,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Savings,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = if (simulatedCancelIds.isEmpty()) {
                                        "Tap subscriptions to simulate"
                                    } else {
                                        "Cancelling ${simulatedCancelIds.size} item${if (simulatedCancelIds.size == 1) "" else "s"}"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            if (simulatedCancelIds.isNotEmpty()) {
                                AppTextButton(
                                    onClick = { simulatedCancelIds = emptySet() },
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Text("Clear")
                                }
                            } else if (aiFlaggedIds.isNotEmpty()) {
                                AppTextButton(
                                    onClick = { simulatedCancelIds = aiFlaggedIds },
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Text("AI Picks")
                                }
                            }
                        }

                        // Two-column minimal animated savings strip
                        val savedMonthlyStr = CurrencyFormatter.formatCurrency(
                            animatedMonthlySavings.toDouble(),
                            mainCurrency,
                            platformLocale,
                        )
                        val savedYearlyStr = CurrencyFormatter.formatCurrency(
                            animatedYearlySavings.toDouble(),
                            mainCurrency,
                            platformLocale,
                        )
                        val projectedStr = CurrencyFormatter.formatCurrency(
                            animatedProjectedTotal.toDouble(),
                            mainCurrency,
                            platformLocale,
                        )
                        val pctText = String.format(Locale.US, "%.0f%%", animatedReductionFraction * 100f)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "Monthly Savings",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = savedMonthlyStr,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "Yearly Savings",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = savedYearlyStr,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        // Animated reduction progress bar
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                progress = { animatedReductionFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Projected: $projectedStr / mo",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "$pctText reduction",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }

                activeRecurring.forEachIndexed { index, payable ->
                    val isChecked = payable.id in simulatedCancelIds
                    val isAiPick = payable.id in aiFlaggedIds
                    val monthlyCost = SpendingInsightsCalculator.monthlyEquivalentCost(payable)
                    val monthlyStr = CurrencyFormatter.formatCurrency(monthlyCost, mainCurrency, platformLocale)
                    val yearlyStr = CurrencyFormatter.formatCurrency(monthlyCost * 12.0, mainCurrency, platformLocale)

                    AppGroupedCard(
                        onClick = {
                            simulatedCancelIds = if (isChecked) {
                                simulatedCancelIds - payable.id
                            } else {
                                simulatedCancelIds + payable.id
                            }
                        },
                        selected = isChecked,
                        isFirst = false,
                        isLast = index == activeRecurring.lastIndex,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    simulatedCancelIds = if (checked) {
                                        simulatedCancelIds + payable.id
                                    } else {
                                        simulatedCancelIds - payable.id
                                    }
                                },
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    AppHoldMarqueeText(
                                        text = payable.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (isAiPick) {
                                        Box(
                                            modifier = Modifier
                                                .background(
                                                    MaterialTheme.colorScheme.primaryContainer,
                                                    RoundedCornerShape(radii.badge),
                                                )
                                                .padding(horizontal = 7.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = "AI Pick",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                    }
                                }
                                AppHoldMarqueeText(
                                    text = "$monthlyStr/mo · $yearlyStr/yr · ${payable.category}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // 5. Ask AI About Your Payables
            if (activePayables.isNotEmpty()) {
                Spacer(modifier = Modifier.height(spacing.section + 4.dp))
                AppSectionHeader(text = "Ask AI About Your Payables")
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
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        val quickPrompts = listOf(
                            "Which subscriptions overlap?",
                            "How can I cut 20% of my bill?",
                            "What costs me the most this year?",
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            quickPrompts.forEach { suggestion ->
                                AssistChip(
                                    onClick = { submitQuestion(suggestion) },
                                    enabled = isAiReady && !isAsking,
                                    shape = CircleShape,
                                    label = {
                                        Text(
                                            text = suggestion,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = questionText,
                                onValueChange = { questionText = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                enabled = isAiReady && !isAsking,
                                shape = RoundedCornerShape(24.dp),
                                placeholder = { Text("Ask about your subscriptions…") },
                            )
                            FilledIconButton(
                                onClick = { submitQuestion(questionText) },
                                enabled = isAiReady && !isAsking && questionText.isNotBlank(),
                                shapes = IconButtonDefaults.shapes(),
                                modifier = Modifier.size(48.dp),
                            ) {
                                if (isAsking) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Ask AI",
                                    )
                                }
                            }
                        }

                        if (!askError.isNullOrBlank()) {
                            Text(
                                text = askError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        qaHistory.forEach { (question, answer, _) ->
                            key(question + answer.hashCode()) {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    ),
                                    shape = MaterialTheme.shapes.large,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = question,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = answer,
                                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.lg))

            Text(
                text = "AI-generated insights and answers are for informational purposes only and do not constitute professional financial advice. Always verify subscription prices and billing terms directly.",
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
                            analysisContent(false)
                            Spacer(modifier = Modifier.height(spacing.md))
                        }
                    },
                    bottomPane = {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .imePadding()
                                .padding(horizontal = spacing.md)
                                .verticalScroll(secondaryScrollState),
                        ) {
                            Spacer(modifier = Modifier.height(spacing.sm))
                            interactiveToolsContent(false)
                        }
                    },
                )
            }
            adaptiveInfo.isDualPane -> {
                AdaptiveTwoPaneLayout(
                    adaptiveInfo = adaptiveInfo,
                    firstPaneWeight = 0.50f,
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
                            analysisContent(true)
                            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
                        }
                    },
                    secondPane = {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .imePadding()
                                .padding(horizontal = spacing.md)
                                .verticalScroll(secondaryScrollState),
                        ) {
                            Spacer(modifier = Modifier.height(spacing.md))
                            interactiveToolsContent(false)
                        }
                    },
                )
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = paddingValues.calculateTopPadding())
                        .imePadding()
                        .padding(horizontal = spacing.md)
                        .verticalScroll(
                            state = scrollState,
                            flingBehavior = titleFlingBehavior,
                        ),
                ) {
                    analysisContent(true)
                    interactiveToolsContent(true)
                }
            }
        }
    }
}
