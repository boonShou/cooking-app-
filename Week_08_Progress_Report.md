# BAXU3453 Mobile Application Development
## Week 08 Project Progress Report

| Field | Details |
| :--- | :--- |
| **Course** | BAXU3453 – Mobile Application Development |
| **Student Name** | `[Enter Your Full Name]` |
| **Matric Number** | `[Enter Your Matric Number]` |
| **Section / Group** | `[Enter Your Section]` |
| **Lecturer** | `[Enter Lecturer Name]` |
| **Project Title** | **Cooking Recipe UI – Smart Offline Recipe & AI Kitchen Assistant** |
| **Submission Week** | Week 08 |
| **Submission Date** | `[Enter Date]` |

---

## TASK 1 & TASK 5A: Project Information

### 1. Project Title
**Cooking Recipe UI – Smart Offline Recipe & AI Kitchen Assistant** (`com.example.cookingrecipeui`)

### 2. Application / Domain
**Food, Culinary & Recipe Management Information System** (Food & Kitchen Companion Domain — an Android mobile information system for browsing, organizing, scanning, and cooking food recipes).

### 3. Target Users
- **University students and busy young adults** who cook at home and need quick, step-by-step guidance.
- **Beginner home cooks** who need ingredient checklists, cooking tips, ingredient substitutions, and real-time troubleshooting while cooking.
- **Food enthusiasts and home chefs** who collect recipes from printed menus, dish photos, and PDF cookbooks and want them organized by category and cuisine.

### 4. Main Purpose of the Application
To provide an intuitive, modern Android mobile application that helps users discover, store, categorize, and cook recipes effortlessly. The application combines standard mobile information-system features (user session management, categorized browsing, search, bookmarking, and multi-screen navigation) with practical smart kitchen utilities (offline camera/gallery menu scanning, PDF cookbook importing, ingredient-based recipe matching, and an interactive AI Cooking Coach with voice read-aloud and mistake-learning memory).

### 5. Main Features
1. **Animated Welcome & User Authentication**: Looping animated cooking-pan onboarding screen (`OnboardingActivity`), custom adaptive launcher icon, plus Email/Password Login, Registration, Google Account picker, and Guest Chef mode (`LoginActivity`, `RegisterActivity`).
2. **Home Dashboard & Search/Filtering**: Personalized greeting, live search bar, category quick-filter chips (Western, Asian, Dessert, Pizza, Burger, Coffee, Healthy, Breakfast), and popular dish cards (`MainActivity`).
3. **Interactive Categories Grid (`RecyclerView`)**: Two-column `RecyclerView` grid displaying recipe counts per culinary category with instant category filtering (`CategoriesActivity`).
4. **Detailed Recipe Viewer & AI Cooking Coach**: Full recipe view with cooking time, category, rating, ingredients, numbered steps, favorite bookmarking, Watch Video button, and an interactive **`CookingAssistantBottomSheet`** featuring:
   - Live offline problem-solving (taste rescues, heat/texture fixes, 45+ ingredient substitutions, dietary swaps, beginner guides, typo/Malay term understanding).
   - Direct recipe step & ingredient read-back with hands-free **Android `TextToSpeech` (Voice Read-Aloud)**.
   - **Self-learning mistake memory** (`CookingMistakeLearner`) that saves cooking mistakes and warns the user proactively on future steps.
   - Live pan check via camera (`Check My Cooking`) combining offline ML Kit image labeling with visual color/browning analysis.
5. **Smart Recipe Creation, Photo Scanner & PDF Cookbook Importer**: Manual recipe entry, camera/gallery dish scanning using offline ML Kit OCR & Image Labeling, multi-recipe PDF cookbook parsing (`CookbookPdfParser`) with a `RecyclerView` batch preview sheet, and a self-learning category validator (`SmartCategoryLearner`) (`AddRecipeActivity`).
6. **Smart Kitchen Assistant**: Fridge-ingredient matcher ("Cook With What You Have"), dish shuffler ("Chef's Pick"), and quick menu scanner (`SmartAssistantActivity`).
7. **Saved Recipes & User Profile**: Bookmark management with search and Material `Snackbar` undo support (`SavedActivity`), plus user profile statistics and session controls (`ProfileActivity`).

### 6. Current Screens Developed (10 Activities + 2 Bottom Sheets)

| # | Screen / Component | File Name | Purpose |
| :-: | :--- | :--- | :--- |
| 1 | Onboarding Screen | `OnboardingActivity.kt` | Full-bleed looping sizzling pan GIF, circular brand logo badge, and "Let's Cooking" entry button |
| 2 | Home Screen | `MainActivity.kt` | Main dashboard with user greeting, search, category chips, recipe cards, and bottom navigation |
| 3 | Categories Screen | `CategoriesActivity.kt` | `RecyclerView` (`GridLayoutManager`) displaying culinary categories and filtered dish lists |
| 4 | Recipe Detail Screen | `RecipeDetailActivity.kt` | Full ingredients, step-by-step instructions, save toggle, Watch Video button, and AI Coach trigger |
| 5 | AI Cooking Coach Sheet | `CookingAssistantBottomSheet.kt` | Interactive chat coach, quick chips, voice read-aloud (TTS), mistake memory, and camera pan check |
| 6 | Add / Import Recipe Screen | `AddRecipeActivity.kt` | Manual recipe creation, ML Kit photo scan, and multi-page PDF cookbook AI importer |
| 7 | Batch Import Preview Sheet | `bottom_sheet_multi_recipe_import.xml` | `RecyclerView` (`LinearLayoutManager`) listing validated cookbook dishes with editable AI categories |
| 8 | Smart Kitchen Assistant | `SmartAssistantActivity.kt` | Ingredient fridge matcher, random dish shuffler, and quick menu scanner |
| 9 | Saved Recipes Screen | `SavedActivity.kt` | Bookmarked recipes with live search and Undo Snackbar removal |
| 10 | User Profile Screen | `ProfileActivity.kt` | User details, saved/cooked stats, quick recipe creation, and Login/Logout actions |
| 11 | Login Screen | `LoginActivity.kt` | Email/password login, Google sign-in dialog, Guest mode, and link to Register |
| 12 | Register Screen | `RegisterActivity.kt` | New account registration with validation and session persistence |

---

## TASK 2: Review of Existing Application

The table below reviews the existing application components developed up to Week 08:

| Feature | Status | Details / Evidence in Project |
| :--- | :---: | :--- |
| **Login Screen** | Completed | Implemented `LoginActivity` and `RegisterActivity` with field validation, Google account picker, Guest Chef mode, and session saving via `SharedPreferences`. |
| **Home Screen** | Completed | Implemented `OnboardingActivity` (looping GIF + custom app logo) and `MainActivity` with greeting, search bar, category filters, recipe feed, and bottom navigation. |
| **Navigation** | Completed | Implemented explicit `Intent` navigation across all 10 Activities plus 2 `BottomSheetDialogFragment` modals and persistent bottom navigation (Home, Saved, Profile). |
| **Functional Buttons** | Completed | All interactive buttons are wired: Search, Category Filters, Favorite/Save (with Undo Snackbar), Add/Scan/PDF Import, Watch Video, Ask AI Chef, Next Step, Fix a Problem, Read Ingredients, Voice Read-Aloud (`🔊`), and Logout. |
| **RecyclerView** | Completed | Implemented `RecyclerView` with `GridLayoutManager` in `CategoriesActivity` (`rvCategoriesGrid`) and `LinearLayoutManager` in `AddRecipeActivity`'s multi-recipe PDF batch import sheet (`rvBatchRecipeItems`). *(Home & Saved feeds will also be refactored to `RecyclerView` in Week 10 for optimal scalability.)* |
| **Other Features** | Completed | Implemented offline ML Kit OCR & Image Labeling scanner, PDF Cookbook AI parser (`CookbookPdfParser`), self-learning category validator (`SmartCategoryLearner`), and offline AI Cooking Coach (`CookingCoachAiEngine`, `CookingMistakeLearner`, Android `TextToSpeech`). |

---

## TASK 3: Identification of Required Course Features

| # | Required Feature | Current Status | Current Implementation & Remaining Plan |
| :-: | :--- | :---: | :--- |
| 1 | **SharedPreferences** | **Completed** | Currently stores username, email, login status (`isLoggedIn`), cooked count (`RecipeRepository`), learned category weights (`SmartCategoryLearner`), and learned cooking mistakes (`CookingMistakeLearner`). In Week 9, app settings (voice auto-read default, dark/light preference, reminder toggle) will be added. |
| 2 | **Activities & Navigation** | **Completed** | 10 Activities and 2 Bottom Sheets connected seamlessly via Android `Intent`s (`OnboardingActivity` → `MainActivity` → `CategoriesActivity` / `RecipeDetailActivity` / `AddRecipeActivity` / `SavedActivity` / `ProfileActivity` → `LoginActivity` / `RegisterActivity`). |
| 3 | **UI/UX Design** | **Completed** | Clean Material 3 interface, edge-to-edge system bar handling, custom adaptive Chef Hat & Bowl icon (`ic_launcher`), animated onboarding screen (`coil-gif`), clear typography, consistent warm-orange & clean-surface color scheme, and responsive `Snackbar` feedback. |
| 4 | **Data Storage** | **In Progress** | Currently persists recipes, bookmarks, and local photos (`filesDir/menu_photos`) via `SharedPreferences` + Gson JSON. In Week 10, core recipe and meal-plan records will be upgraded to a structured **Room (SQLite) Database** for full relational CRUD operations. |
| 5 | **API** | **Not Started** | Currently 100% offline (`INTERNET` permission not yet added). Planned for Week 11: integrate an external REST API (**TheMealDB API** for live online recipe discovery & details, plus optional online AI API with automatic offline fallback) using Retrofit/OkHttp and JSON parsing. |
| 6 | **Background Task** | **In Progress** | PDF cookbook parsing currently runs on background worker threads. Planned for Week 12: implement a dedicated **WorkManager** background task with **Android Notifications** for cooking step timers and daily meal/cooking reminders. |

---

## TASK 4: Project Development Plan (Week 8 – Week 14)

| Week | Planned Development | Key Deliverables |
| :---: | :--- | :--- |
| **Week 8** | Confirm project scope and review existing features | Confirm scope, audit all 10 existing Activities & features, verify unit tests (26 passing), and submit Week 08 Progress Report. |
| **Week 9** | Enhance SharedPreferences & User Settings | Add dedicated App Settings preferences (voice read-aloud toggle, measurement units, daily reminder switch, dietary preference persistence) in `ProfileActivity`. |
| **Week 10** | Implement Database / Data Management (Room SQLite) | Set up Room Database (`RecipeEntity`, `RecipeDao`, `AppDatabase`) to replace flat JSON storage for scalable CRUD, migrate Home & Saved recipe lists to `RecyclerView` with `DiffUtil`. |
| **Week 11** | Implement External API Integration | Add `INTERNET` permission and Retrofit/OkHttp to consume **TheMealDB REST API** (search online recipes by name/category/ingredient, load remote images via Coil, and allow saving online dishes into local Room DB with offline fallback). |
| **Week 12** | Implement Background Task & Notifications | Implement **WorkManager** periodic daily cooking/meal-prep reminder notifications (`NotificationChannel`, runtime `POST_NOTIFICATIONS` permission on Android 13+) and an active background Cooking Timer notification inside `RecipeDetailActivity` / AI Coach. |
| **Week 13** | Testing, Bug Fixing & Final Report | Run unit tests & UI/device tests on physical Android hardware (Samsung Galaxy A55), fix edge cases, polish UI/UX, and compile the Final Project Report. |
| **Week 14** | Presentation & Final Submission | Record demo walkthrough, prepare presentation slides explaining code architecture & AI prompt log, and submit final APK + source code. |

---

## TASK 5B: Current Application Screenshots & Navigation Flow

### Navigation Architecture
```text
OnboardingActivity (Animated Pan GIF + Logo)
        │
        ▼
  MainActivity (Home Dashboard + Search + Category Chips)
   ├──► CategoriesActivity (RecyclerView Grid of Categories) ──► RecipeDetailActivity
   ├──► RecipeDetailActivity ──► CookingAssistantBottomSheet (AI Coach + Voice TTS + Camera Check)
   ├──► AddRecipeActivity (Manual + Camera/Gallery ML Kit + PDF Cookbook RecyclerView Import)
   ├──► SmartAssistantActivity (Fridge Matcher + Dish Shuffler)
   ├──► SavedActivity (Saved Recipes + Search + Undo Snackbar) ──► RecipeDetailActivity
   └──► ProfileActivity (User Stats + Settings) ──► LoginActivity ◄──► RegisterActivity
```

### Screenshots of Current Application

| Screen 1: Onboarding & Home Screen | Screen 2: Login & Profile Screen |
| :---: | :---: |
| ![Onboarding & Home](report_screenshots/screen1_onboarding_and_home.png) | ![Login & Profile](report_screenshots/screen2_login_and_profile.png) |
| *`OnboardingActivity` (Animated GIF + Custom Logo) & `MainActivity` Home Dashboard* | *`LoginActivity` with custom brand emblem & `ProfileActivity` session persistence* |

| Screen 3: All Categories (`RecyclerView` Grid) | Screen 4: Recipe Detail & AI Cooking Coach |
| :---: | :---: |
| ![All Categories Grid](report_screenshots/screen3_categories_grid.png) | ![Recipe Detail & AI Coach](report_screenshots/screen4_detail_and_ai_coach.png) |
| *2-column `RecyclerView` grid displaying culinary categories & dish counts* | *`RecipeDetailActivity` + `CookingAssistantBottomSheet` (Voice TTS & Step Helper)* |

| Screen 5: Add Recipe & PDF Cookbook Import | Screen 6: Saved Recipes Screen |
| :---: | :---: |
| ![Add Recipe & PDF Import](report_screenshots/screen5_add_recipe_pdf_import.png) | ![Saved Recipes](report_screenshots/screen6_saved_recipes.png) |
| *`AddRecipeActivity` with Camera/Gallery ML Kit Scan & PDF Cookbook Import* | *`SavedActivity` with search bar, category filters & saved dish cards* |

---

## TASK 5E: Week 08 Meal Planner & Notification System Verification Proofs

| Proof Item | Description / Verification Point | Screenshot Evidence |
| :--- | :--- | :---: |
| **Proof 1.1: 4-Tab Bottom Navigation & Home Screen** | `MainActivity` displaying the updated 4-tab bottom navigation bar (`Home \| Plan \| Saved \| Profile`) and top notification bell shortcut. | ![Proof 1.1](report_screenshots/proof_1_1_bottom_nav_home.png) |
| **Proof 1.2: Meal Planner Screen & Visual Dish Picker** | `MealPlannerActivity` showing the visual selected dish card, "Browse All Categories" picker in `CategoriesActivity`, Date/Time pickers, and Quick Sync row (Google Calendar, Email, Phone Alarm). | ![Proof 1.2](report_screenshots/proof_1_2_meal_planner_dish_picker.png) |
| **Proof 1.3: InboxStyle Prep Reminder Notification** | Notification drawer showing the 1-day-early `InboxStyle` notification listing the dish's ingredients line-by-line. | ![Proof 1.3](report_screenshots/proof_1_3_inbox_style_notification.png) |
| **Proof 1.4: BigPictureStyle Cook-Time Notification & Actions** | Heads-up / expanded `BigPictureStyle` notification showing the dish image with interactive `"COOK NOW"` and `"SNOOZE 1 HR"` `PendingIntent` buttons. | ![Proof 1.4](report_screenshots/proof_1_4_big_picture_notification.png) |
| **Proof 1.5: Native Sync (Google Calendar / Email / Alarm)** | Native Android Intent launching Google Calendar pre-filled with the scheduled dish, date/time, and ingredients list, plus Phone Alarm sync. | ![Proof 1.5](report_screenshots/proof_1_5_native_calendar_alarm_sync.png) |
| **Proof 1.6: Week 08 Source Code (Notifications & JobScheduler)** | Android Studio code screenshot of `MealNotificationHelper.kt` and `MealScheduleCheckJobService.kt` showing `NotificationChannel`, `BigPictureStyle`/`InboxStyle`, `FLAG_IMMUTABLE`, and `JobInfo` constraints. | ![Proof 1.6](report_screenshots/proof_1_6_source_code_notification_jobservice.png) |

---

## TASK 5C: Development Status Summary

*(Status values strictly use: **Completed** / **In Progress** / **Not Started**)*

| Requirement | Current Status | Remarks |
| :--- | :---: | :--- |
| **UI/UX** | **Completed** | Material 3 UI, custom adaptive app icon (`ic_app_logo`), looping GIF onboarding (`coil-gif`), edge-to-edge insets, consistent orange/surface color palette, and Undo `Snackbar` feedback. |
| **Activities** | **Completed** | 10 Activities (`Onboarding`, `Main`, `Categories`, `RecipeDetail`, `AddRecipe`, `SmartAssistant`, `Saved`, `Profile`, `Login`, `Register`) + 2 `BottomSheetDialogFragment` dialogs implemented. |
| **Navigation** | **Completed** | Full explicit `Intent` navigation with recipe ID extras, back navigation, and bottom navigation bar connecting Home, Saved, and Profile screens smoothly. |
| **Functional Buttons** | **Completed** | All core buttons functional: Search, Category Filters, Favorite toggle, Watch Video, Ask AI Chef, Voice Read-Aloud (`🔊`), Next Step, Fix a Problem, Camera/Gallery/PDF Import, and Login/Logout. |
| **RecyclerView** | **Completed** | Implemented in `CategoriesActivity` (`GridLayoutManager`) and `AddRecipeActivity` PDF batch import preview (`LinearLayoutManager`). Additional migration for Home/Saved lists planned in Week 10. |
| **SharedPreferences** | **Completed** | Stores username, email, login status (`RecipeRepository`), cooked count, learned category weights (`SmartCategoryLearner`), and cooking mistake memory (`CookingMistakeLearner`). Extra settings planned in Week 9. |
| **Data Storage** | **In Progress** | Currently uses `SharedPreferences` (Gson JSON) + internal app storage (`filesDir/menu_photos`) for images. Upgrading structured recipe data to **Room SQLite Database** in Week 10. |
| **API** | **Not Started** | Currently offline-first. Planned for Week 11: integrate **TheMealDB REST API** (via Retrofit/OkHttp) to browse/fetch live online recipes and display remote dishes with offline fallback. |
| **Background Task** | **In Progress** | Multi-page PDF parsing runs on background threads. Planned for Week 12: implement **WorkManager** + **Android Notifications** for cooking step timers and daily cooking reminders. |

---

## TASK 5D: Remaining Development (Week 9 Onwards)

From Week 9 to Week 14, development will focus on completing the remaining Android course requirements while keeping the application clean, reliable, and easy to demonstrate:

1. **Week 9 – SharedPreferences App Settings**: Add a user-friendly preferences section in `ProfileActivity` to save persistent settings (default Voice Read-Aloud mode, preferred dietary filter such as Halal/Vegetarian, and daily cooking reminder toggle).
2. **Week 10 – Room (SQLite) Database & `RecyclerView` Refactoring**: Introduce Android Jetpack **Room** (`@Entity`, `@Dao`, `@Database`) so recipes, bookmarks, and cooking logs are managed with structured SQL queries instead of flat JSON strings, and upgrade the Home and Saved feeds to `RecyclerView` adapters with `DiffUtil`.
3. **Week 11 – External REST API Integration**: Add `INTERNET` permission and integrate **TheMealDB API** using Retrofit/OkHttp + Coroutines to allow users to search and explore online recipes, view remote dish photos via Coil, and save online recipes into their local Room database (while retaining offline fallback when no internet is available).
4. **Week 12 – Background Task & Notifications (`WorkManager`)**: Implement a **WorkManager** background task to schedule daily meal/cooking reminder notifications and add an active cooking step timer notification (handling Android 13+ `POST_NOTIFICATIONS` runtime permission cleanly).
5. **Weeks 13–14 – Testing, Documentation & Final Presentation**: Execute automated JUnit tests (currently 26 unit tests passing across `CookbookPdfParserTest`, `SmartCategoryLearnerTest`, and `CookingCoachAiEngineTest`) and physical device testing on Samsung Galaxy A55, resolve any UI/runtime issues, and prepare the final report and presentation demo.

---

## Appendix: AI Tool Usage Log (Academic Integrity Note)

In accordance with course guidelines (*Important Rule #7*), AI development assistance tools were used responsibly during development:
- **How AI tools were used**: Assisted with configuring Coil animated GIF playback for `OnboardingActivity`, setting up Android adaptive launcher icons (`ic_launcher.xml`), improving offline PDF cookbook parsing and category validation logic, building the offline AI Cooking Coach (`CookingCoachAiEngine` + `CookingMistakeLearner` + `TextToSpeech`), and writing JUnit unit tests.
- **Student verification & understanding**: All generated code was reviewed, integrated inside Android Studio, verified with Gradle builds (`:app:assembleDebug`) and JUnit unit tests (`:app:testDebugUnitTest` — 26 passed, 0 failed), and tested directly on a physical Android device (Samsung Galaxy A55).
