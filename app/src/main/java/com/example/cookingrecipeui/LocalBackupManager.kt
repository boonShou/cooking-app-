package com.example.cookingrecipeui

import android.content.Context
import android.net.Uri
import com.example.cookingrecipeui.data.local.AppDatabase
import com.example.cookingrecipeui.data.local.CategoryEntity
import com.example.cookingrecipeui.data.local.CookingMistakeEntity
import com.example.cookingrecipeui.data.local.RecipeEntity
import com.example.cookingrecipeui.data.local.ScheduledMealEntity
import com.example.cookingrecipeui.data.local.SyncStatus
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/**
 * Versioned offline backup payload serializing all 4 Room SQLite tables:
 * `recipes` (including `photoBase64`), `scheduled_meals`, `categories`, and `cooking_mistakes`.
 */
data class LocalBackupPayload(
    val schemaVersion: Int = LocalBackupManager.CURRENT_SCHEMA_VERSION,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val appId: String = "com.example.cookingrecipeui",
    val recipes: List<RecipeEntity> = emptyList(),
    val scheduledMeals: List<ScheduledMealEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val cookingMistakes: List<CookingMistakeEntity> = emptyList()
)

data class BackupOperationSummary(
    val recipesCount: Int,
    val scheduledMealsCount: Int,
    val categoriesCount: Int,
    val cookingMistakesCount: Int,
    val rearmedAlarmsCount: Int = 0
)

/**
 * Offline JSON backup export & import manager using Android Storage Access Framework (SAF).
 * Pure encode/decode and merge functions are Android-free for direct JVM unit testing.
 */
object LocalBackupManager {
    const val CURRENT_SCHEMA_VERSION = 1
    private val prettyGson: Gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
    private val parserGson: Gson = Gson()

    /**
     * Serializes a [LocalBackupPayload] to UTF-8 JSON (preserving Unicode and Base64 photos).
     */
    fun encodeBackupJson(payload: LocalBackupPayload): String {
        return prettyGson.toJson(payload)
    }

    /**
     * Safely validates and parses an exported JSON string into [LocalBackupPayload].
     */
    fun decodeBackupJson(rawJson: String): Result<LocalBackupPayload> {
        val trimmed = rawJson.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("Backup file is empty."))
        }
        return try {
            val parsed = parserGson.fromJson(trimmed, LocalBackupPayload::class.java)
                ?: return Result.failure(IllegalArgumentException("Backup file could not be parsed."))
            if (parsed.schemaVersion < 1) {
                return Result.failure(IllegalArgumentException("Unsupported backup schema version (${parsed.schemaVersion})."))
            }
            if (parsed.schemaVersion > CURRENT_SCHEMA_VERSION) {
                return Result.failure(
                    IllegalArgumentException("Backup schema v${parsed.schemaVersion} requires a newer app version.")
                )
            }
            // Guard against missing/null lists from hand-edited JSON files
            val safeRecipes = (parsed.recipes as List<RecipeEntity>?).orEmpty()
                .filter { !it.id.isNullOrBlank() && !it.title.isNullOrBlank() }
                .map { r ->
                    r.copy(
                        category = (r.category as String?).orEmpty().ifBlank { "Western" },
                        prepTime = (r.prepTime as String?).orEmpty().ifBlank { "20 min" },
                        calories = (r.calories as String?).orEmpty().ifBlank { "400 kcal" },
                        rating = (r.rating as String?).orEmpty().ifBlank { "4.8" },
                        chefName = (r.chefName as String?).orEmpty().ifBlank { "Home Chef" },
                        description = (r.description as String?).orEmpty(),
                        ingredients = (r.ingredients as List<String>?).orEmpty(),
                        steps = (r.steps as List<String>?).orEmpty(),
                        country = (r.country as String?).orEmpty().ifBlank { "🌍 International" },
                        authorUid = (r.authorUid as String?).orEmpty(),
                        authorRole = (r.authorRole as String?).orEmpty(),
                        authorAvatarBase64 = (r.authorAvatarBase64 as String?).orEmpty(),
                        photoBase64 = (r.photoBase64 as String?).orEmpty(),
                        librarySource = (r.librarySource as String?).orEmpty(),
                        syncStatus = (r.syncStatus as String?).orEmpty().ifBlank { SyncStatus.SYNCED }
                    )
                }
            val safeMeals = (parsed.scheduledMeals as List<ScheduledMealEntity>?).orEmpty()
                .filter { !it.id.isNullOrBlank() && !it.recipeTitle.isNullOrBlank() }
                .map { m ->
                    m.copy(
                        recipeId = (m.recipeId as String?).orEmpty(),
                        ingredients = (m.ingredients as List<String>?).orEmpty(),
                        syncStatus = (m.syncStatus as String?).orEmpty().ifBlank { SyncStatus.SYNCED }
                    )
                }
            val safeCategories = (parsed.categories as List<CategoryEntity>?).orEmpty()
                .filter { !it.id.isNullOrBlank() && !it.name.isNullOrBlank() }
                .map { c ->
                    c.copy(
                        id = c.id.trim().lowercase(),
                        iconMetaJson = (c.iconMetaJson as String?).orEmpty(),
                        syncStatus = (c.syncStatus as String?).orEmpty().ifBlank { SyncStatus.SYNCED }
                    )
                }
            val safeMistakes = (parsed.cookingMistakes as List<CookingMistakeEntity>?).orEmpty()
                .filter { !it.id.isNullOrBlank() && !it.issueType.isNullOrBlank() }
                .map { mk ->
                    mk.copy(
                        displayLabel = (mk.displayLabel as String?).orEmpty().ifBlank { mk.issueType },
                        recipeId = (mk.recipeId as String?).orEmpty().ifBlank { "global" },
                        recipeTitle = (mk.recipeTitle as String?).orEmpty().ifBlank { "your dish" },
                        detail = (mk.detail as String?).orEmpty(),
                        preventionTip = (mk.preventionTip as String?).orEmpty(),
                        syncStatus = (mk.syncStatus as String?).orEmpty().ifBlank { SyncStatus.SYNCED }
                    )
                }

            Result.success(
                parsed.copy(
                    recipes = safeRecipes,
                    scheduledMeals = safeMeals,
                    categories = safeCategories,
                    cookingMistakes = safeMistakes
                )
            )
        } catch (t: Throwable) {
            Result.failure(IllegalArgumentException("Invalid JSON backup file: ${t.message}", t))
        }
    }

    /**
     * Pure non-destructive merge helper for recipes during backup import:
     * merges by `id` + `updatedAt` without wiping existing local menus, and marks
     * newly added or updated imported rows `PENDING_UPLOAD` when [markPendingUpload] is true.
     */
    fun mergeImportedRecipes(
        existing: List<RecipeEntity>,
        imported: List<RecipeEntity>,
        markPendingUpload: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): List<RecipeEntity> {
        val byId = existing.associateBy { it.id }.toMutableMap()
        imported.forEach { incoming ->
            val current = byId[incoming.id]
            if (current == null || incoming.updatedAt >= current.updatedAt) {
                byId[incoming.id] = incoming.copy(
                    syncStatus = if (markPendingUpload) SyncStatus.PENDING_UPLOAD else incoming.syncStatus,
                    updatedAt = maxOf(incoming.updatedAt, if (markPendingUpload) nowMillis else incoming.updatedAt)
                )
            }
        }
        return byId.values.sortedWith(compareBy<RecipeEntity> { it.isDeleted }.thenBy { it.displayOrder })
    }

    /**
     * Exports all 4 Room SQLite tables into the user-chosen SAF document [uri].
     */
    suspend fun exportToUri(context: Context, uri: Uri): Result<BackupOperationSummary> =
        withContext(Dispatchers.IO) {
            try {
                val appContext = context.applicationContext
                RecipeRepository.ensureCategoriesMigrated(appContext)
                MealScheduleRepository.ensureMealsMigrated(appContext)
                CookingMistakeLearner.ensureMigratedToRoom(appContext)

                val db = AppDatabase.getInstance(appContext)
                val payload = LocalBackupPayload(
                    schemaVersion = CURRENT_SCHEMA_VERSION,
                    exportedAtMillis = System.currentTimeMillis(),
                    recipes = db.recipeDao().getAllRecipesIncludingDeletedSync(),
                    scheduledMeals = db.scheduledMealDao().getAllScheduledMealsSync(),
                    categories = db.categoryDao().getAllCategoriesSync(),
                    cookingMistakes = db.cookingMistakeDao().getAllMistakesSync()
                )
                val json = encodeBackupJson(payload)
                val outStream = appContext.contentResolver.openOutputStream(uri, "wt")
                    ?: return@withContext Result.failure(IllegalStateException("Unable to open destination file."))
                outStream.use { stream ->
                    stream.write(json.toByteArray(StandardCharsets.UTF_8))
                    stream.flush()
                }
                Result.success(
                    BackupOperationSummary(
                        recipesCount = payload.recipes.size,
                        scheduledMealsCount = payload.scheduledMeals.size,
                        categoriesCount = payload.categories.size,
                        cookingMistakesCount = payload.cookingMistakes.size
                    )
                )
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    /**
     * Imports a versioned `.json` backup from SAF [uri], merges all 4 tables non-destructively
     * into Room SQLite inside a transaction, marks imported records `PENDING_UPLOAD` if signed in,
     * and re-arms upcoming meal reminders.
     */
    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        isSignedIn: Boolean = FirebaseAuthHelper.isVerifiedSignedIn()
    ): Result<BackupOperationSummary> = withContext(Dispatchers.IO) {
        try {
            val appContext = context.applicationContext
            val rawJson = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).readText()
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected backup file."))

            val payload = decodeBackupJson(rawJson).getOrElse { return@withContext Result.failure(it) }
            val db = AppDatabase.getInstance(appContext)
            val now = System.currentTimeMillis()
            val importSyncStatus = if (isSignedIn) SyncStatus.PENDING_UPLOAD else SyncStatus.SYNCED

            val activeMealsAfterImport = mutableListOf<ScheduledMeal>()
            db.runInTransaction {
                // 1. Merge recipes without wiping existing local menus
                val mergedRecipes = mergeImportedRecipes(
                    existing = db.recipeDao().getAllRecipesIncludingDeletedSync(),
                    imported = payload.recipes,
                    markPendingUpload = isSignedIn,
                    nowMillis = now
                )
                db.recipeDao().upsertRecipesSync(mergedRecipes)

                // 2. Merge categories by id + updatedAt
                val existingCats = db.categoryDao().getAllCategoriesIncludingDeletedSync().associateBy { it.id }
                val catsToUpsert = payload.categories.mapNotNull { incoming ->
                    val current = existingCats[incoming.id]
                    if (current == null || incoming.updatedAt >= current.updatedAt) {
                        incoming.copy(
                            syncStatus = importSyncStatus,
                            updatedAt = maxOf(incoming.updatedAt, if (isSignedIn) now else incoming.updatedAt)
                        )
                    } else null
                }
                if (catsToUpsert.isNotEmpty()) {
                    db.categoryDao().upsertCategoriesSync(catsToUpsert)
                }

                // 3. Merge scheduled meals by id + updatedAt
                val existingMeals = db.scheduledMealDao().getAllScheduledMealsIncludingDeletedSync().associateBy { it.id }
                val mealsToUpsert = payload.scheduledMeals.mapNotNull { incoming ->
                    val current = existingMeals[incoming.id]
                    if (current == null || incoming.updatedAt >= current.updatedAt) {
                        incoming.copy(
                            syncStatus = importSyncStatus,
                            updatedAt = maxOf(incoming.updatedAt, if (isSignedIn) now else incoming.updatedAt)
                        )
                    } else null
                }
                if (mealsToUpsert.isNotEmpty()) {
                    db.scheduledMealDao().upsertScheduledMealsSync(mealsToUpsert)
                }
                activeMealsAfterImport.addAll(
                    db.scheduledMealDao().getAllScheduledMealsSync().map { it.toScheduledMeal() }
                )

                // 4. Merge cooking mistakes by id + lastUpdatedMs
                val existingMistakes = db.cookingMistakeDao().getAllMistakesIncludingDeletedSync().associateBy { it.id }
                val mistakesToUpsert = payload.cookingMistakes.mapNotNull { incoming ->
                    val current = existingMistakes[incoming.id]
                    if (current == null || incoming.lastUpdatedMs >= current.lastUpdatedMs) {
                        incoming.copy(
                            syncStatus = importSyncStatus,
                            lastUpdatedMs = maxOf(incoming.lastUpdatedMs, if (isSignedIn) now else incoming.lastUpdatedMs)
                        )
                    } else null
                }
                if (mistakesToUpsert.isNotEmpty()) {
                    db.cookingMistakeDao().upsertMistakesSync(mistakesToUpsert)
                }
            }

            // Re-arm all upcoming local AlarmManager reminders
            val rearmedCount = MealNotificationHelper.rearmUpcomingMealAlarms(
                context = appContext,
                meals = activeMealsAfterImport,
                nowMillis = now
            )

            // Trigger cloud sync if signed in
            if (isSignedIn) {
                OfflineFirstSyncCoordinator.syncAllNow(appContext)
            }

            Result.success(
                BackupOperationSummary(
                    recipesCount = payload.recipes.size,
                    scheduledMealsCount = payload.scheduledMeals.size,
                    categoriesCount = payload.categories.size,
                    cookingMistakesCount = payload.cookingMistakes.size,
                    rearmedAlarmsCount = rearmedCount
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
