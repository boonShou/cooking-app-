package com.example.cookingrecipeui

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * Week 09 — SharedPreferences Manager (`user_cooking_prefs`)
 *
 * Centralizes all 4 required SharedPreferences operations:
 * 1. Save (`saveUserSession`, `saveLastCategory`, `saveCookingPreferences`)
 * 2. Retrieve (`getChefName`, `isLoggedIn`, `getLastCategory`, `getDietaryMode`, `isVoiceReadAloudEnabled`, `getDefaultReminder`)
 * 3. Update (`updateChefName`, `saveCookingPreferences`, `saveLastCategory`)
 * 4. Clear / Reset (`resetCookingPreferences`, `clearUserSession`)
 */
data class UserProfileDetails(
    val bio: String = "",
    val skillLevel: String = UserPreferencesManager.DEFAULT_SKILL_LEVEL,
    val dateOfBirth: String = "",
    val age: Int? = null,
    val gender: String = UserPreferencesManager.DEFAULT_GENDER,
    val phoneNumber: String = "",
    val recoveryEmail: String = "",
    val photoBase64: String = "",
    val photoUrl: String = ""
)

object UserPreferencesManager {

    private const val PREFS_NAME = "user_cooking_prefs"

    // Required SharedPreferences Keys
    private const val KEY_CHEF_NAME = "chef_display_name"
    private const val KEY_IS_LOGGED_IN = "is_logged_in"
    private const val KEY_USER_ROLE = "user_role"
    private const val KEY_BUILT_IN_ADMIN_SESSION = "built_in_admin_session"
    private const val KEY_PENDING_ROLE_PREFIX = "pending_role_email_"
    private const val KEY_REMEMBERED_ROLE_UID_PREFIX = "remembered_role_uid_"
    private const val KEY_REMEMBERED_ROLE_EMAIL_PREFIX = "remembered_role_email_"
    private const val KEY_LAST_CATEGORY = "last_selected_category"
    private const val KEY_DIETARY_MODE = "preferred_dietary_mode"
    private const val KEY_VOICE_READ_ALOUD = "voice_read_aloud_enabled"
    private const val KEY_DEFAULT_REMINDER = "default_meal_reminder"
    private const val KEY_AI_ENGINE_MODE = "preferred_ai_engine_mode"
    private const val KEY_CUSTOM_API_PROVIDER = "custom_api_provider"
    private const val KEY_CUSTOM_API_KEY = "custom_api_key"
    private const val KEY_CUSTOM_API_MODEL = "custom_api_model"
    private const val KEY_CUSTOM_API_ENDPOINT = "custom_api_endpoint"
    private const val KEY_THEME_MODE = "app_theme_mode"
    private const val KEY_APP_LANGUAGE = "app_language_tag"

    // Global Theme Mode Constants
    const val THEME_LIGHT = "light"
    const val THEME_DARK = "dark"
    const val THEME_SYSTEM = "system"
    const val DEFAULT_THEME_MODE = THEME_LIGHT

    // Supported Global App Languages ("" = System Default + 12 Full Translations)
    const val LANG_SYSTEM = ""

    data class AppLanguageOption(
        val tag: String,
        val displayName: String,
        val aiLanguageLabel: String
    )

    val APP_LANGUAGE_OPTIONS = listOf(
        AppLanguageOption(LANG_SYSTEM, "🌐 System Default", "English"),
        AppLanguageOption("en", "🇬🇧 English", "English"),
        AppLanguageOption("ms", "🇲🇾 Bahasa Melayu", "Bahasa Melayu (Malay)"),
        AppLanguageOption("in", "🇮🇩 Bahasa Indonesia", "Bahasa Indonesia"),
        AppLanguageOption("zh-CN", "🇨🇳 简体中文 (Simplified Chinese)", "Simplified Chinese (简体中文)"),
        AppLanguageOption("ta", "🇮🇳 தமிழ் (Tamil)", "Tamil (தமிழ்)"),
        AppLanguageOption("ja", "🇯🇵 日本語 (Japanese)", "Japanese (日本語)"),
        AppLanguageOption("ko", "🇰🇷 한국어 (Korean)", "Korean (한국어)"),
        AppLanguageOption("th", "🇹🇭 ไทย (Thai)", "Thai (ไทย)"),
        AppLanguageOption("es", "🇪🇸 Español (Spanish)", "Spanish (Español)"),
        AppLanguageOption("fr", "🇫🇷 Français (French)", "French (Français)"),
        AppLanguageOption("de", "🇩🇪 Deutsch (German)", "German (Deutsch)"),
        AppLanguageOption("ar", "🇸🇦 العربية (Arabic)", "Arabic (العربية)")
    )

    // Role-Based Access Control (RBAC) Constants
    const val ROLE_USER = "USER"
    const val ROLE_CHEF = "CHEF"
    const val ROLE_ADMIN = "ADMIN"
    val VALID_ROLES = setOf(ROLE_USER, ROLE_CHEF, ROLE_ADMIN)
    val PUBLIC_SIGNUP_ROLES = setOf(ROLE_USER, ROLE_CHEF)

    // Account & Profile Details Keys (Synced per-user to Firestore users/{uid})
    private const val KEY_PROFILE_BIO = "profile_bio"
    private const val KEY_PROFILE_SKILL = "profile_skill_level"
    private const val KEY_PROFILE_DOB = "profile_date_of_birth"
    private const val KEY_PROFILE_AGE = "profile_age"
    private const val KEY_PROFILE_GENDER = "profile_gender"
    private const val KEY_PROFILE_PHONE = "profile_phone_number"
    private const val KEY_PROFILE_RECOVERY_EMAIL = "profile_recovery_email"
    private const val KEY_PROFILE_PHOTO_BASE64 = "profile_photo_base64"
    private const val KEY_PROFILE_PHOTO_URL = "profile_photo_url"
    private const val KEY_PROFILE_DIRTY = "profile_sync_dirty"
    private const val KEY_PROFILE_UPDATED_AT = "profile_updated_at_ms"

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
    const val DEFAULT_SKILL_LEVEL = "Home Cook"
    const val DEFAULT_GENDER = "Prefer not to say"

    val SKILL_LEVEL_OPTIONS = listOf("Beginner", "Home Cook", "Food Enthusiast", "Pro Chef")
    val GENDER_OPTIONS = listOf("Prefer not to say", "Female", "Male", "Other")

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
        saveUserSessionLocalOnly(context, name, isLoggedIn)
        if (isLoggedIn) {
            FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)
        }
    }

    fun saveUserSessionLocalOnly(context: Context, name: String, isLoggedIn: Boolean) {
        val cleanName = name.trim().ifBlank { DEFAULT_CHEF_NAME }
        getPrefs(context).edit()
            .putString(KEY_CHEF_NAME, cleanName)
            .putBoolean(KEY_IS_LOGGED_IN, isLoggedIn)
            .apply()
    }

    fun setBuiltInAdminSession(context: Context, active: Boolean) {
        getPrefs(context).edit()
            .putBoolean(KEY_BUILT_IN_ADMIN_SESSION, active)
            .apply()
    }

    fun isBuiltInAdminSession(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_BUILT_IN_ADMIN_SESSION, false)
    }

    fun normalizeRole(raw: String?, allowAdmin: Boolean = true): String {
        val upper = raw?.trim()?.uppercase().orEmpty()
        return when {
            upper == ROLE_CHEF -> ROLE_CHEF
            upper == ROLE_ADMIN && allowAdmin -> ROLE_ADMIN
            else -> ROLE_USER
        }
    }

    fun saveUserRole(context: Context, role: String, syncToCloud: Boolean = true) {
        saveUserRoleLocalOnly(context, role)
        if (syncToCloud && isLoggedIn(context)) {
            markProfileDirty(context)
            FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)
        }
    }

    fun saveUserRoleLocalOnly(context: Context, role: String) {
        val cleanRole = normalizeRole(role, allowAdmin = true)
        getPrefs(context).edit()
            .putString(KEY_USER_ROLE, cleanRole)
            .apply()
    }

    fun getUserRole(context: Context): String {
        val raw = getPrefs(context).getString(KEY_USER_ROLE, ROLE_USER)
        return normalizeRole(raw, allowAdmin = true)
    }

    fun isChef(context: Context): Boolean = getUserRole(context) == ROLE_CHEF

    fun isAdmin(context: Context): Boolean = getUserRole(context) == ROLE_ADMIN

    fun isStandardUser(context: Context): Boolean = getUserRole(context) == ROLE_USER

    fun savePendingRoleForEmail(context: Context, email: String, role: String) {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank()) return
        val safePublicRole = normalizeRole(role, allowAdmin = false)
        getPrefs(context).edit()
            .putString(KEY_PENDING_ROLE_PREFIX + cleanEmail, safePublicRole)
            .putString(KEY_REMEMBERED_ROLE_EMAIL_PREFIX + cleanEmail, safePublicRole)
            .apply()
    }

    fun consumePendingRoleForEmail(context: Context, email: String): String? {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank()) return null
        val key = KEY_PENDING_ROLE_PREFIX + cleanEmail
        val prefs = getPrefs(context)
        val stored = prefs.getString(key, null) ?: return null
        prefs.edit().remove(key).apply()
        return normalizeRole(stored, allowAdmin = false)
    }

    /**
     * Persists an account's resolved role keyed by UID & email (preserved across logouts)
     * so returning users are never prompted to pick a role again on future logins.
     */
    fun saveRememberedRoleForAccount(
        context: Context,
        uid: String?,
        email: String?,
        role: String
    ) {
        val normalized = normalizeRole(role, allowAdmin = true)
        val editor = getPrefs(context).edit()
        val cleanUid = uid?.trim().orEmpty()
        val cleanEmail = email?.trim()?.lowercase().orEmpty()
        if (cleanUid.isNotBlank()) {
            editor.putString(KEY_REMEMBERED_ROLE_UID_PREFIX + cleanUid, normalized)
        }
        if (cleanEmail.isNotBlank()) {
            editor.putString(KEY_REMEMBERED_ROLE_EMAIL_PREFIX + cleanEmail, normalized)
        }
        editor.apply()
    }

    fun getRememberedRoleForAccount(
        context: Context,
        uid: String?,
        email: String?
    ): String? {
        val prefs = getPrefs(context)
        val cleanUid = uid?.trim().orEmpty()
        if (cleanUid.isNotBlank()) {
            prefs.getString(KEY_REMEMBERED_ROLE_UID_PREFIX + cleanUid, null)
                ?.takeIf { it.isNotBlank() }
                ?.let { return normalizeRole(it, allowAdmin = true) }
        }
        val cleanEmail = email?.trim()?.lowercase().orEmpty()
        if (cleanEmail.isNotBlank()) {
            prefs.getString(KEY_REMEMBERED_ROLE_EMAIL_PREFIX + cleanEmail, null)
                ?.takeIf { it.isNotBlank() }
                ?.let { return normalizeRole(it, allowAdmin = true) }
        }
        return null
    }

    /**
     * Applies cloud-synced cooking preferences for the signed-in user without touching
     * device-local private AI API keys.
     */
    fun applyCloudPreferences(
        context: Context,
        chefName: String,
        dietaryMode: String,
        voiceEnabled: Boolean,
        defaultReminder: String,
        lastCategory: String,
        profileDetails: UserProfileDetails? = null,
        userRole: String? = null
    ) {
        val cleanName = chefName.trim().ifBlank { DEFAULT_CHEF_NAME }
        val editor = getPrefs(context).edit()
            .putString(KEY_CHEF_NAME, cleanName)
            .putBoolean(KEY_IS_LOGGED_IN, true)
            .putString(KEY_DIETARY_MODE, dietaryMode.ifBlank { DEFAULT_DIETARY_MODE })
            .putBoolean(KEY_VOICE_READ_ALOUD, voiceEnabled)
            .putString(KEY_DEFAULT_REMINDER, defaultReminder.ifBlank { DEFAULT_REMINDER })
            .putString(KEY_LAST_CATEGORY, lastCategory.ifBlank { DEFAULT_CATEGORY })
        if (!userRole.isNullOrBlank()) {
            editor.putString(KEY_USER_ROLE, normalizeRole(userRole, allowAdmin = true))
        }
        if (profileDetails != null) {
            writeProfileDetailsToEditor(editor, profileDetails)
        }
        editor
            .putBoolean(KEY_PROFILE_DIRTY, false)
            .putLong(KEY_PROFILE_UPDATED_AT, System.currentTimeMillis())
            .apply()
    }

    fun isProfileDirty(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_PROFILE_DIRTY, false)
    }

    fun getProfileUpdatedAt(context: Context): Long {
        return getPrefs(context).getLong(KEY_PROFILE_UPDATED_AT, 0L)
    }

    fun markProfileDirty(context: Context, updatedAtMs: Long = System.currentTimeMillis()) {
        getPrefs(context).edit()
            .putBoolean(KEY_PROFILE_DIRTY, true)
            .putLong(KEY_PROFILE_UPDATED_AT, updatedAtMs)
            .apply()
    }

    fun markProfileSynced(context: Context, syncedAtMs: Long = System.currentTimeMillis()) {
        getPrefs(context).edit()
            .putBoolean(KEY_PROFILE_DIRTY, false)
            .putLong(KEY_PROFILE_UPDATED_AT, syncedAtMs)
            .apply()
    }

    fun saveProfileDetails(context: Context, details: UserProfileDetails) {
        val now = System.currentTimeMillis()
        val editor = getPrefs(context).edit()
        writeProfileDetailsToEditor(editor, details)
        editor
            .putBoolean(KEY_PROFILE_DIRTY, true)
            .putLong(KEY_PROFILE_UPDATED_AT, now)
            .apply()
        FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)
    }

    fun getProfileDetails(context: Context): UserProfileDetails {
        val prefs = getPrefs(context)
        val rawAge = prefs.getInt(KEY_PROFILE_AGE, -1)
        val dob = prefs.getString(KEY_PROFILE_DOB, "")?.trim().orEmpty()
        val computedAge = if (dob.isNotEmpty()) {
            ProfileDataValidator.calculateAgeFromDob(dob) ?: rawAge.takeIf { it >= 0 }
        } else {
            rawAge.takeIf { it >= 0 }
        }
        return UserProfileDetails(
            bio = prefs.getString(KEY_PROFILE_BIO, "")?.trim().orEmpty(),
            skillLevel = prefs.getString(KEY_PROFILE_SKILL, DEFAULT_SKILL_LEVEL)?.ifBlank { DEFAULT_SKILL_LEVEL } ?: DEFAULT_SKILL_LEVEL,
            dateOfBirth = dob,
            age = computedAge,
            gender = prefs.getString(KEY_PROFILE_GENDER, DEFAULT_GENDER)?.ifBlank { DEFAULT_GENDER } ?: DEFAULT_GENDER,
            phoneNumber = prefs.getString(KEY_PROFILE_PHONE, "")?.trim().orEmpty(),
            recoveryEmail = prefs.getString(KEY_PROFILE_RECOVERY_EMAIL, "")?.trim().orEmpty(),
            photoBase64 = prefs.getString(KEY_PROFILE_PHOTO_BASE64, "")?.trim().orEmpty(),
            photoUrl = prefs.getString(KEY_PROFILE_PHOTO_URL, "")?.trim().orEmpty()
        )
    }

    private fun writeProfileDetailsToEditor(editor: SharedPreferences.Editor, details: UserProfileDetails) {
        editor
            .putString(KEY_PROFILE_BIO, details.bio.trim().take(200))
            .putString(KEY_PROFILE_SKILL, details.skillLevel.trim().ifBlank { DEFAULT_SKILL_LEVEL }.take(40))
            .putString(KEY_PROFILE_DOB, details.dateOfBirth.trim().take(20))
            .putInt(KEY_PROFILE_AGE, details.age?.coerceIn(0, 150) ?: -1)
            .putString(KEY_PROFILE_GENDER, details.gender.trim().ifBlank { DEFAULT_GENDER }.take(30))
            .putString(KEY_PROFILE_PHONE, details.phoneNumber.trim().take(30))
            .putString(KEY_PROFILE_RECOVERY_EMAIL, details.recoveryEmail.trim().take(160))
            .putString(KEY_PROFILE_PHOTO_BASE64, details.photoBase64.trim().take(ProfilePhotoCodec.MAX_BASE64_LENGTH))
            .putString(KEY_PROFILE_PHOTO_URL, details.photoUrl.trim().take(1000))
    }

    /**
     * Updates the Chef display name (even in Guest mode) and syncs with RecipeRepository.
     */
    fun updateChefName(context: Context, name: String) {
        val cleanName = name.trim().ifBlank { DEFAULT_CHEF_NAME }
        getPrefs(context).edit()
            .putString(KEY_CHEF_NAME, cleanName)
            .putBoolean(KEY_PROFILE_DIRTY, true)
            .putLong(KEY_PROFILE_UPDATED_AT, System.currentTimeMillis())
            .apply()
        FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)
    }

    /**
     * Saves or updates the last selected food category on MainActivity ("All", "Western", "Dessert", etc.).
     */
    fun saveLastCategory(context: Context, category: String?) {
        val valueToSave = category?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_CATEGORY
        getPrefs(context).edit()
            .putString(KEY_LAST_CATEGORY, valueToSave)
            .putBoolean(KEY_PROFILE_DIRTY, true)
            .putLong(KEY_PROFILE_UPDATED_AT, System.currentTimeMillis())
            .apply()
        FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)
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
            .putBoolean(KEY_PROFILE_DIRTY, true)
            .putLong(KEY_PROFILE_UPDATED_AT, System.currentTimeMillis())
            .apply()
        FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)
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
     * Note: Private API keys stay strictly on-device and are never uploaded to Firestore.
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
            .putBoolean(KEY_PROFILE_DIRTY, true)
            .putLong(KEY_PROFILE_UPDATED_AT, System.currentTimeMillis())
            .apply()
        FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)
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
        FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)
    }

    /**
     * Clears the user login session and resets the Chef Display Name & synced prefs back to defaults.
     */
    fun clearUserSession(context: Context) {
        getPrefs(context).edit()
            .putString(KEY_CHEF_NAME, DEFAULT_CHEF_NAME)
            .putBoolean(KEY_IS_LOGGED_IN, false)
            .putBoolean(KEY_BUILT_IN_ADMIN_SESSION, false)
            .putString(KEY_USER_ROLE, ROLE_USER)
            .putString(KEY_DIETARY_MODE, DEFAULT_DIETARY_MODE)
            .putBoolean(KEY_VOICE_READ_ALOUD, DEFAULT_VOICE_READ_ALOUD)
            .putString(KEY_DEFAULT_REMINDER, DEFAULT_REMINDER)
            .putString(KEY_LAST_CATEGORY, DEFAULT_CATEGORY)
            .remove(KEY_PROFILE_BIO)
            .remove(KEY_PROFILE_SKILL)
            .remove(KEY_PROFILE_DOB)
            .remove(KEY_PROFILE_AGE)
            .remove(KEY_PROFILE_GENDER)
            .remove(KEY_PROFILE_PHONE)
            .remove(KEY_PROFILE_RECOVERY_EMAIL)
            .remove(KEY_PROFILE_PHOTO_BASE64)
            .remove(KEY_PROFILE_PHOTO_URL)
            .putBoolean(KEY_PROFILE_DIRTY, false)
            .putLong(KEY_PROFILE_UPDATED_AT, 0L)
            .apply()
    }

    // =========================================================================
    // 5. GLOBAL THEME (LIGHT / DARK / SYSTEM) & MULTI-LANGUAGE PERSISTENCE
    // =========================================================================

    fun normalizeThemeMode(raw: String?): String {
        return when (raw?.trim()?.lowercase(Locale.US)) {
            THEME_DARK -> THEME_DARK
            THEME_SYSTEM -> THEME_SYSTEM
            else -> THEME_LIGHT
        }
    }

    fun themeModeToNightMode(mode: String): Int {
        return when (normalizeThemeMode(mode)) {
            THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            THEME_SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            else -> AppCompatDelegate.MODE_NIGHT_NO
        }
    }

    fun normalizeLanguageTag(raw: String?): String {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isEmpty()) return LANG_SYSTEM
        val lower = cleaned.replace('_', '-').lowercase(Locale.US)
        return when {
            lower == "en" || lower.startsWith("en-") -> "en"
            lower == "ms" || lower.startsWith("ms-") -> "ms"
            lower == "in" || lower == "id" || lower.startsWith("in-") || lower.startsWith("id-") -> "in"
            lower == "zh" || lower.startsWith("zh-") -> "zh-CN"
            lower == "ta" || lower.startsWith("ta-") -> "ta"
            lower == "ja" || lower.startsWith("ja-") -> "ja"
            lower == "ko" || lower.startsWith("ko-") -> "ko"
            lower == "th" || lower.startsWith("th-") -> "th"
            lower == "es" || lower.startsWith("es-") -> "es"
            lower == "fr" || lower.startsWith("fr-") -> "fr"
            lower == "de" || lower.startsWith("de-") -> "de"
            lower == "ar" || lower.startsWith("ar-") -> "ar"
            else -> LANG_SYSTEM
        }
    }

    fun languageTagToAiLabel(tag: String, fallbackSystemLabel: String = "English"): String {
        val normalized = normalizeLanguageTag(tag)
        if (normalized.isEmpty()) {
            return fallbackSystemLabel.ifBlank { "English" }
        }
        return APP_LANGUAGE_OPTIONS.firstOrNull { it.tag == normalized }?.aiLanguageLabel ?: "English"
    }

    fun getThemeMode(context: Context): String {
        val saved = getPrefs(context).getString(KEY_THEME_MODE, DEFAULT_THEME_MODE)
        return normalizeThemeMode(saved)
    }

    fun isDarkThemeActive(context: Context): Boolean {
        return when (getThemeMode(context)) {
            THEME_DARK -> true
            THEME_LIGHT -> false
            else -> {
                val nightFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                nightFlags == Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    fun saveThemeMode(context: Context, mode: String) {
        val normalized = normalizeThemeMode(mode)
        getPrefs(context).edit().putString(KEY_THEME_MODE, normalized).apply()
        val desiredNightMode = themeModeToNightMode(normalized)
        if (AppCompatDelegate.getDefaultNightMode() != desiredNightMode) {
            AppCompatDelegate.setDefaultNightMode(desiredNightMode)
        }
    }

    /**
     * Toggles between Light (White) and Dark (Black) theme immediately and returns the new mode.
     */
    fun toggleLightDarkTheme(context: Context): String {
        val nextMode = if (isDarkThemeActive(context)) THEME_LIGHT else THEME_DARK
        saveThemeMode(context, nextMode)
        return nextMode
    }

    fun getAppLanguageTag(context: Context): String {
        val saved = getPrefs(context).getString(KEY_APP_LANGUAGE, LANG_SYSTEM)
        return normalizeLanguageTag(saved)
    }

    fun saveAppLanguageTag(context: Context, tag: String) {
        val normalized = normalizeLanguageTag(tag)
        getPrefs(context).edit().putString(KEY_APP_LANGUAGE, normalized).apply()
        applyLocaleTagIfNeeded(normalized)
    }

    /**
     * Returns a human-readable language name (e.g. "Bahasa Melayu (Malay)", "Simplified Chinese (简体中文)")
     * for AI Chef prompts so responses automatically match the user's selected app language.
     */
    fun getAppLanguageLabel(context: Context): String {
        val savedTag = getAppLanguageTag(context)
        if (savedTag.isNotEmpty()) {
            return languageTagToAiLabel(savedTag)
        }
        val activeLocale = AppCompatDelegate.getApplicationLocales().get(0)
            ?: context.resources.configuration.locales.get(0)
            ?: Locale.getDefault()
        val matched = normalizeLanguageTag(activeLocale.toLanguageTag())
        return if (matched.isNotEmpty()) {
            languageTagToAiLabel(matched)
        } else {
            activeLocale.getDisplayLanguage(Locale.ENGLISH).ifBlank { "English" }
        }
    }

    /**
     * Applies persisted theme mode (Light/Dark/System) and per-app locale via AppCompatDelegate.
     * Call before `setContentView(...)` in entry/root Activities.
     */
    fun applySavedThemeAndLanguage(context: Context) {
        val desiredNightMode = themeModeToNightMode(getThemeMode(context))
        if (AppCompatDelegate.getDefaultNightMode() != desiredNightMode) {
            AppCompatDelegate.setDefaultNightMode(desiredNightMode)
        }
        applyLocaleTagIfNeeded(getAppLanguageTag(context))
    }

    private fun applyLocaleTagIfNeeded(normalizedTag: String) {
        val desiredLocales = if (normalizedTag.isEmpty()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(normalizedTag)
        }
        val currentLocales = AppCompatDelegate.getApplicationLocales()
        if (currentLocales.toLanguageTags() != desiredLocales.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(desiredLocales)
        }
    }
}
