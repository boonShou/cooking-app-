package com.example.cookingrecipeui

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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
    private const val WIKIPEDIA_API_BASE = "https://en.wikipedia.org/w/api.php"
    private const val GEMINI_MODEL = "gemini-3.5-flash-lite"
    private const val GEMINI_ENDPOINT_BASE =
        "https://generativelanguage.googleapis.com/v1beta/models/$GEMINI_MODEL:generateContent"

    // Rotating discovery pools so Explore always serves fresh, varied dishes on every load/save
    private val DISCOVERY_LETTERS = listOf('b', 'c', 's', 'p', 'm', 'a', 'f', 't', 'r', 'k', 'g', 'l', 'd', 'e', 'h', 'w')
    private val ASIAN_DISCOVERY_AREAS = listOf("Chinese", "Japanese", "Malaysian", "Thai", "Indian", "Vietnamese", "Filipino")

    @Volatile
    private var discoveryCursor: Int = (System.currentTimeMillis() % DISCOVERY_LETTERS.size).toInt()

    @Volatile
    private var asianCursor: Int = (System.currentTimeMillis() % ASIAN_DISCOVERY_AREAS.size).toInt()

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
     * Searches both Online (TheMealDB REST API) and Local ([RecipeRepository]) menus by dish name,
     * selected [country], and selected [category].
     * - Automatically hides already-saved dishes when [excludeSaved] is `true` (default).
     * - Rotates through diverse fresh online dishes when browsing so Explore always stays updated.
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

            if (areaParam != null) {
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
                val url = "$THEMEALDB_BASE/search.php?s=${URLEncoder.encode(cleanQuery, "UTF-8")}"
                onlineRecipes.addAll(
                    fetchTheMealDbList(
                        url = url,
                        fallbackCategory = if (cleanCategory.equals("All", ignoreCase = true)) "Western" else cleanCategory,
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = null
                    )
                )
            } else if (cleanCategory.equals("All", ignoreCase = true)) {
                // Fresh rotating discovery batch (2 rotating letter buckets -> rich full-detail meals)
                val letter1 = nextDiscoveryLetter()
                val letter2 = nextDiscoveryLetter()
                onlineRecipes.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/search.php?f=$letter1",
                        fallbackCategory = "Western",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = null
                    )
                )
                onlineRecipes.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/search.php?f=$letter2",
                        fallbackCategory = "Western",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = null
                    )
                )
            } else if (cleanCategory.equals("Asian", ignoreCase = true)) {
                val area1 = nextAsianArea()
                val area2 = nextAsianArea()
                onlineRecipes.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/filter.php?a=${URLEncoder.encode(area1, "UTF-8")}",
                        fallbackCategory = "Asian",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = area1
                    )
                )
                onlineRecipes.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/filter.php?a=${URLEncoder.encode(area2, "UTF-8")}",
                        fallbackCategory = "Asian",
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = area2
                    )
                )
            } else {
                val url = when {
                    cleanCategory.equals("Burger", ignoreCase = true) ->
                        "$THEMEALDB_BASE/search.php?s=burger"
                    cleanCategory.equals("Pizza", ignoreCase = true) ->
                        "$THEMEALDB_BASE/search.php?s=pizza"
                    else ->
                        "$THEMEALDB_BASE/filter.php?c=${URLEncoder.encode(cleanCategory, "UTF-8")}"
                }
                onlineRecipes.addAll(
                    fetchTheMealDbList(
                        url = url,
                        fallbackCategory = cleanCategory,
                        savedIds = savedIds,
                        existingCategories = existingCategories,
                        fallbackArea = null
                    )
                )
            }

            // Refine online results by category when combined with query or country
            val refinedOnline = if (!cleanCategory.equals("All", ignoreCase = true) && (cleanQuery.isNotBlank() || hasCountry)) {
                val catMatches = onlineRecipes.filter {
                    it.category.equals(cleanCategory, ignoreCase = true) ||
                        it.description.contains(cleanCategory, ignoreCase = true) ||
                        it.title.contains(cleanCategory, ignoreCase = true)
                }
                if (catMatches.isNotEmpty()) catMatches else onlineRecipes
            } else {
                onlineRecipes
            }

            // Merge matching unsaved local dishes when searching by name, picking a country, or browsing custom categories
            val shouldMergeLocal = cleanQuery.isNotBlank() || hasCountry ||
                (RecipeRepository.DEFAULT_CATEGORIES.none { it.equals(cleanCategory, ignoreCase = true) } &&
                    !cleanCategory.equals("All", ignoreCase = true))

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

            // Shuffle when browsing so users always discover fresh dishes first
            val finalList = if (cleanQuery.isBlank()) filtered.shuffled() else filtered
            Pair(finalList, true)
        } catch (t: Throwable) {
            Log.w(TAG, "TheMealDB request failed; falling back to local cookbook.", t)
            val shuffledLocal = if (cleanQuery.isBlank()) localMatches.shuffled() else localMatches
            Pair(shuffledLocal, false)
        }
    }

    /**
     * Fetches brand-new unsaved replacement dishes from TheMealDB to replenish the Explore screen
     * immediately after the user saves a dish (skipping all saved and currently visible dishes).
     */
    suspend fun fetchFreshReplacementMeals(
        context: Context,
        excludeIds: Set<String>,
        excludeTitles: Set<String>,
        category: String = "All",
        country: String = "All",
        count: Int = 5
    ): List<Recipe> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        if (!isNetworkAvailable(appContext)) return@withContext emptyList()

        val allLocal = RecipeRepository.getAllRecipes(appContext)
        val savedLocal = allLocal.filter { it.isSaved }
        val blockedIds = excludeIds + savedLocal.map { it.id }
        val blockedTitles = excludeTitles + savedLocal.map { it.title.trim().lowercase() }
        val existingCategories = RecipeRepository.getAllCategories(appContext)

        val candidates = mutableListOf<Recipe>()
        try {
            val cleanCountry = country.trim().ifBlank { "All" }
            val cleanCategory = category.trim().ifBlank { "All" }

            // 1. Try matching the active country or category first
            if (!cleanCountry.equals("All", ignoreCase = true)) {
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
            } else if (!cleanCategory.equals("All", ignoreCase = true) &&
                !cleanCategory.equals("Asian", ignoreCase = true) &&
                !cleanCategory.equals("Burger", ignoreCase = true) &&
                !cleanCategory.equals("Pizza", ignoreCase = true)
            ) {
                candidates.addAll(
                    fetchTheMealDbList(
                        url = "$THEMEALDB_BASE/filter.php?c=${URLEncoder.encode(cleanCategory, "UTF-8")}",
                        fallbackCategory = cleanCategory,
                        savedIds = blockedIds,
                        existingCategories = existingCategories,
                        fallbackArea = null
                    )
                )
            }

            // 2. Always pull a rotating fresh letter bucket so new dishes keep flowing
            val freshLetter = nextDiscoveryLetter()
            candidates.addAll(
                fetchTheMealDbList(
                    url = "$THEMEALDB_BASE/search.php?f=$freshLetter",
                    fallbackCategory = "Western",
                    savedIds = blockedIds,
                    existingCategories = existingCategories,
                    fallbackArea = null
                )
            )

            val freshUnique = LinkedHashMap<String, Recipe>()
            val seenTitles = HashSet<String>(blockedTitles)
            candidates.shuffled().forEach { recipe ->
                val titleKey = recipe.title.trim().lowercase()
                if (!recipe.isSaved &&
                    recipe.id !in blockedIds &&
                    seenTitles.add(titleKey)
                ) {
                    freshUnique[recipe.id] = recipe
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

    /**
     * Fetches complete recipe details (`ingredients`, `steps`, `strArea`, `strCategory`) for a
     * TheMealDB meal via `lookup.php?i={idMeal}` when the item was loaded from `filter.php`.
     */
    suspend fun fetchFullMealDetails(
        context: Context,
        recipe: Recipe
    ): Recipe = withContext(Dispatchers.IO) {
        if (!recipe.id.startsWith("mealdb_")) return@withContext recipe
        // Already has real instructions and multiple ingredients
        val hasPlaceholderDetails = recipe.steps.size <= 1 &&
            recipe.steps.firstOrNull().orEmpty().contains("Tap to load", ignoreCase = true)
        if (!hasPlaceholderDetails && recipe.ingredients.size >= 2) {
            return@withContext recipe
        }
        if (!isNetworkAvailable(context)) return@withContext recipe

        val rawMealId = recipe.id.removePrefix("mealdb_").trim()
        if (rawMealId.isBlank()) return@withContext recipe

        val url = "$THEMEALDB_BASE/lookup.php?i=${URLEncoder.encode(rawMealId, "UTF-8")}"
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
                val detailed = parseTheMealDbJson(
                    json = body,
                    fallbackCategory = recipe.category,
                    savedIds = savedIds,
                    existingCategories = existingCategories
                ).firstOrNull()
                detailed?.copy(isSaved = recipe.isSaved || detailed.isSaved) ?: recipe
            }
        } catch (t: Throwable) {
            Log.w(TAG, "TheMealDB lookup failed for $rawMealId", t)
            recipe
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
            val payload = buildGeminiRequestJson(
                userPrompt = userPrompt,
                dietaryMode = dietaryMode,
                existingCategories = existingCategories,
                selectedCountry = selectedCountry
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
        selectedCountry: String = "All"
    ): String {
        val categoriesJoined = existingCategories.joinToString(", ")
        val countryDirective = if (selectedCountry.isNotBlank() && !selectedCountry.equals("All", ignoreCase = true)) {
            "The user selected the country/cuisine filter: $selectedCountry. Make the dish authentic to $selectedCountry unless the user explicitly asks for a different country in their message. "
        } else {
            "Strictly match the dish name and country/cuisine the user asks for. "
        }

        val systemText =
            "You are Chef Dianne, a helpful, logical culinary assistant inside an Android recipe app. " +
                "Respect the user's dietary preference: $dietaryMode. " +
                countryDirective +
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
     * Validates an online (TheMealDB) dish category by checking [existingCategories] FIRST:
     * 1. Enforces core dish-type validators (`Burger`, `Pizza`, `Coffee`, `Dessert`, `Breakfast`).
     * 2. If the dish has a distinct specialty category (e.g., `Seafood`, `Pasta`, `Vegetarian`,
     *    `Vegan`, `Lamb`, `Dim Sum`, `Mexican`, `Soup`), checks if it already exists in
     *    [existingCategories]; reuses it if found, or marks `isNewCategory = true` to auto-create it!
     * 3. Otherwise resolves cleanly into an existing category (`Asian` / `Western` / `Healthy`).
     */
    fun resolveOnlineDishCategory(
        title: String,
        rawCategory: String,
        area: String? = null,
        existingCategories: List<String> = RecipeRepository.DEFAULT_CATEGORIES
    ): ValidatedCategoryResult {
        val t = title.lowercase()
        val c = rawCategory.trim().lowercase()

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

    private fun parseInstructionsToSteps(rawInstructions: String?): List<String> {
        if (rawInstructions.isNullOrBlank()) {
            return listOf("1. Tap to load full cooking instructions from TheMealDB.")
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

        // 1. Try TheMealDB first (high-resolution curated food photography) with relevance validation
        for (q in queries.take(3)) {
            val mealDbThumb = lookupRelevantTheMealDbThumb(q, dishKeywords)
            if (!mealDbThumb.isNullOrBlank()) {
                return@withContext mealDbThumb
            }
        }

        // 2. Fall back to Wikipedia pageimages API (covers Chinese Dumplings, Nasi Lemak, Matcha, etc.)
        for (q in queries.take(3)) {
            val wikiThumb = lookupWikipediaFoodImage(q)
            if (!wikiThumb.isNullOrBlank()) {
                return@withContext wikiThumb
            }
        }

        null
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
