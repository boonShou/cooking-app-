package com.example.cookingrecipeui.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.cookingrecipeui.ScheduledMeal

/**
 * Room SQLite entity backing the `scheduled_meals` table (v2) for the Meal Planner,
 * with offline-first sync tracking and soft-delete fields.
 */
@Entity(
    tableName = "scheduled_meals",
    indices = [
        Index(value = ["scheduledTimeMillis"]),
        Index(value = ["recipeId"]),
        Index(value = ["syncStatus"]),
        Index(value = ["isDeleted"])
    ]
)
data class ScheduledMealEntity(
    @PrimaryKey
    val id: String,
    val recipeId: String,
    val recipeTitle: String,
    val scheduledTimeMillis: Long,
    val remindOneDayEarly: Boolean,
    val ingredients: List<String>,
    val imageUri: String? = null,
    val drawableResId: Int? = null,
    val syncStatus: String = SyncStatus.SYNCED,
    val updatedAt: Long = 0L,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null
) {
    fun toScheduledMeal(): ScheduledMeal = ScheduledMeal(
        id = id,
        recipeId = recipeId,
        recipeTitle = recipeTitle,
        scheduledTimeMillis = scheduledTimeMillis,
        remindOneDayEarly = remindOneDayEarly,
        ingredients = ingredients,
        imageUri = imageUri,
        drawableResId = drawableResId
    )
}

fun ScheduledMeal.toEntity(
    syncStatus: String = SyncStatus.SYNCED,
    updatedAt: Long = 0L,
    isDeleted: Boolean = false,
    deletedAt: Long? = null
): ScheduledMealEntity = ScheduledMealEntity(
    id = id,
    recipeId = recipeId,
    recipeTitle = recipeTitle,
    scheduledTimeMillis = scheduledTimeMillis,
    remindOneDayEarly = remindOneDayEarly,
    ingredients = ingredients,
    imageUri = imageUri,
    drawableResId = drawableResId,
    syncStatus = syncStatus,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
    deletedAt = deletedAt
)
