@file:Suppress("unused")

package com.app.payables.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Entity representing a cached currency exchange rate.
 * Rates are stored relative to the user's main currency (base currency).
 */
@Entity(tableName = "exchange_rates")
data class ExchangeRate(
    @PrimaryKey
    val currencyCode: String,     // The currency code (e.g., "PHP", "USD")
    val rate: Double,             // Rate relative to base currency (1 base = rate target)
    val baseCurrency: String,     // The main currency these rates are relative to (e.g., "EUR")
    val lastUpdatedAt: Long,       // Timestamp when fetched from API (milliseconds)
) {
    companion object {
        const val CACHE_DURATION_MS = 48 * 60 * 60 * 1000L // 48 hours in milliseconds
        
        /**
         * Check if the exchange rate data is stale (older than 48 hours)
         */
        fun isStale(lastUpdatedAt: Long): Boolean {
            return (System.currentTimeMillis() - lastUpdatedAt) > CACHE_DURATION_MS
        }
    }
}
