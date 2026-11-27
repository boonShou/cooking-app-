package com.example.cookingrecipeui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CookbookPdfParserTest {

    @Test
    fun parsesMultiPageBangkokCookbookDishesWithThailandOrigin() {
        val pages = listOf(
            // Page 0: Book intro establishing Bangkok / Thailand
            """
            Bangkok: Recipes and Stories from the Heart of Thailand
            Traditional Thai street food and home-cooked Bangkok recipes.
            """.trimIndent(),
            // Page 1: Dish photo & English title page with page number (matches page 52 of the book)
            """
            Steamed dumplings with chicken-peanut filling
            52
            """.trimIndent(),
            // Page 2: Recipe start page (matches page 53)
            """
            53
            ปั  นสิบนึ งไส ้ไก่
            PAN SIP NUENG SAI KAI
            This recipe has been in our family for three generations. The
            dumplings are a traditional savory snack.
            Makes 48 bite-size dumplings; serves 4 to 6
            FILLING
            3 large cloves garlic
            3 tablespoons finely chopped cilantro roots or stems
            12 ounces skinless, boneless chicken thighs
            DOUGH
            1½ cups water
            1¼ cups Thai tapioca starch
            """.trimIndent(),
            // Page 3: Recipe continuation (matches page 54)
            """
            54
            ½ cup Thai glutinous rice flour
            SIDES
            ¼ cup fried garlic oil
            To make the filling, in a mortar, grind together the garlic, cilantro roots, and peppercorns to a smooth paste.
            Transfer the paste to a frying pan and stir-fry for 5 minutes.
            """.trimIndent(),
            // Page 4: Next dish photo & title (matches page 57)
            "Fresh spring rolls",
            // Page 5: Next recipe start (matches page 58-59)
            """
            ปอเปี  ยะสด
            PO PIA SOT
            Serves 4
            3 eggs
            1 tablespoon vegetable oil
            12 fresh spring roll skins
            Heat oil in a wok and scramble the eggs lightly. Wrap filling tightly inside spring roll skins.
            """.trimIndent(),
            // Page 6: Recipe with generic "fried rice" / "dumplings" wording without Thai transliteration in title
            """
            Crab fried rice
            Makes 2 servings
            2 cups cooked jasmine rice
            6 ounces lump crabmeat
            2 tablespoons fish sauce
            Heat oil in a wok and stir-fry the rice with crabmeat and fish sauce.
            """.trimIndent()
        )

        val dishes = CookbookPdfParser.parseCookbookPages(pages)

        assertEquals(3, dishes.size)

        val first = dishes[0]
        assertTrue(first.title.contains("Steamed dumplings with chicken-peanut filling"))
        assertFalse(first.title.contains("52"))
        assertFalse(first.title.contains("three generations"))
        assertEquals("Asian", first.category)
        assertEquals("🇹🇭 Thailand", first.country)
        assertEquals(1, first.photoPageIndex)
        assertEquals(2, first.startPageIndex)
        assertEquals(3, first.endPageIndex)
        assertTrue(first.hasVerifiedIngredients)
        assertTrue(first.ingredients.size >= 6)
        assertTrue(first.steps.any { it.contains("grind together", ignoreCase = true) })

        val second = dishes[1]
        assertTrue(second.title.contains("Fresh spring rolls"))
        assertEquals("Asian", second.category)
        assertEquals("🇹🇭 Thailand", second.country)
        assertEquals(4, second.photoPageIndex)
        assertEquals(5, second.startPageIndex)
        assertEquals(5, second.endPageIndex)
        assertTrue(second.hasVerifiedIngredients)
        assertTrue(second.ingredients.size >= 3)

        val third = dishes[2]
        assertTrue(third.title.contains("Crab fried rice"))
        assertEquals("Asian", third.category)
        // Generic "fried rice" inside a Thai cookbook must stay Thailand, not China
        assertEquals("🇹🇭 Thailand", third.country)
        assertTrue(third.hasVerifiedIngredients)
    }

    @Test
    fun skipsStoryEssayPagesAndStoryPhotoCaptions() {
        val storyEssayPage = """
            MORNING AT YAOWARAT MARKET
            Growing up in Bangkok, my grandmother always woke before dawn to walk through the narrow
            alleys of Chinatown. Vendors arranged baskets along the shophouse fronts while boats drifted
            down the nearby canal. The memories of that bustling neighborhood remain vivid decades later.
        """.trimIndent()

        val storyPhotoCaptionPage = """
            Morning street vendors along the canal in Chinatown
            88
        """.trimIndent()

        val dishPhotoCaptionPage = """
            Street-style grilled pork skewers
            89
        """.trimIndent()

        val realRecipePage = """
            90
            MOO PING
            Serves 4
            1 pound pork shoulder, thinly sliced
            2 tablespoons fish sauce
            2 tablespoons palm sugar
            3 cloves garlic, minced
            Marinate the pork with fish sauce, palm sugar, and garlic, then grill skewers until caramelized.
        """.trimIndent()

        assertTrue(CookbookPdfParser.isStoryOrEssayPage(storyEssayPage))
        assertFalse(CookbookPdfParser.isValidDishPhotoPage(storyEssayPage))

        assertTrue(CookbookPdfParser.isStoryOrEssayPage(storyPhotoCaptionPage))
        assertFalse(CookbookPdfParser.isValidDishPhotoPage(storyPhotoCaptionPage))

        assertFalse(CookbookPdfParser.isStoryOrEssayPage(dishPhotoCaptionPage))
        assertTrue(CookbookPdfParser.isValidDishPhotoPage(dishPhotoCaptionPage))

        // Full-bleed blank photo page is eligible (verified visually by ML Kit)
        assertTrue(CookbookPdfParser.isValidDishPhotoPage(""))

        val pages = listOf(
            "Bangkok: Recipes and Stories from the Heart of Thailand\nTraditional Thai home cooking.",
            storyEssayPage,
            storyPhotoCaptionPage,
            dishPhotoCaptionPage,
            realRecipePage
        )

        val dishes = CookbookPdfParser.parseCookbookPages(pages)
        assertEquals(1, dishes.size)
        val dish = dishes.first()
        assertTrue(dish.title.contains("Street-style grilled pork skewers"))
        assertFalse(dish.title.contains("Yaowarat", ignoreCase = true))
        assertEquals(3, dish.photoPageIndex)
        assertEquals(4, dish.startPageIndex)
        assertTrue(dish.hasVerifiedIngredients)
        assertEquals(4, dish.ingredients.size)
    }

    @Test
    fun parsesStandardIngredientsHeadingsCookbook() {
        val pages = listOf(
            """
            Classic Margherita Pizza
            INGREDIENTS
            1 pizza dough ball
            1/2 cup tomato sauce
            150g fresh mozzarella
            INSTRUCTIONS
            1. Spread tomato sauce over rolled dough.
            2. Top with mozzarella and bake for 12 minutes.
            """.trimIndent(),
            """
            534
            INDEX
            Pizza, 1
            Tomato sauce, 1
            """.trimIndent()
        )

        val dishes = CookbookPdfParser.parseCookbookPages(pages)

        assertEquals(1, dishes.size)
        assertEquals("Classic Margherita Pizza", dishes[0].title)
        assertEquals("Pizza", dishes[0].category)
        assertEquals("🇮🇹 Italy", dishes[0].country)
        assertTrue(dishes[0].hasVerifiedIngredients)
        assertEquals(3, dishes[0].ingredients.size)
        assertEquals(2, dishes[0].steps.size)
    }

    @Test
    fun determineCountryRespectsBookDefaultOverGenericDishKeywords() {
        val country = CookbookPdfParser.determineCountry(
            titleLower = "steamed dumplings with peanut filling",
            bodyLower = "makes 24 dumplings with tapioca flour and chicken",
            category = "Asian",
            bookDefaultCountry = "🇹🇭 Thailand"
        )
        assertEquals("🇹🇭 Thailand", country)

        val explicitOverride = CookbookPdfParser.determineCountry(
            titleLower = "japanese miso ramen",
            bodyLower = "simmer broth with miso paste",
            category = "Asian",
            bookDefaultCountry = "🇹🇭 Thailand"
        )
        assertEquals("🇯🇵 Japan", explicitOverride)
    }

    @Test
    fun recoversTitleForTwoPageRecipeIntroAndDoesNotSplitIngredientContinuation() {
        val pages = listOf(
            "Bangkok: Recipes and Stories from the Heart of Thailand\nTraditional Thai home cooking.",
            // Page 1: Dish photo caption page (like P57)
            "Fresh spring rolls",
            // Page 2: Recipe page with ingredients starting here (like P58)
            """
            ปอเปี  ยะสด
            PO PIA SOT
            Makes 12 spring rolls; serves 6
            8 ounces bean sprouts
            6 ounces extra-firm tofu
            1 tablespoon Thai thin soy sauce
            """.trimIndent(),
            // Page 3: Ingredient continuation page with wrapped line + SAUCE subheader (like P59)
            """
            3 eggs
            1 tablespoon vegetable oil
            6 ounces Chinese headcheese, cut lengthwise into strips ¼ inch
            wide and thick and 4 inches long
            SAUCE
            2 tablespoons tamarind paste
            1 tablespoon palm sugar
            Beat eggs and cook in a thin layer in a frying pan.
            """.trimIndent(),
            // Page 4: Photo caption page 2 pages before Makes... (like P96)
            "Beef satay with sweet-and-sour dipping sauce",
            // Page 5: Intro-only recipe page with Thai transliteration (like P97)
            """
            สะเต๊ะเนื อ
            SATE NUEA
            Ma-ngum-ma-nga-ra is one of a few loanwords that entered the Thai lexicon centuries ago.
            This satay recipe has been perfected over many years of testing at home in Bangkok.
            """.trimIndent(),
            // Page 6: Continuation of intro + Makes... + ingredients (like P98)
            """
            to ma-ngum-ma-nga-ra my way through replicating this renowned satay.
            Makes 16 skewers; serves 4
            1 pound beef sirloin, sliced thin
            1/2 cup coconut milk
            2 tablespoons curry powder
            1 tablespoon fish sauce
            Thread marinated beef onto soaked skewers and grill over charcoal.
            """.trimIndent(),
            // Page 7: Two-line wrapped English title (like P190)
            """
            Fire-roasted river prawns with tamarind sauce and
            blanched neem
            กุ ้งเผา - สะเดาลวก
            KUNG PHAO
            Serves 4
            4 large river prawns
            3 tablespoons tamarind paste
            2 tablespoons fish sauce
            Grill prawns until charred and serve with sweet tamarind sauce.
            """.trimIndent()
        )

        val dishes = CookbookPdfParser.parseCookbookPages(pages)

        // Must be exactly 3 dishes — Page 3 continuation MUST NOT become "Cookbook Dish (Page 4)"
        assertEquals(3, dishes.size)
        assertTrue(dishes.none { it.title.startsWith("Cookbook Dish") })

        val springRolls = dishes[0]
        assertTrue(springRolls.title.contains("Fresh spring rolls"))
        assertEquals(3, springRolls.endPageIndex)
        assertTrue(springRolls.ingredients.size >= 6)

        val beefSatay = dishes[1]
        assertEquals("Beef satay with sweet-and-sour dipping sauce (Sate Nuea)", beefSatay.title)
        assertEquals(4, beefSatay.photoPageIndex)
        assertEquals(5, beefSatay.startPageIndex)
        assertEquals(6, beefSatay.endPageIndex)
        assertEquals(4, beefSatay.ingredients.size)

        val prawns = dishes[2]
        assertTrue(prawns.title.startsWith("Fire-roasted river prawns with tamarind sauce and blanched neem"))
    }
}
