package com.example.cookingrecipeui

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.get
import androidx.core.widget.NestedScrollView
import coil.load
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import java.io.File
import java.util.Locale
import kotlin.math.max

class CookingAssistantBottomSheet : BottomSheetDialogFragment(), TextToSpeech.OnInitListener {

    private var activeRecipe: Recipe? = null
    private var currentStepIndex = 0
    private val userMessageHistory = mutableListOf<String>()

    private lateinit var tvCoachRecipeTitle: TextView
    private lateinit var scrollCoachFeed: NestedScrollView
    private lateinit var llCoachChatFeed: LinearLayout
    private lateinit var etCoachQuestion: EditText
    private lateinit var btnToggleVoice: MaterialButton

    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var autoSpeakEnabled = false
    private var lastCoachMessage: String = ""

    private var pendingPhotoFile: File? = null
    private var pendingPhotoUri: Uri? = null

    private val takePictureLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val capturedFile = pendingPhotoFile
            val capturedUri = pendingPhotoUri
            if (success && (capturedFile != null) && (capturedUri != null)) {
                onFoodPhotoCaptured(capturedFile, capturedUri)
            } else {
                Toast.makeText(context, "Camera capture cancelled", Toast.LENGTH_SHORT).show()
            }
        }

    private val requestCameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                launchCamera()
            } else {
                Toast.makeText(context, "Camera permission needed to check cooking", Toast.LENGTH_SHORT).show()
            }
        }

    companion object {
        const val TAG = "CookingAssistantBottomSheet"
        private const val ARG_RECIPE_ID = "ARG_RECIPE_ID"

        fun newInstance(recipeId: String): CookingAssistantBottomSheet {
            return CookingAssistantBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_RECIPE_ID, recipeId)
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        return inflater.inflate(R.layout.bottom_sheet_ai_coach, container, false)
    }

    override fun onStart() {
        super.onStart()
        val dialog = dialog as? BottomSheetDialog ?: return
        val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        bottomSheet?.let { sheet ->
            val behavior = BottomSheetBehavior.from(sheet)
            sheet.layoutParams.height = (resources.displayMetrics.heightPixels * 0.88).toInt()
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
            behavior.skipCollapsed = true
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val recipeId = arguments?.getString(ARG_RECIPE_ID)
        val ctx = requireContext()
        activeRecipe = RecipeRepository.getRecipeById(ctx, recipeId)
            ?: RecipeRepository.getAllRecipes(ctx).firstOrNull()

        tvCoachRecipeTitle = view.findViewById(R.id.tvCoachRecipeTitle)
        scrollCoachFeed = view.findViewById(R.id.scrollCoachFeed)
        llCoachChatFeed = view.findViewById(R.id.llCoachChatFeed)
        etCoachQuestion = view.findViewById(R.id.etCoachQuestion)
        btnToggleVoice = view.findViewById(R.id.btnToggleVoice)

        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseSheet)
        val chipNextStep = view.findViewById<MaterialButton>(R.id.chipNextStep)
        val chipFixProblem = view.findViewById<MaterialButton>(R.id.chipFixProblem)
        val chipReadIngredients = view.findViewById<MaterialButton>(R.id.chipReadIngredients)
        val chipLearnedTips = view.findViewById<MaterialButton>(R.id.chipLearnedTips)
        val chipSubstitute = view.findViewById<MaterialButton>(R.id.chipSubstitute)
        val chipCheckFood = view.findViewById<MaterialButton>(R.id.chipCheckFood)
        val btnSnapFood = view.findViewById<MaterialButton>(R.id.btnSnapFood)
        val btnSend = view.findViewById<ImageButton>(R.id.btnSendCoachMessage)

        val currentTitle = activeRecipe?.title ?: "Cooking Guide"
        tvCoachRecipeTitle.text = getString(R.string.ai_coach_reading_prefix, currentTitle)

        // Week 09: Load default Voice Read-Aloud state from UserPreferencesManager
        autoSpeakEnabled = UserPreferencesManager.isVoiceReadAloudEnabled(ctx)

        // Initialize 100% offline Android TextToSpeech for hands-free step & ingredient read-aloud
        textToSpeech = TextToSpeech(ctx.applicationContext, this)
        updateVoiceToggleUi()

        btnToggleVoice.setOnClickListener {
            autoSpeakEnabled = !autoSpeakEnabled
            UserPreferencesManager.saveVoiceReadAloud(ctx, autoSpeakEnabled)
            updateVoiceToggleUi()
            if (autoSpeakEnabled) {
                Toast.makeText(ctx, "Voice Read-Aloud ON 🔊", Toast.LENGTH_SHORT).show()
                if (lastCoachMessage.isNotBlank()) {
                    speakText(lastCoachMessage)
                }
            } else {
                textToSpeech?.stop()
                Toast.makeText(ctx, "Voice Read-Aloud OFF 🔇", Toast.LENGTH_SHORT).show()
            }
        }

        btnClose.setOnClickListener { dismiss() }

        chipNextStep.setOnClickListener { advanceToNextStep() }

        chipFixProblem.setOnClickListener { handleUserPrompt("Fix a problem") }

        chipReadIngredients.setOnClickListener { handleUserPrompt("Read ingredients") }

        chipLearnedTips.setOnClickListener { handleUserPrompt("What did you learn?") }

        chipSubstitute.setOnClickListener { showIngredientSubstitutions() }

        val openCameraAction = View.OnClickListener { openCameraWithPermissionCheck() }
        chipCheckFood.setOnClickListener(openCameraAction)
        btnSnapFood.setOnClickListener(openCameraAction)

        btnSend.setOnClickListener { submitUserQuestion() }
        etCoachQuestion.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitUserQuestion()
                true
            } else {
                false
            }
        }

        // Post welcome, learned mistake reminders, & Step 1 guidance
        postInitialGuidance()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val langResult = textToSpeech?.setLanguage(Locale.US)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                textToSpeech?.language = Locale.getDefault()
            }
            textToSpeech?.setSpeechRate(1.0f)
            ttsReady = true
        }
    }

    override fun onDestroyView() {
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        ttsReady = false
        super.onDestroyView()
    }

    private fun updateVoiceToggleUi() {
        val ctx = context ?: return
        if (autoSpeakEnabled) {
            btnToggleVoice.text = getString(R.string.btn_voice_on)
            btnToggleVoice.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.secondary_tint))
            btnToggleVoice.strokeColor =
                ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.primary_color))
        } else {
            btnToggleVoice.text = getString(R.string.btn_voice_off)
            btnToggleVoice.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.card_surface))
            btnToggleVoice.strokeColor =
                ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.divider_gray))
        }
    }

    private fun speakText(rawFormattedText: String) {
        if (!ttsReady) {
            Toast.makeText(context, "Voice engine is initializing…", Toast.LENGTH_SHORT).show()
            return
        }
        val clean = CookingMistakeLearner.stripMarkdownForSpeech(rawFormattedText)
        if (clean.isNotBlank()) {
            textToSpeech?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "coach_${System.currentTimeMillis()}")
        }
    }

    private fun openCameraWithPermissionCheck() {
        if (!isAdded) return
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            launchCamera()
        } else {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun postInitialGuidance() {
        val recipe = activeRecipe ?: return
        val stepCount = recipe.steps.size
        val firstStep = recipe.steps.firstOrNull() ?: "Prepare all ingredients and preheat your cookware."
        val learnedRecords = CookingMistakeLearner.getAllRecords(requireContext())
        val proactiveNotice = CookingMistakeLearner.buildProactiveRecipeNotice(learnedRecords, recipe)

        val welcomeMsg = buildString {
            append("👋 Hello! I am your **AI Cooking Coach** (100% offline with self-learning memory & voice read-aloud).\n\n")
            append("We're cooking **${recipe.title}** ($stepCount steps, ${recipe.ingredients.size} ingredients). Tell me any problem (*\"too salty\"*, *\"burning\"*, *\"no fish sauce\"*), ask me to **read steps or ingredients**, or tap **🔊 Listen** on any message!\n\n")
            if (proactiveNotice != null) {
                append("$proactiveNotice\n\n")
            }
            append("✨ **Step 1 of $stepCount:**\n")
            append(firstStep.replace(Regex("^\\d+\\.\\s*"), ""))
            append("\n\n💡 *Chef Tip:* Prep & measure ingredients first (mise en place). Any mistake you report will be **learned & remembered** so I can warn you early next time!")
        }
        addCoachMessage(
            welcomeMsg,
            quickFollowUps = listOf("Read ingredients", "Fix a problem", "What did you learn?", "Next step")
        )
    }

    private fun advanceToNextStep() {
        val recipe = activeRecipe ?: return
        val learnedRecords = CookingMistakeLearner.getAllRecords(requireContext())
        val reply = CookingCoachAiEngine.buildNextStepReply(recipe, currentStepIndex, learnedRecords)
        val nextStepNum = (reply.jumpToStepIndex ?: currentStepIndex) + 1
        if (reply.jumpToStepIndex != null) {
            currentStepIndex = reply.jumpToStepIndex
            addUserMessage("Moving to Step $nextStepNum ➔")
        } else {
            addUserMessage("Finished all steps!")
        }
        addCoachMessage(reply.message, reply.quickFollowUps)
    }

    private fun showIngredientSubstitutions() {
        val recipe = activeRecipe ?: return
        addUserMessage("Need ingredient substitutions 🔄")
        val summary = CookingCoachAiEngine.buildRecipeSubstitutesSummary(recipe)
        addCoachMessage(
            summary,
            quickFollowUps = listOf("Make it Halal", "Make it vegetarian", "No fish sauce", "Read ingredients")
        )
    }

    private fun submitUserQuestion() {
        val query = etCoachQuestion.text.toString().trim()
        if (query.isEmpty()) return
        etCoachQuestion.text.clear()
        handleUserPrompt(query)
    }

    private fun handleUserPrompt(query: String) {
        if (!isAdded) return
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return

        if (trimmed.contains("📷")) {
            openCameraWithPermissionCheck()
            return
        }

        val ctx = requireContext()
        addUserMessage(trimmed)

        // Allow user to reset their learned cooking memory on command
        val lower = trimmed.lowercase(Locale.ROOT)
        if (listOf("clear my memory", "clear memory", "reset memory", "forget my mistakes", "clear learned")
                .any { it in lower }
        ) {
            CookingMistakeLearner.clearAllRecords(ctx)
            addCoachMessage(
                "🧹 **Cooking Memory Cleared!**\n\nI've reset your saved cooking mistakes and preferences. I'll start fresh and learn again whenever you report a problem!",
                quickFollowUps = listOf("Read ingredients", "Read current step", "Fix a problem")
            )
            return
        }

        // 1. Detect & save any cooking mistake or dietary preference so the coach learns from it
        val detectedMistake = CookingMistakeLearner.detectMistakeFromQuery(
            rawQuery = trimmed,
            recipe = activeRecipe,
            currentStepIndex = currentStepIndex
        )
        val savedMistake = detectedMistake?.let { CookingMistakeLearner.recordMistake(ctx, it) }
        val learnedRecords = CookingMistakeLearner.getAllRecords(ctx)

        // 2. Generate tailored chef solution using recipe context + learned history
        val reply = CookingCoachAiEngine.respond(
            rawQuery = trimmed,
            recipe = activeRecipe,
            currentStepIndex = currentStepIndex,
            conversationHistory = userMessageHistory.toList(),
            learnedMistakes = learnedRecords
        )
        userMessageHistory.add(trimmed)
        if (userMessageHistory.size > 20) {
            userMessageHistory.removeAt(0)
        }
        reply.jumpToStepIndex?.let { currentStepIndex = it }

        val finalMessage = if (savedMistake != null) {
            buildString {
                append(reply.message)
                append("\n\n")
                if (savedMistake.count >= 2) {
                    append("🧠 *Habit Learned (${savedMistake.count}×):* I noticed **${savedMistake.displayLabel}** happened ${savedMistake.count} times — I'll now proactively warn you early across your recipes!")
                } else {
                    val stepHint = if (savedMistake.issueType.startsWith("DIETARY_")) {
                        "your recipes"
                    } else {
                        "**${savedMistake.recipeTitle}** (Step ${savedMistake.stepIndex + 1})"
                    }
                    append("🧠 *Saved to Cooking Memory:* Next time you cook $stepHint, I'll remind you early so this doesn't happen again!")
                }
            }
        } else {
            reply.message
        }

        addCoachMessage(finalMessage, reply.quickFollowUps)
    }

    private fun launchCamera() {
        val ctx = requireContext()
        val photoDir = File(ctx.filesDir, "menu_photos").apply { if (!exists()) mkdirs() }
        val photoFile = File(photoDir, "coach_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            ctx,
            "${ctx.applicationContext.packageName}.fileprovider",
            photoFile
        )
        pendingPhotoFile = photoFile
        pendingPhotoUri = uri
        takePictureLauncher.launch(uri)
    }

    private fun onFoodPhotoCaptured(file: File, uri: Uri) {
        val density = resources.displayMetrics.density
        val dp = { v: Int -> (v * density).toInt() }

        // User Photo Bubble
        val photoBubble = MaterialCardView(requireContext()).apply {
            layoutParams = LinearLayout.LayoutParams(
                dp(220),
                dp(160)
            ).apply {
                gravity = Gravity.END
                bottomMargin = dp(12)
            }
            radius = dp(14).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(ContextCompat.getColor(context, R.color.secondary_tint))
            strokeColor = ContextCompat.getColor(context, R.color.primary_color)
            strokeWidth = dp(1)
        }

        val ivPhoto = ImageView(requireContext()).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
            scaleType = ImageView.ScaleType.CENTER_CROP
            load(uri) {
                crossfade(enable = true)
            }
        }
        photoBubble.addView(ivPhoto)
        llCoachChatFeed.addView(photoBubble)
        scrollToBottom()

        // Analyze via offline ML Kit Image Labeler + real pixel color metrics
        runOfflineFoodDiagnosis(file)
    }

    private fun runOfflineFoodDiagnosis(file: File) {
        val metrics = analyzePhotoVisualMetrics(file)
        val inputImage = try {
            InputImage.fromFilePath(requireContext(), Uri.fromFile(file))
        } catch (_: Exception) {
            postPhotoDiagnosisReply(emptyList(), metrics)
            return
        }

        val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
        labeler.process(inputImage)
            .addOnSuccessListener { labels ->
                if (!isAdded) return@addOnSuccessListener
                val pairs = labels.map { it.text to it.confidence }
                postPhotoDiagnosisReply(pairs, metrics)
            }
            .addOnFailureListener {
                if (!isAdded) return@addOnFailureListener
                postPhotoDiagnosisReply(emptyList(), metrics)
            }
    }

    private fun postPhotoDiagnosisReply(
        labelPairs: List<Pair<String, Float>>,
        metrics: PhotoVisualMetrics?,
    ) {
        val ctx = context ?: return
        val reply = CookingCoachAiEngine.diagnoseFoodPhoto(
            labels = labelPairs,
            metrics = metrics,
            recipe = activeRecipe,
            currentStepIndex = currentStepIndex
        )
        val photoMistake = CookingMistakeLearner.detectMistakeFromPhoto(
            metrics = metrics,
            labels = labelPairs,
            recipe = activeRecipe,
            currentStepIndex = currentStepIndex
        )
        val saved = photoMistake?.let { CookingMistakeLearner.recordMistake(ctx, it) }
        val finalMsg = if (saved != null) {
            "${reply.message}\n\n🧠 *Learned from Camera:* I noted high heat / scorching on **Step ${saved.stepIndex + 1}** — next time I'll warn you to lower heat earlier!"
        } else {
            reply.message
        }
        addCoachMessage(finalMsg, reply.quickFollowUps)
    }

    private fun analyzePhotoVisualMetrics(file: File): PhotoVisualMetrics? {
        var bitmap: Bitmap? = null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            val longest = max(bounds.outWidth, bounds.outHeight)
            while (longest / sampleSize > 256) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            bitmap = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null

            val w = bitmap.width
            val h = bitmap.height
            val startX = (w * 0.15f).toInt()
            val endX = (w * 0.85f).toInt().coerceAtLeast(startX + 1)
            val startY = (h * 0.15f).toInt()
            val endY = (h * 0.85f).toInt().coerceAtLeast(startY + 1)
            val step = max(1, minOf(w, h) / 48)

            var total = 0
            var darkChar = 0
            var goldenBrown = 0
            var pale = 0
            var vibrantGreen = 0
            var brightnessSum = 0.0
            val hsv = FloatArray(3)

            var y = startY
            while (y < endY) {
                var x = startX
                while (x < endX) {
                    val pixel = bitmap[x, y]
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    val lum = 0.299 * r + 0.587 * g + 0.114 * b
                    brightnessSum += lum

                    Color.RGBToHSV(r, g, b, hsv)
                    val hue = hsv[0]
                    val sat = hsv[1]
                    val value = hsv[2]

                    if (lum < 48.0) {
                        darkChar++
                    }
                    if (hue in 16f..48f && sat >= 0.30f && value in 0.28f..0.88f && r > g && g >= b) {
                        goldenBrown++
                    }
                    if (lum > 185.0 && sat < 0.22f) {
                        pale++
                    }
                    if (hue in 65f..155f && sat >= 0.28f && value >= 0.22f && g > r && g > b) {
                        vibrantGreen++
                    }
                    total++
                    x += step
                }
                y += step
            }

            if (total == 0) return null
            PhotoVisualMetrics(
                darkCharRatio = darkChar.toFloat() / total,
                goldenBrownRatio = goldenBrown.toFloat() / total,
                paleRatio = pale.toFloat() / total,
                vibrantGreenRatio = vibrantGreen.toFloat() / total,
                avgBrightness = (brightnessSum / total).toFloat()
            )
        } catch (_: Exception) {
            null
        } finally {
            bitmap?.recycle()
        }
    }

    private fun addUserMessage(text: String) {
        val density = resources.displayMetrics.density
        val dp = { v: Int -> (v * density).toInt() }

        val bubble = MaterialCardView(requireContext()).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.END
                bottomMargin = dp(10)
                marginStart = dp(48)
            }
            radius = dp(14).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(ContextCompat.getColor(context, R.color.primary_color))
            strokeWidth = 0
        }

        val tv = TextView(requireContext()).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(context, R.color.white))
            textSize = 14f
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        bubble.addView(tv)
        llCoachChatFeed.addView(bubble)
        scrollToBottom()
    }

    private fun addCoachMessage(
        formattedText: String,
        quickFollowUps: List<String> = emptyList(),
    ) {
        lastCoachMessage = formattedText
        val density = resources.displayMetrics.density
        val dp = { v: Int -> (v * density).toInt() }
        val ctx = requireContext()

        val bubble = MaterialCardView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(12)
            }
            radius = dp(14).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.card_surface))
            strokeColor = ContextCompat.getColor(ctx, R.color.divider_gray)
            strokeWidth = dp(1)
        }

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val headerRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }

        val avatar = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                marginEnd = dp(6)
            }
            setImageResource(R.drawable.ic_sparkle)
        }

        val senderTv = TextView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            text = getString(R.string.coach_sender_name)
            setTextColor(ContextCompat.getColor(ctx, R.color.primary_color))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
        }

        val speakPillBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(ContextCompat.getColor(ctx, R.color.secondary_tint))
        }
        val btnSpeakBubble = TextView(ctx).apply {
            text = getString(R.string.coach_speak_btn)
            setTextColor(ContextCompat.getColor(ctx, R.color.primary_color))
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            background = speakPillBg
            setPadding(dp(8), dp(3), dp(8), dp(3))
            isClickable = true
            isFocusable = true
            setOnClickListener { speakText(formattedText) }
        }

        headerRow.addView(avatar)
        headerRow.addView(senderTv)
        headerRow.addView(btnSpeakBubble)

        val bodyTv = TextView(ctx).apply {
            text = formatRichCoachText(formattedText)
            setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
            textSize = 13.5f
            setLineSpacing(dp(3).toFloat(), 1.0f)
        }

        container.addView(headerRow)
        container.addView(bodyTv)

        if (quickFollowUps.isNotEmpty()) {
            val pillScroll = HorizontalScrollView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(10)
                }
                isHorizontalScrollBarEnabled = false
            }

            val pillRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            val fillColor = ContextCompat.getColor(ctx, R.color.secondary_tint)
            val strokeColorVal = ContextCompat.getColor(ctx, R.color.primary_color)

            quickFollowUps.forEach { suggestion ->
                val pillBg = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(16).toFloat()
                    setColor(fillColor)
                    setStroke(dp(1), strokeColorVal)
                }
                val pillTv = TextView(ctx).apply {
                    text = suggestion
                    setTextColor(strokeColorVal)
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    background = pillBg
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginEnd = dp(8)
                    }
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { handleUserPrompt(suggestion) }
                }
                pillRow.addView(pillTv)
            }

            pillScroll.addView(pillRow)
            container.addView(pillScroll)
        }

        bubble.addView(container)
        llCoachChatFeed.addView(bubble)
        scrollToBottom()

        if (autoSpeakEnabled && ttsReady) {
            speakText(formattedText)
        }
    }

    /**
     * Converts lightweight markdown (**bold** and *italic*) into Android styled spans
     * so chat messages display crisp typography without literal asterisks.
     */
    private fun formatRichCoachText(input: String): CharSequence {
        val builder = SpannableStringBuilder()
        var i = 0
        val n = input.length
        while (i < n) {
            if (i + 1 < n && input[i] == '*' && input[i + 1] == '*') {
                val end = input.indexOf("**", i + 2)
                if (end != -1) {
                    val startSpan = builder.length
                    builder.append(input.substring(i + 2, end))
                    builder.setSpan(
                        StyleSpan(Typeface.BOLD),
                        startSpan,
                        builder.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    i = end + 2
                    continue
                }
            }
            if (input[i] == '*') {
                val end = input.indexOf('*', i + 1)
                if (end != -1 && !input.substring(i + 1, end).contains('\n')) {
                    val startSpan = builder.length
                    builder.append(input.substring(i + 1, end))
                    builder.setSpan(
                        StyleSpan(Typeface.ITALIC),
                        startSpan,
                        builder.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    i = end + 1
                    continue
                }
            }
            builder.append(input[i])
            i++
        }
        return builder
    }

    private fun scrollToBottom() {
        scrollCoachFeed.post {
            scrollCoachFeed.fullScroll(View.FOCUS_DOWN)
        }
    }
}
