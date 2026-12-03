package com.example.cookingrecipeui

import java.util.Locale

data class CoachReply(
    val message: String,
    val jumpToStepIndex: Int? = null,
    val quickFollowUps: List<String> = emptyList()
)

data class PhotoVisualMetrics(
    val darkCharRatio: Float,
    val goldenBrownRatio: Float,
    val paleRatio: Float,
    val vibrantGreenRatio: Float,
    val avgBrightness: Float
)

/**
 * 100% offline live culinary knowledge & problem-solving engine for AI Cooking Coach.
 * Diagnoses real kitchen problems (taste, texture, heat, burning, sticking, doneness,
 * ingredient substitutions, dietary swaps, equipment swaps, prep techniques, food safety)
 * and tailors concrete rescue solutions to the active recipe instead of replaying steps.
 */
object CookingCoachAiEngine {

    private val substitutionGuide: List<Pair<List<String>, String>> = listOf(
        listOf("fish sauce", "nam pla") to
            "**Fish Sauce:** Use equal parts **soy sauce + a squeeze of lime juice** (add a pinch of salt or a splash of Worcestershire for deeper umami).",
        listOf("oyster sauce") to
            "**Oyster Sauce:** Mix **1 tbsp soy sauce + 1/2 tsp brown sugar** (or hoisin sauce / vegetarian mushroom stir-fry sauce 1:1).",
        listOf("shrimp paste", "kapi", "belacan") to
            "**Shrimp Paste:** Use **anchovy paste (1:1)**, or **miso paste + a splash of fish/soy sauce** for savory depth.",
        listOf("tamarind", "tamarind paste") to
            "**Tamarind Paste:** Mix **1 tbsp lime juice + 1 tbsp brown sugar** (or pomegranate molasses / rice vinegar + sugar).",
        listOf("palm sugar", "jaggery") to
            "**Palm Sugar:** Swap 1:1 with **dark brown sugar** or **coconut sugar** (maple syrup/honey works in sauces).",
        listOf("lemongrass") to
            "**Lemongrass:** Use **1 tsp finely grated lemon zest** per stalk (plus a tiny pinch of ginger or cilantro stems for aroma).",
        listOf("galangal") to
            "**Galangal:** Use **fresh ginger** (slightly less) + a pinch of **lime zest and black pepper** for that citrusy-piney note.",
        listOf("kaffir lime", "makrut lime", "lime leaves") to
            "**Kaffir/Makrut Lime Leaves:** Use **1/2 tsp fresh lime zest + 1 bay leaf** per 2 leaves.",
        listOf("thai basil", "holy basil") to
            "**Thai / Holy Basil:** Use **regular sweet basil + a pinch of mint or anise/fennel** (or regular basil + extra cracked pepper for holy basil).",
        listOf("cilantro", "coriander") to
            "**Cilantro / Coriander:** Use **flat-leaf parsley + a squeeze of lime**, or thinly sliced scallion greens / Thai basil.",
        listOf("coconut milk") to
            "**Coconut Milk:** Use **evaporated milk**, **heavy cream**, or **unsweetened oat/almond milk + 1 tsp butter** (add a drop of coconut extract if desired).",
        listOf("coconut cream") to
            "**Coconut Cream:** Use **heavy whipping cream** or the thick top layer from a chilled can of full-fat coconut milk.",
        listOf("heavy cream", "whipping cream", "cream") to
            "**Heavy Cream:** Mix **3/4 cup whole milk + 1/4 cup melted butter**, or use **full-fat coconut milk**, **evaporated milk**, or **Greek yogurt** (stir in off-heat so yogurt doesn't curdle).",
        listOf("buttermilk") to
            "**Buttermilk:** Stir **1 tbsp lemon juice or white vinegar into 1 cup milk** and let it sit 5 minutes until slightly thickened.",
        listOf("milk") to
            "**Milk:** Swap 1:1 with **oat milk, soy milk, almond milk**, or **1/2 evaporated milk + 1/2 water**.",
        listOf("butter", "garlic butter") to
            "**Butter:** Use **olive oil or neutral oil (3/4 amount)** for sautéing, or **ghee / coconut oil / vegan butter (1:1)** for richness.",
        listOf("soy sauce") to
            "**Soy Sauce:** Use **tamari (gluten-free 1:1)**, **coconut aminos** (slightly sweeter, add a pinch of salt), or **Worcestershire + water**.",
        listOf("rice vinegar", "vinegar") to
            "**Vinegar / Rice Vinegar:** Swap 1:1 with **apple cider vinegar** or **fresh lime/lemon juice** (add a tiny pinch of sugar if replacing rice vinegar).",
        listOf("mirin") to
            "**Mirin:** Mix **1 tbsp rice vinegar + 1/2 tsp sugar** (or dry white wine/apple juice + pinch of sugar).",
        listOf("shaoxing", "rice wine", "sake", "white wine", "red wine", "wine") to
            "**Cooking Wine / Sake:** Use **chicken/vegetable broth + 1 tsp vinegar or lemon juice** (halal & alcohol-free), or dry sherry/apple juice.",
        listOf("sesame oil") to
            "**Sesame Oil:** Use **neutral oil + toasted sesame seeds**, or a tiny drop of **roasted peanut oil** for nuttiness.",
        listOf("garlic") to
            "**Garlic:** Use **1/8 tsp garlic powder** per clove, or **finely minced shallots / scallion whites**.",
        listOf("shallot", "shallots") to
            "**Shallots:** Use **red or yellow onion (3 tbsp minced per shallot)** + a tiny pinch of minced garlic.",
        listOf("onion", "onions") to
            "**Onion:** Swap with **shallots, leeks (white & light green parts), or scallion whites**.",
        listOf("ginger") to
            "**Ginger:** Use **1/4 tsp ground ginger** per 1 tbsp fresh grated ginger, or a pinch of galangal/allspice.",
        listOf("egg", "eggs") to
            "**Eggs:** For baking: **1 tbsp ground flax/chia + 3 tbsp water** (rest 5 min) or **1/4 cup mashed banana/applesauce**. For savory binding: **2 tbsp cornstarch + 2 tbsp water** or silken tofu.",
        listOf("cornstarch", "tapioca starch", "starch") to
            "**Cornstarch / Tapioca Starch:** Swap 1:1 with **arrowroot, potato starch, or tapioca starch**, or use **2x all-purpose flour** (simmer 2–3 min longer).",
        listOf("rice flour", "glutinous rice flour") to
            "**Rice Flour:** Use **cornstarch + all-purpose flour (50/50)** for crispy coatings, or sweet/mochiko flour for chewy batters.",
        listOf("all-purpose flour", "flour") to
            "**All-Purpose Flour:** Use **1:1 gluten-free flour blend**, **oat flour**, or **half cornstarch** when using solely as a thickener.",
        listOf("baking powder") to
            "**Baking Powder:** Mix **1/4 tsp baking soda + 1/2 tsp cream of tartar** (or 1/4 tsp baking soda + 1/2 tsp lemon juice in the wet mix) per 1 tsp baking powder.",
        listOf("baking soda") to
            "**Baking Soda:** Use **3x the amount of baking powder** (reduce other salt slightly).",
        listOf("parmesan", "cheese", "mozzarella", "cheddar") to
            "**Cheese:** Swap Parmesan with **Pecorino Romano, Grana Padano, or nutritional yeast** (dairy-free). Swap mozzarella with **provolone or Monterey Jack**.",
        listOf("tomato paste", "tomato", "tomatoes") to
            "**Tomato / Tomato Paste:** For 1 tbsp paste, simmer **3 tbsp crushed tomatoes or ketchup** (reduce sugar slightly). For fresh tomatoes, use drained canned diced tomatoes.",
        listOf("lemon", "lime") to
            "**Lemon / Lime Juice:** Swap **lemon ↔ lime 1:1**, or use **half the amount of rice/white wine vinegar**.",
        listOf("honey", "maple syrup") to
            "**Honey / Maple Syrup:** Swap **honey ↔ maple syrup ↔ agave 1:1**, or use brown sugar dissolved in a splash of warm water.",
        listOf("chicken stock", "beef stock", "stock", "broth") to
            "**Stock / Broth:** Use **warm water + 1 tsp bouillon/soy sauce/miso**, or vegetable broth 1:1.",
        listOf("salmon", "fish") to
            "**Salmon / Fish:** Swap with **sea bass, trout, mackerel, chicken breast**, or **extra-firm marinated tofu**.",
        listOf("pork") to
            "**Pork:** Swap with **boneless chicken thighs** (closest juiciness), **beef slices**, or **king oyster mushrooms / firm tofu**.",
        listOf("chicken") to
            "**Chicken:** Swap with **turkey, pork tenderloin, shrimp** (cook faster!), or **extra-firm tofu / chickpeas**.",
        listOf("beef") to
            "**Beef:** Swap with **lamb, dark-meat chicken, portobello mushrooms**, or **seitan / lentils**.",
        listOf("shrimp", "prawn", "prawns", "crab") to
            "**Shrimp / Seafood:** Swap with **firm white fish chunks, scallops, chicken slices**, or **king oyster mushroom medallions**.",
        listOf("tofu") to
            "**Tofu:** Swap with **tempeh, paneer, halloumi, chicken**, or **edamame / chickpeas**.",
        listOf("pasta", "noodle", "noodles") to
            "**Pasta / Noodles:** Swap with **rice noodles, soba, udon, spaghetti, zucchini noodles**, or serve over **steamed jasmine rice**.",
        listOf("chili", "chiles", "chilli", "bird's eye", "jalapeno") to
            "**Chili Peppers:** Use **red pepper flakes (1/4–1/2 tsp per fresh chili)**, **sriracha**, or **cayenne pepper** (start small and taste!).",
        listOf("curry paste") to
            "**Curry Paste:** Mix **1 tbsp curry powder + 1 tsp minced garlic + 1 tsp ginger + 1 tsp oil + pinch of chili**."
    )

    private val culinaryGlossary: List<Pair<List<String>, String>> = listOf(
        listOf("sear", "searing") to
            "**Searing** means cooking food briefly over **medium-high to high heat** in a hot pan with a thin sheen of oil so the surface browns rapidly (Maillard reaction) for deep flavor. Pat food dry first and don't move it until it releases easily!",
        listOf("simmer", "simmering") to
            "**Simmering** is gentle cooking just below a boil (**85–95°C / 185–205°F**) with small, lazy bubbles rising occasionally—never a violent rolling boil. It keeps meats tender and prevents cream or coconut milk from splitting.",
        listOf("blanch", "blanching") to
            "**Blanching** means dropping vegetables or herbs into boiling salted water for **30–90 seconds**, then plunging them straight into **ice water** to lock in bright green color and crisp texture.",
        listOf("deglaze", "deglazing") to
            "**Deglazing** means pouring a splash of liquid (stock, water, wine, or vinegar) into a hot pan right after searing and scraping up the flavorful browned bits (*fond*) stuck to the bottom to build an instant rich sauce.",
        listOf("braise", "braising") to
            "**Braising** means searing meat/veg first for flavor, then cooking it **covered in partial liquid on very low heat** until fork-tender.",
        listOf("julienne") to
            "**Julienne** means cutting vegetables into thin, uniform matchstick strips (about 2–3 mm thick and 4–5 cm long) so they cook evenly and fast.",
        listOf("al dente") to
            "**Al dente** means cooking pasta or noodles until tender outside with a **slight firm bite in the very center** (no chalky white core)—usually 1–2 minutes less than the package time.",
        listOf("fold", "folding") to
            "**Folding** means gently scooping from the bottom and turning over with a rubber spatula while rotating the bowl so you combine ingredients without knocking out air.",
        listOf("temper", "tempering") to
            "**Tempering** means slowly whisking a few spoonfuls of hot liquid into eggs or yogurt first to warm them gently before pouring back into the pot—so they turn silky instead of scrambling or curdling.",
        listOf("reduce", "reduction") to
            "**Reducing** means simmering a sauce or broth **uncovered** so excess water evaporates, naturally concentrating the flavor and thickening the consistency.",
        listOf("velvet", "velveting") to
            "**Velveting** is the restaurant trick for ultra-tender stir-fry meat: toss thin slices with **1 tsp cornstarch + 1 tbsp water/egg white + 1/4 tsp baking soda** for 15 minutes before cooking.",
        listOf("mise en place") to
            "**Mise en place** (\"everything in its place\") means chopping, measuring, and organizing all ingredients *before* turning on the stove—especially critical for fast stir-fries!"
    )

    private val ingredientExplainer: List<Pair<List<String>, String>> = listOf(
        listOf("fish sauce", "nam pla") to
            "**Fish Sauce** is a salty, savory fermented amber liquid used in Southeast Asian cooking instead of plain salt (adds deep umami). *No fish sauce?* Swap with **soy sauce + a squeeze of lime**.",
        listOf("galangal") to
            "**Galangal** is a cousin of ginger with a brighter, piney-citrus aroma (harder skin — slice thinly). *No galangal?* Use **fresh ginger + a pinch of lime zest**.",
        listOf("lemongrass") to
            "**Lemongrass** is a fragrant citrusy stalk. Trim tough top & bottom, peel dry outer layers, and smash/bruise the tender white base to release aroma. *Swap:* **1 tsp grated lemon zest** per stalk.",
        listOf("tamarind", "tamarind paste") to
            "**Tamarind Paste** gives sweet-tart tanginess to Pad Thai & curries. *Swap:* **1 tbsp lime juice + 1 tbsp brown sugar**.",
        listOf("palm sugar") to
            "**Palm Sugar** is a caramel-rich natural sweetener made from palm sap (milder than white sugar). *Swap:* **dark brown sugar** 1:1.",
        listOf("kaffir lime", "makrut lime", "lime leaves") to
            "**Kaffir/Makrut Lime Leaves** are intensely aromatic double-leaves torn into curries/soups (don't eat whole tough stems). *Swap:* **1/2 tsp lime zest + 1 bay leaf**.",
        listOf("thai basil", "holy basil") to
            "**Thai / Holy Basil** has a spicy, slightly peppery/anise aroma — always stir in at the very end off-heat so leaves stay bright green. *Swap:* **regular sweet basil + cracked pepper**.",
        listOf("shrimp paste", "belacan", "kapi") to
            "**Shrimp Paste (Belacan/Kapi)** is a pungent fermented seasoning that turns deeply savory once toasted or fried with curry paste. *Swap:* **miso paste or anchovy paste**.",
        listOf("coconut milk", "coconut cream") to
            "**Coconut Milk / Cream** adds creamy richness and balances chili heat. Shake the can well (or scoop thick cream from the top first to fry curry paste!). *Swap:* **heavy cream or evaporated milk**.",
        listOf("shallot", "shallots") to
            "**Shallots** are small purple-brown onions that taste sweeter and milder than regular onions. *Swap:* **red or yellow onion + a pinch of garlic**.",
        listOf("oyster sauce") to
            "**Oyster Sauce** is a thick, glossy sweet-savory stir-fry sauce. *Swap:* **soy sauce + a pinch of brown sugar** (or mushroom stir-fry sauce).",
        listOf("sesame oil") to
            "**Toasted Sesame Oil** is a finishing oil with strong nutty aroma — drizzle a few drops near the end instead of deep-frying in it.",
        listOf("mirin") to
            "**Mirin** is a sweet Japanese cooking rice wine used for glazes & teriyaki. *Swap:* **rice vinegar + 1/2 tsp sugar**.",
        listOf("cilantro", "coriander") to
            "**Cilantro / Coriander** is a bright citrusy fresh herb (use both leaves and tender stems). *Swap:* **parsley + lime juice** or sliced scallions.",
        listOf("heavy cream", "whipping cream") to
            "**Heavy Cream** creates silky sauces — keep on medium-low simmer so it thickens smoothly without splitting. *Swap:* **whole milk + melted butter** or coconut milk.",
        listOf("parmesan") to
            "**Parmesan** is an aged nutty Italian hard cheese that adds salty umami to pasta & veggies. *Swap:* **Pecorino, cheddar, or nutritional yeast**.",
        listOf("asparagus") to
            "**Asparagus** are crisp green spears — snap or trim the tough woody bottom inch off before sautéing for 3–4 minutes.",
        listOf("broccoli") to
            "**Broccoli** cooks best in bite-sized florets — sauté 3–4 minutes (or blanch 2 min) until bright green and tender-crisp.",
        listOf("salmon") to
            "**Salmon** is a rich, flaky fish. Pat completely dry before searing skin-side down for crispy skin, and cook to ~52–60°C so it stays juicy.",
        listOf("cornstarch", "tapioca starch") to
            "**Cornstarch / Tapioca Starch** thickens sauces and makes coatings crispy. Always mix with **cold water** first before stirring into a hot pot so it never clumps.",
        listOf("tofu") to
            "**Tofu** is a protein-rich soy curd that absorbs sauces like a sponge. Press gently with paper towels for 10 min first so it browns crisp instead of steaming.",
        listOf("curry paste") to
            "**Curry Paste** is a concentrated blend of chilies, herbs, garlic & spices — always fry it in a little oil/coconut cream for 1–2 min first so the aroma blooms!"
    )

    private val exactAliasMap: Map<String, String> = mapOf(
        "ingredian" to "ingredients",
        "ingredians" to "ingredients",
        "ingrediant" to "ingredients",
        "ingrediants" to "ingredients",
        "ingredien" to "ingredients",
        "ingrediens" to "ingredients",
        "ingrident" to "ingredients",
        "ingridents" to "ingredients",
        "ingridient" to "ingredients",
        "ingridients" to "ingredients",
        "ingredint" to "ingredients",
        "ingredents" to "ingredients",
        "ingredient" to "ingredients",
        "bahan" to "ingredients",
        "baha" to "ingredients",
        "recepi" to "recipe",
        "recipy" to "recipe",
        "resipi" to "recipe",
        "resepi" to "recipe",
        "instuction" to "steps",
        "instuctions" to "steps",
        "intruction" to "steps",
        "intructions" to "steps",
        "langkah" to "steps",
        "cara" to "steps",
        "stepp" to "step",
        "substitue" to "substitute",
        "subtitute" to "substitute",
        "subtitue" to "substitute",
        "subtitude" to "substitute",
        "ganti" to "substitute",
        "tukar" to "substitute",
        "salte" to "salty",
        "saly" to "salty",
        "masin" to "too salty",
        "spisy" to "spicy",
        "spici" to "spicy",
        "pedas" to "too spicy",
        "burnig" to "burning",
        "bunrt" to "burnt",
        "hangus" to "burning",
        "rentung" to "burning",
        "watry" to "watery",
        "wateri" to "watery",
        "cair" to "too watery",
        "stiking" to "sticking",
        "stik" to "sticking",
        "melekat" to "sticking",
        "tawar" to "bland",
        "hambar" to "bland",
        "masam" to "too sour",
        "manis" to "too sweet",
        "pahit" to "bitter",
        "berminyak" to "too oily",
        "mentah" to "raw",
        "liat" to "tough",
        "lembik" to "soggy",
        "kering" to "too dry",
        "chiken" to "chicken",
        "ayam" to "chicken",
        "salmun" to "salmon",
        "ikan" to "fish",
        "udang" to "shrimp",
        "daging" to "beef",
        "garlik" to "garlic",
        "bawang" to "onion",
        "cili" to "chili",
        "chilli" to "chili",
        "santan" to "coconut milk",
        "kicap" to "soy sauce",
        "gula" to "sugar",
        "garam" to "salt",
        "temprature" to "temperature",
        "tempreture" to "temperature",
        "suhu" to "temperature",
        "api" to "heat",
        "minuts" to "minutes",
        "minit" to "minutes",
        "begginer" to "beginner",
        "beginer" to "beginner",
        "sause" to "sauce",
        "brocoli" to "broccoli",
        "cocnut" to "coconut",
        "dunno" to "don't know",
        "idk" to "don't know",
        "xtau" to "don't know",
        "wat" to "what",
        "pls" to "please",
        "plz" to "please",
        "helpp" to "help"
    )

    private val fuzzyVocabulary: List<String> = listOf(
        "ingredients", "substitute", "temperature", "spicy", "salty", "watery", "burning",
        "sticking", "curdled", "bitter", "bland", "sour", "sweet", "oily", "greasy", "soggy",
        "tough", "chewy", "chicken", "salmon", "garlic", "shallot", "onion", "ginger",
        "tomato", "coconut", "noodles", "pasta", "curry", "sauce", "butter", "cream",
        "cheese", "parmesan", "broccoli", "asparagus", "basil", "cilantro", "galangal",
        "lemongrass", "tamarind", "shrimp", "beginner", "calories", "minutes", "doneness",
        "overcooked", "undercooked", "reheat", "microwave", "airfryer", "mistakes",
        "learned", "memory", "instructions", "previous", "repeat", "healthy", "halal",
        "vegan", "vegetarian", "gluten", "explain", "shopping"
    )

    /**
     * Normalizes typos, stretched letters, casual phrasing, and common Malay/Manglish cooking terms
     * into canonical English tokens so the offline AI Coach understands real-world user messages.
     */
    fun normalizeUserQuery(rawQuery: String): String {
        val cleaned = rawQuery.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("([a-z])\\1{2,}"), "$1$1")
            .replace("tak tahu", "don't know")
            .replace("x tahu", "don't know")
            .replace("macam mana", "how to")
            .replace("cmne", "how to")
            .replace("bawang putih", "garlic")
            .replace("dont know", "don't know")
            .replace("do not know", "don't know")
            .replace("no idea", "don't know")

        val tokens = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        val normalizedTokens = tokens.map { rawToken ->
            val leadingPunct = rawToken.takeWhile { !it.isLetterOrDigit() && it != '\'' }
            val trailingPunct = rawToken.takeLastWhile { !it.isLetterOrDigit() && it != '\'' }
            val core = rawToken.substring(
                leadingPunct.length,
                (rawToken.length - trailingPunct.length).coerceAtLeast(leadingPunct.length)
            )
            if (core.isEmpty()) {
                rawToken
            } else {
                val mapped = exactAliasMap[core] ?: fuzzyCorrectToken(core)
                "$leadingPunct$mapped$trailingPunct"
            }
        }
        return normalizedTokens.joinToString(" ")
    }

    private fun fuzzyCorrectToken(token: String): String {
        if (token.length < 5 || token.any { it.isDigit() || it == '\'' }) return token
        if (token in questionStopWords || token in fuzzyVocabulary) return token

        val maxDist = if (token.length >= 7) 2 else 1
        var bestWord = token
        var bestDist = maxDist + 1
        for (candidate in fuzzyVocabulary) {
            if (kotlin.math.abs(candidate.length - token.length) > maxDist) continue
            if (candidate.first() != token.first()) continue
            val d = levenshteinDistance(token, candidate)
            if (d < bestDist) {
                bestDist = d
                bestWord = candidate
            }
        }
        return if (bestDist <= maxDist) bestWord else token
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        val dp = IntArray(n + 1) { it }
        for (i in 1..m) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..n) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + cost)
                prev = temp
            }
        }
        return dp[n]
    }

    fun respond(
        rawQuery: String,
        recipe: Recipe?,
        currentStepIndex: Int,
        conversationHistory: List<String> = emptyList(),
        learnedMistakes: List<CookingMistakeRecord> = emptyList()
    ): CoachReply {
        val query = rawQuery.trim()
        val lower = normalizeUserQuery(query)
        val recipeTitle = recipe?.title ?: "your dish"
        val steps = recipe?.steps.orEmpty()
        val ingredients = recipe?.ingredients.orEmpty()
        val isAsianOrThai = recipe?.category.equals("Asian", ignoreCase = true) ||
            recipe?.country.orEmpty().contains("Thailand", ignoreCase = true) ||
            recipe?.country.orEmpty().contains("Malaysia", ignoreCase = true) ||
            recipe?.country.orEmpty().contains("Japan", ignoreCase = true) ||
            recipe?.country.orEmpty().contains("China", ignoreCase = true)

        // 1. Explicit step navigation, recipe read-back & learned memory commands
        val stepJumpMatch = Regex("""\b(?:step|go to step|jump to step|show step|repeat step|read step)\s*(\d+)\b""").find(lower)
        if (stepJumpMatch != null && steps.isNotEmpty()) {
            val requested = stepJumpMatch.groupValues[1].toIntOrNull()
            if (requested != null && requested in 1..steps.size) {
                val idx = requested - 1
                val stepText = cleanStep(steps[idx])
                val watchout = CookingMistakeLearner.buildStepWatchout(learnedMistakes, recipe, idx)
                return CoachReply(
                    message = buildString {
                        append("📍 **Step $requested of ${steps.size}:**\n$stepText\n\n${buildTechniqueTipForStep(stepText)}")
                        if (watchout != null) append("\n\n$watchout")
                    },
                    jumpToStepIndex = idx,
                    quickFollowUps = listOf("Next step", "Read ingredients", "Fix a problem")
                )
            }
        }
        if (matchesAny(lower, listOf("next step", "move to next", "what is next", "what's next", "whats next", "continue cooking", "done with this step"))) {
            return buildNextStepReply(recipe, currentStepIndex, learnedMistakes)
        }
        if (matchesAny(lower, listOf("previous step", "prev step", "last step", "go back"))) {
            val prevIdx = (currentStepIndex - 1).coerceAtLeast(0)
            val stepText = steps.getOrNull(prevIdx)?.let { cleanStep(it) } ?: "Review your previous preparation."
            val watchout = CookingMistakeLearner.buildStepWatchout(learnedMistakes, recipe, prevIdx)
            return CoachReply(
                message = buildString {
                    append("⬅️ **Back to Step ${prevIdx + 1} of ${steps.size.coerceAtLeast(1)}:**\n$stepText")
                    if (watchout != null) append("\n\n$watchout")
                },
                jumpToStepIndex = prevIdx,
                quickFollowUps = listOf("Next step", "Read ingredients", "Fix a problem")
            )
        }

        // 1b. Learned Mistake Memory Review
        if (matchesAny(
                lower,
                listOf(
                    "my mistakes", "what did you learn", "what have you learned", "learned tips",
                    "my learned", "cooking memory", "cooking habits", "what went wrong before",
                    "past mistakes", "my memory"
                )
            )
        ) {
            return CoachReply(
                message = CookingMistakeLearner.buildLearnedSummary(learnedMistakes, recipe),
                quickFollowUps = listOf("Read ingredients", "Read current step", "Fix a problem")
            )
        }

        // 1c. Read Back & Explain Full Ingredients List (handles "hi i don't know ingredian", "what to buy", etc.)
        if (matchesAny(
                lower,
                listOf(
                    "read ingredients", "read all ingredients", "list ingredients", "show ingredients",
                    "what ingredients", "all ingredients", "ingredient list", "check ingredients",
                    "read back ingredients", "ingredients needed", "don't know ingredients",
                    "what to buy", "what do i need", "shopping list", "ingredients"
                )
            ) && !matchesAny(lower, listOf("substitute", "replace", "missing", "don't have", "dont have"))
        ) {
            val wantsExplanation = matchesAny(lower, listOf("don't know", "explain", "what is", "confused", "beginner", "help"))
            return buildIngredientsReadbackReply(recipe, includeExplainer = wantsExplanation)
        }

        // 1d. Read Back All Steps Overview
        if (matchesAny(
                lower,
                listOf(
                    "read all steps", "all steps", "show all steps", "list steps",
                    "full instructions", "how many steps", "read back steps", "read steps"
                )
            )
        ) {
            return buildAllStepsReadbackReply(recipe, currentStepIndex)
        }

        // 1e. Read Back / Repeat Current Step
        if (matchesAny(
                lower,
                listOf(
                    "read step", "read current step", "read this step", "repeat step",
                    "repeat current step", "what step am i on", "current step", "read back step"
                )
            )
        ) {
            val safeIdx = currentStepIndex.coerceIn(0, (steps.size - 1).coerceAtLeast(0))
            val stepText = steps.getOrNull(safeIdx)?.let { cleanStep(it) }
                ?: "Prepare all ingredients and preheat your cookware."
            val watchout = CookingMistakeLearner.buildStepWatchout(learnedMistakes, recipe, safeIdx)
            return CoachReply(
                message = buildString {
                    append("📖 **Current Step (${safeIdx + 1} of ${steps.size.coerceAtLeast(1)}):**\n$stepText\n\n${buildTechniqueTipForStep(stepText)}")
                    if (watchout != null) append("\n\n$watchout")
                },
                quickFollowUps = listOf("Next step", "Read ingredients", "Fix a problem")
            )
        }

        // 1f. Recipe Info / Menu Name / Dish Overview ("what is the menu name again?", "what am I cooking?", "about this dish")
        if (matchesAny(
                lower,
                listOf(
                    "menu name", "dish name", "recipe name", "name of the menu", "name of the dish",
                    "name of this", "what is the menu", "what is this menu", "what is this dish",
                    "what dish is this", "what recipe is this", "what am i cooking", "what are we cooking",
                    "what is it called", "tell me about this", "describe this", "about this dish",
                    "what category", "what cuisine", "which country", "where is this from"
                )
            )
        ) {
            val category = recipe?.category ?: "Homemade"
            val country = recipe?.country?.takeIf { it.isNotBlank() } ?: "International"
            val prepTime = recipe?.prepTime ?: "20–30 min"
            val calories = recipe?.calories ?: "350 kcal"
            val rating = recipe?.rating ?: "4.8"
            val desc = recipe?.description?.takeIf { it.isNotBlank() }
                ?: "A delicious freshly prepared dish."
            return CoachReply(
                message = buildString {
                    append("🍽️ **Current Dish:** **$recipeTitle**\n\n")
                    append("• **Category & Cuisine:** $category • $country\n")
                    append("• **Prep Time:** $prepTime  |  **Calories:** $calories  |  **Rating:** ⭐ $rating\n")
                    append("• **Details:** ${ingredients.size} ingredients, ${steps.size.coerceAtLeast(1)} steps (currently on **Step ${currentStepIndex + 1}**)\n\n")
                    append("**About this dish:** $desc")
                },
                quickFollowUps = listOf("Read ingredients", "Read current step", "Guide me from Step 1")
            )
        }

        // 1g. Beginner / "I don't know how to cook / start / what to do" Guide
        if (matchesAny(
                lower,
                listOf(
                    "how to cook", "how to make", "how to start", "where to start", "where do i start",
                    "don't know how", "don't know what to do", "don't know where", "beginner",
                    "first time", "i'm lost", "im lost", "confused", "teach me", "guide me",
                    "walk me through", "start cooking"
                )
            )
        ) {
            val prepTime = recipe?.prepTime ?: "20–30 min"
            val firstFewIngs = ingredients.take(5).joinToString("\n") { "• $it" }
            val activeStep = steps.getOrNull(currentStepIndex)?.let { cleanStep(it) }
                ?: "Prepare all ingredients and preheat your cookware."
            val watchout = CookingMistakeLearner.buildStepWatchout(learnedMistakes, recipe, currentStepIndex)
            return CoachReply(
                message = buildString {
                    append("👨‍🍳 **Easy Step-by-Step Guide for $recipeTitle!**\n\n")
                    append("Don't worry — I'll walk you through it one simple step at a time (takes about **$prepTime**, **${steps.size.coerceAtLeast(1)} steps**).\n\n")
                    if (firstFewIngs.isNotBlank()) {
                        append("**1. First, lay out your ingredients:**\n$firstFewIngs")
                        if (ingredients.size > 5) append("\n• *(+${ingredients.size - 5} more — tap \"Read ingredients\" for the full list)*")
                        append("\n\n")
                    }
                    append("**2. Start with Step ${currentStepIndex + 1}:**\n$activeStep\n\n")
                    append(buildTechniqueTipForStep(activeStep))
                    if (watchout != null) append("\n\n$watchout")
                },
                quickFollowUps = listOf("Read ingredients", "Next step", "What heat level?", "Fix a problem")
            )
        }

        // 1g. Specific Ingredient Explainer ("what is galangal?", "i don't know fish sauce", "explain shallots")
        if (matchesAny(lower, listOf("what is", "what are", "don't know", "explain", "mean", "never heard"))) {
            val matchedExplainer = ingredientExplainer.firstOrNull { (keys, _) ->
                keys.any { k -> containsWordOrPhrase(lower, k) }
            }
            if (matchedExplainer != null) {
                val matchedStep = steps.indexOfFirst { st ->
                    matchedExplainer.first.any { k -> st.lowercase(Locale.ROOT).contains(k) }
                }
                return CoachReply(
                    message = buildString {
                        append("🌿 **Ingredient Guide:**\n\n")
                        append(matchedExplainer.second)
                        if (matchedStep >= 0) {
                            append("\n\n📍 **In $recipeTitle:** You'll use this in **Step ${matchedStep + 1}**.")
                        }
                    },
                    quickFollowUps = listOf("Read ingredients", "Ingredient substitutes", "Next step")
                )
            }
        }

        // 2. EMERGENCY & COOKING PROBLEM RESCUES (Highest Priority!)

        // 2a. Burning / Scorched / Smoke
        if (matchesAny(lower, listOf("burn", "burnt", "burning", "scorch", "scorched", "charred", "smoking", "smoke", "black bottom", "on fire"))) {
            return CoachReply(
                message = buildString {
                    append("🚨 **Burn & Scorch Rescue for $recipeTitle:**\n\n")
                    append("1. **Turn off heat immediately** and move the pan off the hot burner.\n")
                    append("2. **DO NOT scrape the burnt bottom** — that spreads bitter char into the whole dish!\n")
                    append("3. **Transfer cleanly:** Gently ladle or lift only the unburnt food into a fresh pan.\n")
                    append("4. **Neutralize smoky taste:** Add a splash of fresh liquid (stock, coconut milk, or water) + a squeeze of lime/lemon or a tiny pinch of sugar, plus fresh herbs at the end.\n")
                    append("5. **Prevent repeat:** Lower heat to **medium-low** and stir aromatics (especially garlic & curry paste) constantly.")
                },
                quickFollowUps = listOf("Tastes bitter now", "Food stuck to pan", "What heat level?")
            )
        }

        // 2b. Too Salty
        if (matchesAny(lower, listOf("too salty", "very salty", "over salted", "oversalted", "too much salt", "salty", "too much soy", "too much fish sauce"))) {
            val isLiquidDish = isSoupSauceOrCurry(recipe)
            return CoachReply(
                message = buildString {
                    append("🧂 **How to Fix Too-Salty $recipeTitle:**\n\n")
                    if (isLiquidDish) {
                        append("• **Dilute the base:** Add a splash of **unsalted water, unsalted stock, or coconut milk/cream** and simmer 2 minutes.\n")
                        append("• **Balance with acid:** Add **1/2–1 tsp fresh lime or lemon juice** (or rice vinegar) — acidity immediately tones down salty sharpness.\n")
                        append("• **Touch of sweetness:** Add a tiny pinch (1/4–1/2 tsp) of **sugar or palm sugar** to round the edge.\n")
                        append("• **Add bulk:** Toss in extra unsalted vegetables, tofu, or serve over plain steamed rice/noodles.")
                    } else {
                        append("• **Brighten with acid:** Squeeze **fresh lime or lemon juice** over the dish to cut perceived saltiness immediately.\n")
                        append("• **Dilute with unsalted bulk:** Mix in extra **plain rice, noodles, unsalted veggies, or a scrambled egg** to absorb excess salt.\n")
                        append("• **Richness softens salt:** A small knob of **unsalted butter**, dollop of yogurt, or splash of coconut cream coats the palate.\n")
                        append("• **Pair smartly:** Serve alongside plain steamed rice, crisp cucumber slices, or fresh herbs.")
                    }
                },
                quickFollowUps = listOf("Still too salty", "Too spicy too", "How to balance flavor")
            )
        }

        // 2c. Too Spicy / Hot
        if (matchesAny(lower, listOf("too spicy", "very spicy", "too hot", "too much chili", "too much chilli", "burning mouth", "less spicy", "reduce spice", "spicy"))) {
            return CoachReply(
                message = buildString {
                    append("🌶️ **How to Cool Down Spicy $recipeTitle:**\n\n")
                    append("• **Add creamy fat (best science fix!):** Capsaicin dissolves in fat, not water. Stir in **coconut milk, heavy cream, unsalted butter, yogurt, or peanut butter**.\n")
                    append("• **Balance with sweet + acid:** Add **1/2–1 tsp sugar/palm sugar/honey** plus a **squeeze of lime or lemon juice**.\n")
                    append("• **Add starch bulk:** Increase unsalted **rice, noodles, potatoes, or vegetables** to spread the heat out.\n")
                    append("• **Remove visible chili pieces:** Fish out whole chilies or seeds if they are still simmering.")
                },
                quickFollowUps = listOf("Too salty", "Too sweet", "How to balance flavor")
            )
        }

        // 2d. Too Sweet
        if (matchesAny(lower, listOf("too sweet", "very sweet", "too much sugar", "overly sweet"))) {
            return CoachReply(
                message = buildString {
                    append("🍋 **How to Fix Too-Sweet $recipeTitle:**\n\n")
                    append("• **Add bright acid:** Stir in **fresh lime juice, lemon juice, or rice/apple cider vinegar** 1/2 tsp at a time.\n")
                    append("• **Add savory salt/umami:** Add a small pinch of **salt**, or a dash of **soy sauce / fish sauce** (if savory) to pull sweetness back into balance.\n")
                    append("• **Add heat or bitterness:** A pinch of **black pepper, chili flakes**, or fresh herbs (cilantro, scallions, parsley) cuts cloying sweetness.")
                },
                quickFollowUps = listOf("Too sour now", "Tastes bland", "Check doneness")
            )
        }

        // 2e. Too Sour / Acidic
        if (matchesAny(lower, listOf("too sour", "very sour", "too acidic", "too tangy", "too much lime", "too much lemon", "too much vinegar", "too much tamarind"))) {
            return CoachReply(
                message = buildString {
                    append("🍯 **How to Fix Too-Sour $recipeTitle:**\n\n")
                    append("• **Counter with sweetness:** Add **1/2 tsp sugar, palm sugar, or honey** at a time, tasting after each stir.\n")
                    append("• **Soften with richness:** Stir in a splash of **coconut milk, cream, or a knob of unsalted butter**.\n")
                    append("• **Tomato-sauce trick:** If it's a tomato dish, a *tiny* pinch (**1/8 tsp**) of **baking soda** neutralizes sharp acid instantly (it will fizz briefly).")
                },
                quickFollowUps = listOf("Too sweet now", "Too watery", "How to balance flavor")
            )
        }

        // 2f. Too Bitter
        if (matchesAny(lower, listOf("bitter", "tastes bitter", "burnt garlic"))) {
            return CoachReply(
                message = buildString {
                    append("🌿 **How to Fix Bitterness in $recipeTitle:**\n\n")
                    append("• **Check for burnt garlic/spices:** Pick out any dark charred specks first so bitterness doesn't keep infusing.\n")
                    append("• **Salt blocks bitterness:** Add a small pinch of **salt** — biologically, sodium suppresses bitter taste receptors!\n")
                    append("• **Smooth with fat + sweet:** Stir in a **touch of butter/oil or coconut milk** plus **1/2 tsp sugar or honey** and a drop of **lime/lemon juice**.")
                },
                quickFollowUps = listOf("Tastes bland", "Food stuck to pan", "How to balance flavor")
            )
        }

        // 2g. Tastes Bland / Flat / Not Flavorful
        if (matchesAny(lower, listOf("bland", "tasteless", "no flavor", "no flavour", "flat", "boring", "missing something", "balance flavor", "more flavor", "taste better"))) {
            val umamiTip = if (isAsianOrThai) {
                "**fish sauce, soy sauce, oyster sauce, or toasted sesame oil**"
            } else {
                "**parmesan, Worcestershire, tomato paste, garlic butter, or bouillon**"
            }
            return CoachReply(
                message = buildString {
                    append("✨ **4-Step Chef Flavor Boost for $recipeTitle:**\n\n")
                    append("1. **Seasoning check:** Taste a spoonful with an extra tiny pinch of **salt** — under-salting is the #1 reason dishes taste flat.\n")
                    append("2. **Wake it up with acid:** Add **1/2 tsp fresh lime/lemon juice or vinegar** right before serving. It makes dull flavors pop instantly!\n")
                    append("3. **Layer umami:** Add a dash of $umamiTip.\n")
                    append("4. **Fresh finish:** Top with **fresh cracked pepper, herbs (cilantro/basil/scallions), or toasted garlic** right before plating.")
                },
                quickFollowUps = listOf("Too salty", "Too spicy", "Check doneness")
            )
        }

        // 2h. Too Oily / Greasy
        if (matchesAny(lower, listOf("too oily", "very oily", "greasy", "too greasy", "too much oil", "floating oil", "oily"))) {
            return CoachReply(
                message = buildString {
                    append("🧻 **How to Fix Oily / Greasy $recipeTitle:**\n\n")
                    append("• **For soups/curries/sauces:** Tilt the pot slightly and skim pooled oil with a spoon, OR dip the bottom of a **metal ladle filled with ice cubes** along the surface — oil solidifies onto the cold ladle!\n")
                    append("• **For stir-fries/fried food:** Drain on a **wire rack** (or blot gently with paper towels) rather than leaving it sitting in the pan.\n")
                    append("• **Cut the grease on the palate:** Finish with **fresh lime/lemon juice, pickled veggies, or crisp herbs**.")
                },
                quickFollowUps = listOf("Not crispy enough", "Too watery", "How to balance flavor")
            )
        }

        // 2i. Fishy / Gamey Smell
        if (matchesAny(lower, listOf("fishy", "smells bad", "gamey", "pork smell", "meat smell", "remove smell"))) {
            return CoachReply(
                message = buildString {
                    append("🍋 **How to Remove Fishy / Gamey Odor:**\n\n")
                    append("• **Before cooking:** Pat seafood/meat completely dry, then rub briefly with **ginger slices, lime/lemon juice, or a splash of rice wine/milk** (rinse & pat dry after 5 min).\n")
                    append("• **While cooking:** Add aromatic deodorizers — **smashed ginger, scallions, garlic, lemongrass, or white pepper**.\n")
                    append("• **Safety check:** If raw meat/seafood smells sour, slimy, or ammonia-like, do **not** cook or eat it.")
                },
                quickFollowUps = listOf("Is it cooked safely?", "How to balance flavor")
            )
        }

        // 2j. Too Watery / Runny / Thin / How to Thicken
        if (matchesAny(lower, listOf("watery", "too thin", "runny", "soupy", "not thick", "thicken", "too much water", "too much liquid"))) {
            return CoachReply(
                message = buildString {
                    append("🥣 **How to Thicken $recipeTitle Fast:**\n\n")
                    append("• **Cornstarch / Tapioca Slurry (fastest!):** Mix **1 tsp cornstarch (or tapioca starch) + 2 tsp COLD water**, stir into the simmering dish, and cook 1–2 min until glossy and thick.\n")
                    append("• **Natural Reduction:** Uncover the pan and simmer on **medium-high** for 3–5 minutes, stirring often so excess steam evaporates.\n")
                    append("• **Creamy Finish:** Stir in **1 tbsp cold butter** off-heat, **coconut cream**, or mash a few pieces of cooked potato/veggies into the sauce.")
                },
                quickFollowUps = listOf("Sauce split/curdled", "Too salty", "Too thick now")
            )
        }

        // 2k. Too Thick / Dry / Clumpy
        if (matchesAny(lower, listOf("too thick", "too dry", "dried out", "clumpy", "lumpy", "paste", "how to thin"))) {
            return CoachReply(
                message = buildString {
                    append("💧 **How to Loosen / Rescue Dry or Thick $recipeTitle:**\n\n")
                    append("• **Add warm liquid gradually:** Whisk in **1–2 tablespoons at a time** of **warm stock, pasta water, coconut milk, or hot water** over low heat (cold water can shock sauces).\n")
                    append("• **For dry meat/stir-fry:** Add 2 tbsp warm broth/sauce + 1 tsp oil or butter, **cover with a lid for 1–2 minutes** on low heat to re-steam moisture in.\n")
                    append("• **For lumpy sauce:** Whisk briskly off-heat or strain through a fine sieve.")
                },
                quickFollowUps = listOf("Meat is tough/chewy", "Sauce curdled", "How to balance flavor")
            )
        }

        // 2l. Sauce Curdled / Split / Separated
        if (matchesAny(lower, listOf("curdle", "curdled", "split", "separated", "broken sauce", "oily sauce"))) {
            return CoachReply(
                message = buildString {
                    append("🌀 **How to Fix a Split / Curdled Sauce:**\n\n")
                    append("1. **Pull off the heat immediately** — overheating causes cream, coconut milk, or butter emulsions to break.\n")
                    append("2. **Re-emulsify:** Whisk in **1–2 tbsp cold water, milk, or an ice cube** vigorously until smooth.\n")
                    append("3. **Stubborn split:** Blend for 15 seconds (or whisk in a tiny **1/2 tsp cornstarch + 1 tbsp cold water** slurry on low heat) to bind the fat and liquid back together.")
                },
                quickFollowUps = listOf("Too watery", "What heat level?")
            )
        }

        // 2m. Sticking to Pan
        if (matchesAny(lower, listOf("stick", "sticking", "stuck", "glued to pan", "pan stick"))) {
            return CoachReply(
                message = buildString {
                    append("🍳 **Why Food Sticks & How to Fix It Right Now:**\n\n")
                    append("• **Don't force-scrape yet:** Proteins (chicken, fish, steak) naturally release once a golden sear crust forms — wait **30–60 seconds** before gently sliding a thin spatula under.\n")
                    append("• **Instant release (Deglaze):** Splash **2 tbsp warm water or stock** into the pan and gently scrape with a wooden spoon — steam lifts stuck food cleanly!\n")
                    append("• **Next batch tip:** Heat the dry pan *first*, then add oil until shimmering, and **pat food dry** before placing it in.")
                },
                quickFollowUps = listOf("It started burning", "Raw inside", "What heat level?")
            )
        }

        // 2n. Raw Inside / Burnt Outside
        if (matchesAny(lower, listOf("raw inside", "undercooked inside", "pink inside", "not cooked inside", "outside burnt", "outside cooked", "bloody"))) {
            return CoachReply(
                message = buildString {
                    append("🔥 **Fix for Raw Inside / Dark Outside:**\n\n")
                    append("1. **Drop heat to low / medium-low** immediately (the pan was too hot for the thickness of the piece).\n")
                    append("2. **Cover & Steam-Finish:** Add **1–2 tbsp water or stock** to the pan and put a **lid on for 3–5 minutes** — gentle steam cooks the center without burning the outside!\n")
                    append("3. **Oven rescue (thick cuts):** Transfer to a **180°C / 350°F oven for 5–8 minutes** until the center reaches safe temp.\n")
                    append("4. **Quick check:** Slice the thickest piece in half (or check temp: chicken 74°C, pork/fish 63°C).")
                },
                quickFollowUps = listOf("Safe internal temps?", "Check my cooking 📷", "What heat level?")
            )
        }

        // 2o. Tough / Chewy / Rubbery Meat
        if (matchesAny(lower, listOf("tough", "chewy", "rubbery", "hard meat", "overcooked meat", "dry chicken", "dry pork", "dry beef"))) {
            return CoachReply(
                message = buildString {
                    append("🥩 **How to Rescue Tough or Chewy Meat:**\n\n")
                    append("• **Slice ultra-thin *against the grain*:** Cutting perpendicular to the muscle fibers makes even tough meat feel tender immediately.\n")
                    append("• **If it's a stew/curry/braise:** Tough cuts (chuck, shoulder, brisket) actually need **more gentle time**, not less — cover and simmer on **low heat 20–30 min longer** until collagen melts.\n")
                    append("• **If it's dry breast/fish:** Toss warm slices in a **glossy butter, pan sauce, or coconut-lime dressing** so every bite stays juicy.\n")
                    append("• **Next time:** Don't overcook shrimp/squid (just 1–2 min!) and try **velveting** stir-fry meat with cornstarch.")
                },
                quickFollowUps = listOf("What is velveting?", "Safe internal temps?")
            )
        }

        // 2p. Rice / Noodle Texture Issues
        if (matchesAny(lower, listOf("mushy rice", "soggy rice", "undercooked rice", "hard rice", "crunchy rice", "sticky noodle", "clumpy noodle", "mushy noodle", "soggy noodle", "overcooked pasta"))) {
            return CoachReply(
                message = buildString {
                    append("🍚 **Rice & Noodle Rescue:**\n\n")
                    append("• **Undercooked / crunchy rice:** Sprinkle **2–3 tbsp hot water** over the top, cover tightly with a lid, and steam on **lowest heat for 5–8 min**, then rest 5 min off-heat.\n")
                    append("• **Mushy / wet rice:** Spread it thin on a wide baking tray for 5–10 min so steam escapes, or pan-fry on high heat with oil into **crispy fried rice**!\n")
                    append("• **Clumpy / sticky noodles:** Rinse briefly under warm water, drain well, and toss with **1 tsp oil** or warm sauce immediately.")
                },
                quickFollowUps = listOf("Too watery", "Food stuck to pan")
            )
        }

        // 2q. Dough / Batter Issues
        if (matchesAny(lower, listOf("sticky dough", "wet dough", "dry dough", "crumbly dough", "tough dough", "batter too thin", "batter too thick", "dough won't rise", "not rising"))) {
            return CoachReply(
                message = buildString {
                    append("🥟 **Dough & Batter Rescue:**\n\n")
                    append("• **Too sticky:** Dust **1 tbsp flour at a time** (don't dump lots at once), lightly oil your hands, or chill 15 min to firm up.\n")
                    append("• **Too dry / crumbly:** Add **1 tsp warm water or milk at a time** and knead gently until cohesive.\n")
                    append("• **Springs back / tough to roll:** Cover and **rest 15 minutes** so the gluten relaxes.\n")
                    append("• **Not rising:** Check if yeast expired or water was too hot (>50°C kills yeast); place bowl in a warm, draft-free spot.")
                },
                quickFollowUps = listOf("Not crispy enough", "Substitutes for flour")
            )
        }

        // 2r. Not Crispy / Soggy Fried Food
        if (matchesAny(lower, listOf("not crispy", "soggy", "crispy", "crunchy", "oil temp", "deep fry"))) {
            return CoachReply(
                message = buildString {
                    append("🍤 **How to Get Restaurant-Level Crispiness:**\n\n")
                    append("• **Check oil temperature (175–185°C / 350–365°F):** Dip a wooden chopstick into the oil — steady tiny bubbles mean it's ready. Cool oil makes food greasy and soggy!\n")
                    append("• **Don't overcrowd the pan:** Fry in small batches so oil temperature doesn't crash.\n")
                    append("• **Double-fry rescue:** Re-fry soggy pieces for **45–60 seconds in hot oil** (or crisp in an **air fryer at 200°C for 3–4 min**).\n")
                    append("• **Drain on a wire rack** instead of paper towels so bottom steam escapes.")
                },
                quickFollowUps = listOf("Too oily", "Air fryer conversion?")
            )
        }

        // 3. DIETARY & ALLERGY CONVERSIONS
        if (matchesAny(lower, listOf("halal", "no pork", "muslim", "no alcohol", "alcohol free"))) {
            return CoachReply(
                message = buildString {
                    append("🕌 **Halal Adaptation for $recipeTitle:**\n\n")
                    append("• **Pork / Bacon / Lard:** Swap with **boneless chicken thighs, beef, duck**, or **vegetable/olive oil**.\n")
                    append("• **Cooking Wine / Mirin / Sake:** Replace with **chicken/vegetable broth + 1 tsp rice vinegar or lime juice** (add 1/2 tsp sugar for mirin).\n")
                    append("• **Sauces:** Check labels on oyster sauce, fish sauce, and soy sauce for certified halal versions.")
                },
                quickFollowUps = listOf("Ingredient substitutes", "Vegetarian option?")
            )
        }
        if (matchesAny(lower, listOf("vegan", "vegetarian", "plant based", "no meat", "meatless"))) {
            return CoachReply(
                message = buildString {
                    append("🌱 **Vegetarian / Vegan Adaptation for $recipeTitle:**\n\n")
                    append("• **Meat / Seafood:** Swap with **pressed extra-firm tofu, tempeh, king oyster mushrooms**, or **chickpeas**.\n")
                    append("• **Fish / Oyster Sauce:** Use **soy sauce + a pinch of nori/seaweed** or **vegetarian mushroom stir-fry sauce**.\n")
                    append("• **Butter / Cream / Dairy:** Use **olive oil, coconut cream, or oat milk**.\n")
                    append("• **Stock:** Swap with rich **vegetable or shiitake mushroom broth**.")
                },
                quickFollowUps = listOf("Gluten-free option?", "How to balance flavor")
            )
        }
        if (matchesAny(lower, listOf("gluten free", "gluten-free", "celiac", "no gluten"))) {
            return CoachReply(
                message = buildString {
                    append("🌾 **Gluten-Free Adaptation for $recipeTitle:**\n\n")
                    append("• **Soy Sauce / Oyster Sauce:** Use certified **gluten-free tamari** or **coconut aminos**.\n")
                    append("• **Flour / Thickener:** Swap with **cornstarch, tapioca starch, rice flour**, or a **1:1 gluten-free flour blend**.\n")
                    append("• **Noodles / Pasta:** Use **100% rice noodles, glass (mung bean) noodles**, or **gluten-free pasta**.")
                },
                quickFollowUps = listOf("Dairy-free option?", "Ingredient substitutes")
            )
        }
        if (matchesAny(lower, listOf("dairy free", "dairy-free", "lactose", "no dairy", "nut free", "nut allergy", "allergic to peanut", "allergic to nuts"))) {
            return CoachReply(
                message = buildString {
                    append("🛡️ **Allergy-Safe Adaptation for $recipeTitle:**\n\n")
                    if ("nut" in lower || "peanut" in lower) {
                        append("• **Peanuts / Tree Nuts:** Swap with **toasted pumpkin seeds (pepitas), sunflower seeds, roasted sesame seeds**, or **crispy fried shallots** for crunch.\n")
                        append("• **Peanut Butter:** Swap 1:1 with **sunflower seed butter (SunButter)** or **tahini**.")
                    } else {
                        append("• **Butter:** Swap with **olive oil, avocado oil, or vegan butter**.\n")
                        append("• **Cream / Milk:** Swap with **full-fat coconut milk, oat milk**, or **cashew cream**.\n")
                        append("• **Cheese:** Use **nutritional yeast** for savory depth or dairy-free cheese.")
                    }
                },
                quickFollowUps = listOf("Ingredient substitutes", "Gluten-free option?")
            )
        }

        // 4. SPECIFIC INGREDIENT SUBSTITUTION (Checks 45+ real ingredients!)
        val isAskingSubstitute = matchesAny(
            lower,
            listOf("substitute", "replace", "instead of", "swap", "don't have", "dont have", "do not have", "no ", "out of", "missing", "without", "alternative", "can i use")
        )
        val isAskingRecipeUsage = matchesAny(
            lower,
            listOf("when", "how much", "how many", "how to", "where", "add", "put", "need")
        )
        val matchedSubs = substitutionGuide.filter { (keys, _) ->
            keys.any { k -> containsWordOrPhrase(lower, k) }
        }
        if (matchedSubs.isNotEmpty() && (isAskingSubstitute || (!isAskingRecipeUsage && lower.split(Regex("\\s+")).size <= 3))) {
            val subBody = matchedSubs.take(3).joinToString("\n\n") { "• ${it.second}" }
            return CoachReply(
                message = "🔄 **Chef Substitution for $recipeTitle:**\n\n$subBody\n\n💡 *Tip:* Always taste after substituting — some swaps are slightly sweeter or saltier than the original!",
                quickFollowUps = listOf("How to balance flavor", "All recipe substitutes")
            )
        }
        if (isAskingSubstitute) {
            return CoachReply(
                message = buildRecipeSubstitutesSummary(recipe),
                quickFollowUps = listOf("No fish sauce", "No coconut milk", "No butter")
            )
        }

        // 5. EQUIPMENT & COOKING METHOD SWAPS
        if (matchesAny(lower, listOf("air fryer", "airfryer", "air-fryer"))) {
            return CoachReply(
                message = buildString {
                    append("💨 **Air Fryer Conversion for $recipeTitle:**\n\n")
                    append("• **Temperature:** Lower oven/frying temp by **20°C (25°F)** (typically **180–195°C / 360–380°F**).\n")
                    append("• **Time:** Cut cooking time by about **20%**, and **shake/flip halfway**.\n")
                    append("• **Crispiness tip:** Lightly mist or brush with oil and leave space between pieces for airflow (don't stack!).")
                },
                quickFollowUps = listOf("Not crispy enough", "Safe internal temps?")
            )
        }
        if (matchesAny(lower, listOf("no wok", "regular pan", "frying pan", "skillet", "induction", "oven", "microwave", "rice cooker", "slow cooker"))) {
            return CoachReply(
                message = buildString {
                    append("🍳 **Equipment Swap Tip for $recipeTitle:**\n\n")
                    when {
                        "wok" in lower || "skillet" in lower || "pan" in lower ->
                            append("• **No wok? No problem!** Use your **widest heavy skillet** (cast iron or stainless steel). Cook proteins and veggies in **smaller batches** on medium-high heat so ingredients sear instead of steaming.")
                        "microwave" in lower ->
                            append("• **Microwave tip:** Cover loosely with a damp paper towel, heat in **45–60 second bursts**, stirring in between so heat distributes evenly.")
                        "rice cooker" in lower ->
                            append("• **Rice Cooker tip:** Sauté aromatics first on the 'Cook' setting with a splash of oil, then add liquid + main ingredients and close the lid until tender.")
                        "slow cooker" in lower ->
                            append("• **Slow Cooker tip:** Reduce liquid by ~25% (less evaporation), cook **4–6 hours on LOW** or **2–3 hours on HIGH**, and add delicate herbs/cream in the last 15 minutes.")
                        else ->
                            append("• **Oven / Induction tip:** Preheat thoroughly first. On induction, heat rises much faster than gas — start **one level lower** than usual so garlic and sauces don't scorch.")
                    }
                },
                quickFollowUps = listOf("What heat level?", "Food stuck to pan")
            )
        }

        // 6. COOKING GLOSSARY / "WHAT IS ... / HOW TO ..."
        val glossaryMatch = culinaryGlossary.firstOrNull { (keys, _) ->
            keys.any { k -> containsWordOrPhrase(lower, k) }
        }
        if (glossaryMatch != null && matchesAny(lower, listOf("what is", "what does", "how to", "how do i", "mean", "explain", "tip"))) {
            return CoachReply(
                message = "👨‍🍳 **Chef Technique Guide:**\n\n${glossaryMatch.second}",
                quickFollowUps = listOf("What heat level?", "Check doneness")
            )
        }

        // 7. SAFE DONENESS / INTERNAL TEMPS / IS IT READY?
        if (matchesAny(lower, listOf("done", "ready", "cooked through", "safe to eat", "internal temp", "thermometer", "still pink", "check cooking", "overcooked"))) {
            val ingJoined = ingredients.joinToString(" ").lowercase(Locale.ROOT)
            return CoachReply(
                message = buildString {
                    append("👀 **Doneness & Food Safety Check for $recipeTitle:**\n\n")
                    if ("chicken" in ingJoined || "duck" in ingJoined) {
                        append("• **Chicken / Poultry:** **74°C (165°F)** at thickest part; juices run clear with no translucent pink.\n")
                    }
                    if ("pork" in ingJoined || "beef" in ingJoined || "steak" in ingJoined) {
                        append("• **Pork / Beef:** **63°C (145°F)** whole cuts (rest 3 min), **71°C (160°F)** for ground meat.\n")
                    }
                    if ("fish" in ingJoined || "salmon" in ingJoined || "shrimp" in ingJoined || "prawn" in ingJoined) {
                        append("• **Fish / Shrimp:** **63°C (145°F)**; fish flakes cleanly with a fork; shrimp turns opaque pink in a loose **C-shape** (tight O-shape = overcooked!).\n")
                    }
                    if ("pasta" in ingJoined || "noodle" in ingJoined) {
                        append("• **Pasta / Noodles:** Bite one piece — tender outside with a tiny firm bite (*al dente*).\n")
                    }
                    append("• **General visual test:** Sauce coats the back of a spoon, vegetables are bright & tender-crisp.\n")
                    append("📷 *Tap **\"Check My Cooking\"** below to snap your pan and let me inspect its color & sear!*")
                },
                quickFollowUps = listOf("Raw inside, dark outside", "Meat is tough", "Next step")
            )
        }

        // 8. HEAT / TEMPERATURE CONTROL
        if (matchesAny(lower, listOf("heat", "temperature", "fire", "flame", "medium", "high heat", "low heat", "burner", "hot enough"))) {
            val currentStep = steps.getOrNull(currentStepIndex).orEmpty().lowercase(Locale.ROOT)
            val stepHeatAdvice = when {
                "sear" in currentStep || "stir-fry" in currentStep || "wok" in currentStep ->
                    "For your current step (**Step ${currentStepIndex + 1}**), use **Medium-High heat** until the oil shimmers gently (not smoking heavily)."
                "simmer" in currentStep || "curry" in currentStep || "cream" in currentStep || "coconut" in currentStep ->
                    "For your current step (**Step ${currentStepIndex + 1}**), keep it at **Medium-Low heat** (gentle bubbles) so sauces thicken without splitting or scorching."
                "bake" in currentStep || "roast" in currentStep ->
                    "For your current step (**Step ${currentStepIndex + 1}**), preheat the oven fully (**180–200°C / 350–400°F**) before placing the tray on the middle rack."
                else ->
                    "For **Step ${currentStepIndex + 1}**, **Medium heat** is your safest sweet spot — steady gentle sizzle without burning aromatics."
            }
            return CoachReply(
                message = buildString {
                    append("🔥 **Heat Control for $recipeTitle:**\n\n")
                    append("$stepHeatAdvice\n\n")
                    append("• **Garlic / shallots / spices:** Medium-low (burns in 30 seconds on high!)\n")
                    append("• **Searing meats / stir-fry:** Medium-high in uncrowded batches\n")
                    append("• **Simmering curries / creams / broths:** Low to medium-low")
                },
                quickFollowUps = listOf("It's starting to burn", "Food sticking to pan", "Check doneness")
            )
        }

        // 9. TIME / HOW LONG
        if (matchesAny(lower, listOf("how long", "time", "minutes", "mins", "hours", "faster", "quick"))) {
            val prep = recipe?.prepTime ?: "20–25 min"
            return CoachReply(
                message = buildString {
                    append("⏱ **Timing Guide for $recipeTitle:**\n\n")
                    append("• **Total estimated time:** **$prep**.\n")
                    append("• **Pro tip:** Always trust **visual & aroma cues** over the clock (stove burners vary widely!) — look for golden edges, fragrant aromatics, and tender texture.\n")
                    append("• **Want it faster?** Slice proteins & vegetables thinner and uniformly, and boil water in a kettle first before pouring into your pot.")
                },
                quickFollowUps = listOf("Check doneness", "What heat level?", "Next step")
            )
        }

        // 10. STORAGE / LEFTOVERS / REHEATING / PREP AHEAD
        if (matchesAny(lower, listOf("store", "storage", "leftover", "leftovers", "fridge", "freeze", "freezer", "reheat", "make ahead", "prep ahead", "keep"))) {
            return CoachReply(
                message = buildString {
                    append("🥡 **Storage & Reheating for $recipeTitle:**\n\n")
                    append("• **Fridge:** Cool to room temp (within 2 hours), seal in an airtight container, and store **3–4 days** (seafood: **1–2 days**).\n")
                    append("• **Freezer:** Curries, stews, soups, and braised dishes freeze great for **up to 2 months** (avoid freezing crisp salads or cream sauces).\n")
                    append("• **Best Reheat:** Reheat gently in a skillet/pot with **1–2 tbsp water or stock** so it stays juicy — or use an air fryer/oven for crispy foods.")
                },
                quickFollowUps = listOf("How to scale servings?", "Calories & nutrition?")
            )
        }

        // 11. SERVINGS / SCALING
        if (matchesAny(lower, listOf("double", "triple", "half", "halve", "scale", "serving", "servings", "for 4", "for 6", "for 2", "more people"))) {
            return CoachReply(
                message = buildString {
                    append("⚖️ **Scaling Guide for $recipeTitle:**\n\n")
                    append("• **Tip:** You can also use the **+ / − Serving Stepper** right on the recipe page to auto-scale every ingredient!\n")
                    append("• **Seasoning rule when doubling:** Start with **1.5× salt, chili, and strong spices** first, then adjust to taste at the end.\n")
                    append("• **Pan size rule:** Cook doubled stir-fries or seared meats in **2 batches** so the pan doesn't steam.")
                },
                quickFollowUps = listOf("List ingredients", "Storage & reheating")
            )
        }

        // 12. CALORIES / NUTRITION / MAKE IT HEALTHIER
        if (matchesAny(lower, listOf("calorie", "calories", "healthy", "healthier", "diet", "keto", "low carb", "protein", "fat", "nutrition"))) {
            val cal = recipe?.calories ?: "380 kcal"
            return CoachReply(
                message = buildString {
                    append("🥗 **Nutrition & Lighter Swaps for $recipeTitle:**\n\n")
                    append("• **Estimated calories:** **$cal** per serving.\n")
                    append("• **Make it lighter without losing flavor:** Use half the oil (nonstick pan or air fryer), swap heavy cream for **light coconut milk or Greek yogurt**, double the colorful vegetables, and boost flavor with **garlic, ginger, herbs, and fresh lime** (zero extra calories!).")
                },
                quickFollowUps = listOf("Air fryer conversion?", "How to balance flavor")
            )
        }

        // 13. SIDE DISHES / WHAT TO SERVE WITH
        if (matchesAny(lower, listOf("serve with", "side dish", "pairing", "pair with", "go with", "eat with", "garnish"))) {
            val pairing = when {
                isAsianOrThai -> "**steamed jasmine rice** (or sticky rice), crisp sliced **cucumber**, fresh **Thai basil/cilantro**, lime wedges, and a light soup or green salad."
                recipe?.category.equals("Dessert", ignoreCase = true) -> "**fresh berries**, a scoop of vanilla ice cream, mint leaves, or hot black coffee/tea."
                recipe?.category.equals("Pizza", ignoreCase = true) || recipe?.category.equals("Burger", ignoreCase = true) -> "a **crisp arugula/garden salad** with lemon vinaigrette, pickles, or roasted garlic wedges."
                else -> "**crusty bread, roasted seasonal vegetables, garlic mashed potatoes**, or a bright lemon-dressed green salad."
            }
            return CoachReply(
                message = "🍽️ **Best Pairings for $recipeTitle:**\n\nServe with $pairing",
                quickFollowUps = listOf("Storage & reheating", "How to balance flavor")
            )
        }

        // 14. INGREDIENTS LIST / ALL STEPS OVERVIEW
        if (matchesAny(lower, listOf("what ingredients", "list ingredients", "show ingredients", "ingredients list", "what do i need", "shopping list"))) {
            val ingList = if (ingredients.isNotEmpty()) {
                ingredients.joinToString("\n") { "• $it" }
            } else {
                "• Check the recipe details screen for the full ingredient checklist."
            }
            return CoachReply(
                message = "🧺 **Ingredients for $recipeTitle (${ingredients.size} items):**\n\n$ingList\n\n💡 *Missing any of these? Just type \"no [ingredient]\" and I'll give you an exact swap!*",
                quickFollowUps = listOf("All recipe substitutes", "Next step")
            )
        }
        if (matchesAny(lower, listOf("all steps", "overview", "full recipe", "summary", "how many steps"))) {
            val stepSummary = if (steps.isNotEmpty()) {
                steps.mapIndexed { i, s ->
                    val marker = if (i == currentStepIndex) "👉 " else ""
                    "$marker**${i + 1}.** ${cleanStep(s)}"
                }.joinToString("\n")
            } else {
                "Prepare ingredients and cook until tender."
            }
            return CoachReply(
                message = "📋 **Full Steps for $recipeTitle:**\n\n$stepSummary",
                quickFollowUps = listOf("Next step", "List ingredients")
            )
        }

        // 15. GREETINGS / THANKS
        if (matchesAny(lower, listOf("thank", "thanks", "thx", "awesome", "great", "perfect", "got it", "okay", "ok"))) {
            return CoachReply(
                message = "😊 You're welcome, Chef! You've got this — let me know right away if anything tastes off, gets too thick/thin, or if you want me to inspect a photo of your pan!",
                quickFollowUps = listOf("Next step", "Check doneness", "Fix a flavor problem")
            )
        }
        if (lower in setOf("hi", "hello", "hey", "help", "help me", "fix a problem", "fix a flavor problem")) {
            return CoachReply(
                message = buildString {
                    append("👩‍🍳 **Live Kitchen Rescue Ready for $recipeTitle!**\n\n")
                    append("Tell me what's happening in your pan right now — for example:\n")
                    append("• **Taste fix:** *\"Too salty\"*, *\"too spicy\"*, *\"tastes bland\"*, *\"too sour\"*, *\"too oily\"*\n")
                    append("• **Texture/heat rescue:** *\"Sauce too watery\"*, *\"it's burning\"*, *\"food sticking\"*, *\"raw inside\"*, *\"meat is tough\"*\n")
                    append("• **Missing ingredient:** *\"No fish sauce\"*, *\"replace coconut milk\"*, *\"make it halal / vegan\"*\n")
                    append("• **Live visual check:** Tap **\"Check My Cooking 📷\"** to snap your pan!")
                },
                quickFollowUps = listOf("Too salty", "Too watery", "Tastes bland", "No fish sauce")
            )
        }

        // 16. CONTEXTUAL FOLLOW-UP (if previous turn was about a problem, e.g. "still too salty" / "what else?")
        val lastUserTopic = conversationHistory.lastOrNull()?.lowercase(Locale.ROOT).orEmpty()
        if (matchesAny(lower, listOf("still", "didn't work", "didnt work", "what else", "more tip", "another way")) && lastUserTopic.isNotBlank()) {
            return CoachReply(
                message = buildString {
                    append("🛠️ **Extra Rescue Plan for $recipeTitle:**\n\n")
                    append("Since the first tweak wasn't enough:\n")
                    append("1. **Pause the heat** so nothing overcooks while you adjust.\n")
                    append("2. **Scoop out a small test bowl (2 tbsp)** and test your fix (acid, splash of stock/coconut milk, pinch of sugar, or starch slurry) on the sample *before* adding to the whole pot!\n")
                    append("3. **Pair with neutral balance:** Serving over plain steamed rice, noodles, or crisp fresh veggies instantly rescues strong sauces.\n")
                    append("📷 Or snap a quick photo with **\"Check My Cooking\"** so I can look at it!")
                },
                quickFollowUps = listOf("Too salty", "Too spicy", "Too watery")
            )
        }

        // 17. SMART FUZZY RECIPE-AWARE KEYWORD SEARCH (Answers about specific ingredients/actions in THIS recipe!)
        val queryTokens = extractMeaningfulTokens(lower)
        if (queryTokens.isNotEmpty() && recipe != null) {
            val matchingIngredients = ingredients.filter { ing ->
                val ingWords = ing.lowercase(Locale.ROOT).split(Regex("[^a-z]+")).filter { it.length >= 3 }
                val ingLow = ing.lowercase(Locale.ROOT)
                queryTokens.any { tok ->
                    tok in ingLow || ingWords.any { w -> isFuzzyWordMatch(tok, w) }
                }
            }
            val matchingSteps = steps.mapIndexedNotNull { idx, step ->
                val stepWords = step.lowercase(Locale.ROOT).split(Regex("[^a-z]+")).filter { it.length >= 3 }
                val stepLow = step.lowercase(Locale.ROOT)
                if (queryTokens.any { tok -> tok in stepLow || stepWords.any { w -> isFuzzyWordMatch(tok, w) } }) {
                    idx to cleanStep(step)
                } else {
                    null
                }
            }

            if (matchingIngredients.isNotEmpty() || matchingSteps.isNotEmpty()) {
                return CoachReply(
                    message = buildString {
                        append("🔎 **About \"${queryTokens.joinToString(" ")}\" in $recipeTitle:**\n\n")
                        if (matchingIngredients.isNotEmpty()) {
                            append("**Amount needed:**\n")
                            matchingIngredients.take(3).forEach { append("• $it\n") }
                            append("\n")
                        }
                        if (matchingSteps.isNotEmpty()) {
                            append("**Where it's used:**\n")
                            matchingSteps.take(2).forEach { (idx, txt) ->
                                append("• **Step ${idx + 1}:** $txt\n")
                            }
                            append("\n")
                        }
                        val relatedExplainer = ingredientExplainer.firstOrNull { (keys, _) ->
                            keys.any { k -> queryTokens.any { tok -> tok in k || k in lower } }
                        }
                        val relatedSub = substitutionGuide.firstOrNull { (keys, _) ->
                            keys.any { k -> queryTokens.any { tok -> tok in k || k in lower } }
                        }
                        if (relatedExplainer != null) {
                            append("🌿 **Quick Note:** ${relatedExplainer.second}\n\n")
                        }
                        if (relatedSub != null) {
                            append("🔄 **Swap if missing:** ${relatedSub.second}")
                        } else if (relatedExplainer == null) {
                            append("💡 *Tip:* Prep it cleanly before heat and taste right after adding it so you control the balance!")
                        }
                    },
                    quickFollowUps = listOf("Read ingredients", "How to balance flavor", "Check doneness")
                )
            }
        }

        // 18. INTELLIGENT PROBLEM-FIRST CLARIFICATION (NEVER blindly repeats Step N!)
        return CoachReply(
            message = buildString {
                append("👩‍🍳 **I'm here to help with $recipeTitle!**\n\n")
                append("I wasn't 100% sure what you needed from *\"$query\"*, so tell me in a few words or tap below:\n")
                append("• **Need ingredients or steps?** Ask *\"read ingredients\"*, *\"how to start\"*, or *\"what is [ingredient]?\"*\n")
                append("• **Flavor issue?** (*too salty, too spicy, too sweet, too sour, bland, bitter, too oily*)\n")
                append("• **Texture / heat issue?** (*watery, too thick/dry, burning, sticking, raw inside, tough meat*)\n")
                append("• **Missing an ingredient?** Say *\"no [ingredient]\"* for an exact ratio swap!")
            },
            quickFollowUps = listOf("Read ingredients", "Guide me from Step 1", "Fix a problem", "Too salty")
        )
    }

    private fun isFuzzyWordMatch(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.length < 5 || b.length < 5) return false
        if (a.first() != b.first()) return false
        val maxDist = if (minOf(a.length, b.length) >= 7) 2 else 1
        return kotlin.math.abs(a.length - b.length) <= maxDist && levenshteinDistance(a, b) <= maxDist
    }

    fun buildNextStepReply(
        recipe: Recipe?,
        currentStepIndex: Int,
        learnedMistakes: List<CookingMistakeRecord> = emptyList()
    ): CoachReply {
        val steps = recipe?.steps.orEmpty()
        val title = recipe?.title ?: "your dish"
        if (steps.isEmpty()) {
            return CoachReply(
                message = "✨ Prepare all ingredients for **$title**, cook over controlled heat, and taste-adjust seasoning before serving!"
            )
        }
        return if (currentStepIndex + 1 < steps.size) {
            val nextIdx = currentStepIndex + 1
            val stepText = cleanStep(steps[nextIdx])
            val watchout = CookingMistakeLearner.buildStepWatchout(learnedMistakes, recipe, nextIdx)
            CoachReply(
                message = buildString {
                    append("🔥 **Step ${nextIdx + 1} of ${steps.size}:**\n$stepText\n\n${buildTechniqueTipForStep(stepText)}")
                    if (watchout != null) append("\n\n$watchout")
                },
                jumpToStepIndex = nextIdx,
                quickFollowUps = listOf("What heat level?", "Check doneness", "Fix a problem")
            )
        } else {
            CoachReply(
                message = "🎉 **All steps completed!**\n\nYour **$title** is ready to plate! Do one final taste check (pinch of salt or squeeze of citrus makes flavors pop), garnish with fresh herbs, and serve hot! 🍽️",
                quickFollowUps = listOf("What to serve with?", "How to store leftovers?")
            )
        }
    }

    fun buildIngredientsReadbackReply(recipe: Recipe?, includeExplainer: Boolean = false): CoachReply {
        val title = recipe?.title ?: "this recipe"
        val items = recipe?.ingredients.orEmpty()
        val msg = buildString {
            append("📋 **Ingredients for $title (${items.size} items):**\n\n")
            if (items.isEmpty()) {
                append("No ingredient list is saved for this recipe yet. Tell me what you have in your kitchen and I can help!")
            } else {
                items.forEachIndexed { idx, item ->
                    append("${idx + 1}. $item\n")
                }
                if (includeExplainer) {
                    val ingBlob = items.joinToString(" ").lowercase(Locale.ROOT)
                    val notes = ingredientExplainer
                        .filter { (keys, _) -> keys.any { k -> containsWordOrPhrase(ingBlob, k) } }
                        .take(3)
                    if (notes.isNotEmpty()) {
                        append("\n🌿 **Quick Beginner Guide to Key Ingredients:**\n")
                        notes.forEach { (_, desc) -> append("• $desc\n") }
                    }
                }
                append("\n💡 *Don't have one of these? Just type **\"no [ingredient]\"** (or ask **\"what is [ingredient]?\"**) and I'll explain or swap it!*")
            }
        }
        return CoachReply(
            message = msg,
            quickFollowUps = listOf("Guide me from Step 1", "Read all steps", "Ingredient substitutes")
        )
    }

    fun buildAllStepsReadbackReply(recipe: Recipe?, currentStepIndex: Int): CoachReply {
        val title = recipe?.title ?: "this recipe"
        val steps = recipe?.steps.orEmpty()
        val msg = buildString {
            append("📖 **All Steps for $title (${steps.size} steps):**\n\n")
            if (steps.isEmpty()) {
                append("No step-by-step instructions are saved yet.")
            } else {
                steps.forEachIndexed { idx, step ->
                    val marker = if (idx == currentStepIndex) " 👉 *(Current)*" else ""
                    append("**Step ${idx + 1}$marker:** ${cleanStep(step)}\n\n")
                }
                append("💡 *Type **\"go to step [number]\"** to jump directly to any step.*")
            }
        }
        return CoachReply(
            message = msg,
            quickFollowUps = listOf("Next step", "Read ingredients", "Fix a problem")
        )
    }

    fun buildRecipeSubstitutesSummary(recipe: Recipe?): String {
        val title = recipe?.title ?: "this recipe"
        val ingText = recipe?.ingredients?.joinToString(" \n ")?.lowercase(Locale.ROOT).orEmpty()
        val found = mutableListOf<String>()
        for ((keys, tip) in substitutionGuide) {
            if (keys.any { k -> containsWordOrPhrase(ingText, k) }) {
                found.add("• $tip")
                if (found.size >= 6) break
            }
        }
        return buildString {
            append("🔄 **Smart Substitutes for $title:**\n\n")
            if (found.isNotEmpty()) {
                found.forEach { append("$it\n\n") }
            } else {
                append("• **Butter / Oil:** Swap 1:1 with olive oil, avocado oil, or neutral oil.\n")
                append("• **Fresh Herbs:** Use 1/3 the amount of dried herbs (add earlier while cooking).\n")
                append("• **Acid (Lemon/Lime):** Swap lemon ↔ lime 1:1, or use half the amount of vinegar.\n\n")
            }
            append("💡 *Missing a specific ingredient? Type **\"no [ingredient]\"** below (e.g., \"no fish sauce\", \"no coconut milk\", \"no eggs\")!*")
        }
    }

    fun diagnoseFoodPhoto(
        labels: List<Pair<String, Float>>,
        metrics: PhotoVisualMetrics?,
        recipe: Recipe?,
        currentStepIndex: Int
    ): CoachReply {
        val detected = labels.map { it.first.lowercase(Locale.ROOT) }
        val topLabels = labels.take(4).joinToString(", ") { it.first }.ifBlank { "Home-cooked dish" }
        val recipeTitle = recipe?.title ?: "your dish"
        val currentStepText = recipe?.steps?.getOrNull(currentStepIndex)?.lowercase(Locale.ROOT).orEmpty()

        val msg = buildString {
            append("🔍 **Live Cooking Diagnosis for $recipeTitle**\n*(Visual scan: $topLabels)*\n\n")

            val looksCharred = detected.any { "burnt" in it || "charcoal" in it || "ash" in it } ||
                (metrics != null && metrics.darkCharRatio > 0.42f && metrics.avgBrightness < 85f)
            val looksGoldenSeared = metrics != null && metrics.goldenBrownRatio > 0.22f
            val looksPale = metrics != null && metrics.paleRatio > 0.50f && metrics.goldenBrownRatio < 0.08f
            val looksFreshGreen = metrics != null && metrics.vibrantGreenRatio > 0.14f

            when {
                looksCharred -> {
                    append("⚠️ **Dark / Scorch Alert:** Parts of the surface look very dark or charred.\n")
                    append("• **Action right now:** Lower heat to **low** immediately, move pan off direct flame for 30 seconds, and add **1–2 tbsp warm stock/water or butter** (do not scrape blackened crust).")
                }
                detected.any { "meat" in it || "fish" in it || "salmon" in it || "pork" in it || "beef" in it || "chicken" in it || "steak" in it || "seafood" in it } -> {
                    when {
                        looksGoldenSeared ->
                            append("✅ **Great Golden Sear!** I see rich golden-brown caramelization on the protein. Check the thickest spot for doneness (chicken 74°C, pork/fish 63°C) and rest 2–3 minutes before slicing so juices stay locked in.")
                        looksPale ->
                            append("⏳ **Needs More Color / Heat:** The surface still looks pale. Pat off any excess moisture, bump heat to **medium-high**, and let it sear undisturbed for 1–2 minutes until a golden crust develops.")
                        else ->
                            append("✅ **Protein Cooking Steadily:** Color is building nicely for **Step ${currentStepIndex + 1}**. Avoid flipping too often so a flavorful crust forms.")
                    }
                }
                detected.any { "soup" in it || "sauce" in it || "curry" in it || "stew" in it || "broth" in it || "gravy" in it } -> {
                    append("🍲 **Sauce / Curry Check:** Liquid consistency looks active!\n")
                    append("• Maintain a gentle **medium-low simmer** so flavors concentrate without splitting.\n")
                    append("• Taste a spoonful right now — if thin, simmer uncovered 3 min; if sharp, add a pinch of sugar or splash of coconut milk/cream.")
                }
                detected.any { "pasta" in it || "spaghetti" in it || "noodle" in it || "ramen" in it } -> {
                    append("🍝 **Noodle / Pasta Check:** Looking glossy and well-coated! Test one strand for *al dente* bite, and add **1–2 tbsp hot cooking water** if the sauce feels tight.")
                }
                looksFreshGreen || detected.any { "vegetable" in it || "salad" in it || "broccoli" in it || "herb" in it } -> {
                    append("🥦 **Fresh & Vibrant Greens!** Color is bright and appetizing — keep heat brief (1–2 minutes max) so vegetables stay tender-crisp instead of turning olive-brown.")
                }
                looksGoldenSeared -> {
                    append("✨ **Lovely Golden Caramelization!** Your dish shows nice warm browning for **Step ${currentStepIndex + 1}**. Do a quick taste check for salt + acidity before moving on.")
                }
                else -> {
                    val cue = if ("sear" in currentStepText || "fry" in currentStepText) {
                        "listen for a crisp steady sizzle and watch for golden edges"
                    } else if ("simmer" in currentStepText || "boil" in currentStepText) {
                        "keep a gentle simmer and stir the bottom occasionally"
                    } else {
                        "keep heat steady and taste-check seasoning"
                    }
                    append("👍 **Live Check for Step ${currentStepIndex + 1}:** Looking on track! Right now, $cue. Tell me if it tastes salty, spicy, bland, or watery and I'll give you an instant fix!")
                }
            }
        }

        return CoachReply(
            message = msg,
            quickFollowUps = listOf("It's too watery", "Tastes bland", "Is it done?", "Next step")
        )
    }

    private fun buildTechniqueTipForStep(stepText: String): String {
        val lower = stepText.lowercase(Locale.ROOT)
        return when {
            "garlic" in lower || "shallot" in lower ->
                "💡 *Chef Tip:* Stir garlic/shallots on **medium heat** and pull/add liquid as soon as fragrant (~30–45s) so they stay sweet, not bitter."
            "sear" in lower || "panfry" in lower || "stir-fry" in lower || "fry" in lower ->
                "💡 *Chef Tip:* Listen for a steady sizzle and don't overcrowd the pan so food browns instead of steaming."
            "simmer" in lower || "coconut" in lower || "cream" in lower ->
                "💡 *Chef Tip:* Keep at a gentle **medium-low simmer** so creamy sauces stay silky and never split."
            "boil" in lower || "pasta" in lower || "noodle" in lower ->
                "💡 *Chef Tip:* Taste 1–2 minutes early for *al dente* texture, and save a cup of starchy cooking water."
            "grill" in lower || "roast" in lower || "bake" in lower ->
                "💡 *Chef Tip:* Let your oven/grill fully preheat and rest proteins 3–5 minutes after cooking."
            "grind" in lower || "mortar" in lower || "paste" in lower ->
                "💡 *Chef Tip:* Add a tiny pinch of coarse salt while pounding — it acts as natural grit to break herbs & garlic down faster!"
            else ->
                "💡 *Chef Tip:* Taste as you go and let me know immediately if anything tastes off or looks tricky!"
        }
    }

    private fun isSoupSauceOrCurry(recipe: Recipe?): Boolean {
        val text = "${recipe?.title.orEmpty()} ${recipe?.description.orEmpty()}".lowercase(Locale.ROOT)
        return listOf("soup", "curry", "stew", "broth", "sauce", "gravy", "tom yum", "tom kha", "laksa", "pho", "ramen", "porridge", "congee")
            .any { it in text }
    }

    private fun cleanStep(step: String): String =
        step.replace(Regex("^\\d+[.)]?\\s*"), "").trim()

    private fun matchesAny(text: String, phrases: List<String>): Boolean =
        phrases.any { phrase ->
            if (phrase.endsWith(" ")) {
                text.contains(phrase)
            } else {
                containsWordOrPhrase(text, phrase)
            }
        }

    private fun containsWordOrPhrase(text: String, phrase: String): Boolean {
        val escaped = Regex.escape(phrase)
        return Regex("""(?<![a-z0-9])$escaped(?![a-z0-9])""").containsMatchIn(text)
    }

    private val questionStopWords = setOf(
        "the", "and", "for", "with", "that", "this", "what", "when", "where", "why",
        "how", "can", "should", "could", "would", "will", "does", "did", "are", "was",
        "were", "have", "has", "had", "not", "but", "you", "your", "our", "its", "into",
        "from", "about", "there", "here", "make", "cook", "cooking", "recipe", "dish",
        "step", "problem", "issue", "help", "please", "need", "want", "tell", "give"
    )

    private fun extractMeaningfulTokens(lower: String): List<String> {
        return lower.replace(Regex("[^a-z\\s-]"), " ")
            .split(Regex("\\s+"))
            .map { it.trim('-') }
            .filter { it.length >= 3 && it !in questionStopWords }
            .distinct()
    }
}
