package com.example.cookingrecipeui

import android.content.Context
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.tasks.await

sealed class SignInResult {
    data class Success(
        val uid: String,
        val displayName: String,
        val email: String,
        val syncResult: CloudSyncResult,
        val role: String = syncResult.role,
        val needsRoleSelection: Boolean = syncResult.needsRoleSelection,
        val pendingGuestRecipes: List<Recipe> = emptyList()
    ) : SignInResult()

    data class EmailNotVerified(val email: String) : SignInResult()
    data class GoogleSetupRequired(val message: String) : SignInResult()
    data object Cancelled : SignInResult()
    data class Failure(val message: String) : SignInResult()
}

sealed class RegisterResult {
    data class VerificationEmailSent(val displayName: String, val email: String) : RegisterResult()
    data class Failure(val message: String) : RegisterResult()
}

/**
 * Pure Kotlin input validators and error message mappers for Firebase Authentication.
 * Kept Android-free so every branch is verifiable via JVM unit tests.
 */
object AuthInputValidator {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun validateDisplayName(name: String): String? {
        val clean = name.trim()
        return when {
            clean.isEmpty() -> "Please enter your full name."
            clean.length < 2 -> "Name must be at least 2 characters."
            clean.length > 80 -> "Name must be 80 characters or fewer."
            else -> null
        }
    }

    fun validateEmail(email: String): String? {
        val clean = email.trim()
        return when {
            clean.isEmpty() -> "Please enter your email address."
            clean.length > 160 -> "Email address is too long."
            !EMAIL_REGEX.matches(clean) -> "Please enter a valid email address."
            else -> null
        }
    }

    fun validatePassword(password: String): String? {
        return when {
            password.isEmpty() -> "Please enter a password."
            password.length < 6 -> "Password must be at least 6 characters."
            password.length > 128 -> "Password is too long."
            else -> null
        }
    }

    fun validateConfirmPassword(password: String, confirmPassword: String): String? {
        return when {
            confirmPassword.isEmpty() -> "Please confirm your password."
            password != confirmPassword -> "Passwords do not match."
            else -> null
        }
    }

    fun deriveDisplayName(displayName: String?, email: String?): String {
        val cleaned = displayName?.trim().orEmpty()
        if (cleaned.isNotBlank()) return cleaned.take(80)
        val prefix = email?.trim()?.substringBefore("@").orEmpty()
            .replace(".", " ")
            .replace("_", " ")
            .trim()
        if (prefix.isBlank()) return "Home Chef"
        return prefix.split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .joinToString(" ") { word -> word.replaceFirstChar { it.uppercaseChar() } }
            .take(80)
            .ifBlank { "Home Chef" }
    }

    fun friendlyErrorMessageFromDetails(
        exceptionSimpleName: String?,
        errorCode: String?,
        rawMessage: String?
    ): String {
        val code = errorCode?.uppercase().orEmpty()
        val msg = rawMessage?.uppercase().orEmpty()
        return when {
            exceptionSimpleName == "FirebaseAuthWeakPasswordException" ||
                code == "ERROR_WEAK_PASSWORD" || "WEAK_PASSWORD" in msg ->
                "Password is too weak. Please use at least 6 characters with letters and numbers."

            exceptionSimpleName == "FirebaseAuthUserCollisionException" ||
                code == "ERROR_EMAIL_ALREADY_IN_USE" || "EMAIL_EXISTS" in msg ->
                "An account with this email already exists. Please log in instead."

            exceptionSimpleName == "FirebaseAuthInvalidUserException" ||
                code == "ERROR_USER_NOT_FOUND" || "USER_NOT_FOUND" in msg ->
                "No account found with this email. Please sign up first."

            exceptionSimpleName == "FirebaseAuthRecentLoginRequiredException" ||
                code == "ERROR_REQUIRES_RECENT_LOGIN" || "REQUIRES_RECENT_LOGIN" in msg ->
                "For security, please log out and log back in before making this sensitive change."

            code == "ERROR_USER_DISABLED" || "USER_DISABLED" in msg ->
                "This account has been disabled. Please contact support."

            exceptionSimpleName == "FirebaseAuthInvalidCredentialsException" ||
                code in setOf("ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_EMAIL") ||
                "INVALID_LOGIN_CREDENTIALS" in msg || "WRONG_PASSWORD" in msg ->
                "Incorrect email or password. Please check your details or use Forgot Password."

            exceptionSimpleName == "FirebaseNetworkException" ||
                "NETWORK" in msg || "TIMEOUT" in msg ->
                "No internet connection. Please check your network and try again."

            exceptionSimpleName == "FirebaseTooManyRequestsException" ||
                "TOO_MANY_ATTEMPTS" in msg || "TOO_MANY_REQUESTS" in msg ->
                "Too many attempts. Please wait a minute and try again."

            "OPERATION_NOT_ALLOWED" in msg || "CONFIGURATION_NOT_FOUND" in msg ->
                "This sign-in provider is not enabled yet in Firebase Console → Authentication → Sign-in method."

            else -> rawMessage?.takeIf { it.isNotBlank() } ?: "Authentication failed. Please try again."
        }
    }
}

/**
 * Wrapper around Firebase Authentication supporting:
 * - Email/Password Sign Up + Verification Email
 * - Verified Email/Password Sign In + Forgot Password
 * - Real Google Sign-In / Sign-Up via Android Credential Manager + GoogleAuthProvider
 * - Account Security (Change Email with verification, Update Password with re-auth, Delete Account)
 * - Clean Sign Out with per-user local data isolation
 */
object FirebaseAuthHelper {

    // Fixed Built-In System Admin Account (for direct Admin login)
    const val FIXED_ADMIN_EMAIL = "admin@cookingrecipe.app"
    const val FIXED_ADMIN_PASSWORD = "Admin@1234"
    const val FIXED_ADMIN_DISPLAY_NAME = "System Admin"

    fun isFixedAdminEmail(email: String?): Boolean {
        return email?.trim()?.equals(FIXED_ADMIN_EMAIL, ignoreCase = true) == true
    }

    fun isBuiltInAdminCredentials(email: String?, password: String): Boolean {
        return isFixedAdminEmail(email) && password == FIXED_ADMIN_PASSWORD
    }

    private fun authOrNull(): FirebaseAuth? {
        return try {
            FirebaseAuth.getInstance()
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Returns the signed-in Firebase user ONLY if their email has been verified
     * (Google Sign-In accounts and the fixed built-in System Admin account are treated as verified).
     */
    fun currentVerifiedUser(): FirebaseUser? {
        val user = authOrNull()?.currentUser ?: return null
        return if (user.isEmailVerified || isFixedAdminEmail(user.email)) user else null
    }

    fun isVerifiedSignedIn(): Boolean = currentVerifiedUser() != null

    fun isPasswordProviderLinked(): Boolean {
        val user = currentVerifiedUser() ?: return false
        return user.providerData.any { it.providerId == EmailAuthProvider.PROVIDER_ID }
    }

    fun isGoogleProviderLinked(): Boolean {
        val user = currentVerifiedUser() ?: return false
        return user.providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }
    }

    fun getConnectedProvidersSummary(): String {
        val user = currentVerifiedUser() ?: return "Guest Chef (Local Only)"
        val hasGoogle = user.providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }
        val hasPassword = user.providerData.any { it.providerId == EmailAuthProvider.PROVIDER_ID }
        return when {
            hasGoogle && hasPassword -> "Google + Email & Password"
            hasGoogle -> "Google Account"
            hasPassword -> "Email & Password"
            else -> "Verified Firebase Account"
        }
    }

    /**
     * Dynamically resolves `default_web_client_id` generated from `app/google-services.json`.
     * Returns null if Google Sign-In OAuth client is not yet enabled/downloaded in `google-services.json`.
     */
    fun resolveWebClientId(context: Context): String? {
        val resId = context.resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName
        )
        if (resId == 0) return null
        return try {
            context.getString(resId).trim().takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Creates a new Firebase Auth account, sets displayName, persists chosen public role (`USER`/`CHEF`)
     * to be applied upon first verified login, and sends a verification email.
     */
    suspend fun registerWithEmail(
        name: String,
        email: String,
        password: String,
        context: Context? = null,
        selectedRole: String = UserPreferencesManager.ROLE_USER
    ): RegisterResult {
        val cleanName = name.trim()
        val cleanEmail = email.trim()
        if (isFixedAdminEmail(cleanEmail)) {
            return RegisterResult.Failure("This email is reserved for System Admin. Please use Log In.")
        }
        val auth = authOrNull()
            ?: return RegisterResult.Failure("Firebase is not initialized on this device.")

        return try {
            val result = auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user
                ?: return RegisterResult.Failure("Account created, but user session was unavailable.")

            try {
                val profileUpdates = UserProfileChangeRequest.Builder()
                    .setDisplayName(cleanName)
                    .build()
                user.updateProfile(profileUpdates).await()
            } catch (_: Throwable) {
                // Non-fatal
            }

            if (context != null) {
                UserPreferencesManager.savePendingRoleForEmail(
                    context = context.applicationContext,
                    email = cleanEmail,
                    role = selectedRole
                )
            }

            user.sendEmailVerification().await()
            RegisterResult.VerificationEmailSent(cleanName, cleanEmail)
        } catch (t: Throwable) {
            RegisterResult.Failure(mapThrowable(t))
        }
    }

    /**
     * Signs in with email & password, checks `isEmailVerified`, refreshes ID token,
     * and pulls strictly this user's data from Cloud Firestore.
     *
     * Also supports direct login with the fixed System Admin credentials
     * (`admin@cookingrecipe.app` / `Admin@1234`).
     */
    suspend fun signInWithEmail(
        context: Context,
        email: String,
        password: String
    ): SignInResult {
        val cleanEmail = email.trim()

        if (isFixedAdminEmail(cleanEmail)) {
            if (password != FIXED_ADMIN_PASSWORD) {
                return SignInResult.Failure("Incorrect Admin password. Please check your credentials.")
            }
            return signInAsFixedAdmin(context)
        }

        val auth = authOrNull()
            ?: return SignInResult.Failure("Firebase is not initialized on this device.")

        return try {
            val result = auth.signInWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user
                ?: return SignInResult.Failure("Sign-in succeeded, but user data was unavailable.")

            user.reload().await()

            if (!user.isEmailVerified) {
                return SignInResult.EmailNotVerified(user.email ?: cleanEmail)
            }

            UserPreferencesManager.setBuiltInAdminSession(context, false)
            finalizeVerifiedSignIn(context, user, fallbackEmail = cleanEmail)
        } catch (t: Throwable) {
            SignInResult.Failure(mapThrowable(t))
        }
    }

    /**
     * Authenticates the fixed System Admin account (`admin@cookingrecipe.app` / `Admin@1234`).
     * Automatically signs into (or provisions) the Firebase Auth account when online so live
     * Firestore Admin queries work immediately once `firestore.rules` is published, while also
     * working offline via a local built-in Admin session.
     */
    private suspend fun signInAsFixedAdmin(context: Context): SignInResult {
        val appContext = context.applicationContext
        val auth = authOrNull()
        var firebaseUser: FirebaseUser? = null

        if (auth != null) {
            firebaseUser = try {
                auth.signInWithEmailAndPassword(FIXED_ADMIN_EMAIL, FIXED_ADMIN_PASSWORD).await().user
            } catch (signInErr: Throwable) {
                Log.w("FirebaseAuthHelper", "Fixed admin signIn failed, attempting auto-provision: ${signInErr.message}")
                try {
                    val created = auth.createUserWithEmailAndPassword(
                        FIXED_ADMIN_EMAIL,
                        FIXED_ADMIN_PASSWORD
                    ).await().user
                    if (created != null) {
                        try {
                            val updates = UserProfileChangeRequest.Builder()
                                .setDisplayName(FIXED_ADMIN_DISPLAY_NAME)
                                .build()
                            created.updateProfile(updates).await()
                        } catch (_: Throwable) {
                            // Non-fatal
                        }
                    }
                    created
                } catch (createErr: Throwable) {
                    Log.w("FirebaseAuthHelper", "Fixed admin auto-provision failed: ${createErr.message}")
                    null
                }
            }
            try {
                firebaseUser?.getIdToken(true)?.await()
            } catch (_: Throwable) {
                // Non-fatal
            }
        }

        UserPreferencesManager.setBuiltInAdminSession(appContext, true)
        UserPreferencesManager.saveUserRoleLocalOnly(appContext, UserPreferencesManager.ROLE_ADMIN)
        RecipeRepository.saveUserSessionLocalOnly(appContext, FIXED_ADMIN_DISPLAY_NAME, FIXED_ADMIN_EMAIL)
        UserPreferencesManager.saveUserSessionLocalOnly(appContext, FIXED_ADMIN_DISPLAY_NAME, isLoggedIn = true)

        if (firebaseUser != null) {
            UserPreferencesManager.saveRememberedRoleForAccount(
                context = appContext,
                uid = firebaseUser.uid,
                email = FIXED_ADMIN_EMAIL,
                role = UserPreferencesManager.ROLE_ADMIN
            )
            val res = finalizeVerifiedSignIn(
                context = appContext,
                user = firebaseUser,
                fallbackEmail = FIXED_ADMIN_EMAIL,
                preferredRole = UserPreferencesManager.ROLE_ADMIN
            )
            UserPreferencesManager.saveUserRoleLocalOnly(appContext, UserPreferencesManager.ROLE_ADMIN)
            return res.copy(
                displayName = FIXED_ADMIN_DISPLAY_NAME,
                role = UserPreferencesManager.ROLE_ADMIN,
                needsRoleSelection = false,
                syncResult = res.syncResult.copy(
                    role = UserPreferencesManager.ROLE_ADMIN,
                    needsRoleSelection = false
                )
            )
        }

        return SignInResult.Success(
            uid = "built_in_admin",
            displayName = FIXED_ADMIN_DISPLAY_NAME,
            email = FIXED_ADMIN_EMAIL,
            syncResult = CloudSyncResult(
                success = true,
                message = "Signed in as System Admin.",
                role = UserPreferencesManager.ROLE_ADMIN,
                needsRoleSelection = false
            ),
            role = UserPreferencesManager.ROLE_ADMIN,
            needsRoleSelection = false
        )
    }

    /**
     * Signs in or registers with a real Google Account via Android Credential Manager +
     * `GoogleAuthProvider`, then syncs strictly this user's Cloud Firestore data.
     */
    suspend fun signInWithGoogle(
        activityContext: Context,
        selectedRole: String? = null
    ): SignInResult {
        val auth = authOrNull()
            ?: return SignInResult.Failure("Firebase is not initialized on this device.")

        val webClientId = resolveWebClientId(activityContext)
            ?: return SignInResult.GoogleSetupRequired(
                "Google Sign-In needs 2 quick clicks in Firebase Console:\n\n" +
                    "1. Open Firebase Console (your Firebase project) → Project Settings → Your Android App → Add your SHA-1 fingerprint.\n" +
                    "2. Go to Authentication → Sign-in method → enable Google → Save.\n" +
                    "3. Download the updated google-services.json into app/google-services.json and rebuild the app."
            )

        return try {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(false)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val credentialManager = CredentialManager.create(activityContext)
            val response = credentialManager.getCredential(
                request = request,
                context = activityContext
            )

            val credential = response.credential
            if (credential !is CustomCredential ||
                credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                return SignInResult.Failure("Unsupported Google credential returned by device.")
            }

            val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
            val authResult = auth.signInWithCredential(firebaseCred).await()
            val user = authResult.user
                ?: return SignInResult.Failure("Google sign-in succeeded, but user session was unavailable.")

            // Preserve Google photoUrl locally if user hasn't uploaded a custom photo yet
            val googlePhoto = user.photoUrl?.toString().orEmpty()
            if (googlePhoto.isNotBlank()) {
                val existing = UserPreferencesManager.getProfileDetails(activityContext)
                if (existing.photoUrl.isBlank() && existing.photoBase64.isBlank()) {
                    UserPreferencesManager.applyCloudPreferences(
                        context = activityContext,
                        chefName = AuthInputValidator.deriveDisplayName(user.displayName, user.email),
                        dietaryMode = UserPreferencesManager.getDietaryMode(activityContext),
                        voiceEnabled = UserPreferencesManager.isVoiceReadAloudEnabled(activityContext),
                        defaultReminder = UserPreferencesManager.getDefaultReminder(activityContext),
                        lastCategory = UserPreferencesManager.getLastCategory(activityContext),
                        profileDetails = existing.copy(photoUrl = googlePhoto)
                    )
                }
            }

            finalizeVerifiedSignIn(
                context = activityContext,
                user = user,
                fallbackEmail = user.email.orEmpty(),
                preferredRole = selectedRole,
                isGoogleSignIn = true
            )
        } catch (_: GetCredentialCancellationException) {
            SignInResult.Cancelled
        } catch (_: NoCredentialException) {
            SignInResult.Failure(
                "No Google account available on this device, or SHA-1 fingerprint is not added yet in Firebase Console."
            )
        } catch (t: Throwable) {
            SignInResult.Failure(mapThrowable(t))
        }
    }

    private suspend fun finalizeVerifiedSignIn(
        context: Context,
        user: FirebaseUser,
        fallbackEmail: String,
        preferredRole: String? = null,
        isGoogleSignIn: Boolean = false
    ): SignInResult.Success {
        try {
            user.getIdToken(true).await()
        } catch (_: Throwable) {
            // Proceed with cached token if offline
        }

        // Before replacing local Room data with cloud data, capture any non-default Guest Mode recipes
        val wasLoggedInBefore = RecipeRepository.isLoggedIn(context)
        val guestRecipes = if (!wasLoggedInBefore) {
            RecipeRepository.getNonDefaultLocalRecipes(context)
        } else {
            emptyList()
        }

        val resolvedName = AuthInputValidator.deriveDisplayName(user.displayName, user.email ?: fallbackEmail)
        val resolvedEmail = user.email ?: fallbackEmail

        RecipeRepository.saveUserSessionLocalOnly(context, resolvedName, resolvedEmail)
        UserPreferencesManager.saveUserSessionLocalOnly(context, resolvedName, isLoggedIn = true)

        val syncResult = FirebaseCloudSyncManager.syncOnSignIn(
            context = context,
            preferredRole = preferredRole,
            isGoogleSignIn = isGoogleSignIn
        )
        // If Firebase SQL is enabled, also run the 4-step offline-first sync (PUSH->PULL->MERGE->RE-ARM)
        val finalSyncResult = if (!syncResult.needsRoleSelection && FirebaseSqlSyncManager.isConfigured()) {
            OfflineFirstSyncCoordinator.syncAllNow(context).let { sqlRes ->
                if (sqlRes.success) sqlRes.copy(role = syncResult.role) else syncResult
            }
        } else {
            syncResult
        }

        val finalName = UserPreferencesManager.getChefName(context)
            .takeIf { it.isNotBlank() && it != UserPreferencesManager.DEFAULT_CHEF_NAME }
            ?: resolvedName

        // Only prompt to merge guest recipes if this is an existing account whose cloud pull
        // replaced local guest menus (new accounts already pushed local recipes during initial seed).
        val mergeCandidates = if (!finalSyncResult.isNewAccount) guestRecipes else emptyList()

        return SignInResult.Success(
            uid = user.uid,
            displayName = finalName,
            email = resolvedEmail,
            syncResult = finalSyncResult,
            role = finalSyncResult.role,
            needsRoleSelection = finalSyncResult.needsRoleSelection,
            pendingGuestRecipes = mergeCandidates
        )
    }

    suspend fun resendVerificationEmail(): Result<Unit> {
        val user = authOrNull()?.currentUser
            ?: return Result.failure(IllegalStateException("Please log in with your email and password first to resend verification."))
        return try {
            user.sendEmailVerification().await()
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(Exception(mapThrowable(t), t))
        }
    }

    suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        val cleanEmail = email.trim()
        AuthInputValidator.validateEmail(cleanEmail)?.let { err ->
            return Result.failure(IllegalArgumentException(err))
        }
        val auth = authOrNull()
            ?: return Result.failure(IllegalStateException("Firebase is not initialized."))
        return try {
            auth.sendPasswordResetEmail(cleanEmail).await()
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(Exception(mapThrowable(t), t))
        }
    }

    /**
     * Re-authenticates an Email/Password user and updates their Firebase password.
     */
    suspend fun updatePasswordWithReauth(
        currentPassword: String,
        newPassword: String
    ): Result<Unit> {
        val user = currentVerifiedUser()
            ?: return Result.failure(IllegalStateException("Please sign in with a verified account first."))
        val email = user.email?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("No email address associated with this account."))
        AuthInputValidator.validatePassword(newPassword)?.let {
            return Result.failure(IllegalArgumentException(it))
        }
        return try {
            val cred = EmailAuthProvider.getCredential(email, currentPassword)
            user.reauthenticate(cred).await()
            user.updatePassword(newPassword).await()
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(Exception(mapThrowable(t), t))
        }
    }

    /**
     * Re-authenticates an Email/Password user and triggers Firebase's `verifyBeforeUpdateEmail`
     * flow so the new email is verified before replacing the old login email.
     */
    suspend fun requestEmailChangeWithReauth(
        currentPassword: String,
        newEmail: String
    ): Result<Unit> {
        val user = currentVerifiedUser()
            ?: return Result.failure(IllegalStateException("Please sign in with a verified account first."))
        val oldEmail = user.email?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("No email address associated with this account."))
        val cleanNew = newEmail.trim()
        AuthInputValidator.validateEmail(cleanNew)?.let {
            return Result.failure(IllegalArgumentException(it))
        }
        if (cleanNew.equals(oldEmail, ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("New email must be different from your current email."))
        }
        return try {
            val cred = EmailAuthProvider.getCredential(oldEmail, currentPassword)
            user.reauthenticate(cred).await()
            user.verifyBeforeUpdateEmail(cleanNew).await()
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(Exception(mapThrowable(t), t))
        }
    }

    /**
     * Deletes the signed-in user's Cloud Firestore data and Firebase Authentication account,
     * then resets local device storage cleanly to Guest Chef.
     */
    suspend fun deleteAccountWithOptionalPassword(
        context: Context,
        currentPassword: String?
    ): Result<Unit> {
        val user = currentVerifiedUser()
            ?: return Result.failure(IllegalStateException("No signed-in account found."))
        return try {
            if (isPasswordProviderLinked() && !currentPassword.isNullOrEmpty() && !user.email.isNullOrBlank()) {
                val cred = EmailAuthProvider.getCredential(user.email!!, currentPassword)
                user.reauthenticate(cred).await()
            }
            val uid = user.uid
            FirebaseCloudSyncManager.deleteAllUserCloudData(uid)
            user.delete().await()
            FirebaseCloudSyncManager.clearLocalUserDataOnLogout(context)
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(Exception(mapThrowable(t), t))
        }
    }

    fun clearUnverifiedSession() {
        val auth = authOrNull() ?: return
        val user = auth.currentUser
        if (user != null && !user.isEmailVerified) {
            auth.signOut()
        }
    }

    suspend fun updateDisplayNameIfSignedIn(newName: String) {
        val user = currentVerifiedUser() ?: return
        try {
            val updates = UserProfileChangeRequest.Builder()
                .setDisplayName(newName.trim().take(80))
                .build()
            user.updateProfile(updates).await()
        } catch (_: Throwable) {
            // Non-fatal
        }
    }

    fun signOutAndResetLocal(context: Context) {
        try {
            authOrNull()?.signOut()
        } catch (_: Throwable) {
            // Ignore
        }
        FirebaseCloudSyncManager.clearLocalUserDataOnLogout(context)
    }

    private fun mapThrowable(t: Throwable): String {
        val code = when (t) {
            is FirebaseAuthWeakPasswordException -> t.errorCode
            is FirebaseAuthInvalidCredentialsException -> t.errorCode
            is FirebaseAuthInvalidUserException -> t.errorCode
            is FirebaseAuthUserCollisionException -> t.errorCode
            is FirebaseAuthRecentLoginRequiredException -> t.errorCode
            is FirebaseNetworkException -> "NETWORK"
            is FirebaseTooManyRequestsException -> "TOO_MANY_REQUESTS"
            else -> null
        }
        return AuthInputValidator.friendlyErrorMessageFromDetails(
            exceptionSimpleName = t.javaClass.simpleName,
            errorCode = code,
            rawMessage = t.message
        )
    }
}
