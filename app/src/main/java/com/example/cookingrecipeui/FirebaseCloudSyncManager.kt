package com.example.cookingrecipeui

import android.content.Context
import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

data class CloudSyncResult(
    val success: Boolean,
    val isNewAccount: Boolean = false,
    val recipesCount: Int = 0,
    val categoriesCount: Int = 0,
    val schedulesCount: Int = 0,
    val mistakesCount: Int = 0,
    val message: String = "",
    val role: String = UserPreferencesManager.ROLE_USER,
    val needsRoleSelection: Boolean = false
)

data class SharedLibraryRecipe(
    val id: String,
    val authorUid: String,
    val authorName: String,
    val authorRole: String,
    val authorAvatarBase64: String = "",
    val title: String,
    val category: String,
    val country: String,
    val prepTime: String,
    val calories: String,
    val description: String,
    val ingredients: List<String>,
    val steps: List<String>,
    val photoBase64: String = "",
    val imageUrl: String = "",
    val likesCount: Int = 0,
    val librarySource: String, // "CHEF_LIBRARY" or "COMMUNITY_LIBRARY"
    val isFeatured: Boolean = false,
    val updatedAtMs: Long = 0L
) {
    fun toLocalRecipe(isSaved: Boolean = false, customId: String? = null): Recipe {
        val resolvedTitle = title.ifBlank { "Untitled Dish" }
        val resolvedCategory = category.ifBlank { "Western" }
        return Recipe(
            id = customId ?: id,
            title = resolvedTitle,
            category = resolvedCategory,
            prepTime = prepTime.ifBlank { "25 min" },
            calories = calories.ifBlank { "420 kcal" },
            rating = if (librarySource == FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY) "4.9" else "4.8",
            chefName = authorName.ifBlank { "Chef" },
            description = description.ifBlank { "Shared via CookingRecipeUI library." },
            ingredients = ingredients.ifEmpty { listOf("Chef's choice ingredients") },
            steps = steps.ifEmpty { listOf("Prepare ingredients and cook to perfection.") },
            imageUri = imageUrl.takeIf { it.isNotBlank() },
            drawableResId = RecipeRepository.getFallbackDrawableForRecipe(resolvedTitle, resolvedCategory),
            isSaved = isSaved,
            country = country.ifBlank { "🌍 International" },
            authorUid = authorUid,
            authorRole = authorRole,
            authorAvatarBase64 = authorAvatarBase64,
            photoBase64 = photoBase64,
            likesCount = likesCount,
            librarySource = librarySource,
            isFeatured = isFeatured
        )
    }
}

data class AdminUserSummary(
    val uid: String,
    val displayName: String,
    val email: String,
    val role: String,
    val cookedCount: Int,
    val isSuspended: Boolean = false,
    val bio: String = "",
    val skillLevel: String = "",
    val dateOfBirth: String = "",
    val age: Int? = null,
    val phoneNumber: String = "",
    val recoveryEmail: String = "",
    val photoBase64: String = "",
    val photoUrl: String = ""
)

/**
 * Pure Kotlin document ID sanitizers and payload mappers matching `firestore.rules` 100%.
 * Kept independent of Android/Firebase runtime instances for unit testability.
 */
object FirestorePayloadMapper {

    val ALLOWED_DIETARY_MODES = setOf("All", "Halal", "Vegetarian", "Healthy")
    val ALLOWED_ROLES = setOf(
        UserPreferencesManager.ROLE_USER,
        UserPreferencesManager.ROLE_CHEF,
        UserPreferencesManager.ROLE_ADMIN
    )

    val USER_PROFILE_KEYS = setOf(
        "uid", "displayName", "email", "role", "isSuspended", "cookedCount", "dietaryMode",
        "voiceReadAloud", "defaultReminder", "lastCategory",
        "categoryOrder", "hiddenDefaultCategories",
        "bio", "skillLevel", "dateOfBirth", "age", "gender",
        "phoneNumber", "recoveryEmail", "photoBase64", "photoUrl",
        "createdAt", "updatedAt"
    )

    val RECIPE_KEYS = setOf(
        "id", "uid", "title", "category", "prepTime", "calories", "rating",
        "chefName", "description", "ingredients", "steps", "imageUri",
        "drawableResId", "isSaved", "country",
        "authorUid", "authorRole", "authorAvatarBase64", "photoBase64",
        "likesCount", "librarySource", "isFeatured",
        "createdAt", "updatedAt"
    )

    val PUBLIC_RECIPE_KEYS = setOf(
        "id", "authorUid", "authorName", "authorRole", "title", "category",
        "country", "prepTime", "calories", "description", "ingredients", "steps",
        "photoBase64", "imageUrl", "isFeatured", "createdAt", "updatedAt"
    )

    val GLOBAL_CATEGORIES_KEYS = setOf("categories", "updatedAt")

    val COMMUNITY_RECIPE_KEYS = setOf(
        "id", "authorUid", "authorName", "authorAvatarBase64", "title", "category",
        "country", "prepTime", "calories", "description", "ingredients", "steps",
        "photoBase64", "imageUrl", "likesCount", "createdAt", "updatedAt"
    )

    val CATEGORY_KEYS = setOf(
        "uid", "name", "subtitle", "iconKey", "emoji",
        "badgeBgHex", "accentHex", "aiDesigned", "createdAt", "updatedAt"
    )

    val MEAL_SCHEDULE_KEYS = setOf(
        "id", "uid", "recipeId", "recipeTitle", "scheduledTimeMillis",
        "remindOneDayEarly", "ingredients", "imageUri", "drawableResId",
        "createdAt", "updatedAt"
    )

    val COOKING_MISTAKE_KEYS = setOf(
        "uid", "issueType", "displayLabel", "recipeId", "recipeTitle",
        "stepIndex", "detail", "preventionTip", "count", "lastUpdatedMs", "createdAt"
    )

    fun sanitizeDocId(raw: String, prefix: String = "doc"): String {
        val cleaned = raw.trim()
            .replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
            .take(100)
        return if (cleaned.isNotBlank()) cleaned else "${prefix}_${raw.hashCode().toUInt()}"
    }

    fun categoryDocId(categoryName: String): String {
        val slug = categoryName.trim().lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(80)
        return if (slug.isNotBlank()) "cat_$slug" else "cat_${categoryName.hashCode().toUInt()}"
    }

    fun mistakeDocId(record: CookingMistakeRecord): String {
        val raw = "${record.issueType}_${record.recipeId}_${record.stepIndex}_${record.detail.lowercase()}"
        return "m_${sanitizeDocId(raw, "mistake").take(96)}"
    }

    fun normalizeRole(raw: String?, allowAdmin: Boolean = true): String {
        val upper = raw?.trim()?.uppercase().orEmpty()
        return when {
            upper == UserPreferencesManager.ROLE_CHEF -> UserPreferencesManager.ROLE_CHEF
            upper == UserPreferencesManager.ROLE_ADMIN && allowAdmin -> UserPreferencesManager.ROLE_ADMIN
            else -> UserPreferencesManager.ROLE_USER
        }
    }

    fun buildUserProfileMap(
        uid: String,
        displayName: String,
        email: String,
        cookedCount: Int,
        dietaryMode: String,
        voiceReadAloud: Boolean,
        defaultReminder: String,
        lastCategory: String,
        categoryOrder: List<String>,
        hiddenDefaultCategories: List<String>,
        createdAt: Any,
        updatedAt: Any,
        profileDetails: UserProfileDetails = UserProfileDetails(),
        role: String = UserPreferencesManager.ROLE_USER,
        isSuspended: Boolean = false
    ): Map<String, Any?> {
        val safeDietary = if (dietaryMode in ALLOWED_DIETARY_MODES) dietaryMode else "All"
        val safeRole = normalizeRole(role, allowAdmin = true)
        val cleanDob = profileDetails.dateOfBirth.trim().take(20)
        val safeAge = (if (cleanDob.isNotEmpty()) ProfileDataValidator.calculateAgeFromDob(cleanDob) else null)
            ?: profileDetails.age?.coerceIn(0, 150)
        return mapOf(
            "uid" to uid,
            "displayName" to displayName.trim().ifBlank { "Home Chef" }.take(80),
            "email" to email.trim().ifBlank { "chef@cookingapp.io" }.take(160),
            "role" to safeRole,
            "isSuspended" to isSuspended,
            "cookedCount" to cookedCount.coerceIn(0, 100_000),
            "dietaryMode" to safeDietary,
            "voiceReadAloud" to voiceReadAloud,
            "defaultReminder" to defaultReminder.trim().ifBlank { UserPreferencesManager.DEFAULT_REMINDER }.take(40),
            "lastCategory" to lastCategory.trim().ifBlank { UserPreferencesManager.DEFAULT_CATEGORY }.take(40),
            "categoryOrder" to categoryOrder.map { it.trim().take(40) }.filter { it.isNotBlank() }.distinct().take(60),
            "hiddenDefaultCategories" to hiddenDefaultCategories.map { it.trim().lowercase().take(40) }.filter { it.isNotBlank() }.distinct().take(30),
            "bio" to profileDetails.bio.trim().take(200),
            "skillLevel" to profileDetails.skillLevel.trim().ifBlank { UserPreferencesManager.DEFAULT_SKILL_LEVEL }.take(40),
            "dateOfBirth" to cleanDob,
            "age" to safeAge,
            "gender" to profileDetails.gender.trim().ifBlank { UserPreferencesManager.DEFAULT_GENDER }.take(30),
            "phoneNumber" to profileDetails.phoneNumber.trim().take(30),
            "recoveryEmail" to profileDetails.recoveryEmail.trim().take(160),
            "photoBase64" to profileDetails.photoBase64.trim().takeIf { it.isNotBlank() }?.take(ProfilePhotoCodec.MAX_BASE64_LENGTH),
            "photoUrl" to profileDetails.photoUrl.trim().takeIf { it.isNotBlank() }?.take(1000),
            "createdAt" to createdAt,
            "updatedAt" to updatedAt
        )
    }

    fun buildRecipeMap(
        uid: String,
        recipe: Recipe,
        createdAt: Any,
        updatedAt: Any
    ): Pair<String, Map<String, Any?>> {
        val docId = sanitizeDocId(recipe.id, "recipe")
        val map = mapOf(
            "id" to docId,
            "uid" to uid,
            "title" to recipe.title.trim().ifBlank { "Untitled Dish" }.take(180),
            "category" to recipe.category.trim().ifBlank { "Western" }.take(40),
            "prepTime" to recipe.prepTime.trim().take(60),
            "calories" to recipe.calories.trim().take(60),
            "rating" to recipe.rating.trim().take(20),
            "chefName" to recipe.chefName.trim().take(80),
            "description" to recipe.description.trim().take(2000),
            "ingredients" to recipe.ingredients.map { it.trim().take(200) }.filter { it.isNotBlank() }.take(120),
            "steps" to recipe.steps.map { it.trim().take(500) }.filter { it.isNotBlank() }.take(120),
            "imageUri" to recipe.imageUri?.trim()?.takeIf { it.isNotBlank() }?.take(1000),
            "drawableResId" to recipe.drawableResId,
            "isSaved" to recipe.isSaved,
            "country" to recipe.country.trim().ifBlank { "🌍 International" }.take(80),
            "authorUid" to recipe.authorUid.trim().takeIf { it.isNotBlank() }?.take(128),
            "authorRole" to recipe.authorRole.trim().takeIf { it.isNotBlank() }?.take(20),
            "authorAvatarBase64" to recipe.authorAvatarBase64.trim().takeIf { it.isNotBlank() }?.take(ProfilePhotoCodec.MAX_BASE64_LENGTH),
            "photoBase64" to recipe.photoBase64.trim().takeIf { it.isNotBlank() }?.take(ProfilePhotoCodec.MAX_BASE64_LENGTH),
            "likesCount" to recipe.likesCount.coerceIn(0, 1_000_000),
            "librarySource" to recipe.librarySource.trim().takeIf { it.isNotBlank() }?.take(40),
            "isFeatured" to recipe.isFeatured,
            "createdAt" to createdAt,
            "updatedAt" to updatedAt
        )
        return docId to map
    }

    fun buildPublicRecipeMap(
        authorUid: String,
        authorName: String,
        authorRole: String,
        recipe: Recipe,
        photoBase64: String?,
        createdAt: Any,
        updatedAt: Any,
        isFeatured: Boolean = recipe.isFeatured
    ): Pair<String, Map<String, Any?>> {
        val docId = sanitizeDocId(recipe.id, "chef_menu")
        val safeAuthorRole = if (authorRole.equals(UserPreferencesManager.ROLE_ADMIN, ignoreCase = true)) {
            UserPreferencesManager.ROLE_ADMIN
        } else {
            UserPreferencesManager.ROLE_CHEF
        }
        val remoteUrl = recipe.imageUri?.trim()?.takeIf {
            it.startsWith("http://") || it.startsWith("https://")
        }?.take(1000)
        val cleanBase64 = (photoBase64?.takeIf { it.isNotBlank() } ?: recipe.photoBase64.takeIf { it.isNotBlank() })
            ?.trim()?.take(ProfilePhotoCodec.MAX_BASE64_LENGTH)
        val map = mapOf(
            "id" to docId,
            "authorUid" to authorUid.trim().take(128),
            "authorName" to authorName.trim().ifBlank { "Verified Chef" }.take(80),
            "authorRole" to safeAuthorRole,
            "title" to recipe.title.trim().ifBlank { "Chef Special" }.take(180),
            "category" to recipe.category.trim().ifBlank { "Western" }.take(40),
            "country" to recipe.country.trim().ifBlank { "🌍 International" }.take(80),
            "prepTime" to recipe.prepTime.trim().ifBlank { "25 min" }.take(60),
            "calories" to recipe.calories.trim().ifBlank { "450 kcal" }.take(60),
            "description" to recipe.description.trim().take(2000),
            "ingredients" to recipe.ingredients.map { it.trim().take(200) }.filter { it.isNotBlank() }.take(120),
            "steps" to recipe.steps.map { it.trim().take(500) }.filter { it.isNotBlank() }.take(120),
            "photoBase64" to cleanBase64,
            "imageUrl" to remoteUrl,
            "isFeatured" to isFeatured,
            "createdAt" to createdAt,
            "updatedAt" to updatedAt
        )
        return docId to map
    }

    fun buildGlobalCategoriesMap(
        categories: List<String>,
        updatedAt: Any
    ): Map<String, Any> {
        val cleaned = categories.mapNotNull { RecipeRepository.normalizeCategoryLabel(it) }
            .distinctBy { it.lowercase() }
            .take(60)
            .ifEmpty { RecipeRepository.DEFAULT_CATEGORIES }
        return mapOf(
            "categories" to cleaned,
            "updatedAt" to updatedAt
        )
    }

    fun buildCommunityRecipeMap(
        authorUid: String,
        authorName: String,
        authorAvatarBase64: String?,
        recipe: Recipe,
        photoBase64: String?,
        likesCount: Int,
        createdAt: Any,
        updatedAt: Any
    ): Pair<String, Map<String, Any?>> {
        val docId = sanitizeDocId(recipe.id, "community_dish")
        val remoteUrl = recipe.imageUri?.trim()?.takeIf {
            it.startsWith("http://") || it.startsWith("https://")
        }?.take(1000)
        val cleanBase64 = (photoBase64?.takeIf { it.isNotBlank() } ?: recipe.photoBase64.takeIf { it.isNotBlank() })
            ?.trim()?.take(ProfilePhotoCodec.MAX_BASE64_LENGTH)
        val cleanAvatar = authorAvatarBase64?.trim()?.takeIf { it.isNotBlank() }?.take(ProfilePhotoCodec.MAX_BASE64_LENGTH)
        val map = mapOf(
            "id" to docId,
            "authorUid" to authorUid.trim().take(128),
            "authorName" to authorName.trim().ifBlank { "Home Cook" }.take(80),
            "authorAvatarBase64" to cleanAvatar,
            "title" to recipe.title.trim().ifBlank { "Homemade Dish" }.take(180),
            "category" to recipe.category.trim().ifBlank { "Western" }.take(40),
            "country" to recipe.country.trim().ifBlank { "🌍 International" }.take(80),
            "prepTime" to recipe.prepTime.trim().ifBlank { "25 min" }.take(60),
            "calories" to recipe.calories.trim().ifBlank { "420 kcal" }.take(60),
            "description" to recipe.description.trim().take(2000),
            "ingredients" to recipe.ingredients.map { it.trim().take(200) }.filter { it.isNotBlank() }.take(120),
            "steps" to recipe.steps.map { it.trim().take(500) }.filter { it.isNotBlank() }.take(120),
            "photoBase64" to cleanBase64,
            "imageUrl" to remoteUrl,
            "likesCount" to likesCount.coerceIn(0, 1_000_000),
            "createdAt" to createdAt,
            "updatedAt" to updatedAt
        )
        return docId to map
    }

    fun buildCategoryMap(
        uid: String,
        meta: CategoryVisualMeta,
        createdAt: Any,
        updatedAt: Any
    ): Pair<String, Map<String, Any?>> {
        val docId = categoryDocId(meta.name)
        val map = mapOf(
            "uid" to uid,
            "name" to meta.name.trim().ifBlank { "Custom" }.take(40),
            "subtitle" to meta.subtitle.trim().take(120),
            "iconKey" to meta.iconKey.trim().ifBlank { "custom_ai" }.take(40),
            "emoji" to meta.emoji.trim().take(16),
            "badgeBgHex" to meta.badgeBgHex.trim().ifBlank { "#EDF4EE" }.take(16),
            "accentHex" to meta.accentHex.trim().ifBlank { "#1E5631" }.take(16),
            "aiDesigned" to meta.aiDesigned,
            "createdAt" to createdAt,
            "updatedAt" to updatedAt
        )
        return docId to map
    }

    fun buildMealScheduleMap(
        uid: String,
        meal: ScheduledMeal,
        createdAt: Any,
        updatedAt: Any
    ): Pair<String, Map<String, Any?>> {
        val docId = sanitizeDocId(meal.id, "meal")
        val map = mapOf(
            "id" to docId,
            "uid" to uid,
            "recipeId" to meal.recipeId.trim().ifBlank { docId }.take(120),
            "recipeTitle" to meal.recipeTitle.trim().ifBlank { "Scheduled Meal" }.take(180),
            "scheduledTimeMillis" to meal.scheduledTimeMillis.coerceAtLeast(1L),
            "remindOneDayEarly" to meal.remindOneDayEarly,
            "ingredients" to meal.ingredients.map { it.trim().take(200) }.filter { it.isNotBlank() }.take(120),
            "imageUri" to meal.imageUri?.trim()?.takeIf { it.isNotBlank() }?.take(1000),
            "drawableResId" to meal.drawableResId,
            "createdAt" to createdAt,
            "updatedAt" to updatedAt
        )
        return docId to map
    }

    fun buildCookingMistakeMap(
        uid: String,
        record: CookingMistakeRecord,
        createdAt: Any
    ): Pair<String, Map<String, Any?>> {
        val docId = mistakeDocId(record)
        val map = mapOf(
            "uid" to uid,
            "issueType" to record.issueType.trim().ifBlank { "GENERAL" }.take(60),
            "displayLabel" to record.displayLabel.trim().ifBlank { "Cooking Tip" }.take(120),
            "recipeId" to record.recipeId.trim().ifBlank { "global" }.take(120),
            "recipeTitle" to record.recipeTitle.trim().ifBlank { "your dish" }.take(180),
            "stepIndex" to record.stepIndex.coerceAtLeast(0),
            "detail" to record.detail.trim().take(200),
            "preventionTip" to record.preventionTip.trim().ifBlank { "Taste and adjust gradually." }.take(500),
            "count" to record.count.coerceIn(1, 10_000),
            "lastUpdatedMs" to record.lastUpdatedMs.coerceAtLeast(1L),
            "createdAt" to createdAt
        )
        return docId to map
    }

    fun friendlyFirestoreError(error: Throwable?): String {
        val code = (error as? FirebaseFirestoreException)?.code?.name.orEmpty()
        val msg = error?.message.orEmpty()
        return when {
            code == "PERMISSION_DENIED" || "PERMISSION_DENIED" in msg ->
                "Cloud sync blocked by Firestore Rules. Publish the latest firestore.rules in Firebase Console → Firestore Database → Rules."
            code == "UNAVAILABLE" || "UNAVAILABLE" in msg || "OFFLINE" in msg ->
                "Offline mode: changes are saved locally and will sync automatically when online."
            code == "NOT_FOUND" || "database (default) does not exist" in msg.lowercase() ->
                "Cloud Firestore database is not created yet in Firebase Console → Firestore Database."
            else -> msg.takeIf { it.isNotBlank() } ?: "Could not reach Cloud Firestore right now."
        }
    }
}

/**
 * Per-user Cloud Firestore sync manager + Shared Chef Library (`publicRecipes`) &
 * User-to-User Community Share Library (`communityRecipes`) + Admin RBAC tools.
 */
object FirebaseCloudSyncManager {

    private const val TAG = "FirebaseCloudSync"
    private const val COLLECTION_USERS = "users"
    const val COLLECTION_PUBLIC_RECIPES = "publicRecipes"
    const val COLLECTION_COMMUNITY_RECIPES = "communityRecipes"
    private const val COLLECTION_SYSTEM_CONFIG = "systemConfig"
    private const val DOC_GLOBAL_CATEGORIES = "globalCategories"

    const val SOURCE_LOCAL = "LOCAL"
    const val SOURCE_CHEF_LIBRARY = "CHEF_LIBRARY"
    const val SOURCE_COMMUNITY_LIBRARY = "COMMUNITY_LIBRARY"

    private const val SUB_RECIPES = "recipes"
    private const val SUB_CATEGORIES = "categories"
    private const val SUB_MEAL_SCHEDULES = "mealSchedules"
    private const val SUB_COOKING_MISTAKES = "cookingMistakes"
    private const val PREFS_COMMUNITY_LIKES = "community_likes_prefs"
    private const val KEY_LIKED_IDS = "liked_community_recipe_ids"

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var isApplyingCloudPull: Boolean = false
        private set

    @Volatile
    private var lastAutoSyncTimeMs: Long = 0L

    private const val AUTO_SYNC_MIN_INTERVAL_MS = 30_000L

    // Caches original createdAt per Firestore path so updates always satisfy immutableUidAndCreatedAt()
    private val knownCreatedAt = ConcurrentHashMap<String, Timestamp>()
    // Caches authoritative isSuspended per UID so profile sync never attempts to self-unsuspend
    private val knownIsSuspended = ConcurrentHashMap<String, Boolean>()

    private fun firestoreOrNull(): FirebaseFirestore? {
        return try {
            FirebaseFirestore.getInstance()
        } catch (_: Throwable) {
            null
        }
    }

    private fun userRootRef(uid: String): DocumentReference? {
        return firestoreOrNull()?.collection(COLLECTION_USERS)?.document(uid)
    }

    // =========================================================================
    // Sign-In Sync & Role Resolution
    // =========================================================================

    /**
     * Pulls strictly the signed-in verified user's cloud data into local storage,
     * OR seeds the cloud bucket if this is a brand-new account.
     *
     * When [isGoogleSignIn] is true and [preferredRole] is null on a brand-new account
     * without a stored role in Firestore, returns `needsRoleSelection = true` before creating
     * `users/{uid}` so the user can choose User vs. Chef once without violating immutable role rules.
     */
    suspend fun syncOnSignIn(
        context: Context,
        preferredRole: String? = null,
        isGoogleSignIn: Boolean = false
    ): CloudSyncResult {
        val appContext = context.applicationContext
        val user = FirebaseAuthHelper.currentVerifiedUser()
            ?: return CloudSyncResult(
                success = false,
                message = "Sign in with a verified account to enable cloud sync."
            )
        val uid = user.uid
        val rootRef = userRootRef(uid)
            ?: return CloudSyncResult(success = false, message = "Cloud Firestore is unavailable.")

        return try {
            val profileSnap = rootRef.get().await()
            val recipesSnap = rootRef.collection(SUB_RECIPES).get().await()
            val categoriesSnap = rootRef.collection(SUB_CATEGORIES).get().await()
            val schedulesSnap = rootRef.collection(SUB_MEAL_SCHEDULES).get().await()
            val mistakesSnap = rootRef.collection(SUB_COOKING_MISTAKES).get().await()

            val hasExistingCloudData = profileSnap.exists() || !recipesSnap.isEmpty

            if (hasExistingCloudData) {
                knownCreatedAt.clear()
                profileSnap.getTimestamp("createdAt")?.let { knownCreatedAt[rootRef.path] = it }
                knownIsSuspended[uid] = profileSnap.getBoolean("isSuspended") == true

                val cloudRecipes = recipesSnap.documents.mapNotNull { doc ->
                    doc.getTimestamp("createdAt")?.let { knownCreatedAt[doc.reference.path] = it }
                    val title = doc.getString("title")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val category = doc.getString("category")?.takeIf { it.isNotBlank() } ?: "Western"
                    val ingredients = (doc.get("ingredients") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                    val steps = (doc.get("steps") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                    val rawDrawable = (doc.get("drawableResId") as? Number)?.toInt()
                    Recipe(
                        id = doc.getString("id") ?: doc.id,
                        title = title,
                        category = category,
                        prepTime = doc.getString("prepTime") ?: "20 min",
                        calories = doc.getString("calories") ?: "400 kcal",
                        rating = doc.getString("rating") ?: "4.8",
                        chefName = doc.getString("chefName") ?: "Home Chef",
                        description = doc.getString("description") ?: "",
                        ingredients = ingredients,
                        steps = steps,
                        imageUri = doc.getString("imageUri"),
                        drawableResId = rawDrawable ?: RecipeRepository.getFallbackDrawableForRecipe(title, category),
                        isSaved = doc.getBoolean("isSaved") ?: false,
                        country = doc.getString("country") ?: "🌍 International",
                        authorUid = doc.getString("authorUid").orEmpty(),
                        authorRole = doc.getString("authorRole").orEmpty(),
                        authorAvatarBase64 = doc.getString("authorAvatarBase64").orEmpty(),
                        photoBase64 = doc.getString("photoBase64").orEmpty(),
                        likesCount = (doc.get("likesCount") as? Number)?.toInt() ?: 0,
                        librarySource = doc.getString("librarySource").orEmpty(),
                        isFeatured = doc.getBoolean("isFeatured") ?: false
                    )
                }

                val cloudMetaMap = LinkedHashMap<String, CategoryVisualMeta>()
                categoriesSnap.documents.forEach { doc ->
                    doc.getTimestamp("createdAt")?.let { knownCreatedAt[doc.reference.path] = it }
                    val name = doc.getString("name")?.takeIf { it.isNotBlank() } ?: return@forEach
                    cloudMetaMap[name.lowercase()] = CategoryVisualMeta(
                        name = name,
                        subtitle = doc.getString("subtitle") ?: "$name specialties",
                        iconKey = doc.getString("iconKey") ?: "custom_ai",
                        emoji = doc.getString("emoji") ?: "",
                        badgeBgHex = doc.getString("badgeBgHex") ?: "#EDF4EE",
                        accentHex = doc.getString("accentHex") ?: "#1E5631",
                        aiDesigned = doc.getBoolean("aiDesigned") ?: false
                    )
                }

                val cloudSchedules = schedulesSnap.documents.mapNotNull { doc ->
                    doc.getTimestamp("createdAt")?.let { knownCreatedAt[doc.reference.path] = it }
                    val recipeId = doc.getString("recipeId") ?: return@mapNotNull null
                    val recipeTitle = doc.getString("recipeTitle") ?: return@mapNotNull null
                    val timeMs = (doc.get("scheduledTimeMillis") as? Number)?.toLong() ?: return@mapNotNull null
                    val ingredients = (doc.get("ingredients") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                    ScheduledMeal(
                        id = doc.getString("id") ?: doc.id,
                        recipeId = recipeId,
                        recipeTitle = recipeTitle,
                        scheduledTimeMillis = timeMs,
                        remindOneDayEarly = doc.getBoolean("remindOneDayEarly") ?: true,
                        ingredients = ingredients,
                        imageUri = doc.getString("imageUri"),
                        drawableResId = (doc.get("drawableResId") as? Number)?.toInt()
                    )
                }

                val cloudMistakes = mistakesSnap.documents.mapNotNull { doc ->
                    doc.getTimestamp("createdAt")?.let { knownCreatedAt[doc.reference.path] = it }
                    val issueType = doc.getString("issueType") ?: return@mapNotNull null
                    val displayLabel = doc.getString("displayLabel") ?: issueType
                    val preventionTip = doc.getString("preventionTip") ?: return@mapNotNull null
                    CookingMistakeRecord(
                        issueType = issueType,
                        displayLabel = displayLabel,
                        recipeId = doc.getString("recipeId") ?: "global",
                        recipeTitle = doc.getString("recipeTitle") ?: "your dish",
                        stepIndex = (doc.get("stepIndex") as? Number)?.toInt() ?: 0,
                        detail = doc.getString("detail") ?: "",
                        preventionTip = preventionTip,
                        count = (doc.get("count") as? Number)?.toInt() ?: 1,
                        lastUpdatedMs = (doc.get("lastUpdatedMs") as? Number)?.toLong() ?: System.currentTimeMillis()
                    )
                }

                val cloudDisplayName = profileSnap.getString("displayName")
                    ?.takeIf { it.isNotBlank() }
                    ?: AuthInputValidator.deriveDisplayName(user.displayName, user.email)
                val cloudEmail = profileSnap.getString("email")
                    ?.takeIf { it.isNotBlank() }
                    ?: user.email.orEmpty()
                val rawCloudRole = profileSnap.getString("role")?.takeIf { it.isNotBlank() }
                val pendingRole = UserPreferencesManager.consumePendingRoleForEmail(appContext, cloudEmail)
                val rememberedRole = UserPreferencesManager.getRememberedRoleForAccount(appContext, uid, cloudEmail)
                val isFixedAdmin = FirebaseAuthHelper.isFixedAdminEmail(cloudEmail) ||
                    UserPreferencesManager.isBuiltInAdminSession(appContext)
                val resolvedRole = when {
                    isFixedAdmin -> UserPreferencesManager.ROLE_ADMIN
                    rawCloudRole != null -> FirestorePayloadMapper.normalizeRole(rawCloudRole, allowAdmin = true)
                    !preferredRole.isNullOrBlank() -> FirestorePayloadMapper.normalizeRole(preferredRole, allowAdmin = false)
                    !pendingRole.isNullOrBlank() -> FirestorePayloadMapper.normalizeRole(pendingRole, allowAdmin = false)
                    !rememberedRole.isNullOrBlank() -> FirestorePayloadMapper.normalizeRole(rememberedRole, allowAdmin = true)
                    else -> UserPreferencesManager.ROLE_USER
                }
                // Existing accounts NEVER get prompted to pick a role again on Login;
                // persist the resolved role both locally per account and in Firestore.
                UserPreferencesManager.saveRememberedRoleForAccount(appContext, uid, cloudEmail, resolvedRole)

                val cloudCookedCount = (profileSnap.get("cookedCount") as? Number)?.toInt() ?: 0
                val cloudDietary = profileSnap.getString("dietaryMode") ?: UserPreferencesManager.DEFAULT_DIETARY_MODE
                val cloudVoice = profileSnap.getBoolean("voiceReadAloud") ?: UserPreferencesManager.DEFAULT_VOICE_READ_ALOUD
                val cloudReminder = profileSnap.getString("defaultReminder") ?: UserPreferencesManager.DEFAULT_REMINDER
                val cloudLastCategory = profileSnap.getString("lastCategory") ?: UserPreferencesManager.DEFAULT_CATEGORY
                val cloudCategoryOrder = (profileSnap.get("categoryOrder") as? List<*>)
                    ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotBlank() } }
                    ?: emptyList()
                val cloudHiddenDefaults = (profileSnap.get("hiddenDefaultCategories") as? List<*>)
                    ?.mapNotNull { it?.toString()?.trim()?.lowercase()?.takeIf { s -> s.isNotBlank() } }
                    ?.toSet()
                    ?: emptySet()

                val cloudProfileDetails = UserProfileDetails(
                    bio = profileSnap.getString("bio").orEmpty(),
                    skillLevel = profileSnap.getString("skillLevel")
                        ?.takeIf { it.isNotBlank() }
                        ?: UserPreferencesManager.DEFAULT_SKILL_LEVEL,
                    dateOfBirth = profileSnap.getString("dateOfBirth").orEmpty(),
                    age = (profileSnap.get("age") as? Number)?.toInt(),
                    gender = profileSnap.getString("gender")
                        ?.takeIf { it.isNotBlank() }
                        ?: UserPreferencesManager.DEFAULT_GENDER,
                    phoneNumber = profileSnap.getString("phoneNumber").orEmpty(),
                    recoveryEmail = profileSnap.getString("recoveryEmail").orEmpty(),
                    photoBase64 = profileSnap.getString("photoBase64").orEmpty(),
                    photoUrl = profileSnap.getString("photoUrl")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.photoUrl?.toString().orEmpty()
                )

                val defaultLower = RecipeRepository.DEFAULT_CATEGORIES.map { it.lowercase() }.toSet()
                val customCategories = LinkedHashSet<String>()
                cloudCategoryOrder.forEach { cat ->
                    if (cat.lowercase() !in defaultLower) customCategories.add(cat)
                }
                cloudMetaMap.values.forEach { meta ->
                    if (meta.name.lowercase() !in defaultLower) customCategories.add(meta.name)
                }

                isApplyingCloudPull = true
                try {
                    RecipeRepository.applyCloudSnapshot(
                        context = appContext,
                        userName = cloudDisplayName,
                        userEmail = cloudEmail,
                        cookedCount = cloudCookedCount,
                        recipes = cloudRecipes,
                        customCategories = customCategories.toList(),
                        categoryOrder = cloudCategoryOrder,
                        categoryMetaMap = cloudMetaMap,
                        hiddenDefaultCategories = cloudHiddenDefaults
                    )
                    UserPreferencesManager.applyCloudPreferences(
                        context = appContext,
                        chefName = cloudDisplayName,
                        dietaryMode = cloudDietary,
                        voiceEnabled = cloudVoice,
                        defaultReminder = cloudReminder,
                        lastCategory = cloudLastCategory,
                        profileDetails = cloudProfileDetails,
                        userRole = resolvedRole
                    )
                    MealScheduleRepository.applyCloudSchedules(appContext, cloudSchedules)
                    CookingMistakeLearner.applyCloudRecords(appContext, cloudMistakes)
                } finally {
                    isApplyingCloudPull = false
                }

                // If profile doc didn't exist yet or legacy doc lacked role, backfill it silently
                if (!profileSnap.exists() || rawCloudRole == null) {
                    try {
                        pushProfileNow(appContext, uid, cloudDisplayName, cloudEmail)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Backfill profile role failed: ${t.message}")
                    }
                }

                lastAutoSyncTimeMs = System.currentTimeMillis()
                CloudSyncResult(
                    success = true,
                    isNewAccount = false,
                    recipesCount = cloudRecipes.size,
                    categoriesCount = cloudMetaMap.size,
                    schedulesCount = cloudSchedules.size,
                    mistakesCount = cloudMistakes.size,
                    message = "Synced ${cloudRecipes.size} recipes from your cloud account.",
                    role = resolvedRole,
                    needsRoleSelection = false
                )
            } else {
                // Brand-new Firebase user (no profile or recipes exist in Firestore yet)
                val displayName = AuthInputValidator.deriveDisplayName(user.displayName, user.email)
                val email = user.email.orEmpty()
                val isFixedAdmin = FirebaseAuthHelper.isFixedAdminEmail(email) ||
                    UserPreferencesManager.isBuiltInAdminSession(appContext)
                val pendingRole = UserPreferencesManager.consumePendingRoleForEmail(appContext, email)
                val rememberedRole = UserPreferencesManager.getRememberedRoleForAccount(appContext, uid, email)
                val resolvedInitialRole = if (isFixedAdmin) {
                    UserPreferencesManager.ROLE_ADMIN
                } else {
                    preferredRole?.takeIf { it.isNotBlank() }
                        ?: pendingRole?.takeIf { it.isNotBlank() }
                        ?: rememberedRole?.takeIf { it.isNotBlank() }
                }

                if (resolvedInitialRole == null && isGoogleSignIn) {
                    // Brand-new Google user who clicked Login directly without registering:
                    // ask ONCE, then persist both locally and to Firestore.
                    UserPreferencesManager.saveUserRoleLocalOnly(appContext, UserPreferencesManager.ROLE_USER)
                    return CloudSyncResult(
                        success = true,
                        isNewAccount = true,
                        role = UserPreferencesManager.ROLE_USER,
                        needsRoleSelection = true,
                        message = "Please choose your role to finish setting up your account."
                    )
                }

                val finalRole = FirestorePayloadMapper.normalizeRole(
                    resolvedInitialRole,
                    allowAdmin = isFixedAdmin
                )
                UserPreferencesManager.saveUserRoleLocalOnly(appContext, finalRole)
                UserPreferencesManager.saveRememberedRoleForAccount(appContext, uid, email, finalRole)
                lastAutoSyncTimeMs = System.currentTimeMillis()
                pushFullSnapshotNow(appContext, uid, displayName, email).copy(
                    role = finalRole,
                    needsRoleSelection = false
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "syncOnSignIn failed: ${t.message}", t)
            val isFixedAdmin = FirebaseAuthHelper.isFixedAdminEmail(user.email) ||
                UserPreferencesManager.isBuiltInAdminSession(appContext)
            val fallbackRole = if (isFixedAdmin) {
                UserPreferencesManager.ROLE_ADMIN
            } else {
                preferredRole?.takeIf { it.isNotBlank() }
                    ?.let { FirestorePayloadMapper.normalizeRole(it, allowAdmin = false) }
                    ?: UserPreferencesManager.getRememberedRoleForAccount(appContext, uid, user.email)
                    ?: UserPreferencesManager.getUserRole(appContext)
            }
            UserPreferencesManager.saveUserRoleLocalOnly(appContext, fallbackRole)
            UserPreferencesManager.saveRememberedRoleForAccount(appContext, uid, user.email, fallbackRole)
            CloudSyncResult(
                success = false,
                message = FirestorePayloadMapper.friendlyFirestoreError(t),
                role = fallbackRole,
                needsRoleSelection = false
            )
        }
    }

    /**
     * Finalizes a brand-new Google user's one-time role choice (`USER` or `CHEF`) and creates/updates
     * their Firestore profile + initial cookbook snapshot.
     */
    suspend fun completeInitialRoleSetup(context: Context, chosenRole: String): CloudSyncResult {
        val appContext = context.applicationContext
        val safeRole = FirestorePayloadMapper.normalizeRole(chosenRole, allowAdmin = false)
        UserPreferencesManager.saveUserRoleLocalOnly(appContext, safeRole)
        val user = FirebaseAuthHelper.currentVerifiedUser()
            ?: return CloudSyncResult(success = false, role = safeRole, message = "Sign in first.")
        val displayName = UserPreferencesManager.getChefName(appContext)
            .takeIf { it.isNotBlank() && it != UserPreferencesManager.DEFAULT_CHEF_NAME }
            ?: AuthInputValidator.deriveDisplayName(user.displayName, user.email)
        val email = user.email.orEmpty()
        // Persist immediately per-account so this user is NEVER asked again even if offline
        UserPreferencesManager.saveRememberedRoleForAccount(appContext, user.uid, email, safeRole)
        return try {
            val res = pushFullSnapshotNow(appContext, user.uid, displayName, email).copy(
                role = safeRole,
                needsRoleSelection = false
            )
            lastAutoSyncTimeMs = System.currentTimeMillis()
            res
        } catch (t: Throwable) {
            Log.w(TAG, "completeInitialRoleSetup failed: ${t.message}", t)
            CloudSyncResult(
                success = false,
                role = safeRole,
                needsRoleSelection = false,
                message = FirestorePayloadMapper.friendlyFirestoreError(t)
            )
        }
    }

    /**
     * Refreshes the signed-in user's role from Firestore `users/{uid}` (e.g., if an Admin promoted
     * them to CHEF or assigned ADMIN in Firebase Console).
     */
    suspend fun refreshCurrentUserRole(context: Context): String {
        val appContext = context.applicationContext
        if (UserPreferencesManager.isBuiltInAdminSession(appContext)) {
            UserPreferencesManager.saveUserRoleLocalOnly(appContext, UserPreferencesManager.ROLE_ADMIN)
            return UserPreferencesManager.ROLE_ADMIN
        }
        val user = FirebaseAuthHelper.currentVerifiedUser()
            ?: return UserPreferencesManager.getUserRole(appContext)
        if (FirebaseAuthHelper.isFixedAdminEmail(user.email)) {
            UserPreferencesManager.saveUserRoleLocalOnly(appContext, UserPreferencesManager.ROLE_ADMIN)
            return UserPreferencesManager.ROLE_ADMIN
        }
        return try {
            val snap = userRootRef(user.uid)?.get()?.await()
            val remoteRole = snap?.getString("role")?.takeIf { it.isNotBlank() }
            if (remoteRole != null) {
                val normalized = FirestorePayloadMapper.normalizeRole(remoteRole, allowAdmin = true)
                UserPreferencesManager.saveUserRoleLocalOnly(appContext, normalized)
                normalized
            } else {
                UserPreferencesManager.getUserRole(appContext)
            }
        } catch (_: Throwable) {
            UserPreferencesManager.getUserRole(appContext)
        }
    }

    // =========================================================================
    // Shared Public Chef Library (`publicRecipes`)
    // =========================================================================

    suspend fun fetchPublicRecipes(): Result<List<SharedLibraryRecipe>> {
        val db = firestoreOrNull()
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))
        return try {
            val snap = db.collection(COLLECTION_PUBLIC_RECIPES)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(100)
                .get()
                .await()
            val items = snap.documents.mapNotNull { doc ->
                val title = doc.getString("title")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                SharedLibraryRecipe(
                    id = doc.getString("id") ?: doc.id,
                    authorUid = doc.getString("authorUid").orEmpty(),
                    authorName = doc.getString("authorName")?.ifBlank { "Verified Chef" } ?: "Verified Chef",
                    authorRole = doc.getString("authorRole") ?: UserPreferencesManager.ROLE_CHEF,
                    title = title,
                    category = doc.getString("category")?.ifBlank { "Western" } ?: "Western",
                    country = doc.getString("country")?.ifBlank { "🌍 International" } ?: "🌍 International",
                    prepTime = doc.getString("prepTime")?.ifBlank { "25 min" } ?: "25 min",
                    calories = doc.getString("calories")?.ifBlank { "450 kcal" } ?: "450 kcal",
                    description = doc.getString("description").orEmpty(),
                    ingredients = (doc.get("ingredients") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList(),
                    steps = (doc.get("steps") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList(),
                    photoBase64 = doc.getString("photoBase64").orEmpty(),
                    imageUrl = doc.getString("imageUrl").orEmpty(),
                    likesCount = 0,
                    librarySource = SOURCE_CHEF_LIBRARY,
                    isFeatured = doc.getBoolean("isFeatured") ?: false,
                    updatedAtMs = doc.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                )
            }.sortedWith(
                compareByDescending<SharedLibraryRecipe> { it.isFeatured }
                    .thenByDescending { it.updatedAtMs }
            )
            Result.success(items)
        } catch (t: Throwable) {
            Log.w(TAG, "fetchPublicRecipes failed: ${t.message}", t)
            Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
        }
    }

    suspend fun countChefPublishedMenus(uid: String): Int {
        if (uid.isBlank()) return 0
        val db = firestoreOrNull() ?: return 0
        return try {
            val snap = db.collection(COLLECTION_PUBLIC_RECIPES)
                .whereEqualTo("authorUid", uid)
                .get()
                .await()
            snap.size()
        } catch (_: Throwable) {
            0
        }
    }

    suspend fun publishPublicRecipe(
        context: Context,
        recipe: Recipe,
        photoBase64Override: String? = null
    ): Result<String> {
        val appContext = context.applicationContext
        val user = FirebaseAuthHelper.currentVerifiedUser()
            ?: return Result.failure(IllegalStateException("Please sign in with a verified Chef account first."))
        val role = UserPreferencesManager.getUserRole(appContext)
        if (role != UserPreferencesManager.ROLE_CHEF && role != UserPreferencesManager.ROLE_ADMIN) {
            return Result.failure(IllegalStateException("Only Chef or Admin accounts can publish to the Chef Library."))
        }
        val db = firestoreOrNull()
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))

        val currentDisplayName = UserPreferencesManager.getChefName(appContext)
            .takeIf { it.isNotBlank() && it != UserPreferencesManager.DEFAULT_CHEF_NAME }
            ?: AuthInputValidator.deriveDisplayName(user.displayName, user.email)
        val compressedPhoto = photoBase64Override?.takeIf { it.isNotBlank() }
            ?: recipe.photoBase64.takeIf { it.isNotBlank() }
            ?: ProfilePhotoCodec.encodeRecipeImageToBase64(appContext, recipe.imageUri)

        val docId = FirestorePayloadMapper.sanitizeDocId(recipe.id, "chef_menu")
        val docRef = db.collection(COLLECTION_PUBLIC_RECIPES).document(docId)
        val writePublicDoc: suspend () -> Unit = {
            val existingSnap = try {
                docRef.get().await()
            } catch (_: Throwable) {
                null
            }
            val now = Timestamp.now()
            val createdAt = existingSnap?.getTimestamp("createdAt") ?: knownCreatedAt[docRef.path] ?: now
            knownCreatedAt[docRef.path] = createdAt

            val preserveExistingAuthor = existingSnap?.exists() == true && role == UserPreferencesManager.ROLE_ADMIN
            val effectiveAuthorUid = if (preserveExistingAuthor) {
                existingSnap.getString("authorUid")?.takeIf { it.isNotBlank() } ?: user.uid
            } else {
                user.uid
            }
            val effectiveAuthorName = if (preserveExistingAuthor) {
                existingSnap.getString("authorName")?.takeIf { it.isNotBlank() } ?: currentDisplayName
            } else {
                currentDisplayName
            }
            val effectiveAuthorRole = if (preserveExistingAuthor) {
                existingSnap.getString("authorRole")?.takeIf { it.isNotBlank() } ?: UserPreferencesManager.ROLE_CHEF
            } else {
                role
            }
            val effectiveFeatured = if (existingSnap?.exists() == true) {
                existingSnap.getBoolean("isFeatured") ?: recipe.isFeatured
            } else {
                if (role == UserPreferencesManager.ROLE_ADMIN) recipe.isFeatured else false
            }

            val payload = FirestorePayloadMapper.buildPublicRecipeMap(
                authorUid = effectiveAuthorUid,
                authorName = effectiveAuthorName,
                authorRole = effectiveAuthorRole,
                recipe = recipe.copy(id = docId, isFeatured = effectiveFeatured),
                photoBase64 = compressedPhoto,
                createdAt = createdAt,
                updatedAt = now,
                isFeatured = effectiveFeatured
            ).second
            docRef.set(payload).await()
        }
        return try {
            writePublicDoc()
            Result.success(docId)
        } catch (_: Throwable) {
            // If Chef's users/{uid} profile with role=="CHEF" wasn't synced to Firestore yet,
            // push profile once and retry publishing before reporting Firestore rules denial.
            try {
                pushProfileNow(appContext, user.uid, currentDisplayName, user.email.orEmpty())
                writePublicDoc()
                Result.success(docId)
            } catch (t: Throwable) {
                Log.w(TAG, "publishPublicRecipe failed: ${t.message}", t)
                Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
            }
        }
    }

    suspend fun deletePublicRecipe(recipeId: String): Result<Unit> {
        val db = firestoreOrNull()
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))
        val docId = FirestorePayloadMapper.sanitizeDocId(recipeId, "chef_menu")
        return try {
            val ref = db.collection(COLLECTION_PUBLIC_RECIPES).document(docId)
            ref.delete().await()
            knownCreatedAt.remove(ref.path)
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.w(TAG, "deletePublicRecipe($docId) failed: ${t.message}", t)
            Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
        }
    }

    // =========================================================================
    // User-to-User Community Share Library (`communityRecipes`)
    // =========================================================================

    suspend fun fetchCommunityRecipes(): Result<List<SharedLibraryRecipe>> {
        val db = firestoreOrNull()
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))
        return try {
            val snap = db.collection(COLLECTION_COMMUNITY_RECIPES)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(100)
                .get()
                .await()
            val items = snap.documents.mapNotNull { doc ->
                val title = doc.getString("title")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                SharedLibraryRecipe(
                    id = doc.getString("id") ?: doc.id,
                    authorUid = doc.getString("authorUid").orEmpty(),
                    authorName = doc.getString("authorName")?.ifBlank { "Home Cook" } ?: "Home Cook",
                    authorRole = UserPreferencesManager.ROLE_USER,
                    authorAvatarBase64 = doc.getString("authorAvatarBase64").orEmpty(),
                    title = title,
                    category = doc.getString("category")?.ifBlank { "Western" } ?: "Western",
                    country = doc.getString("country")?.ifBlank { "🌍 International" } ?: "🌍 International",
                    prepTime = doc.getString("prepTime")?.ifBlank { "25 min" } ?: "25 min",
                    calories = doc.getString("calories")?.ifBlank { "420 kcal" } ?: "420 kcal",
                    description = doc.getString("description").orEmpty(),
                    ingredients = (doc.get("ingredients") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList(),
                    steps = (doc.get("steps") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList(),
                    photoBase64 = doc.getString("photoBase64").orEmpty(),
                    imageUrl = doc.getString("imageUrl").orEmpty(),
                    likesCount = (doc.get("likesCount") as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
                    librarySource = SOURCE_COMMUNITY_LIBRARY,
                    isFeatured = false,
                    updatedAtMs = doc.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                )
            }
            Result.success(items)
        } catch (t: Throwable) {
            Log.w(TAG, "fetchCommunityRecipes failed: ${t.message}", t)
            Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
        }
    }

    suspend fun publishCommunityRecipe(
        context: Context,
        recipe: Recipe,
        photoBase64Override: String? = null
    ): Result<String> {
        val appContext = context.applicationContext
        val user = FirebaseAuthHelper.currentVerifiedUser()
            ?: return Result.failure(IllegalStateException("Please sign in with a verified account to share recipes."))
        val db = firestoreOrNull()
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))

        val authorName = UserPreferencesManager.getChefName(appContext)
            .takeIf { it.isNotBlank() && it != UserPreferencesManager.DEFAULT_CHEF_NAME }
            ?: AuthInputValidator.deriveDisplayName(user.displayName, user.email)
        val authorAvatar = UserPreferencesManager.getProfileDetails(appContext).photoBase64
        val compressedPhoto = photoBase64Override?.takeIf { it.isNotBlank() }
            ?: recipe.photoBase64.takeIf { it.isNotBlank() }
            ?: ProfilePhotoCodec.encodeRecipeImageToBase64(appContext, recipe.imageUri)

        val docId = FirestorePayloadMapper.sanitizeDocId(recipe.id, "community_dish")
        val docRef = db.collection(COLLECTION_COMMUNITY_RECIPES).document(docId)
        return try {
            val existingSnap = try {
                docRef.get().await()
            } catch (_: Throwable) {
                null
            }
            val now = Timestamp.now()
            val createdAt = existingSnap?.getTimestamp("createdAt") ?: now
            val likesCount = if (existingSnap?.exists() == true) {
                (existingSnap.get("likesCount") as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
            } else {
                0
            }
            knownCreatedAt[docRef.path] = createdAt
            val payload = FirestorePayloadMapper.buildCommunityRecipeMap(
                authorUid = user.uid,
                authorName = authorName,
                authorAvatarBase64 = authorAvatar,
                recipe = recipe.copy(id = docId),
                photoBase64 = compressedPhoto,
                likesCount = likesCount,
                createdAt = createdAt,
                updatedAt = now
            ).second
            docRef.set(payload).await()
            Result.success(docId)
        } catch (t: Throwable) {
            Log.w(TAG, "publishCommunityRecipe failed: ${t.message}", t)
            Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
        }
    }

    suspend fun deleteCommunityRecipe(recipeId: String): Result<Unit> {
        val db = firestoreOrNull()
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))
        val docId = FirestorePayloadMapper.sanitizeDocId(recipeId, "community_dish")
        return try {
            val ref = db.collection(COLLECTION_COMMUNITY_RECIPES).document(docId)
            ref.delete().await()
            knownCreatedAt.remove(ref.path)
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.w(TAG, "deleteCommunityRecipe($docId) failed: ${t.message}", t)
            Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
        }
    }

    fun getLikedCommunityRecipeIds(context: Context): MutableSet<String> {
        val prefs = context.getSharedPreferences(PREFS_COMMUNITY_LIKES, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_LIKED_IDS, emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    private fun saveLikedCommunityRecipeIds(context: Context, ids: Set<String>) {
        val prefs = context.getSharedPreferences(PREFS_COMMUNITY_LIKES, Context.MODE_PRIVATE)
        prefs.edit().putStringSet(KEY_LIKED_IDS, ids.toSet()).apply()
    }

    suspend fun toggleLikeCommunityRecipe(context: Context, recipeId: String): Result<Pair<Boolean, Int>> {
        if (FirebaseAuthHelper.currentVerifiedUser() == null) {
            return Result.failure(IllegalStateException("Please log in to like community recipes."))
        }
        val db = firestoreOrNull()
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))
        val docId = FirestorePayloadMapper.sanitizeDocId(recipeId, "community_dish")
        val docRef = db.collection(COLLECTION_COMMUNITY_RECIPES).document(docId)
        val likedIds = getLikedCommunityRecipeIds(context)
        val currentlyLiked = docId in likedIds
        val delta = if (currentlyLiked) -1 else 1
        return try {
            val newCount = db.runTransaction { tx ->
                val snap = tx.get(docRef)
                val current = (snap.get("likesCount") as? Number)?.toInt() ?: 0
                val updated = (current + delta).coerceAtLeast(0)
                tx.update(
                    docRef,
                    mapOf(
                        "likesCount" to updated,
                        "updatedAt" to Timestamp.now()
                    )
                )
                updated
            }.await()
            if (currentlyLiked) likedIds.remove(docId) else likedIds.add(docId)
            saveLikedCommunityRecipeIds(context, likedIds)
            Result.success((!currentlyLiked) to newCount)
        } catch (t: Throwable) {
            Log.w(TAG, "toggleLikeCommunityRecipe($docId) failed: ${t.message}", t)
            Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
        }
    }

    // =========================================================================
    // Admin Dashboard Helpers (Requires role == "ADMIN" in Firestore)
    // =========================================================================

    suspend fun fetchAllUsersForAdmin(): Result<List<AdminUserSummary>> {
        val db = firestoreOrNull()
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))
        return try {
            val snap = db.collection(COLLECTION_USERS).get().await()
            val users = snap.documents.map { doc ->
                AdminUserSummary(
                    uid = doc.getString("uid") ?: doc.id,
                    displayName = doc.getString("displayName")?.ifBlank { "Unnamed User" } ?: "Unnamed User",
                    email = doc.getString("email").orEmpty(),
                    role = FirestorePayloadMapper.normalizeRole(doc.getString("role"), allowAdmin = true),
                    cookedCount = (doc.get("cookedCount") as? Number)?.toInt() ?: 0,
                    isSuspended = doc.getBoolean("isSuspended") == true,
                    bio = doc.getString("bio").orEmpty(),
                    skillLevel = doc.getString("skillLevel").orEmpty(),
                    dateOfBirth = doc.getString("dateOfBirth").orEmpty(),
                    age = (doc.get("age") as? Number)?.toInt(),
                    phoneNumber = doc.getString("phoneNumber").orEmpty(),
                    recoveryEmail = doc.getString("recoveryEmail").orEmpty(),
                    photoBase64 = doc.getString("photoBase64").orEmpty(),
                    photoUrl = doc.getString("photoUrl").orEmpty()
                )
            }.sortedWith(compareBy<AdminUserSummary> {
                when (it.role) {
                    UserPreferencesManager.ROLE_ADMIN -> 0
                    UserPreferencesManager.ROLE_CHEF -> 1
                    else -> 2
                }
            }.thenBy { it.displayName.lowercase() })
            Result.success(users)
        } catch (t: Throwable) {
            Log.w(TAG, "fetchAllUsersForAdmin failed: ${t.message}", t)
            Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
        }
    }

    suspend fun updateUserRoleAsAdmin(targetUid: String, newRole: String): Result<Unit> {
        val db = firestoreOrNull()
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))
        val safeRole = FirestorePayloadMapper.normalizeRole(newRole, allowAdmin = false)
        return try {
            db.collection(COLLECTION_USERS).document(targetUid)
                .update(
                    mapOf(
                        "role" to safeRole,
                        "updatedAt" to Timestamp.now()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.w(TAG, "updateUserRoleAsAdmin($targetUid -> $safeRole) failed: ${t.message}", t)
            Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
        }
    }

    suspend fun updateUserSuspendedAsAdmin(targetUid: String, suspended: Boolean): Result<Unit> {
        val db = firestoreOrNull()
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))
        return try {
            db.collection(COLLECTION_USERS).document(targetUid)
                .update(
                    mapOf(
                        "isSuspended" to suspended,
                        "updatedAt" to Timestamp.now()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.w(TAG, "updateUserSuspendedAsAdmin($targetUid -> $suspended) failed: ${t.message}", t)
            Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
        }
    }

    suspend fun updatePublicRecipeFeaturedAsAdmin(recipeId: String, featured: Boolean): Result<Unit> {
        val db = firestoreOrNull()
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))
        val docId = FirestorePayloadMapper.sanitizeDocId(recipeId, "chef_menu")
        return try {
            db.collection(COLLECTION_PUBLIC_RECIPES).document(docId)
                .update(
                    mapOf(
                        "isFeatured" to featured,
                        "updatedAt" to Timestamp.now()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.w(TAG, "updatePublicRecipeFeaturedAsAdmin($docId -> $featured) failed: ${t.message}", t)
            Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
        }
    }

    // =========================================================================
    // Global Categories Configuration (`systemConfig/globalCategories`)
    // =========================================================================

    suspend fun fetchGlobalCategories(): Result<List<String>> {
        val db = firestoreOrNull()
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))
        return try {
            val snap = db.collection(COLLECTION_SYSTEM_CONFIG)
                .document(DOC_GLOBAL_CATEGORIES)
                .get()
                .await()
            if (snap.exists()) {
                val rawList = (snap.get("categories") as? List<*>)
                    ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotBlank() } }
                    .orEmpty()
                Result.success(RecipeRepository.mergeGlobalCategories(rawList))
            } else {
                Result.success(RecipeRepository.DEFAULT_CATEGORIES)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "fetchGlobalCategories failed: ${t.message}", t)
            Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
        }
    }

    suspend fun saveGlobalCategoriesAsAdmin(
        context: Context,
        categories: List<String>
    ): Result<List<String>> {
        val appContext = context.applicationContext
        val cleaned = RecipeRepository.saveGlobalCategories(appContext, categories)
        val db = firestoreOrNull()
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))
        return try {
            val payload = FirestorePayloadMapper.buildGlobalCategoriesMap(
                categories = cleaned,
                updatedAt = Timestamp.now()
            )
            db.collection(COLLECTION_SYSTEM_CONFIG)
                .document(DOC_GLOBAL_CATEGORIES)
                .set(payload)
                .await()
            Result.success(cleaned)
        } catch (t: Throwable) {
            Log.w(TAG, "saveGlobalCategoriesAsAdmin failed: ${t.message}", t)
            Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
        }
    }

    suspend fun syncGlobalCategoriesToLocal(context: Context): List<String> {
        val appContext = context.applicationContext
        val remote = fetchGlobalCategories().getOrNull()
        return if (!remote.isNullOrEmpty()) {
            RecipeRepository.saveGlobalCategories(appContext, remote)
        } else {
            RecipeRepository.getGlobalCategories(appContext)
        }
    }

    // =========================================================================
    // Automatic Cloud Sync & Per-User Sync Hooks
    // =========================================================================

    /**
     * Automatically syncs all local data & refreshes authoritative role from Firestore
     * (throttled to avoid redundant network traffic unless [force] is true).
     */
    suspend fun autoSyncNow(context: Context, force: Boolean = false): CloudSyncResult {
        val appContext = context.applicationContext
        if (FirebaseAuthHelper.currentVerifiedUser() == null) {
            return CloudSyncResult(success = false, message = "Sign in with a verified email for Auto-Sync.")
        }
        val now = System.currentTimeMillis()
        if (!force && (now - lastAutoSyncTimeMs) < AUTO_SYNC_MIN_INTERVAL_MS) {
            return CloudSyncResult(
                success = true,
                message = "Up to date",
                role = UserPreferencesManager.getUserRole(appContext)
            )
        }
        syncGlobalCategoriesToLocal(appContext)
        val remoteRole = refreshCurrentUserRole(appContext)
        isApplyingCloudPull = true
        val res = try {
            OfflineFirstSyncCoordinator.syncAllNow(appContext).copy(role = remoteRole)
        } finally {
            isApplyingCloudPull = false
        }
        if (res.success) {
            lastAutoSyncTimeMs = System.currentTimeMillis()
        }
        return res
    }

    /**
     * Fire-and-forget automatic background sync triggered on screen resume / lifecycle events.
     */
    fun autoSyncInBackground(context: Context, force: Boolean = false) {
        if (isApplyingCloudPull) return
        if (FirebaseAuthHelper.currentVerifiedUser() == null) return
        val appContext = context.applicationContext
        syncScope.launch {
            try {
                autoSyncNow(appContext, force = force)
            } catch (t: Throwable) {
                Log.w(TAG, "autoSyncInBackground failed: ${t.message}")
            }
        }
    }

    /**
     * Pushes all local data of the currently signed-in verified user to Firestore,
     * then returns a summary result.
     */
    suspend fun pushAllLocalDataNow(context: Context): CloudSyncResult {
        val appContext = context.applicationContext
        val user = FirebaseAuthHelper.currentVerifiedUser()
            ?: return CloudSyncResult(success = false, message = "Please sign in with a verified email first.")
        val displayName = UserPreferencesManager.getChefName(appContext)
            .takeIf { it.isNotBlank() && it != UserPreferencesManager.DEFAULT_CHEF_NAME }
            ?: AuthInputValidator.deriveDisplayName(user.displayName, user.email)
        val email = user.email.orEmpty()
        return try {
            pushFullSnapshotNow(appContext, user.uid, displayName, email)
        } catch (t: Throwable) {
            Log.w(TAG, "pushAllLocalDataNow failed: ${t.message}", t)
            CloudSyncResult(
                success = false,
                message = FirestorePayloadMapper.friendlyFirestoreError(t),
                role = UserPreferencesManager.getUserRole(appContext)
            )
        }
    }

    private suspend fun pushFullSnapshotNow(
        context: Context,
        uid: String,
        displayName: String,
        email: String
    ): CloudSyncResult {
        pushProfileNow(context, uid, displayName, email)

        val recipes = RecipeRepository.getAllRecipes(context)
        recipes.forEach { pushRecipeNow(uid, it) }

        val metaMap = RecipeRepository.getAllCategoryVisualMetaMap(context)
        metaMap.values.forEach { pushCategoryNow(uid, it) }

        val schedules = MealScheduleRepository.getScheduledMeals(context)
        schedules.forEach { pushMealScheduleNow(uid, it) }

        val mistakes = CookingMistakeLearner.getAllRecords(context)
        mistakes.forEach { pushCookingMistakeNow(uid, it) }

        return CloudSyncResult(
            success = true,
            isNewAccount = true,
            recipesCount = recipes.size,
            categoriesCount = metaMap.size,
            schedulesCount = schedules.size,
            mistakesCount = mistakes.size,
            message = "Cloud backup synced (${recipes.size} recipes, ${schedules.size} plans).",
            role = UserPreferencesManager.getUserRole(context)
        )
    }

    fun pushProfileAndPrefsAsync(context: Context) {
        if (isApplyingCloudPull) return
        val user = FirebaseAuthHelper.currentVerifiedUser() ?: return
        val appContext = context.applicationContext
        val displayName = UserPreferencesManager.getChefName(appContext)
            .takeIf { it.isNotBlank() && it != UserPreferencesManager.DEFAULT_CHEF_NAME }
            ?: AuthInputValidator.deriveDisplayName(user.displayName, user.email)
        val email = user.email.orEmpty()
        syncScope.launch {
            try {
                pushProfileNow(appContext, user.uid, displayName, email)
            } catch (t: Throwable) {
                Log.w(TAG, "pushProfileAndPrefsAsync failed: ${t.message}")
            }
        }
    }

    fun pushRecipeAsync(recipe: Recipe) {
        if (isApplyingCloudPull) return
        val user = FirebaseAuthHelper.currentVerifiedUser() ?: return
        syncScope.launch {
            try {
                pushRecipeNow(user.uid, recipe)
            } catch (t: Throwable) {
                Log.w(TAG, "pushRecipeAsync(${recipe.id}) failed: ${t.message}")
            }
        }
    }

    fun pushRecipesBatchAsync(recipes: List<Recipe>) {
        if (isApplyingCloudPull || recipes.isEmpty()) return
        val user = FirebaseAuthHelper.currentVerifiedUser() ?: return
        val snapshot = recipes.toList()
        syncScope.launch {
            snapshot.forEach { recipe ->
                try {
                    pushRecipeNow(user.uid, recipe)
                } catch (t: Throwable) {
                    Log.w(TAG, "pushRecipesBatchAsync(${recipe.id}) failed: ${t.message}")
                }
            }
        }
    }

    fun deleteRecipeAsync(recipeId: String) {
        if (isApplyingCloudPull) return
        val user = FirebaseAuthHelper.currentVerifiedUser() ?: return
        val docId = FirestorePayloadMapper.sanitizeDocId(recipeId, "recipe")
        syncScope.launch {
            try {
                val ref = userRootRef(user.uid)?.collection(SUB_RECIPES)?.document(docId) ?: return@launch
                ref.delete().await()
                knownCreatedAt.remove(ref.path)
            } catch (t: Throwable) {
                Log.w(TAG, "deleteRecipeAsync($docId) failed: ${t.message}")
            }
        }
    }

    fun pushCategoryMetaAsync(meta: CategoryVisualMeta) {
        if (isApplyingCloudPull) return
        val user = FirebaseAuthHelper.currentVerifiedUser() ?: return
        syncScope.launch {
            try {
                pushCategoryNow(user.uid, meta)
            } catch (t: Throwable) {
                Log.w(TAG, "pushCategoryMetaAsync(${meta.name}) failed: ${t.message}")
            }
        }
    }

    fun deleteCategoryMetaAsync(categoryName: String) {
        if (isApplyingCloudPull) return
        val user = FirebaseAuthHelper.currentVerifiedUser() ?: return
        val docId = FirestorePayloadMapper.categoryDocId(categoryName)
        syncScope.launch {
            try {
                val ref = userRootRef(user.uid)?.collection(SUB_CATEGORIES)?.document(docId) ?: return@launch
                ref.delete().await()
                knownCreatedAt.remove(ref.path)
            } catch (t: Throwable) {
                Log.w(TAG, "deleteCategoryMetaAsync($docId) failed: ${t.message}")
            }
        }
    }

    fun pushMealScheduleAsync(meal: ScheduledMeal) {
        if (isApplyingCloudPull) return
        val user = FirebaseAuthHelper.currentVerifiedUser() ?: return
        syncScope.launch {
            try {
                pushMealScheduleNow(user.uid, meal)
            } catch (t: Throwable) {
                Log.w(TAG, "pushMealScheduleAsync(${meal.id}) failed: ${t.message}")
            }
        }
    }

    fun deleteMealScheduleAsync(mealId: String) {
        if (isApplyingCloudPull) return
        val user = FirebaseAuthHelper.currentVerifiedUser() ?: return
        val docId = FirestorePayloadMapper.sanitizeDocId(mealId, "meal")
        syncScope.launch {
            try {
                val ref = userRootRef(user.uid)?.collection(SUB_MEAL_SCHEDULES)?.document(docId) ?: return@launch
                ref.delete().await()
                knownCreatedAt.remove(ref.path)
            } catch (t: Throwable) {
                Log.w(TAG, "deleteMealScheduleAsync($docId) failed: ${t.message}")
            }
        }
    }

    fun pushCookingMistakeAsync(record: CookingMistakeRecord) {
        if (isApplyingCloudPull) return
        val user = FirebaseAuthHelper.currentVerifiedUser() ?: return
        syncScope.launch {
            try {
                pushCookingMistakeNow(user.uid, record)
            } catch (t: Throwable) {
                Log.w(TAG, "pushCookingMistakeAsync failed: ${t.message}")
            }
        }
    }

    fun clearAllCookingMistakesAsync() {
        if (isApplyingCloudPull) return
        val user = FirebaseAuthHelper.currentVerifiedUser() ?: return
        syncScope.launch {
            try {
                val col = userRootRef(user.uid)?.collection(SUB_COOKING_MISTAKES) ?: return@launch
                val snap = col.get().await()
                snap.documents.forEach { doc ->
                    doc.reference.delete().await()
                    knownCreatedAt.remove(doc.reference.path)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "clearAllCookingMistakesAsync failed: ${t.message}")
            }
        }
    }

    /**
     * Resets all user-specific local caches back to clean Guest Chef defaults on logout
     * so another user logging in on the same device never sees the previous user's data.
     */
    fun clearLocalUserDataOnLogout(context: Context) {
        val appContext = context.applicationContext
        knownCreatedAt.clear()
        knownIsSuspended.clear()
        isApplyingCloudPull = true
        try {
            RecipeRepository.resetAllUserDataForLogout(appContext)
            MealScheduleRepository.clearAllLocalForLogout(appContext)
            CookingMistakeLearner.clearAllRecordsLocalOnly(appContext)
            UserPreferencesManager.clearUserSession(appContext)
            appContext.getSharedPreferences(PREFS_COMMUNITY_LIKES, Context.MODE_PRIVATE).edit().clear().apply()
        } finally {
            isApplyingCloudPull = false
        }
    }

    // =========================================================================
    // Internal Upsert Helpers (Preserve Immutable createdAt for Security Rules)
    // =========================================================================

    private suspend fun upsertPreservingCreatedAt(
        docRef: DocumentReference,
        payloadBuilder: (createdAt: Timestamp, updatedAt: Timestamp) -> Map<String, Any?>
    ) {
        val now = Timestamp.now()
        val cachedCreatedAt = knownCreatedAt[docRef.path]
        if (cachedCreatedAt != null) {
            docRef.set(payloadBuilder(cachedCreatedAt, now)).await()
            return
        }

        val existingCreatedAt = try {
            docRef.get().await().getTimestamp("createdAt")
        } catch (_: Throwable) {
            null
        }
        val finalCreatedAt = existingCreatedAt ?: now
        knownCreatedAt[docRef.path] = finalCreatedAt
        docRef.set(payloadBuilder(finalCreatedAt, now)).await()
    }

    suspend fun deleteAllUserCloudData(uid: String) {
        val root = userRootRef(uid) ?: return
        val subCollections = listOf(SUB_RECIPES, SUB_CATEGORIES, SUB_MEAL_SCHEDULES, SUB_COOKING_MISTAKES)
        for (sub in subCollections) {
            try {
                val snap = root.collection(sub).get().await()
                snap.documents.forEach { doc ->
                    doc.reference.delete().await()
                    knownCreatedAt.remove(doc.reference.path)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "deleteAllUserCloudData($sub) partial error: ${t.message}")
            }
        }
        try {
            root.delete().await()
            knownCreatedAt.remove(root.path)
        } catch (t: Throwable) {
            Log.w(TAG, "deleteAllUserCloudData(root) error: ${t.message}")
        }
    }

    private suspend fun pushProfileNow(
        context: Context,
        uid: String,
        displayName: String,
        email: String
    ) {
        val ref = userRootRef(uid) ?: return
        val cookedCount = RecipeRepository.getCookedCount(context)
        val dietaryMode = UserPreferencesManager.getDietaryMode(context)
        val voiceReadAloud = UserPreferencesManager.isVoiceReadAloudEnabled(context)
        val defaultReminder = UserPreferencesManager.getDefaultReminder(context)
        val lastCategory = UserPreferencesManager.getLastCategory(context)
        val categoryOrder = RecipeRepository.getCategoryOrder(context)
        val hiddenDefaults = RecipeRepository.getHiddenDefaultCategoriesSnapshot(context)
        val profileDetails = UserPreferencesManager.getProfileDetails(context)
        val role = UserPreferencesManager.getUserRole(context)
        val suspendedFlag = knownIsSuspended[uid] ?: false

        upsertPreservingCreatedAt(ref) { createdAt, updatedAt ->
            FirestorePayloadMapper.buildUserProfileMap(
                uid = uid,
                displayName = displayName,
                email = email,
                cookedCount = cookedCount,
                dietaryMode = dietaryMode,
                voiceReadAloud = voiceReadAloud,
                defaultReminder = defaultReminder,
                lastCategory = lastCategory,
                categoryOrder = categoryOrder,
                hiddenDefaultCategories = hiddenDefaults,
                createdAt = createdAt,
                updatedAt = updatedAt,
                profileDetails = profileDetails,
                role = role,
                isSuspended = suspendedFlag
            )
        }
    }

    private suspend fun pushRecipeNow(uid: String, recipe: Recipe) {
        val root = userRootRef(uid) ?: return
        val docId = FirestorePayloadMapper.sanitizeDocId(recipe.id, "recipe")
        val ref = root.collection(SUB_RECIPES).document(docId)
        upsertPreservingCreatedAt(ref) { createdAt, updatedAt ->
            FirestorePayloadMapper.buildRecipeMap(uid, recipe, createdAt, updatedAt).second
        }
    }

    private suspend fun pushCategoryNow(uid: String, meta: CategoryVisualMeta) {
        val root = userRootRef(uid) ?: return
        val docId = FirestorePayloadMapper.categoryDocId(meta.name)
        val ref = root.collection(SUB_CATEGORIES).document(docId)
        upsertPreservingCreatedAt(ref) { createdAt, updatedAt ->
            FirestorePayloadMapper.buildCategoryMap(uid, meta, createdAt, updatedAt).second
        }
    }

    private suspend fun pushMealScheduleNow(uid: String, meal: ScheduledMeal) {
        val root = userRootRef(uid) ?: return
        val docId = FirestorePayloadMapper.sanitizeDocId(meal.id, "meal")
        val ref = root.collection(SUB_MEAL_SCHEDULES).document(docId)
        upsertPreservingCreatedAt(ref) { createdAt, updatedAt ->
            FirestorePayloadMapper.buildMealScheduleMap(uid, meal, createdAt, updatedAt).second
        }
    }

    private suspend fun pushCookingMistakeNow(uid: String, record: CookingMistakeRecord) {
        val root = userRootRef(uid) ?: return
        val docId = FirestorePayloadMapper.mistakeDocId(record)
        val ref = root.collection(SUB_COOKING_MISTAKES).document(docId)
        upsertPreservingCreatedAt(ref) { createdAt, _ ->
            FirestorePayloadMapper.buildCookingMistakeMap(uid, record, createdAt).second
        }
    }
}
