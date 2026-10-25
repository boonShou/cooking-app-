package com.example.cookingrecipeui

import android.os.Bundle
import android.view.View
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton

class RecipeDetailActivity : AppCompatActivity() {

    private var isFavorite = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_recipe_detail)

        val mainView = findViewById<View>(R.id.mainDetail)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val imgRecipe = findViewById<ImageView>(R.id.imgRecipe)
        val tvCategory = findViewById<TextView>(R.id.tvCategory)
        val tvRecipeTitle = findViewById<TextView>(R.id.tvRecipeTitle)
        val tvStatTime = findViewById<TextView>(R.id.tvStatTime)
        val tvStatRating = findViewById<TextView>(R.id.tvStatRating)
        val tvDescription = findViewById<TextView>(R.id.tvDescription)

        val cb1 = findViewById<CheckBox>(R.id.cbIngredient1)
        val cb2 = findViewById<CheckBox>(R.id.cbIngredient2)
        val cb3 = findViewById<CheckBox>(R.id.cbIngredient3)
        val cb4 = findViewById<CheckBox>(R.id.cbIngredient4)

        val btnWatchVideo = findViewById<MaterialButton>(R.id.btnWatchVideo)
        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        val btnFavorite = findViewById<ImageButton>(R.id.btnFavorite)
        val btnShare = findViewById<ImageButton>(R.id.btnShare)
        val btnMessageChef = findViewById<ImageButton>(R.id.btnMessageChef)
        val btnCallChef = findViewById<ImageButton>(R.id.btnCallChef)

        // Read intent extras if available
        val title = intent.getStringExtra("EXTRA_TITLE")
        val category = intent.getStringExtra("EXTRA_CATEGORY")
        val imageRes = intent.getIntExtra("EXTRA_IMAGE_RES", R.drawable.img_food_placeholder)
        val time = intent.getStringExtra("EXTRA_TIME")
        val rating = intent.getStringExtra("EXTRA_RATING")
        val description = intent.getStringExtra("EXTRA_DESCRIPTION")
        val ingredients = intent.getStringArrayExtra("EXTRA_INGREDIENTS")

        if (title != null) {
            tvRecipeTitle.text = title
            tvCategory.text = category ?: "Western"
            imgRecipe.setImageResource(imageRes)
            tvStatTime.text = time ?: "25–30 min"
            tvStatRating.text = "⭐ ${rating ?: "4.8"}"
            tvDescription.text = description ?: ""

            if (ingredients != null && ingredients.size >= 4) {
                cb1.text = ingredients[0]
                cb2.text = ingredients[1]
                cb3.text = ingredients[2]
                cb4.text = ingredients[3]
            }
        }

        btnWatchVideo.setOnClickListener {
            Toast.makeText(this, "Playing step-by-step video tutorial ▶️", Toast.LENGTH_SHORT).show()
        }

        btnBack.setOnClickListener {
            finish()
        }

        btnFavorite.setOnClickListener {
            isFavorite = !isFavorite
            if (isFavorite) {
                Toast.makeText(this, "Added recipe to Favorites ❤️", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Removed recipe from Favorites", Toast.LENGTH_SHORT).show()
            }
        }

        btnShare.setOnClickListener {
            Toast.makeText(this, "Sharing recipe link with friends!", Toast.LENGTH_SHORT).show()
        }

        btnMessageChef.setOnClickListener {
            Toast.makeText(this, "Opening chat with Chef Dianne Russell 💬", Toast.LENGTH_SHORT).show()
        }

        btnCallChef.setOnClickListener {
            Toast.makeText(this, "Calling Chef Dianne Russell 📞", Toast.LENGTH_SHORT).show()
        }

        val checkBoxes = listOf(cb1, cb2, cb3, cb4)
        for (cb in checkBoxes) {
            cb.setOnCheckedChangeListener { _, isChecked ->
                val count = checkBoxes.count { it.isChecked }
                if (isChecked) {
                    Toast.makeText(this, "Gathered ($count/4) ingredients", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}