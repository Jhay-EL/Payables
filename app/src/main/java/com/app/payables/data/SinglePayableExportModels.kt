package com.app.payables.data

import kotlinx.serialization.Serializable

/**
 * Custom payment method metadata included in single-payable exports when the payable uses
 * a user-defined payment method.
 */
@Serializable
data class SinglePayablePaymentMethodExport(
    val name: String,
    val lastFourDigits: String? = null,
    val displayLabel: String,
    val isCustomMethod: Boolean = false,
)

/**
 * Single row in the exported payment schedule/history table.
 */
@Serializable
data class SinglePayablePaymentExportItem(
    val installmentNumber: Int,
    val dateIso: String,
    val displayDate: String,
    val status: String,
    val isUpcoming: Boolean,
    val amount: Double,
    val currency: String,
    val formattedAmount: String,
    val convertedAmount: Double? = null,
    val formattedConvertedAmount: String? = null,
    val mainCurrency: String? = null,
)

/**
 * Single price history segment exported alongside a payable.
 */
@Serializable
data class SinglePayablePriceHistoryExportItem(
    val effectiveDateIso: String,
    val displayDate: String,
    val amount: Double,
    val currency: String,
    val formattedAmount: String,
    val convertedAmount: Double? = null,
    val formattedConvertedAmount: String? = null,
    val mainCurrency: String? = null,
    val exchangeRate: Double? = null,
)

/**
 * Financial & count summary for an exported payable.
 */
@Serializable
data class SinglePayableExportSummary(
    val totalPaid: Double,
    val totalPaidCurrency: String,
    val totalPaidFormatted: String,
    val paidCount: Int,
    val scheduledCount: Int,
    val totalPaymentCount: Int,
    val remainingScheduledTotal: Double,
    val remainingScheduledCurrency: String,
    val remainingScheduledFormatted: String,
    val estimatedMonthlySpend: Double,
    val estimatedMonthlySpendFormatted: String,
    val estimatedYearlySpend: Double,
    val estimatedYearlySpendFormatted: String,
)

/**
 * Full metadata snapshot of a single exported payable.
 */
@Serializable
data class SinglePayableDetailsExport(
    val id: String,
    val title: String,
    val description: String,
    val planType: String,
    val status: String,
    val isRecurring: Boolean,
    val billingCycle: String,
    val activeAmount: Double,
    val activeAmountFormatted: String,
    val activeCurrency: String,
    val configuredAmount: Double,
    val configuredAmountFormatted: String,
    val configuredCurrency: String,
    val convertedAmount: Double? = null,
    val convertedAmountFormatted: String? = null,
    val mainCurrency: String? = null,
    val exchangeRate: Double? = null,
    val exchangeRateDisplay: String? = null,
    val subscribedSinceIso: String,
    val subscribedSinceDisplay: String,
    val billingScheduleLabel: String,
    val billingScheduleValue: String,
    val nextBillingDateIso: String? = null,
    val nextBillingDateDisplay: String? = null,
    val endDateIso: String? = null,
    val endDateDisplay: String,
    val paidThroughDateIso: String? = null,
    val paidThroughDateDisplay: String? = null,
    val pausedOnIso: String? = null,
    val pausedOnDisplay: String? = null,
    val finishedOnIso: String? = null,
    val finishedOnDisplay: String? = null,
    val createdAtIso: String,
    val createdAtDisplay: String,
    val category: String,
    val paymentMethod: SinglePayablePaymentMethodExport,
    val website: String,
    val notes: String,
    val iconName: String,
    val customIconUri: String? = null,
    val backgroundColorHex: String,
    val brandColors: List<String> = emptyList(),
    val isDuplicate: Boolean = false,
)

/**
 * Root JSON schema produced by Export -> JSON on ViewPayableScreen.
 */
@Serializable
data class SinglePayableExportPayload(
    val schemaVersion: Int = 1,
    val exportedAtIso: String,
    val exportedAtMillis: Long,
    val mainCurrency: String,
    val payable: SinglePayableDetailsExport,
    val summary: SinglePayableExportSummary,
    val priceHistory: List<SinglePayablePriceHistoryExportItem> = emptyList(),
    val paymentList: List<SinglePayablePaymentExportItem> = emptyList(),
)

/**
 * Prepared export bundle consumed by PDF, Excel (.xlsx), and JSON generators.
 */
data class SinglePayableExportData(
    val payload: SinglePayableExportPayload,
    val exportDateDisplay: String,
    val accentColorArgb: Int,
    val iconInitials: String,
    val hasForeignConversion: Boolean,
    val nextScheduledPriceLabel: String? = null,
    val nextScheduledPriceValue: String? = null,
)
