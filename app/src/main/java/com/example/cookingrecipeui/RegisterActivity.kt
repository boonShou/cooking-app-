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

class RegisterActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_register)

        val mainView = findViewById<View>(R.id.mainRegister)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val btnBack = findViewById<ImageButton>(R.id.btnBackRegister)
        val etName = findViewById<EditText>(R.id.etRegisterName)
        val etEmail = findViewById<EditText>(R.id.etRegisterEmail)
        val etPassword = findViewById<EditText>(R.id.etRegisterPassword)
        val etConfirmPassword = findViewById<EditText>(R.id.etRegisterConfirmPassword)
        val btnSubmit = findViewById<MaterialButton>(R.id.btnRegisterSubmit)
        val btnGoogle = findViewById<MaterialButton>(R.id.btnRegisterGoogle)
        val btnGuest = findViewById<MaterialButton>(R.id.btnRegisterGuest)
        val tvPromptLogin = findViewById<TextView>(R.id.tvPromptLogin)

        btnBack.setOnClickListener {
            finish()
        }

        btnSubmit.setOnClickListener {
            val name = etName.text.toString().trim()
            val email = etEmail.text.toString().trim()
            val password = etPassword.text.toString().trim()
            val confirm = etConfirmPassword.text.toString().trim()

            if (name.isEmpty() || email.isEmpty() || password.isEmpty() || confirm.isEmpty()) {
                Toast.makeText(this, "Please fill in all registration fields", Toast.LENGTH_SHORT).show()
            } else if (password != confirm) {
                Toast.makeText(this, "Passwords do not match", Toast.LENGTH_SHORT).show()
            } else {
                RecipeRepository.saveUserSession(this, name, email)
                UserPreferencesManager.saveUserSession(this, name, isLoggedIn = true)
                Toast.makeText(this, "Account registered successfully for $name!", Toast.LENGTH_LONG).show()
                finish()
            }
        }

        btnGoogle.setOnClickListener {
            showGoogleAccountPicker(isRegister = true)
        }

        btnGuest.setOnClickListener {
            RecipeRepository.saveUserSession(this, "Guest Chef", "guest.chef@cookingapp.io")
            UserPreferencesManager.saveUserSession(this, "Guest Chef", isLoggedIn = true)
            Toast.makeText(this, "Welcome, Guest Chef! You can start exploring recipes now.", Toast.LENGTH_SHORT).show()
            finish()
        }

        tvPromptLogin.setOnClickListener {
            val intent = Intent(this, LoginActivity::class.java)
            startActivity(intent)
            finish()
        }
    }

    private fun showGoogleAccountPicker(isRegister: Boolean) {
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
                    val actionMsg = if (isRegister) "Account created with Google" else "Signed in with Google"
                    Toast.makeText(this, "$actionMsg as $name!", Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    promptCustomGoogleAccount(isRegister)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun promptCustomGoogleAccount(isRegister: Boolean) {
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
                    val actionMsg = if (isRegister) "Account created with Google" else "Signed in with Google"
                    Toast.makeText(this, "$actionMsg as $derivedName!", Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    Toast.makeText(this, "Please enter a valid Google email", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
