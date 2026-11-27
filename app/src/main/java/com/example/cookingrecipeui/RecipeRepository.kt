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
    private const val KEY_COOKED_COUNT = "cooked_count"
    private const val KEY_USER_NAME = "user_name"
    private const val KEY_USER_EMAIL = "user_email"
    private const val KEY_IS_LOGGED_IN = "is_logged_in"
    private val gson = Gson()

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
                when (rWithCountry.id) {
                    "default_1" -> if (rWithCountry.imageUri == null) rWithCountry.copy(drawableResId = R.drawable.photo_salmon) else rWithCountry
                    "default_2" -> if (rWithCountry.imageUri == null) rWithCountry.copy(drawableResId = R.drawable.photo_pasta) else rWithCountry
                    "default_3" -> if (rWithCountry.imageUri == null) rWithCountry.copy(drawableResId = R.drawable.photo_berry) else rWithCountry
                    "default_4" -> if (rWithCountry.imageUri == null) rWithCountry.copy(drawableResId = R.drawable.photo_chicken) else rWithCountry
                    "default_5" -> if (rWithCountry.imageUri == null) rWithCountry.copy(drawableResId = R.drawable.photo_salad) else rWithCountry
                    "default_6" -> if (rWithCountry.imageUri == null) rWithCountry.copy(drawableResId = R.drawable.photo_pancakes) else rWithCountry
                    "default_7" -> if (rWithCountry.imageUri == null) rWithCountry.copy(drawableResId = R.drawable.photo_pizza) else rWithCountry
                    "default_8" -> if (rWithCountry.imageUri == null) rWithCountry.copy(drawableResId = R.drawable.photo_burger) else rWithCountry
                    "default_9" -> if (rWithCountry.imageUri == null) rWithCountry.copy(drawableResId = R.drawable.photo_coffee) else rWithCountry
                    else -> rWithCountry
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
            "asian" -> R.drawable.photo_chicken
            "western" -> R.drawable.photo_pasta
            else -> R.drawable.photo_salmon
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
