package com.example.cookingrecipeui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class ProfileActivity : AppCompatActivity() {

    private lateinit var profileScrollView: ScrollView
    private lateinit var ivProfileAvatar: android.widget.ImageView
    private lateinit var tvProfileName: TextView
    private lateinit var tvProfileEmail: TextView
    private lateinit var tvProfileRoleBadge: TextView
    private lateinit var tvCloudSyncStatus: TextView
    private lateinit var tvProfileBio: TextView
    private lateinit var tvProfileMetaSummary: TextView
    private lateinit var tvStatSavedCount: TextView
    private lateinit var tvStatCookedCount: TextView
    private lateinit var btnOpenAdminDashboard: MaterialButton
    private lateinit var btnProfileAddRecipe: MaterialButton
    private lateinit var btnEditAccountSettings: MaterialButton
    private lateinit var btnLogin: MaterialButton
    private lateinit var btnSignUp: MaterialButton
    private lateinit var btnLogout: MaterialButton

    // Week 09 SharedPreferences UI Controls
    private lateinit var etPrefChefName: EditText
    private lateinit var btnSaveChefName: MaterialButton
    private lateinit var chipGroupDietary: ChipGroup
    private lateinit var switchPrefVoiceReadAloud: MaterialSwitch
    private lateinit var spinnerDefaultReminder: Spinner
    private lateinit var spinnerAiEngineMode: Spinner
    private lateinit var tvAiEngineHint: TextView
    private lateinit var llUserCookingPrefsOnly: LinearLayout
    private lateinit var llCustomApiConfig: LinearLayout
    private lateinit var spinnerApiProvider: Spinner
    private lateinit var etCustomApiKey: EditText
    private lateinit var etCustomApiModel: EditText
    private lateinit var llCustomApiEndpoint: LinearLayout
    private lateinit var etCustomApiEndpoint: EditText
    private lateinit var btnTestApiConnection: MaterialButton
    private lateinit var tvApiTestStatus: TextView
    private lateinit var btnSavePreferences: MaterialButton
    private lateinit var btnResetPreferences: MaterialButton

    // Global Theme & Multi-Language Controls (All Roles)
    private lateinit var chipGroupThemeMode: ChipGroup
    private lateinit var spinnerAppLanguage: Spinner

    private var isPopulatingUi = false

    private val reminderOptions = listOf("1 Day Early", "2 Hours Before", "Off")
    private val aiEngineOptions = listOf(
        UserPreferencesManager.AI_ENGINE_AUTO,
        UserPreferencesManager.AI_ENGINE_QWEN,
        UserPreferencesManager.AI_ENGINE_GEMMA,
        UserPreferencesManager.AI_ENGINE_RULE_COACH,
        UserPreferencesManager.AI_ENGINE_CUSTOM_API
    )
    private val apiProviderOptions = listOf(
        UserPreferencesManager.PROVIDER_GEMINI,
        UserPreferencesManager.PROVIDER_OPENAI,
        UserPreferencesManager.PROVIDER_DEEPSEEK,
        UserPreferencesManager.PROVIDER_OPENROUTER,
        UserPreferencesManager.PROVIDER_CUSTOM
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        UserPreferencesManager.applySavedThemeAndLanguage(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_profile)

        val mainView = findViewById<View>(R.id.mainProfile)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        profileScrollView = findViewById(R.id.profileScrollView)
        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnProfileQuickLanguage))
        AppLanguageUiHelper.bindThemeButton(this, findViewById(R.id.btnProfileQuickTheme))
        ivProfileAvatar = findViewById(R.id.ivProfileAvatar)
        tvProfileName = findViewById(R.id.tvProfileName)
        tvProfileEmail = findViewById(R.id.tvProfileEmail)
        tvProfileRoleBadge = findViewById(R.id.tvProfileRoleBadge)
        tvCloudSyncStatus = findViewById(R.id.tvCloudSyncStatus)
        tvProfileBio = findViewById(R.id.tvProfileBio)
        tvProfileMetaSummary = findViewById(R.id.tvProfileMetaSummary)
        tvStatSavedCount = findViewById(R.id.tvStatSavedCount)
        tvStatCookedCount = findViewById(R.id.tvStatCookedCount)
        btnOpenAdminDashboard = findViewById(R.id.btnOpenAdminDashboard)
        btnProfileAddRecipe = findViewById(R.id.btnProfileAddRecipe)
        btnEditAccountSettings = findViewById(R.id.btnEditAccountSettings)
        btnLogin = findViewById(R.id.btnLogin)
        btnSignUp = findViewById(R.id.btnSignUp)
        btnLogout = findViewById(R.id.btnLogout)

        etPrefChefName = findViewById(R.id.etPrefChefName)
        btnSaveChefName = findViewById(R.id.btnSaveChefName)
        chipGroupDietary = findViewById(R.id.chipGroupDietary)
        switchPrefVoiceReadAloud = findViewById(R.id.switchPrefVoiceReadAloud)
        spinnerDefaultReminder = findViewById(R.id.spinnerDefaultReminder)
        spinnerAiEngineMode = findViewById(R.id.spinnerAiEngineMode)
        tvAiEngineHint = findViewById(R.id.tvAiEngineHint)
        llUserCookingPrefsOnly = findViewById(R.id.llUserCookingPrefsOnly)
        llCustomApiConfig = findViewById(R.id.llCustomApiConfig)
        spinnerApiProvider = findViewById(R.id.spinnerApiProvider)
        etCustomApiKey = findViewById(R.id.etCustomApiKey)
        etCustomApiModel = findViewById(R.id.etCustomApiModel)
        llCustomApiEndpoint = findViewById(R.id.llCustomApiEndpoint)
        etCustomApiEndpoint = findViewById(R.id.etCustomApiEndpoint)
        btnTestApiConnection = findViewById(R.id.btnTestApiConnection)
        tvApiTestStatus = findViewById(R.id.tvApiTestStatus)
        btnSavePreferences = findViewById(R.id.btnSavePreferences)
        btnResetPreferences = findViewById(R.id.btnResetPreferences)

        chipGroupThemeMode = findViewById(R.id.chipGroupThemeMode)
        spinnerAppLanguage = findViewById(R.id.spinnerAppLanguage)

        val languageOptions = UserPreferencesManager.APP_LANGUAGE_OPTIONS
        val languageLabels = languageOptions.mapIndexed { index, opt ->
            if (index == 0) getString(R.string.lang_system_default) else opt.displayName
        }
        val languageAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            languageLabels
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerAppLanguage.adapter = languageAdapter

        chipGroupThemeMode.setOnCheckedStateChangeListener { _, checkedIds ->
            if (isPopulatingUi) return@setOnCheckedStateChangeListener
            val selectedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            val chosenMode = when (selectedId) {
                R.id.chipThemeDark -> UserPreferencesManager.THEME_DARK
                R.id.chipThemeSystem -> UserPreferencesManager.THEME_SYSTEM
                else -> UserPreferencesManager.THEME_LIGHT
            }
            if (chosenMode != UserPreferencesManager.getThemeMode(this)) {
                UserPreferencesManager.saveThemeMode(this, chosenMode)
                val toastRes = when (chosenMode) {
                    UserPreferencesManager.THEME_DARK -> R.string.toast_theme_switched_dark
                    UserPreferencesManager.THEME_SYSTEM -> R.string.toast_theme_switched_system
                    else -> R.string.toast_theme_switched_light
                }
                Toast.makeText(this, toastRes, Toast.LENGTH_SHORT).show()
            }
        }

        spinnerAppLanguage.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (isPopulatingUi) return
                val selectedOption = languageOptions.getOrNull(position) ?: return
                val currentTag = UserPreferencesManager.getAppLanguageTag(this@ProfileActivity)
                if (selectedOption.tag != currentTag) {
                    UserPreferencesManager.saveAppLanguageTag(this@ProfileActivity, selectedOption.tag)
                    val label = if (position == 0) getString(R.string.lang_system_default) else selectedOption.displayName
                    Toast.makeText(
                        this@ProfileActivity,
                        getString(R.string.toast_language_updated, label),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        val reminderAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            reminderOptions
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerDefaultReminder.adapter = reminderAdapter

        val aiEngineAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            aiEngineOptions
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerAiEngineMode.adapter = aiEngineAdapter

        val apiProviderAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            apiProviderOptions
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerApiProvider.adapter = apiProviderAdapter

        spinnerAiEngineMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedMode = aiEngineOptions.getOrElse(position) { UserPreferencesManager.DEFAULT_AI_ENGINE_MODE }
                llCustomApiConfig.visibility =
                    if (selectedMode == UserPreferencesManager.AI_ENGINE_CUSTOM_API) View.VISIBLE else View.GONE
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        spinnerApiProvider.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val provider = apiProviderOptions.getOrElse(position) { UserPreferencesManager.DEFAULT_API_PROVIDER }
                llCustomApiEndpoint.visibility =
                    if (provider == UserPreferencesManager.PROVIDER_CUSTOM) View.VISIBLE else View.GONE
                if (!isPopulatingUi) {
                    etCustomApiModel.setText(CloudAiChefClient.defaultModelForProvider(provider))
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        btnTestApiConnection.setOnClickListener {
            val provider = apiProviderOptions.getOrElse(spinnerApiProvider.selectedItemPosition) {
                UserPreferencesManager.DEFAULT_API_PROVIDER
            }
            val apiKey = etCustomApiKey.text.toString().trim()
            val model = etCustomApiModel.text.toString().trim()
                .ifBlank { CloudAiChefClient.defaultModelForProvider(provider) }
            val endpoint = etCustomApiEndpoint.text.toString().trim()

            tvApiTestStatus.visibility = View.VISIBLE
            tvApiTestStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            tvApiTestStatus.text = "Testing connection to $provider ($model)…"
            btnTestApiConnection.isEnabled = false

            lifecycleScope.launch {
                val result = CloudAiChefClient.testConnection(
                    provider = provider,
                    apiKey = apiKey,
                    model = model,
                    customEndpoint = endpoint
                )
                btnTestApiConnection.isEnabled = true
                if (result.isSuccess) {
                    tvApiTestStatus.setTextColor(ContextCompat.getColor(this@ProfileActivity, R.color.primary_color))
                    tvApiTestStatus.text = "✅ Connected to $provider ($model)!"
                } else {
                    tvApiTestStatus.setTextColor(ContextCompat.getColor(this@ProfileActivity, R.color.favorite_red))
                    val err = result.exceptionOrNull()?.message ?: "Connection failed"
                    tvApiTestStatus.text = "❌ $err"
                }
            }
        }

        val cardStatSaved = findViewById<CardView>(R.id.cardStatSaved)
        val navHome = findViewById<LinearLayout>(R.id.navHome)
        val navPlan = findViewById<LinearLayout>(R.id.navPlan)
        val navExplore = findViewById<LinearLayout>(R.id.navExplore)
        val navSaved = findViewById<LinearLayout>(R.id.navSaved)
        val navProfile = findViewById<LinearLayout>(R.id.navProfile)

        btnOpenAdminDashboard.setOnClickListener {
            startActivity(Intent(this, AdminDashboardActivity::class.java))
        }

        // Save Chef Display Name button
        btnSaveChefName.setOnClickListener {
            val enteredName = etPrefChefName.text.toString().trim()
                .ifBlank { UserPreferencesManager.DEFAULT_CHEF_NAME }
            UserPreferencesManager.updateChefName(this, enteredName)
            if (FirebaseAuthHelper.isVerifiedSignedIn()) {
                RecipeRepository.saveUserSession(this, enteredName, RecipeRepository.getUserEmail(this))
                lifecycleScope.launch { FirebaseAuthHelper.updateDisplayNameIfSignedIn(enteredName) }
            }
            tvProfileName.text = enteredName
            etPrefChefName.setText(enteredName)
            Toast.makeText(this, "Chef display name updated to \"$enteredName\"", Toast.LENGTH_SHORT).show()
        }

        // Save all Cooking Preferences button
        btnSavePreferences.setOnClickListener {
            val enteredName = etPrefChefName.text.toString().trim()
                .ifBlank { UserPreferencesManager.getChefName(this) }
            UserPreferencesManager.updateChefName(this, enteredName)
            if (FirebaseAuthHelper.isVerifiedSignedIn()) {
                RecipeRepository.saveUserSession(this, enteredName, RecipeRepository.getUserEmail(this))
                lifecycleScope.launch { FirebaseAuthHelper.updateDisplayNameIfSignedIn(enteredName) }
            }

            val selectedDietary = getSelectedDietaryFromChips()
            val voiceEnabled = switchPrefVoiceReadAloud.isChecked
            val selectedReminder = reminderOptions.getOrElse(spinnerDefaultReminder.selectedItemPosition) {
                UserPreferencesManager.DEFAULT_REMINDER
            }
            val selectedAiEngine = aiEngineOptions.getOrElse(spinnerAiEngineMode.selectedItemPosition) {
                UserPreferencesManager.DEFAULT_AI_ENGINE_MODE
            }

            UserPreferencesManager.saveCookingPreferences(
                context = this,
                dietaryMode = selectedDietary,
                voiceEnabled = voiceEnabled,
                defaultReminder = selectedReminder,
                aiEngineMode = selectedAiEngine
            )

            val selectedProvider = apiProviderOptions.getOrElse(spinnerApiProvider.selectedItemPosition) {
                UserPreferencesManager.DEFAULT_API_PROVIDER
            }
            UserPreferencesManager.saveCustomApiConfig(
                context = this,
                provider = selectedProvider,
                apiKey = etCustomApiKey.text.toString(),
                model = etCustomApiModel.text.toString(),
                endpoint = etCustomApiEndpoint.text.toString()
            )
            LocalGemmaChefEngine.onEnginePreferenceChanged(applicationContext)

            tvProfileName.text = enteredName
            AppNotificationBanner.show(
                rootView = findViewById(R.id.mainProfile),
                title = "Preferences Saved",
                message = getString(R.string.toast_prefs_saved),
                iconRes = R.drawable.ic_check,
                anchorView = findViewById(R.id.bottomNav),
                duration = Snackbar.LENGTH_SHORT
            )
        }

        // Reset Cooking Preferences to Defaults button
        btnResetPreferences.setOnClickListener {
            UserPreferencesManager.resetCookingPreferences(this)
            LocalGemmaChefEngine.onEnginePreferenceChanged(applicationContext)
            tvApiTestStatus.visibility = View.GONE
            loadPreferencesIntoUi()
            AppNotificationBanner.show(
                rootView = findViewById(R.id.mainProfile),
                title = "Defaults Restored",
                message = getString(R.string.toast_prefs_reset),
                iconRes = R.drawable.ic_check,
                anchorView = findViewById(R.id.bottomNav),
                duration = Snackbar.LENGTH_SHORT
            )
        }

        cardStatSaved.setOnClickListener {
            startActivity(Intent(this, SavedActivity::class.java))
        }

        btnProfileAddRecipe.setOnClickListener {
            startActivity(Intent(this, AddRecipeActivity::class.java))
        }

        val openAccountSettings = {
            startActivity(Intent(this, AccountSettingsActivity::class.java))
        }
        btnEditAccountSettings.setOnClickListener { openAccountSettings() }
        findViewById<View>(R.id.cardProfileAvatar).setOnClickListener { openAccountSettings() }

        btnLogin.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
        }

        btnSignUp.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }

        tvCloudSyncStatus.setOnClickListener {
            if (FirebaseAuthHelper.isVerifiedSignedIn()) {
                runAutoCloudSync(force = true, showBannerOnFinish = true)
            } else {
                startActivity(Intent(this, LoginActivity::class.java))
            }
        }

        btnLogout.setOnClickListener {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_logout_title)
                .setMessage(R.string.dialog_logout_msg)
                .setPositiveButton(R.string.btn_logout) { _, _ ->
                    FirebaseAuthHelper.signOutAndResetLocal(this)
                    Toast.makeText(this, "Logged out — sign in, register, or continue as Guest.", Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this, LoginActivity::class.java).apply {
                        putExtra(LoginActivity.EXTRA_FROM_ONBOARDING, true)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    })
                    finish()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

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
            startActivity(Intent(this, SavedActivity::class.java))
        }

        navProfile.setOnClickListener {
            profileScrollView.smoothScrollTo(0, 0)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshProfileState()
        if (FirebaseAuthHelper.isVerifiedSignedIn()) {
            runAutoCloudSync(force = false, showBannerOnFinish = false)
        }
    }

    private fun runAutoCloudSync(force: Boolean, showBannerOnFinish: Boolean) {
        tvCloudSyncStatus.text = getString(R.string.profile_status_auto_syncing)
        tvCloudSyncStatus.setTextColor(ContextCompat.getColor(this, R.color.primary_color))
        lifecycleScope.launch {
            val res = FirebaseCloudSyncManager.autoSyncNow(this@ProfileActivity, force = force)
            if (isFinishing || isDestroyed) return@launch
            if (res.success) {
                tvCloudSyncStatus.text = getString(R.string.profile_status_verified_sync)
                tvCloudSyncStatus.setTextColor(ContextCompat.getColor(this@ProfileActivity, R.color.primary_color))
            } else {
                tvCloudSyncStatus.text = getString(R.string.profile_status_auto_sync_offline)
                tvCloudSyncStatus.setTextColor(ContextCompat.getColor(this@ProfileActivity, R.color.text_secondary))
            }
            if (showBannerOnFinish) {
                AppNotificationBanner.show(
                    rootView = findViewById(R.id.mainProfile),
                    title = if (res.success) "Cloud Auto-Synced ☁️" else "Auto-Sync Pending",
                    message = res.message,
                    iconRes = if (res.success) R.drawable.ic_check else R.drawable.ic_bell,
                    anchorView = findViewById(R.id.bottomNav),
                    duration = Snackbar.LENGTH_SHORT
                )
            }
        }
    }

    private fun refreshProfileState() {
        val savedCount = RecipeRepository.getAllRecipes(this).count { it.isSaved }
        val cookedCount = RecipeRepository.getCookedCount(this)

        tvStatSavedCount.text = savedCount.toString()
        tvStatCookedCount.text = cookedCount.toString()

        val verifiedUser = FirebaseAuthHelper.currentVerifiedUser()
        val loggedIn = verifiedUser != null
        val profileDetails = UserPreferencesManager.getProfileDetails(this)

        ProfilePhotoCodec.bindProfileAvatar(
            imageView = ivProfileAvatar,
            photoBase64 = profileDetails.photoBase64,
            photoUrl = profileDetails.photoUrl.ifBlank { verifiedUser?.photoUrl?.toString().orEmpty() }
        )

        tvProfileBio.text = profileDetails.bio.ifBlank { getString(R.string.profile_bio) }
        val metaParts = mutableListOf<String>()
        if (profileDetails.skillLevel.isNotBlank()) metaParts.add("🍳 ${profileDetails.skillLevel}")
        profileDetails.age?.let { metaParts.add("🎂 $it yrs") }
        if (profileDetails.phoneNumber.isNotBlank()) metaParts.add("📞 ${profileDetails.phoneNumber}")
        if (metaParts.isNotEmpty()) {
            tvProfileMetaSummary.text = metaParts.joinToString("  •  ")
            tvProfileMetaSummary.visibility = View.VISIBLE
        } else {
            tvProfileMetaSummary.visibility = View.GONE
        }

        if (verifiedUser != null) {
            val chefName = UserPreferencesManager.getChefName(this)
                .takeIf { it.isNotBlank() && it != UserPreferencesManager.DEFAULT_CHEF_NAME }
                ?: AuthInputValidator.deriveDisplayName(verifiedUser.displayName, verifiedUser.email)
            tvProfileName.text = chefName
            tvProfileEmail.text = verifiedUser.email ?: RecipeRepository.getUserEmail(this)
            tvCloudSyncStatus.text = getString(R.string.profile_status_verified_sync)
            tvCloudSyncStatus.setTextColor(ContextCompat.getColor(this, R.color.primary_color))
        } else {
            val chefName = UserPreferencesManager.getChefName(this)
            tvProfileName.text = chefName
            tvProfileEmail.text = getString(R.string.profile_email)
            tvCloudSyncStatus.text = getString(R.string.profile_status_guest_local)
            tvCloudSyncStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        }

        val role = UserPreferencesManager.getUserRole(this)
        val isChef = role == UserPreferencesManager.ROLE_CHEF
        tvProfileRoleBadge.text = when (role) {
            UserPreferencesManager.ROLE_CHEF -> getString(R.string.role_badge_chef)
            UserPreferencesManager.ROLE_ADMIN -> getString(R.string.role_badge_admin)
            else -> getString(R.string.role_badge_user)
        }
        btnOpenAdminDashboard.visibility =
            if (role == UserPreferencesManager.ROLE_ADMIN) View.VISIBLE else View.GONE
        btnProfileAddRecipe.text = when (role) {
            UserPreferencesManager.ROLE_CHEF -> getString(R.string.btn_profile_add_chef_menu)
            UserPreferencesManager.ROLE_USER -> getString(R.string.btn_profile_add_user_recipe)
            else -> getString(R.string.btn_profile_add_recipe)
        }

        // Hide consumer-only cooking helpers (Voice TTS, Meal Reminder, AI Chef Engine) in Chef Studio Mode
        llUserCookingPrefsOnly.visibility = if (isChef) View.GONE else View.VISIBLE
        if (isChef) {
            val bottomNav = findViewById<LinearLayout>(R.id.bottomNav)
            ChefBottomNavHelper.bindChefBottomNav(
                activity = this,
                bottomNav = bottomNav,
                activeTab = ChefBottomNavHelper.ChefNavTab.PROFILE,
                onSameTabReselect = { profileScrollView.smoothScrollTo(0, 0) }
            )
        }

        btnLogin.visibility = if (loggedIn) View.GONE else View.VISIBLE
        btnSignUp.visibility = if (loggedIn) View.GONE else View.VISIBLE
        btnLogout.visibility = if (loggedIn) View.VISIBLE else View.GONE

        loadPreferencesIntoUi()
    }

    private fun loadPreferencesIntoUi() {
        isPopulatingUi = true
        try {
            val chefName = UserPreferencesManager.getChefName(this)
            etPrefChefName.setText(chefName)

            when (UserPreferencesManager.getDietaryMode(this)) {
                "Halal" -> chipGroupDietary.check(R.id.chipDietHalal)
                "Vegetarian" -> chipGroupDietary.check(R.id.chipDietVegetarian)
                "Healthy" -> chipGroupDietary.check(R.id.chipDietHealthy)
                else -> chipGroupDietary.check(R.id.chipDietAll)
            }

            switchPrefVoiceReadAloud.isChecked = UserPreferencesManager.isVoiceReadAloudEnabled(this)

            val savedReminder = UserPreferencesManager.getDefaultReminder(this)
            val reminderIndex = reminderOptions.indexOfFirst { it.equals(savedReminder, ignoreCase = true) }
                .coerceAtLeast(0)
            spinnerDefaultReminder.setSelection(reminderIndex)

            val savedAiEngine = UserPreferencesManager.getAiEngineMode(this)
            val aiEngineIndex = aiEngineOptions.indexOfFirst { it.equals(savedAiEngine, ignoreCase = true) }
                .coerceAtLeast(0)
            spinnerAiEngineMode.setSelection(aiEngineIndex)
            llCustomApiConfig.visibility =
                if (savedAiEngine == UserPreferencesManager.AI_ENGINE_CUSTOM_API) View.VISIBLE else View.GONE
            tvAiEngineHint.text = LocalGemmaChefEngine.getAvailableModelsSummary(this)

            val savedProvider = UserPreferencesManager.getCustomApiProvider(this)
            val providerIndex = apiProviderOptions.indexOfFirst { it.equals(savedProvider, ignoreCase = true) }
                .coerceAtLeast(0)
            spinnerApiProvider.setSelection(providerIndex)
            llCustomApiEndpoint.visibility =
                if (savedProvider == UserPreferencesManager.PROVIDER_CUSTOM) View.VISIBLE else View.GONE

            etCustomApiKey.setText(UserPreferencesManager.getCustomApiKey(this))
            etCustomApiModel.setText(UserPreferencesManager.getCustomApiModel(this))
            etCustomApiEndpoint.setText(UserPreferencesManager.getCustomApiEndpoint(this))

            when (UserPreferencesManager.getThemeMode(this)) {
                UserPreferencesManager.THEME_DARK -> chipGroupThemeMode.check(R.id.chipThemeDark)
                UserPreferencesManager.THEME_SYSTEM -> chipGroupThemeMode.check(R.id.chipThemeSystem)
                else -> chipGroupThemeMode.check(R.id.chipThemeLight)
            }

            val savedLangTag = UserPreferencesManager.getAppLanguageTag(this)
            val langIndex = UserPreferencesManager.APP_LANGUAGE_OPTIONS
                .indexOfFirst { it.tag == savedLangTag }
                .coerceAtLeast(0)
            if (spinnerAppLanguage.selectedItemPosition != langIndex) {
                spinnerAppLanguage.setSelection(langIndex, false)
            }
        } finally {
            isPopulatingUi = false
        }
    }

    private fun getSelectedDietaryFromChips(): String {
        return when (chipGroupDietary.checkedChipId) {
            R.id.chipDietHalal -> "Halal"
            R.id.chipDietVegetarian -> "Vegetarian"
            R.id.chipDietHealthy -> "Healthy"
            else -> "All"
        }
    }
}
