package com.example.cookingrecipeui

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import coil.load
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

class SavedActivity : AppCompatActivity() {

    private lateinit var savedScrollView: ScrollView
    private lateinit var etSearchSaved: EditText
    private lateinit var llSavedContainer: LinearLayout
    private lateinit var tvEmptySaved: TextView

    private var selectedCategory: String? = null
    private var searchQuery: String = ""
    private var displayLimit: Int = 25

    private data class CategoryChip(
        val name: String,
        val container: LinearLayout,
        val card: MaterialCardView,
        val icon: ImageView,
        val label: TextView
    )

    private lateinit var llSavedCategoriesRow: LinearLayout
    private lateinit var baseCategoryChips: List<CategoryChip>
    private val categoryChips = mutableListOf<CategoryChip>()
    private val dynamicCategoryViews = mutableListOf<View>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_saved)

        val mainView = findViewById<View>(R.id.mainSaved)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        savedScrollView = findViewById(R.id.savedScrollView)
        etSearchSaved = findViewById(R.id.etSearchSaved)
        llSavedContainer = findViewById(R.id.llSavedContainer)
        tvEmptySaved = findViewById(R.id.tvEmptySaved)

        val navHome = findViewById<LinearLayout>(R.id.navHome)
        val navPlan = findViewById<LinearLayout>(R.id.navPlan)
        val navExplore = findViewById<LinearLayout>(R.id.navExplore)
        val navSaved = findViewById<LinearLayout>(R.id.navSaved)
        val navProfile = findViewById<LinearLayout>(R.id.navProfile)

        llSavedCategoriesRow = findViewById(R.id.llSavedCategoriesRow)

        baseCategoryChips = listOf(
            CategoryChip("Western", findViewById(R.id.catWesternSaved), findViewById(R.id.cardCatWesternSaved), findViewById(R.id.ivCatWesternSaved), findViewById(R.id.tvCatWesternSaved)),
            CategoryChip("Dessert", findViewById(R.id.catDessertSaved), findViewById(R.id.cardCatDessertSaved), findViewById(R.id.ivCatDessertSaved), findViewById(R.id.tvCatDessertSaved)),
            CategoryChip("Pizza", findViewById(R.id.catPizzaSaved), findViewById(R.id.cardCatPizzaSaved), findViewById(R.id.ivCatPizzaSaved), findViewById(R.id.tvCatPizzaSaved)),
            CategoryChip("Burger", findViewById(R.id.catBurgerSaved), findViewById(R.id.cardCatBurgerSaved), findViewById(R.id.ivCatBurgerSaved), findViewById(R.id.tvCatBurgerSaved)),
            CategoryChip("Coffee", findViewById(R.id.catCoffeeSaved), findViewById(R.id.cardCatCoffeeSaved), findViewById(R.id.ivCatCoffeeSaved), findViewById(R.id.tvCatCoffeeSaved))
        )

        syncDynamicCategoryChips()

        val tvSeeAllCategories = findViewById<TextView>(R.id.tvSeeAllSavedCategories)
        val btnFilterCategories = findViewById<ImageButton>(R.id.btnFilterSavedCategories)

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

        etSearchSaved.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                renderSavedRecipes()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        navHome.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }

        navPlan.setOnClickListener {
            startActivity(Intent(this, MealPlannerActivity::class.java))
        }

        navExplore.setOnClickListener {
            startActivity(Intent(this, ExploreMenuActivity::class.java))
        }

        navSaved.setOnClickListener {
            savedScrollView.smoothScrollTo(0, 0)
        }

        navProfile.setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        updateCategoryStyles()
    }

    override fun onResume() {
        super.onResume()
        syncDynamicCategoryChips()
        updateCategoryStyles()
        renderSavedRecipes()
    }

    private fun syncDynamicCategoryChips() {
        dynamicCategoryViews.forEach { llSavedCategoriesRow.removeView(it) }
        dynamicCategoryViews.clear()
        categoryChips.clear()
        categoryChips.addAll(baseCategoryChips)

        val baseNames = baseCategoryChips.map { it.name.lowercase() }.toSet()
        val extraCategories = RecipeRepository.getAllCategories(this)
            .filter { it.lowercase() !in baseNames }

        val density = resources.displayMetrics.density
        extraCategories.forEach { catName ->
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = (16 * density).toInt()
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
                setImageResource(RecipeRepository.getCategoryIconRes(catName))
                contentDescription = catName
            }
            card.addView(icon)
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
            llSavedCategoriesRow.addView(container)
            dynamicCategoryViews.add(container)
            categoryChips.add(CategoryChip(catName, container, card, icon, label))
        }

        categoryChips.forEach { chip ->
            chip.container.setOnClickListener {
                selectedCategory = if (selectedCategory == chip.name) null else chip.name
                updateCategoryStyles()
                renderSavedRecipes()
            }
        }
    }

    private fun updateCategoryStyles() {
        val activeBg = ContextCompat.getColor(this, R.color.secondary_tint)
        val inactiveBg = ContextCompat.getColor(this, R.color.card_surface)
        val activeStrokeColor = ContextCompat.getColor(this, R.color.primary_color)
        val inactiveStrokeColor = ContextCompat.getColor(this, R.color.divider_gray)
        val activeText = ContextCompat.getColor(this, R.color.primary_color)
        val inactiveText = ContextCompat.getColor(this, R.color.text_secondary)
        val activeBorderWidthPx = (2 * resources.displayMetrics.density).toInt()
        val inactiveBorderWidthPx = (1 * resources.displayMetrics.density).toInt()

        categoryChips.forEach { chip ->
            val isSelected = chip.name == selectedCategory
            chip.card.setCardBackgroundColor(if (isSelected) activeBg else inactiveBg)
            chip.card.strokeColor = if (isSelected) activeStrokeColor else inactiveStrokeColor
            chip.card.strokeWidth = if (isSelected) activeBorderWidthPx else inactiveBorderWidthPx
            chip.icon.imageTintList = null
            chip.label.setTextColor(if (isSelected) activeText else inactiveText)
            chip.label.setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun renderSavedRecipes() {
        val savedRecipes = RecipeRepository.getAllRecipes(this).filter { recipe ->
            val matchesSaved = recipe.isSaved
            val matchesCategory = selectedCategory == null ||
                recipe.category.equals(selectedCategory, ignoreCase = true)
            val matchesQuery = searchQuery.isEmpty() ||
                recipe.title.contains(searchQuery, ignoreCase = true) ||
                recipe.category.contains(searchQuery, ignoreCase = true) ||
                recipe.country.contains(searchQuery, ignoreCase = true)
            matchesSaved && matchesCategory && matchesQuery
        }

        llSavedContainer.removeAllViews()

        if (savedRecipes.isEmpty()) {
            tvEmptySaved.visibility = View.VISIBLE
            return
        }

        tvEmptySaved.visibility = View.GONE
        val inflater = LayoutInflater.from(this)
        val visibleRecipes = savedRecipes.take(displayLimit)

        visibleRecipes.forEach { recipe ->
            val cardView = inflater.inflate(R.layout.item_saved_recipe_card, llSavedContainer, false) as MaterialCardView
            val ivThumb = cardView.findViewById<ImageView>(R.id.ivSavedThumb)
            val btnRemove = cardView.findViewById<ImageButton>(R.id.btnRemoveSaved)
            val tvTitle = cardView.findViewById<TextView>(R.id.tvSavedItemTitle)
            val tvStats = cardView.findViewById<TextView>(R.id.tvSavedItemStats)
            val btnLetsCook = cardView.findViewById<MaterialButton>(R.id.btnLetsCookSavedItem)
            val btnCardAiAssist = cardView.findViewById<MaterialButton>(R.id.btnCardAiAssist)

            tvTitle.text = recipe.title
            tvStats.text = getString(R.string.recipe_meta_format, recipe.prepTime, recipe.rating, recipe.category, recipe.country)
            btnRemove.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.favorite_red))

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

            cardView.setOnClickListener { openRecipeDetail(recipe.id, openAiBot = false) }
            btnLetsCook.setOnClickListener { openRecipeDetail(recipe.id, openAiBot = false) }
            btnCardAiAssist.setOnClickListener { openRecipeDetail(recipe.id, openAiBot = true) }

            btnRemove.setOnClickListener {
                RecipeRepository.toggleFavorite(this, recipe.id)
                renderSavedRecipes()
                showRemovedSnackbar(recipe)
            }

            llSavedContainer.addView(cardView)
        }

        if (savedRecipes.size > displayLimit) {
            val remaining = savedRecipes.size - displayLimit
            val btnLoadMore = MaterialButton(this).apply {
                text = getString(R.string.btn_load_more_recipes, remaining)
                isAllCaps = false
                setBackgroundColor(ContextCompat.getColor(context, R.color.secondary_tint))
                setTextColor(ContextCompat.getColor(context, R.color.primary_color))
                cornerRadius = (24 * resources.displayMetrics.density).toInt()
                setOnClickListener {
                    displayLimit += 25
                    renderSavedRecipes()
                }
            }
            llSavedContainer.addView(btnLoadMore)
        }
    }

    private fun showRemovedSnackbar(recipe: Recipe) {
        val rootView = findViewById<View>(R.id.mainSaved)
        val bottomNav = findViewById<View>(R.id.bottomNav)
        AppNotificationBanner.show(
            rootView = rootView,
            title = "Removed from Saved",
            message = "\"${recipe.title}\" removed from Saved Menu",
            iconRes = R.drawable.ic_favorite,
            anchorView = bottomNav,
            actionLabel = getString(R.string.action_undo),
            onAction = {
                RecipeRepository.toggleFavorite(this, recipe.id)
                renderSavedRecipes()
            }
        )
    }

    private fun openRecipeDetail(recipeId: String, openAiBot: Boolean = false) {
        val intent = Intent(this, RecipeDetailActivity::class.java).apply {
            putExtra("RECIPE_ID", recipeId)
            putExtra("OPEN_AI_BOT", openAiBot)
        }
        startActivity(intent)
    }
}
