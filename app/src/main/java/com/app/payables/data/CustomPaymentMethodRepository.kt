package com.app.payables.data

import android.content.Context
import com.app.payables.work.CloudBackupSyncWorker
import kotlinx.coroutines.flow.Flow

class CustomPaymentMethodRepository(
    private val customPaymentMethodDao: CustomPaymentMethodDao,
    private val context: Context? = null,
) {

    private fun triggerCloudBackupIfNeeded() {
        context?.let { CloudBackupSyncWorker.enqueueOnChange(it) }
    }

    // Get all custom payment methods as Flow for UI
    fun getAllCustomPaymentMethods(): Flow<List<CustomPaymentMethod>> {
        return customPaymentMethodDao.getAllCustomPaymentMethods()
    }

    suspend fun getAllCustomPaymentMethodsList(): List<CustomPaymentMethod> {
        return customPaymentMethodDao.getAllCustomPaymentMethodsList()
    }

    // Insert a new custom payment method
    suspend fun insertCustomPaymentMethod(customPaymentMethod: CustomPaymentMethod) {
        customPaymentMethodDao.insertCustomPaymentMethod(customPaymentMethod)
        triggerCloudBackupIfNeeded()
    }

    // Update an existing custom payment method
    suspend fun updateCustomPaymentMethod(customPaymentMethod: CustomPaymentMethod) {
        customPaymentMethodDao.updateCustomPaymentMethod(customPaymentMethod)
        triggerCloudBackupIfNeeded()
    }

    // Delete a custom payment method
    suspend fun deleteCustomPaymentMethod(customPaymentMethod: CustomPaymentMethod) {
        customPaymentMethodDao.deleteCustomPaymentMethod(customPaymentMethod)
        triggerCloudBackupIfNeeded()
    }

    suspend fun deleteAllCustomPaymentMethods() {
        customPaymentMethodDao.deleteAllCustomPaymentMethods()
        triggerCloudBackupIfNeeded()
    }
}
