package com.example.cookingrecipeui

import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Shared UI helper for wiring the quick Language picker dialog and
 * Light/Dark theme toggle consistently across every screen and role
 * (User, Chef, Admin, and Auth).
 */
object AppLanguageUiHelper {

    fun bindLanguageButton(activity: AppCompatActivity, button: View?) {
        button ?: return
        button.contentDescription = activity.getString(R.string.btn_language_short)
        button.setOnClickListener {
            showLanguagePickerDialog(activity)
        }
    }

    fun bindThemeButton(activity: AppCompatActivity, button: MaterialButton?) {
        button ?: return
        button.text = if (UserPreferencesManager.isDarkThemeActive(activity)) "🌙" else "☀️"
        button.setOnClickListener {
            val nextMode = UserPreferencesManager.toggleLightDarkTheme(activity)
            button.text = if (nextMode == UserPreferencesManager.THEME_DARK) "🌙" else "☀️"
        }
    }

    fun showLanguagePickerDialog(activity: AppCompatActivity) {
        val options = UserPreferencesManager.APP_LANGUAGE_OPTIONS
        val labels = options.mapIndexed { idx, opt ->
            if (idx == 0) activity.getString(R.string.lang_system_default) else opt.displayName
        }.toTypedArray()
        val currentTag = UserPreferencesManager.getAppLanguageTag(activity)
        val checkedIdx = options.indexOfFirst { it.tag == currentTag }.coerceAtLeast(0)

        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.dialog_choose_language_title)
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                val selected = options.getOrNull(which) ?: return@setSingleChoiceItems
                dialog.dismiss()
                UserPreferencesManager.saveAppLanguageTag(activity, selected.tag)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
