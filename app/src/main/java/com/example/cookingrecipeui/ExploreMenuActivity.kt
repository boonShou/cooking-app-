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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 5th Bottom-Navigation Tab ("Explore") — Unified 3-Library Discovery Hub:
 * 1. 👨‍🍳 Chef Library (`publicRecipes` in Firestore) — Verified Chef menus.
 * 2. 🤝 User Share (`communityRecipes` in Firestore) — User-to-User home-cook recipes with Likes.
 * 3. 🌐 Global Online (TheMealDB / TheCocktailDB REST API + Global AI Chef for USER role).
 */
class ExploreMenuActivity : AppCompatActivity() {

    enum class ExploreLibraryTab {
        CHEF_LIBRARY,
        USER_SHARE,
        GLOBAL_ONLINE
    }

    companion object {
        const val EXTRA_CHEF_INSPIRATION_MODE = "EXTRA_CHEF_INSPIRATION_MODE"
        private const val VISIBLE_FEED_TARGET = 14
        private const val LOAD_MORE_BATCH_SIZE = 10
    }

    private lateinit var mainRoot: View
    private lateinit var exploreScrollView: NestedScrollView
    private lateinit var tvExploreTitle: TextView
    private lateinit var tvExploreSubtitle: TextView
    private lateinit var btnTabChefLibrary: MaterialButton
    private lateinit var btnTabUserShare: MaterialButton
    private lateinit var btnTabGlobalOnline: MaterialButton
    private lateinit var cardExploreShareBanner: MaterialCardView
    private lateinit var tvExploreShareBannerTitle: TextView
    private lateinit var tvExploreShareBannerSub: TextView
    private lateinit var tvExploreShareBannerCta: TextView
    private lateinit var cardGlobalAiChef: MaterialCardView
    private lateinit var tvExploreSectionTitle: TextView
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
    private lateinit var btnExploreSurpriseDish: MaterialButton
    private lateinit var cardExploreFeaturedDinner: MaterialCardView
    private lateinit var tvFeaturedDinnerTitle: TextView
    private lateinit var tvFeaturedDinnerMeta: TextView
    private lateinit var chipGroupExploreCountries: ChipGroup
    private lateinit var chipGroupExploreCategories: ChipGroup
    private lateinit var tvExploreResultsCount: TextView
    private lateinit var tvExploreRefreshBtn: TextView
    private lateinit var progressExploreLoading: ProgressBar
    private lateinit var rvExploreRecipes: RecyclerView
    private lateinit var btnExploreLoadMore: MaterialButton
    private lateinit var layoutExploreEmpty: View
    private lateinit var tvExploreEmpty: TextView
    private lateinit var btnExploreEmptyAskAi: MaterialButton

    private lateinit var exploreAdapter: ExploreDishAdapter

    private var activeTab: ExploreLibraryTab = ExploreLibraryTab.CHEF_LIBRARY
    private var currentRole: String = UserPreferencesManager.ROLE_USER
    private var likedCommunityIds: MutableSet<String> = mutableSetOf()
    private var cachedChefRecipes: List<Recipe> = emptyList()
    private var cachedCommunityRecipes: List<Recipe> = emptyList()

    private var selectedCategory: String = "All"
    private var selectedCountry: String = "All"
    private var currentRecipes: MutableList<Recipe> = mutableListOf()
    private val replacementQueue: ArrayDeque<Recipe> = ArrayDeque()
    private var isFetchingReplacements: Boolean = false
    private var isLoadingMore: Boolean = false
    private var searchJob: Job? = null
    private var lastAiPrompt: String = ""
    private var lastAiReplyText: String = ""
    private var validatedAiPreview: ExploreApiRepository.ValidatedAiRecipe? = null
    private var isGeneratingAi: Boolean = false
    private var isFetchingSurprise: Boolean = false
    private var cachedFeaturedDinner: Recipe? = null
    private var hasAttemptedFeaturedDinner: Boolean = false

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
        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnExploreLanguage))
        tvExploreTitle = findViewById(R.id.tvExploreTitle)
        tvExploreSubtitle = findViewById(R.id.tvExploreSubtitle)
        btnTabChefLibrary = findViewById(R.id.btnTabChefLibrary)
        btnTabUserShare = findViewById(R.id.btnTabUserShare)
        btnTabGlobalOnline = findViewById(R.id.btnTabGlobalOnline)
        cardExploreShareBanner = findViewById(R.id.cardExploreShareBanner)
        tvExploreShareBannerTitle = findViewById(R.id.tvExploreShareBannerTitle)
        tvExploreShareBannerSub = findViewById(R.id.tvExploreShareBannerSub)
        tvExploreShareBannerCta = findViewById(R.id.tvExploreShareBannerCta)
        cardGlobalAiChef = findViewById(R.id.cardGlobalAiChef)
        tvExploreSectionTitle = findViewById(R.id.tvExploreSectionTitle)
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
        btnExploreSurpriseDish = findViewById(R.id.btnExploreSurpriseDish)
        cardExploreFeaturedDinner = findViewById(R.id.cardExploreFeaturedDinner)
        tvFeaturedDinnerTitle = findViewById(R.id.tvFeaturedDinnerTitle)
        tvFeaturedDinnerMeta = findViewById(R.id.tvFeaturedDinnerMeta)
        chipGroupExploreCountries = findViewById(R.id.chipGroupExploreCountries)
        chipGroupExploreCategories = findViewById(R.id.chipGroupExploreCategories)
        tvExploreResultsCount = findViewById(R.id.tvExploreResultsCount)
        tvExploreRefreshBtn = findViewById(R.id.tvExploreRefreshBtn)
        progressExploreLoading = findViewById(R.id.progressExploreLoading)
        rvExploreRecipes = findViewById(R.id.rvExploreRecipes)
        btnExploreLoadMore = findViewById(R.id.btnExploreLoadMore)
        layoutExploreEmpty = findViewById(R.id.layoutExploreEmpty)
        tvExploreEmpty = findViewById(R.id.tvExploreEmpty)
        btnExploreEmptyAskAi = findViewById(R.id.btnExploreEmptyAskAi)

        currentRole = UserPreferencesManager.getUserRole(this)
        likedCommunityIds = FirebaseCloudSyncManager.getLikedCommunityRecipeIds(this)

        setupRecyclerView()
        setupLibraryTabs()
        setupGlobalAiSection()
        setupCountrySelector()
        syncDynamicExploreCategoryChips()
        setupSearchAndCategoryFilters()
        setupBottomNavigation()

        cardExploreShareBanner.setOnClickListener {
            startActivity(Intent(this, AddRecipeActivity::class.java))
        }

        tvExploreRefreshBtn.setOnClickListener {
            loadActiveTabContent(forceCloudRefresh = true)
        }

        btnExploreLoadMore.setOnClickListener {
            if (activeTab == ExploreLibraryTab.GLOBAL_ONLINE) {
                loadMoreExploreItems()
            }
        }

        btnExploreSurpriseDish.setOnClickListener {
            launchSurpriseOnlineDish()
        }

        cardExploreFeaturedDinner.setOnClickListener {
            val dinner = cachedFeaturedDinner ?: return@setOnClickListener
            openOnlineOrLocalRecipe(dinner, openAiBot = false)
        }

        btnExploreEmptyAskAi.setOnClickListener {
            when {
                activeTab == ExploreLibraryTab.CHEF_LIBRARY &&
                    (currentRole == UserPreferencesManager.ROLE_CHEF || currentRole == UserPreferencesManager.ROLE_ADMIN) -> {
                    startActivity(Intent(this, AddRecipeActivity::class.java))
                }
                activeTab == ExploreLibraryTab.USER_SHARE && currentRole == UserPreferencesManager.ROLE_USER -> {
                    startActivity(Intent(this, AddRecipeActivity::class.java))
                }
                activeTab != ExploreLibraryTab.GLOBAL_ONLINE -> {
                    selectLibraryTab(ExploreLibraryTab.GLOBAL_ONLINE)
                }
                currentRole == UserPreferencesManager.ROLE_USER -> {
                    triggerAiForCurrentFilter()
                }
                else -> {
                    loadActiveTabContent(forceCloudRefresh = true)
                }
            }
        }

        refreshDietaryLabel()
        updateSelectedCountryBadge()
        val initialTab = if (
            currentRole == UserPreferencesManager.ROLE_CHEF ||
            intent.getBooleanExtra(EXTRA_CHEF_INSPIRATION_MODE, false)
        ) {
            ExploreLibraryTab.GLOBAL_ONLINE
        } else {
            ExploreLibraryTab.CHEF_LIBRARY
        }
        selectLibraryTab(initialTab)
    }

    private fun isChefExploreMode(): Boolean {
        return UserPreferencesManager.isChef(this) ||
            currentRole == UserPreferencesManager.ROLE_CHEF ||
            intent.getBooleanExtra(EXTRA_CHEF_INSPIRATION_MODE, false)
    }

    override fun onResume() {
        super.onResume()
        currentRole = UserPreferencesManager.getUserRole(this)
        likedCommunityIds = FirebaseCloudSyncManager.getLikedCommunityRecipeIds(this)
        setupBottomNavigation()
        refreshDietaryLabel()
        syncDynamicExploreCategoryChips()
        if (isChefExploreMode() && activeTab == ExploreLibraryTab.USER_SHARE) {
            selectLibraryTab(ExploreLibraryTab.GLOBAL_ONLINE)
            return
        }
        updateTabRoleChrome()
        exploreAdapter.updateRoleAndTab(currentRole, activeTab, likedCommunityIds)
        if (activeTab == ExploreLibraryTab.GLOBAL_ONLINE) {
            hideNewlySavedAndReplenish()
        } else {
            loadActiveTabContent(forceCloudRefresh = true)
        }
    }

    private fun setupLibraryTabs() {
        btnTabChefLibrary.setOnClickListener { selectLibraryTab(ExploreLibraryTab.CHEF_LIBRARY) }
        btnTabUserShare.setOnClickListener {
            if (!isChefExploreMode()) {
                selectLibraryTab(ExploreLibraryTab.USER_SHARE)
            }
        }
        btnTabGlobalOnline.setOnClickListener { selectLibraryTab(ExploreLibraryTab.GLOBAL_ONLINE) }
    }

    private fun selectLibraryTab(tab: ExploreLibraryTab) {
        val chefMode = isChefExploreMode()
        val effectiveTab = if (chefMode && tab == ExploreLibraryTab.USER_SHARE) {
            ExploreLibraryTab.GLOBAL_ONLINE
        } else {
            tab
        }
        activeTab = effectiveTab
        btnTabUserShare.visibility = if (chefMode) View.GONE else View.VISIBLE

        val primaryColor = ContextCompat.getColor(this, R.color.primary_color)
        val whiteColor = ContextCompat.getColor(this, R.color.white)
        val inactiveTintColor = ContextCompat.getColor(this, R.color.secondary_tint)

        fun styleTab(button: MaterialButton, selected: Boolean) {
            button.backgroundTintList = ColorStateList.valueOf(if (selected) primaryColor else inactiveTintColor)
            button.setTextColor(if (selected) whiteColor else primaryColor)
            button.invalidate()
        }

        styleTab(btnTabChefLibrary, effectiveTab == ExploreLibraryTab.CHEF_LIBRARY)
        styleTab(btnTabUserShare, effectiveTab == ExploreLibraryTab.USER_SHARE)
        styleTab(btnTabGlobalOnline, effectiveTab == ExploreLibraryTab.GLOBAL_ONLINE)

        updateTabRoleChrome()
        exploreAdapter.updateRoleAndTab(currentRole, activeTab, likedCommunityIds)
        loadActiveTabContent(forceCloudRefresh = true)
    }

    private fun updateTabRoleChrome() {
        val chefMode = isChefExploreMode()
        btnTabUserShare.visibility = if (chefMode) View.GONE else View.VISIBLE
        if (chefMode && activeTab == ExploreLibraryTab.USER_SHARE) {
            activeTab = ExploreLibraryTab.GLOBAL_ONLINE
        }

        val isStandardUser = currentRole == UserPreferencesManager.ROLE_USER && !chefMode
        val isChefOrAdmin = chefMode || currentRole == UserPreferencesManager.ROLE_ADMIN

        tvExploreTitle.setText(if (chefMode) R.string.chef_inspiration_title else R.string.explore_title)

        // Global AI Chef card: strictly visible ONLY for USER role on Global Online tab
        cardGlobalAiChef.visibility =
            if (isStandardUser && activeTab == ExploreLibraryTab.GLOBAL_ONLINE) View.VISIBLE else View.GONE

        // Surprise Online Dish button & Featured Dinner card: Global Online tab only
        btnExploreSurpriseDish.visibility =
            if (activeTab == ExploreLibraryTab.GLOBAL_ONLINE) View.VISIBLE else View.GONE
        cardExploreFeaturedDinner.visibility =
            if (activeTab == ExploreLibraryTab.GLOBAL_ONLINE && cachedFeaturedDinner != null) View.VISIBLE else View.GONE

        when (activeTab) {
            ExploreLibraryTab.CHEF_LIBRARY -> {
                tvExploreSubtitle.text = getString(R.string.explore_subtitle_chef_library)
                tvExploreSectionTitle.text = getString(R.string.explore_section_chef_library)
                etExploreSearch.setHint(R.string.explore_search_hint_chef)
                if (isChefOrAdmin) {
                    cardExploreShareBanner.visibility = View.VISIBLE
                    tvExploreShareBannerTitle.text = getString(R.string.explore_share_banner_chef_title)
                    tvExploreShareBannerSub.text = getString(R.string.explore_share_banner_chef_sub)
                    tvExploreShareBannerCta.text = getString(R.string.explore_share_banner_chef_cta)
                } else {
                    cardExploreShareBanner.visibility = View.GONE
                }
            }
            ExploreLibraryTab.USER_SHARE -> {
                tvExploreSubtitle.text = getString(R.string.explore_subtitle_user_share)
                tvExploreSectionTitle.text = getString(R.string.explore_section_user_share)
                etExploreSearch.setHint(R.string.explore_search_hint_user_share)
                if (isStandardUser) {
                    cardExploreShareBanner.visibility = View.VISIBLE
                    tvExploreShareBannerTitle.text = getString(R.string.explore_share_banner_user_title)
                    tvExploreShareBannerSub.text = getString(R.string.explore_share_banner_user_sub)
                    tvExploreShareBannerCta.text = getString(R.string.explore_share_banner_cta)
                } else {
                    cardExploreShareBanner.visibility = View.GONE
                }
            }
            ExploreLibraryTab.GLOBAL_ONLINE -> {
                tvExploreSubtitle.text = getString(
                    if (chefMode) R.string.chef_inspiration_subtitle else R.string.explore_subtitle
                )
                tvExploreSectionTitle.text = getString(
                    if (chefMode) R.string.chef_inspiration_section_title else R.string.explore_menu_section_title
                )
                etExploreSearch.setHint(R.string.explore_search_hint)
                cardExploreShareBanner.visibility = View.GONE
            }
        }
    }

    private fun loadActiveTabContent(forceCloudRefresh: Boolean = false) {
        val query = etExploreSearch.text.toString().trim()
        if (isChefExploreMode() && activeTab == ExploreLibraryTab.USER_SHARE) {
            activeTab = ExploreLibraryTab.GLOBAL_ONLINE
            updateTabRoleChrome()
        }
        when (activeTab) {
            ExploreLibraryTab.CHEF_LIBRARY -> loadSharedLibraryTab(
                isChefLibrary = true,
                query = query,
                forceRefresh = forceCloudRefresh
            )
            ExploreLibraryTab.USER_SHARE -> {
                if (!isChefExploreMode()) {
                    loadSharedLibraryTab(
                        isChefLibrary = false,
                        query = query,
                        forceRefresh = forceCloudRefresh
                    )
                }
            }
            ExploreLibraryTab.GLOBAL_ONLINE -> {
                loadExploreMeals(
                    query = query,
                    category = selectedCategory,
                    country = selectedCountry
                )
                loadFeaturedDinnerIfNeeded(forceRefresh = forceCloudRefresh)
            }
        }
    }

    private fun loadSharedLibraryTab(
        isChefLibrary: Boolean,
        query: String,
        forceRefresh: Boolean
    ) {
        searchJob?.cancel()
        progressExploreLoading.visibility = View.VISIBLE
        layoutExploreEmpty.visibility = View.GONE
        btnExploreLoadMore.visibility = View.GONE
        tvExploreSourceBadge.text = if (isChefLibrary) {
            getString(R.string.explore_source_chef_loading)
        } else {
            getString(R.string.explore_source_community_loading)
        }

        searchJob = lifecycleScope.launch {
            val savedIds = RecipeRepository.getAllRecipes(this@ExploreMenuActivity)
                .filter { it.isSaved }
                .map { it.id }
                .toSet()

            val cached = if (isChefLibrary) cachedChefRecipes else cachedCommunityRecipes
            val sourceRecipes: List<Recipe> = if (!forceRefresh && cached.isNotEmpty()) {
                cached
            } else {
                val res = if (isChefLibrary) {
                    FirebaseCloudSyncManager.fetchPublicRecipes()
                } else {
                    FirebaseCloudSyncManager.fetchCommunityRecipes()
                }
                if (res.isSuccess) {
                    val mapped = res.getOrDefault(emptyList()).map { shared ->
                        shared.toLocalRecipe(isSaved = shared.id in savedIds)
                    }
                    if (isChefLibrary) cachedChefRecipes = mapped else cachedCommunityRecipes = mapped
                    tvExploreSourceBadge.text = if (isChefLibrary) {
                        getString(R.string.explore_source_chef_live)
                    } else {
                        getString(R.string.explore_source_community_live)
                    }
                    mapped
                } else {
                    tvExploreSourceBadge.text = getString(R.string.explore_source_offline)
                    cached
                }
            }

            progressExploreLoading.visibility = View.GONE
            val filtered = sourceRecipes.filter { recipe ->
                val matchesQuery = query.isBlank() ||
                    recipe.title.contains(query, ignoreCase = true) ||
                    recipe.category.contains(query, ignoreCase = true) ||
                    recipe.chefName.contains(query, ignoreCase = true) ||
                    recipe.ingredients.any { it.contains(query, ignoreCase = true) }
                val matchesCat = selectedCategory.equals("All", ignoreCase = true) ||
                    recipe.category.equals(selectedCategory, ignoreCase = true)
                val matchesCountry = selectedCountry.equals("All", ignoreCase = true) ||
                    recipe.country.contains(selectedCountry, ignoreCase = true)
                matchesQuery && matchesCat && matchesCountry
            }.map { it.copy(isSaved = it.id in savedIds) }
                .let { list ->
                    if (isChefLibrary) list.sortedByDescending { it.isFeatured } else list
                }

            currentRecipes = filtered.toMutableList()
            replacementQueue.clear()
            refreshVisibleListUi()
        }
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
                tvGlobalAiReply.text = formatDisplayAiReply(replyText, hidePreviewDuplicates = true)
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
                tvGlobalAiReply.text = formatDisplayAiReply(fallback.message, hidePreviewDuplicates = true)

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

    private fun formatDisplayAiReply(
        rawReply: String,
        hidePreviewDuplicates: Boolean = false
    ): CharSequence {
        return AiTextFormatter.formatAiText(
            context = this,
            rawText = rawReply,
            hidePreviewDuplicates = hidePreviewDuplicates
        )
    }

    private fun styleFilterChip(chip: Chip) {
        val density = resources.displayMetrics.density
        val primaryColor = ContextCompat.getColor(this, R.color.primary_color)
        val whiteColor = ContextCompat.getColor(this, R.color.white)
        val surfaceColor = ContextCompat.getColor(this, R.color.card_surface)
        val textPrimary = ContextCompat.getColor(this, R.color.text_primary)
        val dividerColor = ContextCompat.getColor(this, R.color.divider_gray)

        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf()
        )
        chip.chipBackgroundColor = ColorStateList(states, intArrayOf(primaryColor, surfaceColor))
        chip.setTextColor(ColorStateList(states, intArrayOf(whiteColor, textPrimary)))
        chip.chipStrokeColor = ColorStateList(states, intArrayOf(primaryColor, dividerColor))
        chip.chipStrokeWidth = 1f * density
        chip.shapeAppearanceModel = chip.shapeAppearanceModel
            .toBuilder()
            .setAllCornerSizes(16f * density)
            .build()
        chip.isCheckedIconVisible = false
        chip.setEnsureMinTouchTargetSize(false)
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
                styleFilterChip(this)
            }
            chipGroupExploreCountries.addView(chip)
        }

        chipGroupExploreCountries.setOnCheckedStateChangeListener { group, checkedIds ->
            val checkedId = checkedIds.firstOrNull()
            val chip = checkedId?.let { group.findViewById<Chip>(it) }
            selectedCountry = (chip?.tag as? String)?.ifBlank { "All" } ?: "All"
            updateSelectedCountryBadge()
            loadActiveTabContent(forceCloudRefresh = false)
        }

        tvExploreCountryBadge.setOnClickListener {
            selectedCountry = "All"
            val firstChip = chipGroupExploreCountries.getChildAt(0) as? Chip
            firstChip?.isChecked = true
            updateSelectedCountryBadge()
            loadActiveTabContent(forceCloudRefresh = false)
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

        val orderedCoreCategories = listOf(
            getString(R.string.category_all),
            getString(R.string.cat_drinks),
            getString(R.string.cat_coffee),
            getString(R.string.cat_asian),
            getString(R.string.cat_western),
            getString(R.string.cat_burger),
            getString(R.string.cat_pizza),
            getString(R.string.dietary_healthy),
            getString(R.string.cat_chicken),
            getString(R.string.cat_beef),
            getString(R.string.cat_seafood),
            getString(R.string.dietary_vegetarian),
            getString(R.string.cat_dessert),
            getString(R.string.cat_pasta),
            getString(R.string.category_breakfast)
        )

        val allCats = LinkedHashMap<String, String>()
        orderedCoreCategories.forEach { allCats[it.lowercase()] = it }
        RecipeRepository.getAllCategories(this).forEach { cat ->
            val key = cat.lowercase()
            if (!allCats.containsKey(key)) allCats[key] = cat
        }

        allCats.values.forEach { category ->
            if (!existingChipLabels.contains(category.lowercase())) {
                val dynamicChip = Chip(
                    this,
                    null,
                    com.google.android.material.R.attr.chipStyle
                ).apply {
                    id = View.generateViewId()
                    text = category
                    isCheckable = true
                    isChecked = category.equals(selectedCategory, ignoreCase = true)
                    textSize = 12f
                    styleFilterChip(this)
                }
                chipGroupExploreCategories.addView(dynamicChip)
                existingChipLabels.add(category.lowercase())
            }
        }
    }

    private fun setupSearchAndCategoryFilters() {
        btnExploreSearch.setOnClickListener {
            hideKeyboard(etExploreSearch)
            loadActiveTabContent(forceCloudRefresh = false)
        }

        etExploreSearch.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard(v)
                loadActiveTabContent(forceCloudRefresh = false)
                true
            } else {
                false
            }
        }

        chipGroupExploreCategories.setOnCheckedStateChangeListener { group, checkedIds ->
            val checkedId = checkedIds.firstOrNull()
            val chip = checkedId?.let { group.findViewById<Chip>(it) }
            selectedCategory = chip?.text?.toString()?.trim().orEmpty().ifBlank { "All" }
            loadActiveTabContent(forceCloudRefresh = false)
        }
    }

    private fun loadExploreMeals(query: String, category: String, country: String = selectedCountry) {
        searchJob?.cancel()
        progressExploreLoading.visibility = View.VISIBLE
        layoutExploreEmpty.visibility = View.GONE
        btnExploreLoadMore.visibility = View.GONE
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

    /**
     * Fetches a one-tap random full dish from TheMealDB V1 (`random.php`) and opens it directly,
     * falling back cleanly to a random local recipe when offline.
     */
    private fun launchSurpriseOnlineDish() {
        if (isFetchingSurprise) return
        isFetchingSurprise = true
        btnExploreSurpriseDish.isEnabled = false
        btnExploreSurpriseDish.text = getString(R.string.explore_surprise_loading)

        lifecycleScope.launch {
            try {
                val randomOnline = ExploreApiRepository.fetchRandomOnlineMeal(applicationContext)
                if (randomOnline != null) {
                    openOnlineOrLocalRecipe(randomOnline, openAiBot = false)
                } else {
                    val localPool = RecipeRepository.getAllRecipes(this@ExploreMenuActivity)
                    val fallbackPick = localPool.randomOrNull()
                    if (fallbackPick != null) {
                        Toast.makeText(
                            this@ExploreMenuActivity,
                            "Offline fallback: picked \"${fallbackPick.title}\"!",
                            Toast.LENGTH_SHORT
                        ).show()
                        openRecipeDetail(fallbackPick.id, openAiBot = false)
                    } else {
                        Toast.makeText(
                            this@ExploreMenuActivity,
                            "No surprise dishes available right now.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } finally {
                isFetchingSurprise = false
                btnExploreSurpriseDish.isEnabled = true
                btnExploreSurpriseDish.text = getString(R.string.explore_btn_surprise_dish)
            }
        }
    }

    /**
     * Loads the optional free no-auth Featured Dinner card (`recipe-api.com/api/v1/dinner`)
     * when online on the Global Online tab. Silently hides when offline or unavailable.
     */
    private fun loadFeaturedDinnerIfNeeded(forceRefresh: Boolean = false) {
        if (activeTab != ExploreLibraryTab.GLOBAL_ONLINE) {
            cardExploreFeaturedDinner.visibility = View.GONE
            return
        }
        val existingDinner = cachedFeaturedDinner
        if (existingDinner != null && !forceRefresh) {
            bindFeaturedDinnerCard(existingDinner)
            return
        }
        if (hasAttemptedFeaturedDinner && !forceRefresh) return
        if (!ExploreApiRepository.isNetworkAvailable(applicationContext)) {
            cardExploreFeaturedDinner.visibility = View.GONE
            return
        }

        hasAttemptedFeaturedDinner = true
        lifecycleScope.launch {
            val dinner = ExploreApiRepository.fetchFeaturedDinnerFromRecipeApi(applicationContext)
            cachedFeaturedDinner = dinner
            if (dinner != null && activeTab == ExploreLibraryTab.GLOBAL_ONLINE) {
                bindFeaturedDinnerCard(dinner)
            } else {
                cardExploreFeaturedDinner.visibility = View.GONE
            }
        }
    }

    private fun bindFeaturedDinnerCard(dinner: Recipe) {
        tvFeaturedDinnerTitle.text = dinner.title
        tvFeaturedDinnerMeta.text = "⏱ ${dinner.prepTime} • 🔥 ${dinner.calories} • ${dinner.country}"
        cardExploreFeaturedDinner.visibility = View.VISIBLE
    }

    private fun refreshVisibleListUi() {
        exploreAdapter.updateRoleAndTab(currentRole, activeTab, likedCommunityIds)
        exploreAdapter.submitList(currentRecipes.toList())
        updateResultsCount()
        val isEmpty = currentRecipes.isEmpty()
        layoutExploreEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        rvExploreRecipes.visibility = if (isEmpty) View.GONE else View.VISIBLE
        btnExploreLoadMore.visibility =
            if (!isEmpty && activeTab == ExploreLibraryTab.GLOBAL_ONLINE) View.VISIBLE else View.GONE

        if (isEmpty) {
            when (activeTab) {
                ExploreLibraryTab.CHEF_LIBRARY -> {
                    tvExploreEmpty.text = getString(R.string.explore_empty_chef_library)
                    btnExploreEmptyAskAi.text = if (
                        currentRole == UserPreferencesManager.ROLE_CHEF ||
                        currentRole == UserPreferencesManager.ROLE_ADMIN
                    ) {
                        getString(R.string.explore_share_banner_chef_cta)
                    } else {
                        getString(R.string.explore_btn_browse_global)
                    }
                }
                ExploreLibraryTab.USER_SHARE -> {
                    tvExploreEmpty.text = getString(R.string.explore_empty_user_share)
                    btnExploreEmptyAskAi.text = if (currentRole == UserPreferencesManager.ROLE_USER) {
                        getString(R.string.explore_share_banner_cta)
                    } else {
                        getString(R.string.explore_btn_browse_global)
                    }
                }
                ExploreLibraryTab.GLOBAL_ONLINE -> {
                    tvExploreEmpty.text = getString(R.string.explore_empty_results)
                    val label = buildCurrentFilterDisplayLabel()
                    btnExploreEmptyAskAi.text = if (currentRole == UserPreferencesManager.ROLE_USER) {
                        getString(R.string.explore_btn_ask_ai_empty, label)
                    } else {
                        getString(R.string.explore_btn_refresh_new)
                    }
                }
            }
        }
    }

    private fun buildCurrentFilterDisplayLabel(): String {
        val query = etExploreSearch.text.toString().trim()
        val parts = mutableListOf<String>()
        if (!selectedCountry.equals("All", ignoreCase = true)) parts.add(selectedCountry)
        if (query.isNotBlank()) {
            parts.add(query)
        } else if (!selectedCategory.equals("All", ignoreCase = true)) {
            parts.add(selectedCategory)
        }
        return parts.joinToString(" ").ifBlank { "New Recipe" }
    }

    private fun triggerAiForCurrentFilter() {
        val label = buildCurrentFilterDisplayLabel()
        val prompt = if (ExploreApiRepository.isDrinkCategory(selectedCategory) || ExploreApiRepository.isDrinkQuery(label)) {
            "Give me a delicious $label drink recipe"
        } else {
            "Give me an authentic $label recipe"
        }
        etGlobalAiPrompt.setText(prompt)
        exploreScrollView.smoothScrollTo(0, 0)
        sendGlobalAiPrompt(prompt)
    }

    /**
     * Unlimited pagination: appends another batch of fresh, unsaved dishes & drinks
     * (from the queued pool first, then directly from TheMealDB / TheCocktailDB rotating buckets).
     */
    private fun loadMoreExploreItems() {
        if (isLoadingMore) return
        isLoadingMore = true
        btnExploreLoadMore.isEnabled = false
        btnExploreLoadMore.text = getString(R.string.explore_loading_more)

        lifecycleScope.launch {
            try {
                var addedCount = 0
                while (addedCount < LOAD_MORE_BATCH_SIZE && replacementQueue.isNotEmpty()) {
                    if (pullNextReplacementIntoList() != null) {
                        addedCount++
                    }
                }

                if (addedCount < LOAD_MORE_BATCH_SIZE) {
                    val remaining = LOAD_MORE_BATCH_SIZE - addedCount
                    val visibleIds = currentRecipes.map { it.id }.toSet() + replacementQueue.map { it.id }
                    val visibleTitles = currentRecipes.map { it.title.trim().lowercase() }.toSet() +
                        replacementQueue.map { it.title.trim().lowercase() }

                    val freshBatch = ExploreApiRepository.fetchFreshReplacementMeals(
                        context = applicationContext,
                        excludeIds = visibleIds,
                        excludeTitles = visibleTitles,
                        category = selectedCategory,
                        country = selectedCountry,
                        count = remaining + 4
                    )

                    freshBatch.forEach { recipe ->
                        val titleKey = recipe.title.trim().lowercase()
                        val alreadyVisible = currentRecipes.any {
                            it.id == recipe.id || it.title.trim().lowercase() == titleKey
                        }
                        if (!alreadyVisible) {
                            if (addedCount < LOAD_MORE_BATCH_SIZE) {
                                currentRecipes.add(recipe)
                                addedCount++
                            } else {
                                replacementQueue.add(recipe)
                            }
                        }
                    }
                }

                refreshVisibleListUi()
                if (addedCount == 0) {
                    AppNotificationBanner.show(
                        rootView = mainRoot,
                        title = "All Caught Up",
                        message = "Tap ↻ New or try Ask Global AI Chef for custom ideas!",
                        iconRes = R.drawable.ic_sparkle,
                        anchorView = findViewById(R.id.bottomNav)
                    )
                }
            } finally {
                isLoadingMore = false
                btnExploreLoadMore.isEnabled = true
                btnExploreLoadMore.text = getString(R.string.explore_btn_load_more)
            }
        }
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
                    count = 8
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
        tvExploreResultsCount.text = when (activeTab) {
            ExploreLibraryTab.CHEF_LIBRARY -> if (count == 1) "1 menu" else "$count menus"
            ExploreLibraryTab.USER_SHARE -> if (count == 1) "1 shared" else "$count shared"
            ExploreLibraryTab.GLOBAL_ONLINE -> if (count == 1) "1 new" else "$count new"
        }
    }

    private fun setupRecyclerView() {
        exploreAdapter = ExploreDishAdapter(
            onCardClick = { recipe -> openOnlineOrLocalRecipe(recipe, openAiBot = false) },
            onSaveToggleClick = { recipe -> handleSaveOrCloneDish(recipe) },
            onAskAiOrModerateClick = { recipe ->
                if (currentRole == UserPreferencesManager.ROLE_ADMIN &&
                    activeTab != ExploreLibraryTab.GLOBAL_ONLINE
                ) {
                    confirmAdminDeleteSharedRecipe(recipe)
                } else {
                    openOnlineOrLocalRecipe(recipe, openAiBot = true)
                }
            },
            onLikeClick = { recipe -> handleCommunityLikeToggle(recipe) }
        )
        rvExploreRecipes.layoutManager = LinearLayoutManager(this)
        rvExploreRecipes.adapter = exploreAdapter
    }

    private fun handleCommunityLikeToggle(recipe: Recipe) {
        lifecycleScope.launch {
            val res = FirebaseCloudSyncManager.toggleLikeCommunityRecipe(this@ExploreMenuActivity, recipe.id)
            if (res.isSuccess) {
                val (nowLiked, newCount) = res.getOrThrow()
                if (nowLiked) likedCommunityIds.add(recipe.id) else likedCommunityIds.remove(recipe.id)
                val updated = recipe.copy(likesCount = newCount)
                cachedCommunityRecipes = cachedCommunityRecipes.map { if (it.id == recipe.id) updated else it }
                updateRecipeItemInList(updated)
                exploreAdapter.updateRoleAndTab(currentRole, activeTab, likedCommunityIds)
            } else {
                Toast.makeText(
                    this@ExploreMenuActivity,
                    res.exceptionOrNull()?.message ?: "Could not update like.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun confirmAdminDeleteSharedRecipe(recipe: Recipe) {
        val isChefLib = activeTab == ExploreLibraryTab.CHEF_LIBRARY
        val libName = if (isChefLib) "Chef Library" else "User Share Library"
        MaterialAlertDialogBuilder(this)
            .setTitle("Remove from $libName?")
            .setMessage("Delete \"${recipe.title}\" by ${recipe.chefName} from $libName?")
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch {
                    val res = if (isChefLib) {
                        FirebaseCloudSyncManager.deletePublicRecipe(recipe.id)
                    } else {
                        FirebaseCloudSyncManager.deleteCommunityRecipe(recipe.id)
                    }
                    if (res.isSuccess) {
                        currentRecipes.removeAll { it.id == recipe.id }
                        if (isChefLib) {
                            cachedChefRecipes = cachedChefRecipes.filterNot { it.id == recipe.id }
                        } else {
                            cachedCommunityRecipes = cachedCommunityRecipes.filterNot { it.id == recipe.id }
                        }
                        refreshVisibleListUi()
                        Toast.makeText(this@ExploreMenuActivity, "Removed from $libName.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(
                            this@ExploreMenuActivity,
                            res.exceptionOrNull()?.message ?: "Failed to remove recipe.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun handleSaveOrCloneDish(recipe: Recipe) {
        if (activeTab != ExploreLibraryTab.GLOBAL_ONLINE) {
            if (currentRole == UserPreferencesManager.ROLE_CHEF) {
                val cloneId = "chef_draft_${System.currentTimeMillis()}"
                val cloned = recipe.copy(
                    id = cloneId,
                    isSaved = true,
                    librarySource = FirebaseCloudSyncManager.SOURCE_LOCAL,
                    authorUid = FirebaseAuthHelper.currentVerifiedUser()?.uid.orEmpty(),
                    authorRole = UserPreferencesManager.ROLE_CHEF
                )
                RecipeRepository.ensureCategoryRegistered(this, cloned.category)
                RecipeRepository.addOrUpdateRecipe(this, cloned)
                AppNotificationBanner.show(
                    rootView = mainRoot,
                    title = "Cloned to Drafts 📋",
                    message = "\"${cloned.title}\" added to your personal drafts",
                    iconRes = R.drawable.ic_check,
                    anchorView = findViewById(R.id.bottomNav),
                    actionLabel = "Edit",
                    onAction = {
                        val editIntent = Intent(this, AddRecipeActivity::class.java).apply {
                            putExtra(AddRecipeActivity.EXTRA_EDIT_RECIPE_ID, cloned.id)
                            putExtra(AddRecipeActivity.EXTRA_INITIAL_TAB, AddRecipeActivity.TAB_MANUAL)
                        }
                        startActivity(editIntent)
                    }
                )
            } else {
                val existing = RecipeRepository.getRecipeById(this, recipe.id)
                val nowSaved = if (existing != null) {
                    RecipeRepository.toggleFavorite(this, recipe.id)
                } else {
                    RecipeRepository.ensureCategoryRegistered(this, recipe.category)
                    RecipeRepository.addOrUpdateRecipe(this, recipe.copy(isSaved = true))
                    true
                }
                val updated = recipe.copy(isSaved = nowSaved)
                updateRecipeItemInList(updated)
                AppNotificationBanner.show(
                    rootView = mainRoot,
                    title = if (nowSaved) "Saved to Menu" else "Removed from Saved",
                    message = "\"${recipe.title}\" • ${recipe.category}",
                    iconRes = R.drawable.ic_bookmark,
                    anchorView = findViewById(R.id.bottomNav)
                )
            }
            return
        }

        if (currentRole == UserPreferencesManager.ROLE_CHEF) {
            lifecycleScope.launch {
                val fullRecipe = ExploreApiRepository.fetchFullMealDetails(
                    context = applicationContext,
                    recipe = recipe
                )
                val cloned = fullRecipe.copy(
                    id = "chef_draft_${System.currentTimeMillis()}",
                    chefName = UserPreferencesManager.getChefName(this@ExploreMenuActivity),
                    isSaved = true,
                    librarySource = FirebaseCloudSyncManager.SOURCE_LOCAL,
                    authorUid = FirebaseAuthHelper.currentVerifiedUser()?.uid.orEmpty(),
                    authorRole = UserPreferencesManager.ROLE_CHEF
                )
                RecipeRepository.ensureCategoryRegistered(this@ExploreMenuActivity, cloned.category)
                RecipeRepository.addOrUpdateRecipe(this@ExploreMenuActivity, cloned)
                AppNotificationBanner.show(
                    rootView = mainRoot,
                    title = "Cloned to Chef Drafts 📥",
                    message = "\"${cloned.title}\" ready to customize & publish",
                    iconRes = R.drawable.ic_check,
                    anchorView = findViewById(R.id.bottomNav),
                    actionLabel = "Edit Draft",
                    onAction = {
                        val editIntent = Intent(this@ExploreMenuActivity, AddRecipeActivity::class.java).apply {
                            putExtra(AddRecipeActivity.EXTRA_EDIT_RECIPE_ID, cloned.id)
                            putExtra(AddRecipeActivity.EXTRA_INITIAL_TAB, AddRecipeActivity.TAB_MANUAL)
                        }
                        startActivity(editIntent)
                    }
                )
            }
            return
        }

        handleSaveOrToggleOnlineDish(recipe)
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
                    existingCategories = existingCategories,
                    isDrinkSource = fullRecipe.id.startsWith("drinkdb_")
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
            val finalRecipe = if (activeTab != ExploreLibraryTab.GLOBAL_ONLINE) {
                val merged = recipe.copy(isSaved = existing?.isSaved ?: recipe.isSaved)
                RecipeRepository.addOrUpdateRecipe(this@ExploreMenuActivity, merged)
                merged
            } else if (existing != null && existing.ingredients.size >= 2) {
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
            openRecipeDetail(
                finalRecipe.id,
                openAiBot = openAiBot && currentRole == UserPreferencesManager.ROLE_USER
            )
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
        val bottomNav = findViewById<LinearLayout>(R.id.bottomNav)
        if (UserPreferencesManager.isChef(this)) {
            ChefBottomNavHelper.bindChefBottomNav(
                activity = this,
                bottomNav = bottomNav,
                activeTab = ChefBottomNavHelper.ChefNavTab.INSPIRATION,
                onSameTabReselect = {
                    exploreScrollView.smoothScrollTo(0, 0)
                    loadActiveTabContent(forceCloudRefresh = true)
                }
            )
            return
        }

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
            loadActiveTabContent(forceCloudRefresh = true)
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
        private val onAskAiOrModerateClick: (Recipe) -> Unit,
        private val onLikeClick: (Recipe) -> Unit
    ) : RecyclerView.Adapter<ExploreDishAdapter.DishViewHolder>() {

        private var items: List<Recipe> = emptyList()
        private var currentRole: String = UserPreferencesManager.ROLE_USER
        private var activeTab: ExploreLibraryTab = ExploreLibraryTab.CHEF_LIBRARY
        private var likedIds: Set<String> = emptySet()

        fun updateRoleAndTab(role: String, tab: ExploreLibraryTab, liked: Set<String>) {
            currentRole = role
            activeTab = tab
            likedIds = liked.toSet()
            notifyDataSetChanged()
        }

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
            private val llAuthorRow: View = itemView.findViewById(R.id.llExploreAuthorRow)
            private val ivAuthorAvatar: ImageView = itemView.findViewById(R.id.ivExploreAuthorAvatar)
            private val tvAuthorName: TextView = itemView.findViewById(R.id.tvExploreAuthorName)
            private val tvRoleBadge: TextView = itemView.findViewById(R.id.tvExploreRoleBadge)
            private val btnLike: MaterialButton = itemView.findViewById(R.id.btnExploreLike)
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
                ProfilePhotoCodec.bindRecipePhoto(
                    imageView = ivDishThumb,
                    imageUri = recipe.imageUri,
                    photoBase64 = recipe.photoBase64,
                    fallbackResId = fallbackRes
                )

                val primaryColor = ContextCompat.getColor(context, R.color.primary_color)
                val dangerColor = ContextCompat.getColor(context, R.color.favorite_red)
                val goldColor = ContextCompat.getColor(context, R.color.accent_gold)
                val softTint = ContextCompat.getColor(context, R.color.secondary_tint)
                val surfaceWhite = ContextCompat.getColor(context, R.color.card_surface)
                val whiteColor = ContextCompat.getColor(context, R.color.white)

                when (activeTab) {
                    ExploreLibraryTab.CHEF_LIBRARY -> {
                        llAuthorRow.visibility = View.VISIBLE
                        ProfilePhotoCodec.bindProfileAvatar(ivAuthorAvatar, recipe.authorAvatarBase64, "", defaultIconPaddingDp = 3)
                        tvAuthorName.text = "Chef ${recipe.chefName}"
                        if (recipe.isFeatured) {
                            tvRoleBadge.text = context.getString(R.string.badge_admin_pick)
                            tvRoleBadge.setTextColor(goldColor)
                        } else {
                            tvRoleBadge.text = context.getString(R.string.badge_chef_verified)
                            tvRoleBadge.setTextColor(primaryColor)
                        }
                        btnLike.visibility = View.GONE
                    }
                    ExploreLibraryTab.USER_SHARE -> {
                        llAuthorRow.visibility = View.VISIBLE
                        ProfilePhotoCodec.bindProfileAvatar(ivAuthorAvatar, recipe.authorAvatarBase64, "", defaultIconPaddingDp = 3)
                        tvAuthorName.text = context.getString(R.string.label_shared_by_user, recipe.chefName)
                        tvRoleBadge.text = context.getString(R.string.badge_user_share)
                        tvRoleBadge.setTextColor(primaryColor)
                        btnLike.visibility = View.VISIBLE
                        val isLiked = recipe.id in likedIds
                        btnLike.text = if (isLiked) "❤️ ${recipe.likesCount}" else "🤍 ${recipe.likesCount}"
                        btnLike.backgroundTintList = ColorStateList.valueOf(if (isLiked) softTint else surfaceWhite)
                        btnLike.setTextColor(if (isLiked) dangerColor else primaryColor)
                    }
                    ExploreLibraryTab.GLOBAL_ONLINE -> {
                        llAuthorRow.visibility = View.GONE
                        btnLike.visibility = View.GONE
                    }
                }

                // Primary Save / Clone Button
                if (currentRole == UserPreferencesManager.ROLE_CHEF) {
                    btnSaveToggle.text = context.getString(R.string.explore_btn_clone_drafts)
                    btnSaveToggle.backgroundTintList = ColorStateList.valueOf(softTint)
                    btnSaveToggle.setTextColor(primaryColor)
                    btnSaveToggle.strokeColor = ColorStateList.valueOf(primaryColor)
                } else if (recipe.isSaved) {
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

                // Secondary Button: USER -> Ask AI | CHEF -> Hidden | ADMIN -> Remove (on shared tabs)
                when {
                    currentRole == UserPreferencesManager.ROLE_CHEF -> {
                        btnAskAi.visibility = View.GONE
                    }
                    currentRole == UserPreferencesManager.ROLE_ADMIN -> {
                        if (activeTab == ExploreLibraryTab.GLOBAL_ONLINE) {
                            btnAskAi.visibility = View.GONE
                        } else {
                            btnAskAi.visibility = View.VISIBLE
                            btnAskAi.text = context.getString(R.string.btn_admin_remove_short)
                            btnAskAi.backgroundTintList = ColorStateList.valueOf(dangerColor)
                            btnAskAi.setTextColor(whiteColor)
                        }
                    }
                    else -> {
                        btnAskAi.visibility = View.VISIBLE
                        btnAskAi.text = context.getString(R.string.explore_btn_ask_ai)
                        btnAskAi.backgroundTintList = ColorStateList.valueOf(primaryColor)
                        btnAskAi.setTextColor(whiteColor)
                    }
                }

                itemView.setOnClickListener { onCardClick(recipe) }
                btnSaveToggle.setOnClickListener { onSaveToggleClick(recipe) }
                btnAskAi.setOnClickListener { onAskAiOrModerateClick(recipe) }
                btnLike.setOnClickListener { onLikeClick(recipe) }
            }
        }
    }
}
