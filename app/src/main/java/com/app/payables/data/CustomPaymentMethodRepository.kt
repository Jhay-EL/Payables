package com.app.payables.data

import android.content.Context
import com.app.payables.work.CloudBackupSyncWorker
import kotlinx.coroutines.flow.Flow

class CustomPaymentMethodRepository(
    private val customPaymentMethodDao: CustomPaymentMethodDao,
    private val context: Context? = null,
    private val payableDao: PayableDao? = null,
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

    // Update an existing custom payment method and cascade name changes to payables
    suspend fun updateCustomPaymentMethod(customPaymentMethod: CustomPaymentMethod) {
        val existing = customPaymentMethodDao.getCustomPaymentMethodById(customPaymentMethod.id)
        customPaymentMethodDao.updateCustomPaymentMethod(customPaymentMethod)
        if ((existing != null) && (existing.name != customPaymentMethod.name) && customPaymentMethod.name.isNotBlank()) {
            payableDao?.renamePaymentMethod(existing.name, customPaymentMethod.name)
        }
        triggerCloudBackupIfNeeded()
    }

    // Delete a custom payment method and reset assigned payables to "Not set"
    suspend fun deleteCustomPaymentMethod(customPaymentMethod: CustomPaymentMethod) {
        customPaymentMethodDao.deleteCustomPaymentMethod(customPaymentMethod)
        payableDao?.resetPaymentMethodToDefault(customPaymentMethod.name)
        triggerCloudBackupIfNeeded()
    }

    suspend fun deleteAllCustomPaymentMethods() {
        val existingMethods = customPaymentMethodDao.getAllCustomPaymentMethodsList()
        customPaymentMethodDao.deleteAllCustomPaymentMethods()
        existingMethods.forEach { method ->
            payableDao?.resetPaymentMethodToDefault(method.name)
        }
        triggerCloudBackupIfNeeded()
    }
}
