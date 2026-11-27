package com.example.cookingrecipeui

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

data class ScheduledMeal(
    val id: String,
    val recipeId: String,
    val recipeTitle: String,
    val scheduledTimeMillis: Long,
    val remindOneDayEarly: Boolean,
    val ingredients: List<String>,
    val imageUri: String? = null,
    val drawableResId: Int? = null
)

object MealScheduleRepository {
    private const val PREFS_NAME = "cooking_app_prefs"
    private const val KEY_SCHEDULED_MEALS = "scheduled_meals_json"
    private val gson = Gson()

    fun getScheduledMeals(context: Context): MutableList<ScheduledMeal> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_SCHEDULED_MEALS, null) ?: return mutableListOf()
        return try {
            val type = object : TypeToken<MutableList<ScheduledMeal>>() {}.type
            val list: MutableList<ScheduledMeal>? = gson.fromJson(json, type)
            (list ?: mutableListOf()).sortedBy { it.scheduledTimeMillis }.toMutableList()
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun saveScheduledMeals(context: Context, meals: List<ScheduledMeal>) {
        val sorted = meals.sortedBy { it.scheduledTimeMillis }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_SCHEDULED_MEALS, gson.toJson(sorted)).apply()
    }

    fun addOrUpdateScheduledMeal(context: Context, meal: ScheduledMeal) {
        val list = getScheduledMeals(context)
        val index = list.indexOfFirst { it.id == meal.id }
        if (index != -1) {
            list[index] = meal
        } else {
            list.add(meal)
        }
        saveScheduledMeals(context, list)
    }

    fun removeScheduledMeal(context: Context, mealId: String) {
        val list = getScheduledMeals(context)
        list.removeAll { it.id == mealId }
        saveScheduledMeals(context, list)
    }

    fun getScheduledMealById(context: Context, mealId: String?): ScheduledMeal? {
        if (mealId == null) return null
        return getScheduledMeals(context).find { it.id == mealId }
    }

    fun getMealsWithinNext24Hours(context: Context, nowMillis: Long = System.currentTimeMillis()): List<ScheduledMeal> {
        val windowEnd = nowMillis + 24L * 60L * 60L * 1000L
        return getScheduledMeals(context).filter { meal ->
            meal.scheduledTimeMillis in nowMillis..windowEnd
        }
    }
}
