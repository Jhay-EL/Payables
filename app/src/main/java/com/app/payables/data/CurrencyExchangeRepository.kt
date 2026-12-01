@file:Suppress("unused")

package com.app.payables.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Repository for managing currency exchange rates with 24-hour caching.
 * 
 * Exchange rates are cached locally and refreshed when:
 * - Cache is older than 24 hours
 * - Base currency (user's main currency) changes
 * - First app launch with no cached data
 */
import com.app.payables.util.SettingsManager

class CurrencyExchangeRepository(
    private val exchangeRateDao: ExchangeRateDao,
    private val apiService: CurrencyApiService,
    private val settingsManager: SettingsManager
) {
    companion object {
        private const val TAG = "CurrencyExchangeRepo"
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
        mainCurrency: String
    ): Double? {
        if (fromCurrency == mainCurrency) {
            return amount
        }
        
        val rate = getExchangeRate(fromCurrency, mainCurrency)
        return rate?.let { 
            // The API returns rates relative to base currency
            // So if base is EUR and we have USD rate of 1.1, then 1 EUR = 1.1 USD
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
        return rate?.let { 1.0 / it.rate }
    }
    
    /**
     * Check if rates need updating and refresh if necessary.
     */
    suspend fun ensureRatesUpdated(mainCurrency: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val cachedBaseCurrency = exchangeRateDao.getCachedBaseCurrency()
                val lastUpdate = exchangeRateDao.getLastUpdateTimestamp()
                
                val needsRefresh = when {
                    // No cached rates
                    lastUpdate == null -> {
                        Log.d(TAG, "No cached rates, fetching fresh data")
                        true
                    }
                    // Base currency changed
                    cachedBaseCurrency != null && cachedBaseCurrency != mainCurrency -> {
                        Log.d(TAG, "Base currency changed from $cachedBaseCurrency to $mainCurrency")
                        true
                    }
                    // Cache is stale (older than 24 hours)
                    ExchangeRate.isStale(lastUpdate) -> {
                        Log.d(TAG, "Cache is stale, refreshing")
                        true
                    }
                    else -> {
                        Log.d(TAG, "Using cached rates (still fresh)")
                        false
                    }
                }
                
                if (needsRefresh) {
                    refreshRates(mainCurrency)
                } else {
                    true
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error checking/updating rates", e)
                false
            }
        }
    }
    
    /**
     * Force refresh rates from the API.
     */
    suspend fun refreshRates(baseCurrency: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "Starting API call for base currency: $baseCurrency")
                val customKey = settingsManager.getCustomFreecurrencyKey()
                val response = apiService.fetchLatestRates(baseCurrency, customKey)
                Log.d(TAG, "API response received: ${response != null}, data size: ${response?.data?.size ?: 0}")
                
                if (response != null && response.data.isNotEmpty()) {
                    val timestamp = System.currentTimeMillis()
                    val rates = response.data.map { (currencyCode, rate) ->
                        ExchangeRate(
                            currencyCode = currencyCode,
                            rate = rate,
                            baseCurrency = baseCurrency,
                            lastUpdatedAt = timestamp
                        )
                    }
                    
                    // Clear old rates and insert new ones
                    exchangeRateDao.deleteAll()
                    exchangeRateDao.insertAll(rates)
                    
                    Log.d(TAG, "Saved ${rates.size} exchange rates for base currency $baseCurrency")
                    Log.d(TAG, "Sample rates: PHP=${response.data["PHP"]}, USD=${response.data["USD"]}")
                    true
                } else {
                    Log.w(TAG, "No rates received from API, keeping cached data")
                    false
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to refresh rates: ${e.message}", e)
                false
            }
        }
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
}
