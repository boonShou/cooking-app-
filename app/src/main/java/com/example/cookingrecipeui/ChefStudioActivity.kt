package com.example.cookingrecipeui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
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
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * Dedicated Chef Creator Home Screen (`ROLE_CHEF`).
 *
 * Provides two integrated studio sections via the dedicated Chef Studio 5-tab bottom bar
 * (`Studio | My Menus | Create + | Inspiration | Profile`):
 * 1. **Studio Dashboard:** Live Creator Analytics (Published Menus, Drafts, Reach, Top Specialty),
 *    Quick Launch Cards (PDF Cookbook Scan, Multi-Photo Scan, Manual Menu Builder), and Recent Menus.
 * 2. **My Menus Inventory:** Full searchable/filterable (`All | Published | Drafts`) menu manager
 *    with 1-tap Edit, Publish/Unpublish to `publicRecipes`, and Delete.
 *
 * Strictly hides all consumer-only AI Chef, Voice TTS, Camera Food Check, and Meal Planner tools.
 */
class ChefStudioActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_INITIAL_SECTION = "EXTRA_INITIAL_SECTION"
        const val SECTION_STUDIO = 0
        const val SECTION_MY_MENUS = 1
    }

    private enum class MenuFilter {
        ALL,
        PUBLISHED,
        DRAFTS
    }

    private lateinit var mainRoot: View
    private lateinit var scrollView: NestedScrollView
    private lateinit var bottomNav: LinearLayout
    private lateinit var ivChefStudioAvatar: ImageView
    private lateinit var tvChefStudioName: TextView
    private lateinit var tvChefStatPublished: TextView
    private lateinit var tvChefStatDrafts: TextView
    private lateinit var tvChefStatSaves: TextView
    private lateinit var tvChefTopSpecialty: TextView

    private lateinit var layoutStudioDashboard: View
    private lateinit var layoutMyMenusManager: View
    private lateinit var rvChefRecentMenus: RecyclerView
    private lateinit var rvChefAllMenus: RecyclerView
    private lateinit var etChefMenuSearch: EditText
    private lateinit var btnFilterAllMenus: MaterialButton
    private lateinit var btnFilterPublishedMenus: MaterialButton
    private lateinit var btnFilterDraftMenus: MaterialButton
    private lateinit var progressChefMenus: ProgressBar
    private lateinit var layoutChefEmptyMenus: View

    private lateinit var recentAdapter: ChefMenuAdapter
    private lateinit var allMenusAdapter: ChefMenuAdapter

    private var activeSection: Int = SECTION_STUDIO
    private var activeFilter: MenuFilter = MenuFilter.ALL
    private var searchQuery: String = ""
    private var chefMenus: List<Recipe> = emptyList()
    private var publishedCloudIds: Set<String> = emptySet()

    override fun onCreate(savedInstanceState: Bundle?) {
        UserPreferencesManager.applySavedThemeAndLanguage(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Guard: non-Chef users route to their own role home screen
        if (!UserPreferencesManager.isChef(this)) {
            ChefBottomNavHelper.routeByRole(this, clearBackStack = true)
            finish()
            return
        }

        setContentView(R.layout.activity_chef_studio)

        mainRoot = findViewById(R.id.mainChefStudio)
        ViewCompat.setOnApplyWindowInsetsListener(mainRoot) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        scrollView = findViewById(R.id.chefStudioScrollView)
        bottomNav = findViewById(R.id.bottomNav)
        ivChefStudioAvatar = findViewById(R.id.ivChefStudioAvatar)
        tvChefStudioName = findViewById(R.id.tvChefStudioName)
        tvChefStatPublished = findViewById(R.id.tvChefStatPublished)
        tvChefStatDrafts = findViewById(R.id.tvChefStatDrafts)
        tvChefStatSaves = findViewById(R.id.tvChefStatSaves)
        tvChefTopSpecialty = findViewById(R.id.tvChefTopSpecialty)

        layoutStudioDashboard = findViewById(R.id.layoutStudioDashboard)
        layoutMyMenusManager = findViewById(R.id.layoutMyMenusManager)
        rvChefRecentMenus = findViewById(R.id.rvChefRecentMenus)
        rvChefAllMenus = findViewById(R.id.rvChefAllMenus)
        etChefMenuSearch = findViewById(R.id.etChefMenuSearch)
        btnFilterAllMenus = findViewById(R.id.btnFilterAllMenus)
        btnFilterPublishedMenus = findViewById(R.id.btnFilterPublishedMenus)
        btnFilterDraftMenus = findViewById(R.id.btnFilterDraftMenus)
        progressChefMenus = findViewById(R.id.progressChefMenus)
        layoutChefEmptyMenus = findViewById(R.id.layoutChefEmptyMenus)

        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnChefLanguage))
        findViewById<ImageButton>(R.id.btnChefQuickCreate).setOnClickListener {
            openCreateMenu(null)
        }
        findViewById<MaterialCardView>(R.id.cardQuickScanPdf).setOnClickListener {
            openCreateMenu(null)
        }
        findViewById<MaterialCardView>(R.id.cardQuickMultiPhoto).setOnClickListener {
            openCreateMenu(null)
        }
        findViewById<MaterialCardView>(R.id.cardQuickManual).setOnClickListener {
            openCreateMenu(AddRecipeActivity.TAB_MANUAL)
        }
        findViewById<MaterialButton>(R.id.btnChefCreateFirst).setOnClickListener {
            openCreateMenu(null)
        }
        findViewById<TextView>(R.id.tvChefViewAllMenus).setOnClickListener {
            switchSection(SECTION_MY_MENUS)
        }
        findViewById<TextView>(R.id.tvChefSyncNow).setOnClickListener {
            loadChefMenus(syncFromCloud = true)
        }
        findViewById<View>(R.id.cardChefStudioAvatar).setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        btnFilterAllMenus.setOnClickListener { setMenuFilter(MenuFilter.ALL) }
        btnFilterPublishedMenus.setOnClickListener { setMenuFilter(MenuFilter.PUBLISHED) }
        btnFilterDraftMenus.setOnClickListener { setMenuFilter(MenuFilter.DRAFTS) }

        etChefMenuSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                renderMenus()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        val createAdapter = {
            ChefMenuAdapter(
                onCardClick = { recipe -> openRecipeAuthorDetail(recipe) },
                onEditClick = { recipe -> openEditMenu(recipe) },
                onPublishToggleClick = { recipe -> togglePublishToChefLibrary(recipe) },
                onDeleteClick = { recipe -> confirmDeleteChefMenu(recipe) }
            )
        }

        recentAdapter = createAdapter()
        allMenusAdapter = createAdapter()

        rvChefRecentMenus.layoutManager = LinearLayoutManager(this)
        rvChefRecentMenus.adapter = recentAdapter
        rvChefAllMenus.layoutManager = LinearLayoutManager(this)
        rvChefAllMenus.adapter = allMenusAdapter

        setMenuFilter(activeFilter)
        activeSection = intent.getIntExtra(EXTRA_INITIAL_SECTION, SECTION_STUDIO)
        switchSection(activeSection)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val requestedSection = intent.getIntExtra(EXTRA_INITIAL_SECTION, activeSection)
        switchSection(requestedSection)
    }

    override fun onResume() {
        super.onResume()
        if (!UserPreferencesManager.isChef(this)) {
            ChefBottomNavHelper.routeByRole(this, clearBackStack = true)
            finish()
            return
        }
        bindChefHeader()
        rebindChefBottomNav()
        loadChefMenus(syncFromCloud = true)
        FirebaseCloudSyncManager.autoSyncInBackground(this)
    }

    private fun bindChefHeader() {
        val rawName = UserPreferencesManager.getChefName(this).ifBlank { "Chef" }
        tvChefStudioName.text = if (rawName.startsWith("Chef ", ignoreCase = true)) {
            rawName
        } else {
            "Chef $rawName"
        }

        val profile = UserPreferencesManager.getProfileDetails(this)
        val verifiedUser = FirebaseAuthHelper.currentVerifiedUser()
        if (profile.photoBase64.isNotBlank() || profile.photoUrl.isNotBlank() || verifiedUser?.photoUrl != null) {
            ProfilePhotoCodec.bindProfileAvatar(
                imageView = ivChefStudioAvatar,
                photoBase64 = profile.photoBase64,
                photoUrl = profile.photoUrl.ifBlank { verifiedUser?.photoUrl?.toString().orEmpty() },
                defaultIconPaddingDp = 8
            )
        } else {
            ivChefStudioAvatar.setPadding(0, 0, 0, 0)
            ivChefStudioAvatar.setImageResource(R.drawable.img_chef_dianne)
        }
    }

    private fun switchSection(section: Int) {
        activeSection = section
        layoutStudioDashboard.visibility = if (section == SECTION_STUDIO) View.VISIBLE else View.GONE
        layoutMyMenusManager.visibility = if (section == SECTION_MY_MENUS) View.VISIBLE else View.GONE
        scrollView.smoothScrollTo(0, 0)
        rebindChefBottomNav()
        renderMenus()
    }

    private fun rebindChefBottomNav() {
        val activeTab = if (activeSection == SECTION_MY_MENUS) {
            ChefBottomNavHelper.ChefNavTab.MY_MENUS
        } else {
            ChefBottomNavHelper.ChefNavTab.STUDIO
        }
        ChefBottomNavHelper.bindChefBottomNav(
            activity = this,
            bottomNav = bottomNav,
            activeTab = activeTab,
            onSameTabReselect = { scrollView.smoothScrollTo(0, 0) }
        )
    }

    private fun setMenuFilter(filter: MenuFilter) {
        activeFilter = filter
        val primaryColor = ContextCompat.getColor(this, R.color.primary_color)
        val inactiveBg = ContextCompat.getColor(this, R.color.secondary_tint)
        val whiteColor = ContextCompat.getColor(this, R.color.white)

        fun style(btn: MaterialButton, selected: Boolean) {
            btn.backgroundTintList = ColorStateList.valueOf(if (selected) primaryColor else inactiveBg)
            btn.setTextColor(if (selected) whiteColor else primaryColor)
            btn.invalidate()
        }

        style(btnFilterAllMenus, filter == MenuFilter.ALL)
        style(btnFilterPublishedMenus, filter == MenuFilter.PUBLISHED)
        style(btnFilterDraftMenus, filter == MenuFilter.DRAFTS)
        renderMenus()
    }

    private fun loadChefMenus(syncFromCloud: Boolean) {
        val currentUid = FirebaseAuthHelper.currentVerifiedUser()?.uid.orEmpty()
        val localRecipes = collectLocalChefMenus(currentUid)
        chefMenus = localRecipes
        updateAnalytics()
        renderMenus()

        if (!syncFromCloud || currentUid.isBlank()) return

        progressChefMenus.visibility = View.VISIBLE
        lifecycleScope.launch {
            val cloudRes = FirebaseCloudSyncManager.fetchPublicRecipes()
            progressChefMenus.visibility = View.GONE
            if (cloudRes.isSuccess) {
                val myCloudMenus = cloudRes.getOrThrow().filter { it.authorUid == currentUid }
                publishedCloudIds = myCloudMenus.map { it.id }.toSet()

                // Merge any cloud-published Chef menus into local repository so they appear seamlessly
                val mergedById = LinkedHashMap<String, Recipe>()
                myCloudMenus.forEach { shared ->
                    val asLocal = shared.toLocalRecipe(isSaved = true)
                    mergedById[asLocal.id] = asLocal
                    val existing = RecipeRepository.getRecipeById(this@ChefStudioActivity, asLocal.id)
                    if (existing == null || existing.librarySource != FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY) {
                        RecipeRepository.addOrUpdateRecipe(this@ChefStudioActivity, asLocal)
                    }
                }
                collectLocalChefMenus(currentUid).forEach { local ->
                    if (!mergedById.containsKey(local.id)) {
                        mergedById[local.id] = local
                    }
                }
                chefMenus = mergedById.values.toList()
                updateAnalytics()
                renderMenus()
            }
        }
    }

    private fun collectLocalChefMenus(currentUid: String): List<Recipe> {
        return RecipeRepository.getAllRecipes(this).filter { recipe ->
            val ownedByUid = currentUid.isNotBlank() && recipe.authorUid == currentUid
            val createdLocally = !recipe.id.startsWith("default_") &&
                !recipe.id.startsWith("mealdb_") &&
                !recipe.id.startsWith("drinkdb_") &&
                (recipe.authorRole == UserPreferencesManager.ROLE_CHEF ||
                    recipe.librarySource == FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY ||
                    recipe.id.startsWith("custom_") ||
                    recipe.id.startsWith("pdf_") ||
                    recipe.id.startsWith("chef_"))
            ownedByUid || createdLocally
        }
    }

    private fun isMenuPublished(recipe: Recipe): Boolean {
        return recipe.librarySource == FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY ||
            recipe.id in publishedCloudIds
    }

    private fun updateAnalytics() {
        val publishedCount = chefMenus.count { isMenuPublished(it) }
        val draftCount = (chefMenus.size - publishedCount).coerceAtLeast(0)
        val totalReach = chefMenus.sumOf { menu ->
            val baseReach = if (isMenuPublished(menu)) 1 else 0
            menu.likesCount.coerceAtLeast(baseReach)
        }

        tvChefStatPublished.text = publishedCount.toString()
        tvChefStatDrafts.text = draftCount.toString()
        tvChefStatSaves.text = totalReach.toString()

        val topCategory = chefMenus
            .groupingBy { it.category.ifBlank { "General" } }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key ?: "All Cuisines"
        val topDish = chefMenus.firstOrNull { isMenuPublished(it) }?.title
            ?: chefMenus.firstOrNull()?.title
        tvChefTopSpecialty.text = if (!topDish.isNullOrBlank()) {
            "${getString(R.string.chef_stat_top_category_fmt, topCategory)}  •  Featured: $topDish"
        } else {
            getString(R.string.chef_stat_top_category_fmt, topCategory)
        }
    }

    private fun renderMenus() {
        val filtered = chefMenus.filter { recipe ->
            val published = isMenuPublished(recipe)
            val filterMatch = when (activeFilter) {
                MenuFilter.ALL -> true
                MenuFilter.PUBLISHED -> published
                MenuFilter.DRAFTS -> !published
            }
            val queryMatch = searchQuery.isBlank() ||
                recipe.title.contains(searchQuery, ignoreCase = true) ||
                recipe.category.contains(searchQuery, ignoreCase = true) ||
                recipe.country.contains(searchQuery, ignoreCase = true)
            filterMatch && queryMatch
        }

        if (activeSection == SECTION_STUDIO) {
            val recent = chefMenus.take(4)
            recentAdapter.submit(recent, ::isMenuPublished)
            rvChefRecentMenus.visibility = if (recent.isEmpty()) View.GONE else View.VISIBLE
            layoutChefEmptyMenus.visibility = if (recent.isEmpty()) View.VISIBLE else View.GONE
        } else {
            allMenusAdapter.submit(filtered, ::isMenuPublished)
            rvChefAllMenus.visibility = if (filtered.isEmpty()) View.GONE else View.VISIBLE
            layoutChefEmptyMenus.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun openCreateMenu(initialTab: String?) {
        val intent = Intent(this, AddRecipeActivity::class.java).apply {
            if (!initialTab.isNullOrBlank()) {
                putExtra(AddRecipeActivity.EXTRA_INITIAL_TAB, initialTab)
            }
        }
        startActivity(intent)
    }

    private fun openEditMenu(recipe: Recipe) {
        val intent = Intent(this, AddRecipeActivity::class.java).apply {
            putExtra(AddRecipeActivity.EXTRA_EDIT_RECIPE_ID, recipe.id)
            putExtra(AddRecipeActivity.EXTRA_INITIAL_TAB, AddRecipeActivity.TAB_MANUAL)
        }
        startActivity(intent)
    }

    private fun openRecipeAuthorDetail(recipe: Recipe) {
        val intent = Intent(this, RecipeDetailActivity::class.java).apply {
            putExtra("RECIPE_ID", recipe.id)
        }
        startActivity(intent)
    }

    private fun togglePublishToChefLibrary(recipe: Recipe) {
        if (!FirebaseAuthHelper.isVerifiedSignedIn()) {
            Toast.makeText(this, "Sign in with a verified Chef account to publish.", Toast.LENGTH_LONG).show()
            return
        }
        val currentlyPublished = isMenuPublished(recipe)
        lifecycleScope.launch {
            if (currentlyPublished) {
                val res = FirebaseCloudSyncManager.deletePublicRecipe(recipe.id)
                if (res.isSuccess) {
                    publishedCloudIds = publishedCloudIds - recipe.id
                    val updated = recipe.copy(librarySource = FirebaseCloudSyncManager.SOURCE_LOCAL)
                    RecipeRepository.addOrUpdateRecipe(this@ChefStudioActivity, updated)
                    loadChefMenus(syncFromCloud = false)
                    AppNotificationBanner.show(
                        rootView = mainRoot,
                        title = "Moved to Drafts 📝",
                        message = "\"${recipe.title}\" unpublished from Chef Library",
                        iconRes = R.drawable.ic_check,
                        anchorView = bottomNav
                    )
                } else {
                    Toast.makeText(
                        this@ChefStudioActivity,
                        res.exceptionOrNull()?.message ?: "Could not unpublish menu.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } else {
                val res = FirebaseCloudSyncManager.publishPublicRecipe(this@ChefStudioActivity, recipe)
                if (res.isSuccess) {
                    publishedCloudIds = publishedCloudIds + recipe.id
                    val updated = recipe.copy(
                        librarySource = FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY,
                        authorUid = FirebaseAuthHelper.currentVerifiedUser()?.uid.orEmpty(),
                        authorRole = UserPreferencesManager.ROLE_CHEF
                    )
                    RecipeRepository.addOrUpdateRecipe(this@ChefStudioActivity, updated)
                    loadChefMenus(syncFromCloud = false)
                    AppNotificationBanner.show(
                        rootView = mainRoot,
                        title = "Published to Chef Library 🌍",
                        message = "\"${recipe.title}\" is now live for all users",
                        iconRes = R.drawable.ic_check,
                        anchorView = bottomNav
                    )
                } else {
                    Toast.makeText(
                        this@ChefStudioActivity,
                        res.exceptionOrNull()?.message ?: "Could not publish menu.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun confirmDeleteChefMenu(recipe: Recipe) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete \"${recipe.title}\"?")
            .setMessage("This removes the menu from your Chef Studio and (if published) from the public Chef Library.")
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch {
                    if (isMenuPublished(recipe)) {
                        FirebaseCloudSyncManager.deletePublicRecipe(recipe.id)
                        publishedCloudIds = publishedCloudIds - recipe.id
                    }
                    RecipeRepository.deleteRecipe(this@ChefStudioActivity, recipe.id)
                    loadChefMenus(syncFromCloud = false)
                    Toast.makeText(this@ChefStudioActivity, "Deleted \"${recipe.title}\".", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private class ChefMenuAdapter(
        private val onCardClick: (Recipe) -> Unit,
        private val onEditClick: (Recipe) -> Unit,
        private val onPublishToggleClick: (Recipe) -> Unit,
        private val onDeleteClick: (Recipe) -> Unit
    ) : RecyclerView.Adapter<ChefMenuAdapter.MenuViewHolder>() {

        private var items: List<Recipe> = emptyList()
        private var publishedChecker: (Recipe) -> Boolean = { false }

        fun submit(newItems: List<Recipe>, isPublished: (Recipe) -> Boolean) {
            items = newItems
            publishedChecker = isPublished
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MenuViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_chef_menu_card, parent, false)
            return MenuViewHolder(view)
        }

        override fun onBindViewHolder(holder: MenuViewHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        inner class MenuViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val ivThumb: ImageView = itemView.findViewById(R.id.ivChefMenuThumb)
            private val tvStatus: TextView = itemView.findViewById(R.id.tvChefMenuStatusBadge)
            private val tvTitle: TextView = itemView.findViewById(R.id.tvChefMenuTitle)
            private val tvMeta: TextView = itemView.findViewById(R.id.tvChefMenuMeta)
            private val btnEdit: MaterialButton = itemView.findViewById(R.id.btnChefMenuEdit)
            private val btnPublish: MaterialButton = itemView.findViewById(R.id.btnChefMenuPublishToggle)
            private val btnDelete: MaterialButton = itemView.findViewById(R.id.btnChefMenuDelete)

            fun bind(recipe: Recipe) {
                val context = itemView.context
                val published = publishedChecker(recipe)
                val primaryColor = ContextCompat.getColor(context, R.color.primary_color)
                val softSage = ContextCompat.getColor(context, R.color.secondary_tint)
                val peachTint = ContextCompat.getColor(context, R.color.peach_tint)
                val whiteColor = ContextCompat.getColor(context, R.color.white)

                tvTitle.text = recipe.title
                val countryText = recipe.country.ifBlank { context.getString(R.string.country_international) }
                tvMeta.text = "${recipe.category} • $countryText • ⏱ ${recipe.prepTime} • ⭐ ${recipe.rating}"

                if (published) {
                    tvStatus.setText(R.string.chef_status_published)
                    tvStatus.backgroundTintList = ColorStateList.valueOf(softSage)
                    tvStatus.setTextColor(primaryColor)
                    btnPublish.setText(R.string.chef_btn_unpublish)
                    btnPublish.backgroundTintList = ColorStateList.valueOf(softSage)
                    btnPublish.setTextColor(primaryColor)
                } else {
                    tvStatus.setText(R.string.chef_status_draft)
                    tvStatus.backgroundTintList = ColorStateList.valueOf(peachTint)
                    tvStatus.setTextColor(primaryColor)
                    btnPublish.setText(R.string.chef_btn_publish)
                    btnPublish.backgroundTintList = ColorStateList.valueOf(primaryColor)
                    btnPublish.setTextColor(whiteColor)
                }

                val fallbackRes = recipe.drawableResId
                    ?: RecipeRepository.getFallbackDrawableForRecipe(recipe.title, recipe.category)
                ProfilePhotoCodec.bindRecipePhoto(
                    imageView = ivThumb,
                    imageUri = recipe.imageUri,
                    photoBase64 = recipe.photoBase64,
                    fallbackResId = fallbackRes
                )

                itemView.setOnClickListener { onCardClick(recipe) }
                btnEdit.setOnClickListener { onEditClick(recipe) }
                btnPublish.setOnClickListener { onPublishToggleClick(recipe) }
                btnDelete.setOnClickListener { onDeleteClick(recipe) }
            }
        }
    }
}
