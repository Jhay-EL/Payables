package com.app.payables.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.app.payables.ui.CategoryData
import com.app.payables.widget.WidgetUtils
import com.app.payables.work.CloudBackupSyncWorker

class CategoryRepository(
    private val categoryDao: CategoryDao,
    private val context: Context? = null,
    private val payableDao: PayableDao? = null,
) {

    private fun triggerWidgetUpdate() {
        context?.let { WidgetUtils.notifyAllWidgetsUpdated(it) }
    }

    private fun triggerCloudBackupIfNeeded() {
        context?.let { CloudBackupSyncWorker.enqueueOnChange(it) }
    }
    
    // Get all categories as Flow of CategoryData for UI
    fun getAllCategories(): Flow<List<CategoryData>> {
        return categoryDao.getAllCategories().map { categories ->
            categories.map { it.toCategoryData() }
        }
    }

    suspend fun getNonDefaultCategoriesList(): List<Category> {
        return categoryDao.getNonDefaultCategoriesList()
    }

    // Insert a new category appended after all existing categories
    suspend fun insertCategory(categoryData: CategoryData, isDefault: Boolean = false) {
        val nextSortOrder = categoryDao.getMaxSortOrder() + 1
        val category = Category.fromCategoryData(categoryData, isDefault, sortOrder = nextSortOrder)
        categoryDao.insertCategory(category)
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    
    // Update an existing category while preserving default status and sort order
    suspend fun updateCategory(categoryData: CategoryData) {
        val existing = categoryDao.getCategoryById(categoryData.id)
        val sortOrder = existing?.sortOrder ?: (categoryDao.getMaxSortOrder() + 1)
        val category = Category.fromCategoryData(
            categoryData = categoryData,
            isDefault = existing?.isDefault ?: false,
            sortOrder = sortOrder,
        )
        categoryDao.updateCategory(category)
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }

    /** Persists the user's custom category order atomically by index. */
    suspend fun reorderCategories(orderedIds: List<String>) {
        categoryDao.updateCategoryOrders(orderedIds)
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }

    suspend fun deleteAllCustomCategories() {
        val customCategories = categoryDao.getNonDefaultCategoriesList()
        categoryDao.deleteAllNonDefaultCategories()
        customCategories.forEach { category ->
            payableDao?.resetCategoryToDefault(category.name)
        }
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    
    // Delete a category by ID and reset orphaned payables to "Not set"
    suspend fun deleteCategory(id: String) {
        val existing = categoryDao.getCategoryById(id)
        categoryDao.deleteCategoryById(id)
        if (existing != null) {
            payableDao?.resetCategoryToDefault(existing.name)
        }
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    
    // Update category count by category name
    suspend fun updateCategoryCountByName(name: String, count: String) {
        categoryDao.updateCategoryCountByName(name, count)
    }

    /** Refreshes stored counts for all categories from [countsByCategory]. */
    suspend fun syncAllCounts(countsByCategory: Map<String, Int>) {
        categoryDao.getAllCategoriesList().forEach { category ->
            val actualCount = (countsByCategory[category.name] ?: 0).toString()
            if (category.count != actualCount) {
                categoryDao.updateCategoryCount(category.id, actualCount)
            }
        }
    }
    
}
