package com.app.payables.data

import kotlinx.serialization.Serializable

@Serializable
enum class AiFlagType(val label: String) {
    OVERLAP("Overlap"),
    HIGH_COST("High Cost"),
    PRICE_HIKE("Price Hike"),
    REVIEW("Consider Cutting"),
}

@Serializable
data class AiSubscriptionFlag(
    val payableId: String,
    val title: String,
    val reason: String,
    val flagType: AiFlagType = AiFlagType.REVIEW,
    val monthlySavings: Double = 0.0,
    val yearlySavings: Double = 0.0,
)

@Serializable
data class AiSavingTip(
    val title: String,
    val detail: String,
    val estimatedMonthlySavings: Double = 0.0,
    val relatedPayableIds: List<String> = emptyList(),
)

@Serializable
data class AiAdvisorReport(
    val generatedAtMillis: Long,
    val engineLabel: String,
    val mainCurrency: String,
    val executiveSummary: String,
    val spendingVerdict: String,
    val flaggedSubscriptions: List<AiSubscriptionFlag> = emptyList(),
    val savingTips: List<AiSavingTip> = emptyList(),
    val potentialMonthlySavings: Double = 0.0,
    val potentialYearlySavings: Double = 0.0,
)

/**
 * Deterministic result for the interactive "What-If Cancel" Savings Simulator.
 */
data class WhatIfSavingsResult(
    val selectedIds: Set<String>,
    val currentMonthlyTotal: Double,
    val projectedMonthlyTotal: Double,
    val monthlySavings: Double,
    val yearlySavings: Double,
    val percentReduction: Double,
)

data class AiQuestionAnswer(
    val question: String,
    val answer: String,
    val engineLabel: String,
)

data class AiChatTurn(
    val question: String,
    val answer: String,
)
