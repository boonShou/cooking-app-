package com.example.cookingrecipeui

import java.util.Locale

data class ParsedCookbookDish(
    val title: String,
    val category: String,
    val country: String,
    val prepTime: String,
    val calories: String,
    val description: String,
    val ingredients: List<String>,
    val steps: List<String>,
    val startPageIndex: Int,
    val photoPageIndex: Int,
    val endPageIndex: Int = startPageIndex,
    val hasVerifiedIngredients: Boolean = true
)

object CookbookPdfParser {

    private val yieldRegex = Regex(
        """(?i)(?:\b(serves|makes|yield|servings?|hidangan|porsi|untuk|portions?|pour|raciones|porciones|personen)\b[:\s]*(\d+|about\s+\d+|one|two|three|four|six|eight|ten|twelve)|(份量|分量|人份)\s*[:：]?\s*\d*)"""
    )

    private val measurementUnitRegex = Regex(
        """(?i)(?:\b|\d)(cups?|tbsp|tsp|tablespoons?|teaspoons?|ounces?|oz|pounds?|lbs?|grams?|g|kg|ml|liters?|litres?|cloves?|slices?|bunche?s?|sprigs?|inch(?:es)?|pinch(?:es)?|cans?|stalks?|leaves?|heads?|pieces?|balls?|eggs?|fillets?|thighs?|breasts?|packets?|sheets?|skins?|wrappers?|drops?|sticks?|sudu\s+besar|sudu\s+kecil|sudu\s+teh|sdb|sdt|cawan|ulas|biji|ekor|helai|batang|keping|bungkus|gelas|mangkuk|secukupnya|sedikit|cuill[èe]res?|tasses?|cucharadas?|cucharaditas?|tazas?|st[üu]ck|prise)\b"""
    )

    private val cjkMeasurementRegex = Regex(
        """\d+\s*(?:克|千克|公斤|毫升|升|勺|大勺|小勺|汤匙|茶匙|杯|个|只|根|片|瓣|块|把|碗|条|颗)|适量|少许|若干"""
    )

    private val leadingAmountRegex = Regex(
        """^([0-9¼½¾⅓⅔⅛⅜⅝⅞]+(?:\s*[-–to/]\s*[0-9¼½¾⅓⅔⅛⅜⅝⅞]+)?(?:g|kg|ml|oz|lb|lbs)?|\b(?:about|a|an|one|two|three|four|five|six|eight|ten|twelve|satu|dua|tiga|empat|lima|enam|setengah|sedikit|secukupnya)\b)\s+.*""",
        RegexOption.IGNORE_CASE
    )

    private val ingredientSubheaderRegex = Regex(
        """^(INGREDIENTS?|FILLING|DOUGH|SAUCE|SIDES|DRESSING|MARINADE|TOPPING|BROTH|PASTE|GARNISH|DIPPING SAUCE|TO SERVE|ASSEMBLY|FOR THE .+|FORMULA \d+|BAHAN(?:-BAHAN)?(?:\s+[A-Z0-9]+)?|BAHAN\s+(?:UTAMA|KISAR|TUMIS|SOS|HIASAN|PERAPAN|A|B|C)|INGR[ÉE]DIENTS?|INGREDIENTES|ZUTATEN|材料|食材|主料|辅料|配料|调料|用料)$""",
        RegexOption.IGNORE_CASE
    )

    private val stepHeaderRegex = Regex(
        """^(INSTRUCTIONS?|DIRECTIONS?|METHOD|PREPARATION|STEPS?|HOW TO MAKE|CARA(?:-CARA)?(?:\s+(?:MEMASAK|MEMBUAT|PENYEDIAAN))?|LANGKAH(?:-LANGKAH)?|PENYEDIAAN|PR[ÉE]PARATION|INSTRUCCIONES|ELABORACI[ÓO]N|ZUBEREITUNG|步骤|做法|制作方法|烹饪步骤|制法)$""",
        RegexOption.IGNORE_CASE
    )

    private val cookingVerbRegex = Regex(
        """(?i)\b(heat|stir|cook|boil|fry|stir-fry|panfry|deep-fry|bake|mix|add|place|transfer|serve|simmer|chop|grind|pour|steam|roast|grill|season|whisk|blend|cut|slice|combine|drain|bring|cover|remove|cool|spread|knead|fold|wrap|brush|sprinkle|toss|arrange|peel|mash|reduce|set aside|shake|muddle|strain|tumis|goreng|rebus|kukus|bakar|panggang|gaul|kacau|masak|didihkan|hidangkan|potong|hiris|kisar|tumbuk|perap|masukkan|tuang|celur|m[ée]langer|chauffer|cocinar|mezclar|fre[íi]r|hervir|kochen|braten|mischen)\b"""
    )

    private val cjkCookingVerbRegex = Regex(
        """(翻炒|焯水|腌制|盛出|加热|倒入|加入|炒|煮|蒸|烤|炸|切|拌|焖|炖|煎|放)"""
    )

    private val timeRegex = Regex(
        """(?i)\b(\d+(?:\s*[-–to]+\s*\d+)?\s*(?:minutes?|mins?|minit|hours?|hrs?|jam))\b|(\d+\s*(?:分钟|小时))"""
    )

    private val standalonePageNumberRegex = Regex("""^\d{1,4}$""")

    private val sentenceEndRegex = Regex("""[.!?](?:\s|$)""")

    private val proseStarterRegex = Regex(
        """^(this|the|these|those|there|here|if|when|while|in|for|on|at|my|our|one|two|you|we|although|because|like|though|as|to)\b.*""",
        RegexOption.IGNORE_CASE
    )

    private val skipPageTitleMarkers = listOf(
        "CONTENTS", "TABLE OF CONTENTS", "ACKNOWLEDGMENTS", "ACKNOWLEDGEMENTS",
        "COPYRIGHT", "INDEX", "NOTES ON INGREDIENTS", "NOTES ON ROMANIZATION",
        "ABOUT THIS BOOK", "ABOUT THE AUTHOR", "BIBLIOGRAPHY", "METRIC CONVERSION",
        "DEDICATION", "CREDITS", "GLOSSARY", "RESOURCES", "PANTRY"
    )

    private val storyCaptionKeywords = setOf(
        "story", "stories", "market", "street", "streets", "alley", "soi ",
        "canal", "khlong", "river", "temple", "wat ", "shrine", "vendor",
        "vendors", "hawker", "stall", "neighborhood", "chinatown", "yaowarat",
        "memories", "memory", "childhood", "history", "journey", "life in",
        "heart of", "morning in", "evening in", "night in", "chapter",
        "introduction", "preface", "foreword", "epilogue", "about the author",
        "portrait", "shophouse", "shopfront", "cityscape", "monk", "boat",
        "floating market", "train", "tuk-tuk", "bicycle", "palace", "district",
        "travel", "essay", "memoir", "tradition", "heritage"
    )

    private val dishFoodKeywords = setOf(
        "curry", "soup", "salad", "noodle", "noodles", "rice", "chicken", "pork",
        "beef", "fish", "shrimp", "prawn", "crab", "duck", "egg", "eggs", "tofu",
        "cake", "pie", "pudding", "dumpling", "dumplings", "roll", "rolls",
        "skewer", "skewers", "satay", "tea", "coffee", "sauce", "paste", "dip",
        "relish", "stir-fry", "fried", "steamed", "grilled", "roasted", "braised",
        "stew", "omelet", "omelette", "pancake", "dessert", "sweet", "pizza",
        "burger", "pasta", "bread", "cookie", "tart", "custard", "porridge",
        "congee", "broth", "meatball", "sausage", "ribs", "wings", "squid",
        "mussel", "clam", "oyster", "banana", "mango", "coconut", "sticky rice",
        "pad thai", "tom yum", "som tam", "laksa", "ramen", "sushi", "taco"
    )

    /**
     * Returns true when a PDF page is a narrative story, travel essay, cultural background,
     * author note, or story-photo caption rather than a recipe with ingredients to prepare.
     */
    fun isStoryOrEssayPage(rawText: String): Boolean {
        if (rawText.isBlank()) return false
        val lines = rawText.lines()
            .map { cleanPdfLigatures(it).trim() }
            .filter { it.isNotEmpty() && !standalonePageNumberRegex.matches(it) }
        if (lines.isEmpty()) return false

        val stats = analyzePage(lines)
        // Pages containing actual recipe ingredients or explicit yield + ingredient are recipes, not stories
        if (stats.ingredientLineCount >= 2 ||
            (stats.hasYieldLine && stats.ingredientLineCount >= 1) ||
            lines.any { isExplicitIngredientHeader(it) }
        ) {
            return false
        }

        if (isBackMatterOrIndexPage(lines) || isChapterBreakPage(lines)) {
            return true
        }

        val joined = lines.joinToString(" ")
        val lower = joined.lowercase(Locale.ROOT)
        val sentenceCount = sentenceEndRegex.findAll(joined).count()
        val hasNumberedSteps = lines.any { Regex("""^\d+[.)]\s+.*""").matches(it) }

        // Long narrative prose without ingredients or cooking instructions -> story/essay page
        if (joined.length >= 180 && stats.ingredientLineCount == 0 && !stats.hasYieldLine) {
            if (sentenceCount >= 2 && stats.cookingVerbCount <= 1 && !hasNumberedSteps) {
                return true
            }
            if (joined.length >= 340 && stats.cookingVerbCount <= 2 && !hasNumberedSteps) {
                return true
            }
        }

        // Short caption describing a street/market/temple/travel story instead of a dish
        if (joined.length < 180 && stats.ingredientLineCount == 0 && !stats.hasYieldLine) {
            val hasStoryKeyword = storyCaptionKeywords.any { it in lower }
            val hasDishKeyword = dishFoodKeywords.any { it in lower }
            if (hasStoryKeyword && !hasDishKeyword) {
                return true
            }
            if (joined.length >= 55 && sentenceCount >= 1 && joined.endsWith(".") &&
                stats.cookingVerbCount == 0 && !hasDishKeyword
            ) {
                return true
            }
        }

        return false
    }

    /**
     * Returns true if a page is eligible to hold a dedicated dish photo (e.g., full-bleed photo
     * page with no text or a short non-story dish caption). Rejects story/essay/index/chapter pages.
     */
    fun isValidDishPhotoPage(rawText: String): Boolean {
        if (rawText.isBlank()) return true
        val lines = rawText.lines()
            .map { cleanPdfLigatures(it).trim() }
            .filter { it.isNotEmpty() && !standalonePageNumberRegex.matches(it) }
        if (lines.isEmpty()) return true
        if (isBackMatterOrIndexPage(lines) || isChapterBreakPage(lines) || isStoryOrEssayPage(rawText)) {
            return false
        }
        val totalLen = lines.sumOf { it.length }
        return totalLen <= 220
    }

    /**
     * Parses an entire cookbook PDF (list of page texts indexed 0..N-1) into distinct recipes.
     * Reads ALL pages of the PDF, skips narrative story/essay and index pages, and ensures every
     * extracted section contains real ingredients to prepare.
     */
    fun parseCookbookPages(pageTexts: List<String>): List<ParsedCookbookDish> {
        if (pageTexts.isEmpty()) return emptyList()

        val bookDefaultCountry = detectBookDefaultCountry(pageTexts)
        val results = mutableListOf<ParsedCookbookDish>()
        val seenTitles = mutableSetOf<String>()

        var currentTitle: String? = null
        var currentStartPage = -1
        var currentEndPage = -1
        var currentPhotoPage = -1
        var lastFlushedEndPage = -1
        val currentLines = mutableListOf<String>()
        var consecutiveNonRecipePages = 0

        fun cleanedPageLines(rawText: String): List<String> {
            return rawText.lines()
                .map { cleanPdfLigatures(it).trim() }
                .filter { it.isNotEmpty() && !standalonePageNumberRegex.matches(it) }
        }

        fun flushCurrentRecipe() {
            val title = currentTitle
            if (title != null && currentLines.isNotEmpty()) {
                val resolvedEndPage = if (currentEndPage >= currentStartPage) currentEndPage else currentStartPage
                val built = buildRecipeFromCollectedLines(
                    rawTitle = title,
                    collectedLines = currentLines,
                    startPageIndex = currentStartPage,
                    endPageIndex = resolvedEndPage,
                    photoPageIndex = currentPhotoPage,
                    bookDefaultCountry = bookDefaultCountry
                )
                if (built != null) {
                    val normalizedKey = built.title.lowercase(Locale.ROOT)
                        .replace(Regex("[^a-z0-9]"), "")
                    if (normalizedKey.length >= 3 && seenTitles.add(normalizedKey)) {
                        results.add(built)
                    }
                }
                if (resolvedEndPage > lastFlushedEndPage) {
                    lastFlushedEndPage = resolvedEndPage
                }
            }
            currentTitle = null
            currentStartPage = -1
            currentEndPage = -1
            currentPhotoPage = -1
            currentLines.clear()
            consecutiveNonRecipePages = 0
        }

        for (pageIdx in pageTexts.indices) {
            val rawText = pageTexts[pageIdx]
            if (rawText.isBlank()) continue

            val lines = cleanedPageLines(rawText)
            if (lines.isEmpty()) continue

            // Skip back-matter / index / TOC pages without early-breaking so ALL pages are read
            if (isBackMatterOrIndexPage(lines)) {
                flushCurrentRecipe()
                continue
            }

            // Skip narrative story / travel essay pages so story text never creates or pollutes recipes
            if (isStoryOrEssayPage(rawText)) {
                flushCurrentRecipe()
                continue
            }

            val pageStats = analyzePage(lines)

            // Check if this page starts a brand-new recipe
            val startsNewRecipe = isRecipeStartPage(lines, pageStats, hasActiveRecipe = currentTitle != null)

            if (startsNewRecipe) {
                flushCurrentRecipe()

                val onPageTitle = extractOnPageTitle(lines)
                val prev1Idx = pageIdx - 1
                var resolvedTitle: String? = null
                var resolvedStartPage = pageIdx
                var resolvedPhotoPage = pageIdx
                var introLinesFromPrevPage: List<String> = emptyList()

                if (onPageTitle != null) {
                    val adjacentCaption = if (prev1Idx > lastFlushedEndPage && prev1Idx >= 0 && !isStoryOrEssayPage(pageTexts[prev1Idx])) {
                        extractPhotoPageCaption(cleanedPageLines(pageTexts[prev1Idx]))
                    } else {
                        null
                    }
                    resolvedTitle = chooseBestTitle(adjacentCaption, onPageTitle, pageIdx + 1)
                    resolvedPhotoPage = if (adjacentCaption != null) prev1Idx else pageIdx
                } else if (prev1Idx > lastFlushedEndPage && prev1Idx >= 0) {
                    // Multi-page recipe intro where title & story intro are on prev1 (and photo caption may be on prev2)
                    val prev1Raw = pageTexts[prev1Idx]
                    val prev1Lines = cleanedPageLines(prev1Raw)
                    val prev1Caption = if (!isStoryOrEssayPage(prev1Raw)) extractPhotoPageCaption(prev1Lines) else null

                    if (prev1Caption != null) {
                        resolvedTitle = prev1Caption
                        resolvedPhotoPage = prev1Idx
                    } else if (prev1Lines.isNotEmpty() && !isBackMatterOrIndexPage(prev1Lines) && !isChapterBreakPage(prev1Lines)) {
                        val prev1Title = extractOnPageTitle(prev1Lines)
                        if (prev1Title != null) {
                            val prev2Idx = pageIdx - 2
                            val prev2Caption = if (
                                !prev1Title.contains("(") &&
                                prev2Idx > lastFlushedEndPage &&
                                prev2Idx >= 0 &&
                                !isStoryOrEssayPage(pageTexts[prev2Idx])
                            ) {
                                extractPhotoPageCaption(cleanedPageLines(pageTexts[prev2Idx]))
                            } else {
                                null
                            }
                            resolvedTitle = chooseBestTitle(prev2Caption, prev1Title, pageIdx + 1)
                            resolvedStartPage = prev1Idx
                            resolvedPhotoPage = if (prev2Caption != null) prev2Idx else prev1Idx
                            introLinesFromPrevPage = prev1Lines
                        }
                    }
                }

                // If no title was found anywhere on this page or preceding intro/caption pages, skip stray fragment
                if (resolvedTitle == null) {
                    continue
                }

                currentTitle = resolvedTitle
                currentStartPage = resolvedStartPage
                currentEndPage = pageIdx
                currentPhotoPage = resolvedPhotoPage
                if (introLinesFromPrevPage.isNotEmpty()) {
                    currentLines.addAll(introLinesFromPrevPage)
                }
                currentLines.addAll(lines)
                consecutiveNonRecipePages = 0
            } else if (currentTitle != null) {
                // Stop appending if we hit a chapter cover, a photo caption page for the next dish, or long non-cooking narrative
                if (isChapterBreakPage(lines) || extractPhotoPageCaption(lines) != null) {
                    flushCurrentRecipe()
                } else if (pageStats.ingredientLineCount == 0 && pageStats.cookingVerbCount == 0 && lines.size > 8) {
                    consecutiveNonRecipePages++
                    if (consecutiveNonRecipePages >= 2) {
                        flushCurrentRecipe()
                    }
                } else {
                    consecutiveNonRecipePages = 0
                    currentEndPage = pageIdx
                    currentLines.addAll(lines)
                }
            }
        }

        flushCurrentRecipe()
        return results
    }

    /**
     * Normalizes a dish title into a stable deduplication key supporting both Latin and CJK scripts.
     */
    fun normalizeTitleKey(title: String): String {
        val cleaned = title.lowercase(Locale.ROOT)
            .replace(Regex("""\([^)]*\)"""), " ")
            .replace(Regex("""[^\p{L}\p{N}]"""), "")
        return cleaned
    }

    /**
     * Detects when PDFBox extracted garbled custom-font / CID-encoded glyphs or virtually no
     * readable text, signalling that Pass 2 ML Kit OCR should be run regardless of page count.
     */
    fun isGarbledOrUnreadablePdfText(pageTexts: List<String>): Boolean {
        val nonBlank = pageTexts.map { it.trim() }.filter { it.length >= 12 }
        if (nonBlank.isEmpty()) return true

        var garbledPages = 0
        var totalNonSpace = 0
        var totalCorruptChars = 0

        for (page in nonBlank) {
            var nonSpace = 0
            var corrupt = 0
            var letterOrDigit = 0
            for (ch in page) {
                if (ch.isWhitespace()) continue
                nonSpace++
                val code = ch.code
                val isReplacementOrPua = ch == '\uFFFD' ||
                    code in 0xE000..0xF8FF ||
                    (code < 0x20 && ch != '\n' && ch != '\r' && ch != '\t')
                if (isReplacementOrPua) {
                    corrupt++
                } else if (ch.isLetterOrDigit()) {
                    letterOrDigit++
                }
            }
            totalNonSpace += nonSpace
            totalCorruptChars += corrupt

            val words = Regex("""[\p{L}]{2,}""").findAll(page).count()
            val cjkChars = page.count { it.code in 0x4E00..0x9FFF }
            val corruptRatio = corrupt.toFloat() / nonSpace.coerceAtLeast(1)
            val readableRatio = letterOrDigit.toFloat() / nonSpace.coerceAtLeast(1)

            val pageLooksGarbled = corruptRatio >= 0.18f ||
                readableRatio < 0.35f ||
                (nonSpace >= 60 && words < 3 && cjkChars < 6)
            if (pageLooksGarbled) {
                garbledPages++
            }
        }

        val overallCorruptRatio = totalCorruptChars.toFloat() / totalNonSpace.coerceAtLeast(1)
        val garbledPageRatio = garbledPages.toFloat() / nonBlank.size
        return overallCorruptRatio >= 0.15f || garbledPageRatio >= 0.60f
    }

    /**
     * Flexible secondary parser for cookbooks that don't follow classic single-recipe-per-page English
     * formatting:
     * - Multiple compact recipes/menus on the SAME page (e.g., 2–4 recipes per page, café/drink menus)
     * - Multilingual cookbooks (Malay/Indonesian `Bahan-bahan / Cara-cara`, Chinese `材料 / 步骤`,
     *   French/Spanish/German headings)
     * - Text-only e-books without "Serves/Makes" lines
     */
    fun parseFlexibleCookbookPages(
        pageTexts: List<String>,
        bookDefaultCountry: String? = null
    ): List<ParsedCookbookDish> {
        if (pageTexts.isEmpty()) return emptyList()
        val resolvedDefaultCountry = bookDefaultCountry ?: detectBookDefaultCountry(pageTexts)
        val results = mutableListOf<ParsedCookbookDish>()
        val seenKeys = mutableSetOf<String>()

        val numberedRecipeTitleRegex = Regex(
            """^(?:(?:recipe|menu|dish|resepi|resipi)\s*#?\d+\s*[:.\-–]?\s*|\d+[.)]\s+)(.+)$""",
            RegexOption.IGNORE_CASE
        )

        for (pageIdx in pageTexts.indices) {
            val rawText = pageTexts[pageIdx]
            if (rawText.isBlank()) continue

            val lines = rawText.lines()
                .map { cleanPdfLigatures(it).trim() }
                .filter { it.isNotEmpty() && !standalonePageNumberRegex.matches(it) }
            if (lines.size < 3) continue
            if (isBackMatterOrIndexPage(lines) || isChapterBreakPage(lines) || isStoryOrEssayPage(rawText)) {
                continue
            }

            // Segment a page into 1 or more recipe blocks if multiple recipes share one page
            val segments = mutableListOf<MutableList<String>>()
            var currentSegment = mutableListOf<String>()
            var segSeenIngredients = false
            var segSeenStepsOrFinish = false

            fun isExplicitHeaderLine(line: String): Boolean {
                val stripped = line.trimEnd(':', '：', ' ')
                return isExplicitIngredientHeader(stripped) || yieldRegex.containsMatchIn(line)
            }

            fun looksLikeFreshRecipeTitle(line: String, nextLine: String?): Boolean {
                if (line.length !in 3..75) return false
                if (looksLikeIngredientLine(line) || isExplicitHeaderLine(line)) return false
                val stripped = line.trimEnd(':', '：', ' ')
                if (stepHeaderRegex.matches(stripped) || ingredientSubheaderRegex.matches(stripped)) return false
                if (line.endsWith(".") && line.length > 40) return false

                if (numberedRecipeTitleRegex.matches(line)) {
                    // Only treat numbered line as a new recipe title if we're NOT inside a steps list
                    // OR if the next line is an ingredient/yield header
                    if (!segSeenStepsOrFinish || (nextLine != null && (isExplicitHeaderLine(nextLine) || looksLikeIngredientLine(nextLine)))) {
                        val hasRecipePrefix = line.lowercase(Locale.ROOT).let {
                            it.startsWith("recipe") || it.startsWith("menu") || it.startsWith("dish") ||
                                it.startsWith("resepi") || it.startsWith("resipi")
                        }
                        if (hasRecipePrefix) return true
                        if (nextLine != null && isExplicitHeaderLine(nextLine)) return true
                    }
                    return false
                }

                val nextIsRecipeBody = nextLine != null && (
                    isExplicitHeaderLine(nextLine) ||
                        looksLikeIngredientLine(nextLine)
                    )
                val isShortTitle = line.split(Regex("""\s+""")).size <= 8 &&
                    !proseStarterRegex.matches(line) &&
                    isReadableLine(line)
                return isShortTitle && nextIsRecipeBody
            }

            for (i in lines.indices) {
                val line = lines[i]
                val nextLine = lines.getOrNull(i + 1)
                val stripped = line.trimEnd(':', '：', ' ')

                val startsSecondRecipe = currentSegment.size >= 4 &&
                    segSeenIngredients &&
                    (
                        (segSeenStepsOrFinish && looksLikeFreshRecipeTitle(line, nextLine)) ||
                            (looksLikeFreshRecipeTitle(line, nextLine) && nextLine != null && isExplicitHeaderLine(nextLine))
                        )

                if (startsSecondRecipe) {
                    segments.add(currentSegment)
                    currentSegment = mutableListOf()
                    segSeenIngredients = false
                    segSeenStepsOrFinish = false
                }

                currentSegment.add(line)

                if (isExplicitIngredientHeader(stripped) || looksLikeIngredientLine(line)) {
                    segSeenIngredients = true
                }
                if (stepHeaderRegex.matches(stripped) ||
                    (segSeenIngredients && (cookingVerbRegex.containsMatchIn(line) || cjkCookingVerbRegex.containsMatchIn(line)))
                ) {
                    segSeenStepsOrFinish = true
                }
            }
            if (currentSegment.isNotEmpty()) {
                segments.add(currentSegment)
            }

            for (segment in segments) {
                val segStats = analyzePage(segment)
                val hasEnoughSignals = segStats.ingredientLineCount >= 2 ||
                    (segStats.hasIngredientHeader && segStats.ingredientLineCount >= 1) ||
                    (segStats.hasYieldLine && segStats.ingredientLineCount >= 1)
                if (!hasEnoughSignals) continue

                val firstLineMatch = numberedRecipeTitleRegex.find(segment.first())
                val candidateTitle = if (firstLineMatch != null &&
                    !looksLikeIngredientLine(segment.first()) &&
                    segment.first().length <= 75
                ) {
                    firstLineMatch.groupValues[1].trim()
                } else {
                    extractFlexibleTitle(segment)
                } ?: continue

                val built = buildRecipeFromCollectedLines(
                    rawTitle = candidateTitle,
                    collectedLines = segment,
                    startPageIndex = pageIdx,
                    endPageIndex = pageIdx,
                    photoPageIndex = pageIdx,
                    bookDefaultCountry = resolvedDefaultCountry,
                    allowWithoutStrictIngredients = false
                )
                if (built != null) {
                    val key = normalizeTitleKey(built.title)
                    if (key.length >= 2 && seenKeys.add(key)) {
                        results.add(built)
                    }
                }
            }
        }

        return results
    }

    /**
     * Identifies page indices that look like potential recipe/menu pages NOT yet extracted by the
     * fast rule parsers, ranked strongest-first so on-device Offline AI can rescue them efficiently.
     */
    fun findCandidateRecipePagesForAi(
        pageTexts: List<String>,
        alreadyCoveredPages: Set<Int>
    ): List<Int> {
        if (pageTexts.isEmpty()) return emptyList()
        val scored = mutableListOf<Pair<Int, Int>>()

        for (pageIdx in pageTexts.indices) {
            if (pageIdx in alreadyCoveredPages) continue
            val rawText = pageTexts[pageIdx]
            if (rawText.trim().length < 55) continue

            val lines = rawText.lines()
                .map { cleanPdfLigatures(it).trim() }
                .filter { it.isNotEmpty() && !standalonePageNumberRegex.matches(it) }
            if (lines.size < 3) continue
            if (isBackMatterOrIndexPage(lines) || isChapterBreakPage(lines) || isStoryOrEssayPage(rawText)) {
                continue
            }

            val stats = analyzePage(lines)
            val lower = rawText.lowercase(Locale.ROOT)
            val bulletOrNumberLines = lines.count { line ->
                line.startsWith("•") || line.startsWith("- ") || line.startsWith("* ") ||
                    Regex("""^\d+[.)]\s+.*""").matches(line) ||
                    Regex("""^[0-9¼½¾⅓⅔]+\s+\S+.*""").matches(line)
            }
            val hasStepHeader = lines.any { stepHeaderRegex.matches(it.trimEnd(':', '：', ' ')) }
            val hasFoodWord = dishFoodKeywords.any { it in lower } ||
                Regex("""(ayam|ikan|daging|udang|nasi|mee|mi|sup|kari|sambal|kek|kuih|minuman|teh|kopi|鸡|猪|牛|鱼|虾|饭|面|汤|菜|蛋糕|茶|咖啡)""", RegexOption.IGNORE_CASE)
                    .containsMatchIn(rawText)

            var score = 0
            if (stats.hasIngredientHeader) score += 4
            if (hasStepHeader) score += 3
            if (stats.hasYieldLine) score += 3
            score += stats.ingredientLineCount.coerceAtMost(6)
            if (stats.cookingVerbCount >= 1) score += 2
            if (bulletOrNumberLines >= 2) score += 2
            if (hasFoodWord) score += 2

            if (score >= 4) {
                scored.add(pageIdx to score)
            }
        }

        return scored
            .sortedWith(compareByDescending<Pair<Int, Int>> { it.second }.thenBy { it.first })
            .map { it.first }
    }

    /**
     * Fallback parser for a single short menu/recipe page (e.g., 1-page restaurant menu or scanned page).
     */
    fun parseSingleMenuPage(rawText: String, pageIdx: Int, bookDefaultCountry: String? = null): List<ParsedCookbookDish> {
        if (isStoryOrEssayPage(rawText)) return emptyList()
        val lines = rawText.lines()
            .map { cleanPdfLigatures(it).trim() }
            .filter { it.length > 1 && !standalonePageNumberRegex.matches(it) }
        if (lines.isEmpty()) return emptyList()

        val title = extractOnPageTitle(lines) ?: lines.firstOrNull { isReadableEnglishLine(it) } ?: "Menu Page ${pageIdx + 1}"
        val built = buildRecipeFromCollectedLines(
            rawTitle = title,
            collectedLines = lines,
            startPageIndex = pageIdx,
            endPageIndex = pageIdx,
            photoPageIndex = pageIdx,
            bookDefaultCountry = bookDefaultCountry,
            allowWithoutStrictIngredients = true
        )
        return listOfNotNull(built)
    }

    fun detectBookDefaultCountry(pageTexts: List<String>): String? {
        val sampleText = pageTexts.take(18).joinToString("\n").lowercase(Locale.ROOT)
        if (sampleText.isBlank()) return null

        val countrySignals = listOf(
            "🇹🇭 Thailand" to listOf("thailand", "bangkok", "thai ", "siam"),
            "🇲🇾 Malaysia" to listOf("malaysia", "malaysian", "kuala lumpur", "penang", "nyonya"),
            "🇯🇵 Japan" to listOf("japan", "japanese", "tokyo", "kyoto", "izakaya", "washoku"),
            "🇮🇹 Italy" to listOf("italy", "italian", "rome", "tuscany", "sicily", "napoli"),
            "🇲🇽 Mexico" to listOf("mexico", "mexican", "oaxaca", "yucatan"),
            "🇨🇳 China" to listOf("china", "chinese", "sichuan", "cantonese", "beijing"),
            "🇰🇷 Korea" to listOf("korea", "korean", "seoul"),
            "🇫🇷 France" to listOf("france", "french", "paris", "provence", "bistro"),
            "🇮🇳 India" to listOf("india", "indian", "mumbai", "delhi", "punjabi"),
            "🇬🇷 Greece" to listOf("greece", "greek", "athens", "aegean"),
            "🇻🇳 Vietnam" to listOf("vietnam", "vietnamese", "hanoi", "saigon"),
            "🇪🇸 Spain" to listOf("spain", "spanish", "madrid", "barcelona"),
            "🇬🇧 United Kingdom" to listOf("british", "england", "london", "scotland"),
            "🇳🇴 Norway" to listOf("norway", "norwegian", "nordic", "scandinavian"),
            "🇺🇸 USA" to listOf("american cooking", "united states", "new york", "southern kitchen")
        )

        var bestCountry: String? = null
        var bestCount = 0

        for ((country, keywords) in countrySignals) {
            var count = 0
            for (kw in keywords) {
                var idx = sampleText.indexOf(kw)
                while (idx != -1) {
                    count++
                    idx = sampleText.indexOf(kw, idx + kw.length)
                }
            }
            if (count > bestCount && count >= 2) {
                bestCount = count
                bestCountry = country
            }
        }
        return bestCountry
    }

    fun determineCategory(textLower: String, detectedLabels: List<String> = emptyList()): String {
        val labelPairs = detectedLabels.map { it to 0.75f }
        return SmartCategoryClassifier.classify(
            title = textLower,
            ingredients = emptyList(),
            photoLabels = labelPairs
        ).category
    }

    fun determineCountry(
        titleLower: String,
        bodyLower: String,
        detectedLabels: List<String> = emptyList(),
        category: String = "Western",
        bookDefaultCountry: String? = null
    ): String {
        val strictTitleCountry = matchStrictNationalityOrSignature(titleLower)
        if (strictTitleCountry != null) return strictTitleCountry

        if (bookDefaultCountry != null) return bookDefaultCountry

        val dishTitleCountry = matchDishKeywordCountry(titleLower, detectedLabels)
        if (dishTitleCountry != null) return dishTitleCountry

        val strictBodyCountry = matchStrictNationalityOrSignature(bodyLower)
        if (strictBodyCountry != null) return strictBodyCountry

        val dishBodyCountry = matchDishKeywordCountry(bodyLower, detectedLabels)
        if (dishBodyCountry != null) return dishBodyCountry

        return when (category) {
            "Pizza", "Coffee" -> "🇮🇹 Italy"
            "Burger", "Breakfast", "Western" -> "🇺🇸 USA"
            "Asian" -> "🇯🇵 Japan"
            "Healthy" -> "🇬🇷 Greece"
            "Dessert" -> "🇫🇷 France"
            else -> "🌍 International"
        }
    }

    private fun matchStrictNationalityOrSignature(textLower: String): String? {
        return when {
            "italian" in textLower || "italy" in textLower || "risotto" in textLower ||
                "tiramisu" in textLower || "lasagna" in textLower || "gnocchi" in textLower ||
                "carbonara" in textLower || "bolognese" in textLower || "margherita" in textLower ||
                "focaccia" in textLower -> "🇮🇹 Italy"

            "japanese" in textLower || "japan" in textLower || "sushi" in textLower ||
                "sashimi" in textLower || "ramen" in textLower || "udon" in textLower ||
                "tempura" in textLower || "yakitori" in textLower || "gyoza" in textLower ||
                "teriyaki" in textLower || "donburi" in textLower -> "🇯🇵 Japan"

            "mexican" in textLower || "mexico" in textLower || "taco" in textLower ||
                "burrito" in textLower || "quesadilla" in textLower || "enchilada" in textLower ||
                "guacamole" in textLower || "fajita" in textLower -> "🇲🇽 Mexico"

            "malaysian" in textLower || "malaysia" in textLower || "nasi lemak" in textLower ||
                "rendang" in textLower || "laksa" in textLower || "roti canai" in textLower ||
                "char kway teow" in textLower || "bak kut teh" in textLower -> "🇲🇾 Malaysia"

            "thai" in textLower || "thailand" in textLower || "bangkok" in textLower ||
                "pad thai" in textLower || "tom yum" in textLower || "tom kha" in textLower ||
                "massaman" in textLower || "som tam" in textLower || "pan sip" in textLower ||
                "po pia" in textLower || "nam prik" in textLower || "nam pla" in textLower ||
                "khao " in textLower || "kaeng " in textLower || "phat " in textLower -> "🇹🇭 Thailand"

            "chinese" in textLower || "china" in textLower || "sichuan" in textLower ||
                "szechuan" in textLower || "cantonese" in textLower || "kung pao" in textLower ||
                "peking" in textLower || "mapo" in textLower -> "🇨🇳 China"

            "korean" in textLower || "korea" in textLower || "kimchi" in textLower ||
                "bibimbap" in textLower || "bulgogi" in textLower || "tteokbokki" in textLower ||
                "gochujang" in textLower || "kimbap" in textLower || "japchae" in textLower -> "🇰🇷 Korea"

            "french" in textLower || "france" in textLower || "croissant" in textLower ||
                "ratatouille" in textLower || "quiche" in textLower || "souffle" in textLower ||
                "macaron" in textLower -> "🇫🇷 France"

            "indian" in textLower || "india" in textLower || "tikka" in textLower ||
                "masala" in textLower || "biryani" in textLower || "naan" in textLower ||
                "tandoori" in textLower || "samosa" in textLower || "paneer" in textLower ||
                "korma" in textLower -> "🇮🇳 India"

            "greek" in textLower || "greece" in textLower || "tzatziki" in textLower ||
                "gyros" in textLower || "souvlaki" in textLower || "moussaka" in textLower -> "🇬🇷 Greece"

            "norwegian" in textLower || "norway" in textLower || "nordic" in textLower -> "🇳🇴 Norway"

            "british" in textLower || "england" in textLower || "fish and chips" in textLower ||
                "shepherd's pie" in textLower || "yorkshire pudding" in textLower -> "🇬🇧 United Kingdom"

            "spanish" in textLower || "spain" in textLower || "paella" in textLower ||
                "gazpacho" in textLower || "churro" in textLower -> "🇪🇸 Spain"

            "vietnamese" in textLower || "vietnam" in textLower || "pho" in textLower ||
                "banh mi" in textLower -> "🇻🇳 Vietnam"

            "american" in textLower || "usa" in textLower -> "🇺🇸 USA"

            else -> null
        }
    }

    private fun matchDishKeywordCountry(textLower: String, detectedLabels: List<String>): String? {
        return when {
            "pizza" in textLower || "pasta" in textLower || "spaghetti" in textLower || "penne" in textLower ||
                "ravioli" in textLower || "parmesan" in textLower || "mozzarella" in textLower ||
                "pesto" in textLower || "gelato" in textLower ||
                detectedLabels.any { "pizza" in it || "pasta" in it || "spaghetti" in it || "lasagna" in it || "risotto" in it } -> "🇮🇹 Italy"

            "soba" in textLower || "miso" in textLower || "matcha" in textLower || "edamame" in textLower ||
                detectedLabels.any { "sushi" in it || "ramen" in it || "tempura" in it || "udon" in it } -> "🇯🇵 Japan"

            "nacho" in textLower || "salsa" in textLower || "tortilla" in textLower ||
                "jalapeno" in textLower || "chipotle" in textLower ||
                detectedLabels.any { "taco" in it || "burrito" in it || "nacho" in it || "quesadilla" in it } -> "🇲🇽 Mexico"

            "satay" in textLower || "sambal" in textLower || "mee goreng" in textLower ||
                detectedLabels.any { "satay" in it || "laksa" in it || "rendang" in it } -> "🇲🇾 Malaysia"

            "green curry" in textLower || "red curry" in textLower || "kai " in textLower ||
                "mu " in textLower || "pla " in textLower -> "🇹🇭 Thailand"

            "dim sum" in textLower || "dumpling" in textLower || "fried rice" in textLower || "chow mein" in textLower ||
                "wonton" in textLower || "bao" in textLower ||
                detectedLabels.any { "dumpling" in it || "dim sum" in it || "wonton" in it || "wok" in it } -> "🇨🇳 China"

            "crepe" in textLower || "baguette" in textLower ||
                detectedLabels.any { "croissant" in it || "crepe" in it || "baguette" in it || "macaron" in it } -> "🇫🇷 France"

            "dal" in textLower -> "🇮🇳 India"

            "feta" in textLower || "mediterranean" in textLower -> "🇬🇷 Greece"

            "salmon" in textLower || "smoked salmon" in textLower -> "🇳🇴 Norway"

            "cottage pie" in textLower || "scone" in textLower || "english breakfast" in textLower -> "🇬🇧 United Kingdom"

            "tapas" in textLower -> "🇪🇸 Spain"

            "burger" in textLower || "hamburger" in textLower || "cheeseburger" in textLower || "pancake" in textLower ||
                "waffle" in textLower || "bbq" in textLower || "hot dog" in textLower ||
                detectedLabels.any { "burger" in it || "hamburger" in it || "pancake" in it || "waffle" in it } -> "🇺🇸 USA"

            else -> null
        }
    }

    private data class PageStats(
        val hasYieldLine: Boolean,
        val hasIngredientHeader: Boolean,
        val ingredientLineCount: Int,
        val cookingVerbCount: Int
    )

    private fun analyzePage(lines: List<String>): PageStats {
        var hasYield = false
        var hasHeader = false
        var ingredientCount = 0
        var verbCount = 0

        for (line in lines) {
            val stripped = line.trimEnd(':', '：', ' ')
            if (yieldRegex.containsMatchIn(line)) hasYield = true
            if (isExplicitIngredientHeader(stripped) || ingredientSubheaderRegex.matches(stripped)) {
                hasHeader = true
            }
            if (looksLikeIngredientLine(line)) {
                ingredientCount++
            }
            if ((cookingVerbRegex.containsMatchIn(line) && line.length > 30) ||
                (cjkCookingVerbRegex.containsMatchIn(line) && line.length >= 10)
            ) {
                verbCount++
            }
        }
        return PageStats(hasYield, hasHeader, ingredientCount, verbCount)
    }

    private fun isExplicitIngredientHeader(line: String): Boolean {
        val clean = line.trim().trimEnd(':', '：', ' ').uppercase(Locale.ROOT)
        return clean in setOf(
            "INGREDIENTS", "INGREDIENT",
            "BAHAN", "BAHAN-BAHAN", "BAHAN BAHAN", "BAHAN UTAMA",
            "INGRÉDIENTS", "INGREDIENTES", "ZUTATEN",
            "材料", "食材", "主料", "用料", "配料"
        )
    }

    private fun isRecipeStartPage(lines: List<String>, stats: PageStats, hasActiveRecipe: Boolean): Boolean {
        // Explicit "INGREDIENTS" / "Bahan-bahan" / "材料" heading paired with ingredient items
        if (lines.any { isExplicitIngredientHeader(it) } && stats.ingredientLineCount >= 2) {
            return true
        }
        // Standard cookbook start: "Makes ..." / "Serves ..." + multiple measurement lines
        if (stats.hasYieldLine && stats.ingredientLineCount >= 2) {
            return true
        }
        // Recipe starts with a short header + intro + ingredient section (no explicit Serves line)
        if (!hasActiveRecipe && stats.ingredientLineCount >= 4) {
            return true
        }
        // New recipe starting right after previous recipe finished (title lines + subheader/ingredients)
        if (hasActiveRecipe && stats.hasIngredientHeader && stats.ingredientLineCount >= 3 && hasTitleHeaderAtTop(lines)) {
            return true
        }
        // Also detect recipes where "Makes..." isn't matched but an uppercase title + >=4 ingredients appear
        if (hasActiveRecipe && stats.ingredientLineCount >= 4 && hasTitleHeaderAtTop(lines)) {
            return true
        }
        return false
    }

    private fun hasTitleHeaderAtTop(lines: List<String>): Boolean {
        return extractOnPageTitle(lines) != null
    }

    private fun isBackMatterOrIndexPage(lines: List<String>): Boolean {
        val firstUpper = lines.firstOrNull()?.uppercase(Locale.ROOT).orEmpty()
        if (skipPageTitleMarkers.any { firstUpper == it || firstUpper.startsWith("$it ") }) {
            return true
        }
        // Detect dense index pages where many lines end with page numbers (e.g., "Chicken, 45, 89")
        val indexLikeLines = lines.count { Regex(""".*,\s*\d+(?:\s*,\s*\d+)*$""").matches(it) }
        if (lines.size >= 8 && indexLikeLines.toFloat() / lines.size > 0.35f) {
            return true
        }
        return false
    }

    private fun isChapterBreakPage(lines: List<String>): Boolean {
        if (lines.size <= 3) {
            val joined = lines.joinToString(" ").uppercase(Locale.ROOT)
            if (joined.startsWith("PART ") || joined.startsWith("CHAPTER ") ||
                joined in setOf("SNACKS", "SWEETS", "DRINKS", "CURRIES", "NOODLES", "SOUPS", "SALADS", "BASIC RECIPES")
            ) {
                return true
            }
        }
        return false
    }

    private fun extractPhotoPageCaption(lines: List<String>): String? {
        if (lines.isEmpty() || lines.size > 4) return null
        val totalLen = lines.sumOf { it.length }
        if (totalLen > 120) return null
        val joined = lines.joinToString(" ").trim()
        if (joined.endsWith(".") || joined.endsWith("?") || joined.endsWith("!")) return null
        if (isChapterBreakPage(lines) || isBackMatterOrIndexPage(lines)) return null
        if (isStoryOrEssayPage(lines.joinToString("\n"))) return null
        if (looksLikeIngredientLine(joined) || (cookingVerbRegex.containsMatchIn(joined) && joined.length > 50)) return null
        if (!isReadableEnglishLine(joined)) return null
        return joined
    }

    private val titleConnectorEndingRegex = Regex("""(?i).*\b(and|with|in|of|on|for|over|or|to)$""")

    private fun extractOnPageTitle(lines: List<String>): String? {
        var englishCandidate: String? = null
        var upperCandidate: String? = null

        for (line in lines.take(8)) {
            if (yieldRegex.containsMatchIn(line) ||
                ingredientSubheaderRegex.matches(line) ||
                stepHeaderRegex.matches(line) ||
                looksLikeIngredientLine(line)
            ) {
                break
            }
            if (line.length !in 3..75) continue
            if (line.endsWith(".") || line.endsWith(",") || line.endsWith(";")) {
                if (upperCandidate != null || englishCandidate != null) break
                continue
            }
            if (line.contains(". ")) {
                if (upperCandidate != null || englishCandidate != null) break
                continue
            }
            if (line.all { it.isDigit() }) continue

            val upper = line.uppercase(Locale.ROOT)
            if (upper.startsWith("PAGE ") || upper == "COOKBOOK" || upper == "RECIPE BOOK") continue

            // Check if line is mostly Latin/ASCII letters (avoid mangled Thai glyph-extracted lines)
            val asciiLetters = line.count { it in 'A'..'Z' || it in 'a'..'z' }
            if (asciiLetters < line.length / 2) continue

            val wordCount = line.split(Regex("""\s+""")).size
            val isAllCaps = line.any { it.isLetter() } && line == upper
            if (isAllCaps) {
                if (upperCandidate == null) {
                    upperCandidate = toTitleCase(line)
                } else if (upperCandidate.length + line.length + 1 <= 75) {
                    upperCandidate = "$upperCandidate ${toTitleCase(line)}"
                }
            } else {
                // Once an ALL-CAPS title line has appeared, subsequent mixed-case lines are intro prose
                if (upperCandidate != null) {
                    break
                }
                // Handle wrapped second line of a 2-line English dish title (e.g. "Fire-roasted prawns with tamarind sauce and" + "blanched neem")
                if (englishCandidate != null) {
                    val startsLower = line.firstOrNull()?.isLowerCase() == true
                    val prevEndedWithConnector = titleConnectorEndingRegex.matches(englishCandidate)
                    if ((prevEndedWithConnector || startsLower) &&
                        wordCount <= 5 &&
                        englishCandidate.length + line.length + 1 <= 85 &&
                        !proseStarterRegex.matches(line)
                    ) {
                        englishCandidate = "$englishCandidate $line"
                        continue
                    } else {
                        break
                    }
                }
                // A recipe title must not begin with a lowercase continuation fragment
                if (line.firstOrNull()?.isLowerCase() == true) {
                    continue
                }
                val looksLikeWrappedProse = wordCount > 9 ||
                    line.length > 68 ||
                    (proseStarterRegex.matches(line) && wordCount >= 5)
                if (!looksLikeWrappedProse) {
                    englishCandidate = line
                }
            }
        }

        return when {
            englishCandidate != null && upperCandidate != null &&
                !englishCandidate.equals(upperCandidate, ignoreCase = true) -> {
                val combined = "$englishCandidate ($upperCandidate)"
                if (combined.length <= 90) combined else englishCandidate
            }
            englishCandidate != null -> englishCandidate
            else -> upperCandidate
        }
    }

    private fun chooseBestTitle(adjacentCaption: String?, onPageTitle: String?, fallbackPageNum: Int): String {
        return when {
            adjacentCaption != null && onPageTitle != null &&
                !onPageTitle.contains(adjacentCaption, ignoreCase = true) -> {
                val combined = "$adjacentCaption ($onPageTitle)"
                if (combined.length <= 90) combined else adjacentCaption
            }
            adjacentCaption != null -> adjacentCaption
            onPageTitle != null -> onPageTitle
            else -> "Cookbook Dish (Page $fallbackPageNum)"
        }
    }

    private fun buildRecipeFromCollectedLines(
        rawTitle: String,
        collectedLines: List<String>,
        startPageIndex: Int,
        endPageIndex: Int,
        photoPageIndex: Int,
        bookDefaultCountry: String?,
        allowWithoutStrictIngredients: Boolean = false
    ): ParsedCookbookDish? {
        val ingredients = mutableListOf<String>()
        val introParagraphs = mutableListOf<String>()
        val stepParagraphs = mutableListOf<String>()

        var seenIngredientsArea = false
        var inStepsArea = false
        val currentProseBuffer = StringBuilder()

        fun flushProseBuffer() {
            val text = currentProseBuffer.toString().trim()
            currentProseBuffer.clear()
            if (text.length < 15) return
            if (!seenIngredientsArea && !inStepsArea) {
                introParagraphs.add(text)
            } else {
                stepParagraphs.add(text)
            }
        }

        var skipHeaderLines = true
        for (line in collectedLines) {
            val strippedHeader = line.trimEnd(':', '：', ' ')
            if (skipHeaderLines) {
                val letterCount = line.count { it.isLetter() }
                if (line.equals(rawTitle, ignoreCase = true) ||
                    rawTitle.contains(line, ignoreCase = true) ||
                    (letterCount < line.length / 2 && !looksLikeIngredientLine(line))
                ) {
                    continue
                }
                skipHeaderLines = false
            }

            if (stepHeaderRegex.matches(strippedHeader)) {
                flushProseBuffer()
                inStepsArea = true
                continue
            }

            if (ingredientSubheaderRegex.matches(strippedHeader) || isExplicitIngredientHeader(strippedHeader)) {
                flushProseBuffer()
                seenIngredientsArea = true
                inStepsArea = false
                continue
            }

            if (yieldRegex.containsMatchIn(line)) {
                flushProseBuffer()
                seenIngredientsArea = true
                continue
            }

            if (!inStepsArea && looksLikeIngredientLine(line)) {
                flushProseBuffer()
                seenIngredientsArea = true
                val cleanIng = line.removePrefix("•")
                    .removePrefix("▪")
                    .removePrefix("-")
                    .removePrefix("–")
                    .removePrefix("—")
                    .removePrefix("*")
                    .trim()
                if (cleanIng.isNotEmpty()) {
                    ingredients.add(cleanIng)
                }
                continue
            }

            // Handle wrapped second line of an ingredient (e.g. "coarsely ground in a food processor")
            if (seenIngredientsArea && !inStepsArea && ingredients.isNotEmpty() &&
                line.length < 65 && !line.endsWith(".") && !cookingVerbRegex.containsMatchIn(line) &&
                (line.firstOrNull()?.isLowerCase() == true || line.startsWith("(") || line.startsWith("or "))
            ) {
                val lastIdx = ingredients.lastIndex
                ingredients[lastIdx] = "${ingredients[lastIdx]} $line"
                continue
            }

            // Detect numbered step line
            if (Regex("""^\d+[.)、]\s*.*""").matches(line)) {
                flushProseBuffer()
                inStepsArea = true
                stepParagraphs.add(line)
                continue
            }

            // If we already saw ingredients and hit a long sentence with cooking verbs, enter steps area
            if (seenIngredientsArea && !inStepsArea &&
                (cookingVerbRegex.containsMatchIn(line) || cjkCookingVerbRegex.containsMatchIn(line) || line.length > 65)
            ) {
                inStepsArea = true
            }

            if (currentProseBuffer.isNotEmpty()) currentProseBuffer.append(" ")
            currentProseBuffer.append(line)

            if (line.endsWith(".") || line.endsWith("!") || line.endsWith("?") || line.endsWith("。")) {
                if (currentProseBuffer.length > 80 || line.endsWith("。")) {
                    flushProseBuffer()
                }
            }
        }
        flushProseBuffer()

        val hasVerifiedIngredients = ingredients.size >= 2
        if (!allowWithoutStrictIngredients && !hasVerifiedIngredients) {
            return null
        }

        val fullBodyLower = collectedLines.joinToString(" ").lowercase(Locale.ROOT)
        val titleLower = rawTitle.lowercase(Locale.ROOT)
        // Classify strictly using dish title + parsed ingredients + steps (never narrative story intro prose)
        val category = SmartCategoryClassifier.classify(
            title = rawTitle,
            ingredients = ingredients,
            steps = stepParagraphs
        ).category
        val country = determineCountry(
            titleLower = titleLower,
            bodyLower = fullBodyLower,
            category = category,
            bookDefaultCountry = bookDefaultCountry
        )

        val finalIngredients = ingredients.ifEmpty {
            listOf("See cookbook page ${startPageIndex + 1} for full ingredients")
        }

        val finalSteps = if (stepParagraphs.isNotEmpty()) {
            stepParagraphs.take(15)
        } else {
            listOf("Prepare all ingredients according to the recipe and cook to taste.")
        }

        val timeMatch = timeRegex.find(fullBodyLower)
        val detectedTime = (timeMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
            ?: timeMatch?.groupValues?.getOrNull(2)?.takeIf { it.isNotBlank() })
            ?.replaceFirstChar { it.uppercase(Locale.ROOT) }
            ?: "25 min"

        val calories = when (category) {
            "Dessert" -> "320 kcal"
            "Coffee" -> "140 kcal"
            "Healthy" -> "290 kcal"
            "Pizza", "Burger" -> "540 kcal"
            else -> "420 kcal"
        }

        val description = introParagraphs.firstOrNull()?.take(240)
            ?: "Imported from PDF Cookbook: $rawTitle ($category • $country)"

        return ParsedCookbookDish(
            title = rawTitle.take(90),
            category = category,
            country = country,
            prepTime = detectedTime,
            calories = calories,
            description = description,
            ingredients = finalIngredients,
            steps = finalSteps,
            startPageIndex = startPageIndex,
            photoPageIndex = photoPageIndex,
            endPageIndex = endPageIndex,
            hasVerifiedIngredients = hasVerifiedIngredients
        )
    }

    private fun extractFlexibleTitle(lines: List<String>): String? {
        // First try classic Latin title extraction (preserves English/Malay/European titles)
        extractOnPageTitle(lines)?.let { return it }

        // Fallback for CJK or accented/non-standard recipe titles
        for (line in lines.take(6)) {
            val stripped = line.trimEnd(':', '：', ' ')
            if (yieldRegex.containsMatchIn(line) ||
                ingredientSubheaderRegex.matches(stripped) ||
                isExplicitIngredientHeader(stripped) ||
                stepHeaderRegex.matches(stripped) ||
                looksLikeIngredientLine(line)
            ) {
                break
            }
            if (line.length !in 2..70) continue
            if (line.endsWith(".") || line.endsWith("。") || line.all { it.isDigit() }) continue
            if (isReadableLine(line)) {
                return line.trim()
            }
        }
        return null
    }

    private fun looksLikeIngredientLine(line: String): Boolean {
        if (line.length > 130) return false
        if ((line.endsWith(".") || line.endsWith("。")) && line.length > 75) return false
        if (line.startsWith("•") || line.startsWith("▪") || line.startsWith("- ") ||
            line.startsWith("– ") || line.startsWith("— ") || line.startsWith("* ")
        ) {
            return true
        }
        val hasUnit = measurementUnitRegex.containsMatchIn(line)
        val hasLeadingAmount = leadingAmountRegex.matches(line)
        if ((hasUnit && hasLeadingAmount) || (hasUnit && line.length < 75 && !cookingVerbRegex.containsMatchIn(line))) {
            return true
        }
        if (cjkMeasurementRegex.containsMatchIn(line) && line.length < 60 && !cjkCookingVerbRegex.containsMatchIn(line)) {
            return true
        }
        return false
    }

    private fun isReadableEnglishLine(line: String): Boolean {
        val asciiLetters = line.count { it in 'A'..'Z' || it in 'a'..'z' }
        return asciiLetters >= 3 && asciiLetters * 2 >= line.length
    }

    private fun isReadableLine(line: String): Boolean {
        if (isReadableEnglishLine(line)) return true
        val cjkCount = line.count { it.code in 0x4E00..0x9FFF }
        if (cjkCount >= 2 && cjkCount * 2 >= line.replace(" ", "").length) return true
        val unicodeLetters = line.count { it.isLetter() && it.code !in 0x0E00..0x0E7F }
        return unicodeLetters >= 3 && unicodeLetters * 2 >= line.length
    }

    private fun cleanPdfLigatures(text: String): String {
        return text
            .replace("\uFB00", "ff")
            .replace("\uFB01", "fi")
            .replace("\uFB02", "fl")
            .replace("\uFB03", "ffi")
            .replace("\uFB04", "ffl")
            .replace("\uFB05", "ft")
            .replace("\uFB06", "st")
            .replace("\uE09D", "ft")
            .replace("\u00A0", " ")
    }

    private fun toTitleCase(input: String): String {
        return input.lowercase(Locale.ROOT)
            .split(Regex("""\s+"""))
            .joinToString(" ") { word ->
                word.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
                }
            }
    }
}
