package com.app.payables.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for exchange rate operations.
 */
@Dao
interface ExchangeRateDao {
    
    /**
     * Get the exchange rate for a specific currency.
     */
    @Query("SELECT * FROM exchange_rates WHERE currencyCode = :currencyCode LIMIT 1")
    suspend fun getRate(currencyCode: String): ExchangeRate?
    
    /**
     * Get all cached exchange rates.
     */
    @Query("SELECT * FROM exchange_rates")
    fun getAllRates(): Flow<List<ExchangeRate>>
    
    /**
     * Get all cached exchange rates as a list (suspend).
     */
    @Query("SELECT * FROM exchange_rates")
    suspend fun getAllRatesList(): List<ExchangeRate>
    
    /**
     * Get the timestamp of the most recent rate update.
     */
    @Query("SELECT MAX(lastUpdatedAt) FROM exchange_rates")
    suspend fun getLastUpdateTimestamp(): Long?
    
    /**
     * Get the base currency of cached rates.
     */
    @Query("SELECT baseCurrency FROM exchange_rates LIMIT 1")
    suspend fun getCachedBaseCurrency(): String?
    
    /**
     * Insert or update exchange rates.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rates: List<ExchangeRate>)
    
    /**
     * Clear all cached rates (used when base currency changes).
     */
    @Query("DELETE FROM exchange_rates")
    suspend fun deleteAll()

    /**
     * Atomically replace all cached exchange rates so observers never see an empty snapshot.
     */
    @Transaction
    suspend fun replaceAll(rates: List<ExchangeRate>) {
        deleteAll()
        insertAll(rates)
    }
}
