package com.example.cookingrecipeui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.android.gms.tasks.Tasks
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabel
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

class AddRecipeActivity : AppCompatActivity() {

    private enum class PhotoPickerTarget {
        AI_SCAN_BATCH,
        MANUAL_COVER
    }

    private data class ExtractedMenuItem(
        var recipe: Recipe,
        var isSelected: Boolean = true,
        val photoLabels: List<Pair<String, Float>> = emptyList(),
        val sourcePhotoUri: String? = null,
        val aiSuggestedCategory: String? = null
    )

    private data class ExtractedFoodPhoto(
        val uri: Uri,
        val labels: List<Pair<String, Float>>
    )

    // Root & Mode Switcher
    private lateinit var mainScrollView: ScrollView
    private lateinit var tvAddRecipeTitle: TextView
    private lateinit var tvAddRecipeSubtitle: TextView
    private lateinit var btnTabAiScan: MaterialButton
    private lateinit var btnTabManualEntry: MaterialButton
    private lateinit var layoutAiScanMode: LinearLayout
    private lateinit var layoutManualEntryMode: LinearLayout

    // Page 1: AI Scan Views
    private lateinit var btnScanCamera: MaterialButton
    private lateinit var btnPickGallery: MaterialButton
    private lateinit var llMultiPhotoStripContainer: LinearLayout
    private lateinit var tvSelectedPhotosLabel: TextView
    private lateinit var tvClearSelectedPhotos: TextView
    private lateinit var rvSelectedPhotosStrip: RecyclerView
    private lateinit var btnImportPdfBook: MaterialButton
    private lateinit var cardAiScanProgress: MaterialCardView
    private lateinit var pbAiScanSpinner: ProgressBar
    private lateinit var tvAiScanProgressStatus: TextView
    private lateinit var tvCancelAiScan: TextView
    private lateinit var pbAiScanLinear: ProgressBar
    private lateinit var llAiExtractedResults: LinearLayout
    private lateinit var tvExtractedSourceSummary: TextView
    private lateinit var tvAiExtractedHeader: TextView
    private lateinit var tvToggleSelectAll: TextView
    private lateinit var rvAiExtractedMenus: RecyclerView
    private lateinit var tvAiPublishTitle: TextView
    private lateinit var tvAiPublishSubtitle: TextView
    private lateinit var switchAiPublishToLibrary: MaterialSwitch
    private lateinit var btnSaveAllExtracted: MaterialButton

    // Page 2: Manual Entry Views
    private lateinit var cardManualPhotoPicker: FrameLayout
    private lateinit var llManualPhotoPlaceholder: LinearLayout
    private lateinit var cardManualPhotoClip: MaterialCardView
    private lateinit var ivFoodPreview: ImageView
    private lateinit var tvManualChangePhotoPill: TextView
    private lateinit var etTitle: EditText
    private lateinit var actvCategory: AutoCompleteTextView
    private lateinit var actvCountryOrigin: AutoCompleteTextView
    private lateinit var etPrepTime: EditText
    private lateinit var etCalories: EditText
    private lateinit var etDescription: EditText
    private lateinit var etIngredients: EditText
    private lateinit var etSteps: EditText
    private lateinit var tvManualPublishTitle: TextView
    private lateinit var tvManualPublishSubtitle: TextView
    private lateinit var switchPublishToLibrary: MaterialSwitch
    private lateinit var btnSaveRecipe: MaterialButton

    // Role & Editing State
    private var currentRole: String = UserPreferencesManager.ROLE_USER
    private var editingPhotoBase64: String = ""
    private var isSyncingPublishSwitch: Boolean = false

    // Adapters & State
    private val selectedPhotoUris = mutableListOf<Uri>()
    private val extractedItems = mutableListOf<ExtractedMenuItem>()
    private val manuallyCorrectedIds = mutableSetOf<String>()
    private lateinit var selectedPhotosAdapter: SelectedPhotosAdapter
    private lateinit var extractedMenusAdapter: ExtractedMenusAdapter

    private var isAiScanTabActive: Boolean = true
    private var activePhotoTarget: PhotoPickerTarget = PhotoPickerTarget.AI_SCAN_BATCH
    private var savedPhotoUri: Uri? = null
    private var editingRecipeId: String? = null
    private var editingDrawableResId: Int? = null
    private var pendingPhotoUri: Uri? = null
    private var pendingPhotoFile: File? = null
    private var lastAiSuggestedCategory: String? = null
    private var lastScannedPhotoLabels: List<Pair<String, Float>> = emptyList()
    private var activeScanJob: Job? = null
    private var activeScanCancelled: AtomicBoolean = AtomicBoolean(false)

    private val countries = listOf(
        "🌐 International",
        "🇲🇾 Malaysian",
        "🇨🇳 Chinese",
        "🇯🇵 Japanese",
        "🇰🇷 Korean",
        "🇹🇭 Thai",
        "🇮🇳 Indian",
        "🇮🇹 Italian",
        "🇺🇸 American",
        "🇫🇷 French",
        "🇲🇽 Mexican",
        "🇬🇧 British",
        "🇪🇸 Spanish",
        "🇻🇳 Vietnamese",
        "🇬🇷 Greek",
        "🇳🇴 Norwegian",
        "🇦🇺 Australian"
    )

    private val genericLabels = setOf(
        "food", "dish", "cuisine", "ingredient", "meal", "recipe",
        "tableware", "plate", "bowl", "serveware", "kitchenware",
        "natural foods", "produce", "plant", "fast food", "finger food",
        "comfort food", "superfood", "whole food", "snack", "staple food",
        "garnish", "side dish", "delicacy", "cooking"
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
        const val EXTRA_EDIT_RECIPE_ID = "EXTRA_EDIT_RECIPE_ID"
        const val EXTRA_INITIAL_TAB = "EXTRA_INITIAL_TAB"
        const val TAB_MANUAL = "MANUAL"
        private const val CREATE_NEW_CATEGORY_OPTION = "+ Create New Category…"
    }

    // 1. Camera Launcher (routes cleanly to AI Scan Batch or Manual Entry Photo)
    private val takePictureLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            if (success && (pendingPhotoFile != null || pendingPhotoUri != null)) {
                val localUri = pendingPhotoFile?.let { Uri.fromFile(it) } ?: pendingPhotoUri!!
                if (activePhotoTarget == PhotoPickerTarget.MANUAL_COVER) {
                    applyManualCoverPhoto(localUri)
                } else {
                    switchTab(aiScanActive = true)
                    enqueueAndScanPhotos(listOf(localUri))
                }
            } else {
                Toast.makeText(this, "Camera capture cancelled", Toast.LENGTH_SHORT).show()
            }
        }

    // 2. Multi-Photo Gallery Upload Launcher (for Page 1: AI Scan)
    private val pickMultipleGalleryLauncher =
        registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
            if (!uris.isNullOrEmpty()) {
                switchTab(aiScanActive = true)
                enqueueAndScanPhotos(uris)
            }
        }

    // 3. Single Gallery Photo Launcher (for Page 2: Manual Entry & fallback)
    private val pickSingleGalleryLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                if (activePhotoTarget == PhotoPickerTarget.MANUAL_COVER) {
                    lifecycleScope.launch {
                        val localUri = withContext(Dispatchers.IO) {
                            copyImageToPermanentStorage(uri, "manual")
                        } ?: uri
                        if (isUiAlive()) {
                            applyManualCoverPhoto(localUri)
                        }
                    }
                } else {
                    switchTab(aiScanActive = true)
                    enqueueAndScanPhotos(listOf(uri))
                }
            }
        }

    // 4. Runtime Camera Permission Launcher
    private val requestCameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                launchCamera()
            } else {
                Toast.makeText(this, "Camera permission is required to capture photos", Toast.LENGTH_SHORT).show()
            }
        }

    // 5. PDF Cookbook Upload Launcher
    private val uploadPdfLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                switchTab(aiScanActive = true)
                processPdfFoodBookAsync(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_add_recipe)

        mainScrollView = findViewById(R.id.mainAddRecipe)
        ViewCompat.setOnApplyWindowInsetsListener(mainScrollView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        currentRole = UserPreferencesManager.getUserRole(this)

        bindViews()
        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnAddRecipeLanguage))
        setupRoleAwarePublishControls()
        setupSegmentedTabs()
        setupAiScanWorkspace()
        setupManualEntryWorkspace()

        // Default to Page 1: AI Scan unless editing an existing recipe or explicitly requesting Manual tab
        val editRecipeId = intent.getStringExtra(EXTRA_EDIT_RECIPE_ID)?.trim()
        val initialTab = intent.getStringExtra(EXTRA_INITIAL_TAB)
        if (!editRecipeId.isNullOrEmpty()) {
            val existing = RecipeRepository.getRecipeById(this, editRecipeId)
            if (existing != null) {
                loadRecipeIntoManualForm(existing)
                switchTab(aiScanActive = false)
                tvAddRecipeTitle.text = if (isChefOrAdminRole()) {
                    getString(R.string.edit_chef_menu_header_title)
                } else {
                    getString(R.string.edit_recipe_header_title)
                }
            } else {
                switchTab(aiScanActive = initialTab != TAB_MANUAL)
            }
        } else {
            switchTab(aiScanActive = initialTab != TAB_MANUAL)
        }

        // Incoming Intent extras from SmartAssistantActivity
        intent.getStringExtra(EXTRA_AUTO_SCAN_URI)?.let { uriString ->
            val autoUri = uriString.toUri()
            switchTab(aiScanActive = true)
            enqueueAndScanPhotos(listOf(autoUri))
        }

        intent.getStringExtra(EXTRA_AUTO_SCAN_PDF_URI)?.let { uriString ->
            switchTab(aiScanActive = true)
            processPdfFoodBookAsync(uriString.toUri())
        }
    }

    override fun onDestroy() {
        activeScanCancelled.set(true)
        activeScanJob?.cancel()
        super.onDestroy()
    }

    private fun isChefOrAdminRole(): Boolean {
        return currentRole == UserPreferencesManager.ROLE_CHEF ||
            currentRole == UserPreferencesManager.ROLE_ADMIN
    }

    private fun bindViews() {
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        tvAddRecipeTitle = findViewById(R.id.tvAddRecipeTitle)
        tvAddRecipeSubtitle = findViewById(R.id.tvAddRecipeSubtitle)
        btnTabAiScan = findViewById(R.id.btnTabAiScan)
        btnTabManualEntry = findViewById(R.id.btnTabManualEntry)
        layoutAiScanMode = findViewById(R.id.layoutAiScanMode)
        layoutManualEntryMode = findViewById(R.id.layoutManualEntryMode)

        // Page 1: AI Scan
        btnScanCamera = findViewById(R.id.btnScanCamera)
        btnPickGallery = findViewById(R.id.btnPickGallery)
        llMultiPhotoStripContainer = findViewById(R.id.llMultiPhotoStripContainer)
        tvSelectedPhotosLabel = findViewById(R.id.tvSelectedPhotosLabel)
        tvClearSelectedPhotos = findViewById(R.id.tvClearSelectedPhotos)
        rvSelectedPhotosStrip = findViewById(R.id.rvSelectedPhotosStrip)
        btnImportPdfBook = findViewById(R.id.btnImportPdfBook)
        cardAiScanProgress = findViewById(R.id.cardAiScanProgress)
        pbAiScanSpinner = findViewById(R.id.pbAiScanSpinner)
        tvAiScanProgressStatus = findViewById(R.id.tvAiScanProgressStatus)
        tvCancelAiScan = findViewById(R.id.tvCancelAiScan)
        pbAiScanLinear = findViewById(R.id.pbAiScanLinear)
        llAiExtractedResults = findViewById(R.id.llAiExtractedResults)
        tvExtractedSourceSummary = findViewById(R.id.tvExtractedSourceSummary)
        tvAiExtractedHeader = findViewById(R.id.tvAiExtractedHeader)
        tvToggleSelectAll = findViewById(R.id.tvToggleSelectAll)
        rvAiExtractedMenus = findViewById(R.id.rvAiExtractedMenus)
        tvAiPublishTitle = findViewById(R.id.tvAiPublishTitle)
        tvAiPublishSubtitle = findViewById(R.id.tvAiPublishSubtitle)
        switchAiPublishToLibrary = findViewById(R.id.switchAiPublishToLibrary)
        btnSaveAllExtracted = findViewById(R.id.btnSaveAllExtracted)

        // Page 2: Manual Entry
        cardManualPhotoPicker = findViewById(R.id.cardManualPhotoPicker)
        llManualPhotoPlaceholder = findViewById(R.id.llManualPhotoPlaceholder)
        cardManualPhotoClip = findViewById(R.id.cardManualPhotoClip)
        ivFoodPreview = findViewById(R.id.ivFoodPreview)
        tvManualChangePhotoPill = findViewById(R.id.tvManualChangePhotoPill)
        etTitle = findViewById(R.id.etRecipeTitle)
        actvCategory = findViewById(R.id.actvCategory)
        actvCountryOrigin = findViewById(R.id.actvCountryOrigin)
        etPrepTime = findViewById(R.id.etPrepTime)
        etCalories = findViewById(R.id.etCalories)
        etDescription = findViewById(R.id.etDescription)
        etIngredients = findViewById(R.id.etIngredients)
        etSteps = findViewById(R.id.etSteps)
        tvManualPublishTitle = findViewById(R.id.tvManualPublishTitle)
        tvManualPublishSubtitle = findViewById(R.id.tvManualPublishSubtitle)
        switchPublishToLibrary = findViewById(R.id.switchPublishToLibrary)
        btnSaveRecipe = findViewById(R.id.btnSaveRecipe)
    }

    private fun setupRoleAwarePublishControls() {
        val isChef = isChefOrAdminRole()
        tvAddRecipeTitle.text = getString(
            if (isChef) R.string.create_chef_menu_header_title else R.string.add_recipe_header_title
        )
        val titleRes = if (isChef) R.string.toggle_publish_chef_title else R.string.toggle_share_community_title
        val subRes = if (isChef) R.string.toggle_publish_chef_sub else R.string.toggle_share_community_sub

        tvAiPublishTitle.setText(titleRes)
        tvAiPublishSubtitle.setText(subRes)
        tvManualPublishTitle.setText(titleRes)
        tvManualPublishSubtitle.setText(subRes)

        isSyncingPublishSwitch = true
        switchPublishToLibrary.isChecked = isChef
        switchAiPublishToLibrary.isChecked = isChef
        isSyncingPublishSwitch = false

        switchPublishToLibrary.setOnCheckedChangeListener { _, isChecked ->
            if (!isSyncingPublishSwitch) {
                isSyncingPublishSwitch = true
                switchAiPublishToLibrary.isChecked = isChecked
                isSyncingPublishSwitch = false
                updateSaveCtaLabels()
            }
        }
        switchAiPublishToLibrary.setOnCheckedChangeListener { _, isChecked ->
            if (!isSyncingPublishSwitch) {
                isSyncingPublishSwitch = true
                switchPublishToLibrary.isChecked = isChecked
                isSyncingPublishSwitch = false
                updateSaveCtaLabels()
            }
        }
        updateSaveCtaLabels()
    }

    private fun updateSaveCtaLabels() {
        val publishEnabled = switchPublishToLibrary.isChecked
        btnSaveRecipe.text = when {
            isChefOrAdminRole() && publishEnabled -> getString(R.string.btn_publish_chef_menu)
            isChefOrAdminRole() -> getString(R.string.btn_save_chef_draft)
            publishEnabled -> getString(R.string.btn_save_and_share_recipe)
            else -> getString(R.string.btn_save_recipe_clean)
        }
        if (extractedItems.isNotEmpty()) {
            val selectedCount = extractedItems.count { it.isSelected }
            btnSaveAllExtracted.text = when {
                isChefOrAdminRole() && publishEnabled ->
                    getString(R.string.btn_publish_selected_chef_menus, selectedCount)
                publishEnabled ->
                    getString(R.string.btn_share_selected_community_recipes, selectedCount)
                else ->
                    getString(R.string.btn_save_selected_recipes, selectedCount)
            }
        }
    }

    private fun setupSegmentedTabs() {
        btnTabAiScan.setOnClickListener { switchTab(aiScanActive = true) }
        btnTabManualEntry.setOnClickListener { switchTab(aiScanActive = false) }
    }

    private fun switchTab(aiScanActive: Boolean) {
        isAiScanTabActive = aiScanActive
        val primaryColor = ContextCompat.getColor(this, R.color.primary_color)
        val inactiveBg = ContextCompat.getColor(this, R.color.secondary_tint)
        val whiteColor = ContextCompat.getColor(this, R.color.white)

        if (aiScanActive) {
            layoutAiScanMode.visibility = View.VISIBLE
            layoutManualEntryMode.visibility = View.GONE
            tvAddRecipeSubtitle.setText(R.string.add_recipe_subtitle_ai_scan)

            btnTabAiScan.backgroundTintList = ColorStateList.valueOf(primaryColor)
            btnTabAiScan.setTextColor(whiteColor)
            btnTabManualEntry.backgroundTintList = ColorStateList.valueOf(inactiveBg)
            btnTabManualEntry.setTextColor(primaryColor)
        } else {
            layoutAiScanMode.visibility = View.GONE
            layoutManualEntryMode.visibility = View.VISIBLE
            tvAddRecipeSubtitle.setText(R.string.add_recipe_subtitle_manual)

            btnTabManualEntry.backgroundTintList = ColorStateList.valueOf(primaryColor)
            btnTabManualEntry.setTextColor(whiteColor)
            btnTabAiScan.backgroundTintList = ColorStateList.valueOf(inactiveBg)
            btnTabAiScan.setTextColor(primaryColor)
        }
        btnTabAiScan.invalidate()
        btnTabManualEntry.invalidate()
    }

    // =========================================================================
    // PAGE 1: AI SCAN (PDF / MULTI-IMAGE) SETUP & INTERACTIONS
    // =========================================================================

    private fun setupAiScanWorkspace() {
        // Horizontal Multi-Photo Strip
        rvSelectedPhotosStrip.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        selectedPhotosAdapter = SelectedPhotosAdapter(
            photos = selectedPhotoUris,
            onRemovePhoto = { uri -> removeSelectedPhotoAndLinkedItems(uri) },
            onAddMoreClick = { showAddMorePhotosChooser() }
        )
        rvSelectedPhotosStrip.adapter = selectedPhotosAdapter

        // Inline AI Extracted Menus List
        rvAiExtractedMenus.layoutManager = LinearLayoutManager(this)
        extractedMenusAdapter = ExtractedMenusAdapter(
            items = extractedItems,
            onSelectionToggled = { updateExtractedHeaderAndCta() },
            onRenameClick = { pos -> showRenameExtractedDialog(pos) },
            onCategoryClick = { pos -> showCategoryPickerForExtractedItem(pos) },
            onEditInManualClick = { item -> loadExtractedIntoManualTab(item) }
        )
        rvAiExtractedMenus.adapter = extractedMenusAdapter

        btnScanCamera.setOnClickListener {
            activePhotoTarget = PhotoPickerTarget.AI_SCAN_BATCH
            requestCameraOrLaunch()
        }

        btnPickGallery.setOnClickListener {
            activePhotoTarget = PhotoPickerTarget.AI_SCAN_BATCH
            launchMultiPhotoPicker()
        }

        tvClearSelectedPhotos.setOnClickListener {
            clearPhotoBatchAndLinkedResults()
        }

        btnImportPdfBook.setOnClickListener {
            uploadPdfLauncher.launch("application/pdf")
        }

        tvCancelAiScan.setOnClickListener {
            activeScanCancelled.set(true)
            activeScanJob?.cancel()
            hideAiProgressCard()
            Toast.makeText(this, "Scan cancelled", Toast.LENGTH_SHORT).show()
        }

        tvToggleSelectAll.setOnClickListener {
            if (extractedItems.isEmpty()) return@setOnClickListener
            val allSelected = extractedItems.all { it.isSelected }
            val nextState = !allSelected
            extractedItems.forEach { it.isSelected = nextState }
            extractedMenusAdapter.notifyDataSetChanged()
            updateExtractedHeaderAndCta()
        }

        btnSaveAllExtracted.setOnClickListener {
            saveSelectedExtractedRecipes()
        }
    }

    private fun launchMultiPhotoPicker() {
        try {
            pickMultipleGalleryLauncher.launch("image/*")
        } catch (_: Throwable) {
            // Safe fallback to single image picker on rare devices
            pickSingleGalleryLauncher.launch("image/*")
        }
    }

    private fun showAddMorePhotosChooser() {
        val options = arrayOf("📷 Take Another Photo", "🖼️ Choose More from Gallery")
        MaterialAlertDialogBuilder(this)
            .setTitle("Add More Photos")
            .setItems(options) { _, which ->
                activePhotoTarget = PhotoPickerTarget.AI_SCAN_BATCH
                if (which == 0) {
                    requestCameraOrLaunch()
                } else {
                    launchMultiPhotoPicker()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun updateSelectedPhotosStripUi() {
        if (selectedPhotoUris.isEmpty()) {
            llMultiPhotoStripContainer.visibility = View.GONE
        } else {
            llMultiPhotoStripContainer.visibility = View.VISIBLE
            tvSelectedPhotosLabel.text = getString(R.string.selected_photos_label, selectedPhotoUris.size)
        }
        selectedPhotosAdapter.notifyDataSetChanged()
    }

    private fun removeSelectedPhotoAndLinkedItems(uri: Uri) {
        val uriStr = uri.toString()
        selectedPhotoUris.remove(uri)
        extractedItems.removeAll { it.sourcePhotoUri == uriStr }
        updateSelectedPhotosStripUi()
        extractedMenusAdapter.notifyDataSetChanged()
        updateExtractedHeaderAndCta()
    }

    private fun clearPhotoBatchAndLinkedResults() {
        val photoSet = selectedPhotoUris.map { it.toString() }.toSet()
        selectedPhotoUris.clear()
        extractedItems.removeAll { it.sourcePhotoUri != null && it.sourcePhotoUri in photoSet }
        if (extractedItems.isEmpty()) {
            tvExtractedSourceSummary.visibility = View.GONE
        }
        updateSelectedPhotosStripUi()
        extractedMenusAdapter.notifyDataSetChanged()
        updateExtractedHeaderAndCta()
    }

    private fun showAiProgressCard(statusText: String, indeterminate: Boolean = true, maxVal: Int = 100, progressVal: Int = 0) {
        cardAiScanProgress.visibility = View.VISIBLE
        tvAiScanProgressStatus.text = statusText
        pbAiScanLinear.isIndeterminate = indeterminate
        if (!indeterminate) {
            pbAiScanLinear.max = maxVal.coerceAtLeast(1)
            pbAiScanLinear.progress = progressVal.coerceIn(0, pbAiScanLinear.max)
        }
    }

    private fun hideAiProgressCard() {
        cardAiScanProgress.visibility = View.GONE
    }

    private fun updateExtractedHeaderAndCta() {
        if (extractedItems.isEmpty()) {
            llAiExtractedResults.visibility = View.GONE
            return
        }
        llAiExtractedResults.visibility = View.VISIBLE
        val total = extractedItems.size
        val selectedCount = extractedItems.count { it.isSelected }
        tvAiExtractedHeader.text = getString(R.string.ai_extracted_menus_header, total)
        tvToggleSelectAll.text = getString(
            if (selectedCount == total) R.string.btn_deselect_all else R.string.btn_select_all
        )
        btnSaveAllExtracted.isEnabled = selectedCount > 0
        btnSaveAllExtracted.alpha = if (selectedCount > 0) 1f else 0.55f
        updateSaveCtaLabels()
    }

    private fun showRenameExtractedDialog(position: Int) {
        if (position !in extractedItems.indices) return
        val item = extractedItems[position]
        val input = EditText(this).apply {
            setText(item.recipe.title)
            setSelection(text.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            hint = getString(R.string.hint_menu_title)
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.btn_rename_extracted)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val newTitle = input.text.toString().trim()
                if (newTitle.isNotEmpty()) {
                    item.recipe = item.recipe.copy(title = newTitle)
                    extractedMenusAdapter.notifyItemChanged(position)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showCategoryPickerForExtractedItem(position: Int) {
        if (position !in extractedItems.indices) return
        val targetItem = extractedItems[position]
        val categoriesList = RecipeRepository.getAllCategories(this)
        val options = (categoriesList + CREATE_NEW_CATEGORY_OPTION).toTypedArray()
        val currentIdx = categoriesList.indexOfFirst {
            it.equals(targetItem.recipe.category, ignoreCase = true)
        }.coerceAtLeast(0)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_teach_ai_category_title)
            .setSingleChoiceItems(options, currentIdx) { dialog, which ->
                val picked = options[which]
                dialog.dismiss()
                if (picked == CREATE_NEW_CATEGORY_OPTION) {
                    promptCreateNewCategory { createdName ->
                        applyCategoryCorrectionToExtractedItem(position, createdName)
                    }
                } else {
                    applyCategoryCorrectionToExtractedItem(position, picked)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun applyCategoryCorrectionToExtractedItem(position: Int, newCategory: String) {
        if (position !in extractedItems.indices) return
        val targetItem = extractedItems[position]
        val oldCategory = targetItem.recipe.category
        if (newCategory.equals(oldCategory, ignoreCase = true)) return

        val updated = targetItem.recipe.copy(category = newCategory)
        targetItem.recipe = updated
        manuallyCorrectedIds.add(updated.id)
        extractedMenusAdapter.notifyItemChanged(position)

        // Teach on-device AI immediately from this dish's ingredients + photo labels
        SmartCategoryLearner.learnUserCorrection(
            context = this,
            title = updated.title,
            ingredients = updated.ingredients,
            photoLabels = targetItem.photoLabels,
            correctCategory = newCategory,
            wrongCategory = oldCategory
        )

        // Re-validate remaining uncorrected dishes in this batch
        var revalidatedCount = 0
        for (i in extractedItems.indices) {
            val item = extractedItems[i]
            if (item.recipe.id in manuallyCorrectedIds) continue
            val rePred = SmartCategoryLearner.classify(
                context = this,
                title = item.recipe.title,
                ingredients = item.recipe.ingredients,
                photoLabels = item.photoLabels,
                steps = item.recipe.steps
            )
            if (!rePred.category.equals(item.recipe.category, ignoreCase = true)) {
                item.recipe = item.recipe.copy(category = rePred.category)
                extractedMenusAdapter.notifyItemChanged(i)
                revalidatedCount++
            }
        }

        val msg = if (revalidatedCount > 0) {
            getString(R.string.toast_ai_learned_batch_revalidated, newCategory, revalidatedCount)
        } else {
            getString(R.string.toast_ai_learned_category, newCategory)
        }
        AppNotificationBanner.show(mainScrollView, msg)
    }

    private fun loadExtractedIntoManualTab(item: ExtractedMenuItem) {
        loadRecipeIntoManualForm(item.recipe, item.photoLabels)
        switchTab(aiScanActive = false)
        mainScrollView.post { mainScrollView.smoothScrollTo(0, 0) }
    }

    private fun saveSelectedExtractedRecipes() {
        val selected = extractedItems.filter { it.isSelected }
        if (selected.isEmpty()) {
            Toast.makeText(this, "Please select at least 1 recipe to save", Toast.LENGTH_SHORT).show()
            return
        }

        val shouldPublish = switchAiPublishToLibrary.isChecked
        val verifiedUser = FirebaseAuthHelper.currentVerifiedUser()
        val authorUid = verifiedUser?.uid.orEmpty()
        val authorAvatar = UserPreferencesManager.getProfileDetails(this).photoBase64
        val publishAsChef = isChefOrAdminRole()

        btnSaveAllExtracted.isEnabled = false
        lifecycleScope.launch {
            val savedRecipes = mutableListOf<Recipe>()
            var publishedCount = 0
            var lastPublishErr: String? = null

            for (item in selected) {
                val base64Photo = if (shouldPublish && verifiedUser != null) {
                    withContext(Dispatchers.IO) {
                        ProfilePhotoCodec.encodeRecipeImageToBase64(this@AddRecipeActivity, item.recipe.imageUri)
                    }.orEmpty()
                } else {
                    item.recipe.photoBase64
                }

                val targetSource = when {
                    shouldPublish && verifiedUser != null && publishAsChef -> FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY
                    shouldPublish && verifiedUser != null -> FirebaseCloudSyncManager.SOURCE_COMMUNITY_LIBRARY
                    else -> item.recipe.librarySource
                }

                val recipeToSave = item.recipe.copy(
                    isSaved = true,
                    chefName = RecipeRepository.getUserName(this@AddRecipeActivity),
                    authorUid = authorUid.ifBlank { item.recipe.authorUid },
                    authorRole = currentRole,
                    authorAvatarBase64 = authorAvatar,
                    photoBase64 = base64Photo,
                    librarySource = targetSource
                )
                RecipeRepository.ensureCategoryRegistered(this@AddRecipeActivity, recipeToSave.category)
                RecipeRepository.addOrUpdateRecipe(this@AddRecipeActivity, recipeToSave)
                SmartCategoryLearner.learnFromSavedRecipe(
                    context = this@AddRecipeActivity,
                    title = recipeToSave.title,
                    ingredients = recipeToSave.ingredients,
                    photoLabels = item.photoLabels,
                    chosenCategory = recipeToSave.category,
                    aiSuggestedCategory = item.aiSuggestedCategory
                )

                if (shouldPublish && verifiedUser != null) {
                    val pubResult = withContext(Dispatchers.IO) {
                        if (publishAsChef) {
                            FirebaseCloudSyncManager.publishPublicRecipe(this@AddRecipeActivity, recipeToSave, base64Photo)
                        } else {
                            FirebaseCloudSyncManager.publishCommunityRecipe(this@AddRecipeActivity, recipeToSave, base64Photo)
                        }
                    }
                    if (pubResult.isSuccess) {
                        publishedCount++
                    } else {
                        lastPublishErr = pubResult.exceptionOrNull()?.message
                    }
                }
                savedRecipes.add(recipeToSave)
            }

            if (!isUiAlive()) return@launch
            btnSaveAllExtracted.isEnabled = true

            val publishSuffix = when {
                !shouldPublish -> ""
                verifiedUser == null -> " (Log in to publish online)"
                publishedCount > 0 && publishAsChef -> " & published $publishedCount to Chef Library 👨‍🍳"
                publishedCount > 0 -> " & shared $publishedCount to User Share Library 🤝"
                lastPublishErr != null -> " (Online publish failed: $lastPublishErr)"
                else -> ""
            }

            if (savedRecipes.size == 1) {
                val single = savedRecipes.first()
                Toast.makeText(
                    this@AddRecipeActivity,
                    "Saved \"${single.title}\"$publishSuffix",
                    Toast.LENGTH_LONG
                ).show()
                val detailIntent = Intent(this@AddRecipeActivity, RecipeDetailActivity::class.java).apply {
                    putExtra("RECIPE_ID", single.id)
                    putExtra("RECIPE_TITLE", single.title)
                    putExtra("RECIPE_CATEGORY", single.category)
                }
                startActivity(detailIntent)
                finish()
            } else {
                Toast.makeText(
                    this@AddRecipeActivity,
                    getString(R.string.toast_batch_imported, savedRecipes.size) + publishSuffix,
                    Toast.LENGTH_LONG
                ).show()
                startActivity(Intent(this@AddRecipeActivity, SavedActivity::class.java))
                finish()
            }
        }
    }

    // =========================================================================
    // MULTI-IMAGE AI EXTRACTION PIPELINE
    // =========================================================================

    private fun enqueueAndScanPhotos(sourceUris: List<Uri>) {
        if (sourceUris.isEmpty()) return

        activeScanCancelled.set(false)
        activeScanJob?.cancel()

        val cancelledFlag = AtomicBoolean(false)
        activeScanCancelled = cancelledFlag

        activeScanJob = lifecycleScope.launch {
            val total = sourceUris.size
            showAiProgressCard(
                statusText = getString(R.string.ai_scan_photo_progress, 1, total),
                indeterminate = false,
                maxVal = total,
                progressVal = 0
            )

            val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val imageLabeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
            var extractedInThisBatch = 0

            for ((index, rawUri) in sourceUris.withIndex()) {
                if (cancelledFlag.get() || !isUiAlive()) break

                showAiProgressCard(
                    statusText = getString(R.string.ai_scan_photo_progress, index + 1, total),
                    indeterminate = false,
                    maxVal = total,
                    progressVal = index
                )

                val originalDisplayName = queryFileDisplayName(rawUri)
                val permanentUri = withContext(Dispatchers.IO) {
                    copyImageToPermanentStorage(rawUri, "batch_${index}")
                } ?: rawUri

                if (!selectedPhotoUris.any { it.toString() == permanentUri.toString() }) {
                    selectedPhotoUris.add(permanentUri)
                    updateSelectedPhotosStripUi()
                }

                val newItems = withContext(Dispatchers.IO) {
                    extractRecipesFromSingleImage(
                        imageUri = permanentUri,
                        originalDisplayName = originalDisplayName,
                        textRecognizer = textRecognizer,
                        imageLabeler = imageLabeler
                    )
                }

                if (cancelledFlag.get() || !isUiAlive()) break

                if (newItems.isNotEmpty()) {
                    val startPos = extractedItems.size
                    extractedItems.addAll(newItems)
                    extractedInThisBatch += newItems.size
                    extractedMenusAdapter.notifyItemRangeInserted(startPos, newItems.size)
                    updateExtractedHeaderAndCta()
                }

                showAiProgressCard(
                    statusText = getString(R.string.ai_scan_photo_progress, index + 1, total),
                    indeterminate = false,
                    maxVal = total,
                    progressVal = index + 1
                )
            }

            if (!isUiAlive()) return@launch
            hideAiProgressCard()

            if (!cancelledFlag.get()) {
                if (extractedItems.isNotEmpty()) {
                    tvExtractedSourceSummary.visibility = View.VISIBLE
                    tvExtractedSourceSummary.text = getString(
                        R.string.ai_photo_batch_summary,
                        extractedItems.size,
                        selectedPhotoUris.size.coerceAtLeast(total)
                    )
                    updateExtractedHeaderAndCta()
                    AppNotificationBanner.show(
                        rootView = mainScrollView,
                        title = "AI Scan Complete ✨",
                        message = "Extracted $extractedInThisBatch recipe(s) ready to review & save."
                    )
                } else {
                    Toast.makeText(
                        this@AddRecipeActivity,
                        "Could not read recipe from selected photo(s). Try clearer lighting or Manual Entry.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun extractRecipesFromSingleImage(
        imageUri: Uri,
        originalDisplayName: String?,
        textRecognizer: TextRecognizer,
        imageLabeler: ImageLabeler
    ): List<ExtractedMenuItem> {
        val inputImage = try {
            InputImage.fromFilePath(applicationContext, imageUri)
        } catch (_: Throwable) {
            return emptyList()
        }

        val visionText = try {
            Tasks.await(textRecognizer.process(inputImage))
        } catch (_: Throwable) {
            null
        }

        val labels = try {
            Tasks.await(imageLabeler.process(inputImage))
        } catch (_: Throwable) {
            emptyList()
        }

        val sortedLabels = labels.sortedByDescending { it.confidence }
        val labelPairs = sortedLabels.map { it.text to it.confidence }
        val detectedLower = sortedLabels.map { it.text.lowercase() }
        val bestFoodLabel = sortedLabels
            .firstOrNull { it.text.lowercase() !in genericLabels }
            ?.text
            ?: sortedLabels.firstOrNull()?.text

        val rawOcrText = visionText?.text?.trim().orEmpty()
        val ocrLines = visionText?.textBlocks
            ?.flatMap { it.lines }
            ?.map { it.text.trim() }
            ?.filter { it.length >= 2 }
            .orEmpty()

        val chefName = RecipeRepository.getUserName(this)
        val uriString = imageUri.toString()

        // Path A: Printed menu, recipe card, or cookbook page photo (has meaningful text)
        if (rawOcrText.length >= 25 && ocrLines.size >= 2) {
            val parsedDishes = mutableListOf<ParsedCookbookDish>()
            val seenKeys = mutableSetOf<String>()

            fun addUnique(dishes: List<ParsedCookbookDish>) {
                for (d in dishes) {
                    val key = CookbookPdfParser.normalizeTitleKey(d.title)
                    if (key.length >= 2 && seenKeys.add(key)) {
                        parsedDishes.add(d)
                    }
                }
            }

            addUnique(CookbookPdfParser.parseSingleMenuPage(rawOcrText, 0, null))
            addUnique(CookbookPdfParser.parseFlexibleCookbookPages(listOf(rawOcrText), null))

            // Optional Offline LLM rescue if OCR found rich text but regex parser missed it
            if (parsedDishes.isEmpty() && rawOcrText.length >= 50 && LocalGemmaChefEngine.isReady()) {
                val aiDishes = try {
                    runBlocking {
                        LocalGemmaChefEngine.extractDishesFromPdfPageWithOfflineAi(
                            context = this@AddRecipeActivity,
                            pageText = rawOcrText,
                            pageIndex = 0,
                            bookDefaultCountry = null
                        )
                    }
                } catch (_: Throwable) {
                    emptyList()
                }
                addUnique(aiDishes)
            }

            if (parsedDishes.isNotEmpty()) {
                return parsedDishes.map { dish ->
                    val prediction = SmartCategoryLearner.classify(
                        context = this,
                        title = dish.title,
                        ingredients = dish.ingredients,
                        photoLabels = labelPairs,
                        steps = dish.steps
                    )
                    val category = prediction.category
                    val country = CookbookPdfParser.determineCountry(
                        titleLower = dish.title.lowercase(),
                        bodyLower = (dish.ingredients.joinToString(" ") + " " + rawOcrText).lowercase(),
                        detectedLabels = detectedLower,
                        category = category
                    )
                    SmartCategoryLearner.autoLearnIfHighConfidence(
                        context = this,
                        title = dish.title,
                        ingredients = dish.ingredients,
                        photoLabels = labelPairs,
                        prediction = prediction
                    )
                    val recipe = Recipe(
                        id = UUID.randomUUID().toString(),
                        title = dish.title,
                        category = category,
                        country = country,
                        prepTime = dish.prepTime.ifBlank { "20 min" },
                        calories = dish.calories.ifBlank { "350 kcal" },
                        chefName = chefName,
                        description = dish.description.ifBlank {
                            "Extracted from menu photo ($category • $country)."
                        },
                        ingredients = dish.ingredients.ifEmpty {
                            getSuggestedIngredientsForCategory(category).split("\n")
                        },
                        steps = dish.steps.ifEmpty {
                            listOf("Prepare all ingredients and cook according to the scanned menu.")
                        },
                        imageUri = uriString,
                        drawableResId = null,
                        isSaved = true
                    )
                    ExtractedMenuItem(
                        recipe = recipe,
                        isSelected = true,
                        photoLabels = labelPairs,
                        sourcePhotoUri = uriString,
                        aiSuggestedCategory = category
                    )
                }
            }

            // Fallback structured OCR split for casual menu cards / handwritten notes
            val inferredTitle = ocrLines.firstOrNull { line ->
                line.length in 3..65 && !line.first().isDigit()
            } ?: ocrLines.firstOrNull() ?: inferFriendlyTitleFromFilename(originalDisplayName) ?: bestFoodLabel ?: "Scanned Menu"

            val remainingLines = ocrLines.filterNot { it == inferredTitle }
            val stepRegex = Regex("""(?i)^(\d+[.)]|step\s*\d+|heat|mix|stir|cook|bake|fry|boil|simmer|add|pour|serve|chop|slice|blend|combine|whisk|grill|roast|steam|tumis|goreng|rebus|masak)\b.*""")
            val extractedSteps = remainingLines.filter { stepRegex.matches(it) }
                .map { it.replace(Regex("""^\d+[.)]\s*"""), "").trim() }
                .filter { it.isNotEmpty() }
            val extractedIngredients = remainingLines.filterNot { stepRegex.matches(it) }
                .filter { it.length >= 2 }

            val prediction = SmartCategoryLearner.classify(
                context = this,
                title = inferredTitle,
                ingredients = extractedIngredients,
                photoLabels = labelPairs,
                steps = extractedSteps
            )
            val category = prediction.category
            val country = CookbookPdfParser.determineCountry(
                titleLower = inferredTitle.lowercase(),
                bodyLower = rawOcrText.lowercase(),
                detectedLabels = detectedLower,
                category = category
            )
            val recipe = Recipe(
                id = UUID.randomUUID().toString(),
                title = inferredTitle,
                category = category,
                country = country,
                prepTime = "20 min",
                calories = "350 kcal",
                chefName = chefName,
                description = "Scanned from menu photo ($category • $country).",
                ingredients = extractedIngredients.ifEmpty {
                    getSuggestedIngredientsForCategory(category).split("\n")
                },
                steps = extractedSteps.ifEmpty {
                    listOf("Prepare all ingredients and cook to taste.")
                },
                imageUri = uriString,
                drawableResId = null,
                isSaved = true
            )
            return listOf(
                ExtractedMenuItem(
                    recipe = recipe,
                    isSelected = true,
                    photoLabels = labelPairs,
                    sourcePhotoUri = uriString,
                    aiSuggestedCategory = category
                )
            )
        }

        // Path B: Plated dish photo with no/minimal text -> ML Kit Image Labeling + Filename hint
        val filenameTitle = inferFriendlyTitleFromFilename(originalDisplayName)
        val dishTitle = filenameTitle
            ?: bestFoodLabel?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
            ?: "Scanned Dish"

        val prediction = SmartCategoryLearner.classify(
            context = this,
            title = dishTitle,
            ingredients = emptyList(),
            photoLabels = labelPairs
        )
        val category = prediction.category
        val country = CookbookPdfParser.determineCountry(
            titleLower = (dishTitle + " " + bestFoodLabel.orEmpty()).lowercase(),
            bodyLower = rawOcrText.lowercase(),
            detectedLabels = detectedLower,
            category = category
        )

        SmartCategoryLearner.autoLearnIfHighConfidence(
            context = this,
            title = dishTitle,
            ingredients = emptyList(),
            photoLabels = labelPairs,
            prediction = prediction
        )

        val starterIngredients = getSuggestedIngredientsForCategory(category).split("\n")
        val starterSteps = listOf(
            "Prepare and portion all fresh ingredients for $dishTitle.",
            "Cook over medium heat until aromatic and cooked through, seasoning to taste.",
            "Plate warm and serve fresh."
        )

        val recipe = Recipe(
            id = UUID.randomUUID().toString(),
            title = dishTitle,
            category = category,
            country = country,
            prepTime = "20 min",
            calories = "360 kcal",
            chefName = chefName,
            description = getString(R.string.ai_detected_description, dishTitle),
            ingredients = starterIngredients,
            steps = starterSteps,
            imageUri = uriString,
            drawableResId = null,
            isSaved = true
        )

        return listOf(
            ExtractedMenuItem(
                recipe = recipe,
                isSelected = true,
                photoLabels = labelPairs,
                sourcePhotoUri = uriString,
                aiSuggestedCategory = category
            )
        )
    }

    private fun queryFileDisplayName(uri: Uri): String? {
        return try {
            if (uri.scheme == "file") {
                File(uri.path.orEmpty()).name
            } else {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun inferFriendlyTitleFromFilename(displayName: String?): String? {
        if (displayName.isNullOrBlank()) return null
        val base = displayName.substringBeforeLast('.').trim()
        val lower = base.lowercase()
        val genericPrefixes = listOf(
            "img", "pxl", "dsc", "dcim", "photo", "image", "picture",
            "screenshot", "whatsapp", "upload_", "menu_", "batch_", "manual_", "cb_", "pdf_"
        )
        if (base.length < 3 || genericPrefixes.any { lower.startsWith(it) }) return null
        val cleaned = base.replace(Regex("""[_\-]+"""), " ")
            .replace(Regex("""\b\d{4,}\b"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.length < 3 || cleaned.none { it.isLetter() }) return null
        return cleaned.split(" ").joinToString(" ") { word ->
            word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        }
    }

    // =========================================================================
    // PAGE 2: MANUAL ENTRY WORKSPACE
    // =========================================================================

    private fun setupManualEntryWorkspace() {
        refreshManualCategoryDropdown()

        val countryAdapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, countries)
        actvCountryOrigin.setAdapter(countryAdapter)
        actvCountryOrigin.setText(countries.first(), false)
        actvCountryOrigin.setOnClickListener { actvCountryOrigin.showDropDown() }

        cardManualPhotoPicker.setOnClickListener {
            showManualPhotoChooserDialog()
        }

        btnSaveRecipe.setOnClickListener {
            saveManualOrScannedRecipe()
        }
    }

    private fun refreshManualCategoryDropdown(selectCategory: String? = null) {
        val currentCategories = RecipeRepository.getAllCategories(this)
        val options = currentCategories + CREATE_NEW_CATEGORY_OPTION
        val adapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, options)
        actvCategory.setAdapter(adapter)
        val targetText = selectCategory
            ?: actvCategory.text?.toString()?.takeIf { it.isNotBlank() && it != CREATE_NEW_CATEGORY_OPTION }
            ?: currentCategories.firstOrNull()
            ?: "Western"
        actvCategory.setText(targetText, false)
        actvCategory.setOnClickListener { actvCategory.showDropDown() }
        actvCategory.setOnItemClickListener { _, _, position, _ ->
            val picked = options.getOrNull(position) ?: return@setOnItemClickListener
            if (picked == CREATE_NEW_CATEGORY_OPTION) {
                actvCategory.setText(currentCategories.firstOrNull() ?: "Western", false)
                promptCreateNewCategory { createdName ->
                    refreshManualCategoryDropdown(selectCategory = createdName)
                }
            }
        }
    }

    private fun promptCreateNewCategory(onCreated: (String) -> Unit) {
        val input = EditText(this).apply {
            hint = getString(R.string.cat_dialog_name_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.cat_dialog_add_title)
            .setMessage(R.string.cat_dialog_helper)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val rawName = input.text.toString().trim()
                if (rawName.isNotEmpty()) {
                    val meta = CategoryAiDesigner.resolveOffline(rawName)
                    val correctedName = meta.suggestedCorrection ?: meta.name
                    val (savedName, _) = RecipeRepository.addOrUpdateCategory(
                        this,
                        meta.copy(name = correctedName)
                    )
                    AppNotificationBanner.show(
                        mainScrollView,
                        getString(R.string.cat_saved_added, savedName)
                    )
                    onCreated(savedName)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showManualPhotoChooserDialog() {
        val options = if (savedPhotoUri != null) {
            arrayOf("📷 Take Photo", "🖼️ Choose from Gallery", "🗑 Remove Photo")
        } else {
            arrayOf("📷 Take Photo", "🖼️ Choose from Gallery")
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Dish Photo")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        activePhotoTarget = PhotoPickerTarget.MANUAL_COVER
                        requestCameraOrLaunch()
                    }
                    1 -> {
                        activePhotoTarget = PhotoPickerTarget.MANUAL_COVER
                        pickSingleGalleryLauncher.launch("image/*")
                    }
                    2 -> clearManualCoverPhoto()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun applyManualCoverPhoto(imageUri: Uri) {
        savedPhotoUri = imageUri
        editingDrawableResId = null
        llManualPhotoPlaceholder.visibility = View.GONE
        cardManualPhotoClip.visibility = View.VISIBLE
        tvManualChangePhotoPill.visibility = View.VISIBLE
        ivFoodPreview.load(imageUri) {
            crossfade(true)
            placeholder(R.drawable.photo_salmon)
            error(R.drawable.photo_salmon)
        }
    }

    private fun clearManualCoverPhoto() {
        savedPhotoUri = null
        editingDrawableResId = null
        cardManualPhotoClip.visibility = View.GONE
        tvManualChangePhotoPill.visibility = View.GONE
        llManualPhotoPlaceholder.visibility = View.VISIBLE
    }

    private fun loadRecipeIntoManualForm(
        recipe: Recipe,
        photoLabels: List<Pair<String, Float>> = emptyList()
    ) {
        editingRecipeId = recipe.id
        editingDrawableResId = recipe.drawableResId
        editingPhotoBase64 = recipe.photoBase64
        lastAiSuggestedCategory = recipe.category
        lastScannedPhotoLabels = photoLabels

        etTitle.setText(recipe.title)
        refreshManualCategoryDropdown(selectCategory = recipe.category)
        actvCountryOrigin.setText(recipe.country.ifBlank { countries.first() }, false)
        etPrepTime.setText(recipe.prepTime)
        etCalories.setText(recipe.calories)
        etDescription.setText(recipe.description)
        etIngredients.setText(recipe.ingredients.joinToString("\n"))
        etSteps.setText(recipe.steps.joinToString("\n"))

        if (recipe.librarySource == FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY ||
            recipe.librarySource == FirebaseCloudSyncManager.SOURCE_COMMUNITY_LIBRARY
        ) {
            isSyncingPublishSwitch = true
            switchPublishToLibrary.isChecked = true
            switchAiPublishToLibrary.isChecked = true
            isSyncingPublishSwitch = false
            updateSaveCtaLabels()
        }

        val fallbackRes = RecipeRepository.getFallbackDrawableForRecipe(recipe.title, recipe.category)
        val uriStr = recipe.imageUri
        val decodedBase64 = ProfilePhotoCodec.decodeBase64ToBitmap(recipe.photoBase64)
        if (!uriStr.isNullOrEmpty()) {
            applyManualCoverPhoto(uriStr.toUri())
        } else if (decodedBase64 != null) {
            savedPhotoUri = null
            llManualPhotoPlaceholder.visibility = View.GONE
            cardManualPhotoClip.visibility = View.VISIBLE
            tvManualChangePhotoPill.visibility = View.VISIBLE
            ivFoodPreview.setImageBitmap(decodedBase64)
        } else if (recipe.drawableResId != null) {
            savedPhotoUri = null
            llManualPhotoPlaceholder.visibility = View.GONE
            cardManualPhotoClip.visibility = View.VISIBLE
            tvManualChangePhotoPill.visibility = View.VISIBLE
            ivFoodPreview.load(recipe.drawableResId ?: fallbackRes)
        } else {
            clearManualCoverPhoto()
        }

        val shortTitle = if (recipe.title.length > 34) "${recipe.title.take(33)}…" else recipe.title
        AppNotificationBanner.show(mainScrollView, "Loaded \"$shortTitle\" into Manual Entry for fine-tuning.")
    }

    private fun saveManualOrScannedRecipe() {
        val title = etTitle.text.toString().trim()
        if (title.isEmpty()) {
            etTitle.error = "Please enter a recipe title"
            etTitle.requestFocus()
            return
        }

        val category = actvCategory.text.toString()
            .takeIf { it.isNotBlank() && it != CREATE_NEW_CATEGORY_OPTION }
            ?: "Western"
        val rawIngredients = etIngredients.text.toString().trim()

        if (rawIngredients.isEmpty()) {
            showMissingIngredientsDialog(category, title)
            return
        }

        proceedWithManualSave(title, category)
    }

    private fun showMissingIngredientsDialog(category: String, title: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_missing_ingredients_title)
            .setIcon(R.drawable.ic_camera)
            .setMessage(getString(R.string.dialog_missing_ingredients_msg, category))
            .setPositiveButton(getString(R.string.btn_use_suggested_ingredients, category)) { _, _ ->
                val suggested = getSuggestedIngredientsForCategory(category)
                etIngredients.setText(suggested)
                proceedWithManualSave(title, category)
            }
            .setNegativeButton(R.string.btn_enter_ingredients) { _, _ ->
                etIngredients.error = "Please enter ingredients (one per line)"
                etIngredients.requestFocus()
            }
            .show()
    }

    private fun proceedWithManualSave(title: String, category: String) {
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

        RecipeRepository.ensureCategoryRegistered(this, category)

        val shouldPublish = switchPublishToLibrary.isChecked
        val verifiedUser = FirebaseAuthHelper.currentVerifiedUser()
        val publishAsChef = isChefOrAdminRole()
        val authorAvatar = UserPreferencesManager.getProfileDetails(this).photoBase64

        btnSaveRecipe.isEnabled = false
        lifecycleScope.launch {
            val encodedPhoto = if (shouldPublish && verifiedUser != null) {
                withContext(Dispatchers.IO) {
                    ProfilePhotoCodec.encodeRecipeImageToBase64(this@AddRecipeActivity, savedPhotoUri?.toString())
                }?.takeIf { it.isNotBlank() } ?: editingPhotoBase64
            } else {
                editingPhotoBase64
            }

            val librarySource = when {
                shouldPublish && verifiedUser != null && publishAsChef -> FirebaseCloudSyncManager.SOURCE_CHEF_LIBRARY
                shouldPublish && verifiedUser != null -> FirebaseCloudSyncManager.SOURCE_COMMUNITY_LIBRARY
                else -> ""
            }

            val newRecipe = Recipe(
                id = editingRecipeId ?: UUID.randomUUID().toString(),
                title = title,
                category = category,
                country = actvCountryOrigin.text.toString().ifBlank { countries.first() },
                prepTime = prepTime,
                calories = calories,
                chefName = RecipeRepository.getUserName(this@AddRecipeActivity),
                description = description,
                ingredients = ingredientsList,
                steps = stepsList,
                imageUri = savedPhotoUri?.toString(),
                drawableResId = if (savedPhotoUri == null && encodedPhoto.isBlank()) {
                    editingDrawableResId ?: RecipeRepository.getFallbackDrawableForRecipe(title, category)
                } else {
                    null
                },
                isSaved = true,
                authorUid = verifiedUser?.uid.orEmpty(),
                authorRole = currentRole,
                authorAvatarBase64 = authorAvatar,
                photoBase64 = encodedPhoto,
                librarySource = librarySource
            )

            RecipeRepository.addOrUpdateRecipe(this@AddRecipeActivity, newRecipe)

            SmartCategoryLearner.learnFromSavedRecipe(
                context = this@AddRecipeActivity,
                title = title,
                ingredients = ingredientsList,
                photoLabels = lastScannedPhotoLabels,
                chosenCategory = category,
                aiSuggestedCategory = lastAiSuggestedCategory
            )

            var publishNotice = ""
            if (shouldPublish) {
                if (verifiedUser == null) {
                    publishNotice = " (Log in to share online)"
                } else {
                    val pubRes = withContext(Dispatchers.IO) {
                        if (publishAsChef) {
                            FirebaseCloudSyncManager.publishPublicRecipe(this@AddRecipeActivity, newRecipe, encodedPhoto)
                        } else {
                            FirebaseCloudSyncManager.publishCommunityRecipe(this@AddRecipeActivity, newRecipe, encodedPhoto)
                        }
                    }
                    publishNotice = if (pubRes.isSuccess) {
                        if (publishAsChef) " & published to Chef Library 👨‍🍳" else " & shared to User Share Library 🤝"
                    } else {
                        " (Online publish failed: ${pubRes.exceptionOrNull()?.message ?: "try again"})"
                    }
                }
            }

            if (!isUiAlive()) return@launch
            btnSaveRecipe.isEnabled = true

            val shortTitle = if (title.length > 36) "${title.take(35)}…" else title
            Toast.makeText(this@AddRecipeActivity, "Saved \"$shortTitle\"$publishNotice", Toast.LENGTH_LONG).show()

            val intent = Intent(this@AddRecipeActivity, RecipeDetailActivity::class.java).apply {
                putExtra("RECIPE_ID", newRecipe.id)
                putExtra("RECIPE_TITLE", newRecipe.title)
                putExtra("RECIPE_CATEGORY", newRecipe.category)
            }
            startActivity(intent)
            finish()
        }
    }

    // =========================================================================
    // CAMERA & STORAGE HELPERS
    // =========================================================================

    private fun isUiAlive(): Boolean = !isFinishing && !isDestroyed

    private fun requestCameraOrLaunch() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            launchCamera()
        } else {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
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

    private fun copyImageToPermanentStorage(sourceUri: Uri, prefix: String): Uri? {
        return try {
            val photoDir = File(filesDir, "menu_photos").apply { if (!exists()) mkdirs() }
            if (sourceUri.scheme == "file") {
                val existing = File(sourceUri.path.orEmpty())
                if (existing.exists() && existing.parentFile?.absolutePath == photoDir.absolutePath) {
                    return sourceUri
                }
            }
            val destFile = File(photoDir, "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
            contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
            if (destFile.exists() && destFile.length() > 0L) Uri.fromFile(destFile) else null
        } catch (_: Throwable) {
            null
        }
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

    // =========================================================================
    // 3-STAGE HYBRID PDF COOKBOOK IMPORTER (INLINE PROGRESS + EXTRACTED LIST)
    // =========================================================================

    private fun processPdfFoodBookAsync(pdfUri: Uri) {
        activeScanCancelled.set(true)
        activeScanJob?.cancel()

        val isCancelled = AtomicBoolean(false)
        activeScanCancelled = isCancelled

        showAiProgressCard(
            statusText = getString(R.string.toast_pdf_analyzing),
            indeterminate = true
        )

        activeScanJob = lifecycleScope.launch(Dispatchers.IO) {
            processPdfFoodBook(pdfUri, isCancelled)
        }
    }

    @androidx.annotation.WorkerThread
    private fun processPdfFoodBook(
        pdfUri: Uri,
        isCancelled: AtomicBoolean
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
                    hideAiProgressCard()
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
            var offlineAiRescuedCount = 0
            var bookDefaultCountry: String? = null
            val pendingRendererFallbacks = mutableListOf<Pair<Int, Int>>()
            val foodLabeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
            val batchTimestamp = System.currentTimeMillis()

            fun runHybridCookbookExtraction(
                texts: List<String>,
                defaultCountry: String?,
                singlePageFallbackLimit: Int
            ): List<ParsedCookbookDish> {
                val merged = mutableListOf<ParsedCookbookDish>()
                val seenKeys = mutableSetOf<String>()
                val coveredPages = mutableSetOf<Int>()

                fun addUniqueDishes(dishes: List<ParsedCookbookDish>): Int {
                    var added = 0
                    for (dish in dishes) {
                        val key = CookbookPdfParser.normalizeTitleKey(dish.title)
                        if (key.length >= 2 && seenKeys.add(key)) {
                            merged.add(dish)
                            for (p in dish.startPageIndex.coerceAtLeast(0)..dish.endPageIndex.coerceAtLeast(dish.startPageIndex)) {
                                coveredPages.add(p)
                            }
                            added++
                        }
                    }
                    return added
                }

                // Stage 1: Classic cookbook parser
                if (texts.size == 1) {
                    addUniqueDishes(CookbookPdfParser.parseSingleMenuPage(texts.first(), 0, defaultCountry))
                } else {
                    addUniqueDishes(CookbookPdfParser.parseCookbookPages(texts))
                }

                // Stage 2: Flexible multi-recipe-per-page & multilingual parser
                addUniqueDishes(CookbookPdfParser.parseFlexibleCookbookPages(texts, defaultCountry))

                if (merged.isEmpty() && texts.size <= singlePageFallbackLimit) {
                    texts.forEachIndexed { idx, txt ->
                        addUniqueDishes(CookbookPdfParser.parseSingleMenuPage(txt, idx, defaultCountry))
                    }
                }

                // Stage 3: On-device Offline AI rescue
                val candidateAiPages = CookbookPdfParser.findCandidateRecipePagesForAi(texts, coveredPages)
                if (candidateAiPages.isNotEmpty() && LocalGemmaChefEngine.isOfflinePdfAiAvailable(this)) {
                    val maxAiPages = if (merged.isEmpty()) 20 else 10
                    val targetAiPages = candidateAiPages.take(maxAiPages)
                    runOnUiThread {
                        if (isUiAlive()) {
                            showAiProgressCard(
                                statusText = getString(R.string.pdf_progress_offline_ai, 1, targetAiPages.size, merged.size),
                                indeterminate = false,
                                maxVal = targetAiPages.size,
                                progressVal = 0
                            )
                        }
                    }
                    for ((aiIdx, pageIdx) in targetAiPages.withIndex()) {
                        if (isCancelled.get()) break
                        val aiDishes = try {
                            runBlocking {
                                LocalGemmaChefEngine.extractDishesFromPdfPageWithOfflineAi(
                                    context = this@AddRecipeActivity,
                                    pageText = texts[pageIdx],
                                    pageIndex = pageIdx,
                                    bookDefaultCountry = defaultCountry
                                )
                            }
                        } catch (_: Throwable) {
                            emptyList()
                        }
                        offlineAiRescuedCount += addUniqueDishes(aiDishes)
                        runOnUiThread {
                            if (isUiAlive()) {
                                showAiProgressCard(
                                    statusText = getString(R.string.pdf_progress_offline_ai, aiIdx + 1, targetAiPages.size, merged.size),
                                    indeterminate = false,
                                    maxVal = targetAiPages.size,
                                    progressVal = aiIdx + 1
                                )
                            }
                        }
                    }
                }

                return merged
            }

            var isGarbledText = false

            // Pass 1: Read all digital text pages & extract embedded food photos
            PDDocument.load(tempPdfFile).use { document ->
                val totalPages = document.numberOfPages
                totalPdfPages = totalPages
                if (totalPages == 0) {
                    runOnUiThread {
                        hideAiProgressCard()
                        if (isUiAlive()) Toast.makeText(this, R.string.toast_pdf_error, Toast.LENGTH_SHORT).show()
                    }
                    return
                }

                val stripper = PDFTextStripper().apply { sortByPosition = true }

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
                                showAiProgressCard(
                                    statusText = getString(R.string.pdf_progress_reading_pages, pageNumber, totalPages),
                                    indeterminate = false,
                                    maxVal = totalPages,
                                    progressVal = pageNumber
                                )
                            }
                        }
                    }
                }

                if (isCancelled.get()) return

                skippedStoryPages = pageTexts.count { CookbookPdfParser.isStoryOrEssayPage(it) }
                pagesWithDigitalText = pageTexts.count { it.trim().length > 25 }
                isGarbledText = CookbookPdfParser.isGarbledOrUnreadablePdfText(pageTexts)
                bookDefaultCountry = CookbookPdfParser.detectBookDefaultCountry(pageTexts)

                if (!isGarbledText &&
                    pagesWithDigitalText > 0 &&
                    (totalPages <= 3 || pagesWithDigitalText >= (totalPages * 0.15).toInt().coerceAtLeast(1))
                ) {
                    val parsedDishes = runHybridCookbookExtraction(
                        texts = pageTexts,
                        defaultCountry = bookDefaultCountry,
                        singlePageFallbackLimit = 5
                    )

                    if (parsedDishes.isNotEmpty()) {
                        val usedPhotoPages = mutableSetOf<Int>()
                        val checkedNoFoodPages = mutableSetOf<Int>()
                        val repeatedImageSignatures = mutableMapOf<String, Int>()

                        parsedDishes.forEachIndexed { idx, dish ->
                            if (isCancelled.get()) return

                            if (totalPages > 3 && !dish.hasVerifiedIngredients) {
                                skippedSectionsCount++
                                return@forEachIndexed
                            }

                            val prevEndPage = if (idx > 0) parsedDishes[idx - 1].endPageIndex else -1
                            val nextStartPage = if (idx + 1 < parsedDishes.size) parsedDishes[idx + 1].startPageIndex else totalPages
                            val nextPhotoPage = if (idx + 1 < parsedDishes.size) parsedDishes[idx + 1].photoPageIndex else -1

                            val candidatePages = buildList {
                                if (dish.photoPageIndex != dish.startPageIndex &&
                                    dish.photoPageIndex in 0 until totalPages &&
                                    CookbookPdfParser.isValidDishPhotoPage(pageTexts[dish.photoPageIndex])
                                ) {
                                    add(dish.photoPageIndex)
                                }
                                val precedingPage = dish.startPageIndex - 1
                                if (precedingPage in 0 until totalPages &&
                                    precedingPage > prevEndPage &&
                                    CookbookPdfParser.isValidDishPhotoPage(pageTexts[precedingPage])
                                ) {
                                    add(precedingPage)
                                }
                                val spanStart = dish.startPageIndex.coerceAtLeast(0)
                                val spanEnd = dish.endPageIndex.coerceAtMost(totalPages - 1)
                                for (p in spanStart..spanEnd) {
                                    if (!CookbookPdfParser.isStoryOrEssayPage(pageTexts[p])) {
                                        add(p)
                                    }
                                }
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
                                    drawableResId = if (extractedPhoto == null) RecipeRepository.getFallbackDrawableForRecipe(dish.title, validatedCategory) else null,
                                    isSaved = true
                                )
                            )

                            if (idx == 0 || (idx + 1) % 5 == 0 || idx + 1 == parsedDishes.size) {
                                runOnUiThread {
                                    if (isUiAlive()) {
                                        showAiProgressCard(
                                            statusText = getString(R.string.pdf_progress_thumbs, idx + 1, parsedDishes.size),
                                            indeterminate = false,
                                            maxVal = parsedDishes.size,
                                            progressVal = idx + 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isCancelled.get()) return

            // Render & AI-verify dedicated low-text photo pages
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

            if (totalPdfPages > 3 && detectedRecipes.isNotEmpty()) {
                val validatedMenus = detectedRecipes.filter { it.ingredients.size >= 2 }
                if (validatedMenus.isNotEmpty()) {
                    skippedSectionsCount += (detectedRecipes.size - validatedMenus.size)
                    detectedRecipes = validatedMenus.toMutableList()
                }
            }

            // Pass 2 Fallback: Scanned image-only or garbled-font PDF -> ML Kit OCR up to 60 pages
            val totalPages = pageTexts.size
            if (detectedRecipes.isEmpty() && (pagesWithDigitalText == 0 || isGarbledText || totalPages <= 60)) {
                val pfd = ParcelFileDescriptor.open(tempPdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val pdfRenderer = PdfRenderer(pfd)
                totalPdfPages = pdfRenderer.pageCount
                val pagesToOcr = pdfRenderer.pageCount.coerceAtMost(60)
                val ocrTextRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val ocrPageTexts = mutableListOf<String>()
                val pageImageMap = mutableMapOf<Int, Uri>()
                val pagePhotoLabelsMap = mutableMapOf<Int, List<Pair<String, Float>>>()
                val pageHasFoodPhoto = mutableMapOf<Int, Boolean>()
                val photoOnlyFallbackRecipes = mutableListOf<Recipe>()

                for (pageIdx in 0 until pagesToOcr) {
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
                            photoOnlyFallbackRecipes.add(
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
                            showAiProgressCard(
                                statusText = getString(
                                    if (isGarbledText) R.string.pdf_progress_garbled_ocr else R.string.pdf_progress_ocr_pages,
                                    pageIdx + 1,
                                    pagesToOcr,
                                    detectedRecipes.size
                                ),
                                indeterminate = false,
                                maxVal = pagesToOcr,
                                progressVal = pageIdx + 1
                            )
                        }
                    }
                }

                pdfRenderer.close()
                pfd.close()

                if (detectedRecipes.isEmpty()) {
                    val ocrBookCountry = CookbookPdfParser.detectBookDefaultCountry(ocrPageTexts)
                    val parsedOcr = runHybridCookbookExtraction(
                        texts = ocrPageTexts,
                        defaultCountry = ocrBookCountry,
                        singlePageFallbackLimit = 5
                    )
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
                                drawableResId = if (foodPageUri == null) RecipeRepository.getFallbackDrawableForRecipe(dish.title, validatedCategory) else null,
                                isSaved = true
                            )
                        )
                    }

                    if (totalPdfPages > 3 && detectedRecipes.isNotEmpty()) {
                        val validatedOcr = detectedRecipes.filter { it.ingredients.size >= 2 }
                        if (validatedOcr.isNotEmpty()) {
                            skippedSectionsCount += (detectedRecipes.size - validatedOcr.size)
                            detectedRecipes = validatedOcr.toMutableList()
                        }
                    }

                    if (detectedRecipes.isEmpty() && photoOnlyFallbackRecipes.isNotEmpty()) {
                        detectedRecipes.addAll(photoOnlyFallbackRecipes)
                    }
                }
            }

            if (isCancelled.get()) return

            val finalRecipes = detectedRecipes.toList()
            val finalPhotoLabels = recipePhotoLabels.toMap()
            val finalOfflineAiCount = offlineAiRescuedCount
            val displayPages = totalPdfPages.coerceAtLeast(1)

            runOnUiThread {
                hideAiProgressCard()
                if (!isUiAlive()) return@runOnUiThread

                if (finalRecipes.isNotEmpty()) {
                    val startPos = extractedItems.size
                    val newItems = finalRecipes.map { r ->
                        ExtractedMenuItem(
                            recipe = r,
                            isSelected = true,
                            photoLabels = finalPhotoLabels[r.id].orEmpty(),
                            sourcePhotoUri = null,
                            aiSuggestedCategory = r.category
                        )
                    }
                    extractedItems.addAll(newItems)
                    extractedMenusAdapter.notifyItemRangeInserted(startPos, newItems.size)

                    tvExtractedSourceSummary.visibility = View.VISIBLE
                    tvExtractedSourceSummary.text = if (finalOfflineAiCount > 0) {
                        getString(
                            R.string.batch_menu_count_summary_with_ai,
                            finalRecipes.size,
                            finalOfflineAiCount,
                            displayPages
                        )
                    } else {
                        getString(
                            R.string.batch_menu_count_summary,
                            finalRecipes.size,
                            displayPages
                        )
                    }

                    updateExtractedHeaderAndCta()
                    AppNotificationBanner.show(
                        rootView = mainScrollView,
                        title = "PDF Cookbook Scanned 📖",
                        message = "Found ${finalRecipes.size} menu(s) ready to review & save!"
                    )
                } else {
                    Toast.makeText(this, R.string.toast_pdf_error, Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: Exception) {
            runOnUiThread {
                hideAiProgressCard()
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

    private fun extractVerifiedFoodLabels(
        bitmap: Bitmap,
        foodLabeler: ImageLabeler
    ): List<Pair<String, Float>>? {
        if (bitmap.isRecycled) return null
        val w = bitmap.width
        val h = bitmap.height
        if (w < 80 || h < 80) return null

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

        if (hasDocumentOrText && maxCoreDishScore < 0.72f) return false
        if (hasHumanOrOutdoorStory && maxCoreDishScore < 0.72f) return false
        if (maxStorySceneScore >= 0.60f && maxStorySceneScore > maxFoodScore + 0.05f) return false

        return maxFoodScore >= 0.45f
    }

    private fun hasStrongFoodLabel(labels: List<ImageLabel>): Boolean {
        return labels.any { label ->
            val t = label.text.lowercase()
            label.confidence >= 0.65f && coreDishKeywords.any { kw -> kw in t }
        }
    }

    // =========================================================================
    // RECYCLERVIEW ADAPTERS
    // =========================================================================

    private inner class SelectedPhotosAdapter(
        private val photos: List<Uri>,
        private val onRemovePhoto: (Uri) -> Unit,
        private val onAddMoreClick: () -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val viewTypePhoto = 0
        private val viewTypeAddMore = 1

        inner class PhotoViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val ivThumb: ImageView = itemView.findViewById(R.id.ivThumbPhoto)
            val btnRemove: TextView = itemView.findViewById(R.id.btnRemovePhoto)
        }

        inner class AddMoreViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView)

        override fun getItemViewType(position: Int): Int {
            return if (position < photos.size) viewTypePhoto else viewTypeAddMore
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == viewTypePhoto) {
                PhotoViewHolder(inflater.inflate(R.layout.item_selected_photo_thumb, parent, false))
            } else {
                AddMoreViewHolder(inflater.inflate(R.layout.item_add_more_photo_tile, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is PhotoViewHolder && position in photos.indices) {
                val uri = photos[position]
                holder.ivThumb.load(uri) {
                    crossfade(false)
                    placeholder(R.drawable.photo_salmon)
                    error(R.drawable.photo_salmon)
                }
                holder.btnRemove.setOnClickListener { onRemovePhoto(uri) }
            } else if (holder is AddMoreViewHolder) {
                holder.itemView.setOnClickListener { onAddMoreClick() }
            }
        }

        override fun getItemCount(): Int = if (photos.isEmpty()) 0 else photos.size + 1
    }

    private inner class ExtractedMenusAdapter(
        private val items: MutableList<ExtractedMenuItem>,
        private val onSelectionToggled: () -> Unit,
        private val onRenameClick: (Int) -> Unit,
        private val onCategoryClick: (Int) -> Unit,
        private val onEditInManualClick: (ExtractedMenuItem) -> Unit
    ) : RecyclerView.Adapter<ExtractedMenusAdapter.ViewHolder>() {

        inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val cbSelect: CheckBox = itemView.findViewById(R.id.cbSelectExtracted)
            val ivThumb: ImageView = itemView.findViewById(R.id.ivExtractedThumb)
            val tvTitle: TextView = itemView.findViewById(R.id.tvExtractedTitle)
            val tvCategory: TextView = itemView.findViewById(R.id.tvExtractedCategory)
            val tvCountry: TextView = itemView.findViewById(R.id.tvExtractedCountry)
            val tvStats: TextView = itemView.findViewById(R.id.tvExtractedStats)
            val tvRename: TextView = itemView.findViewById(R.id.tvRenameExtracted)
            val btnEditManual: TextView = itemView.findViewById(R.id.btnEditInManual)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_ai_extracted_menu, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            val recipe = item.recipe

            holder.cbSelect.setOnCheckedChangeListener(null)
            holder.cbSelect.isChecked = item.isSelected
            holder.cbSelect.setOnCheckedChangeListener { _, isChecked ->
                item.isSelected = isChecked
                onSelectionToggled()
            }

            holder.tvTitle.text = recipe.title
            holder.tvCategory.text = getString(R.string.category_badge_editable, recipe.category)
            holder.tvCountry.text = recipe.country
            holder.tvStats.text = getString(
                R.string.extracted_item_stats,
                recipe.ingredients.size,
                recipe.steps.size
            )

            val fallbackRes = RecipeRepository.getFallbackDrawableForRecipe(recipe.title, recipe.category)
            val uriStr = recipe.imageUri
            if (!uriStr.isNullOrEmpty()) {
                holder.ivThumb.load(uriStr.toUri()) {
                    crossfade(false)
                    placeholder(fallbackRes)
                    error(fallbackRes)
                }
            } else {
                holder.ivThumb.load(recipe.drawableResId ?: fallbackRes)
            }

            holder.tvTitle.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onRenameClick(pos)
            }
            holder.tvRename.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onRenameClick(pos)
            }
            holder.tvCategory.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onCategoryClick(pos)
            }
            holder.btnEditManual.setOnClickListener {
                onEditInManualClick(item)
            }
        }

        override fun getItemCount(): Int = items.size
    }
}
