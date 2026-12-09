package com.app.payables.api

import androidx.annotation.RequiresApi
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionSerializable
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint
import com.app.payables.PayablesApplication

@AppFunctionSerializable(isDescribedByKDoc = true)
data class AgentSpendingSummary(
    /** True if Payables external agent access is enabled by the user. */
    val enabled: Boolean,
    /** Human-readable status or error note if disabled. */
    val note: String,
    /** User's main currency code (ISO 4217, e.g. EUR, USD). */
    val currency: String,
    /** Total recurring subscription cost normalized per month. */
    val monthlyTotal: Double,
    /** Total recurring subscription cost normalized per year. */
    val yearlyTotal: Double,
    /** Remaining scheduled payments due before the end of the current month. */
    val dueRemainingThisMonth: Double,
    /** Scheduled payments due next month. */
    val dueNextMonth: Double,
    /** Amount already billed/paid so far this month. */
    val paidThisMonth: Double,
    /** Number of active payables. */
    val activeCount: Int,
    /** Number of paused payables. */
    val pausedCount: Int,
    /** Highest-spending category name, if any. */
    val topCategoryName: String?,
    /** Monthly spend in the highest-spending category. */
    val topCategoryMonthlyTotal: Double,
)

@AppFunctionSerializable(isDescribedByKDoc = true)
data class AgentPayableItem(
    val id: String,
    val title: String,
    val amount: Double,
    val currency: String,
    val monthlyEquivalentInMainCurrency: Double,
    val mainCurrency: String,
    val billingCycle: String,
    val nextDueDateIso: String,
    val daysUntilDue: Long,
    val category: String,
    val status: String,
)

@AppFunctionSerializable(isDescribedByKDoc = true)
data class AgentPayablesListResponse(
    val enabled: Boolean,
    val note: String,
    val items: List<AgentPayableItem>,
)

@AppFunctionSerializable(isDescribedByKDoc = true)
data class AgentCancellationSavingsResponse(
    val enabled: Boolean,
    val note: String,
    val currency: String,
    val matchedTitles: List<String>,
    val currentMonthlyTotal: Double,
    val projectedMonthlyTotal: Double,
    val monthlySavings: Double,
    val yearlySavings: Double,
)

@AppFunctionSerializable(isDescribedByKDoc = true)
data class AgentActionResponse(
    val success: Boolean,
    val message: String,
    val payableTitle: String?,
    val nextDueDateIso: String?,
)

/**
 * Jetpack AppFunctions service entry point (Android 16+ / API 36+) enabling on-device OS AI agents
 * (such as Gemini on Android) to query subscriptions, simulate savings, and run opt-in actions
 * locally without launching the UI.
 */
@RequiresApi(36)
@AppFunctionServiceEntryPoint(
    serviceName = "PayablesAppFunctionService",
    appFunctionXmlFileName = "payables_app_function_service",
)
abstract class BasePayablesAppFunctionService : AppFunctionService() {

    private fun queryService(): PayablesQueryService {
        return (applicationContext as PayablesApplication).payablesQueryService
    }

    /**
     * Returns the user's total subscription and bill costs for this month, next month, and per year,
     * along with active counts and top spending category.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getMonthlySpendingSummary(): AgentSpendingSummary {
        val svc = queryService()
        if (!svc.isApiEnabled()) {
            return AgentSpendingSummary(
                enabled = false,
                note = "External AI agent access is disabled. Enable it in Payables -> Settings -> AI Agents & External API.",
                currency = "",
                monthlyTotal = 0.0,
                yearlyTotal = 0.0,
                dueRemainingThisMonth = 0.0,
                dueNextMonth = 0.0,
                paidThisMonth = 0.0,
                activeCount = 0,
                pausedCount = 0,
                topCategoryName = null,
                topCategoryMonthlyTotal = 0.0,
            )
        }
        val s = svc.getSpendingSummary()
        return AgentSpendingSummary(
            enabled = true,
            note = "OK",
            currency = s.currency,
            monthlyTotal = s.monthlyTotal,
            yearlyTotal = s.yearlyTotal,
            dueRemainingThisMonth = s.dueRemainingThisMonth,
            dueNextMonth = s.dueNextMonth,
            paidThisMonth = s.paidThisMonth,
            activeCount = s.activeCount,
            pausedCount = s.pausedCount,
            topCategoryName = s.topCategoryName,
            topCategoryMonthlyTotal = s.topCategoryMonthlyTotal,
        )
    }

    /**
     * Lists active or paused subscriptions/bills, optionally filtered by category name or search query.
     *
     * @param category Optional category name filter (e.g. Entertainment, Streaming).
     * @param query Optional search text matching subscription title or description.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun listSubscriptions(
        category: String?,
        query: String?,
    ): AgentPayablesListResponse {
        val svc = queryService()
        if (!svc.isApiEnabled()) {
            return AgentPayablesListResponse(
                enabled = false,
                note = "External AI agent access is disabled in Payables Settings.",
                items = emptyList(),
            )
        }
        if (!svc.isDetailSharingEnabled()) {
            return AgentPayablesListResponse(
                enabled = true,
                note = "Payables is set to Totals-Only privacy mode. Enable 'Allow full subscription list' in Settings to list individual items.",
                items = emptyList(),
            )
        }
        val items = svc.getPayables(
            status = "active",
            category = category,
            query = query,
            enforceDetailScope = true,
        ).map { it.toAgentItem() }
        return AgentPayablesListResponse(
            enabled = true,
            note = "Found ${items.size} subscriptions.",
            items = items,
        )
    }

    /**
     * Lists upcoming subscriptions and bills due within the specified number of days.
     *
     * @param daysAhead Number of days ahead to check (default 30, e.g. 7 for this week).
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getUpcomingPayments(daysAhead: Int): AgentPayablesListResponse {
        val svc = queryService()
        if (!svc.isApiEnabled()) {
            return AgentPayablesListResponse(
                enabled = false,
                note = "External AI agent access is disabled in Payables Settings.",
                items = emptyList(),
            )
        }
        if (!svc.isDetailSharingEnabled()) {
            return AgentPayablesListResponse(
                enabled = true,
                note = "Totals-Only privacy mode is enabled in Payables Settings.",
                items = emptyList(),
            )
        }
        val items = svc.getUpcomingPayments(
            daysAhead = daysAhead.coerceIn(1, 365),
            enforceDetailScope = true,
        ).map { it.toAgentItem() }
        return AgentPayablesListResponse(
            enabled = true,
            note = "Found ${items.size} payments due within $daysAhead days.",
            items = items,
        )
    }

    /**
     * Calculates exact monthly and yearly savings if the user cancels the specified subscriptions.
     *
     * @param subscriptionNames List of subscription names to simulate cancelling (e.g. ["Netflix", "Spotify"]).
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun calculateCancellationSavings(
        subscriptionNames: List<String>,
    ): AgentCancellationSavingsResponse {
        val svc = queryService()
        if (!svc.isApiEnabled()) {
            return AgentCancellationSavingsResponse(
                enabled = false,
                note = "External AI agent access is disabled in Payables Settings.",
                currency = "",
                matchedTitles = emptyList(),
                currentMonthlyTotal = 0.0,
                projectedMonthlyTotal = 0.0,
                monthlySavings = 0.0,
                yearlySavings = 0.0,
            )
        }
        if (!svc.isDetailSharingEnabled()) {
            return AgentCancellationSavingsResponse(
                enabled = true,
                note = "Totals-Only privacy mode is enabled in Payables Settings.",
                currency = "",
                matchedTitles = emptyList(),
                currentMonthlyTotal = 0.0,
                projectedMonthlyTotal = 0.0,
                monthlySavings = 0.0,
                yearlySavings = 0.0,
            )
        }
        val res = svc.simulateCancellationSavings(subscriptionNames)
        return AgentCancellationSavingsResponse(
            enabled = true,
            note = if (res.matchedTitles.isEmpty()) "No matching subscriptions found." else "OK",
            currency = res.currency,
            matchedTitles = res.matchedTitles,
            currentMonthlyTotal = res.currentMonthlyTotal,
            projectedMonthlyTotal = res.projectedMonthlyTotal,
            monthlySavings = res.monthlySavings,
            yearlySavings = res.yearlySavings,
        )
    }

    /**
     * Marks an active subscription or bill as paid for the current billing cycle and advances it to the next due date.
     * Requires the user to enable agent write actions in Payables Settings.
     *
     * @param payableName The name of the subscription or bill to mark as paid (e.g. "Netflix", "Discord").
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun markPayableAsPaid(payableName: String): AgentActionResponse {
        val outcome = queryService().markPayableAsPaidByQuery(payableName)
        return AgentActionResponse(
            success = outcome.success,
            message = outcome.message,
            payableTitle = outcome.payableTitle,
            nextDueDateIso = outcome.nextDueDateIso,
        )
    }

    /**
     * Pauses an active subscription or bill so it is temporarily excluded from active spending totals.
     * Requires the user to enable agent write actions in Payables Settings.
     *
     * @param payableName The name of the subscription or bill to pause.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun pausePayable(payableName: String): AgentActionResponse {
        val outcome = queryService().pausePayableByQuery(payableName)
        return AgentActionResponse(
            success = outcome.success,
            message = outcome.message,
            payableTitle = outcome.payableTitle,
            nextDueDateIso = outcome.nextDueDateIso,
        )
    }

    /**
     * Resumes a paused subscription or bill.
     * Requires the user to enable agent write actions in Payables Settings.
     *
     * @param payableName The name of the paused subscription or bill to resume.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun resumePayable(payableName: String): AgentActionResponse {
        val outcome = queryService().unpausePayableByQuery(payableName)
        return AgentActionResponse(
            success = outcome.success,
            message = outcome.message,
            payableTitle = outcome.payableTitle,
            nextDueDateIso = outcome.nextDueDateIso,
        )
    }

    private fun PayableApiItemDto.toAgentItem() = AgentPayableItem(
        id = id,
        title = title,
        amount = amount,
        currency = currency,
        monthlyEquivalentInMainCurrency = monthlyEquivalent,
        mainCurrency = mainCurrency,
        billingCycle = billingCycle,
        nextDueDateIso = nextDueDateIso,
        daysUntilDue = daysUntilDue,
        category = category,
        status = status,
    )
}
