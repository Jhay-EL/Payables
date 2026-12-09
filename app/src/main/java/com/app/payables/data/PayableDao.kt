package com.app.payables.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PayableDao {
    
    @Query("SELECT * FROM payables ORDER BY billingDateMillis ASC")
    fun getAllPayables(): Flow<List<Payable>>

    @Query("SELECT * FROM payables ORDER BY billingDateMillis ASC")
    suspend fun getAllPayablesList(): List<Payable>
    
    @Query("SELECT * FROM payables WHERE id = :id")
    suspend fun getPayableById(id: String): Payable?
    
    @Query("SELECT * FROM payables WHERE category = :category ORDER BY billingDateMillis ASC")
    fun getPayablesByCategory(category: String): Flow<List<Payable>>
    
    @Query("SELECT * FROM payables WHERE isRecurring = :isRecurring ORDER BY billingDateMillis ASC")
    fun getPayablesByRecurringStatus(isRecurring: Boolean): Flow<List<Payable>>
    
    @Query("SELECT * FROM payables WHERE billingCycle = :cycle ORDER BY billingDateMillis ASC")
    fun getPayablesByCycle(cycle: String): Flow<List<Payable>>
    
    @Query("SELECT * FROM payables WHERE currency = :currency ORDER BY billingDateMillis ASC")
    fun getPayablesByCurrency(currency: String): Flow<List<Payable>>
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayable(payable: Payable)
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayables(payables: List<Payable>)
    
    @Update
    suspend fun updatePayable(payable: Payable)
    
    @Delete
    suspend fun deletePayable(payable: Payable)
    
    @Query("DELETE FROM payables WHERE id = :id")
    suspend fun deletePayableById(id: String)
    
    @Query("DELETE FROM payables")
    suspend fun deleteAllPayables()

    @Query("DELETE FROM payables WHERE isFinished = 0 AND isPaused = 0")
    suspend fun deleteActivePayables()

    @Query("DELETE FROM payables WHERE isFinished = 1")
    suspend fun deleteFinishedPayables()

    @Query("DELETE FROM payables WHERE isPaused = 1")
    suspend fun deletePausedPayables()

    @Query("UPDATE payables SET paymentMethod = 'Not set'")
    suspend fun resetAllPaymentMethods()

    @Query("UPDATE payables SET category = :newName WHERE category = :oldName")
    suspend fun renameCategory(oldName: String, newName: String)

    @Query("UPDATE payables SET category = 'Not set' WHERE category = :categoryName")
    suspend fun resetCategoryToDefault(categoryName: String)

    @Query("UPDATE payables SET paymentMethod = :newName WHERE paymentMethod = :oldName")
    suspend fun renamePaymentMethod(oldName: String, newName: String)

    @Query("UPDATE payables SET paymentMethod = 'Not set' WHERE paymentMethod = :name")
    suspend fun resetPaymentMethodToDefault(name: String)
    
    @Query("SELECT COUNT(*) FROM payables")
    suspend fun getPayablesCount(): Int
    
    @Query("SELECT COUNT(*) FROM payables WHERE isRecurring = 1")
    suspend fun getRecurringPayablesCount(): Int
    
    @Query("SELECT COUNT(*) FROM payables WHERE category = :category AND isPaused = 0 AND isFinished = 0")
    suspend fun getPayablesCountByCategory(category: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM payables WHERE UPPER(TRIM(currency)) != UPPER(TRIM(:mainCurrency)))")
    suspend fun hasForeignCurrencyPayables(mainCurrency: String): Boolean
    
    @Query("SELECT DISTINCT currency FROM payables ORDER BY currency ASC")
    suspend fun getAllUsedCurrencies(): List<String>
    
    @Query("SELECT DISTINCT category FROM payables WHERE category != 'Not set' ORDER BY category ASC")
    suspend fun getAllUsedCategories(): List<String>

    @Query(
        """
        SELECT * FROM payables 
        WHERE (title LIKE '%' || :query || '%' OR description LIKE '%' || :query || '%') 
        ORDER BY billingDateMillis ASC
    """,
    )
    fun searchPayables(query: String): Flow<List<Payable>>

    @Query("SELECT * FROM payables WHERE isFinished = 0 AND isPaused = 0 ORDER BY billingDateMillis ASC")
    suspend fun getActivePayablesList(): List<Payable>

    @Query("SELECT * FROM payables WHERE isFinished = 0 AND isPaused = 0 ORDER BY billingDateMillis ASC")
    fun getActivePayables(): Flow<List<Payable>>
}

