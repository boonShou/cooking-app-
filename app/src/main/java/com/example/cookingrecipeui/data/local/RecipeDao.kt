package com.example.cookingrecipeui.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for local SQLite CRUD, search, filtering, soft-delete Trash,
 * and offline-first sync operations on the `recipes` table.
 */
@Dao
interface RecipeDao {

    @Query("SELECT * FROM recipes WHERE isDeleted = 0 ORDER BY displayOrder ASC")
    fun getAllRecipesSync(): List<RecipeEntity>

    @Query("SELECT * FROM recipes WHERE isDeleted = 0 ORDER BY displayOrder ASC")
    fun observeAllRecipes(): Flow<List<RecipeEntity>>

    @Query("SELECT * FROM recipes ORDER BY displayOrder ASC")
    fun getAllRecipesIncludingDeletedSync(): List<RecipeEntity>

    @Query("SELECT * FROM recipes WHERE isDeleted = 0 AND isSaved = 1 ORDER BY displayOrder ASC")
    fun getSavedRecipesSync(): List<RecipeEntity>

    @Query("SELECT * FROM recipes WHERE isDeleted = 0 AND LOWER(category) = LOWER(:category) ORDER BY displayOrder ASC")
    fun getRecipesByCategorySync(category: String): List<RecipeEntity>

    @Query(
        """
        SELECT * FROM recipes
        WHERE isDeleted = 0
          AND (
              title LIKE '%' || :query || '%'
              OR ingredients LIKE '%' || :query || '%'
              OR category LIKE '%' || :query || '%'
              OR country LIKE '%' || :query || '%'
          )
        ORDER BY displayOrder ASC
        """
    )
    fun searchRecipesSync(query: String): List<RecipeEntity>

    @Query("SELECT * FROM recipes WHERE id = :id AND isDeleted = 0 LIMIT 1")
    fun getRecipeByIdSync(id: String): RecipeEntity?

    @Query("SELECT * FROM recipes WHERE id = :id LIMIT 1")
    fun getRecipeByIdIncludingDeletedSync(id: String): RecipeEntity?

    @Query("SELECT COUNT(*) FROM recipes WHERE isDeleted = 0")
    fun countRecipesSync(): Int

    @Query("SELECT COUNT(*) FROM recipes")
    fun countAllRecipesIncludingDeletedSync(): Int

    @Query("SELECT MIN(displayOrder) FROM recipes WHERE isDeleted = 0")
    fun getMinDisplayOrderSync(): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertRecipeSync(recipe: RecipeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertRecipesSync(recipes: List<RecipeEntity>)

    @Update
    fun updateRecipeSync(recipe: RecipeEntity)

    @Delete
    fun deleteRecipeEntitySync(recipe: RecipeEntity)

    @Query("DELETE FROM recipes WHERE id = :id")
    fun deleteRecipeByIdSync(id: String): Int

    @Query("UPDATE recipes SET isSaved = :isSaved WHERE id = :id")
    fun setSavedStatusSync(id: String, isSaved: Boolean): Int

    @Query("UPDATE recipes SET isSaved = :isSaved, updatedAt = :updatedAt, syncStatus = :syncStatus WHERE id = :id")
    fun setSavedStatusWithSync(
        id: String,
        isSaved: Boolean,
        updatedAt: Long,
        syncStatus: String = SyncStatus.PENDING_UPLOAD
    ): Int

    @Query("UPDATE recipes SET category = :newCategory WHERE LOWER(category) = LOWER(:oldCategory)")
    fun reassignCategorySync(oldCategory: String, newCategory: String): Int

    @Query(
        """
        UPDATE recipes
        SET category = :newCategory, updatedAt = :updatedAt, syncStatus = :syncStatus
        WHERE isDeleted = 0 AND LOWER(category) = LOWER(:oldCategory)
        """
    )
    fun reassignCategoryWithSync(
        oldCategory: String,
        newCategory: String,
        updatedAt: Long,
        syncStatus: String = SyncStatus.PENDING_UPLOAD
    ): Int

    // Soft Delete & Recently Deleted (Trash) queries
    @Query(
        """
        UPDATE recipes
        SET isDeleted = 1, deletedAt = :deletedAt, updatedAt = :updatedAt, syncStatus = :syncStatus
        WHERE id = :id
        """
    )
    fun softDeleteRecipeSync(
        id: String,
        deletedAt: Long,
        updatedAt: Long,
        syncStatus: String = SyncStatus.PENDING_UPLOAD
    ): Int

    @Query(
        """
        UPDATE recipes
        SET isDeleted = 0, deletedAt = NULL, updatedAt = :updatedAt, syncStatus = :syncStatus
        WHERE id = :id
        """
    )
    fun restoreRecipeSync(
        id: String,
        updatedAt: Long,
        syncStatus: String = SyncStatus.PENDING_UPLOAD
    ): Int

    @Query("SELECT * FROM recipes WHERE isDeleted = 1 ORDER BY deletedAt DESC, updatedAt DESC")
    fun getDeletedRecipesSync(): List<RecipeEntity>

    @Query("DELETE FROM recipes WHERE isDeleted = 1 AND deletedAt IS NOT NULL AND deletedAt < :cutoffMillis")
    fun purgeExpiredDeletedRecipesSync(cutoffMillis: Long): Int

    // Offline-First Sync queries
    @Query("SELECT * FROM recipes WHERE syncStatus != 'SYNCED' ORDER BY updatedAt ASC")
    fun getPendingSyncRecipesSync(): List<RecipeEntity>

    @Query("UPDATE recipes SET syncStatus = 'SYNCED', updatedAt = :updatedAt WHERE id = :id")
    fun markRecipeSyncedSync(id: String, updatedAt: Long): Int

    @Query("DELETE FROM recipes")
    fun deleteAllRecipesSync()

    @Transaction
    fun replaceAllRecipesSync(recipes: List<RecipeEntity>) {
        deleteAllRecipesSync()
        if (recipes.isNotEmpty()) {
            upsertRecipesSync(recipes)
        }
    }

    // Coroutine suspend helpers for asynchronous callers
    @Query("SELECT * FROM recipes WHERE isDeleted = 0 ORDER BY displayOrder ASC")
    suspend fun getAllRecipes(): List<RecipeEntity>

    @Query(
        """
        SELECT * FROM recipes
        WHERE isDeleted = 0
          AND (
              title LIKE '%' || :query || '%'
              OR ingredients LIKE '%' || :query || '%'
              OR category LIKE '%' || :query || '%'
          )
        ORDER BY displayOrder ASC
        """
    )
    suspend fun searchRecipes(query: String): List<RecipeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecipe(recipe: RecipeEntity)

    @Query("DELETE FROM recipes WHERE id = :id")
    suspend fun deleteRecipeById(id: String): Int
}
