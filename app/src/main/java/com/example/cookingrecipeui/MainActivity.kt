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
import coil.load
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

class MainActivity : AppCompatActivity() {

    private lateinit var homeScrollView: ScrollView
    private lateinit var tvGreetingName: TextView
    private lateinit var etSearch: EditText
    private lateinit var tvSectionPopular: TextView
    private lateinit var llRecipesContainer: LinearLayout
    private lateinit var tvEmptyRecipes: TextView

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

    private lateinit var categoryChips: List<CategoryChip>

    override fun onCreate(savedInstanceState: Bundle?) {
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
        tvGreetingName = findViewById(R.id.tvGreetingName)
        etSearch = findViewById(R.id.etSearch)
        tvSectionPopular = findViewById(R.id.tvSectionPopular)
        llRecipesContainer = findViewById(R.id.llRecipesContainer)
        tvEmptyRecipes = findViewById(R.id.tvEmptyRecipes)

        val btnAddMenu = findViewById<ImageButton>(R.id.btnAddMenu)
        val btnSparkle = findViewById<ImageButton>(R.id.btnSparkle)
        val btnNotification = findViewById<ImageButton>(R.id.btnNotification)
        val btnSearchOrange = findViewById<ImageButton>(R.id.btnSearchOrange)

        val navHome = findViewById<LinearLayout>(R.id.navHome)
        val navPlan = findViewById<LinearLayout>(R.id.navPlan)
        val navSaved = findViewById<LinearLayout>(R.id.navSaved)
        val navProfile = findViewById<LinearLayout>(R.id.navProfile)

        categoryChips = listOf(
            CategoryChip("Western", findViewById(R.id.catWestern), findViewById(R.id.cardCatWestern), findViewById(R.id.ivCatWestern), findViewById(R.id.tvCatWestern)),
            CategoryChip("Dessert", findViewById(R.id.catDessert), findViewById(R.id.cardCatDessert), findViewById(R.id.ivCatDessert), findViewById(R.id.tvCatDessert)),
            CategoryChip("Pizza", findViewById(R.id.catPizza), findViewById(R.id.cardCatPizza), findViewById(R.id.ivCatPizza), findViewById(R.id.tvCatPizza)),
            CategoryChip("Burger", findViewById(R.id.catBurger), findViewById(R.id.cardCatBurger), findViewById(R.id.ivCatBurger), findViewById(R.id.tvCatBurger)),
            CategoryChip("Coffee", findViewById(R.id.catCoffee), findViewById(R.id.cardCatCoffee), findViewById(R.id.ivCatCoffee), findViewById(R.id.tvCatCoffee))
        )

        categoryChips.forEach { chip ->
            chip.container.setOnClickListener {
                selectedCategory = if (selectedCategory == chip.name) null else chip.name
                UserPreferencesManager.saveLastCategory(this, selectedCategory ?: UserPreferencesManager.DEFAULT_CATEGORY)
                updateCategoryStyles()
                renderRecipes()
            }
        }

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

        navSaved.setOnClickListener {
            startActivity(Intent(this, SavedActivity::class.java))
        }

        navProfile.setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        restoreLastSelectedCategory()
    }

    override fun onResume() {
        super.onResume()
        tvGreetingName.text = UserPreferencesManager.getChefName(this)
        restoreLastSelectedCategory()
        renderRecipes()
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
        }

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

        visibleRecipes.forEach { recipe ->
            val cardView = inflater.inflate(R.layout.item_recipe_card, llRecipesContainer, false) as MaterialCardView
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
