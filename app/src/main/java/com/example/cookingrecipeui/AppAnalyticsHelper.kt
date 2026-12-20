package com.example.cookingrecipeui

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * Lightweight, crash-safe Firebase Analytics helper.
 * Ensures Firebase Console Analytics (Active Users, Retention, Events, DebugView)
 * receives real usage signals while never crashing on emulators without Play Services
 * or during JVM unit tests.
 */
object AppAnalyticsHelper {
    private const val TAG = "AppAnalytics"

    fun init(context: Context) {
        try {
            val analytics = FirebaseAnalytics.getInstance(context.applicationContext)
            analytics.setAnalyticsCollectionEnabled(true)
            analytics.logEvent(FirebaseAnalytics.Event.APP_OPEN, null)
        } catch (t: Throwable) {
            Log.w(TAG, "Firebase Analytics init skipped: ${t.message}")
        }
    }

    fun logLoginSuccess(context: Context, method: String, role: String) {
        logEvent(
            context = context,
            eventName = FirebaseAnalytics.Event.LOGIN,
            params = mapOf(
                FirebaseAnalytics.Param.METHOD to method.take(40),
                "user_role" to role.take(24)
            )
        )
    }

    fun logBackupAction(context: Context, action: String, recipesCount: Int, mealsCount: Int) {
        logEvent(
            context = context,
            eventName = "local_backup_$action",
            params = mapOf(
                "recipes_count" to recipesCount.toLong(),
                "meals_count" to mealsCount.toLong()
            )
        )
    }

    fun logTrashAction(context: Context, action: String) {
        logEvent(
            context = context,
            eventName = "recipe_trash_$action",
            params = emptyMap()
        )
    }

    fun logEvent(context: Context, eventName: String, params: Map<String, Any>) {
        try {
            val analytics = FirebaseAnalytics.getInstance(context.applicationContext)
            val bundle = if (params.isEmpty()) {
                null
            } else {
                Bundle().apply {
                    params.forEach { (key, value) ->
                        val safeKey = key.take(40)
                        when (value) {
                            is String -> putString(safeKey, value.take(100))
                            is Long -> putLong(safeKey, value)
                            is Int -> putLong(safeKey, value.toLong())
                            is Double -> putDouble(safeKey, value)
                            is Boolean -> putString(safeKey, value.toString())
                            else -> putString(safeKey, value.toString().take(100))
                        }
                    }
                }
            }
            analytics.logEvent(eventName.take(40), bundle)
        } catch (t: Throwable) {
            Log.w(TAG, "logEvent($eventName) skipped: ${t.message}")
        }
    }
}
