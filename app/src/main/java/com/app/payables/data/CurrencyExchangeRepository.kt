@file:Suppress("unused")

package com.app.payables.data

import android.util.Log
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Repository for managing currency exchange rates with 24-hour caching.
 *
 * Exchange rates are cached locally and refreshed when:
 * - Cache is older than 24 hours
 * - Base currency (user's main currency) changes
 * - First app launch with no cached data
 * - Custom FreecurrencyAPI key is updated or cleared
 */
class CurrencyExchangeRepository internal constructor(
    private val exchangeRateDao: ExchangeRateDao,
    private val apiService: CurrencyApiService,
    private val customApiKeyProvider: () -> String,
) {
    constructor(
        exchangeRateDao: ExchangeRateDao,
        apiService: CurrencyApiService,
        settingsManager: SettingsManager,
    ) : this(
        exchangeRateDao = exchangeRateDao,
        apiService = apiService,
        customApiKeyProvider = { settingsManager.getCustomFreecurrencyKey() },
    )

    companion object {
        private const val TAG = "CurrencyExchangeRepo"
    }

    private val refreshMutex = Mutex()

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
     * Get the exchange rate for converting from one currency to the user's main currency.
     *
     * @param fromCurrency The currency to convert from
     * @param mainCurrency The user's main currency (base currency)
     * @return The exchange rate, or null if unavailable
     */
    suspend fun getExchangeRate(fromCurrency: String, mainCurrency: String): Double? {
        // Same currency, rate is 1.0
        if (fromCurrency == mainCurrency) {
            return 1.0
        }

        // Ensure we have up-to-date rates
        ensureRatesUpdated(mainCurrency)

        // Get the rate from cache
        val rate = exchangeRateDao.getRate(fromCurrency)
        return rate?.rate
    }

    /**
     * Convert an amount from one currency to the user's main currency.
     *
     * @param amount The amount to convert
     * @param fromCurrency The currency of the amount
     * @param mainCurrency The user's main currency
     * @return The converted amount in main currency, or null if conversion unavailable
     */
    suspend fun convertToMainCurrency(
        amount: Double,
        fromCurrency: String,
        mainCurrency: String,
    ): Double? {
        if (fromCurrency == mainCurrency) {
            return amount
        }

        val rate = getExchangeRate(fromCurrency, mainCurrency)
        return rate?.let {
            // The API returns rates relative to base currency
            // So if base is EUR, and we have USD rate of 1.1, then 1 EUR = 1.1 USD
            // To convert 100 USD to EUR: 100 / 1.1 = 90.91 EUR
            amount / it
        }
    }

    /**
     * Get the exchange rate for display purposes (e.g., "1 PHP = 0.016 EUR").
     * Returns the rate showing how much of main currency equals 1 unit of source currency.
     */
    suspend fun getDisplayRate(fromCurrency: String, mainCurrency: String): Double? {
        if (fromCurrency == mainCurrency) return 1.0

        ensureRatesUpdated(mainCurrency)
        val rate = exchangeRateDao.getRate(fromCurrency)
        return rate?.let { (_, rateValue) -> 1.0 / rateValue }
    }

    /**
     * Check if rates need updating and refresh if necessary.
     */
    suspend fun ensureRatesUpdated(mainCurrency: String): Boolean {
        return withContext(Dispatchers.IO) {
            refreshMutex.withLock {
                try {
                    val cachedBaseCurrency = exchangeRateDao.getCachedBaseCurrency()
                    val lastUpdate = exchangeRateDao.getLastUpdateTimestamp()

                    val needsRefresh = when {
                        // No cached rates
                        lastUpdate == null -> {
                            safeLogDebug("No cached rates, fetching fresh data")
                            true
                        }
                        // Base currency changed
                        (cachedBaseCurrency != null) && (cachedBaseCurrency != mainCurrency) -> {
                            safeLogDebug("Base currency changed from $cachedBaseCurrency to $mainCurrency")
                            true
                        }
                        // Cache is stale (older than 24 hours)
                        ExchangeRate.isStale(lastUpdate) -> {
                            safeLogDebug("Cache is stale, refreshing")
                            true
                        }
                        else -> {
                            safeLogDebug("Using cached rates (still fresh)")
                            false
                        }
                    }

                    !needsRefresh || (performRefreshLocked(mainCurrency) is CurrencyFetchResult.Success)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    safeLogError("Error checking/updating rates", e)
                    false
                }
            }
        }
    }

    /**
     * Force refresh rates from the API and return whether the refresh succeeded.
     */
    suspend fun refreshRates(baseCurrency: String): Boolean {
        return refreshRatesDetailed(baseCurrency) is CurrencyFetchResult.Success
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
     * Bypass the 24-hour freshness check after a custom API key change or revert-to-default.
     */
    suspend fun refreshForUpdatedApiKey(mainCurrency: String): CurrencyFetchResult {
        return refreshRatesDetailed(mainCurrency)
    }

    /**
     * Validate a user-supplied custom FreecurrencyAPI key against [mainCurrency] without
     * falling back to BuildConfig, and atomically store the returned rates on success.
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
                            saveRates(effectiveBase, result.response)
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
        return try {
            safeLogDebug("Starting API call for base currency: $baseCurrency")
            val customKey = customApiKeyProvider()
            val result = apiService.fetchLatestRatesResult(baseCurrency, customKey)

            when (result) {
                is CurrencyFetchResult.Success -> {
                    saveRates(baseCurrency.trim().uppercase(), result.response)
                }
                else -> {
                    safeLogWarn("Rates refresh did not succeed ($result), keeping cached data")
                }
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogError("Failed to refresh rates: ${e.message}", e)
            CurrencyFetchResult.NetworkError(e.message)
        }
    }

    private suspend fun saveRates(
        baseCurrency: String,
        response: ExchangeRateApiResponse,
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
        safeLogDebug("Saved ${rates.size} exchange rates for base currency $baseCurrency")
    }

    /**
     * Get all cached exchange rates as a Flow.
     */
    fun getAllRates(): Flow<List<ExchangeRate>> {
        return exchangeRateDao.getAllRates()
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
