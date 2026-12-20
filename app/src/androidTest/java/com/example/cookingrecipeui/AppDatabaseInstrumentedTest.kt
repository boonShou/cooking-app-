package com.example.cookingrecipeui

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cookingrecipeui.data.local.AppDatabase
import com.example.cookingrecipeui.data.local.CategoryEntity
import com.example.cookingrecipeui.data.local.CookingMistakeEntity
import com.example.cookingrecipeui.data.local.SyncStatus
import com.example.cookingrecipeui.data.local.toEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented Room SQLite v2 tests verifying full CRUD, soft delete / Trash / restore / 30-day purge,
 * search, category filter, favorite toggling, categories, cooking mistakes, and meal schedule queries.
 */
@RunWith(AndroidJUnit4::class)
class AppDatabaseInstrumentedTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun recipeDao_crudSearchFilterAndFavoriteToggle() {
        val dao = db.recipeDao()
        val r1 = Recipe(
            id = "r1",
            title = "Spicy Laksa",
            category = "Asian",
            prepTime = "30 min",
            calories = "540 kcal",
            description = "Rich coconut noodle soup",
            ingredients = listOf("Rice noodles", "Coconut milk", "Laksa paste"),
            steps = listOf("Simmer broth", "Add noodles"),
            isSaved = false,
            country = "🇲🇾 Malaysia"
        )
        val r2 = Recipe(
            id = "r2",
            title = "Garlic Butter Pasta",
            category = "Western",
            prepTime = "20 min",
            calories = "480 kcal",
            description = "Creamy pasta",
            ingredients = listOf("Spaghetti", "Garlic", "Butter"),
            steps = listOf("Boil pasta", "Toss in garlic butter"),
            isSaved = true,
            country = "🇮🇹 Italy"
        )

        dao.upsertRecipesSync(listOf(r1.toEntity(0L), r2.toEntity(1L)))
        assertEquals(2, dao.countRecipesSync())

        // Search by ingredient
        val coconutResults = dao.searchRecipesSync("Coconut")
        assertEquals(1, coconutResults.size)
        assertEquals("r1", coconutResults.first().id)

        // Filter by category (case-insensitive)
        val asianResults = dao.getRecipesByCategorySync("asian")
        assertEquals(1, asianResults.size)
        assertEquals("Spicy Laksa", asianResults.first().title)

        // Saved recipes & toggle favorite
        assertEquals(1, dao.getSavedRecipesSync().size)
        dao.setSavedStatusSync("r1", true)
        assertEquals(2, dao.getSavedRecipesSync().size)

        // Category reassignment
        dao.reassignCategorySync("Western", "Italian")
        assertEquals("Italian", dao.getRecipeByIdSync("r2")?.category)

        // Hard delete
        assertEquals(1, dao.deleteRecipeByIdSync("r1"))
        assertNull(dao.getRecipeByIdSync("r1"))
        assertEquals(1, dao.countRecipesSync())
    }

    @Test
    fun recipeDao_softDeleteTrashRestoreAnd30DayPurge() {
        val dao = db.recipeDao()
        val now = 1_800_000_000_000L
        val oldDeletedAt = now - 35L * 24L * 60L * 60L * 1000L
        val recentDeletedAt = now - 2L * 24L * 60L * 60L * 1000L

        val rActive = Recipe("a1", "Active Nasi Goreng", "Asian", "15 min", "450 kcal", description = "d", ingredients = listOf("Rice"), steps = listOf("Fry"), isSaved = true).toEntity(0L)
        val rRecent = Recipe("t1", "Recent Trash Curry", "Asian", "25 min", "500 kcal", description = "d", ingredients = listOf("Curry"), steps = listOf("Simmer"), isSaved = true).toEntity(1L)
        val rExpired = Recipe("t2", "Expired Trash Soup", "Healthy", "20 min", "220 kcal", description = "d", ingredients = listOf("Soup"), steps = listOf("Boil"), isSaved = false).toEntity(2L)

        dao.upsertRecipesSync(listOf(rActive, rRecent, rExpired))

        // Soft delete t1 (recent) and t2 (expired > 30 days)
        dao.softDeleteRecipeSync("t1", recentDeletedAt, recentDeletedAt, SyncStatus.PENDING_DELETE)
        dao.softDeleteRecipeSync("t2", oldDeletedAt, oldDeletedAt, SyncStatus.PENDING_DELETE)

        // Normal queries exclude soft-deleted items
        assertEquals(listOf("a1"), dao.getAllRecipesSync().map { it.id })
        assertEquals(listOf("a1"), dao.getSavedRecipesSync().map { it.id })
        assertTrue(dao.searchRecipesSync("Curry").isEmpty())

        // Trash lists deleted items ordered by deletedAt DESC
        val trash = dao.getDeletedRecipesSync()
        assertEquals(listOf("t1", "t2"), trash.map { it.id })

        // 30-day auto-purge removes t2 but keeps t1
        val cutoff = now - SyncMergeEngine.THIRTY_DAYS_MILLIS
        val purgedCount = dao.purgeExpiredDeletedRecipesSync(cutoff)
        assertEquals(1, purgedCount)
        assertEquals(listOf("t1"), dao.getDeletedRecipesSync().map { it.id })

        // Restore t1 brings it back into active recipes & marks PENDING_UPLOAD
        dao.restoreRecipeSync("t1", now, SyncStatus.PENDING_UPLOAD)
        assertEquals(2, dao.getAllRecipesSync().size)
        val restored = dao.getRecipeByIdSync("t1")
        assertNotNull(restored)
        assertFalse(restored!!.isDeleted)
        assertEquals(SyncStatus.PENDING_UPLOAD, restored.syncStatus)
    }

    @Test
    fun categoryAndCookingMistakeDaos_crudAndPendingSyncQueries() {
        val catDao = db.categoryDao()
        catDao.upsertCategoriesSync(
            listOf(
                CategoryEntity("asian", "Asian", 0, false, false, "", SyncStatus.PENDING_UPLOAD, 1_000L),
                CategoryEntity("dessert", "Dessert", 1, false, true, "", SyncStatus.SYNCED, 1_000L)
            )
        )
        assertEquals(listOf("asian", "dessert"), catDao.getAllCategoriesSync().map { it.id })
        assertEquals(listOf("asian"), catDao.getPendingSyncCategoriesSync().map { it.id })
        catDao.markCategorySyncedSync("asian", 2_000L)
        assertTrue(catDao.getPendingSyncCategoriesSync().isEmpty())

        val mistakeDao = db.cookingMistakeDao()
        mistakeDao.upsertMistakeSync(
            CookingMistakeEntity(
                id = "a1::burnt",
                issueType = "burnt",
                displayLabel = "Burnt Heat",
                recipeId = "a1",
                recipeTitle = "Active Nasi Goreng",
                stepIndex = 1,
                detail = "Wok too hot",
                preventionTip = "Use medium heat",
                count = 2,
                lastUpdatedMs = 5_000L,
                syncStatus = SyncStatus.PENDING_UPLOAD
            )
        )
        assertEquals(1, mistakeDao.getAllMistakesSync().count { it.recipeId == "a1" })
        assertEquals(1, mistakeDao.getPendingSyncMistakesSync().size)
        mistakeDao.markMistakeSyncedSync("a1::burnt", 6_000L)
        assertTrue(mistakeDao.getPendingSyncMistakesSync().isEmpty())
    }

    @Test
    fun scheduledMealDao_crudChronologicalOrderAnd24hWindow() {
        val dao = db.scheduledMealDao()
        val now = 1_750_000_000_000L
        val mSoon = ScheduledMeal("m1", "r1", "Lunch Laksa", now + 2 * 3_600_000L, false, listOf("Noodles"))
        val mLater = ScheduledMeal("m2", "r2", "Next Week Pasta", now + 72 * 3_600_000L, true, listOf("Pasta"))
        val mEarliest = ScheduledMeal("m3", "r3", "Morning Oats", now + 1 * 3_600_000L, false, listOf("Oats"))

        dao.upsertScheduledMealsSync(listOf(mSoon.toEntity(), mLater.toEntity(), mEarliest.toEntity()))

        val all = dao.getAllScheduledMealsSync()
        assertEquals(listOf("m3", "m1", "m2"), all.map { it.id })

        val next24h = dao.getMealsInWindowSync(now, now + 24 * 3_600_000L)
        assertEquals(listOf("m3", "m1"), next24h.map { it.id })

        assertNotNull(dao.getScheduledMealByIdSync("m2"))
        dao.deleteScheduledMealByIdSync("m2")
        assertNull(dao.getScheduledMealByIdSync("m2"))
        assertEquals(2, dao.countScheduledMealsSync())
    }
}
