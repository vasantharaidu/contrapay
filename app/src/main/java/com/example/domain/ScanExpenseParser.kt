package com.example.domain

import android.net.Uri
import com.example.data.LedgerCategory
import com.example.data.WalletType

enum class ScanSource(val badgeLabel: String) {
    UPI_QR("UPI QR Scanned"),
    RECEIPT_OCR("Receipt Scanned"),
    GALLERY_QR("QR from Photo"),
    GALLERY_RECEIPT("Receipt / Screenshot OCR")
}

data class ScannedExpenseDraft(
    val title: String,
    val amountPaise: Long?,
    val category: LedgerCategory,
    val preferredWalletType: WalletType,
    val payeeUpiId: String? = null,
    val note: String? = null,
    val source: ScanSource,
    val rawPreview: String? = null,
    val receiptPath: String? = null,
    val entryDateMillis: Long? = null,
    val rawUpiUri: String? = null
)

/**
 * Pure Kotlin parser for Indian UPI QR codes, paper/thermal receipts, and UPI payment screenshots.
 * All currency amounts are parsed strictly into exact Long paise (100L == ₹1.00).
 */
object ScanExpenseParser {

    private val IGNORE_TITLE_PREFIXES = listOf(
        "TAX INVOICE",
        "INVOICE",
        "CASH MEMO",
        "BILL OF SUPPLY",
        "RETAIL INVOICE",
        "RECEIPT",
        "WELCOME",
        "GSTIN",
        "GST NO",
        "CIN",
        "FSSAI",
        "PHONE",
        "PH:",
        "TEL:",
        "MOB",
        "DATE",
        "TIME",
        "BILL NO",
        "ORDER",
        "TOKEN",
        "THANK YOU",
        "PAID TO",
        "PAYMENT SUCCESSFUL",
        "TRANSACTION SUCCESSFUL",
        "COMPLETED",
        "GOOGLE PAY",
        "PHONEPE",
        "PAYTM"
    )

    private val HIGH_PRIORITY_TOTAL_KEYWORDS = listOf(
        "GRAND TOTAL",
        "NET PAYABLE",
        "TOTAL PAYABLE",
        "AMOUNT PAYABLE",
        "NET AMOUNT",
        "BILL TOTAL",
        "NET TOTAL",
        "FINAL AMOUNT",
        "PAYABLE",
        "TO PAY"
    )

    private val MEDIUM_PRIORITY_TOTAL_KEYWORDS = listOf(
        "TOTAL AMOUNT",
        "TOTAL DUE",
        "BALANCE DUE",
        "AMOUNT PAID",
        "PAID",
        "TOTAL",
        "SUB TOTAL",
        "SUBTOTAL",
        "AMOUNT"
    )

    private val AMOUNT_TOKEN_REGEX = Regex(
        pattern = """(?:(?:₹|Rs\.?|INR)\s*)?(\d{1,3}(?:,\d{2,3})+(?:\.\d{1,2})?|\d{1,7}(?:\.\d{1,2})?)""",
        option = RegexOption.IGNORE_CASE
    )

    private val EXPLICIT_CURRENCY_REGEX = Regex(
        pattern = """(?:₹|Rs\.?|INR)\s*(\d{1,3}(?:,\d{2,3})*(?:\.\d{1,2})?|\d{1,7}(?:\.\d{1,2})?)""",
        option = RegexOption.IGNORE_CASE
    )

    private val DECIMAL_AMOUNT_REGEX = Regex(
        pattern = """\b(\d{1,3}(?:,\d{2,3})*\.\d{2}|\d{1,6}\.\d{2})\b"""
    )

    /**
     * Parses a UPI QR payload (`upi://pay?...`, `upi://collect?...`, or raw query with `pa=`).
     * Returns null if the QR payload is not a UPI payment QR.
     */
    fun parseUpiQr(
        rawPayload: String,
        source: ScanSource = ScanSource.UPI_QR
    ): ScannedExpenseDraft? {
        val trimmed = rawPayload.trim()
        if (trimmed.isBlank()) return null

        val lower = trimmed.lowercase()
        val uriString = when {
            lower.startsWith("upi://") -> trimmed.replace(Regex("[\\r\\n]+"), "")
            lower.contains("pa=") && lower.contains("@") -> "upi://pay?${trimmed.replace(Regex("[\\r\\n]+"), "").trimStart('?')}"
            else -> return null
        }

        val uri = try {
            Uri.parse(uriString)
        } catch (_: Exception) {
            return null
        }

        val pa = readQueryParam(uri, "pa")
            ?.replace("%40", "@", ignoreCase = true)
            ?.replace(Regex("\\s+"), "")
            ?.trimEnd('.', ',', ';', ':')
        if (pa.isNullOrBlank() || !pa.contains("@")) return null

        val pnRaw = readQueryParam(uri, "pn")
        val amRaw = readQueryParam(uri, "am")
        val tnRaw = readQueryParam(uri, "tn")
        val mcRaw = readQueryParam(uri, "mc")

        val displayTitle = pnRaw?.takeIf { it.isNotBlank() }
            ?: pa.substringBefore("@").replace('.', ' ').replace('_', ' ')
                .split(' ')
                .filter { it.isNotBlank() }
                .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
                .ifBlank { "UPI Payment" }

        val amountPaise = amRaw?.let { ContraPaiseEngine.parseInrToPaise(it) }?.takeIf { it > 0L }
        val category = inferCategory(
            text = "$displayTitle ${tnRaw.orEmpty()} $pa",
            mcc = mcRaw
        )

        val noteParts = buildList {
            if (!tnRaw.isNullOrBlank()) add(tnRaw)
            add("UPI: $pa")
        }

        return ScannedExpenseDraft(
            title = displayTitle.take(80),
            amountPaise = amountPaise,
            category = category,
            preferredWalletType = WalletType.UPI,
            payeeUpiId = pa,
            note = noteParts.joinToString(" • ").take(200),
            source = source,
            rawPreview = trimmed.take(180),
            rawUpiUri = uriString
        )
    }

    private fun readQueryParam(uri: Uri, key: String): String? {
        return runCatching {
            // Android's Uri.getQueryParameter already decodes percent-encoding; do not double-decode.
            val direct = uri.getQueryParameter(key)
            if (direct != null) {
                direct.trim()
            } else {
                // Handle uppercase/mixed-case keys such as PA= or PN= in non-standard QRs.
                val matchingKey = uri.queryParameterNames.firstOrNull { it.equals(key, ignoreCase = true) }
                matchingKey?.let { uri.getQueryParameter(it)?.trim() }
            }
        }.getOrNull()
    }

    /**
     * Parses raw text from ML Kit Text Recognition on paper receipts, store bills,
     * or UPI payment confirmation screenshots (GPay / PhonePe / Paytm).
     */
    fun parseReceiptOcrText(
        rawText: String,
        source: ScanSource = ScanSource.RECEIPT_OCR
    ): ScannedExpenseDraft {
        val lines = rawText
            .lines()
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.length >= 2 }

        val title = extractMerchantTitle(lines)
        val amountPaise = extractTotalAmountPaise(lines, rawText)
        val category = inferCategory(text = "$title $rawText", mcc = null)

        val upiIdMatch = Regex("""\b[a-zA-Z0-9._-]{2,}@[a-zA-Z]{2,}(?:\.[a-zA-Z]{2,})?\b""")
            .findAll(rawText)
            .map { it.value.trimEnd('.', ',', ';', ':') }
            .firstOrNull { ContraPaiseEngine.isLikelyValidUpiId(it) }
        val isUpiScreenshot = rawText.contains("UPI", ignoreCase = true) ||
            rawText.contains("Google Pay", ignoreCase = true) ||
            rawText.contains("PhonePe", ignoreCase = true) ||
            rawText.contains("Paytm", ignoreCase = true) ||
            upiIdMatch != null

        val note = buildString {
            append(if (isUpiScreenshot) "Scanned UPI receipt" else "Scanned receipt")
            if (!upiIdMatch.isNullOrBlank()) {
                append(" • UPI: $upiIdMatch")
            }
        }.take(200)

        val detectedDateTime = StatementExpenseParser.extractDateTimeFromText(rawText)
        val reasonableDateMillis = detectedDateTime?.millis?.takeIf { millis ->
            val min2015 = 1_420_070_400_000L
            val maxFuture = System.currentTimeMillis() + 86_400_000L
            millis in min2015..maxFuture
        }

        return ScannedExpenseDraft(
            title = title.take(80),
            amountPaise = amountPaise,
            category = category,
            preferredWalletType = if (isUpiScreenshot) WalletType.UPI else WalletType.BANK,
            payeeUpiId = upiIdMatch,
            note = note,
            source = source,
            rawPreview = lines.take(4).joinToString(" | ").take(180),
            entryDateMillis = reasonableDateMillis
        )
    }

    private fun extractMerchantTitle(lines: List<String>): String {
        // First check UPI screenshot pattern: "Paid to <Merchant>" or line immediately after "Paid to"
        for (i in lines.indices) {
            val line = lines[i]
            val paidToMatch = Regex("""(?i)paid\s+to\s+(.+)""").find(line)
            if (paidToMatch != null) {
                val candidate = paidToMatch.groupValues[1].trim()
                if (candidate.length >= 2 && candidate.any(Char::isLetter)) {
                    return candidate.take(60)
                }
            }
            if (line.equals("Paid to", ignoreCase = true) && i + 1 < lines.size) {
                val next = lines[i + 1]
                if (next.any(Char::isLetter)) return next.take(60)
            }
        }

        // Standard paper/thermal receipt: pick first clean merchant header line from top 6 lines
        for (line in lines.take(7)) {
            val upper = line.uppercase()
            if (IGNORE_TITLE_PREFIXES.any { upper.startsWith(it) }) continue
            if (line.count(Char::isLetter) < 3) continue
            // Skip address/PIN/phone-heavy lines
            if (Regex("""\b\d{6}\b""").containsMatchIn(line)) continue
            if (Regex("""\b\d{10}\b""").containsMatchIn(line)) continue
            return line.take(60)
        }

        return "Scanned Expense"
    }

    private fun extractTotalAmountPaise(lines: List<String>, fullText: String): Long? {
        // Pass 1: High-priority total keywords (Grand Total, Net Payable, Amount Payable, etc.)
        findAmountNearKeywords(lines, HIGH_PRIORITY_TOTAL_KEYWORDS)?.let { return it }

        // Pass 2: Medium-priority total keywords (Total, Amount Paid, Paid, Subtotal, etc.)
        findAmountNearKeywords(lines, MEDIUM_PRIORITY_TOTAL_KEYWORDS)?.let { return it }

        // Pass 3: Explicit currency symbol (₹ / Rs. / INR) anywhere in receipt — pick max plausible amount
        val explicitAmounts = EXPLICIT_CURRENCY_REGEX.findAll(fullText)
            .mapNotNull { parsePlausiblePaise(it.groupValues[1]) }
            .toList()
        if (explicitAmounts.isNotEmpty()) {
            return explicitAmounts.maxOrNull()
        }

        // Pass 4: Decimal amounts with 2 digits (e.g., 425.50) — pick largest plausible figure
        val decimalAmounts = DECIMAL_AMOUNT_REGEX.findAll(fullText)
            .mapNotNull { parsePlausiblePaise(it.groupValues[1]) }
            .toList()
        if (decimalAmounts.isNotEmpty()) {
            return decimalAmounts.maxOrNull()
        }

        return null
    }

    private fun findAmountNearKeywords(lines: List<String>, keywords: List<String>): Long? {
        // Scan from bottom up because final totals usually appear at the bottom of receipts
        for (i in lines.indices.reversed()) {
            val upper = lines[i].uppercase()
            if (keywords.any { upper.contains(it) }) {
                // Skip lines that are clearly quantity/item count headers like "Total Qty: 3" or "Total Items: 4"
                if (upper.contains("QTY") || upper.contains("ITEM") || upper.contains("SAVED") || upper.contains("DISCOUNT")) {
                    continue
                }
                // Check same line first (taking last number on the line, as receipts right-align totals)
                val sameLineAmounts = AMOUNT_TOKEN_REGEX.findAll(lines[i])
                    .mapNotNull { parsePlausiblePaise(it.groupValues[1]) }
                    .toList()
                if (sameLineAmounts.isNotEmpty()) {
                    return sameLineAmounts.last()
                }
                // Sometimes OCR puts the total label on one line and the ₹ value on the immediate next line
                if (i + 1 < lines.size) {
                    val nextLineAmounts = AMOUNT_TOKEN_REGEX.findAll(lines[i + 1])
                        .mapNotNull { parsePlausiblePaise(it.groupValues[1]) }
                        .toList()
                    if (nextLineAmounts.isNotEmpty()) {
                        return nextLineAmounts.last()
                    }
                }
            }
        }
        return null
    }

    private fun parsePlausiblePaise(rawNumber: String): Long? {
        val cleaned = rawNumber.replace(",", "").trim()
        // Reject years (2020-2035) without decimals or 10-digit phone numbers
        if (!cleaned.contains(".")) {
            val whole = cleaned.toLongOrNull() ?: return null
            if (whole in 2020L..2035L || cleaned.length >= 9) return null
        }
        val paise = ContraPaiseEngine.parseInrToPaise(cleaned) ?: return null
        // Plausible single retail transaction: ₹1.00 to ₹50,00,000.00
        return paise.takeIf { it in 100L..500_000_000L }
    }

    fun inferCategory(text: String, mcc: String?): LedgerCategory {
        when (mcc?.trim()) {
            "5411", "5422", "5441", "5451", "5462", "5499" -> return LedgerCategory.GROCERIES
            "5812", "5813", "5814" -> return LedgerCategory.DINING
            "5541", "5542", "5983" -> return LedgerCategory.FUEL
            "4900" -> return LedgerCategory.UTILITIES
            "4814", "4816", "4899" -> return LedgerCategory.BROADBAND_MOBILE
            "6012", "6051" -> return LedgerCategory.EMIS
        }

        val lower = text.lowercase()
        return when {
            listOf("amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "tatacliq", "snapdeal", "jiomart", "firstcry", "croma", "online purchase", "online order", "order id", "ecommerce", "e-commerce", "shopping")
                .any { lower.contains(it) } -> LedgerCategory.ONLINE_SHOPPING

            listOf("dmart", "supermarket", "kirana", "grocery", "groceries", "fresh", "vegetable", "fruits", "milk", "bigbasket", "blinkit", "zepto", "instamart", "mart", "provision", "stores")
                .any { lower.contains(it) } -> LedgerCategory.GROCERIES

            listOf("hotel", "restaurant", "cafe", "coffee", "tea", "bakery", "sweet", "biryani", "zomato", "swiggy", "pizza", "burger", "kitchen", "foods", "dine", "canteen", "mess", "bhavan", "saravana")
                .any { lower.contains(it) } -> LedgerCategory.DINING

            listOf("petrol", "diesel", "fuel", "hpcl", "bpcl", "iocl", "indian oil", "bharat petroleum", "shell", "nayara", "pump", "cng")
                .any { lower.contains(it) } -> LedgerCategory.FUEL

            listOf("airtel", "jio", "vodafone", "vi ", "bsnl", "act fibernet", "broadband", "fiber", "mobile recharge", "dth", "tata play", "wifi")
                .any { lower.contains(it) } -> LedgerCategory.BROADBAND_MOBILE

            listOf("electricity", "tangedco", "eb bill", "bescom", "water", "gas", "indane", "bharatgas", "hp gas", "power", "utility", "maintenance", "rent")
                .any { lower.contains(it) } -> LedgerCategory.UTILITIES

            listOf("emi", "loan", "bajaj", "hdfc loan", "icici loan", "installment", "finance")
                .any { lower.contains(it) } -> LedgerCategory.EMIS

            else -> LedgerCategory.OTHER
        }
    }
}
