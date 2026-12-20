package com.example.cookingrecipeui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseAuthAndSyncTest {

    @Test
    fun validateEmail_acceptsValidEmailsAndRejectsMalformed() {
        assertNull(AuthInputValidator.validateEmail("chef.alice@example.com"))
        assertNull(AuthInputValidator.validateEmail("  user+test@utem.edu.my  "))

        assertNotNull(AuthInputValidator.validateEmail(""))
        assertNotNull(AuthInputValidator.validateEmail("not-an-email"))
        assertNotNull(AuthInputValidator.validateEmail("missing@domain"))
        assertNotNull(AuthInputValidator.validateEmail("@nodomain.com"))
    }

    @Test
    fun validatePasswordAndConfirm_enforceMinimumLengthAndMatch() {
        assertNull(AuthInputValidator.validatePassword("chef123"))
        assertNotNull(AuthInputValidator.validatePassword("12345"))
        assertNotNull(AuthInputValidator.validatePassword(""))

        assertNull(AuthInputValidator.validateConfirmPassword("chef123", "chef123"))
        assertNotNull(AuthInputValidator.validateConfirmPassword("chef123", "chef124"))
        assertNotNull(AuthInputValidator.validateConfirmPassword("chef123", ""))
    }

    @Test
    fun validateDisplayName_andDeriveDisplayName_workCleanly() {
        assertNull(AuthInputValidator.validateDisplayName("Chef Alice"))
        assertNotNull(AuthInputValidator.validateDisplayName(""))
        assertNotNull(AuthInputValidator.validateDisplayName("A"))

        assertEquals("Alex Chen", AuthInputValidator.deriveDisplayName("Alex Chen", "ignored@mail.com"))
        assertEquals("Sarah Miller", AuthInputValidator.deriveDisplayName(null, "sarah.miller@gmail.com"))
        assertEquals("Home Chef", AuthInputValidator.deriveDisplayName(null, null))
    }

    @Test
    fun friendlyAuthErrorMessage_mapsCommonFirebaseCodes() {
        val collision = AuthInputValidator.friendlyErrorMessageFromDetails(
            "FirebaseAuthUserCollisionException",
            "ERROR_EMAIL_ALREADY_IN_USE",
            "email exists"
        )
        assertTrue(collision.contains("already exists", ignoreCase = true))

        val invalidCreds = AuthInputValidator.friendlyErrorMessageFromDetails(
            "FirebaseAuthInvalidCredentialsException",
            "ERROR_INVALID_CREDENTIAL",
            "bad password"
        )
        assertTrue(invalidCreds.contains("Forgot Password", ignoreCase = true))

        val disabledProvider = AuthInputValidator.friendlyErrorMessageFromDetails(
            "FirebaseAuthException",
            null,
            "OPERATION_NOT_ALLOWED"
        )
        assertTrue(disabledProvider.contains("Firebase Console", ignoreCase = true))
    }

    @Test
    fun userProfilePayload_matchesFirestoreRulesSchema_andExcludesApiKeys() {
        val payload = FirestorePayloadMapper.buildUserProfileMap(
            uid = "uid_user_a",
            displayName = "Alice Chef",
            email = "alice@example.com",
            cookedCount = 12,
            dietaryMode = "Halal",
            voiceReadAloud = true,
            defaultReminder = "1 Day Early",
            lastCategory = "Seafood",
            categoryOrder = listOf("Seafood", "Vegetarian", "Asian"),
            hiddenDefaultCategories = listOf("Pizza"),
            createdAt = "TS_CREATE",
            updatedAt = "TS_UPDATE"
        )

        assertEquals(FirestorePayloadMapper.USER_PROFILE_KEYS, payload.keys)
        assertEquals("uid_user_a", payload["uid"])
        assertEquals("Halal", payload["dietaryMode"])
        assertFalse(payload.containsKey("custom_api_key"))
        assertFalse(payload.containsKey("GEMINI_API_KEY"))

        // Invalid dietary mode safely defaults to "All" so Firestore Rules never reject it
        val fallbackPayload = FirestorePayloadMapper.buildUserProfileMap(
            uid = "uid_user_b",
            displayName = "Bob",
            email = "bob@example.com",
            cookedCount = -5,
            dietaryMode = "KetoExtreme",
            voiceReadAloud = false,
            defaultReminder = "Off",
            lastCategory = "All",
            categoryOrder = emptyList(),
            hiddenDefaultCategories = emptyList(),
            createdAt = "TS_CREATE",
            updatedAt = "TS_UPDATE"
        )
        assertEquals("All", fallbackPayload["dietaryMode"])
        assertEquals(0, fallbackPayload["cookedCount"])
    }

    @Test
    fun recipeCategoryScheduleAndMistakePayloads_matchFirestoreRulesExactly() {
        val recipe = Recipe(
            id = "pdf/recipe 42!",
            title = "Garlic Butter Prawns",
            category = "Seafood",
            prepTime = "15 min",
            calories = "380 kcal",
            rating = "4.9",
            chefName = "Alice",
            description = "Juicy garlic prawns",
            ingredients = listOf("300g Prawns", "3 cloves Garlic"),
            steps = listOf("Sear prawns in garlic butter."),
            imageUri = null,
            drawableResId = null,
            isSaved = true,
            country = "🇲🇾 Malaysia"
        )
        val (recipeDocId, recipeMap) = FirestorePayloadMapper.buildRecipeMap(
            uid = "uid_a",
            recipe = recipe,
            createdAt = "TS1",
            updatedAt = "TS2"
        )
        assertEquals(FirestorePayloadMapper.RECIPE_KEYS, recipeMap.keys)
        assertEquals(recipeDocId, recipeMap["id"])
        assertEquals("uid_a", recipeMap["uid"])
        assertFalse(recipeDocId.contains("/"))

        val meta = CategoryAiDesigner.resolveOffline("Seafood")
        val (catDocId, catMap) = FirestorePayloadMapper.buildCategoryMap("uid_a", meta, "TS1", "TS2")
        assertEquals(FirestorePayloadMapper.CATEGORY_KEYS, catMap.keys)
        assertEquals("cat_seafood", catDocId)
        assertEquals("uid_a", catMap["uid"])

        val meal = ScheduledMeal(
            id = "sched_101",
            recipeId = recipeDocId,
            recipeTitle = recipe.title,
            scheduledTimeMillis = 1_750_000_000_000L,
            remindOneDayEarly = true,
            ingredients = recipe.ingredients
        )
        val (mealDocId, mealMap) = FirestorePayloadMapper.buildMealScheduleMap("uid_a", meal, "TS1", "TS2")
        assertEquals(FirestorePayloadMapper.MEAL_SCHEDULE_KEYS, mealMap.keys)
        assertEquals(mealDocId, mealMap["id"])
        assertEquals("uid_a", mealMap["uid"])

        val mistake = CookingMistakeRecord(
            issueType = "TOO_SALTY",
            displayLabel = "Too Salty",
            recipeId = recipeDocId,
            recipeTitle = recipe.title,
            stepIndex = 1,
            detail = "",
            preventionTip = "Add half the soy sauce first.",
            count = 2,
            lastUpdatedMs = 1_750_000_000_000L
        )
        val (mistakeDocId, mistakeMap) = FirestorePayloadMapper.buildCookingMistakeMap("uid_a", mistake, "TS1")
        assertEquals(FirestorePayloadMapper.COOKING_MISTAKE_KEYS, mistakeMap.keys)
        assertTrue(mistakeDocId.startsWith("m_"))
        assertEquals("uid_a", mistakeMap["uid"])
    }

    @Test
    fun profileDataValidator_calculatesAgeAndValidatesPersonalFields() {
        // Birthday already passed this year
        assertEquals(25, ProfileDataValidator.calculateAgeFromDob("2001-05-14", 2026, 12, 3))
        // Birthday not yet reached this year
        assertEquals(24, ProfileDataValidator.calculateAgeFromDob("2001-12-25", 2026, 12, 3))
        // Invalid or future DOB rejected
        assertNull(ProfileDataValidator.calculateAgeFromDob("2030-01-01", 2026, 12, 3))
        assertNull(ProfileDataValidator.calculateAgeFromDob("not-a-date", 2026, 12, 3))
        assertNull(ProfileDataValidator.calculateAgeFromDob("", 2026, 12, 3))

        // Phone validation (optional, 7–15 digits)
        assertNull(ProfileDataValidator.validatePhoneNumber(""))
        assertNull(ProfileDataValidator.validatePhoneNumber("+60 12-345 6789"))
        assertNotNull(ProfileDataValidator.validatePhoneNumber("123"))
        assertNotNull(ProfileDataValidator.validatePhoneNumber("abc-phone"))

        // Recovery email validation (optional, valid email, different from primary)
        assertNull(ProfileDataValidator.validateRecoveryEmail("", "main@example.com"))
        assertNull(ProfileDataValidator.validateRecoveryEmail("backup@example.com", "main@example.com"))
        assertNotNull(ProfileDataValidator.validateRecoveryEmail("main@example.com", "main@example.com"))
        assertNotNull(ProfileDataValidator.validateRecoveryEmail("bad-email", "main@example.com"))

        // Extended UserProfileDetails sync payload
        val details = UserProfileDetails(
            bio = "Malaysian home cook",
            skillLevel = "Pro Chef",
            dateOfBirth = "2001-05-14",
            age = 25,
            gender = "Male",
            phoneNumber = "+60 12-345 6789",
            recoveryEmail = "backup@example.com",
            photoBase64 = "FAKE_BASE64_THUMB",
            photoUrl = ""
        )
        val payload = FirestorePayloadMapper.buildUserProfileMap(
            uid = "uid_user_c",
            displayName = "Chef Boon",
            email = "boon@example.com",
            cookedCount = 5,
            dietaryMode = "All",
            voiceReadAloud = true,
            defaultReminder = "1 Day Early",
            lastCategory = "Asian",
            categoryOrder = listOf("Asian"),
            hiddenDefaultCategories = emptyList(),
            createdAt = "TS1",
            updatedAt = "TS2",
            profileDetails = details
        )
        assertEquals(FirestorePayloadMapper.USER_PROFILE_KEYS, payload.keys)
        assertEquals("Malaysian home cook", payload["bio"])
        assertEquals("Pro Chef", payload["skillLevel"])
        assertEquals("2001-05-14", payload["dateOfBirth"])
        assertEquals("+60 12-345 6789", payload["phoneNumber"])
        assertEquals("backup@example.com", payload["recoveryEmail"])
        assertEquals("FAKE_BASE64_THUMB", payload["photoBase64"])
    }

    @Test
    fun rbacRolesAndSharedLibraryPayloads_enforceSecurityAndSchema() {
        // Role normalization & public signup anti-escalation
        assertEquals(UserPreferencesManager.ROLE_USER, UserPreferencesManager.normalizeRole(null))
        assertEquals(UserPreferencesManager.ROLE_USER, UserPreferencesManager.normalizeRole("unknown_role"))
        assertEquals(UserPreferencesManager.ROLE_CHEF, UserPreferencesManager.normalizeRole("chef"))
        assertEquals(UserPreferencesManager.ROLE_ADMIN, UserPreferencesManager.normalizeRole("ADMIN"))
        assertFalse(UserPreferencesManager.ROLE_ADMIN in UserPreferencesManager.PUBLIC_SIGNUP_ROLES)
        assertTrue(UserPreferencesManager.ROLE_USER in UserPreferencesManager.PUBLIC_SIGNUP_ROLES)
        assertTrue(UserPreferencesManager.ROLE_CHEF in UserPreferencesManager.PUBLIC_SIGNUP_ROLES)

        // User profile payload carries normalized role & excludes API keys
        val chefProfile = FirestorePayloadMapper.buildUserProfileMap(
            uid = "uid_chef_1",
            displayName = "Chef Gordon",
            email = "chef@example.com",
            cookedCount = 4,
            dietaryMode = "All",
            voiceReadAloud = true,
            defaultReminder = "1 Day Early",
            lastCategory = "Western",
            categoryOrder = listOf("Western"),
            hiddenDefaultCategories = emptyList(),
            createdAt = "TS1",
            updatedAt = "TS2",
            role = "chef"
        )
        assertEquals(FirestorePayloadMapper.USER_PROFILE_KEYS, chefProfile.keys)
        assertEquals(UserPreferencesManager.ROLE_CHEF, chefProfile["role"])

        // Public Chef Library (`publicRecipes`) payload schema
        val sampleRecipe = Recipe(
            id = "chef_dish_1",
            title = "Smoked Salmon Tartare",
            category = "Seafood",
            prepTime = "20 min",
            calories = "340 kcal",
            rating = "4.9",
            chefName = "Chef Gordon",
            description = "Fresh salmon with citrus dressing",
            ingredients = listOf("200g Salmon", "1 Lemon"),
            steps = listOf("Dice salmon finely and toss with lemon."),
            imageUri = null,
            drawableResId = null,
            isSaved = true,
            country = "🇫🇷 France"
        )
        val (pubDocId, pubMap) = FirestorePayloadMapper.buildPublicRecipeMap(
            authorUid = "uid_chef_1",
            authorName = "Chef Gordon",
            authorRole = UserPreferencesManager.ROLE_CHEF,
            recipe = sampleRecipe,
            photoBase64 = "BASE64_DISH",
            createdAt = "TS1",
            updatedAt = "TS2"
        )
        assertEquals(FirestorePayloadMapper.PUBLIC_RECIPE_KEYS, pubMap.keys)
        assertEquals(pubDocId, pubMap["id"])
        assertEquals(UserPreferencesManager.ROLE_CHEF, pubMap["authorRole"])
        assertEquals("BASE64_DISH", pubMap["photoBase64"])

        // User-to-User Community Share (`communityRecipes`) payload schema & non-negative likes
        val (commDocId, commMap) = FirestorePayloadMapper.buildCommunityRecipeMap(
            authorUid = "uid_user_9",
            authorName = "Alice",
            authorAvatarBase64 = "BASE64_AVATAR",
            recipe = sampleRecipe.copy(id = "user_dish_9"),
            photoBase64 = "BASE64_DISH",
            likesCount = -3,
            createdAt = "TS1",
            updatedAt = "TS2"
        )
        assertEquals(FirestorePayloadMapper.COMMUNITY_RECIPE_KEYS, commMap.keys)
        assertEquals(commDocId, commMap["id"])
        assertEquals("uid_user_9", commMap["authorUid"])
        assertEquals("Alice", commMap["authorName"])
        assertEquals(0, commMap["likesCount"])
        assertEquals("BASE64_AVATAR", commMap["authorAvatarBase64"])

        // SharedLibraryRecipe -> local Recipe preserves RBAC & photo fields
        val shared = SharedLibraryRecipe(
            id = commDocId,
            authorUid = "uid_user_9",
            authorName = "Alice",
            authorRole = UserPreferencesManager.ROLE_USER,
            authorAvatarBase64 = "BASE64_AVATAR",
            title = "Home Nasi Lemak",
            category = "Asian",
            country = "🇲🇾 Malaysia",
            prepTime = "35 min",
            calories = "580 kcal",
            description = "Fragrant coconut rice",
            ingredients = listOf("2 cups Rice", "1 cup Coconut Milk"),
            steps = listOf("Steam rice with coconut milk and pandan leaf."),
            photoBase64 = "BASE64_DISH",
            imageUrl = "",
            likesCount = 12,
            librarySource = FirebaseCloudSyncManager.SOURCE_COMMUNITY_LIBRARY
        )
        val local = shared.toLocalRecipe(isSaved = true)
        assertEquals("uid_user_9", local.authorUid)
        assertEquals(UserPreferencesManager.ROLE_USER, local.authorRole)
        assertEquals("BASE64_AVATAR", local.authorAvatarBase64)
        assertEquals("BASE64_DISH", local.photoBase64)
        assertEquals(12, local.likesCount)
        assertEquals(FirebaseCloudSyncManager.SOURCE_COMMUNITY_LIBRARY, local.librarySource)
        assertTrue(local.isSaved)

        // Built-in fixed Admin credentials helper check
        assertTrue(FirebaseAuthHelper.isFixedAdminEmail("admin@cookingrecipe.app"))
        assertTrue(FirebaseAuthHelper.isFixedAdminEmail("ADMIN@COOKINGRECIPE.APP"))
        assertFalse(FirebaseAuthHelper.isFixedAdminEmail("user@cookingrecipe.app"))
        assertTrue(
            FirebaseAuthHelper.isBuiltInAdminCredentials(
                FirebaseAuthHelper.FIXED_ADMIN_EMAIL,
                FirebaseAuthHelper.FIXED_ADMIN_PASSWORD
            )
        )
        assertFalse(
            FirebaseAuthHelper.isBuiltInAdminCredentials(
                FirebaseAuthHelper.FIXED_ADMIN_EMAIL,
                "wrongpass"
            )
        )
    }

    @Test
    fun themeAndLanguageHelpersNormalizeAndMapCleanly() {
        // Theme normalization & AppCompatDelegate night mode mapping
        assertEquals(UserPreferencesManager.THEME_LIGHT, UserPreferencesManager.normalizeThemeMode(null))
        assertEquals(UserPreferencesManager.THEME_LIGHT, UserPreferencesManager.normalizeThemeMode("invalid"))
        assertEquals(UserPreferencesManager.THEME_DARK, UserPreferencesManager.normalizeThemeMode(" DARK "))
        assertEquals(UserPreferencesManager.THEME_SYSTEM, UserPreferencesManager.normalizeThemeMode("system"))

        assertEquals(
            androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO,
            UserPreferencesManager.themeModeToNightMode(UserPreferencesManager.THEME_LIGHT)
        )
        assertEquals(
            androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES,
            UserPreferencesManager.themeModeToNightMode(UserPreferencesManager.THEME_DARK)
        )
        assertEquals(
            androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            UserPreferencesManager.themeModeToNightMode(UserPreferencesManager.THEME_SYSTEM)
        )

        // Language tag normalization (including id -> in, zh -> zh-CN, system default)
        assertEquals(13, UserPreferencesManager.APP_LANGUAGE_OPTIONS.size) // System Default + 12 languages
        assertEquals("", UserPreferencesManager.normalizeLanguageTag(""))
        assertEquals("", UserPreferencesManager.normalizeLanguageTag("unknown-xx"))
        assertEquals("ms", UserPreferencesManager.normalizeLanguageTag("ms-MY"))
        assertEquals("in", UserPreferencesManager.normalizeLanguageTag("id"))
        assertEquals("in", UserPreferencesManager.normalizeLanguageTag("in-ID"))
        assertEquals("zh-CN", UserPreferencesManager.normalizeLanguageTag("zh_CN"))
        assertEquals("zh-CN", UserPreferencesManager.normalizeLanguageTag("zh"))
        assertEquals("ar", UserPreferencesManager.normalizeLanguageTag("AR"))

        // AI language label mapping
        assertEquals("Bahasa Melayu (Malay)", UserPreferencesManager.languageTagToAiLabel("ms"))
        assertEquals("Simplified Chinese (简体中文)", UserPreferencesManager.languageTagToAiLabel("zh-CN"))
        assertEquals("Bahasa Indonesia", UserPreferencesManager.languageTagToAiLabel("id"))
        assertEquals("Japanese (日本語)", UserPreferencesManager.languageTagToAiLabel("ja"))
        assertEquals("English", UserPreferencesManager.languageTagToAiLabel("", fallbackSystemLabel = "English"))

        // AI prompt language injection checks
        val cloudSystem = CloudAiChefClient.buildSystemContext(
            recipe = null,
            currentStepIndex = 0,
            dietaryMode = "Halal",
            learnedMistakes = emptyList(),
            responseLanguageLabel = "Bahasa Melayu (Malay)"
        )
        assertTrue(cloudSystem.contains("Respond in Bahasa Melayu (Malay)"))

        val localPrompt = LocalGemmaChefEngine.buildChefPrompt(
            userQuery = "Can I substitute butter?",
            recipe = null,
            currentStepIndex = 0,
            responseLanguageLabel = "Simplified Chinese (简体中文)"
        )
        assertTrue(localPrompt.contains("Respond in Simplified Chinese (简体中文)"))

        val geminiJson = ExploreApiRepository.buildGeminiRequestJson(
            userPrompt = "Nasi Lemak",
            dietaryMode = "Halal",
            responseLanguageLabel = "Japanese (日本語)"
        )
        assertTrue(geminiJson.contains("Respond in Japanese (日本語)"))
    }

    @Test
    fun adminModeration_featuredMenusAndGlobalCategories_matchFirestoreSchema() {
        // Suspended flag on user profile payload
        val suspendedProfile = FirestorePayloadMapper.buildUserProfileMap(
            uid = "uid_user_suspended",
            displayName = "Suspended User",
            email = "suspended@example.com",
            cookedCount = 2,
            dietaryMode = "All",
            voiceReadAloud = false,
            defaultReminder = "Off",
            lastCategory = "All",
            categoryOrder = emptyList(),
            hiddenDefaultCategories = emptyList(),
            createdAt = "TS1",
            updatedAt = "TS2",
            role = UserPreferencesManager.ROLE_USER,
            isSuspended = true
        )
        assertEquals(FirestorePayloadMapper.USER_PROFILE_KEYS, suspendedProfile.keys)
        assertEquals(true, suspendedProfile["isSuspended"])

        // Featured flag on public Chef Library payload & local Recipe conversion
        val featuredChefDish = Recipe(
            id = "chef_featured_1",
            title = "Admin Pick Rendang",
            category = "Asian",
            prepTime = "45 min",
            calories = "620 kcal",
            description = "Slow-braised beef rendang",
            ingredients = listOf("500g Beef", "200ml Coconut Milk"),
            steps = listOf("Simmer slowly until rich and caramelized."),
            country = "🇲🇾 Malaysia",
            isFeatured = true
        )
        val (_, pubMap) = FirestorePayloadMapper.buildPublicRecipeMap(
            authorUid = "uid_chef_1",
            authorName = "Chef Wan",
            authorRole = UserPreferencesManager.ROLE_CHEF,
            recipe = featuredChefDish,
            photoBase64 = null,
            createdAt = "TS1",
            updatedAt = "TS2"
        )
        assertEquals(FirestorePayloadMapper.PUBLIC_RECIPE_KEYS, pubMap.keys)
        assertEquals(true, pubMap["isFeatured"])

        val sharedFeatured = SharedLibraryRecipe(
            id = "chef_featured_1",
            authorUid = "uid_chef_1",
            authorName = "Chef Wan",
            authorRole = UserPreferencesManager.ROLE_CHEF,
            title = "Admin Pick Rendang",
            category = "Asian",
            country = "🇲🇾 Malaysia",
            prepTime = "45 min",
            calories = "620 kcal",
            description = "Slow-braised beef rendang",
            ingredients = listOf("500g Beef"),
            steps = listOf("Simmer slowly."),
            librarySource = FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY,
            isFeatured = true,
            updatedAtMs = 1_750_000_000_000L
        )
        val localFeatured = sharedFeatured.toLocalRecipe(isSaved = false)
        assertTrue(localFeatured.isFeatured)
        val (_, localMap) = FirestorePayloadMapper.buildRecipeMap("uid_viewer", localFeatured, "TS1", "TS2")
        assertEquals(FirestorePayloadMapper.RECIPE_KEYS, localMap.keys)
        assertEquals(true, localMap["isFeatured"])

        // AdminUserSummary extended profile & suspension metadata
        val adminSummary = AdminUserSummary(
            uid = "uid_user_suspended",
            displayName = "Suspended User",
            email = "suspended@example.com",
            role = UserPreferencesManager.ROLE_USER,
            cookedCount = 2,
            isSuspended = true,
            bio = "Learning to cook",
            skillLevel = "Beginner",
            dateOfBirth = "2000-06-15",
            age = 26,
            phoneNumber = "+60 12-111 2222",
            recoveryEmail = "backup@example.com"
        )
        assertTrue(adminSummary.isSuspended)
        assertEquals("Beginner", adminSummary.skillLevel)
        assertEquals(26, adminSummary.age)

        // Global Categories Firestore payload & deduplication/fallback
        val globalPayload = FirestorePayloadMapper.buildGlobalCategoriesMap(
            categories = listOf("  western ", "Asian", "asian", "Street Food", "All", "Seafood"),
            updatedAt = "TS_NOW"
        )
        assertEquals(FirestorePayloadMapper.GLOBAL_CATEGORIES_KEYS, globalPayload.keys)
        @Suppress("UNCHECKED_CAST")
        val cleanedList = globalPayload["categories"] as List<String>
        assertEquals(listOf("Western", "Asian", "Street Food", "Seafood"), cleanedList)

        val fallbackGlobal = RecipeRepository.mergeGlobalCategories(listOf("All", " ", "x"))
        assertEquals(RecipeRepository.DEFAULT_CATEGORIES, fallbackGlobal)
    }
}
