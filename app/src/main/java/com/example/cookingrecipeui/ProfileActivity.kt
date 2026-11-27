package com.example.cookingrecipeui

import android.content.Intent
import android.os.Bundle
import android.view.View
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar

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
    private lateinit var btnSavePreferences: MaterialButton
    private lateinit var btnResetPreferences: MaterialButton

    private val reminderOptions = listOf("1 Day Early", "2 Hours Before", "Off")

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

        val cardStatSaved = findViewById<CardView>(R.id.cardStatSaved)
        val btnProfileAddRecipe = findViewById<MaterialButton>(R.id.btnProfileAddRecipe)
        val navHome = findViewById<LinearLayout>(R.id.navHome)
        val navPlan = findViewById<LinearLayout>(R.id.navPlan)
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

            UserPreferencesManager.saveCookingPreferences(
                context = this,
                dietaryMode = selectedDietary,
                voiceEnabled = voiceEnabled,
                defaultReminder = selectedReminder
            )

            tvProfileName.text = enteredName
            Toast.makeText(this, getString(R.string.toast_prefs_saved), Toast.LENGTH_SHORT).show()
            Snackbar.make(
                findViewById(R.id.mainProfile),
                getString(R.string.toast_prefs_saved),
                Snackbar.LENGTH_SHORT
            ).setAnchorView(findViewById(R.id.bottomNav)).show()
        }

        // Reset Cooking Preferences to Defaults button
        btnResetPreferences.setOnClickListener {
            UserPreferencesManager.resetCookingPreferences(this)
            loadPreferencesIntoUi()
            Toast.makeText(this, getString(R.string.toast_prefs_reset), Toast.LENGTH_SHORT).show()
            Snackbar.make(
                findViewById(R.id.mainProfile),
                getString(R.string.toast_prefs_reset),
                Snackbar.LENGTH_SHORT
            ).setAnchorView(findViewById(R.id.bottomNav)).show()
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
