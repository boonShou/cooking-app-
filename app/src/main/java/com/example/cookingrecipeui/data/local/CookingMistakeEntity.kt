package com.example.cookingrecipeui.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.cookingrecipeui.CookingMistakeRecord

/**
 * Room SQLite entity backing the `cooking_mistakes` table (v2).
 * Migrates AI Cooking Coach self-learning mistake memory out of SharedPreferences JSON.
 */
@Entity(
    tableName = "cooking_mistakes",
    indices = [
        Index(value = ["recipeId"]),
        Index(value = ["issueType"]),
        Index(value = ["lastUpdatedMs"]),
        Index(value = ["syncStatus"]),
        Index(value = ["isDeleted"])
    ]
)
data class CookingMistakeEntity(
    @PrimaryKey
    val id: String,
    val issueType: String,
    val displayLabel: String,
    val recipeId: String,
    val recipeTitle: String,
    val stepIndex: Int,
    val detail: String = "",
    val preventionTip: String,
    val count: Int = 1,
    val lastUpdatedMs: Long = 0L,
    val syncStatus: String = SyncStatus.SYNCED,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null
) {
    fun toCookingMistakeRecord(): CookingMistakeRecord = CookingMistakeRecord(
        issueType = issueType,
        displayLabel = displayLabel,
        recipeId = recipeId,
        recipeTitle = recipeTitle,
        stepIndex = stepIndex,
        detail = detail,
        preventionTip = preventionTip,
        count = count,
        lastUpdatedMs = lastUpdatedMs
    )

    companion object {
        fun buildStableId(issueType: String, recipeId: String, stepIndex: Int): String {
            val cleanIssue = issueType.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "_")
            val cleanRecipe = recipeId.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "_")
            return "${cleanIssue}_${cleanRecipe}_s${stepIndex}"
        }
    }
}

fun CookingMistakeRecord.toEntity(
    id: String = CookingMistakeEntity.buildStableId(issueType, recipeId, stepIndex),
    syncStatus: String = SyncStatus.SYNCED,
    isDeleted: Boolean = false,
    deletedAt: Long? = null
): CookingMistakeEntity = CookingMistakeEntity(
    id = id,
    issueType = issueType,
    displayLabel = displayLabel,
    recipeId = recipeId,
    recipeTitle = recipeTitle,
    stepIndex = stepIndex,
    detail = detail,
    preventionTip = preventionTip,
    count = count,
    lastUpdatedMs = lastUpdatedMs,
    syncStatus = syncStatus,
    isDeleted = isDeleted,
    deletedAt = deletedAt
)
