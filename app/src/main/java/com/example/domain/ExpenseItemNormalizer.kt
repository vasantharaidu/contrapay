package com.example.domain

import com.example.data.EntryType
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import java.util.Locale

data class ExpenseItemGroup(
    val canonicalName: String,
    val totalPaise: Long,
    val entryCount: Int,
    val primaryCategory: LedgerCategory,
    val entries: List<LedgerEntry>
) {
    val averagePaise: Long
        get() = if (entryCount > 0) totalPaise / entryCount.toLong() else 0L
}

/**
 * Normalizes free-form user expense descriptions into clean canonical item/sub-category groups:
 *  - "chicken 1 kg", "chicken 4 kg", "broiler chicken 500g" -> "Chicken"
 *  - "veg", "veggies", "vegetables 2kg", "fresh veg" -> "Vegetables"
 *  - "tomato 1kg", "tomatoes 500g" -> "Tomato"
 *  - Any arbitrary user item with quantities/units stripped & cleanly title-cased.
 */
object ExpenseItemNormalizer {

    private val quantityUnitRegex = Regex(
        """\b\d+(?:\.\d+)?\s*(?:kg|kgs|kilo|kilos|g|gm|gms|gram|grams|mg|l|ltr|ltrs|liter|liters|litre|litres|ml|pcs|pc|piece|pieces|pkt|pkts|pack|packs|packet|packets|box|boxes|bottle|bottles|can|cans|dozen|dz|nos|no|qty|unit|units|bag|bags|bunch|bunches|tray|trays|rs|inr)\b""",
        RegexOption.IGNORE_CASE
    )
    private val currencyAmountRegex = Regex("""(?:₹|rs\.?|inr)\s*\d+(?:,\d+)*(?:\.\d+)?""", RegexOption.IGNORE_CASE)
    private val multiplierRegex = Regex("""(?:x|×)\s*\d+""", RegexOption.IGNORE_CASE)
    private val standaloneNumberRegex = Regex("""\b\d+(?:\.\d+)?\b""")
    private val separatorRegex = Regex("""[^a-zA-Z0-9&\s]+""")
    private val multiSpaceRegex = Regex("""\s+""")

    private val fillerTokens = setOf(
        "fresh", "buy", "bought", "purchase", "purchased", "order", "ordered",
        "paid", "payment", "for", "at", "from", "to", "of", "the", "a", "an",
        "daily", "weekly", "monthly", "today", "yesterday", "morning", "evening",
        "kg", "kgs", "gm", "gms", "g", "ltr", "ltrs", "ml", "pcs", "pc", "pack", "pkt", "nos", "qty",
        "shop", "store", "market", "home", "house"
    )

    // Ordered canonical synonym rules (token / phrase matching)
    private val canonicalRules: List<Pair<List<String>, String>> = listOf(
        listOf("chicken", "chiken", "chikken", "broiler", "kozhi", "nattu kozhi") to "Chicken",
        listOf("vegetable", "vegetables", "veggie", "veggies", "veg", "vegs", "sabzi", "kaikari", "greens", "keerai") to "Vegetables",
        listOf("fruit", "fruits", "pazham") to "Fruits",
        listOf("mutton", "goat meat", "lamb", "aadu") to "Mutton",
        listOf("fish", "prawn", "prawns", "seafood", "meen", "crab", "squid") to "Fish & Seafood",
        listOf("egg", "eggs", "muttai") to "Eggs",
        listOf("milk", "paal", "aavin", "arokya") to "Milk",
        listOf("curd", "yogurt", "yoghurt", "thayir", "buttermilk") to "Curd & Dairy",
        listOf("paneer") to "Paneer",
        listOf("butter", "ghee", "cheese") to "Dairy & Ghee",
        listOf("rice", "arisi", "basmati", "ponni", "sona masoori") to "Rice",
        listOf("cooking oil", "sunflower oil", "groundnut oil", "gingelly oil", "coconut oil", "oil") to "Cooking Oil",
        listOf("petrol", "diesel", "fuel", "cng") to "Fuel",
        listOf("newspaper", "news paper", "hindu paper", "dinamalar", "dinathanthi") to "Newspaper",
        listOf("coffee", "tea", "chai", "filter coffee") to "Tea & Coffee",
        listOf("electricity", "tneb", "eb bill", "eb", "bescom", "power bill") to "Electricity",
        listOf("water can", "drinking water", "metro water", "bisleri", "water") to "Water",
        listOf("lpg", "cylinder", "cooking gas", "indane", "hp gas", "bharat gas", "gas") to "Cooking Gas",
        listOf("broadband", "fibernet", "jiofiber", "wifi", "internet", "act fibernet") to "Broadband & Wi-Fi",
        listOf("mobile recharge", "recharge", "prepaid", "postpaid", "airtel", "jio", "vi") to "Mobile Recharge",
        listOf("medicine", "medicines", "pharmacy", "medical", "medplus", "apollo pharmacy", "tablet", "tablets") to "Medicine",
        listOf("house rent", "rent") to "Rent",
        listOf("groceries", "grocery", "provisions", "provision", "supermarket", "dmart", "reliance smart") to "Groceries",
        listOf("amazon") to "Amazon",
        listOf("flipkart") to "Flipkart",
        listOf("myntra") to "Myntra",
        listOf("meesho") to "Meesho",
        listOf("ajio") to "Ajio",
        listOf("nykaa") to "Nykaa",
        listOf("swiggy") to "Swiggy",
        listOf("zomato") to "Zomato",
        listOf("zepto") to "Zepto",
        listOf("blinkit") to "Blinkit",
        listOf("bigbasket", "bb now") to "BigBasket",
        listOf("instamart") to "Instamart",
        listOf("onion", "onions", "shallot", "shallots") to "Onion",
        listOf("tomato", "tomatoes") to "Tomato",
        listOf("potato", "potatoes") to "Potato",
        listOf("bread", "bun", "bakery") to "Bread & Bakery",
        listOf("snacks", "snack", "biscuit", "biscuits", "chips", "sweets", "sweet") to "Snacks & Sweets",
        listOf("auto", "uber", "ola", "rapido", "cab", "taxi", "bus", "metro", "train") to "Commute & Travel",
        listOf("salon", "haircut", "grooming", "parlour", "parlor") to "Personal Care",
        listOf("school", "tuition", "college", "books", "stationery") to "Education"
    )

    fun normalizeItemName(rawTitle: String, fallbackCategory: LedgerCategory = LedgerCategory.OTHER): String {
        val trimmed = rawTitle.trim()
        if (trimmed.isEmpty()) return fallbackCategory.displayName

        var cleaned = trimmed
            .replace(currencyAmountRegex, " ")
            .replace(quantityUnitRegex, " ")
            .replace(multiplierRegex, " ")
            .replace(standaloneNumberRegex, " ")
            .replace(separatorRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()

        val lowerCleaned = cleaned.lowercase(Locale.US)
        val tokens = lowerCleaned.split(" ").filter { it.isNotBlank() }

        // 1. Check canonical synonym rules (exact token match or multi-word phrase match)
        for ((keywords, canonical) in canonicalRules) {
            for (kw in keywords) {
                if (' ' in kw) {
                    if (lowerCleaned.contains(kw)) return canonical
                } else {
                    if (tokens.any { it == kw }) return canonical
                }
            }
        }

        // 2. Strip generic filler tokens if meaningful core words remain
        val coreTokens = tokens.filterNot { it in fillerTokens }
        val chosenTokens = if (coreTokens.isNotEmpty()) coreTokens else tokens
        if (chosenTokens.isEmpty()) return fallbackCategory.displayName

        // Keep up to 3 core words so long descriptions still group tightly
        val condensed = chosenTokens.take(3).mapIndexed { index, token ->
            val singular = if (index == chosenTokens.take(3).lastIndex) singularizeToken(token) else token
            singular.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
            }
        }
        return condensed.joinToString(" ").ifBlank { fallbackCategory.displayName }
    }

    private fun singularizeToken(token: String): String {
        if (token.length <= 4) return token
        return when {
            token.endsWith("ies") && token.length > 5 -> token.dropLast(3) + "y"
            token.endsWith("oes") && token.length > 5 -> token.dropLast(2)
            token.endsWith("s") && !token.endsWith("ss") && !token.endsWith("us") && !token.endsWith("is") -> token.dropLast(1)
            else -> token
        }
    }

    fun groupDebitEntriesByItem(entries: List<LedgerEntry>): List<ExpenseItemGroup> {
        val debits = entries.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }
        if (debits.isEmpty()) return emptyList()

        return debits
            .groupBy { normalizeItemName(it.title, it.categoryEnum) }
            .map { (canonical, list) ->
                val primaryCat = list
                    .groupingBy { it.categoryEnum }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key ?: LedgerCategory.OTHER
                ExpenseItemGroup(
                    canonicalName = canonical,
                    totalPaise = list.sumOf { it.amountPaise },
                    entryCount = list.size,
                    primaryCategory = primaryCat,
                    entries = list.sortedByDescending { it.entryDateMillis }
                )
            }
            .sortedByDescending { it.totalPaise }
    }
}
