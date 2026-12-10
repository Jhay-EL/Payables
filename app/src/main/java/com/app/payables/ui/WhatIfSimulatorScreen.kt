@file:Suppress("AssignedValueIsNeverRead", "UseDestructuring")

package com.app.payables.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.app.payables.R
import com.app.payables.data.AiSubscriptionAdvisorService
import com.app.payables.data.SpendingInsightsCalculator
import com.app.payables.theme.AdaptiveTabletopLayout
import com.app.payables.theme.AdaptiveTwoPaneLayout
import com.app.payables.theme.AppCollapsingTopBar
import com.app.payables.theme.AppGroupedCard
import com.app.payables.theme.AppHeroTitle
import com.app.payables.theme.AppHoldMarqueeText
import com.app.payables.theme.AppTextButton
import com.app.payables.theme.AppTopBarScaffold
import com.app.payables.theme.LocalAdaptiveLayoutInfo
import com.app.payables.theme.LocalAppDimensions
import com.app.payables.theme.appBarScreenBottomPadding
import com.app.payables.theme.rememberPinnedTopBarScrollBehavior
import com.app.payables.theme.rememberTitleFlingBehavior
import com.app.payables.theme.rememberTitleMagnetEffect
import com.app.payables.theme.rememberTitleTransitionState
import com.app.payables.util.CurrencyFormatter
import com.app.payables.util.LocalizedLabelMapper
import java.util.Locale

@Composable
fun WhatIfSimulatorScreen(
    activePayables: List<PayableItemData>,
    activeRecurring: List<PayableItemData>,
    mainCurrency: String,
    simulatedCancelIds: Set<String>,
    aiFlaggedIds: Set<String>,
    onSimulatedCancelIdsChange: (Set<String>) -> Unit,
    onBack: () -> Unit,
) {
    val (spacing, radii) = LocalAppDimensions.current
    val platformLocale = LocalLocale.current.platformLocale

    val whatIfResult by remember(activePayables, simulatedCancelIds) {
        derivedStateOf {
            AiSubscriptionAdvisorService.calculateWhatIfSavings(activePayables, simulatedCancelIds)
        }
    }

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

    val scrollState = rememberScrollState()
    val secondaryScrollState = rememberScrollState()
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    val summaryCardContent: @Composable (Boolean) -> Unit = { standalone ->
        AppGroupedCard(
            onClick = {},
            enabled = false,
            isFirst = true,
            isLast = standalone || activeRecurring.isEmpty(),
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
                        modifier = Modifier.weight(1f),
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
                                stringResource(R.string.advisor_simulator_prompt)
                            } else if (simulatedCancelIds.size == 1) {
                                stringResource(R.string.advisor_simulator_cancelling_one, simulatedCancelIds.size)
                            } else {
                                stringResource(R.string.advisor_simulator_cancelling_other, simulatedCancelIds.size)
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    if (simulatedCancelIds.isNotEmpty()) {
                        AppTextButton(
                            onClick = { onSimulatedCancelIdsChange(emptySet()) },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(stringResource(R.string.common_clear))
                        }
                    } else if (aiFlaggedIds.isNotEmpty()) {
                        AppTextButton(
                            onClick = { onSimulatedCancelIdsChange(aiFlaggedIds) },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(stringResource(R.string.advisor_ai_picks))
                        }
                    }
                }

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
                            text = stringResource(R.string.advisor_monthly_savings),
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
                            text = stringResource(R.string.advisor_yearly_savings),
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
                            text = stringResource(R.string.advisor_projected_monthly, projectedStr),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.advisor_reduction_percent, pctText),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }

    val checklistContent: @Composable (Boolean) -> Unit = { standaloneList ->
        if (activeRecurring.isEmpty()) {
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
            activeRecurring.forEachIndexed { index, payable ->
                val isChecked = payable.id in simulatedCancelIds
                val isAiPick = payable.id in aiFlaggedIds
                val monthlyCost = SpendingInsightsCalculator.monthlyEquivalentCost(payable)
                val monthlyStr = CurrencyFormatter.formatCurrency(monthlyCost, mainCurrency, platformLocale)
                val yearlyStr = CurrencyFormatter.formatCurrency(monthlyCost * 12.0, mainCurrency, platformLocale)

                AppGroupedCard(
                    onClick = {
                        onSimulatedCancelIdsChange(
                            if (isChecked) {
                                simulatedCancelIds - payable.id
                            } else {
                                simulatedCancelIds + payable.id
                            },
                        )
                    },
                    selected = isChecked,
                    isFirst = standaloneList && (index == 0),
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
                                onSimulatedCancelIdsChange(
                                    if (checked) {
                                        simulatedCancelIds + payable.id
                                    } else {
                                        simulatedCancelIds - payable.id
                                    },
                                )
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
                                            text = stringResource(R.string.advisor_ai_pick),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                            }
                            val localizedCategory = LocalizedLabelMapper.categoryLabel(payable.category)
                            AppHoldMarqueeText(
                                text = stringResource(
                                    R.string.advisor_simulator_item_subtitle,
                                    monthlyStr,
                                    yearlyStr,
                                    localizedCategory,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.advisor_section_simulator),
                titleTransitionState = titleTransitionState,
                scrollBehavior = topBarScrollBehavior,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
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
                            summaryCardContent(true)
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
                            checklistContent(true)
                            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
                        }
                    },
                )
            }
            adaptiveInfo.isDualPane -> {
                AdaptiveTwoPaneLayout(
                    adaptiveInfo = adaptiveInfo,
                    firstPaneWeight = 0.45f,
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
                            AppHeroTitle(
                                text = stringResource(R.string.advisor_section_simulator),
                                titleTransitionState = titleTransitionState,
                            )
                            summaryCardContent(true)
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
                            checklistContent(true)
                            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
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
                    AppHeroTitle(
                        text = stringResource(R.string.advisor_section_simulator),
                        titleTransitionState = titleTransitionState,
                    )
                    summaryCardContent(false)
                    if (activeRecurring.isNotEmpty()) {
                        checklistContent(false)
                    }
                    Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
                }
            }
        }
    }
}
