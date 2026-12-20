package com.example.cookingrecipeui

import android.content.Context
import android.util.Log
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Hybrid offline on-device LLM manager wrapping Google MediaPipe LLM Inference (`tasks-genai`)
 * for quantized Gemma 3 1B (`gemma3-1b-it-int4.task`).
 *
 * Rules & Guarantees:
 * - Supports self-contained APK bundling: if `assets/models/gemma3-1b-it-int4.task` is bundled
 *   in the APK, [ensureModelFileReady] atomically stream-extracts it to
 *   `context.filesDir/models/gemma3-1b-it-int4.task` once on first launch.
 * - Also loads pre-pushed models directly from `context.filesDir/models/`.
 * - Automatically and gracefully falls back to [CookingCoachAiEngine] when the model file
 *   is absent or unsupported (e.g., on standard emulators) so the app never crashes or hangs.
 */
object LocalGemmaChefEngine {

    private const val TAG = "LocalGemmaChefEngine"
    private const val ASSET_MODEL_DIR = "models"
    private const val MODEL_DIR_NAME = "models"
    private const val MODEL_FILE_NAME = "gemma3-1b-it-int4.task"
    private val GEMMA_CANDIDATES = listOf(
        MODEL_FILE_NAME,
        "gemma-3-1b-it-int4.task"
    )
    private val QWEN_CANDIDATES = listOf(
        "qwen2.5-0.5b-it-q8.task",
        "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
    )
    private val MODEL_FILE_CANDIDATES = GEMMA_CANDIDATES + QWEN_CANDIDATES
    private const val COPY_BUFFER_SIZE = 65_536

    private const val MAX_TOKENS = 768
    private const val TEMPERATURE = 0.4f
    private const val TOP_K = 40

    private const val SYSTEM_ROLE_INSTRUCTION =
        "You are Chef Dianne, a helpful, logical culinary assistant inside an offline cooking app. " +
            "Answer clearly and logically in 2–4 concise paragraphs or bullet points. " +
            "Handle any ingredient substitution, cooking mistake troubleshooting, or general user question logically. " +
            "If the user asks something unrelated to cooking, give a brief, polite, logical answer and smoothly offer help with their active recipe."

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initMutex = Mutex()
    private val inferenceMutex = Mutex()

    @Volatile
    private var llmInference: LlmInference? = null

    @Volatile
    private var loadedModelFileName: String? = null

    @Volatile
    private var isExtractingAsset: Boolean = false

    /**
     * Returns ordered model file candidates for the given user preference mode.
     * Returns an empty list when the user explicitly selected `Offline Rule Coach (Instant)`.
     */
    fun candidatesForMode(mode: String): List<String> {
        return when (mode) {
            UserPreferencesManager.AI_ENGINE_RULE_COACH,
            UserPreferencesManager.AI_ENGINE_CUSTOM_API -> emptyList()
            UserPreferencesManager.AI_ENGINE_GEMMA -> GEMMA_CANDIDATES
            UserPreferencesManager.AI_ENGINE_QWEN -> QWEN_CANDIDATES
            else -> MODEL_FILE_CANDIDATES
        }
    }

    /**
     * Locates an already-extracted offline LLM `.task` file inside `context.filesDir/models/`
     * matching the user's selected Offline AI Engine preference.
     */
    fun findModelFile(
        context: Context,
        candidates: List<String> = candidatesForMode(UserPreferencesManager.getAiEngineMode(context))
    ): File? {
        if (candidates.isEmpty()) return null
        val modelsDir = File(context.filesDir, MODEL_DIR_NAME)
        if (!modelsDir.exists() || !modelsDir.isDirectory) return null
        return candidates
            .map { File(modelsDir, it) }
            .firstOrNull { it.exists() && it.isFile && it.length() > 0L }
    }

    /**
     * Checks whether a supported offline LLM `.task` model file is bundled inside `assets/models/`
     * matching the user's selected Offline AI Engine preference.
     */
    fun findBundledAssetModelName(
        context: Context,
        candidates: List<String> = candidatesForMode(UserPreferencesManager.getAiEngineMode(context))
    ): String? {
        if (candidates.isEmpty()) return null
        return try {
            val bundledFiles = context.assets.list(ASSET_MODEL_DIR) ?: return null
            candidates.firstOrNull { candidate -> bundledFiles.contains(candidate) }
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to list assets/$ASSET_MODEL_DIR", t)
            null
        }
    }

    /**
     * Returns a concise status line for `ProfileActivity` showing which offline AI models
     * are available on this device/APK.
     */
    fun getAvailableModelsSummary(context: Context): String {
        val hasQwen = findModelFile(context, QWEN_CANDIDATES) != null ||
            findBundledAssetModelName(context, QWEN_CANDIDATES) != null
        val hasGemma = findModelFile(context, GEMMA_CANDIDATES) != null ||
            findBundledAssetModelName(context, GEMMA_CANDIDATES) != null

        val parts = mutableListOf<String>()
        if (hasQwen) parts.add("Built-in LLM ✅")
        if (hasGemma) parts.add("Gemma 3 1B ✅") else parts.add("Gemma 3 1B (not installed)")
        parts.add("Rule Coach ✅")
        return "Available offline: ${parts.joinToString("  •  ")}"
    }

    /**
     * Ensures the offline LLM `.task` file matching the user's selected AI engine mode is
     * present in `context.filesDir/models/`.
     * - Returns immediately if already extracted on a previous launch.
     * - If bundled inside `assets/models/`, stream-copies with a 64 KB buffer to a `.tmp` file
     *   and atomically renames it once complete so partial/corrupted files never occur.
     * - Returns `null` if Rule Coach mode is selected or model is absent from both storage and assets.
     */
    fun ensureModelFileReady(
        context: Context,
        onStatusUpdate: ((String) -> Unit)? = null
    ): File? {
        val candidates = candidatesForMode(UserPreferencesManager.getAiEngineMode(context))
        if (candidates.isEmpty()) return null

        findModelFile(context, candidates)?.let { existing ->
            return existing
        }

        val bundledAssetName = findBundledAssetModelName(context, candidates) ?: return null
        val modelsDir = File(context.filesDir, MODEL_DIR_NAME)
        val targetFile = File(modelsDir, bundledAssetName)
        val tmpFile = File(modelsDir, "$bundledAssetName.tmp")
        val modelLabel = displayLabelForFileName(bundledAssetName)

        return try {
            isExtractingAsset = true
            onStatusUpdate?.invoke("Preparing $modelLabel (first-time setup)…")
            if (!modelsDir.exists()) {
                modelsDir.mkdirs()
            }
            if (tmpFile.exists()) {
                tmpFile.delete()
            }

            context.assets.open("$ASSET_MODEL_DIR/$bundledAssetName").use { input ->
                tmpFile.outputStream().use { output ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    while (true) {
                        val bytesRead = input.read(buffer)
                        if (bytesRead <= 0) break
                        output.write(buffer, 0, bytesRead)
                    }
                    output.flush()
                }
            }

            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (tmpFile.renameTo(targetFile) && targetFile.exists() && targetFile.length() > 0L) {
                Log.i(TAG, "Extracted bundled $bundledAssetName to ${targetFile.absolutePath}")
                targetFile
            } else {
                Log.w(TAG, "Failed to finalize extracted model file ${targetFile.absolutePath}")
                tmpFile.delete()
                null
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to extract bundled asset $ASSET_MODEL_DIR/$bundledAssetName", t)
            tmpFile.delete()
            null
        } finally {
            isExtractingAsset = false
        }
    }

    /**
     * Returns `true` if a supported `.task` model file is available either in internal storage
     * (`filesDir/models/`) or bundled inside APK `assets/models/`.
     */
    fun isModelAvailable(context: Context): Boolean {
        return findModelFile(context) != null || findBundledAssetModelName(context) != null
    }

    /**
     * Returns `true` if any offline LLM `.task` model is available on-device for offline PDF
     * cookbook extraction (respects explicit `AI_ENGINE_RULE_COACH` low-RAM opt-out).
     */
    fun isOfflinePdfAiAvailable(context: Context): Boolean {
        val mode = UserPreferencesManager.getAiEngineMode(context)
        if (mode == UserPreferencesManager.AI_ENGINE_RULE_COACH) return false
        val candidates = candidatesForMode(mode).ifEmpty { MODEL_FILE_CANDIDATES }
        return findModelFile(context, candidates) != null || findBundledAssetModelName(context, candidates) != null
    }

    /**
     * Returns `true` while a bundled `.task` asset is currently being extracted on first launch.
     */
    fun isPreparingModel(): Boolean = isExtractingAsset

    /**
     * Returns `true` when MediaPipe `LlmInference` is initialized and ready for offline generation.
     */
    fun isReady(): Boolean = llmInference != null

    /**
     * Human-readable ready status badge matching whichever on-device model is active.
     */
    fun getReadyBadgeText(): String {
        val label = displayLabelForFileName(loadedModelFileName)
        return "$label Ready 🧠"
    }

    private fun displayLabelForFileName(fileName: String?): String {
        val lower = fileName.orEmpty().lowercase()
        return when {
            lower.contains("qwen") -> "Offline AI Chef"
            else -> "Offline Gemma 3 1B"
        }
    }

    private fun isChatMlModel(fileName: String?): Boolean {
        return fileName.orEmpty().lowercase().contains("qwen")
    }

    /**
     * Initializes MediaPipe `LlmInference` asynchronously on `Dispatchers.IO` (extracting any
     * bundled `.task` model from `assets/models/` first on first launch) and invokes
     * [onStatusUpdate] / [onReady] on the Main thread.
     */
    fun initializeAsync(
        context: Context,
        onStatusUpdate: ((String) -> Unit)? = null,
        onReady: ((Boolean) -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        engineScope.launch {
            if (isExtractingAsset && onStatusUpdate != null) {
                withContext(Dispatchers.Main) {
                    onStatusUpdate("Preparing Offline AI…")
                }
            }
            val ready = initialize(
                context = appContext,
                onStatusUpdate = onStatusUpdate?.let { callback ->
                    { status ->
                        engineScope.launch(Dispatchers.Main) {
                            callback(status)
                        }
                    }
                }
            )
            if (onReady != null) {
                withContext(Dispatchers.Main) {
                    onReady(ready)
                }
            }
        }
    }

    /**
     * Called when the user changes their Offline AI Chef Engine preference in `ProfileActivity`.
     * Closes an incompatible loaded LLM (or frees RAM for Rule Coach mode) and pre-warms the new engine.
     */
    fun onEnginePreferenceChanged(context: Context) {
        val appContext = context.applicationContext
        engineScope.launch {
            val selectedMode = UserPreferencesManager.getAiEngineMode(appContext)
            val allowedCandidates = candidatesForMode(selectedMode)
            initMutex.withLock {
                val currentFile = loadedModelFileName
                if (llmInference != null && (allowedCandidates.isEmpty() || currentFile !in allowedCandidates)) {
                    close()
                }
            }
            if (allowedCandidates.isNotEmpty()) {
                initialize(appContext)
            }
        }
    }

    /**
     * Suspend initializer safe to call from coroutines; guarded by [initMutex].
     */
    suspend fun initialize(
        context: Context,
        onStatusUpdate: ((String) -> Unit)? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val selectedMode = UserPreferencesManager.getAiEngineMode(context)
        val allowedCandidates = candidatesForMode(selectedMode)
        if (allowedCandidates.isEmpty()) {
            initMutex.withLock {
                if (llmInference != null) close()
            }
            return@withContext false
        }

        if (llmInference != null && loadedModelFileName in allowedCandidates) {
            return@withContext true
        }

        initMutex.withLock {
            if (llmInference != null && loadedModelFileName in allowedCandidates) {
                return@withContext true
            }
            if (llmInference != null) {
                close()
            }

            val modelFile = ensureModelFileReady(context, onStatusUpdate) ?: return@withLock false
            val modelLabel = displayLabelForFileName(modelFile.name)
            return@withLock try {
                onStatusUpdate?.invoke("Loading $modelLabel…")
                val options = LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(modelFile.absolutePath)
                    .setMaxTokens(MAX_TOKENS)
                    .setMaxTopK(TOP_K)
                    .build()

                llmInference = LlmInference.createFromOptions(context.applicationContext, options)
                loadedModelFileName = modelFile.name
                Log.i(TAG, "$modelLabel loaded from ${modelFile.absolutePath}")
                true
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to initialize MediaPipe $modelLabel; falling back to rule coach.", t)
                llmInference = null
                loadedModelFileName = null
                false
            }
        }
    }

    /**
     * Builds an instruction-formatted prompt combining Chef Dianne's role instructions,
     * active recipe context, user's dietary preference, past cooking mistakes, and user query.
     * Supports Gemma turn markers (`useChatMl = false`) and Qwen ChatML markers (`useChatMl = true`).
     */
    fun buildChefPrompt(
        userQuery: String,
        recipe: Recipe?,
        currentStepIndex: Int,
        dietaryMode: String = UserPreferencesManager.DEFAULT_DIETARY_MODE,
        learnedMistakes: List<CookingMistakeRecord> = emptyList(),
        useChatMl: Boolean = false,
        responseLanguageLabel: String = "English"
    ): String {
        val cleanQuery = userQuery.trim()
        val recipeBlock = if (recipe != null) {
            val ingredientsText = recipe.ingredients
                .take(12)
                .joinToString(", ") { it.trim() }
                .ifBlank { "Not listed" }

            val totalSteps = recipe.steps.size
            val safeStepIdx = if (totalSteps > 0) currentStepIndex.coerceIn(0, totalSteps - 1) else 0
            val stepsText = recipe.steps
                .take(10)
                .mapIndexed { idx, step ->
                    val clean = step.replace(Regex("^\\d+\\.\\s*"), "").trim()
                    val marker = if (idx == safeStepIdx) " [ACTIVE STEP]" else ""
                    "${idx + 1}. $clean$marker"
                }
                .joinToString("\n")
                .ifBlank { "No steps listed." }

            buildString {
                appendLine("Dish: ${recipe.title}")
                appendLine("Category: ${recipe.category} | Prep Time: ${recipe.prepTime} | Calories: ${recipe.calories}")
                appendLine("User Dietary Preference: $dietaryMode")
                appendLine("Ingredients: $ingredientsText")
                appendLine("Steps (Active Step ${safeStepIdx + 1} of ${totalSteps.coerceAtLeast(1)}):")
                append(stepsText)
            }
        } else {
            "No specific recipe open. User Dietary Preference: $dietaryMode."
        }

        val relevantMistakes = learnedMistakes
            .filter { recipe == null || it.recipeId == recipe.id || it.count >= 2 || it.issueType.startsWith("DIETARY_") }
            .take(4)

        val mistakesBlock = if (relevantMistakes.isNotEmpty()) {
            relevantMistakes.joinToString("\n") { record ->
                "- ${record.displayLabel} (${record.count}x on ${record.recipeTitle}): ${record.preventionTip}"
            }
        } else {
            "None recorded yet."
        }

        val langDirective = "Respond in ${responseLanguageLabel.ifBlank { "English" }}."

        return if (useChatMl) {
            buildString {
                append("<|im_start|>system\n")
                append(SYSTEM_ROLE_INSTRUCTION)
                append(" ")
                append(langDirective)
                append("\n\nActive Recipe & User Context:\n")
                append(recipeBlock)
                append("\n\nPast Recorded Cooking Mistakes:\n")
                append(mistakesBlock)
                append("<|im_end|>\n<|im_start|>user\n")
                append(cleanQuery)
                append("<|im_end|>\n<|im_start|>assistant\n")
            }
        } else {
            buildString {
                append("<start_of_turn>user\n")
                append(SYSTEM_ROLE_INSTRUCTION)
                append(" ")
                append(langDirective)
                append("\n\n")
                append("Active Recipe & User Context:\n")
                append(recipeBlock)
                append("\n\n")
                append("Past Recorded Cooking Mistakes:\n")
                append(mistakesBlock)
                append("\n\n")
                append("User Question: ")
                append(cleanQuery)
                append("<end_of_turn>\n<start_of_turn>model\n")
            }
        }
    }

    /**
     * Hybrid offline reply generator:
     * - If MediaPipe on-device LLM is initialized (or model file is present and loads cleanly),
     *   runs inference on `Dispatchers.IO` with temperature `0.4f` and topK `40` and appends
     *   the active offline model footer.
     * - Otherwise (missing model file, emulator, or runtime error), seamlessly falls back to
     *   [CookingCoachAiEngine.respond] with zero crashes.
     */
    suspend fun generateReply(
        context: Context,
        rawQuery: String,
        recipe: Recipe?,
        currentStepIndex: Int,
        conversationHistory: List<String> = emptyList(),
        learnedMistakes: List<CookingMistakeRecord> = emptyList(),
        fallbackOverride: (() -> CoachReply)? = null
    ): CoachReply {
        val appContext = context.applicationContext
        val selectedMode = UserPreferencesManager.getAiEngineMode(appContext)

        // 1. Optional Bring-Your-Own-Key Cloud AI API mode (with automatic offline fallback)
        if (selectedMode == UserPreferencesManager.AI_ENGINE_CUSTOM_API) {
            if (UserPreferencesManager.hasCustomApiKey(appContext)) {
                val cloudResult = CloudAiChefClient.generateReply(
                    context = appContext,
                    userQuery = rawQuery,
                    recipe = recipe,
                    currentStepIndex = currentStepIndex,
                    learnedMistakes = learnedMistakes
                )
                val cloudText = cloudResult.getOrNull()?.trim()
                if (!cloudText.isNullOrBlank()) {
                    val detectedStepJump = detectStepJump(rawQuery, recipe, currentStepIndex)
                    return CoachReply(
                        message = cloudText,
                        jumpToStepIndex = detectedStepJump,
                        quickFollowUps = listOf("Next step", "Fix a problem", "Read ingredients", "Check my cooking 📷")
                    )
                }
                Log.w(TAG, "Custom Cloud AI API failed; falling back to offline coach.", cloudResult.exceptionOrNull())
            }
            return withContext(Dispatchers.Default) {
                fallbackOverride?.invoke() ?: CookingCoachAiEngine.respond(
                    rawQuery = rawQuery,
                    recipe = recipe,
                    currentStepIndex = currentStepIndex,
                    conversationHistory = conversationHistory,
                    learnedMistakes = learnedMistakes
                )
            }
        }

        // 2. Offline On-Device LLM mode (Auto / Built-in LLM / Gemma 3 1B)
        val allowedCandidates = candidatesForMode(selectedMode)

        if (allowedCandidates.isNotEmpty()) {
            if ((llmInference == null || loadedModelFileName !in allowedCandidates) && isModelAvailable(appContext)) {
                initialize(appContext)
            }
        }

        val engine = if (allowedCandidates.isNotEmpty() && loadedModelFileName in allowedCandidates) {
            llmInference
        } else {
            null
        }
        if (engine != null) {
            val dietaryMode = UserPreferencesManager.getDietaryMode(appContext)
            val languageLabel = UserPreferencesManager.getAppLanguageLabel(appContext)
            val useChatMl = isChatMlModel(loadedModelFileName)
            val fullPrompt = buildChefPrompt(
                userQuery = rawQuery,
                recipe = recipe,
                currentStepIndex = currentStepIndex,
                dietaryMode = dietaryMode,
                learnedMistakes = learnedMistakes,
                useChatMl = useChatMl,
                responseLanguageLabel = languageLabel
            )

            val llmResult = withContext(Dispatchers.IO) {
                inferenceMutex.withLock {
                    try {
                        val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
                            .setTemperature(TEMPERATURE)
                            .setTopK(TOP_K)
                            .build()

                        LlmInferenceSession.createFromOptions(engine, sessionOptions).use { session ->
                            session.addQueryChunk(fullPrompt)
                            session.generateResponse()
                        }
                    } catch (sessionError: Throwable) {
                        Log.w(TAG, "LlmInferenceSession failed; retrying via LlmInference.generateResponse()", sessionError)
                        try {
                            engine.generateResponse(fullPrompt)
                        } catch (directError: Throwable) {
                            Log.w(TAG, "Direct LlmInference generation failed; falling back to rule coach.", directError)
                            null
                        }
                    }
                }
            }

            val cleaned = llmResult
                ?.replace("<end_of_turn>", "")
                ?.replace("<|im_end|>", "")
                ?.replace("\\n", "\n")
                ?.trim()

            if (!cleaned.isNullOrBlank()) {
                val detectedStepJump = detectStepJump(rawQuery, recipe, currentStepIndex)
                return CoachReply(
                    message = cleaned,
                    jumpToStepIndex = detectedStepJump,
                    quickFollowUps = listOf("Next step", "Fix a problem", "Read ingredients", "Check my cooking 📷")
                )
            }
        }

        // Seamless offline fallback to deterministic CookingCoachAiEngine
        return withContext(Dispatchers.Default) {
            fallbackOverride?.invoke() ?: CookingCoachAiEngine.respond(
                rawQuery = rawQuery,
                recipe = recipe,
                currentStepIndex = currentStepIndex,
                conversationHistory = conversationHistory,
                learnedMistakes = learnedMistakes
            )
        }
    }

    /**
     * Builds a Global AI Chef prompt for ExploreMenuActivity (no single Recipe ID required).
     * Encourages structured dish output (Title, Category, Prep Time, Calories, Ingredients, Steps)
     * so the user can save the AI dish directly into RecipeRepository with one tap.
     */
    fun buildGlobalChefPrompt(
        userQuery: String,
        dietaryMode: String = UserPreferencesManager.DEFAULT_DIETARY_MODE,
        availableMenuTitles: List<String> = emptyList(),
        useChatMl: Boolean = false,
        selectedCountry: String = "All",
        existingCategories: List<String> = RecipeRepository.DEFAULT_CATEGORIES,
        responseLanguageLabel: String = "English"
    ): String {
        val cleanQuery = userQuery.trim()
        val menuSummary = availableMenuTitles
            .take(10)
            .joinToString(", ")
            .ifBlank { "No saved dishes yet" }
        val categoryList = existingCategories.joinToString(", ")
        val countryLine = if (selectedCountry.isNotBlank() && !selectedCountry.equals("All", ignoreCase = true)) {
            "Preferred Country/Cuisine: $selectedCountry (honor this country unless the user explicitly asks for another)."
        } else {
            "Country/Cuisine: Match whatever country or cuisine the user asks for."
        }
        val langLine = "Write the dish description, ingredients, and cooking steps in ${responseLanguageLabel.ifBlank { "English" }} (keep the exact English field headers Title:, Category:, Country:, Prep Time:, Calories:, Ingredients:, Steps:)."

        val globalInstruction =
            "You are Chef Dianne, a global AI menu assistant inside an offline cooking app. " +
                "Always respect the user's dietary preference ($dietaryMode), exact requested dish name, and country. " +
                "$countryLine $langLine " +
                "Check these existing categories FIRST: [$categoryList]. Reuse an exact existing category if it fits; " +
                "otherwise output one clean 1-2 word new category name. " +
                "Suggest one clear, practical dish using this exact compact structure:\n" +
                "Title: <Dish Name>\n" +
                "Category: <Existing Category or Clean New Category>\n" +
                "Country: <Origin Country>\n" +
                "Prep Time: <e.g. 15 Mins>\n" +
                "Calories: <e.g. 420 kcal>\n" +
                "Ingredients:\n- <item 1>\n- <item 2>\n- <item 3>\n" +
                "Steps:\n1. <step 1>\n2. <step 2>\n3. <step 3>"

        return if (useChatMl) {
            buildString {
                append("<|im_start|>system\n")
                append(globalInstruction)
                append("\nUser Dietary Preference: ")
                append(dietaryMode)
                append("\nExisting Cookbook Dishes: ")
                append(menuSummary)
                append("<|im_end|>\n<|im_start|>user\n")
                append(cleanQuery)
                append("<|im_end|>\n<|im_start|>assistant\n")
            }
        } else {
            buildString {
                append("<start_of_turn>user\n")
                append(globalInstruction)
                append("\n\nUser Dietary Preference: ")
                append(dietaryMode)
                append("\nExisting Cookbook Dishes: ")
                append(menuSummary)
                append("\n\nUser Request: ")
                append(cleanQuery)
                append("<end_of_turn>\n<start_of_turn>model\n")
            }
        }
    }

    /**
     * Global AI Chef generator for ExploreMenuActivity (works without a specific active Recipe).
     * Uses Custom Cloud API if selected, else On-Device MediaPipe LLM (Gemma 3 1B / Qwen 2.5),
     * with seamless automatic fallback to offline deterministic suggestions + CookingCoachAiEngine.
     */
    suspend fun generateGlobalReply(
        context: Context,
        rawQuery: String,
        availableRecipes: List<Recipe> = emptyList(),
        selectedCountry: String = "All"
    ): CoachReply {
        val appContext = context.applicationContext
        val selectedMode = UserPreferencesManager.getAiEngineMode(appContext)
        val dietaryMode = UserPreferencesManager.getDietaryMode(appContext)
        val titles = availableRecipes.map { it.title }
        val existingCategories = RecipeRepository.getAllCategories(appContext)

        // 1. Optional Custom Cloud AI API mode
        if (selectedMode == UserPreferencesManager.AI_ENGINE_CUSTOM_API &&
            UserPreferencesManager.hasCustomApiKey(appContext)
        ) {
            val countryNote = if (selectedCountry.isNotBlank() && !selectedCountry.equals("All", ignoreCase = true)) {
                " Preferred country/cuisine: $selectedCountry."
            } else {
                ""
            }
            val structuredQuery =
                "$rawQuery$countryNote\n\nCheck existing categories first: ${existingCategories.joinToString(", ")}. " +
                    "Format your suggestion clearly with Title:, Category:, Country:, Prep Time:, Calories:, Ingredients: (bullet list), and Steps: (numbered list)."
            val cloudResult = CloudAiChefClient.generateReply(
                context = appContext,
                userQuery = structuredQuery,
                recipe = null,
                currentStepIndex = 0,
                learnedMistakes = emptyList()
            )
            val cloudText = cloudResult.getOrNull()?.trim()
            if (!cloudText.isNullOrBlank()) {
                return CoachReply(
                    message = cloudText,
                    quickFollowUps = listOf("Create a quick 15-min recipe", "Healthy meal idea")
                )
            }
            Log.w(TAG, "Custom Cloud AI API failed in global mode; falling back offline.", cloudResult.exceptionOrNull())
        }

        // 2. Offline On-Device MediaPipe LLM mode
        val allowedCandidates = candidatesForMode(selectedMode)
        if (allowedCandidates.isNotEmpty()) {
            if ((llmInference == null || loadedModelFileName !in allowedCandidates) && isModelAvailable(appContext)) {
                initialize(appContext)
            }
        }

        val engine = if (allowedCandidates.isNotEmpty() && loadedModelFileName in allowedCandidates) {
            llmInference
        } else {
            null
        }

        if (engine != null) {
            val useChatMl = isChatMlModel(loadedModelFileName)
            val languageLabel = UserPreferencesManager.getAppLanguageLabel(appContext)
            val fullPrompt = buildGlobalChefPrompt(
                userQuery = rawQuery,
                dietaryMode = dietaryMode,
                availableMenuTitles = titles,
                useChatMl = useChatMl,
                selectedCountry = selectedCountry,
                existingCategories = existingCategories,
                responseLanguageLabel = languageLabel
            )

            val llmResult = withContext(Dispatchers.IO) {
                inferenceMutex.withLock {
                    try {
                        val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
                            .setTemperature(TEMPERATURE)
                            .setTopK(TOP_K)
                            .build()

                        LlmInferenceSession.createFromOptions(engine, sessionOptions).use { session ->
                            session.addQueryChunk(fullPrompt)
                            session.generateResponse()
                        }
                    } catch (sessionError: Throwable) {
                        Log.w(TAG, "Global LlmInferenceSession failed; retrying direct call.", sessionError)
                        try {
                            engine.generateResponse(fullPrompt)
                        } catch (directError: Throwable) {
                            Log.w(TAG, "Global direct LlmInference failed; falling back offline.", directError)
                            null
                        }
                    }
                }
            }

            val cleaned = llmResult
                ?.replace("<end_of_turn>", "")
                ?.replace("<|im_end|>", "")
                ?.replace("\\n", "\n")
                ?.trim()

            if (!cleaned.isNullOrBlank()) {
                return CoachReply(
                    message = cleaned,
                    quickFollowUps = listOf("Suggest dinner from my fridge", "Create a quick 15-min recipe", "Healthy meal idea")
                )
            }
        }

        // 3. Seamless offline fallback (structured recipe suggestion or CookingCoachAiEngine)
        return withContext(Dispatchers.Default) {
            generateOfflineGlobalFallback(rawQuery, dietaryMode)
        }
    }

    /**
     * Deterministic offline fallback for Global AI Menu queries when no LLM `.task` model
     * is loaded or Rule Coach mode is selected.
     */
    fun generateOfflineGlobalFallback(rawQuery: String, dietaryMode: String): CoachReply {
        val q = rawQuery.lowercase()
        val isVegetarian = dietaryMode.equals("Vegetarian", ignoreCase = true)
        val isHalal = dietaryMode.equals("Halal", ignoreCase = true)

        val isCookingTrouble = listOf("salty", "spicy", "burnt", "watery", "substitute", "swap", "no ", "raw")
            .any { q.contains(it) }
        if (isCookingTrouble) {
            return CookingCoachAiEngine.respond(
                rawQuery = rawQuery,
                recipe = null,
                currentStepIndex = 0
            )
        }

        val message = when {
            q.contains("15") || q.contains("quick") || q.contains("fast") -> {
                if (isVegetarian) {
                    """
                    Title: 15-Minute Garlic Sesame Tofu Stir-Fry
                    Category: Asian
                    Prep Time: 15 Mins
                    Calories: 360 kcal
                    Ingredients:
                    - 250g firm tofu, cubed
                    - 2 cups baby spinach or broccoli florets
                    - 2 cloves garlic, minced
                    - 2 tbsp soy sauce & 1 tsp sesame oil
                    - 1 cup warm steamed jasmine rice
                    Steps:
                    1. Pan-sear tofu cubes in sesame oil over medium-high heat for 5 minutes until golden.
                    2. Add minced garlic and greens, tossing quickly for 3 minutes until crisp-tender.
                    3. Drizzle soy sauce, toss to glaze, and serve hot over steamed rice.
                    """.trimIndent()
                } else {
                    """
                    Title: 15-Minute Honey Garlic Chicken Skillet
                    Category: Asian
                    Prep Time: 15 Mins
                    Calories: 430 kcal
                    Ingredients:
                    - 250g chicken breast strips${if (isHalal) " (Halal)" else ""}
                    - 3 cloves garlic, minced
                    - 2 tbsp honey & 2 tbsp soy sauce
                    - 1 cup steamed broccoli florets
                    - 1 tbsp olive oil & sesame seeds
                    Steps:
                    1. Sear seasoned chicken strips in hot oil for 6 minutes until browned and cooked through.
                    2. Stir in garlic, honey, and soy sauce, simmering 2 minutes until glossy.
                    3. Toss with broccoli and garnish with toasted sesame seeds before serving.
                    """.trimIndent()
                }
            }
            q.contains("healthy") || q.contains("salad") || q.contains("diet") || q.contains("light") -> {
                if (isVegetarian) {
                    """
                    Title: Mediterranean Quinoa & Avocado Glow Bowl
                    Category: Healthy
                    Prep Time: 20 Mins
                    Calories: 380 kcal
                    Ingredients:
                    - 1 cup cooked quinoa
                    - 1/2 cup roasted chickpeas
                    - 1 ripe avocado, sliced
                    - 1 cup cherry tomatoes & cucumber
                    - 2 tbsp lemon olive oil dressing
                    Steps:
                    1. Fluff warm quinoa into a wide serving bowl.
                    2. Top neatly with roasted chickpeas, sliced avocado, tomatoes, and cucumber.
                    3. Drizzle lemon olive oil dressing, season with cracked pepper, and serve fresh.
                    """.trimIndent()
                } else {
                    """
                    Title: Lemon Herb Grilled Salmon & Quinoa Bowl
                    Category: Healthy
                    Prep Time: 20 Mins
                    Calories: 440 kcal
                    Ingredients:
                    - 180g fresh salmon fillet
                    - 1 cup cooked quinoa
                    - 1 cup baby spinach & cherry tomatoes
                    - 1/2 avocado, sliced
                    - 1 tbsp lemon juice & olive oil
                    Steps:
                    1. Season salmon with lemon zest, herbs, salt, and pepper, then pan-grill 4 minutes per side.
                    2. Arrange warm quinoa, spinach, cherry tomatoes, and avocado in a bowl.
                    3. Flake or place salmon on top and finish with fresh lemon juice.
                    """.trimIndent()
                }
            }
            q.contains("breakfast") || q.contains("morning") -> {
                """
                Title: Fluffy Herb Omelette & Avocado Toast
                Category: Breakfast
                Prep Time: 12 Mins
                Calories: 350 kcal
                Ingredients:
                - 2 large eggs
                - 2 slices whole-grain sourdough bread
                - 1/2 ripe avocado, mashed
                - 1 tbsp chopped chives & cherry tomatoes
                - Pinch of salt, pepper & olive oil
                Steps:
                1. Toast sourdough slices until crisp and spread mashed avocado with lemon and salt.
                2. Whisk eggs with herbs and cook gently in an oiled pan for 3 minutes until soft-set.
                3. Serve the folded omelette alongside avocado toast and cherry tomatoes.
                """.trimIndent()
            }
            else -> {
                if (isVegetarian) {
                    """
                    Title: Fridge-Clear Veggie Fried Rice Bowl
                    Category: Asian
                    Prep Time: 18 Mins
                    Calories: 410 kcal
                    Ingredients:
                    - 2 cups day-old cooked rice
                    - 1 cup mixed fridge vegetables (carrots, peas, bell pepper)
                    - 2 eggs or 150g cubed tofu
                    - 2 cloves garlic & 2 tbsp soy sauce
                    - 1 tbsp neutral oil & spring onions
                    Steps:
                    1. Heat oil in a wok or skillet and sauté garlic and diced fridge veggies for 3 minutes.
                    2. Scramble eggs or sear tofu on one side, then add rice and toss on high heat.
                    3. Season with soy sauce and pepper, toss 2 minutes, and finish with spring onions.
                    """.trimIndent()
                } else {
                    """
                    Title: Creamy One-Pan Garlic Butter Chicken Pasta
                    Category: Western
                    Prep Time: 22 Mins
                    Calories: 510 kcal
                    Ingredients:
                    - 200g pasta (penne or spaghetti)
                    - 200g diced chicken breast${if (isHalal) " (Halal)" else ""}
                    - 3 cloves garlic & 2 tbsp butter
                    - 1/2 cup milk or cooking cream & parmesan
                    - 1 cup spinach or pantry veggies
                    Steps:
                    1. Boil pasta in salted water until al dente, reserving 1/4 cup pasta water.
                    2. Sear chicken in garlic butter until golden, then stir in spinach and milk/cream.
                    3. Toss drained pasta into the sauce with parmesan and pasta water until silky.
                    """.trimIndent()
                }
            }
        }

        return CoachReply(
            message = message,
            quickFollowUps = listOf("Suggest dinner from my fridge", "Create a quick 15-min recipe", "Healthy meal idea")
        )
    }

    /**
     * Extracts an optional `Image Search:` keyword hint emitted by Gemini/LLM for accurate photo lookup.
     */
    fun extractImageSearchHint(aiText: String): String? {
        for (line in aiText.lines()) {
            val clean = line.trim()
                .replace("**", "")
                .replace("__", "")
                .replace(Regex("^#+\\s*"), "")
                .trim()
            val match = Regex("^(?:Image\\s*Search|Photo\\s*Query|Photo\\s*Keywords?)\\s*[:\\-]\\s*(.+)$", RegexOption.IGNORE_CASE)
                .find(clean)
            val value = match?.groupValues?.getOrNull(1)?.trim()
            if (!value.isNullOrBlank()) {
                return value.trim('"', '\'', '.', ' ')
            }
        }
        return null
    }

    /**
     * Parses a Global AI Chef reply into a validated, saveable [Recipe] object with `isSaved = true`.
     * Handles markdown headings (`### Dish Title: ...`), multi-line titles (`### Dish Title\n...`),
     * validates against placeholder titles like `"Title"`, and resolves accurate category & origin.
     */
    fun parseAiSuggestionToRecipe(
        aiText: String,
        fallbackPrompt: String,
        dietaryMode: String = UserPreferencesManager.DEFAULT_DIETARY_MODE,
        chefName: String = "AI Chef Dianne",
        existingCategories: List<String> = RecipeRepository.DEFAULT_CATEGORIES
    ): Recipe {
        val lines = aiText.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }

        fun stripMarkdown(raw: String): String {
            return raw.replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .replace(Regex("^#+\\s*"), "")
                .trim()
        }

        val genericTitlePlaceholders = setOf(
            "title", "dish title", "recipe title", "recipe name", "dish name",
            "dish", "recipe", "name", "ingredients", "steps", "instructions",
            "directions", "category", "cuisine", "country", "prep time", "calories"
        )

        fun isPlaceholderOrChatter(candidate: String): Boolean {
            val lower = candidate.lowercase().trim(':', '-', ' ', '.', '!')
            if (lower.length < 3 || lower in genericTitlePlaceholders) return true
            val chatterPrefixes = listOf(
                "here is", "here's", "sure!", "sure,", "of course", "certainly",
                "great choice", "this recipe", "enjoy your", "note:", "tip:", "serving"
            )
            return chatterPrefixes.any { lower.startsWith(it) }
        }

        fun extractLabeledField(vararg labels: String): String? {
            // Sort longest labels first so "Dish Title" is checked before "Dish"
            val sortedLabels = labels.sortedByDescending { it.length }
            for (i in lines.indices) {
                val clean = stripMarkdown(lines[i])
                for (label in sortedLabels) {
                    val exactHeader = Regex("^${Regex.escape(label)}\\s*[:\\-]?\\s*$", RegexOption.IGNORE_CASE)
                    if (exactHeader.matches(clean)) {
                        // Value is on the next non-empty line (e.g., "### Dish Title\nChinese Pork Dumplings")
                        val nextLine = lines.getOrNull(i + 1)?.let { stripMarkdown(it) }
                        if (!nextLine.isNullOrBlank() && !isPlaceholderOrChatter(nextLine)) {
                            return nextLine.trim('"', '\'', ' ')
                        }
                    }
                    val inlinePattern = Regex("^${Regex.escape(label)}\\s*[:\\-]\\s*(.+)$", RegexOption.IGNORE_CASE)
                    val match = inlinePattern.find(clean)
                    if (match != null) {
                        val value = match.groupValues[1].trim().trim('"', '\'', ' ')
                        if (value.isNotBlank() && value.lowercase() !in genericTitlePlaceholders) {
                            return value
                        }
                    }
                }
            }
            return null
        }

        val extractedTitle = extractLabeledField("Dish Title", "Recipe Title", "Recipe Name", "Dish Name", "Title", "Dish", "Recipe")
        val headingCandidate = lines.firstOrNull { line ->
            val trimmed = line.trim()
            val clean = stripMarkdown(trimmed)
            (trimmed.startsWith("#") || trimmed.startsWith("**")) &&
                clean.length in 4..75 &&
                !isPlaceholderOrChatter(clean) &&
                !clean.contains(":") &&
                !clean.startsWith("-") &&
                !clean.startsWith("•") &&
                !clean.matches(Regex("^\\d+[.)].*"))
        }?.let { stripMarkdown(it) }

        val firstCleanLine = lines.firstOrNull { line ->
            val clean = stripMarkdown(line)
            clean.length in 4..70 &&
                !isPlaceholderOrChatter(clean) &&
                !clean.contains(":") &&
                !clean.startsWith("-") &&
                !clean.startsWith("•") &&
                !clean.startsWith("*") &&
                !clean.matches(Regex("^\\d+[.)].*"))
        }?.let { stripMarkdown(it) }

        val cleanedPromptTitle = fallbackPrompt
            .replace(Regex("[?!]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .split(" ")
            .joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercaseChar() } }
            .take(40)

        val rawTitle = listOfNotNull(extractedTitle, headingCandidate, firstCleanLine)
            .map { it.trim('"', '\'', ':', '-', ' ') }
            .firstOrNull { !isPlaceholderOrChatter(it) }
            ?: if (cleanedPromptTitle.length >= 3) cleanedPromptTitle else "AI Chef Home Special"

        val rawCategory = extractLabeledField("Category", "Food Category", "Cuisine", "Type") ?: ""
        val rawCountry = extractLabeledField("Country", "Origin", "Region") ?: ""

        val prepTime = extractLabeledField("Prep Time", "Cooking Time", "Total Time", "Time") ?: "20 Mins"
        val calories = extractLabeledField("Calories", "Energy") ?: "420 kcal"

        val ingredients = mutableListOf<String>()
        val steps = mutableListOf<String>()
        var section = ""

        for (line in lines) {
            val clean = stripMarkdown(line)
            when {
                clean.startsWith("Ingredients", ignoreCase = true) -> {
                    section = "ingredients"
                    val inline = clean.substringAfter(":", "").trim()
                    if (inline.isNotBlank()) {
                        inline.split(",").map { it.trim() }.filter { it.isNotBlank() }.forEach { ingredients.add(it) }
                    }
                }
                clean.startsWith("Steps", ignoreCase = true) ||
                    clean.startsWith("Instructions", ignoreCase = true) ||
                    clean.startsWith("Directions", ignoreCase = true) ||
                    clean.startsWith("Method", ignoreCase = true) -> {
                    section = "steps"
                }
                section == "ingredients" && (clean.startsWith("-") || clean.startsWith("•") || clean.startsWith("*")) -> {
                    val item = clean.trimStart('-', '•', '*', ' ').trim()
                    if (item.isNotBlank()) ingredients.add(item)
                }
                section == "steps" && (clean.matches(Regex("^\\d+[.)]\\s*.*")) || clean.startsWith("-") || clean.startsWith("•") || clean.startsWith("*")) -> {
                    val stepText = clean.replace(Regex("^(\\d+[.)]|[-•*])\\s*"), "").trim()
                    if (stepText.isNotBlank()) steps.add("${steps.size + 1}. $stepText")
                }
                section.isEmpty() && (clean.startsWith("-") || clean.startsWith("•") || clean.startsWith("* ")) -> {
                    val item = clean.trimStart('-', '•', '*', ' ').trim()
                    if (item.isNotBlank()) ingredients.add(item)
                }
                section.isEmpty() && clean.matches(Regex("^\\d+[.)]\\s+.*")) -> {
                    val stepText = clean.replace(Regex("^\\d+[.)]\\s*"), "").trim()
                    if (stepText.isNotBlank()) steps.add("${steps.size + 1}. $stepText")
                }
            }
        }

        if (ingredients.isEmpty()) {
            ingredients.addAll(listOf("Fresh main protein or veggies", "Garlic & seasoning", "Cooking oil or butter"))
        }
        if (steps.isEmpty()) {
            steps.addAll(
                listOf(
                    "1. Prepare and chop all ingredients before heating the pan.",
                    "2. Cook aromatics and main ingredients over medium heat until tender and flavorful.",
                    "3. Taste, adjust seasoning, and serve warm."
                )
            )
        }

        val validatedCat = ExploreApiRepository.validateAiCategory(
            title = rawTitle,
            rawAiCategory = rawCategory,
            ingredients = ingredients,
            fallbackPrompt = fallbackPrompt,
            area = rawCountry,
            existingCategories = existingCategories
        )

        val resolvedCountry = ExploreApiRepository.resolveCountryDisplay(
            rawCountry = rawCountry,
            title = rawTitle,
            fallbackPrompt = fallbackPrompt
        )

        val description = "AI Chef creation for \"$fallbackPrompt\" ($dietaryMode preference)."
        return Recipe(
            id = "ai_dish_${System.currentTimeMillis()}",
            title = rawTitle.take(80),
            category = validatedCat.category,
            prepTime = prepTime.take(24),
            calories = calories.take(24),
            rating = "4.9",
            chefName = chefName,
            description = description,
            ingredients = ingredients,
            steps = steps,
            drawableResId = RecipeRepository.getFallbackDrawableForRecipe(rawTitle, validatedCat.category),
            isSaved = true,
            country = resolvedCountry
        )
    }

    /**
     * Builds a compact prompt instructing the offline on-device LLM to read raw or messy
     * PDF cookbook / menu page text (in any language or layout) and extract 1 or more structured
     * dishes separated by `---DISH---`, or output `NO_RECIPE` for covers/stories/indexes.
     */
    fun buildPdfPageExtractionPrompt(
        pageText: String,
        pageNumber: Int,
        existingCategories: List<String> = RecipeRepository.DEFAULT_CATEGORIES,
        useChatMl: Boolean = false
    ): String {
        val trimmedPage = pageText
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
            .take(1000)

        val categoryList = existingCategories.distinct().take(16).joinToString(", ")
        val instructions =
            "Extract all food or drink recipes/menus from this PDF cookbook page (any language or layout). " +
                "If this page is only a cover, table of contents, index, or story with NO recipe/menu, reply ONLY: NO_RECIPE\n" +
                "Otherwise output EVERY distinct recipe/menu separated by ---DISH--- using exact format:\n" +
                "---DISH---\n" +
                "Title: <dish or drink name>\n" +
                "Category: <pick from [$categoryList] or create a clean short category name>\n" +
                "Country: <country or region>\n" +
                "Prep Time: <e.g. 25 Mins>\n" +
                "Ingredients:\n" +
                "- <ingredient 1>\n" +
                "- <ingredient 2>\n" +
                "Steps:\n" +
                "1. <step 1>\n" +
                "2. <step 2>"

        return if (useChatMl) {
            buildString {
                append("<|im_start|>system\n")
                append(instructions)
                append("<|im_end|>\n<|im_start|>user\n")
                append("PDF Page $pageNumber Text:\n")
                append(trimmedPage)
                append("<|im_end|>\n<|im_start|>assistant\n")
            }
        } else {
            buildString {
                append("<start_of_turn>user\n")
                append(instructions)
                append("\n\nPDF Page $pageNumber Text:\n")
                append(trimmedPage)
                append("<end_of_turn>\n<start_of_turn>model\n")
            }
        }
    }

    /**
     * Parses structured offline AI output produced for a PDF cookbook page into zero, one, or
     * multiple [ParsedCookbookDish] entries. Pure and unit-testable.
     */
    fun parseAiExtractedPdfDishes(
        aiOutput: String,
        pageIndex: Int,
        bookDefaultCountry: String? = null,
        existingCategories: List<String> = RecipeRepository.DEFAULT_CATEGORIES
    ): List<ParsedCookbookDish> {
        val cleanedOutput = aiOutput
            .replace("<end_of_turn>", "")
            .replace("<|im_end|>", "")
            .trim()
        if (cleanedOutput.isBlank()) return emptyList()

        val upperNoSpace = cleanedOutput.uppercase().replace(" ", "")
        if (upperNoSpace == "NO_RECIPE" || upperNoSpace.startsWith("NO_RECIPE\n") ||
            (cleanedOutput.contains("NO_RECIPE", ignoreCase = true) && !cleanedOutput.contains("Title:", ignoreCase = true))
        ) {
            return emptyList()
        }

        val rawBlocks = cleanedOutput
            .split(Regex("""(?m)^\s*---+\s*DISH\s*---+\s*$""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val candidateBlocks = if (rawBlocks.isEmpty()) listOf(cleanedOutput) else rawBlocks
        val invalidTitles = setOf(
            "title", "dish title", "recipe title", "dish name", "recipe name",
            "none", "n/a", "no recipe", "no_recipe", "unknown"
        )

        fun stripMd(raw: String): String = raw
            .trim()
            .removePrefix("###").removePrefix("##").removePrefix("#")
            .replace("**", "").replace("__", "")
            .trim()

        val parsed = mutableListOf<ParsedCookbookDish>()
        val seenKeys = mutableSetOf<String>()

        for (block in candidateBlocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue

            var title = ""
            var rawCategory = ""
            var rawCountry = ""
            var prepTime = "25 min"
            var calories = ""
            val ingredients = mutableListOf<String>()
            val steps = mutableListOf<String>()
            var section = ""

            for (line in lines) {
                val clean = stripMd(line)
                when {
                    clean.startsWith("Title:", ignoreCase = true) ||
                        clean.startsWith("Dish Title:", ignoreCase = true) ||
                        clean.startsWith("Recipe Title:", ignoreCase = true) ||
                        clean.startsWith("Dish:", ignoreCase = true) -> {
                        val value = clean.substringAfter(":").trim().trim('"', '\'', ' ')
                        if (value.isNotBlank() && value.lowercase() !in invalidTitles) {
                            title = value
                        }
                        section = ""
                    }
                    clean.startsWith("Category:", ignoreCase = true) ||
                        clean.startsWith("Food Category:", ignoreCase = true) -> {
                        rawCategory = clean.substringAfter(":").trim()
                        section = ""
                    }
                    clean.startsWith("Country:", ignoreCase = true) ||
                        clean.startsWith("Origin:", ignoreCase = true) -> {
                        rawCountry = clean.substringAfter(":").trim()
                        section = ""
                    }
                    clean.startsWith("Prep Time:", ignoreCase = true) ||
                        clean.startsWith("Cooking Time:", ignoreCase = true) ||
                        clean.startsWith("Time:", ignoreCase = true) -> {
                        val v = clean.substringAfter(":").trim()
                        if (v.isNotBlank()) prepTime = v.take(24)
                        section = ""
                    }
                    clean.startsWith("Calories:", ignoreCase = true) -> {
                        calories = clean.substringAfter(":").trim().take(24)
                        section = ""
                    }
                    clean.startsWith("Ingredients", ignoreCase = true) -> {
                        section = "ingredients"
                        val inline = clean.substringAfter(":", "").trim()
                        if (inline.isNotBlank()) {
                            inline.split(",").map { it.trim() }.filter { it.isNotBlank() }.forEach { ingredients.add(it) }
                        }
                    }
                    clean.startsWith("Steps", ignoreCase = true) ||
                        clean.startsWith("Instructions", ignoreCase = true) ||
                        clean.startsWith("Directions", ignoreCase = true) ||
                        clean.startsWith("Method", ignoreCase = true) -> {
                        section = "steps"
                    }
                    section == "ingredients" -> {
                        val item = clean.trimStart('-', '•', '*', '▪', ' ').trim()
                        if (item.isNotBlank()) ingredients.add(item)
                    }
                    section == "steps" -> {
                        val stepText = clean.replace(Regex("""^(\d+[.)]|[-•*])\s*"""), "").trim()
                        if (stepText.isNotBlank()) steps.add("${steps.size + 1}. $stepText")
                    }
                }
            }

            if (title.length < 2 || title.lowercase() in invalidTitles) continue
            if (ingredients.size < 2 && !(ingredients.size == 1 && steps.isNotEmpty())) continue

            val validatedCat = ExploreApiRepository.validateAiCategory(
                title = title,
                rawAiCategory = rawCategory,
                ingredients = ingredients,
                fallbackPrompt = title,
                area = rawCountry,
                existingCategories = existingCategories
            )

            val resolvedCountry = if (rawCountry.isNotBlank()) {
                ExploreApiRepository.resolveCountryDisplay(
                    rawCountry = rawCountry,
                    title = title,
                    fallbackPrompt = bookDefaultCountry.orEmpty()
                )
            } else {
                CookbookPdfParser.determineCountry(
                    titleLower = title.lowercase(),
                    bodyLower = ingredients.joinToString(" ").lowercase(),
                    category = validatedCat.category,
                    bookDefaultCountry = bookDefaultCountry
                )
            }

            val finalSteps = steps.ifEmpty {
                listOf("1. Prepare all ingredients and cook according to cookbook page ${pageIndex + 1}.")
            }

            val finalCalories = calories.ifBlank {
                when (validatedCat.category) {
                    "Dessert" -> "320 kcal"
                    "Coffee", "Drinks" -> "140 kcal"
                    "Healthy" -> "290 kcal"
                    "Pizza", "Burger" -> "540 kcal"
                    else -> "420 kcal"
                }
            }

            val key = CookbookPdfParser.normalizeTitleKey(title)
            if (key.length >= 2 && seenKeys.add(key)) {
                parsed.add(
                    ParsedCookbookDish(
                        title = title.take(90),
                        category = validatedCat.category,
                        country = resolvedCountry,
                        prepTime = prepTime,
                        calories = finalCalories,
                        description = "Extracted by Offline AI from PDF page ${pageIndex + 1}: $title (${validatedCat.category} • $resolvedCountry)",
                        ingredients = ingredients,
                        steps = finalSteps,
                        startPageIndex = pageIndex,
                        photoPageIndex = pageIndex,
                        endPageIndex = pageIndex,
                        hasVerifiedIngredients = ingredients.size >= 2
                    )
                )
            }
        }

        return parsed
    }

    /**
     * Uses the on-device offline LLM (Qwen 2.5 0.5B / Gemma 3 1B via MediaPipe) to rescue and
     * extract structured dishes from an unparsed or non-standard PDF cookbook page completely offline.
     * Safely returns `emptyList()` if no offline model is installed or if the page has no recipe.
     */
    suspend fun extractDishesFromPdfPageWithOfflineAi(
        context: Context,
        pageText: String,
        pageIndex: Int,
        bookDefaultCountry: String? = null
    ): List<ParsedCookbookDish> {
        val appContext = context.applicationContext
        if (pageText.trim().length < 40) return emptyList()
        if (!isOfflinePdfAiAvailable(appContext)) return emptyList()

        val selectedMode = UserPreferencesManager.getAiEngineMode(appContext)
        val candidates = candidatesForMode(selectedMode).ifEmpty { MODEL_FILE_CANDIDATES }

        // Ensure an offline LLM is initialized (even if chat mode is Custom Cloud API)
        if (llmInference == null || loadedModelFileName !in candidates) {
            val initialized = if (candidatesForMode(selectedMode).isNotEmpty()) {
                initialize(appContext)
            } else {
                initMutex.withLock {
                    if (llmInference != null && loadedModelFileName in candidates) {
                        true
                    } else {
                        val file = findModelFile(appContext, candidates)
                            ?: run {
                                val assetName = findBundledAssetModelName(appContext, candidates) ?: return@run null
                                val modelsDir = File(appContext.filesDir, MODEL_DIR_NAME).apply { mkdirs() }
                                val target = File(modelsDir, assetName)
                                val tmp = File(modelsDir, "$assetName.tmp")
                                try {
                                    appContext.assets.open("$ASSET_MODEL_DIR/$assetName").use { input ->
                                        tmp.outputStream().use { out ->
                                            val buf = ByteArray(COPY_BUFFER_SIZE)
                                            while (true) {
                                                val n = input.read(buf)
                                                if (n <= 0) break
                                                out.write(buf, 0, n)
                                            }
                                            out.flush()
                                        }
                                    }
                                    if (target.exists()) target.delete()
                                    if (tmp.renameTo(target) && target.exists()) target else null
                                } catch (t: Throwable) {
                                    Log.w(TAG, "Failed extracting offline model for PDF AI", t)
                                    tmp.delete()
                                    null
                                }
                            }
                        if (file == null) {
                            false
                        } else {
                            try {
                                val options = LlmInference.LlmInferenceOptions.builder()
                                    .setModelPath(file.absolutePath)
                                    .setMaxTokens(MAX_TOKENS)
                                    .setMaxTopK(TOP_K)
                                    .build()
                                llmInference = LlmInference.createFromOptions(appContext, options)
                                loadedModelFileName = file.name
                                true
                            } catch (t: Throwable) {
                                Log.w(TAG, "Failed initializing offline LLM for PDF extraction", t)
                                false
                            }
                        }
                    }
                }
            }
            if (!initialized) return emptyList()
        }

        val engine = llmInference ?: return emptyList()
        val existingCategories = RecipeRepository.getAllCategories(appContext)
        val useChatMl = isChatMlModel(loadedModelFileName)
        val prompt = buildPdfPageExtractionPrompt(
            pageText = pageText,
            pageNumber = pageIndex + 1,
            existingCategories = existingCategories,
            useChatMl = useChatMl
        )

        val rawResponse = withContext(Dispatchers.IO) {
            inferenceMutex.withLock {
                try {
                    val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
                        .setTemperature(0.25f)
                        .setTopK(TOP_K)
                        .build()

                    LlmInferenceSession.createFromOptions(engine, sessionOptions).use { session ->
                        session.addQueryChunk(prompt)
                        session.generateResponse()
                    }
                } catch (sessionError: Throwable) {
                    Log.w(TAG, "PDF AI session failed; retrying direct generateResponse()", sessionError)
                    try {
                        engine.generateResponse(prompt)
                    } catch (directError: Throwable) {
                        Log.w(TAG, "PDF AI direct generation failed", directError)
                        null
                    }
                }
            }
        } ?: return emptyList()

        return parseAiExtractedPdfDishes(
            aiOutput = rawResponse,
            pageIndex = pageIndex,
            bookDefaultCountry = bookDefaultCountry,
            existingCategories = existingCategories
        )
    }

    /**
     * Runs a fast single-turn on-device LLM inference if the offline model is already loaded,
     * used by [CategoryAiDesigner] to design custom logos/subtitles for novel category names.
     */
    suspend fun generateQuickJsonIfReady(prompt: String): String? {
        val engine = llmInference ?: return null
        val useChatMl = isChatMlModel(loadedModelFileName)
        val wrapped = if (useChatMl) {
            "<|im_start|>system\nYou are a culinary category designer. Return valid compact JSON only.<|im_end|>\n" +
                "<|im_start|>user\n$prompt<|im_end|>\n<|im_start|>assistant\n"
        } else {
            "<start_of_turn>user\n$prompt<end_of_turn>\n<start_of_turn>model\n"
        }
        return withContext(Dispatchers.IO) {
            inferenceMutex.withLock {
                try {
                    val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
                        .setTemperature(0.2f)
                        .setTopK(TOP_K)
                        .build()
                    LlmInferenceSession.createFromOptions(engine, sessionOptions).use { session ->
                        session.addQueryChunk(wrapped)
                        session.generateResponse()
                    }
                } catch (_: Throwable) {
                    null
                }
            }
        }
    }

    /**
     * Safely releases native MediaPipe LLM resources.
     */
    fun close() {
        val current = llmInference
        llmInference = null
        loadedModelFileName = null
        try {
            current?.close()
        } catch (t: Throwable) {
            Log.w(TAG, "Error closing LlmInference", t)
        }
    }

    private fun detectStepJump(rawQuery: String, recipe: Recipe?, currentStepIndex: Int): Int? {
        val steps = recipe?.steps ?: return null
        if (steps.isEmpty()) return null
        val lower = rawQuery.lowercase()
        val match = Regex("""\bstep\s*(\d+)\b""").find(lower)
        if (match != null) {
            val num = match.groupValues[1].toIntOrNull()
            if (num != null && num in 1..steps.size) return num - 1
        }
        if (lower.contains("next step") || lower.contains("moving to step")) {
            return (currentStepIndex + 1).coerceAtMost(steps.lastIndex)
        }
        return null
    }
}
