package com.example.cookingrecipeui

import android.content.Context
import com.example.cookingrecipeui.data.local.AppDatabase
import com.example.cookingrecipeui.data.local.ScheduledMealDao
import com.example.cookingrecipeui.data.local.SyncStatus
import com.example.cookingrecipeui.data.local.toEntity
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
    private const val KEY_MEALS_MIGRATED_TO_ROOM = "scheduled_meals_migrated_to_room_v1"
    private val gson = Gson()

    private fun mealDao(context: Context): ScheduledMealDao {
        return AppDatabase.getInstance(context).scheduledMealDao()
    }

    /**
     * One-time automatic migration from legacy SharedPreferences JSON (`scheduled_meals_json`)
     * into the Jetpack Room SQLite `scheduled_meals` table.
     */
    @Synchronized
    fun ensureMealsMigrated(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_MEALS_MIGRATED_TO_ROOM, false)) return

        val legacyJson = prefs.getString(KEY_SCHEDULED_MEALS, null)
        if (!legacyJson.isNullOrBlank()) {
            try {
                val type = object : TypeToken<List<ScheduledMeal>>() {}.type
                val legacyList: List<ScheduledMeal>? = gson.fromJson(legacyJson, type)
                if (!legacyList.isNullOrEmpty()) {
                    val now = System.currentTimeMillis()
                    mealDao(context).upsertScheduledMealsSync(
                        legacyList.map { it.toEntity(syncStatus = SyncStatus.PENDING_UPLOAD, updatedAt = now) }
                    )
                }
            } catch (_: Throwable) {
                // Ignore malformed legacy payload and proceed with clean Room table
            }
        }
        prefs.edit()
            .putBoolean(KEY_MEALS_MIGRATED_TO_ROOM, true)
            .remove(KEY_SCHEDULED_MEALS)
            .apply()
    }

    fun getScheduledMeals(context: Context): MutableList<ScheduledMeal> {
        ensureMealsMigrated(context)
        return mealDao(context).getAllScheduledMealsSync()
            .map { it.toScheduledMeal() }
            .toMutableList()
    }

    fun saveScheduledMeals(context: Context, meals: List<ScheduledMeal>) {
        ensureMealsMigrated(context)
        val now = System.currentTimeMillis()
        mealDao(context).replaceAllScheduledMealsSync(
            meals.map { it.toEntity(syncStatus = SyncStatus.PENDING_UPLOAD, updatedAt = now) }
        )
    }

    fun applyCloudSchedules(context: Context, meals: List<ScheduledMeal>) {
        val now = System.currentTimeMillis()
        mealDao(context).replaceAllScheduledMealsSync(
            meals.map { it.toEntity(syncStatus = SyncStatus.SYNCED, updatedAt = now) }
        )
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_MEALS_MIGRATED_TO_ROOM, true)
            .remove(KEY_SCHEDULED_MEALS)
            .apply()
        MealNotificationHelper.rearmUpcomingMealAlarms(context, meals)
    }

    fun clearAllLocalForLogout(context: Context) {
        mealDao(context).deleteAllScheduledMealsSync()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_MEALS_MIGRATED_TO_ROOM, true)
            .remove(KEY_SCHEDULED_MEALS)
            .apply()
    }

    fun addOrUpdateScheduledMeal(context: Context, meal: ScheduledMeal) {
        ensureMealsMigrated(context)
        val now = System.currentTimeMillis()
        mealDao(context).upsertScheduledMealSync(
            meal.toEntity(
                syncStatus = SyncStatus.PENDING_UPLOAD,
                updatedAt = now,
                isDeleted = false,
                deletedAt = null
            )
        )
        FirebaseCloudSyncManager.pushMealScheduleAsync(meal)
    }

    fun removeScheduledMeal(context: Context, mealId: String) {
        ensureMealsMigrated(context)
        val dao = mealDao(context)
        val existing = dao.getScheduledMealByIdSync(mealId)?.toScheduledMeal()
        val now = System.currentTimeMillis()
        dao.softDeleteScheduledMealSync(
            id = mealId,
            deletedAt = now,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING_DELETE
        )
        if (existing != null) {
            MealReminderReceiver.cancelMealAlarms(context, existing)
        }
        FirebaseCloudSyncManager.deleteMealScheduleAsync(mealId)
    }

    fun getScheduledMealById(context: Context, mealId: String?): ScheduledMeal? {
        if (mealId.isNullOrBlank()) return null
        ensureMealsMigrated(context)
        return mealDao(context).getScheduledMealByIdSync(mealId)?.toScheduledMeal()
    }

    fun getMealsWithinNext24Hours(context: Context, nowMillis: Long = System.currentTimeMillis()): List<ScheduledMeal> {
        ensureMealsMigrated(context)
        val windowEnd = nowMillis + 24L * 60L * 60L * 1000L
        return mealDao(context).getMealsInWindowSync(nowMillis, windowEnd)
            .map { it.toScheduledMeal() }
    }
}
