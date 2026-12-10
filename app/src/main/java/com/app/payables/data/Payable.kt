package com.app.payables.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.app.payables.ui.PayableItemData
import com.app.payables.util.storedColorToComposeColor
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Serializable
data class PriceHistoryEntry(
    val effectiveDateMillis: Long,
    val amount: String,
    val currency: String,
    val savedMainCurrency: String? = null,
    val savedExchangeRate: Double? = null,
    val savedConvertedPrice: Double? = null,
)

@Serializable
@Entity(
    tableName = "payables",
    indices = [
        androidx.room.Index(value = ["currency", "isRecurring", "billingCycle"]),  // For getTotalAmountByCurrencyAndCycle
        androidx.room.Index(value = ["category"]),  // For category queries
        androidx.room.Index(value = ["isPaused", "isFinished"]),  // For active/paused/finished queries
        androidx.room.Index(value = ["billingDateMillis"]),  // For sorting by date
    ],
)
data class Payable(
    @PrimaryKey
    val id: String,
    val title: String,
    val amount: String,
    val description: String = "",
    val isRecurring: Boolean = true,
    val billingDateMillis: Long, // Store as millis for Room compatibility
    val endDateMillis: Long? = null, // Nullable for one-time payments
    val billingCycle: String = "Monthly", // Monthly, Weekly, Quarterly, Yearly
    val currency: String = "EUR",
    val category: String = "Not set",
    val paymentMethod: String = "Not set",
    val website: String = "",
    val notes: String = "",
    val iconName: String = "Payment", // Store icon name as string
    val customIconUri: String? = null, // Store custom icon URI as string (nullable)
    val colorValue: Long = Color(0xFF2196F3).value.toLong(), // Store color as Long
    val iconColorValue: Long = Color(0xFF1976D2).value.toLong(), // Icon background color
    val isPaused: Boolean = false, // Whether the payable is paused (hidden from main view)
    val pausedAtMillis: Long? = null, // Timestamp when payable was paused (null = never paused or currently active)
    val isFinished: Boolean = false, // Whether the payable is finished (completed or expired)
    val finishedAtMillis: Long? = null, // Timestamp when payable was finished (null = never finished or currently active)
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    // Currency conversion fields (stored at save time for offline display)
    val savedMainCurrency: String? = null, // The user's main currency at save time
    val savedExchangeRate: Double? = null, // Exchange rate: 1 payable currency = X main currency
    val savedConvertedPrice: Double? = null, // Amount converted to main currency
    val brandColors: String? = null, // Brand colors as comma-separated hex values (e.g., "#1da1f2,#ffffff,#14171a")
    val priceHistory: List<PriceHistoryEntry> = emptyList(),
    val paidThroughMillis: Long? = null, // Cycle due-date millis through which the user has marked this payable as paid
    val duplicateSourceSignature: String? = null, // Content signature of source payable at duplication time; cleared once data is modified
) {
    /**
     * Deterministic fingerprint of this payable's user-editable data fields.
     * Used to detect whether a duplicated payable is still an exact copy of its source.
     */
    fun contentSignature(): String {
        return listOf(
            title.trim(),
            amount.trim(),
            description.trim(),
            isRecurring.toString(),
            billingDateMillis.toString(),
            (endDateMillis ?: "").toString(),
            billingCycle.trim(),
            currency.trim(),
            category.trim(),
            paymentMethod.trim(),
            website.trim(),
            notes.trim(),
            iconName.trim(),
            customIconUri.orEmpty(),
            colorValue.toString(),
        ).joinToString("|")
    }

    val isUnmodifiedDuplicate: Boolean
        get() = (duplicateSourceSignature != null) && (duplicateSourceSignature == contentSignature())
    // Convert to UI PayableItemData resolving active-cycle price as of [today]
    fun toPayableItemData(today: LocalDate = LocalDate.now()): PayableItemData {
        val billingDate = LocalDate.ofEpochDay(billingDateMillis / MILLIS_PER_DAY)
        val endDateLocal = endDateMillis?.let { LocalDate.ofEpochDay(it / MILLIS_PER_DAY) }
        val paidThroughLocal = paidThroughMillis?.let { LocalDate.ofEpochDay(it / MILLIS_PER_DAY) }
        val dueDate = resolveDisplayDueDate(
            billingDate = billingDate,
            cycle = billingCycle,
            isRecurring = isRecurring,
            endDate = endDateLocal,
            today = today,
            paidThroughDate = paidThroughLocal,
        )
        val endDateFormatted = endDateLocal?.format(dateFormatter)
        val activeLookupDate = if ((endDateLocal != null) && today.isAfter(endDateLocal)) endDateLocal else today
        val activeEntry = if (priceHistory.isNotEmpty()) {
            resolvePriceEntryForDate(
                date = activeLookupDate,
                fallbackAmount = amount,
                fallbackCurrency = currency,
                fallbackMainCurrency = savedMainCurrency,
                fallbackExchangeRate = savedExchangeRate,
                fallbackConvertedPrice = savedConvertedPrice,
                priceHistory = priceHistory,
            )
        } else {
            null
        }
        val activeAmount = activeEntry?.amount ?: amount
        val activeCurrency = activeEntry?.currency ?: currency
        val activeConvertedPrice = if (activeEntry != null) activeEntry.savedConvertedPrice else savedConvertedPrice
        val activeMainCurrency = if (activeEntry != null) activeEntry.savedMainCurrency else savedMainCurrency
        val activeExchangeRate = if (activeEntry != null) activeEntry.savedExchangeRate else savedExchangeRate

        return PayableItemData(
            id = id, // Include the payable ID
            name = title,
            planType = description.ifBlank { billingCycle },
            price = activeAmount,
            currency = activeCurrency,
            dueDate = when {
                isFinished -> "Finished"
                isPaused -> "Paused"
                else -> formatDueDate(dueDate, today = today)
            },
            icon = getIconFromName(iconName),
            backgroundColor = storedColorToComposeColor(colorValue),
            category = category,
            customIconUri = customIconUri,
            notes = notes,
            website = website,
            paymentMethod = paymentMethod,
            isRecurring = isRecurring,
            isPaused = isPaused,
            isFinished = isFinished,
            billingStartDate = billingDate.format(dateFormatter),
            billingCycle = billingCycle,
            endDate = endDateFormatted,
            createdAt = createdAt,
            billingDateMillis = billingDateMillis,
            nextDueDateMillis = dueDate.toEpochDay() * MILLIS_PER_DAY,
            pausedAtMillis = pausedAtMillis,
            finishedAtMillis = finishedAtMillis,
            convertedPrice = activeConvertedPrice,
            mainCurrency = activeMainCurrency,
            exchangeRate = activeExchangeRate,
            brandColors = brandColors,
            endDateMillis = endDateMillis,
            rawDescription = description,
            iconName = iconName,
            priceHistory = priceHistory,
            configuredPrice = amount,
            configuredCurrency = currency,
            configuredConvertedPrice = savedConvertedPrice,
            configuredMainCurrency = savedMainCurrency,
            configuredExchangeRate = savedExchangeRate,
            paidThroughMillis = paidThroughMillis,
            isDuplicate = isUnmodifiedDuplicate,
            duplicateSourceSignature = duplicateSourceSignature,
        )
    }

    private data class ResolvedConversion(
        val convertedPrice: Double?,
        val mainCurrency: String,
        val exchangeRate: Double?,
    )

    private fun resolveConversionFields(
        targetAmount: String,
        targetCurrency: String,
        cachedMainCurrency: String?,
        cachedExchangeRate: Double?,
        cachedConvertedPrice: Double?,
        mainCurrency: String,
        ratesByCode: Map<String, ExchangeRate>,
    ): ResolvedConversion {
        val normalizedTarget = targetCurrency.trim().uppercase()
        val normalizedMain = mainCurrency.trim().uppercase()
        if (normalizedTarget == normalizedMain) {
            return ResolvedConversion(
                convertedPrice = null,
                mainCurrency = normalizedMain,
                exchangeRate = null,
            )
        }
        val numericAmount = targetAmount.toDoubleOrNull() ?: 0.0
        val live = resolveCurrencyConversion(numericAmount, normalizedTarget, normalizedMain, ratesByCode)
        val normalizedCachedMain = cachedMainCurrency?.trim()?.uppercase()
        val normalizedSavedMain = savedMainCurrency?.trim()?.uppercase()
        val normalizedBaseCurrency = currency.trim().uppercase()
        return when {
            live != null -> ResolvedConversion(
                convertedPrice = live.convertedPrice,
                mainCurrency = normalizedMain,
                exchangeRate = live.displayRate,
            )
            (normalizedCachedMain == normalizedMain) && (cachedConvertedPrice != null) -> ResolvedConversion(
                convertedPrice = cachedConvertedPrice,
                mainCurrency = normalizedMain,
                exchangeRate = cachedExchangeRate,
            )
            (normalizedTarget == normalizedBaseCurrency) && (normalizedSavedMain == normalizedMain) && (savedExchangeRate != null) -> ResolvedConversion(
                convertedPrice = numericAmount * savedExchangeRate,
                mainCurrency = normalizedMain,
                exchangeRate = savedExchangeRate,
            )
            else -> ResolvedConversion(
                convertedPrice = null,
                mainCurrency = normalizedMain,
                exchangeRate = null,
            )
        }
    }

    private fun enrichPriceHistoryEntry(
        entry: PriceHistoryEntry,
        mainCurrency: String,
        ratesByCode: Map<String, ExchangeRate>,
    ): PriceHistoryEntry {
        val resolved = resolveConversionFields(
            targetAmount = entry.amount,
            targetCurrency = entry.currency,
            cachedMainCurrency = entry.savedMainCurrency,
            cachedExchangeRate = entry.savedExchangeRate,
            cachedConvertedPrice = entry.savedConvertedPrice,
            mainCurrency = mainCurrency,
            ratesByCode = ratesByCode,
        )
        return entry.copy(
            savedConvertedPrice = resolved.convertedPrice,
            savedMainCurrency = resolved.mainCurrency,
            savedExchangeRate = resolved.exchangeRate,
        )
    }

    /**
     * Converts this entity to [PayableItemData] enriched with live exchange rates for [mainCurrency]
     * and resolved to the active cycle's price as of [today], preserving configured future fields for editing.
     */
    fun toEnrichedPayableItemData(
        mainCurrency: String,
        ratesByCode: Map<String, ExchangeRate>,
        today: LocalDate = LocalDate.now(),
    ): PayableItemData {
        val base = toPayableItemData(today = today)
        val enrichedHistory = base.priceHistory.map { enrichPriceHistoryEntry(it, mainCurrency, ratesByCode) }
        val endDateLocal = endDateMillis?.let { LocalDate.ofEpochDay(it / MILLIS_PER_DAY) }
        val activeLookupDate = if ((endDateLocal != null) && today.isAfter(endDateLocal)) endDateLocal else today
        val activeEntry = if (enrichedHistory.isNotEmpty()) {
            resolvePriceEntryForDate(
                date = activeLookupDate,
                fallbackAmount = amount,
                fallbackCurrency = currency,
                fallbackMainCurrency = savedMainCurrency,
                fallbackExchangeRate = savedExchangeRate,
                fallbackConvertedPrice = savedConvertedPrice,
                priceHistory = enrichedHistory,
            )
        } else {
            null
        }
        val configuredConversion = resolveConversionFields(
            targetAmount = amount,
            targetCurrency = currency,
            cachedMainCurrency = savedMainCurrency,
            cachedExchangeRate = savedExchangeRate,
            cachedConvertedPrice = savedConvertedPrice,
            mainCurrency = mainCurrency,
            ratesByCode = ratesByCode,
        )
        val displayConversion = if (activeEntry != null) {
            ResolvedConversion(
                convertedPrice = activeEntry.savedConvertedPrice,
                mainCurrency = activeEntry.savedMainCurrency ?: mainCurrency,
                exchangeRate = activeEntry.savedExchangeRate,
            )
        } else {
            configuredConversion
        }
        return base.copy(
            price = activeEntry?.amount ?: amount,
            currency = activeEntry?.currency ?: currency,
            convertedPrice = displayConversion.convertedPrice,
            mainCurrency = displayConversion.mainCurrency,
            exchangeRate = displayConversion.exchangeRate,
            priceHistory = enrichedHistory,
            configuredConvertedPrice = configuredConversion.convertedPrice,
            configuredMainCurrency = configuredConversion.mainCurrency,
            configuredExchangeRate = configuredConversion.exchangeRate,
        )
    }
    
    data class CurrencyConversion(
        val convertedPrice: Double,
        val displayRate: Double,
    )

    companion object {
        const val MILLIS_PER_DAY = 86_400_000L
        private val dateFormatter = DateTimeFormatter.ofPattern("MMMM dd, yyyy")
        
        // Create from AddPayableScreen form data
        fun create(
            id: String,
            title: String,
            amount: String,
            description: String = "",
            isRecurring: Boolean = true,
            billingDate: LocalDate,
            endDate: LocalDate? = null,
            billingCycle: String = "Monthly",
            currency: String = "EUR",
            category: String = "Not set",
            paymentMethod: String = "Not set",
            website: String = "",
            notes: String = "",
            iconName: String = "Payment",
            customIconUri: String? = null,
            color: Color = Color(0xFF2196F3),
            iconColor: Color = Color(0xFF1976D2),
            isPaused: Boolean = false,
            pausedAtMillis: Long? = null,
            isFinished: Boolean = false,
            finishedAtMillis: Long? = null,
            createdAt: Long = System.currentTimeMillis(),
            savedMainCurrency: String? = null,
            savedExchangeRate: Double? = null,
            savedConvertedPrice: Double? = null,
            brandColors: String? = null,
            priceHistory: List<PriceHistoryEntry> = emptyList(),
            paidThroughMillis: Long? = null,
            duplicateSourceSignature: String? = null,
        ): Payable {
            return Payable(
                id = id,
                title = title,
                amount = amount,
                description = description,
                isRecurring = isRecurring,
                billingDateMillis = billingDate.toEpochDay() * MILLIS_PER_DAY,
                endDateMillis = endDate?.toEpochDay()?.times(MILLIS_PER_DAY),
                billingCycle = billingCycle,
                currency = currency,
                category = category,
                paymentMethod = paymentMethod,
                website = website,
                notes = notes,
                iconName = iconName,
                customIconUri = customIconUri,
                colorValue = color.value.toLong(),
                iconColorValue = iconColor.value.toLong(),
                isPaused = isPaused,
                pausedAtMillis = pausedAtMillis,
                isFinished = isFinished,
                finishedAtMillis = finishedAtMillis,
                createdAt = createdAt,
                savedMainCurrency = savedMainCurrency,
                savedExchangeRate = savedExchangeRate,
                savedConvertedPrice = savedConvertedPrice,
                brandColors = brandColors,
                priceHistory = normalizePriceHistory(priceHistory),
                paidThroughMillis = paidThroughMillis,
                duplicateSourceSignature = duplicateSourceSignature,
            )
        }

        internal fun normalizePriceHistory(entries: List<PriceHistoryEntry>): List<PriceHistoryEntry> {
            if (entries.isEmpty()) return emptyList()
            val byEffectiveDate = LinkedHashMap<Long, PriceHistoryEntry>()
            for (entry in entries) {
                byEffectiveDate[entry.effectiveDateMillis] = entry
            }
            return byEffectiveDate.values.sortedBy { (effectiveDateMillis) -> effectiveDateMillis }
        }

        internal fun resolvePriceEntryForDate(
            date: LocalDate,
            fallbackAmount: String,
            fallbackCurrency: String,
            fallbackMainCurrency: String? = null,
            fallbackExchangeRate: Double? = null,
            fallbackConvertedPrice: Double? = null,
            priceHistory: List<PriceHistoryEntry>,
        ): PriceHistoryEntry {
            if (priceHistory.isEmpty()) {
                return PriceHistoryEntry(
                    effectiveDateMillis = date.toEpochDay() * MILLIS_PER_DAY,
                    amount = fallbackAmount,
                    currency = fallbackCurrency,
                    savedMainCurrency = fallbackMainCurrency,
                    savedExchangeRate = fallbackExchangeRate,
                    savedConvertedPrice = fallbackConvertedPrice,
                )
            }
            val normalized = normalizePriceHistory(priceHistory)
            val dateMillis = date.toEpochDay() * MILLIS_PER_DAY
            return normalized.lastOrNull { (effectiveDateMillis) -> effectiveDateMillis <= dateMillis } ?: normalized.first()
        }

        internal fun applyPriceChange(
            existingBillingDateMillis: Long,
            existingAmount: String,
            existingCurrency: String,
            existingSavedMainCurrency: String?,
            existingSavedExchangeRate: Double?,
            existingSavedConvertedPrice: Double?,
            existingPriceHistory: List<PriceHistoryEntry>,
            newAmount: String,
            newCurrency: String,
            newSavedMainCurrency: String?,
            newSavedExchangeRate: Double?,
            newSavedConvertedPrice: Double?,
            effectiveDate: LocalDate?,
        ): List<PriceHistoryEntry> {
            if (effectiveDate == null) return emptyList()
            val effectiveMillis = effectiveDate.toEpochDay() * MILLIS_PER_DAY
            val updated = normalizePriceHistory(existingPriceHistory).toMutableList()
            if (updated.isEmpty() && (existingBillingDateMillis < effectiveMillis)) {
                updated.add(
                    PriceHistoryEntry(
                        effectiveDateMillis = existingBillingDateMillis,
                        amount = existingAmount,
                        currency = existingCurrency,
                        savedMainCurrency = existingSavedMainCurrency,
                        savedExchangeRate = existingSavedExchangeRate,
                        savedConvertedPrice = existingSavedConvertedPrice,
                    ),
                )
            }
            updated.removeAll { (effectiveDateMillis) -> effectiveDateMillis >= effectiveMillis }
            updated.add(
                PriceHistoryEntry(
                    effectiveDateMillis = effectiveMillis,
                    amount = newAmount,
                    currency = newCurrency,
                    savedMainCurrency = newSavedMainCurrency,
                    savedExchangeRate = newSavedExchangeRate,
                    savedConvertedPrice = newSavedConvertedPrice,
                ),
            )
            return normalizePriceHistory(updated)
        }

        internal fun rebaseInitialHistoryDate(
            priceHistory: List<PriceHistoryEntry>,
            oldBillingDateMillis: Long,
            newBillingDateMillis: Long,
        ): List<PriceHistoryEntry> {
            if (priceHistory.isEmpty() || (oldBillingDateMillis == newBillingDateMillis)) return priceHistory
            val normalized = normalizePriceHistory(priceHistory)
            if (normalized.isEmpty()) return emptyList()

            if (newBillingDateMillis < oldBillingDateMillis) {
                val updated = normalized.toMutableList()
                val first = updated.first()
                if (first.effectiveDateMillis >= oldBillingDateMillis) {
                    updated[0] = first.copy(effectiveDateMillis = newBillingDateMillis)
                }
                return normalizePriceHistory(updated)
            }

            // Moving billingDate forward: collapse history <= newBillingDateMillis into the active entry at start
            val activeAtNewStart = normalized.lastOrNull { (effectiveDateMillis) ->
                effectiveDateMillis <= newBillingDateMillis
            } ?: normalized.first()
            val futureEntries = normalized.filter { (effectiveDateMillis) ->
                effectiveDateMillis > newBillingDateMillis
            }
            return if (futureEntries.isEmpty()) {
                emptyList()
            } else {
                normalizePriceHistory(
                    listOf(activeAtNewStart.copy(effectiveDateMillis = newBillingDateMillis)) + futureEntries,
                )
            }
        }

        internal fun resolveUpdatedPriceHistoryOnSave(
            isRecurring: Boolean,
            oldBillingDateMillis: Long,
            newBillingDateMillis: Long,
            oldAmount: String,
            oldCurrency: String,
            oldSavedMainCurrency: String?,
            oldSavedExchangeRate: Double?,
            oldSavedConvertedPrice: Double?,
            existingPriceHistory: List<PriceHistoryEntry>,
            newAmount: String,
            newCurrency: String,
            newSavedMainCurrency: String?,
            newSavedExchangeRate: Double?,
            newSavedConvertedPrice: Double?,
            applyPriceChangeOption: Boolean,
            effectiveDate: LocalDate?,
            endDate: LocalDate? = null,
            today: LocalDate = LocalDate.now(),
        ): List<PriceHistoryEntry> {
            val todayMillis = today.toEpochDay() * MILLIS_PER_DAY
            if (!isRecurring || (newBillingDateMillis > todayMillis)) {
                return emptyList()
            }

            val newBillingDate = LocalDate.ofEpochDay(newBillingDateMillis / MILLIS_PER_DAY)
            val endDateMillis = endDate?.toEpochDay()?.times(MILLIS_PER_DAY)
            val rebased = rebaseInitialHistoryDate(existingPriceHistory, oldBillingDateMillis, newBillingDateMillis)
                .let { list ->
                    if (endDateMillis != null) {
                        list.filter { (effectiveDateMillis) -> effectiveDateMillis <= endDateMillis }
                    } else {
                        list
                    }
                }

            if (!applyPriceChangeOption) {
                if (rebased.size == 1) {
                    val only = rebased.first()
                    if ((only.amount == newAmount) && (only.currency == newCurrency)) {
                        return emptyList()
                    }
                }
                return rebased
            }

            if (effectiveDate == null) return emptyList()

            val boundedEffectiveDate = maxOf(effectiveDate, newBillingDate).let { candidate ->
                if ((endDate != null) && candidate.isAfter(endDate)) endDate else candidate
            }

            val updated = applyPriceChange(
                existingBillingDateMillis = newBillingDateMillis,
                existingAmount = oldAmount,
                existingCurrency = oldCurrency,
                existingSavedMainCurrency = oldSavedMainCurrency,
                existingSavedExchangeRate = oldSavedExchangeRate,
                existingSavedConvertedPrice = oldSavedConvertedPrice,
                existingPriceHistory = rebased,
                newAmount = newAmount,
                newCurrency = newCurrency,
                newSavedMainCurrency = newSavedMainCurrency,
                newSavedExchangeRate = newSavedExchangeRate,
                newSavedConvertedPrice = newSavedConvertedPrice,
                effectiveDate = boundedEffectiveDate,
            )
            if (updated.size == 1) {
                val only = updated.first()
                if ((only.effectiveDateMillis <= newBillingDateMillis) &&
                    (only.amount == newAmount) &&
                    (only.currency == newCurrency)
                ) {
                    return emptyList()
                }
            }
            return updated
        }

        internal fun latestCycleDateOnOrBefore(
            billingDate: LocalDate,
            cycle: String,
            isRecurring: Boolean = true,
            endDate: LocalDate? = null,
            today: LocalDate = LocalDate.now(),
        ): LocalDate? {
            if (billingDate.isAfter(today)) return null
            if (!isRecurring) return billingDate
            var current = billingDate
            while (true) {
                val next = advanceDueDateByCycle(current, cycle)
                if (next.isAfter(today)) return current
                if ((endDate != null) && next.isAfter(endDate)) return current
                current = next
            }
        }

        internal fun advanceDueDateByCycle(date: LocalDate, cycle: String): LocalDate = when (cycle.lowercase()) {
            "weekly" -> date.plusWeeks(1)
            "monthly" -> date.plusMonths(1)
            "quarterly" -> date.plusMonths(3)
            "yearly" -> date.plusYears(1)
            else -> date.plusMonths(1)
        }

        internal fun stepBackDueDateByCycle(date: LocalDate, cycle: String): LocalDate = when (cycle.lowercase()) {
            "weekly" -> date.minusWeeks(1)
            "monthly" -> date.minusMonths(1)
            "quarterly" -> date.minusMonths(3)
            "yearly" -> date.minusYears(1)
            else -> date.minusMonths(1)
        }

        // Calculate next due date based on billing cycle
        internal fun calculateNextDueDate(
            billingDate: LocalDate,
            cycle: String,
            isRecurring: Boolean = true,
            today: LocalDate = LocalDate.now(),
        ): LocalDate {
            if (!isRecurring) return billingDate

            var nextDue = billingDate

            // Move to future dates based on cycle (only advance if BEFORE today, not ON today)
            while (nextDue.isBefore(today)) {
                nextDue = advanceDueDateByCycle(nextDue, cycle)
            }

            return nextDue
        }

        /**
         * Resolves the due/billing date for UI display without advancing one-time payables,
         * skipping cycles already paid via [paidThroughDate], and without advancing past [endDate].
         */
        internal fun resolveDisplayDueDate(
            billingDate: LocalDate,
            cycle: String,
            isRecurring: Boolean = true,
            endDate: LocalDate? = null,
            today: LocalDate = LocalDate.now(),
            paidThroughDate: LocalDate? = null,
        ): LocalDate {
            if (!isRecurring) return billingDate
            if ((endDate != null) && !endDate.isAfter(billingDate)) return billingDate

            var current = billingDate
            while (current.isBefore(today) || ((paidThroughDate != null) && !current.isAfter(paidThroughDate))) {
                val candidate = advanceDueDateByCycle(current, cycle)
                if ((endDate != null) && candidate.isAfter(endDate)) {
                    return current
                }
                current = candidate
            }
            return current
        }

        internal data class MarkPaidSchedule(
            val markedDueDate: LocalDate,
            val nextDueDate: LocalDate?,
        )

        internal data class MarkPaidTransition(
            val markedDueDate: LocalDate,
            val nextDueDate: LocalDate?,
            val updatedPayable: Payable,
        )

        internal fun previewMarkAsPaid(
            billingDate: LocalDate,
            billingCycle: String,
            isRecurring: Boolean,
            endDate: LocalDate?,
            paidThroughDate: LocalDate?,
            today: LocalDate = LocalDate.now(),
        ): MarkPaidSchedule {
            val markedDueDate = resolveDisplayDueDate(
                billingDate = billingDate,
                cycle = billingCycle,
                isRecurring = isRecurring,
                endDate = endDate,
                today = today,
                paidThroughDate = paidThroughDate,
            )
            val nextDueDate = if (isRecurring) {
                val candidate = advanceDueDateByCycle(markedDueDate, billingCycle)
                if ((endDate != null) && candidate.isAfter(endDate)) null else candidate
            } else {
                null
            }
            return MarkPaidSchedule(
                markedDueDate = markedDueDate,
                nextDueDate = nextDueDate,
            )
        }

        internal fun previewMarkAsPaid(
            item: PayableItemData,
            today: LocalDate = LocalDate.now(),
        ): MarkPaidSchedule {
            val billingDate = if (item.billingDateMillis > 0L) {
                LocalDate.ofEpochDay(item.billingDateMillis / MILLIS_PER_DAY)
            } else {
                runCatching { LocalDate.parse(item.billingStartDate, dateFormatter) }.getOrDefault(today)
            }
            val endDate = item.endDateMillis?.let { LocalDate.ofEpochDay(it / MILLIS_PER_DAY) }
            val paidThroughDate = item.paidThroughMillis?.let { LocalDate.ofEpochDay(it / MILLIS_PER_DAY) }
            return previewMarkAsPaid(
                billingDate = billingDate,
                billingCycle = item.billingCycle,
                isRecurring = item.isRecurring,
                endDate = endDate,
                paidThroughDate = paidThroughDate,
                today = today,
            )
        }

        internal fun markPayableAsPaid(
            payable: Payable,
            today: LocalDate = LocalDate.now(),
            nowMillis: Long = System.currentTimeMillis(),
        ): MarkPaidTransition {
            val billingDate = LocalDate.ofEpochDay(payable.billingDateMillis / MILLIS_PER_DAY)
            val endDate = payable.endDateMillis?.let { LocalDate.ofEpochDay(it / MILLIS_PER_DAY) }
            val paidThroughDate = payable.paidThroughMillis?.let { LocalDate.ofEpochDay(it / MILLIS_PER_DAY) }
            val schedule = previewMarkAsPaid(
                billingDate = billingDate,
                billingCycle = payable.billingCycle,
                isRecurring = payable.isRecurring,
                endDate = endDate,
                paidThroughDate = paidThroughDate,
                today = today,
            )
            val markedMillis = schedule.markedDueDate.toEpochDay() * MILLIS_PER_DAY
            val updated = if (schedule.nextDueDate == null) {
                payable.copy(
                    paidThroughMillis = markedMillis,
                    isFinished = true,
                    finishedAtMillis = nowMillis,
                )
            } else {
                payable.copy(
                    paidThroughMillis = markedMillis,
                )
            }
            return MarkPaidTransition(
                markedDueDate = schedule.markedDueDate,
                nextDueDate = schedule.nextDueDate,
                updatedPayable = updated,
            )
        }

        internal data class MarkUnpaidSchedule(
            val revertedDueDate: LocalDate,
            val reactivatesPayable: Boolean,
        )

        internal fun canMarkAsUnpaid(
            paidThroughMillis: Long?,
            isPaused: Boolean,
            isFinished: Boolean,
            today: LocalDate = LocalDate.now(),
        ): Boolean {
            if (isPaused || (paidThroughMillis == null)) return false
            if (isFinished) return true
            val paidThroughDate = LocalDate.ofEpochDay(paidThroughMillis / MILLIS_PER_DAY)
            return !paidThroughDate.isBefore(today)
        }

        internal fun previewMarkAsUnpaid(
            item: PayableItemData,
            today: LocalDate = LocalDate.now(),
        ): MarkUnpaidSchedule? {
            if (!canMarkAsUnpaid(item.paidThroughMillis, item.isPaused, item.isFinished, today)) return null
            val paidThroughDate = LocalDate.ofEpochDay(item.paidThroughMillis!! / MILLIS_PER_DAY)
            return MarkUnpaidSchedule(
                revertedDueDate = paidThroughDate,
                reactivatesPayable = item.isFinished,
            )
        }

        internal fun markPayableAsUnpaid(
            payable: Payable,
            today: LocalDate = LocalDate.now(),
        ): Payable {
            if (!canMarkAsUnpaid(payable.paidThroughMillis, payable.isPaused, payable.isFinished, today)) {
                return payable
            }
            val billingDate = LocalDate.ofEpochDay(payable.billingDateMillis / MILLIS_PER_DAY)
            val paidThroughDate = LocalDate.ofEpochDay(payable.paidThroughMillis!! / MILLIS_PER_DAY)
            val newPaidThroughMillis = if (!payable.isRecurring) {
                null
            } else {
                val previousCycle = stepBackDueDateByCycle(paidThroughDate, payable.billingCycle)
                if (previousCycle.isBefore(today) || previousCycle.isBefore(billingDate)) {
                    null
                } else {
                    previousCycle.toEpochDay() * MILLIS_PER_DAY
                }
            }
            return payable.copy(
                paidThroughMillis = newPaidThroughMillis,
                isFinished = false,
                finishedAtMillis = null,
            )
        }

        /**
         * Converts [amount] from [fromCurrency] to [mainCurrency] using [ratesByCode],
         * supporting both direct rates and cross-rates when cached rates use another base currency.
         */
        internal fun resolveCurrencyConversion(
            amount: Double,
            fromCurrency: String,
            mainCurrency: String,
            ratesByCode: Map<String, ExchangeRate>,
        ): CurrencyConversion? {
            val normalizedFrom = fromCurrency.trim().uppercase()
            val normalizedMain = mainCurrency.trim().uppercase()
            if (normalizedFrom == normalizedMain) return null

            val fromEntry = ratesByCode[normalizedFrom]
                ?: ratesByCode.entries.firstOrNull { (code) -> code.trim().equals(normalizedFrom, ignoreCase = true) }?.value
            val toEntry = ratesByCode[normalizedMain]
                ?: ratesByCode.entries.firstOrNull { (code) -> code.trim().equals(normalizedMain, ignoreCase = true) }?.value

            val fromBase = fromEntry?.baseCurrency?.trim()?.uppercase()
            val toBase = toEntry?.baseCurrency?.trim()?.uppercase()

            if ((fromEntry != null) && (fromEntry.rate > 0.0)) {
                if (fromBase == normalizedMain) {
                    return CurrencyConversion(
                        convertedPrice = amount / fromEntry.rate,
                        displayRate = 1.0 / fromEntry.rate,
                    )
                }
                if ((toEntry != null) && (toBase == fromBase) && (toEntry.rate > 0.0)) {
                    val displayRate = toEntry.rate / fromEntry.rate
                    return CurrencyConversion(
                        convertedPrice = amount * displayRate,
                        displayRate = displayRate,
                    )
                }
            }

            if ((toEntry != null) && (toBase == normalizedFrom) && (toEntry.rate > 0.0)) {
                return CurrencyConversion(
                    convertedPrice = amount * toEntry.rate,
                    displayRate = toEntry.rate,
                )
            }

            return null
        }

        // Format due date for display
        internal fun formatDueDate(dueDate: LocalDate, today: LocalDate = LocalDate.now()): String {
            val tomorrow = today.plusDays(1)
            val daysDifference = java.time.temporal.ChronoUnit.DAYS.between(today, dueDate)
            val weeksDifference = java.time.temporal.ChronoUnit.WEEKS.between(today, dueDate)
            val monthsDifference = java.time.temporal.ChronoUnit.MONTHS.between(today, dueDate)
            val yearsDifference = java.time.temporal.ChronoUnit.YEARS.between(today, dueDate)
            
            return when {
                dueDate.isEqual(today) -> "Today"
                dueDate.isEqual(tomorrow) -> "Tomorrow"
                daysDifference < 0 -> "Overdue"
                daysDifference <= 6 -> "In $daysDifference days"
                weeksDifference == 1L -> "In 1 week"
                weeksDifference in (2..3) -> "In $weeksDifference weeks"
                monthsDifference == 1L -> "In 1 month"
                monthsDifference in (2..11) -> "In $monthsDifference months"
                yearsDifference == 1L -> "In 1 year"
                yearsDifference > 1 -> "In $yearsDifference years"
                else -> "In $daysDifference days" // Fallback for edge cases
            }
        }
        
        // Map string name to icon - extended from Category pattern
        internal fun getIconFromName(iconName: String): ImageVector {
            return when (iconName) {
                "Payment" -> Icons.Filled.Payment
                "PlayArrow" -> Icons.Filled.PlayArrow
                "MusicNote" -> Icons.Filled.MusicNote
                "Movie" -> Icons.Filled.Movie
                "LocalShipping" -> Icons.Filled.LocalShipping
                "Cloud" -> Icons.Filled.Cloud
                "Home" -> Icons.Filled.Home
                "Phone" -> Icons.Filled.Phone
                "AccountBalance" -> Icons.Filled.AccountBalance
                "Category" -> Icons.Filled.Category
                "ShoppingCart" -> Icons.Filled.ShoppingCart
                "Security" -> Icons.Filled.Security
                "FitnessCenter" -> Icons.Filled.FitnessCenter
                "Fastfood" -> Icons.Filled.Fastfood
                "DirectionsCar" -> Icons.Filled.DirectionsCar
                "Pets" -> Icons.Filled.Pets
                "School" -> Icons.Filled.School
                "SportsEsports" -> Icons.Filled.SportsEsports
                "Work" -> Icons.Filled.Work
                "Wifi" -> Icons.Filled.Wifi
                "Book" -> Icons.Filled.Book
                "Flight" -> Icons.Filled.Flight
                "Restaurant" -> Icons.Filled.Restaurant
                "CreditCard" -> Icons.Filled.CreditCard
                "Subscriptions" -> Icons.Filled.Subscriptions
                "MonetizationOn" -> Icons.Filled.MonetizationOn
                else -> Icons.Filled.Payment // Default fallback
            }
        }
    }
}
