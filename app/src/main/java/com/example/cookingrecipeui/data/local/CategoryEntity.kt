package com.example.cookingrecipeui.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.cookingrecipeui.CategoryVisualMeta
import com.google.gson.Gson

/**
 * Room SQLite entity backing the `categories` table (v2).
 * Migrates structured category ordering, hidden flags, global flags, and AI logo metadata
 * out of SharedPreferences JSON into normalized SQLite rows.
 */
@Entity(
    tableName = "categories",
    indices = [
        Index(value = ["sortOrder"]),
        Index(value = ["isGlobal"]),
        Index(value = ["isHidden"]),
        Index(value = ["syncStatus"]),
        Index(value = ["isDeleted"])
    ]
)
data class CategoryEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val sortOrder: Int = 0,
    val isGlobal: Boolean = false,
    val isHidden: Boolean = false,
    val iconMetaJson: String = "",
    val syncStatus: String = SyncStatus.SYNCED,
    val updatedAt: Long = 0L,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null
) {
    fun toVisualMetaOrNull(): CategoryVisualMeta? {
        if (iconMetaJson.isBlank()) return null
        return try {
            categoryGson.fromJson(iconMetaJson, CategoryVisualMeta::class.java)
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private val categoryGson = Gson()

        fun normalizeId(name: String): String = name.trim().lowercase()

        fun encodeMeta(meta: CategoryVisualMeta?): String {
            if (meta == null) return ""
            return try {
                categoryGson.toJson(meta)
            } catch (_: Throwable) {
                ""
            }
        }
    }
}
