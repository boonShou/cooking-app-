package com.example.cookingrecipeui

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import coil.load
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_ADMIN_PREVIEW = "extra_admin_preview"
    }

    private lateinit var homeScrollView: ScrollView
    private lateinit var ivHomeAvatar: ImageView
    private lateinit var tvGreetingLabel: TextView
    private lateinit var tvGreetingName: TextView
    private lateinit var btnAddMenu: ImageButton
    private lateinit var btnSparkle: ImageButton
    private lateinit var btnNotification: ImageButton
    private lateinit var cardChefStudioBanner: MaterialCardView
    private lateinit var tvChefStudioSubtitle: TextView
    private lateinit var cardAdminBanner: MaterialCardView
    private lateinit var etSearch: EditText
    private lateinit var tvSectionPopular: TextView
    private lateinit var llRecipesContainer: LinearLayout
    private lateinit var tvEmptyRecipes: TextView

    private var selectedCategory: String? = null
    private var searchQuery: String = ""
    private var displayLimit: Int = 25

    private data class CategoryChip(
        val name: String,
        val meta: CategoryVisualMeta,
        val container: LinearLayout,
        val card: MaterialCardView,
        val icon: ImageView,
        val emoji: TextView,
        val label: TextView
    )

    private lateinit var llHomeCategoriesRow: LinearLayout
    private val categoryChips = mutableListOf<CategoryChip>()

    override fun onCreate(savedInstanceState: Bundle?) {
        UserPreferencesManager.applySavedThemeAndLanguage(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        val mainView = findViewById<View>(R.id.main)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        homeScrollView = findViewById(R.id.homeScrollView)
        ivHomeAvatar = findViewById(R.id.ivHomeAvatar)
        tvGreetingLabel = findViewById(R.id.tvGreetingLabel)
        tvGreetingName = findViewById(R.id.tvGreetingName)
        cardChefStudioBanner = findViewById(R.id.cardChefStudioBanner)
        tvChefStudioSubtitle = findViewById(R.id.tvChefStudioSubtitle)
        cardAdminBanner = findViewById(R.id.cardAdminBanner)
        etSearch = findViewById(R.id.etSearch)
        tvSectionPopular = findViewById(R.id.tvSectionPopular)
        llRecipesContainer = findViewById(R.id.llRecipesContainer)
        tvEmptyRecipes = findViewById(R.id.tvEmptyRecipes)

        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnHomeLanguage))
        btnAddMenu = findViewById(R.id.btnAddMenu)
        btnSparkle = findViewById(R.id.btnSparkle)
        btnNotification = findViewById(R.id.btnNotification)
        val btnSearchOrange = findViewById<ImageButton>(R.id.btnSearchOrange)

        cardChefStudioBanner.setOnClickListener {
            startActivity(Intent(this, AddRecipeActivity::class.java))
        }
        cardAdminBanner.setOnClickListener {
            ChefBottomNavHelper.routeByRole(
                this,
                role = UserPreferencesManager.ROLE_ADMIN,
                clearBackStack = true
            )
            finish()
        }

        val navHome = findViewById<LinearLayout>(R.id.navHome)
        val navPlan = findViewById<LinearLayout>(R.id.navPlan)
        val navExplore = findViewById<LinearLayout>(R.id.navExplore)
        val navSaved = findViewById<LinearLayout>(R.id.navSaved)
        val navProfile = findViewById<LinearLayout>(R.id.navProfile)

        llHomeCategoriesRow = findViewById(R.id.llHomeCategoriesRow)

        syncDynamicCategoryChips()

        val tvSeeAllCategories = findViewById<TextView>(R.id.tvSeeAllCategories)
        val btnFilterCategories = findViewById<ImageButton>(R.id.btnFilterCategories)

        val openCategories: (String?) -> Unit = { category ->
            val intent = Intent(this, CategoriesActivity::class.java).apply {
                if (category != null) {
                    putExtra("SELECTED_CATEGORY", category)
                }
            }
            startActivity(intent)
        }

        tvSeeAllCategories.setOnClickListener { openCategories(selectedCategory) }
        btnFilterCategories.setOnClickListener { openCategories(selectedCategory) }

        btnAddMenu.setOnClickListener {
            startActivity(Intent(this, AddRecipeActivity::class.java))
        }

        btnSparkle.setOnClickListener {
            startActivity(Intent(this, SmartAssistantActivity::class.java))
        }

        btnNotification.setOnClickListener {
            startActivity(Intent(this, MealPlannerActivity::class.java))
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                renderRecipes()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        etSearch.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard(v)
                renderRecipes()
                true
            } else {
                false
            }
        }

        btnSearchOrange.setOnClickListener {
            hideKeyboard(etSearch)
            searchQuery = etSearch.text.toString().trim()
            renderRecipes()
        }

        navHome.setOnClickListener {
            homeScrollView.smoothScrollTo(0, 0)
        }

        navPlan.setOnClickListener {
            startActivity(Intent(this, MealPlannerActivity::class.java))
        }

        navExplore.setOnClickListener {
            startActivity(Intent(this, ExploreMenuActivity::class.java))
        }

        navSaved.setOnClickListener {
            startActivity(Intent(this, SavedActivity::class.java))
        }

        navProfile.setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        restoreLastSelectedCategory()
        applyRoleBasedUi()

        // Ensure unverified leftover sessions are cleared; if verified user is signed in,
        // pull their latest personal Cloud Firestore data & authoritative role in the background.
        FirebaseAuthHelper.clearUnverifiedSession()
        if (FirebaseAuthHelper.isVerifiedSignedIn()) {
            lifecycleScope.launch {
                val syncResult = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    FirebaseCloudSyncManager.syncOnSignIn(applicationContext)
                }
                if (syncResult.success && !isFinishing && !isDestroyed) {
                    applyRoleBasedUi()
                    syncDynamicCategoryChips()
                    restoreLastSelectedCategory()
                    renderRecipes()
                }
            }
        }

        // Sync global categories and featured Admin Pick menus from Firestore (public read)
        lifecycleScope.launch {
            val syncedCatsAndPicks = kotlinx.coroutines.withContext(Dispatchers.IO) {
                FirebaseCloudSyncManager.syncGlobalCategoriesToLocal(applicationContext)
                val featuredPicks = FirebaseCloudSyncManager.fetchPublicRecipes()
                    .getOrNull()
                    ?.filter { it.isFeatured }
                    .orEmpty()
                featuredPicks.forEach { pick ->
                    val existing = RecipeRepository.getRecipeById(applicationContext, pick.id)
                    val merged = pick.toLocalRecipe(isSaved = existing?.isSaved ?: false)
                    RecipeRepository.addOrUpdateRecipe(applicationContext, merged)
                }
                featuredPicks.isNotEmpty()
            }
            if (!isFinishing && !isDestroyed) {
                syncDynamicCategoryChips()
                restoreLastSelectedCategory()
                if (syncedCatsAndPicks) renderRecipes()
            }
        }

        // Silently pre-warm offline Gemma 3 1B (extracts bundled asset once on first launch)
        lifecycleScope.launch(Dispatchers.IO) {
            LocalGemmaChefEngine.initializeAsync(applicationContext)
        }
    }

    override fun onResume() {
        super.onResume()
        val isAdminPreview = intent.getBooleanExtra(EXTRA_ADMIN_PREVIEW, false)
        // Dedicated role home separation: Chefs operate inside ChefStudioActivity
        // and Admins operate inside AdminDashboardActivity unless explicitly previewing User Home.
        if (UserPreferencesManager.isChef(this)) {
            ChefBottomNavHelper.routeByRole(this, role = UserPreferencesManager.ROLE_CHEF, clearBackStack = true)
            finish()
            return
        }
        if (UserPreferencesManager.isAdmin(this) && !isAdminPreview) {
            ChefBottomNavHelper.routeByRole(this, role = UserPreferencesManager.ROLE_ADMIN, clearBackStack = true)
            finish()
            return
        }
        applyRoleBasedUi()
        syncDynamicCategoryChips()
        restoreLastSelectedCategory()
        renderRecipes()
        FirebaseCloudSyncManager.autoSyncInBackground(this)
        if (!isAdminPreview && FirebaseAuthHelper.isVerifiedSignedIn()) {
            lifecycleScope.launch {
                val latestRole = FirebaseCloudSyncManager.refreshCurrentUserRole(this@MainActivity)
                if (!isFinishing && !isDestroyed) {
                    if (latestRole == UserPreferencesManager.ROLE_ADMIN) {
                        ChefBottomNavHelper.routeByRole(
                            this@MainActivity,
                            role = UserPreferencesManager.ROLE_ADMIN,
                            clearBackStack = true
                        )
                        finish()
                    } else if (latestRole == UserPreferencesManager.ROLE_CHEF) {
                        ChefBottomNavHelper.routeByRole(
                            this@MainActivity,
                            role = UserPreferencesManager.ROLE_CHEF,
                            clearBackStack = true
                        )
                        finish()
                    }
                }
            }
        }
    }

    private fun applyRoleBasedUi() {
        val role = UserPreferencesManager.getUserRole(this)
        val rawName = UserPreferencesManager.getChefName(this).ifBlank { UserPreferencesManager.DEFAULT_CHEF_NAME }
        val profile = UserPreferencesManager.getProfileDetails(this)
        val verifiedUser = FirebaseAuthHelper.currentVerifiedUser()

        if (profile.photoBase64.isNotBlank() || profile.photoUrl.isNotBlank() || verifiedUser?.photoUrl != null) {
            ProfilePhotoCodec.bindProfileAvatar(
                imageView = ivHomeAvatar,
                photoBase64 = profile.photoBase64,
                photoUrl = profile.photoUrl.ifBlank { verifiedUser?.photoUrl?.toString().orEmpty() },
                defaultIconPaddingDp = 8
            )
        } else {
            ivHomeAvatar.setPadding(0, 0, 0, 0)
            ivHomeAvatar.setImageResource(R.drawable.img_chef_dianne)
        }

        when (role) {
            UserPreferencesManager.ROLE_CHEF -> {
                tvGreetingLabel.text = getString(R.string.home_greeting_chef)
                val chefDisplay = if (rawName.startsWith("Chef ", ignoreCase = true)) {
                    "$rawName 👨‍🍳"
                } else {
                    "Chef $rawName 👨‍🍳"
                }
                tvGreetingName.text = chefDisplay
                btnAddMenu.visibility = View.VISIBLE
                btnSparkle.visibility = View.GONE
                btnNotification.visibility = View.VISIBLE
                cardChefStudioBanner.visibility = View.VISIBLE
                cardAdminBanner.visibility = View.GONE

                val localChefCount = RecipeRepository.getAllRecipes(this).count {
                    it.librarySource == FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY ||
                        it.authorRole == UserPreferencesManager.ROLE_CHEF
                }
                tvChefStudioSubtitle.text = getString(R.string.banner_chef_studio_sub_count, localChefCount)

                val uid = verifiedUser?.uid
                if (!uid.isNullOrBlank()) {
                    lifecycleScope.launch {
                        val cloudCount = kotlinx.coroutines.withContext(Dispatchers.IO) {
                            FirebaseCloudSyncManager.countChefPublishedMenus(uid)
                        }
                        if (!isFinishing && !isDestroyed) {
                            val displayCount = maxOf(cloudCount, localChefCount)
                            tvChefStudioSubtitle.text = getString(R.string.banner_chef_studio_sub_count, displayCount)
                        }
                    }
                }
            }
            UserPreferencesManager.ROLE_ADMIN -> {
                tvGreetingLabel.text = getString(R.string.home_greeting_admin)
                tvGreetingName.text = "$rawName 🛡️"
                btnAddMenu.visibility = View.VISIBLE
                btnSparkle.visibility = View.GONE
                btnNotification.visibility = View.VISIBLE
                cardChefStudioBanner.visibility = View.GONE
                cardAdminBanner.visibility = View.VISIBLE
            }
            else -> {
                tvGreetingLabel.text = getString(R.string.home_greeting_user)
                tvGreetingName.text = rawName
                btnAddMenu.visibility = View.GONE
                btnSparkle.visibility = View.VISIBLE
                btnNotification.visibility = View.VISIBLE
                cardChefStudioBanner.visibility = View.GONE
                cardAdminBanner.visibility = View.GONE
            }
        }
    }

    private fun syncDynamicCategoryChips() {
        llHomeCategoriesRow.removeAllViews()
        categoryChips.clear()

        val orderedCategories = RecipeRepository.getAllCategories(this)
        val density = resources.displayMetrics.density

        orderedCategories.forEachIndexed { index, catName ->
            val meta = RecipeRepository.getCategoryVisualMeta(this, catName)
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index > 0) marginStart = (16 * density).toInt()
                }
            }
            val card = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams((56 * density).toInt(), (56 * density).toInt())
                radius = 28 * density
                cardElevation = 0f
                setCardBackgroundColor(ContextCompat.getColor(context, R.color.card_surface))
                strokeColor = ContextCompat.getColor(context, R.color.divider_gray)
                strokeWidth = (1 * density).toInt()
            }
            val icon = ImageView(this).apply {
                layoutParams = android.widget.FrameLayout.LayoutParams(
                    (32 * density).toInt(),
                    (32 * density).toInt(),
                    android.view.Gravity.CENTER
                )
                contentDescription = catName
            }
            val emoji = TextView(this).apply {
                layoutParams = android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                )
                gravity = android.view.Gravity.CENTER
                textSize = 22f
                setTypeface(null, Typeface.BOLD)
                visibility = View.GONE
            }
            card.addView(icon)
            card.addView(emoji)
            val label = TextView(this).apply {
                text = catName
                textSize = 12f
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                maxLines = 1
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (6 * density).toInt()
                }
            }
            container.addView(card)
            container.addView(label)
            llHomeCategoriesRow.addView(container)
            categoryChips.add(CategoryChip(catName, meta, container, card, icon, emoji, label))
        }

        categoryChips.forEach { chip ->
            chip.container.setOnClickListener {
                selectedCategory = if (selectedCategory == chip.name) null else chip.name
                UserPreferencesManager.saveLastCategory(this, selectedCategory ?: UserPreferencesManager.DEFAULT_CATEGORY)
                updateCategoryStyles()
                renderRecipes()
            }
        }
    }

    private fun restoreLastSelectedCategory() {
        val savedCat = UserPreferencesManager.getLastCategory(this)
        selectedCategory = if (savedCat.equals(UserPreferencesManager.DEFAULT_CATEGORY, ignoreCase = true)) {
            null
        } else {
            categoryChips.find { it.name.equals(savedCat, ignoreCase = true) }?.name
        }
        updateCategoryStyles()
    }

    private fun updateCategoryStyles() {
        val activeStrokeColor = ContextCompat.getColor(this, R.color.primary_color)
        val inactiveStrokeColor = ContextCompat.getColor(this, R.color.divider_gray)
        val activeText = ContextCompat.getColor(this, R.color.primary_color)
        val inactiveText = ContextCompat.getColor(this, R.color.text_secondary)
        val activeBorderWidthPx = (2 * resources.displayMetrics.density).toInt()
        val inactiveBorderWidthPx = (1 * resources.displayMetrics.density).toInt()

        categoryChips.forEach { chip ->
            val isSelected = chip.name == selectedCategory
            chip.card.strokeColor = if (isSelected) activeStrokeColor else inactiveStrokeColor
            chip.card.strokeWidth = if (isSelected) activeBorderWidthPx else inactiveBorderWidthPx
            CategoryAiDesigner.bindCategoryLogo(
                cardBg = chip.card,
                imageView = chip.icon,
                emojiView = chip.emoji,
                meta = chip.meta,
                isSelected = isSelected
            )
            chip.label.setTextColor(if (isSelected) activeText else inactiveText)
            chip.label.setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun renderRecipes() {
        val allRecipes = RecipeRepository.getAllRecipes(this)
        val filtered = allRecipes.filter { recipe ->
            val matchesCategory = selectedCategory == null ||
                recipe.category.equals(selectedCategory, ignoreCase = true)
            val matchesQuery = searchQuery.isEmpty() ||
                recipe.title.contains(searchQuery, ignoreCase = true) ||
                recipe.category.contains(searchQuery, ignoreCase = true) ||
                recipe.country.contains(searchQuery, ignoreCase = true) ||
                recipe.ingredients.any { it.contains(searchQuery, ignoreCase = true) }
            matchesCategory && matchesQuery
        }.sortedByDescending { it.isFeatured }

        tvSectionPopular.text = when {
            selectedCategory != null && searchQuery.isNotEmpty() ->
                "$selectedCategory • \"$searchQuery\" (${filtered.size})"
            selectedCategory != null ->
                "$selectedCategory Recipes (${filtered.size})"
            searchQuery.isNotEmpty() ->
                "Search Results (${filtered.size})"
            else ->
                getString(R.string.section_popular_lunch)
        }

        llRecipesContainer.removeAllViews()

        if (filtered.isEmpty()) {
            tvEmptyRecipes.visibility = View.VISIBLE
            return
        }

        tvEmptyRecipes.visibility = View.GONE
        val inflater = LayoutInflater.from(this)
        val visibleRecipes = filtered.take(displayLimit)

        val currentRole = UserPreferencesManager.getUserRole(this)
        val showAiOnCards = currentRole == UserPreferencesManager.ROLE_USER

        visibleRecipes.forEach { recipe ->
            val cardView = inflater.inflate(R.layout.item_recipe_card, llRecipesContainer, false) as MaterialCardView
            val ivThumb = cardView.findViewById<ImageView>(R.id.ivRecipeThumb)
            val tvFeaturedBadge = cardView.findViewById<TextView>(R.id.tvRecipeFeaturedBadge)
            val tvTitle = cardView.findViewById<TextView>(R.id.tvRecipeItemTitle)
            val tvMeta = cardView.findViewById<TextView>(R.id.tvRecipeItemMeta)
            val btnLetsCook = cardView.findViewById<MaterialButton>(R.id.btnLetsCookItem)
            val btnCardAiAssist = cardView.findViewById<MaterialButton>(R.id.btnCardAiAssist)

            tvFeaturedBadge.visibility = if (recipe.isFeatured) View.VISIBLE else View.GONE
            tvTitle.text = recipe.title
            tvMeta.text = getString(R.string.recipe_meta_format, recipe.prepTime, recipe.rating, recipe.category, recipe.country)

            val fallbackRes = recipe.drawableResId
                ?: RecipeRepository.getFallbackDrawableForRecipe(recipe.title, recipe.category)
            ProfilePhotoCodec.bindRecipePhoto(
                imageView = ivThumb,
                imageUri = recipe.imageUri,
                photoBase64 = recipe.photoBase64,
                fallbackResId = fallbackRes
            )

            btnCardAiAssist.visibility = if (showAiOnCards) View.VISIBLE else View.GONE
            cardView.setOnClickListener { openRecipeDetail(recipe.id, openAiBot = false) }
            btnLetsCook.setOnClickListener { openRecipeDetail(recipe.id, openAiBot = false) }
            btnCardAiAssist.setOnClickListener { openRecipeDetail(recipe.id, openAiBot = true) }

            llRecipesContainer.addView(cardView)
        }

        if (filtered.size > displayLimit) {
            val remaining = filtered.size - displayLimit
            val btnLoadMore = MaterialButton(this).apply {
                text = getString(R.string.btn_load_more_recipes, remaining)
                isAllCaps = false
                setBackgroundColor(ContextCompat.getColor(context, R.color.secondary_tint))
                setTextColor(ContextCompat.getColor(context, R.color.primary_color))
                cornerRadius = (24 * resources.displayMetrics.density).toInt()
                setOnClickListener {
                    displayLimit += 25
                    renderRecipes()
                }
            }
            llRecipesContainer.addView(btnLoadMore)
        }
    }

    private fun openRecipeDetail(recipeId: String, openAiBot: Boolean = false) {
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
}
