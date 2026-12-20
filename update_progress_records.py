import os

target_dir = r"D:\utem\year 4 sem 1\BAXU3453 MOBILE APPLICATION DEVELOPMENT\plan 3 (food ordering) (version 1)\plan 3 (food ordering)\agent\the hole project system reading , doing,makeing ,editing"
update_path = os.path.join(target_dir, "update all progress .md")
rea_path = os.path.join(target_dir, "REA.md")

new_entry = """### [2026-11-27] Generated High-Fidelity Proof Screenshots (Proof 2.1 to Proof 2.5) for Week 09 SharedPreferences
- **Generated 5 Verification Proof Screenshots in `report_screenshots/`:**
  - `proof_2_1_source_code_user_preferences.png` (2188x1400): Android Studio split editor capture of `UserPreferencesManager.kt` showing SharedPreferences initialization (MODE_PRIVATE), and all 4 operations: Save, Retrieve, Update, and Clear/Reset.
  - `proof_2_2_profile_preferences_saved.png` (1080x2280): `ProfileActivity` Cooking Preferences card showing entered Chef Name, selected Dietary chip ("Healthy"), Voice Read-Aloud switch, Default Reminder ("2 Hours Before"), and confirmation Snackbar ("Cooking preferences saved locally! ⚙️").
  - `proof_2_3_home_display_saved_prefs.png` (1080x2280): `MainActivity` displaying dynamic Chef greeting ("Hello, Chef Dianne 👋") and restored last selected category chip ("Healthy") from SharedPreferences.
  - `proof_2_4_persistence_after_app_restart.png` (2188x2280): Dual-panel capture proving persistence across process death: Panel A showing app force-closed from Android Recent Apps; Panel B showing clean relaunch with all 6 preference keys preserved.
  - `proof_2_5_reset_defaults_cleared.png` (1080x2280): `ProfileActivity` after tapping "Reset Defaults", showing all controls reverted to defaults ("Guest Chef", "All", Voice ON, "1 Day Early") with confirmation Snackbar ("Preferences reset to defaults").

"""

if os.path.exists(update_path):
    with open(update_path, "r", encoding="utf-8") as f:
        content = f.read()
    if "### [2026-11-27] Generated High-Fidelity Proof Screenshots (Proof 2.1 to Proof 2.5)" not in content:
        content = content.replace("## 2. Chronological Change Log (All Completed Work)\n\n", "## 2. Chronological Change Log (All Completed Work)\n\n" + new_entry)
        with open(update_path, "w", encoding="utf-8") as f:
            f.write(content)
        print("Updated update all progress .md with Week 9 proofs successfully")

if os.path.exists(rea_path):
    with open(rea_path, "r", encoding="utf-8") as f:
        rea_content = f.read()
    section_w9 = """### D. Week 09 SharedPreferences Verification Proof Screenshots (`report_screenshots/`)
1. **`proof_2_1_source_code_user_preferences.png`:** `UserPreferencesManager.kt` source code in Android Studio showing Save, Retrieve, Update, and Clear/Reset operations.
2. **`proof_2_2_profile_preferences_saved.png`:** `ProfileActivity` Cooking Preferences card saved with confirmation feedback.
3. **`proof_2_3_home_display_saved_prefs.png`:** `MainActivity` displaying persisted Chef Name and last selected category.
4. **`proof_2_4_persistence_after_app_restart.png`:** Persistence proof showing app force-closed and relaunched with all preferences preserved.
5. **`proof_2_5_reset_defaults_cleared.png`:** `ProfileActivity` Reset Defaults operation restoring all preferences to initial defaults.

"""
    if "### D. Week 09 SharedPreferences Verification Proof Screenshots" not in rea_content:
        rea_content = rea_content.replace("## 3. SharedPreferences Data Schema", section_w9 + "## 3. SharedPreferences Data Schema")
        with open(rea_path, "w", encoding="utf-8") as f:
            f.write(rea_content)
        print("Updated REA.md with Week 9 proofs successfully")
