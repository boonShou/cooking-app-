package com.example.cookingrecipeui

import android.content.Context
import android.util.Log
import com.example.cookingrecipeui.data.local.AppDatabase
import com.example.cookingrecipeui.data.local.CategoryEntity
import com.example.cookingrecipeui.data.local.CookingMistakeEntity
import com.example.cookingrecipeui.data.local.RecipeEntity
import com.example.cookingrecipeui.data.local.ScheduledMealEntity
import com.example.cookingrecipeui.data.local.SyncStatus
import com.example.cookingrecipeui.data.local.toEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pure-Kotlin Last-Write-Wins (`updatedAt`) conflict resolution and Guest-to-Account
 * merge engine. Kept Android-free so every conflict branch is directly unit-tested on JVM.
 */
object SyncMergeEngine {
    const val THIRTY_DAYS_MILLIS: Long = 30L * 24L * 60L * 60L * 1000L

    /**
     * Merges local Room recipes with pulled cloud recipes using Last-Write-Wins (`updatedAt`),
     * preserving soft-deleted Trash items within the 30-day retention window and marking
     * resolved rows [SyncStatus.SYNCED].
     */
    fun mergeRecipes(
        local: List<RecipeEntity>,
        cloud: List<RecipeEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        retentionMillis: Long = THIRTY_DAYS_MILLIS
    ): List<RecipeEntity> {
        val cutoff = nowMillis - retentionMillis
        val localById = local.associateBy { it.id }
        val cloudById = cloud.associateBy { it.id }
        val allIds = LinkedHashSet<String>().apply {
            addAll(cloudById.keys)
            addAll(localById.keys)
        }

        val merged = mutableListOf<RecipeEntity>()
        for (id in allIds) {
            val l = localById[id]
            val c = cloudById[id]
            val winner: RecipeEntity = when {
                l != null && c != null -> {
                    val chosen = if (l.updatedAt > c.updatedAt) l else c
                    // Preserve local drawable fallback if cloud row lacked drawableResId
                    val safeDrawable = chosen.drawableResId ?: l.drawableResId ?: c.drawableResId
                    val safePhoto = chosen.photoBase64.ifBlank {
                        if (chosen === l) c.photoBase64 else l.photoBase64
                    }
                    chosen.copy(
                        drawableResId = safeDrawable,
                        photoBase64 = safePhoto,
                        syncStatus = SyncStatus.SYNCED
                    )
                }
                l != null -> {
                    // Keep soft-deleted local Trash rows within 30 days and unsynced local edits
                    if (l.isDeleted && l.deletedAt != null && l.deletedAt < cutoff) {
                        continue
                    }
                    val keepStatus = if (l.syncStatus == SyncStatus.PENDING_UPLOAD) {
                        SyncStatus.PENDING_UPLOAD
                    } else {
                        SyncStatus.SYNCED
                    }
                    l.copy(syncStatus = keepStatus)
                }
                c != null -> {
                    if (c.isDeleted && c.deletedAt != null && c.deletedAt < cutoff) {
                        continue
                    }
                    c.copy(syncStatus = SyncStatus.SYNCED)
                }
                else -> continue
            }

            // Purge expired soft-deleted Trash items (> 30 days)
            if (winner.isDeleted && winner.deletedAt != null && winner.deletedAt < cutoff) {
                continue
            }
            merged.add(winner)
        }

        return merged.sortedWith(
            compareBy<RecipeEntity> { it.isDeleted }
                .thenBy { it.displayOrder }
                .thenByDescending { it.updatedAt }
        )
    }

    /**
     * Merges local and cloud `scheduled_meals` using Last-Write-Wins (`updatedAt`).
     */
    fun mergeScheduledMeals(
        local: List<ScheduledMealEntity>,
        cloud: List<ScheduledMealEntity>
    ): List<ScheduledMealEntity> {
        val localById = local.associateBy { it.id }
        val cloudById = cloud.associateBy { it.id }
        val allIds = LinkedHashSet<String>().apply {
            addAll(cloudById.keys)
            addAll(localById.keys)
        }
        val merged = mutableListOf<ScheduledMealEntity>()
        for (id in allIds) {
            val l = localById[id]
            val c = cloudById[id]
            val winner = when {
                l != null && c != null -> if (l.updatedAt > c.updatedAt) l else c
                l != null -> l
                c != null -> c
                else -> continue
            }
            if (!winner.isDeleted) {
                merged.add(winner.copy(syncStatus = SyncStatus.SYNCED))
            }
        }
        return merged.sortedBy { it.scheduledTimeMillis }
    }

    /**
     * Merges local and cloud `categories` using Last-Write-Wins (`updatedAt`).
     */
    fun mergeCategories(
        local: List<CategoryEntity>,
        cloud: List<CategoryEntity>
    ): List<CategoryEntity> {
        val localById = local.associateBy { it.id }
        val cloudById = cloud.associateBy { it.id }
        val allIds = LinkedHashSet<String>().apply {
            addAll(cloudById.keys)
            addAll(localById.keys)
        }
        val merged = mutableListOf<CategoryEntity>()
        for (id in allIds) {
            val l = localById[id]
            val c = cloudById[id]
            val winner = when {
                l != null && c != null -> if (l.updatedAt > c.updatedAt) l else c
                l != null -> l
                c != null -> c
                else -> continue
            }
            merged.add(winner.copy(syncStatus = SyncStatus.SYNCED))
        }
        return merged.sortedWith(compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.name })
    }

    /**
     * Merges local and cloud `cooking_mistakes` using Last-Write-Wins (`lastUpdatedMs`).
     */
    fun mergeCookingMistakes(
        local: List<CookingMistakeEntity>,
        cloud: List<CookingMistakeEntity>
    ): List<CookingMistakeEntity> {
        val localById = local.associateBy { it.id }
        val cloudById = cloud.associateBy { it.id }
        val allIds = LinkedHashSet<String>().apply {
            addAll(cloudById.keys)
            addAll(localById.keys)
        }
        val merged = mutableListOf<CookingMistakeEntity>()
        for (id in allIds) {
            val l = localById[id]
            val c = cloudById[id]
            val winner = when {
                l != null && c != null -> {
                    val newer = if (l.lastUpdatedMs >= c.lastUpdatedMs) l else c
                    newer.copy(count = maxOf(l.count, c.count))
                }
                l != null -> l
                c != null -> c
                else -> continue
            }
            if (!winner.isDeleted) {
                merged.add(winner.copy(syncStatus = SyncStatus.SYNCED))
            }
        }
        return merged.sortedByDescending { it.lastUpdatedMs }.take(60)
    }

    /**
     * Prepares non-default Guest Mode recipes for upload into a signed-in account:
     * - Never overwrites existing cloud recipes.
     * - Appends `" (Local Copy)"` on case-insensitive title collision.
     * - Generates a unique ID if an ID already exists in cloud recipes.
     * - Marks every merged recipe `PENDING_UPLOAD` with `updatedAt = nowMillis`.
     */
    fun prepareGuestRecipesForMerge(
        guestRecipes: List<Recipe>,
        cloudRecipes: List<Recipe>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<RecipeEntity> {
        val cloudIds = cloudRecipes.map { it.id }.toMutableSet()
        val cloudTitlesLower = cloudRecipes.map { it.title.trim().lowercase() }.toMutableSet()

        return guestRecipes
            .filter { !it.id.startsWith("default_") }
            .mapIndexed { idx, guest ->
                val rawTitle = guest.title.trim()
                val titleLower = rawTitle.lowercase()
                val resolvedTitle = if (titleLower in cloudTitlesLower) {
                    var candidate = "$rawTitle (Local Copy)"
                    var suffix = 2
                    while (candidate.lowercase() in cloudTitlesLower) {
                        candidate = "$rawTitle (Local Copy $suffix)"
                        suffix++
                    }
                    candidate
                } else {
                    rawTitle
                }
                cloudTitlesLower.add(resolvedTitle.lowercase())

                val resolvedId = if (guest.id in cloudIds) {
                    "guest_${nowMillis}_${idx}_${guest.id.take(16)}"
                } else {
                    guest.id
                }
                cloudIds.add(resolvedId)

                guest.copy(id = resolvedId, title = resolvedTitle).toEntity(
                    displayOrder = -(idx + 1).toLong(),
                    syncStatus = SyncStatus.PENDING_UPLOAD,
                    updatedAt = nowMillis,
                    isDeleted = false,
                    deletedAt = null
                )
            }
    }

    /**
     * Determines whether the local user profile should be pushed to the cloud during Step 1.
     * - Always returns `true` when [cloudUser] is null (brand-new account needs initial FK row).
     * - Returns `true` for an existing cloud account ONLY if the user modified their local profile
     *   (`localDirty == true`) and `localUpdatedAt >= cloudUser.updatedAt`, preventing a fresh
     *   device login from overwriting an existing cloud profile with local defaults.
     */
    fun shouldPushLocalUserProfile(
        localDirty: Boolean,
        localUpdatedAt: Long,
        cloudUser: CloudUserSnapshot?
    ): Boolean {
        if (cloudUser == null) return true
        return localDirty && localUpdatedAt >= cloudUser.updatedAt
    }

    /**
     * Filters local pending items against pulled cloud timestamps so a stale offline
     * device NEVER overwrites a newer cloud edit (`local.updatedAt >= cloud.updatedAt`).
     */
    fun filterPushableRecipes(
        pendingLocal: List<RecipeEntity>,
        cloudSnapshot: CloudAccountSnapshot?
    ): List<RecipeEntity> {
        if (cloudSnapshot == null) return pendingLocal
        val cloudById = cloudSnapshot.recipes.associateBy { it.id }
        return pendingLocal.filter { localRow ->
            val cloudRow = cloudById[localRow.id]
            cloudRow == null || localRow.updatedAt >= cloudRow.updatedAt
        }
    }
}

/**
 * Unified Offline-First Sync Coordinator executing the Golden 4-Step Sync Order:
 * 1. **PUSH first**: Upload local Room rows with `PENDING_UPLOAD` / `PENDING_DELETE`
 *    without overwriting newer cloud rows (`updatedAt` check).
 * 2. **PULL second**: Fetch cloud rows for `uid` (`users`, `categories`, `recipes`, `scheduled_meals`, `cooking_mistakes`).
 * 3. **MERGE in a Room `@Transaction`**: Resolve two-device conflicts via Last-Write-Wins (`updatedAt`),
 *    preserving soft-deleted Trash for 30 days and marking merged rows `SYNCED`.
 * 4. **RE-ARM ALARMS**: Re-register all upcoming local `AlarmManager` meal reminders via [MealNotificationHelper].
 *
 * Uses [FirebaseSqlSyncManager] when `BuildConfig.USE_FIREBASE_SQL` is true and reachable,
 * automatically falling back to [FirestoreCloudBackendAdapter] (Spark-plan safe) otherwise.
 */
object OfflineFirstSyncCoordinator {

    private const val TAG = "OfflineFirstSync"
    const val STATUS_SAVED_LOCALLY_PENDING = "Saved locally • Sync pending"

    fun selectPrimaryBackend(): CloudDatabaseBackend {
        return if (FirebaseSqlSyncManager.isConfigured()) {
            FirebaseSqlSyncManager
        } else {
            FirestoreCloudBackendAdapter
        }
    }

    /**
     * Runs the full 4-step offline-first sync cycle for the currently signed-in verified user.
     * Never throws or loses local data if offline or if Firebase SQL is unreachable.
     */
    suspend fun syncAllNow(
        context: Context,
        primaryBackend: CloudDatabaseBackend = selectPrimaryBackend(),
        fallbackBackend: CloudDatabaseBackend = FirestoreCloudBackendAdapter
    ): CloudSyncResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val user = FirebaseAuthHelper.currentVerifiedUser()
            ?: return@withContext CloudSyncResult(
                success = false,
                message = STATUS_SAVED_LOCALLY_PENDING
            )

        val uid = user.uid
        val db = AppDatabase.getInstance(appContext)
        RecipeRepository.ensureCategoriesMigrated(appContext)
        MealScheduleRepository.ensureMealsMigrated(appContext)
        CookingMistakeLearner.ensureMigratedToRoom(appContext)

        // Choose live reachable backend (Firebase SQL first when enabled, automatic Firestore fallback)
        var activeBackend = primaryBackend
        var pulledResult = activeBackend.pullAccountSnapshot(appContext, uid)
        if (pulledResult.isFailure && activeBackend !== fallbackBackend && fallbackBackend.isConfigured()) {
            Log.w(
                TAG,
                "${activeBackend.backendName} unavailable (${pulledResult.exceptionOrNull()?.message}); falling back to ${fallbackBackend.backendName}."
            )
            activeBackend = fallbackBackend
            pulledResult = activeBackend.pullAccountSnapshot(appContext, uid)
        }

        if (pulledResult.isFailure) {
            return@withContext CloudSyncResult(
                success = false,
                message = STATUS_SAVED_LOCALLY_PENDING,
                role = UserPreferencesManager.getUserRole(appContext)
            )
        }

        val initialCloud = pulledResult.getOrThrow()
        val now = System.currentTimeMillis()

        // STEP 1 (PUSH FIRST): Push all Room rows with PENDING_UPLOAD / PENDING_DELETE
        // without overwriting newer cloud rows (`updatedAt` check).
        val pendingRecipes = SyncMergeEngine.filterPushableRecipes(
            db.recipeDao().getPendingSyncRecipesSync(),
            initialCloud
        )
        val cloudMealsById = initialCloud.scheduledMeals.associateBy { it.id }
        val pendingMeals = db.scheduledMealDao().getPendingSyncScheduledMealsSync()
            .filter { row ->
                val c = cloudMealsById[row.id]
                c == null || row.updatedAt >= c.updatedAt
            }
        val cloudCatsById = initialCloud.categories.associateBy { it.id }
        val pendingCategories = db.categoryDao().getPendingSyncCategoriesSync()
            .filter { row ->
                val c = cloudCatsById[row.id]
                c == null || row.updatedAt >= c.updatedAt
            }
        val cloudMistakesById = initialCloud.cookingMistakes.associateBy { it.id }
        val pendingMistakes = db.cookingMistakeDao().getPendingSyncMistakesSync()
            .filter { row ->
                val c = cloudMistakesById[row.id]
                c == null || row.lastUpdatedMs >= c.lastUpdatedMs
            }

        val shouldPushUser = SyncMergeEngine.shouldPushLocalUserProfile(
            localDirty = UserPreferencesManager.isProfileDirty(appContext),
            localUpdatedAt = UserPreferencesManager.getProfileUpdatedAt(appContext),
            cloudUser = initialCloud.user
        )
        val pushBatch = CloudPushBatch(
            user = if (shouldPushUser) {
                buildLocalUserSnapshot(appContext, uid, user.email.orEmpty(), now)
            } else {
                null
            },
            categories = pendingCategories,
            recipes = pendingRecipes,
            scheduledMeals = pendingMeals,
            cookingMistakes = pendingMistakes
        )

        val pushResult = if (!pushBatch.isEmpty()) {
            activeBackend.pushPendingChanges(appContext, uid, pushBatch)
        } else {
            CloudPushResult(success = true)
        }

        if (!pushResult.success) {
            return@withContext CloudSyncResult(
                success = false,
                message = STATUS_SAVED_LOCALLY_PENDING,
                role = UserPreferencesManager.getUserRole(appContext)
            )
        }

        if (shouldPushUser) {
            UserPreferencesManager.markProfileSynced(appContext, now)
        }

        // Mark pushed rows SYNCED before Step 2 Pull
        db.runInTransaction {
            pushResult.pushedRecipeIds.forEach { id -> db.recipeDao().markRecipeSyncedSync(id, now) }
            pushResult.pushedMealIds.forEach { id -> db.scheduledMealDao().markScheduledMealSyncedSync(id, now) }
            pushResult.pushedCategoryIds.forEach { id -> db.categoryDao().markCategorySyncedSync(id, now) }
            pushResult.pushedMistakeIds.forEach { id -> db.cookingMistakeDao().markMistakeSyncedSync(id, now) }
        }

        // STEP 2 (PULL SECOND): Re-pull authoritative cloud snapshot after push
        val finalCloud = if (!pushBatch.isEmpty()) {
            activeBackend.pullAccountSnapshot(appContext, uid).getOrElse { initialCloud }
        } else {
            initialCloud
        }

        // STEP 3 (MERGE IN ROOM TRANSACTION): Last-Write-Wins (`updatedAt`) + 30-day Trash preservation
        val activeMealsAfterMerge: List<ScheduledMeal>
        var mergedRecipesCount = 0
        var mergedCategoriesCount = 0
        var mergedMistakesCount = 0

        val mergedMealsHolder = mutableListOf<ScheduledMealEntity>()
        db.runInTransaction {
            val mergedRecipes = SyncMergeEngine.mergeRecipes(
                local = db.recipeDao().getAllRecipesIncludingDeletedSync(),
                cloud = finalCloud.recipes,
                nowMillis = now
            )
            db.recipeDao().replaceAllRecipesSync(mergedRecipes)
            mergedRecipesCount = mergedRecipes.count { !it.isDeleted }

            val mergedCategories = SyncMergeEngine.mergeCategories(
                local = db.categoryDao().getAllCategoriesIncludingDeletedSync(),
                cloud = finalCloud.categories
            )
            if (mergedCategories.isNotEmpty()) {
                db.categoryDao().replaceAllCategoriesSync(mergedCategories)
            }
            mergedCategoriesCount = mergedCategories.count { !it.isDeleted && !it.isHidden }

            val mergedMeals = SyncMergeEngine.mergeScheduledMeals(
                local = db.scheduledMealDao().getAllScheduledMealsIncludingDeletedSync(),
                cloud = finalCloud.scheduledMeals
            )
            db.scheduledMealDao().replaceAllScheduledMealsSync(mergedMeals)
            mergedMealsHolder.addAll(mergedMeals)

            val mergedMistakes = SyncMergeEngine.mergeCookingMistakes(
                local = db.cookingMistakeDao().getAllMistakesIncludingDeletedSync(),
                cloud = finalCloud.cookingMistakes
            )
            db.cookingMistakeDao().replaceAllMistakesSync(mergedMistakes)
            mergedMistakesCount = mergedMistakes.size
        }

        // Apply non-sensitive cloud profile fields locally (never touching local theme/language/API keys)
        finalCloud.user?.let { cloudProfile ->
            val currentLocalDetails = UserPreferencesManager.getProfileDetails(appContext)
            val resolvedName = cloudProfile.displayName.ifBlank { UserPreferencesManager.getChefName(appContext) }
            val resolvedRole = FirestorePayloadMapper.normalizeRole(cloudProfile.role, allowAdmin = true)
            UserPreferencesManager.applyCloudPreferences(
                context = appContext,
                chefName = resolvedName,
                dietaryMode = cloudProfile.dietaryMode,
                voiceEnabled = cloudProfile.voiceReadAloud,
                defaultReminder = cloudProfile.defaultReminder,
                lastCategory = cloudProfile.lastCategory,
                profileDetails = currentLocalDetails.copy(
                    bio = cloudProfile.bio.ifBlank { currentLocalDetails.bio },
                    skillLevel = cloudProfile.skillLevel.ifBlank { currentLocalDetails.skillLevel },
                    dateOfBirth = cloudProfile.dateOfBirth.ifBlank { currentLocalDetails.dateOfBirth },
                    age = cloudProfile.age ?: currentLocalDetails.age,
                    gender = cloudProfile.gender.ifBlank { currentLocalDetails.gender },
                    phoneNumber = cloudProfile.phoneNumber.ifBlank { currentLocalDetails.phoneNumber },
                    recoveryEmail = cloudProfile.recoveryEmail.ifBlank { currentLocalDetails.recoveryEmail },
                    photoBase64 = cloudProfile.photoBase64.ifBlank { currentLocalDetails.photoBase64 },
                    photoUrl = cloudProfile.photoUrl.ifBlank { currentLocalDetails.photoUrl }
                ),
                userRole = resolvedRole
            )
        }

        // STEP 4 (RE-ARM ALARMS): Re-register upcoming local AlarmManager meal reminders
        activeMealsAfterMerge = mergedMealsHolder.filter { !it.isDeleted }.map { it.toScheduledMeal() }
        MealNotificationHelper.rearmUpcomingMealAlarms(appContext, activeMealsAfterMerge, now)

        CloudSyncResult(
            success = true,
            isNewAccount = !finalCloud.hasExistingCloudData,
            recipesCount = mergedRecipesCount,
            categoriesCount = mergedCategoriesCount,
            schedulesCount = activeMealsAfterMerge.size,
            mistakesCount = mergedMistakesCount,
            message = "Synced $mergedRecipesCount menus via ${activeBackend.backendName}.",
            role = UserPreferencesManager.getUserRole(appContext),
            needsRoleSelection = false
        )
    }

    /**
     * Merges preserved Guest Mode recipes into the signed-in user's Room DB as `PENDING_UPLOAD`
     * (renaming title collisions with `" (Local Copy)"`) and immediately pushes them to cloud.
     */
    suspend fun mergeAndUploadGuestRecipes(
        context: Context,
        guestRecipes: List<Recipe>
    ): CloudSyncResult = withContext(Dispatchers.IO) {
        if (guestRecipes.isEmpty()) {
            return@withContext CloudSyncResult(success = true, message = "No guest menus to merge.")
        }
        val appContext = context.applicationContext
        val db = AppDatabase.getInstance(appContext)
        val existingActive = db.recipeDao().getAllRecipesSync().map { it.toRecipe() }
        val now = System.currentTimeMillis()
        val prepared = SyncMergeEngine.prepareGuestRecipesForMerge(
            guestRecipes = guestRecipes,
            cloudRecipes = existingActive,
            nowMillis = now
        )
        if (prepared.isNotEmpty()) {
            db.recipeDao().upsertRecipesSync(prepared)
            prepared.forEach { entity ->
                RecipeRepository.ensureCategoryRegistered(appContext, entity.category)
            }
        }
        syncAllNow(appContext)
    }

    fun hasPendingLocalUploads(context: Context): Boolean {
        val db = AppDatabase.getInstance(context.applicationContext)
        return db.recipeDao().getPendingSyncRecipesSync().isNotEmpty() ||
            db.scheduledMealDao().getPendingSyncScheduledMealsSync().isNotEmpty() ||
            db.categoryDao().getPendingSyncCategoriesSync().isNotEmpty() ||
            db.cookingMistakeDao().getPendingSyncMistakesSync().isNotEmpty()
    }

    private fun buildLocalUserSnapshot(
        context: Context,
        uid: String,
        email: String,
        now: Long
    ): CloudUserSnapshot {
        val details = UserPreferencesManager.getProfileDetails(context)
        return CloudUserSnapshot(
            uid = uid,
            displayName = UserPreferencesManager.getChefName(context),
            email = email,
            role = UserPreferencesManager.getUserRole(context),
            isSuspended = false,
            cookedCount = RecipeRepository.getCookedCount(context),
            dietaryMode = UserPreferencesManager.getDietaryMode(context),
            bio = details.bio,
            skillLevel = details.skillLevel,
            photoBase64 = details.photoBase64,
            photoUrl = details.photoUrl,
            dateOfBirth = details.dateOfBirth,
            age = details.age,
            gender = details.gender,
            phoneNumber = details.phoneNumber,
            recoveryEmail = details.recoveryEmail,
            voiceReadAloud = UserPreferencesManager.isVoiceReadAloudEnabled(context),
            defaultReminder = UserPreferencesManager.getDefaultReminder(context),
            lastCategory = UserPreferencesManager.getLastCategory(context),
            categoryOrder = RecipeRepository.getCategoryOrder(context),
            hiddenDefaultCategories = RecipeRepository.getHiddenDefaultCategoriesSnapshot(context),
            createdAt = now,
            updatedAt = now
        )
    }
}
