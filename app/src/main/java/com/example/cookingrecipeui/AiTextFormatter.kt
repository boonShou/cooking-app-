package com.example.cookingrecipeui

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Formats AI Chef responses and recipe instructions into clean, structured, easy-to-read
 * rich text (`SpannableStringBuilder`) with styled section headings, highlighted `Step N` badges,
 * hanging-indent bullets, key-value styling, and zero raw markdown symbols (`**`, `###`).
 * Also extracts cooking time and heat cues from individual recipe steps for the Steps Table.
 */
object AiTextFormatter {

    enum class LineType {
        BLANK,
        HEADING,
        STEP,
        BULLET,
        KEY_VALUE,
        PARAGRAPH
    }

    data class ParsedDisplayLine(
        val type: LineType,
        val primary: String,
        val secondary: String = "",
        val stepNumber: Int = 0
    )

    data class StepMetadata(
        val cleanText: String,
        val timeCue: String? = null,
        val heatCue: String? = null
    )

    private val leadingStepNumRegex = Regex("""^(?:step\s*)?(\d+)\s*[.):\-–]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val bulletRegex = Regex("""^[-•*▪–—]\s+(.+)$""")
    private val markdownHeadingRegex = Regex("""^#{1,4}\s+(.+)$""")
    private val keyValueRegex = Regex("""^([A-Za-z][A-Za-z0-9 &/\-]{1,24}):\s+(.+)$""")

    private val stepTimeRegex = Regex(
        """(?i)\b(\d+(?:\s*[-–to]+\s*\d+)?\s*(?:minutes?|mins?|minit|hours?|hrs?|jam|seconds?|secs?))\b"""
    )
    private val stepHeatRegex = Regex(
        """(?i)\b((?:low|medium-low|medium-high|medium|high|gentle|simmering)\s+heat|\d{3}\s*°\s*[FC]|\d{3}\s*degrees?\s*[FC]?)\b"""
    )

    private val hiddenMetaPrefixes = listOf(
        "image search:",
        "photo query:",
        "image query:"
    )

    private val previewDuplicateKeys = setOf(
        "title", "dish title", "recipe title", "dish name", "recipe name",
        "category", "food category", "country", "origin"
    )

    private val sectionHeaderKeywords = setOf(
        "ingredients", "ingredient", "steps", "step-by-step", "step-by-step instructions",
        "instructions", "directions", "method", "preparation", "how to make",
        "quick fix", "fix", "fixes", "chef tip", "pro tip", "tips", "tip",
        "why it happened", "substitutes", "substitutions", "serving suggestions", "notes",
        "bahan-bahan", "cara-cara", "材料", "步骤"
    )

    /**
     * Extracts clean instruction text plus optional time (`⏱ 10 min`) and heat (`🔥 Medium heat`)
     * cues from a recipe step for display in the Recipe Detail Steps Table.
     */
    fun extractStepMetadata(rawStep: String): StepMetadata {
        val cleaned = rawStep
            .replace(Regex("""^\s*(?:step\s*)?\d+\s*[.):\-–]\s*""", RegexOption.IGNORE_CASE), "")
            .replace("**", "")
            .replace("__", "")
            .replace(Regex("""\s+"""), " ")
            .trim()

        val timeCue = stepTimeRegex.find(cleaned)?.groupValues?.getOrNull(1)
            ?.replace(Regex("""\s+"""), " ")
            ?.trim()

        val heatCue = stepHeatRegex.find(cleaned)?.groupValues?.getOrNull(1)
            ?.replace(Regex("""\s+"""), " ")
            ?.trim()
            ?.replaceFirstChar { it.uppercase(Locale.ROOT) }

        return StepMetadata(
            cleanText = cleaned.ifBlank { rawStep.trim() },
            timeCue = timeCue,
            heatCue = heatCue
        )
    }

    /**
     * Pure JVM-testable line parser converting raw AI markdown/plain text into structured display
     * blocks (headings, steps, bullets, key-value pairs, paragraphs).
     */
    fun parseDisplayLines(
        rawText: String,
        hidePreviewDuplicates: Boolean = false
    ): List<ParsedDisplayLine> {
        if (rawText.isBlank()) return emptyList()

        val result = mutableListOf<ParsedDisplayLine>()
        var autoStepCounter = 0

        for (rawLine in rawText.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                if (result.isNotEmpty() && result.last().type != LineType.BLANK) {
                    result.add(ParsedDisplayLine(LineType.BLANK, ""))
                }
                continue
            }

            val strippedForCheck = trimmed
                .replace(Regex("""^#{1,4}\s*"""), "")
                .replace("**", "")
                .replace("__", "")
                .trim()
            val lowerCheck = strippedForCheck.lowercase(Locale.ROOT)

            if (hiddenMetaPrefixes.any { lowerCheck.startsWith(it) }) {
                continue
            }

            if (hidePreviewDuplicates) {
                val kvCheck = keyValueRegex.find(strippedForCheck)
                if (kvCheck != null && kvCheck.groupValues[1].trim().lowercase(Locale.ROOT) in previewDuplicateKeys) {
                    continue
                }
            }

            // 1. Markdown heading (`### Ingredients` or `## Steps`)
            val mdHeading = markdownHeadingRegex.find(trimmed)
            if (mdHeading != null) {
                val headingText = mdHeading.groupValues[1].replace("**", "").trim().trimEnd(':')
                if (headingText.isNotEmpty()) {
                    autoStepCounter = 0
                    result.add(ParsedDisplayLine(LineType.HEADING, decorateHeading(headingText)))
                    continue
                }
            }

            // 2. Standalone section header (`Ingredients:`, `**Steps:**`, `Quick Fix:`)
            val cleanSectionName = strippedForCheck.trimEnd(':', '：', ' ')
            if (cleanSectionName.lowercase(Locale.ROOT) in sectionHeaderKeywords) {
                autoStepCounter = 0
                result.add(ParsedDisplayLine(LineType.HEADING, decorateHeading(cleanSectionName)))
                continue
            }

            // 3. Numbered step (`1. Heat oil...` or `Step 1: ...`)
            val stepMatch = leadingStepNumRegex.find(strippedForCheck)
            if (stepMatch != null) {
                val num = stepMatch.groupValues[1].toIntOrNull() ?: (autoStepCounter + 1)
                autoStepCounter = num
                // Preserve inline **bold** / *italic* from original line after stripping the step prefix
                val body = trimmed.replace(
                    Regex("""^(?:\*\*|__)?\s*(?:step\s*)?\d+\s*[.):\-–]\s*(?:\*\*|__)?\s*""", RegexOption.IGNORE_CASE),
                    ""
                ).trim()
                if (body.isNotEmpty()) {
                    result.add(ParsedDisplayLine(LineType.STEP, body, stepNumber = num))
                    continue
                }
            }

            // 4. Bullet line (`- 2 cloves garlic`, `• Soy sauce`, `* Pinch of salt`)
            val bulletMatch = bulletRegex.find(trimmed)
            if (bulletMatch != null) {
                val body = bulletMatch.groupValues[1].trim()
                if (body.isNotEmpty()) {
                    result.add(ParsedDisplayLine(LineType.BULLET, body))
                    continue
                }
            }

            // 5. Key-Value line (`Prep Time: 20 Mins`, `Calories: 420 kcal`)
            val kvMatch = keyValueRegex.find(strippedForCheck)
            if (kvMatch != null) {
                val key = kvMatch.groupValues[1].trim()
                val value = kvMatch.groupValues[2].trim()
                if (key.length <= 22 && value.isNotEmpty()) {
                    result.add(ParsedDisplayLine(LineType.KEY_VALUE, key, value))
                    continue
                }
            }

            // 6. Regular paragraph line
            result.add(ParsedDisplayLine(LineType.PARAGRAPH, trimmed))
        }

        while (result.isNotEmpty() && result.first().type == LineType.BLANK) {
            result.removeAt(0)
        }
        while (result.isNotEmpty() && result.last().type == LineType.BLANK) {
            result.removeAt(result.lastIndex)
        }

        return result
    }

    /**
     * Converts raw AI Chef output into richly styled Android [CharSequence] using the app's
     * Sage & Charcoal palette: bold Sage headings, highlighted `Step N` badges, hanging-indent
     * bullets, crisp Key-Value styling, and inline bold/italic spans with zero raw asterisks.
     */
    fun formatAiText(
        context: Context,
        rawText: String,
        hidePreviewDuplicates: Boolean = false
    ): CharSequence {
        val parsed = parseDisplayLines(rawText, hidePreviewDuplicates = hidePreviewDuplicates)
        if (parsed.isEmpty()) return rawText.trim()

        val density = context.resources.displayMetrics.density
        val dp = { v: Int -> (v * density).toInt() }

        val sageDark = ContextCompat.getColor(context, R.color.accent_text_on_tint)
        val sagePrimary = ContextCompat.getColor(context, R.color.primary_color)
        val sageTint = ContextCompat.getColor(context, R.color.secondary_tint)
        val textPrimary = ContextCompat.getColor(context, R.color.text_primary)
        val textSecondary = ContextCompat.getColor(context, R.color.text_secondary)

        val builder = SpannableStringBuilder()

        parsed.forEachIndexed { index, line ->
            if (index > 0) {
                val prev = parsed[index - 1]
                when {
                    line.type == LineType.BLANK -> {
                        if (builder.isNotEmpty() && !builder.endsWith("\n\n")) {
                            builder.append("\n")
                        }
                        return@forEachIndexed
                    }
                    line.type == LineType.HEADING && prev.type != LineType.BLANK -> {
                        builder.append("\n\n")
                    }
                    line.type == LineType.STEP && prev.type == LineType.STEP -> {
                        builder.append("\n\n")
                    }
                    else -> {
                        builder.append("\n")
                    }
                }
            }

            when (line.type) {
                LineType.BLANK -> Unit

                LineType.HEADING -> {
                    val start = builder.length
                    builder.append(line.primary)
                    builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(ForegroundColorSpan(sageDark), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(RelativeSizeSpan(1.06f), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }

                LineType.STEP -> {
                    val lineStart = builder.length
                    val badgeText = " Step ${line.stepNumber} "
                    builder.append(badgeText)
                    val badgeEnd = builder.length
                    builder.setSpan(BackgroundColorSpan(sageTint), lineStart, badgeEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(ForegroundColorSpan(sageDark), lineStart, badgeEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(StyleSpan(Typeface.BOLD), lineStart, badgeEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(RelativeSizeSpan(0.92f), lineStart, badgeEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

                    builder.append("  ")
                    appendInlineMarkdown(builder, line.primary, textPrimary)
                    builder.setSpan(
                        LeadingMarginSpan.Standard(0, dp(10)),
                        lineStart,
                        builder.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }

                LineType.BULLET -> {
                    val lineStart = builder.length
                    builder.append("•  ")
                    builder.setSpan(ForegroundColorSpan(sagePrimary), lineStart, lineStart + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(StyleSpan(Typeface.BOLD), lineStart, lineStart + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    appendInlineMarkdown(builder, line.primary, textPrimary)
                    builder.setSpan(
                        LeadingMarginSpan.Standard(dp(6), dp(18)),
                        lineStart,
                        builder.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }

                LineType.KEY_VALUE -> {
                    val keyStart = builder.length
                    builder.append("${line.primary}: ")
                    builder.setSpan(StyleSpan(Typeface.BOLD), keyStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(ForegroundColorSpan(sageDark), keyStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    val valStart = builder.length
                    appendInlineMarkdown(builder, line.secondary, textPrimary)
                    if (line.primary.equals("Note", ignoreCase = true) || line.primary.equals("Tip", ignoreCase = true)) {
                        builder.setSpan(ForegroundColorSpan(textSecondary), valStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }

                LineType.PARAGRAPH -> {
                    appendInlineMarkdown(builder, line.primary, textPrimary)
                }
            }
        }

        return builder
    }

    private fun decorateHeading(rawHeading: String): String {
        val clean = rawHeading.trim()
        val hasLeadingEmoji = clean.firstOrNull()?.let { ch ->
            !ch.isLetterOrDigit() && ch != '(' && ch != '['
        } == true
        if (hasLeadingEmoji) return clean

        val lower = clean.lowercase(Locale.ROOT)
        val icon = when {
            "ingredient" in lower || "bahan" in lower || "材料" in lower -> "🥘 "
            "step" in lower || "instruction" in lower || "direction" in lower ||
                "method" in lower || "preparation" in lower || "how to" in lower ||
                "cara" in lower || "步骤" in lower -> "👨‍🍳 "
            "tip" in lower || "note" in lower -> "💡 "
            "fix" in lower || "troubleshoot" in lower || "why" in lower -> "🔧 "
            "substitut" in lower -> "🔄 "
            "serv" in lower || "plat" in lower -> "🍽️ "
            else -> "✨ "
        }
        return "$icon$clean"
    }

    private fun appendInlineMarkdown(
        builder: SpannableStringBuilder,
        text: String,
        defaultColor: Int
    ) {
        val startAll = builder.length
        var i = 0
        val n = text.length
        while (i < n) {
            if (i + 1 < n && text[i] == '*' && text[i + 1] == '*') {
                val end = text.indexOf("**", i + 2)
                if (end != -1) {
                    val spanStart = builder.length
                    builder.append(text.substring(i + 2, end))
                    builder.setSpan(StyleSpan(Typeface.BOLD), spanStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    i = end + 2
                    continue
                }
            }
            if (i + 1 < n && text[i] == '_' && text[i + 1] == '_') {
                val end = text.indexOf("__", i + 2)
                if (end != -1) {
                    val spanStart = builder.length
                    builder.append(text.substring(i + 2, end))
                    builder.setSpan(StyleSpan(Typeface.BOLD), spanStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    i = end + 2
                    continue
                }
            }
            if (text[i] == '*') {
                val end = text.indexOf('*', i + 1)
                if (end != -1 && end > i + 1 && !text.substring(i + 1, end).contains('\n')) {
                    val spanStart = builder.length
                    builder.append(text.substring(i + 1, end))
                    builder.setSpan(StyleSpan(Typeface.ITALIC), spanStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    i = end + 1
                    continue
                }
            }
            builder.append(text[i])
            i++
        }
        if (builder.length > startAll) {
            builder.setSpan(ForegroundColorSpan(defaultColor), startAll, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
