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
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_onboarding)

        // Keep the animated GIF full-bleed behind system bars while padding foreground content safely
        val bottomContainer = findViewById<View>(R.id.bottomOnboardingContainer)
        val baseLeft = bottomContainer.paddingLeft
        val baseTop = bottomContainer.paddingTop
        val baseRight = bottomContainer.paddingRight
        val baseBottom = bottomContainer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(bottomContainer) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(
                baseLeft + systemBars.left,
                baseTop + systemBars.top,
                baseRight + systemBars.right,
                baseBottom + systemBars.bottom
            )
            insets
        }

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
            val intent = Intent(this, MainActivity::class.java)
            startActivity(intent)
            finish()
        }
    }

    override fun onDestroy() {
        gifImageLoader?.shutdown()
        gifImageLoader = null
        super.onDestroy()
    }
}
