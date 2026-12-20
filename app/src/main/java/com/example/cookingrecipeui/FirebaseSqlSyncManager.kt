package com.example.cookingrecipeui

import android.content.Context
import android.util.Log
import com.example.cookingrecipeui.data.local.CategoryEntity
import com.example.cookingrecipeui.data.local.CookingMistakeEntity
import com.example.cookingrecipeui.data.local.RecipeEntity
import com.example.cookingrecipeui.data.local.ScheduledMealEntity
import com.example.cookingrecipeui.data.local.SyncStatus
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Firebase SQL (Firebase Data Connect — Cloud SQL PostgreSQL) backend implementation.
 *
 * Connects to the Firebase Data Connect GraphQL/SQL endpoint (local emulator or deployed
 * Cloud SQL service URL configured via `BuildConfig.FIREBASE_SQL_ENDPOINT` and enabled via
 * `BuildConfig.USE_FIREBASE_SQL`) using OkHttp authenticated with the signed-in Firebase ID token.
 */
object FirebaseSqlSyncManager : CloudDatabaseBackend {

    private const val TAG = "FirebaseSqlSync"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val gson = Gson()
    private val stringListType = object : TypeToken<List<String>>() {}.type

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    override val backendName: String = "Firebase SQL (PostgreSQL)"

    override fun isConfigured(): Boolean {
        return BuildConfig.USE_FIREBASE_SQL && BuildConfig.FIREBASE_SQL_ENDPOINT.isNotBlank()
    }

    override suspend fun pullAccountSnapshot(context: Context, uid: String): Result<CloudAccountSnapshot> {
        if (!isConfigured()) {
            return Result.failure(IllegalStateException("Firebase SQL is disabled in BuildConfig."))
        }
        val idToken = resolveIdToken()
            ?: return Result.failure(IllegalStateException("Signed-in Firebase ID token unavailable."))

        val response = executeOperation(
            endpoint = BuildConfig.FIREBASE_SQL_ENDPOINT,
            idToken = idToken,
            operationName = "GetMyCloudSnapshot",
            variables = emptyMap()
        )
        return response.map { dataObj ->
            parseSnapshotResponse(uid, dataObj)
        }
    }

    override suspend fun pushPendingChanges(
        context: Context,
        uid: String,
        batch: CloudPushBatch
    ): CloudPushResult {
        if (!isConfigured()) {
            return CloudPushResult(success = false, errorMessage = "Firebase SQL is disabled.")
        }
        if (batch.isEmpty()) return CloudPushResult(success = true)

        val idToken = resolveIdToken()
            ?: return CloudPushResult(success = false, errorMessage = "Signed-in Firebase ID token unavailable.")

        val endpoint = BuildConfig.FIREBASE_SQL_ENDPOINT
        val pushedRecipes = LinkedHashSet<String>()
        val pushedMeals = LinkedHashSet<String>()
        val pushedCategories = LinkedHashSet<String>()
        val pushedMistakes = LinkedHashSet<String>()

        try {
            // 1. Ensure User row exists first (FK parent for categories, recipes, meals, mistakes)
            batch.user?.let { profile ->
                val userVars = mapOf(
                    "displayName" to profile.displayName.ifBlank { "Home Chef" },
                    "email" to profile.email,
                    "role" to profile.role,
                    "cookedCount" to profile.cookedCount,
                    "dietaryMode" to profile.dietaryMode,
                    "bio" to profile.bio,
                    "skillLevel" to profile.skillLevel,
                    "photoBase64" to profile.photoBase64,
                    "photoUrl" to profile.photoUrl,
                    "createdAt" to (profile.createdAt.takeIf { it > 0L } ?: System.currentTimeMillis()),
                    "updatedAt" to (profile.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis())
                )
                executeOperation(endpoint, idToken, "UpsertMyUserProfile", userVars).getOrThrow()
            }

            // 2. Push pending categories
            for (cat in batch.categories) {
                val vars = mutableMapOf<String, Any?>(
                    "id" to cat.id,
                    "name" to cat.name,
                    "sortOrder" to cat.sortOrder,
                    "isGlobal" to cat.isGlobal,
                    "isHidden" to cat.isHidden,
                    "iconMetaJson" to cat.iconMetaJson,
                    "isDeleted" to (cat.isDeleted || cat.syncStatus == SyncStatus.PENDING_DELETE),
                    "deletedAt" to cat.deletedAt,
                    "updatedAt" to cat.updatedAt
                )
                executeOperation(endpoint, idToken, "UpsertMyCategory", vars).getOrThrow()
                pushedCategories.add(cat.id)
            }

            // 3. Push pending recipes (including soft-deleted rows so Trash syncs across devices)
            for (recipe in batch.recipes) {
                if (recipe.syncStatus == SyncStatus.PENDING_DELETE) {
                    executeOperation(endpoint, idToken, "DeleteMyRecipe", mapOf("id" to recipe.id)).getOrThrow()
                } else {
                    val vars = mutableMapOf<String, Any?>(
                        "id" to recipe.id,
                        "title" to recipe.title,
                        "category" to recipe.category,
                        "country" to recipe.country,
                        "prepTime" to recipe.prepTime,
                        "calories" to recipe.calories,
                        "rating" to recipe.rating,
                        "chefName" to recipe.chefName,
                        "description" to recipe.description,
                        "ingredientsJson" to gson.toJson(recipe.ingredients),
                        "stepsJson" to gson.toJson(recipe.steps),
                        "imageUrl" to recipe.imageUri,
                        "photoBase64" to recipe.photoBase64,
                        "isSaved" to recipe.isSaved,
                        "librarySource" to recipe.librarySource,
                        "isFeatured" to recipe.isFeatured,
                        "likesCount" to recipe.likesCount,
                        "displayOrder" to recipe.displayOrder,
                        "isDeleted" to recipe.isDeleted,
                        "deletedAt" to recipe.deletedAt,
                        "updatedAt" to recipe.updatedAt
                    )
                    executeOperation(endpoint, idToken, "UpsertMyRecipe", vars).getOrThrow()
                }
                pushedRecipes.add(recipe.id)
            }

            // 4. Push pending scheduled meals
            for (meal in batch.scheduledMeals) {
                if (meal.syncStatus == SyncStatus.PENDING_DELETE) {
                    executeOperation(endpoint, idToken, "DeleteMyScheduledMeal", mapOf("id" to meal.id)).getOrThrow()
                } else {
                    val vars = mutableMapOf<String, Any?>(
                        "id" to meal.id,
                        "recipeId" to meal.recipeId.ifBlank { null },
                        "recipeTitle" to meal.recipeTitle,
                        "scheduledTimeMillis" to meal.scheduledTimeMillis,
                        "remindOneDayEarly" to meal.remindOneDayEarly,
                        "ingredientsJson" to gson.toJson(meal.ingredients),
                        "isDeleted" to meal.isDeleted,
                        "deletedAt" to meal.deletedAt,
                        "updatedAt" to meal.updatedAt
                    )
                    executeOperation(endpoint, idToken, "UpsertMyScheduledMeal", vars).getOrThrow()
                }
                pushedMeals.add(meal.id)
            }

            // 5. Push pending cooking mistakes
            for (mistake in batch.cookingMistakes) {
                val vars = mutableMapOf<String, Any?>(
                    "id" to mistake.id,
                    "issueType" to mistake.issueType,
                    "displayLabel" to mistake.displayLabel,
                    "recipeId" to mistake.recipeId,
                    "recipeTitle" to mistake.recipeTitle,
                    "stepIndex" to mistake.stepIndex,
                    "detail" to mistake.detail,
                    "preventionTip" to mistake.preventionTip,
                    "count" to mistake.count,
                    "lastUpdatedMs" to mistake.lastUpdatedMs,
                    "isDeleted" to (mistake.isDeleted || mistake.syncStatus == SyncStatus.PENDING_DELETE),
                    "deletedAt" to mistake.deletedAt
                )
                executeOperation(endpoint, idToken, "UpsertMyCookingMistake", vars).getOrThrow()
                pushedMistakes.add(mistake.id)
            }

            return CloudPushResult(
                success = true,
                pushedRecipeIds = pushedRecipes,
                pushedMealIds = pushedMeals,
                pushedCategoryIds = pushedCategories,
                pushedMistakeIds = pushedMistakes
            )
        } catch (t: Throwable) {
            Log.w(TAG, "pushPendingChanges failed: ${t.message}", t)
            return CloudPushResult(
                success = false,
                pushedRecipeIds = pushedRecipes,
                pushedMealIds = pushedMeals,
                pushedCategoryIds = pushedCategories,
                pushedMistakeIds = pushedMistakes,
                errorMessage = t.message ?: "Firebase SQL endpoint unreachable."
            )
        }
    }

    private suspend fun resolveIdToken(): String? {
        return try {
            FirebaseAuthHelper.currentVerifiedUser()?.getIdToken(false)?.await()?.token
        } catch (_: Throwable) {
            null
        }
    }

    private val queryOperations = setOf(
        "GetMyCloudSnapshot",
        "ListChefLibraryRecipes",
        "ListCommunityLibraryRecipes",
        "AdminListUsers"
    )

    internal fun resolveOperationUrl(endpoint: String, operationName: String): String {
        val trimmed = endpoint.trim().trimEnd('/')
        val base = trimmed
            .removeSuffix(":executeGraphql")
            .removeSuffix(":executeQuery")
            .removeSuffix(":executeMutation")
        val action = if (operationName in queryOperations) ":executeQuery" else ":executeMutation"
        return "$base$action"
    }

    internal suspend fun executeOperation(
        endpoint: String,
        idToken: String,
        operationName: String,
        variables: Map<String, Any?>
    ): Result<JsonObject> = withContext(Dispatchers.IO) {
        try {
            val targetUrl = resolveOperationUrl(endpoint, operationName)
            val payload = mapOf(
                "operationName" to operationName,
                "variables" to variables
            )
            val bodyJson = gson.toJson(payload)
            val request = Request.Builder()
                .url(targetUrl)
                .addHeader("Authorization", "Bearer $idToken")
                .addHeader("X-Firebase-Auth-Token", idToken)
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Firebase SQL HTTP ${resp.code}: ${raw.take(200)}")
                    )
                }
                val root = JsonParser.parseString(raw).asJsonObject
                val errors = root.getAsJsonArray("errors")
                if (errors != null && errors.size() > 0) {
                    val msg = errors[0].asJsonObject.get("message")?.asString ?: "GraphQL error"
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val data = root.getAsJsonObject("data") ?: JsonObject()
                Result.success(data)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Pure parser converting a Firebase Data Connect `GetMyCloudSnapshot` JSON payload
     * into strongly-typed Room entities (unit-testable on JVM).
     */
    internal fun parseSnapshotResponse(uid: String, data: JsonObject): CloudAccountSnapshot {
        val userObj = data.get("user")?.takeIf { it.isJsonObject }?.asJsonObject
        val user = userObj?.let { u ->
            CloudUserSnapshot(
                uid = u.str("uid").ifBlank { uid },
                displayName = u.str("displayName"),
                email = u.str("email"),
                role = u.str("role").ifBlank { UserPreferencesManager.ROLE_USER },
                isSuspended = u.bool("isSuspended", false),
                cookedCount = u.int("cookedCount", 0),
                dietaryMode = u.str("dietaryMode").ifBlank { UserPreferencesManager.DEFAULT_DIETARY_MODE },
                bio = u.str("bio"),
                skillLevel = u.str("skillLevel").ifBlank { UserPreferencesManager.DEFAULT_SKILL_LEVEL },
                photoBase64 = u.str("photoBase64"),
                photoUrl = u.str("photoUrl"),
                createdAt = u.long("createdAt", 0L),
                updatedAt = u.long("updatedAt", 0L)
            )
        }

        val categories = data.getAsJsonArray("categories")?.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val o = el.asJsonObject
            val id = o.str("id").ifBlank { return@mapNotNull null }
            CategoryEntity(
                id = id,
                name = o.str("name").ifBlank { id },
                sortOrder = o.int("sortOrder", 0),
                isGlobal = o.bool("isGlobal", false),
                isHidden = o.bool("isHidden", false),
                iconMetaJson = o.str("iconMetaJson"),
                syncStatus = SyncStatus.SYNCED,
                updatedAt = o.long("updatedAt", 0L),
                isDeleted = o.bool("isDeleted", false),
                deletedAt = o.nullableLong("deletedAt")
            )
        }.orEmpty()

        val recipes = data.getAsJsonArray("recipes")?.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val o = el.asJsonObject
            val id = o.str("id").ifBlank { return@mapNotNull null }
            val title = o.str("title").ifBlank { return@mapNotNull null }
            val category = o.str("category").ifBlank { "Western" }
            RecipeEntity(
                id = id,
                title = title,
                category = category,
                prepTime = o.str("prepTime").ifBlank { "20 min" },
                calories = o.str("calories").ifBlank { "400 kcal" },
                rating = o.str("rating").ifBlank { "4.8" },
                chefName = o.str("chefName").ifBlank { "Home Chef" },
                description = o.str("description"),
                ingredients = decodeStringList(o.str("ingredientsJson")),
                steps = decodeStringList(o.str("stepsJson")),
                imageUri = o.nullableStr("imageUrl"),
                drawableResId = null,
                isSaved = o.bool("isSaved", false),
                country = o.str("country").ifBlank { "🌍 International" },
                authorUid = o.str("authorUid"),
                authorRole = "",
                authorAvatarBase64 = "",
                photoBase64 = o.str("photoBase64"),
                likesCount = o.int("likesCount", 0),
                librarySource = o.str("librarySource"),
                isFeatured = o.bool("isFeatured", false),
                displayOrder = o.long("displayOrder", 0L),
                syncStatus = SyncStatus.SYNCED,
                updatedAt = o.long("updatedAt", 0L),
                isDeleted = o.bool("isDeleted", false),
                deletedAt = o.nullableLong("deletedAt")
            )
        }.orEmpty()

        val meals = data.getAsJsonArray("scheduledMeals")?.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val o = el.asJsonObject
            val id = o.str("id").ifBlank { return@mapNotNull null }
            ScheduledMealEntity(
                id = id,
                recipeId = o.str("recipeId"),
                recipeTitle = o.str("recipeTitle"),
                scheduledTimeMillis = o.long("scheduledTimeMillis", 0L),
                remindOneDayEarly = o.bool("remindOneDayEarly", true),
                ingredients = decodeStringList(o.str("ingredientsJson")),
                imageUri = null,
                drawableResId = null,
                syncStatus = SyncStatus.SYNCED,
                updatedAt = o.long("updatedAt", 0L),
                isDeleted = o.bool("isDeleted", false),
                deletedAt = o.nullableLong("deletedAt")
            )
        }.orEmpty()

        val mistakes = data.getAsJsonArray("cookingMistakes")?.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val o = el.asJsonObject
            val id = o.str("id").ifBlank { return@mapNotNull null }
            CookingMistakeEntity(
                id = id,
                issueType = o.str("issueType"),
                displayLabel = o.str("displayLabel"),
                recipeId = o.str("recipeId"),
                recipeTitle = o.str("recipeTitle"),
                stepIndex = o.int("stepIndex", 0),
                detail = o.str("detail"),
                preventionTip = o.str("preventionTip"),
                count = o.int("count", 1),
                lastUpdatedMs = o.long("lastUpdatedMs", 0L),
                syncStatus = SyncStatus.SYNCED,
                isDeleted = o.bool("isDeleted", false),
                deletedAt = o.nullableLong("deletedAt")
            )
        }.orEmpty()

        return CloudAccountSnapshot(
            user = user,
            categories = categories,
            recipes = recipes,
            scheduledMeals = meals,
            cookingMistakes = mistakes,
            hasExistingCloudData = user != null || recipes.isNotEmpty(),
            backendName = backendName
        )
    }

    private fun decodeStringList(rawJson: String): List<String> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            gson.fromJson<List<String>>(rawJson, stringListType) ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun JsonObject.str(key: String): String =
        get(key)?.takeIf { !it.isJsonNull }?.asString.orEmpty()

    private fun JsonObject.nullableStr(key: String): String? =
        get(key)?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

    private fun JsonObject.bool(key: String, defaultValue: Boolean): Boolean {
        val el = get(key)?.takeIf { !it.isJsonNull } ?: return defaultValue
        return try {
            el.asBoolean
        } catch (_: Throwable) {
            defaultValue
        }
    }

    private fun JsonObject.int(key: String, defaultValue: Int): Int {
        val el = get(key)?.takeIf { !it.isJsonNull } ?: return defaultValue
        return parseLongOrNull(el)?.toInt() ?: defaultValue
    }

    private fun JsonObject.long(key: String, defaultValue: Long): Long {
        val el = get(key)?.takeIf { !it.isJsonNull } ?: return defaultValue
        return parseLongOrNull(el) ?: defaultValue
    }

    private fun JsonObject.nullableLong(key: String): Long? {
        val el = get(key)?.takeIf { !it.isJsonNull } ?: return null
        return parseLongOrNull(el)
    }

    private fun parseLongOrNull(el: JsonElement): Long? {
        return try {
            if (el.isJsonPrimitive && el.asJsonPrimitive.isNumber) {
                el.asLong
            } else {
                el.asString.trim().toLongOrNull()
            }
        } catch (_: Throwable) {
            null
        }
    }
}
