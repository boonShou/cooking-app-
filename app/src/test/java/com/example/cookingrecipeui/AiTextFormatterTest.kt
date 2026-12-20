package com.example.cookingrecipeui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTextFormatterTest {

    @Test
    fun extractStepMetadata_stripsLeadingNumberAndExtractsTimeAndHeatCues() {
        val meta = AiTextFormatter.extractStepMetadata(
            "2. **Sauté** onions on medium-high heat for 5-7 minutes until golden."
        )
        assertEquals("Sauté onions on medium-high heat for 5-7 minutes until golden.", meta.cleanText)
        assertEquals("5-7 minutes", meta.timeCue)
        assertEquals("Medium-high heat", meta.heatCue)

        val simple = AiTextFormatter.extractStepMetadata("1. Blend berries, banana, and yogurt until smooth.")
        assertEquals("Blend berries, banana, and yogurt until smooth.", simple.cleanText)
        assertNull(simple.timeCue)
        assertNull(simple.heatCue)
    }

    @Test
    fun parseDisplayLines_structuresHeadingsBulletsStepsAndHidesInternalFields() {
        val aiReply = """
            Title: Chicken BBQ Pizza
            Category: Pizza
            Country: USA
            Image Search: chicken bbq pizza
            Prep Time: 30 Mins
            Calories: 550 kcal
            ### Ingredients
            - 1 pre-made pizza crust
            - 1 cup cooked chicken breast
            **Steps:**
            1. Preheat oven to 400°F and spread barbecue sauce on crust.
            2. Top with chicken and mozzarella, then bake for 12 minutes.
        """.trimIndent()

        val lines = AiTextFormatter.parseDisplayLines(aiReply, hidePreviewDuplicates = true)

        // Internal Image Search and preview-duplicate Title/Category/Country should be hidden
        assertFalse(lines.any { it.primary.contains("Image Search", ignoreCase = true) })
        assertFalse(lines.any { it.type == AiTextFormatter.LineType.KEY_VALUE && it.primary.equals("Title", ignoreCase = true) })

        // Prep Time & Calories remain as structured KEY_VALUE entries
        assertTrue(lines.any { it.type == AiTextFormatter.LineType.KEY_VALUE && it.primary == "Prep Time" && it.secondary == "30 Mins" })
        assertTrue(lines.any { it.type == AiTextFormatter.LineType.KEY_VALUE && it.primary == "Calories" && it.secondary == "550 kcal" })

        // Headings get friendly culinary icons
        val headings = lines.filter { it.type == AiTextFormatter.LineType.HEADING }
        assertEquals(2, headings.size)
        assertTrue(headings[0].primary.contains("Ingredients"))
        assertTrue(headings[1].primary.contains("Steps"))

        // Bullets & numbered steps are cleanly classified
        val bullets = lines.filter { it.type == AiTextFormatter.LineType.BULLET }
        assertEquals(2, bullets.size)
        assertEquals("1 pre-made pizza crust", bullets[0].primary)

        val steps = lines.filter { it.type == AiTextFormatter.LineType.STEP }
        assertEquals(2, steps.size)
        assertEquals(1, steps[0].stepNumber)
        assertEquals(2, steps[1].stepNumber)
        assertTrue(steps[1].primary.contains("bake for 12 minutes"))
    }
}
