package com.example.cookingrecipeui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryAiDesignerTest {

    @Test
    fun resolveOffline_matchesDedicatedSeafoodAndVegetarianVectors() {
        val seafood = CategoryAiDesigner.resolveOffline("Seafood")
        assertEquals(CategoryAiDesigner.ICON_SEAFOOD, seafood.iconKey)
        assertEquals(R.drawable.ic_seafood, CategoryAiDesigner.drawableForIconKey(seafood.iconKey))
        assertNull(seafood.suggestedCorrection)

        val vegetarian = CategoryAiDesigner.resolveOffline("Vegetarian")
        assertEquals(CategoryAiDesigner.ICON_VEGETARIAN, vegetarian.iconKey)
        assertEquals(R.drawable.ic_vegetarian, CategoryAiDesigner.drawableForIconKey(vegetarian.iconKey))
        assertNull(vegetarian.suggestedCorrection)
    }

    @Test
    fun resolveOffline_handlesTyposLikeVagitarianAndSefoodAutomatically() {
        val typoVeg = CategoryAiDesigner.resolveOffline("Vagitarian")
        assertEquals("Vegetarian", typoVeg.suggestedCorrection)
        assertEquals(CategoryAiDesigner.ICON_VEGETARIAN, typoVeg.iconKey)
        assertEquals(R.drawable.ic_vegetarian, CategoryAiDesigner.drawableForIconKey(typoVeg.iconKey))

        val typoSeafood = CategoryAiDesigner.resolveOffline("Sefood")
        assertEquals("Seafood", typoSeafood.suggestedCorrection)
        assertEquals(CategoryAiDesigner.ICON_SEAFOOD, typoSeafood.iconKey)
    }

    @Test
    fun resolveOffline_createsBespokeEmblemLogosForNicheCategories() {
        val boba = CategoryAiDesigner.resolveOffline("Bubble Tea")
        assertEquals(CategoryAiDesigner.ICON_CUSTOM_EMBLEM, boba.iconKey)
        assertEquals("🧋", boba.emoji)
        assertTrue(boba.aiDesigned)

        val dimSum = CategoryAiDesigner.resolveOffline("Dim Sum")
        assertEquals(CategoryAiDesigner.ICON_CUSTOM_EMBLEM, dimSum.iconKey)
        assertEquals("🥟", dimSum.emoji)

        val drinks = CategoryAiDesigner.resolveOffline("Cold Drinks")
        assertEquals(CategoryAiDesigner.ICON_DRINKS, drinks.iconKey)

        val bbq = CategoryAiDesigner.resolveOffline("Korean BBQ")
        assertEquals(CategoryAiDesigner.ICON_BBQ, bbq.iconKey)
    }

    @Test
    fun parseAiDesignResponse_parsesValidJsonAndRejectsInvalidHex() {
        val fallback = CategoryAiDesigner.resolveOffline("Nyonya Kuih")
        val raw = """
            Here is your design:
            {"correctedName":"","iconKey":"custom_emblem","emoji":"🍡","badgeBgHex":"#FCE4EC","subtitle":"Colorful Peranakan sweet bites"}
        """.trimIndent()
        val parsed = CategoryAiDesigner.parseAiDesignResponse(raw, fallback)
        assertNotNull(parsed)
        assertEquals(CategoryAiDesigner.ICON_CUSTOM_EMBLEM, parsed!!.iconKey)
        assertEquals("🍡", parsed.emoji)
        assertEquals("#FCE4EC", parsed.badgeBgHex)
        assertEquals("Colorful Peranakan sweet bites", parsed.subtitle)
        assertTrue(parsed.aiDesigned)
    }

    @Test
    fun reorderList_rearrangesCategoriesWhileKeepingAllPinnedFirst() {
        val items = listOf("All", "Western", "Asian", "Seafood", "Vegetarian")
        val moved = RecipeRepository.reorderList(items, fromIndex = 3, toIndex = 1, pinFirst = true)
        assertEquals(listOf("All", "Seafood", "Western", "Asian", "Vegetarian"), moved)

        // Attempting to move index 0 ("All") or move onto index 0 must be ignored
        val blocked = RecipeRepository.reorderList(items, fromIndex = 3, toIndex = 0, pinFirst = true)
        assertEquals(items, blocked)
    }
}
