package com.example.cookingrecipeui.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.cookingrecipeui.Recipe

/**
 * Room SQLite entity backing the `recipes` table (v2).
 * Preserves every field of [Recipe] plus [displayOrder] and offline-first sync & soft-delete metadata.
 */
@Entity(
    tableName = "recipes",
    indices = [
        Index(value = ["category"]),
        Index(value = ["isSaved"]),
        Index(value = ["syncStatus"]),
        Index(value = ["isDeleted"])
    ]
)
data class RecipeEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val category: String,
    val prepTime: String,
    val calories: String,
    val rating: String = "4.8",
    val chefName: String = "Guest Chef",
    val description: String,
    val ingredients: List<String>,
    val steps: List<String>,
    val imageUri: String? = null,
    val drawableResId: Int? = null,
    val isSaved: Boolean = false,
    val country: String = "🌍 International",
    val authorUid: String = "",
    val authorRole: String = "",
    val authorAvatarBase64: String = "",
    val photoBase64: String = "",
    val likesCount: Int = 0,
    val librarySource: String = "",
    val isFeatured: Boolean = false,
    val displayOrder: Long = 0L,
    val syncStatus: String = SyncStatus.SYNCED,
    val updatedAt: Long = 0L,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null
) {
    fun toRecipe(): Recipe = Recipe(
        id = id,
        title = title,
        category = category,
        prepTime = prepTime,
        calories = calories,
        rating = rating,
        chefName = chefName,
        description = description,
        ingredients = ingredients,
        steps = steps,
        imageUri = imageUri,
        drawableResId = drawableResId,
        isSaved = isSaved,
        country = country.ifBlank { "🌍 International" },
        authorUid = authorUid,
        authorRole = authorRole,
        authorAvatarBase64 = authorAvatarBase64,
        photoBase64 = photoBase64,
        likesCount = likesCount,
        librarySource = librarySource,
        isFeatured = isFeatured
    )
}

fun Recipe.toEntity(
    displayOrder: Long = 0L,
    syncStatus: String = SyncStatus.SYNCED,
    updatedAt: Long = 0L,
    isDeleted: Boolean = false,
    deletedAt: Long? = null
): RecipeEntity = RecipeEntity(
    id = id,
    title = title,
    category = category,
    prepTime = prepTime,
    calories = calories,
    rating = rating,
    chefName = chefName,
    description = description,
    ingredients = ingredients,
    steps = steps,
    imageUri = imageUri,
    drawableResId = drawableResId,
    isSaved = isSaved,
    country = country.ifBlank { "🌍 International" },
    authorUid = authorUid,
    authorRole = authorRole,
    authorAvatarBase64 = authorAvatarBase64,
    photoBase64 = photoBase64,
    likesCount = likesCount,
    librarySource = librarySource,
    isFeatured = isFeatured,
    displayOrder = displayOrder,
    syncStatus = syncStatus,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
    deletedAt = deletedAt
)
