package com.example.cookingrecipeui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Week 11 External REST API Repository for [ExploreMenuActivity]:
 * 1. TheMealDB Public REST API (`https://www.themealdb.com/api/json/v1/1/`) for searching online
 *    recipes with real dish photography, ingredients, and step-by-step instructions.
 * 2. Gemini Developer REST API (`gemini-3.5-flash-lite`) for the Global AI Chef assistant.
 *
 * Guarantees seamless offline fallback to [RecipeRepository], [LocalGemmaChefEngine], and
 * [CookingCoachAiEngine] whenever offline, unconfigured, or if any HTTP call fails.
 */
object ExploreApiRepository {

    private const val TAG = "ExploreApiRepository"
    private const val THEMEALDB_BASE = "https://www.themealdb.com/api/json/v1/1"
    private const val THECOCKTAILDB_BASE = "https://www.thecocktaildb.com/api/json/v1/1"
    private const val RECIPE_API_BASE = "https://recipe-api.com/api/v1"
    private const val WIKIPEDIA_API_BASE = "https://en.wikipedia.org/w/api.php"
    private const val GEMINI_MODEL = "gemini-3.5-flash-lite"
    private const val GEMINI_ENDPOINT_BASE =
        "https://generativelanguage.googleapis.com/v1beta/models/$GEMINI_MODEL:generateContent"

    // Exact categories supported by TheMealDB `filter.php?c=`
    private val THEMEALDB_EXACT_CATEGORIES: Map<String, String> = listOf(
        "Beef", "Breakfast", "Chicken", "Dessert", "Goat", "Lamb",
        "Miscellaneous", "Pasta", "Pork", "Seafood", "Side", "Starter",
        "Vegan", "Vegetarian"
    ).associateBy { it.lowercase() }

    private val THEMEALDB_KNOWN_AREAS: Map<String, String> = listOf(
        "American", "Argentinian", "Australian", "British", "Canadian", "Chinese",
        "Croatian", "Dutch", "Egyptian", "Filipino", "French", "Greek", "Indian",
        "Irish", "Italian", "Jamaican", "Japanese", "Kenyan", "Korean", "Malaysian",
        "Mexican", "Moroccan", "Norwegian", "Polish", "Portuguese", "Russian",
        "Spanish", "Thai", "Tunisian", "Turkish", "Ukrainian", "Vietnamese"
    ).associateBy { it.lowercase() }

    // Rotating discovery pools so Explore always serves unlimited fresh dishes & drinks
    private val DISCOVERY_LETTERS = listOf('b', 'c', 's', 'p', 'm', 'a', 'f', 't', 'r', 'k', 'g', 'l', 'd', 'e', 'h', 'w', 'n', 'o', 'v')
    private val ASIAN_DISCOVERY_AREAS = listOf("Chinese", "Japanese", "Malaysian", "Thai", "Indian", "Vietnamese", "Filipino", "Korean")
    private val WESTERN_DISCOVERY_AREAS = listOf("Italian", "American", "British", "French", "Spanish", "Greek", "Canadian")
    private val DRINK_DISCOVERY_LETTERS = listOf('c', 'm', 'l', 's', 'b', 'p', 'a', 'f', 't', 'g', 'h', 'i', 'o', 'r', 'w')
    private val DRINK_DISCOVERY_CATEGORIES = listOf("Shake", "Coffee / Tea", "Cocoa", "Soft Drink", "Ordinary Drink", "Cocktail")
    private val HALAL_DRINK_CATEGORIES = listOf("Coffee / Tea", "Shake", "Cocoa", "Soft Drink")

    @Volatile
    private var discoveryCursor: Int = (System.currentTimeMillis() % DISCOVERY_LETTERS.size).toInt()

    @Volatile
    private var asianCursor: Int = (System.currentTimeMillis() % ASIAN_DISCOVERY_AREAS.size).toInt()

    @Volatile
    private var westernCursor: Int = (System.currentTimeMillis() % WESTERN_DISCOVERY_AREAS.size).toInt()

    @Volatile
    private var drinkLetterCursor: Int = (System.currentTimeMillis() % DRINK_DISCOVERY_LETTERS.size).toInt()

    @Volatile
    private var drinkCategoryCursor: Int = (System.currentTimeMillis() % DRINK_DISCOVERY_CATEGORIES.size).toInt()

    data class ValidatedCategoryResult(
        val category: String,
        val isNewCategory: Boolean
    )

    data class ValidatedAiRecipe(
        val recipe: Recipe,
        val isNewCategory: Boolean,
        val imageMatchedOnline: Boolean,
        val alreadySavedMatch: Recipe? = null
    )

    data class IngredientMatchResult(
        val recipe: Recipe,
        val matchedIngredients: List<String>,
        val totalDetected: Int,
        val isFromGlobalOnline: Boolean
    )

    /**
     * Supported Explore Country / Cuisine options (TheMealDB area key -> chip display label).
     */
    val EXPLORE_COUNTRIES: List<Pair<String, String>> = listOf(
        "All" to "🌍 All Countries",
        "Malaysian" to "🇲🇾 Malaysian",
        "Chinese" to "🇨🇳 Chinese",
        "Japanese" to "🇯🇵 Japanese",
        "Korean" to "🇰🇷 Korean",
        "Thai" to "🇹🇭 Thai",
        "Indian" to "🇮🇳 Indian",
        "Italian" to "🇮🇹 Italian",
        "American" to "🇺🇸 American",
        "British" to "🇬🇧 British",
        "French" to "🇫🇷 French",
        "Mexican" to "🇲🇽 Mexican",
        "Spanish" to "🇪🇸 Spanish",
        "Vietnamese" to "🇻🇳 Vietnamese",
        "Turkish" to "🇹🇷 Turkish",
        "Greek" to "🇬🇷 Greek",
        "Australian" to "🇦🇺 Australian",
        "Canadian" to "🇨🇦 Canadian",
        "Argentinian" to "🇦🇷 Argentinian"
    )

    private val COUNTRY_ALIAS_GROUPS: List<Set<String>> = listOf(
        setOf("malaysian", "malaysia"),
        setOf("chinese", "china"),
        setOf("japanese", "japan"),
        setOf("korean", "korea", "south korea"),
        setOf("thai", "thailand"),
        setOf("indian", "india"),
        setOf("italian", "italy"),
        setOf("american", "usa", "united states", "us"),
        setOf("british", "uk", "united kingdom", "england"),
        setOf("french", "france"),
        setOf("mexican", "mexico"),
        setOf("spanish", "spain"),
        setOf("vietnamese", "vietnam"),
        setOf("turkish", "turkey"),
        setOf("greek", "greece"),
        setOf("australian", "australia"),
        setOf("canadian", "canada"),
        setOf("argentinian", "argentina"),
        setOf("indonesian", "indonesia"),
        setOf("filipino", "philippines"),
        setOf("norwegian", "norway")
    )

    /**
     * Returns true if [recipeCountryText] (e.g. `"🇲🇾 Malaysia"`, `"Chinese"`, `"🇺🇸 USA"`)
     * matches the user's [selectedCountry] (e.g. `"Malaysian"`, `"China"`, `"American"`).
     */
    fun countryMatches(recipeCountryText: String?, selectedCountry: String?): Boolean {
        val target = selectedCountry?.trim().orEmpty()
        if (target.isBlank() || target.equals("All", ignoreCase = true)) return true

        val cleanTarget = target.replace(Regex("[^A-Za-z ]"), " ").replace(Regex("\\s+"), " ").trim().lowercase()
        val cleanCandidate = recipeCountryText.orEmpty()
            .replace(Regex("[^A-Za-z ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase()
        if (cleanTarget.isBlank() || cleanCandidate.isBlank()) return false
        if (cleanCandidate.contains(cleanTarget) || cleanTarget.contains(cleanCandidate)) return true

        val group = COUNTRY_ALIAS_GROUPS.firstOrNull { g ->
            g.any { alias -> cleanTarget == alias || cleanTarget.contains(alias) }
        }
        return group?.any { alias -> cleanCandidate == alias || cleanCandidate.contains(alias) } == true
    }

    fun toTheMealDbArea(selectedCountry: String): String {
        val clean = selectedCountry.replace(Regex("[^A-Za-z ]"), " ").replace(Regex("\\s+"), " ").trim().lowercase()
        return when (clean) {
            "malaysia", "malaysian" -> "Malaysian"
            "china", "chinese" -> "Chinese"
            "japan", "japanese" -> "Japanese"
            "korea", "korean", "south korea" -> "Korean"
            "thailand", "thai" -> "Thai"
            "india", "indian" -> "Indian"
            "italy", "italian" -> "Italian"
            "usa", "united states", "american" -> "American"
            "uk", "united kingdom", "british" -> "British"
            "france", "french" -> "French"
            "mexico", "mexican" -> "Mexican"
            "spain", "spanish" -> "Spanish"
            "vietnam", "vietnamese" -> "Vietnamese"
            "turkey", "turkish" -> "Turkish"
            "greece", "greek" -> "Greek"
            "australia", "australian" -> "Australian"
            "canada", "canadian" -> "Canadian"
            "argentina", "argentinian" -> "Argentinian"
            else -> selectedCountry.trim()
        }
    }

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Checks active network connectivity (API 24+ safe).
     */
    fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Filters out any dish that is already saved in the user's Saved Menu (matched by `isSaved`,
     * recipe `id`, or normalized `title`) so Explore only displays fresh unsaved menus.
     */
    fun excludeAlreadySaved(
        recipes: List<Recipe>,
        savedIds: Set<String>,
        savedTitles: Set<String>
    ): List<Recipe> {
        return recipes.filter { recipe ->
            !recipe.isSaved &&
                recipe.id !in savedIds &&
                recipe.title.trim().lowercase() !in savedTitles
        }
    }

    /**
     * Returns true if [category] represents a Drinks / Beverages / Coffee / Tea category.
     */
    fun isDrinkCategory(category: String): Boolean {
        val c = category.trim().lowercase()
        return c in setOf(
            "drinks", "drink", "beverage", "beverages", "coffee", "tea",
            "smoothie", "smoothies", "juice", "juices", "shake", "shakes",
            "milkshake", "milkshakes", "cocktail", "cocktails", "mocktail",
            "mocktails", "cocoa", "boba", "milk tea", "cafe"
        ) || c.contains("drink") || c.contains("beverage") || c.contains("coffee") ||
            c.contains("smoothie") || c.contains("juice") || c.contains("tea") ||
            c.contains("mocktail") || c.contains("cocktail") || c.contains("shake")
    }

    /**
     * Returns true if [query] looks like the user is searching for a beverage or cafe drink.
     */
    fun isDrinkQuery(query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isBlank()) return false
        return listOf(
            "drink", "beverage", "coffee", "espresso", "latte", "cappuccino", "americano",
            "mocha", "macchiato", "frappe", "tea", "matcha", "chai", "boba", "bubble tea",
            "smoothie", "shake", "milkshake", "juice", "lemonade", "limeade", "mojito",
            "margarita", "cocktail", "mocktail", "cocoa", "hot chocolate", "soda", "cola",
            "punch", "lassi", "teh tarik", "kopi", "milo", "bandung", "cendol", "iced"
        ).any { q.contains(it) }
    }

    /**
     * Resolves an exact TheMealDB `filter.php?c=` category name if supported, otherwise `null`.
     */
    fun resolveTheMealDbExactCategory(category: String): String? {
        return THEMEALDB_EXACT_CATEGORIES[category.trim().lowercase()]
    }

    /**
     * Resolves a known TheMealDB `filter.php?a=` country/cuisine area if [category] matches one.
     */
    fun resolveTheMealDbKnownArea(categoryOrCountry: String): String? {
        val mapped = toTheMealDbArea(categoryOrCountry).trim().lowercase()
        return THEMEALDB_KNOWN_AREAS[mapped]
    }

    /**
     * Singularizes plural food/drink search keywords (e.g. `"dumplings"` -> `"dumpling"`,
     * `"smoothies"` -> `"smoothie"`) so API substring search matches reliably.
     */
    fun singularizeSearchKeyword(raw: String): String {
        val clean = raw.trim().lowercase()
        val iePlurals = setOf("smoothies", "cookies", "brownies", "pies", "veggies", "hoagies")
        return when {
            clean in iePlurals -> clean.dropLast(1)
            clean.endsWith("ies") && clean.length > 4 -> clean.dropLast(3) + "y"
            clean.endsWith("oes") && clean.length > 4 -> clean.dropLast(2)
            clean.endsWith("ches") || clean.endsWith("shes") || clean.endsWith("xes") -> clean.dropLast(2)
            clean.endsWith("s") && clean.length > 3 && !clean.endsWith("ss") -> clean.dropLast(1)
            else -> clean
        }
    }

    /**
     * Searches Online (TheMealDB + TheCocktailDB Public REST APIs) and Local ([RecipeRepository])
     * menus by dish/drink name, selected [country], and ANY [category] (built-in, Drinks, Coffee,
     * Healthy, Western, Asian, TheMealDB categories, or auto-created custom categories).
     * - Automatically hides already-saved dishes when [excludeSaved] is `true` (default).
     * - Rotates through diverse fresh online dishes & drinks so Explore supports unlimited discovery.
     * - Returns `Pair(recipes, isFromOnlineApi)`.
     */
    suspend fun searchOnlineMeals(
        context: Context,
        query: String,
        category: String,
        country: String = "All",
        excludeSaved: Boolean = true
    ): Pair<List<Recipe>, Boolean> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val cleanQuery = query.trim()
        val cleanCategory = category.trim().ifBlank { "All" }
        val cleanCountry = country.trim().ifBlank { "All" }
        val hasCountry = !cleanCountry.equals("All", ignoreCase = true)
        val halalOnly = UserPreferencesManager.getDietaryMode(appContext).equals("Halal", ignoreCase = true)

        val allLocal = RecipeRepository.getAllRecipes(appContext)
        val savedLocal = allLocal.filter { it.isSaved }
        val savedIds = savedLocal.map { it.id }.toSet()
        val savedTitles = savedLocal.map { it.title.trim().lowercase() }.toSet()

        val rawLocalMatches = filterLocalRecipes(appContext, cleanQuery, cleanCategory, cleanCountry)
        val localMatches = if (excludeSaved) {
            excludeAlreadySaved(rawLocalMatches, savedIds, savedTitles)
        } else {
            rawLocalMatches
        }

        if (!isNetworkAvailable(appContext)) {
            val shuffledLocal = if (cleanQuery.isBlank()) localMatches.shuffled() else localMatches
            return@withContext Pair(shuffledLocal, false)
        }

        val existingCategories = RecipeRepository.getAllCategories(appContext)

        try {
            val onlineRecipes = mutableListOf<Recipe>()
            val areaParam = if (hasCountry) toTheMealDbArea(cleanCountry) else null
            val drinkCategorySelected = isDrinkCategory(cleanCategory)
            val drinkQueryEntered = isDrinkQuery(cleanQuery)

            if (drinkCategorySelected) {
                // Dedicated unlimited Drinks / Coffee / Tea / Smoothie / Mocktail discovery via TheCocktailDB
                if (cleanQuery.isNotBlank()) {
                    onlineRecipes.addAll(
                        fetchTheCocktailDbList(
                            url = "$THECOCKTAILDB_BASE/search.php?s=${URLEncoder.encode(cleanQuery, "UTF-8")}",
                            fallbackCategory = if (cleanCategory.equals("Coffee", ignoreCase = true)) "Coffee" else "Drinks",
                            savedIds = savedIds,
                            existingCategories = existingCategories,
                            halalOnly = halalOnly,
                            knownNonAlcoholic = false
                        )
                    )
                    // Also check TheMealDB in case it's a cafe item like "Coffee Cake" or "Matcha"
                    onlineRecipes.addAll(
                        fetchTheMealDbList(
                            url = "$THEMEALDB_BASE/search.php?s=${URLEncoder.encode(cleanQuery, "UTF-8")}",
                            fallbackCategory = cleanCategory,
                            savedIds = savedIds,
                            existingCategories = existingCategories,
                            fallbackArea = null
                        ).filter {
                            it.category.equals("Coffee", ignoreCase = true) ||
                                it.category.equals("Drinks", ignoreCase = true) ||
                                isDrinkQuery(it.title)
                        }
                    )
                } else {
                    onlineRecipes.addAll(
                        fetchOnlineDrinksForCategory(
                            category = cleanCategory,
                            savedIds = savedIds,
                            existingCategories = existingCategories,
                            halalOnly = halalOnly
                        )
                    )
                }
            } else if (areaParam != null) {
                if (cleanQuery.isNotBlank()) {
                    // 1a. Name search via TheMealDB, filtered to the chosen country
                    val byNameUrl = "$THEMEALDB_BASE/search.php?s=${URLEncoder.encode(cleanQuery, "UTF-8")}"
                    val byName = fetchTheMealDbList(
                        url = byNameUrl,
                        fallbackCategory = if (cleanCategory.equals("All", ignoreCase = true)) "Western" else cleanCategory,
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = null
                    ).filter { countryMatches(it.country, cleanCountry) }
                    onlineRecipes.addAll(byName)

                    // 1b. Country-specific list filtered by dish name substring
                    val byAreaUrl = "$THEMEALDB_BASE/filter.php?a=${URLEncoder.encode(areaParam, "UTF-8")}"
                    val byArea = fetchTheMealDbList(
                        url = byAreaUrl,
                        fallbackCategory = if (cleanCategory.equals("All", ignoreCase = true)) "Western" else cleanCategory,
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = areaParam
                    ).filter { it.title.contains(cleanQuery, ignoreCase = true) }
                    onlineRecipes.addAll(byArea)

                    // 1c. Include drinks if the user typed a drink query
                    if (drinkQueryEntered) {
                        onlineRecipes.addAll(
                            fetchTheCocktailDbList(
                                url = "$THECOCKTAILDB_BASE/search.php?s=${URLEncoder.encode(cleanQuery, "UTF-8")}",
                                fallbackCategory = "Drinks",
                                savedIds = savedIds,
                                existingCategories = existingCategories,
                                halalOnly = halalOnly,
                                knownNonAlcoholic = false
                            )
                        )
                    }
                } else {
                    val byAreaUrl = "$THEMEALDB_BASE/filter.php?a=${URLEncoder.encode(areaParam, "UTF-8")}"
                    onlineRecipes.addAll(
                        fetchTheMealDbList(
                            url = byAreaUrl,
                            fallbackCategory = if (cleanCategory.equals("All", ignoreCase = true)) "Western" else cleanCategory,
                            savedIds = savedIds,
                            existingCategories = existingCategories,
                            fallbackArea = areaParam
                        )
                    )
                }
            } else if (cleanQuery.isNotBlank()) {
                // Search TheMealDB for foods
                val mealUrl = "$THEMEALDB_BASE/search.php?s=${URLEncoder.encode(cleanQuery, "UTF-8")}"
                onlineRecipes.addAll(
                    fetchTheMealDbList(
                        url = mealUrl,
                        fallbackCategory = if (cleanCategory.equals("All", ignoreCase = true)) "Western" else cleanCategory,
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = null
                    )
                )

                // Try singular form if plural query returned nothing (e.g. "burgers" -> "burger")
                val singular = singularizeSearchKeyword(cleanQuery)
                if (onlineRecipes.isEmpty() && !singular.equals(cleanQuery, ignoreCase = true)) {
                    onlineRecipes.addAll(
                        fetchTheMealDbList(
                            url = "$THEMEALDB_BASE/search.php?s=${URLEncoder.encode(singular, "UTF-8")}",
                            fallbackCategory = if (cleanCategory.equals("All", ignoreCase = true)) "Western" else cleanCategory,
                            savedIds = savedIds,
                            existingCategories = existingCategories,
                            fallbackArea = null
                        )
                    )
                }

                // Optional secondary source: recipe-api.com (when BuildConfig.RECIPE_API_KEY is configured)
                if (BuildConfig.RECIPE_API_KEY.isNotBlank() && !drinkQueryEntered) {
                    val recipeApiMatches = fetchRecipeApiComSearch(
                        query = cleanQuery,
                        apiKey = BuildConfig.RECIPE_API_KEY,
                        fallbackCategory = if (cleanCategory.equals("All", ignoreCase = true)) "Western" else cleanCategory,
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        halalOnly = halalOnly
                    )
                    onlineRecipes.addAll(recipeApiMatches)
                }

                // ALSO search TheCocktailDB when searching in "All", searching a drink term, or when food matches are sparse
                if (cleanCategory.equals("All", ignoreCase = true) || drinkQueryEntered || onlineRecipes.size < 4) {
                    val drinkMatches = fetchTheCocktailDbList(
                        url = "$THECOCKTAILDB_BASE/search.php?s=${URLEncoder.encode(cleanQuery, "UTF-8")}",
                        fallbackCategory = "Drinks",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        halalOnly = halalOnly,
                        knownNonAlcoholic = false
                    )
                    onlineRecipes.addAll(drinkMatches)
                    if (drinkMatches.isEmpty() && !singular.equals(cleanQuery, ignoreCase = true)) {
                        onlineRecipes.addAll(
                            fetchTheCocktailDbList(
                                url = "$THECOCKTAILDB_BASE/search.php?s=${URLEncoder.encode(singular, "UTF-8")}",
                                fallbackCategory = "Drinks",
                                savedIds = savedIds,
                                existingCategories = existingCategories,
                                halalOnly = halalOnly,
                                knownNonAlcoholic = false
                            )
                        )
                    }
                }
            } else {
                // Universal Unlimited Category Resolver (handles All, Western, Asian, Healthy, Burger,
                // Pizza, exact TheMealDB categories, AND any custom/auto-created category!)
                onlineRecipes.addAll(
                    fetchOnlineDishesForCategory(
                        category = cleanCategory,
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        halalOnly = halalOnly
                    )
                )
            }

            // Refine online results by category when combined with query or country
            val refinedOnline = if (!cleanCategory.equals("All", ignoreCase = true) && !drinkCategorySelected && (cleanQuery.isNotBlank() || hasCountry)) {
                val catMatches = onlineRecipes.filter {
                    it.category.equals(cleanCategory, ignoreCase = true) ||
                        it.description.contains(cleanCategory, ignoreCase = true) ||
                        it.title.contains(cleanCategory, ignoreCase = true)
                }
                if (catMatches.isNotEmpty()) catMatches else onlineRecipes
            } else {
                onlineRecipes
            }

            // Always merge matching unsaved local dishes/drinks when searching, choosing a country,
            // or browsing app/custom categories so local cookbook items are never hidden.
            val shouldMergeLocal = cleanQuery.isNotBlank() || hasCountry ||
                drinkCategorySelected ||
                !cleanCategory.equals("All", ignoreCase = true)

            val combined = LinkedHashMap<String, Recipe>()
            val seenTitles = HashSet<String>()

            if (shouldMergeLocal) {
                localMatches.forEach { local ->
                    val titleKey = local.title.trim().lowercase()
                    if (seenTitles.add(titleKey)) {
                        combined[local.id] = local
                    }
                }
            }
            refinedOnline.forEach { online ->
                val titleKey = online.title.trim().lowercase()
                if (!combined.containsKey(online.id) && seenTitles.add(titleKey)) {
                    combined[online.id] = online
                }
            }

            val deduped = combined.values.toList()
            val filtered = if (excludeSaved) {
                excludeAlreadySaved(deduped, savedIds, savedTitles)
            } else {
                deduped
            }

            // Shuffle when browsing so users always discover fresh dishes & drinks first
            val finalList = if (cleanQuery.isBlank()) filtered.shuffled() else filtered
            Pair(finalList, true)
        } catch (t: Throwable) {
            Log.w(TAG, "Online Explore request failed; falling back to local cookbook.", t)
            val shuffledLocal = if (cleanQuery.isBlank()) localMatches.shuffled() else localMatches
            Pair(shuffledLocal, false)
        }
    }

    /**
     * Universal category discovery engine that resolves EVERY category cleanly across TheMealDB
     * and TheCocktailDB so no category returns empty due to strict `filter.php?c=` naming:
     * - `All` -> rotating TheMealDB food letters + rotating TheCocktailDB drinks
     * - `Asian` / `Western` -> rotating regional areas
     * - `Healthy` -> Vegetarian + Vegan + salads
     * - `Burger` / `Pizza` -> expanded multi-keyword search
     * - Exact TheMealDB categories (`Beef`, `Chicken`, `Seafood`, `Dessert`, `Pasta`, `Breakfast`, etc.)
     * - ANY custom/auto-created category (`Dumplings`, `Dim Sum`, `Soup`, `Mexican`, `Noodles`, `Curry`, etc.)
     */
    private fun fetchOnlineDishesForCategory(
        category: String,
        savedIds: Set<String>,
        existingCategories: List<String>,
        halalOnly: Boolean
    ): List<Recipe> {
        val clean = category.trim()
        val lower = clean.lowercase()
        val results = mutableListOf<Recipe>()

        when {
            lower == "all" -> {
                val letter1 = nextDiscoveryLetter()
                val letter2 = nextDiscoveryLetter()
                results.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/search.php?f=$letter1",
                        fallbackCategory = "Western",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = null
                    )
                )
                results.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/search.php?f=$letter2",
                        fallbackCategory = "Western",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = null
                    )
                )
                // Also mix in fresh drinks so "All" showcases both foods & drinks!
                val drinkBatch = fetchRotatingDrinkBatch(
                    savedIds = savedIds,
                    existingCategories = existingCategories,
                    halalOnly = halalOnly
                )
                results.addAll(drinkBatch.shuffled().take(6))
            }

            isDrinkCategory(clean) -> {
                results.addAll(
                    fetchOnlineDrinksForCategory(
                        category = clean,
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        halalOnly = halalOnly
                    )
                )
            }

            lower == "asian" -> {
                val area1 = nextAsianArea()
                val area2 = nextAsianArea()
                results.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/filter.php?a=${URLEncoder.encode(area1, "UTF-8")}",
                        fallbackCategory = "Asian",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = area1
                    )
                )
                results.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/filter.php?a=${URLEncoder.encode(area2, "UTF-8")}",
                        fallbackCategory = "Asian",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = area2
                    )
                )
            }

            lower == "western" -> {
                val area1 = nextWesternArea()
                val area2 = nextWesternArea()
                results.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/filter.php?a=${URLEncoder.encode(area1, "UTF-8")}",
                        fallbackCategory = "Western",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = area1
                    )
                )
                results.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/filter.php?a=${URLEncoder.encode(area2, "UTF-8")}",
                        fallbackCategory = "Western",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = area2
                    )
                )
            }

            lower == "healthy" -> {
                results.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/filter.php?c=Vegetarian",
                        fallbackCategory = "Healthy",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = null
                    )
                )
                results.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/filter.php?c=Vegan",
                        fallbackCategory = "Healthy",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = null
                    )
                )
                results.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/search.php?s=salad",
                        fallbackCategory = "Healthy",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = null
                    )
                )
            }

            lower == "burger" -> {
                for (kw in listOf("burger", "sandwich", "mac", "patty")) {
                    results.addAll(
                        fetchTheMealDbList(
                            url = "$THEMEALDB_BASE/search.php?s=${URLEncoder.encode(kw, "UTF-8")}",
                            fallbackCategory = "Burger",
                            savedIds = savedIds,
                            existingCategories = existingCategories,
                            fallbackArea = null
                        )
                    )
                }
            }

            lower == "pizza" -> {
                for (kw in listOf("pizza", "flatbread", "focaccia", "calzone")) {
                    results.addAll(
                        fetchTheMealDbList(
                            url = "$THEMEALDB_BASE/search.php?s=${URLEncoder.encode(kw, "UTF-8")}",
                            fallbackCategory = "Pizza",
                            savedIds = savedIds,
                            existingCategories = existingCategories,
                            fallbackArea = null
                        )
                    )
                }
            }

            else -> {
                // 1. Check exact TheMealDB category (Beef, Chicken, Seafood, Dessert, Pasta, Breakfast, etc.)
                val exactMealDbCat = resolveTheMealDbExactCategory(clean)
                if (exactMealDbCat != null) {
                    results.addAll(
                        fetchTheMealDbList(
                            url = "$THEMEALDB_BASE/filter.php?c=${URLEncoder.encode(exactMealDbCat, "UTF-8")}",
                            fallbackCategory = exactMealDbCat,
                            savedIds = savedIds,
                            existingCategories = existingCategories,
                            fallbackArea = null
                        )
                    )
                }

                // 2. Check if custom category matches a cuisine/country area (e.g., Mexican, Korean, Indian, Thai)
                val matchedArea = resolveTheMealDbKnownArea(clean)
                if (matchedArea != null) {
                    results.addAll(
                        fetchTheMealDbList(
                            url = "$THEMEALDB_BASE/filter.php?a=${URLEncoder.encode(matchedArea, "UTF-8")}",
                            fallbackCategory = clean,
                            savedIds = savedIds,
                            existingCategories = existingCategories,
                            fallbackArea = matchedArea
                        )
                    )
                }

                // 3. Smart keyword + synonym search for ANY custom/unlimited category (Dumplings, Dim Sum, Soup, Noodles, Curry, BBQ, etc.)
                if (results.isEmpty()) {
                    val searchKeywords = buildCustomCategorySearchKeywords(clean)
                    for (kw in searchKeywords) {
                        results.addAll(
                            fetchTheMealDbList(
                                url = "$THEMEALDB_BASE/search.php?s=${URLEncoder.encode(kw, "UTF-8")}",
                                fallbackCategory = clean,
                                savedIds = savedIds,
                                existingCategories = existingCategories,
                                fallbackArea = null
                            )
                        )
                        if (results.size >= 12) break
                    }

                    // For Dim Sum / Dumplings, also include Chinese classics if keyword search was sparse
                    if (results.size < 4 && (lower.contains("dumpling") || lower.contains("dim sum"))) {
                        results.addAll(
                            fetchTheMealDbList(
                                url = "$THEMEALDB_BASE/filter.php?a=Chinese",
                                fallbackCategory = clean,
                                savedIds = savedIds,
                                existingCategories = existingCategories,
                                fallbackArea = "Chinese"
                            )
                        )
                    }

                    // Also check TheCocktailDB in case this custom category is beverage-related
                    if (results.size < 4) {
                        results.addAll(
                            fetchTheCocktailDbList(
                                url = "$THECOCKTAILDB_BASE/search.php?s=${URLEncoder.encode(singularizeSearchKeyword(clean), "UTF-8")}",
                                fallbackCategory = clean,
                                savedIds = savedIds,
                                existingCategories = existingCategories,
                                halalOnly = halalOnly,
                                knownNonAlcoholic = false
                            )
                        )
                    }
                }
            }
        }
        return results
    }

    /**
     * Fetches drinks from TheCocktailDB for `Drinks`, `Coffee`, `Tea`, `Smoothie`, `Juice`, `Shake`,
     * `Mocktail`, `Cocktail`, `Cocoa`, etc. — respecting Halal mode by filtering to Non-Alcoholic items.
     */
    private fun fetchOnlineDrinksForCategory(
        category: String,
        savedIds: Set<String>,
        existingCategories: List<String>,
        halalOnly: Boolean
    ): List<Recipe> {
        val lower = category.trim().lowercase()
        val results = mutableListOf<Recipe>()

        when {
            lower == "coffee" || lower.contains("coffee") || lower.contains("cafe") -> {
                results.addAll(
                    fetchTheCocktailDbList(
                        url = "$THECOCKTAILDB_BASE/filter.php?c=${URLEncoder.encode("Coffee / Tea", "UTF-8")}",
                        fallbackCategory = "Coffee",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        halalOnly = halalOnly,
                        knownNonAlcoholic = true
                    )
                )
                for (kw in listOf("coffee", "espresso", "latte", "tea")) {
                    results.addAll(
                        fetchTheCocktailDbList(
                            url = "$THECOCKTAILDB_BASE/search.php?s=$kw",
                            fallbackCategory = "Coffee",
                            savedIds = savedIds,
                            existingCategories = existingCategories,
                            halalOnly = halalOnly,
                            knownNonAlcoholic = false
                        )
                    )
                }
            }

            lower == "drinks" || lower == "drink" || lower.contains("beverage") -> {
                // Always include Non-Alcoholic drinks + rotating drink categories + rotating letter bucket
                results.addAll(
                    fetchTheCocktailDbList(
                        url = "$THECOCKTAILDB_BASE/filter.php?a=Non_Alcoholic",
                        fallbackCategory = "Drinks",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        halalOnly = halalOnly,
                        knownNonAlcoholic = true
                    )
                )
                results.addAll(
                    fetchRotatingDrinkBatch(
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        halalOnly = halalOnly
                    )
                )
            }

            else -> {
                // Specific drink subcategory like Tea, Smoothie, Juice, Shake, Mocktail, Cocoa, Boba
                val singular = singularizeSearchKeyword(lower)
                results.addAll(
                    fetchTheCocktailDbList(
                        url = "$THECOCKTAILDB_BASE/search.php?s=${URLEncoder.encode(singular, "UTF-8")}",
                        fallbackCategory = category,
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        halalOnly = halalOnly,
                        knownNonAlcoholic = false
                    )
                )
                if (lower.contains("shake") || lower.contains("smoothie")) {
                    results.addAll(
                        fetchTheCocktailDbList(
                            url = "$THECOCKTAILDB_BASE/filter.php?c=Shake",
                            fallbackCategory = "Drinks",
                            savedIds = savedIds,
                            existingCategories = existingCategories,
                            halalOnly = halalOnly,
                            knownNonAlcoholic = halalOnly
                        )
                    )
                } else if (lower.contains("tea") || lower.contains("cocoa")) {
                    results.addAll(
                        fetchTheCocktailDbList(
                            url = "$THECOCKTAILDB_BASE/filter.php?c=${URLEncoder.encode("Coffee / Tea", "UTF-8")}",
                            fallbackCategory = "Coffee",
                            savedIds = savedIds,
                            existingCategories = existingCategories,
                            halalOnly = halalOnly,
                            knownNonAlcoholic = true
                        )
                    )
                }
                if (results.size < 6) {
                    results.addAll(
                        fetchTheCocktailDbList(
                            url = "$THECOCKTAILDB_BASE/filter.php?a=Non_Alcoholic",
                            fallbackCategory = "Drinks",
                            savedIds = savedIds,
                            existingCategories = existingCategories,
                            halalOnly = halalOnly,
                            knownNonAlcoholic = true
                        )
                    )
                }
            }
        }
        return results
    }

    private fun fetchRotatingDrinkBatch(
        savedIds: Set<String>,
        existingCategories: List<String>,
        halalOnly: Boolean
    ): List<Recipe> {
        val batch = mutableListOf<Recipe>()
        val drinkCat = nextDrinkCategory(halalOnly)
        val isSafeNonAlcCat = drinkCat.equals("Coffee / Tea", ignoreCase = true) ||
            drinkCat.equals("Cocoa", ignoreCase = true) ||
            drinkCat.equals("Soft Drink", ignoreCase = true)
        batch.addAll(
            fetchTheCocktailDbList(
                url = "$THECOCKTAILDB_BASE/filter.php?c=${URLEncoder.encode(drinkCat, "UTF-8")}",
                fallbackCategory = if (drinkCat.equals("Coffee / Tea", ignoreCase = true)) "Coffee" else "Drinks",
                savedIds = savedIds,
                existingCategories = existingCategories,
                halalOnly = halalOnly,
                knownNonAlcoholic = isSafeNonAlcCat
            )
        )

        val letter = nextDrinkLetter()
        batch.addAll(
            fetchTheCocktailDbList(
                url = "$THECOCKTAILDB_BASE/search.php?f=$letter",
                fallbackCategory = "Drinks",
                savedIds = savedIds,
                existingCategories = existingCategories,
                halalOnly = halalOnly,
                knownNonAlcoholic = false
            )
        )
        return batch
    }

    /**
     * Expands any custom category name into smart search terms for TheMealDB so custom categories
     * like `Dumplings`, `Dim Sum`, `Noodles`, `Soup`, `Curry`, `BBQ`, `Tacos` always find results.
     */
    fun buildCustomCategorySearchKeywords(category: String): List<String> {
        val clean = category.trim()
        val lower = clean.lowercase()
        val keywords = LinkedHashSet<String>()
        keywords.add(clean)
        val singular = singularizeSearchKeyword(clean)
        if (singular.isNotBlank()) keywords.add(singular)

        when {
            lower.contains("dumpling") || lower.contains("dim sum") ->
                keywords.addAll(listOf("wonton", "dumpling", "gyoza", "bao", "spring roll"))
            lower.contains("noodle") || lower.contains("ramen") ->
                keywords.addAll(listOf("noodle", "chow mein", "pad thai", "udon", "laksa"))
            lower.contains("soup") ->
                keywords.addAll(listOf("soup", "chowder", "stew", "broth"))
            lower.contains("curry") ->
                keywords.addAll(listOf("curry", "rendang", "massaman", "tikka"))
            lower.contains("bbq") || lower.contains("grill") ->
                keywords.addAll(listOf("barbecue", "bbq", "grill", "ribs", "kebab"))
            lower.contains("taco") || lower.contains("mexican") ->
                keywords.addAll(listOf("taco", "fajita", "enchilada", "burrito"))
            lower.contains("rice") ->
                keywords.addAll(listOf("rice", "biryani", "risotto", "paella"))
            lower.contains("salad") ->
                keywords.addAll(listOf("salad", "bowl"))
            lower.contains("steak") ->
                keywords.addAll(listOf("steak", "beef", "roast"))
            lower.contains("bakery") || lower.contains("pastry") || lower.contains("cake") ->
                keywords.addAll(listOf("cake", "tart", "pie", "bread"))
        }
        return keywords.filter { it.length >= 2 }.toList()
    }

    /**
     * Fetches brand-new unsaved replacement dishes & drinks from TheMealDB + TheCocktailDB
     * for unlimited Explore pagination and immediate replenishment after saving a dish.
     */
    suspend fun fetchFreshReplacementMeals(
        context: Context,
        excludeIds: Set<String>,
        excludeTitles: Set<String>,
        category: String = "All",
        country: String = "All",
        count: Int = 8
    ): List<Recipe> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        if (!isNetworkAvailable(appContext)) return@withContext emptyList()

        val allLocal = RecipeRepository.getAllRecipes(appContext)
        val savedLocal = allLocal.filter { it.isSaved }
        val blockedIds = excludeIds + savedLocal.map { it.id }
        val blockedTitles = excludeTitles + savedLocal.map { it.title.trim().lowercase() }
        val existingCategories = RecipeRepository.getAllCategories(appContext)
        val halalOnly = UserPreferencesManager.getDietaryMode(appContext).equals("Halal", ignoreCase = true)

        val candidates = mutableListOf<Recipe>()
        try {
            val cleanCountry = country.trim().ifBlank { "All" }
            val cleanCategory = category.trim().ifBlank { "All" }

            // 1. Pull fresh batch matching the active category or country first
            if (isDrinkCategory(cleanCategory)) {
                candidates.addAll(
                    fetchRotatingDrinkBatch(
                        savedIds = blockedIds,
                        existingCategories = existingCategories,
                        halalOnly = halalOnly
                    )
                )
                // Pull a second rotating drink letter so Load More always delivers unlimited drinks
                val extraDrinkLetter = nextDrinkLetter()
                candidates.addAll(
                    fetchTheCocktailDbList(
                        url = "$THECOCKTAILDB_BASE/search.php?f=$extraDrinkLetter",
                        fallbackCategory = if (cleanCategory.equals("Coffee", ignoreCase = true)) "Coffee" else "Drinks",
                        savedIds = blockedIds,
                        existingCategories = existingCategories,
                        halalOnly = halalOnly,
                        knownNonAlcoholic = false
                    )
                )
            } else if (!cleanCountry.equals("All", ignoreCase = true)) {
                val area = toTheMealDbArea(cleanCountry)
                candidates.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/filter.php?a=${URLEncoder.encode(area, "UTF-8")}",
                        fallbackCategory = if (cleanCategory.equals("All", ignoreCase = true)) "Western" else cleanCategory,
                        savedIds = blockedIds,
                        existingCategories = existingCategories,
                        fallbackArea = area
                    )
                )
            } else if (!cleanCategory.equals("All", ignoreCase = true)) {
                candidates.addAll(
                    fetchOnlineDishesForCategory(
                        category = cleanCategory,
                        savedIds = blockedIds,
                        existingCategories = existingCategories,
                        halalOnly = halalOnly
                    )
                )
            }

            // 2. If active category/country has fewer fresh items than requested, rotate fresh global discovery buckets
            val freshUnique = LinkedHashMap<String, Recipe>()
            val seenTitles = HashSet<String>(blockedTitles)

            fun collectFresh(source: List<Recipe>) {
                source.shuffled().forEach { recipe ->
                    val titleKey = recipe.title.trim().lowercase()
                    if (!recipe.isSaved &&
                        recipe.id !in blockedIds &&
                        !freshUnique.containsKey(recipe.id) &&
                        seenTitles.add(titleKey)
                    ) {
                        freshUnique[recipe.id] = recipe
                    }
                }
            }

            collectFresh(candidates)

            if (freshUnique.size < count) {
                if (isDrinkCategory(cleanCategory)) {
                    val letter2 = nextDrinkLetter()
                    collectFresh(
                        fetchTheCocktailDbList(
                            url = "$THECOCKTAILDB_BASE/search.php?f=$letter2",
                            fallbackCategory = "Drinks",
                            savedIds = blockedIds,
                            existingCategories = existingCategories,
                            halalOnly = halalOnly,
                            knownNonAlcoholic = false
                        )
                    )
                } else {
                    val freshLetter = nextDiscoveryLetter()
                    collectFresh(
                        fetchTheMealDbList(
                            url = "$THEMEALDB_BASE/search.php?f=$freshLetter",
                            fallbackCategory = "Western",
                            savedIds = blockedIds,
                            existingCategories = existingCategories,
                            fallbackArea = null
                        )
                    )
                    if (cleanCategory.equals("All", ignoreCase = true) && freshUnique.size < count) {
                        collectFresh(
                            fetchRotatingDrinkBatch(
                                savedIds = blockedIds,
                                existingCategories = existingCategories,
                                halalOnly = halalOnly
                            )
                        )
                    }
                }
            }

            freshUnique.values.take(count)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to fetch fresh replacement meals", t)
            emptyList()
        }
    }

    private fun nextDiscoveryLetter(): Char {
        val idx = (discoveryCursor % DISCOVERY_LETTERS.size).let { if (it < 0) it + DISCOVERY_LETTERS.size else it }
        discoveryCursor = (idx + 1) % DISCOVERY_LETTERS.size
        return DISCOVERY_LETTERS[idx]
    }

    private fun nextAsianArea(): String {
        val idx = (asianCursor % ASIAN_DISCOVERY_AREAS.size).let { if (it < 0) it + ASIAN_DISCOVERY_AREAS.size else it }
        asianCursor = (idx + 1) % ASIAN_DISCOVERY_AREAS.size
        return ASIAN_DISCOVERY_AREAS[idx]
    }

    private fun nextWesternArea(): String {
        val idx = (westernCursor % WESTERN_DISCOVERY_AREAS.size).let { if (it < 0) it + WESTERN_DISCOVERY_AREAS.size else it }
        westernCursor = (idx + 1) % WESTERN_DISCOVERY_AREAS.size
        return WESTERN_DISCOVERY_AREAS[idx]
    }

    private fun nextDrinkLetter(): Char {
        val idx = (drinkLetterCursor % DRINK_DISCOVERY_LETTERS.size).let { if (it < 0) it + DRINK_DISCOVERY_LETTERS.size else it }
        drinkLetterCursor = (idx + 1) % DRINK_DISCOVERY_LETTERS.size
        return DRINK_DISCOVERY_LETTERS[idx]
    }

    private fun nextDrinkCategory(halalOnly: Boolean): String {
        val pool = if (halalOnly) HALAL_DRINK_CATEGORIES else DRINK_DISCOVERY_CATEGORIES
        val idx = (drinkCategoryCursor % pool.size).let { if (it < 0) it + pool.size else it }
        drinkCategoryCursor = (idx + 1) % pool.size
        return pool[idx]
    }

    private fun fetchTheMealDbList(
        url: String,
        fallbackCategory: String,
        savedIds: Set<String>,
        existingCategories: List<String>,
        fallbackArea: String?
    ): List<Recipe> {
        val request = Request.Builder().url(url).get().build()
        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful || body.isBlank()) {
                Log.w(TAG, "TheMealDB returned HTTP ${response.code} for $url")
                return emptyList()
            }
            return parseTheMealDbJson(
                json = body,
                fallbackCategory = fallbackCategory,
                savedIds = savedIds,
                existingCategories = existingCategories,
                fallbackArea = fallbackArea
            )
        }
    }

    private fun fetchTheCocktailDbList(
        url: String,
        fallbackCategory: String,
        savedIds: Set<String>,
        existingCategories: List<String>,
        halalOnly: Boolean,
        knownNonAlcoholic: Boolean
    ): List<Recipe> {
        return try {
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful || body.isBlank()) {
                    Log.w(TAG, "TheCocktailDB returned HTTP ${response.code} for $url")
                    return emptyList()
                }
                parseTheCocktailDbJson(
                    json = body,
                    fallbackCategory = fallbackCategory,
                    savedIds = savedIds,
                    existingCategories = existingCategories,
                    halalOnly = halalOnly,
                    knownNonAlcoholic = knownNonAlcoholic
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "TheCocktailDB request failed for $url", t)
            emptyList()
        }
    }

    /**
     * Fetches complete recipe details (`ingredients`, `steps`, `strArea`/`strGlass`, `strCategory`)
     * for both TheMealDB (`mealdb_*`) and TheCocktailDB (`drinkdb_*`) items via `lookup.php?i=`.
     */
    suspend fun fetchFullMealDetails(
        context: Context,
        recipe: Recipe
    ): Recipe = withContext(Dispatchers.IO) {
        val isMealDb = recipe.id.startsWith("mealdb_")
        val isDrinkDb = recipe.id.startsWith("drinkdb_")
        if (!isMealDb && !isDrinkDb) return@withContext recipe

        // Already has real instructions and multiple ingredients
        val hasPlaceholderDetails = recipe.steps.size <= 1 &&
            recipe.steps.firstOrNull().orEmpty().contains("Tap to load", ignoreCase = true)
        if (!hasPlaceholderDetails && recipe.ingredients.size >= 2) {
            return@withContext recipe
        }
        if (!isNetworkAvailable(context)) return@withContext recipe

        val rawId = if (isMealDb) {
            recipe.id.removePrefix("mealdb_").trim()
        } else {
            recipe.id.removePrefix("drinkdb_").trim()
        }
        if (rawId.isBlank()) return@withContext recipe

        val url = if (isMealDb) {
            "$THEMEALDB_BASE/lookup.php?i=${URLEncoder.encode(rawId, "UTF-8")}"
        } else {
            "$THECOCKTAILDB_BASE/lookup.php?i=${URLEncoder.encode(rawId, "UTF-8")}"
        }
        try {
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful || body.isBlank()) return@withContext recipe
                val savedIds = RecipeRepository.getAllRecipes(context)
                    .filter { it.isSaved }
                    .map { it.id }
                    .toSet()
                val existingCategories = RecipeRepository.getAllCategories(context)
                val detailed = if (isMealDb) {
                    parseTheMealDbJson(
                        json = body,
                        fallbackCategory = recipe.category,
                        savedIds = savedIds,
                        existingCategories = existingCategories
                    ).firstOrNull()
                } else {
                    parseTheCocktailDbJson(
                        json = body,
                        fallbackCategory = recipe.category,
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        halalOnly = false,
                        knownNonAlcoholic = recipe.country.contains("Non-Alcoholic", ignoreCase = true)
                    ).firstOrNull()
                }
                detailed?.copy(isSaved = recipe.isSaved || detailed.isSaved) ?: recipe
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Online lookup failed for ${recipe.id}", t)
            recipe
        }
    }

    /**
     * Normalizes a free-text fridge ingredient for TheMealDB `filter.php?i=`
     * (e.g., `"Chicken Breast"` -> `"chicken_breast"`).
     */
    fun normalizeTheMealDbIngredientQuery(ingredient: String): String {
        return ingredient
            .trim()
            .lowercase()
            .replace(Regex("[^a-z0-9\\s_-]"), "")
            .replace(Regex("\\s+"), "_")
            .trim('_')
    }

    /**
     * Searches TheMealDB V1 by main ingredient (`filter.php?i={ingredient}`).
     * Ideal for Smart Kitchen Assistant ("Cook With What You Have") alongside local matches.
     * Automatically returns an empty list when offline or if the API fails.
     */
    suspend fun searchMealsByMainIngredient(
        context: Context,
        ingredient: String
    ): List<Recipe> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val rawIngredient = ingredient.trim()
        val normalized = normalizeTheMealDbIngredientQuery(rawIngredient)
        if (normalized.isBlank() || !isNetworkAvailable(appContext)) {
            return@withContext emptyList()
        }

        val savedIds = RecipeRepository.getAllRecipes(appContext)
            .filter { it.isSaved }
            .map { it.id }
            .toSet()
        val existingCategories = RecipeRepository.getAllCategories(appContext)

        fun queryIngredient(param: String): List<Recipe> {
            val url = "$THEMEALDB_BASE/filter.php?i=${URLEncoder.encode(param, "UTF-8")}"
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful || body.isBlank()) {
                    Log.w(TAG, "TheMealDB filter.php?i=$param returned HTTP ${response.code}")
                    return emptyList()
                }
                return parseTheMealDbIngredientFilterJson(
                    json = body,
                    ingredient = rawIngredient,
                    savedIds = savedIds,
                    existingCategories = existingCategories
                )
            }
        }

        try {
            val primary = queryIngredient(normalized)
            if (primary.isNotEmpty()) return@withContext primary

            val singular = normalizeTheMealDbIngredientQuery(singularizeSearchKeyword(rawIngredient))
            if (singular.isNotBlank() && singular != normalized) {
                return@withContext queryIngredient(singular)
            }
            emptyList()
        } catch (t: Throwable) {
            Log.w(TAG, "TheMealDB ingredient search failed for '$rawIngredient'", t)
            emptyList()
        }
    }

    /**
     * Parses TheMealDB `filter.php?i={ingredient}` JSON into lightweight [Recipe] summaries
     * whose full ingredients & step-by-step instructions hydrate via [fetchFullMealDetails].
     */
    fun parseTheMealDbIngredientFilterJson(
        json: String,
        ingredient: String,
        savedIds: Set<String> = emptySet(),
        existingCategories: List<String> = RecipeRepository.DEFAULT_CATEGORIES
    ): List<Recipe> {
        val cleanIngredient = ingredient.trim().ifBlank { "Fresh" }
        val displayIngredient = cleanIngredient.replace('_', ' ')
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        return try {
            val root = JsonParser.parseString(json).asJsonObject
            val mealsElement = root.get("meals")
            if (mealsElement == null || mealsElement.isJsonNull || !mealsElement.isJsonArray) {
                return emptyList()
            }

            val meals = mealsElement.asJsonArray
            val results = mutableListOf<Recipe>()
            for (i in 0 until meals.size()) {
                val meal = meals[i].asJsonObject
                val idMeal = meal.stringField("idMeal") ?: continue
                val title = meal.stringField("strMeal") ?: continue
                val thumbUrl = meal.stringField("strMealThumb")
                val validatedCategory = resolveOnlineDishCategory(
                    title = title,
                    rawCategory = displayIngredient,
                    area = null,
                    existingCategories = existingCategories
                ).category
                val recipeId = "mealdb_$idMeal"

                results.add(
                    Recipe(
                        id = recipeId,
                        title = title,
                        category = validatedCategory,
                        prepTime = "25-35 min",
                        calories = "450 kcal",
                        rating = "4.8",
                        chefName = "World Chef",
                        description = "Online match for $displayIngredient • TheMealDB",
                        ingredients = listOf("Main ingredient: $displayIngredient (tap dish to load full list)"),
                        steps = listOf("1. Tap to load full step-by-step instructions."),
                        imageUri = thumbUrl,
                        drawableResId = R.drawable.img_food_placeholder,
                        isSaved = savedIds.contains(recipeId),
                        country = "🌍 International"
                    )
                )
            }
            results
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to parse TheMealDB ingredient filter JSON", t)
            emptyList()
        }
    }

    // -------------------------------------------------------------------------
    // Smart Kitchen Assistant: Multimodal Vision Ingredient Detection & Multi-Ingredient Global Search
    // -------------------------------------------------------------------------

    private const val INGREDIENT_VISION_PROMPT =
        "Identify all distinct edible cooking ingredients visible in this photo. " +
            "Return ONLY a JSON array of clean ingredient names in English, e.g. [\"Chicken\", \"Tomato\", \"Garlic\", \"Egg\"]. " +
            "Do not include plates, bowls, or non-food items."

    private val GENERIC_NON_INGREDIENT_LABELS: Set<String> = setOf(
        "food", "dish", "cuisine", "tableware", "plate", "bowl", "ingredient", "ingredients",
        "meal", "recipe", "produce", "natural foods", "natural food", "superfood", "staple food",
        "whole food", "local food", "fast food", "junk food", "comfort food", "finger food",
        "side dish", "main course", "street food", "kitchen", "kitchenware", "cookware",
        "utensil", "utensils", "cutlery", "fork", "knife", "spoon", "chopsticks",
        "cup", "mug", "glass", "bottle", "jar", "container", "box", "bag", "package", "packaging",
        "serving tray", "tray", "platter", "dishware", "serveware", "drinkware", "flatware",
        "table", "countertop", "wood", "plastic", "metal", "paper", "cloth", "napkin",
        "pan", "pot", "skillet", "cutting board", "refrigerator", "fridge", "appliance",
        "hand", "finger", "person", "plant", "flower", "still life", "photography", "macro"
    )

    private val KNOWN_OCR_INGREDIENTS: List<String> = listOf(
        "chicken breast", "chicken", "beef", "pork", "lamb", "duck", "turkey", "bacon", "sausage", "ham",
        "salmon", "tuna", "shrimp", "prawn", "fish", "crab", "squid", "clam", "mussel", "tofu", "tempeh",
        "egg", "eggs", "milk", "coconut milk", "butter", "cheese", "cheddar", "mozzarella", "parmesan",
        "yogurt", "cream", "bread", "rice", "pasta", "spaghetti", "noodles", "oats", "flour", "quinoa",
        "tomato", "tomatoes", "onion", "onions", "garlic", "ginger", "chili", "pepper", "bell pepper",
        "potato", "potatoes", "sweet potato", "carrot", "carrots", "broccoli", "cauliflower", "cabbage",
        "spinach", "lettuce", "kale", "cucumber", "zucchini", "eggplant", "mushroom", "mushrooms",
        "corn", "peas", "beans", "chickpea", "lentil", "avocado", "celery", "asparagus", "pumpkin",
        "lemon", "lime", "orange", "apple", "banana", "mango", "strawberry", "blueberry", "berry",
        "pineapple", "watermelon", "grape", "coconut", "soy sauce", "olive oil", "honey", "basil",
        "cilantro", "coriander", "parsley", "mint", "rosemary", "thyme", "peanut", "almond", "walnut",
        "chocolate", "cocoa", "coffee", "matcha", "tea"
    )

    private val NON_HALAL_KEYWORDS: List<String> = listOf(
        "pork", "bacon", "ham", "prosciutto", "pancetta", "chorizo", "lard",
        "wine", "beer", "rum", "vodka", "whiskey", "bourbon", "brandy", "champagne", "sake"
    )

    /**
     * Identifies and counts all visible edible ingredients from [imageUri].
     *
     * Priority:
     * 1. **Online Vision AI:** Uses `BuildConfig.GEMINI_API_KEY` (or the user's Profile Gemini API key)
     *    with `gemini-3.5-flash-lite` inline JPEG data; if unavailable or failing, tries any configured
     *    OpenAI-compatible BYOK vision provider (`OpenAI`, `OpenRouter`, `Custom`).
     * 2. **Automatic Offline Fallback:** Runs ML Kit Image Labeling + ML Kit TextRecognition on-device
     *    and filters generic non-ingredient labels (`Food`, `Dish`, `Plate`, `Bowl`, etc.).
     *
     * @return `Pair(detectedIngredients, usedOnlineVisionAi)`
     */
    suspend fun detectIngredientsFromImage(
        context: Context,
        imageUri: Uri
    ): Pair<List<String>, Boolean> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val buildGeminiKey = BuildConfig.GEMINI_API_KEY.trim()
        val customProvider = UserPreferencesManager.getCustomApiProvider(appContext)
        val customKey = UserPreferencesManager.getCustomApiKey(appContext).trim()
        val profileGeminiKey = if (customProvider == UserPreferencesManager.PROVIDER_GEMINI) {
            customKey
        } else {
            ""
        }
        val activeGeminiKey = buildGeminiKey.ifBlank { profileGeminiKey }
        val hasOpenAiCompatKey = customKey.isNotBlank() &&
            customProvider != UserPreferencesManager.PROVIDER_GEMINI

        if (isNetworkAvailable(appContext) && (activeGeminiKey.isNotBlank() || hasOpenAiCompatKey)) {
            val base64Jpeg = encodeImageUriForVisionBase64(appContext, imageUri)
            if (!base64Jpeg.isNullOrBlank()) {
                // 1a. Primary: Gemini Developer REST API (multimodal inline_data)
                if (activeGeminiKey.isNotBlank()) {
                    try {
                        val url = "$GEMINI_ENDPOINT_BASE?key=${URLEncoder.encode(activeGeminiKey, "UTF-8")}"
                        val payload = buildGeminiVisionIngredientsRequestJson(base64Jpeg)
                        val request = Request.Builder()
                            .url(url)
                            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                            .build()
                        httpClient.newCall(request).execute().use { response ->
                            val body = response.body?.string().orEmpty()
                            if (response.isSuccessful && body.isNotBlank()) {
                                val rawText = parseGeminiResponseJson(body)
                                val parsed = parseDetectedIngredientsJson(rawText)
                                if (parsed.isNotEmpty()) {
                                    return@withContext Pair(parsed, true)
                                }
                            } else {
                                Log.w(TAG, "Gemini vision returned HTTP ${response.code}; trying fallback.")
                            }
                        }
                    } catch (t: Throwable) {
                        Log.w(TAG, "Gemini vision ingredient detection failed; trying fallback.", t)
                    }
                }

                // 1b. Secondary Online: OpenAI-compatible Vision API (BYOK)
                if (hasOpenAiCompatKey) {
                    try {
                        val customModel = UserPreferencesManager.getCustomApiModel(appContext).trim()
                            .ifBlank { CloudAiChefClient.defaultModelForProvider(customProvider) }
                        val customEndpoint = UserPreferencesManager.getCustomApiEndpoint(appContext)
                        val endpointUrl = CloudAiChefClient.resolveEndpointUrl(
                            customProvider,
                            customModel,
                            customEndpoint
                        )
                        val payload = buildOpenAiVisionIngredientsRequestJson(customModel, base64Jpeg)
                        val request = Request.Builder()
                            .url(endpointUrl)
                            .addHeader("Authorization", "Bearer $customKey")
                            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                            .build()
                        httpClient.newCall(request).execute().use { response ->
                            val body = response.body?.string().orEmpty()
                            if (response.isSuccessful && body.isNotBlank()) {
                                val rawText = CloudAiChefClient.parseOpenAiCompatibleResponse(body)
                                val parsed = parseDetectedIngredientsJson(rawText)
                                if (parsed.isNotEmpty()) {
                                    return@withContext Pair(parsed, true)
                                }
                            } else {
                                Log.w(TAG, "OpenAI-compat vision returned HTTP ${response.code}; falling back offline.")
                            }
                        }
                    } catch (t: Throwable) {
                        Log.w(TAG, "OpenAI-compat vision detection failed; falling back offline.", t)
                    }
                }
            }
        }

        // 2. Automatic Offline Fallback: ML Kit Image Labeling + TextRecognition
        val offlineIngredients = detectIngredientsOfflineWithMlKit(appContext, imageUri)
        Pair(offlineIngredients, false)
    }

    /**
     * Builds the Gemini `generateContent` JSON request with inline JPEG image data for
     * multimodal ingredient identification.
     */
    fun buildGeminiVisionIngredientsRequestJson(base64Jpeg: String): String {
        val parts = JsonArray().apply {
            add(JsonObject().apply { addProperty("text", INGREDIENT_VISION_PROMPT) })
            add(
                JsonObject().apply {
                    add(
                        "inline_data",
                        JsonObject().apply {
                            addProperty("mime_type", "image/jpeg")
                            addProperty("data", base64Jpeg)
                        }
                    )
                }
            )
        }
        val userContent = JsonObject().apply {
            addProperty("role", "user")
            add("parts", parts)
        }
        val generationConfig = JsonObject().apply {
            addProperty("temperature", 0.2)
            addProperty("maxOutputTokens", 256)
        }
        return JsonObject().apply {
            add("contents", JsonArray().apply { add(userContent) })
            add("generationConfig", generationConfig)
        }.toString()
    }

    /**
     * Builds an OpenAI-compatible vision `/chat/completions` JSON request with a JPEG data URI.
     */
    fun buildOpenAiVisionIngredientsRequestJson(model: String, base64Jpeg: String): String {
        val contentArray = JsonArray().apply {
            add(
                JsonObject().apply {
                    addProperty("type", "text")
                    addProperty("text", INGREDIENT_VISION_PROMPT)
                }
            )
            add(
                JsonObject().apply {
                    addProperty("type", "image_url")
                    add(
                        "image_url",
                        JsonObject().apply {
                            addProperty("url", "data:image/jpeg;base64,$base64Jpeg")
                        }
                    )
                }
            )
        }
        val userMessage = JsonObject().apply {
            addProperty("role", "user")
            add("content", contentArray)
        }
        return JsonObject().apply {
            addProperty("model", model.trim())
            add("messages", JsonArray().apply { add(userMessage) })
            addProperty("temperature", 0.2)
            addProperty("max_tokens", 256)
        }.toString()
    }

    /**
     * Parses a Gemini / Vision AI JSON array string (including markdown-fenced or prose-wrapped arrays,
     * with bullet/comma fallback) into a clean, deduplicated list of edible ingredient names.
     */
    fun parseDetectedIngredientsJson(rawText: String?): List<String> {
        val text = rawText?.trim().orEmpty()
        if (text.isBlank()) return emptyList()

        // Strip markdown code fences if present
        val cleaned = text
            .replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*```$"), "")
            .trim()

        // 1. Try extracting and parsing a JSON array `[...]`
        val startIdx = cleaned.indexOf('[')
        val endIdx = cleaned.lastIndexOf(']')
        if (startIdx >= 0 && endIdx > startIdx) {
            val arrayCandidate = cleaned.substring(startIdx, endIdx + 1)
            try {
                val parsedEl = JsonParser.parseString(arrayCandidate)
                if (parsedEl.isJsonArray) {
                    val items = mutableListOf<String>()
                    parsedEl.asJsonArray.forEach { el ->
                        when {
                            el.isJsonPrimitive -> items.add(el.asString)
                            el.isJsonObject -> {
                                val obj = el.asJsonObject
                                val name = obj.stringField("name")
                                    ?: obj.stringField("ingredient")
                                    ?: obj.stringField("item")
                                if (!name.isNullOrBlank()) items.add(name)
                            }
                        }
                    }
                    val result = cleanAndDeduplicateIngredients(items)
                    if (result.isNotEmpty()) return result
                }
            } catch (_: Throwable) {
                // Fall through to resilient text parsing
            }
        }

        // 2. Fallback: parse newline/comma-separated plain list
        val fallbackItems = cleaned
            .split('\n', ',', ';')
            .map { it.trim() }
        return cleanAndDeduplicateIngredients(fallbackItems)
    }

    /**
     * Cleans, title-cases, filters out generic non-food labels, and deduplicates ingredient names
     * (including simple singular/plural duplicates like `"Tomato"` vs `"Tomatoes"`).
     */
    fun cleanAndDeduplicateIngredients(rawItems: Iterable<String>): List<String> {
        val seenKeys = LinkedHashSet<String>()
        val result = mutableListOf<String>()

        for (raw in rawItems) {
            val cleaned = raw
                .replace(Regex("^\\s*(?:[-*•]+|\\d+[.):])\\s*"), "")
                .replace(Regex("[\"'`\\[\\]{}()]"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleaned.length < 2 || cleaned.length > 36) continue
            if (cleaned.all { it.isDigit() || !it.isLetterOrDigit() }) continue

            val lower = cleaned.lowercase()
            if (lower in GENERIC_NON_INGREDIENT_LABELS) continue

            val singularKey = singularizeSearchKeyword(lower).ifBlank { lower }
            if (singularKey in GENERIC_NON_INGREDIENT_LABELS) continue
            if (!seenKeys.add(singularKey)) continue

            val titleCased = cleaned.split(" ")
                .filter { it.isNotBlank() }
                .joinToString(" ") { word ->
                    word.lowercase().replaceFirstChar { c ->
                        if (c.isLowerCase()) c.titlecase() else c.toString()
                    }
                }
            result.add(titleCased)
        }
        return result
    }

    /**
     * Extracts known edible ingredient names mentioned inside offline OCR text (e.g., grocery labels).
     */
    fun extractIngredientsFromOcrText(ocrText: String?): List<String> {
        val lower = ocrText?.lowercase().orEmpty()
        if (lower.isBlank()) return emptyList()

        val found = mutableListOf<String>()
        for (keyword in KNOWN_OCR_INGREDIENTS) {
            val pattern = Regex("\\b${Regex.escape(keyword)}\\b")
            if (pattern.containsMatchIn(lower)) {
                found.add(keyword)
            }
        }
        return cleanAndDeduplicateIngredients(found)
    }

    /**
     * Decodes and downscales [imageUri] to fit within 1024px (preserving aspect ratio)
     * and returns a JPEG Base64 string at 80% quality.
     */
    private fun encodeImageUriForVisionBase64(
        context: Context,
        imageUri: Uri
    ): String? {
        val maxDimensionPx = 1024
        val jpegQuality = 80
        return try {
            fun openStream() = context.contentResolver.openInputStream(imageUri)
                ?: if (imageUri.scheme == "file" && !imageUri.path.isNullOrBlank()) {
                    File(imageUri.path!!).takeIf { it.exists() }?.inputStream()
                } else {
                    null
                }

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream()?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

            var sampleSize = 1
            val maxRawDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            while (maxRawDim / (sampleSize * 2) >= maxDimensionPx) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = openStream()?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val maxDecodedDim = maxOf(decoded.width, decoded.height)
            val finalBitmap = if (maxDecodedDim > maxDimensionPx) {
                val scale = maxDimensionPx.toFloat() / maxDecodedDim.toFloat()
                val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val output = ByteArrayOutputStream()
            finalBitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(50, 95), output)
            finalBitmap.recycle()
            Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to encode vision image from $imageUri", t)
            null
        }
    }

    /**
     * Offline fallback using on-device ML Kit Image Labeling + TextRecognition.
     */
    private suspend fun detectIngredientsOfflineWithMlKit(
        context: Context,
        imageUri: Uri
    ): List<String> {
        val inputImage = try {
            InputImage.fromFilePath(context, imageUri)
        } catch (t: Throwable) {
            Log.w(TAG, "ML Kit InputImage.fromFilePath failed for $imageUri", t)
            return emptyList()
        }

        val candidates = mutableListOf<String>()

        // 1. ML Kit Image Labeling
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
        try {
            val labels = labeler.process(inputImage).await()
            labels
                .filter { it.confidence >= 0.55f }
                .sortedByDescending { it.confidence }
                .forEach { label ->
                    candidates.add(label.text)
                }
        } catch (t: Throwable) {
            Log.w(TAG, "Offline ML Kit ImageLabeling failed", t)
        } finally {
            try {
                labeler.close()
            } catch (_: Throwable) {
            }
        }

        // 2. ML Kit OCR TextRecognition (extracts ingredient words from food labels/packages)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val visionText = recognizer.process(inputImage).await()
            candidates.addAll(extractIngredientsFromOcrText(visionText.text))
        } catch (t: Throwable) {
            Log.w(TAG, "Offline ML Kit TextRecognition failed", t)
        } finally {
            try {
                recognizer.close()
            } catch (_: Throwable) {
            }
        }

        return cleanAndDeduplicateIngredients(candidates)
    }

    /**
     * Searches both the local cookbook ([RecipeRepository]) and the online Global Menu
     * (TheMealDB `filter.php?i={ingredient}` queried in parallel for up to the top 5 detected
     * ingredients), merges and deduplicates dishes, and ranks them by the highest number of
     * matched ingredients first.
     */
    suspend fun searchGlobalMenuByIngredients(
        context: Context,
        ingredients: List<String>
    ): List<IngredientMatchResult> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val cleaned = cleanAndDeduplicateIngredients(ingredients)
        if (cleaned.isEmpty()) return@withContext emptyList()

        val localRecipes = RecipeRepository.getAllRecipes(appContext)
        val halalOnly = UserPreferencesManager.getDietaryMode(appContext)
            .equals("Halal", ignoreCase = true)

        val onlineByIngredient: Map<String, List<Recipe>> = if (isNetworkAvailable(appContext)) {
            val topIngredients = cleaned.take(5)
            coroutineScope {
                topIngredients.map { ingredient ->
                    async {
                        val meals = searchMealsByMainIngredient(appContext, ingredient)
                        val filtered = if (halalOnly) {
                            meals.filterNot { isNonHalalTitle(it.title) }
                        } else {
                            meals
                        }
                        ingredient to filtered
                    }
                }.awaitAll().toMap()
            }
        } else {
            emptyMap()
        }

        rankIngredientMatches(
            ingredients = cleaned,
            localRecipes = localRecipes,
            onlineRecipesByIngredient = onlineByIngredient
        ).take(24)
    }

    /**
     * Pure, deterministic scorer & merger for multi-ingredient local + Global Menu dish search.
     * Ranks dishes with the highest matched ingredient count first (e.g., `3/4` before `2/4` before `1/4`).
     */
    fun rankIngredientMatches(
        ingredients: List<String>,
        localRecipes: List<Recipe>,
        onlineRecipesByIngredient: Map<String, List<Recipe>>
    ): List<IngredientMatchResult> {
        val normalizedIngredients = cleanAndDeduplicateIngredients(ingredients)
        if (normalizedIngredients.isEmpty()) return emptyList()
        val totalDetected = normalizedIngredients.size

        fun matchesIngredientText(searchableLower: String, ingredient: String): Boolean {
            val lower = ingredient.lowercase()
            if (searchableLower.contains(lower)) return true
            val singular = singularizeSearchKeyword(lower)
            if (singular.length >= 3 && searchableLower.contains(singular)) return true
            // Multi-word ingredient (e.g. "Chicken Breast") matches if all significant words appear
            val words = lower.split(" ").filter { it.length >= 3 }
            return words.size >= 2 && words.all { searchableLower.contains(it) }
        }

        data class MutableMatchEntry(
            val recipe: Recipe,
            val matchedSet: LinkedHashSet<String>,
            val isFromGlobalOnline: Boolean
        )

        val entriesById = LinkedHashMap<String, MutableMatchEntry>()
        val titleToId = HashMap<String, String>()

        // 1. Score local cookbook recipes
        for (recipe in localRecipes) {
            val searchable = buildString {
                append(recipe.title)
                append(' ')
                append(recipe.category)
                append(' ')
                append(recipe.ingredients.joinToString(" "))
            }.lowercase()

            val matched = LinkedHashSet<String>()
            for (ing in normalizedIngredients) {
                if (matchesIngredientText(searchable, ing)) {
                    matched.add(ing)
                }
            }
            if (matched.isNotEmpty()) {
                entriesById[recipe.id] = MutableMatchEntry(
                    recipe = recipe,
                    matchedSet = matched,
                    isFromGlobalOnline = false
                )
                titleToId[recipe.title.trim().lowercase()] = recipe.id
            }
        }

        // 2. Merge & deduplicate online Global Menu meals across all ingredient queries
        for ((queriedIngredient, meals) in onlineRecipesByIngredient) {
            val canonicalIngredient = normalizedIngredients.firstOrNull {
                it.equals(queriedIngredient.trim(), ignoreCase = true) ||
                    singularizeSearchKeyword(it.lowercase()) == singularizeSearchKeyword(queriedIngredient.trim().lowercase())
            } ?: cleanAndDeduplicateIngredients(listOf(queriedIngredient)).firstOrNull()
                ?: continue

            for (meal in meals) {
                val titleKey = meal.title.trim().lowercase()
                val existingId = when {
                    entriesById.containsKey(meal.id) -> meal.id
                    titleToId.containsKey(titleKey) -> titleToId[titleKey]
                    else -> null
                }

                if (existingId != null) {
                    entriesById[existingId]?.matchedSet?.add(canonicalIngredient)
                } else {
                    val matched = LinkedHashSet<String>()
                    matched.add(canonicalIngredient)
                    // Also award matches for other detected ingredients explicitly named in the dish title
                    val titleLower = meal.title.lowercase()
                    for (ing in normalizedIngredients) {
                        if (matchesIngredientText(titleLower, ing)) {
                            matched.add(ing)
                        }
                    }
                    entriesById[meal.id] = MutableMatchEntry(
                        recipe = meal,
                        matchedSet = matched,
                        isFromGlobalOnline = true
                    )
                    titleToId[titleKey] = meal.id
                }
            }
        }

        return entriesById.values
            .map { entry ->
                IngredientMatchResult(
                    recipe = entry.recipe,
                    matchedIngredients = entry.matchedSet.toList(),
                    totalDetected = totalDetected,
                    isFromGlobalOnline = entry.isFromGlobalOnline
                )
            }
            .sortedWith(
                compareByDescending<IngredientMatchResult> { it.matchedIngredients.size }
                    .thenByDescending { it.recipe.isFeatured }
                    .thenBy { it.isFromGlobalOnline }
                    .thenBy { it.recipe.title.lowercase() }
            )
    }

    private fun isNonHalalTitle(title: String): Boolean {
        val lower = title.lowercase()
        return NON_HALAL_KEYWORDS.any { kw -> Regex("\\b${Regex.escape(kw)}\\b").containsMatchIn(lower) }
    }

    /**
     * Fetches a single random full meal from TheMealDB V1 (`random.php`) for one-tap
     * "🎲 Surprise Online Dish" discovery in [ExploreMenuActivity].
     */
    suspend fun fetchRandomOnlineMeal(context: Context): Recipe? = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        if (!isNetworkAvailable(appContext)) return@withContext null

        val savedIds = RecipeRepository.getAllRecipes(appContext)
            .filter { it.isSaved }
            .map { it.id }
            .toSet()
        val existingCategories = RecipeRepository.getAllCategories(appContext)

        try {
            fetchTheMealDbList(
                url = "$THEMEALDB_BASE/random.php",
                fallbackCategory = "Western",
                savedIds = savedIds,
                existingCategories = existingCategories,
                fallbackArea = null
            ).firstOrNull()
        } catch (t: Throwable) {
            Log.w(TAG, "TheMealDB random.php failed", t)
            null
        }
    }

    /**
     * Optional `recipe-api.com` search client (`GET /api/v1/recipes?q={query}`) authenticated via
     * `X-API-Key: ${BuildConfig.RECIPE_API_KEY}`. Automatically returns `emptyList()` when
     * unconfigured, offline, rate-limited (HTTP 429), or on any network error so callers fall back
     * smoothly to TheMealDB and local [RecipeRepository].
     */
    suspend fun searchRecipeApiCom(
        context: Context,
        query: String,
        apiKey: String = BuildConfig.RECIPE_API_KEY
    ): List<Recipe> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val cleanQuery = query.trim()
        val cleanKey = apiKey.trim()
        if (cleanQuery.isBlank() || cleanKey.isBlank() || !isNetworkAvailable(appContext)) {
            return@withContext emptyList()
        }
        val savedIds = RecipeRepository.getAllRecipes(appContext)
            .filter { it.isSaved }
            .map { it.id }
            .toSet()
        val existingCategories = RecipeRepository.getAllCategories(appContext)
        val halalOnly = UserPreferencesManager.getDietaryMode(appContext).equals("Halal", ignoreCase = true)

        fetchRecipeApiComSearch(
            query = cleanQuery,
            apiKey = cleanKey,
            fallbackCategory = "Western",
            savedIds = savedIds,
            existingCategories = existingCategories,
            halalOnly = halalOnly
        )
    }

    private fun fetchRecipeApiComSearch(
        query: String,
        apiKey: String,
        fallbackCategory: String,
        savedIds: Set<String>,
        existingCategories: List<String>,
        halalOnly: Boolean
    ): List<Recipe> {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) return emptyList()
        return try {
            val url = "$RECIPE_API_BASE/recipes?q=${URLEncoder.encode(query, "UTF-8")}"
            val request = Request.Builder()
                .url(url)
                .header("X-API-Key", cleanKey)
                .header("Accept", "application/json")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful || body.isBlank()) {
                    Log.w(TAG, "recipe-api.com search returned HTTP ${response.code} for '$query' (falling back)")
                    return emptyList()
                }
                parseRecipeApiComListJson(
                    json = body,
                    fallbackCategory = fallbackCategory,
                    savedIds = savedIds,
                    existingCategories = existingCategories,
                    halalOnly = halalOnly
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "recipe-api.com search failed for '$query' (falling back)", t)
            emptyList()
        }
    }

    /**
     * Fetches the free no-auth Featured Dinner endpoint (`GET https://recipe-api.com/api/v1/dinner`)
     * for the optional "Featured Dinner" highlight card in [ExploreMenuActivity].
     * Returns `null` safely when offline or if the endpoint is unavailable.
     */
    suspend fun fetchFeaturedDinnerFromRecipeApi(context: Context): Recipe? = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        if (!isNetworkAvailable(appContext)) return@withContext null

        val savedIds = RecipeRepository.getAllRecipes(appContext)
            .filter { it.isSaved }
            .map { it.id }
            .toSet()
        val existingCategories = RecipeRepository.getAllCategories(appContext)
        val halalOnly = UserPreferencesManager.getDietaryMode(appContext).equals("Halal", ignoreCase = true)

        try {
            val request = Request.Builder()
                .url("$RECIPE_API_BASE/dinner")
                .header("Accept", "application/json")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful || body.isBlank()) {
                    Log.w(TAG, "recipe-api.com /dinner returned HTTP ${response.code}")
                    return@withContext null
                }
                parseRecipeApiComSingleJson(
                    json = body,
                    fallbackCategory = "Western",
                    savedIds = savedIds,
                    existingCategories = existingCategories,
                    halalOnly = halalOnly
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "recipe-api.com /dinner fetch failed", t)
            null
        }
    }

    /**
     * Parses a `recipe-api.com` list JSON response (`{ "data": [...] }`, `{ "recipes": [...] }`,
     * `{ "results": [...] }`, or a top-level JSON array) into app [Recipe] objects.
     */
    fun parseRecipeApiComListJson(
        json: String,
        fallbackCategory: String = "Western",
        savedIds: Set<String> = emptySet(),
        existingCategories: List<String> = RecipeRepository.DEFAULT_CATEGORIES,
        halalOnly: Boolean = false
    ): List<Recipe> {
        return try {
            val parsed = JsonParser.parseString(json)
            val itemsArray: JsonArray = when {
                parsed.isJsonArray -> parsed.asJsonArray
                parsed.isJsonObject -> {
                    val obj = parsed.asJsonObject
                    val candidate = obj.get("data")
                        ?: obj.get("recipes")
                        ?: obj.get("results")
                    when {
                        candidate != null && candidate.isJsonArray -> candidate.asJsonArray
                        candidate != null && candidate.isJsonObject -> JsonArray().apply { add(candidate.asJsonObject) }
                        obj.has("name") || obj.has("title") -> JsonArray().apply { add(obj) }
                        else -> return emptyList()
                    }
                }
                else -> return emptyList()
            }

            val results = mutableListOf<Recipe>()
            for (i in 0 until itemsArray.size()) {
                val el = itemsArray[i]
                if (!el.isJsonObject) continue
                val recipe = parseRecipeApiComObject(
                    obj = el.asJsonObject,
                    fallbackCategory = fallbackCategory,
                    savedIds = savedIds,
                    existingCategories = existingCategories,
                    halalOnly = halalOnly
                )
                if (recipe != null) {
                    results.add(recipe)
                }
            }
            results
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to parse recipe-api.com list JSON", t)
            emptyList()
        }
    }

    /**
     * Parses a single `recipe-api.com` recipe payload (e.g., `/api/v1/dinner` or `/api/v1/recipes/{id}`).
     */
    fun parseRecipeApiComSingleJson(
        json: String,
        fallbackCategory: String = "Western",
        savedIds: Set<String> = emptySet(),
        existingCategories: List<String> = RecipeRepository.DEFAULT_CATEGORIES,
        halalOnly: Boolean = false
    ): Recipe? {
        return try {
            val parsed = JsonParser.parseString(json)
            if (!parsed.isJsonObject) return null
            val root = parsed.asJsonObject
            val recipeObj = when {
                root.get("data")?.isJsonObject == true -> root.getAsJsonObject("data")
                root.get("recipe")?.isJsonObject == true -> root.getAsJsonObject("recipe")
                root.get("data")?.isJsonArray == true ->
                    root.getAsJsonArray("data").firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
                else -> root
            } ?: return null

            parseRecipeApiComObject(
                obj = recipeObj,
                fallbackCategory = fallbackCategory,
                savedIds = savedIds,
                existingCategories = existingCategories,
                halalOnly = halalOnly
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to parse recipe-api.com single recipe JSON", t)
            null
        }
    }

    private fun parseRecipeApiComObject(
        obj: JsonObject,
        fallbackCategory: String,
        savedIds: Set<String>,
        existingCategories: List<String>,
        halalOnly: Boolean
    ): Recipe? {
        val name = obj.stringField("name") ?: obj.stringField("title") ?: return null
        val rawId = obj.stringField("id")
            ?: obj.stringField("slug")
            ?: name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        val recipeId = "recipeapi_$rawId"

        val rawDescription = obj.stringField("description") ?: obj.stringField("summary")
        val rawCategory = extractFlexibleString(obj.get("category")) ?: fallbackCategory
        val rawCuisine = extractFlexibleString(obj.get("cuisine"))

        val ingredients = parseRecipeApiIngredients(obj.get("ingredients"))
        val instructions = parseRecipeApiInstructions(obj.get("instructions") ?: obj.get("steps"))

        // Respect Halal dietary preference if non-halal ingredients are present
        if (halalOnly) {
            val combinedText = buildString {
                append(name).append(' ')
                append(rawDescription.orEmpty()).append(' ')
                append(ingredients.joinToString(" "))
            }.lowercase()
            val nonHalalRegex = Regex("\\b(pork|bacon|ham|prosciutto|pancetta|lard|wine|beer|rum|vodka|whiskey|bourbon|sake|brandy|liqueur)\\b")
            if (nonHalalRegex.containsMatchIn(combinedText)) {
                return null
            }
        }

        val caloriesText = extractRecipeApiCalories(obj)
        val prepTimeText = extractRecipeApiTime(obj)
        val validatedCategory = resolveOnlineDishCategory(
            title = name,
            rawCategory = rawCategory,
            area = rawCuisine,
            existingCategories = existingCategories
        ).category

        val imageUrl = obj.stringField("image_url")
            ?: obj.stringField("image")
            ?: obj.stringField("photo_url")
            ?: obj.stringField("thumbnail")

        val finalDescription = rawDescription
            ?: listOfNotNull(rawCuisine, rawCategory).joinToString(" • ").ifBlank { "Curated recipe • Recipe API" }

        return Recipe(
            id = recipeId,
            title = name,
            category = validatedCategory,
            prepTime = prepTimeText,
            calories = caloriesText,
            rating = "4.8",
            chefName = rawCuisine?.let { "$it Chef" } ?: "Recipe API Chef",
            description = finalDescription,
            ingredients = ingredients.ifEmpty { listOf("Fresh $rawCategory ingredients") },
            steps = instructions.ifEmpty { listOf("1. Prepare ingredients and cook $name according to taste.") },
            imageUri = imageUrl,
            drawableResId = R.drawable.img_food_placeholder,
            isSaved = savedIds.contains(recipeId),
            country = formatAreaWithFlag(rawCuisine)
        )
    }

    private fun extractFlexibleString(element: com.google.gson.JsonElement?): String? {
        if (element == null || element.isJsonNull) return null
        return when {
            element.isJsonPrimitive -> element.asString.trim().ifBlank { null }
            element.isJsonArray -> element.asJsonArray
                .mapNotNull { extractFlexibleString(it) }
                .firstOrNull()
            element.isJsonObject -> {
                val obj = element.asJsonObject
                obj.stringField("name") ?: obj.stringField("label") ?: obj.stringField("title")
            }
            else -> null
        }
    }

    private fun extractRecipeApiCalories(obj: JsonObject): String {
        val nutrition = obj.get("nutrition")?.takeIf { it.isJsonObject }?.asJsonObject
        val perServing = nutrition?.get("per_serving")?.takeIf { it.isJsonObject }?.asJsonObject
        val rawCal = perServing?.get("calories")
            ?: nutrition?.get("calories")
            ?: obj.get("calories")

        if (rawCal != null && rawCal.isJsonPrimitive) {
            val text = rawCal.asString.trim()
            if (text.isNotBlank()) {
                val numeric = text.toDoubleOrNull()
                return if (numeric != null && numeric > 0) {
                    "${numeric.toInt()} kcal"
                } else if (text.contains("kcal", ignoreCase = true) || text.contains("cal", ignoreCase = true)) {
                    text
                } else {
                    "$text kcal"
                }
            }
        }
        return "450 kcal"
    }

    private fun extractRecipeApiTime(obj: JsonObject): String {
        val meta = obj.get("meta")?.takeIf { it.isJsonObject }?.asJsonObject
        val candidates = listOf(
            obj.get("total_time"),
            obj.get("prep_time"),
            obj.get("cook_time"),
            meta?.get("total_time"),
            meta?.get("total_time_minutes"),
            meta?.get("prep_time_minutes")
        )
        for (el in candidates) {
            if (el == null || el.isJsonNull || !el.isJsonPrimitive) continue
            val text = el.asString.trim()
            if (text.isBlank()) continue
            val minutes = text.toIntOrNull()
            if (minutes != null && minutes > 0) {
                return "$minutes min"
            }
            return text
        }
        return "30 min"
    }

    private fun parseRecipeApiIngredients(element: com.google.gson.JsonElement?): List<String> {
        if (element == null || element.isJsonNull) return emptyList()
        val result = mutableListOf<String>()

        fun collectItem(item: com.google.gson.JsonElement) {
            if (item.isJsonNull) return
            when {
                item.isJsonPrimitive -> {
                    val line = item.asString.trim()
                    if (line.isNotBlank()) result.add(line)
                }
                item.isJsonObject -> {
                    val o = item.asJsonObject
                    // Handle grouped ingredients: { "group": "...", "items": [...] } or { "ingredients": [...] }
                    val nested = o.get("items") ?: o.get("ingredients")
                    if (nested != null && nested.isJsonArray) {
                        nested.asJsonArray.forEach { collectItem(it) }
                        return
                    }
                    val fullText = o.stringField("text") ?: o.stringField("original") ?: o.stringField("display")
                    if (!fullText.isNullOrBlank()) {
                        result.add(fullText)
                        return
                    }
                    val qty = o.stringField("quantity") ?: o.stringField("amount")
                    val unit = o.stringField("unit")
                    val name = o.stringField("name") ?: o.stringField("ingredient")
                    val prep = o.stringField("preparation") ?: o.stringField("notes")
                    val mainPart = listOfNotNull(qty, unit, name).joinToString(" ").trim()
                    val formatted = if (!prep.isNullOrBlank() && mainPart.isNotBlank()) {
                        "$mainPart ($prep)"
                    } else {
                        mainPart
                    }
                    if (formatted.isNotBlank()) result.add(formatted)
                }
            }
        }

        if (element.isJsonArray) {
            element.asJsonArray.forEach { collectItem(it) }
        } else if (element.isJsonPrimitive) {
            element.asString.lines().map { it.trim() }.filter { it.isNotBlank() }.forEach { result.add(it) }
        }
        return result
    }

    private fun parseRecipeApiInstructions(element: com.google.gson.JsonElement?): List<String> {
        if (element == null || element.isJsonNull) return emptyList()
        val rawSteps = mutableListOf<String>()

        fun collectStep(item: com.google.gson.JsonElement) {
            if (item.isJsonNull) return
            when {
                item.isJsonPrimitive -> {
                    val text = item.asString.trim()
                    if (text.isNotBlank()) rawSteps.add(text)
                }
                item.isJsonObject -> {
                    val o = item.asJsonObject
                    val nested = o.get("steps") ?: o.get("instructions")
                    if (nested != null && nested.isJsonArray) {
                        nested.asJsonArray.forEach { collectStep(it) }
                        return
                    }
                    val text = o.stringField("instruction")
                        ?: o.stringField("text")
                        ?: o.stringField("description")
                        ?: o.stringField("step")
                    if (!text.isNullOrBlank()) rawSteps.add(text)
                }
            }
        }

        when {
            element.isJsonArray -> element.asJsonArray.forEach { collectStep(it) }
            element.isJsonPrimitive -> return parseInstructionsToSteps(element.asString)
        }

        return rawSteps.mapIndexed { idx, step ->
            val cleaned = step.replace(Regex("^\\d+[.):\\-]?\\s*"), "").trim()
            "${idx + 1}. $cleaned"
        }
    }

    /**
     * Global AI Chef endpoint using Google's Gemini Developer REST API (`gemini-3.5-flash-lite`),
     * with seamless fallback to [LocalGemmaChefEngine] / [CookingCoachAiEngine] when the API key
     * is blank, offline, or if the network call fails.
     */
    suspend fun askGeminiGlobalChef(
        context: Context,
        userPrompt: String,
        selectedCountry: String = "All"
    ): String {
        return askGeminiGlobalChefWithSource(context, userPrompt, selectedCountry).first
    }

    /**
     * Same as [askGeminiGlobalChef], also returning whether the response came from online Gemini API.
     */
    suspend fun askGeminiGlobalChefWithSource(
        context: Context,
        userPrompt: String,
        selectedCountry: String = "All"
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val dietaryMode = UserPreferencesManager.getDietaryMode(appContext)
        val existingCategories = RecipeRepository.getAllCategories(appContext)
        val buildKey = BuildConfig.GEMINI_API_KEY.trim()
        val profileGeminiKey = if (
            UserPreferencesManager.getCustomApiProvider(appContext) == UserPreferencesManager.PROVIDER_GEMINI &&
            UserPreferencesManager.hasCustomApiKey(appContext)
        ) {
            UserPreferencesManager.getCustomApiKey(appContext).trim()
        } else {
            ""
        }
        val activeGeminiKey = buildKey.ifBlank { profileGeminiKey }

        if (activeGeminiKey.isNotBlank() && isNetworkAvailable(appContext)) {
            val url = "$GEMINI_ENDPOINT_BASE?key=${URLEncoder.encode(activeGeminiKey, "UTF-8")}"
            val languageLabel = UserPreferencesManager.getAppLanguageLabel(appContext)
            val payload = buildGeminiRequestJson(
                userPrompt = userPrompt,
                dietaryMode = dietaryMode,
                existingCategories = existingCategories,
                selectedCountry = selectedCountry,
                responseLanguageLabel = languageLabel
            )
            try {
                val request = Request.Builder()
                    .url(url)
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (response.isSuccessful && body.isNotBlank()) {
                        val parsedReply = parseGeminiResponseJson(body)
                        if (!parsedReply.isNullOrBlank()) {
                            return@withContext Pair(parsedReply, true)
                        }
                    } else {
                        Log.w(TAG, "Gemini REST API returned HTTP ${response.code}; falling back offline.")
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Gemini REST API call failed; falling back to local AI coach.", t)
            }
        }

        // Seamless offline / local AI fallback (LocalGemmaChefEngine -> CookingCoachAiEngine)
        val localReply = LocalGemmaChefEngine.generateGlobalReply(
            context = appContext,
            rawQuery = userPrompt,
            availableRecipes = RecipeRepository.getAllRecipes(appContext),
            selectedCountry = selectedCountry
        )
        Pair(localReply.message, false)
    }

    /**
     * Builds the Gemini `generateContent` JSON request payload without deprecated fields.
     * Instructs Gemini to honor the user's exact requested dish name & chosen country, check
     * existing app categories FIRST, and only propose a clean new category if none fit.
     */
    fun buildGeminiRequestJson(
        userPrompt: String,
        dietaryMode: String,
        existingCategories: List<String> = RecipeRepository.DEFAULT_CATEGORIES,
        selectedCountry: String = "All",
        responseLanguageLabel: String = "English"
    ): String {
        val categoriesJoined = existingCategories.joinToString(", ")
        val countryDirective = if (selectedCountry.isNotBlank() && !selectedCountry.equals("All", ignoreCase = true)) {
            "The user selected the country/cuisine filter: $selectedCountry. Make the dish authentic to $selectedCountry unless the user explicitly asks for a different country in their message. "
        } else {
            "Strictly match the dish name and country/cuisine the user asks for. "
        }
        val languageDirective =
            "Respond in ${responseLanguageLabel.ifBlank { "English" }} for the dish ingredients and steps (keep the exact English field labels Title:, Category:, Country:, Prep Time:, Calories:, Image Search:, Ingredients:, Steps: so the app can parse them). "

        val systemText =
            "You are Chef Dianne, a helpful, logical culinary assistant inside an Android recipe app. " +
                "Respect the user's dietary preference: $dietaryMode. " +
                countryDirective +
                languageDirective +
                "Always reply concisely with ONE specific dish matching the user's requested dish name & country using this exact plain structure (no extra intro sentences before Title):\n" +
                "Title: <Exact Dish Name requested by the user>\n" +
                "Category: <CHECK THESE EXISTING CATEGORIES FIRST: [$categoriesJoined]. Pick an exact existing category name whenever it fits. ONLY if none of those fit, output a clean 1-2 word specialty category name such as Dumplings, Dim Sum, Seafood, Pasta, Mexican, Noodles, Soup, BBQ, Korean, Indian, Vegetarian. Never use Healthy unless it is a salad, light bowl, or genuinely health-focused dish.>\n" +
                "Country: <Origin country matching the user's request, e.g. Malaysia, China, Japan, Italy, India, USA>\n" +
                "Prep Time: <e.g. 25 Mins>\n" +
                "Calories: <e.g. 420 kcal>\n" +
                "Image Search: <2-4 simple English words naming the exact dish for photo search, e.g. Malaysian Nasi Lemak>\n" +
                "Ingredients:\n- <ingredient 1>\n- <ingredient 2>\n" +
                "Steps:\n1. <step 1>\n2. <step 2>"

        val root = JsonObject().apply {
            add(
                "system_instruction",
                JsonObject().apply {
                    add(
                        "parts",
                        JsonArray().apply {
                            add(JsonObject().apply { addProperty("text", systemText) })
                        }
                    )
                }
            )
            add(
                "contents",
                JsonArray().apply {
                    add(
                        JsonObject().apply {
                            addProperty("role", "user")
                            add(
                                "parts",
                                JsonArray().apply {
                                    add(JsonObject().apply { addProperty("text", userPrompt.trim()) })
                                }
                            )
                        }
                    )
                }
            )
        }
        return root.toString()
    }

    /**
     * Parses `candidates[0].content.parts[0].text` from a Gemini REST response JSON string.
     */
    fun parseGeminiResponseJson(json: String): String? {
        return try {
            val root = JsonParser.parseString(json).asJsonObject
            val candidates = root.getAsJsonArray("candidates") ?: return null
            if (candidates.size() == 0) return null
            val content = candidates[0].asJsonObject.getAsJsonObject("content") ?: return null
            val parts = content.getAsJsonArray("parts") ?: return null
            val builder = StringBuilder()
            for (i in 0 until parts.size()) {
                val text = parts[i].asJsonObject.get("text")?.asString
                if (!text.isNullOrBlank()) {
                    if (builder.isNotEmpty()) builder.append("\n")
                    builder.append(text.trim())
                }
            }
            builder.toString().trim().ifBlank { null }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Parses a TheMealDB JSON payload (`search.php`, `filter.php`, or `lookup.php`) into [Recipe] objects.
     */
    fun parseTheMealDbJson(
        json: String,
        fallbackCategory: String = "Western",
        savedIds: Set<String> = emptySet(),
        existingCategories: List<String> = RecipeRepository.DEFAULT_CATEGORIES,
        fallbackArea: String? = null
    ): List<Recipe> {
        return try {
            val root = JsonParser.parseString(json).asJsonObject
            val mealsElement = root.get("meals")
            if (mealsElement == null || mealsElement.isJsonNull || !mealsElement.isJsonArray) {
                return emptyList()
            }

            val meals = mealsElement.asJsonArray
            val results = mutableListOf<Recipe>()
            for (i in 0 until meals.size()) {
                val meal = meals[i].asJsonObject
                val idMeal = meal.stringField("idMeal") ?: continue
                val title = meal.stringField("strMeal") ?: continue
                val rawCategory = meal.stringField("strCategory") ?: fallbackCategory
                val area = meal.stringField("strArea") ?: fallbackArea
                val validatedCategory = resolveOnlineDishCategory(
                    title = title,
                    rawCategory = rawCategory,
                    area = area,
                    existingCategories = existingCategories
                ).category
                val thumbUrl = meal.stringField("strMealThumb")
                val rawInstructions = meal.stringField("strInstructions")

                val ingredients = mutableListOf<String>()
                for (n in 1..20) {
                    val ing = meal.stringField("strIngredient$n")
                    if (!ing.isNullOrBlank()) {
                        val measure = meal.stringField("strMeasure$n").orEmpty()
                        val combined = "$measure $ing".trim().replace(Regex("\\s+"), " ")
                        if (combined.isNotBlank()) {
                            ingredients.add(combined)
                        }
                    }
                }
                if (ingredients.isEmpty()) {
                    ingredients.add("Fresh $rawCategory ingredients (tap dish to load full list)")
                }

                val steps = parseInstructionsToSteps(rawInstructions)
                val recipeId = "mealdb_$idMeal"

                results.add(
                    Recipe(
                        id = recipeId,
                        title = title,
                        category = validatedCategory,
                        prepTime = "25-35 min",
                        calories = "450 kcal",
                        rating = "4.8",
                        chefName = area ?: "World Chef",
                        description = "${area ?: "International"} • $rawCategory",
                        ingredients = ingredients,
                        steps = steps,
                        imageUri = thumbUrl,
                        drawableResId = R.drawable.img_food_placeholder,
                        isSaved = savedIds.contains(recipeId),
                        country = formatAreaWithFlag(area)
                    )
                )
            }
            results
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to parse TheMealDB JSON", t)
            emptyList()
        }
    }

    /**
     * Parses a TheCocktailDB JSON payload (`search.php`, `filter.php`, or `lookup.php`) into
     * [Recipe] objects with `drinkdb_` IDs, real drink photos, ingredients, and preparation steps.
     * Respects [halalOnly] by filtering out alcoholic drinks when Halal dietary mode is active.
     */
    fun parseTheCocktailDbJson(
        json: String,
        fallbackCategory: String = "Drinks",
        savedIds: Set<String> = emptySet(),
        existingCategories: List<String> = RecipeRepository.DEFAULT_CATEGORIES,
        halalOnly: Boolean = false,
        knownNonAlcoholic: Boolean = false
    ): List<Recipe> {
        return try {
            val root = JsonParser.parseString(json).asJsonObject
            val drinksElement = root.get("drinks")
            // TheCocktailDB returns null OR string "no data found" when empty
            if (drinksElement == null || drinksElement.isJsonNull || !drinksElement.isJsonArray) {
                return emptyList()
            }

            val alcoholNameSignals = listOf(
                "whiskey", "whisky", "vodka", "rum", "gin", "tequila", "bourbon",
                "brandy", "cognac", "scotch", "wine", "beer", "champagne", "prosecco",
                "liqueur", "martini", "margarita", "negroni", "daiquiri", "absinthe",
                "amaretto", "bailey", "kahlua", "sake", "soju", "mezcal", "aperol",
                "campari", "schnapps", "jager", "irish coffee", "long island"
            )

            val drinks = drinksElement.asJsonArray
            val results = mutableListOf<Recipe>()
            for (i in 0 until drinks.size()) {
                val drink = drinks[i].asJsonObject
                val idDrink = drink.stringField("idDrink") ?: continue
                val title = drink.stringField("strDrink") ?: continue
                val rawCategory = drink.stringField("strCategory") ?: fallbackCategory
                val alcoholicLabel = drink.stringField("strAlcoholic")
                val glass = drink.stringField("strGlass")
                val thumbUrl = drink.stringField("strDrinkThumb")
                val rawInstructions = drink.stringField("strInstructions")

                val lowerTitle = title.lowercase()
                val isExplicitNonAlcoholic = knownNonAlcoholic ||
                    alcoholicLabel.equals("Non alcoholic", ignoreCase = true) ||
                    alcoholicLabel.equals("Non-Alcoholic", ignoreCase = true)

                if (halalOnly) {
                    val isExplicitAlcoholic = alcoholicLabel.equals("Alcoholic", ignoreCase = true)
                    val titleHasAlcohol = !lowerTitle.contains("virgin") &&
                        !lowerTitle.contains("non-alcoholic") &&
                        !lowerTitle.contains("mocktail") &&
                        alcoholNameSignals.any { lowerTitle.contains(it) }
                    if (isExplicitAlcoholic || titleHasAlcohol || (!isExplicitNonAlcoholic && alcoholicLabel.isNullOrBlank())) {
                        continue
                    }
                }

                val validatedCategory = resolveOnlineDishCategory(
                    title = title,
                    rawCategory = rawCategory,
                    area = null,
                    existingCategories = existingCategories,
                    isDrinkSource = true
                ).category

                val ingredients = mutableListOf<String>()
                for (n in 1..15) {
                    val ing = drink.stringField("strIngredient$n")
                    if (!ing.isNullOrBlank()) {
                        val measure = drink.stringField("strMeasure$n").orEmpty()
                        val combined = "$measure $ing".trim().replace(Regex("\\s+"), " ")
                        if (combined.isNotBlank()) {
                            ingredients.add(combined)
                        }
                    }
                }
                if (ingredients.isEmpty()) {
                    ingredients.add("Fresh $rawCategory ingredients (tap drink to load full recipe)")
                }

                val steps = parseInstructionsToSteps(rawInstructions, isDrink = true)
                val recipeId = "drinkdb_$idDrink"

                val badgeCountry = when {
                    isExplicitNonAlcoholic -> "🥤 Non-Alcoholic"
                    validatedCategory.equals("Coffee", ignoreCase = true) -> "☕ Cafe Drink"
                    alcoholicLabel.equals("Optional alcohol", ignoreCase = true) -> "🥤 Optional Alcohol"
                    alcoholicLabel.equals("Alcoholic", ignoreCase = true) -> "🍹 Beverage"
                    else -> "🥤 Drink"
                }

                val descParts = listOfNotNull(
                    alcoholicLabel ?: if (isExplicitNonAlcoholic) "Non-Alcoholic" else null,
                    rawCategory,
                    glass
                ).distinct()

                results.add(
                    Recipe(
                        id = recipeId,
                        title = title,
                        category = validatedCategory,
                        prepTime = "5-10 min",
                        calories = "180 kcal",
                        rating = "4.8",
                        chefName = glass ?: "Barista",
                        description = descParts.joinToString(" • ").ifBlank { "Refreshing Drink" },
                        ingredients = ingredients,
                        steps = steps,
                        imageUri = thumbUrl,
                        drawableResId = R.drawable.photo_coffee,
                        isSaved = savedIds.contains(recipeId),
                        country = badgeCountry
                    )
                )
            }
            results
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to parse TheCocktailDB JSON", t)
            emptyList()
        }
    }

    /**
     * Validates an online (TheMealDB / TheCocktailDB) dish or drink category by checking
     * [existingCategories] FIRST:
     * 1. Enforces core dish-type validators (`Burger`, `Pizza`, `Coffee`, `Dessert`, `Breakfast`).
     * 2. Routes beverages/drinks cleanly into `Coffee` (coffee/tea/cocoa/matcha) or `Drinks`
     *    (reusing existing `Drinks` if present, or marking `isNewCategory = true` to auto-create it!).
     * 3. For specialty categories (`Seafood`, `Pasta`, `Vegetarian`, `Vegan`, `Lamb`, `Goat`),
     *    reuses existing if present or marks `isNewCategory = true`.
     * 4. Otherwise resolves cleanly into an existing category (`Asian` / `Western` / `Healthy`).
     */
    fun resolveOnlineDishCategory(
        title: String,
        rawCategory: String,
        area: String? = null,
        existingCategories: List<String> = RecipeRepository.DEFAULT_CATEGORIES,
        isDrinkSource: Boolean = false
    ): ValidatedCategoryResult {
        val t = title.lowercase()
        val c = rawCategory.trim().lowercase()

        // 0. Dedicated drink source (TheCocktailDB) or explicit Drinks category
        if (isDrinkSource || c == "drinks" || c == "drink" || c == "shake" || c == "soft drink" ||
            c == "ordinary drink" || c == "cocktail" || c == "cocoa" || c == "coffee / tea" ||
            c == "punch / party drink"
        ) {
            val isCoffeeOrTea = c.contains("coffee") || c.contains("tea") || c.contains("cocoa") ||
                listOf("coffee", "espresso", "latte", "cappuccino", "macchiato", "americano", "mocha", "tea", "chai", "matcha", "cocoa", "chocolate")
                    .any { t.contains(it) }
            val desired = if (isCoffeeOrTea) "Coffee" else "Drinks"
            val matched = RecipeRepository.findExistingCategory(existingCategories, desired)
            return if (matched != null) {
                ValidatedCategoryResult(matched, isNewCategory = false)
            } else {
                ValidatedCategoryResult(desired, isNewCategory = true)
            }
        }

        // 1. Strict dish-type check first (e.g. Filet-O-Fish -> Burger, never Seafood)
        val strictMatch = when {
            listOf(
                "burger", "hamburger", "cheeseburger", "big mac", "filet-o-fish",
                "fillet-o-fish", "fishlet", "fish fillet burger", "fish burger",
                "mcchicken", "whopper", "slider", "sliders", "patty", "patties",
                "sandwich", "panini", "hot dog", "sloppy joe"
            ).any { t.contains(it) } -> "Burger"
            listOf("pizza", "calzone", "margherita", "pepperoni", "flatbread").any { t.contains(it) } -> "Pizza"
            listOf(
                "coffee", "espresso", "latte", "cappuccino", "macchiato",
                "americano", "mocha", "frappe", "iced tea", "milk tea", "chai", "matcha"
            ).any { t.contains(it) } -> "Coffee"
            c == "dessert" -> "Dessert"
            c == "breakfast" -> "Breakfast"
            else -> null
        }
        if (strictMatch != null) {
            val existing = RecipeRepository.findExistingCategory(existingCategories, strictMatch) ?: strictMatch
            return ValidatedCategoryResult(existing, isNewCategory = false)
        }

        // 2. Specialty TheMealDB categories that deserve their own category when not already present
        val specialtyFromApi = when (c) {
            "seafood" -> "Seafood"
            "pasta" -> "Pasta"
            "vegetarian" -> "Vegetarian"
            "vegan" -> "Vegan"
            "lamb" -> "Lamb"
            "goat" -> "Goat"
            else -> null
        }
        if (specialtyFromApi != null) {
            val matched = RecipeRepository.findExistingCategory(existingCategories, specialtyFromApi)
            return if (matched != null) {
                ValidatedCategoryResult(matched, isNewCategory = false)
            } else {
                ValidatedCategoryResult(specialtyFromApi, isNewCategory = true)
            }
        }

        // 3. Fallback to standard dish + area mapping (always checks existing categories first)
        val builtIn = resolveAppCategory(title = title, rawCategory = rawCategory, area = area)
        val matched = RecipeRepository.findExistingCategory(existingCategories, builtIn) ?: builtIn
        return ValidatedCategoryResult(matched, isNewCategory = false)
    }

    private fun parseInstructionsToSteps(rawInstructions: String?, isDrink: Boolean = false): List<String> {
        if (rawInstructions.isNullOrBlank()) {
            return listOf(
                if (isDrink) {
                    "1. Tap to load full drink preparation instructions."
                } else {
                    "1. Tap to load full cooking instructions from TheMealDB."
                }
            )
        }
        val normalized = rawInstructions.replace("\r\n", "\n").replace("\r", "\n").trim()
        val lineParts = normalized.split("\n")
            .map { it.trim().replace(Regex("^(STEP\\s*\\d+[:.\\-]?|\\d+[.)])\\s*", RegexOption.IGNORE_CASE), "") }
            .filter { it.length >= 6 }

        val chosen = if (lineParts.size >= 2) {
            lineParts
        } else {
            normalized.split(Regex("(?<=[.!?])\\s+"))
                .map { it.trim() }
                .filter { it.length >= 6 }
        }

        return chosen.take(12).mapIndexed { index, step ->
            "${index + 1}. $step"
        }.ifEmpty {
            listOf("1. $normalized")
        }
    }

    /**
     * Maps any TheMealDB dish (`title` + `strCategory` + `strArea`) into one of the app's
     * 8 built-in culinary categories:
     * `Western`, `Asian`, `Dessert`, `Pizza`, `Burger`, `Coffee`, `Healthy`, `Breakfast`.
     */
    fun resolveAppCategory(
        title: String,
        rawCategory: String,
        area: String? = null
    ): String {
        val t = title.lowercase()
        val c = rawCategory.trim().lowercase()
        val a = area?.trim().orEmpty().lowercase()

        // 1. High-precision dish-type signals from title (e.g., Fish Fillet Burger, Filet-O-Fish, Big Mac, Pizza)
        val burgerSignals = listOf(
            "burger", "hamburger", "cheeseburger", "big mac", "filet-o-fish",
            "fillet-o-fish", "fishlet", "fish fillet burger", "fish burger",
            "mcchicken", "whopper", "slider", "sliders", "patty", "patties",
            "sandwich", "panini", "hot dog", "sloppy joe"
        )
        if (burgerSignals.any { t.contains(it) }) return "Burger"

        val pizzaSignals = listOf("pizza", "calzone", "margherita", "pepperoni", "flatbread")
        if (pizzaSignals.any { t.contains(it) }) return "Pizza"

        val coffeeSignals = listOf(
            "coffee", "espresso", "latte", "cappuccino", "macchiato",
            "americano", "mocha", "frappe", "iced tea", "milk tea", "chai", "matcha"
        )
        if (coffeeSignals.any { t.contains(it) }) return "Coffee"

        // 2. Explicit TheMealDB categories that map directly
        when (c) {
            "dessert" -> return "Dessert"
            "breakfast" -> return "Breakfast"
            "vegetarian", "vegan", "side", "starter" -> return "Healthy"
            "pasta" -> return "Western"
        }

        // 3. Title signals for Dessert / Breakfast / Healthy / Asian
        val savoryPies = listOf(
            "fish pie", "shepherd's pie", "cottage pie", "meat pie", "pot pie",
            "chicken pie", "beef pie", "pork pie", "steak pie", "fish cake", "crab cake"
        )
        val dessertSignals = listOf(
            "cake", "tart", "brownie", "cookie", "pudding", "ice cream",
            "tiramisu", "cheesecake", "mousse", "pastry", "donut", "doughnut",
            "creme brulee", "flan", "fudge", "crumble", "pie"
        )
        if (dessertSignals.any { t.contains(it) } && savoryPies.none { t.contains(it) }) {
            return "Dessert"
        }

        val breakfastSignals = listOf(
            "pancake", "waffle", "omelette", "omelet", "french toast",
            "porridge", "shakshuka", "granola", "breakfast", "eggs benedict"
        )
        if (breakfastSignals.any { t.contains(it) }) return "Breakfast"

        val healthySignals = listOf("salad", "quinoa", "buddha bowl", "smoothie bowl", "avocado bowl")
        if (healthySignals.any { t.contains(it) }) return "Healthy"

        val asianAreas = setOf(
            "japanese", "japan", "chinese", "china", "malaysian", "malaysia",
            "thai", "thailand", "indian", "india", "vietnamese", "vietnam",
            "filipino", "philippines", "korean", "korea", "indonesian", "indonesia",
            "singapore", "singaporean", "taiwan", "taiwanese", "asian"
        )
        val asianSignals = listOf(
            "teriyaki", "ramen", "udon", "pho", "pad thai", "curry", "laksa",
            "nasi", "rendang", "stir-fry", "stir fry", "fried rice", "kung pao",
            "szechuan", "tandoori", "biryani", "tikka", "katsu", "sushi",
            "dumpling", "wonton", "gyoza", "jiaozi", "baozi", "xiaolongbao",
            "satay", "tom yum", "bulgogi", "bibimbap", "dim sum", "noodle",
            "noodles", "massaman", "bento", "handi", "mandi", "samosa",
            "chow mein", "lo mein", "char siu", "mapo tofu", "butter chicken",
            "paneer", "naan", "dal"
        )
        if (a in asianAreas || asianSignals.any { t.contains(it) }) {
            return "Asian"
        }

        // 4. Default for Beef / Chicken / Seafood / Lamb / Pork / Miscellaneous Western dishes
        return "Western"
    }

    /**
     * Validates an AI-proposed category against the dish title, ingredients, origin, and existing
     * app categories.
     * - Strongly typed dishes (Burger, Pizza, Coffee, Dessert, Breakfast) are always validated
     *   against contradictions (e.g. a burger or dumplings will never be misclassified as Healthy).
     * - If the dish matches an existing category (built-in or previously auto-created), reuses it.
     * - If the AI suggests a valid specialty culinary category not yet in [existingCategories]
     *   (e.g. `Dumplings`, `Dim Sum`, `Seafood`, `Mexican`, `Noodles`, `Soup`, `Korean`),
     *   accepts it with `isNewCategory = true` so the app can auto-create it cleanly!
     */
    fun validateAiCategory(
        title: String,
        rawAiCategory: String,
        ingredients: List<String> = emptyList(),
        fallbackPrompt: String = "",
        area: String? = null,
        existingCategories: List<String> = RecipeRepository.DEFAULT_CATEGORIES
    ): ValidatedCategoryResult {
        val combinedText = listOf(title, fallbackPrompt, area.orEmpty()).joinToString(" ").lowercase()
        val ingredientsText = ingredients.joinToString(" ").lowercase()
        val normalizedAiCat = RecipeRepository.normalizeCategoryLabel(rawAiCategory)

        // 1. Hard dish-type validators for core specialized built-in categories
        val strictBuiltIn = when {
            listOf("burger", "hamburger", "cheeseburger", "big mac", "filet-o-fish", "fishlet", "fish burger", "slider", "sandwich")
                .any { combinedText.contains(it) } -> "Burger"
            listOf("pizza", "calzone", "margherita", "pepperoni")
                .any { combinedText.contains(it) } -> "Pizza"
            listOf("coffee", "espresso", "latte", "cappuccino", "americano", "mocha", "matcha", "milk tea")
                .any { combinedText.contains(it) } -> "Coffee"
            listOf("pancake", "waffle", "omelette", "omelet", "french toast", "eggs benedict", "porridge")
                .any { combinedText.contains(it) } -> "Breakfast"
            listOf("cake", "brownie", "cookie", "tiramisu", "cheesecake", "pudding", "ice cream", "mousse", "tart", "creme brulee")
                .any { combinedText.contains(it) } &&
                listOf("fish cake", "rice cake", "crab cake", "fish pie", "meat pie", "pot pie")
                    .none { combinedText.contains(it) } -> "Dessert"
            else -> null
        }

        if (strictBuiltIn != null) {
            return ValidatedCategoryResult(category = strictBuiltIn, isNewCategory = false)
        }

        // 2. Guard against the AI wrongly outputting "Healthy" just because user dietary preference is Healthy
        val isGenuinelyHealthyDish = listOf(
            "salad", "quinoa", "buddha bowl", "smoothie bowl", "avocado",
            "steamed vegetable", "veggie bowl", "detox", "chia", "poke bowl", "grilled vegetable"
        ).any { combinedText.contains(it) } || (
            normalizedAiCat.equals("Healthy", ignoreCase = true) &&
                listOf("pork", "bacon", "fried", "dumpling", "sausage", "cream", "butter", "sugar", "cake", "burger", "pizza")
                    .none { combinedText.contains(it) || ingredientsText.contains(it) }
            )

        if (normalizedAiCat != null) {
            // If AI chose "Healthy" for a non-healthy dish (e.g., pork dumplings), override using smart dish classification
            if (normalizedAiCat.equals("Healthy", ignoreCase = true) && !isGenuinelyHealthyDish) {
                val corrected = resolveSpecialtyOrBuiltInCategory(
                    title = title,
                    fallbackPrompt = fallbackPrompt,
                    area = area,
                    existingCategories = existingCategories
                )
                return corrected
            }

            // Reuse exact or singular/plural-equivalent existing category if present (never duplicate!)
            val matchedExisting = RecipeRepository.findExistingCategory(existingCategories, normalizedAiCat)
            if (matchedExisting != null) {
                return ValidatedCategoryResult(category = matchedExisting, isNewCategory = false)
            }

            // Auto-create valid specialty culinary category not yet in the app!
            val wordCount = normalizedAiCat.split(" ").size
            val looksValidCategory = wordCount in 1..3 &&
                normalizedAiCat.length in 3..24 &&
                !normalizedAiCat.equals(title, ignoreCase = true)
            if (looksValidCategory) {
                return ValidatedCategoryResult(category = normalizedAiCat, isNewCategory = true)
            }
        }

        // 3. No valid AI category supplied -> derive accurate category (auto-creating specialty if clear)
        return resolveSpecialtyOrBuiltInCategory(
            title = title,
            fallbackPrompt = fallbackPrompt,
            area = area,
            existingCategories = existingCategories
        )
    }

    private fun resolveSpecialtyOrBuiltInCategory(
        title: String,
        fallbackPrompt: String,
        area: String?,
        existingCategories: List<String>
    ): ValidatedCategoryResult {
        val text = "$title $fallbackPrompt".lowercase()
        val specialtySuggestion = when {
            listOf("smoothie", "milkshake", "lemonade", "juice", "mocktail", "cocktail", "soda", "lassi", "boba", "bubble tea", "drink", "beverage")
                .any { text.contains(it) } && !text.contains("smoothie bowl") ->
                "Drinks"
            listOf("dumpling", "jiaozi", "gyoza", "wonton", "xiaolongbao", "baozi", "dim sum").any { text.contains(it) } ->
                "Dim Sum"
            listOf("taco", "burrito", "enchilada", "quesadilla", "fajita").any { text.contains(it) } ->
                "Mexican"
            listOf("soup", "broth", "chowder", "stew", "congee").any { text.contains(it) } ->
                "Soup"
            listOf("shrimp", "prawn", "crab", "lobster", "clam", "mussel", "squid", "calamari").any { text.contains(it) } &&
                !text.contains("pasta") && !text.contains("salad") ->
                "Seafood"
            else -> null
        }

        if (specialtySuggestion != null) {
            val existing = RecipeRepository.findExistingCategory(existingCategories, specialtySuggestion)
            return if (existing != null) {
                ValidatedCategoryResult(existing, isNewCategory = false)
            } else {
                ValidatedCategoryResult(specialtySuggestion, isNewCategory = true)
            }
        }

        val builtIn = resolveAppCategory(title = "$title $fallbackPrompt", rawCategory = "", area = area)
        val matched = RecipeRepository.findExistingCategory(existingCategories, builtIn) ?: builtIn
        return ValidatedCategoryResult(matched, isNewCategory = false)
    }

    /**
     * Resolves a human-friendly country badge with flag from an AI Country field, dish title, or prompt.
     */
    fun resolveCountryDisplay(
        rawCountry: String,
        title: String,
        fallbackPrompt: String
    ): String {
        val cleanCountry = rawCountry.replace(Regex("[^A-Za-z ]"), "").trim()
        if (cleanCountry.length in 2..24 && !cleanCountry.equals("International", ignoreCase = true)) {
            return formatAreaWithFlag(cleanCountry)
        }
        val text = "$title $fallbackPrompt".lowercase()
        val inferred = when {
            listOf("china", "chinese", "szechuan", "sichuan", "cantonese", "dim sum", "jiaozi", "baozi", "wonton", "kung pao").any { text.contains(it) } -> "China"
            listOf("japan", "japanese", "teriyaki", "ramen", "sushi", "katsu", "gyoza", "udon", "matcha").any { text.contains(it) } -> "Japan"
            listOf("korea", "korean", "kimchi", "bulgogi", "bibimbap").any { text.contains(it) } -> "Korea"
            listOf("malaysia", "malaysian", "nasi lemak", "laksa", "rendang", "satay").any { text.contains(it) } -> "Malaysia"
            listOf("thai", "thailand", "pad thai", "tom yum", "massaman").any { text.contains(it) } -> "Thailand"
            listOf("india", "indian", "biryani", "tikka", "tandoori", "handi", "paneer", "samosa", "curry").any { text.contains(it) } -> "India"
            listOf("vietnam", "vietnamese", "pho", "banh mi").any { text.contains(it) } -> "Vietnam"
            listOf("italy", "italian", "pasta", "pizza", "risotto", "tiramisu", "carbonara", "alfredo").any { text.contains(it) } -> "Italy"
            listOf("mexico", "mexican", "taco", "burrito", "fajita", "quesadilla").any { text.contains(it) } -> "Mexico"
            listOf("france", "french", "croissant", "ratatouille").any { text.contains(it) } -> "France"
            listOf("greece", "greek", "mediterranean").any { text.contains(it) } -> "Greece"
            else -> null
        }
        return if (inferred != null) formatAreaWithFlag(inferred) else "🌍 International"
    }

    /**
     * Parses, validates, and enriches an AI Chef response with:
     * 1. Checks if a matching dish is ALREADY saved in the user's menu (reusing its existing category!).
     * 2. Validated title (never `"Title"` or markdown headings), ingredients, steps, and origin country
     *    (honoring [selectedCountry] if the user selected a country filter).
     * 3. Validated category (checking existing categories FIRST; flagging a clean new category ONLY
     *    if it does not yet exist in the app).
     * 4. Real dish-matched photo URL via TheMealDB relevance lookup -> Wikipedia food photo lookup,
     *    with title-aware local fallback when offline.
     */
    suspend fun buildValidatedAiRecipe(
        context: Context,
        aiText: String,
        fallbackPrompt: String,
        dietaryMode: String,
        chefName: String,
        selectedCountry: String = "All"
    ): ValidatedAiRecipe = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val allExistingRecipes = RecipeRepository.getAllRecipes(appContext)
        val existingCategories = RecipeRepository.getAllCategories(appContext)
        val parsed = LocalGemmaChefEngine.parseAiSuggestionToRecipe(
            aiText = aiText,
            fallbackPrompt = fallbackPrompt,
            dietaryMode = dietaryMode,
            chefName = chefName,
            existingCategories = existingCategories
        )

        // Respect user's selected country filter when AI left country generic
        val resolvedCountry = if (
            parsed.country.contains("International", ignoreCase = true) &&
            selectedCountry.isNotBlank() &&
            !selectedCountry.equals("All", ignoreCase = true)
        ) {
            formatAreaWithFlag(selectedCountry)
        } else {
            parsed.country
        }

        // Check if this dish is ALREADY saved in the user's menu (check category & avoid duplicates!)
        val desiredCountryForMatch = if (selectedCountry.equals("All", ignoreCase = true)) null else selectedCountry
        val alreadySaved = RecipeRepository.findMatchingSavedRecipe(
            recipes = allExistingRecipes,
            dishTitle = parsed.title,
            desiredCountry = desiredCountryForMatch
        ) ?: RecipeRepository.findMatchingSavedRecipe(
            recipes = allExistingRecipes,
            dishTitle = fallbackPrompt,
            desiredCountry = desiredCountryForMatch
        )

        if (alreadySaved != null) {
            return@withContext ValidatedAiRecipe(
                recipe = alreadySaved,
                isNewCategory = false,
                imageMatchedOnline = !alreadySaved.imageUri.isNullOrBlank(),
                alreadySavedMatch = alreadySaved
            )
        }

        val matchedExistingCategory = RecipeRepository.findExistingCategory(existingCategories, parsed.category)
        val finalCategory = matchedExistingCategory ?: parsed.category
        val isNewCategory = matchedExistingCategory == null
        val imageHint = LocalGemmaChefEngine.extractImageSearchHint(aiText)

        val matchedPhotoUrl = fetchMatchingDishImageUrl(
            context = appContext,
            dishTitle = parsed.title,
            imageSearchHint = imageHint,
            fallbackPrompt = fallbackPrompt
        )

        val finalRecipe = parsed.copy(
            category = finalCategory,
            country = resolvedCountry,
            imageUri = matchedPhotoUrl,
            drawableResId = RecipeRepository.getFallbackDrawableForRecipe(parsed.title, finalCategory)
        )

        ValidatedAiRecipe(
            recipe = finalRecipe,
            isNewCategory = isNewCategory,
            imageMatchedOnline = !matchedPhotoUrl.isNullOrBlank(),
            alreadySavedMatch = null
        )
    }

    /**
     * Searches for a real, verified food photo URL matching [dishTitle]:
     * 1. Queries TheMealDB `search.php?s=...` and validates keyword overlap against `strMeal`.
     * 2. Falls back to Wikipedia MediaWiki `pageimages` API (sorted by search relevance `index`),
     *    filtering out SVG/flags/logos so only real food photography is returned.
     */
    suspend fun fetchMatchingDishImageUrl(
        context: Context,
        dishTitle: String,
        imageSearchHint: String? = null,
        fallbackPrompt: String = ""
    ): String? = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable(context)) return@withContext null

        val queries = buildImageSearchQueries(dishTitle, imageSearchHint, fallbackPrompt)
        if (queries.isEmpty()) return@withContext null

        val dishKeywords = extractMeaningfulFoodWords("$dishTitle ${imageSearchHint.orEmpty()} $fallbackPrompt")
        val looksLikeDrink = isDrinkQuery("$dishTitle ${imageSearchHint.orEmpty()} $fallbackPrompt")

        // 0. For drinks/beverages, check TheCocktailDB first for crisp real drink photography
        if (looksLikeDrink) {
            for (q in queries.take(3)) {
                val drinkThumb = lookupRelevantTheCocktailDbThumb(q, dishKeywords)
                if (!drinkThumb.isNullOrBlank()) {
                    return@withContext drinkThumb
                }
            }
        }

        // 1. Try TheMealDB first (high-resolution curated food photography) with relevance validation
        for (q in queries.take(3)) {
            val mealDbThumb = lookupRelevantTheMealDbThumb(q, dishKeywords)
            if (!mealDbThumb.isNullOrBlank()) {
                return@withContext mealDbThumb
            }
        }

        // 2. Fall back to Wikipedia pageimages API (covers Chinese Dumplings, Nasi Lemak, Matcha, Teh Tarik, etc.)
        for (q in queries.take(3)) {
            val wikiThumb = lookupWikipediaFoodImage(q)
            if (!wikiThumb.isNullOrBlank()) {
                return@withContext wikiThumb
            }
        }

        null
    }

    private fun lookupRelevantTheCocktailDbThumb(query: String, dishKeywords: Set<String>): String? {
        return try {
            val url = "$THECOCKTAILDB_BASE/search.php?s=${URLEncoder.encode(query, "UTF-8")}"
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful || body.isBlank()) return null
                val root = JsonParser.parseString(body).asJsonObject
                val drinksEl = root.get("drinks")
                if (drinksEl == null || drinksEl.isJsonNull || !drinksEl.isJsonArray) return null
                val drinks = drinksEl.asJsonArray
                var bestUrl: String? = null
                var bestScore = 0
                for (i in 0 until drinks.size()) {
                    val drink = drinks[i].asJsonObject
                    val drinkName = drink.stringField("strDrink")?.lowercase().orEmpty()
                    val thumb = drink.stringField("strDrinkThumb") ?: continue
                    val score = dishKeywords.count { kw ->
                        drinkName.contains(kw) || (kw.endsWith("s") && kw.length > 4 && drinkName.contains(kw.dropLast(1)))
                    }
                    if (score > bestScore) {
                        bestScore = score
                        bestUrl = thumb
                    }
                }
                if (bestScore >= 1) bestUrl else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun buildImageSearchQueries(
        dishTitle: String,
        imageSearchHint: String? = null,
        fallbackPrompt: String = ""
    ): List<String> {
        val noiseWords = setOf(
            "quick", "easy", "simple", "best", "homemade", "healthy", "delicious",
            "minute", "minutes", "min", "mins", "15-minute", "10-minute", "20-minute",
            "30-minute", "one-pan", "one", "pan", "skillet", "recipe", "dish", "meal",
            "idea", "special", "style", "classic", "traditional", "authentic", "fresh",
            "with", "and", "in", "for", "my", "from", "the", "a", "an", "of"
        )

        fun cleanQuery(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            return raw.replace(Regex("[^A-Za-z0-9\\s-]"), " ")
                .split(Regex("\\s+"))
                .filter { token ->
                    val lower = token.lowercase()
                    lower.length >= 2 && lower !in noiseWords && !lower.matches(Regex("^\\d+$"))
                }
                .take(4)
                .joinToString(" ")
                .trim()
        }

        val candidates = LinkedHashSet<String>()
        val hintClean = cleanQuery(imageSearchHint)
        if (hintClean.isNotBlank()) candidates.add(hintClean)

        val titleClean = cleanQuery(dishTitle)
        if (titleClean.isNotBlank()) candidates.add(titleClean)

        // Shorter 2-word core dish name (often matches Wikipedia & TheMealDB best)
        val coreWords = titleClean.split(" ").filter { it.isNotBlank() }
        if (coreWords.size >= 2) {
            candidates.add(coreWords.takeLast(2).joinToString(" "))
            candidates.add(coreWords.take(2).joinToString(" "))
        }

        val promptClean = cleanQuery(fallbackPrompt)
        if (promptClean.isNotBlank() && promptClean.split(" ").size <= 4) {
            candidates.add(promptClean)
        }

        return candidates.filter { it.length >= 3 }.toList()
    }

    private fun extractMeaningfulFoodWords(text: String): Set<String> {
        val stopWords = setOf(
            "the", "and", "with", "for", "from", "quick", "easy", "minute", "minutes",
            "healthy", "recipe", "dish", "meal", "dinner", "lunch", "breakfast", "food",
            "homemade", "style", "fresh", "simple", "best", "make", "suggest", "idea"
        )
        return text.lowercase()
            .replace(Regex("[^a-z\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 3 && it !in stopWords }
            .toSet()
    }

    private fun lookupRelevantTheMealDbThumb(query: String, dishKeywords: Set<String>): String? {
        return try {
            val url = "$THEMEALDB_BASE/search.php?s=${URLEncoder.encode(query, "UTF-8")}"
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful || body.isBlank()) return null
                val root = JsonParser.parseString(body).asJsonObject
                val mealsEl = root.get("meals")
                if (mealsEl == null || mealsEl.isJsonNull || !mealsEl.isJsonArray) return null
                val meals = mealsEl.asJsonArray
                var bestUrl: String? = null
                var bestScore = 0
                for (i in 0 until meals.size()) {
                    val meal = meals[i].asJsonObject
                    val mealName = meal.stringField("strMeal")?.lowercase().orEmpty()
                    val thumb = meal.stringField("strMealThumb") ?: continue
                    val score = dishKeywords.count { kw ->
                        mealName.contains(kw) || (kw.endsWith("s") && kw.length > 4 && mealName.contains(kw.dropLast(1)))
                    }
                    if (score > bestScore) {
                        bestScore = score
                        bestUrl = thumb
                    }
                }
                if (bestScore >= 1) bestUrl else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun lookupWikipediaFoodImage(query: String): String? {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url =
                "$WIKIPEDIA_API_BASE?action=query&generator=search&gsrsearch=$encoded" +
                    "&gsrlimit=5&prop=pageimages&piprop=thumbnail&pithumbsize=800&format=json"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "CookingRecipeUI/1.0 (Android App)")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful || body.isBlank()) return null
                parseWikipediaBestPhotoUrl(body)
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Extracts the highest-ranked food photo thumbnail URL from a Wikipedia `pageimages` JSON payload.
     */
    fun parseWikipediaBestPhotoUrl(json: String): String? {
        return try {
            val root = JsonParser.parseString(json).asJsonObject
            val queryObj = root.getAsJsonObject("query") ?: return null
            val pagesObj = queryObj.getAsJsonObject("pages") ?: return null

            val rankedPages = pagesObj.entrySet()
                .mapNotNull { (_, value) -> if (value.isJsonObject) value.asJsonObject else null }
                .sortedBy { it.get("index")?.asInt ?: Int.MAX_VALUE }

            val badImageTokens = listOf(".svg", "flag_of", "map_", "locator", "logo", "icon", "coat_of_arms", "emblem")
            for (page in rankedPages) {
                val thumb = page.getAsJsonObject("thumbnail") ?: continue
                val src = thumb.stringField("source") ?: continue
                val lowerSrc = src.lowercase()
                val isPhoto = lowerSrc.startsWith("https://") &&
                    (lowerSrc.contains(".jpg") || lowerSrc.contains(".jpeg") || lowerSrc.contains(".png") || lowerSrc.contains(".webp"))
                if (isPhoto && badImageTokens.none { lowerSrc.contains(it) }) {
                    return src
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun formatAreaWithFlag(area: String?): String {
        val clean = area?.trim().orEmpty()
        if (clean.isBlank()) return "🌍 International"
        val flag = when (clean.lowercase()) {
            "italian", "italy" -> "🇮🇹"
            "japanese", "japan" -> "🇯🇵"
            "chinese", "china" -> "🇨🇳"
            "malaysian", "malaysia" -> "🇲🇾"
            "thai", "thailand" -> "🇹🇭"
            "indian", "india" -> "🇮🇳"
            "american", "usa", "united states" -> "🇺🇸"
            "british", "uk", "united kingdom" -> "🇬🇧"
            "french", "france" -> "🇫🇷"
            "mexican", "mexico" -> "🇲🇽"
            "greek", "greece" -> "🇬🇷"
            "spanish", "spain" -> "🇪🇸"
            "turkish", "turkey" -> "🇹🇷"
            "vietnamese", "vietnam" -> "🇻🇳"
            "korean", "korea", "south korea" -> "🇰🇷"
            "indonesian", "indonesia" -> "🇮🇩"
            "filipino", "philippines" -> "🇵🇭"
            "norwegian", "norway" -> "🇳🇴"
            "argentinian", "argentina" -> "🇦🇷"
            "australian", "australia" -> "🇦🇺"
            "canadian", "canada" -> "🇨🇦"
            "irish", "ireland" -> "🇮🇪"
            "jamaican", "jamaica" -> "🇯🇲"
            "moroccan", "morocco" -> "🇲🇦"
            "polish", "poland" -> "🇵🇱"
            "portuguese", "portugal" -> "🇵🇹"
            "dutch", "netherlands" -> "🇳🇱"
            "egyptian", "egypt" -> "🇪🇬"
            "tunisian", "tunisia" -> "🇹🇳"
            "croatian", "croatia" -> "🇭🇷"
            "kenyan", "kenya" -> "🇰🇪"
            "russian", "russia" -> "🇷🇺"
            "ukrainian", "ukraine" -> "🇺🇦"
            "uruguayan", "uruguay" -> "🇺🇾"
            "saudi arabian", "saudi arabia" -> "🇸🇦"
            "venezuelan", "venezuela" -> "🇻🇪"
            "algerian", "algeria" -> "🇩🇿"
            "syrian", "syria" -> "🇸🇾"
            else -> "🌍"
        }
        return "$flag $clean"
    }

    private fun filterLocalRecipes(
        context: Context,
        query: String,
        category: String,
        country: String = "All"
    ): List<Recipe> {
        val all = RecipeRepository.getAllRecipes(context)
        return all.filter { recipe ->
            val matchesCategory = category.equals("All", ignoreCase = true) ||
                recipe.category.equals(category, ignoreCase = true) ||
                recipe.category.contains(category, ignoreCase = true) ||
                recipe.title.contains(category, ignoreCase = true) ||
                recipe.ingredients.any { it.contains(category, ignoreCase = true) }

            val matchesCountry = countryMatches(recipe.country, country) ||
                countryMatches(recipe.title, country) ||
                countryMatches(recipe.description, country)

            val matchesQuery = query.isBlank() ||
                recipe.title.contains(query, ignoreCase = true) ||
                recipe.category.contains(query, ignoreCase = true) ||
                recipe.country.contains(query, ignoreCase = true) ||
                recipe.description.contains(query, ignoreCase = true) ||
                recipe.ingredients.any { it.contains(query, ignoreCase = true) }

            matchesCategory && matchesCountry && matchesQuery
        }
    }

    private fun JsonObject.stringField(key: String): String? {
        val el = get(key) ?: return null
        if (el.isJsonNull) return null
        return try {
            el.asString.trim().ifBlank { null }
        } catch (_: Throwable) {
            null
        }
    }
}
