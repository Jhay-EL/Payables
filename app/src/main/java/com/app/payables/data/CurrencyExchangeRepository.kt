@file:Suppress("unused")

package com.app.payables.data

import android.util.Log
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Repository for managing currency exchange rates with 48-hour caching, local cross-rate
 * re-basing, foreign-currency demand gating, and error/rate-limit cooldown backoff.
 */
class CurrencyExchangeRepository internal constructor(
    private val exchangeRateDao: ExchangeRateDao,
    private val apiService: CurrencyApiService,
    private val hasForeignPayablesProvider: (suspend (mainCurrency: String) -> Boolean)? = null,
    private val customApiKeyProvider: () -> String,
    private val fallbackEnabled: Boolean = true,
    private val onRateSourceUpdated: ((CurrencyRateSource) -> Unit)? = null,
) {
    constructor(
        exchangeRateDao: ExchangeRateDao,
        apiService: CurrencyApiService,
        settingsManager: SettingsManager,
        hasForeignPayablesProvider: (suspend (mainCurrency: String) -> Boolean)? = null,
    ) : this(
        exchangeRateDao = exchangeRateDao,
        apiService = apiService,
        hasForeignPayablesProvider = hasForeignPayablesProvider,
        customApiKeyProvider = { settingsManager.getCustomFreecurrencyKey() },
        fallbackEnabled = true,
        onRateSourceUpdated = { source -> settingsManager.setLastCurrencyRateSource(source) },
    )

    companion object {
        private const val TAG = "CurrencyExchangeRepo"
        internal const val ERROR_COOLDOWN_MS = 15 * 60 * 1000L // 15 minutes
        internal const val RATE_LIMIT_COOLDOWN_MS = 6 * 60 * 60 * 1000L // 6 hours
        internal const val MANUAL_REFRESH_THROTTLE_MS = 5 * 60 * 1000L // 5 minutes

        /**
         * Re-bases a cached exchange rate table from its existing base currency to [newBaseCurrency]
         * using cross-rate division (`rate(X per newBase) = rate(X per oldBase) / rate(newBase per oldBase)`),
         * preserving the original `lastUpdatedAt` timestamp and avoiding any network call.
         * Returns `null` if [newBaseCurrency] is missing or invalid in [existingRates].
         */
        internal fun rebaseRatesLocally(
            existingRates: List<ExchangeRate>,
            newBaseCurrency: String,
        ): List<ExchangeRate>? {
            if (existingRates.isEmpty()) return null
            val targetBase = newBaseCurrency.trim().uppercase()
            val pivot = existingRates.firstOrNull { it.currencyCode.equals(targetBase, ignoreCase = true) }
                ?: return null
            if (!pivot.rate.isFinite() || pivot.rate <= 0.0) return null

            val oldBase = existingRates.first().baseCurrency.trim().uppercase()
            val timestamp = existingRates.maxOf { it.lastUpdatedAt }
            val rebased = existingRates.map { entry ->
                val code = entry.currencyCode.trim().uppercase()
                val newRate = if (code == targetBase) 1.0 else (entry.rate / pivot.rate)
                ExchangeRate(
                    currencyCode = code,
                    rate = newRate,
                    baseCurrency = targetBase,
                    lastUpdatedAt = entry.lastUpdatedAt,
                )
            }.toMutableList()

            if (oldBase.isNotEmpty() && rebased.none { it.currencyCode == oldBase }) {
                rebased.add(
                    ExchangeRate(
                        currencyCode = oldBase,
                        rate = 1.0 / pivot.rate,
                        baseCurrency = targetBase,
                        lastUpdatedAt = timestamp,
                    ),
                )
            }
            return rebased
        }
    }

    private val refreshMutex = Mutex()
    @Volatile
    private var nextAllowedAutoFetchAtMs: Long = 0L
    @Volatile
    private var blockedApiKey: String? = null
    @Volatile
    private var freecurrencyCooldownUntilMs: Long = 0L

    /**
     * Converts [amount] from [fromCurrency] to [mainCurrency] using only locally cached
     * exchange rates (no network calls), so database writes never block on network I/O.
     */
    suspend fun getCachedConversion(
        amount: Double,
        fromCurrency: String,
        mainCurrency: String,
    ): Payable.CurrencyConversion? {
        if (fromCurrency == mainCurrency) return null
        val ratesByCode = withContext(Dispatchers.IO) {
            exchangeRateDao.getAllRatesList().associateBy { (currencyCode) -> currencyCode }
        }
        return Payable.resolveCurrencyConversion(amount, fromCurrency, mainCurrency, ratesByCode)
    }

    /**
     * Get the exchange rate for converting from one currency to the user's main currency
     * (units of [fromCurrency] per 1 unit of [mainCurrency]), supporting cross-rates when cached
     * rates use another base currency.
     */
    suspend fun getExchangeRate(fromCurrency: String, mainCurrency: String): Double? {
        val from = fromCurrency.trim().uppercase()
        val main = mainCurrency.trim().uppercase()
        if (from == main) return 1.0

        val displayRate = getDisplayRate(from, main) ?: return null
        return if (displayRate > 0.0) 1.0 / displayRate else null
    }

    /**
     * Convert an amount from one currency to the user's main currency.
     */
    suspend fun convertToMainCurrency(
        amount: Double,
        fromCurrency: String,
        mainCurrency: String,
    ): Double? {
        val from = fromCurrency.trim().uppercase()
        val main = mainCurrency.trim().uppercase()
        if (from == main) return amount

        ensureRatesUpdated(main)
        val ratesByCode = withContext(Dispatchers.IO) {
            exchangeRateDao.getAllRatesList().associateBy { (currencyCode) -> currencyCode.trim().uppercase() }
        }
        return Payable.resolveCurrencyConversion(amount, from, main, ratesByCode)?.convertedPrice
    }

    /**
     * Get the exchange rate for display purposes (e.g., "1 PHP = 0.016 EUR").
     * Returns the rate showing how much of main currency equals 1 unit of source currency.
     */
    suspend fun getDisplayRate(fromCurrency: String, mainCurrency: String): Double? {
        val from = fromCurrency.trim().uppercase()
        val main = mainCurrency.trim().uppercase()
        if (from == main) return 1.0

        ensureRatesUpdated(main)
        val ratesByCode = withContext(Dispatchers.IO) {
            exchangeRateDao.getAllRatesList().associateBy { (currencyCode) -> currencyCode.trim().uppercase() }
        }
        return Payable.resolveCurrencyConversion(1.0, from, main, ratesByCode)?.displayRate
    }

    /**
     * Check if rates need updating and refresh if necessary.
     * Re-bases locally for free on currency switches when cached rates are still fresh, skips
     * network calls when no foreign-currency payables exist, and honors failure/429 cooldowns.
     */
    suspend fun ensureRatesUpdated(mainCurrency: String): Boolean {
        val result = ensureRatesUpdatedDetailed(mainCurrency)
        return (result == null) || (result is CurrencyFetchResult.Success)
    }

    /**
     * Cache- and demand-aware refresh returning `null` when no network call was needed (fresh
     * cache, locally re-based, no foreign-currency payables, or active cooldown), or the
     * [CurrencyFetchResult] when a network call actually executed.
     */
    suspend fun ensureRatesUpdatedDetailed(mainCurrency: String): CurrencyFetchResult? {
        val normalizedBase = mainCurrency.trim().uppercase()
        return withContext(Dispatchers.IO) {
            refreshMutex.withLock {
                try {
                    val cachedBaseCurrency = exchangeRateDao.getCachedBaseCurrency()?.trim()?.uppercase()
                    val lastUpdate = exchangeRateDao.getLastUpdateTimestamp()
                    val isFresh = (lastUpdate != null) && !ExchangeRate.isStale(lastUpdate)

                    // 1. Fresh cache on a different base currency: re-base locally with 0 API calls
                    if (isFresh && (cachedBaseCurrency != null) && (cachedBaseCurrency != normalizedBase)) {
                        val rebased = rebaseRatesLocally(exchangeRateDao.getAllRatesList(), normalizedBase)
                        if (rebased != null) {
                            exchangeRateDao.replaceAll(rebased)
                            safeLogDebug("Re-based ${rebased.size} cached rates locally from $cachedBaseCurrency to $normalizedBase (0 API calls)")
                            return@withLock null
                        }
                    }

                    // 2. Fresh cache already matching base currency: nothing to do
                    if (isFresh && ((cachedBaseCurrency == null) || (cachedBaseCurrency == normalizedBase))) {
                        safeLogDebug("Using cached rates (still fresh)")
                        return@withLock null
                    }

                    // 3. Demand gate: skip API call when all payables already match mainCurrency
                    if ((hasForeignPayablesProvider != null) && !hasForeignPayablesProvider.invoke(normalizedBase)) {
                        safeLogDebug("No foreign-currency payables for $normalizedBase; skipping exchange rate API call")
                        return@withLock null
                    }

                    // 4. Cooldown / invalid-key gate to prevent retry storms
                    val currentKey = CurrencyApiService.sanitizeApiKey(customApiKeyProvider())
                    if (!fallbackEnabled && (blockedApiKey != null) && (blockedApiKey == currentKey)) {
                        safeLogDebug("Skipping auto-refresh until API key changes")
                        return@withLock null
                    }
                    val now = System.currentTimeMillis()
                    if (now < nextAllowedAutoFetchAtMs) {
                        safeLogDebug("Skipping auto-refresh during cooldown (${(nextAllowedAutoFetchAtMs - now) / 1000}s remaining)")
                        return@withLock null
                    }

                    performRefreshLocked(normalizedBase)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    safeLogError("Error checking/updating rates", e)
                    CurrencyFetchResult.NetworkError(e.message)
                }
            }
        }
    }

    /**
     * Manual refresh from UI (e.g., Insights). Throttled to at most once every 5 minutes when
     * rates for [baseCurrency] were just fetched, to prevent accidental quota burn.
     */
    suspend fun refreshRates(baseCurrency: String): Boolean {
        val normalizedBase = baseCurrency.trim().uppercase()
        return withContext(Dispatchers.IO) {
            refreshMutex.withLock {
                val cachedBase = exchangeRateDao.getCachedBaseCurrency()?.trim()?.uppercase()
                val lastUpdate = exchangeRateDao.getLastUpdateTimestamp()
                if ((cachedBase == normalizedBase) &&
                    (lastUpdate != null) &&
                    ((System.currentTimeMillis() - lastUpdate) < MANUAL_REFRESH_THROTTLE_MS)
                ) {
                    safeLogDebug("Manual refresh throttled (rates updated recently)")
                    return@withLock true
                }
                performRefreshLocked(normalizedBase) is CurrencyFetchResult.Success
            }
        }
    }

    /**
     * Force refresh rates from the API with explicit error classification.
     */
    suspend fun refreshRatesDetailed(baseCurrency: String): CurrencyFetchResult {
        return withContext(Dispatchers.IO) {
            refreshMutex.withLock {
                performRefreshLocked(baseCurrency)
            }
        }
    }

    /**
     * Bypass freshness and cooldown checks after a custom API key change or revert-to-default.
     */
    suspend fun refreshForUpdatedApiKey(mainCurrency: String): CurrencyFetchResult {
        nextAllowedAutoFetchAtMs = 0L
        blockedApiKey = null
        freecurrencyCooldownUntilMs = 0L
        return refreshRatesDetailed(mainCurrency)
    }

    /**
     * Validate a user-supplied custom FreecurrencyAPI key against [mainCurrency] without
     * falling back to BuildConfig or keyless fallback APIs, and atomically store the returned rates on success.
     */
    suspend fun validateAndRefreshWithKey(
        apiKey: String,
        mainCurrency: String,
    ): CurrencyFetchResult {
        val effectiveBase = if (CurrencyList.isSupported(mainCurrency)) {
            mainCurrency.trim().uppercase()
        } else {
            "EUR"
        }
        return withContext(Dispatchers.IO) {
            refreshMutex.withLock {
                try {
                    when (val result = apiService.validateApiKey(apiKey = apiKey, baseCurrency = effectiveBase)) {
                        is CurrencyFetchResult.Success -> {
                            nextAllowedAutoFetchAtMs = 0L
                            blockedApiKey = null
                            freecurrencyCooldownUntilMs = 0L
                            saveRates(effectiveBase, result.response, result.source)
                            result
                        }
                        else -> result
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    safeLogError("Failed to validate/refresh with custom key: ${e.message}", e)
                    CurrencyFetchResult.NetworkError(e.message)
                }
            }
        }
    }

    private suspend fun performRefreshLocked(baseCurrency: String): CurrencyFetchResult {
        val normalizedBase = baseCurrency.trim().uppercase()
        return try {
            safeLogDebug("Starting API call for base currency: $normalizedBase")
            val customKey = customApiKeyProvider()
            val sanitizedCustomKey = CurrencyApiService.sanitizeApiKey(customKey)
            val now = System.currentTimeMillis()
            val skipFreecurrency = fallbackEnabled && (
                ((blockedApiKey != null) && (blockedApiKey == sanitizedCustomKey)) ||
                    (now < freecurrencyCooldownUntilMs)
                )

            val primaryResult = if (skipFreecurrency) {
                safeLogDebug("Skipping FreecurrencyAPI (blocked or in cooldown); trying keyless FX fallback")
                null
            } else {
                apiService.fetchLatestRatesResult(normalizedBase, customKey)
            }

            when (primaryResult) {
                is CurrencyFetchResult.Success -> {
                    nextAllowedAutoFetchAtMs = 0L
                    blockedApiKey = null
                    freecurrencyCooldownUntilMs = 0L
                    saveRates(normalizedBase, primaryResult.response, primaryResult.source)
                    return primaryResult
                }
                is CurrencyFetchResult.UnsupportedCurrency -> {
                    safeLogWarn("Unsupported currency ($primaryResult), keeping cached data")
                    return primaryResult
                }
                is CurrencyFetchResult.RateLimitExceeded -> {
                    freecurrencyCooldownUntilMs = now + RATE_LIMIT_COOLDOWN_MS
                    safeLogWarn("FreecurrencyAPI rate limit exceeded (429); backing off primary for 6 hours")
                }
                is CurrencyFetchResult.MissingApiKey,
                is CurrencyFetchResult.InvalidApiKey -> {
                    blockedApiKey = sanitizedCustomKey
                    safeLogWarn("FreecurrencyAPI key missing/invalid ($primaryResult); pausing primary until key changes")
                }
                is CurrencyFetchResult.NetworkError,
                is CurrencyFetchResult.HttpError -> {
                    safeLogWarn("FreecurrencyAPI failed transiently ($primaryResult)")
                }
                null -> Unit
            }

            if (fallbackEnabled) {
                when (val fallbackResult = apiService.fetchPublicFallbackRates(normalizedBase)) {
                    is CurrencyFetchResult.Success -> {
                        nextAllowedAutoFetchAtMs = 0L
                        saveRates(normalizedBase, fallbackResult.response, fallbackResult.source)
                        return fallbackResult
                    }
                    is CurrencyFetchResult.UnsupportedCurrency -> return fallbackResult
                    else -> {
                        nextAllowedAutoFetchAtMs = System.currentTimeMillis() + ERROR_COOLDOWN_MS
                        safeLogWarn("Keyless FX fallback also failed ($fallbackResult); backing off for 15 minutes")
                        return primaryResult ?: fallbackResult
                    }
                }
            } else {
                if (primaryResult is CurrencyFetchResult.RateLimitExceeded) {
                    nextAllowedAutoFetchAtMs = now + RATE_LIMIT_COOLDOWN_MS
                } else if (primaryResult is CurrencyFetchResult.NetworkError || primaryResult is CurrencyFetchResult.HttpError) {
                    nextAllowedAutoFetchAtMs = now + ERROR_COOLDOWN_MS
                }
                return primaryResult ?: CurrencyFetchResult.NetworkError("Exchange rate refresh failed")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            nextAllowedAutoFetchAtMs = System.currentTimeMillis() + ERROR_COOLDOWN_MS
            safeLogError("Failed to refresh rates: ${e.message}", e)
            CurrencyFetchResult.NetworkError(e.message)
        }
    }

    private suspend fun saveRates(
        baseCurrency: String,
        response: ExchangeRateApiResponse,
        source: CurrencyRateSource = CurrencyRateSource.FREECURRENCY,
    ) {
        val timestamp = System.currentTimeMillis()
        val rates = response.data.map { (currencyCode, rate) ->
            ExchangeRate(
                currencyCode = currencyCode,
                rate = rate,
                baseCurrency = baseCurrency,
                lastUpdatedAt = timestamp,
            )
        }
        exchangeRateDao.replaceAll(rates)
        onRateSourceUpdated?.invoke(source)
        safeLogDebug("Saved ${rates.size} exchange rates for base currency $baseCurrency (source=${source.storageKey})")
    }

    @Volatile
    var cachedRates: List<ExchangeRate> = emptyList()
        private set

    /**
     * Get all cached exchange rates as a Flow.
     */
    fun getAllRates(): Flow<List<ExchangeRate>> {
        return exchangeRateDao.getAllRates()
            .onEach { cachedRates = it }
    }

    /**
     * Get all cached exchange rates as a list.
     */
    suspend fun getAllRatesList(): List<ExchangeRate> {
        return exchangeRateDao.getAllRatesList()
    }

    /**
     * Check if we have any cached rates.
     */
    suspend fun hasCachedRates(): Boolean {
        return exchangeRateDao.getLastUpdateTimestamp() != null
    }

    /**
     * Get the timestamp of the last rate update.
     */
    suspend fun getLastUpdateTimestamp(): Long? {
        return exchangeRateDao.getLastUpdateTimestamp()
    }

    private fun safeLogDebug(msg: String) {
        try { Log.d(TAG, msg) } catch (_: Throwable) {}
    }

    private fun safeLogWarn(msg: String) {
        try { Log.w(TAG, msg) } catch (_: Throwable) {}
    }

    private fun safeLogError(msg: String, error: Throwable? = null) {
        try {
            if (error != null) Log.e(TAG, msg, error) else Log.e(TAG, msg)
        } catch (_: Throwable) {}
    }
}
