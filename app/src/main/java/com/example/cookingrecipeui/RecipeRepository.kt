package com.example.cookingrecipeui

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

data class Recipe(
    val id: String,
    val title: String,
    val category: String,
    val prepTime: String,
    val calories: String,
    val rating: String = "4.8",
    val chefName: String = "Guest Chef",
    val description: String,
    val ingredients: List<String>,
    val steps: List<String>,
    val imageUri: String? = null,       // Local file path for camera-captured photos
    val drawableResId: Int? = null,     // Fallback built-in XML drawable (e.g. R.drawable.img_pasta)
    var isSaved: Boolean = false,
    val country: String = "🌍 International" // Specific Country / Cuisine Origin
)

object RecipeRepository {
    private const val PREFS_NAME = "cooking_app_prefs"
    private const val KEY_RECIPES = "saved_recipes_json"
    private const val KEY_CUSTOM_CATEGORIES = "custom_categories_json"
    private const val KEY_COOKED_COUNT = "cooked_count"
    private const val KEY_USER_NAME = "user_name"
    private const val KEY_USER_EMAIL = "user_email"
    private const val KEY_IS_LOGGED_IN = "is_logged_in"
    private val gson = Gson()

    val DEFAULT_CATEGORIES: List<String> = listOf(
        "Western", "Asian", "Dessert", "Pizza", "Burger", "Coffee", "Healthy", "Breakfast"
    )

    fun getCustomCategories(context: Context): MutableList<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_CUSTOM_CATEGORIES, null) ?: return mutableListOf()
        return try {
            val type = object : TypeToken<MutableList<String>>() {}.type
            val list: MutableList<String>? = gson.fromJson(json, type)
            list?.map { it.trim() }?.filter { it.isNotBlank() }?.toMutableList() ?: mutableListOf()
        } catch (_: Throwable) {
            mutableListOf()
        }
    }

    /**
     * Checks whether [rawCategory] already exists in [existingCategories] using case-insensitive
     * and singular/plural normalization (e.g., "Dumpling" matches "Dumplings") so duplicate
     * categories are never created.
     */
    fun findExistingCategory(
        existingCategories: List<String>,
        rawCategory: String
    ): String? {
        val normalized = normalizeCategoryLabel(rawCategory) ?: return null
        val direct = existingCategories.firstOrNull { it.equals(normalized, ignoreCase = true) }
        if (direct != null) return direct

        val targetStem = singularizeCategoryKey(normalized)
        return existingCategories.firstOrNull { singularizeCategoryKey(it) == targetStem }
    }

    private fun singularizeCategoryKey(label: String): String {
        val lower = label.trim().lowercase()
        return when {
            lower.endsWith("ies") && lower.length > 4 -> lower.dropLast(3) + "y"
            lower.endsWith("es") && lower.length > 4 &&
                (lower.endsWith("ches") || lower.endsWith("shes") || lower.endsWith("xes")) ->
                lower.dropLast(2)
            lower.endsWith("s") && lower.length > 3 && !lower.endsWith("ss") ->
                lower.dropLast(1)
            else -> lower
        }
    }

    /**
     * Checks all existing built-in and custom categories first, and ONLY creates/registers a new
     * category if it does not already exist. Returns `true` if a brand-new category was created.
     */
    fun ensureCategoryRegistered(context: Context, rawCategory: String): Boolean {
        val normalized = normalizeCategoryLabel(rawCategory) ?: return false
        val allExisting = getAllCategories(context)
        if (findExistingCategory(allExisting, normalized) != null) {
            return false
        }
        val existingCustom = getCustomCategories(context)
        existingCustom.add(normalized)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CUSTOM_CATEGORIES, gson.toJson(existingCustom)).apply()
        return true
    }

    /**
     * Checks whether a dish matching [dishTitle] (and optional [desiredCountry]) is already saved
     * in the user's menu, returning that saved [Recipe] (with its existing category) if found.
     */
    fun findMatchingSavedRecipe(
        context: Context,
        dishTitle: String,
        desiredCountry: String? = null
    ): Recipe? {
        return findMatchingSavedRecipe(
            recipes = getAllRecipes(context),
            dishTitle = dishTitle,
            desiredCountry = desiredCountry
        )
    }

    fun findMatchingSavedRecipe(
        recipes: List<Recipe>,
        dishTitle: String,
        desiredCountry: String? = null
    ): Recipe? {
        val cleanTarget = normalizeDishNameForMatch(dishTitle)
        if (cleanTarget.length < 3) return null
        val targetTokens = cleanTarget.split(" ").filter { it.length >= 3 }.toSet()
        val savedOnly = recipes.filter { it.isSaved }
        if (savedOnly.isEmpty()) return null

        val countryFilter = desiredCountry?.trim().orEmpty()
        val enforceCountry = countryFilter.isNotBlank() && !countryFilter.equals("All", ignoreCase = true)

        var bestMatch: Recipe? = null
        var bestScore = 0.0

        for (recipe in savedOnly) {
            if (enforceCountry && !ExploreApiRepository.countryMatches(recipe.country, countryFilter)) {
                continue
            }
            val candidateTitle = normalizeDishNameForMatch(recipe.title)
            if (candidateTitle == cleanTarget) {
                return recipe
            }
            val candidateTokens = candidateTitle.split(" ").filter { it.length >= 3 }.toSet()
            if (targetTokens.isEmpty() || candidateTokens.isEmpty()) continue
            val overlap = targetTokens.intersect(candidateTokens).size
            val minSize = minOf(targetTokens.size, candidateTokens.size)
            val maxSize = maxOf(targetTokens.size, candidateTokens.size)
            val ratio = overlap.toDouble() / maxSize.toDouble()
            if (overlap >= 2 && (ratio >= 0.72 || (overlap == minSize && maxSize <= minSize + 1))) {
                if (ratio > bestScore) {
                    bestScore = ratio
                    bestMatch = recipe
                }
            }
        }
        return bestMatch
    }

    private fun normalizeDishNameForMatch(title: String): String {
        val stopWords = setOf("the", "and", "with", "style", "homemade", "classic", "traditional", "recipe", "easy", "quick")
        return title.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in stopWords }
            .joinToString(" ")
    }

    /**
     * Returns all built-in categories plus any auto-created or recipe-backed custom categories.
     */
    fun getAllCategories(context: Context): List<String> {
        val result = LinkedHashMap<String, String>()
        DEFAULT_CATEGORIES.forEach { result[it.lowercase()] = it }
        getCustomCategories(context).forEach { cat ->
            val key = cat.lowercase()
            if (!result.containsKey(key)) result[key] = cat
        }
        getAllRecipesRaw(context).forEach { recipe ->
            val clean = normalizeCategoryLabel(recipe.category) ?: return@forEach
            val key = clean.lowercase()
            if (!result.containsKey(key)) result[key] = clean
        }
        return result.values.toList()
    }

    fun normalizeCategoryLabel(rawCategory: String): String? {
        val cleaned = rawCategory
            .replace(Regex("[^A-Za-z0-9 &\\-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.length !in 2..28) return null
        val lower = cleaned.lowercase()
        val blocked = setOf(
            "all", "other", "misc", "miscellaneous", "unknown", "none", "n/a",
            "food", "dish", "meal", "recipe", "general", "title", "category"
        )
        if (lower in blocked) return null
        val builtIn = DEFAULT_CATEGORIES.firstOrNull { it.equals(cleaned, ignoreCase = true) }
        if (builtIn != null) return builtIn
        return cleaned.split(" ").joinToString(" ") { word ->
            word.lowercase().replaceFirstChar { ch -> ch.uppercaseChar() }
        }
    }

    fun getCategoryIconRes(category: String): Int {
        val c = category.lowercase()
        return when {
            c == "all" -> R.drawable.ic_all_food
            c == "western" || c.contains("pasta") || c.contains("italian") || c.contains("french") ||
                c.contains("steak") || c.contains("grill") || c.contains("bbq") || c.contains("mexican") ||
                c.contains("american") || c.contains("mediterranean") -> R.drawable.ic_western
            c == "asian" || c.contains("dumpling") || c.contains("dim sum") || c.contains("chinese") ||
                c.contains("japanese") || c.contains("korean") || c.contains("thai") || c.contains("indian") ||
                c.contains("malaysian") || c.contains("vietnamese") || c.contains("noodle") ||
                c.contains("ramen") || c.contains("curry") || c.contains("rice") -> R.drawable.ic_asian
            c == "dessert" || c.contains("sweet") || c.contains("pastry") || c.contains("bakery") ||
                c.contains("cake") -> R.drawable.ic_dessert
            c == "pizza" || c.contains("flatbread") -> R.drawable.ic_pizza
            c == "burger" || c.contains("sandwich") || c.contains("street") -> R.drawable.ic_burger
            c == "healthy" || c.contains("salad") || c.contains("vegan") || c.contains("vegetarian") ||
                c.contains("soup") || c.contains("seafood") || c.contains("bowl") -> R.drawable.ic_healthy
            c == "breakfast" || c.contains("brunch") || c.contains("egg") -> R.drawable.ic_breakfast
            c == "coffee" || c.contains("tea") || c.contains("drink") || c.contains("beverage") -> R.drawable.ic_coffee
            else -> R.drawable.ic_all_food
        }
    }

    private fun getAllRecipesRaw(context: Context): List<Recipe> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_RECIPES, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<Recipe>>() {}.type
            gson.fromJson<List<Recipe>>(json, type) ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun getAllRecipes(context: Context): MutableList<Recipe> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_RECIPES, null)
        if (json != null) {
            val type = object : TypeToken<MutableList<Recipe>>() {}.type
            val loaded: MutableList<Recipe> = gson.fromJson(json, type)
            val existingIds = loaded.map { it.id }.toSet()
            getDefaultRecipes().forEach { def ->
                if (!existingIds.contains(def.id)) {
                    loaded.add(def)
                }
            }
            val customCats = getCustomCategories(context).map { it.lowercase() }.toSet()
            return loaded.map { recipe ->
                val country = when (recipe.id) {
                    "default_1" -> "🇳🇴 Norway"
                    "default_2" -> "🇮🇹 Italy"
                    "default_3" -> "🇺🇸 USA"
                    "default_4" -> "🇯🇵 Japan"
                    "default_5" -> "🇬🇷 Greece"
                    "default_6" -> "🇺🇸 USA"
                    "default_7" -> "🇮🇹 Italy"
                    "default_8" -> "🇺🇸 USA"
                    "default_9" -> "🇮🇹 Italy"
                    else -> if (recipe.country.isBlank()) "🌍 International" else recipe.country
                }
                val rWithCountry = if (recipe.country != country) recipe.copy(country = country) else recipe
                val rWithCategory = if (
                    rWithCountry.id.startsWith("mealdb_") &&
                    rWithCountry.category !in SmartCategoryClassifier.supportedCategories &&
                    rWithCountry.category.lowercase() !in customCats
                ) {
                    val mapped = ExploreApiRepository.resolveAppCategory(
                        title = rWithCountry.title,
                        rawCategory = rWithCountry.category,
                        area = rWithCountry.chefName
                    )
                    rWithCountry.copy(category = mapped)
                } else {
                    rWithCountry
                }
                when (rWithCategory.id) {
                    "default_1" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_salmon) else rWithCategory
                    "default_2" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_pasta) else rWithCategory
                    "default_3" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_berry) else rWithCategory
                    "default_4" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_chicken) else rWithCategory
                    "default_5" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_salad) else rWithCategory
                    "default_6" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_pancakes) else rWithCategory
                    "default_7" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_pizza) else rWithCategory
                    "default_8" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_burger) else rWithCategory
                    "default_9" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_coffee) else rWithCategory
                    else -> rWithCategory
                }
            }.toMutableList()
        }
        // Seed initial starter recipes matching the app's design on first launch
        val defaults = getDefaultRecipes()
        saveAllRecipes(context, defaults)
        return defaults
    }

    fun saveAllRecipes(context: Context, recipes: List<Recipe>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_RECIPES, gson.toJson(recipes)).apply()
    }

    fun addOrUpdateRecipe(context: Context, recipe: Recipe) {
        ensureCategoryRegistered(context, recipe.category)
        val list = getAllRecipes(context)
        val index = list.indexOfFirst { it.id == recipe.id }
        if (index != -1) {
            list[index] = recipe
        } else {
            list.add(0, recipe) // Put newly scanned/created menu at the top
        }
        saveAllRecipes(context, list)
    }

    fun addRecipes(context: Context, newRecipes: List<Recipe>) {
        if (newRecipes.isEmpty()) return
        val list = getAllRecipes(context)
        list.removeAll { !it.id.startsWith("default_") && it.title.startsWith("Cookbook Dish (Page ") }
        for (recipe in newRecipes.reversed()) {
            val index = list.indexOfFirst {
                it.id == recipe.id ||
                    (!it.id.startsWith("default_") && it.title.equals(recipe.title, ignoreCase = true))
            }
            if (index != -1) {
                val existing = list[index]
                list[index] = recipe.copy(
                    id = existing.id,
                    isSaved = existing.isSaved || recipe.isSaved
                )
            } else {
                list.add(0, recipe)
            }
        }
        saveAllRecipes(context, list)
    }

    fun toggleFavorite(context: Context, recipeId: String): Boolean {
        val list = getAllRecipes(context)
        val recipe = list.find { it.id == recipeId } ?: return false
        recipe.isSaved = !recipe.isSaved
        saveAllRecipes(context, list)
        return recipe.isSaved
    }

    fun getRecipeById(context: Context, recipeId: String?): Recipe? {
        return getAllRecipes(context).find { it.id == recipeId }
    }

    fun getCookedCount(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_COOKED_COUNT, 48)
    }

    fun incrementCookedCount(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val next = getCookedCount(context) + 1
        prefs.edit().putInt(KEY_COOKED_COUNT, next).apply()
        return next
    }

    fun saveUserSession(context: Context, name: String, email: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_USER_NAME, name)
            .putString(KEY_USER_EMAIL, email)
            .putBoolean(KEY_IS_LOGGED_IN, true)
            .apply()
    }

    fun getUserName(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_IS_LOGGED_IN, false)) {
            return "Guest Chef"
        }
        return prefs.getString(KEY_USER_NAME, "Guest Chef")?.takeIf { it.isNotBlank() } ?: "Guest Chef"
    }

    fun getUserEmail(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_IS_LOGGED_IN, false)) {
            return "Log in or sign up to sync recipes"
        }
        return prefs.getString(KEY_USER_EMAIL, "")?.takeIf { it.isNotBlank() }
            ?: "Log in or sign up to sync recipes"
    }

    fun isLoggedIn(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_IS_LOGGED_IN, false)
    }

    fun logout(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_IS_LOGGED_IN, false)
            .remove(KEY_USER_NAME)
            .remove(KEY_USER_EMAIL)
            .apply()
    }

    fun getFallbackDrawable(category: String): Int {
        return when (category.lowercase()) {
            "dessert" -> R.drawable.photo_berry
            "healthy" -> R.drawable.photo_salad
            "breakfast" -> R.drawable.photo_pancakes
            "pizza" -> R.drawable.photo_pizza
            "burger" -> R.drawable.photo_burger
            "coffee" -> R.drawable.photo_coffee
            "asian", "dumplings", "dim sum", "chinese", "japanese", "korean", "thai", "indian", "noodles" ->
                R.drawable.photo_chicken
            "western", "pasta", "italian" -> R.drawable.photo_pasta
            else -> R.drawable.photo_salmon
        }
    }

    /**
     * Picks the closest local food photo drawable based on the dish title first, then category,
     * so offline fallback images still make visual sense (e.g. never showing a salad for dumplings).
     */
    fun getFallbackDrawableForRecipe(title: String, category: String): Int {
        val t = title.lowercase()
        return when {
            listOf("burger", "sandwich", "panini", "slider", "big mac", "filet-o-fish").any { t.contains(it) } ->
                R.drawable.photo_burger
            listOf("pizza", "calzone", "margherita", "flatbread").any { t.contains(it) } ->
                R.drawable.photo_pizza
            listOf("coffee", "espresso", "latte", "cappuccino", "matcha", "mocha", "chai").any { t.contains(it) } ->
                R.drawable.photo_coffee
            listOf("pancake", "waffle", "omelette", "omelet", "french toast", "breakfast", "egg").any { t.contains(it) } ->
                R.drawable.photo_pancakes
            listOf("cake", "brownie", "cookie", "tart", "pudding", "ice cream", "tiramisu", "smoothie", "berry", "pie").any { t.contains(it) } &&
                listOf("fish cake", "rice cake", "fish pie", "meat pie", "pot pie").none { t.contains(it) } ->
                R.drawable.photo_berry
            listOf("pasta", "spaghetti", "penne", "fettuccine", "linguine", "lasagna", "macaroni", "alfredo").any { t.contains(it) } ->
                R.drawable.photo_pasta
            listOf("salmon", "fish", "cod", "tuna", "trout", "shrimp", "prawn", "seafood").any { t.contains(it) } ->
                R.drawable.photo_salmon
            listOf("salad", "quinoa", "avocado bowl", "buddha bowl", "greens").any { t.contains(it) } ->
                R.drawable.photo_salad
            listOf("chicken", "dumpling", "gyoza", "wonton", "bao", "dim sum", "ramen", "noodle", "curry", "fried rice", "teriyaki", "stir-fry", "stir fry", "beef", "pork", "tofu").any { t.contains(it) } ->
                R.drawable.photo_chicken
            else -> getFallbackDrawable(category)
        }
    }

    private fun getDefaultRecipes(): MutableList<Recipe> = mutableListOf(
        Recipe(
            id = "default_1",
            title = "Pan-Seared Salmon with Garlic Butter Vegetables & Rice",
            category = "Western",
            country = "🇳🇴 Norway",
            prepTime = "25-30 min",
            calories = "520 kcal",
            rating = "4.8",
            chefName = "Dianne Russell",
            description = "Crispy skin Atlantic salmon seared in herb garlic butter served alongside roasted seasonal vegetables and steamed jasmine rice.",
            ingredients = listOf("2 Salmon fillets", "2 tbsp Garlic butter", "1 cup Jasmine rice", "1 cup Mixed vegetables", "Salt & black pepper"),
            steps = listOf("Season salmon with salt and pepper.", "Sear skin-side down for 5 minutes until crispy.", "Baste with garlic butter and serve with rice."),
            drawableResId = R.drawable.photo_salmon,
            isSaved = true
        ),
        Recipe(
            id = "default_2",
            title = "Creamy Tomato Pasta",
            category = "Western",
            country = "🇮🇹 Italy",
            prepTime = "20 min",
            calories = "460 kcal",
            rating = "4.6",
            chefName = "Dianne Russell",
            description = "Al dente penne tossed in a rich roasted tomato, basil, and parmesan cream sauce.",
            ingredients = listOf("250g Penne pasta", "1 cup Crushed tomatoes", "1/2 cup Heavy cream", "3 cloves Garlic", "Fresh basil & Parmesan"),
            steps = listOf("Boil pasta until al dente.", "Simmer garlic, crushed tomatoes, and cream.", "Toss pasta in sauce and top with parmesan."),
            drawableResId = R.drawable.photo_pasta,
            isSaved = false
        ),
        Recipe(
            id = "default_3",
            title = "Berry Crunch Smoothie Bowl",
            category = "Dessert",
            country = "🇺🇸 USA",
            prepTime = "10 min",
            calories = "310 kcal",
            rating = "4.9",
            chefName = "Dianne Russell",
            description = "Thick blended mixed-berry smoothie base topped with toasted granola, chia seeds, and fresh strawberries.",
            ingredients = listOf("1 cup Frozen mixed berries", "1 Frozen banana", "1/2 cup Greek yogurt", "1/4 cup Granola", "1 tbsp Chia seeds"),
            steps = listOf("Blend berries, banana, and yogurt until smooth.", "Pour into a chilled bowl and top with granola and chia seeds."),
            drawableResId = R.drawable.photo_berry,
            isSaved = true
        ),
        Recipe(
            id = "default_4",
            title = "Teriyaki Chicken Rice Bowl",
            category = "Asian",
            country = "🇯🇵 Japan",
            prepTime = "25 min",
            calories = "480 kcal",
            rating = "4.8",
            chefName = "Kenji Sato",
            description = "Tender grilled chicken glazed in sweet savory teriyaki sauce with steamed broccoli and warm jasmine rice.",
            ingredients = listOf("300g Chicken thighs", "3 tbsp Teriyaki glaze", "1 cup Jasmine rice", "1 cup Steamed broccoli", "1 tsp Toasted sesame seeds"),
            steps = listOf("Sear chicken thighs on skillet until golden.", "Add teriyaki sauce and simmer until sticky and glossy.", "Serve over warm rice and garnish with sesame."),
            drawableResId = R.drawable.photo_chicken,
            isSaved = false
        ),
        Recipe(
            id = "default_5",
            title = "Mediterranean Avocado Power Salad",
            category = "Healthy",
            country = "🇬🇷 Greece",
            prepTime = "15 min",
            calories = "340 kcal",
            rating = "4.7",
            chefName = "Elena Costa",
            description = "Crisp greens tossed with sliced ripe avocado, cherry tomatoes, cucumbers, feta, and a zesty lemon herb dressing.",
            ingredients = listOf("2 cups Mixed salad greens", "1 Ripe avocado", "1/2 cup Cherry tomatoes", "1/4 cup Crumbled feta", "2 tbsp Lemon vinaigrette"),
            steps = listOf("Chop avocado, cherry tomatoes, and cucumbers.", "Toss salad greens with lemon herb dressing.", "Top with avocado slices and crumbled feta."),
            drawableResId = R.drawable.photo_salad,
            isSaved = false
        ),
        Recipe(
            id = "default_6",
            title = "Fluffy Buttermilk Pancakes with Maple Glaze",
            category = "Breakfast",
            country = "🇺🇸 USA",
            prepTime = "20 min",
            calories = "410 kcal",
            rating = "4.9",
            chefName = "Marcus Cole",
            description = "Golden fluffy stacked buttermilk pancakes served with melted whipped butter and warm pure maple syrup.",
            ingredients = listOf("1 1/2 cups Flour", "1 cup Buttermilk", "1 Egg", "2 tbsp Melted butter", "Pure maple syrup"),
            steps = listOf("Whisk dry ingredients with buttermilk and egg into smooth batter.", "Pour onto hot griddle until bubbles form, then flip.", "Stack high and drizzle with warm butter and maple syrup."),
            drawableResId = R.drawable.photo_pancakes,
            isSaved = false
        ),
        Recipe(
            id = "default_7",
            title = "Artisan Margherita Sourdough Pizza",
            category = "Pizza",
            country = "🇮🇹 Italy",
            prepTime = "25 min",
            calories = "560 kcal",
            rating = "4.7",
            chefName = "Marco Bellini",
            description = "Crispy sourdough crust topped with San Marzano tomato sauce, fresh buffalo mozzarella, and aromatic basil leaves.",
            ingredients = listOf("1 Sourdough pizza crust", "1/2 cup San Marzano sauce", "150g Fresh mozzarella", "Fresh basil leaves", "1 tbsp Extra virgin olive oil"),
            steps = listOf("Spread seasoned tomato sauce evenly over dough.", "Tear fresh mozzarella balls over top.", "Bake at 250°C until crust is blistered and cheese is melted."),
            drawableResId = R.drawable.photo_pizza,
            isSaved = false
        ),
        Recipe(
            id = "default_8",
            title = "Classic Angus Cheeseburger",
            category = "Burger",
            country = "🇺🇸 USA",
            prepTime = "18 min",
            calories = "590 kcal",
            rating = "4.8",
            chefName = "Jack Ryan",
            description = "Juicy Angus beef patty with melted cheddar, crisp lettuce, tomato, and secret burger relish on a toasted brioche bun.",
            ingredients = listOf("1 Angus beef patty (180g)", "1 Brioche bun", "1 slice Aged cheddar", "Crisp lettuce & tomato", "2 tbsp House burger relish"),
            steps = listOf("Sear seasoned beef patty on cast iron for 3-4 minutes per side.", "Melt cheddar cheese directly over hot patty.", "Assemble in toasted brioche bun with relish, lettuce, and tomato."),
            drawableResId = R.drawable.photo_burger,
            isSaved = false
        ),
        Recipe(
            id = "default_9",
            title = "Caramel Macchiato & Espresso Blend",
            category = "Coffee",
            country = "🇮🇹 Italy",
            prepTime = "5 min",
            calories = "180 kcal",
            rating = "4.9",
            chefName = "Dianne Russell",
            description = "Freshly pulled rich espresso poured through velvety steamed milk foam, finished with a buttery caramel drizzle.",
            ingredients = listOf("2 shots Espresso", "3/4 cup Steamed milk", "1 tbsp Vanilla syrup", "1 tbsp Caramel drizzle"),
            steps = listOf("Add vanilla syrup to bottom of serving glass.", "Steam milk until velvety microfoam forms and pour into glass.", "Gently pour espresso through foam and lattice with caramel drizzle."),
            drawableResId = R.drawable.photo_coffee,
            isSaved = false
        )
    )
}
