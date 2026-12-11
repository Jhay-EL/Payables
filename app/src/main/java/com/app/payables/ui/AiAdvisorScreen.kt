@file:Suppress("AssignedValueIsNeverRead", "UseDestructuring")

package com.app.payables.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.core.net.toUri
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.AiFlagType
import com.app.payables.data.AiQuestionAnswer
import com.app.payables.data.AiSubscriptionAdvisorService
import com.app.payables.data.ExchangeRate
import com.app.payables.data.GeminiResult
import com.app.payables.data.NanoAvailability
import com.app.payables.data.SpendingInsightsCalculator
import com.app.payables.theme.*
import com.app.payables.ui.settings.ProminentDisclosureDialog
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

private enum class AdvisorSubScreen {
    Overview,
    Simulator,
}

private sealed class AiReportTarget {
    data object AdvisorReport : AiReportTarget()
    data class QuestionAnswer(val item: AiQuestionAnswer) : AiReportTarget()
}

@Suppress("UseDestructuring")
@Composable
fun AiAdvisorScreen(
    onBack: () -> Unit = {},
    onOpenAiEngineSettings: () -> Unit = {},
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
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
    var isLocalModelMode by remember { mutableStateOf(settingsManager.isLocalModelAiEnabled()) }
    var hasApiKey by remember { mutableStateOf(settingsManager.hasGeminiApiKey()) }
    var localModelReady by remember { mutableStateOf(settingsManager.hasReadyLocalAiModel()) }
    var nanoReady by remember { mutableStateOf(value = false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        mainCurrency = settingsManager.getDefaultCurrency()
        activeEngineLabel = settingsManager.getActiveAiEngineDisplayName()
        isOnDeviceMode = settingsManager.isOnDeviceAiEnabled()
        isLocalModelMode = settingsManager.isLocalModelAiEnabled()
        hasApiKey = settingsManager.hasGeminiApiKey()
        localModelReady = settingsManager.hasReadyLocalAiModel()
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
                isLocalModelMode = settingsManager.isLocalModelAiEnabled()
                hasApiKey = settingsManager.hasGeminiApiKey()
                localModelReady = settingsManager.hasReadyLocalAiModel()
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

    val isAiReady = when {
        isLocalModelMode -> localModelReady
        isOnDeviceMode -> nanoReady
        else -> hasApiKey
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

    // Interactive What-If Cancel Simulator state (shared with WhatIfSimulatorScreen)
    var showSimulator by rememberSaveable { mutableStateOf(value = false) }
    var simulatedCancelIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val whatIfResultState = remember(activePayables, simulatedCancelIds) {
        derivedStateOf {
            AiSubscriptionAdvisorService.calculateWhatIfSavings(activePayables, simulatedCancelIds)
        }
    }

    // Ask AI Q&A state
    var questionText by remember { mutableStateOf("") }
    var isAsking by remember { mutableStateOf(value = false) }
    var askError by remember { mutableStateOf<String?>(null) }
    var qaHistory by remember { mutableStateOf<List<AiQuestionAnswer>>(emptyList()) }

    // Cloud AI consent & AI content reporting state
    var showCloudConsentDialog by remember { mutableStateOf(value = false) }
    var pendingCloudAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var reportTarget by remember { mutableStateOf<AiReportTarget?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    fun runWithCloudConsentIfNeeded(action: () -> Unit) {
        val requiresConsent = !isOnDeviceMode && !isLocalModelMode &&
            !settingsManager.hasCloudAiDisclosureConsent()
        if (requiresConsent) {
            pendingCloudAction = action
            showCloudConsentDialog = true
        } else {
            action()
        }
    }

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
                    analysisError = resources.getString(R.string.advisor_error_missing_api_key)
                is GeminiResult.InvalidApiKey ->
                    analysisError = res.detail ?: resources.getString(R.string.advisor_error_invalid_api_key)
                is GeminiResult.RateLimitExceeded ->
                    analysisError = resources.getString(R.string.advisor_error_rate_limit)
                is GeminiResult.HttpError ->
                    analysisError = resources.getString(R.string.advisor_error_http, res.statusCode, res.detail.orEmpty())
                is GeminiResult.NetworkError ->
                    analysisError = res.message ?: resources.getString(R.string.advisor_error_network)
                is GeminiResult.ParseError ->
                    analysisError = res.message ?: resources.getString(R.string.advisor_error_parse)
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
                    askError = resources.getString(R.string.advisor_ask_error_missing_api_key)
                is GeminiResult.InvalidApiKey ->
                    askError = res.detail ?: resources.getString(R.string.advisor_error_invalid_api_key)
                is GeminiResult.RateLimitExceeded ->
                    askError = resources.getString(R.string.advisor_ask_error_rate_limit)
                is GeminiResult.HttpError ->
                    askError = resources.getString(R.string.advisor_ask_error_http, res.statusCode, res.detail.orEmpty())
                is GeminiResult.NetworkError ->
                    askError = res.message ?: resources.getString(R.string.advisor_ask_error_network)
                is GeminiResult.ParseError ->
                    askError = res.message ?: resources.getString(R.string.advisor_ask_error_parse)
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

    val activeSubScreen = if (showSimulator) AdvisorSubScreen.Simulator else AdvisorSubScreen.Overview

    BackHandler(enabled = showSimulator) {
        showSimulator = false
    }

    AnimatedContent(
        targetState = activeSubScreen,
        transitionSpec = AppTransitions.subScreenSharedAxisHorizontal(
            isForward = { initial, target -> target.ordinal > initial.ordinal },
        ),
        label = "AiAdvisorSubScreenTransition",
    ) { subScreen ->
        when (subScreen) {
            AdvisorSubScreen.Simulator -> {
                WhatIfSimulatorScreen(
                    activePayables = activePayables,
                    activeRecurring = activeRecurring,
                    mainCurrency = mainCurrency,
                    simulatedCancelIds = simulatedCancelIds,
                    aiFlaggedIds = aiFlaggedIds,
                    onSimulatedCancelIdsChange = { simulatedCancelIds = it },
                ) { showSimulator = false }
            }
            AdvisorSubScreen.Overview -> {
    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.advisor_title),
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
                    if (isAiReady && activePayables.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(spacing.xs))
                        AppIconButton(
                            onClick = { runWithCloudConsentIfNeeded { runAiAnalysis() } },
                            enabled = !isAnalyzing,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.advisor_cd_refresh_analysis),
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
                    text = stringResource(R.string.advisor_title),
                    titleTransitionState = titleTransitionState,
                )
            }

            // 1. AI Spending Analysis
            AppSectionHeader(text = stringResource(R.string.advisor_section_spending_analysis))

            if (activePayables.isEmpty()) {
                AppGroupedCard(
                    onClick = {},
                    enabled = false,
                    isFirst = true,
                    isLast = true,
                ) {
                    Text(
                        text = stringResource(R.string.advisor_empty_subscriptions),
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
                                                    text = if (activePayables.size == 1) {
                                                        stringResource(R.string.advisor_analyzing_one, activePayables.size)
                                                    } else {
                                                        stringResource(R.string.advisor_analyzing_other, activePayables.size)
                                                    },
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
                                            // Minimal verdict pill + Report AI output action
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
                                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                                ) {
                                                    Text(
                                                        text = currentReport.spendingVerdict,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        fontWeight = FontWeight.Medium,
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { reportTarget = AiReportTarget.AdvisorReport },
                                                    modifier = Modifier.size(32.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Flag,
                                                        contentDescription = stringResource(R.string.advisor_cd_report_ai),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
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
                                                        text = stringResource(R.string.advisor_up_to_monthly, monthlyStr),
                                                        style = MaterialTheme.typography.headlineMedium,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                    Text(
                                                        text = stringResource(R.string.advisor_potential_annual_savings, yearlyStr),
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
                                            text = stringResource(R.string.advisor_idle_description),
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
                                                Text(stringResource(R.string.advisor_setup_ai_engine))
                                            }
                                        } else {
                                            AppButton(
                                                onClick = { runWithCloudConsentIfNeeded { runAiAnalysis() } },
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.AutoAwesome,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(stringResource(R.string.advisor_analyze_subscriptions))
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
                    AppSectionHeader(text = stringResource(R.string.advisor_section_subscriptions_to_review))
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
                                            text = when (flag.flagType) {
                                                AiFlagType.OVERLAP -> stringResource(R.string.advisor_flag_overlap)
                                                AiFlagType.HIGH_COST -> stringResource(R.string.advisor_flag_high_cost)
                                                AiFlagType.PRICE_HIKE -> stringResource(R.string.advisor_flag_price_hike)
                                                AiFlagType.REVIEW -> stringResource(R.string.advisor_flag_review)
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }

                                Text(
                                    text = flag.reason,
                                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.advisor_saves_monthly_yearly, monthlyStr, yearlyStr),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(end = if (flag.payableId.isNotBlank()) 12.dp else 0.dp),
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
                                                text = if (isSimulated) {
                                                    stringResource(R.string.advisor_in_simulator)
                                                } else {
                                                    stringResource(R.string.advisor_simulate)
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = pillTextColor,
                                                maxLines = 1,
                                                softWrap = false,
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
                    AppSectionHeader(text = stringResource(R.string.advisor_section_ways_to_save))
                    tips.forEachIndexed { index, (title, detail, estimatedMonthlySavings) ->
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
                                        text = title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (estimatedMonthlySavings > 0.0) {
                                        val estStr = CurrencyFormatter.formatCurrency(
                                            estimatedMonthlySavings,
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
                                                text = stringResource(R.string.advisor_est_monthly_savings, estStr),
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
                AppSectionHeader(text = stringResource(R.string.advisor_section_simulator))

                val (_, _, _, monthlySavings, yearlySavings, percentReduction) = whatIfResultState.value
                val savedMonthlyStr = CurrencyFormatter.formatCurrency(
                    monthlySavings,
                    mainCurrency,
                    platformLocale,
                )
                val savedYearlyStr = CurrencyFormatter.formatCurrency(
                    yearlySavings,
                    mainCurrency,
                    platformLocale,
                )
                val pctText = String.format(Locale.US, "%.0f%%", percentReduction)

                AppGroupedCard(
                    onClick = { showSimulator = true },
                    isFirst = true,
                    isLast = true,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        AppIconBadge(backgroundColor = MaterialTheme.colorScheme.primaryContainer) {
                            Icon(
                                imageVector = Icons.Filled.Savings,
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
                                text = if (simulatedCancelIds.isEmpty()) {
                                    stringResource(R.string.advisor_section_simulator)
                                } else if (simulatedCancelIds.size == 1) {
                                    stringResource(R.string.advisor_simulator_cancelling_one, simulatedCancelIds.size)
                                } else {
                                    stringResource(R.string.advisor_simulator_cancelling_other, simulatedCancelIds.size)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (simulatedCancelIds.isEmpty()) {
                                    stringResource(R.string.advisor_simulator_prompt)
                                } else {
                                    stringResource(R.string.advisor_saves_monthly_yearly, savedMonthlyStr, savedYearlyStr)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (simulatedCancelIds.isEmpty()) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (simulatedCancelIds.isNotEmpty() && (percentReduction > 0.0)) {
                            Box(
                                modifier = Modifier
                                    .background(
                                        MaterialTheme.colorScheme.primaryContainer,
                                        RoundedCornerShape(radii.badge),
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "-$pctText",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 5. Ask AI About Your Payables
            if (activePayables.isNotEmpty()) {
                Spacer(modifier = Modifier.height(spacing.section + 4.dp))
                AppSectionHeader(text = stringResource(R.string.advisor_section_ask_ai))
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
                            stringResource(R.string.advisor_quick_prompt_overlap),
                            stringResource(R.string.advisor_quick_prompt_cut_bill),
                            stringResource(R.string.advisor_quick_prompt_most_expensive),
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            quickPrompts.forEach { suggestion ->
                                AssistChip(
                                    onClick = { runWithCloudConsentIfNeeded { submitQuestion(suggestion) } },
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
                                placeholder = { Text(stringResource(R.string.advisor_ask_placeholder)) },
                            )
                            FilledIconButton(
                                onClick = { runWithCloudConsentIfNeeded { submitQuestion(questionText) } },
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
                                        contentDescription = stringResource(R.string.advisor_cd_ask_ai),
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

                        qaHistory.forEach { qa ->
                            val (question, answer, _) = qa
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
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = question,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.weight(1f),
                                            )
                                            IconButton(
                                                onClick = { reportTarget = AiReportTarget.QuestionAnswer(qa) },
                                                modifier = Modifier.size(30.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Flag,
                                                    contentDescription = stringResource(R.string.advisor_cd_report_ai),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(17.dp),
                                                )
                                            }
                                        }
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
                text = stringResource(R.string.advisor_disclaimer),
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

    if (showCloudConsentDialog) {
        ProminentDisclosureDialog(
            titleRes = R.string.cloud_ai_consent_title,
            bodyRes = R.string.cloud_ai_consent_body,
            agreeRes = R.string.cloud_ai_consent_agree,
            cancelRes = R.string.cloud_ai_consent_cancel,
            onAgree = {
                settingsManager.setCloudAiDisclosureConsent(true)
                showCloudConsentDialog = false
                val action = pendingCloudAction
                pendingCloudAction = null
                action?.invoke()
            },
            onDismiss = {
                showCloudConsentDialog = false
                pendingCloudAction = null
            },
        )
    }

    reportTarget?.let { activeTarget ->
        val reasonResIds = listOf(
            R.string.advisor_report_reason_inaccurate,
            R.string.advisor_report_reason_inappropriate,
            R.string.advisor_report_reason_offtopic,
        )
        var selectedReasonRes by remember(activeTarget) { mutableIntStateOf(reasonResIds.first()) }
        val selectedReasonLabel = stringResource(selectedReasonRes)

        AppAlertDialog(
            onDismissRequest = { reportTarget = null },
            icon = { Icon(imageVector = Icons.Outlined.Flag, contentDescription = null) },
            title = { Text(stringResource(R.string.advisor_report_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.advisor_report_dialog_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    reasonResIds.forEach { reasonRes ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedReasonRes = reasonRes },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedReasonRes == reasonRes,
                                onClick = { selectedReasonRes = reasonRes },
                            )
                            Text(
                                text = stringResource(reasonRes),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                    AppTextButton(
                        onClick = {
                            val subject = resources.getString(R.string.advisor_report_email_subject, selectedReasonLabel)
                            val body = resources.getString(R.string.advisor_report_email_body, selectedReasonLabel, activeEngineLabel)
                            val mailto = "mailto:jl.temporary@outlook.it" +
                                "?subject=" + Uri.encode(subject) +
                                "&body=" + Uri.encode(body)
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_SENDTO, mailto.toUri()))
                            }
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(R.string.advisor_report_email_dev))
                    }
                }
            },
            confirmButton = {
                AppButton(
                    onClick = {
                        when (activeTarget) {
                            AiReportTarget.AdvisorReport -> {
                                settingsManager.clearAiAdvisorCache()
                                report = null
                            }
                            is AiReportTarget.QuestionAnswer -> {
                                qaHistory = qaHistory.filterNot { it === activeTarget.item }
                            }
                        }
                        reportTarget = null
                        coroutineScope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar(
                                message = resources.getString(R.string.advisor_report_submitted_snackbar, selectedReasonLabel),
                                duration = SnackbarDuration.Short,
                            )
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.advisor_report_submit_hide))
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = { reportTarget = null },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.advisor_report_cancel))
                }
            },
        )
    }
            }
        }
    }
}
