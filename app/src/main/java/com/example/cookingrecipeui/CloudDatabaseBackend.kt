package com.example.cookingrecipeui

import android.content.Context
import android.util.Log
import com.example.cookingrecipeui.data.local.CategoryEntity
import com.example.cookingrecipeui.data.local.CookingMistakeEntity
import com.example.cookingrecipeui.data.local.RecipeEntity
import com.example.cookingrecipeui.data.local.ScheduledMealEntity
import com.example.cookingrecipeui.data.local.SyncStatus
import com.example.cookingrecipeui.data.local.toEntity
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Snapshot of the signed-in user's profile stored in Firebase SQL or Cloud Firestore.
 * Lightweight local preferences (theme, language, custom AI API keys) are NEVER included here.
 */
data class CloudUserSnapshot(
    val uid: String,
    val displayName: String,
    val email: String,
    val role: String = UserPreferencesManager.ROLE_USER,
    val isSuspended: Boolean = false,
    val cookedCount: Int = 0,
    val dietaryMode: String = UserPreferencesManager.DEFAULT_DIETARY_MODE,
    val bio: String = "",
    val skillLevel: String = UserPreferencesManager.DEFAULT_SKILL_LEVEL,
    val photoBase64: String = "",
    val photoUrl: String = "",
    val dateOfBirth: String = "",
    val age: Int? = null,
    val gender: String = UserPreferencesManager.DEFAULT_GENDER,
    val phoneNumber: String = "",
    val recoveryEmail: String = "",
    val voiceReadAloud: Boolean = UserPreferencesManager.DEFAULT_VOICE_READ_ALOUD,
    val defaultReminder: String = UserPreferencesManager.DEFAULT_REMINDER,
    val lastCategory: String = UserPreferencesManager.DEFAULT_CATEGORY,
    val categoryOrder: List<String> = emptyList(),
    val hiddenDefaultCategories: List<String> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

/**
 * Full account snapshot pulled from a [CloudDatabaseBackend] for offline-first merge.
 */
data class CloudAccountSnapshot(
    val user: CloudUserSnapshot?,
    val categories: List<CategoryEntity>,
    val recipes: List<RecipeEntity>,
    val scheduledMeals: List<ScheduledMealEntity>,
    val cookingMistakes: List<CookingMistakeEntity>,
    val hasExistingCloudData: Boolean,
    val backendName: String
)

/**
 * Pending local Room SQLite mutations queued for upload during Step 1 (PUSH first).
 */
data class CloudPushBatch(
    val user: CloudUserSnapshot? = null,
    val categories: List<CategoryEntity> = emptyList(),
    val recipes: List<RecipeEntity> = emptyList(),
    val scheduledMeals: List<ScheduledMealEntity> = emptyList(),
    val cookingMistakes: List<CookingMistakeEntity> = emptyList()
) {
    fun isEmpty(): Boolean =
        user == null &&
            categories.isEmpty() &&
            recipes.isEmpty() &&
            scheduledMeals.isEmpty() &&
            cookingMistakes.isEmpty()
}

data class CloudPushResult(
    val success: Boolean,
    val pushedRecipeIds: Set<String> = emptySet(),
    val pushedMealIds: Set<String> = emptySet(),
    val pushedCategoryIds: Set<String> = emptySet(),
    val pushedMistakeIds: Set<String> = emptySet(),
    val errorMessage: String? = null
)

/**
 * Dual-backend abstraction supporting both:
 * 1. [FirebaseSqlSyncManager] (Firebase Data Connect — Cloud SQL PostgreSQL)
 * 2. [FirestoreCloudBackendAdapter] (Cloud Firestore fallback compatible with free Spark plan)
 */
interface CloudDatabaseBackend {
    val backendName: String
    fun isConfigured(): Boolean
    suspend fun pullAccountSnapshot(context: Context, uid: String): Result<CloudAccountSnapshot>
    suspend fun pushPendingChanges(context: Context, uid: String, batch: CloudPushBatch): CloudPushResult
}

/**
 * Cloud Firestore implementation of [CloudDatabaseBackend], keeping existing
 * `FirebaseCloudSyncManager.kt` and strict `firestore.rules` whitelists 100% intact.
 */
object FirestoreCloudBackendAdapter : CloudDatabaseBackend {
    private const val TAG = "FirestoreBackend"
    private const val COLLECTION_USERS = "users"
    private const val SUB_RECIPES = "recipes"
    private const val SUB_CATEGORIES = "categories"
    private const val SUB_MEAL_SCHEDULES = "mealSchedules"
    private const val SUB_COOKING_MISTAKES = "cookingMistakes"

    override val backendName: String = "Cloud Firestore"

    override fun isConfigured(): Boolean {
        return try {
            FirebaseFirestore.getInstance()
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun userRootRef(uid: String): DocumentReference? {
        return try {
            FirebaseFirestore.getInstance().collection(COLLECTION_USERS).document(uid)
        } catch (_: Throwable) {
            null
        }
    }

    override suspend fun pullAccountSnapshot(context: Context, uid: String): Result<CloudAccountSnapshot> {
        val rootRef = userRootRef(uid)
            ?: return Result.failure(IllegalStateException("Cloud Firestore is unavailable."))
        return try {
            val profileSnap = rootRef.get().await()
            val recipesSnap = rootRef.collection(SUB_RECIPES).get().await()
            val categoriesSnap = rootRef.collection(SUB_CATEGORIES).get().await()
            val schedulesSnap = rootRef.collection(SUB_MEAL_SCHEDULES).get().await()
            val mistakesSnap = rootRef.collection(SUB_COOKING_MISTAKES).get().await()

            val hasExistingCloudData = profileSnap.exists() || !recipesSnap.isEmpty

            val cloudCategoryOrder = (profileSnap.get("categoryOrder") as? List<*>)
                ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotBlank() } }
                ?: emptyList()
            val cloudHiddenDefaults = (profileSnap.get("hiddenDefaultCategories") as? List<*>)
                ?.mapNotNull { it?.toString()?.trim()?.lowercase()?.takeIf { s -> s.isNotBlank() } }
                ?: emptyList()

            val userSnapshot = if (profileSnap.exists()) {
                CloudUserSnapshot(
                    uid = uid,
                    displayName = profileSnap.getString("displayName").orEmpty(),
                    email = profileSnap.getString("email").orEmpty(),
                    role = profileSnap.getString("role") ?: UserPreferencesManager.ROLE_USER,
                    isSuspended = profileSnap.getBoolean("isSuspended") == true,
                    cookedCount = (profileSnap.get("cookedCount") as? Number)?.toInt() ?: 0,
                    dietaryMode = profileSnap.getString("dietaryMode") ?: UserPreferencesManager.DEFAULT_DIETARY_MODE,
                    bio = profileSnap.getString("bio").orEmpty(),
                    skillLevel = profileSnap.getString("skillLevel") ?: UserPreferencesManager.DEFAULT_SKILL_LEVEL,
                    photoBase64 = profileSnap.getString("photoBase64").orEmpty(),
                    photoUrl = profileSnap.getString("photoUrl").orEmpty(),
                    dateOfBirth = profileSnap.getString("dateOfBirth").orEmpty(),
                    age = (profileSnap.get("age") as? Number)?.toInt(),
                    gender = profileSnap.getString("gender") ?: UserPreferencesManager.DEFAULT_GENDER,
                    phoneNumber = profileSnap.getString("phoneNumber").orEmpty(),
                    recoveryEmail = profileSnap.getString("recoveryEmail").orEmpty(),
                    voiceReadAloud = profileSnap.getBoolean("voiceReadAloud") ?: UserPreferencesManager.DEFAULT_VOICE_READ_ALOUD,
                    defaultReminder = profileSnap.getString("defaultReminder") ?: UserPreferencesManager.DEFAULT_REMINDER,
                    lastCategory = profileSnap.getString("lastCategory") ?: UserPreferencesManager.DEFAULT_CATEGORY,
                    categoryOrder = cloudCategoryOrder,
                    hiddenDefaultCategories = cloudHiddenDefaults,
                    createdAt = profileSnap.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
                    updatedAt = profileSnap.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                )
            } else {
                null
            }

            val recipes = recipesSnap.documents.mapIndexedNotNull { idx, doc ->
                val title = doc.getString("title")?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                val category = doc.getString("category")?.takeIf { it.isNotBlank() } ?: "Western"
                val ingredients = (doc.get("ingredients") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                val steps = (doc.get("steps") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                val rawDrawable = (doc.get("drawableResId") as? Number)?.toInt()
                val updatedMs = doc.getTimestamp("updatedAt")?.toDate()?.time
                    ?: doc.getTimestamp("createdAt")?.toDate()?.time
                    ?: 0L
                val recipe = Recipe(
                    id = doc.getString("id") ?: doc.id,
                    title = title,
                    category = category,
                    prepTime = doc.getString("prepTime") ?: "20 min",
                    calories = doc.getString("calories") ?: "400 kcal",
                    rating = doc.getString("rating") ?: "4.8",
                    chefName = doc.getString("chefName") ?: "Home Chef",
                    description = doc.getString("description").orEmpty(),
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
                recipe.toEntity(
                    displayOrder = idx.toLong(),
                    syncStatus = SyncStatus.SYNCED,
                    updatedAt = updatedMs,
                    isDeleted = false,
                    deletedAt = null
                )
            }

            val orderIndexMap = cloudCategoryOrder.withIndex().associate { it.value.lowercase() to it.index }
            val hiddenSet = cloudHiddenDefaults.map { it.lowercase() }.toSet()
            val catMap = LinkedHashMap<String, CategoryEntity>()
            var fallbackSort = cloudCategoryOrder.size
            val profileUpdatedAt = userSnapshot?.updatedAt ?: 0L

            RecipeRepository.DEFAULT_CATEGORIES.forEach { defName ->
                val id = CategoryEntity.normalizeId(defName)
                catMap[id] = CategoryEntity(
                    id = id,
                    name = defName,
                    sortOrder = orderIndexMap[id] ?: fallbackSort++,
                    isGlobal = true,
                    isHidden = id in hiddenSet,
                    iconMetaJson = "",
                    syncStatus = SyncStatus.SYNCED,
                    updatedAt = profileUpdatedAt
                )
            }
            categoriesSnap.documents.forEach { doc ->
                val name = doc.getString("name")?.takeIf { it.isNotBlank() } ?: return@forEach
                val id = CategoryEntity.normalizeId(name)
                val meta = CategoryVisualMeta(
                    name = name,
                    subtitle = doc.getString("subtitle") ?: "$name specialties",
                    iconKey = doc.getString("iconKey") ?: "custom_ai",
                    emoji = doc.getString("emoji").orEmpty(),
                    badgeBgHex = doc.getString("badgeBgHex") ?: "#EDF4EE",
                    accentHex = doc.getString("accentHex") ?: "#1E5631",
                    aiDesigned = doc.getBoolean("aiDesigned") ?: false
                )
                val updatedMs = doc.getTimestamp("updatedAt")?.toDate()?.time
                    ?: doc.getTimestamp("createdAt")?.toDate()?.time
                    ?: profileUpdatedAt
                catMap[id] = CategoryEntity(
                    id = id,
                    name = name,
                    sortOrder = orderIndexMap[id] ?: catMap[id]?.sortOrder ?: fallbackSort++,
                    isGlobal = RecipeRepository.DEFAULT_CATEGORIES.any { it.equals(name, ignoreCase = true) },
                    isHidden = id in hiddenSet,
                    iconMetaJson = CategoryEntity.encodeMeta(meta),
                    syncStatus = SyncStatus.SYNCED,
                    updatedAt = updatedMs
                )
            }

            val meals = schedulesSnap.documents.mapNotNull { doc ->
                val recipeId = doc.getString("recipeId") ?: return@mapNotNull null
                val recipeTitle = doc.getString("recipeTitle") ?: return@mapNotNull null
                val timeMs = (doc.get("scheduledTimeMillis") as? Number)?.toLong() ?: return@mapNotNull null
                val ingredients = (doc.get("ingredients") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                val updatedMs = doc.getTimestamp("updatedAt")?.toDate()?.time
                    ?: doc.getTimestamp("createdAt")?.toDate()?.time
                    ?: 0L
                ScheduledMeal(
                    id = doc.getString("id") ?: doc.id,
                    recipeId = recipeId,
                    recipeTitle = recipeTitle,
                    scheduledTimeMillis = timeMs,
                    remindOneDayEarly = doc.getBoolean("remindOneDayEarly") ?: true,
                    ingredients = ingredients,
                    imageUri = doc.getString("imageUri"),
                    drawableResId = (doc.get("drawableResId") as? Number)?.toInt()
                ).toEntity(
                    syncStatus = SyncStatus.SYNCED,
                    updatedAt = updatedMs,
                    isDeleted = false,
                    deletedAt = null
                )
            }

            val mistakes = mistakesSnap.documents.mapNotNull { doc ->
                val issueType = doc.getString("issueType") ?: return@mapNotNull null
                val displayLabel = doc.getString("displayLabel") ?: issueType
                val preventionTip = doc.getString("preventionTip") ?: return@mapNotNull null
                val record = CookingMistakeRecord(
                    issueType = issueType,
                    displayLabel = displayLabel,
                    recipeId = doc.getString("recipeId") ?: "global",
                    recipeTitle = doc.getString("recipeTitle") ?: "your dish",
                    stepIndex = (doc.get("stepIndex") as? Number)?.toInt() ?: 0,
                    detail = doc.getString("detail").orEmpty(),
                    preventionTip = preventionTip,
                    count = (doc.get("count") as? Number)?.toInt() ?: 1,
                    lastUpdatedMs = (doc.get("lastUpdatedMs") as? Number)?.toLong() ?: 0L
                )
                record.toEntity(
                    id = CookingMistakeEntity.buildStableId(record.issueType, record.recipeId, record.stepIndex),
                    syncStatus = SyncStatus.SYNCED,
                    isDeleted = false,
                    deletedAt = null
                )
            }

            Result.success(
                CloudAccountSnapshot(
                    user = userSnapshot,
                    categories = catMap.values.toList(),
                    recipes = recipes,
                    scheduledMeals = meals,
                    cookingMistakes = mistakes,
                    hasExistingCloudData = hasExistingCloudData,
                    backendName = backendName
                )
            )
        } catch (t: Throwable) {
            Log.w(TAG, "pullAccountSnapshot failed: ${t.message}", t)
            Result.failure(Exception(FirestorePayloadMapper.friendlyFirestoreError(t), t))
        }
    }

    override suspend fun pushPendingChanges(
        context: Context,
        uid: String,
        batch: CloudPushBatch
    ): CloudPushResult {
        val rootRef = userRootRef(uid)
            ?: return CloudPushResult(success = false, errorMessage = "Cloud Firestore is unavailable.")
        if (batch.isEmpty()) return CloudPushResult(success = true)

        val pushedRecipes = LinkedHashSet<String>()
        val pushedMeals = LinkedHashSet<String>()
        val pushedCategories = LinkedHashSet<String>()
        val pushedMistakes = LinkedHashSet<String>()

        return try {
            batch.user?.let { profile ->
                upsertDocPreservingCreatedAt(rootRef) { createdAt, updatedAt ->
                    FirestorePayloadMapper.buildUserProfileMap(
                        uid = uid,
                        displayName = profile.displayName,
                        email = profile.email,
                        cookedCount = profile.cookedCount,
                        dietaryMode = profile.dietaryMode,
                        voiceReadAloud = profile.voiceReadAloud,
                        defaultReminder = profile.defaultReminder,
                        lastCategory = profile.lastCategory,
                        categoryOrder = profile.categoryOrder,
                        hiddenDefaultCategories = profile.hiddenDefaultCategories,
                        createdAt = createdAt,
                        updatedAt = updatedAt,
                        profileDetails = UserProfileDetails(
                            bio = profile.bio,
                            skillLevel = profile.skillLevel,
                            dateOfBirth = profile.dateOfBirth,
                            age = profile.age,
                            gender = profile.gender,
                            phoneNumber = profile.phoneNumber,
                            recoveryEmail = profile.recoveryEmail,
                            photoBase64 = profile.photoBase64,
                            photoUrl = profile.photoUrl
                        ),
                        role = profile.role,
                        isSuspended = profile.isSuspended
                    )
                }
            }

            for (recipeEntity in batch.recipes) {
                val docId = FirestorePayloadMapper.sanitizeDocId(recipeEntity.id, "recipe")
                val ref = rootRef.collection(SUB_RECIPES).document(docId)
                if (recipeEntity.isDeleted || recipeEntity.syncStatus == SyncStatus.PENDING_DELETE) {
                    ref.delete().await()
                } else {
                    upsertDocPreservingCreatedAt(ref) { createdAt, updatedAt ->
                        FirestorePayloadMapper.buildRecipeMap(uid, recipeEntity.toRecipe(), createdAt, updatedAt).second
                    }
                }
                pushedRecipes.add(recipeEntity.id)
            }

            for (catEntity in batch.categories) {
                val docId = FirestorePayloadMapper.categoryDocId(catEntity.name)
                val ref = rootRef.collection(SUB_CATEGORIES).document(docId)
                if (catEntity.isDeleted || catEntity.syncStatus == SyncStatus.PENDING_DELETE) {
                    ref.delete().await()
                } else {
                    val meta = catEntity.toVisualMetaOrNull() ?: CategoryAiDesigner.resolveOffline(catEntity.name)
                    upsertDocPreservingCreatedAt(ref) { createdAt, updatedAt ->
                        FirestorePayloadMapper.buildCategoryMap(uid, meta, createdAt, updatedAt).second
                    }
                }
                pushedCategories.add(catEntity.id)
            }

            for (mealEntity in batch.scheduledMeals) {
                val docId = FirestorePayloadMapper.sanitizeDocId(mealEntity.id, "meal")
                val ref = rootRef.collection(SUB_MEAL_SCHEDULES).document(docId)
                if (mealEntity.isDeleted || mealEntity.syncStatus == SyncStatus.PENDING_DELETE) {
                    ref.delete().await()
                } else {
                    upsertDocPreservingCreatedAt(ref) { createdAt, updatedAt ->
                        FirestorePayloadMapper.buildMealScheduleMap(uid, mealEntity.toScheduledMeal(), createdAt, updatedAt).second
                    }
                }
                pushedMeals.add(mealEntity.id)
            }

            for (mistakeEntity in batch.cookingMistakes) {
                val record = mistakeEntity.toCookingMistakeRecord()
                val docId = FirestorePayloadMapper.mistakeDocId(record)
                val ref = rootRef.collection(SUB_COOKING_MISTAKES).document(docId)
                if (mistakeEntity.isDeleted || mistakeEntity.syncStatus == SyncStatus.PENDING_DELETE) {
                    ref.delete().await()
                } else {
                    upsertDocPreservingCreatedAt(ref) { createdAt, _ ->
                        FirestorePayloadMapper.buildCookingMistakeMap(uid, record, createdAt).second
                    }
                }
                pushedMistakes.add(mistakeEntity.id)
            }

            CloudPushResult(
                success = true,
                pushedRecipeIds = pushedRecipes,
                pushedMealIds = pushedMeals,
                pushedCategoryIds = pushedCategories,
                pushedMistakeIds = pushedMistakes
            )
        } catch (t: Throwable) {
            Log.w(TAG, "pushPendingChanges failed: ${t.message}", t)
            CloudPushResult(
                success = false,
                pushedRecipeIds = pushedRecipes,
                pushedMealIds = pushedMeals,
                pushedCategoryIds = pushedCategories,
                pushedMistakeIds = pushedMistakes,
                errorMessage = FirestorePayloadMapper.friendlyFirestoreError(t)
            )
        }
    }

    private suspend fun upsertDocPreservingCreatedAt(
        docRef: DocumentReference,
        payloadBuilder: (createdAt: Timestamp, updatedAt: Timestamp) -> Map<String, Any?>
    ) {
        val now = Timestamp.now()
        val existingCreatedAt = try {
            docRef.get().await().getTimestamp("createdAt")
        } catch (_: Throwable) {
            null
        }
        docRef.set(payloadBuilder(existingCreatedAt ?: now, now)).await()
    }
}
