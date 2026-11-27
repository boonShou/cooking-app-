package com.example.cookingrecipeui

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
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
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import coil.load
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.io.File
import java.io.FileOutputStream

class SmartAssistantActivity : AppCompatActivity() {

    private lateinit var etIngredientsQuery: EditText
    private lateinit var chipGroupIngredients: ChipGroup
    private lateinit var tvMatchStatus: TextView
    private lateinit var llMatchResults: LinearLayout
    private lateinit var tvSurpriseTitle: TextView
    private lateinit var tvSurpriseTime: TextView
    private lateinit var tvSurpriseCalories: TextView

    private var pendingPhotoUri: Uri? = null
    private var pendingPhotoFile: File? = null
    private var currentSurpriseRecipe: Recipe? = null

    private val takePictureLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val capturedUri = pendingPhotoFile?.let { Uri.fromFile(it) } ?: pendingPhotoUri
            if (success && capturedUri != null) {
                openAddRecipeForAutoScan(capturedUri)
            } else {
                Toast.makeText(this, "Camera capture cancelled", Toast.LENGTH_SHORT).show()
            }
        }

    private val pickGalleryLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                val persistedUri = copyGalleryImageToAppStorage(uri) ?: uri
                openAddRecipeForAutoScan(persistedUri)
            }
        }

    private val pickPdfLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                openAddRecipeForAutoPdf(uri)
            }
        }

    private val requestCameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                launchCameraCapture()
            } else {
                Toast.makeText(this, "Camera permission is required to scan menus", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_smart_assistant)

        val mainView = findViewById<View>(R.id.mainSmartAssistant)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        val btnCaptureMenu = findViewById<MaterialButton>(R.id.btnCaptureMenu)
        val btnPickGallery = findViewById<MaterialButton>(R.id.btnPickGallery)
        val btnPickPdf = findViewById<MaterialButton>(R.id.btnPickPdf)
        val btnFindMatching = findViewById<MaterialButton>(R.id.btnFindMatching)
        val btnShuffleDish = findViewById<MaterialButton>(R.id.btnShuffleDish)
        val btnSurpriseCook = findViewById<MaterialButton>(R.id.btnSurpriseCook)
        val cardSurprisePreview = findViewById<MaterialCardView>(R.id.cardSurprisePreview)

        etIngredientsQuery = findViewById(R.id.etIngredientsQuery)
        chipGroupIngredients = findViewById(R.id.chipGroupIngredients)
        tvMatchStatus = findViewById(R.id.tvMatchStatus)
        llMatchResults = findViewById(R.id.llMatchResults)
        tvSurpriseTitle = findViewById(R.id.tvSurpriseTitle)
        tvSurpriseTime = findViewById(R.id.tvSurpriseTime)
        tvSurpriseCalories = findViewById(R.id.tvSurpriseCalories)

        btnBack.setOnClickListener { finish() }

        btnCaptureMenu.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED
            ) {
                launchCameraCapture()
            } else {
                requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }

        btnPickGallery.setOnClickListener {
            pickGalleryLauncher.launch("image/*")
        }

        btnPickPdf.setOnClickListener {
            pickPdfLauncher.launch("application/pdf")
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

        etIngredientsQuery.setOnEditorActionListener { _, actionId, _ ->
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

    override fun onResume() {
        super.onResume()
        if (currentSurpriseRecipe == null) {
            shuffleSurpriseDish()
        }
        updateMatcherResults()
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

    private fun copyGalleryImageToAppStorage(sourceUri: Uri): Uri? {
        return try {
            val photoDir = File(filesDir, "menu_photos").apply { if (!exists()) mkdirs() }
            val destFile = File(photoDir, "gallery_${System.currentTimeMillis()}.jpg")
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

    private fun updateMatcherResults() {
        val typedTokens = etIngredientsQuery.text.toString()
            .split(",", " ")
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }

        val chipTokens = mutableListOf<String>()
        for (i in 0 until chipGroupIngredients.childCount) {
            val chip = chipGroupIngredients.getChildAt(i) as? Chip ?: continue
            if (chip.isChecked) {
                chipTokens.add(chip.text.toString().trim().lowercase())
            }
        }

        val keywords = (typedTokens + chipTokens).distinct()
        llMatchResults.removeAllViews()

        if (keywords.isEmpty()) {
            tvMatchStatus.text = getString(R.string.assistant_matcher_empty)
            return
        }

        val allRecipes = RecipeRepository.getAllRecipes(this)
        val matched = allRecipes.mapNotNull { recipe ->
            val searchable = buildString {
                append(recipe.title)
                append(' ')
                append(recipe.category)
                append(' ')
                append(recipe.ingredients.joinToString(" "))
            }.lowercase()

            val matchScore = keywords.count { keyword -> searchable.contains(keyword) }
            if (matchScore > 0) recipe to matchScore else null
        }.sortedByDescending { it.second }.map { it.first }

        if (matched.isEmpty()) {
            tvMatchStatus.text = getString(R.string.assistant_matcher_no_results)
            return
        }

        tvMatchStatus.text = resources.getQuantityString(
            R.plurals.assistant_match_count,
            matched.size,
            matched.size
        )

        matched.forEach { recipe ->
            llMatchResults.addView(buildMatchCard(recipe))
        }
    }

    private fun buildMatchCard(recipe: Recipe): MaterialCardView {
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
            setOnClickListener { openRecipeDetail(recipe.id) }
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        val thumbCard = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52)).apply {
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
            val fallbackRes = RecipeRepository.getFallbackDrawable(recipe.category)
            if (!recipe.imageUri.isNullOrEmpty()) {
                load(recipe.imageUri.toUri()) {
                    crossfade(true)
                    placeholder(fallbackRes)
                    error(fallbackRes)
                }
            } else {
                setImageResource(recipe.drawableResId ?: fallbackRes)
            }
        }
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

        val metaTv = TextView(this).apply {
            text = getString(R.string.recipe_meta_format, recipe.prepTime, recipe.rating, recipe.category, recipe.country)
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 12f
            setPadding(0, dp(3), 0, 0)
        }

        textCol.addView(titleTv)
        textCol.addView(metaTv)

        val arrowTv = TextView(this).apply {
            text = "➔"
            setTextColor(ContextCompat.getColor(context, R.color.primary_color))
            textSize = 16f
            setPadding(dp(8), 0, dp(4), 0)
        }

        row.addView(thumbCard)
        row.addView(textCol)
        row.addView(arrowTv)
        card.addView(row)
        return card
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
