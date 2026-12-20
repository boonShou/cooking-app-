package com.example.cookingrecipeui

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MealNotificationHelper {

    const val CHANNEL_MEAL_REMINDERS = "meal_reminders_high_v2"
    const val CHANNEL_PREP_UPDATES = "prep_updates_high_v2"

    /**
     * Re-registers all upcoming local AlarmManager meal reminders after restoring
     * `scheduled_meals` from cloud sync or an offline JSON backup on a new device.
     */
    fun rearmUpcomingMealAlarms(
        context: Context,
        meals: List<ScheduledMeal>,
        nowMillis: Long = System.currentTimeMillis()
    ): Int {
        var armed = 0
        meals.forEach { meal ->
            if (meal.scheduledTimeMillis > nowMillis) {
                try {
                    MealReminderReceiver.scheduleMealAlarms(context.applicationContext, meal)
                    armed++
                } catch (_: Throwable) {
                    // Best-effort alarm registration
                }
            }
        }
        return armed
    }

    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val mealChannel = NotificationChannel(
                CHANNEL_MEAL_REMINDERS,
                context.getString(R.string.channel_meal_reminders_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_meal_reminders_desc)
                enableVibration(true)
            }

            val prepChannel = NotificationChannel(
                CHANNEL_PREP_UPDATES,
                context.getString(R.string.channel_prep_updates_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_prep_updates_desc)
                enableVibration(true)
            }

            manager.createNotificationChannel(mealChannel)
            manager.createNotificationChannel(prepChannel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * 1-Day-Early Prep Reminder using NotificationCompat.InboxStyle()
     * Lists the dish's ingredients line-by-line + "COOK NOW" PendingIntent (FLAG_IMMUTABLE).
     */
    fun showPrepReminderNotification(context: Context, meal: ScheduledMeal) {
        createNotificationChannels(context)
        if (!hasNotificationPermission(context)) return

        val cookNowPendingIntent = createCookNowPendingIntent(context, meal)
        val openPlannerPendingIntent = createOpenPlannerPendingIntent(context, meal.recipeId)

        val dateStr = SimpleDateFormat("EEE, MMM d 'at' h:mm a", Locale.getDefault())
            .format(Date(meal.scheduledTimeMillis))

        val inboxStyle = NotificationCompat.InboxStyle()
            .setBigContentTitle("🛒 Prep Checklist: ${meal.recipeTitle}")
            .setSummaryText("Scheduled for $dateStr")

        val ingredients = if (meal.ingredients.isNotEmpty()) {
            meal.ingredients
        } else {
            RecipeRepository.getRecipeById(context, meal.recipeId)?.ingredients.orEmpty()
        }

        ingredients.take(6).forEach { item ->
            inboxStyle.addLine("• $item")
        }
        if (ingredients.size > 6) {
            inboxStyle.addLine("+ ${ingredients.size - 6} more ingredients...")
        }

        val notificationId = (meal.id.hashCode() and 0x7FFFFFFF) xor 0x1111
        val notification = NotificationCompat.Builder(context, CHANNEL_PREP_UPDATES)
            .setSmallIcon(R.drawable.ic_calendar)
            .setColor(ContextCompat.getColor(context, R.color.primary_color))
            .setContentTitle("🛒 Prep Tomorrow: ${meal.recipeTitle}")
            .setContentText("Check your ${ingredients.size} ingredients for $dateStr")
            .setStyle(inboxStyle)
            .setContentIntent(openPlannerPendingIntent)
            .addAction(
                R.drawable.ic_sparkle,
                context.getString(R.string.notif_action_cook_now),
                cookNowPendingIntent
            )
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
        }
    }

    /**
     * Cooking-Time Alert using NotificationCompat.BigPictureStyle()
     * Displays the scheduled dish bitmap + two interactive PendingIntent action buttons:
     * "COOK NOW" (opens RecipeDetailActivity with RECIPE_ID) and "SNOOZE 1 HR".
     */
    fun showCookTimeNotification(context: Context, meal: ScheduledMeal) {
        createNotificationChannels(context)
        if (!hasNotificationPermission(context)) return

        val cookNowPendingIntent = createCookNowPendingIntent(context, meal)
        val snoozePendingIntent = createSnoozePendingIntent(context, meal)
        val dishBitmap = loadMealBitmap(context, meal)

        val builder = NotificationCompat.Builder(context, CHANNEL_MEAL_REMINDERS)
            .setSmallIcon(R.drawable.ic_bell)
            .setColor(ContextCompat.getColor(context, R.color.primary_color))
            .setContentTitle("🍳 Time to Cook: ${meal.recipeTitle}")
            .setContentText("Your kitchen schedule is ready! Tap Cook Now to view steps.")
            .setContentIntent(cookNowPendingIntent)
            .addAction(
                R.drawable.ic_play,
                context.getString(R.string.notif_action_cook_now),
                cookNowPendingIntent
            )
            .addAction(
                R.drawable.ic_timer,
                context.getString(R.string.notif_action_snooze_1hr),
                snoozePendingIntent
            )
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)

        if (dishBitmap != null) {
            builder.setLargeIcon(dishBitmap)
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(dishBitmap)
                    .bigLargeIcon(null as Bitmap?)
                    .setBigContentTitle("🍳 Time to Cook: ${meal.recipeTitle}")
                    .setSummaryText("Tap COOK NOW for ingredients & step-by-step guide")
            )
        }

        val notificationId = (meal.id.hashCode() and 0x7FFFFFFF) xor 0x2222
        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
        }
    }

    /**
     * Background JobScheduler summary notification for meals scheduled within the next 24 hours.
     */
    fun showUpcomingMealsSummaryNotification(context: Context, upcomingMeals: List<ScheduledMeal>) {
        if (upcomingMeals.isEmpty()) return
        createNotificationChannels(context)
        if (!hasNotificationPermission(context)) return

        val firstMeal = upcomingMeals.first()
        val openPlannerIntent = createOpenPlannerPendingIntent(context, firstMeal.recipeId)
        val cookNowIntent = createCookNowPendingIntent(context, firstMeal)

        val inboxStyle = NotificationCompat.InboxStyle()
            .setBigContentTitle("📅 ${upcomingMeals.size} Upcoming Cooking Schedule(s)")
            .setSummaryText("Next 24 Hours • Kitchen Meal Planner")

        val timeFmt = SimpleDateFormat("EEE h:mm a", Locale.getDefault())
        upcomingMeals.take(5).forEach { meal ->
            inboxStyle.addLine("• ${meal.recipeTitle} (${timeFmt.format(Date(meal.scheduledTimeMillis))})")
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_PREP_UPDATES)
            .setSmallIcon(R.drawable.ic_calendar)
            .setColor(ContextCompat.getColor(context, R.color.primary_color))
            .setContentTitle("Upcoming Today: ${firstMeal.recipeTitle}")
            .setContentText("You have ${upcomingMeals.size} scheduled meal(s) within 24 hours.")
            .setStyle(inboxStyle)
            .setContentIntent(openPlannerIntent)
            .addAction(
                R.drawable.ic_play,
                context.getString(R.string.notif_action_cook_now),
                cookNowIntent
            )
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(8080, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun createCookNowPendingIntent(context: Context, meal: ScheduledMeal): PendingIntent {
        val intent = Intent(context, RecipeDetailActivity::class.java).apply {
            putExtra("RECIPE_ID", meal.recipeId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val reqCode = (meal.id.hashCode() and 0x7FFFFFFF) xor 0x3333
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createOpenPlannerPendingIntent(context: Context, recipeId: String): PendingIntent {
        val intent = Intent(context, MealPlannerActivity::class.java).apply {
            putExtra("RECIPE_ID", recipeId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val reqCode = (recipeId.hashCode() and 0x7FFFFFFF) xor 0x4444
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createSnoozePendingIntent(context: Context, meal: ScheduledMeal): PendingIntent {
        val snoozeIntent = Intent(context, MealReminderReceiver::class.java).apply {
            action = MealReminderReceiver.ACTION_SNOOZE_1HR
            putExtra(MealReminderReceiver.EXTRA_MEAL_ID, meal.id)
            putExtra(MealReminderReceiver.EXTRA_RECIPE_ID, meal.recipeId)
            putExtra(MealReminderReceiver.EXTRA_RECIPE_TITLE, meal.recipeTitle)
        }
        val reqCode = (meal.id.hashCode() and 0x7FFFFFFF) xor 0x5555
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun loadMealBitmap(context: Context, meal: ScheduledMeal): Bitmap? {
        if (!meal.imageUri.isNullOrEmpty()) {
            try {
                context.contentResolver.openInputStream(meal.imageUri.toUri())?.use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { return it }
                }
            } catch (_: Exception) {
            }
        }
        val recipe = RecipeRepository.getRecipeById(context, meal.recipeId)
        val resId = meal.drawableResId
            ?: recipe?.drawableResId
            ?: RecipeRepository.getFallbackDrawable(recipe?.category ?: "Western")

        return try {
            BitmapFactory.decodeResource(context.resources, resId)
                ?: BitmapFactory.decodeResource(context.resources, R.drawable.photo_salmon)
        } catch (_: Exception) {
            null
        }
    }
}
