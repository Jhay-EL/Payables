package com.app.payables.data

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import com.app.payables.ui.CategoryData
import com.app.payables.widget.WidgetUtils
import com.app.payables.work.CloudBackupSyncWorker

class CategoryRepository(
    private val categoryDao: CategoryDao,
    private val context: Context? = null,
    private val payableDao: PayableDao? = null,
    private val database: AppDatabase? = null,
) {

    private fun triggerWidgetUpdate() {
        context?.let { WidgetUtils.notifyAllWidgetsUpdated(it) }
    }

    private fun triggerCloudBackupIfNeeded() {
        context?.let { CloudBackupSyncWorker.enqueueOnChange(it) }
    }
    
    @Volatile
    var cachedCategories: List<CategoryData> = emptyList()
        private set

    // Get all categories as Flow of CategoryData for UI
    fun getAllCategories(): Flow<List<CategoryData>> {
        return categoryDao.getAllCategories()
            .map { categories -> categories.map { it.toCategoryData() } }
            .onEach { cachedCategories = it }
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
    
    // Update an existing category while preserving default status, sort order, and payable links atomically
    suspend fun updateCategory(categoryData: CategoryData) {
        val performUpdate: suspend () -> Unit = {
            val existing = categoryDao.getCategoryById(categoryData.id)
            val sortOrder = existing?.sortOrder ?: (categoryDao.getMaxSortOrder() + 1)
            val category = Category.fromCategoryData(
                categoryData = categoryData,
                isDefault = existing?.isDefault ?: false,
                sortOrder = sortOrder,
            )
            if ((existing != null) && (existing.name != categoryData.name)) {
                payableDao?.renameCategory(existing.name, categoryData.name)
            }
            categoryDao.updateCategory(category)
        }
        if (database != null) {
            database.withTransaction { performUpdate() }
        } else {
            performUpdate()
        }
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
        val performDeleteAll: suspend () -> Unit = {
            val customCategories = categoryDao.getNonDefaultCategoriesList()
            categoryDao.deleteAllNonDefaultCategories()
            customCategories.forEach { category ->
                payableDao?.resetCategoryToDefault(category.name)
            }
        }
        if (database != null) {
            database.withTransaction { performDeleteAll() }
        } else {
            performDeleteAll()
        }
        triggerCloudBackupIfNeeded()
        triggerWidgetUpdate()
    }
    
    // Delete a category by ID and reset orphaned payables to "Not set" atomically
    suspend fun deleteCategory(id: String) {
        val performDelete: suspend () -> Unit = {
            val existing = categoryDao.getCategoryById(id)
            categoryDao.deleteCategoryById(id)
            if (existing != null) {
                payableDao?.resetCategoryToDefault(existing.name)
            }
        }
        if (database != null) {
            database.withTransaction { performDelete() }
        } else {
            performDelete()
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
