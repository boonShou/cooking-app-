package com.example.cookingrecipeui.data.local

import androidx.room.TypeConverter
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Room TypeConverters for serializing complex list fields (ingredients, steps)
 * into SQLite TEXT columns using Gson.
 */
class RoomConverters {
    private val gson = Gson()
    private val stringListType = object : TypeToken<List<String>>() {}.type

    @TypeConverter
    fun fromStringList(value: List<String>?): String {
        return gson.toJson(value ?: emptyList<String>())
    }

    @TypeConverter
    fun toStringList(value: String?): List<String> {
        if (value.isNullOrBlank()) return emptyList()
        return try {
            gson.fromJson<List<String>>(value, stringListType) ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }
}
