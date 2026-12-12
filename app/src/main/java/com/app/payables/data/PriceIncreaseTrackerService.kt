package com.app.payables.data

import com.app.payables.util.AppLanguageManager
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

@Serializable
private data class AiPriceAlertDto(
    val hasPriceIncrease: Boolean = false,
    val articleIndex: Int = 0,
    val summary: String = "",
    val newPrice: String? = null,
    val currency: String? = null,
    val effectiveDate: String? = null,
)

/**
 * Scans active recurring payables against public Google News RSS feeds and verifies
 * price-increase candidates using the active AI engine (On-Device Gemini Nano, Local
 * LiteRT-LM Model, or Cloud Gemini). Falls back to a deterministic local heuristic when
 * no AI engine is configured.
 */
class PriceIncreaseTrackerService(
    private val newsClient: PriceIncreaseNewsClient,
    private val cloudService: GeminiSubscriptionService,
    private val nanoService: GeminiNanoSubscriptionService,
    private val alertStore: PriceIncreaseAlertStore,
    private val localLlmService: LocalLlmSubscriptionService? = null,
) {
    companion object {
        private const val MAX_SERVICES_PER_SCAN = 20
        private const val REQUEST_SPACING_MS = 150L

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        private val TARGETED_MONEY_REGEX = Regex(
            """(US\$|CA\$|AU\$|SG\$|HK\$|NZ\$|MX\$|R\$|[€$£₱₹₩₺₽₪฿¥])\s*(\d{1,6}(?:[.,]\d{1,2})?)|(\d{1,6}(?:[.,]\d{1,2})?)\s*(USD|EUR|GBP|CAD|AUD|PHP|JPY|INR|SGD|MYR|CHF|CNY|HKD|NZD|SEK|NOK|DKK|KRW|MXN|RUB|ZAR|TRY|BRL|PLN|THB|IDR|HUF|CZK|ILS|RON|BGN|HRK|ISK|RM|KR)\b""",
            RegexOption.IGNORE_CASE,
        )

        internal fun stableAlertId(payableId: String, article: RssNewsArticle): String {
            val normalizedKey = article.link.substringBefore('?').ifBlank { article.title.lowercase(Locale.ROOT) }
            return "${payableId}_${normalizedKey.hashCode().toUInt()}"
        }

        private fun resolveMatchedCurrency(
            prefixSymbol: String,
            suffixCode: String,
            targetCurrency: String,
            haystackLower: String,
        ): String? {
            if (suffixCode.isNotBlank()) {
                return when (val upper = suffixCode.trim().uppercase(Locale.ROOT)) {
                    "RM" -> "MYR"
                    "KR" -> if (targetCurrency in setOf("SEK", "NOK", "DKK", "ISK")) targetCurrency else "SEK"
                    else -> upper
                }
            }
            return when (prefixSymbol.trim().uppercase(Locale.ROOT)) {
                "€" -> "EUR"
                "£" -> "GBP"
                "₱" -> "PHP"
                "₹" -> "INR"
                "₩" -> "KRW"
                "₺" -> "TRY"
                "₽" -> "RUB"
                "₪" -> "ILS"
                "฿" -> "THB"
                "R$" -> "BRL"
                "US$" -> "USD"
                "CA$" -> "CAD"
                "AU$" -> "AUD"
                "SG$" -> "SGD"
                "HK$" -> "HKD"
                "NZ$" -> "NZD"
                "MX$" -> "MXN"
                "¥" -> if (targetCurrency == "CNY" && (haystackLower.contains("china") || haystackLower.contains("cny") || haystackLower.contains("rmb"))) {
                    "CNY"
                } else {
                    "JPY"
                }
                "$" -> {
                    val isRegionalDollar = targetCurrency in setOf("CAD", "AUD", "SGD", "HKD", "NZD", "MXN")
                    val mentionsUs = haystackLower.contains("united states") || haystackLower.contains("u.s.") || haystackLower.contains("usd")
                    if (isRegionalDollar && !mentionsUs) targetCurrency else "USD"
                }
                else -> null
            }
        }

        internal fun extractAmountInTargetCurrency(
            text: String,
            targetCurrency: String,
        ): Pair<String?, String?> {
            val normalizedTarget = targetCurrency.trim().uppercase(Locale.ROOT)
            val haystackLower = text.lowercase(Locale.ROOT)
            val matchingAmounts = mutableListOf<String>()

            for (match in TARGETED_MONEY_REGEX.findAll(text)) {
                val symbol = match.groupValues[1]
                val symbolAmount = match.groupValues[2]
                val codeAmount = match.groupValues[3]
                val codeCurrency = match.groupValues[4]

                val matchedCurrency = resolveMatchedCurrency(
                    prefixSymbol = symbol,
                    suffixCode = codeCurrency,
                    targetCurrency = normalizedTarget,
                    haystackLower = haystackLower,
                ) ?: continue

                if (matchedCurrency != normalizedTarget) continue

                val rawAmount = symbolAmount.ifBlank { codeAmount }
                val normalizedAmount = GeminiSubscriptionService.normalizeAmount(rawAmount) ?: continue
                matchingAmounts.add(normalizedAmount)
            }

            val bestAmount = matchingAmounts.maxByOrNull { it.toDoubleOrNull() ?: 0.0 } ?: return null to null
            return bestAmount to normalizedTarget
        }

        internal fun analyzeLocally(
            payable: Payable,
            articles: List<RssNewsArticle>,
            regionProfile: CurrencyRegionProfile = PriceIncreaseNewsClient.resolveRegionProfile(payable.currency),
        ): PriceIncreaseAlert? {
            val targetCurrency = payable.currency.trim().uppercase(Locale.ROOT)
            val currentNum = payable.amount.toDoubleOrNull()

            for (candidate in articles) {
                val combined = "${candidate.title}. ${candidate.snippet}"
                val combinedLower = combined.lowercase(Locale.ROOT)
                if (PriceIncreaseNewsClient.hasForeignRegionOrCurrencyConflict(combinedLower, regionProfile)) {
                    continue
                }

                val (detectedPrice, detectedCurrency) = extractAmountInTargetCurrency(
                    text = combined,
                    targetCurrency = targetCurrency,
                )

                val mentionsRegion = regionProfile.localMarkers.any { marker -> combinedLower.contains(marker) }
                if (!mentionsRegion && (detectedPrice == null)) {
                    continue
                }

                val detectedNum = detectedPrice?.toDoubleOrNull()
                val validNewPrice = if ((currentNum != null) && (detectedNum != null) && (detectedNum <= currentNum)) {
                    null
                } else {
                    detectedPrice
                }
                val validCurrency = if (validNewPrice != null) detectedCurrency else null

                val cleanSummary = candidate.snippet
                    .takeIf { it.isNotBlank() && !it.equals(candidate.title, ignoreCase = true) }
                    ?.take(180)
                    ?: candidate.title.substringBeforeLast(" - ").trim()

                return PriceIncreaseAlert(
                    id = stableAlertId(payable.id, candidate),
                    payableId = payable.id,
                    payableName = payable.title,
                    currentPrice = payable.amount,
                    currentCurrency = targetCurrency,
                    billingCycle = payable.billingCycle,
                    headline = candidate.title.substringBeforeLast(" - ").trim(),
                    summary = cleanSummary,
                    sourceName = candidate.sourceName,
                    sourceUrl = candidate.link,
                    publishedAtMillis = candidate.publishedAtMillis,
                    detectedNewPrice = validNewPrice,
                    detectedCurrency = validCurrency,
                    effectiveDateText = null,
                    regionName = regionProfile.regionName,
                    analysisMode = PriceIncreaseAnalysisMode.LOCAL_HEURISTIC,
                )
            }
            return null
        }
    }

    suspend fun resolveAnalysisMode(settingsManager: SettingsManager): PriceIncreaseAnalysisMode {
        return when {
            settingsManager.isLocalModelAiEnabled() -> {
                if (localLlmService?.isModelReady(settingsManager) == true) {
                    PriceIncreaseAnalysisMode.ON_DEVICE_LOCAL_MODEL
                } else if (settingsManager.hasGeminiApiKey()) {
                    PriceIncreaseAnalysisMode.CLOUD_GEMINI
                } else {
                    PriceIncreaseAnalysisMode.LOCAL_HEURISTIC
                }
            }
            settingsManager.isOnDeviceAiEnabled() -> {
                if (nanoService.checkAvailability() is NanoAvailability.Available) {
                    PriceIncreaseAnalysisMode.ON_DEVICE_NANO
                } else if (settingsManager.hasGeminiApiKey()) {
                    PriceIncreaseAnalysisMode.CLOUD_GEMINI
                } else {
                    PriceIncreaseAnalysisMode.LOCAL_HEURISTIC
                }
            }
            settingsManager.hasGeminiApiKey() -> PriceIncreaseAnalysisMode.CLOUD_GEMINI
            else -> PriceIncreaseAnalysisMode.LOCAL_HEURISTIC
        }
    }

    suspend fun scanActivePayables(
        allPayables: List<Payable>,
        settingsManager: SettingsManager,
        onProgress: (scanned: Int, total: Int) -> Unit = { _, _ -> },
    ): PriceIncreaseScanResult = withContext(Dispatchers.IO) {
        val activeRecurring = allPayables
            .asSequence()
            .filter(::isActiveRecurring)
            .filter(::isTrackablePayable)
            .distinctBy(::normalizedServiceKey)
            .take(MAX_SERVICES_PER_SCAN)
            .toList()

        val mode = resolveAnalysisMode(settingsManager)
        val locale = AppLanguageManager.getEffectiveLocale()
        val languageName = locale.displayLanguage.ifBlank { "English" }
        val discovered = mutableListOf<PriceIncreaseAlert>()

        activeRecurring.forEachIndexed { index, payable ->
            currentCoroutineContext().ensureActive()
            onProgress(index + 1, activeRecurring.size)

            if (index > 0) {
                delay(REQUEST_SPACING_MS.milliseconds)
            }

            val (regionProfile, candidates) = newsClient.fetchPriceIncreaseCandidates(
                serviceName = payable.title,
                currencyCode = payable.currency,
                locale = locale,
            )
            if (candidates.isEmpty()) return@forEachIndexed

            val alert = when (mode) {
                PriceIncreaseAnalysisMode.ON_DEVICE_NANO ->
                    analyzeWithOnDeviceText(payable, candidates, regionProfile, languageName, mode) { prompt ->
                        nanoService.generateText(prompt)
                    } ?: analyzeLocally(payable, candidates, regionProfile)
                PriceIncreaseAnalysisMode.ON_DEVICE_LOCAL_MODEL ->
                    analyzeWithOnDeviceText(payable, candidates, regionProfile, languageName, mode) { prompt ->
                        localLlmService?.generateText(prompt, settingsManager, temperature = 0.1)
                            ?: GeminiResult.NetworkError("Local model unavailable.")
                    } ?: analyzeLocally(payable, candidates, regionProfile)
                PriceIncreaseAnalysisMode.CLOUD_GEMINI ->
                    analyzeWithCloudGemini(payable, candidates, regionProfile, settingsManager, languageName)
                        ?: analyzeLocally(payable, candidates, regionProfile)
                PriceIncreaseAnalysisMode.LOCAL_HEURISTIC ->
                    analyzeLocally(payable, candidates, regionProfile)
            }

            alert?.let(discovered::add)
        }

        val now = System.currentTimeMillis()
        val newlyDiscovered = alertStore.mergeScanResults(discovered)
        settingsManager.setPriceIncreaseLastScanMillis(now)
        settingsManager.setPriceIncreaseLastScanMode(mode.name)

        val activeAlertsCount = alertStore.alerts.value.count(::isActiveAlert)

        PriceIncreaseScanResult(
            scannedServicesCount = activeRecurring.size,
            totalActiveAlerts = activeAlertsCount,
            newlyDiscoveredAlerts = newlyDiscovered,
            analysisMode = mode,
            scannedAtMillis = now,
        )
    }

    private suspend fun analyzeWithOnDeviceText(
        payable: Payable,
        articles: List<RssNewsArticle>,
        regionProfile: CurrencyRegionProfile,
        languageName: String,
        mode: PriceIncreaseAnalysisMode,
        generate: suspend (String) -> GeminiResult<String>,
    ): PriceIncreaseAlert? {
        return try {
            val prompt = buildAnalysisPrompt(payable, articles, regionProfile, languageName)
            when (val res = generate(prompt)) {
                is GeminiResult.Success -> {
                    val cleaned = GeminiNanoSubscriptionService.extractFirstJsonObject(res.value)
                    val dto = json.decodeFromString<AiPriceAlertDto>(cleaned)
                    dtoToAlert(payable, articles, dto, mode, regionProfile)
                }
                else -> null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun analyzeWithCloudGemini(
        payable: Payable,
        articles: List<RssNewsArticle>,
        regionProfile: CurrencyRegionProfile,
        settingsManager: SettingsManager,
        languageName: String,
    ): PriceIncreaseAlert? {
        return try {
            val prompt = buildAnalysisPrompt(payable, articles, regionProfile, languageName)
            val schema = buildJsonObject {
                put("type", "OBJECT")
                putJsonObject("properties") {
                    putJsonObject("hasPriceIncrease") { put("type", "BOOLEAN") }
                    putJsonObject("articleIndex") { put("type", "INTEGER") }
                    putJsonObject("summary") { put("type", "STRING") }
                    putJsonObject("newPrice") {
                        put("type", "STRING")
                        put("nullable", value = true)
                    }
                    putJsonObject("currency") {
                        put("type", "STRING")
                        put("nullable", value = true)
                    }
                    putJsonObject("effectiveDate") {
                        put("type", "STRING")
                        put("nullable", value = true)
                    }
                }
                put(
                    "required",
                    kotlinx.serialization.json.buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("hasPriceIncrease"))
                        add(kotlinx.serialization.json.JsonPrimitive("articleIndex"))
                        add(kotlinx.serialization.json.JsonPrimitive("summary"))
                    },
                )
            }
            when (
                val res = cloudService.generateStructuredJson(
                    prompt = prompt,
                    responseSchema = schema,
                    apiKey = settingsManager.getGeminiApiKey(),
                    model = settingsManager.getGeminiModel(),
                    temperature = 0.1,
                    feature = GeminiUsageFeature.PRICE_TRACKER,
                )
            ) {
                is GeminiResult.Success -> {
                    val cleaned = GeminiSubscriptionService.stripMarkdownCodeFences(res.value)
                    val dto = json.decodeFromString<AiPriceAlertDto>(cleaned)
                    dtoToAlert(payable, articles, dto, PriceIncreaseAnalysisMode.CLOUD_GEMINI, regionProfile)
                }
                else -> null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun dtoToAlert(
        payable: Payable,
        articles: List<RssNewsArticle>,
        dto: AiPriceAlertDto,
        mode: PriceIncreaseAnalysisMode,
        regionProfile: CurrencyRegionProfile,
    ): PriceIncreaseAlert? {
        if (!dto.hasPriceIncrease) return null
        val article = articles.getOrNull(dto.articleIndex) ?: articles.firstOrNull() ?: return null
        val articleLower = "${article.title} ${article.snippet}".lowercase(Locale.ROOT)
        if (PriceIncreaseNewsClient.hasForeignRegionOrCurrencyConflict(articleLower, regionProfile)) {
            return null
        }

        val targetCurrency = payable.currency.trim().uppercase(Locale.ROOT)
        val rawDtoCurrency = dto.currency?.trim()?.takeIf { it.isNotBlank() }
        if (rawDtoCurrency != null) {
            val normalizedDtoCurrency = GeminiSubscriptionService.normalizeCurrency(rawDtoCurrency, targetCurrency)
            if (!normalizedDtoCurrency.equals(targetCurrency, ignoreCase = true)) {
                // Reject international price hikes reported in a different country's currency
                return null
            }
        }

        val normalizedPrice = dto.newPrice?.let { GeminiSubscriptionService.normalizeAmount(it) }
        val currentNum = payable.amount.toDoubleOrNull()
        val newNum = normalizedPrice?.toDoubleOrNull()
        val validPrice = if ((currentNum != null) && (newNum != null) && (newNum <= currentNum)) {
            null
        } else {
            normalizedPrice
        }
        val normalizedCurrency = if (validPrice != null) targetCurrency else null

        val cleanSummary = dto.summary.trim().ifBlank {
            article.snippet.ifBlank { article.title.substringBeforeLast(" - ").trim() }
        }.take(220)

        return PriceIncreaseAlert(
            id = stableAlertId(payable.id, article),
            payableId = payable.id,
            payableName = payable.title,
            currentPrice = payable.amount,
            currentCurrency = targetCurrency,
            billingCycle = payable.billingCycle,
            headline = article.title.substringBeforeLast(" - ").trim(),
            summary = cleanSummary,
            sourceName = article.sourceName,
            sourceUrl = article.link,
            publishedAtMillis = article.publishedAtMillis,
            detectedNewPrice = validPrice,
            detectedCurrency = normalizedCurrency,
            effectiveDateText = dto.effectiveDate?.trim()?.takeIf { it.isNotBlank() },
            regionName = regionProfile.regionName,
            analysisMode = mode,
        )
    }

    private fun buildAnalysisPrompt(
        payable: Payable,
        articles: List<RssNewsArticle>,
        regionProfile: CurrencyRegionProfile,
        languageName: String,
    ): String = buildString {
        val targetCurrency = payable.currency.trim().uppercase(Locale.ROOT)
        appendLine("You verify regional subscription price-increase news for a user's subscription.")
        appendLine("Subscription: ${payable.title} (currently ${payable.amount} $targetCurrency / ${payable.billingCycle})")
        appendLine("Target region & currency: ${regionProfile.regionName} ($targetCurrency).")
        appendLine("Return ONLY valid JSON: {\"hasPriceIncrease\":boolean,\"articleIndex\":0,\"summary\":\"1-2 concise sentences in $languageName\",\"newPrice\":null or \"17.99\",\"currency\":null or \"$targetCurrency\",\"effectiveDate\":null or \"MMM yyyy\"}")
        appendLine("CRITICAL RULES:")
        appendLine("1. Set hasPriceIncrease=true ONLY if an article reports a price increase that specifically applies to ${regionProfile.regionName} or bills in $targetCurrency.")
        appendLine("2. REJECT international price hikes from other countries/currencies (for example, do NOT report US/USD price increases for a $targetCurrency subscription, and do NOT report unlocalized global rumors unless ${regionProfile.regionName} is confirmed).")
        appendLine("3. Only set newPrice and currency when the reported price is in $targetCurrency; otherwise set both to null.")
        appendLine("Articles:")
        articles.forEachIndexed { idx, (title, _, _, _, sourceName, snippet) ->
            appendLine("[$idx] $title ($sourceName) - ${snippet.take(220)}")
        }
    }

    /**
     * Applies a newly confirmed subscription price to [payable] via [Payable.applyPriceChange]
     * so historical spend and the Price Hike Graph accurately reflect the before/after change.
     */
    suspend fun applyDetectedPriceToPayable(
        payable: Payable,
        newAmountText: String,
        newCurrency: String,
        effectiveDate: LocalDate,
        mainCurrency: String,
        ratesByCode: Map<String, ExchangeRate>,
        payableRepository: PayableRepository,
        categoryRepository: CategoryRepository?,
    ): Payable {
        val normalizedAmount = GeminiSubscriptionService.normalizeAmount(newAmountText) ?: payable.amount
        val normalizedCurrency = GeminiSubscriptionService.normalizeCurrency(newCurrency, payable.currency)
        val numericNew = normalizedAmount.toDoubleOrNull() ?: 0.0
        val newConversion = Payable.resolveCurrencyConversion(
            amount = numericNew,
            fromCurrency = normalizedCurrency,
            mainCurrency = mainCurrency,
            ratesByCode = ratesByCode,
        )

        val updatedHistory = Payable.applyPriceChange(
            existingBillingDateMillis = payable.billingDateMillis,
            existingAmount = payable.amount,
            existingCurrency = payable.currency,
            existingSavedMainCurrency = payable.savedMainCurrency,
            existingSavedExchangeRate = payable.savedExchangeRate,
            existingSavedConvertedPrice = payable.savedConvertedPrice,
            existingPriceHistory = payable.priceHistory,
            newAmount = normalizedAmount,
            newCurrency = normalizedCurrency,
            newSavedMainCurrency = mainCurrency,
            newSavedExchangeRate = newConversion?.displayRate,
            newSavedConvertedPrice = newConversion?.convertedPrice,
            effectiveDate = effectiveDate,
        )

        val todayMillis = LocalDate.now().toEpochDay() * Payable.MILLIS_PER_DAY
        val effectiveMillis = effectiveDate.toEpochDay() * Payable.MILLIS_PER_DAY
        val shouldUpdateCurrentColumns = effectiveMillis <= todayMillis

        val updatedPayable = if (shouldUpdateCurrentColumns) {
            payable.copy(
                amount = normalizedAmount,
                currency = normalizedCurrency,
                savedMainCurrency = mainCurrency,
                savedExchangeRate = newConversion?.displayRate,
                savedConvertedPrice = newConversion?.convertedPrice,
                priceHistory = updatedHistory,
            )
        } else {
            payable.copy(
                priceHistory = updatedHistory,
            )
        }
        return payableRepository.updatePayable(updatedPayable, categoryRepository)
    }

    private fun isActiveRecurring(payable: Payable): Boolean =
        !payable.isPaused && !payable.isFinished && payable.isRecurring

    private fun isTrackablePayable(payable: Payable): Boolean =
        PriceIncreaseNewsClient.isTrackableServiceName(payable.title)

    private fun normalizedServiceKey(payable: Payable): String =
        "${PriceIncreaseNewsClient.normalizeServiceQueryName(payable.title).lowercase(Locale.ROOT)}|${payable.currency.trim().uppercase(Locale.ROOT)}"

    private fun isActiveAlert(alert: PriceIncreaseAlert): Boolean = !alert.isDismissed
}
