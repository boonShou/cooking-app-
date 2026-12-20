package com.example.cookingrecipeui

import android.content.Context
import com.example.cookingrecipeui.data.local.AppDatabase
import com.example.cookingrecipeui.data.local.CookingMistakeDao
import com.example.cookingrecipeui.data.local.CookingMistakeEntity
import com.example.cookingrecipeui.data.local.SyncStatus
import com.example.cookingrecipeui.data.local.toEntity
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Locale

data class CookingMistakeRecord(
    val issueType: String,
    val displayLabel: String,
    val recipeId: String,
    val recipeTitle: String,
    val stepIndex: Int,
    val detail: String = "",
    val preventionTip: String,
    val count: Int = 1,
    val lastUpdatedMs: Long = System.currentTimeMillis()
)

/**
 * 100% offline self-learning memory for AI Cooking Coach.
 * Persists learned mistakes & preferences in Room SQLite (`cooking_mistakes` table)
 * with one-time automatic migration from legacy SharedPreferences JSON, and proactively
 * warns the user before repeating the same mistake on future steps or cooking sessions.
 */
object CookingMistakeLearner {

    private const val PREFS_NAME = "cooking_coach_mistake_memory_prefs"
    private const val KEY_RECORDS_JSON = "mistake_records_json"
    private const val KEY_MISTAKES_MIGRATED_TO_ROOM = "mistakes_migrated_to_room_v2"
    private const val MAX_STORED_RECORDS = 60

    private val gson = Gson()

    private fun mistakeDao(context: Context): CookingMistakeDao {
        return AppDatabase.getInstance(context).cookingMistakeDao()
    }

    /**
     * One-time automatic migration from legacy SharedPreferences JSON (`mistake_records_json`)
     * into Room SQLite `cooking_mistakes` table.
     */
    @Synchronized
    fun ensureMigratedToRoom(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_MISTAKES_MIGRATED_TO_ROOM, false)) return

        val legacyJson = prefs.getString(KEY_RECORDS_JSON, null)
        if (!legacyJson.isNullOrBlank()) {
            try {
                val type = object : TypeToken<List<CookingMistakeRecord>>() {}.type
                val legacyList: List<CookingMistakeRecord>? = gson.fromJson(legacyJson, type)
                if (!legacyList.isNullOrEmpty()) {
                    val entities = legacyList
                        .sortedByDescending { it.lastUpdatedMs }
                        .take(MAX_STORED_RECORDS)
                        .map { it.toEntity(syncStatus = SyncStatus.PENDING_UPLOAD) }
                    mistakeDao(context).upsertMistakesSync(entities)
                }
            } catch (_: Throwable) {
                // Ignore malformed legacy payload and continue cleanly
            }
        }
        prefs.edit()
            .putBoolean(KEY_MISTAKES_MIGRATED_TO_ROOM, true)
            .remove(KEY_RECORDS_JSON)
            .apply()
    }

    fun getAllRecords(context: Context): List<CookingMistakeRecord> {
        return try {
            ensureMigratedToRoom(context)
            mistakeDao(context).getAllMistakesSync().map { it.toCookingMistakeRecord() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun recordMistake(context: Context, incoming: CookingMistakeRecord): CookingMistakeRecord {
        ensureMigratedToRoom(context)
        val current = getAllRecords(context)
        val (updatedList, savedRecord) = mergeRecord(current, incoming)
        try {
            val dao = mistakeDao(context)
            val now = savedRecord.lastUpdatedMs.takeIf { it > 0L } ?: System.currentTimeMillis()
            val savedId = CookingMistakeEntity.buildStableId(
                savedRecord.issueType,
                savedRecord.recipeId,
                savedRecord.stepIndex
            )
            dao.upsertMistakeSync(
                savedRecord.copy(lastUpdatedMs = now).toEntity(
                    id = savedId,
                    syncStatus = SyncStatus.PENDING_UPLOAD,
                    isDeleted = false,
                    deletedAt = null
                )
            )
            // Keep table trimmed to MAX_STORED_RECORDS active rows
            if (updatedList.size >= MAX_STORED_RECORDS) {
                val keepIds = updatedList.take(MAX_STORED_RECORDS)
                    .map { CookingMistakeEntity.buildStableId(it.issueType, it.recipeId, it.stepIndex) }
                    .toSet()
                dao.getAllMistakesSync()
                    .filter { it.id !in keepIds }
                    .forEach { stale ->
                        dao.softDeleteMistakeSync(stale.id, now, now, SyncStatus.PENDING_DELETE)
                    }
            }
        } catch (_: Exception) {
            // Ignore storage errors gracefully
        }
        FirebaseCloudSyncManager.pushCookingMistakeAsync(savedRecord)
        return savedRecord
    }

    fun applyCloudRecords(context: Context, records: List<CookingMistakeRecord>) {
        try {
            val trimmed = records.sortedByDescending { it.lastUpdatedMs }.take(MAX_STORED_RECORDS)
            mistakeDao(context).replaceAllMistakesSync(
                trimmed.map { it.toEntity(syncStatus = SyncStatus.SYNCED) }
            )
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putBoolean(KEY_MISTAKES_MIGRATED_TO_ROOM, true)
                .remove(KEY_RECORDS_JSON)
                .apply()
        } catch (_: Exception) {
            // Ignore
        }
    }

    fun clearAllRecordsLocalOnly(context: Context) {
        try {
            mistakeDao(context).deleteAllMistakesSync()
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putBoolean(KEY_MISTAKES_MIGRATED_TO_ROOM, true)
                .remove(KEY_RECORDS_JSON)
                .apply()
        } catch (_: Exception) {
            // Ignore
        }
    }

    fun clearAllRecords(context: Context) {
        try {
            ensureMigratedToRoom(context)
            val now = System.currentTimeMillis()
            val dao = mistakeDao(context)
            dao.getAllMistakesSync().forEach { row ->
                dao.softDeleteMistakeSync(row.id, now, now, SyncStatus.PENDING_DELETE)
            }
        } catch (_: Exception) {
            clearAllRecordsLocalOnly(context)
        }
        FirebaseCloudSyncManager.clearAllCookingMistakesAsync()
    }

    /**
     * Pure-Kotlin merge logic for unit testing and persistence.
     */
    fun mergeRecord(
        existing: List<CookingMistakeRecord>,
        incoming: CookingMistakeRecord
    ): Pair<List<CookingMistakeRecord>, CookingMistakeRecord> {
        val mutable = existing.toMutableList()
        val matchIdx = mutable.indexOfFirst {
            it.issueType == incoming.issueType &&
                it.recipeId == incoming.recipeId &&
                it.stepIndex == incoming.stepIndex &&
                it.detail.equals(incoming.detail, ignoreCase = true)
        }
        val merged = if (matchIdx >= 0) {
            val prev = mutable[matchIdx]
            val updated = prev.copy(
                count = prev.count + 1,
                lastUpdatedMs = incoming.lastUpdatedMs,
                preventionTip = incoming.preventionTip
            )
            mutable[matchIdx] = updated
            updated
        } else {
            mutable.add(incoming)
            incoming
        }
        val trimmed = mutable
            .sortedByDescending { it.lastUpdatedMs }
            .take(MAX_STORED_RECORDS)
        return trimmed to merged
    }

    /**
     * Detects a learnable mistake or dietary/ingredient preference from a user's chat prompt.
     */
    fun detectMistakeFromQuery(
        rawQuery: String,
        recipe: Recipe?,
        currentStepIndex: Int
    ): CookingMistakeRecord? {
        val lower = CookingCoachAiEngine.normalizeUserQuery(rawQuery)
        if (lower.isBlank()) return null

        // Do not learn from generic menu/navigation/help queries
        if (lower == "fix a problem" || lower.startsWith("next step") || lower.startsWith("read ") ||
            "what did you learn" in lower || "my mistakes" in lower || "clear memory" in lower
        ) {
            return null
        }

        val recipeId = recipe?.id ?: "global"
        val recipeTitle = recipe?.title ?: "your dish"

        fun make(
            issueType: String,
            label: String,
            tip: String,
            detail: String = ""
        ) = CookingMistakeRecord(
            issueType = issueType,
            displayLabel = label,
            recipeId = recipeId,
            recipeTitle = recipeTitle,
            stepIndex = currentStepIndex,
            detail = detail,
            preventionTip = tip
        )

        return when {
            listOf("burnt outside", "burned outside", "raw inside", "undercooked inside", "pink inside")
                .any { it in lower } ->
                make(
                    "RAW_INSIDE",
                    "Burnt Outside / Raw Inside",
                    "Use medium heat instead of high and cover with a lid for 2–3 min so the center cooks evenly before the crust darkens."
                )

            listOf("too salty", "over salted", "oversalted", "very salty", "way too salty", "masin")
                .any { it in lower } ->
                make(
                    "TOO_SALTY",
                    "Too Salty",
                    "Add only half the salt/soy/fish sauce first, simmer, and taste before adding the rest."
                )

            listOf("too spicy", "too hot", "very spicy", "too much chili", "too much chilli", "pedas")
                .any { it in lower } ->
                make(
                    "TOO_SPICY",
                    "Too Spicy",
                    "Deseed fresh chilies or start with half the chili/curry paste, then build heat gradually."
                )

            listOf("too sweet", "overly sweet", "too much sugar", "manis").any { it in lower } ->
                make(
                    "TOO_SWEET",
                    "Too Sweet",
                    "Start with half the sugar/sweet sauce and balance with lime juice or vinegar at the end."
                )

            listOf("too sour", "too acidic", "too tangy", "too much vinegar", "too much lime", "masam")
                .any { it in lower } ->
                make(
                    "TOO_SOUR",
                    "Too Sour / Acidic",
                    "Add citrus or vinegar gradually off-heat at the end so acidity stays balanced."
                )

            listOf("burning", "burnt", "burned", "scorch", "scorched", "charred", "smoking", "hangus")
                .any { it in lower } ->
                make(
                    "BURNING",
                    "Burning / Scorching",
                    "Lower heat to medium-low before adding garlic, pastes, or sauces, and stir the bottom constantly."
                )

            listOf("sticking", "stuck to pan", "sticks to the pan", "stuck to the bottom", "melekat")
                .any { it in lower } ->
                make(
                    "STICKING",
                    "Food Sticking to Pan",
                    "Preheat the pan thoroughly first, add oil until shimmering, pat protein dry, and wait for a golden crust before flipping."
                )

            listOf("too watery", "too runny", "too thin", "watery", "soupy", "cair").any { it in lower } ->
                make(
                    "WATERY",
                    "Too Watery / Thin",
                    "Simmer uncovered on medium heat to reduce liquid, or keep 1 tsp cornstarch + 1 tbsp cold water ready."
                )

            listOf("too thick", "too dry", "dried out", "paste-like", "kering").any { it in lower } ->
                make(
                    "TOO_THICK",
                    "Too Thick / Dry",
                    "Reserve a splash of warm broth, coconut milk, or starchy cooking water to loosen the sauce gently."
                )

            listOf("curdled", "split sauce", "separated", "broken sauce", "clumpy").any { it in lower } ->
                make(
                    "CURDLED",
                    "Curdled / Split Sauce",
                    "Keep cream, yogurt, or coconut sauces at a gentle low simmer — never a rolling boil — and add acids off-heat."
                )

            listOf("bland", "tasteless", "no flavor", "no flavour", "flat taste", "tawar").any { it in lower } ->
                make(
                    "BLAND",
                    "Tastes Bland",
                    "Season in layers as you cook, and finish with a bright squeeze of citrus + pinch of salt right before serving."
                )

            listOf("too oily", "too greasy", "oily", "greasy", "berminyak").any { it in lower } ->
                make(
                    "TOO_OILY",
                    "Too Oily / Greasy",
                    "Measure oil with a spoon rather than pouring freely, and ensure frying oil is hot (~175°C) before adding food."
                )

            listOf("tough", "chewy", "rubbery", "hard meat", "dry chicken", "dry beef", "liat")
                .any { it in lower } ->
                make(
                    "TOUGH_MEAT",
                    "Tough / Overcooked Meat",
                    "Slice meat thinly against the grain, pull off heat promptly at safe temp, and rest 3–5 minutes before slicing."
                )

            listOf("soggy", "not crispy", "lost crunch", "lembik").any { it in lower } ->
                make(
                    "SOGGY",
                    "Soggy / Not Crispy",
                    "Pat ingredients completely dry, don't overcrowd the pan, and cool fried food on a wire rack instead of covering it."
                )

            listOf("mushy rice", "crunchy rice", "undercooked rice", "overcooked pasta", "mushy noodle")
                .any { it in lower } ->
                make(
                    "RICE_NOODLE",
                    "Rice / Noodle Texture Issue",
                    "Rinse rice until clear, test pasta/noodles 2 minutes early, and keep lid closed while rice steams."
                )

            listOf("halal", "no pork", "no alcohol", "no wine").any { it in lower } ->
                make(
                    "DIETARY_HALAL",
                    "Halal Preference",
                    "Remembering your Halal preference: swap pork for chicken/beef and cooking wine for broth + vinegar/lemon."
                )

            listOf("vegan", "vegetarian", "plant-based", "no meat").any { it in lower } ->
                make(
                    "DIETARY_VEGAN",
                    "Vegetarian / Vegan Preference",
                    "Remembering your plant-based preference: swap meats for firm tofu/mushrooms and fish sauce for soy sauce + lime."
                )

            listOf("gluten-free", "gluten free", "celiac").any { it in lower } ->
                make(
                    "DIETARY_GLUTEN_FREE",
                    "Gluten-Free Preference",
                    "Remembering your gluten-free preference: use Tamari instead of soy sauce and rice noodles/cornstarch."
                )

            else -> {
                val missingMatch = Regex("""\b(?:no|don't have|dont have|out of|missing|without)\s+([a-z][a-z\s'-]{1,24})""")
                    .find(lower)
                val missingItem = missingMatch?.groupValues?.getOrNull(1)?.trim()
                    ?.replace(Regex("""\b(for|in|this|recipe|please|right now)\b.*$"""), "")
                    ?.trim()
                if (!missingItem.isNullOrBlank() && missingItem.length in 3..24) {
                    make(
                        "MISSING_INGREDIENT",
                        "Often Missing: ${missingItem.replaceFirstChar { it.uppercase() }}",
                        "Keep a quick swap ready when a recipe calls for $missingItem (ask me \"substitute $missingItem\" anytime).",
                        detail = missingItem
                    )
                } else {
                    null
                }
            }
        }
    }

    /**
     * Detects a learnable heat/browning issue from live camera visual diagnosis.
     */
    fun detectMistakeFromPhoto(
        metrics: PhotoVisualMetrics?,
        labels: List<Pair<String, Float>>,
        recipe: Recipe?,
        currentStepIndex: Int
    ): CookingMistakeRecord? {
        val detected = labels.map { it.first.lowercase(Locale.ROOT) }
        val looksCharred = detected.any { "burnt" in it || "charcoal" in it || "ash" in it } ||
            (metrics != null && metrics.darkCharRatio > 0.42f && metrics.avgBrightness < 85f)
        if (!looksCharred) return null

        return CookingMistakeRecord(
            issueType = "BURNING",
            displayLabel = "Pan Scorching (Spotted on Camera)",
            recipeId = recipe?.id ?: "global",
            recipeTitle = recipe?.title ?: "your dish",
            stepIndex = currentStepIndex,
            preventionTip = "Camera spotted dark scorching here last time — drop heat one notch earlier on Step ${currentStepIndex + 1} and stir frequently."
        )
    }

    /**
     * Builds a personalized proactive warning when opening a recipe, based on past mistakes.
     */
    fun buildProactiveRecipeNotice(
        records: List<CookingMistakeRecord>,
        recipe: Recipe?
    ): String? {
        if (records.isEmpty()) return null
        val recipeId = recipe?.id

        val forThisRecipe = records
            .filter { recipeId != null && it.recipeId == recipeId }
            .sortedByDescending { it.count * 10 + (if (it.lastUpdatedMs > 0) 1 else 0) }
            .take(2)

        val globalRepeated = records
            .filter { it.recipeId != recipeId && (it.count >= 2 || it.issueType.startsWith("DIETARY_")) }
            .distinctBy { it.issueType }
            .take(2)

        if (forThisRecipe.isEmpty() && globalRepeated.isEmpty()) return null

        return buildString {
            append("🧠 **Learned From Your Past Cooking:**\n")
            forThisRecipe.forEach { rec ->
                val stepTag = if (rec.issueType.startsWith("DIETARY_")) "" else " (Step ${rec.stepIndex + 1})"
                append("• **${rec.displayLabel}$stepTag:** ${rec.preventionTip}\n")
            }
            globalRepeated.forEach { rec ->
                append("• **Your Habit (${rec.displayLabel}):** ${rec.preventionTip}\n")
            }
        }.trimEnd()
    }

    /**
     * Builds a proactive step-specific watchout when entering a step where the user had trouble before.
     */
    fun buildStepWatchout(
        records: List<CookingMistakeRecord>,
        recipe: Recipe?,
        stepIndex: Int
    ): String? {
        if (records.isEmpty() || recipe == null) return null

        val exactStepHit = records.firstOrNull {
            it.recipeId == recipe.id && it.stepIndex == stepIndex && !it.issueType.startsWith("DIETARY_")
        }
        if (exactStepHit != null) {
            return "⚠️ **Learned Watch-Out (Step ${stepIndex + 1} — ${exactStepHit.displayLabel}):** ${exactStepHit.preventionTip}"
        }

        val stepText = recipe.steps.getOrNull(stepIndex)?.lowercase(Locale.ROOT).orEmpty()
        val relevantHabit = records.firstOrNull { rec ->
            rec.count >= 2 && when (rec.issueType) {
                "BURNING" -> listOf("garlic", "fry", "sear", "paste", "sauté", "saute", "roast").any { it in stepText }
                "TOO_SALTY" -> listOf("salt", "soy", "fish sauce", "season", "stock").any { it in stepText }
                "STICKING" -> listOf("sear", "fry", "pan", "flip", "wok").any { it in stepText }
                "CURDLED" -> listOf("cream", "coconut", "yogurt", "milk", "simmer").any { it in stepText }
                "TOO_SPICY" -> listOf("chili", "chilli", "curry", "pepper", "spicy").any { it in stepText }
                else -> false
            }
        }
        return relevantHabit?.let {
            "⚠️ **Personal Habit Reminder (${it.displayLabel}):** ${it.preventionTip}"
        }
    }

    /**
     * Builds a complete summary of everything AI Coach has learned from the user.
     */
    fun buildLearnedSummary(
        records: List<CookingMistakeRecord>,
        recipe: Recipe?
    ): String {
        if (records.isEmpty()) {
            return buildString {
                append("🧠 **Your Cooking Memory is Fresh!**\n\n")
                append("I haven't recorded any kitchen mistakes or preferences yet.\n\n")
                append("Whenever something goes wrong while cooking (like *\"too salty\"*, *\"burning\"*, *\"sticking\"*, or *\"make it Halal\"*), tell me — I'll give you an instant rescue **and remember it** to warn you early next time!")
            }
        }

        val recipeId = recipe?.id
        val dishRecords = records.filter { recipeId != null && it.recipeId == recipeId }
        val otherRecords = records.filter { recipeId == null || it.recipeId != recipeId }

        return buildString {
            append("🧠 **What I've Learned About Your Cooking (${records.size} saved):**\n\n")
            if (dishRecords.isNotEmpty()) {
                append("**For ${recipe?.title ?: "this dish"}:**\n")
                dishRecords.take(5).forEach { rec ->
                    val times = if (rec.count > 1) " (${rec.count}×)" else ""
                    append("• **${rec.displayLabel}** — Step ${rec.stepIndex + 1}$times: ${rec.preventionTip}\n")
                }
                append("\n")
            }
            if (otherRecords.isNotEmpty()) {
                append("**Your General Kitchen Habits & Preferences:**\n")
                otherRecords.distinctBy { "${it.issueType}:${it.detail}" }.take(6).forEach { rec ->
                    val times = if (rec.count > 1) " (${rec.count}×)" else ""
                    append("• **${rec.displayLabel}**$times: ${rec.preventionTip}\n")
                }
                append("\n")
            }
            append("💡 *Type **\"clear my memory\"** anytime if you want to reset your learned cooking notes.*")
        }
    }

    /**
     * Cleans markdown formatting and decorative emojis so Android TextToSpeech reads smoothly.
     */
    fun stripMarkdownForSpeech(text: String): String {
        return text
            .replace("**", "")
            .replace("*", "")
            .replace("•", ". ")
            .replace("➔", " to ")
            .replace("↔", " or ")
            .replace(Regex("[\\uD83C-\\uDBFF\\uDC00-\\uDFFF]+"), "")
            .replace(Regex("[\\u2600-\\u27BF]+"), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }
}
