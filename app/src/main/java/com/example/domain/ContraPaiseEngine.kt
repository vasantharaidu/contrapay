package com.example.domain

import android.net.Uri
import com.example.data.AccountWallet
import com.example.data.AppLanguage
import com.example.data.ContraContact
import com.example.data.ContraDirection
import com.example.data.CopyPersona
import com.example.data.EntryType
import com.example.data.LedgerEntry
import com.example.data.SettlementStatus
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

data class WalletBalanceSummary(
    val wallet: AccountWallet,
    val liveBalancePaise: Long
)

data class NetPositionSummary(
    val netWorthPaise: Long,
    val totalReceivablesPaise: Long,
    val totalPayablesPaise: Long,
    val totalMonthCreditsPaise: Long,
    val totalMonthDebitsPaise: Long,
    val totalContraNettedPaise: Long
)

data class ContactContraSummary(
    val contact: ContraContact,
    val theyOweYouPaise: Long,
    val youOweThemPaise: Long,
    val contraOffsetPaise: Long,
    val netBalancePaise: Long, // positive = they owe you; negative = you owe them
    val awaitingConfirmationPaise: Long,
    val pendingEntryIds: List<String>,
    val entries: List<LedgerEntry>
) {
    val canContraNetOff: Boolean get() = contraOffsetPaise > 0L
    val isFullySettled: Boolean
        get() = theyOweYouPaise == 0L && youOweThemPaise == 0L && awaitingConfirmationPaise == 0L
}

object ContraPaiseEngine {

    /**
     * Pure Long paise formatting in Indian numbering system (e.g., ₹12,450.00).
     * Never uses Float or Double.
     */
    fun formatInr(paise: Long, includeSign: Boolean = false): String {
        val absPaise = abs(paise)
        val rupees = absPaise / 100L
        val rem = absPaise % 100L
        val formattedRupees = NumberFormat.getIntegerInstance(Locale("en", "IN")).format(rupees)
        val sign = when {
            !includeSign && paise < 0L -> "-"
            !includeSign -> ""
            paise < 0L -> "-"
            paise > 0L -> "+"
            else -> ""
        }
        return "$sign₹$formattedRupees.${rem.toString().padStart(2, '0')}"
    }

    /**
     * Pure integer string parser from INR input (e.g. "1250.50") to Long paise (125050L).
     * Zero floating-point conversion.
     */
    fun parseInrToPaise(input: String, allowNegative: Boolean = false): Long? {
        val cleaned = input.trim().replace(",", "").replace("₹", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        val isNegative = cleaned.startsWith("-")
        if (isNegative && !allowNegative) return null
        val unsigned = if (isNegative) cleaned.drop(1) else cleaned
        if (unsigned.isEmpty()) return null

        val parts = unsigned.split(".")
        if (parts.size > 2) return null

        val rupeePart = parts[0].ifEmpty { "0" }
        if (!rupeePart.all { it.isDigit() }) return null
        val rupees = rupeePart.toLongOrNull() ?: return null
        if (rupees > 1_000_000_000L) return null

        val paise = if (parts.size == 2) {
            val dec = parts[1]
            if (!dec.all { it.isDigit() }) return null
            when (dec.length) {
                0 -> 0L
                1 -> (dec.toLongOrNull() ?: return null) * 10L
                else -> dec.take(2).toLongOrNull() ?: return null
            }
        } else {
            0L
        }

        val total = rupees * 100L + paise
        return if (isNegative) -total else total
    }

    /**
     * Computes live wallet balances from openingBalancePaise + cashbook entries.
     * Contra offsets net mutual IOUs without draining physical cash/bank wallets.
     */
    fun computeWalletBalances(
        wallets: List<AccountWallet>,
        entries: List<LedgerEntry>
    ): List<WalletBalanceSummary> {
        return wallets.map { wallet ->
            var balance = wallet.openingBalancePaise
            entries.forEach { entry ->
                if (entry.walletId == wallet.id) {
                    when (entry.entryTypeEnum) {
                        EntryType.CREDIT_VARAVU -> balance += entry.amountPaise
                        EntryType.DEBIT_SELAVU -> balance -= entry.amountPaise
                        EntryType.CONTRA_OFFSET -> Unit
                    }
                }
            }
            WalletBalanceSummary(wallet = wallet, liveBalancePaise = balance)
        }
    }

    /**
     * Computes contact-by-contact mutual debit/credit balances and automatic Contra Net-Off amounts.
     */
    fun computeContraSummaries(
        contacts: List<ContraContact>,
        entries: List<LedgerEntry>
    ): List<ContactContraSummary> {
        return contacts.map { contact ->
            val contactEntries = entries
                .filter { it.contactId == contact.id }
                .sortedByDescending { it.entryDateMillis }

            var theyOwe = 0L
            var youOwe = 0L
            var awaiting = 0L
            val pendingIds = mutableListOf<String>()

            contactEntries.forEach { entry ->
                val status = entry.settlementStatusEnum
                val direction = entry.contraDirectionEnum
                if (status == SettlementStatus.SETTLED || direction == ContraDirection.MUTUAL_OFFSET) {
                    return@forEach
                }
                if (status == SettlementStatus.PAYMENT_REQUESTED || status == SettlementStatus.AWAITING_CONFIRMATION) {
                    awaiting += entry.amountPaise
                }
                when (direction) {
                    ContraDirection.THEY_OWE_YOU -> {
                        theyOwe += entry.amountPaise
                        pendingIds.add(entry.id)
                    }
                    ContraDirection.YOU_OWE_THEM -> {
                        youOwe += entry.amountPaise
                        pendingIds.add(entry.id)
                    }
                    else -> Unit
                }
            }

            val offset = minOf(theyOwe, youOwe)
            val net = theyOwe - youOwe

            ContactContraSummary(
                contact = contact,
                theyOweYouPaise = theyOwe,
                youOweThemPaise = youOwe,
                contraOffsetPaise = offset,
                netBalancePaise = net,
                awaitingConfirmationPaise = awaiting,
                pendingEntryIds = pendingIds,
                entries = contactEntries
            )
        }.sortedByDescending { abs(it.netBalancePaise) + it.contraOffsetPaise }
    }

    fun computeNetPosition(
        walletSummaries: List<WalletBalanceSummary>,
        contraSummaries: List<ContactContraSummary>,
        entries: List<LedgerEntry>,
        currentMonthStartMillis: Long
    ): NetPositionSummary {
        val cashTotal = walletSummaries.sumOf { it.liveBalancePaise }
        val totalReceivables = contraSummaries
            .filter { it.netBalancePaise > 0L }
            .sumOf { it.netBalancePaise }
        val totalPayables = contraSummaries
            .filter { it.netBalancePaise < 0L }
            .sumOf { abs(it.netBalancePaise) }

        var monthCredits = 0L
        var monthDebits = 0L
        var totalNetted = 0L

        entries.forEach { entry ->
            if (entry.entryTypeEnum == EntryType.CONTRA_OFFSET) {
                totalNetted += entry.amountPaise
            }
            if (entry.entryDateMillis >= currentMonthStartMillis) {
                when (entry.entryTypeEnum) {
                    EntryType.CREDIT_VARAVU -> monthCredits += entry.amountPaise
                    EntryType.DEBIT_SELAVU -> monthDebits += entry.amountPaise
                    EntryType.CONTRA_OFFSET -> Unit
                }
            }
        }

        return NetPositionSummary(
            netWorthPaise = cashTotal + totalReceivables - totalPayables,
            totalReceivablesPaise = totalReceivables,
            totalPayablesPaise = totalPayables,
            totalMonthCreditsPaise = monthCredits,
            totalMonthDebitsPaise = monthDebits,
            totalContraNettedPaise = totalNetted
        )
    }

    /**
     * Normalizes Indian mobile numbers to E.164 digits without '+' (e.g., "919876543210") for wa.me.
     */
    fun normalizeIndianPhoneForWhatsApp(rawPhone: String?): String? {
        if (rawPhone.isNullOrBlank()) return null
        val digits = rawPhone.filter { it.isDigit() }
        return when {
            digits.length == 10 && digits.first() in listOf('6', '7', '8', '9') -> "91$digits"
            digits.length == 11 && digits.startsWith("0") && digits[1] in listOf('6', '7', '8', '9') -> "91${digits.drop(1)}"
            digits.length == 12 && digits.startsWith("91") && digits[2] in listOf('6', '7', '8', '9') -> digits
            digits.length in 11..15 -> digits
            else -> null
        }
    }

    fun buildWhatsAppUri(rawPhone: String?, message: String): Result<Uri> {
        val normalized = normalizeIndianPhoneForWhatsApp(rawPhone)
            ?: return Result.failure(IllegalArgumentException("Valid +91 Indian mobile number is required"))
        val uri = Uri.parse("https://wa.me/$normalized?text=${Uri.encode(message)}")
        return Result.success(uri)
    }

    private val EMAIL_DOMAIN_HANDLES = setOf(
        "gmail", "yahoo", "outlook", "hotmail", "icloud", "protonmail", "proton",
        "rediffmail", "live", "msn", "aol", "zoho", "ymail", "mail"
    )

    private val UPI_HANDLE_REGEX = Regex("^[a-zA-Z0-9._-]{2,256}@[a-zA-Z0-9.-]{2,64}$")

    fun isLikelyValidUpiId(raw: String?): Boolean {
        val trimmed = raw?.trim()?.lowercase() ?: return false
        if (!UPI_HANDLE_REGEX.matches(trimmed)) return false
        val handle = trimmed.substringAfter("@")
        // Reject email addresses accidentally captured from receipts (e.g. support@gmail.com -> support@gmail)
        if (handle in EMAIL_DOMAIN_HANDLES || handle.contains(".com") || handle.contains(".in") || handle.contains(".org")) {
            return false
        }
        return true
    }

    /**
     * Strips special characters (like '•', ':', '@', '&') that cause Google Pay India,
     * PhonePe, and Paytm to reject upi://pay intents.
     */
    fun sanitizeUpiNote(raw: String?, fallback: String = "Expense Payment", maxLen: Int = 50): String {
        val cleaned = raw
            .orEmpty()
            .replace(Regex("[^a-zA-Z0-9 ._-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(maxLen)
            .trim()
        return cleaned.ifBlank { fallback }
    }

    private fun encodeUpiQueryValue(value: String): String {
        return java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }

    /**
     * Ensures the `pa=` parameter in a raw `upi://pay?...` string uses a literal `@`
     * instead of `%40` (some UPI apps fail with "Receiver UPI ID or VPA unavailable" on `%40`),
     * while preserving every other parameter and signature byte verbatim.
     */
    private fun normalizeRawUpiPa(rawUri: String): String {
        val cleaned = rawUri.trim().replace(Regex("[\\r\\n]+"), "")
        return cleaned.replace(Regex("([?&][pP][aA]=[^&#]*?)%40"), "$1@")
    }

    fun buildOriginalQrUri(rawUpiUri: String?): Result<Uri> {
        val raw = rawUpiUri?.trim()?.takeIf { it.lowercase().startsWith("upi://") }
            ?: return Result.failure(IllegalArgumentException("No original UPI QR payload available"))
        val normalized = normalizeRawUpiPa(raw)
        return runCatching { Uri.parse(normalized) }
    }

    fun buildUpiPaymentUri(
        payeeUpiId: String,
        payeeName: String,
        amountPaise: Long,
        transactionNote: String,
        merchantCategoryCode: String? = null
    ): Result<Uri> {
        val trimmedUpi = payeeUpiId.trim()
            .replace("%40", "@", ignoreCase = true)
            .replace(Regex("\\s+"), "")
            .trimEnd('.', ',', ';', ':')
        if (trimmedUpi.isBlank() || !isLikelyValidUpiId(trimmedUpi)) {
            return Result.failure(IllegalArgumentException("Valid UPI ID (e.g. name@okaxis) is required"))
        }
        if (amountPaise <= 0L) {
            return Result.failure(IllegalArgumentException("Settlement amount must be greater than ₹0.00"))
        }
        val rupeesDecimal = "${amountPaise / 100L}.${(amountPaise % 100L).toString().padStart(2, '0')}"
        val cleanName = sanitizeUpiNote(payeeName, fallback = "UPI Payee", maxLen = 50)
        val cleanNote = sanitizeUpiNote(transactionNote, fallback = "Payment", maxLen = 50)
        val cleanMc = merchantCategoryCode?.trim()?.takeIf { it.isNotBlank() && it.all(Char::isDigit) && it != "0000" }
        // Build query string manually so '@' in `pa=` stays literal (Uri.Builder encodes '@' as '%40',
        // which causes Google Pay / PhonePe / Paytm / BHIM to return "Receiver UPI ID or VPA unavailable").
        val query = buildString {
            append("pa=").append(trimmedUpi)
            append("&pn=").append(encodeUpiQueryValue(cleanName))
            if (cleanMc != null) {
                append("&mc=").append(cleanMc)
            }
            append("&am=").append(rupeesDecimal)
            append("&cu=INR")
            append("&tn=").append(encodeUpiQueryValue(cleanNote))
        }
        return runCatching { Uri.parse("upi://pay?$query") }
    }

    /**
     * Returns true when a scanned QR or UPI ID looks like a business/merchant QR
     * (signed QR, merchant category code, orgid, or known merchant VPA handle).
     * Google Pay India & PhonePe frequently reject third-party app launches for these QRs.
     */
    fun isMerchantOrSignedQr(rawUpiUri: String?, payeeUpiId: String?): Boolean {
        val raw = rawUpiUri?.trim().orEmpty()
        if (raw.lowercase().startsWith("upi://")) {
            val uri = runCatching { Uri.parse(normalizeRawUpiPa(raw)) }.getOrNull()
            if (uri != null) {
                val names = runCatching { uri.queryParameterNames.map { it.lowercase() }.toSet() }.getOrDefault(emptySet())
                val mc = runCatching { uri.getQueryParameter("mc")?.trim() }.getOrNull()
                val mode = runCatching { uri.getQueryParameter("mode")?.trim() }.getOrNull()
                if ("sign" in names || "orgid" in names || "mid" in names || "msid" in names || "mtid" in names) {
                    return true
                }
                if (!mc.isNullOrBlank() && mc != "0000") return true
                if (!mode.isNullOrBlank() && mode in setOf("02", "04", "05", "15", "19")) return true
            }
        }
        val vpa = payeeUpiId?.trim()?.lowercase().orEmpty()
        if (vpa.isBlank()) return false
        return vpa.startsWith("paytmqr") ||
            vpa.startsWith("bharatpe") ||
            vpa.startsWith("gpay-") ||
            vpa.startsWith("yespay") ||
            vpa.startsWith("pinelabs") ||
            vpa.startsWith("phonepe") ||
            Regex("""^q\d+@""").containsMatchIn(vpa) ||
            vpa.endsWith("@fbpe") ||
            vpa.endsWith("@okbizaxis") ||
            vpa.endsWith("@okbizicici") ||
            vpa.endsWith("@okbizhdfcbank") ||
            vpa.endsWith("@okbizsbi")
    }

    /**
     * Builds a payment URI from a scanned UPI QR:
     * - Keeps literal `@` in `pa=` (never `%40`) and `%20` for spaces (never `+`).
     * - If the QR carries a bank `sign` AND the exact amount/currency match unchanged,
     *   returns the original URI verbatim so the cryptographic signature remains valid.
     * - Otherwise builds a clean NPCI-compliant URI (`pa`, `pn`, optional `mc`, `am`, `cu=INR`, `tn`)
     *   without stale `sign`, `mode`, `orgid`, or `tr` fields. Preserving `mc` on static merchant QRs
     *   prevents UPI apps from treating merchant-only VPAs (e.g. PaytmQR / BharatPe / Q...@ybl) as
     *   missing personal VPAs.
     */
    fun buildUpiPaymentUriFromScannedQr(
        rawUpiUri: String?,
        payeeUpiId: String,
        payeeName: String,
        amountPaise: Long,
        transactionNote: String
    ): Result<Uri> {
        if (amountPaise <= 0L) {
            return Result.failure(IllegalArgumentException("Payment amount must be greater than ₹0.00"))
        }
        var origMc: String? = null
        val raw = rawUpiUri?.trim()?.let { normalizeRawUpiPa(it) }
        if (!raw.isNullOrBlank() && raw.lowercase().startsWith("upi://")) {
            val original = runCatching { Uri.parse(raw) }.getOrNull()
            if (original != null) {
                val origScheme = original.scheme?.lowercase()
                val origAuthority = original.authority?.lowercase()
                val origSign = runCatching { original.getQueryParameter("sign")?.trim() }.getOrNull()
                origMc = runCatching { original.getQueryParameter("mc")?.trim() }.getOrNull()
                val origAmountPaise = runCatching { original.getQueryParameter("am") }
                    .getOrNull()
                    ?.let { parseInrToPaise(it) }
                    ?.takeIf { it > 0L }
                val hasCurrency = !runCatching { original.getQueryParameter("cu") }.getOrNull().isNullOrBlank()
                val hasValidSignedExactAmount = !origSign.isNullOrBlank() &&
                    origAmountPaise == amountPaise &&
                    hasCurrency &&
                    origScheme == "upi" &&
                    origAuthority == "pay"
                if (hasValidSignedExactAmount) {
                    return Result.success(original)
                }
            }
        }
        return buildUpiPaymentUri(
            payeeUpiId = payeeUpiId,
            payeeName = payeeName,
            amountPaise = amountPaise,
            transactionNote = transactionNote,
            merchantCategoryCode = origMc
        )
    }

    enum class UpiPaymentOutcome {
        SUCCESS,
        PENDING,
        FAILURE,
        CANCELLED
    }

    private fun extractQueryField(response: String?, vararg keys: String): String? {
        if (response.isNullOrBlank()) return null
        val pairs = response.split('&')
        for (target in keys) {
            val match = pairs.firstOrNull { it.startsWith("$target=", ignoreCase = true) }
                ?.substringAfter('=')
                ?.trim()
            if (!match.isNullOrBlank()) return match
        }
        return null
    }

    fun parseUpiPaymentStatus(response: String?, statusExtra: String? = null): UpiPaymentOutcome {
        val statusFromResponse = extractQueryField(response, "Status", "status", "txnStatus")
            ?.uppercase()
        val responseCode = extractQueryField(response, "responseCode", "ResponseCode")
            ?.uppercase()
        val normalized = (statusFromResponse ?: statusExtra?.trim()?.uppercase()).orEmpty()
        return when {
            normalized == "SUCCESS" || responseCode == "00" -> UpiPaymentOutcome.SUCCESS
            normalized == "SUBMITTED" || normalized == "PENDING" -> UpiPaymentOutcome.PENDING
            normalized == "FAILURE" || normalized == "FAILED" -> UpiPaymentOutcome.FAILURE
            !responseCode.isNullOrBlank() && responseCode != "00" -> UpiPaymentOutcome.FAILURE
            else -> UpiPaymentOutcome.CANCELLED
        }
    }

    /**
     * Converts UPI response strings and NPCI error codes into a clear plain-language reason.
     */
    fun describeUpiFailure(response: String?, statusExtra: String? = null): String {
        val code = extractQueryField(response, "responseCode", "ResponseCode")?.uppercase()
        val detail = when (code) {
            "U17", "ZX" -> "Receiver UPI ID or VPA was unavailable ($code)."
            "U30", "ZM", "Z9" -> "Bank or UPI PIN check declined the request ($code)."
            "U16" -> "Merchant risk or third-party app limit blocked this payment ($code)."
            "U28", "91" -> "Bank server timed out — please wait a minute or pay directly inside GPay ($code)."
            "U67", "UX" -> "UPI ID or QR parameters were rejected by the app ($code)."
            "51", "Z6" -> "Insufficient balance in the selected bank account ($code)."
            "ZD", "ZA" -> "Payment was declined or cancelled inside the UPI app ($code)."
            else -> null
        }
        if (detail != null) {
            return "$detail For merchant QRs, tap Open Original QR (enter amount in app) or copy the UPI ID to pay directly inside GPay / PhonePe."
        }
        val status = extractQueryField(response, "Status", "status", "txnStatus") ?: statusExtra?.trim()
        return if (!status.isNullOrBlank()) {
            "UPI app returned '$status'. If it says receiver VPA unavailable, tap Open Original QR (enter amount in app) or scan directly inside GPay."
        } else {
            "Payment did not complete or was blocked by your UPI app. Tap Open Original QR or Copy ID & Open App."
        }
    }

    /**
     * Generates a localized, persona-styled reminder message using 6 local AI Copy Personas.
     */
    fun buildReminderDraft(
        persona: CopyPersona,
        language: AppLanguage,
        contactName: String,
        theyOwePaise: Long,
        youOwePaise: Long,
        contraOffsetPaise: Long,
        netAmountPaise: Long,
        senderUpiId: String?
    ): String {
        val netText = formatInr(abs(netAmountPaise))
        val contraLine = if (contraOffsetPaise > 0L) {
            " (Receivable ${formatInr(theyOwePaise)} − Payable ${formatInr(youOwePaise)} = Contra Offset ${formatInr(contraOffsetPaise)})"
        } else {
            ""
        }
        val upiLine = if (!senderUpiId.isNullOrBlank() && netAmountPaise > 0L) {
            "\nUPI ID: $senderUpiId"
        } else {
            ""
        }

        if (language == AppLanguage.TA) {
            return "வணக்கம் $contactName! நமது ContraPay கணக்கின்படி நிகர தொகை $netText நிலுவையில் உள்ளது$contraLine. வசதியான நேரத்தில் சரிபார்க்கவும்.$upiLine நன்றி!"
        }
        if (language == AppLanguage.TANGLISH) {
            return "Hi $contactName! Namma ContraPay kanakku padi net balance $netText pending irukku$contraLine. Free-aa irukkum pothu check pannunga.$upiLine Thanks!"
        }

        return when (persona) {
            CopyPersona.FRIENDLY ->
                "Hi $contactName! Just a friendly ContraPay check-in — our net balance is $netText$contraLine. Whenever convenient, please have a look.$upiLine Thanks!"
            CopyPersona.POLITE_FORMAL ->
                "Dear $contactName, sharing a gentle summary from ContraPay. The net outstanding balance stands at $netText$contraLine. Kindly review at your convenience.$upiLine Warm regards."
            CopyPersona.CASUAL_TAMIL ->
                "Hey $contactName! ContraPay kanakku update: net balance $netText$contraLine. Convenient-aa irukkum pothu settle pannidalam.$upiLine Nandri!"
            CopyPersona.DIRECT_PRO ->
                "ContraPay Statement — $contactName: Net balance due is $netText$contraLine.$upiLine Please confirm once transferred."
            CopyPersona.WARM_FAMILY ->
                "Hi $contactName, sharing our household ledger balance of $netText$contraLine on ContraPay so we stay neatly synced.$upiLine Take care!"
            CopyPersona.MINIMAL ->
                "ContraPay balance with $contactName: $netText$contraLine.$upiLine"
        }
    }

    /**
     * Exact Long paise equal split: distributes remainder paise deterministically (1 paisa each to
     * earliest participants) so sum(shares) == totalPaise with zero rounding loss.
     */
    fun equalSplitPaise(totalPaise: Long, participantUids: List<String>): Map<String, Long> {
        val unique = participantUids.distinct()
        if (unique.isEmpty() || totalPaise <= 0L) return emptyMap()
        val count = unique.size.toLong()
        val base = totalPaise / count
        val remainder = (totalPaise % count).toInt()
        val result = LinkedHashMap<String, Long>(unique.size)
        unique.forEachIndexed { index, uid ->
            result[uid] = base + if (index < remainder) 1L else 0L
        }
        return result
    }

    /**
     * Computes every group member's net balance in Long paise and the minimal Contra Net-Off
     * transfer plan (who pays whom) across all expenses and confirmed settlements.
     */
    fun computeGroupContraSummary(
        group: com.example.data.SharedGroup,
        expenses: List<com.example.data.GroupExpense>
    ): GroupContraSummary {
        val netByUid = LinkedHashMap<String, Long>()
        group.memberUids.forEach { netByUid[it] = 0L }

        var totalExpensePaise = 0L
        expenses.forEach { exp ->
            if (exp.expenseKindEnum == com.example.data.GroupExpenseKind.EXPENSE) {
                totalExpensePaise += exp.amountPaise
            }
            // Ignore unconfirmed settlement drafts until confirmed SETTLED
            if (exp.expenseKindEnum == com.example.data.GroupExpenseKind.SETTLEMENT &&
                exp.settlementStatusEnum != SettlementStatus.SETTLED
            ) {
                return@forEach
            }
            netByUid[exp.paidByUid] = (netByUid[exp.paidByUid] ?: 0L) + exp.amountPaise
            exp.splitPaiseByUid.forEach { (uid, sharePaise) ->
                netByUid[uid] = (netByUid[uid] ?: 0L) - sharePaise
            }
        }

        // Greedy minimal Contra Net-Off matching creditors (>0) with debtors (<0)
        val creditors = netByUid.entries
            .filter { it.value > 0L }
            .map { it.key to it.value }
            .sortedByDescending { it.second }
            .toMutableList()
        val debtors = netByUid.entries
            .filter { it.value < 0L }
            .map { it.key to abs(it.value) }
            .sortedByDescending { it.second }
            .toMutableList()

        val transfers = mutableListOf<GroupSettlementTransfer>()
        var cIdx = 0
        var dIdx = 0
        while (cIdx < creditors.size && dIdx < debtors.size) {
            val (credUid, credAmt) = creditors[cIdx]
            val (debtUid, debtAmt) = debtors[dIdx]
            val settleAmt = minOf(credAmt, debtAmt)
            if (settleAmt > 0L) {
                transfers.add(
                    GroupSettlementTransfer(
                        fromUid = debtUid,
                        fromName = group.memberNames[debtUid] ?: "Member",
                        toUid = credUid,
                        toName = group.memberNames[credUid] ?: "Member",
                        toUpiId = group.memberUpis[credUid],
                        amountPaise = settleAmt
                    )
                )
            }
            val nextCred = credAmt - settleAmt
            val nextDebt = debtAmt - settleAmt
            if (nextCred == 0L) cIdx++ else creditors[cIdx] = credUid to nextCred
            if (nextDebt == 0L) dIdx++ else debtors[dIdx] = debtUid to nextDebt
        }

        return GroupContraSummary(
            group = group,
            totalExpensePaise = totalExpensePaise,
            netBalanceByUid = netByUid,
            simplifiedTransfers = transfers
        )
    }

    /**
     * Generates a clean 6-character uppercase alphanumeric invite code (avoids confusing O/0/I/1).
     */
    fun generateInviteCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val random = java.security.SecureRandom()
        return buildString(6) {
            repeat(6) {
                append(alphabet[random.nextInt(alphabet.length)])
            }
        }
    }

    /**
     * Generates a 28-character cryptographic vault access token stored only inside SharedGroup
     * so joining/rejoining members immediately gain access to all historical logs.
     */
    fun generateVaultAccessToken(): String {
        val alphabet = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ0123456789"
        val random = java.security.SecureRandom()
        return "vlt_" + buildString(24) {
            repeat(24) {
                append(alphabet[random.nextInt(alphabet.length)])
            }
        }
    }

    /**
     * Builds a WhatsApp share URI with or without a specific +91 phone number.
     */
    fun buildWhatsAppShareUri(rawPhone: String?, message: String): Uri {
        val normalized = normalizeIndianPhoneForWhatsApp(rawPhone)
        return if (normalized != null) {
            Uri.parse("https://wa.me/$normalized?text=${Uri.encode(message)}")
        } else {
            Uri.parse("https://wa.me/?text=${Uri.encode(message)}")
        }
    }

    fun buildGroupInviteMessage(
        groupName: String,
        inviteCode: String,
        inviterName: String,
        language: AppLanguage,
        downloadUrl: String? = null
    ): String {
        val base = when (language) {
            AppLanguage.TA ->
                "வணக்கம்! \"$groupName\" குழுவில் ContraPay மூலம் இணைய $inviterName உங்களை அழைக்கிறார்.\n\nஅழைப்பு குறியீடு (Invite Code): $inviteCode\n\nContraPay செயலி -> Contra & Groups -> Join Group என்பதில் இந்த குறியீட்டை உள்ளிடவும்."
            AppLanguage.TANGLISH ->
                "Hi! $inviterName ungalai \"$groupName\" group-la ContraPay-la join panna invite panranga.\n\nInvite Code: $inviteCode\n\nContraPay open panni -> Contra & Groups -> Join Group-la indha code enter pannunga!"
            AppLanguage.EN ->
                "Hi! $inviterName invited you to join the \"$groupName\" group on ContraPay to track shared expenses & instant Contra Net-Off settlements.\n\nInvite Code: $inviteCode\n\nOpen ContraPay -> Contra & Groups -> Join Group and enter code $inviteCode."
        }
        val cleanUrl = downloadUrl?.trim()?.takeIf { it.isNotBlank() } ?: return base
        return "$base\n\nDownload ContraPay App File: $cleanUrl"
    }

    fun buildAppInviteMessage(
        inviterName: String,
        optionalGroup: com.example.data.SharedGroup?,
        language: AppLanguage,
        downloadUrl: String? = null
    ): String {
        if (optionalGroup != null) {
            return buildGroupInviteMessage(
                groupName = optionalGroup.name,
                inviteCode = optionalGroup.inviteCode,
                inviterName = inviterName,
                language = language,
                downloadUrl = downloadUrl
            )
        }
        val base = when (language) {
            AppLanguage.TA ->
                "வணக்கம்! குடும்ப செலவுகள், குழு கணக்குகள் மற்றும் Contra Net-Off தீர்வுகளை எளிதாக நிர்வகிக்க $inviterName உங்களை ContraPay செயலியில் இணைய அழைக்கிறார்!"
            AppLanguage.TANGLISH ->
                "Hi! Shared expenses, Varavu/Selavu cashbook & Contra Net-Off track panna $inviterName ungalai ContraPay-ku invite panranga!"
            AppLanguage.EN ->
                "Hi! $inviterName invited you to ContraPay — track household expenses, shared groups, and instant Contra Net-Off settlements in exact INR paise!"
        }
        val cleanUrl = downloadUrl?.trim()?.takeIf { it.isNotBlank() } ?: return base
        return "$base\n\nDownload ContraPay App File: $cleanUrl"
    }
}

data class GroupSettlementTransfer(
    val fromUid: String,
    val fromName: String,
    val toUid: String,
    val toName: String,
    val toUpiId: String?,
    val amountPaise: Long
)

data class GroupContraSummary(
    val group: com.example.data.SharedGroup,
    val totalExpensePaise: Long,
    val netBalanceByUid: Map<String, Long>,
    val simplifiedTransfers: List<GroupSettlementTransfer>
)
