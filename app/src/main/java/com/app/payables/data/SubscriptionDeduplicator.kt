package com.app.payables.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/**
 * Pure Kotlin utility that consolidates repeated receipts from the same merchant
 * and compares them against existing Room payables to flag NEW, PRICE_CHANGED, or ALREADY_TRACKED items.
 */
object SubscriptionDeduplicator {

    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]""")
    private val STRIP_TITLE_SUFFIXES = listOf(
        "subscription",
        "membership",
        "inc",
        "llc",
        "ltd",
        "gmbh",
        "billing",
        "payments",
    )

    /**
     * Consolidates raw [detected] subscriptions and classifies each against [existingPayables].
     */
    fun consolidateAndClassify(
        detected: List<DetectedSubscription>,
        existingPayables: List<Payable>,
    ): List<ReviewedSubscriptionItem> {
        if (detected.isEmpty()) return emptyList()

        val consolidated = consolidateReceipts(detected)
        val activeOrPaused = existingPayables.filterNot { it.isFinished }

        val reviewed = consolidated.map { candidate ->
            val match = findMatchingPayable(candidate, activeOrPaused)
                ?: findMatchingPayable(candidate, existingPayables)

            if (match == null) {
                ReviewedSubscriptionItem(
                    detected = candidate,
                    status = SubscriptionMatchStatus.NEW,
                    selected = true,
                )
            } else {
                val detectedAmount = candidate.amount.toDoubleOrNull()
                val existingAmount = match.amount.toDoubleOrNull()
                val sameCurrency = candidate.currency.equals(match.currency, ignoreCase = true)
                val priceChanged = sameCurrency &&
                    detectedAmount != null &&
                    existingAmount != null &&
                    abs(detectedAmount - existingAmount) > 0.01

                ReviewedSubscriptionItem(
                    detected = candidate,
                    status = if (priceChanged) {
                        SubscriptionMatchStatus.PRICE_CHANGED
                    } else {
                        SubscriptionMatchStatus.ALREADY_TRACKED
                    },
                    matchedPayableId = match.id,
                    matchedPayableTitle = match.title,
                    matchedPayableAmount = match.amount,
                    matchedPayableCurrency = match.currency,
                    selected = false,
                )
            }
        }

        return reviewed.sortedWith(
            compareBy<ReviewedSubscriptionItem> { statusSortRank(it.status) }
                .thenByDescending { it.detected.confidence }
                .thenBy { it.detected.title.lowercase(Locale.ROOT) },
        )
    }

    /**
     * Merges multiple receipts from the same merchant into a single subscription candidate,
     * preserving the latest price/details and inferring recurring cadence from receipt intervals.
     */
    internal fun consolidateReceipts(detected: List<DetectedSubscription>): List<DetectedSubscription> {
        val grouped = LinkedHashMap<String, MutableList<DetectedSubscription>>()
        for (item in detected) {
            val key = merchantGroupKey(item)
            grouped.getOrPut(key) { mutableListOf() }.add(item)
        }

        return grouped.values.map { group ->
            if (group.size == 1) {
                group.first()
            } else {
                val sortedByDate = group.sortedBy { parseDateOrMin(it.billingDate) }
                val latest = sortedByDate.last()
                val distinctDates = sortedByDate
                    .mapNotNull { runCatching { LocalDate.parse(it.billingDate.take(10)) }.getOrNull() }
                    .distinct()
                    .sorted()

                val inferredCycle = inferCycleFromDates(distinctDates) ?: latest.billingCycle
                val bestCategory = sortedByDate.lastOrNull {
                    it.suggestedCategory.isNotBlank() && !it.suggestedCategory.equals("Not set", ignoreCase = true)
                }?.suggestedCategory ?: latest.suggestedCategory
                val bestPaymentMethod = sortedByDate.lastOrNull {
                    it.paymentMethod.isNotBlank() && !it.paymentMethod.equals("Not set", ignoreCase = true)
                }?.paymentMethod ?: latest.paymentMethod
                val bestWebsite = sortedByDate.lastOrNull { it.website.isNotBlank() }?.website ?: latest.website
                val bestDescription = sortedByDate.lastOrNull { it.description.isNotBlank() }?.description
                    ?: latest.description
                val bestNotes = sortedByDate.lastOrNull { it.notes.isNotBlank() }?.notes ?: latest.notes
                val bestBrandColorHex = sortedByDate.lastOrNull { it.brandColorHex.isNotBlank() }?.brandColorHex
                    ?: latest.brandColorHex
                val maxConfidence = group.maxOf { it.confidence }

                latest.copy(
                    billingCycle = inferredCycle,
                    isRecurring = distinctDates.size >= 2 || latest.isRecurring,
                    suggestedCategory = bestCategory,
                    paymentMethod = bestPaymentMethod,
                    website = bestWebsite,
                    description = bestDescription,
                    notes = bestNotes,
                    brandColorHex = bestBrandColorHex,
                    confidence = maxConfidence,
                    receiptCount = group.size,
                )
            }
        }
    }

    internal fun inferCycleFromDates(sortedDistinctDates: List<LocalDate>): String? {
        if (sortedDistinctDates.size < 2) return null
        val gaps = sortedDistinctDates.zipWithNext { a, b ->
            ChronoUnit.DAYS.between(a, b)
        }.filter { it >= 5 }

        if (gaps.isEmpty()) return null
        val sortedGaps = gaps.sorted()
        val medianGap = sortedGaps[sortedGaps.size / 2]

        return when (medianGap) {
            in 5L..10L -> "Weekly"
            in 25L..35L -> "Monthly"
            in 80L..100L -> "Quarterly"
            in 350L..380L -> "Yearly"
            else -> null
        }
    }

    internal fun normalizeMerchantKey(raw: String): String {
        val tokens = raw.lowercase(Locale.ROOT)
            .split(Regex("""[\s\-_.,/]+"""))
            .filter { it.isNotBlank() && it !in STRIP_TITLE_SUFFIXES }
        val joined = if (tokens.isEmpty()) raw.lowercase(Locale.ROOT) else tokens.joinToString("")
        return NON_ALNUM_REGEX.replace(joined, "")
    }

    internal fun normalizeDomain(raw: String): String {
        return raw.trim()
            .lowercase(Locale.ROOT)
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .substringBefore('/')
            .trim()
    }

    private fun merchantGroupKey(item: DetectedSubscription): String {
        val titleKey = normalizeMerchantKey(item.title)
        val currencyKey = item.currency.trim().uppercase(Locale.ROOT)
        return "$titleKey|$currencyKey"
    }

    private fun findMatchingPayable(
        candidate: DetectedSubscription,
        payables: List<Payable>,
    ): Payable? {
        val candidateKey = normalizeMerchantKey(candidate.title)
        val candidateDomain = normalizeDomain(candidate.website)

        return payables.firstOrNull { payable ->
            val existingKey = normalizeMerchantKey(payable.title)
            val existingDomain = normalizeDomain(payable.website)

            when {
                candidateKey.isNotEmpty() && candidateKey == existingKey -> true
                candidateDomain.isNotEmpty() && existingDomain.isNotEmpty() && candidateDomain == existingDomain -> true
                candidateKey.length >= 4 && existingKey.length >= 4 &&
                    (candidateKey.contains(existingKey) || existingKey.contains(candidateKey)) -> true
                else -> false
            }
        }
    }

    private fun parseDateOrMin(iso: String): LocalDate {
        return runCatching { LocalDate.parse(iso.take(10)) }.getOrElse { LocalDate.MIN }
    }

    private fun statusSortRank(status: SubscriptionMatchStatus): Int = when (status) {
        SubscriptionMatchStatus.NEW -> 0
        SubscriptionMatchStatus.PRICE_CHANGED -> 1
        SubscriptionMatchStatus.ALREADY_TRACKED -> 2
    }
}
