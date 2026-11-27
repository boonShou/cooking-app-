package com.example.cookingrecipeui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton

class LoginActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_login)

        val mainView = findViewById<View>(R.id.mainLogin)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val btnBack = findViewById<ImageButton>(R.id.btnBackLogin)
        val etEmail = findViewById<EditText>(R.id.etLoginEmail)
        val etPassword = findViewById<EditText>(R.id.etLoginPassword)
        val btnSubmit = findViewById<MaterialButton>(R.id.btnLoginSubmit)
        val btnGoogle = findViewById<MaterialButton>(R.id.btnLoginGoogle)
        val btnGuest = findViewById<MaterialButton>(R.id.btnLoginGuest)
        val tvPromptRegister = findViewById<TextView>(R.id.tvPromptRegister)

        btnBack.setOnClickListener {
            finish()
        }

        btnSubmit.setOnClickListener {
            val email = etEmail.text.toString().trim()
            val password = etPassword.text.toString().trim()

            if (email.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Please fill in all login fields", Toast.LENGTH_SHORT).show()
            } else {
                val displayName = email.substringBefore("@")
                    .replaceFirstChar { it.uppercase() }
                    .ifBlank { "Home Chef" }
                RecipeRepository.saveUserSession(this, displayName, email)
                UserPreferencesManager.saveUserSession(this, displayName, isLoggedIn = true)
                Toast.makeText(this, "Welcome back, $displayName! Logged in successfully.", Toast.LENGTH_SHORT).show()
                finish()
            }
        }

        btnGoogle.setOnClickListener {
            showGoogleAccountPicker()
        }

        btnGuest.setOnClickListener {
            RecipeRepository.saveUserSession(this, "Guest Chef", "guest.chef@cookingapp.io")
            UserPreferencesManager.saveUserSession(this, "Guest Chef", isLoggedIn = true)
            Toast.makeText(this, "Welcome, Guest Chef! You can start exploring recipes now.", Toast.LENGTH_SHORT).show()
            finish()
        }

        tvPromptRegister.setOnClickListener {
            val intent = Intent(this, RegisterActivity::class.java)
            startActivity(intent)
            finish()
        }
    }

    private fun showGoogleAccountPicker() {
        val googleAccounts = arrayOf(
            Pair("Alex Chen", "alex.chen.cooks@gmail.com"),
            Pair("Sarah Miller", "sarah.m.recipes@gmail.com"),
            Pair("Enter custom Google Account", "")
        )
        val displayOptions = googleAccounts.map {
            if (it.second.isNotEmpty()) "${it.first} (${it.second})" else it.first
        }.toTypedArray()

        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_google_accounts_title)
            .setIcon(R.drawable.ic_google)
            .setItems(displayOptions) { _, which ->
                if (which < 2) {
                    val (name, email) = googleAccounts[which]
                    RecipeRepository.saveUserSession(this, name, email)
                    UserPreferencesManager.saveUserSession(this, name, isLoggedIn = true)
                    Toast.makeText(this, "Signed in with Google as $name!", Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    promptCustomGoogleAccount()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun promptCustomGoogleAccount() {
        val input = EditText(this).apply {
            hint = "e.g. yourname@gmail.com"
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setPadding(48, 32, 48, 32)
        }

        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Enter Google Email")
            .setIcon(R.drawable.ic_google)
            .setView(input)
            .setPositiveButton("Continue") { _, _ ->
                val enteredEmail = input.text.toString().trim()
                if (enteredEmail.isNotEmpty() && enteredEmail.contains("@")) {
                    val derivedName = enteredEmail.substringBefore("@")
                        .replace(".", " ")
                        .split(" ")
                        .joinToString(" ") { it.replaceFirstChar { char -> char.uppercase() } }
                    RecipeRepository.saveUserSession(this, derivedName, enteredEmail)
                    UserPreferencesManager.saveUserSession(this, derivedName, isLoggedIn = true)
                    Toast.makeText(this, "Signed in with Google as $derivedName!", Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    Toast.makeText(this, "Please enter a valid Google email", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
