package com.example.cookingrecipeui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import coil.load
import java.io.ByteArrayOutputStream
import java.util.Calendar

/**
 * Pure Kotlin validation and age calculation helpers for Account & Profile Settings.
 * Designed with zero Android dependencies so all cases are tested via JVM JUnit tests.
 */
object ProfileDataValidator {

    private val DOB_REGEX = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")
    private val PHONE_ALLOWED_REGEX = Regex("^[+0-9()\\-\\s]+$")

    /**
     * Parses an ISO date string (`YYYY-MM-DD`) and computes current age in years.
     * Returns `null` if blank, malformed, out of bounds, or in the future.
     */
    fun calculateAgeFromDob(
        dobIso: String,
        todayYear: Int = Calendar.getInstance().get(Calendar.YEAR),
        todayMonth: Int = Calendar.getInstance().get(Calendar.MONTH) + 1,
        todayDay: Int = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
    ): Int? {
        val clean = dobIso.trim()
        if (clean.isEmpty()) return null
        val match = DOB_REGEX.matchEntire(clean) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null

        if (year < 1900 || year > todayYear) return null
        if (month !in 1..12 || day !in 1..31) return null

        var age = todayYear - year
        if (todayMonth < month || (todayMonth == month && todayDay < day)) {
            age -= 1
        }
        return if (age in 0..150) age else null
    }

    fun formatDobIso(year: Int, month1Based: Int, dayOfMonth: Int): String {
        return "%04d-%02d-%02d".format(year, month1Based, dayOfMonth)
    }

    fun validatePhoneNumber(phone: String): String? {
        val clean = phone.trim()
        if (clean.isEmpty()) return null // Optional field
        if (clean.length > 30) return "Phone number is too long."
        if (!PHONE_ALLOWED_REGEX.matches(clean)) {
            return "Phone number can only contain digits, +, spaces, hyphens, or parentheses."
        }
        val digitsOnly = clean.count { it.isDigit() }
        if (digitsOnly !in 7..15) {
            return "Please enter a valid phone number (7–15 digits)."
        }
        return null
    }

    fun validateRecoveryEmail(recoveryEmail: String, primaryEmail: String): String? {
        val clean = recoveryEmail.trim()
        if (clean.isEmpty()) return null // Optional field
        val formatErr = AuthInputValidator.validateEmail(clean)
        if (formatErr != null) return "Recovery email: $formatErr"
        if (primaryEmail.isNotBlank() && clean.equals(primaryEmail.trim(), ignoreCase = true)) {
            return "Recovery email should be different from your primary login email."
        }
        return null
    }

    fun validateBio(bio: String): String? {
        return if (bio.trim().length > 200) "Bio must be 200 characters or fewer." else null
    }
}

/**
 * Free Firestore Compressed Photo Sync Codec (Spark-plan friendly — zero billing card needed).
 *
 * Resizes and center-crops any gallery/camera image to a crisp 256×256 circular-ready JPEG
 * (~15–28 KB Base64) that fits comfortably inside `users/{uid}.photoBase64` in Cloud Firestore.
 */
object ProfilePhotoCodec {

    const val TARGET_SIZE_PX = 256
    const val MAX_BASE64_LENGTH = 85_000

    fun encodeUriToCompressedBase64(context: Context, uri: Uri): String? {
        return try {
            // Pass 1: Inspect dimensions without loading full multi-megapixel bitmap
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

            var sampleSize = 1
            val minDim = minOf(boundsOpts.outWidth, boundsOpts.outHeight)
            while (minDim / (sampleSize * 2) >= TARGET_SIZE_PX) {
                sampleSize *= 2
            }

            // Pass 2: Decode downsampled bitmap
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val cropped = centerCropSquare(rawBitmap)
            if (cropped !== rawBitmap) rawBitmap.recycle()

            val scaled = Bitmap.createScaledBitmap(cropped, TARGET_SIZE_PX, TARGET_SIZE_PX, true)
            if (scaled !== cropped) cropped.recycle()

            // Pass 3: Compress JPEG until Base64 fits cleanly inside Firestore size budget
            val qualities = intArrayOf(78, 66, 54, 42, 30)
            var result: String? = null
            for (q in qualities) {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, q, out)
                val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                if (b64.length <= MAX_BASE64_LENGTH) {
                    result = b64
                    break
                }
            }
            scaled.recycle()
            result
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeBase64ToBitmap(base64: String?): Bitmap? {
        val clean = base64?.trim().orEmpty()
        if (clean.isEmpty()) return null
        return try {
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Binds either the user's Firestore compressed Base64 photo, Google photoUrl,
     * or the default Sage Chef avatar icon into a circular `ImageView`.
     */
    fun bindProfileAvatar(
        imageView: ImageView,
        photoBase64: String?,
        photoUrl: String?,
        defaultIconPaddingDp: Int = 22
    ) {
        val bitmap = decodeBase64ToBitmap(photoBase64)
        if (bitmap != null) {
            imageView.setPadding(0, 0, 0, 0)
            ImageViewCompat.setImageTintList(imageView, null)
            imageView.scaleType = ImageView.ScaleType.CENTER_CROP
            imageView.setImageBitmap(bitmap)
            return
        }

        val cleanUrl = photoUrl?.trim().orEmpty()
        if (cleanUrl.isNotEmpty()) {
            imageView.setPadding(0, 0, 0, 0)
            ImageViewCompat.setImageTintList(imageView, null)
            imageView.scaleType = ImageView.ScaleType.CENTER_CROP
            imageView.load(cleanUrl) {
                crossfade(true)
                placeholder(R.drawable.ic_profile)
                error(R.drawable.ic_profile)
            }
            return
        }

        val padPx = (defaultIconPaddingDp * imageView.resources.displayMetrics.density).toInt()
        imageView.setPadding(padPx, padPx, padPx, padPx)
        imageView.scaleType = ImageView.ScaleType.FIT_CENTER
        imageView.setImageResource(R.drawable.ic_profile)
        ImageViewCompat.setImageTintList(
            imageView,
            ColorStateList.valueOf(ContextCompat.getColor(imageView.context, R.color.primary_color))
        )
    }

    /**
     * Compresses a local dish image path or content URI into a compact Base64 JPEG
     * (`<= MAX_BASE64_LENGTH`) suitable for storing in Firestore `publicRecipes` / `communityRecipes`.
     */
    fun encodeRecipeImageToBase64(context: Context, imagePathOrUri: String?): String? {
        val raw = imagePathOrUri?.trim().orEmpty()
        if (raw.isEmpty() || raw.startsWith("http://") || raw.startsWith("https://")) return null
        return try {
            val uri = when {
                raw.startsWith("content://") || raw.startsWith("file://") -> Uri.parse(raw)
                else -> Uri.fromFile(java.io.File(raw))
            }
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

            val targetMaxDim = 360
            var sampleSize = 1
            val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            while (maxDim / (sampleSize * 2) >= targetMaxDim) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val ratio = minOf(
                targetMaxDim.toFloat() / rawBitmap.width.coerceAtLeast(1),
                targetMaxDim.toFloat() / rawBitmap.height.coerceAtLeast(1),
                1f
            )
            val scaledW = (rawBitmap.width * ratio).toInt().coerceAtLeast(1)
            val scaledH = (rawBitmap.height * ratio).toInt().coerceAtLeast(1)
            val scaled = if (ratio < 0.99f) {
                Bitmap.createScaledBitmap(rawBitmap, scaledW, scaledH, true).also {
                    if (it !== rawBitmap) rawBitmap.recycle()
                }
            } else {
                rawBitmap
            }

            val qualities = intArrayOf(75, 62, 50, 38, 28)
            var result: String? = null
            for (q in qualities) {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, q, out)
                val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                if (b64.length <= MAX_BASE64_LENGTH) {
                    result = b64
                    break
                }
            }
            scaled.recycle()
            result
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Binds a dish thumbnail/hero from Base64, remote URL, local file path, or fallback drawable.
     */
    fun bindRecipePhoto(
        imageView: ImageView,
        imageUri: String?,
        photoBase64: String?,
        fallbackResId: Int
    ) {
        val decoded = decodeBase64ToBitmap(photoBase64)
        if (decoded != null) {
            imageView.setImageBitmap(decoded)
            return
        }
        val cleanUri = imageUri?.trim().orEmpty()
        if (cleanUri.isNotEmpty()) {
            val model: Any = when {
                cleanUri.startsWith("http://") || cleanUri.startsWith("https://") ||
                    cleanUri.startsWith("content://") || cleanUri.startsWith("file://") -> cleanUri
                else -> java.io.File(cleanUri)
            }
            imageView.load(model) {
                crossfade(true)
                placeholder(fallbackResId)
                error(fallbackResId)
            }
            return
        }
        imageView.setImageResource(fallbackResId)
    }

    private fun centerCropSquare(src: Bitmap): Bitmap {
        val size = minOf(src.width, src.height)
        val x = (src.width - size) / 2
        val y = (src.height - size) / 2
        return Bitmap.createBitmap(src, x, y, size, size)
    }
}
