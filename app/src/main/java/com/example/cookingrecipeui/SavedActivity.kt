package com.example.cookingrecipeui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class SavedActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_saved)

        val mainView = findViewById<View>(R.id.mainSaved)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val cardSavedSalmon = findViewById<CardView>(R.id.cardSavedSalmon)
        val cardSavedPasta = findViewById<CardView>(R.id.cardSavedPasta)
        val btnRemoveSalmon = findViewById<ImageButton>(R.id.btnRemoveSalmon)
        val btnRemovePasta = findViewById<ImageButton>(R.id.btnRemovePasta)

        val navHome = findViewById<LinearLayout>(R.id.navHome)
        val navProfile = findViewById<LinearLayout>(R.id.navProfile)

        cardSavedSalmon.setOnClickListener {
            val intent = Intent(this, RecipeDetailActivity::class.java)
            startActivity(intent)
        }

        cardSavedPasta.setOnClickListener {
            Toast.makeText(this, "Opening Creamy Tomato Pasta...", Toast.LENGTH_SHORT).show()
        }

        btnRemoveSalmon.setOnClickListener {
            cardSavedSalmon.visibility = View.GONE
            Toast.makeText(this, "Removed Salmon Recipe from Saved", Toast.LENGTH_SHORT).show()
        }

        btnRemovePasta.setOnClickListener {
            cardSavedPasta.visibility = View.GONE
            Toast.makeText(this, "Removed Pasta Recipe from Saved", Toast.LENGTH_SHORT).show()
        }

        navHome.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }

        navProfile.setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            startActivity(intent)
        }
    }
}