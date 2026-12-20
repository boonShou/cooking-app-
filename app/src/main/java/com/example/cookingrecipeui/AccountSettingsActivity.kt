package com.example.cookingrecipeui

import android.Manifest
import android.app.DatePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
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
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

class AccountSettingsActivity : AppCompatActivity() {

    private lateinit var ivAccountAvatar: ImageView
    private lateinit var btnAvatarCamera: MaterialButton
    private lateinit var btnAvatarGallery: MaterialButton
    private lateinit var btnAvatarRemove: MaterialButton
    private lateinit var etAccountName: EditText
    private lateinit var etAccountBio: EditText
    private lateinit var spinnerAccountSkill: Spinner
    private lateinit var tvAccountDob: TextView
    private lateinit var tvAccountAgeBadge: TextView
    private lateinit var btnClearDob: MaterialButton
    private lateinit var spinnerAccountGender: Spinner
    private lateinit var etAccountPhone: EditText
    private lateinit var etAccountRecoveryEmail: EditText
    private lateinit var btnSaveAccountProfile: MaterialButton

    private lateinit var tvAccountPrimaryEmail: TextView
    private lateinit var tvAccountProviderBadge: TextView
    private lateinit var tvGuestSecurityNote: TextView
    private lateinit var llSecurityActions: LinearLayout
    private lateinit var btnChangeEmail: MaterialButton
    private lateinit var btnUpdatePassword: MaterialButton
    private lateinit var btnSendResetPassword: MaterialButton
    private lateinit var btnDeleteAccount: MaterialButton
    private lateinit var tvSyncStatusBadge: TextView
    private lateinit var btnOpenTrash: MaterialButton
    private lateinit var btnExportBackup: MaterialButton
    private lateinit var btnImportBackup: MaterialButton

    private var currentPhotoBase64: String = ""
    private var currentPhotoUrl: String = ""
    private var selectedDobIso: String = ""
    private var pendingCameraUri: Uri? = null

    private val pickGalleryLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) processSelectedAvatarUri(uri)
        }

    private val takePhotoLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val uri = pendingCameraUri
            if (success && uri != null) {
                processSelectedAvatarUri(uri)
            }
        }

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                launchCameraCapture()
            } else {
                Toast.makeText(this, "Camera permission is required to take a profile photo.", Toast.LENGTH_SHORT).show()
            }
        }

    private val exportBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) {
                performBackupExport(uri)
            }
        }

    private val importBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                performBackupImport(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString(STATE_PENDING_CAMERA_URI)?.let {
            pendingCameraUri = Uri.parse(it)
        }
        enableEdgeToEdge()
        setContentView(R.layout.activity_account_settings)

        val mainView = findViewById<View>(R.id.mainAccountSettings)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        bindViews()
        setupSpinners()
        loadCurrentData()
        setupListeners()
    }

    private fun bindViews() {
        findViewById<ImageButton>(R.id.btnBackAccountSettings).setOnClickListener { finish() }
        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnAccountSettingsLanguage))
        ivAccountAvatar = findViewById(R.id.ivAccountAvatar)
        btnAvatarCamera = findViewById(R.id.btnAvatarCamera)
        btnAvatarGallery = findViewById(R.id.btnAvatarGallery)
        btnAvatarRemove = findViewById(R.id.btnAvatarRemove)
        etAccountName = findViewById(R.id.etAccountName)
        etAccountBio = findViewById(R.id.etAccountBio)
        spinnerAccountSkill = findViewById(R.id.spinnerAccountSkill)
        tvAccountDob = findViewById(R.id.tvAccountDob)
        tvAccountAgeBadge = findViewById(R.id.tvAccountAgeBadge)
        btnClearDob = findViewById(R.id.btnClearDob)
        spinnerAccountGender = findViewById(R.id.spinnerAccountGender)
        etAccountPhone = findViewById(R.id.etAccountPhone)
        etAccountRecoveryEmail = findViewById(R.id.etAccountRecoveryEmail)
        btnSaveAccountProfile = findViewById(R.id.btnSaveAccountProfile)

        tvAccountPrimaryEmail = findViewById(R.id.tvAccountPrimaryEmail)
        tvAccountProviderBadge = findViewById(R.id.tvAccountProviderBadge)
        tvGuestSecurityNote = findViewById(R.id.tvGuestSecurityNote)
        llSecurityActions = findViewById(R.id.llSecurityActions)
        btnChangeEmail = findViewById(R.id.btnChangeEmail)
        btnUpdatePassword = findViewById(R.id.btnUpdatePassword)
        btnSendResetPassword = findViewById(R.id.btnSendResetPassword)
        btnDeleteAccount = findViewById(R.id.btnDeleteAccount)
        tvSyncStatusBadge = findViewById(R.id.tvSyncStatusBadge)
        btnOpenTrash = findViewById(R.id.btnOpenTrash)
        btnExportBackup = findViewById(R.id.btnExportBackup)
        btnImportBackup = findViewById(R.id.btnImportBackup)
    }

    private fun setupSpinners() {
        spinnerAccountSkill.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            UserPreferencesManager.SKILL_LEVEL_OPTIONS
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }

        spinnerAccountGender.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            UserPreferencesManager.GENDER_OPTIONS
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
    }

    private fun loadCurrentData() {
        val verifiedUser = FirebaseAuthHelper.currentVerifiedUser()
        val details = UserPreferencesManager.getProfileDetails(this)

        currentPhotoBase64 = details.photoBase64
        currentPhotoUrl = details.photoUrl.ifBlank { verifiedUser?.photoUrl?.toString().orEmpty() }
        selectedDobIso = details.dateOfBirth

        ProfilePhotoCodec.bindProfileAvatar(ivAccountAvatar, currentPhotoBase64, currentPhotoUrl)

        etAccountName.setText(UserPreferencesManager.getChefName(this))
        etAccountBio.setText(details.bio)

        val skillIdx = UserPreferencesManager.SKILL_LEVEL_OPTIONS
            .indexOfFirst { it.equals(details.skillLevel, ignoreCase = true) }
            .coerceAtLeast(0)
        spinnerAccountSkill.setSelection(skillIdx)

        val genderIdx = UserPreferencesManager.GENDER_OPTIONS
            .indexOfFirst { it.equals(details.gender, ignoreCase = true) }
            .coerceAtLeast(0)
        spinnerAccountGender.setSelection(genderIdx)

        etAccountPhone.setText(details.phoneNumber)
        etAccountRecoveryEmail.setText(details.recoveryEmail)
        updateDobUi()

        // Security section state
        if (verifiedUser != null) {
            tvAccountPrimaryEmail.text = verifiedUser.email ?: getString(R.string.profile_email)
            tvAccountProviderBadge.text = "Signed in via: ${FirebaseAuthHelper.getConnectedProvidersSummary()}"
            tvGuestSecurityNote.visibility = View.GONE
            llSecurityActions.visibility = View.VISIBLE

            val hasPassword = FirebaseAuthHelper.isPasswordProviderLinked()
            btnChangeEmail.visibility = if (hasPassword) View.VISIBLE else View.GONE
            btnUpdatePassword.visibility = if (hasPassword) View.VISIBLE else View.GONE
            btnSendResetPassword.visibility = if (hasPassword) View.VISIBLE else View.GONE
        } else {
            tvAccountPrimaryEmail.text = getString(R.string.profile_email)
            tvAccountProviderBadge.text = FirebaseAuthHelper.getConnectedProvidersSummary()
            tvGuestSecurityNote.visibility = View.VISIBLE
            llSecurityActions.visibility = View.GONE
        }

        refreshSyncStatusBadge()
    }

    private fun setupListeners() {
        btnAvatarCamera.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                launchCameraCapture()
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }

        btnAvatarGallery.setOnClickListener {
            pickGalleryLauncher.launch("image/*")
        }

        btnAvatarRemove.setOnClickListener {
            currentPhotoBase64 = ""
            currentPhotoUrl = ""
            ProfilePhotoCodec.bindProfileAvatar(ivAccountAvatar, "", "")
            Toast.makeText(this, "Profile photo removed. Tap Save Profile to confirm.", Toast.LENGTH_SHORT).show()
        }

        tvAccountDob.setOnClickListener { showDobDatePicker() }
        btnClearDob.setOnClickListener {
            selectedDobIso = ""
            updateDobUi()
        }

        btnSaveAccountProfile.setOnClickListener { saveProfileDetails() }

        btnChangeEmail.setOnClickListener { showChangeEmailDialog() }
        btnUpdatePassword.setOnClickListener { showUpdatePasswordDialog() }

        btnSendResetPassword.setOnClickListener {
            val email = FirebaseAuthHelper.currentVerifiedUser()?.email.orEmpty()
            if (email.isBlank()) {
                Toast.makeText(this, "No verified email found for this account.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            btnSendResetPassword.isEnabled = false
            lifecycleScope.launch {
                val res = FirebaseAuthHelper.sendPasswordResetEmail(email)
                btnSendResetPassword.isEnabled = true
                if (res.isSuccess) {
                    Toast.makeText(
                        this@AccountSettingsActivity,
                        getString(R.string.toast_reset_email_sent, email),
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(
                        this@AccountSettingsActivity,
                        res.exceptionOrNull()?.message ?: "Could not send password reset email.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        btnDeleteAccount.setOnClickListener { showDeleteAccountDialog() }
        btnOpenTrash.setOnClickListener { showTrashRecoveryDialog() }
        btnExportBackup.setOnClickListener { launchExportBackup() }
        btnImportBackup.setOnClickListener { launchImportBackup() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingCameraUri?.let { outState.putString(STATE_PENDING_CAMERA_URI, it.toString()) }
    }

    private fun launchCameraCapture() {
        try {
            val captureDir = File(cacheDir, "avatar_captures").apply { if (!exists()) mkdirs() }
            val file = File(captureDir, "avatar_capture_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(
                this,
                "${applicationContext.packageName}.fileprovider",
                file
            )
            pendingCameraUri = uri
            takePhotoLauncher.launch(uri)
        } catch (t: Throwable) {
            Toast.makeText(this, "Could not launch camera: ${t.message}", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val STATE_PENDING_CAMERA_URI = "state_pending_camera_uri"
    }

    private fun processSelectedAvatarUri(uri: Uri) {
        btnAvatarCamera.isEnabled = false
        btnAvatarGallery.isEnabled = false
        lifecycleScope.launch {
            val encoded = withContext(Dispatchers.IO) {
                ProfilePhotoCodec.encodeUriToCompressedBase64(this@AccountSettingsActivity, uri)
            }
            btnAvatarCamera.isEnabled = true
            btnAvatarGallery.isEnabled = true

            if (encoded != null) {
                currentPhotoBase64 = encoded
                ProfilePhotoCodec.bindProfileAvatar(ivAccountAvatar, currentPhotoBase64, currentPhotoUrl)
                val approxKb = (encoded.length * 3 / 4) / 1024
                Toast.makeText(
                    this@AccountSettingsActivity,
                    "Photo ready (${approxKb} KB compressed for free Firestore sync). Tap Save Profile!",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(this@AccountSettingsActivity, "Could not read selected photo.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showDobDatePicker() {
        val cal = Calendar.getInstance()
        var initYear = 2000
        var initMonth = 0
        var initDay = 1

        val parts = selectedDobIso.split("-")
        if (parts.size == 3) {
            parts[0].toIntOrNull()?.let { initYear = it }
            parts[1].toIntOrNull()?.let { initMonth = (it - 1).coerceIn(0, 11) }
            parts[2].toIntOrNull()?.let { initDay = it.coerceIn(1, 31) }
        }

        DatePickerDialog(this, { _, year, month0, dayOfMonth ->
            selectedDobIso = ProfileDataValidator.formatDobIso(year, month0 + 1, dayOfMonth)
            updateDobUi()
        }, initYear, initMonth, initDay).apply {
            datePicker.maxDate = cal.timeInMillis
            show()
        }
    }

    private fun updateDobUi() {
        if (selectedDobIso.isBlank()) {
            tvAccountDob.text = ""
            tvAccountAgeBadge.text = getString(R.string.label_age_not_set)
            btnClearDob.visibility = View.GONE
        } else {
            tvAccountDob.text = selectedDobIso
            val age = ProfileDataValidator.calculateAgeFromDob(selectedDobIso)
            tvAccountAgeBadge.text = if (age != null) {
                getString(R.string.label_age_format, age)
            } else {
                getString(R.string.label_age_not_set)
            }
            btnClearDob.visibility = View.VISIBLE
        }
    }

    private fun saveProfileDetails() {
        val name = etAccountName.text.toString().trim()
        val bio = etAccountBio.text.toString().trim()
        val phone = etAccountPhone.text.toString().trim()
        val recoveryEmail = etAccountRecoveryEmail.text.toString().trim()
        val primaryEmail = FirebaseAuthHelper.currentVerifiedUser()?.email.orEmpty()

        AuthInputValidator.validateDisplayName(name)?.let {
            Toast.makeText(this, it, Toast.LENGTH_SHORT).show()
            etAccountName.requestFocus()
            return
        }
        ProfileDataValidator.validateBio(bio)?.let {
            Toast.makeText(this, it, Toast.LENGTH_SHORT).show()
            etAccountBio.requestFocus()
            return
        }
        ProfileDataValidator.validatePhoneNumber(phone)?.let {
            Toast.makeText(this, it, Toast.LENGTH_SHORT).show()
            etAccountPhone.requestFocus()
            return
        }
        ProfileDataValidator.validateRecoveryEmail(recoveryEmail, primaryEmail)?.let {
            Toast.makeText(this, it, Toast.LENGTH_SHORT).show()
            etAccountRecoveryEmail.requestFocus()
            return
        }

        val selectedSkill = UserPreferencesManager.SKILL_LEVEL_OPTIONS
            .getOrElse(spinnerAccountSkill.selectedItemPosition) { UserPreferencesManager.DEFAULT_SKILL_LEVEL }
        val selectedGender = UserPreferencesManager.GENDER_OPTIONS
            .getOrElse(spinnerAccountGender.selectedItemPosition) { UserPreferencesManager.DEFAULT_GENDER }
        val calculatedAge = if (selectedDobIso.isNotBlank()) {
            ProfileDataValidator.calculateAgeFromDob(selectedDobIso)
        } else {
            null
        }

        val details = UserProfileDetails(
            bio = bio,
            skillLevel = selectedSkill,
            dateOfBirth = selectedDobIso,
            age = calculatedAge,
            gender = selectedGender,
            phoneNumber = phone,
            recoveryEmail = recoveryEmail,
            photoBase64 = currentPhotoBase64,
            photoUrl = currentPhotoUrl
        )

        btnSaveAccountProfile.isEnabled = false
        UserPreferencesManager.updateChefName(this, name)
        UserPreferencesManager.saveProfileDetails(this, details)

        if (FirebaseAuthHelper.isVerifiedSignedIn()) {
            RecipeRepository.saveUserSession(this, name, primaryEmail.ifBlank { RecipeRepository.getUserEmail(this) })
            lifecycleScope.launch {
                FirebaseAuthHelper.updateDisplayNameIfSignedIn(name)
                val syncResult = OfflineFirstSyncCoordinator.syncAllNow(this@AccountSettingsActivity)
                btnSaveAccountProfile.isEnabled = true
                val msg = if (syncResult.success) {
                    "Account profile saved & synced ✓"
                } else {
                    OfflineFirstSyncCoordinator.STATUS_SAVED_LOCALLY_PENDING
                }
                refreshSyncStatusBadge()
                Toast.makeText(this@AccountSettingsActivity, msg, Toast.LENGTH_LONG).show()
            }
        } else {
            btnSaveAccountProfile.isEnabled = true
            refreshSyncStatusBadge()
            Toast.makeText(this, "Profile saved locally! Sign in anytime to sync across devices.", Toast.LENGTH_LONG).show()
        }
    }

    private fun refreshSyncStatusBadge() {
        lifecycleScope.launch {
            val (hasPending, trashCount) = withContext(Dispatchers.IO) {
                RecipeRepository.purgeExpiredTrash(this@AccountSettingsActivity)
                val pending = OfflineFirstSyncCoordinator.hasPendingLocalUploads(this@AccountSettingsActivity)
                val deleted = RecipeRepository.getDeletedRecipes(this@AccountSettingsActivity).size
                pending to deleted
            }
            val backendLabel = if (FirebaseSqlSyncManager.isConfigured()) "Firebase SQL" else "Firestore"
            tvSyncStatusBadge.text = if (hasPending) {
                getString(R.string.sync_status_pending_uploads)
            } else if (FirebaseAuthHelper.isVerifiedSignedIn()) {
                "${getString(R.string.sync_status_all_synced)} ($backendLabel)"
            } else {
                getString(R.string.sync_status_all_synced)
            }
            btnOpenTrash.text = if (trashCount > 0) {
                "${getString(R.string.btn_open_trash)} ($trashCount)"
            } else {
                getString(R.string.btn_open_trash)
            }
        }
    }

    private fun showTrashRecoveryDialog() {
        lifecycleScope.launch {
            val deletedRecipes = withContext(Dispatchers.IO) {
                RecipeRepository.purgeExpiredTrash(this@AccountSettingsActivity)
                RecipeRepository.getDeletedRecipes(this@AccountSettingsActivity)
            }
            if (deletedRecipes.isEmpty()) {
                MaterialAlertDialogBuilder(this@AccountSettingsActivity)
                    .setTitle(R.string.dialog_trash_title)
                    .setMessage(R.string.dialog_trash_empty)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
                refreshSyncStatusBadge()
                return@launch
            }

            val now = System.currentTimeMillis()
            val items = deletedRecipes.map { entity ->
                val elapsed = (now - (entity.deletedAt ?: now)).coerceAtLeast(0L)
                val remainingMs = (SyncMergeEngine.THIRTY_DAYS_MILLIS - elapsed).coerceAtLeast(0L)
                val daysLeft = ceil(remainingMs.toDouble() / (24.0 * 60.0 * 60.0 * 1000.0)).toInt().coerceAtLeast(1)
                "${entity.title}\n${getString(R.string.dialog_trash_item_detail, entity.category, daysLeft)}"
            }.toTypedArray()

            MaterialAlertDialogBuilder(this@AccountSettingsActivity)
                .setTitle(R.string.dialog_trash_title)
                .setItems(items) { _, which ->
                    val chosen = deletedRecipes[which]
                    showTrashItemActionDialog(chosen.id, chosen.title)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun showTrashItemActionDialog(recipeId: String, title: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(getString(R.string.dialog_trash_title))
            .setPositiveButton(R.string.btn_trash_restore) { _, _ ->
                lifecycleScope.launch {
                    val restored = withContext(Dispatchers.IO) {
                        RecipeRepository.restoreRecipe(this@AccountSettingsActivity, recipeId)
                    }
                    if (restored) {
                        AppAnalyticsHelper.logTrashAction(this@AccountSettingsActivity, "restore")
                        if (FirebaseAuthHelper.isVerifiedSignedIn()) {
                            FirebaseCloudSyncManager.autoSyncNow(this@AccountSettingsActivity)
                        }
                        Toast.makeText(
                            this@AccountSettingsActivity,
                            getString(R.string.toast_trash_restored, title),
                            Toast.LENGTH_SHORT
                        ).show()
                        refreshSyncStatusBadge()
                    }
                }
            }
            .setNegativeButton(R.string.btn_trash_delete_forever) { _, _ ->
                lifecycleScope.launch {
                    val purged = withContext(Dispatchers.IO) {
                        RecipeRepository.permanentlyDeleteRecipe(this@AccountSettingsActivity, recipeId)
                    }
                    if (purged) {
                        AppAnalyticsHelper.logTrashAction(this@AccountSettingsActivity, "delete_forever")
                        if (FirebaseAuthHelper.isVerifiedSignedIn()) {
                            FirebaseCloudSyncManager.autoSyncNow(this@AccountSettingsActivity)
                        }
                        Toast.makeText(
                            this@AccountSettingsActivity,
                            getString(R.string.toast_trash_deleted_forever, title),
                            Toast.LENGTH_SHORT
                        ).show()
                        refreshSyncStatusBadge()
                    }
                }
            }
            .setNeutralButton(android.R.string.cancel, null)
            .show()
    }

    private fun launchExportBackup() {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        exportBackupLauncher.launch("cooking_recipe_backup_$stamp.json")
    }

    private fun launchImportBackup() {
        importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
    }

    private fun performBackupExport(uri: Uri) {
        btnExportBackup.isEnabled = false
        lifecycleScope.launch {
            val result = LocalBackupManager.exportToUri(this@AccountSettingsActivity, uri)
            btnExportBackup.isEnabled = true
            result.onSuccess { summary ->
                AppAnalyticsHelper.logBackupAction(
                    context = this@AccountSettingsActivity,
                    action = "export",
                    recipesCount = summary.recipesCount,
                    mealsCount = summary.scheduledMealsCount
                )
                Toast.makeText(
                    this@AccountSettingsActivity,
                    getString(
                        R.string.toast_backup_export_success,
                        summary.recipesCount,
                        summary.scheduledMealsCount,
                        summary.categoriesCount
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }.onFailure { err ->
                Toast.makeText(
                    this@AccountSettingsActivity,
                    err.message ?: "Could not export backup.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun performBackupImport(uri: Uri) {
        btnImportBackup.isEnabled = false
        lifecycleScope.launch {
            val result = LocalBackupManager.importFromUri(this@AccountSettingsActivity, uri)
            btnImportBackup.isEnabled = true
            result.onSuccess { summary ->
                AppAnalyticsHelper.logBackupAction(
                    context = this@AccountSettingsActivity,
                    action = "import",
                    recipesCount = summary.recipesCount,
                    mealsCount = summary.scheduledMealsCount
                )
                refreshSyncStatusBadge()
                Toast.makeText(
                    this@AccountSettingsActivity,
                    getString(
                        R.string.toast_backup_import_success,
                        summary.recipesCount,
                        summary.scheduledMealsCount
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }.onFailure { err ->
                Toast.makeText(
                    this@AccountSettingsActivity,
                    err.message ?: "Could not import backup.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun showChangeEmailDialog() {
        val density = resources.displayMetrics.density
        val pad = (18 * density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        val etCurrentPwd = EditText(this).apply {
            hint = "Current password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val etNewEmail = EditText(this).apply {
            hint = "New email address"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        container.addView(etCurrentPwd)
        container.addView(etNewEmail)

        MaterialAlertDialogBuilder(this)
            .setTitle("Change Login Email ✉️")
            .setMessage("For security, confirm your current password. Firebase will send a verification link to your new email before switching.")
            .setView(container)
            .setPositiveButton("Send Verification") { _, _ ->
                val pwd = etCurrentPwd.text.toString()
                val newEmail = etNewEmail.text.toString().trim()
                if (pwd.isEmpty()) {
                    Toast.makeText(this, "Please enter your current password.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    val res = FirebaseAuthHelper.requestEmailChangeWithReauth(pwd, newEmail)
                    if (res.isSuccess) {
                        Toast.makeText(
                            this@AccountSettingsActivity,
                            "Verification email sent to $newEmail! Click the link to complete the email change.",
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        Toast.makeText(
                            this@AccountSettingsActivity,
                            res.exceptionOrNull()?.message ?: "Could not request email change.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showUpdatePasswordDialog() {
        val density = resources.displayMetrics.density
        val pad = (18 * density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        val etCurrentPwd = EditText(this).apply {
            hint = "Current password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val etNewPwd = EditText(this).apply {
            hint = "New password (min 6 chars)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val etConfirmPwd = EditText(this).apply {
            hint = "Confirm new password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        container.addView(etCurrentPwd)
        container.addView(etNewPwd)
        container.addView(etConfirmPwd)

        MaterialAlertDialogBuilder(this)
            .setTitle("Update Password 🔐")
            .setMessage("Enter your current password and choose a new password.")
            .setView(container)
            .setPositiveButton("Update") { _, _ ->
                val cur = etCurrentPwd.text.toString()
                val next = etNewPwd.text.toString()
                val confirm = etConfirmPwd.text.toString()
                AuthInputValidator.validatePassword(next)?.let {
                    Toast.makeText(this, it, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                AuthInputValidator.validateConfirmPassword(next, confirm)?.let {
                    Toast.makeText(this, it, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    val res = FirebaseAuthHelper.updatePasswordWithReauth(cur, next)
                    if (res.isSuccess) {
                        Toast.makeText(this@AccountSettingsActivity, "Password updated successfully ✓", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(
                            this@AccountSettingsActivity,
                            res.exceptionOrNull()?.message ?: "Could not update password.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showDeleteAccountDialog() {
        val needsPassword = FirebaseAuthHelper.isPasswordProviderLinked()
        val etPassword = if (needsPassword) {
            EditText(this).apply {
                hint = "Confirm your password to delete"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                val pad = (18 * resources.displayMetrics.density).toInt()
                setPadding(pad, pad / 2, pad, pad / 2)
            }
        } else {
            null
        }

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("Delete Account Permanently?")
            .setMessage("This permanently removes your Firebase account and all synced recipes, categories, and meal schedules. This cannot be undone.")
        if (etPassword != null) {
            builder.setView(etPassword)
        }
        builder.setPositiveButton("Delete Forever") { _, _ ->
            val pwd = etPassword?.text?.toString()
            if (needsPassword && pwd.isNullOrEmpty()) {
                Toast.makeText(this, "Please enter your password to confirm deletion.", Toast.LENGTH_SHORT).show()
                return@setPositiveButton
            }
            lifecycleScope.launch {
                val res = FirebaseAuthHelper.deleteAccountWithOptionalPassword(this@AccountSettingsActivity, pwd)
                if (res.isSuccess) {
                    Toast.makeText(this@AccountSettingsActivity, "Account deleted.", Toast.LENGTH_LONG).show()
                    startActivity(Intent(this@AccountSettingsActivity, LoginActivity::class.java).apply {
                        putExtra(LoginActivity.EXTRA_FROM_ONBOARDING, true)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    })
                    finish()
                } else {
                    Toast.makeText(
                        this@AccountSettingsActivity,
                        res.exceptionOrNull()?.message ?: "Could not delete account.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
