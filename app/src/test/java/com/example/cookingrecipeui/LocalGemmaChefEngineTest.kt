package com.example.cookingrecipeui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalGemmaChefEngineTest {

    private val sampleRecipe = Recipe(
        id = "test_pasta",
        title = "Creamy Tomato Pasta",
        category = "Western",
        prepTime = "25 Mins",
        calories = "480 kcal",
        description = "Rich tomato cream pasta.",
        ingredients = listOf("200g Pasta", "1 cup Heavy Cream", "2 cloves Garlic", "1 cup Tomato Sauce"),
        steps = listOf(
            "1. Boil pasta in salted water until al dente.",
            "2. Saute minced garlic gently in olive oil.",
            "3. Simmer tomato sauce and stir in heavy cream."
        )
    )

    @Test
    fun buildChefPrompt_formatsGemmaTurnTagsAndActiveRecipeContext() {
        val mistake = CookingMistakeRecord(
            issueType = "BURNING_HEAT",
            displayLabel = "Scorched garlic",
            recipeId = sampleRecipe.id,
            recipeTitle = sampleRecipe.title,
            stepIndex = 1,
            preventionTip = "Use medium-low heat when sauteing garlic."
        )

        val prompt = LocalGemmaChefEngine.buildChefPrompt(
            userQuery = "I ran out of heavy cream, what can I use?",
            recipe = sampleRecipe,
            currentStepIndex = 2,
            dietaryMode = "Halal",
            learnedMistakes = listOf(mistake)
        )

        assertTrue(prompt.startsWith("<start_of_turn>user\n"))
        assertTrue(prompt.endsWith("<end_of_turn>\n<start_of_turn>model\n"))
        assertTrue(prompt.contains("Chef Dianne"))
        assertTrue(prompt.contains("Creamy Tomato Pasta"))
        assertTrue(prompt.contains("User Dietary Preference: Halal"))
        assertTrue(prompt.contains("3. Simmer tomato sauce and stir in heavy cream. [ACTIVE STEP]"))
        assertTrue(prompt.contains("Scorched garlic"))
        assertTrue(prompt.contains("I ran out of heavy cream, what can I use?"))
    }

    @Test
    fun buildChefPrompt_handlesNullRecipeGracefully() {
        val prompt = LocalGemmaChefEngine.buildChefPrompt(
            userQuery = "How do I boil an egg?",
            recipe = null,
            currentStepIndex = 0,
            dietaryMode = "Vegetarian",
            learnedMistakes = emptyList()
        )

        assertTrue(prompt.contains("No specific recipe open"))
        assertTrue(prompt.contains("User Dietary Preference: Vegetarian"))
        assertTrue(prompt.contains("None recorded yet."))
        assertTrue(prompt.contains("How do I boil an egg?"))
        assertFalse(LocalGemmaChefEngine.isReady())
    }

    @Test
    fun buildChefPrompt_supportsQwenChatMlFormat() {
        val prompt = LocalGemmaChefEngine.buildChefPrompt(
            userQuery = "What is the menu name again?",
            recipe = sampleRecipe,
            currentStepIndex = 0,
            dietaryMode = "All",
            useChatMl = true
        )

        assertTrue(prompt.startsWith("<|im_start|>system\n"))
        assertTrue(prompt.endsWith("<|im_end|>\n<|im_start|>assistant\n"))
        assertTrue(prompt.contains("Dish: Creamy Tomato Pasta"))
        assertTrue(prompt.contains("<|im_start|>user\nWhat is the menu name again?"))
    }

    @Test
    fun fallbackCoach_answersMenuNameQuestion() {
        val reply = CookingCoachAiEngine.respond(
            rawQuery = "what is the menu name again ?",
            recipe = sampleRecipe,
            currentStepIndex = 0
        )

        assertTrue(reply.message.contains("Creamy Tomato Pasta"))
        assertTrue(reply.message.contains("Western"))
        assertTrue(reply.message.contains("25 Mins"))
    }

    @Test
    fun candidatesForMode_respectsSelectedOfflineAiPreference() {
        assertTrue(LocalGemmaChefEngine.candidatesForMode(UserPreferencesManager.AI_ENGINE_RULE_COACH).isEmpty())
        assertTrue(
            LocalGemmaChefEngine.candidatesForMode(UserPreferencesManager.AI_ENGINE_GEMMA)
                .all { it.contains("gemma") }
        )
        assertTrue(
            LocalGemmaChefEngine.candidatesForMode(UserPreferencesManager.AI_ENGINE_QWEN)
                .all { it.lowercase().contains("qwen") }
        )
        assertTrue(
            LocalGemmaChefEngine.candidatesForMode(UserPreferencesManager.AI_ENGINE_AUTO).size >= 4
        )
    }

    @Test
    fun buildGlobalChefPrompt_includesDietaryModeAndStructuredFormat() {
        val prompt = LocalGemmaChefEngine.buildGlobalChefPrompt(
            userQuery = "Create a quick 15-min recipe",
            dietaryMode = "Halal",
            availableMenuTitles = listOf("Creamy Tomato Pasta"),
            useChatMl = false
        )

        assertTrue(prompt.startsWith("<start_of_turn>user\n"))
        assertTrue(prompt.endsWith("<end_of_turn>\n<start_of_turn>model\n"))
        assertTrue(prompt.contains("User Dietary Preference: Halal"))
        assertTrue(prompt.contains("Title:"))
        assertTrue(prompt.contains("Create a quick 15-min recipe"))
    }

    @Test
    fun parseAiSuggestionToRecipe_extractsTitleIngredientsStepsAndMarksSaved() {
        val aiOutput = """
            **Title:** 15-Minute Honey Garlic Chicken Skillet
            **Category:** Asian
            **Prep Time:** 15 Mins
            **Calories:** 430 kcal
            **Ingredients:**
            - 250g chicken breast strips
            - 3 cloves garlic, minced
            - 2 tbsp honey & soy sauce
            **Steps:**
            1. Sear chicken strips in hot oil until golden.
            2. Stir in garlic, honey, and soy sauce for 2 minutes.
            3. Serve warm over steamed rice.
        """.trimIndent()

        val recipe = LocalGemmaChefEngine.parseAiSuggestionToRecipe(
            aiText = aiOutput,
            fallbackPrompt = "Create a quick 15-min recipe",
            dietaryMode = "Halal",
            chefName = "Chef Dianne"
        )

        assertTrue(recipe.isSaved)
        assertTrue(recipe.title.contains("Honey Garlic Chicken Skillet"))
        assertTrue(recipe.category == "Asian")
        assertTrue(recipe.prepTime == "15 Mins")
        assertTrue(recipe.calories == "430 kcal")
        assertTrue(recipe.ingredients.size == 3)
        assertTrue(recipe.steps.size == 3)
    }

    @Test
    fun buildPdfPageExtractionPrompt_formatsGemmaAndChatMlAndTrimsLongPages() {
        val hugePage = "Recipe text ".repeat(300)
        val gemmaPrompt = LocalGemmaChefEngine.buildPdfPageExtractionPrompt(
            pageText = hugePage,
            pageNumber = 7,
            existingCategories = listOf("Asian", "Drinks", "Dessert"),
            useChatMl = false
        )
        assertTrue(gemmaPrompt.startsWith("<start_of_turn>user\n"))
        assertTrue(gemmaPrompt.endsWith("<end_of_turn>\n<start_of_turn>model\n"))
        assertTrue(gemmaPrompt.contains("NO_RECIPE"))
        assertTrue(gemmaPrompt.contains("---DISH---"))
        assertTrue(gemmaPrompt.contains("PDF Page 7 Text:"))
        assertTrue(gemmaPrompt.length < 2200)

        val qwenPrompt = LocalGemmaChefEngine.buildPdfPageExtractionPrompt(
            pageText = "Nasi Goreng\n2 cups rice\n2 eggs",
            pageNumber = 2,
            useChatMl = true
        )
        assertTrue(qwenPrompt.startsWith("<|im_start|>system\n"))
        assertTrue(qwenPrompt.endsWith("<|im_start|>assistant\n"))
    }

    @Test
    fun parseAiExtractedPdfDishes_handlesNoRecipeAndMultipleDishesPerPage() {
        val noRecipe = LocalGemmaChefEngine.parseAiExtractedPdfDishes(
            aiOutput = "NO_RECIPE",
            pageIndex = 0
        )
        assertTrue(noRecipe.isEmpty())

        val multiDishOutput = """
            ---DISH---
            Title: Teh Tarik Malaysia
            Category: Drinks
            Country: Malaysia
            Prep Time: 10 Mins
            Ingredients:
            - 2 tbsp black tea dust
            - 3 tbsp sweetened condensed milk
            - 1 cup boiling water
            Steps:
            1. Brew tea dust in boiling water for 3 minutes and strain.
            2. Stir in condensed milk and pull between two mugs until frothy.
            ---DISH---
            Title: Kuih Seri Muka
            Category: Dessert
            Country: Malaysia
            Prep Time: 45 Mins
            Ingredients:
            - 2 cups glutinous rice
            - 1 cup coconut milk
            - 1/2 cup pandan juice
            Steps:
            1. Steam glutinous rice with coconut milk until tender.
            2. Pour pandan custard layer on top and steam 25 minutes.
        """.trimIndent()

        val extracted = LocalGemmaChefEngine.parseAiExtractedPdfDishes(
            aiOutput = multiDishOutput,
            pageIndex = 4,
            bookDefaultCountry = "🇲🇾 Malaysia",
            existingCategories = listOf("Western", "Asian", "Dessert", "Drinks")
        )

        assertTrue(extracted.size == 2)
        assertTrue(extracted[0].title == "Teh Tarik Malaysia")
        assertTrue(extracted[0].category == "Drinks")
        assertTrue(extracted[0].country.contains("Malaysia"))
        assertTrue(extracted[0].ingredients.size == 3)
        assertTrue(extracted[0].startPageIndex == 4)

        assertTrue(extracted[1].title == "Kuih Seri Muka")
        assertTrue(extracted[1].category == "Dessert")
        assertTrue(extracted[1].ingredients.size == 3)
    }
}
