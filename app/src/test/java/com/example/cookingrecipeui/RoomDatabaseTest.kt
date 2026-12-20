package com.example.cookingrecipeui

import com.example.cookingrecipeui.data.local.AppDatabase
import com.example.cookingrecipeui.data.local.CategoryDao
import com.example.cookingrecipeui.data.local.CategoryEntity
import com.example.cookingrecipeui.data.local.CookingMistakeDao
import com.example.cookingrecipeui.data.local.CookingMistakeEntity
import com.example.cookingrecipeui.data.local.RecipeDao
import com.example.cookingrecipeui.data.local.RoomConverters
import com.example.cookingrecipeui.data.local.ScheduledMealDao
import com.example.cookingrecipeui.data.local.SyncStatus
import com.example.cookingrecipeui.data.local.toEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit tests verifying Room SQLite v2 entities, TypeConverters,
 * model↔entity round-trip mappers, ordering invariants, and database contract.
 */
class RoomDatabaseTest {

    private val converters = RoomConverters()

    @Test
    fun roomConverters_roundTripStringList_preservesItemsAndUnicode() {
        val ingredients = listOf(
            "2 cups Jasmine rice",
            "1 tbsp Soy sauce (kicap)",
            "🌶️ 3 Bird's eye chilies",
            "\"Chef's\" secret spice blend"
        )
        val json = converters.fromStringList(ingredients)
        val decoded = converters.toStringList(json)
        assertEquals(ingredients, decoded)
    }

    @Test
    fun roomConverters_handlesNullEmptyAndMalformedJsonGracefully() {
        assertEquals("[]", converters.fromStringList(null))
        assertEquals("[]", converters.fromStringList(emptyList()))
        assertTrue(converters.toStringList(null).isEmpty())
        assertTrue(converters.toStringList("").isEmpty())
        assertTrue(converters.toStringList("   ").isEmpty())
        assertTrue(converters.toStringList("{not-valid-json").isEmpty())
    }

    @Test
    fun recipeEntity_roundTrip_preservesAll21FieldsAndDisplayOrder() {
        val original = Recipe(
            id = "chef_rec_101",
            title = "Nasi Lemak Royale",
            category = "Asian",
            prepTime = "35 min",
            calories = "610 kcal",
            rating = "4.9",
            chefName = "Chef Aiman",
            description = "Fragrant coconut pandan rice with crispy anchovies and spicy sambal.",
            ingredients = listOf("2 cups Rice", "200ml Coconut milk", "2 Pandan leaves"),
            steps = listOf("Rinse rice.", "Cook with coconut milk and pandan.", "Serve with sambal."),
            imageUri = "https://example.com/nasilemak.jpg",
            drawableResId = null,
            isSaved = true,
            country = "🇲🇾 Malaysia",
            authorUid = "uid_chef_42",
            authorRole = "CHEF",
            authorAvatarBase64 = "avatar_b64_sample",
            photoBase64 = "photo_b64_sample",
            likesCount = 128,
            librarySource = "CHEF_LIBRARY",
            isFeatured = true
        )

        val entity = original.toEntity(
            displayOrder = -5L,
            syncStatus = SyncStatus.PENDING_UPLOAD,
            updatedAt = 1_760_000_000_000L
        )
        assertEquals(-5L, entity.displayOrder)
        assertEquals(SyncStatus.PENDING_UPLOAD, entity.syncStatus)
        assertEquals(1_760_000_000_000L, entity.updatedAt)
        assertFalse(entity.isDeleted)
        assertNull(entity.deletedAt)

        val restored = entity.toRecipe()
        assertEquals(original, restored)
    }

    @Test
    fun recipeEntity_blankCountryDefaultsToInternational() {
        val recipe = Recipe(
            id = "rec_blank_country",
            title = "Mystery Soup",
            category = "Healthy",
            prepTime = "15 min",
            calories = "200 kcal",
            description = "Warm soup",
            ingredients = listOf("Water", "Carrots"),
            steps = listOf("Boil everything."),
            country = "   "
        )
        val entity = recipe.toEntity()
        assertEquals("🌍 International", entity.country)
        assertEquals("🌍 International", entity.toRecipe().country)
    }

    @Test
    fun scheduledMealEntity_roundTrip_preservesAllFields() {
        val meal = ScheduledMeal(
            id = "meal_99",
            recipeId = "default_1",
            recipeTitle = "Pan-Seared Salmon",
            scheduledTimeMillis = 1_750_000_000_000L,
            remindOneDayEarly = true,
            ingredients = listOf("2 Salmon fillets", "Garlic butter"),
            imageUri = null,
            drawableResId = 42
        )

        val entity = meal.toEntity(syncStatus = SyncStatus.PENDING_UPLOAD, updatedAt = 1_755_000_000_000L)
        assertEquals(SyncStatus.PENDING_UPLOAD, entity.syncStatus)
        assertEquals(1_755_000_000_000L, entity.updatedAt)
        assertFalse(entity.isDeleted)
        val restored = entity.toScheduledMeal()

        assertEquals(meal, restored)
        assertNull(restored.imageUri)
        assertEquals(42, restored.drawableResId)
        assertTrue(restored.remindOneDayEarly)
    }

    @Test
    fun categoryAndCookingMistakeEntities_haveSafeDefaults() {
        val cat = CategoryEntity(id = "asian", name = "Asian", sortOrder = 0)
        assertEquals(SyncStatus.SYNCED, cat.syncStatus)
        assertFalse(cat.isDeleted)
        assertNull(cat.deletedAt)

        val mistake = CookingMistakeEntity(
            id = "default_1::burnt_heat",
            issueType = "burnt_heat",
            displayLabel = "Burnt / High Heat",
            recipeId = "default_1",
            recipeTitle = "Pan-Seared Salmon",
            stepIndex = 2,
            detail = "Pan smoked too quickly",
            preventionTip = "Lower flame to medium-low before searing",
            count = 2,
            lastUpdatedMs = 1_760_000_000_000L
        )
        assertEquals(SyncStatus.SYNCED, mistake.syncStatus)
        assertFalse(mistake.isDeleted)
        assertEquals(2, mistake.count)
    }

    @Test
    fun recipeDisplayOrder_placesNewlyInsertedRecipeAtTop() {
        val existing = listOf(
            Recipe("default_1", "Salmon", "Western", "25 min", "500 kcal", description = "d", ingredients = emptyList(), steps = emptyList()).toEntity(0L),
            Recipe("default_2", "Pasta", "Western", "20 min", "450 kcal", description = "d", ingredients = emptyList(), steps = emptyList()).toEntity(1L)
        )
        val minOrder = existing.minOf { it.displayOrder }
        val newlyCreated = Recipe("user_1", "My Curry", "Asian", "30 min", "520 kcal", description = "d", ingredients = emptyList(), steps = emptyList())
            .toEntity(displayOrder = minOrder - 1L)

        val sorted = (existing + newlyCreated).sortedBy { it.displayOrder }
        assertEquals("user_1", sorted.first().id)
        assertEquals("default_1", sorted[1].id)
        assertEquals("default_2", sorted[2].id)
    }

    @Test
    fun appDatabase_exposesExpectedNameVersion2AndAll4DaoContracts() {
        assertEquals("cooking_recipe_app.db", AppDatabase.DATABASE_NAME)
        assertEquals(1, AppDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, AppDatabase.MIGRATION_1_2.endVersion)

        assertEquals(RecipeDao::class.java, AppDatabase::class.java.getMethod("recipeDao").returnType)
        assertEquals(ScheduledMealDao::class.java, AppDatabase::class.java.getMethod("scheduledMealDao").returnType)
        assertEquals(CategoryDao::class.java, AppDatabase::class.java.getMethod("categoryDao").returnType)
        assertEquals(CookingMistakeDao::class.java, AppDatabase::class.java.getMethod("cookingMistakeDao").returnType)
    }

    @Test
    fun kspGeneratedRoomImplementation_existsOnTestClasspath() {
        val implClass = Class.forName("com.example.cookingrecipeui.data.local.AppDatabase_Impl")
        assertTrue(AppDatabase::class.java.isAssignableFrom(implClass))
    }
}
