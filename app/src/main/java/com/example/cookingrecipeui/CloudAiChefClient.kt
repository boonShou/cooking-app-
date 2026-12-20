package com.example.cookingrecipeui

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Optional Bring-Your-Own-Key (BYOK) Cloud AI client using built-in Android `HttpURLConnection`.
 *
 * Supports:
 * - Google Gemini (`generativelanguage.googleapis.com`)
 * - OpenAI (`api.openai.com`)
 * - DeepSeek (`api.deepseek.com`)
 * - OpenRouter (`openrouter.ai`)
 * - Custom OpenAI-compatible chat completions endpoints
 *
 * API keys are supplied by the user in `ProfileActivity` and stored locally in private
 * `SharedPreferences` (`UserPreferencesManager`). Never ships hardcoded keys in the APK.
 */
object CloudAiChefClient {

    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    private const val SYSTEM_ROLE =
        "You are Chef Dianne, a helpful, logical culinary assistant inside a cooking app. " +
            "Answer clearly and concisely in 2-4 short paragraphs or bullet points. " +
            "Use the active recipe context, dietary preference, and past cooking mistakes when helping the user."

    fun defaultModelForProvider(provider: String): String {
        return when (provider) {
            UserPreferencesManager.PROVIDER_OPENAI -> "gpt-4o-mini"
            UserPreferencesManager.PROVIDER_DEEPSEEK -> "deepseek-chat"
            UserPreferencesManager.PROVIDER_OPENROUTER -> "openai/gpt-4o-mini"
            UserPreferencesManager.PROVIDER_CUSTOM -> "gpt-4o-mini"
            else -> "gemini-2.5-flash"
        }
    }

    fun resolveEndpointUrl(provider: String, model: String, customEndpoint: String): String {
        val cleanModel = model.trim().ifBlank { defaultModelForProvider(provider) }
        return when (provider) {
            UserPreferencesManager.PROVIDER_GEMINI ->
                "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"
            UserPreferencesManager.PROVIDER_OPENAI ->
                "https://api.openai.com/v1/chat/completions"
            UserPreferencesManager.PROVIDER_DEEPSEEK ->
                "https://api.deepseek.com/chat/completions"
            UserPreferencesManager.PROVIDER_OPENROUTER ->
                "https://openrouter.ai/api/v1/chat/completions"
            else -> customEndpoint.trim().ifBlank { "https://api.openai.com/v1/chat/completions" }
        }
    }

    fun buildSystemContext(
        recipe: Recipe?,
        currentStepIndex: Int,
        dietaryMode: String,
        learnedMistakes: List<CookingMistakeRecord>,
        responseLanguageLabel: String = "English"
    ): String {
        val recipeBlock = if (recipe != null) {
            val ingredientsText = recipe.ingredients.take(15).joinToString(", ") { it.trim() }
            val totalSteps = recipe.steps.size
            val safeIdx = if (totalSteps > 0) currentStepIndex.coerceIn(0, totalSteps - 1) else 0
            val stepsText = recipe.steps.take(12).mapIndexed { idx, step ->
                val clean = step.replace(Regex("^\\d+\\.\\s*"), "").trim()
                val marker = if (idx == safeIdx) " [ACTIVE STEP]" else ""
                "${idx + 1}. $clean$marker"
            }.joinToString("\n")
            buildString {
                appendLine("Dish: ${recipe.title}")
                appendLine("Category: ${recipe.category} | Prep Time: ${recipe.prepTime} | Calories: ${recipe.calories}")
                appendLine("User Dietary Preference: $dietaryMode")
                appendLine("Ingredients: $ingredientsText")
                appendLine("Steps (Active Step ${safeIdx + 1} of ${totalSteps.coerceAtLeast(1)}):")
                append(stepsText)
            }
        } else {
            "No specific recipe open. User Dietary Preference: $dietaryMode."
        }

        val mistakesBlock = learnedMistakes
            .filter { recipe == null || it.recipeId == recipe.id || it.count >= 2 || it.issueType.startsWith("DIETARY_") }
            .take(4)
            .joinToString("\n") { "- ${it.displayLabel} (${it.count}x on ${it.recipeTitle}): ${it.preventionTip}" }
            .ifBlank { "None recorded yet." }

        val langLine = "Respond in ${responseLanguageLabel.ifBlank { "English" }}."
        return "$SYSTEM_ROLE $langLine\n\nActive Recipe & User Context:\n$recipeBlock\n\nPast Cooking Mistakes:\n$mistakesBlock"
    }

    fun buildGeminiRequestBody(systemContext: String, userQuery: String): String {
        val systemParts = JSONArray().put(JSONObject().put("text", systemContext))
        val userParts = JSONArray().put(JSONObject().put("text", userQuery.trim()))
        val userContent = JSONObject()
            .put("role", "user")
            .put("parts", userParts)

        return JSONObject()
            .put("system_instruction", JSONObject().put("parts", systemParts))
            .put("contents", JSONArray().put(userContent))
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.4)
                    .put("maxOutputTokens", 512)
            )
            .toString()
    }

    fun buildOpenAiCompatibleRequestBody(
        model: String,
        systemContext: String,
        userQuery: String
    ): String {
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemContext))
            .put(JSONObject().put("role", "user").put("content", userQuery.trim()))

        return JSONObject()
            .put("model", model.trim())
            .put("messages", messages)
            .put("temperature", 0.4)
            .put("max_tokens", 512)
            .toString()
    }

    fun parseGeminiResponse(jsonText: String): String? {
        return try {
            val root = JSONObject(jsonText)
            val candidates = root.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            val parts = candidates.getJSONObject(0)
                .optJSONObject("content")
                ?.optJSONArray("parts") ?: return null
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val partText = parts.optJSONObject(i)?.optString("text").orEmpty()
                if (partText.isNotEmpty()) sb.append(partText)
            }
            sb.toString().trim().takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }

    fun parseOpenAiCompatibleResponse(jsonText: String): String? {
        return try {
            val root = JSONObject(jsonText)
            val choices = root.optJSONArray("choices") ?: return null
            if (choices.length() == 0) return null
            choices.getJSONObject(0)
                .optJSONObject("message")
                ?.optString("content")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun generateReply(
        context: Context,
        userQuery: String,
        recipe: Recipe?,
        currentStepIndex: Int,
        learnedMistakes: List<CookingMistakeRecord> = emptyList()
    ): Result<String> {
        val appContext = context.applicationContext
        val provider = UserPreferencesManager.getCustomApiProvider(appContext)
        val apiKey = UserPreferencesManager.getCustomApiKey(appContext)
        val model = UserPreferencesManager.getCustomApiModel(appContext)
        val endpoint = UserPreferencesManager.getCustomApiEndpoint(appContext)
        val dietaryMode = UserPreferencesManager.getDietaryMode(appContext)
        val languageLabel = UserPreferencesManager.getAppLanguageLabel(appContext)

        if (apiKey.isBlank()) {
            return Result.failure(IllegalStateException("No API key saved in Cooking Preferences."))
        }

        val systemContext = buildSystemContext(
            recipe = recipe,
            currentStepIndex = currentStepIndex,
            dietaryMode = dietaryMode,
            learnedMistakes = learnedMistakes,
            responseLanguageLabel = languageLabel
        )
        return executeRequest(
            provider = provider,
            apiKey = apiKey,
            model = model,
            customEndpoint = endpoint,
            systemContext = systemContext,
            userQuery = userQuery
        )
    }

    suspend fun testConnection(
        provider: String,
        apiKey: String,
        model: String,
        customEndpoint: String = ""
    ): Result<String> {
        if (apiKey.isBlank()) {
            return Result.failure(IllegalArgumentException("Please enter your API key first."))
        }
        return executeRequest(
            provider = provider,
            apiKey = apiKey.trim(),
            model = model.trim().ifBlank { defaultModelForProvider(provider) },
            customEndpoint = customEndpoint.trim(),
            systemContext = "You are a connectivity test assistant. Reply briefly.",
            userQuery = "Reply with OK."
        )
    }

    /**
     * Lightweight structured prompt helper for non-chat AI features (e.g. AI Category Logo Designer).
     * Returns failure immediately if the user has not configured a Cloud API key.
     */
    suspend fun generateStructuredPrompt(
        context: Context,
        systemPrompt: String,
        userPrompt: String
    ): Result<String> {
        val appContext = context.applicationContext
        val provider = UserPreferencesManager.getCustomApiProvider(appContext)
        val apiKey = UserPreferencesManager.getCustomApiKey(appContext)
        val model = UserPreferencesManager.getCustomApiModel(appContext)
        val endpoint = UserPreferencesManager.getCustomApiEndpoint(appContext)
        if (apiKey.isBlank()) {
            return Result.failure(IllegalStateException("No Cloud API key configured."))
        }
        return executeRequest(
            provider = provider,
            apiKey = apiKey,
            model = model.trim().ifBlank { defaultModelForProvider(provider) },
            customEndpoint = endpoint,
            systemContext = systemPrompt,
            userQuery = userPrompt
        )
    }

    private suspend fun executeRequest(
        provider: String,
        apiKey: String,
        model: String,
        customEndpoint: String,
        systemContext: String,
        userQuery: String
    ): Result<String> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val isGemini = provider == UserPreferencesManager.PROVIDER_GEMINI
            val urlString = resolveEndpointUrl(provider, model, customEndpoint)
            val requestBody = if (isGemini) {
                buildGeminiRequestBody(systemContext, userQuery)
            } else {
                buildOpenAiCompatibleRequestBody(model, systemContext, userQuery)
            }

            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                if (isGemini) {
                    setRequestProperty("x-goog-api-key", apiKey)
                } else {
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }
            }

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(requestBody)
                writer.flush()
            }

            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val rawResponse = stream?.let { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
            }.orEmpty()

            if (statusCode !in 200..299) {
                val errorSummary = extractApiError(rawResponse) ?: "HTTP $statusCode"
                return@withContext Result.failure(IllegalStateException("API error ($statusCode): $errorSummary"))
            }

            val parsed = if (isGemini) {
                parseGeminiResponse(rawResponse)
            } else {
                parseOpenAiCompatibleResponse(rawResponse)
            }

            if (parsed.isNullOrBlank()) {
                Result.failure(IllegalStateException("Empty response received from $provider."))
            } else {
                Result.success(parsed)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            connection?.disconnect()
        }
    }

    private fun extractApiError(rawJson: String): String? {
        return try {
            val errObj = JSONObject(rawJson).optJSONObject("error")
            errObj?.optString("message")?.takeIf { it.isNotBlank() }?.take(120)
        } catch (_: Throwable) {
            null
        }
    }
}
