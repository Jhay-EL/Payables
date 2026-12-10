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
 * Scans active recurring payables against public Google News RSS feeds and verifies/summarizes
 * price-increase candidates using the active AI engine (On-Device Gemini Nano, Local LiteRT-LM Model, or Cloud Gemini),
 * with a deterministic local heuristic fallback when no AI engine is configured.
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

        private val MONEY_REGEX = Regex(
            """([€$£₱¥])\s*(\d{1,5}(?:[.,]\d{1,2})?)|(\d{1,5}(?:[.,]\d{1,2})?)\s*(USD|EUR|GBP|CAD|AUD|PHP|JPY)\b""",
            RegexOption.IGNORE_CASE,
        )

        internal fun stableAlertId(payableId: String, article: RssNewsArticle): String {
            val normalizedKey = article.link.substringBefore('?').ifBlank { article.title.lowercase(Locale.ROOT) }
            return "${payableId}_${normalizedKey.hashCode().toUInt()}"
        }

        internal fun extractAmountAndCurrency(
            text: String,
            fallbackCurrency: String,
        ): Pair<String?, String?> {
            val match = MONEY_REGEX.find(text) ?: return null to null
            val symbol = match.groupValues[1]
            val symbolAmount = match.groupValues[2]
            val codeAmount = match.groupValues[3]
            val codeCurrency = match.groupValues[4]

            val rawAmount = symbolAmount.ifBlank { codeAmount }
            val rawCurrency = symbol.ifBlank { codeCurrency }
            val normalizedAmount = GeminiSubscriptionService.normalizeAmount(rawAmount) ?: return null to null
            val normalizedCurrency = GeminiSubscriptionService.normalizeCurrency(rawCurrency, fallbackCurrency)
            return normalizedAmount to normalizedCurrency
        }

        internal fun analyzeLocally(
            payable: Payable,
            articles: List<RssNewsArticle>,
        ): PriceIncreaseAlert? {
            val top = articles.firstOrNull() ?: return null
            val combined = "${top.title}. ${top.snippet}"
            val (detectedPrice, detectedCurrency) = extractAmountAndCurrency(
                text = combined,
                fallbackCurrency = payable.currency,
            )

            // Guard against picking an unrelated or lower promotional price as a "hike"
            val currentNum = payable.amount.toDoubleOrNull()
            val detectedNum = detectedPrice?.toDoubleOrNull()
            val validNewPrice = if ((currentNum != null) && (detectedNum != null) &&
                (detectedCurrency == payable.currency) && (detectedNum <= currentNum)
            ) {
                null
            } else {
                detectedPrice
            }
            val validCurrency = if (validNewPrice != null) detectedCurrency else null

            val cleanSummary = top.snippet
                .takeIf { it.isNotBlank() && !it.equals(top.title, ignoreCase = true) }
                ?.take(180)
                ?: top.title.substringBeforeLast(" - ").trim()

            return PriceIncreaseAlert(
                id = stableAlertId(payable.id, top),
                payableId = payable.id,
                payableName = payable.title,
                currentPrice = payable.amount,
                currentCurrency = payable.currency,
                billingCycle = payable.billingCycle,
                headline = top.title.substringBeforeLast(" - ").trim(),
                summary = cleanSummary,
                sourceName = top.sourceName,
                sourceUrl = top.link,
                publishedAtMillis = top.publishedAtMillis,
                detectedNewPrice = validNewPrice,
                detectedCurrency = validCurrency,
                effectiveDateText = null,
                analysisMode = PriceIncreaseAnalysisMode.LOCAL_HEURISTIC,
            )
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

            val candidates = newsClient.fetchPriceIncreaseCandidates(payable.title, locale)
            if (candidates.isEmpty()) return@forEachIndexed

            val alert = when (mode) {
                PriceIncreaseAnalysisMode.ON_DEVICE_NANO ->
                    analyzeWithOnDeviceText(payable, candidates, languageName, mode) { prompt ->
                        nanoService.generateText(prompt)
                    } ?: analyzeLocally(payable, candidates)
                PriceIncreaseAnalysisMode.ON_DEVICE_LOCAL_MODEL ->
                    analyzeWithOnDeviceText(payable, candidates, languageName, mode) { prompt ->
                        localLlmService?.generateText(prompt, settingsManager, temperature = 0.1)
                            ?: GeminiResult.NetworkError("Local model unavailable.")
                    } ?: analyzeLocally(payable, candidates)
                PriceIncreaseAnalysisMode.CLOUD_GEMINI ->
                    analyzeWithCloudGemini(payable, candidates, settingsManager, languageName) ?: analyzeLocally(payable, candidates)
                PriceIncreaseAnalysisMode.LOCAL_HEURISTIC ->
                    analyzeLocally(payable, candidates)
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
        languageName: String,
        mode: PriceIncreaseAnalysisMode,
        generate: suspend (String) -> GeminiResult<String>,
    ): PriceIncreaseAlert? {
        return try {
            val prompt = buildAnalysisPrompt(payable, articles, languageName)
            when (val res = generate(prompt)) {
                is GeminiResult.Success -> {
                    val cleaned = GeminiNanoSubscriptionService.extractFirstJsonObject(res.value)
                    val dto = json.decodeFromString<AiPriceAlertDto>(cleaned)
                    dtoToAlert(payable, articles, dto, mode)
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
        settingsManager: SettingsManager,
        languageName: String,
    ): PriceIncreaseAlert? {
        return try {
            val prompt = buildAnalysisPrompt(payable, articles, languageName)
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
                )
            ) {
                is GeminiResult.Success -> {
                    val cleaned = GeminiSubscriptionService.stripMarkdownCodeFences(res.value)
                    val dto = json.decodeFromString<AiPriceAlertDto>(cleaned)
                    dtoToAlert(payable, articles, dto, PriceIncreaseAnalysisMode.CLOUD_GEMINI)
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
    ): PriceIncreaseAlert? {
        if (!dto.hasPriceIncrease) return null
        val article = articles.getOrNull(dto.articleIndex) ?: articles.firstOrNull() ?: return null
        val normalizedPrice = dto.newPrice?.let { GeminiSubscriptionService.normalizeAmount(it) }
        val normalizedCurrency = if (normalizedPrice != null) {
            GeminiSubscriptionService.normalizeCurrency(dto.currency, payable.currency)
        } else {
            null
        }
        val cleanSummary = dto.summary.trim().ifBlank {
            article.snippet.ifBlank { article.title.substringBeforeLast(" - ").trim() }
        }.take(220)

        return PriceIncreaseAlert(
            id = stableAlertId(payable.id, article),
            payableId = payable.id,
            payableName = payable.title,
            currentPrice = payable.amount,
            currentCurrency = payable.currency,
            billingCycle = payable.billingCycle,
            headline = article.title.substringBeforeLast(" - ").trim(),
            summary = cleanSummary,
            sourceName = article.sourceName,
            sourceUrl = article.link,
            publishedAtMillis = article.publishedAtMillis,
            detectedNewPrice = normalizedPrice,
            detectedCurrency = normalizedCurrency,
            effectiveDateText = dto.effectiveDate?.trim()?.takeIf { it.isNotBlank() },
            analysisMode = mode,
        )
    }

    private fun buildAnalysisPrompt(
        payable: Payable,
        articles: List<RssNewsArticle>,
        languageName: String,
    ): String = buildString {
        appendLine("You verify subscription price-increase news for a user's subscription.")
        appendLine("Subscription: ${payable.title} (currently ${payable.amount} ${payable.currency} / ${payable.billingCycle})")
        appendLine("Return ONLY valid JSON: {\"hasPriceIncrease\":boolean,\"articleIndex\":0,\"summary\":\"1-2 concise sentences in $languageName\",\"newPrice\":null or \"17.99\",\"currency\":null or \"USD\",\"effectiveDate\":null or \"MMM yyyy\"}")
        appendLine("Set hasPriceIncrease=true ONLY if an article clearly reports a real price increase or fee hike for ${payable.title}.")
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
        PriceIncreaseNewsClient.normalizeServiceQueryName(payable.title).lowercase(Locale.ROOT)

    private fun isActiveAlert(alert: PriceIncreaseAlert): Boolean = !alert.isDismissed
}
