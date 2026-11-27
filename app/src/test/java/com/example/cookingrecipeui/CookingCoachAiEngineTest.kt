package com.example.cookingrecipeui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CookingCoachAiEngineTest {

    private val thaiCurryRecipe = Recipe(
        id = "test_thai_curry",
        title = "Thai Green Curry Chicken",
        category = "Asian",
        prepTime = "30 min",
        calories = "520 kcal",
        description = "Rich coconut green curry with chicken, Thai basil, and bamboo shoots.",
        ingredients = listOf(
            "400g chicken thigh, sliced",
            "2 tbsp green curry paste",
            "400ml coconut milk",
            "2 tbsp fish sauce",
            "1 tbsp palm sugar",
            "1 cup Thai basil leaves",
            "3 kaffir lime leaves"
        ),
        steps = listOf(
            "1. Heat thick coconut cream in a wok until the oil separates.",
            "2. Fry the green curry paste until fragrant for 2 minutes.",
            "3. Add sliced chicken thigh and stir-fry until sealed on the outside.",
            "4. Pour in remaining coconut milk, fish sauce, palm sugar, and kaffir lime leaves; simmer 10 minutes.",
            "5. Stir in Thai basil leaves right before turning off the heat and serve with jasmine rice."
        ),
        country = "🇹🇭 Thailand"
    )

    private val step1Fragment = "Heat thick coconut cream in a wok"

    @Test
    fun `too salty gives concrete rescue and does not replay step 1`() {
        val reply = CookingCoachAiEngine.respond("help my curry is too salty", thaiCurryRecipe, 0)
        assertFalse("Should not fall back to replaying step 1", reply.message.contains(step1Fragment))
        assertTrue(
            "Should give acid/dilution rescue advice",
            reply.message.contains("salty", ignoreCase = true) &&
                (reply.message.contains("lime", ignoreCase = true) ||
                    reply.message.contains("coconut", ignoreCase = true) ||
                    reply.message.contains("water", ignoreCase = true))
        )
        assertTrue(reply.quickFollowUps.isNotEmpty())
    }

    @Test
    fun `burning problem gives emergency heat rescue and does not replay step 1`() {
        val reply = CookingCoachAiEngine.respond("it's burning at the bottom of the pan!", thaiCurryRecipe, 1)
        assertFalse(reply.message.contains(step1Fragment))
        assertTrue(
            reply.message.contains("heat", ignoreCase = true) &&
                reply.message.contains("scrape", ignoreCase = true)
        )
    }

    @Test
    fun `too watery gives thickening techniques`() {
        val reply = CookingCoachAiEngine.respond("my sauce is too watery and runny", thaiCurryRecipe, 3)
        assertFalse(reply.message.contains(step1Fragment))
        assertTrue(
            reply.message.contains("cornstarch", ignoreCase = true) ||
                reply.message.contains("simmer", ignoreCase = true)
        )
    }

    @Test
    fun `raw inside burnt outside gives heat control fix`() {
        val reply = CookingCoachAiEngine.respond("chicken is burnt outside but still raw inside", thaiCurryRecipe, 2)
        assertFalse(reply.message.contains(step1Fragment))
        assertTrue(
            reply.message.contains("medium-low", ignoreCase = true) ||
                reply.message.contains("lid", ignoreCase = true)
        )
    }

    @Test
    fun `missing fish sauce gives exact ratio substitution`() {
        val reply = CookingCoachAiEngine.respond("I don't have fish sauce", thaiCurryRecipe, 3)
        assertFalse(reply.message.contains(step1Fragment))
        assertTrue(reply.message.contains("soy sauce", ignoreCase = true))
        assertTrue(reply.message.contains("lime", ignoreCase = true))
    }

    @Test
    fun `halal dietary request gives relevant advice`() {
        val reply = CookingCoachAiEngine.respond("how do I make this halal?", thaiCurryRecipe, 0)
        assertFalse(reply.message.contains(step1Fragment))
        assertTrue(reply.message.contains("Halal", ignoreCase = true))
    }

    @Test
    fun `air fryer equipment question gives conversion guidelines`() {
        val reply = CookingCoachAiEngine.respond("can I cook this in an air fryer?", thaiCurryRecipe, 0)
        assertFalse(reply.message.contains(step1Fragment))
        assertTrue(reply.message.contains("Air Fryer", ignoreCase = true))
    }

    @Test
    fun `recipe specific ingredient question finds the exact matching step`() {
        val reply = CookingCoachAiEngine.respond("what do I do with the Thai basil?", thaiCurryRecipe, 0)
        assertFalse(reply.message.contains(step1Fragment))
        assertTrue(
            "Should reference Thai basil or Step 5",
            reply.message.contains("Thai basil", ignoreCase = true) ||
                reply.message.contains("Step 5", ignoreCase = true)
        )
    }

    @Test
    fun `unknown casual query prompts for real problem instead of replaying step`() {
        val reply = CookingCoachAiEngine.respond("something weird happened with my pot", thaiCurryRecipe, 0)
        assertFalse("Must never blindly replay Step 1", reply.message.contains(step1Fragment))
        assertTrue(reply.quickFollowUps.isNotEmpty())
    }

    @Test
    fun `explicit step navigation jumps to requested step`() {
        val jumpReply = CookingCoachAiEngine.respond("go to step 4", thaiCurryRecipe, 0)
        assertEquals(3, jumpReply.jumpToStepIndex)
        assertTrue(jumpReply.message.contains("Step 4", ignoreCase = true))

        val nextReply = CookingCoachAiEngine.respond("next step", thaiCurryRecipe, 1)
        assertEquals(2, nextReply.jumpToStepIndex)
        assertTrue(nextReply.message.contains("Step 3", ignoreCase = true))

        val prevReply = CookingCoachAiEngine.respond("previous step", thaiCurryRecipe, 2)
        assertEquals(1, prevReply.jumpToStepIndex)
        assertTrue(prevReply.message.contains("Step 2", ignoreCase = true))
    }

    @Test
    fun `photo diagnosis detects charred vs golden sear vs pale protein`() {
        val charredReply = CookingCoachAiEngine.diagnoseFoodPhoto(
            labels = listOf("Food" to 0.9f, "Meat" to 0.8f),
            metrics = PhotoVisualMetrics(
                darkCharRatio = 0.55f,
                goldenBrownRatio = 0.05f,
                paleRatio = 0.05f,
                vibrantGreenRatio = 0.02f,
                avgBrightness = 60f
            ),
            recipe = thaiCurryRecipe,
            currentStepIndex = 2
        )
        assertTrue(charredReply.message.contains("Scorch", ignoreCase = true) || charredReply.message.contains("charred", ignoreCase = true))

        val goldenReply = CookingCoachAiEngine.diagnoseFoodPhoto(
            labels = listOf("Chicken" to 0.92f),
            metrics = PhotoVisualMetrics(
                darkCharRatio = 0.05f,
                goldenBrownRatio = 0.35f,
                paleRatio = 0.10f,
                vibrantGreenRatio = 0.05f,
                avgBrightness = 135f
            ),
            recipe = thaiCurryRecipe,
            currentStepIndex = 2
        )
        assertTrue(goldenReply.message.contains("Golden", ignoreCase = true))

        val paleReply = CookingCoachAiEngine.diagnoseFoodPhoto(
            labels = listOf("Chicken" to 0.90f),
            metrics = PhotoVisualMetrics(
                darkCharRatio = 0.02f,
                goldenBrownRatio = 0.02f,
                paleRatio = 0.65f,
                vibrantGreenRatio = 0.02f,
                avgBrightness = 205f
            ),
            recipe = thaiCurryRecipe,
            currentStepIndex = 2
        )
        assertTrue(paleReply.message.contains("pale", ignoreCase = true) || paleReply.message.contains("More Color", ignoreCase = true))
        assertNotNull(paleReply.quickFollowUps)
    }

    @Test
    fun `read ingredients and read all steps return full active recipe details`() {
        val ingReply = CookingCoachAiEngine.respond("read ingredients", thaiCurryRecipe, 0)
        assertTrue(ingReply.message.contains("400g chicken thigh", ignoreCase = true))
        assertTrue(ingReply.message.contains("2 tbsp fish sauce", ignoreCase = true))

        val stepsReply = CookingCoachAiEngine.respond("read all steps", thaiCurryRecipe, 1)
        assertTrue(stepsReply.message.contains("Step 1", ignoreCase = true))
        assertTrue(stepsReply.message.contains("Step 5", ignoreCase = true))
        assertTrue(stepsReply.message.contains("Current", ignoreCase = true))

        val currentReply = CookingCoachAiEngine.respond("read current step", thaiCurryRecipe, 2)
        assertTrue(currentReply.message.contains("Step (3 of 5)", ignoreCase = true))
        assertTrue(currentReply.message.contains("sliced chicken thigh", ignoreCase = true))
    }

    @Test
    fun `mistake learner records repeated errors and injects proactive step watchouts`() {
        val first = CookingMistakeLearner.detectMistakeFromQuery("my curry paste is burning!", thaiCurryRecipe, 1)
        assertNotNull(first)
        assertEquals("BURNING", first!!.issueType)
        assertEquals(1, first.stepIndex)

        val (listAfter1, saved1) = CookingMistakeLearner.mergeRecord(emptyList(), first)
        assertEquals(1, saved1.count)

        val second = CookingMistakeLearner.detectMistakeFromQuery("it burned again!", thaiCurryRecipe, 1)!!
        val (listAfter2, saved2) = CookingMistakeLearner.mergeRecord(listAfter1, second)
        assertEquals(2, saved2.count)

        // Proactive notice on opening recipe
        val notice = CookingMistakeLearner.buildProactiveRecipeNotice(listAfter2, thaiCurryRecipe)
        assertNotNull(notice)
        assertTrue(notice!!.contains("Burning", ignoreCase = true))

        // Advancing from step 0 -> step 1 injects the learned watchout for Step 2
        val nextStepReply = CookingCoachAiEngine.buildNextStepReply(thaiCurryRecipe, 0, listAfter2)
        assertEquals(1, nextStepReply.jumpToStepIndex)
        assertTrue(nextStepReply.message.contains("Learned Watch-Out", ignoreCase = true))

        // Asking "what did you learn?" summarizes the recorded mistake
        val learnedReply = CookingCoachAiEngine.respond("what did you learn?", thaiCurryRecipe, 0, emptyList(), listAfter2)
        assertTrue(learnedReply.message.contains("Burning", ignoreCase = true))
        assertTrue(learnedReply.message.contains("2×", ignoreCase = true))
    }

    @Test
    fun `stripMarkdownForSpeech cleans asterisks and emojis for smooth TTS`() {
        val clean = CookingMistakeLearner.stripMarkdownForSpeech("🔥 **Step 2:** *Lower heat* • Stir well ➔ done!")
        assertFalse(clean.contains("*"))
        assertFalse(clean.contains("🔥"))
        assertTrue(clean.contains("Step 2:"))
        assertTrue(clean.contains("Lower heat"))
    }

    @Test
    fun `casual typo query hi i dont know ingredian returns full ingredients and beginner guide`() {
        val reply = CookingCoachAiEngine.respond("hi i  don't know ingredian", thaiCurryRecipe, 0)
        assertTrue(
            "Should list active recipe ingredients",
            reply.message.contains("400g chicken thigh", ignoreCase = true) &&
                reply.message.contains("2 tbsp fish sauce", ignoreCase = true)
        )
        assertTrue(
            "Should include beginner explanation of key specialty ingredients",
            reply.message.contains("Beginner Guide", ignoreCase = true) ||
                reply.message.contains("Fish Sauce", ignoreCase = true)
        )
    }

    @Test
    fun `typos beginner confusion and Malay cooking words are understood and learned`() {
        val typoSalty = CookingCoachAiEngine.respond("help my curry is too salte", thaiCurryRecipe, 3)
        assertTrue(typoSalty.message.contains("Too-Salty", ignoreCase = true))
        assertEquals("TOO_SALTY", CookingMistakeLearner.detectMistakeFromQuery("terlalu masin", thaiCurryRecipe, 3)?.issueType)

        val malayBurn = CookingCoachAiEngine.respond("alamak hangus!", thaiCurryRecipe, 1)
        assertTrue(malayBurn.message.contains("Burn", ignoreCase = true))
        assertEquals("BURNING", CookingMistakeLearner.detectMistakeFromQuery("it is burnig", thaiCurryRecipe, 1)?.issueType)

        val beginner = CookingCoachAiEngine.respond("hi i dunno how to cook this", thaiCurryRecipe, 0)
        assertTrue(beginner.message.contains("Easy Step-by-Step Guide", ignoreCase = true))

        val explainer = CookingCoachAiEngine.respond("what is kaffir lime?", thaiCurryRecipe, 0)
        assertTrue(explainer.message.contains("Kaffir", ignoreCase = true))
        assertTrue(explainer.message.contains("Step 4", ignoreCase = true))

        val fuzzyIngredient = CookingCoachAiEngine.respond("when to add cocnut milk?", thaiCurryRecipe, 0)
        assertTrue(fuzzyIngredient.message.contains("400ml coconut milk", ignoreCase = true))
    }
}
