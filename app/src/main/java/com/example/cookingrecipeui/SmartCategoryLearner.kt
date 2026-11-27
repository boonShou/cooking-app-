package com.example.cookingrecipeui

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.exp

data class CategoryPrediction(
    val category: String,
    val confidence: Float,
    val usedPhotoValidation: Boolean,
    val usedLearnedMemory: Boolean,
    val reason: String
)

/**
 * Pure-Kotlin multi-signal dish category validator & classifier.
 * Combines:
 *  1. Recipe title whole-word signals
 *  2. Parsed ingredients-to-prepare (with savory vs. sweet cross-validation veto)
 *  3. Offline ML Kit food photo visual labels + confidences
 *  4. Self-learned on-device weights from previous high-confidence imports & user corrections
 */
object SmartCategoryClassifier {

    val supportedCategories = listOf(
        "Western", "Dessert", "Pizza", "Burger", "Coffee", "Asian", "Healthy", "Breakfast"
    )

    private val phraseRegexCache = ConcurrentHashMap<String, Regex>()

    private val genericVisualLabels = setOf(
        "food", "dish", "cuisine", "ingredient", "meal", "recipe",
        "tableware", "plate", "bowl", "serveware", "kitchenware",
        "natural foods", "produce", "plant", "fast food", "finger food",
        "comfort food", "superfood", "whole food", "snack", "cookware",
        "cutlery", "spoon", "fork", "platter"
    )

    // Compounds containing "cake" / "pie" / "pancake" that are actually SAVORY dishes, not desserts
    private val savoryCompoundOverrides = listOf(
        "fish cake", "fish cakes", "shrimp cake", "shrimp cakes", "prawn cake", "prawn cakes",
        "crab cake", "crab cakes", "cha-om cake", "cha-om cakes", "rice cake", "rice cakes",
        "turnip cake", "radish cake", "taro cake", "scallion pancake", "savory pancake",
        "stuffed pancake", "stuffed pancakes", "curry puff", "curry puffs",
        "shepherd's pie", "cottage pie", "meat pie", "pot pie", "chicken pie", "beef pie",
        "pork pie", "steak pie", "fish pie", "quiche"
    )

    // Savory protein / seasoning ingredients that veto Dessert and Coffee categories
    private val strongSavoryIngredients = listOf(
        "fish sauce", "nam pla", "shrimp paste", "oyster sauce", "soy sauce", "curry paste",
        "pork", "chicken", "beef", "duck", "lamb", "veal", "venison",
        "shrimp", "prawn", "prawns", "crab", "crabmeat", "squid", "octopus", "mackerel",
        "fish", "salmon", "tuna", "anchovy", "anchovies", "oyster", "mussel", "mussels", "clam",
        "sausage", "bacon", "ham", "lard", "headcheese", "meatball", "meatballs", "ribs",
        "garlic", "shallot", "shallots", "onion", "onions", "scallion", "scallions",
        "galangal", "lemongrass", "kaffir lime", "cilantro", "coriander", "chile", "chiles",
        "chili", "chilies", "jalapeno", "serrano", "habanero", "peppercorn", "peppercorns",
        "black pepper", "white pepper", "chicken stock", "beef stock", "pork stock",
        "broth", "bouillon", "tofu", "mushroom", "mushrooms", "bean sprouts", "cabbage",
        "broccoli", "asparagus", "celery", "scallop", "scallops", "beef sirloin", "ground meat"
    )

    private val sweetDessertIngredients = listOf(
        "vanilla", "vanilla extract", "chocolate", "cocoa", "cocoa powder", "dark chocolate",
        "whipping cream", "heavy cream", "condensed milk", "evaporated milk",
        "custard", "ice cream", "gelato", "sorbet", "syrup", "caramel", "jam", "jelly",
        "strawberry", "strawberries", "blueberry", "blueberries", "raspberry", "raspberries",
        "berries", "mango", "durian", "banana", "pandan", "coconut cream", "powdered sugar",
        "confectioners' sugar", "icing sugar", "brown sugar", "granulated sugar", "palm sugar",
        "baking powder", "baking soda", "yeast", "shortening", "unsalted butter", "cake flour",
        "all-purpose flour", "almond flour", "marshmallow", "honey", "maple syrup", "cream cheese",
        "tapioca pearls", "sago", "sweetened", "rose water", "jasmine water", "sugar"
    )

    // Title keyword rules per category: (phrase -> score)
    private val titleRules: Map<String, List<Pair<String, Float>>> = mapOf(
        "Pizza" to listOf(
            "pizza" to 8.0f, "flatbread" to 6.0f, "calzone" to 6.5f, "focaccia" to 4.5f,
            "margherita" to 6.5f, "pepperoni" to 5.5f
        ),
        "Burger" to listOf(
            "burger" to 8.0f, "hamburger" to 8.0f, "cheeseburger" to 8.0f, "slider" to 6.0f,
            "sliders" to 6.0f, "patty" to 5.0f, "patties" to 5.0f, "sandwich" to 4.5f,
            "panini" to 4.5f, "hot dog" to 5.0f, "banh mi" to 5.0f
        ),
        "Coffee" to listOf(
            "coffee" to 8.0f, "espresso" to 8.0f, "latte" to 8.0f, "cappuccino" to 8.0f,
            "macchiato" to 8.0f, "americano" to 7.5f, "mocha" to 7.5f, "frappe" to 7.0f,
            "thai iced tea" to 8.0f, "iced tea" to 7.5f, "milk tea" to 7.5f, "bubble tea" to 7.5f,
            "chai" to 6.5f, "matcha" to 6.0f, "tea" to 6.0f, "lemonade" to 6.5f,
            "limeade" to 6.5f, "juice" to 6.0f, "drink" to 6.0f, "beverage" to 6.0f,
            "cooler" to 5.5f, "cocktail" to 6.0f, "flower-scented water" to 6.5f,
            "cha yen" to 7.5f, "oliang" to 7.5f
        ),
        "Dessert" to listOf(
            "dessert" to 8.0f, "cake" to 6.5f, "cakes" to 6.0f, "cupcake" to 7.5f,
            "cookie" to 7.5f, "cookies" to 7.5f, "brownie" to 7.5f, "brownies" to 7.5f,
            "pudding" to 7.5f, "custard" to 7.5f, "ice cream" to 8.0f, "gelato" to 8.0f,
            "sorbet" to 7.5f, "pie" to 6.5f, "tart" to 6.5f, "tarts" to 6.5f,
            "cheesecake" to 8.0f, "tiramisu" to 8.0f, "mousse" to 7.5f, "macaron" to 7.5f,
            "pastry" to 6.5f, "pastries" to 6.5f, "donut" to 7.5f, "doughnut" to 7.5f,
            "churro" to 7.0f, "churros" to 7.0f, "flan" to 7.5f, "creme brulee" to 8.0f,
            "mango sticky rice" to 8.0f, "sticky rice with mango" to 8.0f, "sweet sticky rice" to 7.5f,
            "khanom" to 7.0f, "sangkhaya" to 7.5f, "kluai buat chi" to 7.5f, "banana in coconut milk" to 7.5f,
            "fudge" to 7.5f, "truffle" to 5.0f, "smoothie bowl" to 6.5f, "sweet" to 3.0f,
            "candied" to 6.0f, "caramelized banana" to 7.0f, "coconut jelly" to 7.5f
        ),
        "Asian" to listOf(
            "curry" to 7.0f, "curries" to 7.0f, "noodle" to 6.5f, "noodles" to 6.5f,
            "ramen" to 7.5f, "udon" to 7.5f, "soba" to 7.0f, "pho" to 7.5f, "laksa" to 7.5f,
            "pad thai" to 8.0f, "tom yum" to 7.5f, "tom yam" to 7.5f, "tom kha" to 7.5f,
            "massaman" to 7.5f, "green curry" to 7.5f, "red curry" to 7.5f, "panang" to 7.5f,
            "sushi" to 7.5f, "sashimi" to 7.5f, "dumpling" to 7.0f, "dumplings" to 7.0f,
            "gyoza" to 7.5f, "wonton" to 7.0f, "dim sum" to 7.5f, "bao" to 7.0f,
            "spring roll" to 7.0f, "spring rolls" to 7.0f, "satay" to 7.5f, "skewers" to 5.0f,
            "stir-fry" to 7.0f, "stir fry" to 7.0f, "fried rice" to 7.0f, "sticky rice" to 5.5f,
            "glutinous rice" to 6.0f, "rice crackers" to 6.5f, "rice porridge" to 6.0f,
            "congee" to 6.5f, "teriyaki" to 7.0f, "bibimbap" to 7.5f, "kimchi" to 7.0f,
            "bulgogi" to 7.5f, "rendang" to 7.5f, "nasi lemak" to 7.5f, "char kway teow" to 7.5f,
            "biryani" to 7.0f, "tikka" to 7.0f, "masala" to 7.0f, "tandoori" to 7.0f,
            "samosa" to 7.0f, "relish" to 5.5f, "chile jam" to 6.0f, "nam prik" to 7.0f,
            "nam phrik" to 7.0f, "kaeng" to 7.0f, "khao" to 6.5f, "phat" to 6.5f,
            "mu ping" to 7.5f, "larb" to 7.0f, "laab" to 7.0f, "som tam" to 6.0f,
            "braised" to 4.0f, "wok" to 6.0f, "pork cracklings" to 6.0f, "tofu" to 5.0f,
            "tempura" to 7.0f, "yakitori" to 7.5f, "curry puffs" to 7.0f, "curry puff" to 7.0f,
            "cha-om" to 7.0f, "mataba" to 7.0f, "po pia" to 7.0f, "pan sip" to 7.0f,
            "kuai tiao" to 7.0f, "hot and sour" to 7.0f, "thai" to 5.0f, "chinese" to 5.0f,
            "japanese" to 5.0f, "korean" to 5.0f, "vietnamese" to 5.0f, "malaysian" to 5.0f
        ),
        "Healthy" to listOf(
            "salad" to 8.5f, "salads" to 8.5f, "smoothie" to 6.5f, "vegan" to 5.5f,
            "detox" to 6.5f, "kale" to 6.0f, "quinoa" to 6.5f, "avocado bowl" to 7.0f,
            "power bowl" to 7.0f, "buddha bowl" to 7.0f, "poke bowl" to 6.5f,
            "green bowl" to 7.0f, "healthy" to 6.0f, "low-carb" to 6.0f, "organic" to 4.5f,
            "pomelo salad" to 8.5f, "papaya salad" to 8.5f, "bean salad" to 8.5f
        ),
        "Breakfast" to listOf(
            "breakfast" to 8.0f, "brunch" to 7.5f, "pancake" to 7.5f, "pancakes" to 7.5f,
            "waffle" to 8.0f, "waffles" to 8.0f, "omelet" to 7.5f, "omelette" to 7.5f,
            "french toast" to 8.0f, "scrambled eggs" to 7.5f, "poached eggs" to 7.5f,
            "eggs benedict" to 8.0f, "frittata" to 7.0f, "oatmeal" to 7.5f, "granola" to 7.0f,
            "avocado toast" to 7.5f, "hash browns" to 7.0f, "croissant" to 6.5f, "crepe" to 6.5f,
            "crepes" to 6.5f, "bagel" to 6.5f, "muffin" to 6.0f, "shakshuka" to 7.0f
        ),
        "Western" to listOf(
            "pasta" to 7.0f, "spaghetti" to 7.5f, "penne" to 7.5f, "fettuccine" to 7.5f,
            "lasagna" to 7.5f, "risotto" to 7.5f, "gnocchi" to 7.5f, "ravioli" to 7.5f,
            "carbonara" to 7.5f, "bolognese" to 7.5f, "steak" to 7.0f, "ribeye" to 7.5f,
            "sirloin" to 6.0f, "salmon" to 5.5f, "roast chicken" to 6.5f, "roast beef" to 7.0f,
            "mashed potatoes" to 6.5f, "shepherd's pie" to 7.5f, "cottage pie" to 7.5f,
            "fish and chips" to 7.5f, "ratatouille" to 7.0f, "paella" to 7.0f, "goulash" to 7.0f,
            "mac and cheese" to 7.5f, "gratin" to 7.0f, "casserole" to 6.5f, "pot roast" to 7.0f,
            "schnitzel" to 7.0f, "taco" to 6.0f, "tacos" to 6.0f, "burrito" to 6.0f,
            "quesadilla" to 6.0f, "enchilada" to 6.0f, "chili con carne" to 6.5f
        )
    )

    // Ingredient signals (scored per matching ingredient line, capped to avoid runaway counts)
    private val ingredientRules: Map<String, List<Pair<String, Float>>> = mapOf(
        "Pizza" to listOf(
            "pizza dough" to 5.0f, "pizza crust" to 5.0f, "pizza sauce" to 4.5f,
            "mozzarella" to 2.8f, "pepperoni" to 3.5f, "marinara" to 2.5f, "san marzano" to 2.5f
        ),
        "Burger" to listOf(
            "burger bun" to 5.0f, "burger buns" to 5.0f, "brioche bun" to 4.5f, "brioche buns" to 4.5f,
            "beef patty" to 5.0f, "burger patty" to 5.0f, "burger relish" to 4.0f,
            "burger sauce" to 4.0f, "ground beef" to 1.8f, "cheddar" to 1.5f
        ),
        "Coffee" to listOf(
            "coffee beans" to 5.0f, "ground coffee" to 5.0f, "espresso" to 5.0f,
            "coffee" to 4.0f, "thai tea" to 5.0f, "black tea" to 4.5f, "tea leaves" to 4.5f,
            "tea bags" to 4.5f, "green tea" to 4.0f, "matcha" to 4.0f, "chai" to 4.0f,
            "oat milk" to 2.5f, "steamed milk" to 3.5f, "vanilla syrup" to 3.0f,
            "caramel drizzle" to 2.5f, "ice cubes" to 2.0f, "jasmine flowers" to 3.5f
        ),
        "Dessert" to listOf(
            "vanilla extract" to 3.5f, "vanilla bean" to 3.5f, "chocolate" to 3.5f,
            "cocoa powder" to 3.5f, "powdered sugar" to 3.0f, "icing sugar" to 3.0f,
            "whipping cream" to 3.0f, "condensed milk" to 2.2f, "ice cream" to 4.5f,
            "strawberries" to 2.5f, "blueberries" to 2.5f, "berries" to 2.5f, "raspberries" to 2.5f,
            "baking powder" to 2.5f, "cake flour" to 3.5f, "cream cheese" to 2.5f,
            "custard" to 4.0f, "caramel" to 3.0f, "tapioca pearls" to 3.5f, "mango" to 2.5f,
            "pandan" to 2.0f, "coconut cream" to 1.8f, "granulated sugar" to 1.2f
        ),
        "Asian" to listOf(
            "fish sauce" to 3.5f, "nam pla" to 3.5f, "soy sauce" to 3.0f, "oyster sauce" to 3.0f,
            "shrimp paste" to 3.5f, "curry paste" to 3.5f, "tamarind" to 3.0f,
            "galangal" to 3.5f, "lemongrass" to 3.5f, "kaffir lime" to 3.5f,
            "thai basil" to 3.0f, "holy basil" to 3.0f, "palm sugar" to 2.2f,
            "jasmine rice" to 2.8f, "glutinous rice" to 2.8f, "rice noodles" to 3.5f,
            "rice noodle" to 3.5f, "rice flour" to 2.5f, "tapioca starch" to 2.5f,
            "sesame oil" to 2.8f, "spring roll skins" to 3.5f, "spring roll wrappers" to 3.5f,
            "wonton wrappers" to 3.5f, "miso" to 3.5f, "dashi" to 3.5f, "mirin" to 3.5f,
            "sake" to 2.5f, "gochujang" to 3.5f, "kimchi" to 3.5f, "teriyaki" to 3.5f,
            "bird's eye" to 3.0f, "cilantro roots" to 3.5f, "star anise" to 2.5f,
            "five-spice" to 3.0f, "bok choy" to 3.0f, "bean sprouts" to 2.5f,
            "tofu" to 2.2f, "coconut milk" to 1.5f, "chile jam" to 3.0f, "dried shrimp" to 3.5f,
            "sambal" to 3.5f, "garam masala" to 3.5f, "turmeric" to 2.0f, "ginger" to 2.0f,
            "coriander seeds" to 2.2f, "cumin" to 1.5f, "banana leaf" to 2.5f, "bamboo skewers" to 2.5f
        ),
        "Healthy" to listOf(
            "salad greens" to 4.5f, "mixed greens" to 4.5f, "baby spinach" to 3.5f,
            "kale" to 3.5f, "arugula" to 3.5f, "quinoa" to 4.0f, "avocado" to 3.0f,
            "vinaigrette" to 4.0f, "chia seeds" to 3.0f, "flaxseed" to 3.0f,
            "greek yogurt" to 2.5f, "cherry tomatoes" to 2.5f, "feta" to 2.5f,
            "pumpkin seeds" to 2.5f, "cucumber" to 1.8f, "lettuce" to 1.8f,
            "pomelo" to 2.5f, "green papaya" to 2.5f, "winged beans" to 2.5f,
            "olive oil" to 1.2f, "lemon juice" to 1.2f
        ),
        "Breakfast" to listOf(
            "pancake batter" to 5.0f, "buttermilk" to 3.5f, "maple syrup" to 4.5f,
            "rolled oats" to 4.5f, "oats" to 4.0f, "oatmeal" to 4.5f, "granola" to 4.0f,
            "sourdough" to 2.5f, "english muffin" to 4.5f, "bagel" to 4.0f,
            "hash browns" to 4.5f, "breakfast sausage" to 4.5f, "bacon" to 2.5f,
            "eggs" to 1.4f, "egg" to 1.2f, "toast" to 3.0f, "butter" to 1.0f
        ),
        "Western" to listOf(
            "pasta" to 4.0f, "spaghetti" to 4.5f, "penne" to 4.5f, "fettuccine" to 4.5f,
            "macaroni" to 4.0f, "parmesan" to 3.5f, "parmigiano" to 3.5f, "ricotta" to 3.0f,
            "pesto" to 3.5f, "crushed tomatoes" to 2.5f, "tomato sauce" to 2.5f,
            "rosemary" to 3.0f, "thyme" to 2.5f, "oregano" to 2.2f, "sage" to 2.5f,
            "heavy cream" to 2.2f, "white wine" to 2.8f, "red wine" to 2.8f,
            "worcestershire" to 3.0f, "dijon mustard" to 3.0f, "garlic butter" to 3.5f,
            "salmon fillet" to 3.5f, "salmon fillets" to 3.5f, "beef steak" to 4.0f,
            "sirloin steak" to 4.0f, "olive oil" to 1.8f, "cheddar" to 2.0f, "potatoes" to 1.8f
        )
    )

    // ML Kit visual label rules: (label substring -> (category, weight))
    private val visualLabelRules: Map<String, List<Pair<String, Float>>> = mapOf(
        "Pizza" to listOf("pizza" to 6.5f, "flatbread" to 4.5f),
        "Burger" to listOf(
            "burger" to 6.5f, "hamburger" to 6.5f, "cheeseburger" to 6.5f,
            "sandwich" to 4.0f, "hot dog" to 4.5f, "patty" to 4.0f
        ),
        "Coffee" to listOf(
            "coffee" to 6.0f, "espresso" to 6.5f, "latte" to 6.5f, "cappuccino" to 6.5f,
            "tea" to 5.5f, "iced tea" to 6.0f, "drink" to 4.0f, "beverage" to 4.0f,
            "juice" to 4.5f, "cocktail" to 4.5f, "cup" to 2.2f, "mug" to 2.5f
        ),
        "Dessert" to listOf(
            "dessert" to 6.0f, "cake" to 5.5f, "ice cream" to 6.5f, "pastry" to 4.5f,
            "pie" to 5.0f, "cupcake" to 6.0f, "cookie" to 5.5f, "brownie" to 6.0f,
            "baked goods" to 3.5f, "confectionery" to 5.5f, "pudding" to 5.5f,
            "tart" to 5.0f, "chocolate" to 5.0f, "donut" to 5.5f, "sweetness" to 4.5f
        ),
        "Asian" to listOf(
            "noodle" to 5.5f, "ramen" to 6.0f, "sushi" to 6.0f, "curry" to 5.5f,
            "rice" to 4.2f, "dumpling" to 5.5f, "dim sum" to 5.5f, "wonton" to 5.5f,
            "spring roll" to 5.5f, "wok" to 5.0f, "chopsticks" to 5.0f,
            "asian" to 5.5f, "thai" to 5.5f, "chinese" to 5.5f, "japanese" to 5.5f,
            "soup" to 3.0f, "stew" to 3.0f, "broth" to 3.5f, "skewer" to 3.5f, "seafood" to 2.2f
        ),
        "Healthy" to listOf(
            "salad" to 6.0f, "leaf vegetable" to 4.0f, "vegetable" to 2.8f,
            "smoothie" to 5.0f, "fruit" to 2.5f, "vegetarian" to 3.5f, "vegan" to 4.0f
        ),
        "Breakfast" to listOf(
            "breakfast" to 6.0f, "pancake" to 6.0f, "waffle" to 6.0f, "omelet" to 5.5f,
            "egg" to 3.0f, "toast" to 4.0f, "cereal" to 5.0f, "croissant" to 4.5f, "bacon" to 3.5f
        ),
        "Western" to listOf(
            "pasta" to 5.5f, "spaghetti" to 6.0f, "lasagna" to 6.0f, "risotto" to 5.5f,
            "steak" to 5.5f, "roast" to 3.5f, "barbecue" to 3.5f, "cheese" to 2.5f,
            "bread" to 2.2f, "meat" to 2.0f, "salmon" to 3.5f
        )
    )

    private val featureStopWords = setOf(
        "the", "and", "with", "for", "from", "into", "over", "under", "about", "plus",
        "more", "optional", "taste", "fresh", "large", "small", "medium", "whole",
        "thinly", "finely", "coarsely", "chopped", "sliced", "diced", "minced", "ground",
        "grated", "peeled", "seeded", "trimmed", "cut", "inch", "inches", "wide", "thick",
        "long", "cup", "cups", "tbsp", "tsp", "tablespoon", "tablespoons", "teaspoon",
        "teaspoons", "ounce", "ounces", "pound", "pounds", "gram", "grams", "liter",
        "clove", "cloves", "slice", "slices", "piece", "pieces", "bunch", "sprig", "sprigs",
        "can", "cans", "pinch", "drop", "drops", "stick", "sticks", "sheet", "sheets",
        "page", "this", "that", "your", "homemade", "store", "bought", "warm", "cold",
        "room", "temperature", "water", "salt", "oil", "vegetable", "serving", "serves",
        "makes", "dish", "recipe", "style", "classic", "traditional", "best", "easy"
    )

    fun classify(
        title: String,
        ingredients: List<String>,
        photoLabels: List<Pair<String, Float>> = emptyList(),
        steps: List<String> = emptyList(),
        learnedWeights: Map<String, Map<String, Float>> = emptyMap()
    ): CategoryPrediction {
        val scores = supportedCategories.associateWith { 0f }.toMutableMap()
        val titleLower = title.lowercase(Locale.ROOT)
        val ingredientsLower = ingredients.map { it.lowercase(Locale.ROOT) }
        val joinedIngredients = ingredientsLower.joinToString(" \n ")

        val hasSavoryCompoundInTitle = savoryCompoundOverrides.any { containsWholePhrase(titleLower, it) }

        // Count savory vs sweet ingredients from the actual ingredient list
        val matchedSavoryIngredients = strongSavoryIngredients.count { kw ->
            ingredientsLower.any { ing -> containsWholePhrase(ing, kw) }
        }
        val matchedSweetIngredients = sweetDessertIngredients.count { kw ->
            ingredientsLower.any { ing -> containsWholePhrase(ing, kw) }
        }
        val isClearlySavory = matchedSavoryIngredients >= 2 ||
            hasSavoryCompoundInTitle ||
            listOf("fish sauce", "shrimp paste", "oyster sauce", "pork", "chicken", "beef", "shrimp", "prawn", "crab", "fish", "garlic")
                .any { kw -> ingredientsLower.any { ing -> containsWholePhrase(ing, kw) } }

        // 1. Title signals (whole-word matching)
        var titleMatchedAny = false
        for ((cat, rules) in titleRules) {
            var catTitleScore = 0f
            for ((phrase, weight) in rules) {
                if (cat == "Dessert" && hasSavoryCompoundInTitle && phrase in setOf("cake", "cakes", "pie", "tart", "pastry", "sweet")) {
                    continue
                }
                if (cat == "Breakfast" && hasSavoryCompoundInTitle && phrase in setOf("pancake", "pancakes")) {
                    continue
                }
                if (containsWholePhrase(titleLower, phrase)) {
                    catTitleScore = maxOf(catTitleScore, weight)
                    titleMatchedAny = true
                }
            }
            scores[cat] = scores.getValue(cat) + catTitleScore
        }

        // 2. Ingredients-to-prepare signals (ground truth of what the dish is made of)
        var ingredientMatchedAny = false
        for ((cat, rules) in ingredientRules) {
            var catIngScore = 0f
            for ((phrase, weight) in rules) {
                if (containsWholePhrase(joinedIngredients, phrase)) {
                    catIngScore += weight
                    ingredientMatchedAny = true
                }
            }
            scores[cat] = scores.getValue(cat) + catIngScore.coerceAtMost(12f)
        }

        // 3. Offline ML Kit food photo visual labels
        var usedPhotoValidation = false
        val validPhotoLabels = photoLabels.filter { it.second >= 0.35f }
        if (validPhotoLabels.isNotEmpty()) {
            for ((cat, rules) in visualLabelRules) {
                var catVisScore = 0f
                for ((rawLabel, conf) in validPhotoLabels) {
                    val labelLower = rawLabel.lowercase(Locale.ROOT)
                    for ((kw, weight) in rules) {
                        if (containsWholePhrase(labelLower, kw)) {
                            catVisScore += weight * conf
                            usedPhotoValidation = true
                        }
                    }
                }
                scores[cat] = scores.getValue(cat) + catVisScore.coerceAtMost(9f)
            }
        }

        // 4. Cross-validation constraints (Ingredients validate Title & Photo!)
        if (isClearlySavory) {
            // Real meat/seafood/garlic/fish-sauce dishes CANNOT be Dessert or Coffee
            scores["Dessert"] = scores.getValue("Dessert") - 14f
            scores["Coffee"] = scores.getValue("Coffee") - 12f
        } else if (matchedSweetIngredients >= 2 && matchedSavoryIngredients == 0) {
            // Pure sweet ingredient profile without savory meats/sauces -> boost Dessert (or Coffee if beverage)
            if (scores.getValue("Coffee") < 5f) {
                scores["Dessert"] = scores.getValue("Dessert") + 4.5f
            }
        }

        // If title explicitly says "salad" + fresh produce/greens and no heavy curry/noodle soup title, validate Healthy
        if (containsWholePhrase(titleLower, "salad") &&
            !containsWholePhrase(titleLower, "noodle") &&
            !containsWholePhrase(titleLower, "curry")
        ) {
            scores["Healthy"] = scores.getValue("Healthy") + 4.0f
        }

        // Light fallback to steps ONLY if neither title, ingredients, nor photo gave a strong signal
        if (!titleMatchedAny && !ingredientMatchedAny && !usedPhotoValidation && steps.isNotEmpty()) {
            val stepsLower = steps.joinToString(" ").lowercase(Locale.ROOT)
            for ((cat, rules) in titleRules) {
                for ((phrase, weight) in rules) {
                    if (cat == "Dessert" && (isClearlySavory || phrase in setOf("pie", "tart", "cake", "sweet"))) continue
                    if (containsWholePhrase(stepsLower, phrase)) {
                        scores[cat] = scores.getValue(cat) + (weight * 0.35f)
                    }
                }
            }
        }

        // 5. Self-Learned Memory Weights (from previous imports & user corrections)
        var usedLearnedMemory = false
        if (learnedWeights.isNotEmpty()) {
            val features = extractFeatureTokens(title, ingredients, validPhotoLabels)
            if (features.isNotEmpty()) {
                for (cat in supportedCategories) {
                    val catMap = learnedWeights[cat] ?: continue
                    var learnedDelta = 0f
                    for (feat in features) {
                        val w = catMap[feat] ?: 0f
                        if (w != 0f) {
                            learnedDelta += w
                            usedLearnedMemory = true
                        }
                    }
                    // Keep learned influence strong enough to honor user corrections while bounded
                    scores[cat] = scores.getValue(cat) + learnedDelta.coerceIn(-10f, 14f)
                }
            }
        }

        // Pick top-scoring category; default to Western if every score is <= 0
        val sorted = scores.entries.sortedByDescending { it.value }
        val top = sorted.first()
        val second = sorted.getOrNull(1)

        val chosenCategory = if (top.value <= 0.25f) "Western" else top.key
        val margin = if (second != null) (top.value - second.value).coerceAtLeast(0f) else top.value
        val confidence = if (top.value <= 0.25f) {
            0.35f
        } else {
            // Sigmoid-like confidence mapping based on absolute strength + margin over runner-up
            val raw = (top.value * 0.14f + margin * 0.22f).coerceIn(-2f, 6f)
            (1f / (1f + exp(-raw))).coerceIn(0.40f, 0.99f)
        }

        val reason = buildString {
            append("Validated by ")
            val parts = mutableListOf<String>()
            if (ingredientMatchedAny) parts.add("ingredients")
            if (usedPhotoValidation) parts.add("photo")
            if (usedLearnedMemory) parts.add("learned AI memory")
            if (parts.isEmpty()) parts.add("dish title")
            append(parts.joinToString(" + "))
        }

        return CategoryPrediction(
            category = chosenCategory,
            confidence = confidence,
            usedPhotoValidation = usedPhotoValidation,
            usedLearnedMemory = usedLearnedMemory,
            reason = reason
        )
    }

    /**
     * Extracts normalized, discriminative feature tokens from title, ingredients, and photo labels
     * for on-device self-learning.
     */
    fun extractFeatureTokens(
        title: String,
        ingredients: List<String>,
        photoLabels: List<Pair<String, Float>> = emptyList()
    ): Set<String> {
        val tokens = linkedSetOf<String>()

        // Title tokens (unigrams)
        val titleWords = tokenizeClean(title)
        for (w in titleWords) {
            tokens.add("ttl:$w")
        }

        // Ingredient tokens (unigrams + meaningful culinary bigrams)
        for (ing in ingredients) {
            val words = tokenizeClean(ing)
            for (w in words) {
                tokens.add("ing:$w")
            }
            for (i in 0 until words.size - 1) {
                tokens.add("ing:${words[i]}_${words[i + 1]}")
            }
        }

        // Non-generic ML Kit photo visual labels
        for ((label, conf) in photoLabels) {
            val clean = label.lowercase(Locale.ROOT).trim()
            if (conf >= 0.40f && clean.length >= 3 && clean !in genericVisualLabels) {
                tokens.add("vis:$clean")
            }
        }

        return tokens
    }

    private fun tokenizeClean(text: String): List<String> {
        return text.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z\\s-]"), " ")
            .split(Regex("\\s+"))
            .map { it.trim('-') }
            .filter { it.length >= 3 && it !in featureStopWords }
    }

    private fun containsWholePhrase(text: String, phrase: String): Boolean {
        val regex = phraseRegexCache.getOrPut(phrase) {
            Regex("""(?<![a-z0-9])${Regex.escape(phrase)}(?![a-z0-9])""")
        }
        return regex.containsMatchIn(text)
    }
}

/**
 * Persistent 100% offline on-device self-learning category engine.
 * Automatically learns from high-confidence cross-validated recipes (ingredients + photo)
 * and immediately adapts whenever the user corrects or saves a recipe's category.
 */
object SmartCategoryLearner {

    private const val PREFS_NAME = "smart_ai_category_learner_prefs"
    private const val KEY_WEIGHTS_JSON = "learned_category_weights_v1"
    private const val KEY_LEARNED_SAMPLES = "learned_samples_count"
    private val gson = Gson()

    @Synchronized
    fun loadWeights(context: Context): MutableMap<String, MutableMap<String, Float>> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_WEIGHTS_JSON, null) ?: return mutableMapOf()
        return try {
            val type = object : TypeToken<MutableMap<String, MutableMap<String, Float>>>() {}.type
            gson.fromJson(json, type) ?: mutableMapOf()
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    @Synchronized
    private fun saveWeights(
        context: Context,
        weights: Map<String, Map<String, Float>>,
        addedSamples: Int
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentCount = prefs.getInt(KEY_LEARNED_SAMPLES, 0)
        prefs.edit()
            .putString(KEY_WEIGHTS_JSON, gson.toJson(weights))
            .putInt(KEY_LEARNED_SAMPLES, currentCount + addedSamples)
            .apply()
    }

    fun getLearnedSampleCount(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_LEARNED_SAMPLES, 0)
    }

    fun classify(
        context: Context,
        title: String,
        ingredients: List<String>,
        photoLabels: List<Pair<String, Float>> = emptyList(),
        steps: List<String> = emptyList()
    ): CategoryPrediction {
        val weights = loadWeights(context)
        return SmartCategoryClassifier.classify(
            title = title,
            ingredients = ingredients,
            photoLabels = photoLabels,
            steps = steps,
            learnedWeights = weights
        )
    }

    /**
     * Self-learns automatically when a dish's ingredients + photo/title strongly agree
     * (high cross-validated confidence >= 0.72f).
     */
    @Synchronized
    fun autoLearnIfHighConfidence(
        context: Context,
        title: String,
        ingredients: List<String>,
        photoLabels: List<Pair<String, Float>>,
        prediction: CategoryPrediction
    ): Boolean {
        if (prediction.confidence < 0.72f || ingredients.size < 2) return false
        val features = SmartCategoryClassifier.extractFeatureTokens(title, ingredients, photoLabels)
        if (features.isEmpty()) return false

        val weights = loadWeights(context)
        val catMap = weights.getOrPut(prediction.category) { mutableMapOf() }
        val step = if (prediction.usedPhotoValidation) 0.35f else 0.20f
        for (feat in features) {
            val prev = catMap[feat] ?: 0f
            catMap[feat] = (prev + step).coerceIn(-6f, 6f)
        }
        pruneOversizedCategoryMap(catMap)
        saveWeights(context, weights, addedSamples = 1)
        return true
    }

    /**
     * Strongly updates on-device AI weights when a user corrects a recipe's category,
     * so future imports & scans with similar ingredients or food photos choose the right category.
     */
    @Synchronized
    fun learnUserCorrection(
        context: Context,
        title: String,
        ingredients: List<String>,
        photoLabels: List<Pair<String, Float>>,
        correctCategory: String,
        wrongCategory: String?
    ) {
        val features = SmartCategoryClassifier.extractFeatureTokens(title, ingredients, photoLabels)
        if (features.isEmpty()) return

        val weights = loadWeights(context)
        val posMap = weights.getOrPut(correctCategory) { mutableMapOf() }
        for (feat in features) {
            val boost = when {
                feat.startsWith("vis:") -> 2.6f
                feat.startsWith("ttl:") -> 2.4f
                else -> 1.8f
            }
            posMap[feat] = ((posMap[feat] ?: 0f) + boost).coerceIn(-8f, 10f)
        }
        pruneOversizedCategoryMap(posMap)

        if (!wrongCategory.isNullOrBlank() && !wrongCategory.equals(correctCategory, ignoreCase = true)) {
            val negMap = weights.getOrPut(wrongCategory) { mutableMapOf() }
            for (feat in features) {
                val penalty = when {
                    feat.startsWith("vis:") -> 1.6f
                    feat.startsWith("ttl:") -> 1.4f
                    else -> 1.0f
                }
                negMap[feat] = ((negMap[feat] ?: 0f) - penalty).coerceIn(-8f, 10f)
            }
            pruneOversizedCategoryMap(negMap)
        }

        saveWeights(context, weights, addedSamples = 1)
    }

    /**
     * Learns when a user saves a recipe in AddRecipeActivity (correction if changed, mild reinforcement otherwise).
     */
    fun learnFromSavedRecipe(
        context: Context,
        title: String,
        ingredients: List<String>,
        photoLabels: List<Pair<String, Float>>,
        chosenCategory: String,
        aiSuggestedCategory: String?
    ) {
        if (!aiSuggestedCategory.isNullOrBlank() && !aiSuggestedCategory.equals(chosenCategory, ignoreCase = true)) {
            learnUserCorrection(
                context = context,
                title = title,
                ingredients = ingredients,
                photoLabels = photoLabels,
                correctCategory = chosenCategory,
                wrongCategory = aiSuggestedCategory
            )
        } else {
            val features = SmartCategoryClassifier.extractFeatureTokens(title, ingredients, photoLabels)
            if (features.isEmpty()) return
            synchronized(this) {
                val weights = loadWeights(context)
                val catMap = weights.getOrPut(chosenCategory) { mutableMapOf() }
                for (feat in features) {
                    catMap[feat] = ((catMap[feat] ?: 0f) + 0.5f).coerceIn(-8f, 10f)
                }
                pruneOversizedCategoryMap(catMap)
                saveWeights(context, weights, addedSamples = 1)
            }
        }
    }

    private fun pruneOversizedCategoryMap(catMap: MutableMap<String, Float>) {
        if (catMap.size <= 400) return
        val toRemove = catMap.entries
            .sortedBy { kotlin.math.abs(it.value) }
            .take(catMap.size - 320)
            .map { it.key }
        toRemove.forEach { catMap.remove(it) }
    }
}
