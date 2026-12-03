package com.example.cookingrecipeui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 5th Bottom-Navigation Tab ("Explore") — Week 11 External REST API Integration:
 * 1. TheMealDB Public REST API for discovering real online dishes with photos, ingredients,
 *    and step-by-step instructions (`ExploreApiRepository.searchOnlineMeals` & `fetchFullMealDetails`).
 * 2. Gemini Developer REST API (`gemini-3.5-flash-lite`) for the Global AI Chef assistant,
 *    with automatic photo & category validation, dynamic new category auto-creation, and
 *    seamless offline fallback to [LocalGemmaChefEngine] and [CookingCoachAiEngine].
 */
class ExploreMenuActivity : AppCompatActivity() {

    companion object {
        private const val VISIBLE_FEED_TARGET = 14
    }

    private lateinit var mainRoot: View
    private lateinit var exploreScrollView: NestedScrollView
    private lateinit var tvExploreSourceBadge: TextView
    private lateinit var tvExploreDietaryBadge: TextView
    private lateinit var tvExploreCountryBadge: TextView

    private lateinit var etGlobalAiPrompt: EditText
    private lateinit var btnSendGlobalAi: ImageButton
    private lateinit var cardAiGlobalReply: MaterialCardView
    private lateinit var tvGlobalAiReplyTitle: TextView
    private lateinit var layoutAiDishPreview: View
    private lateinit var ivAiPreviewThumb: ImageView
    private lateinit var tvAiPreviewTitle: TextView
    private lateinit var tvAiPreviewCategory: TextView
    private lateinit var tvAiPreviewMeta: TextView
    private lateinit var tvAiValidationStatus: TextView
    private lateinit var tvGlobalAiReply: TextView
    private lateinit var btnSaveAiGeneratedDish: MaterialButton

    private lateinit var etExploreSearch: EditText
    private lateinit var btnExploreSearch: MaterialButton
    private lateinit var chipGroupExploreCountries: ChipGroup
    private lateinit var chipGroupExploreCategories: ChipGroup
    private lateinit var tvExploreResultsCount: TextView
    private lateinit var tvExploreRefreshBtn: TextView
    private lateinit var progressExploreLoading: ProgressBar
    private lateinit var rvExploreRecipes: RecyclerView
    private lateinit var tvExploreEmpty: TextView

    private lateinit var exploreAdapter: ExploreDishAdapter

    private var selectedCategory: String = "All"
    private var selectedCountry: String = "All"
    private var currentRecipes: MutableList<Recipe> = mutableListOf()
    private val replacementQueue: ArrayDeque<Recipe> = ArrayDeque()
    private var isFetchingReplacements: Boolean = false
    private var searchJob: Job? = null
    private var lastAiPrompt: String = ""
    private var lastAiReplyText: String = ""
    private var validatedAiPreview: ExploreApiRepository.ValidatedAiRecipe? = null
    private var isGeneratingAi: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_explore_menu)

        mainRoot = findViewById(R.id.mainExplore)
        ViewCompat.setOnApplyWindowInsetsListener(mainRoot) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        exploreScrollView = findViewById(R.id.exploreScrollView)
        tvExploreSourceBadge = findViewById(R.id.tvExploreSourceBadge)
        tvExploreDietaryBadge = findViewById(R.id.tvExploreDietaryBadge)
        tvExploreCountryBadge = findViewById(R.id.tvExploreCountryBadge)

        etGlobalAiPrompt = findViewById(R.id.etGlobalAiPrompt)
        btnSendGlobalAi = findViewById(R.id.btnSendGlobalAi)
        cardAiGlobalReply = findViewById(R.id.cardAiGlobalReply)
        tvGlobalAiReplyTitle = findViewById(R.id.tvGlobalAiReplyTitle)
        layoutAiDishPreview = findViewById(R.id.layoutAiDishPreview)
        ivAiPreviewThumb = findViewById(R.id.ivAiPreviewThumb)
        tvAiPreviewTitle = findViewById(R.id.tvAiPreviewTitle)
        tvAiPreviewCategory = findViewById(R.id.tvAiPreviewCategory)
        tvAiPreviewMeta = findViewById(R.id.tvAiPreviewMeta)
        tvAiValidationStatus = findViewById(R.id.tvAiValidationStatus)
        tvGlobalAiReply = findViewById(R.id.tvGlobalAiReply)
        btnSaveAiGeneratedDish = findViewById(R.id.btnSaveAiGeneratedDish)

        etExploreSearch = findViewById(R.id.etExploreSearch)
        btnExploreSearch = findViewById(R.id.btnExploreSearch)
        chipGroupExploreCountries = findViewById(R.id.chipGroupExploreCountries)
        chipGroupExploreCategories = findViewById(R.id.chipGroupExploreCategories)
        tvExploreResultsCount = findViewById(R.id.tvExploreResultsCount)
        tvExploreRefreshBtn = findViewById(R.id.tvExploreRefreshBtn)
        progressExploreLoading = findViewById(R.id.progressExploreLoading)
        rvExploreRecipes = findViewById(R.id.rvExploreRecipes)
        tvExploreEmpty = findViewById(R.id.tvExploreEmpty)

        setupRecyclerView()
        setupGlobalAiSection()
        setupCountrySelector()
        setupSearchAndCategoryFilters()
        syncDynamicExploreCategoryChips()
        setupBottomNavigation()

        tvExploreRefreshBtn.setOnClickListener {
            loadExploreMeals(
                query = etExploreSearch.text.toString().trim(),
                category = selectedCategory,
                country = selectedCountry
            )
        }

        refreshDietaryLabel()
        updateSelectedCountryBadge()
        loadExploreMeals(query = "", category = selectedCategory, country = selectedCountry)
    }

    override fun onResume() {
        super.onResume()
        refreshDietaryLabel()
        syncDynamicExploreCategoryChips()
        hideNewlySavedAndReplenish()
    }

    private fun refreshDietaryLabel() {
        val dietary = UserPreferencesManager.getDietaryMode(this)
        tvExploreDietaryBadge.text = "Dietary: $dietary"
    }

    /**
     * Hides any dish that was saved (either here or inside RecipeDetailActivity) and automatically
     * replenishes fresh unsaved dishes so Explore always displays new dishes to discover.
     */
    private fun hideNewlySavedAndReplenish() {
        if (currentRecipes.isEmpty()) return
        val savedRecipes = RecipeRepository.getAllRecipes(this).filter { it.isSaved }
        val savedIds = savedRecipes.map { it.id }.toSet()
        val savedTitles = savedRecipes.map { it.title.trim().lowercase() }.toSet()

        val beforeCount = currentRecipes.size
        currentRecipes = ExploreApiRepository.excludeAlreadySaved(
            recipes = currentRecipes,
            savedIds = savedIds,
            savedTitles = savedTitles
        ).toMutableList()

        // Also purge any saved items sitting in the replacement queue
        val cleanedQueue = ExploreApiRepository.excludeAlreadySaved(
            recipes = replacementQueue.toList(),
            savedIds = savedIds,
            savedTitles = savedTitles
        )
        replacementQueue.clear()
        replacementQueue.addAll(cleanedQueue)

        val removedCount = beforeCount - currentRecipes.size
        if (removedCount > 0) {
            repeat(removedCount) {
                pullNextReplacementIntoList()
            }
            refreshVisibleListUi()
            topUpReplacementPoolIfNeeded()
        }
    }

    private fun setupGlobalAiSection() {
        btnSendGlobalAi.setOnClickListener {
            val prompt = etGlobalAiPrompt.text.toString().trim()
            if (prompt.isEmpty()) {
                Toast.makeText(this, "Type a meal request or tap a quick chip!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            sendGlobalAiPrompt(prompt)
        }

        etGlobalAiPrompt.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                val prompt = etGlobalAiPrompt.text.toString().trim()
                if (prompt.isNotEmpty()) {
                    sendGlobalAiPrompt(prompt)
                }
                true
            } else {
                false
            }
        }

        findViewById<Chip>(R.id.chipPromptFridge).setOnClickListener {
            val text = getString(R.string.explore_chip_fridge)
            etGlobalAiPrompt.setText(text)
            sendGlobalAiPrompt(text)
        }
        findViewById<Chip>(R.id.chipPromptQuick).setOnClickListener {
            val text = getString(R.string.explore_chip_quick)
            etGlobalAiPrompt.setText(text)
            sendGlobalAiPrompt(text)
        }
        findViewById<Chip>(R.id.chipPromptHealthy).setOnClickListener {
            val text = getString(R.string.explore_chip_healthy)
            etGlobalAiPrompt.setText(text)
            sendGlobalAiPrompt(text)
        }

        btnSaveAiGeneratedDish.setOnClickListener {
            if (lastAiReplyText.isBlank()) return@setOnClickListener

            // If AI detected this dish is already in the user's Saved Menu, open it directly!
            val existingSaved = validatedAiPreview?.alreadySavedMatch
            if (existingSaved != null) {
                openRecipeDetail(existingSaved.id, openAiBot = false)
                return@setOnClickListener
            }

            btnSaveAiGeneratedDish.isEnabled = false

            lifecycleScope.launch {
                val dietaryMode = UserPreferencesManager.getDietaryMode(this@ExploreMenuActivity)
                val chefName = UserPreferencesManager.getChefName(this@ExploreMenuActivity)
                val validated = validatedAiPreview ?: ExploreApiRepository.buildValidatedAiRecipe(
                    context = applicationContext,
                    aiText = lastAiReplyText,
                    fallbackPrompt = lastAiPrompt,
                    dietaryMode = dietaryMode,
                    chefName = chefName,
                    selectedCountry = selectedCountry
                )
                validatedAiPreview = validated

                val alreadySaved = validated.alreadySavedMatch
                if (alreadySaved != null) {
                    bindValidatedAiPreview(validated)
                    AppNotificationBanner.show(
                        rootView = mainRoot,
                        title = "Already in Saved Menu",
                        message = "\"${alreadySaved.title}\" is already saved in ${alreadySaved.category}",
                        iconRes = R.drawable.ic_bookmark,
                        anchorView = findViewById(R.id.bottomNav),
                        actionLabel = "Open",
                        onAction = { openRecipeDetail(alreadySaved.id, openAiBot = false) }
                    )
                    return@launch
                }

                val newRecipe = validated.recipe
                val createdCategory = RecipeRepository.ensureCategoryRegistered(
                    this@ExploreMenuActivity,
                    newRecipe.category
                )
                RecipeRepository.addOrUpdateRecipe(this@ExploreMenuActivity, newRecipe)
                syncDynamicExploreCategoryChips()

                btnSaveAiGeneratedDish.text = getString(R.string.explore_btn_open_saved_dish)
                btnSaveAiGeneratedDish.isEnabled = true
                validatedAiPreview = validated.copy(alreadySavedMatch = newRecipe)

                // Hide any matching dish from Explore list since it is now saved, and replenish
                val removed = currentRecipes.removeAll {
                    it.id == newRecipe.id || it.title.equals(newRecipe.title, ignoreCase = true)
                }
                if (removed) {
                    pullNextReplacementIntoList()
                    refreshVisibleListUi()
                    topUpReplacementPoolIfNeeded()
                }

                val bannerTitle = if (createdCategory || validated.isNewCategory) {
                    "New Category Created ✨"
                } else {
                    "AI Dish Saved to Menu"
                }
                val snackText = if (createdCategory || validated.isNewCategory) {
                    "\"${newRecipe.title}\" added to ${newRecipe.category}"
                } else {
                    "\"${newRecipe.title}\" saved to ${newRecipe.category}"
                }

                AppNotificationBanner.show(
                    rootView = mainRoot,
                    title = bannerTitle,
                    message = snackText,
                    iconRes = R.drawable.ic_sparkle,
                    anchorView = findViewById(R.id.bottomNav),
                    actionLabel = "Open",
                    onAction = { openRecipeDetail(newRecipe.id, openAiBot = false) }
                )
            }
        }
    }

    private fun sendGlobalAiPrompt(prompt: String) {
        if (isGeneratingAi) return
        hideKeyboard(etGlobalAiPrompt)

        isGeneratingAi = true
        lastAiPrompt = prompt
        lastAiReplyText = ""
        validatedAiPreview = null
        cardAiGlobalReply.visibility = View.VISIBLE
        layoutAiDishPreview.visibility = View.GONE
        tvGlobalAiReplyTitle.text = getString(R.string.coach_sender_name)
        tvGlobalAiReply.text = getString(R.string.ai_coach_thinking)
        btnSaveAiGeneratedDish.visibility = View.GONE
        btnSaveAiGeneratedDish.isEnabled = false
        btnSaveAiGeneratedDish.text = getString(R.string.explore_btn_save_ai_dish)
        btnSendGlobalAi.isEnabled = false

        lifecycleScope.launch {
            try {
                val (replyText, usedGeminiOnline) = ExploreApiRepository.askGeminiGlobalChefWithSource(
                    context = applicationContext,
                    userPrompt = prompt,
                    selectedCountry = selectedCountry
                )
                lastAiReplyText = replyText
                tvGlobalAiReplyTitle.text = if (usedGeminiOnline) {
                    "AI Chef Dianne • Gemini API 🌐"
                } else {
                    "AI Chef Dianne • Local AI ⚡"
                }
                tvGlobalAiReply.text = formatDisplayAiReply(replyText)

                // Show validating preview state while checking saved menu + category + photo
                layoutAiDishPreview.visibility = View.VISIBLE
                tvAiPreviewTitle.text = prompt
                tvAiPreviewCategory.text = "Checking…"
                tvAiPreviewMeta.text = ""
                tvAiValidationStatus.text = getString(R.string.explore_ai_validating)
                ivAiPreviewThumb.setImageResource(R.drawable.img_food_placeholder)

                val validated = ExploreApiRepository.buildValidatedAiRecipe(
                    context = applicationContext,
                    aiText = replyText,
                    fallbackPrompt = prompt,
                    dietaryMode = UserPreferencesManager.getDietaryMode(this@ExploreMenuActivity),
                    chefName = UserPreferencesManager.getChefName(this@ExploreMenuActivity),
                    selectedCountry = selectedCountry
                )
                validatedAiPreview = validated
                bindValidatedAiPreview(validated)
                btnSaveAiGeneratedDish.visibility = View.VISIBLE
                btnSaveAiGeneratedDish.isEnabled = true
            } catch (_: Throwable) {
                val dietaryMode = UserPreferencesManager.getDietaryMode(this@ExploreMenuActivity)
                val fallback = LocalGemmaChefEngine.generateOfflineGlobalFallback(
                    rawQuery = prompt,
                    dietaryMode = dietaryMode
                )
                lastAiReplyText = fallback.message
                tvGlobalAiReplyTitle.text = "AI Chef Dianne • Offline Fallback ⚡"
                tvGlobalAiReply.text = formatDisplayAiReply(fallback.message)

                val validated = ExploreApiRepository.buildValidatedAiRecipe(
                    context = applicationContext,
                    aiText = fallback.message,
                    fallbackPrompt = prompt,
                    dietaryMode = dietaryMode,
                    chefName = UserPreferencesManager.getChefName(this@ExploreMenuActivity),
                    selectedCountry = selectedCountry
                )
                validatedAiPreview = validated
                layoutAiDishPreview.visibility = View.VISIBLE
                bindValidatedAiPreview(validated)
                btnSaveAiGeneratedDish.visibility = View.VISIBLE
                btnSaveAiGeneratedDish.isEnabled = true
            } finally {
                isGeneratingAi = false
                btnSendGlobalAi.isEnabled = true
            }
        }
    }

    private fun bindValidatedAiPreview(validated: ExploreApiRepository.ValidatedAiRecipe) {
        val recipe = validated.recipe
        val alreadySaved = validated.alreadySavedMatch
        tvAiPreviewTitle.text = recipe.title
        tvAiPreviewCategory.text = when {
            alreadySaved != null -> "${recipe.category} ✓ Saved"
            validated.isNewCategory -> "${recipe.category} ✨ New"
            else -> recipe.category
        }
        tvAiPreviewMeta.text = "${recipe.country} • ${recipe.prepTime}"
        tvAiValidationStatus.text = when {
            alreadySaved != null -> getString(R.string.explore_ai_already_saved, recipe.category)
            validated.isNewCategory -> getString(R.string.explore_ai_validated_new_cat, recipe.category)
            else -> getString(R.string.explore_ai_validated_existing)
        }
        btnSaveAiGeneratedDish.text = if (alreadySaved != null) {
            getString(R.string.explore_btn_open_saved_dish)
        } else {
            getString(R.string.explore_btn_save_ai_dish)
        }
        btnSaveAiGeneratedDish.isEnabled = true

        val fallbackRes = recipe.drawableResId
            ?: RecipeRepository.getFallbackDrawableForRecipe(recipe.title, recipe.category)
        if (!recipe.imageUri.isNullOrBlank()) {
            ivAiPreviewThumb.load(recipe.imageUri) {
                crossfade(true)
                placeholder(fallbackRes)
                error(fallbackRes)
            }
        } else {
            ivAiPreviewThumb.setImageResource(fallbackRes)
        }
    }

    private fun formatDisplayAiReply(rawReply: String): String {
        return rawReply.lines()
            .filterNot { line ->
                val clean = line.trim().replace("**", "").replace(Regex("^#+\\s*"), "")
                clean.startsWith("Image Search:", ignoreCase = true) ||
                    clean.startsWith("Photo Query:", ignoreCase = true)
            }
            .joinToString("\n")
            .replace("**", "")
            .trim()
    }

    private fun setupCountrySelector() {
        chipGroupExploreCountries.removeAllViews()
        ExploreApiRepository.EXPLORE_COUNTRIES.forEachIndexed { index, (areaKey, displayLabel) ->
            val chip = Chip(
                this,
                null,
                com.google.android.material.R.attr.chipStyle
            ).apply {
                id = View.generateViewId()
                text = displayLabel
                tag = areaKey
                isCheckable = true
                isChecked = index == 0
                textSize = 12f
            }
            chipGroupExploreCountries.addView(chip)
        }

        chipGroupExploreCountries.setOnCheckedStateChangeListener { group, checkedIds ->
            val checkedId = checkedIds.firstOrNull()
            val chip = checkedId?.let { group.findViewById<Chip>(it) }
            selectedCountry = (chip?.tag as? String)?.ifBlank { "All" } ?: "All"
            updateSelectedCountryBadge()
            loadExploreMeals(
                query = etExploreSearch.text.toString().trim(),
                category = selectedCategory,
                country = selectedCountry
            )
        }

        tvExploreCountryBadge.setOnClickListener {
            selectedCountry = "All"
            val firstChip = chipGroupExploreCountries.getChildAt(0) as? Chip
            firstChip?.isChecked = true
            updateSelectedCountryBadge()
            loadExploreMeals(
                query = etExploreSearch.text.toString().trim(),
                category = selectedCategory,
                country = selectedCountry
            )
        }
    }

    private fun updateSelectedCountryBadge() {
        if (selectedCountry.equals("All", ignoreCase = true)) {
            tvExploreCountryBadge.visibility = View.GONE
        } else {
            val label = ExploreApiRepository.EXPLORE_COUNTRIES
                .firstOrNull { it.first.equals(selectedCountry, ignoreCase = true) }
                ?.second ?: selectedCountry
            tvExploreCountryBadge.text = "$label ✕"
            tvExploreCountryBadge.visibility = View.VISIBLE
        }
    }

    private fun syncDynamicExploreCategoryChips() {
        val existingChipLabels = mutableSetOf<String>()
        for (i in 0 until chipGroupExploreCategories.childCount) {
            val chip = chipGroupExploreCategories.getChildAt(i) as? Chip ?: continue
            existingChipLabels.add(chip.text.toString().trim().lowercase())
        }

        val allCats = RecipeRepository.getAllCategories(this)
        allCats.forEach { category ->
            if (!existingChipLabels.contains(category.lowercase())) {
                val dynamicChip = Chip(
                    this,
                    null,
                    com.google.android.material.R.attr.chipStyle
                ).apply {
                    id = View.generateViewId()
                    text = category
                    isCheckable = true
                    textSize = 12f
                }
                chipGroupExploreCategories.addView(dynamicChip)
                existingChipLabels.add(category.lowercase())
            }
        }
    }

    private fun setupSearchAndCategoryFilters() {
        btnExploreSearch.setOnClickListener {
            hideKeyboard(etExploreSearch)
            loadExploreMeals(
                query = etExploreSearch.text.toString().trim(),
                category = selectedCategory,
                country = selectedCountry
            )
        }

        etExploreSearch.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard(v)
                loadExploreMeals(
                    query = etExploreSearch.text.toString().trim(),
                    category = selectedCategory,
                    country = selectedCountry
                )
                true
            } else {
                false
            }
        }

        chipGroupExploreCategories.setOnCheckedStateChangeListener { group, checkedIds ->
            val checkedId = checkedIds.firstOrNull()
            val chip = checkedId?.let { group.findViewById<Chip>(it) }
            selectedCategory = chip?.text?.toString()?.trim().orEmpty().ifBlank { "All" }
            loadExploreMeals(
                query = etExploreSearch.text.toString().trim(),
                category = selectedCategory,
                country = selectedCountry
            )
        }
    }

    private fun loadExploreMeals(query: String, category: String, country: String = selectedCountry) {
        searchJob?.cancel()
        progressExploreLoading.visibility = View.VISIBLE
        tvExploreEmpty.visibility = View.GONE
        tvExploreSourceBadge.text = getString(R.string.explore_source_loading)

        searchJob = lifecycleScope.launch {
            val (recipes, isOnline) = ExploreApiRepository.searchOnlineMeals(
                context = applicationContext,
                query = query,
                category = category,
                country = country,
                excludeSaved = true
            )

            progressExploreLoading.visibility = View.GONE
            tvExploreSourceBadge.text = if (isOnline) {
                getString(R.string.explore_source_online)
            } else {
                getString(R.string.explore_source_offline)
            }

            replacementQueue.clear()
            if (recipes.size > VISIBLE_FEED_TARGET) {
                currentRecipes = recipes.take(VISIBLE_FEED_TARGET).toMutableList()
                replacementQueue.addAll(recipes.drop(VISIBLE_FEED_TARGET))
            } else {
                currentRecipes = recipes.toMutableList()
            }
            refreshVisibleListUi()
            if (query.isBlank() && currentRecipes.size < VISIBLE_FEED_TARGET) {
                topUpReplacementPoolIfNeeded()
            }
        }
    }

    private fun refreshVisibleListUi() {
        exploreAdapter.submitList(currentRecipes.toList())
        updateResultsCount()
        val isEmpty = currentRecipes.isEmpty()
        tvExploreEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        rvExploreRecipes.visibility = if (isEmpty) View.GONE else View.VISIBLE
    }

    private fun pullNextReplacementIntoList(): Recipe? {
        val visibleIds = currentRecipes.map { it.id }.toSet()
        val visibleTitles = currentRecipes.map { it.title.trim().lowercase() }.toSet()
        while (replacementQueue.isNotEmpty()) {
            val next = replacementQueue.removeFirst()
            if (next.id !in visibleIds && next.title.trim().lowercase() !in visibleTitles) {
                currentRecipes.add(next)
                return next
            }
        }
        return null
    }

    private fun topUpReplacementPoolIfNeeded() {
        if (isFetchingReplacements) return
        if (replacementQueue.size >= 4 && currentRecipes.size >= VISIBLE_FEED_TARGET) return

        isFetchingReplacements = true
        val activeCategory = selectedCategory
        val activeCountry = selectedCountry
        val visibleIds = currentRecipes.map { it.id }.toSet() + replacementQueue.map { it.id }
        val visibleTitles = currentRecipes.map { it.title.trim().lowercase() }.toSet() +
            replacementQueue.map { it.title.trim().lowercase() }

        lifecycleScope.launch {
            try {
                val freshBatch = ExploreApiRepository.fetchFreshReplacementMeals(
                    context = applicationContext,
                    excludeIds = visibleIds,
                    excludeTitles = visibleTitles,
                    category = activeCategory,
                    country = activeCountry,
                    count = 6
                )
                if (freshBatch.isNotEmpty()) {
                    replacementQueue.addAll(freshBatch)
                    var addedToVisible = false
                    while (currentRecipes.size < VISIBLE_FEED_TARGET && replacementQueue.isNotEmpty()) {
                        if (pullNextReplacementIntoList() != null) {
                            addedToVisible = true
                        }
                    }
                    if (addedToVisible) {
                        refreshVisibleListUi()
                    }
                }
            } finally {
                isFetchingReplacements = false
            }
        }
    }

    private fun updateResultsCount() {
        val count = currentRecipes.size
        tvExploreResultsCount.text = if (count == 1) "1 new" else "$count new"
    }

    private fun setupRecyclerView() {
        exploreAdapter = ExploreDishAdapter(
            onCardClick = { recipe -> openOnlineOrLocalRecipe(recipe, openAiBot = false) },
            onSaveToggleClick = { recipe -> handleSaveOrToggleOnlineDish(recipe) },
            onAskAiClick = { recipe -> openOnlineOrLocalRecipe(recipe, openAiBot = true) }
        )
        rvExploreRecipes.layoutManager = LinearLayoutManager(this)
        rvExploreRecipes.adapter = exploreAdapter
    }

    private fun handleSaveOrToggleOnlineDish(recipe: Recipe) {
        lifecycleScope.launch {
            val originalIndex = currentRecipes.indexOfFirst { it.id == recipe.id }
            val existing = RecipeRepository.getRecipeById(this@ExploreMenuActivity, recipe.id)
            val nowSaved: Boolean
            val resolvedRecipe: Recipe
            var createdNewCategory = false

            if (existing != null) {
                nowSaved = RecipeRepository.toggleFavorite(this@ExploreMenuActivity, recipe.id)
                resolvedRecipe = existing.copy(isSaved = nowSaved)
            } else {
                val fullRecipe = ExploreApiRepository.fetchFullMealDetails(
                    context = applicationContext,
                    recipe = recipe
                )
                // Always check existing categories FIRST; create new category ONLY if it doesn't exist
                val existingCategories = RecipeRepository.getAllCategories(this@ExploreMenuActivity)
                val validatedCat = ExploreApiRepository.resolveOnlineDishCategory(
                    title = fullRecipe.title,
                    rawCategory = fullRecipe.category,
                    area = fullRecipe.country,
                    existingCategories = existingCategories
                )
                createdNewCategory = RecipeRepository.ensureCategoryRegistered(
                    this@ExploreMenuActivity,
                    validatedCat.category
                )
                resolvedRecipe = fullRecipe.copy(
                    category = validatedCat.category,
                    isSaved = true
                )
                RecipeRepository.addOrUpdateRecipe(this@ExploreMenuActivity, resolvedRecipe)
                if (createdNewCategory) {
                    syncDynamicExploreCategoryChips()
                }
                nowSaved = true
            }

            if (nowSaved) {
                // Immediately hide the saved dish from Explore & pull in a fresh replacement dish!
                currentRecipes.removeAll {
                    it.id == resolvedRecipe.id || it.title.equals(resolvedRecipe.title, ignoreCase = true)
                }
                pullNextReplacementIntoList()
                refreshVisibleListUi()
                topUpReplacementPoolIfNeeded()
            } else {
                updateRecipeItemInList(resolvedRecipe)
            }

            val bannerTitle = when {
                nowSaved && createdNewCategory -> "New Category Created ✨"
                nowSaved -> "Saved to Menu"
                else -> "Removed from Saved"
            }
            val message = when {
                nowSaved && createdNewCategory ->
                    "\"${resolvedRecipe.title}\" saved in new ${resolvedRecipe.category}"
                nowSaved ->
                    "\"${resolvedRecipe.title}\" • ${resolvedRecipe.category}"
                else ->
                    "\"${resolvedRecipe.title}\" removed from Saved"
            }

            AppNotificationBanner.show(
                rootView = mainRoot,
                title = bannerTitle,
                message = message,
                iconRes = when {
                    nowSaved && createdNewCategory -> R.drawable.ic_sparkle
                    nowSaved -> R.drawable.ic_bookmark
                    else -> R.drawable.ic_favorite
                },
                anchorView = findViewById(R.id.bottomNav),
                actionLabel = getString(R.string.action_undo),
                onAction = {
                    val reverted = RecipeRepository.toggleFavorite(this@ExploreMenuActivity, resolvedRecipe.id)
                    if (!reverted) {
                        val restored = resolvedRecipe.copy(isSaved = false)
                        currentRecipes.removeAll { it.id == restored.id }
                        val insertAt = if (originalIndex in 0..currentRecipes.size) originalIndex else 0
                        currentRecipes.add(insertAt, restored)
                        refreshVisibleListUi()
                    } else {
                        currentRecipes.removeAll { it.id == resolvedRecipe.id }
                        pullNextReplacementIntoList()
                        refreshVisibleListUi()
                    }
                }
            )
        }
    }

    private fun openOnlineOrLocalRecipe(recipe: Recipe, openAiBot: Boolean) {
        lifecycleScope.launch {
            val existing = RecipeRepository.getRecipeById(this@ExploreMenuActivity, recipe.id)
            val finalRecipe = if (existing != null && existing.ingredients.size >= 2) {
                existing
            } else {
                val full = ExploreApiRepository.fetchFullMealDetails(
                    context = applicationContext,
                    recipe = recipe
                ).copy(isSaved = existing?.isSaved ?: recipe.isSaved)
                RecipeRepository.addOrUpdateRecipe(this@ExploreMenuActivity, full)
                full
            }
            updateRecipeItemInList(finalRecipe)
            openRecipeDetail(finalRecipe.id, openAiBot = openAiBot)
        }
    }

    private fun updateRecipeItemInList(updated: Recipe) {
        val idx = currentRecipes.indexOfFirst { it.id == updated.id }
        if (idx != -1) {
            currentRecipes[idx] = updated
            exploreAdapter.submitList(currentRecipes.toList())
        }
    }

    private fun setupBottomNavigation() {
        val navHome = findViewById<LinearLayout>(R.id.navHome)
        val navPlan = findViewById<LinearLayout>(R.id.navPlan)
        val navExplore = findViewById<LinearLayout>(R.id.navExplore)
        val navSaved = findViewById<LinearLayout>(R.id.navSaved)
        val navProfile = findViewById<LinearLayout>(R.id.navProfile)

        navHome.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }

        navPlan.setOnClickListener {
            startActivity(Intent(this, MealPlannerActivity::class.java))
        }

        navExplore.setOnClickListener {
            exploreScrollView.smoothScrollTo(0, 0)
            loadExploreMeals(
                query = etExploreSearch.text.toString().trim(),
                category = selectedCategory,
                country = selectedCountry
            )
        }

        navSaved.setOnClickListener {
            startActivity(Intent(this, SavedActivity::class.java))
        }

        navProfile.setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }
    }

    private fun openRecipeDetail(recipeId: String, openAiBot: Boolean) {
        val intent = Intent(this, RecipeDetailActivity::class.java).apply {
            putExtra("RECIPE_ID", recipeId)
            putExtra("OPEN_AI_BOT", openAiBot)
        }
        startActivity(intent)
    }

    private fun hideKeyboard(view: View) {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private class ExploreDishAdapter(
        private val onCardClick: (Recipe) -> Unit,
        private val onSaveToggleClick: (Recipe) -> Unit,
        private val onAskAiClick: (Recipe) -> Unit
    ) : RecyclerView.Adapter<ExploreDishAdapter.DishViewHolder>() {

        private var items: List<Recipe> = emptyList()

        fun submitList(newItems: List<Recipe>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DishViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_explore_dish, parent, false)
            return DishViewHolder(view)
        }

        override fun onBindViewHolder(holder: DishViewHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        inner class DishViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val ivDishThumb: ImageView = itemView.findViewById(R.id.ivDishThumb)
            private val tvCategory: TextView = itemView.findViewById(R.id.tvExploreDishCategory)
            private val tvCountry: TextView = itemView.findViewById(R.id.tvExploreDishCountry)
            private val tvTitle: TextView = itemView.findViewById(R.id.tvExploreDishTitle)
            private val tvMeta: TextView = itemView.findViewById(R.id.tvExploreDishMeta)
            private val btnSaveToggle: MaterialButton = itemView.findViewById(R.id.btnExploreSaveToggle)
            private val btnAskAi: MaterialButton = itemView.findViewById(R.id.btnExploreAskAi)

            fun bind(recipe: Recipe) {
                val context = itemView.context
                tvCategory.text = recipe.category
                tvCountry.text = recipe.country.ifBlank { context.getString(R.string.country_international) }
                tvTitle.text = recipe.title
                tvMeta.text = "${recipe.description}  •  ⏱ ${recipe.prepTime}"

                val fallbackRes = recipe.drawableResId
                    ?: RecipeRepository.getFallbackDrawableForRecipe(recipe.title, recipe.category)
                if (!recipe.imageUri.isNullOrEmpty()) {
                    ivDishThumb.load(recipe.imageUri) {
                        crossfade(true)
                        placeholder(fallbackRes)
                        error(fallbackRes)
                    }
                } else {
                    ivDishThumb.setImageResource(fallbackRes)
                }

                val primaryColor = ContextCompat.getColor(context, R.color.primary_color)
                val softTint = ContextCompat.getColor(context, R.color.secondary_tint)
                val surfaceWhite = ContextCompat.getColor(context, R.color.card_surface)

                if (recipe.isSaved) {
                    btnSaveToggle.text = context.getString(R.string.explore_btn_saved_check)
                    btnSaveToggle.backgroundTintList = ColorStateList.valueOf(softTint)
                    btnSaveToggle.setTextColor(primaryColor)
                    btnSaveToggle.strokeColor = ColorStateList.valueOf(primaryColor)
                } else {
                    btnSaveToggle.text = context.getString(R.string.explore_btn_save_to_menu)
                    btnSaveToggle.backgroundTintList = ColorStateList.valueOf(surfaceWhite)
                    btnSaveToggle.setTextColor(primaryColor)
                    btnSaveToggle.strokeColor = ColorStateList.valueOf(primaryColor)
                }

                itemView.setOnClickListener { onCardClick(recipe) }
                btnSaveToggle.setOnClickListener { onSaveToggleClick(recipe) }
                btnAskAi.setOnClickListener { onAskAiClick(recipe) }
            }
        }
    }
}
