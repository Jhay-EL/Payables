package com.app.payables.api

import android.content.Intent
import androidx.annotation.RequiresApi
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionSerializable
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint
import com.app.payables.MainActivity
import com.app.payables.PayablesApplication
import com.app.payables.util.AppNotificationManager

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

@AppFunctionSerializable(isDescribedByKDoc = true)
data class AgentCreatePayableResponse(
    /** True if the payable draft was validated and staged for user review. */
    val success: Boolean,
    /** Always true on success: the user must confirm the draft in Payables before it is saved to the database. */
    val pendingReview: Boolean,
    /** Human-readable status or validation error message to relay to the user. */
    val message: String,
    /** Unique ID of the staged draft awaiting review, if created. */
    val draftId: String?,
    /** Normalized title of the drafted payable. */
    val title: String?,
    /** Normalized amount formatted to two decimals. */
    val amount: String?,
    /** Resolved ISO 4217 currency code (e.g. EUR, USD). */
    val currency: String?,
    /** Resolved billing cycle (Weekly, Monthly, Quarterly, Yearly, or One-time). */
    val billingCycle: String?,
    /** Resolved billing / due date in YYYY-MM-DD format. */
    val billingDateIso: String?,
    /** Matched category name or "Not set". */
    val category: String?,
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

    /**
     * Drafts a new subscription or bill in Payables and opens a review screen so the user can
     * inspect, edit, and confirm it before it is saved to the database.
     * Always ask the user for the title, amount, billing/due date, and billing cycle if they did
     * not provide them before calling this function.
     * Requires the user to enable agent write actions in Payables Settings.
     *
     * @param title Name of the subscription or bill (e.g. "Netflix", "Spotify", "Rent").
     * @param amount Numeric price/amount of the payable (must be greater than 0, e.g. 15.99).
     * @param billingDateIso Due date or billing start date in ISO YYYY-MM-DD format (e.g. "2026-12-15").
     * @param billingCycle Billing frequency: "Weekly", "Monthly", "Quarterly", or "Yearly". Ignored when isRecurring is false.
     * @param currency Optional ISO 4217 currency code (e.g. "USD", "EUR"). Defaults to the user's main currency if omitted.
     * @param category Optional category name (e.g. "Entertainment", "Utilities"). Defaults to "Not set" if omitted or unmatched.
     * @param isRecurring Optional flag indicating whether this payable repeats (default true). Pass false for a one-time bill.
     * @param description Optional short plan or billing description (e.g. "Standard Plan").
     * @param notes Optional additional notes for the payable.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun createPayable(
        title: String,
        amount: Double,
        billingDateIso: String,
        billingCycle: String,
        currency: String?,
        category: String?,
        isRecurring: Boolean?,
        description: String?,
        notes: String?,
    ): AgentCreatePayableResponse {
        val outcome = queryService().stagePayableForReview(
            title = title,
            amount = amount,
            billingDateIso = billingDateIso,
            billingCycle = billingCycle,
            currency = currency,
            category = category,
            isRecurring = isRecurring ?: true,
            description = description,
            notes = notes,
        )
        val draft = outcome.draft
        if (outcome.success && draft != null) {
            AppNotificationManager(applicationContext).sendAgentPayableReviewNotification(
                payableTitle = draft.title,
                amountText = "${draft.amount} ${draft.currency}",
                billingCycle = draft.billingCycle,
                dueDateIso = draft.billingDateIso,
            )
            // Best-effort launch directly into the review screen (Android may restrict background launches)
            runCatching {
                val reviewIntent = Intent(applicationContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(MainActivity.EXTRA_OPEN_AGENT_REVIEW, true)
                }
                applicationContext.startActivity(reviewIntent)
            }
        }
        return AgentCreatePayableResponse(
            success = outcome.success,
            pendingReview = outcome.pendingReview,
            message = outcome.message,
            draftId = draft?.id,
            title = draft?.title,
            amount = draft?.amount,
            currency = draft?.currency,
            billingCycle = draft?.billingCycle,
            billingDateIso = draft?.billingDateIso,
            category = draft?.category,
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
