package com.example.cookingrecipeui.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for local SQLite CRUD and sync operations on the `cooking_mistakes` table.
 */
@Dao
interface CookingMistakeDao {

    @Query("SELECT * FROM cooking_mistakes WHERE isDeleted = 0 ORDER BY lastUpdatedMs DESC")
    fun getAllMistakesSync(): List<CookingMistakeEntity>

    @Query("SELECT * FROM cooking_mistakes WHERE isDeleted = 0 ORDER BY lastUpdatedMs DESC")
    fun observeAllMistakes(): Flow<List<CookingMistakeEntity>>

    @Query("SELECT * FROM cooking_mistakes ORDER BY lastUpdatedMs DESC")
    fun getAllMistakesIncludingDeletedSync(): List<CookingMistakeEntity>

    @Query("SELECT * FROM cooking_mistakes WHERE id = :id LIMIT 1")
    fun getMistakeByIdSync(id: String): CookingMistakeEntity?

    @Query("SELECT COUNT(*) FROM cooking_mistakes WHERE isDeleted = 0")
    fun countMistakesSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertMistakeSync(mistake: CookingMistakeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertMistakesSync(mistakes: List<CookingMistakeEntity>)

    @Query(
        """
        UPDATE cooking_mistakes
        SET isDeleted = 1, deletedAt = :deletedAt, lastUpdatedMs = :updatedAt, syncStatus = :syncStatus
        WHERE id = :id
        """
    )
    fun softDeleteMistakeSync(
        id: String,
        deletedAt: Long,
        updatedAt: Long,
        syncStatus: String = SyncStatus.PENDING_DELETE
    ): Int

    @Query("DELETE FROM cooking_mistakes")
    fun deleteAllMistakesSync()

    @Transaction
    fun replaceAllMistakesSync(mistakes: List<CookingMistakeEntity>) {
        deleteAllMistakesSync()
        if (mistakes.isNotEmpty()) {
            upsertMistakesSync(mistakes)
        }
    }

    @Query("SELECT * FROM cooking_mistakes WHERE syncStatus != 'SYNCED' ORDER BY lastUpdatedMs ASC")
    fun getPendingSyncMistakesSync(): List<CookingMistakeEntity>

    @Query("UPDATE cooking_mistakes SET syncStatus = 'SYNCED', lastUpdatedMs = :updatedAt WHERE id = :id")
    fun markMistakeSyncedSync(id: String, updatedAt: Long): Int
}
