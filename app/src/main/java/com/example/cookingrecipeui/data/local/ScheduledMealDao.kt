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
 * Data Access Object for local SQLite CRUD, time-window, soft-delete,
 * and offline-first sync queries on the `scheduled_meals` table.
 */
@Dao
interface ScheduledMealDao {

    @Query("SELECT * FROM scheduled_meals WHERE isDeleted = 0 ORDER BY scheduledTimeMillis ASC")
    fun getAllScheduledMealsSync(): List<ScheduledMealEntity>

    @Query("SELECT * FROM scheduled_meals WHERE isDeleted = 0 ORDER BY scheduledTimeMillis ASC")
    fun observeScheduledMeals(): Flow<List<ScheduledMealEntity>>

    @Query("SELECT * FROM scheduled_meals ORDER BY scheduledTimeMillis ASC")
    fun getAllScheduledMealsIncludingDeletedSync(): List<ScheduledMealEntity>

    @Query("SELECT * FROM scheduled_meals WHERE id = :id AND isDeleted = 0 LIMIT 1")
    fun getScheduledMealByIdSync(id: String): ScheduledMealEntity?

    @Query("SELECT * FROM scheduled_meals WHERE id = :id LIMIT 1")
    fun getScheduledMealByIdIncludingDeletedSync(id: String): ScheduledMealEntity?

    @Query(
        """
        SELECT * FROM scheduled_meals
        WHERE isDeleted = 0
          AND scheduledTimeMillis BETWEEN :startMillis AND :endMillis
        ORDER BY scheduledTimeMillis ASC
        """
    )
    fun getMealsInWindowSync(startMillis: Long, endMillis: Long): List<ScheduledMealEntity>

    @Query("SELECT COUNT(*) FROM scheduled_meals WHERE isDeleted = 0")
    fun countScheduledMealsSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertScheduledMealSync(meal: ScheduledMealEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertScheduledMealsSync(meals: List<ScheduledMealEntity>)

    @Update
    fun updateScheduledMealSync(meal: ScheduledMealEntity)

    @Delete
    fun deleteScheduledMealEntitySync(meal: ScheduledMealEntity)

    @Query("DELETE FROM scheduled_meals WHERE id = :id")
    fun deleteScheduledMealByIdSync(id: String): Int

    @Query(
        """
        UPDATE scheduled_meals
        SET isDeleted = 1, deletedAt = :deletedAt, updatedAt = :updatedAt, syncStatus = :syncStatus
        WHERE id = :id
        """
    )
    fun softDeleteScheduledMealSync(
        id: String,
        deletedAt: Long,
        updatedAt: Long,
        syncStatus: String = SyncStatus.PENDING_DELETE
    ): Int

    @Query("SELECT * FROM scheduled_meals WHERE syncStatus != 'SYNCED' ORDER BY updatedAt ASC")
    fun getPendingSyncScheduledMealsSync(): List<ScheduledMealEntity>

    @Query("UPDATE scheduled_meals SET syncStatus = 'SYNCED', updatedAt = :updatedAt WHERE id = :id")
    fun markScheduledMealSyncedSync(id: String, updatedAt: Long): Int

    @Query("DELETE FROM scheduled_meals")
    fun deleteAllScheduledMealsSync()

    @Transaction
    fun replaceAllScheduledMealsSync(meals: List<ScheduledMealEntity>) {
        deleteAllScheduledMealsSync()
        if (meals.isNotEmpty()) {
            upsertScheduledMealsSync(meals)
        }
    }

    // Coroutine suspend helpers for asynchronous callers
    @Query("SELECT * FROM scheduled_meals WHERE isDeleted = 0 ORDER BY scheduledTimeMillis ASC")
    suspend fun getAllScheduledMeals(): List<ScheduledMealEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScheduledMeal(meal: ScheduledMealEntity)

    @Query("DELETE FROM scheduled_meals WHERE id = :id")
    suspend fun deleteScheduledMealById(id: String): Int
}
