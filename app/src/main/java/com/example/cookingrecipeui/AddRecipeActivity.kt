package com.example.cookingrecipeui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton

class AddRecipeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_add_recipe)

        val mainView = findViewById<View>(R.id.mainAddRecipe)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val btnBack = findViewById<ImageButton>(R.id.btnBackAdd)
        val etTitle = findViewById<EditText>(R.id.etMenuTitle)
        val etCategory = findViewById<EditText>(R.id.etMenuCategory)
        val etTime = findViewById<EditText>(R.id.etMenuTime)
        val etCalories = findViewById<EditText>(R.id.etMenuCalories)
        val etDescription = findViewById<EditText>(R.id.etMenuDescription)
        val etIngredients = findViewById<EditText>(R.id.etMenuIngredients)
        val etSteps = findViewById<EditText>(R.id.etMenuSteps)
        val btnSave = findViewById<MaterialButton>(R.id.btnSaveMenuSubmit)

        btnBack.setOnClickListener {
            finish()
        }

        btnSave.setOnClickListener {
            val title = etTitle.text.toString().trim()
            val category = etCategory.text.toString().trim().ifEmpty { "CUSTOM RECIPE" }
            val time = etTime.text.toString().trim().ifEmpty { "15 Mins" }
            val calories = etCalories.text.toString().trim().ifEmpty { "300 kcal" }
            val description = etDescription.text.toString().trim().ifEmpty { "Delicious custom homemade recipe!" }
            val ingText = etIngredients.text.toString().trim()
            val stepText = etSteps.text.toString().trim()

            if (title.isEmpty()) {
                Toast.makeText(this, "Please enter a Recipe / Menu Title", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val ingredientsList = if (ingText.isNotEmpty()) {
                ingText.split(",").map { it.trim() }.toTypedArray()
            } else {
                arrayOf("Ingredient 1", "Ingredient 2", "Ingredient 3", "Ingredient 4")
            }

            val stepsList = if (stepText.isNotEmpty()) {
                stepText.split(",").mapIndexed { index, step -> "${index + 1}. ${step.trim()}" }.toTypedArray()
            } else {
                arrayOf("1. Prepare ingredients", "2. Cook with love", "3. Serve hot", "4. Enjoy your meal!")
            }

            Toast.makeText(this, "Menu '$title' saved successfully! ✨", Toast.LENGTH_LONG).show()

            // Open Detail Page for the newly saved menu
            val intent = Intent(this, RecipeDetailActivity::class.java).apply {
                putExtra("EXTRA_TITLE", title)
                putExtra("EXTRA_CATEGORY", category)
                putExtra("EXTRA_IMAGE_RES", R.drawable.img_food_placeholder)
                putExtra("EXTRA_TIME", time)
                putExtra("EXTRA_CALORIES", calories)
                putExtra("EXTRA_RATING", "5.0")
                putExtra("EXTRA_DESCRIPTION", description)
                putExtra("EXTRA_INGREDIENTS", ingredientsList)
                putExtra("EXTRA_INSTRUCTIONS", stepsList)
            }
            startActivity(intent)
            finish()
        }
    }
}