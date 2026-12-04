package com.app.payables.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, isDefault DESC, name ASC")
    fun getAllCategories(): Flow<List<Category>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, isDefault DESC, name ASC")
    suspend fun getAllCategoriesList(): List<Category>

    @Query("SELECT * FROM categories WHERE isDefault = 0 ORDER BY sortOrder ASC, name ASC")
    suspend fun getNonDefaultCategoriesList(): List<Category>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM categories")
    suspend fun getMaxSortOrder(): Int

    @Query("UPDATE categories SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateCategorySortOrder(id: String, sortOrder: Int)

    @Transaction
    suspend fun updateCategoryOrders(orderedIds: List<String>) {
        orderedIds.forEachIndexed { index, id ->
            updateCategorySortOrder(id = id, sortOrder = index)
        }
    }
    
    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getCategoryById(id: String): Category?
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: Category)
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<Category>)
    
    @Update
    suspend fun updateCategory(category: Category)
    
    @Delete
    suspend fun deleteCategory(category: Category)
    
    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategoryById(id: String)
    
    @Query("SELECT COUNT(*) FROM categories WHERE isDefault = 1")
    suspend fun getDefaultCategoriesCount(): Int
    
    @Query("DELETE FROM categories WHERE isDefault = 0")
    suspend fun deleteAllNonDefaultCategories()
    
    @Query("UPDATE categories SET count = :count WHERE id = :id")
    suspend fun updateCategoryCount(id: String, count: String)

    @Query("UPDATE categories SET count = :count WHERE name = :name")
    suspend fun updateCategoryCountByName(name: String, count: String)
}
