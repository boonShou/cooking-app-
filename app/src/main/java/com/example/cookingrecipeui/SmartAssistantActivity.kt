package com.example.cookingrecipeui

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import coil.load
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

class SmartAssistantActivity : AppCompatActivity() {

    private companion object {
        const val STATE_PENDING_MENU_PHOTO_PATH = "state_pending_menu_photo_path"
        const val STATE_PENDING_INGREDIENT_PHOTO_PATH = "state_pending_ingredient_photo_path"
    }

    private enum class PendingCameraAction {
        MENU_SCAN,
        INGREDIENT_SCAN
    }

    private lateinit var etFridgeIngredients: EditText
    private lateinit var chipGroupIngredients: ChipGroup
    private lateinit var llDetectedIngredientsBanner: LinearLayout
    private lateinit var ivScannedIngredientsPreview: ImageView
    private lateinit var tvDetectedIngredientCount: TextView
    private lateinit var progressIngredientScan: ProgressBar
    private lateinit var btnClearScannedIngredients: MaterialButton
    private lateinit var chipGroupDetectedIngredients: ChipGroup
    private lateinit var tvMatchStatus: TextView
    private lateinit var llMatchResults: LinearLayout
    private lateinit var tvSurpriseTitle: TextView
    private lateinit var tvSurpriseTime: TextView
    private lateinit var tvSurpriseCalories: TextView

    private var pendingPhotoUri: Uri? = null
    private var pendingPhotoFile: File? = null
    private var pendingIngredientPhotoUri: Uri? = null
    private var pendingIngredientPhotoFile: File? = null
    private var pendingCameraAction: PendingCameraAction? = null

    private var scannedIngredients: MutableList<String> = mutableListOf()
    private var lastScanUsedOnlineAi: Boolean = false
    private var currentSurpriseRecipe: Recipe? = null
    private var ingredientScanJob: Job? = null
    private var onlineMatchJob: Job? = null

    // Card 1: Printed Menu / Cookbook Scanner -> AddRecipeActivity
    private val takePictureLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val capturedUri = pendingPhotoFile?.takeIf { it.exists() }?.let { Uri.fromFile(it) }
                ?: pendingPhotoUri
            if (success && capturedUri != null) {
                openAddRecipeForAutoScan(capturedUri)
            } else {
                Toast.makeText(this, "Camera capture cancelled", Toast.LENGTH_SHORT).show()
            }
        }

    private val pickGalleryLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                val persistedUri = copyGalleryImageToAppStorage(uri, "gallery") ?: uri
                openAddRecipeForAutoScan(persistedUri)
            }
        }

    private val pickPdfLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                openAddRecipeForAutoPdf(uri)
            }
        }

    // Card 2: Real-Time Ingredient Photo Scanner -> Multimodal AI + Global Menu Search
    private val takeIngredientPictureLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val capturedUri = pendingIngredientPhotoFile?.takeIf { it.exists() }?.let { Uri.fromFile(it) }
                ?: pendingIngredientPhotoUri
            if (success && capturedUri != null) {
                analyzeIngredientsPhoto(capturedUri)
            } else {
                Toast.makeText(this, "Camera capture cancelled", Toast.LENGTH_SHORT).show()
            }
        }

    private val pickIngredientGalleryLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                val persistedUri = copyGalleryImageToAppStorage(uri, "ingredient_gallery") ?: uri
                analyzeIngredientsPhoto(persistedUri)
            }
        }

    private val requestCameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            val action = pendingCameraAction
            pendingCameraAction = null
            if (isGranted) {
                when (action) {
                    PendingCameraAction.INGREDIENT_SCAN -> launchIngredientCameraCapture()
                    else -> launchCameraCapture()
                }
            } else {
                Toast.makeText(this, "Camera permission is required to scan photos", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        UserPreferencesManager.applySavedThemeAndLanguage(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_smart_assistant)

        savedInstanceState?.getString(STATE_PENDING_MENU_PHOTO_PATH)?.let { path ->
            pendingPhotoFile = File(path)
        }
        savedInstanceState?.getString(STATE_PENDING_INGREDIENT_PHOTO_PATH)?.let { path ->
            pendingIngredientPhotoFile = File(path)
        }

        val mainView = findViewById<View>(R.id.mainSmartAssistant)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnAssistantLanguage))
        val btnCaptureMenu = findViewById<MaterialButton>(R.id.btnCaptureMenu)
        val btnPickGallery = findViewById<MaterialButton>(R.id.btnPickGallery)
        val btnPickPdf = findViewById<MaterialButton>(R.id.btnPickPdf)
        val btnSnapIngredients = findViewById<MaterialButton>(R.id.btnSnapIngredients)
        val btnUploadIngredientsPhoto = findViewById<MaterialButton>(R.id.btnUploadIngredientsPhoto)
        val btnFindMatching = findViewById<MaterialButton>(R.id.btnFindMatching)
        val btnShuffleDish = findViewById<MaterialButton>(R.id.btnShuffleDish)
        val btnSurpriseCook = findViewById<MaterialButton>(R.id.btnSurpriseCook)
        val cardSurprisePreview = findViewById<MaterialCardView>(R.id.cardSurprisePreview)

        llDetectedIngredientsBanner = findViewById(R.id.llDetectedIngredientsBanner)
        ivScannedIngredientsPreview = findViewById(R.id.ivScannedIngredientsPreview)
        tvDetectedIngredientCount = findViewById(R.id.tvDetectedIngredientCount)
        progressIngredientScan = findViewById(R.id.progressIngredientScan)
        btnClearScannedIngredients = findViewById(R.id.btnClearScannedIngredients)
        chipGroupDetectedIngredients = findViewById(R.id.chipGroupDetectedIngredients)

        etFridgeIngredients = findViewById(R.id.etFridgeIngredients)
        chipGroupIngredients = findViewById(R.id.chipGroupIngredients)
        tvMatchStatus = findViewById(R.id.tvMatchStatus)
        llMatchResults = findViewById(R.id.llMatchResults)
        tvSurpriseTitle = findViewById(R.id.tvSurpriseTitle)
        tvSurpriseTime = findViewById(R.id.tvSurpriseTime)
        tvSurpriseCalories = findViewById(R.id.tvSurpriseCalories)

        btnBack.setOnClickListener { finish() }

        btnCaptureMenu.setOnClickListener {
            requestCameraOrRun(PendingCameraAction.MENU_SCAN)
        }

        btnPickGallery.setOnClickListener {
            pickGalleryLauncher.launch("image/*")
        }

        btnPickPdf.setOnClickListener {
            pickPdfLauncher.launch("application/pdf")
        }

        btnSnapIngredients.setOnClickListener {
            requestCameraOrRun(PendingCameraAction.INGREDIENT_SCAN)
        }

        btnUploadIngredientsPhoto.setOnClickListener {
            pickIngredientGalleryLauncher.launch("image/*")
        }

        btnClearScannedIngredients.setOnClickListener {
            clearScannedIngredientsBanner()
        }

        for (i in 0 until chipGroupIngredients.childCount) {
            val chip = chipGroupIngredients.getChildAt(i) as? Chip ?: continue
            chip.setOnCheckedChangeListener { _, _ ->
                updateMatcherResults()
            }
        }

        btnFindMatching.setOnClickListener {
            updateMatcherResults()
        }

        etFridgeIngredients.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                updateMatcherResults()
                true
            } else {
                false
            }
        }

        btnShuffleDish.setOnClickListener {
            shuffleSurpriseDish()
        }

        val openSurpriseDetail = View.OnClickListener {
            val target = currentSurpriseRecipe
            if (target != null) {
                openRecipeDetail(target.id)
            } else {
                Toast.makeText(this, "No recipes available yet", Toast.LENGTH_SHORT).show()
            }
        }
        btnSurpriseCook.setOnClickListener(openSurpriseDetail)
        cardSurprisePreview.setOnClickListener(openSurpriseDetail)

        shuffleSurpriseDish()
        updateMatcherResults()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingPhotoFile?.absolutePath?.let { outState.putString(STATE_PENDING_MENU_PHOTO_PATH, it) }
        pendingIngredientPhotoFile?.absolutePath?.let {
            outState.putString(STATE_PENDING_INGREDIENT_PHOTO_PATH, it)
        }
    }

    override fun onResume() {
        super.onResume()
        if (currentSurpriseRecipe == null) {
            shuffleSurpriseDish()
        }
        if (ingredientScanJob?.isActive != true) {
            updateMatcherResults()
        }
    }

    private fun requestCameraOrRun(action: PendingCameraAction) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            when (action) {
                PendingCameraAction.INGREDIENT_SCAN -> launchIngredientCameraCapture()
                PendingCameraAction.MENU_SCAN -> launchCameraCapture()
            }
        } else {
            pendingCameraAction = action
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchCameraCapture() {
        val photoDir = File(filesDir, "menu_photos").apply { if (!exists()) mkdirs() }
        val photoFile = File(photoDir, "menu_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            this,
            "${applicationContext.packageName}.fileprovider",
            photoFile
        )
        pendingPhotoFile = photoFile
        pendingPhotoUri = uri
        takePictureLauncher.launch(uri)
    }

    private fun launchIngredientCameraCapture() {
        val photoDir = File(filesDir, "menu_photos").apply { if (!exists()) mkdirs() }
        val photoFile = File(photoDir, "ingredient_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            this,
            "${applicationContext.packageName}.fileprovider",
            photoFile
        )
        pendingIngredientPhotoFile = photoFile
        pendingIngredientPhotoUri = uri
        takeIngredientPictureLauncher.launch(uri)
    }

    private fun copyGalleryImageToAppStorage(sourceUri: Uri, prefix: String): Uri? {
        return try {
            val photoDir = File(filesDir, "menu_photos").apply { if (!exists()) mkdirs() }
            val destFile = File(photoDir, "${prefix}_${System.currentTimeMillis()}.jpg")
            contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
            Uri.fromFile(destFile)
        } catch (_: Exception) {
            null
        }
    }

    private fun openAddRecipeForAutoScan(imageUri: Uri) {
        val intent = Intent(this, AddRecipeActivity::class.java).apply {
            putExtra(AddRecipeActivity.EXTRA_AUTO_SCAN_URI, imageUri.toString())
            clipData = ClipData.newRawUri("scan_image", imageUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(intent)
    }

    private fun openAddRecipeForAutoPdf(pdfUri: Uri) {
        val intent = Intent(this, AddRecipeActivity::class.java).apply {
            putExtra(AddRecipeActivity.EXTRA_AUTO_SCAN_PDF_URI, pdfUri.toString())
            clipData = ClipData.newRawUri("cookbook_pdf", pdfUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(intent)
    }

    /**
     * Runs multimodal ingredient identification (Gemini Vision API when online with key,
     * with automatic offline fallback to ML Kit Image Labeling + OCR), renders the detected
     * ingredient count + removable chips, fills [etFridgeIngredients], and immediately searches
     * the Global Menu via [ExploreApiRepository.searchGlobalMenuByIngredients].
     */
    private fun analyzeIngredientsPhoto(imageUri: Uri) {
        ingredientScanJob?.cancel()
        onlineMatchJob?.cancel()

        llDetectedIngredientsBanner.visibility = View.VISIBLE
        progressIngredientScan.visibility = View.VISIBLE
        btnClearScannedIngredients.visibility = View.GONE
        chipGroupDetectedIngredients.removeAllViews()
        tvDetectedIngredientCount.text = getString(R.string.assistant_scanning_ingredients)
        tvMatchStatus.text = getString(R.string.assistant_scanning_ingredients)
        llMatchResults.removeAllViews()

        ivScannedIngredientsPreview.load(imageUri) {
            crossfade(true)
            placeholder(R.drawable.img_food_placeholder)
            error(R.drawable.img_food_placeholder)
        }

        ingredientScanJob = lifecycleScope.launch {
            val (detected, usedOnlineVisionAi) = ExploreApiRepository.detectIngredientsFromImage(
                context = applicationContext,
                imageUri = imageUri
            )
            progressIngredientScan.visibility = View.GONE
            btnClearScannedIngredients.visibility = View.VISIBLE

            scannedIngredients = detected.toMutableList()
            lastScanUsedOnlineAi = usedOnlineVisionAi

            if (scannedIngredients.isEmpty()) {
                tvDetectedIngredientCount.text = getString(R.string.assistant_detected_zero_ingredients)
                tvMatchStatus.text = getString(R.string.assistant_detected_zero_hint)
                return@launch
            }

            etFridgeIngredients.setText(scannedIngredients.joinToString(", "))
            renderDetectedIngredientChips()
            updateMatcherResults()
        }
    }

    private fun renderDetectedIngredientChips() {
        chipGroupDetectedIngredients.removeAllViews()
        val count = scannedIngredients.size
        if (count == 0) {
            tvDetectedIngredientCount.text = getString(R.string.assistant_detected_zero_ingredients)
            return
        }

        tvDetectedIngredientCount.text = if (lastScanUsedOnlineAi) {
            resources.getQuantityString(R.plurals.assistant_detected_online_count, count, count)
        } else {
            resources.getQuantityString(R.plurals.assistant_detected_offline_count, count, count)
        }

        val chipBg = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.card_surface))
        val chipStroke = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.primary_color))
        val textColor = ContextCompat.getColor(this, R.color.text_primary)
        val closeTint = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.primary_color))

        scannedIngredients.toList().forEach { ingredient ->
            val chip = Chip(this).apply {
                text = ingredient
                isCloseIconVisible = true
                closeIconTint = closeTint
                chipBackgroundColor = chipBg
                chipStrokeColor = chipStroke
                chipStrokeWidth = resources.displayMetrics.density
                setTextColor(textColor)
                textSize = 12f
                setEnsureMinTouchTargetSize(false)
                setOnCloseIconClickListener {
                    scannedIngredients.remove(ingredient)
                    etFridgeIngredients.setText(scannedIngredients.joinToString(", "))
                    if (scannedIngredients.isEmpty()) {
                        clearScannedIngredientsBanner()
                    } else {
                        renderDetectedIngredientChips()
                        updateMatcherResults()
                    }
                }
            }
            chipGroupDetectedIngredients.addView(chip)
        }
    }

    private fun clearScannedIngredientsBanner() {
        ingredientScanJob?.cancel()
        scannedIngredients.clear()
        chipGroupDetectedIngredients.removeAllViews()
        llDetectedIngredientsBanner.visibility = View.GONE
        etFridgeIngredients.setText("")
        updateMatcherResults()
    }

    private fun updateMatcherResults() {
        onlineMatchJob?.cancel()

        val typedTokens = etFridgeIngredients.text.toString()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val chipTokens = mutableListOf<String>()
        for (i in 0 until chipGroupIngredients.childCount) {
            val chip = chipGroupIngredients.getChildAt(i) as? Chip ?: continue
            if (chip.isChecked) {
                chipTokens.add(chip.text.toString().trim())
            }
        }

        val keywords = ExploreApiRepository.cleanAndDeduplicateIngredients(typedTokens + chipTokens)
        llMatchResults.removeAllViews()

        if (keywords.isEmpty()) {
            tvMatchStatus.text = getString(R.string.assistant_matcher_empty)
            return
        }

        // 1. Instant local cookbook preview while parallel Global Menu queries run
        val localRecipes = RecipeRepository.getAllRecipes(this)
        val localRanked = ExploreApiRepository.rankIngredientMatches(
            ingredients = keywords,
            localRecipes = localRecipes,
            onlineRecipesByIngredient = emptyMap()
        )
        localRanked.forEach { match ->
            llMatchResults.addView(buildMatchCard(match))
        }

        val isOnline = ExploreApiRepository.isNetworkAvailable(applicationContext)
        if (isOnline) {
            tvMatchStatus.text = getString(
                R.string.assistant_searching_global_menu,
                keywords.size
            )
        } else if (localRanked.isNotEmpty()) {
            tvMatchStatus.text = resources.getQuantityString(
                R.plurals.assistant_match_count,
                localRanked.size,
                localRanked.size
            )
        } else {
            tvMatchStatus.text = getString(R.string.assistant_matcher_no_results)
        }

        if (!isOnline) return

        // 2. Parallel Global Menu multi-ingredient search & merged ranking
        onlineMatchJob = lifecycleScope.launch {
            val mergedRanked = ExploreApiRepository.searchGlobalMenuByIngredients(
                context = applicationContext,
                ingredients = keywords
            )

            llMatchResults.removeAllViews()
            if (mergedRanked.isEmpty()) {
                tvMatchStatus.text = getString(R.string.assistant_matcher_no_results)
                return@launch
            }

            val localCount = mergedRanked.count { !it.isFromGlobalOnline }
            val onlineCount = mergedRanked.count { it.isFromGlobalOnline }
            tvMatchStatus.text = when {
                localCount > 0 && onlineCount > 0 ->
                    getString(R.string.assistant_match_combined_count, localCount, onlineCount)
                onlineCount > 0 ->
                    getString(R.string.assistant_match_online_only_count, onlineCount)
                else ->
                    resources.getQuantityString(R.plurals.assistant_match_count, localCount, localCount)
            }

            mergedRanked.forEach { match ->
                llMatchResults.addView(buildMatchCard(match))
            }
        }
    }

    private fun buildMatchCard(match: ExploreApiRepository.IngredientMatchResult): MaterialCardView {
        val recipe = match.recipe
        val density = resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }

        val card = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
            radius = dp(12).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(ContextCompat.getColor(context, R.color.background_light))
            strokeColor = ContextCompat.getColor(context, R.color.divider_gray)
            strokeWidth = dp(1)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                openMatchedRecipe(recipe, match.isFromGlobalOnline)
            }
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        // Top info row: thumbnail + title + match badge + matched ingredient names
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val thumbCard = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(58)).apply {
                marginEnd = dp(12)
            }
            radius = dp(10).toFloat()
            cardElevation = 0f
            strokeWidth = 0
            setCardBackgroundColor(ContextCompat.getColor(context, R.color.secondary_tint))
        }

        val thumb = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = recipe.title
        }
        val fallbackRes = recipe.drawableResId ?: RecipeRepository.getFallbackDrawable(recipe.category)
        ProfilePhotoCodec.bindRecipePhoto(
            imageView = thumb,
            imageUri = recipe.imageUri,
            photoBase64 = recipe.photoBase64,
            fallbackResId = fallbackRes
        )
        thumbCard.addView(thumb)

        val textCol = LinearLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            orientation = LinearLayout.VERTICAL
        }

        val titleTv = TextView(this).apply {
            text = recipe.title
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }

        val badgeTv = TextView(this).apply {
            text = if (match.isFromGlobalOnline) {
                getString(
                    R.string.assistant_match_global_badge,
                    match.matchedIngredients.size,
                    match.totalDetected
                )
            } else {
                getString(
                    R.string.assistant_match_local_badge,
                    match.matchedIngredients.size,
                    match.totalDetected
                )
            }
            setTextColor(
                ContextCompat.getColor(
                    context,
                    if (match.isFromGlobalOnline) R.color.primary_color else R.color.accent_text_on_tint
                )
            )
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(3), 0, 0)
        }

        val matchedListTv = TextView(this).apply {
            text = getString(
                R.string.assistant_matched_ingredients_line,
                match.matchedIngredients.joinToString(", ")
            )
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 11.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2), 0, 0)
        }

        textCol.addView(titleTv)
        textCol.addView(badgeTv)
        textCol.addView(matchedListTv)

        topRow.addView(thumbCard)
        topRow.addView(textCol)
        container.addView(topRow)

        // Bottom action row: "+ Save" & "Let's Cook ➔"
        val actionsRow = LinearLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val alreadySaved = recipe.isSaved ||
            RecipeRepository.getRecipeById(this, recipe.id)?.isSaved == true

        val btnSave = MaterialButton(
            this,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                marginEnd = dp(6)
            }
            text = getString(
                if (alreadySaved) R.string.assistant_btn_saved_recipe else R.string.assistant_btn_save_recipe
            )
            isAllCaps = false
            textSize = 12f
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(8), 0, dp(8), 0)
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(19)
            backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(
                    context,
                    if (alreadySaved) R.color.secondary_tint else R.color.card_surface
                )
            )
            setTextColor(ContextCompat.getColor(context, R.color.primary_color))
            strokeColor = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.primary_color))
            strokeWidth = dp(1)
            stateListAnimator = null
            setOnClickListener {
                saveMatchedRecipe(recipe, match.isFromGlobalOnline, this)
            }
        }

        val btnCook = MaterialButton(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                marginStart = dp(6)
            }
            text = getString(R.string.assistant_btn_lets_cook)
            isAllCaps = false
            textSize = 12f
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(8), 0, dp(8), 0)
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(19)
            backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(context, R.color.primary_color)
            )
            setTextColor(ContextCompat.getColor(context, R.color.white))
            elevation = 0f
            stateListAnimator = null
            setOnClickListener {
                openMatchedRecipe(recipe, match.isFromGlobalOnline)
            }
        }

        actionsRow.addView(btnSave)
        actionsRow.addView(btnCook)
        container.addView(actionsRow)
        card.addView(container)
        return card
    }

    private fun saveMatchedRecipe(
        recipe: Recipe,
        isFromGlobalOnline: Boolean,
        button: MaterialButton
    ) {
        button.isEnabled = false
        if (isFromGlobalOnline) {
            Toast.makeText(this, getString(R.string.assistant_saving_recipe), Toast.LENGTH_SHORT).show()
        }
        lifecycleScope.launch {
            val existing = RecipeRepository.getRecipeById(this@SmartAssistantActivity, recipe.id)
            val hydrated = if (isFromGlobalOnline && (existing == null || existing.ingredients.size < 2)) {
                ExploreApiRepository.fetchFullMealDetails(
                    context = applicationContext,
                    recipe = recipe
                )
            } else {
                existing ?: recipe
            }
            val savedRecipe = hydrated.copy(isSaved = true)
            RecipeRepository.addOrUpdateRecipe(this@SmartAssistantActivity, savedRecipe)

            button.isEnabled = true
            button.text = getString(R.string.assistant_btn_saved_recipe)
            button.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this@SmartAssistantActivity, R.color.secondary_tint)
            )
            Toast.makeText(
                this@SmartAssistantActivity,
                getString(R.string.assistant_saved_to_cookbook, savedRecipe.title),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun openMatchedRecipe(recipe: Recipe, isFromGlobalOnline: Boolean) {
        if (!isFromGlobalOnline) {
            openRecipeDetail(recipe.id)
            return
        }
        Toast.makeText(this, getString(R.string.assistant_loading_recipe_details), Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val existing = RecipeRepository.getRecipeById(this@SmartAssistantActivity, recipe.id)
            val hydrated = if (existing != null && existing.ingredients.size >= 2) {
                existing
            } else {
                val full = ExploreApiRepository.fetchFullMealDetails(
                    context = applicationContext,
                    recipe = recipe
                ).copy(isSaved = existing?.isSaved ?: recipe.isSaved)
                RecipeRepository.addOrUpdateRecipe(this@SmartAssistantActivity, full)
                full
            }
            openRecipeDetail(hydrated.id)
        }
    }

    private fun shuffleSurpriseDish() {
        val allRecipes = RecipeRepository.getAllRecipes(this)
        if (allRecipes.isEmpty()) {
            currentSurpriseRecipe = null
            tvSurpriseTitle.text = getString(R.string.empty_home_recipes)
            tvSurpriseTime.text = ""
            tvSurpriseCalories.text = ""
            return
        }

        val pool = if (allRecipes.size > 1 && currentSurpriseRecipe != null) {
            allRecipes.filter { it.id != currentSurpriseRecipe?.id }
        } else {
            allRecipes
        }
        val pick = pool.random()
        currentSurpriseRecipe = pick
        tvSurpriseTitle.text = pick.title
        tvSurpriseTime.text = getString(R.string.assistant_time_format, pick.prepTime)
        tvSurpriseCalories.text = getString(R.string.assistant_calories_format, pick.calories)
    }

    private fun openRecipeDetail(recipeId: String) {
        val intent = Intent(this, RecipeDetailActivity::class.java).apply {
            putExtra("RECIPE_ID", recipeId)
        }
        startActivity(intent)
    }
}
