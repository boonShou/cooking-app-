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

    @Test
    fun parseTheCocktailDbJson_parsesDrinksIngredientsStepsAndRespectsHalalFilter() {
        val sampleCocktailJson = """
            {
              "drinks": [
                {
                  "idDrink": "12716",
                  "strDrink": "Mango Orange Smoothie",
                  "strCategory": "Other / Unknown",
                  "strAlcoholic": "Non alcoholic",
                  "strGlass": "Highball Glass",
                  "strInstructions": "Throw everything into a blender and liquify.\r\nServe chilled in a tall glass.",
                  "strDrinkThumb": "https://www.thecocktaildb.com/images/media/drink/vdp2do1487603520.jpg",
                  "strIngredient1": "Mango",
                  "strMeasure1": "1 ",
                  "strIngredient2": "Orange",
                  "strMeasure2": "2 "
                },
                {
                  "idDrink": "11000",
                  "strDrink": "Mojito",
                  "strCategory": "Cocktail",
                  "strAlcoholic": "Alcoholic",
                  "strGlass": "Highball glass",
                  "strInstructions": "Muddle mint leaves with sugar and lime juice. Add rum and top with soda water.",
                  "strDrinkThumb": "https://www.thecocktaildb.com/images/media/drink/metwgh1606770327.jpg",
                  "strIngredient1": "Light rum",
                  "strMeasure1": "2-3 oz "
                },
                {
                  "idDrink": "12770",
                  "strDrink": "Iced Coffee",
                  "strCategory": "Coffee / Tea",
                  "strAlcoholic": "Non alcoholic",
                  "strGlass": "Coffee Mug",
                  "strInstructions": "Mix together until coffee and sugar is dissolved. Add milk and ice.",
                  "strDrinkThumb": "https://www.thecocktaildb.com/images/media/drink/ytprxy1454513855.jpg",
                  "strIngredient1": "Coffee",
                  "strMeasure1": "1/4 cup instant ",
                  "strIngredient2": "Milk",
                  "strMeasure2": "1 cup "
                }
              ]
            }
        """.trimIndent()

        // All dietary mode returns all 3 drinks with proper categories (Drinks vs Coffee)
        val allDrinks = ExploreApiRepository.parseTheCocktailDbJson(
            json = sampleCocktailJson,
            halalOnly = false
        )
        assertEquals(3, allDrinks.size)
        assertEquals("drinkdb_12716", allDrinks[0].id)
        assertEquals("Drinks", allDrinks[0].category)
        assertEquals("🥤 Non-Alcoholic", allDrinks[0].country)
        assertEquals(listOf("1 Mango", "2 Orange"), allDrinks[0].ingredients)
        assertEquals(2, allDrinks[0].steps.size)
        assertEquals("Coffee", allDrinks[2].category)

        // Halal mode automatically excludes alcoholic drinks!
        val halalDrinks = ExploreApiRepository.parseTheCocktailDbJson(
            json = sampleCocktailJson,
            halalOnly = true
        )
        assertEquals(2, halalDrinks.size)
        assertTrue(halalDrinks.none { it.title == "Mojito" })

        // Handles TheCocktailDB's "no data found" string safely without crashing
        val emptyStr = ExploreApiRepository.parseTheCocktailDbJson("""{"drinks": "no data found"}""")
        assertTrue(emptyStr.isEmpty())
    }

    @Test
    fun universalCategoryAndDrinkHelpers_resolveEveryBuiltInCustomAndDrinkCategory() {
        assertTrue(ExploreApiRepository.isDrinkCategory("Drinks"))
        assertTrue(ExploreApiRepository.isDrinkCategory("Coffee"))
        assertTrue(ExploreApiRepository.isDrinkCategory("Smoothies"))
        assertFalse(ExploreApiRepository.isDrinkCategory("Burger"))

        assertTrue(ExploreApiRepository.isDrinkQuery("mango smoothie"))
        assertTrue(ExploreApiRepository.isDrinkQuery("iced matcha latte"))
        assertFalse(ExploreApiRepository.isDrinkQuery("chicken curry"))

        assertEquals("Seafood", ExploreApiRepository.resolveTheMealDbExactCategory("seafood"))
        assertEquals(null, ExploreApiRepository.resolveTheMealDbExactCategory("Western"))
        assertEquals("Mexican", ExploreApiRepository.resolveTheMealDbKnownArea("Mexican"))
        assertEquals("dumpling", ExploreApiRepository.singularizeSearchKeyword("Dumplings"))
        assertEquals("smoothie", ExploreApiRepository.singularizeSearchKeyword("Smoothies"))

        val dumplingKeywords = ExploreApiRepository.buildCustomCategorySearchKeywords("Dumplings")
        assertTrue(dumplingKeywords.contains("wonton"))
        assertTrue(dumplingKeywords.contains("dumpling"))

        // Drink saving creates "Drinks" category if missing, reuses it if present
        val newDrinksCat = ExploreApiRepository.resolveOnlineDishCategory(
            title = "Mango Orange Smoothie",
            rawCategory = "Drinks",
            existingCategories = RecipeRepository.DEFAULT_CATEGORIES,
            isDrinkSource = true
        )
        assertEquals("Drinks", newDrinksCat.category)
        assertTrue(newDrinksCat.isNewCategory)

        val existingDrinksCat = ExploreApiRepository.resolveOnlineDishCategory(
            title = "Mango Orange Smoothie",
            rawCategory = "Drinks",
            existingCategories = RecipeRepository.DEFAULT_CATEGORIES + "Drinks",
            isDrinkSource = true
        )
        assertEquals("Drinks", existingDrinksCat.category)
        assertFalse(existingDrinksCat.isNewCategory)
    }

    @Test
    fun parseTheMealDbIngredientFilterJson_normalizesQueryAndParsesMeals() {
        assertEquals("chicken_breast", ExploreApiRepository.normalizeTheMealDbIngredientQuery("  Chicken Breast!  "))
        assertEquals("salmon", ExploreApiRepository.normalizeTheMealDbIngredientQuery("Salmon"))

        val filterJson = """
            {
              "meals": [
                {
                  "strMeal": "Chick-Fil-A Sandwich",
                  "strMealThumb": "https://www.themealdb.com/images/media/meals/sbx7n71587673021.jpg",
                  "idMeal": "53016"
                },
                {
                  "strMeal": "Teriyaki Chicken Casserole",
                  "strMealThumb": "https://www.themealdb.com/images/media/meals/wvpsxx1468256321.jpg",
                  "idMeal": "52772"
                }
              ]
            }
        """.trimIndent()

        val recipes = ExploreApiRepository.parseTheMealDbIngredientFilterJson(
            json = filterJson,
            ingredient = "chicken breast",
            savedIds = setOf("mealdb_52772")
        )

        assertEquals(2, recipes.size)
        assertEquals("mealdb_53016", recipes[0].id)
        assertEquals("Chick-Fil-A Sandwich", recipes[0].title)
        assertEquals("https://www.themealdb.com/images/media/meals/sbx7n71587673021.jpg", recipes[0].imageUri)
        assertFalse(recipes[0].isSaved)
        assertTrue(recipes[0].ingredients.first().contains("Chicken breast", ignoreCase = true))
        assertTrue(recipes[0].steps.first().contains("Tap to load", ignoreCase = true))

        assertEquals("mealdb_52772", recipes[1].id)
        assertTrue(recipes[1].isSaved)

        // Handles null meals payload cleanly
        assertTrue(ExploreApiRepository.parseTheMealDbIngredientFilterJson("""{"meals": null}""", "truffle").isEmpty())
    }

    @Test
    fun parseRecipeApiComJson_parsesSearchListFeaturedDinnerNutritionAndHalalFilter() {
        val searchListJson = """
            {
              "data": [
                {
                  "id": "rec_101",
                  "name": "Lemon Garlic Herb Salmon",
                  "description": "Crispy pan-seared salmon with bright lemon garlic butter.",
                  "category": "Seafood",
                  "cuisine": "Italian",
                  "total_time": 25,
                  "image_url": "https://cdn.recipe-api.com/images/salmon.jpg",
                  "nutrition": {
                    "per_serving": {
                      "calories": 512,
                      "protein": 38
                    }
                  },
                  "ingredients": [
                    { "quantity": "2", "unit": "fillets", "name": "salmon", "preparation": "skin-on" },
                    { "text": "2 tbsp lemon juice" }
                  ],
                  "instructions": [
                    { "step_number": 1, "instruction": "Pat salmon dry and season with salt and pepper." },
                    { "step_number": 2, "instruction": "Sear skin-side down for 4 minutes until crispy." }
                  ]
                },
                {
                  "id": "rec_102",
                  "name": "Smoky Bacon Carbonara",
                  "description": "Classic pasta tossed with crispy bacon.",
                  "category": "Pasta",
                  "cuisine": "Italian",
                  "nutrition": { "per_serving": { "calories": 640 } },
                  "ingredients": ["200g spaghetti", "100g bacon"],
                  "instructions": ["Boil pasta.", "Toss with bacon and egg sauce."]
                }
              ]
            }
        """.trimIndent()

        val allRecipes = ExploreApiRepository.parseRecipeApiComListJson(
            json = searchListJson,
            savedIds = setOf("recipeapi_rec_101"),
            halalOnly = false
        )
        assertEquals(2, allRecipes.size)
        val salmon = allRecipes[0]
        assertEquals("recipeapi_rec_101", salmon.id)
        assertEquals("Lemon Garlic Herb Salmon", salmon.title)
        assertEquals("Crispy pan-seared salmon with bright lemon garlic butter.", salmon.description)
        assertEquals("512 kcal", salmon.calories)
        assertEquals("25 min", salmon.prepTime)
        assertEquals("🇮🇹 Italian", salmon.country)
        assertEquals("https://cdn.recipe-api.com/images/salmon.jpg", salmon.imageUri)
        assertTrue(salmon.isSaved)
        assertEquals(listOf("2 fillets salmon (skin-on)", "2 tbsp lemon juice"), salmon.ingredients)
        assertEquals(
            listOf(
                "1. Pat salmon dry and season with salt and pepper.",
                "2. Sear skin-side down for 4 minutes until crispy."
            ),
            salmon.steps
        )

        // Halal filter excludes bacon dish cleanly
        val halalRecipes = ExploreApiRepository.parseRecipeApiComListJson(
            json = searchListJson,
            halalOnly = true
        )
        assertEquals(1, halalRecipes.size)
        assertEquals("Lemon Garlic Herb Salmon", halalRecipes.first().title)

        // Free no-auth /api/v1/dinner single-object payload
        val dinnerJson = """
            {
              "data": {
                "id": "dinner_77",
                "name": "Moroccan Spiced Chicken Tagine",
                "description": "Warm spiced chicken simmered with apricots and almonds.",
                "category": "Chicken",
                "cuisine": "Moroccan",
                "meta": { "total_time_minutes": 45 },
                "nutrition": { "per_serving": { "calories": 480 } },
                "ingredients": [
                  { "group": "Main", "items": ["500g chicken thighs", "1 tsp cumin"] }
                ],
                "instructions": "Brown chicken in olive oil.\nSimmer with spices and apricots for 35 minutes."
              }
            }
        """.trimIndent()

        val dinner = ExploreApiRepository.parseRecipeApiComSingleJson(dinnerJson)
        assertTrue(dinner != null)
        assertEquals("recipeapi_dinner_77", dinner?.id)
        assertEquals("Moroccan Spiced Chicken Tagine", dinner?.title)
        assertEquals("480 kcal", dinner?.calories)
        assertEquals("45 min", dinner?.prepTime)
        assertEquals("🇲🇦 Moroccan", dinner?.country)
        assertEquals(listOf("500g chicken thighs", "1 tsp cumin"), dinner?.ingredients)
        assertEquals(2, dinner?.steps?.size)
    }

    @Test
    fun parseDetectedIngredientsJson_parsesArraysFencesFiltersNonFoodAndDeduplicates() {
        // 1. Standard JSON array
        val clean = ExploreApiRepository.parseDetectedIngredientsJson(
            """["Chicken", "Tomato", "Garlic", "Egg"]"""
        )
        assertEquals(listOf("Chicken", "Tomato", "Garlic", "Egg"), clean)

        // 2. Markdown-fenced & prose-wrapped JSON with duplicates and non-food labels
        val messy = ExploreApiRepository.parseDetectedIngredientsJson(
            """
            Here are the ingredients I found:
            ```json
            ["chicken", "Tomatoes", "tomato", "Plate", "Bowl", "Food", "Dish", "Tableware", "garlic", "EGG"]
            ```
            """.trimIndent()
        )
        assertEquals(listOf("Chicken", "Tomatoes", "Garlic", "Egg"), messy)

        // 3. Fallback bullet list when model does not wrap in JSON array
        val bulletList = ExploreApiRepository.parseDetectedIngredientsJson(
            "- Spinach\n- Cheese\n- Bowl\n- Mushroom"
        )
        assertEquals(listOf("Spinach", "Cheese", "Mushroom"), bulletList)

        // 4. Offline OCR ingredient keyword extraction
        val fromOcr = ExploreApiRepository.extractIngredientsFromOcrText(
            "ORGANIC CHICKEN BREAST 500G • FRESH TOMATOES & GARLIC CLOVES"
        )
        assertTrue(fromOcr.contains("Chicken Breast"))
        assertTrue(fromOcr.contains("Tomatoes"))
        assertTrue(fromOcr.contains("Garlic"))

        // 5. Multimodal request payload builders
        val geminiVisionBody = ExploreApiRepository.buildGeminiVisionIngredientsRequestJson("QUJDRA==")
        assertTrue(geminiVisionBody.contains("inline_data"))
        assertTrue(geminiVisionBody.contains("image/jpeg"))
        assertTrue(geminiVisionBody.contains("QUJDRA=="))

        val openAiVisionBody = ExploreApiRepository.buildOpenAiVisionIngredientsRequestJson("gpt-4o-mini", "QUJDRA==")
        assertTrue(openAiVisionBody.contains("data:image/jpeg;base64,QUJDRA=="))
        assertTrue(openAiVisionBody.contains("gpt-4o-mini"))
    }

    @Test
    fun rankIngredientMatches_mergesDeduplicatesAndRanksHighestMatchedCountFirst() {
        val detected = listOf("Chicken", "Tomato", "Garlic", "Egg")

        val localOneMatch = Recipe(
            id = "local_egg_rice",
            title = "Simple Egg Fried Rice",
            category = "Asian",
            prepTime = "15 min",
            calories = "410 kcal",
            description = "Quick fried rice",
            ingredients = listOf("2 eggs", "2 cups cooked rice", "1 tbsp soy sauce"),
            steps = listOf("1. Stir fry egg and rice.")
        )

        val localTwoMatch = Recipe(
            id = "local_tomato_egg",
            title = "Chinese Tomato Egg Stir-Fry",
            category = "Asian",
            prepTime = "12 min",
            calories = "320 kcal",
            description = "Classic homestyle dish",
            ingredients = listOf("3 eggs", "2 ripe tomatoes", "1 tsp sugar"),
            steps = listOf("1. Scramble eggs and simmer with tomatoes.")
        )

        val onlineThreeMatch = Recipe(
            id = "mealdb_9001",
            title = "Spanish Chicken Stew",
            category = "Western",
            prepTime = "35 min",
            calories = "480 kcal",
            description = "Online match",
            ingredients = listOf("Main ingredient: Chicken"),
            steps = listOf("1. Tap to load full instructions.")
        )

        val onlineTwoMatchByTitle = Recipe(
            id = "mealdb_9002",
            title = "Garlic Butter Chicken",
            category = "Western",
            prepTime = "25 min",
            calories = "450 kcal",
            description = "Online match",
            ingredients = listOf("Main ingredient: Chicken"),
            steps = listOf("1. Tap to load full instructions.")
        )

        val onlineDuplicateOfLocal = Recipe(
            id = "mealdb_dup",
            title = "Chinese Tomato Egg Stir-Fry",
            category = "Asian",
            prepTime = "15 min",
            calories = "330 kcal",
            description = "Duplicate title online",
            ingredients = listOf("Main ingredient: Garlic"),
            steps = listOf("1. Tap to load.")
        )

        val ranked = ExploreApiRepository.rankIngredientMatches(
            ingredients = detected,
            localRecipes = listOf(localOneMatch, localTwoMatch),
            onlineRecipesByIngredient = mapOf(
                "Chicken" to listOf(onlineThreeMatch, onlineTwoMatchByTitle),
                "Tomato" to listOf(onlineThreeMatch),
                "Garlic" to listOf(onlineThreeMatch, onlineDuplicateOfLocal)
            )
        )

        // Duplicate title merged into local_tomato_egg (upgrading it from 2/4 to 3/4), so 4 unique dishes total
        assertEquals(4, ranked.size)

        // Top two both match 3/4 ingredients (local_tomato_egg and mealdb_9001)
        val topTwoIds = ranked.take(2).map { it.recipe.id }.toSet()
        assertEquals(setOf("local_tomato_egg", "mealdb_9001"), topTwoIds)
        assertEquals(3, ranked[0].matchedIngredients.size)
        assertEquals(4, ranked[0].totalDetected)
        assertEquals(3, ranked[1].matchedIngredients.size)

        val spanishStew = ranked.first { it.recipe.id == "mealdb_9001" }
        assertTrue(spanishStew.isFromGlobalOnline)
        assertEquals(listOf("Chicken", "Tomato", "Garlic"), spanishStew.matchedIngredients)

        // Next: onlineTwoMatchByTitle matched Chicken (query) + Garlic (title) = 2/4
        val garlicChicken = ranked[2]
        assertEquals("mealdb_9002", garlicChicken.recipe.id)
        assertTrue(garlicChicken.isFromGlobalOnline)
        assertEquals(2, garlicChicken.matchedIngredients.size)
        assertTrue(garlicChicken.matchedIngredients.containsAll(listOf("Chicken", "Garlic")))

        // Last: localOneMatch matched only Egg = 1/4
        val eggRice = ranked[3]
        assertEquals("local_egg_rice", eggRice.recipe.id)
        assertFalse(eggRice.isFromGlobalOnline)
        assertEquals(1, eggRice.matchedIngredients.size)
        assertEquals(listOf("Egg"), eggRice.matchedIngredients)
    }
}
