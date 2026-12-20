package com.example.cookingrecipeui.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for local SQLite CRUD, ordering, and sync operations on the `categories` table.
 */
@Dao
interface CategoryDao {

    @Query("SELECT * FROM categories WHERE isDeleted = 0 ORDER BY sortOrder ASC, name ASC")
    fun getAllCategoriesSync(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE isDeleted = 0 ORDER BY sortOrder ASC, name ASC")
    fun observeAllCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    fun getAllCategoriesIncludingDeletedSync(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id LIMIT 1")
    fun getCategoryByIdSync(id: String): CategoryEntity?

    @Query("SELECT COUNT(*) FROM categories WHERE isDeleted = 0")
    fun countCategoriesSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertCategorySync(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertCategoriesSync(categories: List<CategoryEntity>)

    @Query(
        """
        UPDATE categories
        SET isDeleted = 1, deletedAt = :deletedAt, updatedAt = :updatedAt, syncStatus = :syncStatus
        WHERE id = :id
        """
    )
    fun softDeleteCategorySync(
        id: String,
        deletedAt: Long,
        updatedAt: Long,
        syncStatus: String = SyncStatus.PENDING_DELETE
    ): Int

    @Query("DELETE FROM categories WHERE id = :id")
    fun deleteCategoryByIdSync(id: String): Int

    @Query("DELETE FROM categories")
    fun deleteAllCategoriesSync()

    @Transaction
    fun replaceAllCategoriesSync(categories: List<CategoryEntity>) {
        deleteAllCategoriesSync()
        if (categories.isNotEmpty()) {
            upsertCategoriesSync(categories)
        }
    }

    @Query("SELECT * FROM categories WHERE syncStatus != 'SYNCED' ORDER BY updatedAt ASC")
    fun getPendingSyncCategoriesSync(): List<CategoryEntity>

    @Query("UPDATE categories SET syncStatus = 'SYNCED', updatedAt = :updatedAt WHERE id = :id")
    fun markCategorySyncedSync(id: String, updatedAt: Long): Int
}
