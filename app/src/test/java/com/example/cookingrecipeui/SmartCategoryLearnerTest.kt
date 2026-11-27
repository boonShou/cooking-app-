package com.example.cookingrecipeui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartCategoryLearnerTest {

    @Test
    fun savoryDishesWithPiecesStartTartAndFishCakesAreNeverDessert() {
        // Previously, "pieces" matched "pie", "start" matched "tart", and "cakes" matched "cake"
        val chaOmCakes = SmartCategoryClassifier.classify(
            title = "Cha-om Cakes with Shrimp Paste Relish",
            ingredients = listOf(
                "4 eggs",
                "1 cup cha-om leaves",
                "1 tablespoon fish sauce",
                "2 tablespoons vegetable oil",
                "Cut into 8 pieces before serving"
            ),
            steps = listOf("Start by beating the eggs with fish sauce and fry until golden, then serve with spicy-sweet-tart relish.")
        )
        assertEquals("Asian", chaOmCakes.category)

        val fishCakes = SmartCategoryClassifier.classify(
            title = "Thai Fish Cakes (Thot Man Pla)",
            ingredients = listOf(
                "1 pound white fish fillet, cut into pieces",
                "2 tablespoons red curry paste",
                "1 tablespoon fish sauce",
                "1/4 cup long beans, thinly sliced"
            )
        )
        assertEquals("Asian", fishCakes.category)

        val savoryPie = SmartCategoryClassifier.classify(
            title = "Classic Shepherd's Pie",
            ingredients = listOf(
                "1 pound ground beef",
                "2 cloves garlic, minced",
                "2 pounds potatoes",
                "1 tablespoon worcestershire sauce",
                "1 teaspoon rosemary"
            )
        )
        assertEquals("Western", savoryPie.category)
    }

    @Test
    fun realDessertsAndBeveragesAreAccuratelyClassified() {
        val mangoStickyRice = SmartCategoryClassifier.classify(
            title = "Mango Sticky Rice (Khao Niao Mamuang)",
            ingredients = listOf(
                "1 cup glutinous rice",
                "1 cup coconut cream",
                "3 tablespoons sugar",
                "2 ripe mangoes",
                "1/4 teaspoon salt"
            )
        )
        assertEquals("Dessert", mangoStickyRice.category)

        val chocolateCake = SmartCategoryClassifier.classify(
            title = "Dark Chocolate Lava Cake",
            ingredients = listOf(
                "200g dark chocolate",
                "100g unsalted butter",
                "100g granulated sugar",
                "1 tsp vanilla extract",
                "60g cake flour"
            )
        )
        assertEquals("Dessert", chocolateCake.category)

        val thaiIcedTea = SmartCategoryClassifier.classify(
            title = "Thai Iced Tea (Cha Yen)",
            ingredients = listOf(
                "4 tablespoons Thai tea leaves",
                "2 cups boiling water",
                "3 tablespoons condensed milk",
                "2 tablespoons evaporated milk",
                "1 cup ice cubes"
            )
        )
        assertEquals("Coffee", thaiIcedTea.category)

        val papayaSalad = SmartCategoryClassifier.classify(
            title = "Green Papaya Salad (Som Tam)",
            ingredients = listOf(
                "2 cups shredded green papaya",
                "5 cherry tomatoes",
                "2 cloves garlic",
                "2 tablespoons fish sauce",
                "2 tablespoons lime juice"
            )
        )
        assertEquals("Healthy", papayaSalad.category)
    }

    @Test
    fun photoLabelsValidateAndDisambiguateGenericDishTitles() {
        val pizzaPred = SmartCategoryClassifier.classify(
            title = "House Special Baked Round",
            ingredients = listOf("250g dough", "100g tomato sauce", "150g cheese"),
            photoLabels = listOf("Pizza" to 0.92f, "Food" to 0.95f)
        )
        assertEquals("Pizza", pizzaPred.category)
        assertTrue(pizzaPred.usedPhotoValidation)

        val burgerPred = SmartCategoryClassifier.classify(
            title = "Chef's Smash Special",
            ingredients = listOf("200g ground beef", "2 slices cheddar", "1 pickle"),
            photoLabels = listOf("Hamburger" to 0.89f, "Fast food" to 0.85f)
        )
        assertEquals("Burger", burgerPred.category)
        assertTrue(burgerPred.usedPhotoValidation)

        // Photo showing "tea" in a savory steamed dish must NOT override strong savory ingredients
        val steamedFish = SmartCategoryClassifier.classify(
            title = "Steamed Sea Bass with Lime and Garlic",
            ingredients = listOf(
                "1 whole sea bass fish",
                "4 cloves garlic",
                "2 tablespoons fish sauce",
                "3 bird's eye chilies"
            ),
            photoLabels = listOf("Seafood" to 0.88f, "Dish" to 0.94f)
        )
        assertEquals("Asian", steamedFish.category)
        assertNotEquals("Coffee", steamedFish.category)
    }

    @Test
    fun selfLearnedWeightsAdaptCategoryFromIngredientsAndPhotoLabels() {
        val ambiguousTitle = "Grandma's Morning Crisp"
        val ambiguousIngredients = listOf(
            "2 cups toasted buckwheat",
            "1 cup organic kefir",
            "1 tablespoon hemp hearts"
        )
        val photoLabels = listOf("Breakfast" to 0.42f, "Bowl" to 0.85f, "Granola" to 0.65f)

        // Simulate learned weights from a user teaching the AI that these ingredients + photo belong to Healthy
        val features = SmartCategoryClassifier.extractFeatureTokens(
            ambiguousTitle,
            ambiguousIngredients,
            photoLabels
        )
        val learnedWeights = mapOf(
            "Healthy" to features.associateWith { 2.2f },
            "Breakfast" to features.associateWith { -1.5f }
        )

        val adaptedPrediction = SmartCategoryClassifier.classify(
            title = "Crisp Buckwheat Bowl",
            ingredients = listOf("1 cup toasted buckwheat", "1/2 cup organic kefir", "1 tbsp hemp hearts"),
            photoLabels = listOf("Granola" to 0.68f),
            learnedWeights = learnedWeights
        )

        assertEquals("Healthy", adaptedPrediction.category)
        assertTrue(adaptedPrediction.usedLearnedMemory)
    }
}
