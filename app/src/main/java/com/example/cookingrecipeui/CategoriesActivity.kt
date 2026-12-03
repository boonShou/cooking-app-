package com.example.cookingrecipeui

import android.content.Intent
import android.graphics.Typeface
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
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

class CategoriesActivity : AppCompatActivity() {

    data class CulinaryCategory(
        val name: String,
        val subtitle: String,
        val iconResId: Int
    )

    private val builtInCategories = listOf(
        CulinaryCategory("All", "Every cookbook recipe", R.drawable.ic_all_food),
        CulinaryCategory("Western", "Pastas, steaks & grills", R.drawable.ic_western),
        CulinaryCategory("Asian", "Ramen, rice & curries", R.drawable.ic_asian),
        CulinaryCategory("Dessert", "Cakes, pies & smoothies", R.drawable.ic_dessert),
        CulinaryCategory("Pizza", "Artisan slices & crusts", R.drawable.ic_pizza),
        CulinaryCategory("Burger", "Gourmet patties & brioche", R.drawable.ic_burger),
        CulinaryCategory("Healthy", "Salads, greens & bowls", R.drawable.ic_healthy),
        CulinaryCategory("Breakfast", "Pancakes, eggs & bakes", R.drawable.ic_breakfast),
        CulinaryCategory("Coffee", "Espresso, lattes & brews", R.drawable.ic_coffee)
    )

    private var allCategories: List<CulinaryCategory> = builtInCategories

    private var selectedCategory: String = "All"
    private var searchQuery: String = ""
    private var displayLimit: Int = 25
    private var pickForMealPlanner: Boolean = false

    private lateinit var nestedScrollView: NestedScrollView
    private lateinit var etCategorySearch: EditText
    private lateinit var btnClearCategorySearch: ImageButton
    private lateinit var rvCategoriesGrid: RecyclerView
    private lateinit var tvDishesSectionTitle: TextView
    private lateinit var tvEmptyCategoryDishes: TextView
    private lateinit var llCategoryDishesContainer: LinearLayout
    private lateinit var categoryAdapter: CategoryGridAdapter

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
        val tvCategoriesTitle = findViewById<TextView>(R.id.tvCategoriesTitle)
        etCategorySearch = findViewById(R.id.etCategorySearch)
        btnClearCategorySearch = findViewById(R.id.btnClearCategorySearch)
        rvCategoriesGrid = findViewById(R.id.rvCategoriesGrid)
        tvDishesSectionTitle = findViewById(R.id.tvDishesSectionTitle)
        tvEmptyCategoryDishes = findViewById(R.id.tvEmptyCategoryDishes)
        llCategoryDishesContainer = findViewById(R.id.llCategoryDishesContainer)

        if (pickForMealPlanner) {
            tvCategoriesTitle.text = getString(R.string.title_pick_dish_for_planner)
        }

        btnBack.setOnClickListener { finish() }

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

        renderFilteredDishes()
    }

    override fun onResume() {
        super.onResume()
        rebuildCategoriesList()
        categoryAdapter.notifyDataSetChanged()
        renderFilteredDishes()
    }

    private fun rebuildCategoriesList() {
        val dynamic = builtInCategories.toMutableList()
        val knownLower = dynamic.map { it.name.lowercase() }.toMutableSet()
        RecipeRepository.getAllCategories(this).forEach { catName ->
            if (catName.lowercase() !in knownLower) {
                knownLower.add(catName.lowercase())
                dynamic.add(
                    CulinaryCategory(
                        name = catName,
                        subtitle = "Auto-created category ✨",
                        iconResId = RecipeRepository.getCategoryIconRes(catName)
                    )
                )
            }
        }
        allCategories = dynamic
    }

    private inner class CategoryGridAdapter : RecyclerView.Adapter<CategoryGridAdapter.CategoryViewHolder>() {

        inner class CategoryViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val cardCategory: MaterialCardView = itemView.findViewById(R.id.cardCategory)
            val cardCategoryIconBg: MaterialCardView = itemView.findViewById(R.id.cardCategoryIconBg)
            val ivCategoryIcon: ImageView = itemView.findViewById(R.id.ivCategoryIcon)
            val tvCategoryBadge: TextView = itemView.findViewById(R.id.tvCategoryBadge)
            val tvCategoryName: TextView = itemView.findViewById(R.id.tvCategoryName)
            val tvCategorySubtitle: TextView = itemView.findViewById(R.id.tvCategorySubtitle)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CategoryViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_category_grid_card, parent, false)
            return CategoryViewHolder(view)
        }

        override fun onBindViewHolder(holder: CategoryViewHolder, position: Int) {
            val item = allCategories[position]
            val allRecipes = RecipeRepository.getAllRecipes(this@CategoriesActivity)

            val count = if (item.name.equals("All", ignoreCase = true)) {
                allRecipes.size
            } else {
                allRecipes.count { it.category.equals(item.name, ignoreCase = true) }
            }

            holder.tvCategoryName.text = item.name
            holder.tvCategorySubtitle.text = item.subtitle
            holder.ivCategoryIcon.setImageResource(item.iconResId)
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
            holder.cardCategoryIconBg.setCardBackgroundColor(
                if (isSelected) ContextCompat.getColor(this@CategoriesActivity, R.color.card_surface)
                else ContextCompat.getColor(this@CategoriesActivity, R.color.secondary_tint)
            )

            holder.cardCategory.setOnClickListener {
                selectedCategory = item.name
                notifyDataSetChanged()
                renderFilteredDishes()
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
