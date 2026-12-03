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
    private lateinit var tvProfileName: TextView
    private lateinit var tvProfileEmail: TextView
    private lateinit var tvStatSavedCount: TextView
    private lateinit var tvStatCookedCount: TextView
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
        tvProfileName = findViewById(R.id.tvProfileName)
        tvProfileEmail = findViewById(R.id.tvProfileEmail)
        tvStatSavedCount = findViewById(R.id.tvStatSavedCount)
        tvStatCookedCount = findViewById(R.id.tvStatCookedCount)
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
        val btnProfileAddRecipe = findViewById<MaterialButton>(R.id.btnProfileAddRecipe)
        val navHome = findViewById<LinearLayout>(R.id.navHome)
        val navPlan = findViewById<LinearLayout>(R.id.navPlan)
        val navExplore = findViewById<LinearLayout>(R.id.navExplore)
        val navSaved = findViewById<LinearLayout>(R.id.navSaved)
        val navProfile = findViewById<LinearLayout>(R.id.navProfile)

        // Save Chef Display Name button
        btnSaveChefName.setOnClickListener {
            val enteredName = etPrefChefName.text.toString().trim()
                .ifBlank { UserPreferencesManager.DEFAULT_CHEF_NAME }
            UserPreferencesManager.updateChefName(this, enteredName)
            if (RecipeRepository.isLoggedIn(this)) {
                RecipeRepository.saveUserSession(this, enteredName, RecipeRepository.getUserEmail(this))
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
            if (RecipeRepository.isLoggedIn(this)) {
                RecipeRepository.saveUserSession(this, enteredName, RecipeRepository.getUserEmail(this))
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

        btnLogin.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
        }

        btnSignUp.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }

        btnLogout.setOnClickListener {
            RecipeRepository.logout(this)
            UserPreferencesManager.clearUserSession(this)
            Toast.makeText(this, "Logged out successfully", Toast.LENGTH_SHORT).show()
            refreshProfileState()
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
    }

    private fun refreshProfileState() {
        val savedCount = RecipeRepository.getAllRecipes(this).count { it.isSaved }
        val cookedCount = RecipeRepository.getCookedCount(this)

        tvStatSavedCount.text = savedCount.toString()
        tvStatCookedCount.text = cookedCount.toString()

        val chefName = UserPreferencesManager.getChefName(this)
        tvProfileName.text = chefName
        tvProfileEmail.text = RecipeRepository.getUserEmail(this)

        val loggedIn = UserPreferencesManager.isLoggedIn(this) || RecipeRepository.isLoggedIn(this)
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
