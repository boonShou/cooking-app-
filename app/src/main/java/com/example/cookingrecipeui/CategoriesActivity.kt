package com.example.cookingrecipeui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class CategoriesActivity : AppCompatActivity() {

    private var allCategories: MutableList<CategoryVisualMeta> = mutableListOf()

    private var selectedCategory: String = "All"
    private var searchQuery: String = ""
    private var displayLimit: Int = 25
    private var pickForMealPlanner: Boolean = false
    private var isManageMode: Boolean = false

    private lateinit var nestedScrollView: NestedScrollView
    private lateinit var etCategorySearch: EditText
    private lateinit var btnClearCategorySearch: ImageButton
    private lateinit var btnAddCategory: MaterialButton
    private lateinit var btnManageCategories: MaterialButton
    private lateinit var cardManageBanner: MaterialCardView
    private lateinit var btnResetCategoryOrder: TextView
    private lateinit var rvCategoriesGrid: RecyclerView
    private lateinit var tvDishesSectionTitle: TextView
    private lateinit var tvEmptyCategoryDishes: TextView
    private lateinit var llCategoryDishesContainer: LinearLayout
    private lateinit var categoryAdapter: CategoryGridAdapter
    private lateinit var itemTouchHelper: ItemTouchHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_categories)

        val mainView = findViewById<View>(R.id.mainCategories)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        pickForMealPlanner = intent.getBooleanExtra(EXTRA_PICK_FOR_MEAL_PLANNER, false)

        // Support incoming category filter from MainActivity or MealPlannerActivity
        val incomingCategory = intent.getStringExtra("SELECTED_CATEGORY")
        if (!incomingCategory.isNullOrBlank()) {
            selectedCategory = incomingCategory
        }

        nestedScrollView = mainView as NestedScrollView
        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnCategoriesLanguage))
        val tvCategoriesTitle = findViewById<TextView>(R.id.tvCategoriesTitle)
        etCategorySearch = findViewById(R.id.etCategorySearch)
        btnClearCategorySearch = findViewById(R.id.btnClearCategorySearch)
        btnAddCategory = findViewById(R.id.btnAddCategory)
        btnManageCategories = findViewById(R.id.btnManageCategories)
        cardManageBanner = findViewById(R.id.cardManageBanner)
        btnResetCategoryOrder = findViewById(R.id.btnResetCategoryOrder)
        rvCategoriesGrid = findViewById(R.id.rvCategoriesGrid)
        tvDishesSectionTitle = findViewById(R.id.tvDishesSectionTitle)
        tvEmptyCategoryDishes = findViewById(R.id.tvEmptyCategoryDishes)
        llCategoryDishesContainer = findViewById(R.id.llCategoryDishesContainer)

        if (pickForMealPlanner) {
            tvCategoriesTitle.text = getString(R.string.title_pick_dish_for_planner)
            btnAddCategory.visibility = View.GONE
            btnManageCategories.visibility = View.GONE
        }

        btnBack.setOnClickListener { finish() }

        btnAddCategory.setOnClickListener {
            showSmartCategoryDialog(editingCategory = null)
        }

        btnManageCategories.setOnClickListener {
            toggleManageMode(!isManageMode)
        }

        btnResetCategoryOrder.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Reset Categories?")
                .setMessage("Restore the default built-in categories and order? Your saved recipes will not be deleted.")
                .setPositiveButton("Reset") { _, _ ->
                    RecipeRepository.resetCategoriesToDefault(this)
                    selectedCategory = "All"
                    rebuildCategoriesList()
                    categoryAdapter.notifyDataSetChanged()
                    renderFilteredDishes()
                    AppNotificationBanner.show(
                        rootView = nestedScrollView,
                        title = "Categories Reset",
                        message = getString(R.string.cat_reset_done)
                    )
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        btnClearCategorySearch.setOnClickListener {
            etCategorySearch.text.clear()
            searchQuery = ""
            renderFilteredDishes()
            categoryAdapter.notifyDataSetChanged()
        }

        etCategorySearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                btnClearCategorySearch.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
                renderFilteredDishes()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        rebuildCategoriesList()
        rvCategoriesGrid.layoutManager = GridLayoutManager(this, 2)
        categoryAdapter = CategoryGridAdapter()
        rvCategoriesGrid.adapter = categoryAdapter

        itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
            0
        ) {
            override fun isLongPressDragEnabled(): Boolean = isManageMode

            override fun getDragDirs(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
                val pos = viewHolder.bindingAdapterPosition
                // Keep "All" pinned at position 0
                if (!isManageMode || pos <= 0) return 0
                return super.getDragDirs(recyclerView, viewHolder)
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val fromPos = viewHolder.bindingAdapterPosition
                val toPos = target.bindingAdapterPosition
                if (fromPos <= 0 || toPos <= 0 || fromPos == toPos) return false

                val reordered = RecipeRepository.reorderList(allCategories, fromPos, toPos, pinFirst = true)
                allCategories.clear()
                allCategories.addAll(reordered)
                categoryAdapter.notifyItemMoved(fromPos, toPos)
                persistCurrentCategoryOrder()
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                    viewHolder?.itemView?.alpha = 0.88f
                    viewHolder?.itemView?.scaleX = 1.03f
                    viewHolder?.itemView?.scaleY = 1.03f
                }
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.alpha = 1.0f
                viewHolder.itemView.scaleX = 1.0f
                viewHolder.itemView.scaleY = 1.0f
            }
        })
        itemTouchHelper.attachToRecyclerView(rvCategoriesGrid)

        renderFilteredDishes()
    }

    override fun onResume() {
        super.onResume()
        rebuildCategoriesList()
        categoryAdapter.notifyDataSetChanged()
        renderFilteredDishes()
    }

    private fun toggleManageMode(enable: Boolean) {
        isManageMode = enable
        cardManageBanner.visibility = if (enable) View.VISIBLE else View.GONE
        if (enable) {
            btnManageCategories.text = getString(R.string.cat_btn_done)
            btnManageCategories.setTextColor(ContextCompat.getColor(this, R.color.white))
            btnManageCategories.backgroundTintList = ContextCompat.getColorStateList(this, R.color.primary_color)
            btnManageCategories.strokeColor = ContextCompat.getColorStateList(this, R.color.primary_color)
        } else {
            btnManageCategories.text = getString(R.string.cat_btn_reorder)
            btnManageCategories.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            btnManageCategories.backgroundTintList = ContextCompat.getColorStateList(this, R.color.card_surface)
            btnManageCategories.strokeColor = ContextCompat.getColorStateList(this, R.color.divider_gray)
            persistCurrentCategoryOrder()
            AppNotificationBanner.show(
                rootView = nestedScrollView,
                title = "Order Saved",
                message = getString(R.string.cat_saved_order)
            )
        }
        categoryAdapter.notifyDataSetChanged()
    }

    private fun persistCurrentCategoryOrder() {
        val namesWithoutAll = allCategories
            .map { it.name }
            .filterNot { it.equals("All", ignoreCase = true) }
        RecipeRepository.saveCategoryOrder(this, namesWithoutAll)
    }

    private fun rebuildCategoriesList() {
        val dynamic = mutableListOf<CategoryVisualMeta>()
        dynamic.add(CategoryAiDesigner.resolveOffline("All"))
        RecipeRepository.getAllCategories(this).forEach { catName ->
            if (!catName.equals("All", ignoreCase = true)) {
                dynamic.add(RecipeRepository.getCategoryVisualMeta(this, catName))
            }
        }
        allCategories = dynamic
        if (allCategories.none { it.name.equals(selectedCategory, ignoreCase = true) }) {
            selectedCategory = "All"
        }
    }

    private fun showCategoryQuickMenu(item: CategoryVisualMeta) {
        if (item.name.equals("All", ignoreCase = true)) return
        val options = arrayOf(
            "✏️ Rename & Auto-Update Logo",
            "⬆️ Move to First Position",
            "↕ Enter Drag & Reorder Mode",
            "🗑 Delete Category"
        )
        AlertDialog.Builder(this)
            .setTitle("${item.name} Category")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showSmartCategoryDialog(editingCategory = item)
                    1 -> {
                        val idx = allCategories.indexOfFirst { it.name.equals(item.name, ignoreCase = true) }
                        if (idx > 1) {
                            val reordered = RecipeRepository.reorderList(allCategories, idx, 1, pinFirst = true)
                            allCategories.clear()
                            allCategories.addAll(reordered)
                            persistCurrentCategoryOrder()
                            categoryAdapter.notifyDataSetChanged()
                            AppNotificationBanner.show(
                                rootView = nestedScrollView,
                                title = "Category Rearranged",
                                message = "Moved \"${item.name}\" to the top ✨"
                            )
                        }
                    }
                    2 -> toggleManageMode(true)
                    3 -> confirmDeleteCategory(item)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDeleteCategory(item: CategoryVisualMeta) {
        val count = RecipeRepository.getAllRecipes(this).count { it.category.equals(item.name, ignoreCase = true) }
        val message = if (count > 0) {
            "Remove \"${item.name}\"? Its $count recipe(s) will be safely kept and moved to another category."
        } else {
            "Remove \"${item.name}\" from your categories?"
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.cat_action_delete))
            .setMessage(message)
            .setPositiveButton("Delete") { _, _ ->
                if (RecipeRepository.deleteCategory(this, item.name)) {
                    if (selectedCategory.equals(item.name, ignoreCase = true)) {
                        selectedCategory = "All"
                    }
                    rebuildCategoriesList()
                    categoryAdapter.notifyDataSetChanged()
                    renderFilteredDishes()
                    AppNotificationBanner.show(
                        rootView = nestedScrollView,
                        title = "Category Removed",
                        message = getString(R.string.cat_saved_deleted, item.name)
                    )
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Smart Add / Rename Category Dialog.
     * The user only enters the category name — AI understands it, suggests typo fixes
     * (e.g. "Vagitarian" -> "Vegetarian"), and auto-matches or designs a custom logo live.
     */
    private fun showSmartCategoryDialog(editingCategory: CategoryVisualMeta?) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_smart_category, null)
        val cardPreviewLogoBg = dialogView.findViewById<MaterialCardView>(R.id.cardPreviewLogoBg)
        val ivPreviewLogo = dialogView.findViewById<ImageView>(R.id.ivPreviewLogo)
        val tvPreviewEmoji = dialogView.findViewById<TextView>(R.id.tvPreviewEmoji)
        val tvPreviewAiBadge = dialogView.findViewById<TextView>(R.id.tvPreviewAiBadge)
        val tvPreviewName = dialogView.findViewById<TextView>(R.id.tvPreviewName)
        val tvPreviewSubtitle = dialogView.findViewById<TextView>(R.id.tvPreviewSubtitle)
        val etName = dialogView.findViewById<EditText>(R.id.etSmartCategoryName)
        val cardSuggestion = dialogView.findViewById<MaterialCardView>(R.id.cardSpellingSuggestion)
        val tvSuggestion = dialogView.findViewById<TextView>(R.id.tvSpellingSuggestion)
        val btnAiDesignLogo = dialogView.findViewById<MaterialButton>(R.id.btnAiDesignLogo)

        var currentPreviewMeta: CategoryVisualMeta = editingCategory ?: CategoryAiDesigner.resolveOffline("Seafood")
        var aiRefineJob: Job? = null

        fun renderPreview(meta: CategoryVisualMeta, badgeText: String? = null) {
            currentPreviewMeta = meta
            tvPreviewName.text = meta.name
            tvPreviewSubtitle.text = meta.subtitle
            tvPreviewAiBadge.text = badgeText ?: if (meta.aiDesigned) {
                getString(R.string.cat_ai_logo_designed)
            } else {
                getString(R.string.cat_ai_logo_ready)
            }
            CategoryAiDesigner.bindCategoryLogo(
                cardBg = cardPreviewLogoBg,
                imageView = ivPreviewLogo,
                emojiView = tvPreviewEmoji,
                meta = meta,
                isSelected = false
            )
            val suggestion = meta.suggestedCorrection
            if (!suggestion.isNullOrBlank()) {
                cardSuggestion.visibility = View.VISIBLE
                tvSuggestion.text = getString(R.string.cat_spelling_suggestion, suggestion)
            } else {
                cardSuggestion.visibility = View.GONE
            }
        }

        if (editingCategory != null) {
            etName.setText(editingCategory.name)
            etName.setSelection(editingCategory.name.length)
            renderPreview(editingCategory)
        } else {
            renderPreview(
                CategoryAiDesigner.resolveOffline("Seafood").copy(
                    name = "New Category",
                    subtitle = "Type any name — AI auto-matches the logo"
                )
            )
        }

        cardSuggestion.setOnClickListener {
            val fix = currentPreviewMeta.suggestedCorrection ?: return@setOnClickListener
            etName.setText(fix)
            etName.setSelection(fix.length)
        }

        etName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val raw = s?.toString()?.trim().orEmpty()
                aiRefineJob?.cancel()
                if (raw.length < 2) {
                    cardSuggestion.visibility = View.GONE
                    tvPreviewName.text = if (raw.isBlank()) "New Category" else raw
                    tvPreviewSubtitle.text = "Type at least 2 letters for AI auto-logo"
                    return
                }
                // Instant Tier-1 offline AI logo match while typing
                val instantMeta = CategoryAiDesigner.resolveOffline(raw)
                renderPreview(instantMeta)

                // If it's a novel/custom category not in our 150+ instant map, softly auto-polish with AI after pause
                val isGenericFallback = instantMeta.iconKey == CategoryAiDesigner.ICON_CUSTOM_EMBLEM && !instantMeta.aiDesigned
                if (isGenericFallback) {
                    aiRefineJob = lifecycleScope.launch {
                        delay(550)
                        tvPreviewAiBadge.text = getString(R.string.cat_ai_logo_designing)
                        val polished = CategoryAiDesigner.designWithAiAsync(
                            context = this@CategoriesActivity,
                            rawName = raw,
                            forceAiPolish = false
                        )
                        if (etName.text.toString().trim().equals(raw, ignoreCase = true)) {
                            renderPreview(polished)
                        }
                    }
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        btnAiDesignLogo.setOnClickListener {
            val raw = etName.text.toString().trim()
            if (raw.length < 2) {
                etName.error = "Enter a category name first"
                return@setOnClickListener
            }
            aiRefineJob?.cancel()
            btnAiDesignLogo.isEnabled = false
            tvPreviewAiBadge.text = getString(R.string.cat_ai_logo_designing)
            aiRefineJob = lifecycleScope.launch {
                val designed = CategoryAiDesigner.designWithAiAsync(
                    context = this@CategoriesActivity,
                    rawName = raw,
                    forceAiPolish = true
                )
                btnAiDesignLogo.isEnabled = true
                renderPreview(designed, getString(R.string.cat_ai_logo_designed))
            }
        }

        val dialogTitle = if (editingCategory == null) {
            getString(R.string.cat_dialog_add_title)
        } else {
            getString(R.string.cat_dialog_rename_title)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(dialogTitle)
            .setView(dialogView)
            .setPositiveButton(if (editingCategory == null) "Save Category" else "Update", null)
            .setNegativeButton("Cancel") { d, _ ->
                aiRefineJob?.cancel()
                d.dismiss()
            }
            .create()

        dialog.setOnShowListener {
            val positiveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            positiveBtn.setOnClickListener {
                val raw = etName.text.toString().trim()
                val normalized = RecipeRepository.normalizeCategoryLabel(raw)
                if (normalized == null) {
                    etName.error = "Please enter a valid category name (2–28 letters)"
                    return@setOnClickListener
                }
                aiRefineJob?.cancel()
                positiveBtn.isEnabled = false
                lifecycleScope.launch {
                    val finalMeta = if (
                        currentPreviewMeta.name.equals(normalized, ignoreCase = true) &&
                        currentPreviewMeta.aiDesigned
                    ) {
                        currentPreviewMeta.copy(name = normalized)
                    } else {
                        CategoryAiDesigner.designWithAiAsync(
                            context = this@CategoriesActivity,
                            rawName = normalized,
                            forceAiPolish = false
                        ).copy(name = normalized)
                    }

                    if (editingCategory == null) {
                        val (savedName, _) = RecipeRepository.addOrUpdateCategory(
                            context = this@CategoriesActivity,
                            meta = finalMeta,
                            insertAtTop = false
                        )
                        selectedCategory = savedName
                        rebuildCategoriesList()
                        categoryAdapter.notifyDataSetChanged()
                        renderFilteredDishes()
                        AppNotificationBanner.show(
                            rootView = nestedScrollView,
                            title = "Category Created",
                            message = getString(R.string.cat_saved_added, savedName)
                        )
                    } else {
                        val renamed = RecipeRepository.renameCategory(
                            context = this@CategoriesActivity,
                            oldName = editingCategory.name,
                            newMeta = finalMeta
                        )
                        if (selectedCategory.equals(editingCategory.name, ignoreCase = true)) {
                            selectedCategory = renamed
                        }
                        rebuildCategoriesList()
                        categoryAdapter.notifyDataSetChanged()
                        renderFilteredDishes()
                        AppNotificationBanner.show(
                            rootView = nestedScrollView,
                            title = "Category Updated",
                            message = getString(R.string.cat_saved_renamed, renamed)
                        )
                    }
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private inner class CategoryGridAdapter : RecyclerView.Adapter<CategoryGridAdapter.CategoryViewHolder>() {

        inner class CategoryViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val cardCategory: MaterialCardView = itemView.findViewById(R.id.cardCategory)
            val cardCategoryIconBg: MaterialCardView = itemView.findViewById(R.id.cardCategoryIconBg)
            val ivCategoryIcon: ImageView = itemView.findViewById(R.id.ivCategoryIcon)
            val tvCategoryEmoji: TextView = itemView.findViewById(R.id.tvCategoryEmoji)
            val tvCategoryBadge: TextView = itemView.findViewById(R.id.tvCategoryBadge)
            val tvCategoryName: TextView = itemView.findViewById(R.id.tvCategoryName)
            val tvCategorySubtitle: TextView = itemView.findViewById(R.id.tvCategorySubtitle)
            val llManageActions: LinearLayout = itemView.findViewById(R.id.llManageActions)
            val tvDragHandle: TextView = itemView.findViewById(R.id.tvDragHandle)
            val btnEditCategory: TextView = itemView.findViewById(R.id.btnEditCategory)
            val btnDeleteCategory: TextView = itemView.findViewById(R.id.btnDeleteCategory)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CategoryViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_category_grid_card, parent, false)
            return CategoryViewHolder(view)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onBindViewHolder(holder: CategoryViewHolder, position: Int) {
            val item = allCategories[position]
            val allRecipes = RecipeRepository.getAllRecipes(this@CategoriesActivity)
            val isAllCard = item.name.equals("All", ignoreCase = true)

            val count = if (isAllCard) {
                allRecipes.size
            } else {
                allRecipes.count { it.category.equals(item.name, ignoreCase = true) }
            }

            holder.tvCategoryName.text = item.name
            holder.tvCategorySubtitle.text = item.subtitle
            holder.tvCategoryBadge.text = if (count == 1) "1 Recipe" else "$count Recipes"

            val isSelected = item.name.equals(selectedCategory, ignoreCase = true)

            val activeBg = ContextCompat.getColor(this@CategoriesActivity, R.color.peach_tint)
            val inactiveBg = ContextCompat.getColor(this@CategoriesActivity, R.color.card_surface)
            val activeStroke = ContextCompat.getColor(this@CategoriesActivity, R.color.primary_color)
            val inactiveStroke = ContextCompat.getColor(this@CategoriesActivity, R.color.divider_gray)
            val activeText = ContextCompat.getColor(this@CategoriesActivity, R.color.primary_color)
            val inactiveText = ContextCompat.getColor(this@CategoriesActivity, R.color.text_primary)
            val density = resources.displayMetrics.density

            holder.cardCategory.setCardBackgroundColor(if (isSelected) activeBg else inactiveBg)
            holder.cardCategory.strokeColor = if (isSelected) activeStroke else inactiveStroke
            holder.cardCategory.strokeWidth = ((if (isSelected) 2 else 1) * density).toInt()

            holder.tvCategoryName.setTextColor(if (isSelected) activeText else inactiveText)
            holder.tvCategoryName.setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)

            CategoryAiDesigner.bindCategoryLogo(
                cardBg = holder.cardCategoryIconBg,
                imageView = holder.ivCategoryIcon,
                emojiView = holder.tvCategoryEmoji,
                meta = item,
                isSelected = isSelected
            )

            // Manage Mode Controls (hidden for pinned "All" card)
            if (isManageMode && !isAllCard) {
                holder.llManageActions.visibility = View.VISIBLE
                holder.tvDragHandle.setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        itemTouchHelper.startDrag(holder)
                    }
                    false
                }
                holder.btnEditCategory.setOnClickListener {
                    showSmartCategoryDialog(editingCategory = item)
                }
                holder.btnDeleteCategory.setOnClickListener {
                    confirmDeleteCategory(item)
                }
            } else {
                holder.llManageActions.visibility = View.GONE
                holder.tvDragHandle.setOnTouchListener(null)
            }

            holder.cardCategory.setOnClickListener {
                if (isManageMode && !isAllCard) {
                    showSmartCategoryDialog(editingCategory = item)
                } else {
                    selectedCategory = item.name
                    notifyDataSetChanged()
                    renderFilteredDishes()
                }
            }

            holder.cardCategory.setOnLongClickListener {
                if (!pickForMealPlanner && !isAllCard && !isManageMode) {
                    showCategoryQuickMenu(item)
                    true
                } else {
                    false
                }
            }
        }

        override fun getItemCount(): Int = allCategories.size
    }

    private fun renderFilteredDishes() {
        val allRecipes = RecipeRepository.getAllRecipes(this)
        val filtered = allRecipes.filter { recipe ->
            val matchesCategory = selectedCategory.equals("All", ignoreCase = true) ||
                recipe.category.equals(selectedCategory, ignoreCase = true)
            val matchesQuery = searchQuery.isEmpty() ||
                recipe.title.contains(searchQuery, ignoreCase = true) ||
                recipe.category.contains(searchQuery, ignoreCase = true) ||
                recipe.country.contains(searchQuery, ignoreCase = true) ||
                recipe.ingredients.any { it.contains(searchQuery, ignoreCase = true) }
            matchesCategory && matchesQuery
        }

        tvDishesSectionTitle.text = when {
            searchQuery.isNotEmpty() -> "Results for \"$searchQuery\" (${filtered.size})"
            selectedCategory.equals("All", ignoreCase = true) -> "All Dishes (${filtered.size})"
            else -> "$selectedCategory Dishes (${filtered.size})"
        }

        llCategoryDishesContainer.removeAllViews()

        if (filtered.isEmpty()) {
            tvEmptyCategoryDishes.visibility = View.VISIBLE
            return
        }

        tvEmptyCategoryDishes.visibility = View.GONE
        val inflater = LayoutInflater.from(this)
        val visibleRecipes = filtered.take(displayLimit)

        visibleRecipes.forEach { recipe ->
            val cardView = inflater.inflate(R.layout.item_recipe_card, llCategoryDishesContainer, false) as MaterialCardView
            val ivThumb = cardView.findViewById<ImageView>(R.id.ivRecipeThumb)
            val tvTitle = cardView.findViewById<TextView>(R.id.tvRecipeItemTitle)
            val tvMeta = cardView.findViewById<TextView>(R.id.tvRecipeItemMeta)
            val btnLetsCook = cardView.findViewById<MaterialButton>(R.id.btnLetsCookItem)
            val btnCardAiAssist = cardView.findViewById<MaterialButton>(R.id.btnCardAiAssist)

            tvTitle.text = recipe.title
            tvMeta.text = getString(R.string.recipe_meta_format, recipe.prepTime, recipe.rating, recipe.category, recipe.country)

            val fallbackRes = RecipeRepository.getFallbackDrawable(recipe.category)
            if (!recipe.imageUri.isNullOrEmpty()) {
                ivThumb.load(recipe.imageUri.toUri()) {
                    crossfade(true)
                    placeholder(fallbackRes)
                    error(fallbackRes)
                }
            } else {
                ivThumb.setImageResource(recipe.drawableResId ?: fallbackRes)
            }

            if (pickForMealPlanner) {
                btnLetsCook.text = getString(R.string.btn_select_for_plan)
                btnCardAiAssist.visibility = View.GONE
                val selectAction = View.OnClickListener {
                    val resultIntent = Intent().apply {
                        putExtra(EXTRA_SELECTED_RECIPE_ID, recipe.id)
                    }
                    setResult(RESULT_OK, resultIntent)
                    finish()
                }
                cardView.setOnClickListener(selectAction)
                btnLetsCook.setOnClickListener(selectAction)
            } else {
                cardView.setOnClickListener { openRecipeDetail(recipe.id, openAiBot = false) }
                btnLetsCook.setOnClickListener { openRecipeDetail(recipe.id, openAiBot = false) }
                btnCardAiAssist.setOnClickListener { openRecipeDetail(recipe.id, openAiBot = true) }
            }

            llCategoryDishesContainer.addView(cardView)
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
                    renderFilteredDishes()
                }
            }
            llCategoryDishesContainer.addView(btnLoadMore)
        }
    }

    private fun openRecipeDetail(recipeId: String, openAiBot: Boolean = false) {
        val intent = Intent(this, RecipeDetailActivity::class.java).apply {
            putExtra("RECIPE_ID", recipeId)
            putExtra("OPEN_AI_BOT", openAiBot)
        }
        startActivity(intent)
    }

    companion object {
        const val EXTRA_PICK_FOR_MEAL_PLANNER = "PICK_FOR_MEAL_PLANNER"
        const val EXTRA_SELECTED_RECIPE_ID = "SELECTED_RECIPE_ID"
    }
}
