package com.example.cookingrecipeui

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat

class MealReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED) {
            val now = System.currentTimeMillis()
            MealScheduleRepository.getScheduledMeals(context).forEach { meal ->
                if (meal.scheduledTimeMillis > now) {
                    scheduleMealAlarms(context, meal)
                }
            }
            MealScheduleCheckJobService.schedulePeriodicJob(context)
            return
        }

        val mealId = intent.getStringExtra(EXTRA_MEAL_ID)
        val recipeId = intent.getStringExtra(EXTRA_RECIPE_ID) ?: "default_1"
        val recipeTitle = intent.getStringExtra(EXTRA_RECIPE_TITLE) ?: "Scheduled Dish"

        val storedMeal = MealScheduleRepository.getScheduledMealById(context, mealId)
        val recipe = RecipeRepository.getRecipeById(context, recipeId)
        val meal = storedMeal ?: ScheduledMeal(
            id = mealId ?: "demo_$recipeId",
            recipeId = recipeId,
            recipeTitle = recipe?.title ?: recipeTitle,
            scheduledTimeMillis = System.currentTimeMillis(),
            remindOneDayEarly = true,
            ingredients = recipe?.ingredients ?: listOf("Fresh ingredients", "Seasoning & herbs"),
            imageUri = recipe?.imageUri,
            drawableResId = recipe?.drawableResId ?: R.drawable.photo_salmon
        )

        when (action) {
            ACTION_PREP_REMINDER -> {
                MealNotificationHelper.showPrepReminderNotification(context, meal)
            }
            ACTION_COOK_TIME -> {
                MealNotificationHelper.showCookTimeNotification(context, meal)
            }
            ACTION_DEMO_BOTH -> {
                val now = System.currentTimeMillis()
                if (now - lastDemoFiredAtMillis < 2_500L) return
                lastDemoFiredAtMillis = now

                MealNotificationHelper.showPrepReminderNotification(context, meal)
                MealNotificationHelper.showCookTimeNotification(context, meal)
                Toast.makeText(
                    context,
                    "🔔 Reminder Fired: \"${meal.recipeTitle}\" (Check top notification shade!)",
                    Toast.LENGTH_LONG
                ).show()
            }
            ACTION_SNOOZE_1HR -> {
                val notificationId = (meal.id.hashCode() and 0x7FFFFFFF) xor 0x2222
                NotificationManagerCompat.from(context).cancel(notificationId)

                val snoozedTime = System.currentTimeMillis() + 60L * 60L * 1000L
                val updatedMeal = meal.copy(scheduledTimeMillis = snoozedTime)
                if (storedMeal != null) {
                    MealScheduleRepository.addOrUpdateScheduledMeal(context, updatedMeal)
                }
                scheduleCookTimeAlarm(context, updatedMeal, snoozedTime)
                Toast.makeText(
                    context,
                    "Snoozed \"${meal.recipeTitle}\" reminder for 1 hour ⏰",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    companion object {
        const val ACTION_PREP_REMINDER = "com.example.cookingrecipeui.ACTION_PREP_REMINDER"
        const val ACTION_COOK_TIME = "com.example.cookingrecipeui.ACTION_COOK_TIME"
        const val ACTION_SNOOZE_1HR = "com.example.cookingrecipeui.ACTION_SNOOZE_1HR"
        const val ACTION_DEMO_BOTH = "com.example.cookingrecipeui.ACTION_DEMO_BOTH"

        const val EXTRA_MEAL_ID = "EXTRA_MEAL_ID"
        const val EXTRA_RECIPE_ID = "EXTRA_RECIPE_ID"
        const val EXTRA_RECIPE_TITLE = "EXTRA_RECIPE_TITLE"

        private const val ONE_DAY_MILLIS = 24L * 60L * 60L * 1000L
        @Volatile
        private var lastDemoFiredAtMillis: Long = 0L

        fun scheduleMealAlarms(context: Context, meal: ScheduledMeal) {
            val now = System.currentTimeMillis()
            if (meal.remindOneDayEarly) {
                val prepTriggerAt = meal.scheduledTimeMillis - ONE_DAY_MILLIS
                if (prepTriggerAt > now) {
                    schedulePrepAlarm(context, meal, prepTriggerAt)
                }
            }
            if (meal.scheduledTimeMillis > now) {
                scheduleCookTimeAlarm(context, meal, meal.scheduledTimeMillis)
            }
        }

        fun schedulePrepAlarm(context: Context, meal: ScheduledMeal, triggerAtMillis: Long) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pendingIntent = buildAlarmPendingIntent(context, meal, ACTION_PREP_REMINDER, 0x1010)
            setExactOrBestAlarm(alarmManager, triggerAtMillis, pendingIntent)
        }

        fun scheduleCookTimeAlarm(context: Context, meal: ScheduledMeal, triggerAtMillis: Long) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pendingIntent = buildAlarmPendingIntent(context, meal, ACTION_COOK_TIME, 0x2020)
            setExactOrBestAlarm(alarmManager, triggerAtMillis, pendingIntent)
        }

        /**
         * Schedules the 5-second live demo reminder via BOTH AlarmManager (exact alarm)
         * and a 5,000ms main-looper backup broadcast so it never gets throttled by Android's
         * 5-minute inexact alarm batching window during a live presentation.
         */
        fun scheduleDemoReminderIn5Seconds(context: Context, meal: ScheduledMeal) {
            val appContext = context.applicationContext
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val triggerAt = System.currentTimeMillis() + 5_000L
            val pendingIntent = buildAlarmPendingIntent(appContext, meal, ACTION_DEMO_BOTH, 0x3030)
            setExactOrBestAlarm(alarmManager, triggerAt, pendingIntent)

            Handler(Looper.getMainLooper()).postDelayed({
                val demoIntent = Intent(appContext, MealReminderReceiver::class.java).apply {
                    action = ACTION_DEMO_BOTH
                    putExtra(EXTRA_MEAL_ID, meal.id)
                    putExtra(EXTRA_RECIPE_ID, meal.recipeId)
                    putExtra(EXTRA_RECIPE_TITLE, meal.recipeTitle)
                }
                appContext.sendBroadcast(demoIntent)
            }, 5_000L)
        }

        fun cancelMealAlarms(context: Context, meal: ScheduledMeal) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val prepPi = buildAlarmPendingIntent(context, meal, ACTION_PREP_REMINDER, 0x1010)
            val cookPi = buildAlarmPendingIntent(context, meal, ACTION_COOK_TIME, 0x2020)
            alarmManager.cancel(prepPi)
            alarmManager.cancel(cookPi)
        }

        private fun buildAlarmPendingIntent(
            context: Context,
            meal: ScheduledMeal,
            action: String,
            salt: Int
        ): PendingIntent {
            val intent = Intent(context, MealReminderReceiver::class.java).apply {
                this.action = action
                putExtra(EXTRA_MEAL_ID, meal.id)
                putExtra(EXTRA_RECIPE_ID, meal.recipeId)
                putExtra(EXTRA_RECIPE_TITLE, meal.recipeTitle)
            }
            val requestCode = (meal.id.hashCode() and 0x7FFFFFFF) xor salt
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun setExactOrBestAlarm(
            alarmManager: AlarmManager,
            triggerAtMillis: Long,
            pendingIntent: PendingIntent
        ) {
            try {
                val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    alarmManager.canScheduleExactAlarms()
                } else {
                    true
                }
                if (canExact) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAtMillis,
                        pendingIntent
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAtMillis,
                        pendingIntent
                    )
                }
            } catch (_: SecurityException) {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        }
    }
}
