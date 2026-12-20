package com.example.cookingrecipeui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class RecipeDetailActivity : AppCompatActivity() {

    private var currentRecipe: Recipe? = null
    private var servingMultiplier = 1
    private var initialRecipeId: String? = null

    private lateinit var imgRecipe: ImageView
    private lateinit var tvCategory: TextView
    private lateinit var tvRecipeTitle: TextView
    private lateinit var tvStatTime: TextView
    private lateinit var tvStatRating: TextView
    private lateinit var tvDescription: TextView
    private lateinit var ivAuthorAvatar: ImageView
    private lateinit var tvAuthor: TextView
    private lateinit var tvAuthorRole: TextView
    private lateinit var llIngredientsContainer: LinearLayout
    private lateinit var llStepsContainer: LinearLayout
    private lateinit var tvStepsProgress: TextView
    private lateinit var btnScheduleCook: MaterialButton
    private lateinit var btnAskAiChef: MaterialButton
    private lateinit var btnWatchVideo: MaterialButton
    private lateinit var bottomActionContainer: View
    private lateinit var llChefActions: View
    private lateinit var cardChefAuthorPanel: View
    private lateinit var tvChefAuthorStats: TextView
    private lateinit var btnChefAuthorEdit: MaterialButton
    private lateinit var btnChefAuthorPublishToggle: MaterialButton
    private lateinit var btnChefAuthorDelete: MaterialButton
    private lateinit var btnDetailRoleAction: MaterialButton
    private lateinit var btnFavorite: ImageButton
    private lateinit var tvCategoryBadge: TextView
    private lateinit var tvCountryBadge: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_recipe_detail)
        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnDetailLanguage))

        val mainView = findViewById<View>(R.id.mainDetail)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        imgRecipe = findViewById(R.id.imgRecipe)
        tvCategory = findViewById(R.id.tvCategory)
        tvRecipeTitle = findViewById(R.id.tvRecipeTitle)
        tvStatTime = findViewById(R.id.tvStatTime)
        tvStatRating = findViewById(R.id.tvStatRating)
        tvDescription = findViewById(R.id.tvDescription)
        ivAuthorAvatar = findViewById(R.id.ivAuthorAvatar)
        tvAuthor = findViewById(R.id.tvAuthor)
        tvAuthorRole = findViewById(R.id.tvAuthorRole)
        val tvServingCount = findViewById<TextView>(R.id.tvServingCount)
        val btnServingMinus = findViewById<ImageButton>(R.id.btnServingMinus)
        val btnServingPlus = findViewById<ImageButton>(R.id.btnServingPlus)
        llIngredientsContainer = findViewById(R.id.llIngredientsContainer)
        llStepsContainer = findViewById(R.id.llStepsContainer)
        tvStepsProgress = findViewById(R.id.tvStepsProgress)

        btnScheduleCook = findViewById(R.id.btnScheduleCook)
        btnAskAiChef = findViewById(R.id.btnAskAiChef)
        btnDetailRoleAction = findViewById(R.id.btnDetailRoleAction)
        btnWatchVideo = findViewById(R.id.btnWatchVideo)
        bottomActionContainer = findViewById(R.id.bottomActionContainer)
        llChefActions = findViewById(R.id.llChefActions)
        cardChefAuthorPanel = findViewById(R.id.cardChefAuthorPanel)
        tvChefAuthorStats = findViewById(R.id.tvChefAuthorStats)
        btnChefAuthorEdit = findViewById(R.id.btnChefAuthorEdit)
        btnChefAuthorPublishToggle = findViewById(R.id.btnChefAuthorPublishToggle)
        btnChefAuthorDelete = findViewById(R.id.btnChefAuthorDelete)
        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        btnFavorite = findViewById(R.id.btnFavorite)
        val btnShare = findViewById<ImageButton>(R.id.btnShare)
        val btnMessageChef = findViewById<ImageButton>(R.id.btnMessageChef)
        val btnCallChef = findViewById<ImageButton>(R.id.btnCallChef)

        tvCategoryBadge = findViewById(R.id.tvCategoryBadge)
        tvCountryBadge = findViewById(R.id.tvCountryBadge)

        initialRecipeId = intent.getStringExtra("RECIPE_ID")
        val recipe = RecipeRepository.getRecipeById(this, initialRecipeId)
            ?: RecipeRepository.getAllRecipes(this).firstOrNull()

        currentRecipe = recipe
        if (recipe != null) {
            bindRecipeToUi(recipe)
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

        btnScheduleCook.setOnClickListener {
            val target = currentRecipe ?: return@setOnClickListener
            val plannerIntent = Intent(this, MealPlannerActivity::class.java).apply {
                putExtra("RECIPE_ID", target.id)
            }
            startActivity(plannerIntent)
        }

        val shouldOpenAiBot = intent.getBooleanExtra("OPEN_AI_BOT", false)
        val currentRole = UserPreferencesManager.getUserRole(this)
        if (shouldOpenAiBot && recipe != null && currentRole == UserPreferencesManager.ROLE_USER) {
            CookingAssistantBottomSheet.newInstance(recipe.id)
                .show(supportFragmentManager, CookingAssistantBottomSheet.TAG)
        }

        bindWatchVideoCookingGuideClick()
    }

    private fun bindWatchVideoCookingGuideClick() {
        btnWatchVideo.text = getString(R.string.btn_watch_video)
        btnWatchVideo.setIconResource(R.drawable.ic_play)
        btnWatchVideo.setOnClickListener {
            val target = currentRecipe ?: return@setOnClickListener
            val rawStepsGuide = target.steps.mapIndexed { idx, step ->
                val clean = AiTextFormatter.extractStepMetadata(step).cleanText
                "${idx + 1}. $clean"
            }.joinToString("\n")
            val formattedStepsGuide = AiTextFormatter.formatAiText(this, rawStepsGuide)

            AlertDialog.Builder(this)
                .setTitle("Cooking Guide: ${target.title}")
                .setMessage(formattedStepsGuide)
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

    override fun onResume() {
        super.onResume()
        val refreshed = RecipeRepository.getRecipeById(this, currentRecipe?.id ?: initialRecipeId)
        if (refreshed != null) {
            currentRecipe = refreshed
            bindRecipeToUi(refreshed)
        }
    }

    private fun bindRecipeToUi(recipe: Recipe) {
        tvRecipeTitle.text = recipe.title
        tvCategory.text = recipe.category
        tvCategoryBadge.text = getString(R.string.category_badge_editable, recipe.category)
        tvCountryBadge.text = recipe.country
        tvStatTime.text = recipe.prepTime
        tvStatRating.text = "⭐ ${recipe.rating}"
        tvDescription.text = recipe.description
        tvAuthor.text = recipe.chefName

        tvAuthorRole.text = when {
            recipe.librarySource == FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY ||
                recipe.authorRole == UserPreferencesManager.ROLE_CHEF ->
                getString(R.string.author_role_verified_chef)
            recipe.librarySource == FirebaseCloudSyncManager.SOURCE_COMMUNITY_LIBRARY ->
                getString(R.string.author_role_community_user)
            recipe.authorRole == UserPreferencesManager.ROLE_ADMIN ->
                getString(R.string.author_role_admin_curator)
            else -> getString(R.string.author_role)
        }

        if (recipe.authorAvatarBase64.isNotBlank()) {
            ProfilePhotoCodec.bindProfileAvatar(
                imageView = ivAuthorAvatar,
                photoBase64 = recipe.authorAvatarBase64,
                photoUrl = "",
                defaultIconPaddingDp = 8
            )
        } else {
            ivAuthorAvatar.setPadding(0, 0, 0, 0)
            ivAuthorAvatar.setImageResource(R.drawable.img_chef_dianne)
        }

        val fallbackRes = recipe.drawableResId
            ?: RecipeRepository.getFallbackDrawableForRecipe(recipe.title, recipe.category)
        ProfilePhotoCodec.bindRecipePhoto(
            imageView = imgRecipe,
            imageUri = recipe.imageUri,
            photoBase64 = recipe.photoBase64,
            fallbackResId = fallbackRes
        )

        updateFavoriteButton(btnFavorite, recipe.isSaved)
        renderIngredients(recipe, servingMultiplier, llIngredientsContainer)
        renderStepsTable(recipe, llStepsContainer, tvStepsProgress)
        configureRoleActions(recipe)
    }

    private fun configureRoleActions(recipe: Recipe) {
        val role = UserPreferencesManager.getUserRole(this)
        val currentUid = FirebaseAuthHelper.currentVerifiedUser()?.uid.orEmpty()
        val isOwnedByCurrentUser = (currentUid.isNotBlank() && recipe.authorUid == currentUid) ||
            recipe.id.startsWith("custom_") ||
            recipe.id.startsWith("pdf_") ||
            recipe.id.startsWith("chef_")

        val primaryColor = ContextCompat.getColor(this, R.color.primary_color)
        val dangerColor = ContextCompat.getColor(this, R.color.favorite_red)
        val surfaceColor = ContextCompat.getColor(this, R.color.card_surface)
        val softSage = ContextCompat.getColor(this, R.color.secondary_tint)

        when (role) {
            UserPreferencesManager.ROLE_CHEF -> {
                // Chef Author / Editor Mode: NEVER show AI Chef, Voice TTS, Camera Food Check, or Meal Planner
                btnAskAiChef.visibility = View.GONE
                btnScheduleCook.visibility = View.GONE
                btnDetailRoleAction.visibility = View.GONE

                if (isOwnedByCurrentUser) {
                    llChefActions.visibility = View.GONE
                    cardChefAuthorPanel.visibility = View.VISIBLE
                    bottomActionContainer.visibility = View.GONE

                    val isPublished = recipe.librarySource == FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY
                    val statusLabel = getString(
                        if (isPublished) R.string.chef_status_published else R.string.chef_status_draft
                    )
                    tvChefAuthorStats.text = getString(
                        R.string.chef_author_stats_fmt,
                        statusLabel,
                        recipe.rating
                    )
                    btnChefAuthorPublishToggle.text = getString(
                        if (isPublished) R.string.chef_author_btn_unpublish else R.string.chef_author_btn_publish
                    )
                    btnChefAuthorEdit.setOnClickListener {
                        val editIntent = Intent(this, AddRecipeActivity::class.java).apply {
                            putExtra(AddRecipeActivity.EXTRA_EDIT_RECIPE_ID, recipe.id)
                            putExtra(AddRecipeActivity.EXTRA_INITIAL_TAB, AddRecipeActivity.TAB_MANUAL)
                        }
                        startActivity(editIntent)
                    }
                    btnChefAuthorPublishToggle.setOnClickListener {
                        toggleChefLibraryPublish(recipe)
                    }
                    btnChefAuthorDelete.setOnClickListener {
                        confirmChefDeleteOwnMenu(recipe)
                    }
                } else {
                    // Chef inspecting an external / inspiration dish: allow 1-tap Clone to My Draft
                    llChefActions.visibility = View.VISIBLE
                    cardChefAuthorPanel.visibility = View.GONE
                    bottomActionContainer.visibility = View.VISIBLE
                    btnWatchVideo.visibility = View.VISIBLE
                    btnWatchVideo.text = getString(R.string.chef_author_btn_clone_draft)
                    btnWatchVideo.setIconResource(R.drawable.ic_add)
                    btnWatchVideo.setOnClickListener {
                        cloneInspirationToChefDraft(recipe)
                    }
                }
            }
            UserPreferencesManager.ROLE_ADMIN -> {
                cardChefAuthorPanel.visibility = View.GONE
                llChefActions.visibility = View.VISIBLE
                btnScheduleCook.visibility = View.GONE
                btnAskAiChef.visibility = View.GONE
                bottomActionContainer.visibility = View.VISIBLE
                btnWatchVideo.visibility = View.VISIBLE
                bindWatchVideoCookingGuideClick()

                val isSharedCloudRecipe =
                    recipe.librarySource == FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY ||
                        recipe.librarySource == FirebaseCloudSyncManager.SOURCE_COMMUNITY_LIBRARY
                if (isSharedCloudRecipe) {
                    btnDetailRoleAction.visibility = View.VISIBLE
                    btnDetailRoleAction.text = getString(R.string.btn_admin_remove_library)
                    btnDetailRoleAction.backgroundTintList = ColorStateList.valueOf(surfaceColor)
                    btnDetailRoleAction.setTextColor(dangerColor)
                    btnDetailRoleAction.strokeColor = ColorStateList.valueOf(dangerColor)
                    btnDetailRoleAction.setOnClickListener {
                        confirmAdminRemoveFromLibrary(recipe)
                    }
                } else {
                    btnDetailRoleAction.visibility = View.GONE
                }
            }
            else -> {
                // ROLE_USER: Full Consumer Cooking Mode (AI Chef + Voice TTS + Meal Planner + Community Share)
                cardChefAuthorPanel.visibility = View.GONE
                llChefActions.visibility = View.VISIBLE
                btnScheduleCook.visibility = View.VISIBLE
                bottomActionContainer.visibility = View.VISIBLE
                btnAskAiChef.visibility = View.VISIBLE
                btnWatchVideo.visibility = View.VISIBLE
                bindWatchVideoCookingGuideClick()

                if (isOwnedByCurrentUser) {
                    btnDetailRoleAction.visibility = View.VISIBLE
                    val isAlreadyShared = recipe.librarySource == FirebaseCloudSyncManager.SOURCE_COMMUNITY_LIBRARY
                    btnDetailRoleAction.text = if (isAlreadyShared) {
                        getString(R.string.btn_shared_in_community_remove)
                    } else {
                        getString(R.string.btn_share_to_community)
                    }
                    btnDetailRoleAction.backgroundTintList = ColorStateList.valueOf(
                        if (isAlreadyShared) softSage else surfaceColor
                    )
                    btnDetailRoleAction.setTextColor(primaryColor)
                    btnDetailRoleAction.strokeColor = ColorStateList.valueOf(primaryColor)
                    btnDetailRoleAction.setOnClickListener {
                        toggleUserCommunityShare(recipe)
                    }
                } else {
                    btnDetailRoleAction.visibility = View.GONE
                }
            }
        }
    }

    private fun toggleChefLibraryPublish(recipe: Recipe) {
        if (!FirebaseAuthHelper.isVerifiedSignedIn()) {
            Toast.makeText(this, "Sign in with a verified Chef account to publish menus.", Toast.LENGTH_LONG).show()
            return
        }
        val currentlyPublished = recipe.librarySource == FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY
        btnChefAuthorPublishToggle.isEnabled = false
        lifecycleScope.launch {
            if (currentlyPublished) {
                val res = FirebaseCloudSyncManager.deletePublicRecipe(recipe.id)
                btnChefAuthorPublishToggle.isEnabled = true
                if (res.isSuccess) {
                    val updated = recipe.copy(librarySource = FirebaseCloudSyncManager.SOURCE_LOCAL)
                    currentRecipe = updated
                    RecipeRepository.addOrUpdateRecipe(this@RecipeDetailActivity, updated)
                    configureRoleActions(updated)
                    Toast.makeText(this@RecipeDetailActivity, "Unpublished — moved back to Chef Drafts.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        this@RecipeDetailActivity,
                        res.exceptionOrNull()?.message ?: "Could not unpublish menu.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } else {
                val res = FirebaseCloudSyncManager.publishPublicRecipe(this@RecipeDetailActivity, recipe)
                btnChefAuthorPublishToggle.isEnabled = true
                if (res.isSuccess) {
                    val updated = recipe.copy(
                        librarySource = FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY,
                        authorUid = FirebaseAuthHelper.currentVerifiedUser()?.uid.orEmpty(),
                        authorRole = UserPreferencesManager.ROLE_CHEF
                    )
                    currentRecipe = updated
                    RecipeRepository.addOrUpdateRecipe(this@RecipeDetailActivity, updated)
                    configureRoleActions(updated)
                    Toast.makeText(this@RecipeDetailActivity, "🌍 Published to Official Chef Library!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        this@RecipeDetailActivity,
                        res.exceptionOrNull()?.message ?: "Could not publish menu.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun confirmChefDeleteOwnMenu(recipe: Recipe) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete \"${recipe.title}\"?")
            .setMessage("Remove this menu from your Chef Studio and (if published) from the public Chef Library?")
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch {
                    if (recipe.librarySource == FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY) {
                        FirebaseCloudSyncManager.deletePublicRecipe(recipe.id)
                    }
                    RecipeRepository.deleteRecipe(this@RecipeDetailActivity, recipe.id)
                    Toast.makeText(this@RecipeDetailActivity, "Deleted \"${recipe.title}\".", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun cloneInspirationToChefDraft(recipe: Recipe) {
        val cloned = recipe.copy(
            id = "chef_draft_${System.currentTimeMillis()}",
            chefName = UserPreferencesManager.getChefName(this),
            isSaved = true,
            librarySource = FirebaseCloudSyncManager.SOURCE_LOCAL,
            authorUid = FirebaseAuthHelper.currentVerifiedUser()?.uid.orEmpty(),
            authorRole = UserPreferencesManager.ROLE_CHEF
        )
        RecipeRepository.ensureCategoryRegistered(this, cloned.category)
        RecipeRepository.addOrUpdateRecipe(this, cloned)
        Toast.makeText(this, "📥 Cloned \"${cloned.title}\" to your Chef Drafts!", Toast.LENGTH_SHORT).show()
        val editIntent = Intent(this, AddRecipeActivity::class.java).apply {
            putExtra(AddRecipeActivity.EXTRA_EDIT_RECIPE_ID, cloned.id)
            putExtra(AddRecipeActivity.EXTRA_INITIAL_TAB, AddRecipeActivity.TAB_MANUAL)
        }
        startActivity(editIntent)
    }

    private fun toggleUserCommunityShare(recipe: Recipe) {
        if (!FirebaseAuthHelper.isVerifiedSignedIn()) {
            Toast.makeText(this, "Sign in with a verified account to share to User Share Library.", Toast.LENGTH_LONG).show()
            return
        }
        val currentlyShared = recipe.librarySource == FirebaseCloudSyncManager.SOURCE_COMMUNITY_LIBRARY
        btnDetailRoleAction.isEnabled = false
        lifecycleScope.launch {
            if (currentlyShared) {
                val res = FirebaseCloudSyncManager.deleteCommunityRecipe(recipe.id)
                btnDetailRoleAction.isEnabled = true
                if (res.isSuccess) {
                    val updated = recipe.copy(librarySource = FirebaseCloudSyncManager.SOURCE_LOCAL)
                    currentRecipe = updated
                    RecipeRepository.addOrUpdateRecipe(this@RecipeDetailActivity, updated)
                    configureRoleActions(updated)
                    Toast.makeText(this@RecipeDetailActivity, "Removed from User Share Library.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        this@RecipeDetailActivity,
                        res.exceptionOrNull()?.message ?: "Could not remove from User Share Library.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } else {
                val res = FirebaseCloudSyncManager.publishCommunityRecipe(this@RecipeDetailActivity, recipe)
                btnDetailRoleAction.isEnabled = true
                if (res.isSuccess) {
                    val updated = recipe.copy(
                        librarySource = FirebaseCloudSyncManager.SOURCE_COMMUNITY_LIBRARY,
                        authorUid = FirebaseAuthHelper.currentVerifiedUser()?.uid.orEmpty(),
                        authorRole = UserPreferencesManager.ROLE_USER
                    )
                    currentRecipe = updated
                    RecipeRepository.addOrUpdateRecipe(this@RecipeDetailActivity, updated)
                    configureRoleActions(updated)
                    Toast.makeText(this@RecipeDetailActivity, "🤝 Shared to User Share Library!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        this@RecipeDetailActivity,
                        res.exceptionOrNull()?.message ?: "Could not share recipe.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun confirmAdminRemoveFromLibrary(recipe: Recipe) {
        val libraryLabel = if (recipe.librarySource == FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY) {
            "Chef Library"
        } else {
            "User Share Library"
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Remove from $libraryLabel?")
            .setMessage("Remove \"${recipe.title}\" from the public $libraryLabel for all users?")
            .setPositiveButton("Remove") { _, _ ->
                btnDetailRoleAction.isEnabled = false
                lifecycleScope.launch {
                    val res = if (recipe.librarySource == FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY) {
                        FirebaseCloudSyncManager.deletePublicRecipe(recipe.id)
                    } else {
                        FirebaseCloudSyncManager.deleteCommunityRecipe(recipe.id)
                    }
                    btnDetailRoleAction.isEnabled = true
                    if (res.isSuccess) {
                        val updated = recipe.copy(librarySource = FirebaseCloudSyncManager.SOURCE_LOCAL)
                        currentRecipe = updated
                        RecipeRepository.addOrUpdateRecipe(this@RecipeDetailActivity, updated)
                        configureRoleActions(updated)
                        Toast.makeText(this@RecipeDetailActivity, "Removed from $libraryLabel.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(
                            this@RecipeDetailActivity,
                            res.exceptionOrNull()?.message ?: "Failed to remove recipe.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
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
    private val completedStepIndices = mutableSetOf<Int>()

    private fun renderStepsTable(
        recipe: Recipe,
        container: LinearLayout,
        tvStepsProgress: TextView
    ) {
        container.removeAllViews()
        val steps = recipe.steps.ifEmpty {
            listOf("Prepare all ingredients and cook to taste.")
        }
        val density = resources.displayMetrics.density
        val dp = { v: Int -> (v * density).toInt() }

        val primaryColor = ContextCompat.getColor(this, R.color.primary_color)
        val pillTextColor = ContextCompat.getColor(this, R.color.accent_text_on_tint)
        val textPrimary = ContextCompat.getColor(this, R.color.text_primary)
        val textSecondary = ContextCompat.getColor(this, R.color.text_secondary)
        val dividerColor = ContextCompat.getColor(this, R.color.divider_gray)
        val whiteColor = ContextCompat.getColor(this, R.color.card_surface)
        val altRowColor = ContextCompat.getColor(this, R.color.table_row_alt)
        val completedRowColor = ContextCompat.getColor(this, R.color.table_row_completed)
        val sageTintList = ColorStateList.valueOf(primaryColor)

        fun updateProgressHeader() {
            val done = completedStepIndices.count { it in steps.indices }
            tvStepsProgress.text = if (done == steps.size && steps.isNotEmpty()) {
                getString(R.string.steps_all_done_badge, steps.size)
            } else {
                getString(R.string.steps_progress_badge, done, steps.size)
            }
        }
        updateProgressHeader()

        steps.forEachIndexed { index, rawStep ->
            if (index > 0) {
                val divider = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(1)
                    )
                    setBackgroundColor(dividerColor)
                }
                container.addView(divider)
            }

            val meta = AiTextFormatter.extractStepMetadata(rawStep)
            val baseRowBg = if (index % 2 == 0) whiteColor else altRowColor

            val rowLayout = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, dp(12))
                isClickable = true
                isFocusable = true
            }

            // Column 1: Step Number Circle Badge
            val stepCol = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(54), LinearLayout.LayoutParams.WRAP_CONTENT)
                gravity = Gravity.CENTER
            }
            val badgeTv = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_step_badge_circle)
                setTextColor(Color.WHITE)
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
            }
            stepCol.addView(badgeTv)

            // Vertical hairline 1
            val vDiv1 = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(1), LinearLayout.LayoutParams.MATCH_PARENT)
                setBackgroundColor(dividerColor)
            }

            // Column 2: Instruction Text + Optional Time/Heat Badges
            val instructionCol = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, dp(12), 0)
            }
            val instructionTv = TextView(this).apply {
                text = meta.cleanText
                textSize = 13.5f
                setLineSpacing(dp(3).toFloat(), 1.0f)
            }
            instructionCol.addView(instructionTv)

            if (meta.timeCue != null || meta.heatCue != null) {
                val cueRow = LinearLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = dp(6)
                    }
                    orientation = LinearLayout.HORIZONTAL
                }
                meta.timeCue?.let { time ->
                    val pill = TextView(this).apply {
                        text = "⏱ $time"
                        setTextColor(pillTextColor)
                        textSize = 11f
                        setTypeface(null, Typeface.BOLD)
                        setBackgroundResource(R.drawable.bg_step_time_pill)
                        setPadding(dp(8), dp(2), dp(8), dp(2))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            marginEnd = dp(6)
                        }
                    }
                    cueRow.addView(pill)
                }
                meta.heatCue?.let { heat ->
                    val pill = TextView(this).apply {
                        text = "🔥 $heat"
                        setTextColor(pillTextColor)
                        textSize = 11f
                        setTypeface(null, Typeface.BOLD)
                        setBackgroundResource(R.drawable.bg_step_time_pill)
                        setPadding(dp(8), dp(2), dp(8), dp(2))
                    }
                    cueRow.addView(pill)
                }
                instructionCol.addView(cueRow)
            }

            // Vertical hairline 2
            val vDiv2 = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(1), LinearLayout.LayoutParams.MATCH_PARENT)
                setBackgroundColor(dividerColor)
            }

            // Column 3: Done CheckBox
            val doneCol = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(52), LinearLayout.LayoutParams.WRAP_CONTENT)
                gravity = Gravity.CENTER
            }
            val cbDone = CheckBox(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                buttonTintList = sageTintList
            }
            doneCol.addView(cbDone)

            fun applyRowState(isDone: Boolean) {
                rowLayout.setBackgroundColor(if (isDone) completedRowColor else baseRowBg)
                badgeTv.text = if (isDone) "✓" else "${index + 1}"
                badgeTv.alpha = if (isDone) 0.85f else 1.0f
                instructionTv.setTextColor(if (isDone) textSecondary else textPrimary)
                instructionTv.paintFlags = if (isDone) {
                    instructionTv.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                } else {
                    instructionTv.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                }
            }

            val initiallyDone = index in completedStepIndices
            cbDone.isChecked = initiallyDone
            applyRowState(initiallyDone)

            cbDone.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    completedStepIndices.add(index)
                } else {
                    completedStepIndices.remove(index)
                }
                applyRowState(isChecked)
                updateProgressHeader()
            }

            rowLayout.setOnClickListener {
                cbDone.isChecked = !cbDone.isChecked
            }

            rowLayout.addView(stepCol)
            rowLayout.addView(vDiv1)
            rowLayout.addView(instructionCol)
            rowLayout.addView(vDiv2)
            rowLayout.addView(doneCol)

            container.addView(rowLayout)
        }
    }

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
