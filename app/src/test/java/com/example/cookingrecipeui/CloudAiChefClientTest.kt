package com.example.cookingrecipeui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudAiChefClientTest {

    @Test
    fun resolveEndpointUrl_mapsKnownProvidersAndCustomUrl() {
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
            CloudAiChefClient.resolveEndpointUrl(UserPreferencesManager.PROVIDER_GEMINI, "gemini-2.5-flash", "")
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            CloudAiChefClient.resolveEndpointUrl(UserPreferencesManager.PROVIDER_OPENAI, "gpt-4o-mini", "")
        )
        assertEquals(
            "https://api.deepseek.com/chat/completions",
            CloudAiChefClient.resolveEndpointUrl(UserPreferencesManager.PROVIDER_DEEPSEEK, "deepseek-chat", "")
        )
        assertEquals(
            "https://my-local-gateway.example/v1/chat/completions",
            CloudAiChefClient.resolveEndpointUrl(
                UserPreferencesManager.PROVIDER_CUSTOM,
                "custom-model",
                "https://my-local-gateway.example/v1/chat/completions"
            )
        )
    }

    @Test
    fun candidatesForCustomApiMode_doesNotLoadLocalLlm() {
        assertTrue(
            LocalGemmaChefEngine.candidatesForMode(UserPreferencesManager.AI_ENGINE_CUSTOM_API).isEmpty()
        )
    }

    @Test
    fun buildSystemContext_includesRecipeAndDietaryPreference() {
        val recipe = Recipe(
            id = "r1",
            title = "Garlic Salmon",
            category = "Western",
            prepTime = "20 Mins",
            calories = "410 kcal",
            description = "Crispy salmon",
            ingredients = listOf("Salmon", "Garlic"),
            steps = listOf("1. Sear salmon.")
        )
        val ctx = CloudAiChefClient.buildSystemContext(recipe, 0, "Halal", emptyList())
        assertTrue(ctx.contains("Dish: Garlic Salmon"))
        assertTrue(ctx.contains("User Dietary Preference: Halal"))
        assertTrue(ctx.contains("1. Sear salmon. [ACTIVE STEP]"))
    }
}
