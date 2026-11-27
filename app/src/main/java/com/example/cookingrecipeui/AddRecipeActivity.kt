package com.example.cookingrecipeui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.android.gms.tasks.Tasks
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabel
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

class AddRecipeActivity : AppCompatActivity() {

    private lateinit var ivFoodPreview: ImageView
    private lateinit var etTitle: EditText
    private lateinit var actvCategory: AutoCompleteTextView
    private lateinit var actvCountry: AutoCompleteTextView
    private lateinit var etPrepTime: EditText
    private lateinit var etCalories: EditText
    private lateinit var etDescription: EditText
    private lateinit var etIngredients: EditText
    private lateinit var etSteps: EditText

    private var savedPhotoUri: Uri? = null
    private var editingRecipeId: String? = null
    private var editingDrawableResId: Int? = null
    private var pendingPhotoUri: Uri? = null
    private var pendingPhotoFile: File? = null
    private var lastAiSuggestedCategory: String? = null
    private var lastScannedPhotoLabels: List<Pair<String, Float>> = emptyList()

    private data class ExtractedFoodPhoto(
        val uri: Uri,
        val labels: List<Pair<String, Float>>
    )

    private val categories = listOf(
        "Western", "Dessert", "Pizza", "Burger", "Coffee", "Asian", "Healthy", "Breakfast"
    )

    private val countries = listOf(
        "🇮🇹 Italy",
        "🇯🇵 Japan",
        "🇲🇽 Mexico",
        "🇨🇳 China",
        "🇲🇾 Malaysia",
        "🇹🇭 Thailand",
        "🇰🇷 Korea",
        "🇫🇷 France",
        "🇮🇳 India",
        "🇬🇷 Greece",
        "🇺🇸 USA",
        "🇳🇴 Norway",
        "🇬🇧 United Kingdom",
        "🇪🇸 Spain",
        "🇻🇳 Vietnam",
        "🌍 International"
    )

    private val genericLabels = setOf(
        "food", "dish", "cuisine", "ingredient", "meal", "recipe",
        "tableware", "plate", "bowl", "serveware", "kitchenware",
        "natural foods", "produce", "plant", "fast food", "finger food",
        "comfort food", "superfood", "whole food", "snack"
    )

    private val foodPhotoKeywords = setOf(
        "food", "dish", "cuisine", "meal", "ingredient", "recipe", "produce",
        "natural foods", "fast food", "comfort food", "finger food", "snack",
        "baked goods", "dessert", "cake", "pastry", "bread", "cookie", "pie",
        "fruit", "vegetable", "meat", "seafood", "fish", "chicken", "pork",
        "beef", "egg", "rice", "noodle", "pasta", "pizza", "burger", "sandwich",
        "soup", "stew", "curry", "salad", "sauce", "spice", "herb", "drink",
        "beverage", "coffee", "tea", "juice", "smoothie", "bowl", "plate",
        "platter", "tableware", "serveware", "kitchenware", "cookware",
        "cutlery", "chopsticks", "spoon", "fork", "cup", "mug", "glass",
        "dairy", "cheese", "nut", "berry", "chocolate", "whole food", "superfood"
    )

    private val coreDishKeywords = setOf(
        "food", "dish", "cuisine", "meal", "ingredient", "recipe",
        "fast food", "comfort food", "finger food", "snack", "baked goods",
        "dessert", "cake", "pastry", "bread", "cookie", "pie",
        "meat", "seafood", "fish", "chicken", "pork", "beef", "egg",
        "rice", "noodle", "pasta", "pizza", "burger", "sandwich",
        "soup", "stew", "curry", "salad", "sauce", "spice", "herb",
        "drink", "beverage", "coffee", "tea", "juice", "smoothie",
        "bowl", "plate", "platter", "fruit", "vegetable", "produce", "natural foods"
    )

    private val documentTextKeywords = setOf(
        "document", "paper", "text", "font", "book", "publication",
        "handwriting", "screenshot", "poster", "map", "newspaper"
    )

    private val humanOrOutdoorStoryKeywords = setOf(
        "person", "people", "face", "smile", "portrait", "selfie", "crowd",
        "man", "woman", "child", "clothing", "shirt", "hat", "jeans", "footwear",
        "street", "road", "alley", "sidewalk", "building", "architecture",
        "house", "temple", "shrine", "tower", "bridge", "city", "urban", "skyline",
        "sky", "cloud", "river", "canal", "lake", "ocean", "boat", "ship",
        "vehicle", "car", "bus", "train", "bicycle", "motorcycle", "wheel",
        "signage", "billboard", "traffic", "monument", "statue"
    )

    private val storySceneKeywords = documentTextKeywords + humanOrOutdoorStoryKeywords + setOf(
        "tree", "forest", "water", "market", "bazaar", "shop", "store",
        "animal", "bird", "dog", "cat"
    )

    companion object {
        const val EXTRA_AUTO_SCAN_URI = "AUTO_SCAN_URI"
        const val EXTRA_AUTO_SCAN_PDF_URI = "AUTO_SCAN_PDF_URI"
    }

    // 1. Camera Launcher
    private val takePictureLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            if (success && (pendingPhotoFile != null || pendingPhotoUri != null)) {
                val localUri = pendingPhotoFile?.let { Uri.fromFile(it) } ?: pendingPhotoUri!!
                savedPhotoUri = localUri
                editingDrawableResId = null
                displayPreviewAndScan(localUri)
            } else {
                Toast.makeText(this, "Camera capture cancelled", Toast.LENGTH_SHORT).show()
            }
        }

    // 2. Manual Gallery Upload Launcher
    private val uploadPhotoLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                val localUri = copyGalleryImageToAppStorage(uri) ?: uri
                savedPhotoUri = localUri
                editingDrawableResId = null
                displayPreviewAndScan(localUri)
            }
        }

    // 3. Runtime Camera Permission Launcher
    private val requestCameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                launchCamera()
            } else {
                Toast.makeText(this, "Camera permission is required to scan menus", Toast.LENGTH_SHORT).show()
            }
        }

    // 4. PDF Food Book Upload Launcher
    private val uploadPdfLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                processPdfFoodBookAsync(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_add_recipe)

        val mainView = findViewById<View>(R.id.mainAddRecipe)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        // Bind views
        ivFoodPreview = findViewById(R.id.ivFoodPreview)
        etTitle = findViewById(R.id.etRecipeTitle)
        actvCategory = findViewById(R.id.actvCategory)
        actvCountry = findViewById(R.id.actvCountry)
        etPrepTime = findViewById(R.id.etPrepTime)
        etCalories = findViewById(R.id.etCalories)
        etDescription = findViewById(R.id.etDescription)
        etIngredients = findViewById(R.id.etIngredients)
        etSteps = findViewById(R.id.etSteps)

        val btnBack = findViewById<ImageView>(R.id.btnBack)
        val btnScanCamera = findViewById<MaterialButton>(R.id.btnScanCamera)
        val btnUploadPhoto = findViewById<MaterialButton>(R.id.btnUploadPhoto)
        val btnUploadPdf = findViewById<MaterialButton>(R.id.btnUploadPdf)
        val btnSaveRecipe = findViewById<MaterialButton>(R.id.btnSaveRecipe)

        // Setup Category Dropdown
        val adapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, categories)
        actvCategory.setAdapter(adapter)
        actvCategory.setText(categories.first(), false)
        actvCategory.setOnClickListener { actvCategory.showDropDown() }

        // Setup Country Dropdown
        val countryAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, countries)
        actvCountry.setAdapter(countryAdapter)
        actvCountry.setText(getString(R.string.country_international), false)
        actvCountry.setOnClickListener { actvCountry.showDropDown() }

        btnBack.setOnClickListener { finish() }

        btnScanCamera.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED
            ) {
                launchCamera()
            } else {
                requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }

        btnUploadPhoto.setOnClickListener {
            uploadPhotoLauncher.launch("image/*")
        }

        btnUploadPdf.setOnClickListener {
            uploadPdfLauncher.launch("application/pdf")
        }

        btnSaveRecipe.setOnClickListener {
            saveManualOrScannedRecipe()
        }

        // Auto-load and run offline ML Kit scan if launched from SmartAssistantActivity
        intent.getStringExtra(EXTRA_AUTO_SCAN_URI)?.let { uriString ->
            val autoUri = uriString.toUri()
            savedPhotoUri = autoUri
            displayPreviewAndScan(autoUri)
        }

        // Auto-load and run offline PDF analysis if launched with a PDF extra
        intent.getStringExtra(EXTRA_AUTO_SCAN_PDF_URI)?.let { uriString ->
            processPdfFoodBookAsync(uriString.toUri())
        }
    }

    private fun isUiAlive(): Boolean = !isFinishing && !isDestroyed

    private fun dismissDialogSafely(dialog: AlertDialog) {
        if (isUiAlive() && dialog.isShowing) {
            dialog.dismiss()
        }
    }

    private fun processPdfFoodBookAsync(pdfUri: Uri) {
        savedPhotoUri = null
        editingRecipeId = null
        editingDrawableResId = null
        val isCancelled = AtomicBoolean(false)

        val progressLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        val tvProgressStatus = TextView(this).apply {
            text = getString(R.string.toast_pdf_analyzing)
            setTextColor(ContextCompat.getColor(this@AddRecipeActivity, R.color.text_primary))
            textSize = 14f
        }
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = (14 * resources.displayMetrics.density).toInt()
            layoutParams = lp
        }
        progressLayout.addView(tvProgressStatus)
        progressLayout.addView(progressBar)

        val progressDialog: AlertDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.pdf_progress_title)
            .setView(progressLayout)
            .setCancelable(false)
            .setNegativeButton(android.R.string.cancel) { dialog, _ ->
                isCancelled.set(true)
                dialog.dismiss()
            }
            .create()

        progressDialog.show()

        Thread {
            processPdfFoodBook(pdfUri, isCancelled, progressDialog, progressBar, tvProgressStatus)
        }.start()
    }

    @androidx.annotation.WorkerThread
    private fun processPdfFoodBook(
        pdfUri: Uri,
        isCancelled: AtomicBoolean,
        progressDialog: AlertDialog,
        progressBar: ProgressBar,
        tvProgressStatus: TextView
    ) {
        val tempPdfFile = File(cacheDir, "temp_food_book_${System.currentTimeMillis()}.pdf")
        try {
            PDFBoxResourceLoader.init(applicationContext)

            contentResolver.openInputStream(pdfUri)?.use { input ->
                FileOutputStream(tempPdfFile).use { output ->
                    input.copyTo(output)
                }
            }

            if (!tempPdfFile.exists() || tempPdfFile.length() == 0L) {
                runOnUiThread {
                    dismissDialogSafely(progressDialog)
                    if (isUiAlive()) {
                        Toast.makeText(this, R.string.toast_pdf_error, Toast.LENGTH_SHORT).show()
                    }
                }
                return
            }

            val photoDir = File(filesDir, "menu_photos").apply { if (!exists()) mkdirs() }
            var detectedRecipes = mutableListOf<Recipe>()
            val recipePhotoLabels = mutableMapOf<String, List<Pair<String, Float>>>()
            val pageTexts = mutableListOf<String>()
            var pagesWithDigitalText = 0
            var totalPdfPages = 0
            var skippedStoryPages = 0
            var skippedSectionsCount = 0
            var bookDefaultCountry: String? = null
            val pendingRendererFallbacks = mutableListOf<Pair<Int, Int>>()
            val foodLabeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
            val batchTimestamp = System.currentTimeMillis()

            // Pass 1: Read ALL pages in the PDF, skip story pages, and extract real embedded book food photos
            PDDocument.load(tempPdfFile).use { document ->
                val totalPages = document.numberOfPages
                totalPdfPages = totalPages
                if (totalPages == 0) {
                    runOnUiThread {
                        dismissDialogSafely(progressDialog)
                        if (isUiAlive()) {
                            Toast.makeText(this, R.string.toast_pdf_error, Toast.LENGTH_SHORT).show()
                        }
                    }
                    return
                }

                runOnUiThread {
                    if (isUiAlive()) {
                        progressBar.isIndeterminate = false
                        progressBar.max = totalPages
                    }
                }

                val stripper = PDFTextStripper().apply {
                    sortByPosition = true
                }

                for (pageNumber in 1..totalPages) {
                    if (isCancelled.get()) return
                    stripper.startPage = pageNumber
                    stripper.endPage = pageNumber
                    val extracted = try {
                        stripper.getText(document) ?: ""
                    } catch (_: Exception) {
                        ""
                    }
                    pageTexts.add(extracted)

                    if (pageNumber == 1 || pageNumber % 10 == 0 || pageNumber == totalPages) {
                        runOnUiThread {
                            if (isUiAlive()) {
                                progressBar.progress = pageNumber
                                tvProgressStatus.text = getString(
                                    R.string.pdf_progress_reading_pages,
                                    pageNumber,
                                    totalPages
                                )
                            }
                        }
                    }
                }

                if (isCancelled.get()) return

                skippedStoryPages = pageTexts.count { CookbookPdfParser.isStoryOrEssayPage(it) }
                pagesWithDigitalText = pageTexts.count { it.trim().length > 25 }
                bookDefaultCountry = CookbookPdfParser.detectBookDefaultCountry(pageTexts)

                if (pagesWithDigitalText > 0 && (totalPages <= 3 || pagesWithDigitalText >= (totalPages * 0.15).toInt().coerceAtLeast(1))) {
                    val parsedDishes = if (totalPages == 1) {
                        CookbookPdfParser.parseSingleMenuPage(pageTexts.first(), 0)
                    } else {
                        val multi = CookbookPdfParser.parseCookbookPages(pageTexts)
                        if (multi.isEmpty() && totalPages <= 5) {
                            pageTexts.flatMapIndexed { idx, txt ->
                                CookbookPdfParser.parseSingleMenuPage(txt, idx)
                            }
                        } else {
                            multi
                        }
                    }

                    if (parsedDishes.isNotEmpty()) {
                        runOnUiThread {
                            if (isUiAlive()) {
                                progressBar.isIndeterminate = false
                                progressBar.max = parsedDishes.size
                                progressBar.progress = 0
                            }
                        }

                        val usedPhotoPages = mutableSetOf<Int>()
                        val checkedNoFoodPages = mutableSetOf<Int>()
                        val repeatedImageSignatures = mutableMapOf<String, Int>()

                        parsedDishes.forEachIndexed { idx, dish ->
                            if (isCancelled.get()) return

                            // Multi-page cookbook sections must have real ingredients to prepare
                            if (totalPages > 3 && !dish.hasVerifiedIngredients) {
                                skippedSectionsCount++
                                return@forEachIndexed
                            }

                            val prevEndPage = if (idx > 0) parsedDishes[idx - 1].endPageIndex else -1
                            val nextStartPage = if (idx + 1 < parsedDishes.size) parsedDishes[idx + 1].startPageIndex else totalPages
                            val nextPhotoPage = if (idx + 1 < parsedDishes.size) parsedDishes[idx + 1].photoPageIndex else -1

                            // Priority order of dish photo candidate pages inside the book (never story pages!)
                            val candidatePages = buildList {
                                // 1. Paired caption photo page right before recipe
                                if (dish.photoPageIndex != dish.startPageIndex &&
                                    dish.photoPageIndex in 0 until totalPages &&
                                    CookbookPdfParser.isValidDishPhotoPage(pageTexts[dish.photoPageIndex])
                                ) {
                                    add(dish.photoPageIndex)
                                }
                                // 2. Preceding facing photo page (if not story/essay and not part of previous recipe)
                                val precedingPage = dish.startPageIndex - 1
                                if (precedingPage in 0 until totalPages &&
                                    precedingPage > prevEndPage &&
                                    CookbookPdfParser.isValidDishPhotoPage(pageTexts[precedingPage])
                                ) {
                                    add(precedingPage)
                                }
                                // 3. Embedded dish photos on any page of the recipe itself (including mid-recipe full-page photo)
                                val spanStart = dish.startPageIndex.coerceAtLeast(0)
                                val spanEnd = dish.endPageIndex.coerceAtMost(totalPages - 1)
                                for (p in spanStart..spanEnd) {
                                    if (!CookbookPdfParser.isStoryOrEssayPage(pageTexts[p])) {
                                        add(p)
                                    }
                                }
                                // 4. Following facing photo page right after the recipe (if not story/essay and not next dish's photo)
                                val followingPage = dish.endPageIndex + 1
                                if (followingPage in 0 until totalPages &&
                                    followingPage < nextStartPage &&
                                    followingPage != nextPhotoPage &&
                                    CookbookPdfParser.isValidDishPhotoPage(pageTexts[followingPage])
                                ) {
                                    add(followingPage)
                                }
                            }.distinct()

                            var extractedPhoto: ExtractedFoodPhoto? = null
                            for (candidatePage in candidatePages) {
                                if (candidatePage in usedPhotoPages || candidatePage in checkedNoFoodPages) {
                                    continue
                                }
                                val extracted = try {
                                    extractEmbeddedFoodPhoto(
                                        document = document,
                                        pageIndex = candidatePage,
                                        foodLabeler = foodLabeler,
                                        photoDir = photoDir,
                                        fileName = "cb_${batchTimestamp}_$idx.jpg",
                                        repeatedImageSignatures = repeatedImageSignatures
                                    )
                                } catch (_: Throwable) {
                                    null
                                }
                                if (extracted != null) {
                                    usedPhotoPages.add(candidatePage)
                                    extractedPhoto = extracted
                                    break
                                } else {
                                    checkedNoFoodPages.add(candidatePage)
                                }
                            }

                            val recipeIndexInList = detectedRecipes.size

                            // If no embedded PDImageXObject was found, queue non-story low-text photo pages for PdfRenderer + AI food verification
                            if (extractedPhoto == null) {
                                val fallbackCandidatePages = buildList {
                                    if (dish.photoPageIndex != dish.startPageIndex && dish.photoPageIndex in 0 until totalPages) {
                                        add(dish.photoPageIndex)
                                    }
                                    val prev = dish.startPageIndex - 1
                                    if (prev > prevEndPage && prev in 0 until totalPages) {
                                        add(prev)
                                    }
                                    for (p in dish.startPageIndex.coerceAtLeast(0)..dish.endPageIndex.coerceAtMost(totalPages - 1)) {
                                        if (pageTexts[p].trim().length < 180) {
                                            add(p)
                                        }
                                    }
                                    val next = dish.endPageIndex + 1
                                    if (next < nextStartPage && next != nextPhotoPage && next in 0 until totalPages) {
                                        add(next)
                                    }
                                }.distinct()

                                val dedicatedPhotoPage = fallbackCandidatePages.firstOrNull { p ->
                                    p !in usedPhotoPages &&
                                        pageTexts[p].trim().length < 180 &&
                                        CookbookPdfParser.isValidDishPhotoPage(pageTexts[p])
                                } ?: -1

                                if (dedicatedPhotoPage != -1) {
                                    usedPhotoPages.add(dedicatedPhotoPage)
                                    pendingRendererFallbacks.add(recipeIndexInList to dedicatedPhotoPage)
                                }
                            }

                            // Validate category using BOTH ingredients + ML Kit food photo labels + learned AI memory
                            val photoLabels = extractedPhoto?.labels.orEmpty()
                            val prediction = SmartCategoryLearner.classify(
                                context = this,
                                title = dish.title,
                                ingredients = dish.ingredients,
                                photoLabels = photoLabels,
                                steps = dish.steps
                            )
                            val validatedCategory = prediction.category
                            val validatedCountry = CookbookPdfParser.determineCountry(
                                titleLower = dish.title.lowercase(),
                                bodyLower = dish.ingredients.joinToString(" ").lowercase(),
                                detectedLabels = photoLabels.map { it.first.lowercase() },
                                category = validatedCategory,
                                bookDefaultCountry = bookDefaultCountry
                            )
                            val recipeId = UUID.randomUUID().toString()
                            if (photoLabels.isNotEmpty()) {
                                recipePhotoLabels[recipeId] = photoLabels
                            }
                            if (extractedPhoto != null) {
                                SmartCategoryLearner.autoLearnIfHighConfidence(
                                    context = this,
                                    title = dish.title,
                                    ingredients = dish.ingredients,
                                    photoLabels = photoLabels,
                                    prediction = prediction
                                )
                            }

                            detectedRecipes.add(
                                Recipe(
                                    id = recipeId,
                                    title = dish.title,
                                    category = validatedCategory,
                                    country = validatedCountry,
                                    prepTime = dish.prepTime,
                                    calories = dish.calories,
                                    chefName = RecipeRepository.getUserName(this),
                                    description = dish.description,
                                    ingredients = dish.ingredients,
                                    steps = dish.steps,
                                    imageUri = extractedPhoto?.uri?.toString(),
                                    drawableResId = if (extractedPhoto == null) RecipeRepository.getFallbackDrawable(validatedCategory) else null,
                                    isSaved = true
                                )
                            )

                            if (idx == 0 || (idx + 1) % 5 == 0 || idx + 1 == parsedDishes.size) {
                                runOnUiThread {
                                    if (isUiAlive()) {
                                        progressBar.progress = idx + 1
                                        tvProgressStatus.text = getString(
                                            R.string.pdf_progress_thumbs,
                                            idx + 1,
                                            parsedDishes.size
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isCancelled.get()) return

            // Render & AI-verify any remaining dedicated low-text non-story photo pages
            if (pendingRendererFallbacks.isNotEmpty() && detectedRecipes.isNotEmpty()) {
                val pfd = ParcelFileDescriptor.open(tempPdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val pdfRenderer = PdfRenderer(pfd)
                try {
                    for ((recipeIdx, pageIdx) in pendingRendererFallbacks) {
                        if (isCancelled.get()) return
                        if (pageIdx !in 0 until pdfRenderer.pageCount) continue
                        val extracted = renderVerifiedFoodPageThumbnail(
                            pdfRenderer = pdfRenderer,
                            pageIndex = pageIdx,
                            foodLabeler = foodLabeler,
                            photoDir = photoDir,
                            fileName = "cb_page_${batchTimestamp}_$recipeIdx.jpg"
                        )
                        if (extracted != null) {
                            val current = detectedRecipes[recipeIdx]
                            val photoLabels = extracted.labels
                            val prediction = SmartCategoryLearner.classify(
                                context = this,
                                title = current.title,
                                ingredients = current.ingredients,
                                photoLabels = photoLabels,
                                steps = current.steps
                            )
                            val updatedCountry = CookbookPdfParser.determineCountry(
                                titleLower = current.title.lowercase(),
                                bodyLower = current.ingredients.joinToString(" ").lowercase(),
                                detectedLabels = photoLabels.map { it.first.lowercase() },
                                category = prediction.category,
                                bookDefaultCountry = bookDefaultCountry
                            )
                            recipePhotoLabels[current.id] = photoLabels
                            SmartCategoryLearner.autoLearnIfHighConfidence(
                                context = this,
                                title = current.title,
                                ingredients = current.ingredients,
                                photoLabels = photoLabels,
                                prediction = prediction
                            )
                            detectedRecipes[recipeIdx] = current.copy(
                                category = prediction.category,
                                country = updatedCountry,
                                imageUri = extracted.uri.toString(),
                                drawableResId = null
                            )
                        }
                    }
                } finally {
                    pdfRenderer.close()
                    pfd.close()
                }
            }

            // Strict Cookbook Validation: When importing a photo cookbook (>3 pages) that has verified
            // book food photos, keep ONLY validated sections that have BOTH a real food photo from
            // inside the book AND real ingredients to prepare (never show stock photos or story sections).
            if (totalPdfPages > 3 && detectedRecipes.isNotEmpty()) {
                val validatedWithBookPhoto = detectedRecipes.filter {
                    !it.imageUri.isNullOrEmpty() && it.ingredients.size >= 2
                }
                if (validatedWithBookPhoto.isNotEmpty()) {
                    skippedSectionsCount += (detectedRecipes.size - validatedWithBookPhoto.size)
                    detectedRecipes = validatedWithBookPhoto.toMutableList()
                }
            }

            val totalPages = pageTexts.size
            if (detectedRecipes.isEmpty() && (pagesWithDigitalText == 0 || totalPages <= 15)) {
                // Pass 2 Fallback: Scanned image-only PDF -> Run full-book ML Kit OCR safely with bitmap recycling
                val pfd = ParcelFileDescriptor.open(tempPdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val pdfRenderer = PdfRenderer(pfd)
                totalPdfPages = pdfRenderer.pageCount
                val ocrTextRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val ocrPageTexts = mutableListOf<String>()
                val pageImageMap = mutableMapOf<Int, Uri>()
                val pagePhotoLabelsMap = mutableMapOf<Int, List<Pair<String, Float>>>()
                val pageHasFoodPhoto = mutableMapOf<Int, Boolean>()

                runOnUiThread {
                    if (isUiAlive()) {
                        progressBar.isIndeterminate = false
                        progressBar.max = pdfRenderer.pageCount
                        progressBar.progress = 0
                    }
                }

                for (pageIdx in 0 until pdfRenderer.pageCount) {
                    if (isCancelled.get()) {
                        pdfRenderer.close()
                        pfd.close()
                        return
                    }

                    val page = pdfRenderer.openPage(pageIdx)
                    val targetWidth = 1080
                    val scale = (targetWidth.toFloat() / page.width.coerceAtLeast(1)).coerceIn(0.8f, 1.8f)
                    val renderWidth = (page.width * scale).toInt().coerceAtMost(1400)
                    val renderHeight = (page.height * scale).toInt().coerceAtMost(2000)
                    val pageBitmap = createBitmap(renderWidth, renderHeight)
                    Canvas(pageBitmap).drawColor(Color.WHITE)
                    page.render(pageBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()

                    val inputImage = InputImage.fromBitmap(pageBitmap, 0)
                    val visionText = try {
                        Tasks.await(ocrTextRecognizer.process(inputImage))
                    } catch (_: Exception) {
                        null
                    }
                    val labels = try {
                        Tasks.await(foodLabeler.process(inputImage))
                    } catch (_: Exception) {
                        emptyList()
                    }

                    val ocrText = visionText?.text.orEmpty()
                    ocrPageTexts.add(ocrText)

                    val isStoryPage = CookbookPdfParser.isStoryOrEssayPage(ocrText)
                    if (isStoryPage) skippedStoryPages++

                    val looksFood = !isStoryPage &&
                        isFoodLabelSet(labels) &&
                        (ocrText.length < 180 || hasStrongFoodLabel(labels))
                    pageHasFoodPhoto[pageIdx] = looksFood

                    if (looksFood) {
                        val savedFile = File(photoDir, "pdf_ocr_${batchTimestamp}_$pageIdx.jpg")
                        FileOutputStream(savedFile).use { out ->
                            pageBitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                        }
                        val pageUri = Uri.fromFile(savedFile)
                        val labelPairs = labels.sortedByDescending { it.confidence }
                            .map { it.text to it.confidence }
                        pageImageMap[pageIdx] = pageUri
                        pagePhotoLabelsMap[pageIdx] = labelPairs

                        // Collect food-photo-only page when OCR text is minimal in short PDFs
                        if (ocrText.length < 25 && pdfRenderer.pageCount <= 3) {
                            val labelList = labelPairs.map { it.first.lowercase() }
                            val bestLabel = labels.firstOrNull { it.text.lowercase() !in genericLabels }?.text ?: "Scanned Dish"
                            val prediction = SmartCategoryLearner.classify(
                                context = this,
                                title = bestLabel,
                                ingredients = emptyList(),
                                photoLabels = labelPairs
                            )
                            val cat = prediction.category
                            val country = CookbookPdfParser.determineCountry("", ocrText.lowercase(), labelList, cat)
                            val recipeId = UUID.randomUUID().toString()
                            recipePhotoLabels[recipeId] = labelPairs
                            detectedRecipes.add(
                                Recipe(
                                    id = recipeId,
                                    title = bestLabel,
                                    category = cat,
                                    country = country,
                                    prepTime = "20 min",
                                    calories = "350 kcal",
                                    chefName = RecipeRepository.getUserName(this),
                                    description = getString(R.string.pdf_imported_desc, bestLabel, cat, country),
                                    ingredients = getSuggestedIngredientsForCategory(cat).split("\n"),
                                    steps = listOf("Prepare all ingredients according to recipe and cook to taste."),
                                    imageUri = pageUri.toString(),
                                    drawableResId = null,
                                    isSaved = true
                                )
                            )
                        }
                    }

                    pageBitmap.recycle()

                    runOnUiThread {
                        if (isUiAlive()) {
                            progressBar.progress = pageIdx + 1
                            tvProgressStatus.text = getString(
                                R.string.pdf_progress_ocr_pages,
                                pageIdx + 1,
                                pdfRenderer.pageCount,
                                detectedRecipes.size
                            )
                        }
                    }
                }

                pdfRenderer.close()
                pfd.close()

                if (detectedRecipes.isEmpty()) {
                    val ocrBookCountry = CookbookPdfParser.detectBookDefaultCountry(ocrPageTexts)
                    val parsedOcr = if (ocrPageTexts.size == 1) {
                        CookbookPdfParser.parseSingleMenuPage(ocrPageTexts.first(), 0, ocrBookCountry)
                    } else {
                        val multi = CookbookPdfParser.parseCookbookPages(ocrPageTexts)
                        if (multi.isEmpty() && ocrPageTexts.size <= 5) {
                            ocrPageTexts.flatMapIndexed { idx, t ->
                                CookbookPdfParser.parseSingleMenuPage(t, idx, ocrBookCountry)
                            }
                        } else {
                            multi
                        }
                    }
                    parsedOcr.forEachIndexed { idx, dish ->
                        val prevEnd = if (idx > 0) parsedOcr[idx - 1].endPageIndex else -1
                        val nextStart = if (idx + 1 < parsedOcr.size) parsedOcr[idx + 1].startPageIndex else ocrPageTexts.size
                        val candidateOcrPages = buildList {
                            if (dish.photoPageIndex != dish.startPageIndex && dish.photoPageIndex in ocrPageTexts.indices) {
                                add(dish.photoPageIndex)
                            }
                            if (dish.startPageIndex - 1 > prevEnd && dish.startPageIndex - 1 in ocrPageTexts.indices) {
                                add(dish.startPageIndex - 1)
                            }
                            for (p in dish.startPageIndex.coerceAtLeast(0)..dish.endPageIndex.coerceAtMost(ocrPageTexts.lastIndex)) {
                                add(p)
                            }
                            if (dish.endPageIndex + 1 < nextStart && dish.endPageIndex + 1 in ocrPageTexts.indices) {
                                add(dish.endPageIndex + 1)
                            }
                        }.distinct()

                        val matchedFoodPage = candidateOcrPages.firstOrNull { pageHasFoodPhoto[it] == true }
                        val foodPageUri = matchedFoodPage?.let { pageImageMap[it] }
                        val photoLabels = matchedFoodPage?.let { pagePhotoLabelsMap[it] }.orEmpty()
                        val prediction = SmartCategoryLearner.classify(
                            context = this,
                            title = dish.title,
                            ingredients = dish.ingredients,
                            photoLabels = photoLabels,
                            steps = dish.steps
                        )
                        val validatedCategory = prediction.category
                        val validatedCountry = CookbookPdfParser.determineCountry(
                            titleLower = dish.title.lowercase(),
                            bodyLower = dish.ingredients.joinToString(" ").lowercase(),
                            detectedLabels = photoLabels.map { it.first.lowercase() },
                            category = validatedCategory,
                            bookDefaultCountry = ocrBookCountry
                        )
                        val recipeId = UUID.randomUUID().toString()
                        if (photoLabels.isNotEmpty()) {
                            recipePhotoLabels[recipeId] = photoLabels
                        }
                        if (foodPageUri != null) {
                            SmartCategoryLearner.autoLearnIfHighConfidence(
                                context = this,
                                title = dish.title,
                                ingredients = dish.ingredients,
                                photoLabels = photoLabels,
                                prediction = prediction
                            )
                        }

                        detectedRecipes.add(
                            Recipe(
                                id = recipeId,
                                title = dish.title,
                                category = validatedCategory,
                                country = validatedCountry,
                                prepTime = dish.prepTime,
                                calories = dish.calories,
                                chefName = RecipeRepository.getUserName(this),
                                description = dish.description,
                                ingredients = dish.ingredients,
                                steps = dish.steps,
                                imageUri = foodPageUri?.toString(),
                                drawableResId = if (foodPageUri == null) RecipeRepository.getFallbackDrawable(validatedCategory) else null,
                                isSaved = true
                            )
                        )
                    }

                    if (totalPdfPages > 3 && detectedRecipes.isNotEmpty()) {
                        val validatedOcr = detectedRecipes.filter {
                            !it.imageUri.isNullOrEmpty() && it.ingredients.size >= 2
                        }
                        if (validatedOcr.isNotEmpty()) {
                            skippedSectionsCount += (detectedRecipes.size - validatedOcr.size)
                            detectedRecipes = validatedOcr.toMutableList()
                        }
                    }
                }
            }

            if (isCancelled.get()) return

            val totalSkipped = skippedStoryPages + skippedSectionsCount
            val finalRecipes = detectedRecipes.toList()
            val finalPhotoLabels = recipePhotoLabels.toMap()

            runOnUiThread {
                dismissDialogSafely(progressDialog)
                if (!isUiAlive()) return@runOnUiThread
                if (finalRecipes.size > 1) {
                    showMultiRecipeBatchBottomSheet(finalRecipes, finalPhotoLabels, totalPdfPages, totalSkipped)
                } else if (finalRecipes.isNotEmpty()) {
                    val first = finalRecipes.first()
                    loadRecipeIntoForm(first, finalPhotoLabels[first.id].orEmpty())
                    Toast.makeText(
                        this,
                        getString(R.string.toast_pdf_success, first.category),
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(this, R.string.toast_pdf_error, Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: Exception) {
            runOnUiThread {
                dismissDialogSafely(progressDialog)
                if (isUiAlive()) {
                    Toast.makeText(
                        this,
                        "Failed to read PDF: ${e.localizedMessage ?: "Invalid format"}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        } finally {
            tempPdfFile.delete()
        }
    }

    /**
     * Extracts an embedded food photograph (PDImageXObject) directly from a PDF page
     * so recipes show the actual food photo from inside the book without surrounding text.
     * Note: Never recycles the Bitmap returned by PDImageXObject.image because PDFBox
     * caches that Bitmap internally across shared page resources.
     */
    private fun extractEmbeddedFoodPhoto(
        document: PDDocument,
        pageIndex: Int,
        foodLabeler: ImageLabeler,
        photoDir: File,
        fileName: String,
        repeatedImageSignatures: MutableMap<String, Int>
    ): ExtractedFoodPhoto? {
        val page = try {
            document.getPage(pageIndex)
        } catch (_: Exception) {
            return null
        }
        val imageObjects = mutableListOf<PDImageXObject>()
        collectImageObjects(page.resources, imageObjects)
        if (imageObjects.isEmpty()) return null

        val viable = imageObjects.filter { img ->
            val w = img.width
            val h = img.height
            if (w < 140 || h < 140 || img.isStencil) return@filter false
            val ratio = w.toFloat() / h.toFloat()
            ratio in 0.30f..3.3f
        }.sortedByDescending { it.width.toLong() * it.height.toLong() }.take(6)

        for (img in viable) {
            var ownedScaledBitmap: Bitmap? = null
            try {
                val rawBitmap = img.image ?: continue
                if (rawBitmap.isRecycled || rawBitmap.width <= 0 || rawBitmap.height <= 0) {
                    continue
                }

                val maxDim = 540
                val scale = (maxDim.toFloat() / max(rawBitmap.width, rawBitmap.height)).coerceAtMost(1f)
                val targetW = (rawBitmap.width * scale).toInt().coerceAtLeast(1)
                val targetH = (rawBitmap.height * scale).toInt().coerceAtLeast(1)

                val workingBitmap = if (targetW < rawBitmap.width || targetH < rawBitmap.height) {
                    val created = Bitmap.createScaledBitmap(rawBitmap, targetW, targetH, true)
                    if (created !== rawBitmap) {
                        ownedScaledBitmap = created
                    }
                    created
                } else {
                    rawBitmap
                }

                if (workingBitmap.isRecycled) continue

                val signature = computeBitmapSignature(img.width, img.height, workingBitmap)
                val count = (repeatedImageSignatures[signature] ?: 0) + 1
                repeatedImageSignatures[signature] = count
                if (count >= 3) {
                    continue
                }

                val verifiedLabels = extractVerifiedFoodLabels(workingBitmap, foodLabeler)
                if (verifiedLabels != null) {
                    val outFile = File(photoDir, fileName)
                    FileOutputStream(outFile).use { out ->
                        workingBitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    }
                    return ExtractedFoodPhoto(Uri.fromFile(outFile), verifiedLabels)
                }
            } catch (_: Throwable) {
                continue
            } finally {
                if (ownedScaledBitmap != null && !ownedScaledBitmap.isRecycled) {
                    ownedScaledBitmap.recycle()
                }
            }
        }
        return null
    }

    private fun collectImageObjects(
        resources: PDResources?,
        out: MutableList<PDImageXObject>,
        depth: Int = 0
    ) {
        if (resources == null || depth > 3) return
        val names = try {
            resources.xObjectNames
        } catch (_: Exception) {
            null
        } ?: return

        for (name in names) {
            val xObject = try {
                resources.getXObject(name)
            } catch (_: Exception) {
                null
            } ?: continue

            when (xObject) {
                is PDImageXObject -> out.add(xObject)
                is PDFormXObject -> collectImageObjects(xObject.resources, out, depth + 1)
            }
        }
    }

    private fun renderVerifiedFoodPageThumbnail(
        pdfRenderer: PdfRenderer,
        pageIndex: Int,
        foodLabeler: ImageLabeler,
        photoDir: File,
        fileName: String
    ): ExtractedFoodPhoto? {
        return try {
            val page = pdfRenderer.openPage(pageIndex)
            val targetWidth = 480
            val scale = (targetWidth.toFloat() / page.width.coerceAtLeast(1)).coerceIn(0.4f, 1.2f)
            val w = (page.width * scale).toInt().coerceAtLeast(120)
            val h = (page.height * scale).toInt().coerceAtLeast(160)
            val bmp = createBitmap(w, h)
            try {
                Canvas(bmp).drawColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()

                val verifiedLabels = extractVerifiedFoodLabels(bmp, foodLabeler) ?: return null

                val outFile = File(photoDir, fileName)
                FileOutputStream(outFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                ExtractedFoodPhoto(Uri.fromFile(outFile), verifiedLabels)
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun computeBitmapSignature(origWidth: Int, origHeight: Int, bitmap: Bitmap): String {
        val w = bitmap.width
        val h = bitmap.height
        val p1 = bitmap.getPixel(w / 4, h / 4)
        val p2 = bitmap.getPixel(w / 2, h / 2)
        val p3 = bitmap.getPixel((w * 3) / 4, (h * 3) / 4)
        return "${origWidth}x${origHeight}_${p1}_${p2}_$p3"
    }

    /**
     * Verifies via pixel color distribution + offline ML Kit Image Labeling that an extracted image
     * is an actual food/dish photo and NOT a text page or a travel/street/people story photo.
     * Returns the sorted (label, confidence) pairs when verified so the category AI can cross-validate
     * the dish category using both ingredients and visual photo signals.
     */
    private fun extractVerifiedFoodLabels(
        bitmap: Bitmap,
        foodLabeler: ImageLabeler
    ): List<Pair<String, Float>>? {
        if (bitmap.isRecycled) return null
        val w = bitmap.width
        val h = bitmap.height
        if (w < 80 || h < 80) return null

        // Step 1: Fast pixel distribution check to immediately reject white/black text scans & blank paper
        var totalSamples = 0
        var nearWhiteOrBlack = 0
        var colorRich = 0
        val grid = 16
        for (gx in 1 until grid) {
            for (gy in 1 until grid) {
                val pixel = bitmap.getPixel((w * gx) / grid, (h * gy) / grid)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val chroma = maxC - minC
                val lum = (r * 299 + g * 587 + b * 114) / 1000
                totalSamples++
                if (chroma < 18 && (lum > 215 || lum < 35)) {
                    nearWhiteOrBlack++
                }
                if (chroma >= 28) {
                    colorRich++
                }
            }
        }
        val paperRatio = nearWhiteOrBlack.toFloat() / totalSamples.coerceAtLeast(1)
        val colorRatio = colorRich.toFloat() / totalSamples.coerceAtLeast(1)
        if (paperRatio > 0.84f && colorRatio < 0.04f) {
            return null
        }

        // Step 2: Offline ML Kit Image Labeling — accept dish photos, reject story/street/people/text photos
        val labels = try {
            Tasks.await(foodLabeler.process(InputImage.fromBitmap(bitmap, 0)))
        } catch (_: Exception) {
            return null
        }

        if (labels.isEmpty() || !isFoodLabelSet(labels)) {
            return null
        }

        return labels.sortedByDescending { it.confidence }.map { it.text to it.confidence }
    }

    private fun isFoodLabelSet(labels: List<ImageLabel>): Boolean {
        var maxFoodScore = 0f
        var maxCoreDishScore = 0f
        var maxStorySceneScore = 0f
        var hasDocumentOrText = false
        var hasHumanOrOutdoorStory = false

        for (label in labels) {
            val t = label.text.lowercase()
            val c = label.confidence

            if (foodPhotoKeywords.any { kw -> kw in t }) {
                if (c > maxFoodScore) maxFoodScore = c
            }
            if (coreDishKeywords.any { kw -> kw in t }) {
                if (c > maxCoreDishScore) maxCoreDishScore = c
            }
            if (storySceneKeywords.any { kw -> kw in t }) {
                if (c > maxStorySceneScore) maxStorySceneScore = c
            }
            if (c >= 0.50f && documentTextKeywords.any { kw -> kw in t }) {
                hasDocumentOrText = true
            }
            if (c >= 0.55f && humanOrOutdoorStoryKeywords.any { kw -> kw in t }) {
                hasHumanOrOutdoorStory = true
            }
        }

        // Reject text pages / maps / book layouts unless strong close-up dish dominates
        if (hasDocumentOrText && maxCoreDishScore < 0.72f) {
            return false
        }
        // Reject story/travel/street/vendor/temple/portrait photos unless close-up dish clearly dominates
        if (hasHumanOrOutdoorStory && maxCoreDishScore < 0.72f) {
            return false
        }
        // Reject when non-food scene (market, river, trees, building, animals) outscores food
        if (maxStorySceneScore >= 0.60f && maxStorySceneScore > maxFoodScore + 0.05f) {
            return false
        }

        return maxFoodScore >= 0.45f
    }

    private fun hasStrongFoodLabel(labels: List<ImageLabel>): Boolean {
        return labels.any { label ->
            val t = label.text.lowercase()
            label.confidence >= 0.65f && coreDishKeywords.any { kw -> kw in t }
        }
    }

    private fun showMultiRecipeBatchBottomSheet(
        detectedRecipes: List<Recipe>,
        recipePhotoLabels: Map<String, List<Pair<String, Float>>> = emptyMap(),
        totalPages: Int = 0,
        skippedCount: Int = 0
    ) {
        val mutableRecipes = detectedRecipes.toMutableList()
        val manuallyCorrectedIds = mutableSetOf<String>()

        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val sheetView = layoutInflater.inflate(
            R.layout.bottom_sheet_multi_recipe_import,
            findViewById(android.R.id.content),
            false
        )
        dialog.setContentView(sheetView)

        val tvSubtitle = sheetView.findViewById<TextView>(R.id.tvBatchSubtitle)
        tvSubtitle.text = if (totalPages > 3 && skippedCount > 0) {
            getString(R.string.batch_import_subtitle_smart_ai, totalPages, mutableRecipes.size, skippedCount)
        } else {
            getString(R.string.batch_import_subtitle_tap_hint, mutableRecipes.size)
        }

        val recyclerView = sheetView.findViewById<RecyclerView>(R.id.rvBatchRecipeItems)
        val btnImportAll = sheetView.findViewById<MaterialButton>(R.id.btnImportAllBatch)
        val btnCancel = sheetView.findViewById<TextView>(R.id.btnCancelBatch)

        btnImportAll.text = getString(R.string.btn_import_all_batch, mutableRecipes.size)

        recyclerView.layoutManager = LinearLayoutManager(this)
        lateinit var batchAdapter: BatchRecipeAdapter
        batchAdapter = BatchRecipeAdapter(
            recipes = mutableRecipes,
            onItemClick = { recipe ->
                loadRecipeIntoForm(recipe, recipePhotoLabels[recipe.id].orEmpty())
                dialog.dismiss()
            },
            onCategoryClick = { position ->
                if (position !in mutableRecipes.indices) return@BatchRecipeAdapter
                val target = mutableRecipes[position]
                val categoryOptions = categories.toTypedArray()
                val currentIdx = categoryOptions.indexOfFirst {
                    it.equals(target.category, ignoreCase = true)
                }.coerceAtLeast(0)

                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.dialog_teach_ai_category_title)
                    .setSingleChoiceItems(categoryOptions, currentIdx) { catDialog, which ->
                        val newCategory = categoryOptions[which]
                        val oldCategory = target.category
                        if (!newCategory.equals(oldCategory, ignoreCase = true)) {
                            val updatedTarget = target.copy(category = newCategory)
                            mutableRecipes[position] = updatedTarget
                            manuallyCorrectedIds.add(target.id)

                            // Teach on-device AI immediately from this dish's ingredients + photo labels
                            SmartCategoryLearner.learnUserCorrection(
                                context = this,
                                title = updatedTarget.title,
                                ingredients = updatedTarget.ingredients,
                                photoLabels = recipePhotoLabels[updatedTarget.id].orEmpty(),
                                correctCategory = newCategory,
                                wrongCategory = oldCategory
                            )

                            // Re-validate remaining uncorrected dishes in this batch using the newly learned weights
                            batchAdapter.notifyItemChanged(position)
                            var revalidatedCount = 0
                            for (i in mutableRecipes.indices) {
                                val item = mutableRecipes[i]
                                if (item.id in manuallyCorrectedIds) continue
                                val rePred = SmartCategoryLearner.classify(
                                    context = this,
                                    title = item.title,
                                    ingredients = item.ingredients,
                                    photoLabels = recipePhotoLabels[item.id].orEmpty(),
                                    steps = item.steps
                                )
                                if (!rePred.category.equals(item.category, ignoreCase = true)) {
                                    mutableRecipes[i] = item.copy(category = rePred.category)
                                    batchAdapter.notifyItemChanged(i)
                                    revalidatedCount++
                                }
                            }

                            val toastMsg = if (revalidatedCount > 0) {
                                getString(R.string.toast_ai_learned_batch_revalidated, newCategory, revalidatedCount)
                            } else {
                                getString(R.string.toast_ai_learned_category, newCategory)
                            }
                            Toast.makeText(this, toastMsg, Toast.LENGTH_LONG).show()
                        }
                        catDialog.dismiss()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        )
        recyclerView.adapter = batchAdapter

        btnImportAll.setOnClickListener {
            RecipeRepository.addRecipes(this, mutableRecipes)
            Toast.makeText(
                this,
                getString(R.string.toast_batch_imported, mutableRecipes.size),
                Toast.LENGTH_LONG
            ).show()
            dialog.dismiss()

            val intent = Intent(this, CategoriesActivity::class.java)
            startActivity(intent)
            finish()
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
            if (mutableRecipes.isNotEmpty()) {
                val first = mutableRecipes.first()
                loadRecipeIntoForm(first, recipePhotoLabels[first.id].orEmpty())
            }
        }

        dialog.show()
    }

    private inner class BatchRecipeAdapter(
        private val recipes: MutableList<Recipe>,
        private val onItemClick: (Recipe) -> Unit,
        private val onCategoryClick: (Int) -> Unit
    ) : RecyclerView.Adapter<BatchRecipeAdapter.ViewHolder>() {

        inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val ivThumb: ImageView = itemView.findViewById(R.id.ivBatchItemThumb)
            val tvTitle: TextView = itemView.findViewById(R.id.tvBatchItemTitle)
            val tvCategory: TextView = itemView.findViewById(R.id.tvBatchItemCategory)
            val tvCountry: TextView = itemView.findViewById(R.id.tvBatchItemCountry)
            val tvStats: TextView = itemView.findViewById(R.id.tvBatchItemStats)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_batch_recipe, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val recipe = recipes[position]
            holder.tvTitle.text = recipe.title
            holder.tvCategory.text = getString(R.string.category_badge_editable, recipe.category)
            holder.tvCountry.text = recipe.country
            holder.tvStats.text = getString(
                R.string.batch_item_stats_format,
                recipe.prepTime,
                recipe.ingredients.size
            )

            val fallbackRes = RecipeRepository.getFallbackDrawable(recipe.category)
            val uriStr = recipe.imageUri
            if (!uriStr.isNullOrEmpty()) {
                holder.ivThumb.load(uriStr.toUri()) {
                    crossfade(false)
                    placeholder(fallbackRes)
                    error(fallbackRes)
                }
            } else {
                // Always route through Coil .load(...) so any in-flight load on a recycled ViewHolder is cancelled
                holder.ivThumb.load(recipe.drawableResId ?: fallbackRes)
            }

            holder.tvCategory.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    onCategoryClick(pos)
                }
            }

            holder.itemView.setOnClickListener { onItemClick(recipe) }
        }

        override fun getItemCount(): Int = recipes.size
    }

    private fun loadRecipeIntoForm(
        recipe: Recipe,
        photoLabels: List<Pair<String, Float>> = emptyList()
    ) {
        editingRecipeId = recipe.id
        editingDrawableResId = recipe.drawableResId
        lastAiSuggestedCategory = recipe.category
        lastScannedPhotoLabels = photoLabels
        etTitle.setText(recipe.title)
        actvCategory.setText(recipe.category, false)
        actvCountry.setText(recipe.country, false)
        etPrepTime.setText(recipe.prepTime)
        etCalories.setText(recipe.calories)
        etDescription.setText(recipe.description)
        etIngredients.setText(recipe.ingredients.joinToString("\n"))
        etSteps.setText(recipe.steps.joinToString("\n"))

        val fallbackRes = RecipeRepository.getFallbackDrawable(recipe.category)
        val uriStr = recipe.imageUri
        if (!uriStr.isNullOrEmpty()) {
            val uri = uriStr.toUri()
            savedPhotoUri = uri
            ivFoodPreview.load(uri) {
                crossfade(true)
                placeholder(fallbackRes)
                error(fallbackRes)
            }
        } else {
            savedPhotoUri = null
            ivFoodPreview.load(recipe.drawableResId ?: fallbackRes)
        }
        val shortTitle = if (recipe.title.length > 34) "${recipe.title.take(33)}…" else recipe.title
        Toast.makeText(this, "Loaded \"$shortTitle\" for editing", Toast.LENGTH_SHORT).show()
    }

    private fun displayPreviewAndScan(imageUri: Uri) {
        val preserveExistingFields = !etTitle.text.isNullOrBlank() && !etIngredients.text.isNullOrBlank()
        ivFoodPreview.load(imageUri) {
            crossfade(true)
            placeholder(R.drawable.photo_salmon)
            error(R.drawable.photo_salmon)
        }
        if (preserveExistingFields) {
            val currentName = etTitle.text.toString().trim()
            val shortName = if (currentName.length > 32) "${currentName.take(31)}…" else currentName
            Toast.makeText(
                this,
                "Updated photo for \"$shortName\"",
                Toast.LENGTH_SHORT
            ).show()
        } else {
            runOfflineMlKitScan(imageUri)
        }
    }

    private fun launchCamera() {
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
            val destFile = File(photoDir, "upload_${System.currentTimeMillis()}.jpg")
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

    /**
     * Runs 100% offline ML Kit Text Recognition (OCR) + Image Labeling
     * Works for both printed menus (extracts title & ingredients) and real dish photos (recognizes food & category).
     */
    private fun runOfflineMlKitScan(imageUri: Uri) {
        val inputImage = try {
            InputImage.fromFilePath(this, imageUri)
        } catch (_: Exception) {
            Toast.makeText(this, "Could not read selected photo", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(this, "Analyzing photo offline with ML Kit...", Toast.LENGTH_SHORT).show()

        // Step 1: Extract Printed Text (Title & Ingredients)
        val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        textRecognizer.process(inputImage)
            .addOnSuccessListener { visionText ->
                val lines = visionText.textBlocks
                    .flatMap { it.lines }
                    .map { it.text.trim() }
                    .filter { it.length > 2 }

                val textLower = visionText.text.lowercase()

                if (lines.isNotEmpty()) {
                    if (etTitle.text.isNullOrBlank()) {
                        etTitle.setText(lines.first())
                    }
                    if (lines.size > 1 && etIngredients.text.isNullOrBlank()) {
                        etIngredients.setText(lines.drop(1).joinToString("\n"))
                    }
                }
                val parsedIngredients = if (lines.size > 1) lines.drop(1) else emptyList()
                runOfflineImageLabeling(inputImage, lines.size, parsedIngredients, textLower)
            }
            .addOnFailureListener {
                runOfflineImageLabeling(inputImage, 0, emptyList(), "")
            }
    }

    private fun runOfflineImageLabeling(
        inputImage: InputImage,
        extractedTextLines: Int,
        ocrIngredients: List<String>,
        ocrTextLower: String
    ) {
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
        labeler.process(inputImage)
            .addOnSuccessListener { labels ->
                val sortedLabels = labels.sortedByDescending { it.confidence }
                val labelPairs = sortedLabels.map { it.text to it.confidence }
                val detectedLower = sortedLabels.map { it.text.lowercase() }

                val bestFoodLabel = sortedLabels
                    .firstOrNull { it.text.lowercase() !in genericLabels }
                    ?.text
                    ?: sortedLabels.firstOrNull()?.text

                val currentTitle = etTitle.text?.toString()?.trim().orEmpty()
                    .ifEmpty { bestFoodLabel.orEmpty() }
                val currentIngredients = etIngredients.text?.toString()
                    ?.split("\n", ",")
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.ifEmpty { ocrIngredients }
                    ?: ocrIngredients

                val prediction = SmartCategoryLearner.classify(
                    context = this,
                    title = currentTitle,
                    ingredients = currentIngredients,
                    photoLabels = labelPairs
                )
                val matchedCategory = prediction.category
                lastAiSuggestedCategory = matchedCategory
                lastScannedPhotoLabels = labelPairs

                SmartCategoryLearner.autoLearnIfHighConfidence(
                    context = this,
                    title = currentTitle,
                    ingredients = currentIngredients,
                    photoLabels = labelPairs,
                    prediction = prediction
                )

                actvCategory.setText(matchedCategory, false)

                val titleGuessLower = (currentTitle + " " + bestFoodLabel.orEmpty()).lowercase()
                val matchedCountry = CookbookPdfParser.determineCountry(
                    titleLower = titleGuessLower,
                    bodyLower = ocrTextLower,
                    detectedLabels = detectedLower,
                    category = matchedCategory
                )
                actvCountry.setText(matchedCountry, false)

                if (etTitle.text.isNullOrBlank() && !bestFoodLabel.isNullOrBlank()) {
                    etTitle.setText(bestFoodLabel)
                }

                if (etDescription.text.isNullOrBlank() && !bestFoodLabel.isNullOrBlank()) {
                    etDescription.setText(getString(R.string.ai_detected_description, bestFoodLabel))
                }

                val msg = when {
                    extractedTextLines > 1 ->
                        "Menu scanned ($extractedTextLines lines) • $matchedCategory • $matchedCountry"
                    !bestFoodLabel.isNullOrBlank() ->
                        "AI detected: $bestFoodLabel ($matchedCategory • $matchedCountry)"
                    else ->
                        "Photo attached • $matchedCategory • $matchedCountry"
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
            .addOnFailureListener {
                val currentTitle = etTitle.text?.toString()?.trim().orEmpty()
                val prediction = SmartCategoryLearner.classify(
                    context = this,
                    title = currentTitle.ifEmpty { ocrTextLower },
                    ingredients = ocrIngredients
                )
                val fallbackCat = prediction.category
                lastAiSuggestedCategory = fallbackCat
                lastScannedPhotoLabels = emptyList()

                val fallbackCountry = CookbookPdfParser.determineCountry(
                    titleLower = currentTitle.lowercase(),
                    bodyLower = ocrTextLower,
                    detectedLabels = emptyList(),
                    category = fallbackCat
                )
                actvCategory.setText(fallbackCat, false)
                actvCountry.setText(fallbackCountry, false)
                if (extractedTextLines > 0) {
                    Toast.makeText(this, "Extracted $extractedTextLines lines from menu!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Photo attached — ready to save!", Toast.LENGTH_SHORT).show()
                }
            }
    }

    private fun saveManualOrScannedRecipe() {
        val title = etTitle.text.toString().trim()
        if (title.isEmpty()) {
            etTitle.error = "Please enter or scan a recipe name"
            etTitle.requestFocus()
            return
        }

        val category = actvCategory.text.toString().ifBlank { "Western" }
        val rawIngredients = etIngredients.text.toString().trim()

        // Validation: If photo had no ingredients text and user didn't enter any
        if (rawIngredients.isEmpty()) {
            showMissingIngredientsDialog(category, title)
            return
        }

        proceedWithSave(title, category)
    }

    private fun showMissingIngredientsDialog(category: String, title: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_missing_ingredients_title)
            .setIcon(R.drawable.ic_camera)
            .setMessage(getString(R.string.dialog_missing_ingredients_msg, category))
            .setPositiveButton(getString(R.string.btn_use_suggested_ingredients, category)) { _, _ ->
                val suggested = getSuggestedIngredientsForCategory(category)
                etIngredients.setText(suggested)
                proceedWithSave(title, category)
            }
            .setNegativeButton(R.string.btn_enter_ingredients) { _, _ ->
                etIngredients.error = "Please enter ingredients (one per line or comma separated)"
                etIngredients.requestFocus()
            }
            .show()
    }

    private fun getSuggestedIngredientsForCategory(category: String): String = when (category) {
        "Pizza" -> "Pizza dough (250g)\nMozzarella cheese (150g)\nTomato pizza sauce (4 tbsp)\nOlive oil & oregano\nFresh basil leaves"
        "Burger" -> "Brioche burger buns\nSeasoned beef patty (180g)\nCheddar cheese slice\nCrisp lettuce & sliced tomato\nSignature burger sauce"
        "Coffee" -> "Freshly ground coffee beans (18g)\nSteamed whole milk or oat milk (200ml)\nVanilla syrup (1 tsp)\nCocoa powder dust"
        "Dessert" -> "All-purpose flour (200g)\nGranulated sugar (100g)\nFresh strawberries & blueberries\nUnsalted butter & vanilla extract"
        "Asian" -> "Rice noodles or jasmine rice (200g)\nSoy sauce & sesame oil (2 tbsp)\nFresh garlic, ginger & scallions\nSliced chicken breast or tofu\nBok choy or bean sprouts"
        "Healthy" -> "Mixed salad greens & baby spinach (150g)\nExtra virgin olive oil & lemon juice\nCherry tomatoes & cucumber\nAvocado slices & pumpkin seeds"
        "Breakfast" -> "Fluffy pancake batter or 2 large eggs\nPure maple syrup & butter\nFresh mixed berries\nCrisp hash browns or toast"
        else -> "Main protein (chicken, beef, or salmon)\nOlive oil & garlic cloves\nSea salt & cracked black pepper\nFresh rosemary & steamed vegetables"
    }

    private fun proceedWithSave(title: String, category: String) {
        val prepTime = etPrepTime.text.toString().trim().ifEmpty { "20 min" }
        val calories = etCalories.text.toString().trim().ifEmpty { "350 kcal" }
        val description = etDescription.text.toString().trim()
            .ifEmpty { "Homemade $title saved to your personal recipe book." }

        val ingredientsList = etIngredients.text.toString()
            .split("\n", ",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("1 serving main ingredients (edit to customize)") }

        val stepsList = etSteps.text.toString()
            .split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("Prepare all ingredients and cook to taste.") }

        val newRecipe = Recipe(
            id = editingRecipeId ?: UUID.randomUUID().toString(),
            title = title,
            category = category,
            country = actvCountry.text.toString().ifBlank { "🌍 International" },
            prepTime = prepTime,
            calories = calories,
            chefName = RecipeRepository.getUserName(this),
            description = description,
            ingredients = ingredientsList,
            steps = stepsList,
            imageUri = savedPhotoUri?.toString(),
            drawableResId = if (savedPhotoUri == null) {
                editingDrawableResId ?: RecipeRepository.getFallbackDrawable(category)
            } else {
                null
            },
            isSaved = true // Auto-bookmark newly scanned/created menus
        )

        RecipeRepository.addOrUpdateRecipe(this, newRecipe)

        // Self-learn from the saved recipe (strong learning if user corrected AI's category)
        SmartCategoryLearner.learnFromSavedRecipe(
            context = this,
            title = title,
            ingredients = ingredientsList,
            photoLabels = lastScannedPhotoLabels,
            chosenCategory = category,
            aiSuggestedCategory = lastAiSuggestedCategory
        )

        val shortTitle = if (title.length > 36) "${title.take(35)}…" else title
        Toast.makeText(this, "Saved \"$shortTitle\"!", Toast.LENGTH_SHORT).show()

        // Open the newly created RecipeDetailActivity immediately
        val intent = Intent(this, RecipeDetailActivity::class.java).apply {
            putExtra("RECIPE_ID", newRecipe.id)
        }
        startActivity(intent)
        finish()
    }
}
