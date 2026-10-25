# 🍳 Cooking & Recipe App — Modern Food Discovery Mobile App

A clean, modern, multi-screen Android mobile application built using **Kotlin**, **Android XML Layouts**, and **Material Design 3**. Designed based on Faruk Hossain's Dribbble design concept (*"Cooking & Recipe App UI/UX — Modern Food Discovery Experience"*).

---

## 📱 App Features & User Flow

The application consists of an intuitive **multi-screen user navigation flow** centered around culinary exploration:

1. **Screen 1 — Welcome / Onboarding Page (`OnboardingActivity`)**:
   - Dark culinary wok stir-fry background (`#0D0D0D`).
   - Title: *"Let's cook something amazing!"* and subtext.
   - Primary Call-To-Action (CTA): Vibrant orange pill button **`"Let's Cooking 🍲"`** transitioning into the main food discovery screen.

2. **Screen 2 — Main Food Discovery & Menu Selection Page (`MainActivity`)**:
   - Top Header Bar: User avatar profile, greeting (*"Good afternoon, Melissa Carter"*), AI sparkle icon ✨, and notification bell 🔔.
   - Question Title: *"What's cooking today?"*
   - Search Bar: Input box (*"Let's Cook something..."*) with a round orange search button.
   - Circular Categories: **Western**, **Dessert**, **Pizza**, **Burger**, and **Coffee**.
   - Feed Section: *"Popular Lunch"* feed featuring recipe cards (*Grilled Salmon Fresh* & *Creamy Tomato Pasta*) with an orange **`"Let's cook"`** pill button.

3. **Screen 3 — Recipe Details & Ingredients Page (`RecipeDetailActivity`)**:
   - Hero Banner Image: Pan-seared salmon fillet with floating overlay **Back**, **Favorite**, and **Share** buttons.
   - Title & Rating: *"Pan-Seared Salmon with Garlic Butter Vegetables & Rice"* (`⭐ 4.8`).
   - Quick Stat Cards: **Cooking Time** (`25–30 min`) and **Food Category** (`Western`).
   - Chef Profile Badge: **Dianne Russell** (*Chef*) with direct message 💬 and phone call 📞 action buttons.
   - Ingredients Checklist: Serving selector (`1 Serving v`) and interactive check boxes.
   - Bottom Floating CTA: **`"Watch Video ▶"`** pill button with play icon.

4. **Screen 4 — Saved Recipes Page (`SavedActivity`)**:
   - Dedicated collection screen displaying bookmarked favorite recipes with quick remove options.

5. **Screen 5 — User Profile Page (`ProfileActivity`)**:
   - Displays user avatar, chef bio, user stats (*Saved: 12, Cooked: 48, Streak: 7 Days*), and entry buttons for authentication.

6. **Screen 6 — Login Page (`LoginActivity`)**:
   - Authentication form featuring email address and password input fields.

7. **Screen 7 — Sign Up / Register Page (`RegisterActivity`)**:
   - Account registration form with full name, email, password, and confirm password fields.

8. **Screen 8 — Add Recipe / Add Menu Page (`AddRecipeActivity`)**:
   - Form for home chefs to create and save custom recipe items with title, category, prep time, calories, description, ingredients, and cooking steps.

---

## 🛠️ Tech Stack & Technologies Used

* **Programming Language:** Kotlin
* **UI Framework:** Android XML Layouts, Material Design 3
* **Navigation Architecture:** Multi-Activity navigation using explicit `Intent` objects and Intent Extras
* **UI ViewGroups & Widgets:** `RelativeLayout`, `LinearLayout`, `ScrollView`, `HorizontalScrollView`, `CardView`, `ImageView`, `ImageButton`, `EditText`, `CheckBox`, `MaterialButton`
* **Build System:** Gradle with Kotlin DSL (`build.gradle.kts`)
* **Minimum SDK:** API 24 (Android 7.0) | **Target SDK:** API 37

---

## 📂 Project Structure & "Where to Find Things"

```text
mobile app/
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/example/cookingrecipeui/
│   │   │   │   ├── OnboardingActivity.kt     # Screen 1: Entry Welcome Page
│   │   │   │   ├── MainActivity.kt           # Screen 2: Food Discovery & Menu Selection Page
│   │   │   │   ├── RecipeDetailActivity.kt   # Screen 3: Recipe Details & Ingredients Page
│   │   │   │   ├── SavedActivity.kt          # Screen 4: Bookmarked Saved Recipes Page
│   │   │   │   ├── ProfileActivity.kt        # Screen 5: User Chef Profile Page
│   │   │   │   ├── LoginActivity.kt          # Screen 6: Sign-In Page
│   │   │   │   ├── RegisterActivity.kt       # Screen 7: Account Registration Page
│   │   │   │   └── AddRecipeActivity.kt      # Screen 8: Custom Recipe Creator Page
│   │   │   │
│   │   │   ├── res/
│   │   │   │   ├── layout/                   # XML Layout Files
│   │   │   │   │   ├── activity_onboarding.xml
│   │   │   │   │   ├── activity_main.xml
│   │   │   │   │   ├── activity_recipe_detail.xml
│   │   │   │   │   ├── activity_saved.xml
│   │   │   │   │   ├── activity_profile.xml
│   │   │   │   │   ├── activity_login.xml
│   │   │   │   │   ├── activity_register.xml
│   │   │   │   │   └── activity_add_recipe.xml
│   │   │   │   │
│   │   │   │   ├── drawable/                 # Vector Drawables & Food Graphic Assets
│   │   │   │   │   ├── ic_western.xml, ic_dessert.xml, ic_pizza.xml, ic_burger.xml, ic_coffee.xml
│   │   │   │   │   ├── ic_search.xml, ic_filter.xml, ic_bell.xml, ic_sparkle.xml, ic_play.xml
│   │   │   │   │   └── img_food_placeholder.xml, img_pasta.xml, img_chef_dianne.xml
│   │   │   │   │
│   │   │   │   └── values/                   # Color Palette & String Definitions
│   │   │   │       ├── colors.xml            # #FF6B35 Orange Primary & Soft Peach Tints
│   │   │   │       └── strings.xml           # Text strings & recipe descriptions
│   │   │   │
│   │   │   └── AndroidManifest.xml           # App Manifest & Activity Registrations
│   │   │
│   └── build.gradle.kts                      # Module-level Gradle dependencies
│
└── README.md                                 # Project Documentation
```

---

## 🚀 How to Build & Run

1. **Clone the Repository:**
   ```bash
   git clone https://github.com/boonShou/cooking-app-.git
   ```
2. **Open in Android Studio:**
   - Launch Android Studio ➔ Click **Open** ➔ Select the cloned project folder.
3. **Build Project:**
   - Allow Gradle Sync to complete.
   - Go to **Build** ➔ **Rebuild Project**.
4. **Run Application:**
   - Select an active Android Emulator or connected Android device.
   - Click **Run ▶** (or press **`Shift + F10`**).

---

## 🔗 Repository Information

* **GitHub Repository:** [https://github.com/boonShou/cooking-app-.git](https://github.com/boonShou/cooking-app-.git)
