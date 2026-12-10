package com.app.payables.api

import com.app.payables.data.BreakdownDimension
import com.app.payables.data.CategoryRepository
import com.app.payables.data.CurrencyExchangeRepository
import com.app.payables.data.CurrencyList
import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.data.PayableRepository
import com.app.payables.data.SpendingInsightsCalculator
import com.app.payables.data.SpendingTimeframe
import com.app.payables.ui.PayableItemData
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

@Serializable
data class PayablesSummaryDto(
    val currency: String,
    val monthlyTotal: Double,
    val yearlyTotal: Double,
    val dueRemainingThisMonth: Double,
    val dueNextMonth: Double,
    val paidThisMonth: Double,
    val activeCount: Int,
    val pausedCount: Int,
    val finishedCount: Int,
    val topCategoryName: String? = null,
    val topCategoryMonthlyTotal: Double = 0.0,
    val generatedAtIso: String,
)

@Serializable
data class PayableApiItemDto(
    val id: String,
    val title: String,
    val description: String,
    val amount: Double,
    val currency: String,
    val convertedAmount: Double,
    val mainCurrency: String,
    val monthlyEquivalent: Double,
    val billingCycle: String,
    val isRecurring: Boolean,
    val nextDueDateIso: String,
    val daysUntilDue: Long,
    val category: String,
    val status: String, // active | paused | finished
)

@Serializable
data class CategoryBreakdownApiDto(
    val category: String,
    val monthlyTotal: Double,
    val yearlyTotal: Double,
    val activeCount: Int,
    val currency: String,
)

@Serializable
data class CancellationSavingsApiDto(
    val currency: String,
    val matchedTitles: List<String>,
    val unmatchedQueries: List<String>,
    val currentMonthlyTotal: Double,
    val projectedMonthlyTotal: Double,
    val monthlySavings: Double,
    val yearlySavings: Double,
)

@Serializable
data class AgentActionOutcomeDto(
    val success: Boolean,
    val message: String,
    val payableId: String? = null,
    val payableTitle: String? = null,
    val nextDueDateIso: String? = null,
)

@Serializable
data class AgentStagePayableOutcomeDto(
    val success: Boolean,
    val pendingReview: Boolean = false,
    val message: String,
    val draft: PendingAgentPayableDraft? = null,
)

/**
 * Shared facade powering both Jetpack AppFunctions (on-device OS AI agents)
 * and the read-only ContentProvider API (3rd-party Android apps & automations).
 */
class PayablesQueryService(
    private val payableRepository: PayableRepository,
    private val categoryRepository: CategoryRepository,
    private val currencyExchangeRepository: CurrencyExchangeRepository,
    private val settingsManager: SettingsManager,
    private val pendingPayableStore: AgentPendingPayableStore? = null,
) {

    companion object {
        val json = Json {
            encodeDefaults = true
            prettyPrint = true
            ignoreUnknownKeys = true
        }

        /**
         * Pure-Kotlin summary builder (unit-testable without Room/Android context).
         */
        internal fun buildSummary(
            allPayables: List<PayableItemData>,
            mainCurrency: String,
            today: LocalDate = LocalDate.now(),
        ): PayablesSummaryDto {
            val active = allPayables.filter { !it.isPaused && !it.isFinished }
            val paused = allPayables.filter { it.isPaused && !it.isFinished }
            val finished = allPayables.filter { it.isFinished }

            val dashSummary = SpendingInsightsCalculator.summarizeForDashboard(active)
            val forecast = SpendingInsightsCalculator.calculateSpendingForecast(active, today = today)
            val history = SpendingInsightsCalculator.calculateHistoricalSpend(allPayables, today = today)

            return PayablesSummaryDto(
                currency = mainCurrency,
                monthlyTotal = round2(dashSummary.monthlyTotal),
                yearlyTotal = round2(dashSummary.monthlyTotal * 12.0),
                dueRemainingThisMonth = round2(forecast.dueRemainingThisMonth),
                dueNextMonth = round2(forecast.dueNextMonth),
                paidThisMonth = round2(history.paidThisMonth),
                activeCount = active.size,
                pausedCount = paused.size,
                finishedCount = finished.size,
                topCategoryName = dashSummary.topCategoryName,
                topCategoryMonthlyTotal = round2(dashSummary.topCategoryAmount),
                generatedAtIso = today.toString(),
            )
        }

        internal fun mapEntityToApiItem(
            entity: Payable,
            enriched: PayableItemData,
            mainCurrency: String,
            today: LocalDate = LocalDate.now(),
        ): PayableApiItemDto {
            val billingDate = LocalDate.ofEpochDay(entity.billingDateMillis / Payable.MILLIS_PER_DAY)
            val endDate = entity.endDateMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
            val paidThrough = entity.paidThroughMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
            val nextDue = Payable.resolveDisplayDueDate(
                billingDate = billingDate,
                cycle = entity.billingCycle,
                isRecurring = entity.isRecurring,
                endDate = endDate,
                today = today,
                paidThroughDate = paidThrough,
            )
            val daysUntil = ChronoUnit.DAYS.between(today, nextDue)
            val rawAmt = SpendingInsightsCalculator.parseAmount(enriched.price)
            val converted = enriched.convertedPrice ?: rawAmt
            val monthlyEq = SpendingInsightsCalculator.monthlyEquivalentCost(enriched)
            val status = when {
                entity.isFinished -> "finished"
                entity.isPaused -> "paused"
                else -> "active"
            }

            return PayableApiItemDto(
                id = entity.id,
                title = entity.title,
                description = entity.description,
                amount = round2(rawAmt),
                currency = enriched.currency,
                convertedAmount = round2(converted),
                mainCurrency = mainCurrency,
                monthlyEquivalent = round2(monthlyEq),
                billingCycle = entity.billingCycle,
                isRecurring = entity.isRecurring,
                nextDueDateIso = nextDue.toString(),
                daysUntilDue = daysUntil,
                category = entity.category,
                status = status,
            )
        }

        internal fun filterItems(
            items: List<PayableApiItemDto>,
            status: String = "active",
            category: String? = null,
            dueWithinDays: Int? = null,
            query: String? = null,
        ): List<PayableApiItemDto> {
            val normalizedStatus = status.trim().lowercase(Locale.ROOT).ifEmpty { "active" }
            val normalizedCategory = category?.trim().orEmpty()
            val normalizedQuery = query?.trim()?.lowercase(Locale.ROOT).orEmpty()

            return items.filter { item ->
                val matchesStatus = normalizedStatus == "all" || item.status == normalizedStatus
                val matchesCategory = normalizedCategory.isEmpty() ||
                    item.category.equals(normalizedCategory, ignoreCase = true)
                val matchesDue = dueWithinDays == null ||
                    (item.daysUntilDue in 0L..dueWithinDays.coerceAtLeast(0).toLong())
                val matchesQuery = normalizedQuery.isEmpty() ||
                    item.title.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                    item.description.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                    item.category.lowercase(Locale.ROOT).contains(normalizedQuery)

                matchesStatus && matchesCategory && matchesDue && matchesQuery
            }.sortedBy { it.daysUntilDue }
        }

        internal fun computeCancellationSavings(
            activePayables: List<PayableItemData>,
            subscriptionNames: List<String>,
            mainCurrency: String,
        ): CancellationSavingsApiDto {
            val recurring = activePayables.filter { it.isRecurring && !it.isPaused && !it.isFinished }
            val currentMonthly = recurring.sumOf { SpendingInsightsCalculator.monthlyEquivalentCost(it) }

            val matched = mutableListOf<PayableItemData>()
            val unmatched = mutableListOf<String>()

            for (rawName in subscriptionNames) {
                val needle = rawName.trim().lowercase(Locale.ROOT)
                if (needle.isEmpty()) continue
                val found = recurring.firstOrNull { it.name.trim().lowercase(Locale.ROOT) == needle }
                    ?: recurring.firstOrNull {
                        val hay = it.name.trim().lowercase(Locale.ROOT)
                        hay.contains(needle) || needle.contains(hay)
                    }
                if (found != null) {
                    if (matched.none { it.id == found.id }) matched.add(found)
                } else {
                    unmatched.add(rawName.trim())
                }
            }

            val savedMonthly = matched.sumOf { SpendingInsightsCalculator.monthlyEquivalentCost(it) }
            val projected = (currentMonthly - savedMonthly).coerceAtLeast(0.0)

            return CancellationSavingsApiDto(
                currency = mainCurrency,
                matchedTitles = matched.map { it.name },
                unmatchedQueries = unmatched,
                currentMonthlyTotal = round2(currentMonthly),
                projectedMonthlyTotal = round2(projected),
                monthlySavings = round2(savedMonthly),
                yearlySavings = round2(savedMonthly * 12.0),
            )
        }

        internal fun buildCategoryBreakdown(
            activePayables: List<PayableItemData>,
            mainCurrency: String,
        ): List<CategoryBreakdownApiDto> {
            val monthlyMap = SpendingInsightsCalculator.calculateBreakdown(
                payables = activePayables,
                dimension = BreakdownDimension.Category,
                timeframe = SpendingTimeframe.Monthly,
            )
            return monthlyMap.entries
                .sortedByDescending { it.value }
                .map { (cat, monthly) ->
                    val count = activePayables.count {
                        it.isRecurring && (it.category.ifBlank { "Not set" } == cat)
                    }
                    CategoryBreakdownApiDto(
                        category = cat,
                        monthlyTotal = round2(monthly),
                        yearlyTotal = round2(monthly * 12.0),
                        activeCount = count,
                        currency = mainCurrency,
                    )
                }
        }

        private fun round2(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0

        internal fun normalizeBillingCycle(raw: String?, isRecurring: Boolean): String {
            if (!isRecurring) return "One-time"
            val cleaned = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return when {
                cleaned.startsWith("week") -> "Weekly"
                cleaned.startsWith("quarter") || cleaned == "3 months" || cleaned == "quarterly" -> "Quarterly"
                cleaned.startsWith("year") || cleaned.startsWith("annual") -> "Yearly"
                else -> "Monthly"
            }
        }

        internal fun normalizeCurrencyCode(raw: String?, defaultCurrency: String): String {
            val cleaned = raw?.trim()?.uppercase(Locale.ROOT).orEmpty()
            if (cleaned.isNotEmpty() && CurrencyList.isSupported(cleaned)) return cleaned
            return defaultCurrency.trim().uppercase(Locale.ROOT).ifEmpty { "EUR" }
        }

        internal fun parseBillingDateIso(raw: String?, today: LocalDate = LocalDate.now()): LocalDate? {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isEmpty()) return today
            return runCatching { LocalDate.parse(cleaned.take(10)) }.getOrNull()
        }

        internal fun buildPendingDraft(
            title: String,
            amount: Double,
            billingDateIso: String?,
            billingCycle: String?,
            currency: String?,
            category: String?,
            isRecurring: Boolean,
            description: String?,
            paymentMethod: String?,
            website: String?,
            notes: String?,
            defaultCurrency: String,
            existingCategories: List<String>,
            today: LocalDate = LocalDate.now(),
        ): Pair<PendingAgentPayableDraft?, String?> {
            val cleanTitle = title.trim()
            if (cleanTitle.isEmpty()) {
                return null to "Payable title is required. Please ask the user for the subscription or bill name."
            }
            if (!amount.isFinite() || amount <= 0.0) {
                return null to "A valid positive amount is required. Please ask the user how much \"$cleanTitle\" costs."
            }
            val parsedDate = parseBillingDateIso(billingDateIso, today)
                ?: return null to "Invalid due date \"$billingDateIso\". Please provide the date in YYYY-MM-DD format."

            val resolvedCurrency = normalizeCurrencyCode(currency, defaultCurrency)
            val resolvedCycle = normalizeBillingCycle(billingCycle, isRecurring)
            val requestedCategory = category?.trim().orEmpty()
            val resolvedCategory = if (requestedCategory.isEmpty()) {
                "Not set"
            } else {
                existingCategories.firstOrNull { it.equals(requestedCategory, ignoreCase = true) }
                    ?: existingCategories.firstOrNull {
                        it.lowercase(Locale.ROOT).contains(requestedCategory.lowercase(Locale.ROOT)) ||
                            requestedCategory.lowercase(Locale.ROOT).contains(it.lowercase(Locale.ROOT))
                    }
                    ?: "Not set"
            }
            val formattedAmount = String.format(Locale.US, "%.2f", round2(amount))

            val draft = PendingAgentPayableDraft(
                title = cleanTitle,
                amount = formattedAmount,
                currency = resolvedCurrency,
                billingDateIso = parsedDate.toString(),
                billingCycle = resolvedCycle,
                isRecurring = isRecurring,
                category = resolvedCategory,
                description = description?.trim().orEmpty(),
                paymentMethod = paymentMethod?.trim().orEmpty().ifBlank { "Not set" },
                website = website?.trim().orEmpty(),
                notes = notes?.trim().orEmpty(),
            )
            return draft to null
        }
    }

    fun isApiEnabled(): Boolean = settingsManager.isExternalApiEnabled()

    fun isDetailSharingEnabled(): Boolean = settingsManager.isExternalApiShareDetails()

    fun isWriteEnabled(): Boolean = settingsManager.isExternalApiEnabled() && settingsManager.isExternalApiAllowWrites()

    private suspend fun loadEnrichedEntities(
        today: LocalDate = LocalDate.now(),
    ): Triple<String, List<Pair<Payable, PayableItemData>>, List<PayableItemData>> {
        val mainCurrency = settingsManager.getDefaultCurrency()
        val rates = runCatching { currencyExchangeRepository.getAllRates().first() }.getOrDefault(emptyList())
        val ratesMap = rates.associateBy(ExchangeRate::currencyCode)
        val entities = payableRepository.getAllPayablesList()
        val pairs = entities.map { entity ->
            entity to entity.toEnrichedPayableItemData(mainCurrency, ratesMap, today = today)
        }
        return Triple(mainCurrency, pairs, pairs.map { it.second })
    }

    suspend fun getSpendingSummary(today: LocalDate = LocalDate.now()): PayablesSummaryDto {
        val (mainCurrency, _, allItems) = loadEnrichedEntities(today)
        return buildSummary(allItems, mainCurrency, today)
    }

    suspend fun getPayables(
        status: String = "active",
        category: String? = null,
        dueWithinDays: Int? = null,
        query: String? = null,
        enforceDetailScope: Boolean = true,
        today: LocalDate = LocalDate.now(),
    ): List<PayableApiItemDto> {
        if (enforceDetailScope && !isDetailSharingEnabled()) return emptyList()
        val (mainCurrency, pairs, _) = loadEnrichedEntities(today)
        val mapped = pairs.map { (entity, enriched) ->
            mapEntityToApiItem(entity, enriched, mainCurrency, today)
        }
        return filterItems(mapped, status = status, category = category, dueWithinDays = dueWithinDays, query = query)
    }

    suspend fun getUpcomingPayments(
        daysAhead: Int = 30,
        enforceDetailScope: Boolean = true,
        today: LocalDate = LocalDate.now(),
    ): List<PayableApiItemDto> {
        return getPayables(
            status = "active",
            dueWithinDays = daysAhead.coerceIn(1, 365),
            enforceDetailScope = enforceDetailScope,
            today = today,
        )
    }

    suspend fun getCategoryBreakdown(today: LocalDate = LocalDate.now()): List<CategoryBreakdownApiDto> {
        val (mainCurrency, _, allItems) = loadEnrichedEntities(today)
        val active = allItems.filter { !it.isPaused && !it.isFinished }
        return buildCategoryBreakdown(active, mainCurrency)
    }

    suspend fun simulateCancellationSavings(
        subscriptionNames: List<String>,
        today: LocalDate = LocalDate.now(),
    ): CancellationSavingsApiDto {
        val (mainCurrency, _, allItems) = loadEnrichedEntities(today)
        val active = allItems.filter { !it.isPaused && !it.isFinished }
        return computeCancellationSavings(active, subscriptionNames, mainCurrency)
    }

    /**
     * Marks a matching active payable as paid for its current billing cycle.
     */
    suspend fun markPayableAsPaidByQuery(payableNameOrId: String): AgentActionOutcomeDto {
        if (!isWriteEnabled()) {
            return AgentActionOutcomeDto(
                success = false,
                message = "Agent write actions are disabled in Payables Settings -> AI Agents & External API.",
            )
        }
        val target = resolveSinglePayable(payableNameOrId, onlyActive = true)
            ?: return AgentActionOutcomeDto(
                success = false,
                message = "No active payable matched \"$payableNameOrId\".",
            )
        val updated = payableRepository.markAsPaid(target.id, categoryRepository)
            ?: return AgentActionOutcomeDto(
                success = false,
                message = "Could not mark \"${target.title}\" as paid.",
            )
        val nextDue = Payable.resolveDisplayDueDate(
            billingDate = LocalDate.ofEpochDay(updated.billingDateMillis / Payable.MILLIS_PER_DAY),
            cycle = updated.billingCycle,
            isRecurring = updated.isRecurring,
            endDate = updated.endDateMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) },
            paidThroughDate = updated.paidThroughMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) },
        )
        return AgentActionOutcomeDto(
            success = true,
            message = "Marked \"${updated.title}\" as paid. Next due date is $nextDue.",
            payableId = updated.id,
            payableTitle = updated.title,
            nextDueDateIso = nextDue.toString(),
        )
    }

    /**
     * Pauses a matching active payable.
     */
    suspend fun pausePayableByQuery(payableNameOrId: String): AgentActionOutcomeDto {
        if (!isWriteEnabled()) {
            return AgentActionOutcomeDto(
                success = false,
                message = "Agent write actions are disabled in Payables Settings -> AI Agents & External API.",
            )
        }
        val target = resolveSinglePayable(payableNameOrId, onlyActive = true)
            ?: return AgentActionOutcomeDto(
                success = false,
                message = "No active payable matched \"$payableNameOrId\".",
            )
        payableRepository.pausePayable(target.id, categoryRepository)
        return AgentActionOutcomeDto(
            success = true,
            message = "Paused \"${target.title}\".",
            payableId = target.id,
            payableTitle = target.title,
        )
    }

    /**
     * Resumes a matching paused payable.
     */
    suspend fun unpausePayableByQuery(payableNameOrId: String): AgentActionOutcomeDto {
        if (!isWriteEnabled()) {
            return AgentActionOutcomeDto(
                success = false,
                message = "Agent write actions are disabled in Payables Settings -> AI Agents & External API.",
            )
        }
        val entities = payableRepository.getAllPayablesList().filter { it.isPaused && !it.isFinished }
        val needle = payableNameOrId.trim().lowercase(Locale.ROOT)
        val target = entities.firstOrNull { it.id == payableNameOrId.trim() }
            ?: entities.firstOrNull { it.title.trim().lowercase(Locale.ROOT) == needle }
            ?: entities.firstOrNull { it.title.trim().lowercase(Locale.ROOT).contains(needle) }
            ?: return AgentActionOutcomeDto(
                success = false,
                message = "No paused payable matched \"$payableNameOrId\".",
            )
        payableRepository.unpausePayable(target.id, categoryRepository)
        return AgentActionOutcomeDto(
            success = true,
            message = "Resumed \"${target.title}\".",
            payableId = target.id,
            payableTitle = target.title,
        )
    }

    /**
     * Validates and stages a new payable drafted by an external AI agent for user review.
     * Does NOT insert into the Room database until the user confirms it on the review screen.
     */
    suspend fun stagePayableForReview(
        title: String,
        amount: Double,
        billingDateIso: String? = null,
        billingCycle: String? = "Monthly",
        currency: String? = null,
        category: String? = null,
        isRecurring: Boolean = true,
        description: String? = null,
        paymentMethod: String? = null,
        website: String? = null,
        notes: String? = null,
        today: LocalDate = LocalDate.now(),
    ): AgentStagePayableOutcomeDto {
        if (!isWriteEnabled()) {
            return AgentStagePayableOutcomeDto(
                success = false,
                pendingReview = false,
                message = "Agent write actions are disabled in Payables Settings -> AI Agents & External API.",
            )
        }
        val store = pendingPayableStore
            ?: return AgentStagePayableOutcomeDto(
                success = false,
                pendingReview = false,
                message = "Pending review queue is unavailable.",
            )

        val existingCategories = runCatching {
            categoryRepository.getAllCategories().first().map { it.name }
        }.getOrDefault(emptyList())

        val (draft, error) = buildPendingDraft(
            title = title,
            amount = amount,
            billingDateIso = billingDateIso,
            billingCycle = billingCycle,
            currency = currency,
            category = category,
            isRecurring = isRecurring,
            description = description,
            paymentMethod = paymentMethod,
            website = website,
            notes = notes,
            defaultCurrency = settingsManager.getDefaultCurrency(),
            existingCategories = existingCategories,
            today = today,
        )

        if (draft == null) {
            return AgentStagePayableOutcomeDto(
                success = false,
                pendingReview = false,
                message = error ?: "Invalid payable details.",
            )
        }

        val savedDraft = store.add(draft)
        return AgentStagePayableOutcomeDto(
            success = true,
            pendingReview = true,
            message = "Staged \"${savedDraft.title}\" (${savedDraft.amount} ${savedDraft.currency}, ${savedDraft.billingCycle}, due ${savedDraft.billingDateIso}) for review in Payables. Please review and confirm it in the app to add it to your database.",
            draft = savedDraft,
        )
    }

    suspend fun getPreviewJson(): String {
        val summary = getSpendingSummary()
        val categories = getCategoryBreakdown()
        val payables = if (isDetailSharingEnabled()) {
            getPayables(status = "active", enforceDetailScope = false)
        } else {
            emptyList()
        }
        val preview = ApiPreviewPayload(
            apiEnabled = isApiEnabled(),
            detailScope = if (isDetailSharingEnabled()) "full_list" else "totals_only",
            writeActionsEnabled = isWriteEnabled(),
            summary = summary,
            categories = categories,
            activePayables = payables,
        )
        return json.encodeToString(preview)
    }

    private suspend fun resolveSinglePayable(nameOrId: String, onlyActive: Boolean): Payable? {
        val trimmed = nameOrId.trim()
        if (trimmed.isEmpty()) return null
        val list = if (onlyActive) {
            payableRepository.getAllPayablesList().filter { !it.isPaused && !it.isFinished }
        } else {
            payableRepository.getAllPayablesList()
        }
        val needle = trimmed.lowercase(Locale.ROOT)
        return list.firstOrNull { it.id == trimmed }
            ?: list.firstOrNull { it.title.trim().lowercase(Locale.ROOT) == needle }
            ?: list.firstOrNull { it.title.trim().lowercase(Locale.ROOT).contains(needle) }
    }
}

@Serializable
private data class ApiPreviewPayload(
    val apiEnabled: Boolean,
    val detailScope: String,
    val writeActionsEnabled: Boolean,
    val summary: PayablesSummaryDto,
    val categories: List<CategoryBreakdownApiDto>,
    val activePayables: List<PayableApiItemDto>,
)
