package com.example.cookingrecipeui

import android.app.Application

/**
 * Application entry point ensuring the user's saved Light/Dark theme and
 * per-app language preference are applied consistently on every process launch
 * across all roles (User, Chef, Admin) and all Activities.
 */
class CookingRecipeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        UserPreferencesManager.applySavedThemeAndLanguage(this)
        AppAnalyticsHelper.init(this)
    }
}
