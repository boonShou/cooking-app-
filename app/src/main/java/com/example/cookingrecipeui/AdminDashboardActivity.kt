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
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * Restricted Role-Based Admin Management Dashboard (`ROLE_ADMIN` only).
 *
 * Full platform control center allowing verified administrators to:
 * 1. View live summary statistics (Total Users, Verified Chefs, Chef Library, User Share).
 * 2. Search, filter by role (`All`, `Users`, `Chefs`, `Admins`), inspect full profile details,
 *    switch non-admin accounts between `USER` and `CHEF`, and Suspend/Unsuspend accounts.
 * 3. Feature (`⭐ Admin Pick`), inspect, edit, or delete Chef Library menus (`publicRecipes`).
 * 4. Sort User Share recipes (`Newest` vs `Most Liked ❤️`), inspect full steps/ingredients, or delete.
 * 5. Manage Global App Categories (`systemConfig/globalCategories`) synced to all users.
 */
class AdminDashboardActivity : AppCompatActivity() {

    enum class AdminTab {
        USERS,
        CHEF_LIBRARY,
        USER_SHARE_LIBRARY,
        GLOBAL_CATEGORIES
    }

    enum class UserRoleFilter {
        ALL,
        USERS,
        CHEFS,
        ADMINS
    }

    enum class UserShareSort {
        NEWEST,
        MOST_LIKED
    }

    private sealed class AdminRowItem {
        data class UserRow(val user: AdminUserSummary) : AdminRowItem()
        data class RecipeRow(val recipe: SharedLibraryRecipe, val isChefLibrary: Boolean) : AdminRowItem()
        data class CategoryRow(val name: String, val isDefault: Boolean, val recipeCount: Int) : AdminRowItem()
    }

    private lateinit var tvStatTotalUsers: TextView
    private lateinit var tvStatVerifiedChefs: TextView
    private lateinit var tvStatChefMenus: TextView
    private lateinit var tvStatUserShared: TextView
    private lateinit var btnAdminTabUsers: MaterialButton
    private lateinit var btnAdminTabChefLib: MaterialButton
    private lateinit var btnAdminTabUserShare: MaterialButton
    private lateinit var btnAdminTabCategories: MaterialButton

    private lateinit var etAdminSearch: EditText
    private lateinit var btnAdminClearSearch: TextView

    private lateinit var llAdminRoleFilterRow: LinearLayout
    private lateinit var btnAdminFilterAll: MaterialButton
    private lateinit var btnAdminFilterUsers: MaterialButton
    private lateinit var btnAdminFilterChefs: MaterialButton
    private lateinit var btnAdminFilterAdmins: MaterialButton

    private lateinit var tvAdminChefHint: TextView

    private lateinit var llAdminShareSortRow: LinearLayout
    private lateinit var btnAdminSortNewest: MaterialButton
    private lateinit var btnAdminSortMostLiked: MaterialButton

    private lateinit var llAdminCategoryActionsRow: LinearLayout
    private lateinit var btnAdminAddGlobalCategory: MaterialButton

    private lateinit var progressAdminLoading: ProgressBar
    private lateinit var tvAdminEmpty: TextView
    private lateinit var rvAdminItems: RecyclerView
    private lateinit var tvAdminStatusFooter: TextView

    private lateinit var adapter: AdminRowAdapter
    private var activeTab: AdminTab = AdminTab.USERS
    private var activeRoleFilter: UserRoleFilter = UserRoleFilter.ALL
    private var activeShareSort: UserShareSort = UserShareSort.NEWEST
    private var searchQuery: String = ""

    private var usersList: List<AdminUserSummary> = emptyList()
    private var chefLibraryList: List<SharedLibraryRecipe> = emptyList()
    private var userShareList: List<SharedLibraryRecipe> = emptyList()
    private var globalCategoriesList: List<String> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        UserPreferencesManager.applySavedThemeAndLanguage(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val hasAdminAccess = UserPreferencesManager.isAdmin(this) &&
            (FirebaseAuthHelper.isVerifiedSignedIn() || UserPreferencesManager.isBuiltInAdminSession(this))
        if (!hasAdminAccess) {
            Toast.makeText(this, "Admin access required.", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finish()
            return
        }

        setContentView(R.layout.activity_admin_dashboard)

        val mainView = findViewById<View>(R.id.mainAdminDashboard)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        bindViews()
        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnAdminLanguage))
        AppLanguageUiHelper.bindThemeButton(this, findViewById(R.id.btnAdminTheme))
        setupListeners()
        setupRecyclerView()

        globalCategoriesList = RecipeRepository.getGlobalCategories(this)
        selectTab(AdminTab.USERS)
        loadAllDashboardData()
    }

    override fun onResume() {
        super.onResume()
        // Refresh Chef Library & Global Categories if Admin returned from AddRecipeActivity edit
        if (chefLibraryList.isNotEmpty() || usersList.isNotEmpty()) {
            loadAllDashboardData()
        }
    }

    private fun bindViews() {
        tvStatTotalUsers = findViewById(R.id.tvStatTotalUsers)
        tvStatVerifiedChefs = findViewById(R.id.tvStatVerifiedChefs)
        tvStatChefMenus = findViewById(R.id.tvStatChefMenus)
        tvStatUserShared = findViewById(R.id.tvStatUserShared)

        btnAdminTabUsers = findViewById(R.id.btnAdminTabUsers)
        btnAdminTabChefLib = findViewById(R.id.btnAdminTabChefLib)
        btnAdminTabUserShare = findViewById(R.id.btnAdminTabUserShare)
        btnAdminTabCategories = findViewById(R.id.btnAdminTabCategories)

        etAdminSearch = findViewById(R.id.etAdminSearch)
        btnAdminClearSearch = findViewById(R.id.btnAdminClearSearch)

        llAdminRoleFilterRow = findViewById(R.id.llAdminRoleFilterRow)
        btnAdminFilterAll = findViewById(R.id.btnAdminFilterAll)
        btnAdminFilterUsers = findViewById(R.id.btnAdminFilterUsers)
        btnAdminFilterChefs = findViewById(R.id.btnAdminFilterChefs)
        btnAdminFilterAdmins = findViewById(R.id.btnAdminFilterAdmins)

        tvAdminChefHint = findViewById(R.id.tvAdminChefHint)

        llAdminShareSortRow = findViewById(R.id.llAdminShareSortRow)
        btnAdminSortNewest = findViewById(R.id.btnAdminSortNewest)
        btnAdminSortMostLiked = findViewById(R.id.btnAdminSortMostLiked)

        llAdminCategoryActionsRow = findViewById(R.id.llAdminCategoryActionsRow)
        btnAdminAddGlobalCategory = findViewById(R.id.btnAdminAddGlobalCategory)

        progressAdminLoading = findViewById(R.id.progressAdminLoading)
        tvAdminEmpty = findViewById(R.id.tvAdminEmpty)
        rvAdminItems = findViewById(R.id.rvAdminItems)
        tvAdminStatusFooter = findViewById(R.id.tvAdminStatusFooter)
    }

    private fun setupListeners() {
        val btnAdminBack = findViewById<ImageButton>(R.id.btnAdminBack)
        if (isTaskRoot) {
            btnAdminBack.visibility = View.GONE
        } else {
            btnAdminBack.visibility = View.VISIBLE
            btnAdminBack.setOnClickListener { finish() }
        }
        findViewById<MaterialButton>(R.id.btnAdminHome).setOnClickListener { openUserHomePreview() }
        findViewById<MaterialButton>(R.id.btnAdminRefresh).setOnClickListener { loadAllDashboardData() }

        // Stat cards act as quick navigation shortcuts
        findViewById<MaterialCardView>(R.id.cardStatTotalUsers).setOnClickListener {
            selectRoleFilter(UserRoleFilter.ALL)
            selectTab(AdminTab.USERS)
        }
        findViewById<MaterialCardView>(R.id.cardStatVerifiedChefs).setOnClickListener {
            selectRoleFilter(UserRoleFilter.CHEFS)
            selectTab(AdminTab.USERS)
        }
        findViewById<MaterialCardView>(R.id.cardStatChefMenus).setOnClickListener {
            selectTab(AdminTab.CHEF_LIBRARY)
        }
        findViewById<MaterialCardView>(R.id.cardStatUserShared).setOnClickListener {
            selectTab(AdminTab.USER_SHARE_LIBRARY)
        }

        // 4 Main Tabs
        btnAdminTabUsers.setOnClickListener { selectTab(AdminTab.USERS) }
        btnAdminTabChefLib.setOnClickListener { selectTab(AdminTab.CHEF_LIBRARY) }
        btnAdminTabUserShare.setOnClickListener { selectTab(AdminTab.USER_SHARE_LIBRARY) }
        btnAdminTabCategories.setOnClickListener { selectTab(AdminTab.GLOBAL_CATEGORIES) }

        // Live Search
        etAdminSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                btnAdminClearSearch.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
                renderActiveTab()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        btnAdminClearSearch.setOnClickListener {
            etAdminSearch.setText("")
        }

        // Role Filters (Users tab)
        btnAdminFilterAll.setOnClickListener { selectRoleFilter(UserRoleFilter.ALL) }
        btnAdminFilterUsers.setOnClickListener { selectRoleFilter(UserRoleFilter.USERS) }
        btnAdminFilterChefs.setOnClickListener { selectRoleFilter(UserRoleFilter.CHEFS) }
        btnAdminFilterAdmins.setOnClickListener { selectRoleFilter(UserRoleFilter.ADMINS) }

        // User Share Sort (User Share tab)
        btnAdminSortNewest.setOnClickListener { selectShareSort(UserShareSort.NEWEST) }
        btnAdminSortMostLiked.setOnClickListener { selectShareSort(UserShareSort.MOST_LIKED) }

        // Add Global Category (Categories tab)
        btnAdminAddGlobalCategory.setOnClickListener { showAddOrRenameCategoryDialog(existingName = null) }

        // Logout
        findViewById<MaterialButton>(R.id.btnAdminLogout).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_logout_title)
                .setMessage(R.string.dialog_logout_msg)
                .setPositiveButton(R.string.btn_logout) { _, _ ->
                    FirebaseAuthHelper.signOutAndResetLocal(this)
                    Toast.makeText(this, "Signed out of Admin session.", Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this, LoginActivity::class.java).apply {
                        putExtra(LoginActivity.EXTRA_FROM_ONBOARDING, true)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    })
                    finish()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun setupRecyclerView() {
        adapter = AdminRowAdapter(
            onRowClick = { row ->
                when (row) {
                    is AdminRowItem.UserRow -> showUserDetailsDialog(row.user)
                    is AdminRowItem.RecipeRow -> openRecipeDetail(row.recipe)
                    is AdminRowItem.CategoryRow -> showAddOrRenameCategoryDialog(row.name)
                }
            },
            onPrimaryClick = { row ->
                when (row) {
                    is AdminRowItem.UserRow -> confirmSwitchUserRole(row.user)
                    is AdminRowItem.RecipeRow -> {
                        if (row.isChefLibrary) {
                            toggleFeaturedChefRecipe(row.recipe)
                        } else {
                            openRecipeDetail(row.recipe)
                        }
                    }
                    is AdminRowItem.CategoryRow -> showAddOrRenameCategoryDialog(row.name)
                }
            },
            onSecondaryClick = { row ->
                when (row) {
                    is AdminRowItem.UserRow -> confirmToggleUserSuspension(row.user)
                    is AdminRowItem.RecipeRow -> {
                        if (row.isChefLibrary) {
                            openEditChefRecipe(row.recipe)
                        }
                    }
                    is AdminRowItem.CategoryRow -> Unit
                }
            },
            onDangerClick = { row ->
                when (row) {
                    is AdminRowItem.UserRow -> showUserDetailsDialog(row.user)
                    is AdminRowItem.RecipeRow -> confirmDeleteLibraryRecipe(row.recipe, row.isChefLibrary)
                    is AdminRowItem.CategoryRow -> confirmRemoveGlobalCategory(row.name)
                }
            }
        )
        rvAdminItems.layoutManager = LinearLayoutManager(this)
        rvAdminItems.adapter = adapter
    }

    private fun openUserHomePreview() {
        startActivity(Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_ADMIN_PREVIEW, true)
        })
    }

    private fun exitToUserHome() {
        startActivity(Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
    }

    private fun openRecipeDetail(recipe: SharedLibraryRecipe) {
        val local = recipe.toLocalRecipe(isSaved = false)
        RecipeRepository.addOrUpdateRecipe(this, local)
        startActivity(Intent(this, RecipeDetailActivity::class.java).apply {
            putExtra("RECIPE_ID", local.id)
        })
    }

    private fun openEditChefRecipe(recipe: SharedLibraryRecipe) {
        val local = recipe.toLocalRecipe(isSaved = false)
        RecipeRepository.addOrUpdateRecipe(this, local)
        startActivity(Intent(this, AddRecipeActivity::class.java).apply {
            putExtra(AddRecipeActivity.EXTRA_EDIT_RECIPE_ID, local.id)
        })
    }

    private fun stylePillButton(btn: MaterialButton, active: Boolean) {
        val primaryColor = ContextCompat.getColor(this, R.color.primary_color)
        val inactiveBg = ContextCompat.getColor(this, R.color.secondary_tint)
        val whiteColor = ContextCompat.getColor(this, R.color.white)
        btn.backgroundTintList = ColorStateList.valueOf(if (active) primaryColor else inactiveBg)
        btn.setTextColor(if (active) whiteColor else primaryColor)
        btn.invalidate()
    }

    private fun selectTab(tab: AdminTab) {
        activeTab = tab
        stylePillButton(btnAdminTabUsers, tab == AdminTab.USERS)
        stylePillButton(btnAdminTabChefLib, tab == AdminTab.CHEF_LIBRARY)
        stylePillButton(btnAdminTabUserShare, tab == AdminTab.USER_SHARE_LIBRARY)
        stylePillButton(btnAdminTabCategories, tab == AdminTab.GLOBAL_CATEGORIES)

        llAdminRoleFilterRow.visibility = if (tab == AdminTab.USERS) View.VISIBLE else View.GONE
        tvAdminChefHint.visibility = if (tab == AdminTab.CHEF_LIBRARY) View.VISIBLE else View.GONE
        llAdminShareSortRow.visibility = if (tab == AdminTab.USER_SHARE_LIBRARY) View.VISIBLE else View.GONE
        llAdminCategoryActionsRow.visibility = if (tab == AdminTab.GLOBAL_CATEGORIES) View.VISIBLE else View.GONE

        etAdminSearch.setHint(
            when (tab) {
                AdminTab.USERS -> R.string.admin_search_hint_users
                AdminTab.CHEF_LIBRARY, AdminTab.USER_SHARE_LIBRARY -> R.string.admin_search_hint_recipes
                AdminTab.GLOBAL_CATEGORIES -> R.string.admin_search_hint_categories
            }
        )

        renderActiveTab()
    }

    private fun selectRoleFilter(filter: UserRoleFilter) {
        activeRoleFilter = filter
        stylePillButton(btnAdminFilterAll, filter == UserRoleFilter.ALL)
        stylePillButton(btnAdminFilterUsers, filter == UserRoleFilter.USERS)
        stylePillButton(btnAdminFilterChefs, filter == UserRoleFilter.CHEFS)
        stylePillButton(btnAdminFilterAdmins, filter == UserRoleFilter.ADMINS)
        renderActiveTab()
    }

    private fun selectShareSort(sort: UserShareSort) {
        activeShareSort = sort
        stylePillButton(btnAdminSortNewest, sort == UserShareSort.NEWEST)
        stylePillButton(btnAdminSortMostLiked, sort == UserShareSort.MOST_LIKED)
        renderActiveTab()
    }

    private fun loadAllDashboardData() {
        progressAdminLoading.visibility = View.VISIBLE
        tvAdminEmpty.visibility = View.GONE

        lifecycleScope.launch {
            val isBuiltInAdmin = UserPreferencesManager.isBuiltInAdminSession(this@AdminDashboardActivity)
            val latestRole = FirebaseCloudSyncManager.refreshCurrentUserRole(this@AdminDashboardActivity)
            if (!isBuiltInAdmin && latestRole != UserPreferencesManager.ROLE_ADMIN) {
                Toast.makeText(this@AdminDashboardActivity, "Admin privileges are no longer active.", Toast.LENGTH_LONG).show()
                exitToUserHome()
                return@launch
            }

            val usersDeferred = async { FirebaseCloudSyncManager.fetchAllUsersForAdmin() }
            val chefDeferred = async { FirebaseCloudSyncManager.fetchPublicRecipes() }
            val communityDeferred = async { FirebaseCloudSyncManager.fetchCommunityRecipes() }
            val categoriesDeferred = async { FirebaseCloudSyncManager.fetchGlobalCategories() }

            val usersRes = usersDeferred.await()
            val chefRes = chefDeferred.await()
            val communityRes = communityDeferred.await()
            val categoriesRes = categoriesDeferred.await()

            progressAdminLoading.visibility = View.GONE

            usersList = usersRes.getOrDefault(emptyList())
            chefLibraryList = chefRes.getOrDefault(emptyList())
            userShareList = communityRes.getOrDefault(emptyList())
            globalCategoriesList = categoriesRes.getOrNull()?.let {
                RecipeRepository.saveGlobalCategories(this@AdminDashboardActivity, it)
            } ?: RecipeRepository.getGlobalCategories(this@AdminDashboardActivity)

            tvStatTotalUsers.text = usersList.size.toString()
            tvStatVerifiedChefs.text = usersList.count { it.role == UserPreferencesManager.ROLE_CHEF }.toString()
            tvStatChefMenus.text = chefLibraryList.size.toString()
            tvStatUserShared.text = userShareList.size.toString()

            val firstErr = usersRes.exceptionOrNull()
                ?: chefRes.exceptionOrNull()
                ?: communityRes.exceptionOrNull()
                ?: categoriesRes.exceptionOrNull()
            if (firstErr != null) {
                val authUser = try { FirebaseAuth.getInstance().currentUser } catch (_: Throwable) { null }
                val diagnosticSummary = when {
                    authUser == null ->
                        "Admin is in local-only mode (Firebase Auth not signed in). Tap for fix."
                    !authUser.isEmailVerified && !FirebaseAuthHelper.isFixedAdminEmail(authUser.email) ->
                        "Admin email (${authUser.email}) is unverified in Firebase Auth. Tap for fix."
                    else ->
                        "Firestore Rules blocked Admin read. Tap here for 30-sec Console fix."
                }
                tvAdminStatusFooter.text = "Sync notice: $diagnosticSummary"
                tvAdminStatusFooter.setOnClickListener {
                    showFirestoreAdminFixDialog(authUser?.email, authUser?.uid, authUser?.isEmailVerified == true, firstErr.message)
                }
            } else {
                tvAdminStatusFooter.setOnClickListener(null)
                tvAdminStatusFooter.text = getString(
                    R.string.admin_footer_synced,
                    usersList.size,
                    chefLibraryList.size + userShareList.size,
                    globalCategoriesList.size
                )
            }

            renderActiveTab()
        }
    }

    private fun showFirestoreAdminFixDialog(
        email: String?,
        uid: String?,
        isVerified: Boolean,
        rawError: String?
    ) {
        val statusLines = buildString {
            appendLine("Current Firebase Auth session:")
            appendLine("• Email: ${email ?: "(Not signed in)"}")
            appendLine("• UID: ${uid ?: "(None)"}")
            appendLine("• Email verified: $isVerified")
            if (!rawError.isNullOrBlank()) {
                appendLine("• Error: $rawError")
            }
            appendLine()
            appendLine("How to fix in Firebase Console (30 seconds):")
            appendLine("1. Open Firebase Console → project cookingrecipeui → Firestore Database → Rules.")
            appendLine("2. Copy the ENTIRE local firestore.rules file from your Android project and click Publish.")
            appendLine("3. In Firestore → Data → users → ${uid ?: "{your UID}"}, confirm field role = \"ADMIN\" (uppercase).")
            appendLine("4. Tap Refresh in Admin Dashboard.")
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Fix Firestore Admin Permissions")
            .setMessage(statusLines.trim())
            .setPositiveButton("Refresh Now") { _, _ -> loadAllDashboardData() }
            .setNegativeButton(android.R.string.ok, null)
            .show()
    }

    private fun renderActiveTab() {
        val query = searchQuery.lowercase()
        val rows: List<AdminRowItem> = when (activeTab) {
            AdminTab.USERS -> usersList
                .filter { user ->
                    val roleMatches = when (activeRoleFilter) {
                        UserRoleFilter.ALL -> true
                        UserRoleFilter.USERS -> user.role == UserPreferencesManager.ROLE_USER
                        UserRoleFilter.CHEFS -> user.role == UserPreferencesManager.ROLE_CHEF
                        UserRoleFilter.ADMINS -> user.role == UserPreferencesManager.ROLE_ADMIN
                    }
                    val queryMatches = query.isBlank() ||
                        user.displayName.lowercase().contains(query) ||
                        user.email.lowercase().contains(query) ||
                        user.role.lowercase().contains(query) ||
                        (user.isSuspended && "suspended".contains(query))
                    roleMatches && queryMatches
                }
                .map { AdminRowItem.UserRow(it) }

            AdminTab.CHEF_LIBRARY -> chefLibraryList
                .filter { recipe ->
                    query.isBlank() ||
                        recipe.title.lowercase().contains(query) ||
                        recipe.authorName.lowercase().contains(query) ||
                        recipe.category.lowercase().contains(query) ||
                        recipe.country.lowercase().contains(query) ||
                        (recipe.isFeatured && ("featured".contains(query) || "admin pick".contains(query)))
                }
                .sortedWith(
                    compareByDescending<SharedLibraryRecipe> { it.isFeatured }
                        .thenByDescending { it.updatedAtMs }
                )
                .map { AdminRowItem.RecipeRow(it, isChefLibrary = true) }

            AdminTab.USER_SHARE_LIBRARY -> userShareList
                .filter { recipe ->
                    query.isBlank() ||
                        recipe.title.lowercase().contains(query) ||
                        recipe.authorName.lowercase().contains(query) ||
                        recipe.category.lowercase().contains(query) ||
                        recipe.country.lowercase().contains(query)
                }
                .let { list ->
                    when (activeShareSort) {
                        UserShareSort.NEWEST -> list.sortedByDescending { it.updatedAtMs }
                        UserShareSort.MOST_LIKED -> list.sortedWith(
                            compareByDescending<SharedLibraryRecipe> { it.likesCount }
                                .thenByDescending { it.updatedAtMs }
                        )
                    }
                }
                .map { AdminRowItem.RecipeRow(it, isChefLibrary = false) }

            AdminTab.GLOBAL_CATEGORIES -> {
                val allShared = chefLibraryList + userShareList
                val defaultSet = RecipeRepository.DEFAULT_CATEGORIES.map { it.lowercase() }.toSet()
                globalCategoriesList
                    .filter { cat -> query.isBlank() || cat.lowercase().contains(query) }
                    .map { cat ->
                        val count = allShared.count { it.category.equals(cat, ignoreCase = true) }
                        AdminRowItem.CategoryRow(
                            name = cat,
                            isDefault = cat.lowercase() in defaultSet,
                            recipeCount = count
                        )
                    }
            }
        }

        adapter.submitList(rows)
        tvAdminEmpty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        rvAdminItems.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE
    }

    // =========================================================================
    // User Moderation Actions (Details, Switch Role, Suspend / Unsuspend)
    // =========================================================================

    private fun showUserDetailsDialog(user: AdminUserSummary) {
        val statusText = if (user.isSuspended) "🚫 Suspended (Posting Blocked)" else "✅ Active"
        val dobAge = when {
            user.dateOfBirth.isNotBlank() && user.age != null -> "${user.dateOfBirth} (Age ${user.age})"
            user.dateOfBirth.isNotBlank() -> user.dateOfBirth
            user.age != null -> "Age ${user.age}"
            else -> "Not set"
        }
        val details = buildString {
            appendLine("Name: ${user.displayName}")
            appendLine("Email: ${user.email.ifBlank { "N/A" }}")
            appendLine("Role: ${user.role}")
            appendLine("Account Status: $statusText")
            appendLine("Recipes Cooked: ${user.cookedCount}")
            appendLine("Skill Level: ${user.skillLevel.ifBlank { "Not set" }}")
            appendLine("DOB / Age: $dobAge")
            appendLine("Phone: ${user.phoneNumber.ifBlank { "Not set" }}")
            appendLine("Recovery Email: ${user.recoveryEmail.ifBlank { "Not set" }}")
            appendLine("Bio: ${user.bio.ifBlank { "No bio added" }}")
            append("UID: ${user.uid}")
        }

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("👤 ${user.displayName}")
            .setMessage(details)
            .setPositiveButton(android.R.string.ok, null)

        if (user.role != UserPreferencesManager.ROLE_ADMIN) {
            val suspendLabel = if (user.isSuspended) "Unsuspend Account" else "Suspend Account"
            builder.setNeutralButton(suspendLabel) { _, _ ->
                confirmToggleUserSuspension(user)
            }
        }
        builder.show()
    }

    private fun confirmSwitchUserRole(user: AdminUserSummary) {
        if (user.role == UserPreferencesManager.ROLE_ADMIN) {
            Toast.makeText(this, "Admin accounts cannot be demoted from the mobile dashboard.", Toast.LENGTH_SHORT).show()
            return
        }
        val nextRole = if (user.role == UserPreferencesManager.ROLE_CHEF) {
            UserPreferencesManager.ROLE_USER
        } else {
            UserPreferencesManager.ROLE_CHEF
        }
        val nextLabel = if (nextRole == UserPreferencesManager.ROLE_CHEF) "👨‍🍳 Chef" else "👤 User"

        MaterialAlertDialogBuilder(this)
            .setTitle("Switch Account Role?")
            .setMessage("Change ${user.displayName} (${user.email}) from ${user.role} to $nextLabel?")
            .setPositiveButton("Switch to $nextRole") { _, _ ->
                lifecycleScope.launch {
                    val res = FirebaseCloudSyncManager.updateUserRoleAsAdmin(user.uid, nextRole)
                    if (res.isSuccess) {
                        usersList = usersList.map {
                            if (it.uid == user.uid) it.copy(role = nextRole) else it
                        }
                        tvStatVerifiedChefs.text = usersList.count { it.role == UserPreferencesManager.ROLE_CHEF }.toString()
                        renderActiveTab()
                        Toast.makeText(
                            this@AdminDashboardActivity,
                            "Updated ${user.displayName} to $nextRole.",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            this@AdminDashboardActivity,
                            res.exceptionOrNull()?.message ?: "Could not update role.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmToggleUserSuspension(user: AdminUserSummary) {
        if (user.role == UserPreferencesManager.ROLE_ADMIN) {
            Toast.makeText(this, "Admin accounts cannot be suspended.", Toast.LENGTH_SHORT).show()
            return
        }
        val targetSuspended = !user.isSuspended
        val actionTitle = if (targetSuspended) "Suspend Account?" else "Unsuspend Account?"
        val actionMessage = if (targetSuspended) {
            "Suspend ${user.displayName} (${user.email})? They will be blocked from publishing or editing recipes in Chef Library and User Share."
        } else {
            "Restore publishing privileges for ${user.displayName} (${user.email})?"
        }
        val confirmText = if (targetSuspended) "Suspend" else "Unsuspend"

        MaterialAlertDialogBuilder(this)
            .setTitle(actionTitle)
            .setMessage(actionMessage)
            .setPositiveButton(confirmText) { _, _ ->
                lifecycleScope.launch {
                    val res = FirebaseCloudSyncManager.updateUserSuspendedAsAdmin(user.uid, targetSuspended)
                    if (res.isSuccess) {
                        usersList = usersList.map {
                            if (it.uid == user.uid) it.copy(isSuspended = targetSuspended) else it
                        }
                        renderActiveTab()
                        val msg = if (targetSuspended) {
                            "Suspended ${user.displayName}."
                        } else {
                            "Unsuspended ${user.displayName}."
                        }
                        Toast.makeText(this@AdminDashboardActivity, msg, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(
                            this@AdminDashboardActivity,
                            res.exceptionOrNull()?.message ?: "Could not update account status.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // =========================================================================
    // Library Moderation Actions (Feature / Edit / Delete)
    // =========================================================================

    private fun toggleFeaturedChefRecipe(recipe: SharedLibraryRecipe) {
        val nextFeatured = !recipe.isFeatured
        lifecycleScope.launch {
            val res = FirebaseCloudSyncManager.updatePublicRecipeFeaturedAsAdmin(recipe.id, nextFeatured)
            if (res.isSuccess) {
                chefLibraryList = chefLibraryList.map {
                    if (it.id == recipe.id) it.copy(isFeatured = nextFeatured) else it
                }
                // Update local copy if cached so Home/Explore reflects Admin Pick immediately
                RecipeRepository.getRecipeById(this@AdminDashboardActivity, recipe.id)?.let { local ->
                    RecipeRepository.addOrUpdateRecipe(
                        this@AdminDashboardActivity,
                        local.copy(isFeatured = nextFeatured)
                    )
                }
                renderActiveTab()
                val msg = if (nextFeatured) {
                    "⭐ Marked \"${recipe.title}\" as Admin Pick!"
                } else {
                    "Removed Admin Pick from \"${recipe.title}\"."
                }
                Toast.makeText(this@AdminDashboardActivity, msg, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(
                    this@AdminDashboardActivity,
                    res.exceptionOrNull()?.message ?: "Could not update featured status.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun confirmDeleteLibraryRecipe(recipe: SharedLibraryRecipe, isChefLibrary: Boolean) {
        val libraryLabel = if (isChefLibrary) "Chef Library" else "User Share Library"
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete from $libraryLabel?")
            .setMessage("Permanently remove \"${recipe.title}\" by ${recipe.authorName} from $libraryLabel?")
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch {
                    val res = if (isChefLibrary) {
                        FirebaseCloudSyncManager.deletePublicRecipe(recipe.id)
                    } else {
                        FirebaseCloudSyncManager.deleteCommunityRecipe(recipe.id)
                    }
                    if (res.isSuccess) {
                        if (isChefLibrary) {
                            chefLibraryList = chefLibraryList.filterNot { it.id == recipe.id }
                            tvStatChefMenus.text = chefLibraryList.size.toString()
                        } else {
                            userShareList = userShareList.filterNot { it.id == recipe.id }
                            tvStatUserShared.text = userShareList.size.toString()
                        }
                        renderActiveTab()
                        Toast.makeText(
                            this@AdminDashboardActivity,
                            "Removed \"${recipe.title}\" from $libraryLabel.",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            this@AdminDashboardActivity,
                            res.exceptionOrNull()?.message ?: "Could not delete recipe.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // =========================================================================
    // Global Categories Management (`systemConfig/globalCategories`)
    // =========================================================================

    private fun showAddOrRenameCategoryDialog(existingName: String?) {
        val isRename = !existingName.isNullOrBlank()
        val input = EditText(this).apply {
            hint = "e.g., Street Food, Seafood, Drinks"
            setText(existingName.orEmpty())
            setSingleLine(true)
            setPadding(48, 32, 48, 24)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(if (isRename) "Rename Global Category" else "Add Global Category")
            .setMessage("Global categories are synced to all users via Cloud Firestore.")
            .setView(input)
            .setPositiveButton(if (isRename) "Save Name" else "Add Category") { _, _ ->
                val raw = input.text?.toString()?.trim().orEmpty()
                val normalized = RecipeRepository.normalizeCategoryLabel(raw)
                if (normalized == null) {
                    Toast.makeText(this, "Enter a valid category name (2–28 letters).", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val updated = globalCategoriesList.toMutableList()
                if (isRename) {
                    val idx = updated.indexOfFirst { it.equals(existingName, ignoreCase = true) }
                    if (idx >= 0) {
                        updated[idx] = normalized
                    } else {
                        updated.add(normalized)
                    }
                } else {
                    if (updated.any { it.equals(normalized, ignoreCase = true) }) {
                        Toast.makeText(this, "\"$normalized\" already exists.", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    updated.add(normalized)
                }
                persistGlobalCategories(updated, if (isRename) "Renamed to \"$normalized\"." else "Added \"$normalized\".")
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmRemoveGlobalCategory(categoryName: String) {
        if (globalCategoriesList.size <= 1) {
            Toast.makeText(this, "At least one global category must remain.", Toast.LENGTH_SHORT).show()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Remove \"$categoryName\"?")
            .setMessage("Remove \"$categoryName\" from the Global Categories list for all users?")
            .setPositiveButton("Remove") { _, _ ->
                val updated = globalCategoriesList.filterNot { it.equals(categoryName, ignoreCase = true) }
                persistGlobalCategories(updated, "Removed \"$categoryName\" from Global Categories.")
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun persistGlobalCategories(updatedList: List<String>, successMsg: String) {
        lifecycleScope.launch {
            val res = FirebaseCloudSyncManager.saveGlobalCategoriesAsAdmin(this@AdminDashboardActivity, updatedList)
            if (res.isSuccess) {
                globalCategoriesList = res.getOrDefault(updatedList)
                tvAdminStatusFooter.text = getString(
                    R.string.admin_footer_synced,
                    usersList.size,
                    chefLibraryList.size + userShareList.size,
                    globalCategoriesList.size
                )
                renderActiveTab()
                Toast.makeText(this@AdminDashboardActivity, successMsg, Toast.LENGTH_SHORT).show()
            } else {
                // Local cache was still updated offline; reflect it and show sync warning
                globalCategoriesList = RecipeRepository.getGlobalCategories(this@AdminDashboardActivity)
                renderActiveTab()
                Toast.makeText(
                    this@AdminDashboardActivity,
                    res.exceptionOrNull()?.message ?: "Saved locally; cloud sync pending.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // =========================================================================
    // Multi-Action Admin RecyclerView Adapter
    // =========================================================================

    private class AdminRowAdapter(
        private val onRowClick: (AdminRowItem) -> Unit,
        private val onPrimaryClick: (AdminRowItem) -> Unit,
        private val onSecondaryClick: (AdminRowItem) -> Unit,
        private val onDangerClick: (AdminRowItem) -> Unit
    ) : RecyclerView.Adapter<AdminRowAdapter.AdminViewHolder>() {

        private var items: List<AdminRowItem> = emptyList()

        fun submitList(newItems: List<AdminRowItem>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AdminViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_admin_row, parent, false)
            return AdminViewHolder(view)
        }

        override fun onBindViewHolder(holder: AdminViewHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        inner class AdminViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val ivThumb: ImageView = itemView.findViewById(R.id.ivAdminRowThumb)
            private val tvTitle: TextView = itemView.findViewById(R.id.tvAdminRowTitle)
            private val tvSubtitle: TextView = itemView.findViewById(R.id.tvAdminRowSubtitle)
            private val tvBadge: TextView = itemView.findViewById(R.id.tvAdminRowBadge)
            private val tvStatusBadge: TextView = itemView.findViewById(R.id.tvAdminRowStatusBadge)
            private val btnPrimary: MaterialButton = itemView.findViewById(R.id.btnAdminRowPrimary)
            private val btnSecondary: MaterialButton = itemView.findViewById(R.id.btnAdminRowSecondary)
            private val btnDanger: MaterialButton = itemView.findViewById(R.id.btnAdminRowDanger)

            fun bind(item: AdminRowItem) {
                val context = itemView.context
                val primaryColor = ContextCompat.getColor(context, R.color.primary_color)
                val dangerColor = ContextCompat.getColor(context, R.color.favorite_red)
                val goldColor = ContextCompat.getColor(context, R.color.accent_gold)
                val mutedColor = ContextCompat.getColor(context, R.color.text_secondary)
                val softTint = ContextCompat.getColor(context, R.color.secondary_tint)
                val cardSurface = ContextCompat.getColor(context, R.color.card_surface)
                val whiteColor = ContextCompat.getColor(context, R.color.white)

                when (item) {
                    is AdminRowItem.UserRow -> {
                        val user = item.user
                        ProfilePhotoCodec.bindProfileAvatar(
                            imageView = ivThumb,
                            photoBase64 = user.photoBase64.takeIf { it.isNotBlank() },
                            photoUrl = user.photoUrl.takeIf { it.isNotBlank() },
                            defaultIconPaddingDp = 10
                        )
                        tvTitle.text = user.displayName
                        tvSubtitle.text = user.email.ifBlank { user.uid }
                        tvBadge.text = when (user.role) {
                            UserPreferencesManager.ROLE_ADMIN -> "🛡️ ADMIN"
                            UserPreferencesManager.ROLE_CHEF -> "👨‍🍳 CHEF • ${user.cookedCount} cooked"
                            else -> "👤 USER • ${user.cookedCount} cooked"
                        }

                        if (user.isSuspended) {
                            tvStatusBadge.visibility = View.VISIBLE
                            tvStatusBadge.text = context.getString(R.string.admin_badge_suspended)
                            tvStatusBadge.setTextColor(dangerColor)
                        } else {
                            tvStatusBadge.visibility = View.GONE
                        }

                        if (user.role == UserPreferencesManager.ROLE_ADMIN) {
                            btnPrimary.visibility = View.VISIBLE
                            btnPrimary.isEnabled = false
                            btnPrimary.text = context.getString(R.string.admin_btn_protected)
                            btnPrimary.backgroundTintList = ColorStateList.valueOf(cardSurface)
                            btnPrimary.setTextColor(mutedColor)
                            btnPrimary.strokeColor = ColorStateList.valueOf(mutedColor)

                            btnSecondary.visibility = View.GONE
                        } else {
                            btnPrimary.visibility = View.VISIBLE
                            btnPrimary.isEnabled = true
                            btnPrimary.text = if (user.role == UserPreferencesManager.ROLE_CHEF) {
                                context.getString(R.string.admin_btn_make_user)
                            } else {
                                context.getString(R.string.admin_btn_make_chef)
                            }
                            btnPrimary.backgroundTintList = ColorStateList.valueOf(cardSurface)
                            btnPrimary.setTextColor(primaryColor)
                            btnPrimary.strokeColor = ColorStateList.valueOf(primaryColor)

                            btnSecondary.visibility = View.VISIBLE
                            btnSecondary.isEnabled = true
                            if (user.isSuspended) {
                                btnSecondary.text = context.getString(R.string.admin_btn_unsuspend)
                                btnSecondary.backgroundTintList = ColorStateList.valueOf(softTint)
                                btnSecondary.setTextColor(primaryColor)
                                btnSecondary.strokeColor = ColorStateList.valueOf(primaryColor)
                            } else {
                                btnSecondary.text = context.getString(R.string.admin_btn_suspend)
                                btnSecondary.backgroundTintList = ColorStateList.valueOf(cardSurface)
                                btnSecondary.setTextColor(dangerColor)
                                btnSecondary.strokeColor = ColorStateList.valueOf(dangerColor)
                            }
                        }

                        btnDanger.visibility = View.VISIBLE
                        btnDanger.isEnabled = true
                        btnDanger.text = context.getString(R.string.admin_btn_details)
                        btnDanger.backgroundTintList = ColorStateList.valueOf(softTint)
                        btnDanger.setTextColor(primaryColor)
                        btnDanger.strokeColor = ColorStateList.valueOf(primaryColor)
                    }

                    is AdminRowItem.RecipeRow -> {
                        val recipe = item.recipe
                        val fallbackRes = RecipeRepository.getFallbackDrawableForRecipe(recipe.title, recipe.category)
                        ivThumb.setPadding(0, 0, 0, 0)
                        ivThumb.scaleType = ImageView.ScaleType.CENTER_CROP
                        ProfilePhotoCodec.bindRecipePhoto(
                            imageView = ivThumb,
                            imageUri = recipe.imageUrl.takeIf { it.isNotBlank() },
                            photoBase64 = recipe.photoBase64,
                            fallbackResId = fallbackRes
                        )
                        tvTitle.text = recipe.title
                        tvSubtitle.text = if (item.isChefLibrary) {
                            "Chef ${recipe.authorName} • ${recipe.category} • ${recipe.country}"
                        } else {
                            "By ${recipe.authorName} • ❤️ ${recipe.likesCount} • ${recipe.category}"
                        }
                        tvBadge.text = if (item.isChefLibrary) {
                            context.getString(R.string.badge_chef_verified)
                        } else {
                            context.getString(R.string.badge_user_share)
                        }

                        if (item.isChefLibrary && recipe.isFeatured) {
                            tvStatusBadge.visibility = View.VISIBLE
                            tvStatusBadge.text = context.getString(R.string.badge_admin_pick)
                            tvStatusBadge.setTextColor(goldColor)
                        } else {
                            tvStatusBadge.visibility = View.GONE
                        }

                        if (item.isChefLibrary) {
                            btnPrimary.visibility = View.VISIBLE
                            btnPrimary.isEnabled = true
                            if (recipe.isFeatured) {
                                btnPrimary.text = context.getString(R.string.admin_btn_unfeature)
                                btnPrimary.backgroundTintList = ColorStateList.valueOf(primaryColor)
                                btnPrimary.setTextColor(whiteColor)
                                btnPrimary.strokeColor = ColorStateList.valueOf(primaryColor)
                            } else {
                                btnPrimary.text = context.getString(R.string.admin_btn_feature)
                                btnPrimary.backgroundTintList = ColorStateList.valueOf(cardSurface)
                                btnPrimary.setTextColor(primaryColor)
                                btnPrimary.strokeColor = ColorStateList.valueOf(primaryColor)
                            }

                            btnSecondary.visibility = View.VISIBLE
                            btnSecondary.isEnabled = true
                            btnSecondary.text = context.getString(R.string.admin_btn_edit)
                            btnSecondary.backgroundTintList = ColorStateList.valueOf(softTint)
                            btnSecondary.setTextColor(primaryColor)
                            btnSecondary.strokeColor = ColorStateList.valueOf(primaryColor)
                        } else {
                            btnPrimary.visibility = View.VISIBLE
                            btnPrimary.isEnabled = true
                            btnPrimary.text = context.getString(R.string.admin_btn_inspect)
                            btnPrimary.backgroundTintList = ColorStateList.valueOf(softTint)
                            btnPrimary.setTextColor(primaryColor)
                            btnPrimary.strokeColor = ColorStateList.valueOf(primaryColor)

                            btnSecondary.visibility = View.GONE
                        }

                        btnDanger.visibility = View.VISIBLE
                        btnDanger.isEnabled = true
                        btnDanger.text = context.getString(R.string.btn_admin_remove_short)
                        btnDanger.backgroundTintList = ColorStateList.valueOf(cardSurface)
                        btnDanger.setTextColor(dangerColor)
                        btnDanger.strokeColor = ColorStateList.valueOf(dangerColor)
                    }

                    is AdminRowItem.CategoryRow -> {
                        val iconRes = RecipeRepository.getCategoryIconRes(item.name)
                        val pad = (10 * context.resources.displayMetrics.density).toInt()
                        ivThumb.setPadding(pad, pad, pad, pad)
                        ivThumb.scaleType = ImageView.ScaleType.FIT_CENTER
                        ivThumb.setImageResource(iconRes)

                        tvTitle.text = item.name
                        tvSubtitle.text = "${item.recipeCount} shared recipes using this category"
                        tvBadge.text = if (item.isDefault) "Built-in Global" else "Custom Global"
                        tvStatusBadge.visibility = View.GONE

                        btnPrimary.visibility = View.VISIBLE
                        btnPrimary.isEnabled = true
                        btnPrimary.text = context.getString(R.string.admin_btn_rename)
                        btnPrimary.backgroundTintList = ColorStateList.valueOf(softTint)
                        btnPrimary.setTextColor(primaryColor)
                        btnPrimary.strokeColor = ColorStateList.valueOf(primaryColor)

                        btnSecondary.visibility = View.GONE

                        btnDanger.visibility = View.VISIBLE
                        btnDanger.isEnabled = true
                        btnDanger.text = context.getString(R.string.btn_admin_remove_short)
                        btnDanger.backgroundTintList = ColorStateList.valueOf(cardSurface)
                        btnDanger.setTextColor(dangerColor)
                        btnDanger.strokeColor = ColorStateList.valueOf(dangerColor)
                    }
                }

                itemView.setOnClickListener { onRowClick(item) }
                btnPrimary.setOnClickListener { onPrimaryClick(item) }
                btnSecondary.setOnClickListener { onSecondaryClick(item) }
                btnDanger.setOnClickListener { onDangerClick(item) }
            }
        }
    }
}
