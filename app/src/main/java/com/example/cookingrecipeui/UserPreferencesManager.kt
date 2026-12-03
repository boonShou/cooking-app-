package com.example.cookingrecipeui

import android.content.Context
import android.content.SharedPreferences

/**
 * Week 09 — SharedPreferences Manager (`user_cooking_prefs`)
 *
 * Centralizes all 4 required SharedPreferences operations:
 * 1. Save (`saveUserSession`, `saveLastCategory`, `saveCookingPreferences`)
 * 2. Retrieve (`getChefName`, `isLoggedIn`, `getLastCategory`, `getDietaryMode`, `isVoiceReadAloudEnabled`, `getDefaultReminder`)
 * 3. Update (`updateChefName`, `saveCookingPreferences`, `saveLastCategory`)
 * 4. Clear / Reset (`resetCookingPreferences`, `clearUserSession`)
 */
object UserPreferencesManager {

    private const val PREFS_NAME = "user_cooking_prefs"

    // Required SharedPreferences Keys
    private const val KEY_CHEF_NAME = "chef_display_name"
    private const val KEY_IS_LOGGED_IN = "is_logged_in"
    private const val KEY_LAST_CATEGORY = "last_selected_category"
    private const val KEY_DIETARY_MODE = "preferred_dietary_mode"
    private const val KEY_VOICE_READ_ALOUD = "voice_read_aloud_enabled"
    private const val KEY_DEFAULT_REMINDER = "default_meal_reminder"
    private const val KEY_AI_ENGINE_MODE = "preferred_ai_engine_mode"
    private const val KEY_CUSTOM_API_PROVIDER = "custom_api_provider"
    private const val KEY_CUSTOM_API_KEY = "custom_api_key"
    private const val KEY_CUSTOM_API_MODEL = "custom_api_model"
    private const val KEY_CUSTOM_API_ENDPOINT = "custom_api_endpoint"

    // Supported AI Chef Engine Modes (Offline + Bring-Your-Own-Key Cloud API)
    const val AI_ENGINE_AUTO = "Auto (Best Available)"
    const val AI_ENGINE_QWEN = "Offline AI Chef (Built-in LLM)"
    const val AI_ENGINE_GEMMA = "Offline Gemma 3 1B (Local LLM)"
    const val AI_ENGINE_RULE_COACH = "Offline Rule Coach (Instant)"
    const val AI_ENGINE_CUSTOM_API = "Custom AI API (Own Key) ☁️"

    // Supported Custom API Providers
    const val PROVIDER_GEMINI = "Google Gemini"
    const val PROVIDER_OPENAI = "OpenAI"
    const val PROVIDER_DEEPSEEK = "DeepSeek"
    const val PROVIDER_OPENROUTER = "OpenRouter"
    const val PROVIDER_CUSTOM = "Custom (OpenAI-Compatible)"

    // Default Values
    const val DEFAULT_CHEF_NAME = "Guest Chef"
    const val DEFAULT_CATEGORY = "All"
    const val DEFAULT_DIETARY_MODE = "All"
    const val DEFAULT_VOICE_READ_ALOUD = true
    const val DEFAULT_REMINDER = "1 Day Early"
    const val DEFAULT_AI_ENGINE_MODE = AI_ENGINE_AUTO
    const val DEFAULT_API_PROVIDER = PROVIDER_GEMINI
    const val DEFAULT_API_MODEL = "gemini-2.5-flash"

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    // =========================================================================
    // 1. SAVE & 3. UPDATE OPERATIONS
    // =========================================================================

    /**
     * Saves or updates the active Chef display name and login status.
     */
    fun saveUserSession(context: Context, name: String, isLoggedIn: Boolean) {
        val cleanName = name.trim().ifBlank { DEFAULT_CHEF_NAME }
        getPrefs(context).edit()
            .putString(KEY_CHEF_NAME, cleanName)
            .putBoolean(KEY_IS_LOGGED_IN, isLoggedIn)
            .apply()
    }

    /**
     * Updates the Chef display name (even in Guest mode) and syncs with RecipeRepository.
     */
    fun updateChefName(context: Context, name: String) {
        val cleanName = name.trim().ifBlank { DEFAULT_CHEF_NAME }
        getPrefs(context).edit()
            .putString(KEY_CHEF_NAME, cleanName)
            .apply()
    }

    /**
     * Saves or updates the last selected food category on MainActivity ("All", "Western", "Dessert", etc.).
     */
    fun saveLastCategory(context: Context, category: String?) {
        val valueToSave = category?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_CATEGORY
        getPrefs(context).edit()
            .putString(KEY_LAST_CATEGORY, valueToSave)
            .apply()
    }

    /**
     * Saves or updates the user's cooking preferences from ProfileActivity.
     */
    fun saveCookingPreferences(
        context: Context,
        dietaryMode: String,
        voiceEnabled: Boolean,
        defaultReminder: String,
        aiEngineMode: String = getAiEngineMode(context)
    ) {
        getPrefs(context).edit()
            .putString(KEY_DIETARY_MODE, dietaryMode.ifBlank { DEFAULT_DIETARY_MODE })
            .putBoolean(KEY_VOICE_READ_ALOUD, voiceEnabled)
            .putString(KEY_DEFAULT_REMINDER, defaultReminder.ifBlank { DEFAULT_REMINDER })
            .putString(KEY_AI_ENGINE_MODE, aiEngineMode.ifBlank { DEFAULT_AI_ENGINE_MODE })
            .apply()
    }

    /**
     * Saves or updates only the preferred AI Chef engine mode.
     */
    fun saveAiEngineMode(context: Context, aiEngineMode: String) {
        getPrefs(context).edit()
            .putString(KEY_AI_ENGINE_MODE, aiEngineMode.ifBlank { DEFAULT_AI_ENGINE_MODE })
            .apply()
    }

    /**
     * Saves or updates the user's own Cloud AI API configuration locally in private SharedPreferences.
     */
    fun saveCustomApiConfig(
        context: Context,
        provider: String,
        apiKey: String,
        model: String,
        endpoint: String = ""
    ) {
        val cleanProvider = provider.trim().ifBlank { DEFAULT_API_PROVIDER }
        val cleanModel = model.trim().ifBlank { CloudAiChefClient.defaultModelForProvider(cleanProvider) }
        getPrefs(context).edit()
            .putString(KEY_CUSTOM_API_PROVIDER, cleanProvider)
            .putString(KEY_CUSTOM_API_KEY, apiKey.trim())
            .putString(KEY_CUSTOM_API_MODEL, cleanModel)
            .putString(KEY_CUSTOM_API_ENDPOINT, endpoint.trim())
            .apply()
    }

    /**
     * Updates only the Voice Read-Aloud preference when toggled inside CookingAssistantBottomSheet.
     */
    fun saveVoiceReadAloud(context: Context, enabled: Boolean) {
        getPrefs(context).edit()
            .putBoolean(KEY_VOICE_READ_ALOUD, enabled)
            .apply()
    }

    // =========================================================================
    // 2. RETRIEVE OPERATIONS
    // =========================================================================

    /**
     * Retrieves the saved Chef Display Name (falls back to RecipeRepository or "Guest Chef").
     */
    fun getChefName(context: Context): String {
        val prefs = getPrefs(context)
        val saved = prefs.getString(KEY_CHEF_NAME, null)?.trim()
        if (!saved.isNullOrEmpty()) {
            return saved
        }
        return RecipeRepository.getUserName(context)
    }

    /**
     * Retrieves whether the user is currently logged in.
     */
    fun isLoggedIn(context: Context): Boolean {
        val prefs = getPrefs(context)
        return if (prefs.contains(KEY_IS_LOGGED_IN)) {
            prefs.getBoolean(KEY_IS_LOGGED_IN, false)
        } else {
            RecipeRepository.isLoggedIn(context)
        }
    }

    /**
     * Retrieves the last selected category ("All", "Western", "Dessert", "Pizza", "Burger", "Coffee").
     */
    fun getLastCategory(context: Context): String {
        return getPrefs(context).getString(KEY_LAST_CATEGORY, DEFAULT_CATEGORY) ?: DEFAULT_CATEGORY
    }

    /**
     * Retrieves the preferred dietary mode ("All", "Halal", "Vegetarian", "Healthy").
     */
    fun getDietaryMode(context: Context): String {
        return getPrefs(context).getString(KEY_DIETARY_MODE, DEFAULT_DIETARY_MODE) ?: DEFAULT_DIETARY_MODE
    }

    /**
     * Retrieves whether hands-free Voice Read-Aloud is enabled by default.
     */
    fun isVoiceReadAloudEnabled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_VOICE_READ_ALOUD, DEFAULT_VOICE_READ_ALOUD)
    }

    /**
     * Retrieves the default meal reminder timing ("1 Day Early", "2 Hours Before", "Off").
     */
    fun getDefaultReminder(context: Context): String {
        return getPrefs(context).getString(KEY_DEFAULT_REMINDER, DEFAULT_REMINDER) ?: DEFAULT_REMINDER
    }

    /**
     * Retrieves the user's preferred AI Chef engine mode.
     */
    fun getAiEngineMode(context: Context): String {
        return getPrefs(context).getString(KEY_AI_ENGINE_MODE, DEFAULT_AI_ENGINE_MODE)
            ?: DEFAULT_AI_ENGINE_MODE
    }

    fun getCustomApiProvider(context: Context): String {
        return getPrefs(context).getString(KEY_CUSTOM_API_PROVIDER, DEFAULT_API_PROVIDER)
            ?: DEFAULT_API_PROVIDER
    }

    fun getCustomApiKey(context: Context): String {
        return getPrefs(context).getString(KEY_CUSTOM_API_KEY, "")?.trim().orEmpty()
    }

    fun getCustomApiModel(context: Context): String {
        val provider = getCustomApiProvider(context)
        val saved = getPrefs(context).getString(KEY_CUSTOM_API_MODEL, null)?.trim()
        return saved?.takeIf { it.isNotEmpty() } ?: CloudAiChefClient.defaultModelForProvider(provider)
    }

    fun getCustomApiEndpoint(context: Context): String {
        return getPrefs(context).getString(KEY_CUSTOM_API_ENDPOINT, "")?.trim().orEmpty()
    }

    fun hasCustomApiKey(context: Context): Boolean {
        return getCustomApiKey(context).isNotBlank()
    }

    // =========================================================================
    // 4. CLEAR / RESET OPERATIONS
    // =========================================================================

    /**
     * Resets cooking preferences (dietary mode, voice read-aloud, default reminder,
     * AI engine mode, custom API config, and last category) back to their default values.
     */
    fun resetCookingPreferences(context: Context) {
        getPrefs(context).edit()
            .putString(KEY_DIETARY_MODE, DEFAULT_DIETARY_MODE)
            .putBoolean(KEY_VOICE_READ_ALOUD, DEFAULT_VOICE_READ_ALOUD)
            .putString(KEY_DEFAULT_REMINDER, DEFAULT_REMINDER)
            .putString(KEY_AI_ENGINE_MODE, DEFAULT_AI_ENGINE_MODE)
            .putString(KEY_CUSTOM_API_PROVIDER, DEFAULT_API_PROVIDER)
            .remove(KEY_CUSTOM_API_KEY)
            .putString(KEY_CUSTOM_API_MODEL, DEFAULT_API_MODEL)
            .remove(KEY_CUSTOM_API_ENDPOINT)
            .putString(KEY_LAST_CATEGORY, DEFAULT_CATEGORY)
            .apply()
    }

    /**
     * Clears the user login session and resets the Chef Display Name back to "Guest Chef".
     */
    fun clearUserSession(context: Context) {
        getPrefs(context).edit()
            .putString(KEY_CHEF_NAME, DEFAULT_CHEF_NAME)
            .putBoolean(KEY_IS_LOGGED_IN, false)
            .apply()
    }
}
