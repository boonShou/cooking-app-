package com.example.cookingrecipeui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import coil.load
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class RecipeDetailActivity : AppCompatActivity() {

    private var currentRecipe: Recipe? = null
    private var servingMultiplier = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_recipe_detail)

        val mainView = findViewById<View>(R.id.mainDetail)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val imgRecipe = findViewById<ImageView>(R.id.imgRecipe)
        val tvCategory = findViewById<TextView>(R.id.tvCategory)
        val tvRecipeTitle = findViewById<TextView>(R.id.tvRecipeTitle)
        val tvStatTime = findViewById<TextView>(R.id.tvStatTime)
        val tvStatRating = findViewById<TextView>(R.id.tvStatRating)
        val tvDescription = findViewById<TextView>(R.id.tvDescription)
        val tvAuthor = findViewById<TextView>(R.id.tvAuthor)
        val tvServingCount = findViewById<TextView>(R.id.tvServingCount)
        val btnServingMinus = findViewById<ImageButton>(R.id.btnServingMinus)
        val btnServingPlus = findViewById<ImageButton>(R.id.btnServingPlus)
        val llIngredientsContainer = findViewById<LinearLayout>(R.id.llIngredientsContainer)
        val llStepsContainer = findViewById<LinearLayout>(R.id.llStepsContainer)

        val btnAskAiChef = findViewById<MaterialButton>(R.id.btnAskAiChef)
        val btnWatchVideo = findViewById<MaterialButton>(R.id.btnWatchVideo)
        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        val btnFavorite = findViewById<ImageButton>(R.id.btnFavorite)
        val btnShare = findViewById<ImageButton>(R.id.btnShare)
        val btnMessageChef = findViewById<ImageButton>(R.id.btnMessageChef)
        val btnCallChef = findViewById<ImageButton>(R.id.btnCallChef)

        val tvCategoryBadge = findViewById<TextView>(R.id.tvCategoryBadge)
        val tvCountryBadge = findViewById<TextView>(R.id.tvCountryBadge)

        val recipeId = intent.getStringExtra("RECIPE_ID")
        val recipe = RecipeRepository.getRecipeById(this, recipeId)
            ?: RecipeRepository.getAllRecipes(this).firstOrNull()

        currentRecipe = recipe

        if (recipe != null) {
            tvRecipeTitle.text = recipe.title
            tvCategory.text = recipe.category
            tvCategoryBadge.text = getString(R.string.category_badge_editable, recipe.category)
            tvCountryBadge.text = recipe.country
            tvStatTime.text = recipe.prepTime
            tvStatRating.text = "⭐ ${recipe.rating}"
            tvDescription.text = recipe.description
            tvAuthor.text = recipe.chefName

            val fallbackRes = RecipeRepository.getFallbackDrawable(recipe.category)
            if (!recipe.imageUri.isNullOrEmpty()) {
                imgRecipe.load(recipe.imageUri.toUri()) {
                    crossfade(true)
                    placeholder(fallbackRes)
                    error(fallbackRes)
                }
            } else {
                imgRecipe.setImageResource(recipe.drawableResId ?: fallbackRes)
            }

            updateFavoriteButton(btnFavorite, recipe.isSaved)

            // Render initial ingredients (1 Serving)
            renderIngredients(recipe, servingMultiplier, llIngredientsContainer)

            // Populate dynamic steps
            llStepsContainer.removeAllViews()
            val bodyTextColor = ContextCompat.getColor(this, R.color.body_text)
            recipe.steps.forEachIndexed { index, step ->
                val stepTv = TextView(this).apply {
                    val cleanStep = step.replace(Regex("^\\d+\\.\\s*"), "")
                    text = "${index + 1}. $cleanStep"
                    setTextColor(bodyTextColor)
                    textSize = 14f
                    setLineSpacing(6f, 1.0f)
                    setPadding(0, 6, 0, 10)
                }
                llStepsContainer.addView(stepTv)
            }
        }

        fun updateStepperUI() {
            tvServingCount.text = if (servingMultiplier == 1) "1 Serving" else "$servingMultiplier Servings"
            btnServingMinus.isEnabled = servingMultiplier > 1
            btnServingMinus.alpha = if (servingMultiplier > 1) 1.0f else 0.4f
        }

        updateStepperUI()

        btnServingMinus.setOnClickListener {
            if (servingMultiplier > 1) {
                servingMultiplier--
                updateStepperUI()
                btnServingMinus.animate().scaleX(0.85f).scaleY(0.85f).setDuration(80).withEndAction {
                    btnServingMinus.animate().scaleX(1.0f).scaleY(1.0f).setDuration(80).start()
                }.start()
                recipe?.let { renderIngredients(it, servingMultiplier, llIngredientsContainer) }
            }
        }

        btnServingPlus.setOnClickListener {
            if (servingMultiplier < 20) {
                servingMultiplier++
                updateStepperUI()
                btnServingPlus.animate().scaleX(1.15f).scaleY(1.15f).setDuration(80).withEndAction {
                    btnServingPlus.animate().scaleX(1.0f).scaleY(1.0f).setDuration(80).start()
                }.start()
                recipe?.let { renderIngredients(it, servingMultiplier, llIngredientsContainer) }
            }
        }

        btnBack.setOnClickListener { finish() }

        val openCategoryTeachDialog = View.OnClickListener {
            val target = currentRecipe ?: return@OnClickListener
            val baseCategories = RecipeRepository.getAllCategories(this)
            val createNewOption = "+ Create New Category…"
            val options = (baseCategories + createNewOption).toTypedArray()
            val currentIdx = baseCategories.indexOfFirst { it.equals(target.category, ignoreCase = true) }
                .coerceAtLeast(0)

            fun applyCategoryChange(newCategory: String) {
                val normalized = RecipeRepository.normalizeCategoryLabel(newCategory) ?: return
                val oldCategory = target.category
                RecipeRepository.ensureCategoryRegistered(this, normalized)
                if (!normalized.equals(oldCategory, ignoreCase = true)) {
                    val updated = target.copy(category = normalized)
                    currentRecipe = updated
                    RecipeRepository.addOrUpdateRecipe(this, updated)
                    if (normalized in SmartCategoryClassifier.supportedCategories) {
                        SmartCategoryLearner.learnUserCorrection(
                            context = this,
                            title = updated.title,
                            ingredients = updated.ingredients,
                            photoLabels = emptyList(),
                            correctCategory = normalized,
                            wrongCategory = oldCategory
                        )
                    }
                    tvCategory.text = normalized
                    tvCategoryBadge.text = getString(R.string.category_badge_editable, normalized)
                    Toast.makeText(
                        this,
                        getString(R.string.toast_ai_learned_category, normalized),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }

            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_teach_ai_category_title)
                .setSingleChoiceItems(options, currentIdx) { dialog, which ->
                    val chosen = options[which]
                    dialog.dismiss()
                    if (chosen == createNewOption) {
                        val input = EditText(this).apply {
                            hint = "e.g. Dim Sum, Mexican, Seafood"
                            setPadding(48, 32, 48, 16)
                        }
                        MaterialAlertDialogBuilder(this)
                            .setTitle("Create New Category ✨")
                            .setView(input)
                            .setPositiveButton("Save") { _, _ ->
                                val custom = input.text.toString().trim()
                                if (custom.isNotEmpty()) {
                                    applyCategoryChange(custom)
                                }
                            }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                    } else {
                        applyCategoryChange(chosen)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
        tvCategoryBadge.setOnClickListener(openCategoryTeachDialog)
        tvCategory.setOnClickListener(openCategoryTeachDialog)

        btnFavorite.setOnClickListener {
            val target = currentRecipe ?: return@setOnClickListener
            val savedNow = RecipeRepository.toggleFavorite(this, target.id)
            target.isSaved = savedNow
            updateFavoriteButton(btnFavorite, savedNow, animate = true)
        }

        btnShare.setOnClickListener {
            val target = currentRecipe ?: return@setOnClickListener
            val shareBody = buildString {
                appendLine("🍳 ${target.title}")
                appendLine("Category: ${target.category} | Time: ${target.prepTime} | ${target.calories}")
                appendLine()
                appendLine(target.description)
                appendLine()
                appendLine("Ingredients:")
                target.ingredients.forEach { appendLine("• $it") }
            }
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, target.title)
                putExtra(Intent.EXTRA_TEXT, shareBody)
            }
            startActivity(Intent.createChooser(shareIntent, "Share Recipe"))
        }

        btnMessageChef.setOnClickListener {
            val chef = currentRecipe?.chefName ?: "Dianne Russell"
            val input = EditText(this).apply {
                hint = "Ask Chef $chef about ingredients or prep..."
                setPadding(48, 32, 48, 32)
            }
            AlertDialog.Builder(this)
                .setTitle("Message Chef $chef 💬")
                .setView(input)
                .setPositiveButton("Send") { _, _ ->
                    val msg = input.text.toString().trim()
                    if (msg.isNotEmpty()) {
                        Toast.makeText(this, "Sent message to Chef $chef!", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        btnCallChef.setOnClickListener {
            val chef = currentRecipe?.chefName ?: "Dianne Russell"
            try {
                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:+15550192834"))
                startActivity(dialIntent)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, "Calling Chef $chef 📞", Toast.LENGTH_SHORT).show()
            }
        }

        btnAskAiChef.setOnClickListener {
            val target = currentRecipe ?: return@setOnClickListener
            CookingAssistantBottomSheet.newInstance(target.id)
                .show(supportFragmentManager, CookingAssistantBottomSheet.TAG)
        }

        findViewById<MaterialButton>(R.id.btnScheduleCook)?.setOnClickListener {
            val target = currentRecipe ?: return@setOnClickListener
            val plannerIntent = Intent(this, MealPlannerActivity::class.java).apply {
                putExtra("RECIPE_ID", target.id)
            }
            startActivity(plannerIntent)
        }

        val shouldOpenAiBot = intent.getBooleanExtra("OPEN_AI_BOT", false)
        if (shouldOpenAiBot && recipe != null) {
            CookingAssistantBottomSheet.newInstance(recipe.id)
                .show(supportFragmentManager, CookingAssistantBottomSheet.TAG)
        }

        btnWatchVideo.setOnClickListener {
            val target = currentRecipe ?: return@setOnClickListener
            val stepsMessage = target.steps.mapIndexed { idx, step ->
                val clean = step.replace(Regex("^\\d+\\.\\s*"), "")
                "${idx + 1}. $clean"
            }.joinToString("\n\n")

            AlertDialog.Builder(this)
                .setTitle("Cooking Guide: ${target.title}")
                .setMessage(stepsMessage)
                .setPositiveButton("Mark Cooked 🍳") { _, _ ->
                    val total = RecipeRepository.incrementCookedCount(this)
                    Toast.makeText(this, "Awesome! Total dishes cooked: $total 🎉", Toast.LENGTH_SHORT).show()
                }
                .setNeutralButton("Watch on YouTube") { _, _ ->
                    val query = Uri.encode("${target.title} recipe")
                    val ytIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$query"))
                    try {
                        startActivity(ytIntent)
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(this, "No browser or YouTube app found", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Close", null)
                .show()
        }
    }

    private fun updateFavoriteButton(button: ImageButton, isSaved: Boolean, animate: Boolean = false) {
        val colorRes = if (isSaved) R.color.favorite_red else R.color.subtext_gray
        button.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(this, colorRes))
        if (animate) {
            button.animate()
                .scaleX(1.3f)
                .scaleY(1.3f)
                .setDuration(120)
                .withEndAction {
                    button.animate()
                        .scaleX(1.0f)
                        .scaleY(1.0f)
                        .setDuration(120)
                        .start()
                }.start()
        }
    }

    private val checkedIngredientIndices = mutableSetOf<Int>()

    private fun renderIngredients(recipe: Recipe, servings: Int, container: LinearLayout) {
        container.removeAllViews()
        val orangeTint = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.orange_primary))
        val darkTextColor = ContextCompat.getColor(this, R.color.dark_text)

        recipe.ingredients.forEachIndexed { index, ingredient ->
            val scaledText = scaleIngredient(ingredient, servings)
            val cb = CheckBox(this).apply {
                text = scaledText
                isChecked = checkedIngredientIndices.contains(index)
                setTextColor(darkTextColor)
                textSize = 14f
                buttonTintList = orangeTint
                setPadding(16, 12, 0, 12)
                setOnCheckedChangeListener { _, isChecked ->
                    if (isChecked) {
                        checkedIngredientIndices.add(index)
                    } else {
                        checkedIngredientIndices.remove(index)
                    }
                }
            }
            container.addView(cb)
        }
    }

    private fun scaleIngredient(ingredient: String, multiplier: Int): String {
        if (multiplier <= 1) return ingredient

        // Pattern 1: Mixed fraction e.g. "1 1/2 cups flour"
        val mixedRegex = Regex("""^(\d+)\s+(\d+)/(\d+)(.*)$""")
        val mixedMatch = mixedRegex.find(ingredient.trim())
        if (mixedMatch != null) {
            val whole = mixedMatch.groupValues[1].toDoubleOrNull() ?: 0.0
            val num = mixedMatch.groupValues[2].toDoubleOrNull() ?: 0.0
            val den = mixedMatch.groupValues[3].toDoubleOrNull() ?: 1.0
            val baseVal = whole + (num / den)
            val rest = mixedMatch.groupValues[4]
            return formatQuantity(baseVal * multiplier) + rest
        }

        // Pattern 2: Simple fraction e.g. "1/2 cup Heavy cream", "1/4 cup Granola"
        val fracRegex = Regex("""^(\d+)/(\d+)(.*)$""")
        val fracMatch = fracRegex.find(ingredient.trim())
        if (fracMatch != null) {
            val num = fracMatch.groupValues[1].toDoubleOrNull() ?: 0.0
            val den = fracMatch.groupValues[2].toDoubleOrNull() ?: 1.0
            val baseVal = num / den
            val rest = fracMatch.groupValues[3]
            return formatQuantity(baseVal * multiplier) + rest
        }

        // Pattern 3: Integer or decimal e.g. "250g Penne pasta", "2 Salmon fillets", "1.5 tbsp sugar"
        val numRegex = Regex("""^(\d+(?:\.\d+)?)(.*)$""")
        val numMatch = numRegex.find(ingredient.trim())
        if (numMatch != null) {
            val baseVal = numMatch.groupValues[1].toDoubleOrNull() ?: return ingredient
            val rest = numMatch.groupValues[2]
            return formatQuantity(baseVal * multiplier) + rest
        }

        // No numeric prefix: e.g. "Salt & black pepper"
        return ingredient
    }

    private fun formatQuantity(value: Double): String {
        val rounded = Math.round(value)
        if (Math.abs(value - rounded) < 0.05) {
            return rounded.toString()
        }

        val whole = value.toInt()
        val frac = value - whole

        val fracStr = when {
            Math.abs(frac - 0.25) < 0.08 -> "1/4"
            Math.abs(frac - 0.33) < 0.08 -> "1/3"
            Math.abs(frac - 0.50) < 0.08 -> "1/2"
            Math.abs(frac - 0.67) < 0.08 -> "2/3"
            Math.abs(frac - 0.75) < 0.08 -> "3/4"
            else -> null
        }

        return if (fracStr != null) {
            if (whole > 0) "$whole $fracStr" else fracStr
        } else {
            String.format(java.util.Locale.US, "%.1f", value)
        }
    }
}
