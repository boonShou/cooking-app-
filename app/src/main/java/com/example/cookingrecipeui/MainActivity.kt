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
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        val mainView = findViewById<View>(R.id.main)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val cardSalmon = findViewById<CardView>(R.id.cardSalmonRecipe)
        val cardPasta = findViewById<CardView>(R.id.cardPastaRecipe)
        val btnLetsCookSalmon = findViewById<MaterialButton>(R.id.btnLetsCookSalmon)
        val btnLetsCookPasta = findViewById<MaterialButton>(R.id.btnLetsCookPasta)

        val btnSparkle = findViewById<ImageButton>(R.id.btnSparkle)
        val btnNotification = findViewById<ImageButton>(R.id.btnNotification)
        val btnSearchOrange = findViewById<ImageButton>(R.id.btnSearchOrange)

        val catWestern = findViewById<LinearLayout>(R.id.catWestern)
        val catDessert = findViewById<LinearLayout>(R.id.catDessert)
        val catPizza = findViewById<LinearLayout>(R.id.catPizza)
        val catBurger = findViewById<LinearLayout>(R.id.catBurger)
        val catCoffee = findViewById<LinearLayout>(R.id.catCoffee)

        val navSaved = findViewById<LinearLayout>(R.id.navSaved)
        val navProfile = findViewById<LinearLayout>(R.id.navProfile)

        // Helper to launch Recipe Detail Page (Page 3)
        fun openSalmonDetail() {
            val intent = Intent(this, RecipeDetailActivity::class.java).apply {
                putExtra("EXTRA_TITLE", "Pan-Seared Salmon with Garlic Butter Vegetables & Rice")
                putExtra("EXTRA_CATEGORY", "Western")
                putExtra("EXTRA_IMAGE_RES", R.drawable.img_food_placeholder)
                putExtra("EXTRA_TIME", "25–30 min")
                putExtra("EXTRA_RATING", "4.8")
                putExtra("EXTRA_DESCRIPTION", "A perfectly pan-seared salmon fillet served over a bed of fluffy rice, paired with fresh broccoli, asparagus, and cherry tomatoes in a rich garlic butter glaze.")
                putExtra("EXTRA_INGREDIENTS", arrayOf(
                    "Salmon fillet (200g)",
                    "Cooked white rice (or risotto-style rice)",
                    "Broccoli florets & fresh asparagus",
                    "Cherry tomatoes & garlic butter glaze"
                ))
            }
            startActivity(intent)
        }

        fun openPastaDetail() {
            val intent = Intent(this, RecipeDetailActivity::class.java).apply {
                putExtra("EXTRA_TITLE", "Creamy Tomato Basil Pasta")
                putExtra("EXTRA_CATEGORY", "Italian")
                putExtra("EXTRA_IMAGE_RES", R.drawable.img_pasta)
                putExtra("EXTRA_TIME", "20 min")
                putExtra("EXTRA_RATING", "4.6")
                putExtra("EXTRA_DESCRIPTION", "Rich and creamy al dente pasta tossed in a savory roasted garlic tomato sauce, fresh basil leaves, and grated Parmesan cheese.")
                putExtra("EXTRA_INGREDIENTS", arrayOf(
                    "250g Penne or Fettuccine Pasta",
                    "2 Cups Roasted Tomato & Garlic Sauce",
                    "1/2 Cup Heavy Cream or Coconut Cream",
                    "Fresh Basil Leaves & Grated Parmesan"
                ))
            }
            startActivity(intent)
        }

        cardSalmon.setOnClickListener { openSalmonDetail() }
        btnLetsCookSalmon.setOnClickListener { openSalmonDetail() }

        cardPasta.setOnClickListener { openPastaDetail() }
        btnLetsCookPasta.setOnClickListener { openPastaDetail() }

        catWestern.setOnClickListener {
            Toast.makeText(this, "Category: Western selected", Toast.LENGTH_SHORT).show()
        }

        catDessert.setOnClickListener {
            Toast.makeText(this, "Category: Dessert selected", Toast.LENGTH_SHORT).show()
        }

        catPizza.setOnClickListener {
            Toast.makeText(this, "Category: Pizza selected", Toast.LENGTH_SHORT).show()
        }

        catBurger.setOnClickListener {
            Toast.makeText(this, "Category: Burger selected", Toast.LENGTH_SHORT).show()
        }

        catCoffee.setOnClickListener {
            Toast.makeText(this, "Category: Coffee selected", Toast.LENGTH_SHORT).show()
        }

        btnSparkle.setOnClickListener {
            Toast.makeText(this, "AI Recipe Assistant activated ✨", Toast.LENGTH_SHORT).show()
        }

        btnNotification.setOnClickListener {
            Toast.makeText(this, "No new notifications", Toast.LENGTH_SHORT).show()
        }

        btnSearchOrange.setOnClickListener {
            Toast.makeText(this, "Searching for delicious recipes...", Toast.LENGTH_SHORT).show()
        }

        navSaved.setOnClickListener {
            val intent = Intent(this, SavedActivity::class.java)
            startActivity(intent)
        }

        navProfile.setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            startActivity(intent)
        }
    }
}