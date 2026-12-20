package com.example.cookingrecipeui

import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.cookingrecipeui.data.local.AppDatabase
import com.example.cookingrecipeui.data.local.CategoryEntity
import com.example.cookingrecipeui.data.local.CookingMistakeEntity
import com.example.cookingrecipeui.data.local.RecipeEntity
import com.example.cookingrecipeui.data.local.ScheduledMealEntity
import com.example.cookingrecipeui.data.local.SyncStatus
import com.example.cookingrecipeui.data.local.toEntity
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * Comprehensive JVM unit tests covering:
 * - Room v1 -> v2 explicit MIGRATION_1_2 SQL statements
 * - Soft delete, Trash retention, restore, and 30-day auto-purge
 * - Last-Write-Wins (updatedAt) conflict resolution across all 4 tables
 * - Guest-to-Account merge with "(Local Copy)" collision protection
 * - LocalBackupManager JSON export/import round-trip (Unicode + photoBase64 + validation)
 * - FirebaseSqlSyncManager GraphQL snapshot JSON parsing
 */
class DualSqlSyncAndBackupTest {

    private fun sampleRecipeEntity(
        id: String,
        title: String,
        updatedAt: Long = 1_000L,
        syncStatus: String = SyncStatus.SYNCED,
        isDeleted: Boolean = false,
        deletedAt: Long? = null,
        photoBase64: String = "",
        displayOrder: Long = 0L
    ): RecipeEntity {
        return Recipe(
            id = id,
            title = title,
            category = "Asian",
            prepTime = "25 min",
            calories = "510 kcal",
            description = "Delicious $title",
            ingredients = listOf("Rice", "🌶️ Chili", "Coconut milk"),
            steps = listOf("Prep ingredients", "Cook gently"),
            photoBase64 = photoBase64,
            country = "🇲🇾 Malaysia"
        ).toEntity(
            displayOrder = displayOrder,
            syncStatus = syncStatus,
            updatedAt = updatedAt,
            isDeleted = isDeleted,
            deletedAt = deletedAt
        )
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 1. Room MIGRATION_1_2 SQL verification
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun migration1To2_executesAllExpectedAlterTableCreateTableAndIndexStatements() {
        val executedSql = mutableListOf<String>()
        val fakeDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0].toString())
            }
            null
        } as SupportSQLiteDatabase

        AppDatabase.MIGRATION_1_2.migrate(fakeDb)

        val joined = executedSql.joinToString("\n")
        // Recipes columns & indices
        assertTrue(joined.contains("ALTER TABLE `recipes` ADD COLUMN `syncStatus` TEXT NOT NULL DEFAULT 'SYNCED'"))
        assertTrue(joined.contains("ALTER TABLE `recipes` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0"))
        assertTrue(joined.contains("ALTER TABLE `recipes` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0"))
        assertTrue(joined.contains("ALTER TABLE `recipes` ADD COLUMN `deletedAt` INTEGER"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS `index_recipes_category` ON `recipes` (`category`)"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS `index_recipes_isSaved` ON `recipes` (`isSaved`)"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS `index_recipes_syncStatus` ON `recipes` (`syncStatus`)"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS `index_recipes_isDeleted` ON `recipes` (`isDeleted`)"))

        // Scheduled meals columns & indices
        assertTrue(joined.contains("ALTER TABLE `scheduled_meals` ADD COLUMN `syncStatus` TEXT NOT NULL DEFAULT 'SYNCED'"))
        assertTrue(joined.contains("ALTER TABLE `scheduled_meals` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0"))
        assertTrue(joined.contains("ALTER TABLE `scheduled_meals` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0"))
        assertTrue(joined.contains("ALTER TABLE `scheduled_meals` ADD COLUMN `deletedAt` INTEGER"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS `index_scheduled_meals_scheduledTimeMillis`"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS `index_scheduled_meals_recipeId`"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS `index_scheduled_meals_syncStatus`"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS `index_scheduled_meals_isDeleted`"))

        // New tables & indices
        assertTrue(joined.contains("CREATE TABLE IF NOT EXISTS `categories`"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS `index_categories_sortOrder`"))
        assertTrue(joined.contains("CREATE TABLE IF NOT EXISTS `cooking_mistakes`"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS `index_cooking_mistakes_recipeId`"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS `index_cooking_mistakes_lastUpdatedMs`"))
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 2. Soft Delete, Trash Retention, Restore & 30-Day Auto-Purge
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun syncMergeEngine_keepsRecentTrashAndPurgesExpired30DayTrash() {
        val now = 1_800_000_000_000L
        val fiveDaysAgo = now - 5L * 24L * 60L * 60L * 1000L
        val thirtyFiveDaysAgo = now - 35L * 24L * 60L * 60L * 1000L

        val recentTrash = sampleRecipeEntity(
            id = "trash_recent",
            title = "Deleted Rendang",
            updatedAt = fiveDaysAgo,
            isDeleted = true,
            deletedAt = fiveDaysAgo
        )
        val expiredTrash = sampleRecipeEntity(
            id = "trash_expired",
            title = "Old Deleted Toast",
            updatedAt = thirtyFiveDaysAgo,
            isDeleted = true,
            deletedAt = thirtyFiveDaysAgo
        )
        val activeDish = sampleRecipeEntity(
            id = "active_1",
            title = "Satay Ayam",
            updatedAt = now - 10_000L,
            isDeleted = false
        )

        val merged = SyncMergeEngine.mergeRecipes(
            local = listOf(recentTrash, expiredTrash, activeDish),
            cloud = emptyList(),
            nowMillis = now
        )

        val ids = merged.map { it.id }
        assertTrue(ids.contains("active_1"))
        assertTrue(ids.contains("trash_recent"))
        assertFalse("Expired Trash item (>30 days) must be purged", ids.contains("trash_expired"))
        assertTrue(merged.first { it.id == "trash_recent" }.isDeleted)
    }

    @Test
    fun syncMergeEngine_restoredLocalRecipeBeatsOlderCloudSoftDelete() {
        val now = 1_800_000_000_000L
        val cloudDeleted = sampleRecipeEntity(
            id = "rec_restore",
            title = "Char Kway Teow",
            updatedAt = now - 50_000L,
            isDeleted = true,
            deletedAt = now - 50_000L
        )
        val localRestored = sampleRecipeEntity(
            id = "rec_restore",
            title = "Char Kway Teow",
            updatedAt = now - 5_000L,
            syncStatus = SyncStatus.PENDING_UPLOAD,
            isDeleted = false,
            deletedAt = null
        )

        val merged = SyncMergeEngine.mergeRecipes(
            local = listOf(localRestored),
            cloud = listOf(cloudDeleted),
            nowMillis = now
        )

        assertEquals(1, merged.size)
        assertFalse(merged.first().isDeleted)
        assertEquals(SyncStatus.SYNCED, merged.first().syncStatus)
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 3. Last-Write-Wins (LWW) Conflict Resolution
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun syncMergeEngine_lastWriteWinsAcrossRecipesMealsCategoriesAndMistakes() {
        val now = 1_800_000_000_000L

        // Recipes: cloud newer for rec_1, local newer for rec_2
        val mergedRecipes = SyncMergeEngine.mergeRecipes(
            local = listOf(
                sampleRecipeEntity("rec_1", "Local Older Title", updatedAt = 1_000L),
                sampleRecipeEntity("rec_2", "Local Newer Title", updatedAt = 5_000L)
            ),
            cloud = listOf(
                sampleRecipeEntity("rec_1", "Cloud Newer Title", updatedAt = 4_000L),
                sampleRecipeEntity("rec_2", "Cloud Older Title", updatedAt = 2_000L)
            ),
            nowMillis = now
        )
        assertEquals("Cloud Newer Title", mergedRecipes.first { it.id == "rec_1" }.title)
        assertEquals("Local Newer Title", mergedRecipes.first { it.id == "rec_2" }.title)

        // Scheduled meals: newer updatedAt wins
        val localMeal = ScheduledMealEntity("m1", "rec_1", "Old Dinner", now + 3600_000L, false, emptyList(), null, null, SyncStatus.PENDING_UPLOAD, 9_000L, false, null)
        val cloudMeal = ScheduledMealEntity("m1", "rec_1", "Older Cloud Dinner", now + 3600_000L, true, emptyList(), null, null, SyncStatus.SYNCED, 2_000L, false, null)
        val mergedMeals = SyncMergeEngine.mergeScheduledMeals(listOf(localMeal), listOf(cloudMeal))
        assertEquals(1, mergedMeals.size)
        assertEquals("Old Dinner", mergedMeals.first().recipeTitle)
        assertEquals(SyncStatus.SYNCED, mergedMeals.first().syncStatus)

        // Categories: newer updatedAt wins
        val mergedCats = SyncMergeEngine.mergeCategories(
            local = listOf(CategoryEntity("asian", "Asian Local", 0, false, false, "", SyncStatus.PENDING_UPLOAD, 1_000L)),
            cloud = listOf(CategoryEntity("asian", "Asian Cloud", 0, false, false, "", SyncStatus.SYNCED, 3_000L))
        )
        assertEquals("Asian Cloud", mergedCats.first().name)

        // Cooking mistakes: newer lastUpdatedMs wins and keeps higher count
        val mergedMistakes = SyncMergeEngine.mergeCookingMistakes(
            local = listOf(CookingMistakeEntity("r1::burnt", "burnt", "Burnt", "r1", "Laksa", 1, "Too hot", "Lower heat", 3, 2_000L)),
            cloud = listOf(CookingMistakeEntity("r1::burnt", "burnt", "Burnt", "r1", "Laksa", 1, "Cloud detail", "Cloud tip", 1, 5_000L))
        )
        assertEquals(1, mergedMistakes.size)
        assertEquals("Cloud detail", mergedMistakes.first().detail)
        assertEquals(3, mergedMistakes.first().count)
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 4. Guest-to-Account Merge & "(Local Copy)" Collision Resolution
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun prepareGuestRecipesForMerge_renamesCollidingTitlesAndAssignsUniqueIds() {
        val now = 1_800_000_000_000L
        val cloud = listOf(
            sampleRecipeEntity("shared_id_1", "Nasi Lemak", updatedAt = 5_000L),
            sampleRecipeEntity("cloud_only_2", "Chicken Curry", updatedAt = 6_000L)
        )
        val guest = listOf(
            sampleRecipeEntity("shared_id_1", "Nasi Lemak", updatedAt = 4_000L),
            sampleRecipeEntity("guest_unique_1", "Grandma Kuih", updatedAt = 4_500L)
        )

        val prepared = SyncMergeEngine.prepareGuestRecipesForMerge(
            guestRecipes = guest.map { it.toRecipe() },
            cloudRecipes = cloud.map { it.toRecipe() },
            nowMillis = now
        )

        assertEquals(2, prepared.size)

        val renamed = prepared.first { it.title.startsWith("Nasi Lemak") }
        assertEquals("Nasi Lemak (Local Copy)", renamed.title)
        assertNotEquals("shared_id_1", renamed.id)
        assertEquals(SyncStatus.PENDING_UPLOAD, renamed.syncStatus)
        assertEquals(now, renamed.updatedAt)

        val untouched = prepared.first { it.id == "guest_unique_1" }
        assertEquals("Grandma Kuih", untouched.title)
        assertEquals(SyncStatus.PENDING_UPLOAD, untouched.syncStatus)
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 5. LocalBackupManager JSON Round-Trip & Non-Destructive Merge
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun localBackupManager_roundTripPreservesUnicodePhotoBase64AndAll4Tables() {
        val fakeBase64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+ip1sAAAAASUVORK5CYII="
        val payload = LocalBackupPayload(
            schemaVersion = LocalBackupManager.CURRENT_SCHEMA_VERSION,
            exportedAtMillis = 1_800_123_456_789L,
            recipes = listOf(
                sampleRecipeEntity(
                    id = "rec_unicode",
                    title = "🍜 麻辣火锅 • Nasi Lemak Royale 🇲🇾",
                    updatedAt = 1_800_000_000_000L,
                    photoBase64 = fakeBase64
                )
            ),
            scheduledMeals = listOf(
                ScheduledMealEntity(
                    id = "meal_1",
                    recipeId = "rec_unicode",
                    recipeTitle = "🍜 麻辣火锅 • Nasi Lemak Royale 🇲🇾",
                    scheduledTimeMillis = 1_800_500_000_000L,
                    remindOneDayEarly = true,
                    ingredients = listOf("🌶️ Chili oil", "200ml Santan"),
                    imageUri = null,
                    drawableResId = null,
                    syncStatus = SyncStatus.SYNCED,
                    updatedAt = 1_800_000_000_000L
                )
            ),
            categories = listOf(
                CategoryEntity("malaysian", "Malaysian 🇲🇾", 0, false, false, "{\"emoji\":\"🇲🇾\"}", SyncStatus.SYNCED, 1_800_000_000_000L)
            ),
            cookingMistakes = listOf(
                CookingMistakeEntity("rec_unicode::salty", "too_salty", "Too Salty", "rec_unicode", "Nasi Lemak", 2, "Extra salt", "Taste first", 1, 1_800_000_000_000L)
            )
        )

        val json = LocalBackupManager.encodeBackupJson(payload)
        val decoded = LocalBackupManager.decodeBackupJson(json).getOrThrow()

        assertEquals(payload.schemaVersion, decoded.schemaVersion)
        assertEquals(1, decoded.recipes.size)
        assertEquals("🍜 麻辣火锅 • Nasi Lemak Royale 🇲🇾", decoded.recipes.first().title)
        assertEquals(fakeBase64, decoded.recipes.first().photoBase64)
        assertEquals(1, decoded.scheduledMeals.size)
        assertEquals(1, decoded.categories.size)
        assertEquals("malaysian", decoded.categories.first().id)
        assertEquals(1, decoded.cookingMistakes.size)
    }

    @Test
    fun localBackupManager_rejectsEmptyMalformedAndFutureSchemaJson() {
        assertTrue(LocalBackupManager.decodeBackupJson("").isFailure)
        assertTrue(LocalBackupManager.decodeBackupJson("{not valid json").isFailure)
        assertTrue(LocalBackupManager.decodeBackupJson("""{"schemaVersion":99,"recipes":[]}""").isFailure)
    }

    @Test
    fun localBackupManager_mergeImportedRecipesPreservesExistingAndMarksPendingUpload() {
        val existing = listOf(
            sampleRecipeEntity("local_only", "My Secret Sambal", updatedAt = 1_000L),
            sampleRecipeEntity("shared_rec", "Newer Local Version", updatedAt = 9_000L)
        )
        val imported = listOf(
            sampleRecipeEntity("shared_rec", "Older Backup Version", updatedAt = 2_000L),
            sampleRecipeEntity("backup_only", "Imported Tom Yum", updatedAt = 3_000L)
        )

        val merged = LocalBackupManager.mergeImportedRecipes(
            existing = existing,
            imported = imported,
            markPendingUpload = true,
            nowMillis = 10_000L
        )

        assertEquals(3, merged.size)
        assertEquals("My Secret Sambal", merged.first { it.id == "local_only" }.title)
        assertEquals("Newer Local Version", merged.first { it.id == "shared_rec" }.title)
        val importedItem = merged.first { it.id == "backup_only" }
        assertEquals("Imported Tom Yum", importedItem.title)
        assertEquals(SyncStatus.PENDING_UPLOAD, importedItem.syncStatus)
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 6. FirebaseSqlSyncManager GraphQL Response Parsing
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun firebaseSqlSyncManager_parsesGraphQlSnapshotResponseWithInt64Strings() {
        val rawGraphQlData = """
            {
              "user": {
                "uid": "uid_sql_1",
                "displayName": "Chef Sara",
                "email": "sara@example.com",
                "role": "CHEF",
                "cookedCount": 14,
                "dietaryMode": "Halal",
                "bio": "Malaysian fusion chef",
                "skillLevel": "Master Chef",
                "photoBase64": "b64_avatar",
                "photoUrl": "",
                "createdAt": "1760000000000",
                "updatedAt": "1760000100000"
              },
              "categories": [
                {
                  "id": "asian",
                  "name": "Asian",
                  "sortOrder": 0,
                  "isGlobal": false,
                  "isHidden": false,
                  "iconMetaJson": "",
                  "isDeleted": false,
                  "deletedAt": null,
                  "updatedAt": "1760000100000"
                }
              ],
              "recipes": [
                {
                  "id": "sql_rec_1",
                  "title": "Beef Rendang",
                  "category": "Asian",
                  "prepTime": "90 min",
                  "calories": "680 kcal",
                  "rating": "4.9",
                  "chefName": "Chef Sara",
                  "description": "Slow-cooked spiced beef",
                  "ingredientsJson": "[\"1kg Beef\",\"400ml Coconut milk\"]",
                  "stepsJson": "[\"Blend spice paste\",\"Simmer until rich\"]",
                  "imageUri": null,
                  "photoBase64": "b64_rendang",
                  "isSaved": true,
                  "country": "🇲🇾 Malaysia",
                  "authorUid": "uid_sql_1",
                  "authorRole": "CHEF",
                  "authorAvatarBase64": "b64_avatar",
                  "likesCount": 42,
                  "librarySource": "CHEF_LIBRARY",
                  "isFeatured": true,
                  "displayOrder": 0,
                  "isDeleted": false,
                  "deletedAt": null,
                  "updatedAt": "1760000200000"
                }
              ],
              "scheduledMeals": [
                {
                  "id": "sql_meal_1",
                  "recipeId": "sql_rec_1",
                  "recipeTitle": "Beef Rendang",
                  "scheduledTimeMillis": "1760900000000",
                  "remindOneDayEarly": true,
                  "ingredientsJson": "[\"1kg Beef\"]",
                  "imageUri": null,
                  "isDeleted": false,
                  "deletedAt": null,
                  "updatedAt": "1760000200000"
                }
              ],
              "cookingMistakes": [
                {
                  "id": "sql_rec_1::burnt",
                  "issueType": "burnt",
                  "displayLabel": "Scorched Coconut",
                  "recipeId": "sql_rec_1",
                  "recipeTitle": "Beef Rendang",
                  "stepIndex": 2,
                  "detail": "Stuck to bottom",
                  "preventionTip": "Stir every 10 minutes",
                  "count": 2,
                  "lastUpdatedMs": "1760000200000",
                  "isDeleted": false,
                  "deletedAt": null
                }
              ]
            }
        """.trimIndent()

        val dataObj = JsonParser.parseString(rawGraphQlData).asJsonObject
        val snapshot = FirebaseSqlSyncManager.parseSnapshotResponse("uid_sql_1", dataObj)

        assertEquals("Chef Sara", snapshot.user?.displayName)
        assertEquals(14, snapshot.user?.cookedCount)
        assertEquals(1_760_000_100_000L, snapshot.user?.updatedAt)
        assertEquals(1, snapshot.categories.size)
        assertEquals(1, snapshot.recipes.size)
        assertEquals("Beef Rendang", snapshot.recipes.first().title)
        assertEquals(listOf("1kg Beef", "400ml Coconut milk"), snapshot.recipes.first().ingredients)
        assertEquals(1, snapshot.scheduledMeals.size)
        assertEquals(1_760_900_000_000L, snapshot.scheduledMeals.first().scheduledTimeMillis)
        assertEquals(1, snapshot.cookingMistakes.size)
        assertEquals(2, snapshot.cookingMistakes.first().count)
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 7. Fresh-Device User Profile Protection Guard
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun shouldPushLocalUserProfile_preventsFreshDeviceOverwriteAndAllowsNewOrNewerProfile() {
        val cloudUser = CloudUserSnapshot(
            uid = "uid_1",
            displayName = "Chef Aina",
            email = "aina@example.com",
            role = UserPreferencesManager.ROLE_CHEF,
            updatedAt = 10_000L
        )

        // Brand-new account with no cloud user row yet -> must push to create FK parent row
        assertTrue(
            SyncMergeEngine.shouldPushLocalUserProfile(
                localDirty = false,
                localUpdatedAt = 0L,
                cloudUser = null
            )
        )

        // Fresh device login (not edited locally) -> MUST NOT overwrite existing cloud profile
        assertFalse(
            SyncMergeEngine.shouldPushLocalUserProfile(
                localDirty = false,
                localUpdatedAt = 99_999L,
                cloudUser = cloudUser
            )
        )

        // Stale offline local profile edit older than cloud -> MUST NOT overwrite newer cloud profile
        assertFalse(
            SyncMergeEngine.shouldPushLocalUserProfile(
                localDirty = true,
                localUpdatedAt = 5_000L,
                cloudUser = cloudUser
            )
        )

        // Legitimate newer local profile edit -> MUST push to cloud
        assertTrue(
            SyncMergeEngine.shouldPushLocalUserProfile(
                localDirty = true,
                localUpdatedAt = 12_000L,
                cloudUser = cloudUser
            )
        )
    }
}
