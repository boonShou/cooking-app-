package com.example.cookingrecipeui

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

class MealPlannerActivity : AppCompatActivity() {

    private lateinit var plannerScrollView: NestedScrollView
    private lateinit var ivPlannerSelectedDishThumb: ImageView
    private lateinit var tvPlannerSelectedDishTitle: TextView
    private lateinit var tvPlannerSelectedDishMeta: TextView
    private lateinit var tvSelectedDate: TextView
    private lateinit var tvSelectedTime: TextView
    private lateinit var switchRemindEarly: MaterialSwitch
    private lateinit var rvScheduledMeals: RecyclerView
    private lateinit var tvEmptyScheduledMeals: TextView

    private var recipes: List<Recipe> = emptyList()
    private var selectedRecipe: Recipe? = null
    private val selectedCalendar: Calendar = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 19)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private var pendingActionAfterPermission: (() -> Unit)? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingActionAfterPermission?.invoke()
        pendingActionAfterPermission = null
    }

    private val pickDishFromCategoriesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val pickedRecipeId = result.data?.getStringExtra(CategoriesActivity.EXTRA_SELECTED_RECIPE_ID)
            if (!pickedRecipeId.isNullOrBlank()) {
                recipes = RecipeRepository.getAllRecipes(this)
                val matched = recipes.find { it.id == pickedRecipeId }
                if (matched != null) {
                    selectedRecipe = matched
                    renderSelectedDishCard(matched)
                    Toast.makeText(
                        this,
                        "Selected \"${matched.title}\" (${matched.category})",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private lateinit var scheduledAdapter: ScheduledMealsAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_meal_planner)
        AppLanguageUiHelper.bindLanguageButton(this, findViewById(R.id.btnPlannerLanguage))

        val mainView = findViewById<View>(R.id.mainMealPlanner)
        ViewCompat.setOnApplyWindowInsetsListener(mainView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        MealNotificationHelper.createNotificationChannels(this)

        plannerScrollView = findViewById(R.id.plannerScrollView)
        ivPlannerSelectedDishThumb = findViewById(R.id.ivPlannerSelectedDishThumb)
        tvPlannerSelectedDishTitle = findViewById(R.id.tvPlannerSelectedDishTitle)
        tvPlannerSelectedDishMeta = findViewById(R.id.tvPlannerSelectedDishMeta)
        tvSelectedDate = findViewById(R.id.tvSelectedDate)
        tvSelectedTime = findViewById(R.id.tvSelectedTime)
        switchRemindEarly = findViewById(R.id.switchRemindEarly)
        rvScheduledMeals = findViewById(R.id.rvScheduledMeals)
        tvEmptyScheduledMeals = findViewById(R.id.tvEmptyScheduledMeals)

        val cardChooseDishFromCategories = findViewById<MaterialCardView>(R.id.cardChooseDishFromCategories)
        val tvBrowseAllCategoriesForDish = findViewById<TextView>(R.id.tvBrowseAllCategoriesForDish)
        val cardPickDate = findViewById<MaterialCardView>(R.id.cardPickDate)
        val cardPickTime = findViewById<MaterialCardView>(R.id.cardPickTime)
        val btnSaveSchedule = findViewById<MaterialButton>(R.id.btnSaveSchedule)
        val btnTestReminder5Sec = findViewById<MaterialButton>(R.id.btnTestReminder5Sec)
        val btnSyncCalendar = findViewById<MaterialButton>(R.id.btnSyncCalendar)
        val btnSyncEmail = findViewById<MaterialButton>(R.id.btnSyncEmail)
        val btnSyncAlarm = findViewById<MaterialButton>(R.id.btnSyncAlarm)

        val navHome = findViewById<LinearLayout>(R.id.navHome)
        val navPlan = findViewById<LinearLayout>(R.id.navPlan)
        val navExplore = findViewById<LinearLayout>(R.id.navExplore)
        val navSaved = findViewById<LinearLayout>(R.id.navSaved)
        val navProfile = findViewById<LinearLayout>(R.id.navProfile)

        // Week 09: Read default meal reminder preference from UserPreferencesManager
        val defaultReminderPref = UserPreferencesManager.getDefaultReminder(this)
        switchRemindEarly.isChecked = !defaultReminderPref.equals("Off", ignoreCase = true)

        setupInitialDishSelection()
        updateDateTimeLabels()

        val openCategoriesPicker = View.OnClickListener {
            val intent = Intent(this, CategoriesActivity::class.java).apply {
                putExtra(CategoriesActivity.EXTRA_PICK_FOR_MEAL_PLANNER, true)
                selectedRecipe?.category?.let { cat ->
                    putExtra("SELECTED_CATEGORY", cat)
                }
            }
            pickDishFromCategoriesLauncher.launch(intent)
        }
        cardChooseDishFromCategories.setOnClickListener(openCategoriesPicker)
        tvBrowseAllCategoriesForDish.setOnClickListener(openCategoriesPicker)

        cardPickDate.setOnClickListener { openDatePicker() }
        cardPickTime.setOnClickListener { openTimePicker() }

        btnSaveSchedule.setOnClickListener {
            ensureNotificationPermissionThen {
                saveCurrentCookingSchedule()
            }
        }

        btnTestReminder5Sec.setOnClickListener {
            ensureNotificationPermissionThen {
                triggerDemoReminderIn5Seconds()
            }
        }

        btnSyncCalendar.setOnClickListener { syncToGoogleCalendar() }
        btnSyncEmail.setOnClickListener { syncToEmail() }
        btnSyncAlarm.setOnClickListener { syncToPhoneAlarm() }

        scheduledAdapter = ScheduledMealsAdapter(
            onItemClick = { meal ->
                val intent = Intent(this, RecipeDetailActivity::class.java).apply {
                    putExtra("RECIPE_ID", meal.recipeId)
                }
                startActivity(intent)
            },
            onDeleteClick = { meal ->
                MealReminderReceiver.cancelMealAlarms(this, meal)
                MealScheduleRepository.removeScheduledMeal(this, meal.id)
                refreshScheduledMealsList()
                Toast.makeText(
                    this,
                    "Cancelled schedule for \"${meal.recipeTitle}\"",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )

        rvScheduledMeals.layoutManager = LinearLayoutManager(this)
        rvScheduledMeals.adapter = scheduledAdapter

        navHome.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }

        navPlan.setOnClickListener {
            plannerScrollView.smoothScrollTo(0, 0)
        }

        navExplore.setOnClickListener {
            startActivity(Intent(this, ExploreMenuActivity::class.java))
        }

        navSaved.setOnClickListener {
            startActivity(Intent(this, SavedActivity::class.java))
        }

        navProfile.setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        refreshScheduledMealsList()
    }

    override fun onResume() {
        super.onResume()
        refreshScheduledMealsList()
    }

    private fun setupInitialDishSelection() {
        recipes = RecipeRepository.getAllRecipes(this)
        val passedRecipeId = intent.getStringExtra("RECIPE_ID")
        val initialRecipe = recipes.find { it.id == passedRecipeId } ?: recipes.firstOrNull()
        selectedRecipe = initialRecipe
        if (initialRecipe != null) {
            renderSelectedDishCard(initialRecipe)
        }
    }

    private fun renderSelectedDishCard(recipe: Recipe) {
        tvPlannerSelectedDishTitle.text = recipe.title
        tvPlannerSelectedDishMeta.text = "${recipe.category} • ⏱ ${recipe.prepTime} • Tap to browse categories"

        val fallbackRes = RecipeRepository.getFallbackDrawable(recipe.category)
        if (!recipe.imageUri.isNullOrEmpty()) {
            ivPlannerSelectedDishThumb.load(recipe.imageUri.toUri()) {
                crossfade(true)
                placeholder(fallbackRes)
                error(fallbackRes)
            }
        } else {
            ivPlannerSelectedDishThumb.setImageResource(recipe.drawableResId ?: fallbackRes)
        }
    }

    private fun openDatePicker() {
        val year = selectedCalendar.get(Calendar.YEAR)
        val month = selectedCalendar.get(Calendar.MONTH)
        val day = selectedCalendar.get(Calendar.DAY_OF_MONTH)

        DatePickerDialog(this, { _, y, m, d ->
            selectedCalendar.set(Calendar.YEAR, y)
            selectedCalendar.set(Calendar.MONTH, m)
            selectedCalendar.set(Calendar.DAY_OF_MONTH, d)
            updateDateTimeLabels()
        }, year, month, day).apply {
            datePicker.minDate = System.currentTimeMillis() - 1000L
        }.show()
    }

    private fun openTimePicker() {
        val hour = selectedCalendar.get(Calendar.HOUR_OF_DAY)
        val minute = selectedCalendar.get(Calendar.MINUTE)

        TimePickerDialog(this, { _, h, min ->
            selectedCalendar.set(Calendar.HOUR_OF_DAY, h)
            selectedCalendar.set(Calendar.MINUTE, min)
            selectedCalendar.set(Calendar.SECOND, 0)
            updateDateTimeLabels()
        }, hour, minute, false).show()
    }

    private fun updateDateTimeLabels() {
        val dateFmt = SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault())
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        tvSelectedDate.text = dateFmt.format(selectedCalendar.time)
        tvSelectedTime.text = timeFmt.format(selectedCalendar.time)
    }

    private fun ensureNotificationPermissionThen(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !MealNotificationHelper.hasNotificationPermission(this)
        ) {
            pendingActionAfterPermission = action
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    private fun getCurrentSelectedRecipe(): Recipe? {
        return selectedRecipe ?: RecipeRepository.getAllRecipes(this).firstOrNull()
    }

    private fun saveCurrentCookingSchedule() {
        val recipe = getCurrentSelectedRecipe()
        if (recipe == null) {
            Toast.makeText(this, "Please select a dish to schedule", Toast.LENGTH_SHORT).show()
            return
        }

        val meal = ScheduledMeal(
            id = UUID.randomUUID().toString(),
            recipeId = recipe.id,
            recipeTitle = recipe.title,
            scheduledTimeMillis = selectedCalendar.timeInMillis,
            remindOneDayEarly = switchRemindEarly.isChecked,
            ingredients = recipe.ingredients,
            imageUri = recipe.imageUri,
            drawableResId = recipe.drawableResId ?: RecipeRepository.getFallbackDrawable(recipe.category)
        )

        MealScheduleRepository.addOrUpdateScheduledMeal(this, meal)
        MealReminderReceiver.scheduleMealAlarms(this, meal)
        MealScheduleCheckJobService.schedulePeriodicJob(this)

        refreshScheduledMealsList()

        val formatted = SimpleDateFormat("EEE, MMM d 'at' h:mm a", Locale.getDefault())
            .format(Date(meal.scheduledTimeMillis))
        Toast.makeText(
            this,
            "Scheduled \"${recipe.title}\" for $formatted 📅",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun triggerDemoReminderIn5Seconds() {
        val recipe = getCurrentSelectedRecipe() ?: return
        val demoMeal = ScheduledMeal(
            id = "demo_${recipe.id}",
            recipeId = recipe.id,
            recipeTitle = recipe.title,
            scheduledTimeMillis = selectedCalendar.timeInMillis,
            remindOneDayEarly = switchRemindEarly.isChecked,
            ingredients = recipe.ingredients,
            imageUri = recipe.imageUri,
            drawableResId = recipe.drawableResId ?: RecipeRepository.getFallbackDrawable(recipe.category)
        )
        MealReminderReceiver.scheduleDemoReminderIn5Seconds(this, demoMeal)

        val btnTest = findViewById<MaterialButton>(R.id.btnTestReminder5Sec)
        btnTest.isEnabled = false

        object : android.os.CountDownTimer(5_000L, 1_000L) {
            override fun onTick(millisUntilFinished: Long) {
                val sec = ((millisUntilFinished + 999L) / 1_000L).coerceAtLeast(1L)
                btnTest.text = "⏳ Firing Reminder in ${sec}s…"
            }

            override fun onFinish() {
                btnTest.isEnabled = true
                btnTest.text = getString(R.string.btn_test_reminder_5sec)
                AppNotificationBanner.show(
                    rootView = findViewById(R.id.mainMealPlanner),
                    title = "Cooking Reminder Sent",
                    message = "Prep & cook alerts sent for \"${recipe.title}\"",
                    iconRes = R.drawable.ic_bell,
                    anchorView = findViewById(R.id.bottomNav),
                    actionLabel = "Cook Now",
                    onAction = {
                        val detailIntent = Intent(this@MealPlannerActivity, RecipeDetailActivity::class.java).apply {
                            putExtra("RECIPE_ID", recipe.id)
                        }
                        startActivity(detailIntent)
                    }
                )
            }
        }.start()
    }

    private fun syncToGoogleCalendar() {
        val recipe = getCurrentSelectedRecipe() ?: return
        val startMillis = selectedCalendar.timeInMillis
        val endMillis = startMillis + 60L * 60L * 1000L
        val description = buildString {
            appendLine("Cooking Schedule: ${recipe.title}")
            appendLine("Prep Time: ${recipe.prepTime} | Category: ${recipe.category}")
            appendLine()
            appendLine("Ingredients Checklist:")
            recipe.ingredients.forEach { appendLine("• $it") }
        }

        val calIntent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, "🍳 Cook: ${recipe.title}")
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
        }
        try {
            startActivity(calIntent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No Calendar app found on this device", Toast.LENGTH_SHORT).show()
        }
    }

    private fun syncToEmail() {
        val recipe = getCurrentSelectedRecipe() ?: return
        val formattedDate = SimpleDateFormat("EEE, MMM d, yyyy 'at' h:mm a", Locale.getDefault())
            .format(selectedCalendar.time)
        val subject = "🍳 Cooking Plan: ${recipe.title} ($formattedDate)"
        val body = buildString {
            appendLine("Hello Chef,")
            appendLine()
            appendLine("Here is your scheduled cooking plan:")
            appendLine("Dish: ${recipe.title}")
            appendLine("Scheduled Date & Time: $formattedDate")
            appendLine("Prep Time: ${recipe.prepTime}")
            appendLine()
            appendLine("Ingredients Checklist:")
            recipe.ingredients.forEach { appendLine("• $it") }
            appendLine()
            appendLine("Steps:")
            recipe.steps.forEachIndexed { idx, step ->
                appendLine("${idx + 1}. ${step.replace(Regex("^\\d+\\.\\s*"), "")}")
            }
        }

        val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = "mailto:".toUri()
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        try {
            startActivity(Intent.createChooser(emailIntent, "Send Meal Plan via Email"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No Email app installed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun syncToPhoneAlarm() {
        val recipe = getCurrentSelectedRecipe() ?: return
        val hour = selectedCalendar.get(Calendar.HOUR_OF_DAY)
        val minute = selectedCalendar.get(Calendar.MINUTE)

        val alarmIntent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, "🍳 Cook: ${recipe.title}")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        try {
            startActivity(alarmIntent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No Clock Alarm app available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshScheduledMealsList() {
        val meals = MealScheduleRepository.getScheduledMeals(this)
        scheduledAdapter.submitList(meals)
        tvEmptyScheduledMeals.visibility = if (meals.isEmpty()) View.VISIBLE else View.GONE
        rvScheduledMeals.visibility = if (meals.isEmpty()) View.GONE else View.VISIBLE
    }

    private class ScheduledMealsAdapter(
        private val onItemClick: (ScheduledMeal) -> Unit,
        private val onDeleteClick: (ScheduledMeal) -> Unit
    ) : RecyclerView.Adapter<ScheduledMealsAdapter.MealViewHolder>() {

        private val items = mutableListOf<ScheduledMeal>()
        private val dateTimeFormat = SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault())

        fun submitList(newMeals: List<ScheduledMeal>) {
            items.clear()
            items.addAll(newMeals)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MealViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_scheduled_meal, parent, false)
            return MealViewHolder(view)
        }

        override fun onBindViewHolder(holder: MealViewHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        inner class MealViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val ivThumb: ImageView = itemView.findViewById(R.id.ivScheduledThumb)
            private val tvTitle: TextView = itemView.findViewById(R.id.tvScheduledTitle)
            private val tvDateTime: TextView = itemView.findViewById(R.id.tvScheduledDateTime)
            private val tvBadge: TextView = itemView.findViewById(R.id.tvScheduledBadge)
            private val btnDelete: MaterialButton = itemView.findViewById(R.id.btnDeleteScheduledMeal)

            fun bind(meal: ScheduledMeal) {
                tvTitle.text = meal.recipeTitle
                tvDateTime.text = "📅 ${dateTimeFormat.format(Date(meal.scheduledTimeMillis))}"
                tvBadge.text = if (meal.remindOneDayEarly) {
                    "🔔 1-Day Early Prep + Cook Alert"
                } else {
                    "⏰ Cook Time Alert"
                }

                val fallbackRes = meal.drawableResId ?: R.drawable.photo_salmon
                if (!meal.imageUri.isNullOrEmpty()) {
                    ivThumb.load(meal.imageUri.toUri()) {
                        crossfade(true)
                        placeholder(fallbackRes)
                        error(fallbackRes)
                    }
                } else {
                    ivThumb.setImageResource(fallbackRes)
                }

                itemView.setOnClickListener { onItemClick(meal) }
                btnDelete.setOnClickListener { onDeleteClick(meal) }
            }
        }
    }
}
