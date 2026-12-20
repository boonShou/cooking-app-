package com.example.cookingrecipeui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class RegisterActivity : AppCompatActivity() {

    private lateinit var btnRoleUser: MaterialButton
    private lateinit var btnRoleChef: MaterialButton
    private lateinit var tvRegisterRoleHint: TextView
    private lateinit var etName: EditText
    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var etConfirmPassword: EditText
    private lateinit var tvRegisterStatus: TextView
    private lateinit var btnSubmit: MaterialButton
    private lateinit var btnGoogle: MaterialButton
    private lateinit var btnGuest: MaterialButton

    private var isFromOnboarding: Boolean = false
    private var selectedRole: String = UserPreferencesManager.ROLE_USER

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_register)

        val mainView = findViewById<View>(R.id.mainRegister)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        isFromOnboarding = intent.getBooleanExtra(LoginActivity.EXTRA_FROM_ONBOARDING, false)

        val btnBack = findViewById<ImageButton>(R.id.btnBackRegister)
        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnRegisterLanguage))
        AppLanguageUiHelper.bindThemeButton(this, findViewById(R.id.btnRegisterTheme))
        val btnTabLogin = findViewById<MaterialButton>(R.id.btnRegisterTabLogin)
        btnRoleUser = findViewById(R.id.btnRoleUser)
        btnRoleChef = findViewById(R.id.btnRoleChef)
        tvRegisterRoleHint = findViewById(R.id.tvRegisterRoleHint)
        etName = findViewById(R.id.etRegisterName)
        etEmail = findViewById(R.id.etRegisterEmail)
        etPassword = findViewById(R.id.etRegisterPassword)
        etConfirmPassword = findViewById(R.id.etRegisterConfirmPassword)
        tvRegisterStatus = findViewById(R.id.tvRegisterStatus)
        btnSubmit = findViewById(R.id.btnRegisterSubmit)
        btnGoogle = findViewById(R.id.btnRegisterGoogle)
        btnGuest = findViewById(R.id.btnRegisterGuest)
        val tvPromptLogin = findViewById<TextView>(R.id.tvPromptLogin)

        btnRoleUser.setOnClickListener { selectRole(UserPreferencesManager.ROLE_USER) }
        btnRoleChef.setOnClickListener { selectRole(UserPreferencesManager.ROLE_CHEF) }
        selectRole(UserPreferencesManager.ROLE_USER)

        btnBack.setOnClickListener {
            FirebaseAuthHelper.clearUnverifiedSession()
            if (isTaskRoot) {
                startActivity(Intent(this, OnboardingActivity::class.java))
            }
            finish()
        }

        btnSubmit.setOnClickListener {
            attemptRegister()
        }

        btnGoogle.setOnClickListener {
            attemptGoogleSignUp()
        }

        btnGuest.setOnClickListener {
            FirebaseAuthHelper.signOutAndResetLocal(this)
            Toast.makeText(
                this,
                "Continuing as Guest Chef (local mode). Sign up anytime to sync with Firebase.",
                Toast.LENGTH_SHORT
            ).show()
            if (isFromOnboarding || isTaskRoot) {
                val intent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                startActivity(intent)
            }
            finish()
        }

        val openLogin = View.OnClickListener {
            FirebaseAuthHelper.clearUnverifiedSession()
            val intent = Intent(this, LoginActivity::class.java).apply {
                putExtra(LoginActivity.EXTRA_FROM_ONBOARDING, isFromOnboarding)
            }
            startActivity(intent)
            finish()
        }
        btnTabLogin.setOnClickListener(openLogin)
        tvPromptLogin.setOnClickListener(openLogin)
    }

    private fun selectRole(role: String) {
        selectedRole = if (role == UserPreferencesManager.ROLE_CHEF) {
            UserPreferencesManager.ROLE_CHEF
        } else {
            UserPreferencesManager.ROLE_USER
        }
        val primaryColor = ContextCompat.getColor(this, R.color.primary_color)
        val inactiveBg = ContextCompat.getColor(this, R.color.secondary_tint)
        val whiteColor = ContextCompat.getColor(this, R.color.white)

        if (selectedRole == UserPreferencesManager.ROLE_CHEF) {
            btnRoleChef.backgroundTintList = ColorStateList.valueOf(primaryColor)
            btnRoleChef.setTextColor(whiteColor)
            btnRoleUser.backgroundTintList = ColorStateList.valueOf(inactiveBg)
            btnRoleUser.setTextColor(primaryColor)
            tvRegisterRoleHint.setText(R.string.role_hint_chef)
        } else {
            btnRoleUser.backgroundTintList = ColorStateList.valueOf(primaryColor)
            btnRoleUser.setTextColor(whiteColor)
            btnRoleChef.backgroundTintList = ColorStateList.valueOf(inactiveBg)
            btnRoleChef.setTextColor(primaryColor)
            tvRegisterRoleHint.setText(R.string.role_hint_user)
        }
        btnRoleUser.invalidate()
        btnRoleChef.invalidate()
    }

    private fun attemptRegister() {
        val name = etName.text.toString().trim()
        val email = etEmail.text.toString().trim()
        val password = etPassword.text.toString()
        val confirm = etConfirmPassword.text.toString()

        AuthInputValidator.validateDisplayName(name)?.let { err ->
            showStatusMessage(err, isError = true)
            etName.requestFocus()
            return
        }
        AuthInputValidator.validateEmail(email)?.let { err ->
            showStatusMessage(err, isError = true)
            etEmail.requestFocus()
            return
        }
        AuthInputValidator.validatePassword(password)?.let { err ->
            showStatusMessage(err, isError = true)
            etPassword.requestFocus()
            return
        }
        AuthInputValidator.validateConfirmPassword(password, confirm)?.let { err ->
            showStatusMessage(err, isError = true)
            etConfirmPassword.requestFocus()
            return
        }

        setLoadingState(true)
        tvRegisterStatus.visibility = View.GONE

        lifecycleScope.launch {
            val result = FirebaseAuthHelper.registerWithEmail(
                name = name,
                email = email,
                password = password,
                context = this@RegisterActivity,
                selectedRole = selectedRole
            )
            when (result) {
                is RegisterResult.VerificationEmailSent -> {
                    setLoadingState(false)
                    showVerificationSentDialog(result.email)
                }

                is RegisterResult.Failure -> {
                    setLoadingState(false)
                    showStatusMessage(result.message, isError = true)
                }
            }
        }
    }

    private fun showVerificationSentDialog(email: String) {
        val roleLabel = if (selectedRole == UserPreferencesManager.ROLE_CHEF) {
            "Chef (Menu Creator)"
        } else {
            "User (Home Cook)"
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_verify_email_title)
            .setMessage(
                getString(R.string.dialog_verify_email_register_msg, email) +
                    "\n\nSelected Account Role: $roleLabel"
            )
            .setCancelable(false)
            .setPositiveButton(R.string.btn_go_to_login) { _, _ ->
                FirebaseAuthHelper.clearUnverifiedSession()
                val intent = Intent(this, LoginActivity::class.java).apply {
                    putExtra(LoginActivity.EXTRA_PREFILL_EMAIL, email)
                    putExtra(LoginActivity.EXTRA_FROM_ONBOARDING, isFromOnboarding)
                }
                startActivity(intent)
                finish()
            }
            .setNeutralButton(R.string.btn_resend_verification) { _, _ ->
                lifecycleScope.launch {
                    val resend = FirebaseAuthHelper.resendVerificationEmail()
                    if (resend.isSuccess) {
                        Toast.makeText(this@RegisterActivity, R.string.toast_verification_resent, Toast.LENGTH_LONG).show()
                    } else {
                        val err = resend.exceptionOrNull()?.message ?: "Could not resend verification email."
                        Toast.makeText(this@RegisterActivity, err, Toast.LENGTH_LONG).show()
                    }
                    showVerificationSentDialog(email)
                }
            }
            .show()
    }

    private fun attemptGoogleSignUp() {
        setLoadingState(true, isGoogle = true)
        tvRegisterStatus.visibility = View.GONE

        lifecycleScope.launch {
            val result = FirebaseAuthHelper.signInWithGoogle(
                activityContext = this@RegisterActivity,
                selectedRole = selectedRole
            )
            when (result) {
                is SignInResult.Success -> {
                    setLoadingState(false)
                    routeAfterAuth(result)
                }

                is SignInResult.GoogleSetupRequired -> {
                    setLoadingState(false)
                    MaterialAlertDialogBuilder(this@RegisterActivity)
                        .setTitle(R.string.dialog_google_setup_title)
                        .setMessage(result.message)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                }

                SignInResult.Cancelled -> {
                    setLoadingState(false)
                }

                is SignInResult.EmailNotVerified -> {
                    setLoadingState(false)
                    showVerificationSentDialog(result.email)
                }

                is SignInResult.Failure -> {
                    setLoadingState(false)
                    showStatusMessage(result.message, isError = true)
                }
            }
        }
    }

    private fun routeAfterAuth(result: SignInResult.Success) {
        UserPreferencesManager.saveRememberedRoleForAccount(
            context = this,
            uid = result.uid,
            email = result.email,
            role = result.role
        )
        val syncNote = if (result.syncResult.success) {
            result.syncResult.message
        } else {
            "Signed in! (${result.syncResult.message})"
        }
        val greetingPrefix = when (result.role) {
            UserPreferencesManager.ROLE_ADMIN -> "Welcome, Admin"
            UserPreferencesManager.ROLE_CHEF -> "Welcome, Chef"
            else -> "Welcome"
        }
        Toast.makeText(
            this,
            "$greetingPrefix ${result.displayName}! $syncNote",
            Toast.LENGTH_LONG
        ).show()

        val clearBackStack = isFromOnboarding || isTaskRoot
        ChefBottomNavHelper.routeByRole(this, role = result.role, clearBackStack = clearBackStack)
        finish()
    }

    private fun setLoadingState(loading: Boolean, isGoogle: Boolean = false) {
        btnSubmit.isEnabled = !loading
        btnGoogle.isEnabled = !loading
        btnGuest.isEnabled = !loading
        btnRoleUser.isEnabled = !loading
        btnRoleChef.isEnabled = !loading
        btnSubmit.text = getString(if (loading && !isGoogle) R.string.btn_creating_account else R.string.btn_register_submit)
        btnGoogle.text = getString(if (loading && isGoogle) R.string.btn_google_signing_in else R.string.btn_register_google)
    }

    private fun showStatusMessage(message: String, isError: Boolean) {
        tvRegisterStatus.text = message
        tvRegisterStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (isError) R.color.favorite_red else R.color.primary_color
            )
        )
        tvRegisterStatus.visibility = View.VISIBLE
    }
}
