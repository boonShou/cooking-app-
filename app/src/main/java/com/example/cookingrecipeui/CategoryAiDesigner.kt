package com.example.cookingrecipeui

import android.content.Context
import android.graphics.Color
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import com.google.gson.JsonParser

data class CategoryVisualMeta(
    val name: String,
    val subtitle: String,
    val iconKey: String,
    val emoji: String = "🍽️",
    val badgeBgHex: String = "#E8F0ED",
    val accentHex: String = "#2D5A4C",
    val aiDesigned: Boolean = false,
    val suggestedCorrection: String? = null
)

/**
 * Smart AI Category Designer & Logo Matcher.
 *
 * Users only need to type a category name (e.g., "Seafood", "Vagitarian", "Bubble Tea", "Korean BBQ").
 * This engine:
 * 1. Auto-detects spelling typos (e.g. "Vagitarian" -> suggests/understands "Vegetarian").
 * 2. Matches to 17 handcrafted vector culinary icons OR creates a custom themed emblem logo
 *    (pastel color badge + culinary symbol + appetizing subtitle).
 * 3. Optionally enhances custom/unfamiliar categories with Cloud AI or on-device Offline Gemma 3 1B.
 */
object CategoryAiDesigner {

    const val ICON_ALL = "all"
    const val ICON_WESTERN = "western"
    const val ICON_ASIAN = "asian"
    const val ICON_DESSERT = "dessert"
    const val ICON_PIZZA = "pizza"
    const val ICON_BURGER = "burger"
    const val ICON_HEALTHY = "healthy"
    const val ICON_BREAKFAST = "breakfast"
    const val ICON_COFFEE = "coffee"
    const val ICON_SEAFOOD = "seafood"
    const val ICON_VEGETARIAN = "vegetarian"
    const val ICON_DRINKS = "drinks"
    const val ICON_SOUP = "soup"
    const val ICON_NOODLES = "noodles"
    const val ICON_BBQ = "bbq"
    const val ICON_SPICY = "spicy"
    const val ICON_BAKERY = "bakery"
    const val ICON_CUSTOM_EMBLEM = "custom_emblem"

    val VALID_VECTOR_KEYS: Set<String> = setOf(
        ICON_ALL, ICON_WESTERN, ICON_ASIAN, ICON_DESSERT, ICON_PIZZA, ICON_BURGER,
        ICON_HEALTHY, ICON_BREAKFAST, ICON_COFFEE, ICON_SEAFOOD, ICON_VEGETARIAN,
        ICON_DRINKS, ICON_SOUP, ICON_NOODLES, ICON_BBQ, ICON_SPICY, ICON_BAKERY
    )

    private val CANONICAL_SPELLING_WORDS: List<String> = listOf(
        "Western", "Asian", "Dessert", "Pizza", "Burger", "Healthy", "Breakfast", "Coffee",
        "Seafood", "Vegetarian", "Vegan", "Drinks", "Beverages", "Noodles", "Soup", "Stew",
        "Bakery", "Pastry", "Spicy", "Curry", "Sushi", "Dumplings", "Tacos", "Chicken",
        "Steak", "Salad", "Biryani", "Ramen", "Snacks", "Smoothies", "Appetizers", "Barbecue",
        "Malaysian", "Indonesian", "Japanese", "Korean", "Chinese", "Thai", "Indian", "Italian",
        "Mexican", "Mediterranean", "Vietnamese", "Middle Eastern", "Halal", "Hotpot", "Dim Sum"
    )

    private val EXPLICIT_TYPO_MAP: Map<String, String> = mapOf(
        "vagitarian" to "Vegetarian",
        "vegeterian" to "Vegetarian",
        "vegitarian" to "Vegetarian",
        "vegatarian" to "Vegetarian",
        "veggie" to "Vegetarian",
        "vege" to "Vegetarian",
        "veg" to "Vegetarian",
        "sefood" to "Seafood",
        "seafod" to "Seafood",
        "sea food" to "Seafood",
        "baverage" to "Beverages",
        "baverages" to "Beverages",
        "beverge" to "Beverages",
        "drnks" to "Drinks",
        "drnk" to "Drinks",
        "deserts" to "Dessert",
        "desser" to "Dessert",
        "breakfst" to "Breakfast",
        "brakfast" to "Breakfast",
        "noodels" to "Noodles",
        "noodls" to "Noodles",
        "helthy" to "Healthy",
        "heatlhy" to "Healthy",
        "chiken" to "Chicken",
        "chickn" to "Chicken",
        "dumplngs" to "Dumplings",
        "dumping" to "Dumplings",
        "sushy" to "Sushi",
        "biryany" to "Biryani",
        "cofee" to "Coffee",
        "coffe" to "Coffee",
        "piza" to "Pizza",
        "burgr" to "Burger",
        "barbeque" to "BBQ",
        "bbq" to "BBQ"
    )

    private val CUSTOM_PALETTE: List<Pair<String, String>> = listOf(
        "#E8F0ED" to "#2D5A4C",
        "#E3F2FD" to "#1565C0",
        "#FFF3E0" to "#E65100",
        "#F3E5F5" to "#6A1B9A",
        "#E8F5E9" to "#2E7D32",
        "#FCE4EC" to "#AD1457",
        "#FFF8E1" to "#F57F17",
        "#E0F7FA" to "#00838F"
    )

    fun drawableForIconKey(iconKey: String): Int {
        return when (iconKey.lowercase()) {
            ICON_ALL -> R.drawable.ic_all_food
            ICON_WESTERN -> R.drawable.ic_western
            ICON_ASIAN -> R.drawable.ic_asian
            ICON_DESSERT -> R.drawable.ic_dessert
            ICON_PIZZA -> R.drawable.ic_pizza
            ICON_BURGER -> R.drawable.ic_burger
            ICON_HEALTHY -> R.drawable.ic_healthy
            ICON_BREAKFAST -> R.drawable.ic_breakfast
            ICON_COFFEE -> R.drawable.ic_coffee
            ICON_SEAFOOD -> R.drawable.ic_seafood
            ICON_VEGETARIAN -> R.drawable.ic_vegetarian
            ICON_DRINKS -> R.drawable.ic_drinks
            ICON_SOUP -> R.drawable.ic_soup
            ICON_NOODLES -> R.drawable.ic_noodles
            ICON_BBQ -> R.drawable.ic_bbq
            ICON_SPICY -> R.drawable.ic_spicy
            ICON_BAKERY -> R.drawable.ic_bakery
            else -> R.drawable.ic_all_food
        }
    }

    /**
     * Suggests a clean spelling fix for common typos like "Vagitarian" -> "Vegetarian"
     * or "Sefood" -> "Seafood". Returns null when the input is already clean or intentionally novel.
     */
    fun detectSpellingSuggestion(rawName: String): String? {
        val cleaned = rawName.trim().replace(Regex("\\s+"), " ")
        if (cleaned.length < 3) return null
        val lower = cleaned.lowercase()

        EXPLICIT_TYPO_MAP[lower]?.let { mapped ->
            return if (!mapped.equals(cleaned, ignoreCase = true)) mapped else null
        }

        // Exact canonical match (ignoring case) -> no typo
        if (CANONICAL_SPELLING_WORDS.any { it.equals(cleaned, ignoreCase = true) }) {
            return null
        }

        // Single-word fuzzy Levenshtein correction (only for close typos)
        if (!lower.contains(" ") && lower.length >= 5) {
            var bestWord: String? = null
            var bestDist = Int.MAX_VALUE
            for (candidate in CANONICAL_SPELLING_WORDS) {
                if (candidate.contains(" ")) continue
                val dist = levenshtein(lower, candidate.lowercase())
                val maxAllowed = if (candidate.length >= 8) 2 else 1
                if (dist in 1..maxAllowed && dist < bestDist) {
                    bestDist = dist
                    bestWord = candidate
                }
            }
            if (bestWord != null) return bestWord
        }
        return null
    }

    /**
     * Instant offline semantic & typo-aware category designer.
     * Always produces a tailored icon (vector or custom emblem), badge color, and subtitle.
     */
    fun resolveOffline(rawName: String): CategoryVisualMeta {
        val cleaned = formatDisplayName(rawName)
        if (cleaned.equals("All", ignoreCase = true)) {
            return CategoryVisualMeta(
                name = "All",
                subtitle = "Every cookbook recipe",
                iconKey = ICON_ALL,
                emoji = "🍽️",
                badgeBgHex = "#E8F0ED",
                accentHex = "#2D5A4C"
            )
        }

        val suggestion = detectSpellingSuggestion(cleaned)
        val semanticProbe = (suggestion ?: cleaned).lowercase()

        // 1. Exact built-in icons & strong semantic vector categories
        return when {
            semanticProbe == "western" -> CategoryVisualMeta(
                cleaned, "Pastas, steaks & grills", ICON_WESTERN, "🍽️", "#E8F0ED", "#2D5A4C", suggestedCorrection = suggestion
            )
            semanticProbe == "asian" -> CategoryVisualMeta(
                cleaned, "Ramen, rice & curries", ICON_ASIAN, "🥢", "#FFF3E0", "#E65100", suggestedCorrection = suggestion
            )
            semanticProbe == "dessert" || containsAny(semanticProbe, "sweet", "cake", "pie", "pudding", "brownie", "cookie", "mousse", "tiramisu") -> CategoryVisualMeta(
                cleaned, "Cakes, pies & sweet treats", ICON_DESSERT, "🍰", "#FCE4EC", "#AD1457", suggestedCorrection = suggestion
            )
            semanticProbe == "pizza" || containsAny(semanticProbe, "flatbread", "calzone") -> CategoryVisualMeta(
                cleaned, "Artisan slices & crusts", ICON_PIZZA, "🍕", "#FFF3E0", "#D84315", suggestedCorrection = suggestion
            )
            semanticProbe == "burger" || containsAny(semanticProbe, "sandwich", "panini", "slider", "wrap", "sub") -> CategoryVisualMeta(
                cleaned, "Gourmet patties & brioche", ICON_BURGER, "🍔", "#FFF8E1", "#E65100", suggestedCorrection = suggestion
            )
            semanticProbe == "healthy" || containsAny(semanticProbe, "salad", "keto", "low carb", "fit", "diet", "protein", "bowl", "detox", "superfood") -> CategoryVisualMeta(
                cleaned, "Salads, greens & light bowls", ICON_HEALTHY, "🥗", "#E8F5E9", "#2E7D32", suggestedCorrection = suggestion
            )
            semanticProbe == "breakfast" || containsAny(semanticProbe, "brunch", "pancake", "waffle", "egg", "omelette", "oat", "morning") -> CategoryVisualMeta(
                cleaned, "Pancakes, eggs & morning bakes", ICON_BREAKFAST, "🍳", "#FFF8E1", "#F57F17", suggestedCorrection = suggestion
            )
            semanticProbe == "coffee" || containsAny(semanticProbe, "espresso", "latte", "cappuccino", "mocha", "cafe") -> CategoryVisualMeta(
                cleaned, "Espresso, lattes & brews", ICON_COFFEE, "☕", "#EFEBE9", "#5D4037", suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "seafood", "fish", "shrimp", "prawn", "crab", "lobster", "oyster", "clam", "squid", "calamari", "salmon", "tuna", "shellfish", "ocean") -> CategoryVisualMeta(
                cleaned, "Fish, prawns & ocean catch", ICON_SEAFOOD, "🦐", "#E3F2FD", "#1565C0", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "vegetarian", "vegan", "plant", "veggie", "vege", "meatless", "tofu", "herbivore", "greens") -> CategoryVisualMeta(
                cleaned, "Fresh plant-based & greens", ICON_VEGETARIAN, "🥦", "#E8F5E9", "#2E7D32", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "boba", "bubble tea", "milk tea", "matcha") -> CategoryVisualMeta(
                cleaned, "Boba pearls, matcha & milk teas", ICON_CUSTOM_EMBLEM, "🧋", "#F3E5F5", "#6A1B9A", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "drink", "beverage", "juice", "smoothie", "tea", "mocktail", "cocktail", "lemonade", "soda", "shake", "milkshake", "cocoa", "refresh") -> CategoryVisualMeta(
                cleaned, "Refreshing juices, teas & sips", ICON_DRINKS, "🍹", "#E0F7FA", "#00838F", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "soup", "stew", "broth", "hotpot", "steamboat", "porridge", "congee", "soto", "tom yum", "chowder", "bisque") -> CategoryVisualMeta(
                cleaned, "Warm broths, soups & stews", ICON_SOUP, "🍲", "#FFF3E0", "#D84315", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "noodle", "ramen", "pho", "udon", "soba", "laksa", "mee", "pasta", "spaghetti", "macaroni", "pad thai") -> CategoryVisualMeta(
                cleaned, "Slurp-worthy noodles & bowls", ICON_NOODLES, "🍜", "#FFF8E1", "#E65100", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "bbq", "barbecue", "grill", "steak", "satay", "kebab", "skewer", "roast", "smokehouse", "yakitori", "charcoal") -> CategoryVisualMeta(
                cleaned, "Smoky grills, steaks & skewers", ICON_BBQ, "🔥", "#FBE9E7", "#BF360C", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "spicy", "chili", "chilli", "curry", "sambal", "mala", "sichuan", "szechuan", "fiery", "hot & spicy", "peri") -> CategoryVisualMeta(
                cleaned, "Bold spices, curries & heat", ICON_SPICY, "🌶️", "#FFEBEE", "#C62828", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "bakery", "bread", "pastry", "croissant", "bake", "bun", "muffin", "donut", "doughnut", "kuih", "tart") -> CategoryVisualMeta(
                cleaned, "Fresh bakes, breads & pastries", ICON_BAKERY, "🥐", "#FFF8E1", "#E65100", aiDesigned = true, suggestedCorrection = suggestion
            )
            // Bespoke AI Custom Emblems for rich specific cuisines & food themes
            containsAny(semanticProbe, "sushi", "sashimi", "maki", "japanese", "izakaya") -> CategoryVisualMeta(
                cleaned, "Sushi rolls, sashimi & Japanese", ICON_CUSTOM_EMBLEM, "🍣", "#FCE4EC", "#AD1457", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "dumpling", "dim sum", "gyoza", "wonton", "bao", "xiao long") -> CategoryVisualMeta(
                cleaned, "Steamed & crispy dumplings", ICON_CUSTOM_EMBLEM, "🥟", "#FFF3E0", "#E65100", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "taco", "mexican", "burrito", "quesadilla", "nacho", "tex-mex") -> CategoryVisualMeta(
                cleaned, "Zesty tacos, salsas & wraps", ICON_CUSTOM_EMBLEM, "🌮", "#FFF8E1", "#F57F17", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "chicken", "poultry", "wing", "nugget", "ayam") -> CategoryVisualMeta(
                cleaned, "Crispy & savory chicken dishes", ICON_CUSTOM_EMBLEM, "🍗", "#FFF3E0", "#D84315", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "beef", "lamb", "mutton", "pork", "meat", "ribs", "brisket") -> CategoryVisualMeta(
                cleaned, "Hearty seared & braised meats", ICON_CUSTOM_EMBLEM, "🥩", "#FFEBEE", "#B71C1C", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "rice", "biryani", "nasi", "risotto", "paella", "pilaf", "donburi") -> CategoryVisualMeta(
                cleaned, "Fragrant rice bowls & biryanis", ICON_CUSTOM_EMBLEM, "🍛", "#FFF8E1", "#E65100", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "ice cream", "gelato", "sorbet", "frozen", "sundae", "bingsu") -> CategoryVisualMeta(
                cleaned, "Chilled scoops & frozen treats", ICON_CUSTOM_EMBLEM, "🍨", "#FCE4EC", "#C2185B", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "snack", "appetizer", "starter", "finger food", "side", "tapas", "street", "fries", "crispy") -> CategoryVisualMeta(
                cleaned, "Quick bites & street favorites", ICON_CUSTOM_EMBLEM, "🥨", "#FFF3E0", "#E65100", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "kids", "family", "bento", "lunchbox", "school") -> CategoryVisualMeta(
                cleaned, "Fun bento & family favorites", ICON_CUSTOM_EMBLEM, "🍱", "#E8F5E9", "#2E7D32", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "fruit", "berry", "mango", "tropical", "citrus") -> CategoryVisualMeta(
                cleaned, "Juicy seasonal & tropical fruits", ICON_CUSTOM_EMBLEM, "🥭", "#FFFDE7", "#F57F17", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "cheese", "fondue", "mac", "creamy") -> CategoryVisualMeta(
                cleaned, "Melty cheeses & comfort dishes", ICON_CUSTOM_EMBLEM, "🧀", "#FFFDE7", "#F9A825", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "malaysian", "malay", "indonesian", "halal", "nyonya", "mamak", "middle east", "arab", "turkish") -> CategoryVisualMeta(
                cleaned, "Aromatic heritage & halal dishes", ICON_CUSTOM_EMBLEM, "🥘", "#E8F5E9", "#1B5E20", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "korean", "chinese", "thai", "indian", "vietnamese", "filipino") -> CategoryVisualMeta(
                cleaned, "Authentic regional Asian classics", ICON_ASIAN, "🥢", "#FFF3E0", "#E65100", aiDesigned = true, suggestedCorrection = suggestion
            )
            containsAny(semanticProbe, "italian", "french", "american", "spanish", "greek", "european", "mediterranean") -> CategoryVisualMeta(
                cleaned, "Classic regional comfort plates", ICON_WESTERN, "🍽️", "#E8F0ED", "#2D5A4C", aiDesigned = true, suggestedCorrection = suggestion
            )
            else -> {
                // Deterministic bespoke custom emblem for any creative user-invented category
                val palette = CUSTOM_PALETTE[Math.abs(semanticProbe.hashCode()) % CUSTOM_PALETTE.size]
                val monogram = cleaned.firstOrNull()?.uppercaseChar()?.toString() ?: "🍽️"
                CategoryVisualMeta(
                    name = cleaned,
                    subtitle = "Custom $cleaned collection ✨",
                    iconKey = ICON_CUSTOM_EMBLEM,
                    emoji = monogram,
                    badgeBgHex = palette.first,
                    accentHex = palette.second,
                    aiDesigned = false,
                    suggestedCorrection = suggestion
                )
            }
        }
    }

    /**
     * AI-powered category logo designer.
     * - Starts with instant [resolveOffline] analysis (handles 150+ cuisines & typos immediately).
     * - If Cloud AI API key is configured OR Offline Gemma 3 1B is loaded, asks the AI model
     *   to understand the user's category name and craft/verify the best icon, emoji emblem,
     *   color tint, spelling correction, and appetizing 3-5 word subtitle.
     */
    suspend fun designWithAiAsync(
        context: Context,
        rawName: String,
        forceAiPolish: Boolean = false
    ): CategoryVisualMeta {
        val offline = resolveOffline(rawName)
        val cleanName = offline.name
        if (cleanName.equals("All", ignoreCase = true)) return offline

        // Fast-path: if already recognized by a built-in/high-confidence rule and user didn't force AI polish, return immediately
        val isGenericFallback = offline.iconKey == ICON_CUSTOM_EMBLEM && !offline.aiDesigned
        if (!forceAiPolish && !isGenericFallback) {
            return offline
        }

        val systemPrompt =
            "You design food category logos for a cooking app. Reply ONLY with a compact JSON object, no markdown."
        val userPrompt = """
User entered food category name: "$cleanName"
Choose the best matching iconKey from:
western, asian, dessert, pizza, burger, healthy, breakfast, coffee, seafood, vegetarian, drinks, soup, noodles, bbq, spicy, bakery, custom_emblem
If a dedicated food emoji fits better than the vector icons (like 🥟 for Dumplings, 🍣 for Sushi, 🌮 for Tacos, 🧋 for Boba, 🥘 for Paella/Nasi Lemak), set iconKey to "custom_emblem" and pick 1 clear food emoji.
Also pick a soft pastel badgeBgHex (like "#E3F2FD", "#E8F5E9", "#FFF3E0", "#FCE4EC", "#F3E5F5", "#E0F7FA") and a 3-5 word appetizing subtitle.
If the user made a spelling typo (like "Vagitarian"), put the corrected spelling in correctedName, otherwise "".
JSON format:
{"correctedName":"","iconKey":"custom_emblem","emoji":"🥘","badgeBgHex":"#E8F5E9","subtitle":"Fragrant heritage comfort dishes"}
        """.trimIndent()

        // Tier 1: Cloud AI (if configured)
        val cloudResult = CloudAiChefClient.generateStructuredPrompt(
            context = context.applicationContext,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt
        ).getOrNull()

        if (!cloudResult.isNullOrBlank()) {
            parseAiDesignResponse(cloudResult, offline)?.let { return it }
        }

        // Tier 2: Offline Gemma 3 1B (if already warm in memory)
        val localResult = LocalGemmaChefEngine.generateQuickJsonIfReady(userPrompt)
        if (!localResult.isNullOrBlank()) {
            parseAiDesignResponse(localResult, offline)?.let { return it }
        }

        return offline
    }

    fun parseAiDesignResponse(rawText: String, fallback: CategoryVisualMeta): CategoryVisualMeta? {
        return try {
            val start = rawText.indexOf('{')
            val end = rawText.lastIndexOf('}')
            if (start == -1 || end <= start) return null
            val json = JsonParser.parseString(rawText.substring(start, end + 1)).asJsonObject

            fun optStr(key: String): String {
                val el = json.get(key) ?: return ""
                return if (el.isJsonPrimitive) el.asString.trim() else ""
            }

            val rawIconKey = optStr("iconKey").lowercase()
            val iconKey = when {
                rawIconKey in VALID_VECTOR_KEYS -> rawIconKey
                rawIconKey == ICON_CUSTOM_EMBLEM -> ICON_CUSTOM_EMBLEM
                else -> fallback.iconKey
            }

            val rawEmoji = optStr("emoji")
            val emoji = if (rawEmoji.isNotBlank() && rawEmoji.length <= 6) rawEmoji else fallback.emoji

            val rawBg = optStr("badgeBgHex")
            val bgHex = if (isValidHexColor(rawBg)) rawBg else fallback.badgeBgHex

            val rawSubtitle = optStr("subtitle")
                .replace(Regex("[\\r\\n]+"), " ")
                .trim()
            val subtitle = if (rawSubtitle.length in 6..48) rawSubtitle else fallback.subtitle

            val rawCorrection = optStr("correctedName")
            val correction = rawCorrection
                .takeIf { it.length in 2..28 && !it.equals(fallback.name, ignoreCase = true) }
                ?: fallback.suggestedCorrection

            CategoryVisualMeta(
                name = fallback.name,
                subtitle = subtitle,
                iconKey = iconKey,
                emoji = emoji,
                badgeBgHex = bgHex,
                accentHex = fallback.accentHex,
                aiDesigned = true,
                suggestedCorrection = correction
            )
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Unified visual logo binder used in CategoriesActivity, MainActivity, SavedActivity,
     * and the live Add/Edit Category dialog preview.
     */
    fun bindCategoryLogo(
        cardBg: MaterialCardView,
        imageView: ImageView,
        emojiView: TextView?,
        meta: CategoryVisualMeta,
        isSelected: Boolean
    ) {
        val context = cardBg.context
        val bgColor = if (isSelected) {
            ContextCompat.getColor(context, R.color.card_surface)
        } else {
            parseColorSafe(meta.badgeBgHex, ContextCompat.getColor(context, R.color.secondary_tint))
        }
        cardBg.setCardBackgroundColor(bgColor)

        if (meta.iconKey == ICON_CUSTOM_EMBLEM && emojiView != null) {
            imageView.visibility = View.GONE
            emojiView.visibility = View.VISIBLE
            emojiView.text = meta.emoji
            if (meta.emoji.length == 1 && meta.emoji[0].isLetter()) {
                emojiView.setTextColor(
                    parseColorSafe(meta.accentHex, ContextCompat.getColor(context, R.color.primary_color))
                )
            } else {
                emojiView.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            }
        } else {
            emojiView?.visibility = View.GONE
            imageView.visibility = View.VISIBLE
            imageView.setImageResource(drawableForIconKey(meta.iconKey))
            imageView.imageTintList = null
        }
    }

    fun formatDisplayName(rawName: String): String {
        val cleaned = rawName
            .replace(Regex("[^A-Za-z0-9 &\\-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isBlank()) return "Category"
        val upperSpecials = setOf("bbq")
        return cleaned.split(" ").joinToString(" ") { word ->
            val lower = word.lowercase()
            if (lower in upperSpecials) lower.uppercase()
            else lower.replaceFirstChar { it.uppercaseChar() }
        }
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        return keywords.any { text.contains(it) }
    }

    private fun isValidHexColor(hex: String): Boolean {
        return Regex("^#[0-9A-Fa-f]{6}$").matches(hex)
    }

    private fun parseColorSafe(hex: String, fallback: Int): Int {
        return try {
            Color.parseColor(hex)
        } catch (_: Throwable) {
            fallback
        }
    }

    internal fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }
}
