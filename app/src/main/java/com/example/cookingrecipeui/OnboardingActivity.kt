package com.example.cookingrecipeui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.drawable.MovieDrawable
import coil.load
import coil.request.repeatCount
import com.google.android.material.button.MaterialButton

class OnboardingActivity : AppCompatActivity() {

    private var gifImageLoader: ImageLoader? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        UserPreferencesManager.applySavedThemeAndLanguage(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_onboarding)

        // Keep the animated GIF full-bleed behind system bars while padding foreground content safely
        val topControls = findViewById<View>(R.id.topOnboardingControls)
        val topBaseLeft = topControls.paddingLeft
        val topBaseTop = topControls.paddingTop
        val topBaseRight = topControls.paddingRight
        val topBaseBottom = topControls.paddingBottom

        val bottomContainer = findViewById<View>(R.id.bottomOnboardingContainer)
        val baseLeft = bottomContainer.paddingLeft
        val baseTop = bottomContainer.paddingTop
        val baseRight = bottomContainer.paddingRight
        val baseBottom = bottomContainer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.mainOnboarding)) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topControls.setPadding(
                topBaseLeft + systemBars.left,
                topBaseTop + systemBars.top,
                topBaseRight + systemBars.right,
                topBaseBottom
            )
            bottomContainer.setPadding(
                baseLeft + systemBars.left,
                baseTop,
                baseRight + systemBars.right,
                baseBottom + systemBars.bottom
            )
            insets
        }

        // Top-right quick Theme & Language controls
        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnOnboardingLanguage))
        AppLanguageUiHelper.bindThemeButton(this, findViewById(R.id.btnOnboardingTheme))

        // Load & infinitely loop the full-bleed sizzling cooking pan GIF via Coil (API 24+)
        val ivOnboardingBg = findViewById<ImageView>(R.id.ivOnboardingBg)
        val imageLoader = ImageLoader.Builder(this)
            .components {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .build()
        gifImageLoader = imageLoader

        ivOnboardingBg.load(R.drawable.bg_onboarding_pan, imageLoader) {
            repeatCount(MovieDrawable.REPEAT_INFINITE)
            crossfade(false)
        }

        val btnLetsCooking = findViewById<MaterialButton>(R.id.btnLetsCooking)
        btnLetsCooking.setOnClickListener {
            if (FirebaseAuthHelper.isVerifiedSignedIn() || UserPreferencesManager.isBuiltInAdminSession(this)) {
                ChefBottomNavHelper.routeByRole(this, clearBackStack = true)
                finish()
            } else {
                // Auth-first entry: open Login / Register screen before entering the app
                val intent = Intent(this, LoginActivity::class.java).apply {
                    putExtra(LoginActivity.EXTRA_FROM_ONBOARDING, true)
                }
                startActivity(intent)
            }
        }
    }

    override fun onDestroy() {
        gifImageLoader?.shutdown()
        gifImageLoader = null
        super.onDestroy()
    }
}
