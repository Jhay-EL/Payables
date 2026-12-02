package com.app.payables.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.app.payables.ui.CategoryData
import com.app.payables.widget.WidgetUtils

class CategoryRepository(
    private val categoryDao: CategoryDao,
    private val context: Context? = null
) {

    private fun triggerWidgetUpdate() {
        context?.let { WidgetUtils.notifyAllWidgetsUpdated(it) }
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

    suspend fun getCategoryById(id: String): Category? {
        return categoryDao.getCategoryById(id)
    }

    // Insert a new category
    suspend fun insertCategory(categoryData: CategoryData, isDefault: Boolean = false) {
        val category = Category.fromCategoryData(categoryData, isDefault)
        categoryDao.insertCategory(category)
    }
    
    // Update an existing category while preserving default status
    suspend fun updateCategory(categoryData: CategoryData) {
        val existing = categoryDao.getCategoryById(categoryData.id)
        val category = Category.fromCategoryData(categoryData, existing?.isDefault ?: false)
        categoryDao.updateCategory(category)
        triggerWidgetUpdate()
    }

    suspend fun updateCategory(category: Category) {
        categoryDao.updateCategory(category)
        triggerWidgetUpdate()
    }

    suspend fun deleteAllCustomCategories() {
        categoryDao.deleteAllNonDefaultCategories()
        triggerWidgetUpdate()
    }
    
    // Delete a category by ID
    suspend fun deleteCategory(id: String) {
        categoryDao.deleteCategoryById(id)
        triggerWidgetUpdate()
    }
    
    // Update category count
    suspend fun updateCategoryCount(id: String, count: String) {
        categoryDao.updateCategoryCount(id, count)
    }
    
}
