package com.example.cookingrecipeui

import android.content.Intent
import android.os.Bundle
import android.text.InputType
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

class LoginActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PREFILL_EMAIL = "EXTRA_PREFILL_EMAIL"
        const val EXTRA_FROM_ONBOARDING = "EXTRA_FROM_ONBOARDING"
    }

    private var isFromOnboarding: Boolean = false
    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var tvForgotPassword: TextView
    private lateinit var tvLoginStatus: TextView
    private lateinit var btnSubmit: MaterialButton
    private lateinit var btnGoogle: MaterialButton
    private lateinit var btnGuest: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        UserPreferencesManager.applySavedThemeAndLanguage(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_login)

        val mainView = findViewById<View>(R.id.mainLogin)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        isFromOnboarding = intent.getBooleanExtra(EXTRA_FROM_ONBOARDING, false)

        val btnBack = findViewById<ImageButton>(R.id.btnBackLogin)
        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnLoginLanguage))
        AppLanguageUiHelper.bindThemeButton(this, findViewById(R.id.btnLoginTheme))
        val btnTabRegister = findViewById<MaterialButton>(R.id.btnLoginTabRegister)
        etEmail = findViewById(R.id.etLoginEmail)
        etPassword = findViewById(R.id.etLoginPassword)
        tvForgotPassword = findViewById(R.id.tvForgotPassword)
        tvLoginStatus = findViewById(R.id.tvLoginStatus)
        btnSubmit = findViewById(R.id.btnLoginSubmit)
        btnGoogle = findViewById(R.id.btnLoginGoogle)
        btnGuest = findViewById(R.id.btnLoginGuest)
        val tvPromptRegister = findViewById<TextView>(R.id.tvPromptRegister)

        intent.getStringExtra(EXTRA_PREFILL_EMAIL)?.trim()?.takeIf { it.isNotEmpty() }?.let {
            etEmail.setText(it)
            etPassword.requestFocus()
        }

        btnBack.setOnClickListener {
            FirebaseAuthHelper.clearUnverifiedSession()
            if (isTaskRoot) {
                startActivity(Intent(this, OnboardingActivity::class.java))
            }
            finish()
        }

        btnSubmit.setOnClickListener {
            attemptLogin()
        }

        btnGoogle.setOnClickListener {
            attemptGoogleSignIn()
        }

        tvForgotPassword.setOnClickListener {
            showForgotPasswordDialog()
        }

        btnGuest.setOnClickListener {
            FirebaseAuthHelper.signOutAndResetLocal(this)
            Toast.makeText(
                this,
                "Continuing as Guest Chef (local mode). Sign in anytime to sync with Firebase.",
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

        val openRegister = View.OnClickListener {
            FirebaseAuthHelper.clearUnverifiedSession()
            val intent = Intent(this, RegisterActivity::class.java).apply {
                putExtra(EXTRA_FROM_ONBOARDING, isFromOnboarding)
            }
            startActivity(intent)
            finish()
        }
        btnTabRegister.setOnClickListener(openRegister)
        tvPromptRegister.setOnClickListener(openRegister)
    }

    private fun attemptLogin() {
        val email = etEmail.text.toString().trim()
        val password = etPassword.text.toString()

        val emailError = AuthInputValidator.validateEmail(email)
        if (emailError != null) {
            showStatusMessage(emailError, isError = true)
            etEmail.requestFocus()
            return
        }
        val passwordError = AuthInputValidator.validatePassword(password)
        if (passwordError != null) {
            showStatusMessage(passwordError, isError = true)
            etPassword.requestFocus()
            return
        }

        setLoadingState(true)
        tvLoginStatus.visibility = View.GONE

        lifecycleScope.launch {
            when (val result = FirebaseAuthHelper.signInWithEmail(this@LoginActivity, email, password)) {
                is SignInResult.Success -> {
                    setLoadingState(false)
                    handleSignInSuccess(result)
                }

                is SignInResult.EmailNotVerified -> {
                    setLoadingState(false)
                    showEmailVerificationRequiredDialog(result.email)
                }

                is SignInResult.GoogleSetupRequired -> {
                    setLoadingState(false)
                    showGoogleSetupDialog(result.message)
                }

                SignInResult.Cancelled -> {
                    setLoadingState(false)
                }

                is SignInResult.Failure -> {
                    setLoadingState(false)
                    showStatusMessage(result.message, isError = true)
                }
            }
        }
    }

    private fun attemptGoogleSignIn() {
        setLoadingState(true, isGoogle = true)
        tvLoginStatus.visibility = View.GONE

        lifecycleScope.launch {
            when (val result = FirebaseAuthHelper.signInWithGoogle(this@LoginActivity)) {
                is SignInResult.Success -> {
                    setLoadingState(false)
                    handleSignInSuccess(result)
                }

                is SignInResult.GoogleSetupRequired -> {
                    setLoadingState(false)
                    showGoogleSetupDialog(result.message)
                }

                SignInResult.Cancelled -> {
                    setLoadingState(false)
                }

                is SignInResult.EmailNotVerified -> {
                    setLoadingState(false)
                    showEmailVerificationRequiredDialog(result.email)
                }

                is SignInResult.Failure -> {
                    setLoadingState(false)
                    showStatusMessage(result.message, isError = true)
                }
            }
        }
    }

    private fun handleSignInSuccess(result: SignInResult.Success) {
        if (result.needsRoleSelection) {
            showFirstTimeGoogleRoleDialog(result)
        } else if (result.pendingGuestRecipes.isNotEmpty()) {
            showGuestRecipeMergeDialog(
                role = result.role,
                displayName = result.displayName,
                syncResult = result.syncResult,
                guestRecipes = result.pendingGuestRecipes
            )
        } else {
            routeByRole(result.role, result.displayName, result.syncResult)
        }
    }

    private fun showGuestRecipeMergeDialog(
        role: String,
        displayName: String,
        syncResult: CloudSyncResult,
        guestRecipes: List<Recipe>
    ) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_guest_merge_title)
            .setMessage(getString(R.string.dialog_guest_merge_message, guestRecipes.size))
            .setCancelable(false)
            .setPositiveButton(R.string.btn_merge_upload_guest) { _, _ ->
                setLoadingState(true)
                lifecycleScope.launch {
                    val mergeRes = OfflineFirstSyncCoordinator.mergeAndUploadGuestRecipes(
                        context = this@LoginActivity,
                        guestRecipes = guestRecipes
                    )
                    setLoadingState(false)
                    val combinedSync = if (mergeRes.success) {
                        syncResult.copy(
                            success = true,
                            message = getString(R.string.toast_guest_recipes_merged, guestRecipes.size)
                        )
                    } else {
                        syncResult.copy(
                            success = false,
                            message = OfflineFirstSyncCoordinator.STATUS_SAVED_LOCALLY_PENDING
                        )
                    }
                    routeByRole(role, displayName, combinedSync)
                }
            }
            .setNegativeButton(R.string.btn_skip_guest_merge) { _, _ ->
                routeByRole(role, displayName, syncResult)
            }
            .show()
    }

    private fun showFirstTimeGoogleRoleDialog(result: SignInResult.Success) {
        val options = arrayOf(
            getString(R.string.role_pill_user),
            getString(R.string.role_pill_chef)
        )
        var pickedIndex = 0
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_choose_role_title)
            .setSingleChoiceItems(options, 0) { _, which ->
                pickedIndex = which
            }
            .setCancelable(false)
            .setPositiveButton(R.string.btn_continue_role) { _, _ ->
                val chosenRole = if (pickedIndex == 1) {
                    UserPreferencesManager.ROLE_CHEF
                } else {
                    UserPreferencesManager.ROLE_USER
                }
                setLoadingState(true)
                lifecycleScope.launch {
                    val setupRes = FirebaseCloudSyncManager.completeInitialRoleSetup(
                        context = this@LoginActivity,
                        chosenRole = chosenRole
                    )
                    setLoadingState(false)
                    if (result.pendingGuestRecipes.isNotEmpty()) {
                        showGuestRecipeMergeDialog(
                            role = setupRes.role,
                            displayName = result.displayName,
                            syncResult = setupRes,
                            guestRecipes = result.pendingGuestRecipes
                        )
                    } else {
                        routeByRole(setupRes.role, result.displayName, setupRes)
                    }
                }
            }
            .show()
    }

    private fun routeByRole(role: String, displayName: String, syncResult: CloudSyncResult) {
        val syncNote = if (syncResult.success) {
            syncResult.message
        } else {
            "Signed in! (${syncResult.message})"
        }
        val greeting = when (role) {
            UserPreferencesManager.ROLE_ADMIN -> "Welcome, Admin $displayName!"
            UserPreferencesManager.ROLE_CHEF -> "Welcome back, Chef $displayName! 👨‍🍳"
            else -> "Welcome back, $displayName!"
        }
        Toast.makeText(this, "$greeting $syncNote", Toast.LENGTH_LONG).show()

        val clearBackStack = isFromOnboarding || isTaskRoot
        AppAnalyticsHelper.logLoginSuccess(this, method = "firebase_auth", role = role)
        ChefBottomNavHelper.routeByRole(this, role = role, clearBackStack = clearBackStack)
        finish()
    }

    private fun showGoogleSetupDialog(message: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_google_setup_title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun showEmailVerificationRequiredDialog(email: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_verify_email_title)
            .setMessage(getString(R.string.dialog_verify_email_login_msg, email))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                FirebaseAuthHelper.clearUnverifiedSession()
            }
            .setNeutralButton(R.string.btn_resend_verification) { _, _ ->
                lifecycleScope.launch {
                    val resendResult = FirebaseAuthHelper.resendVerificationEmail()
                    FirebaseAuthHelper.clearUnverifiedSession()
                    if (resendResult.isSuccess) {
                        showStatusMessage(getString(R.string.toast_verification_resent), isError = false)
                        Toast.makeText(this@LoginActivity, R.string.toast_verification_resent, Toast.LENGTH_LONG).show()
                    } else {
                        val err = resendResult.exceptionOrNull()?.message ?: "Could not resend verification email."
                        showStatusMessage(err, isError = true)
                    }
                }
            }
            .setOnDismissListener {
                FirebaseAuthHelper.clearUnverifiedSession()
            }
            .show()
    }

    private fun showForgotPasswordDialog() {
        val density = resources.displayMetrics.density
        val padH = (20 * density).toInt()
        val padV = (12 * density).toInt()

        val input = EditText(this).apply {
            hint = getString(R.string.hint_email)
            inputType = InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setText(etEmail.text.toString().trim())
            setSelection(text.length)
            setPadding(padH, padV, padH, padV)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_forgot_password_title)
            .setMessage(R.string.dialog_forgot_password_msg)
            .setView(input)
            .setPositiveButton(R.string.btn_send_reset_link) { _, _ ->
                val targetEmail = input.text.toString().trim()
                val validationErr = AuthInputValidator.validateEmail(targetEmail)
                if (validationErr != null) {
                    showStatusMessage(validationErr, isError = true)
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    val resetResult = FirebaseAuthHelper.sendPasswordResetEmail(targetEmail)
                    if (resetResult.isSuccess) {
                        val msg = getString(R.string.toast_reset_email_sent, targetEmail)
                        showStatusMessage(msg, isError = false)
                        Toast.makeText(this@LoginActivity, msg, Toast.LENGTH_LONG).show()
                    } else {
                        val err = resetResult.exceptionOrNull()?.message ?: "Could not send password reset email."
                        showStatusMessage(err, isError = true)
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun setLoadingState(loading: Boolean, isGoogle: Boolean = false) {
        btnSubmit.isEnabled = !loading
        btnGoogle.isEnabled = !loading
        btnGuest.isEnabled = !loading
        tvForgotPassword.isEnabled = !loading
        btnSubmit.text = getString(if (loading && !isGoogle) R.string.btn_logging_in else R.string.btn_login)
        btnGoogle.text = getString(if (loading && isGoogle) R.string.btn_google_signing_in else R.string.btn_login_google)
    }

    private fun showStatusMessage(message: String, isError: Boolean) {
        tvLoginStatus.text = message
        tvLoginStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (isError) R.color.favorite_red else R.color.primary_color
            )
        )
        tvLoginStatus.visibility = View.VISIBLE
    }
}
