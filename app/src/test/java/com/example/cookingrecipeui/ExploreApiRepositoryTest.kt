package com.example.cookingrecipeui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExploreApiRepositoryTest {

    @Test
    fun parseTheMealDbJson_mapsIngredientsStepsThumbAndSavedFlag() {
        val sampleJson = """
            {
              "meals": [
                {
                  "idMeal": "52772",
                  "strMeal": "Teriyaki Chicken Casserole",
                  "strCategory": "Chicken",
                  "strArea": "Japanese",
                  "strInstructions": "Preheat oven to 180C.\r\nSear chicken until golden.\r\nSimmer with teriyaki glaze and serve.",
                  "strMealThumb": "https://www.themealdb.com/images/media/meals/wvpsxx1468256321.jpg",
                  "strIngredient1": "soy sauce",
                  "strMeasure1": "3/4 cup",
                  "strIngredient2": "chicken breasts",
                  "strMeasure2": "2",
                  "strIngredient3": "",
                  "strMeasure3": ""
                }
              ]
            }
        """.trimIndent()

        val recipes = ExploreApiRepository.parseTheMealDbJson(
            json = sampleJson,
            fallbackCategory = "Chicken",
            savedIds = setOf("mealdb_52772")
        )

        assertEquals(1, recipes.size)
        val dish = recipes.first()
        assertEquals("mealdb_52772", dish.id)
        assertEquals("Teriyaki Chicken Casserole", dish.title)
        assertEquals("Asian", dish.category)
        assertEquals("Japanese", dish.chefName)
        assertEquals("https://www.themealdb.com/images/media/meals/wvpsxx1468256321.jpg", dish.imageUri)
        assertTrue(dish.isSaved)
        assertEquals(listOf("3/4 cup soy sauce", "2 chicken breasts"), dish.ingredients)
        assertEquals(3, dish.steps.size)
        assertTrue(dish.steps.first().startsWith("1. Preheat oven"))
    }

    @Test
    fun resolveAppCategory_mapsBurgersPizzasAndCuisinesIntoAppCategories() {
        assertEquals("Burger", ExploreApiRepository.resolveAppCategory("Filet-O-Fish", "Seafood", "American"))
        assertEquals("Burger", ExploreApiRepository.resolveAppCategory("Crispy Fish Fillet Burger", "Seafood", "British"))
        assertEquals("Burger", ExploreApiRepository.resolveAppCategory("Big Mac", "Beef", "American"))
        assertEquals("Pizza", ExploreApiRepository.resolveAppCategory("Pizza Express Margherita", "Miscellaneous", "Italian"))
        assertEquals("Asian", ExploreApiRepository.resolveAppCategory("Teriyaki Chicken Casserole", "Chicken", "Japanese"))
        assertEquals("Western", ExploreApiRepository.resolveAppCategory("Beef Wellington", "Beef", "British"))
        assertEquals("Healthy", ExploreApiRepository.resolveAppCategory("Chickpea Fajitas", "Vegetarian", "Mexican"))
    }

    @Test
    fun buildGeminiRequestJson_includesSystemInstructionWithoutDeprecatedFields() {
        val body = ExploreApiRepository.buildGeminiRequestJson(
            userPrompt = "Suggest a quick 15-min dinner",
            dietaryMode = "Halal"
        )

        assertTrue(body.contains("system_instruction"))
        assertTrue(body.contains("Halal"))
        assertTrue(body.contains("Suggest a quick 15-min dinner"))
        assertFalse(body.contains("thinking_budget"))
        assertFalse(body.contains("candidate_count"))
    }

    @Test
    fun parseGeminiResponseJson_extractsCandidatePartText() {
        val responseJson = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "text": "Title: Quick Garlic Chicken\nIngredients:\n- Chicken\nSteps:\n1. Sear chicken." }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = ExploreApiRepository.parseGeminiResponseJson(responseJson)
        assertTrue(parsed != null && parsed.contains("Quick Garlic Chicken"))
    }

    @Test
    fun parseAiSuggestionToRecipe_neverReturnsLiteralTitleAndValidatesCategory() {
        val trickyGeminiReply = """
            Here is a delicious Chinese dumpling recipe!

            ### Dish Title:
            Chinese Steamed Pork & Cabbage Dumplings

            Ingredients:
            * 300g ground pork
            * 1 cup napa cabbage, finely chopped
            * 24 dumpling wrappers

            Steps:
            1. Mix pork and cabbage with soy sauce and ginger.
            2. Fold filling into dumpling wrappers and steam for 10 minutes.
        """.trimIndent()

        val recipe = LocalGemmaChefEngine.parseAiSuggestionToRecipe(
            aiText = trickyGeminiReply,
            fallbackPrompt = "Dumpling china ?",
            dietaryMode = "Healthy",
            chefName = "boon shoung"
        )

        assertEquals("Chinese Steamed Pork & Cabbage Dumplings", recipe.title)
        assertEquals("Dim Sum", recipe.category)
        assertEquals("🇨🇳 China", recipe.country)
        assertEquals(3, recipe.ingredients.size)
        assertEquals(2, recipe.steps.size)
    }

    @Test
    fun validateAiCategory_autoCreatesNewSpecialtyCategoryAndGuardsMismatches() {
        val newMexican = ExploreApiRepository.validateAiCategory(
            title = "Birria Beef Tacos",
            rawAiCategory = "Mexican",
            existingCategories = RecipeRepository.DEFAULT_CATEGORIES
        )
        assertEquals("Mexican", newMexican.category)
        assertTrue(newMexican.isNewCategory)

        val guardedBurger = ExploreApiRepository.validateAiCategory(
            title = "Crispy Fish Fillet Burger",
            rawAiCategory = "Healthy",
            existingCategories = RecipeRepository.DEFAULT_CATEGORIES
        )
        assertEquals("Burger", guardedBurger.category)
        assertFalse(guardedBurger.isNewCategory)

        assertEquals("Asian", ExploreApiRepository.resolveAppCategory("Chicken Handi", "Chicken", "India"))
    }

    @Test
    fun parseWikipediaBestPhotoUrl_ranksByIndexAndSkipsSvg() {
        val sampleWikiJson = """
            {
              "query": {
                "pages": {
                  "200": {
                    "index": 2,
                    "title": "Flag",
                    "thumbnail": { "source": "https://upload.wikimedia.org/flag_of_china.svg" }
                  },
                  "100": {
                    "index": 1,
                    "title": "Dumpling",
                    "thumbnail": { "source": "https://thumb.wikimedia.org/wikipedia/commons/thumb/4/40/Dumpling.jpg/960px-Dumpling.jpg" }
                  }
                }
              }
            }
        """.trimIndent()

        val bestUrl = ExploreApiRepository.parseWikipediaBestPhotoUrl(sampleWikiJson)
        assertEquals("https://thumb.wikimedia.org/wikipedia/commons/thumb/4/40/Dumpling.jpg/960px-Dumpling.jpg", bestUrl)
    }

    @Test
    fun buildImageSearchQueries_stripsNoiseWords() {
        val queries = ExploreApiRepository.buildImageSearchQueries(
            dishTitle = "15-Minute Garlic Butter Shrimp Pasta",
            imageSearchHint = "Garlic Butter Shrimp Pasta"
        )
        assertTrue(queries.first().contains("Garlic Butter Shrimp Pasta"))
        assertFalse(queries.any { it.contains("15-Minute") })
    }

    @Test
    fun countryMatches_handlesCountryNounsDemonymsAndFlags() {
        assertTrue(ExploreApiRepository.countryMatches("🇲🇾 Malaysia", "Malaysian"))
        assertTrue(ExploreApiRepository.countryMatches("🇨🇳 China", "Chinese"))
        assertTrue(ExploreApiRepository.countryMatches("🇺🇸 USA", "American"))
        assertTrue(ExploreApiRepository.countryMatches("🇮🇹 Italy", "Italian"))
        assertFalse(ExploreApiRepository.countryMatches("🇯🇵 Japan", "Malaysian"))
        assertTrue(ExploreApiRepository.countryMatches("🇬🇧 British", "All"))
    }

    @Test
    fun resolveOnlineDishCategory_checksExistingFirstAndCreatesNewOnlyWhenMissing() {
        val baseCats = RecipeRepository.DEFAULT_CATEGORIES

        // Seafood burger still resolves to existing Burger (no new category)
        val fishBurger = ExploreApiRepository.resolveOnlineDishCategory(
            title = "Filet-O-Fish",
            rawCategory = "Seafood",
            area = "American",
            existingCategories = baseCats
        )
        assertEquals("Burger", fishBurger.category)
        assertFalse(fishBurger.isNewCategory)

        // Pasta does not exist in defaults -> marked as new category to auto-create
        val pastaMissing = ExploreApiRepository.resolveOnlineDishCategory(
            title = "Spicy Arrabiata Penne",
            rawCategory = "Pasta",
            area = "Italian",
            existingCategories = baseCats
        )
        assertEquals("Pasta", pastaMissing.category)
        assertTrue(pastaMissing.isNewCategory)

        // Once Pasta already exists -> reuses it (no duplicate creation!)
        val pastaExists = ExploreApiRepository.resolveOnlineDishCategory(
            title = "Spicy Arrabiata Penne",
            rawCategory = "Pasta",
            area = "Italian",
            existingCategories = baseCats + "Pasta"
        )
        assertEquals("Pasta", pastaExists.category)
        assertFalse(pastaExists.isNewCategory)

        // Singular/plural guard: "Dumpling" matches existing "Dumplings"
        val duplicateGuard = ExploreApiRepository.validateAiCategory(
            title = "Steamed Pork Dumpling",
            rawAiCategory = "Dumpling",
            existingCategories = baseCats + "Dumplings"
        )
        assertEquals("Dumplings", duplicateGuard.category)
        assertFalse(duplicateGuard.isNewCategory)
    }

    @Test
    fun findMatchingSavedRecipe_detectsAlreadySavedDishAndCategory() {
        val savedList = listOf(
            Recipe(
                id = "ai_1",
                title = "Traditional Pork and Chive Dumplings",
                category = "Dumplings",
                prepTime = "40 Mins",
                calories = "380 kcal",
                description = "Chinese dumplings",
                ingredients = listOf("Pork", "Chives"),
                steps = listOf("1. Fold and steam."),
                isSaved = true,
                country = "🇨🇳 China"
            )
        )

        val matched = RecipeRepository.findMatchingSavedRecipe(
            recipes = savedList,
            dishTitle = "Pork and Chive Dumplings",
            desiredCountry = "Chinese"
        )
        assertTrue(matched != null)
        assertEquals("Dumplings", matched?.category)

        val wrongCountry = RecipeRepository.findMatchingSavedRecipe(
            recipes = savedList,
            dishTitle = "Pork and Chive Dumplings",
            desiredCountry = "Italian"
        )
        assertTrue(wrongCountry == null)
    }

    @Test
    fun buildGeminiRequestJson_injectsExistingCategoriesAndSelectedCountry() {
        val body = ExploreApiRepository.buildGeminiRequestJson(
            userPrompt = "Nasi Lemak",
            dietaryMode = "Halal",
            existingCategories = RecipeRepository.DEFAULT_CATEGORIES + "Dumplings",
            selectedCountry = "Malaysian"
        )
        assertTrue(body.contains("Dumplings"))
        assertTrue(body.contains("Malaysian"))
        assertTrue(body.contains("Nasi Lemak"))
    }

    @Test
    fun excludeAlreadySaved_hidesSavedByFlagIdOrTitleAndKeepsFreshUnsavedDishes() {
        val candidates = listOf(
            Recipe(
                id = "mealdb_1",
                title = "Apam balik",
                category = "Dessert",
                prepTime = "25 min",
                calories = "400 kcal",
                description = "Malaysian dessert",
                ingredients = listOf("Flour"),
                steps = listOf("1. Cook."),
                isSaved = false
            ),
            Recipe(
                id = "mealdb_2",
                title = "Beef Rendang",
                category = "Asian",
                prepTime = "45 min",
                calories = "550 kcal",
                description = "Malaysian beef",
                ingredients = listOf("Beef"),
                steps = listOf("1. Simmer."),
                isSaved = true
            ),
            Recipe(
                id = "mealdb_3",
                title = "Nasi Lemak",
                category = "Asian",
                prepTime = "30 min",
                calories = "500 kcal",
                description = "Malaysian rice",
                ingredients = listOf("Rice"),
                steps = listOf("1. Steam."),
                isSaved = false
            ),
            Recipe(
                id = "mealdb_4",
                title = "Laksa",
                category = "Asian",
                prepTime = "30 min",
                calories = "480 kcal",
                description = "Malaysian noodle soup",
                ingredients = listOf("Noodles"),
                steps = listOf("1. Simmer."),
                isSaved = false
            )
        )

        val visible = ExploreApiRepository.excludeAlreadySaved(
            recipes = candidates,
            savedIds = setOf("mealdb_1"),
            savedTitles = setOf("nasi lemak")
        )

        assertEquals(1, visible.size)
        assertEquals("Laksa", visible.first().title)
    }
}
