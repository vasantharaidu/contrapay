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

    fun buildUpiPaymentUri(
        payeeUpiId: String,
        payeeName: String,
        amountPaise: Long,
        transactionNote: String
    ): Result<Uri> {
        val trimmedUpi = payeeUpiId.trim()
        if (trimmedUpi.isBlank() || !isLikelyValidUpiId(trimmedUpi)) {
            return Result.failure(IllegalArgumentException("Valid UPI ID (e.g. name@okaxis) is required"))
        }
        if (amountPaise <= 0L) {
            return Result.failure(IllegalArgumentException("Settlement amount must be greater than ₹0.00"))
        }
        val rupeesDecimal = "${amountPaise / 100L}.${(amountPaise % 100L).toString().padStart(2, '0')}"
        val cleanName = sanitizeUpiNote(payeeName, fallback = "UPI Payee", maxLen = 50)
        val cleanNote = sanitizeUpiNote(transactionNote, fallback = "Payment", maxLen = 50)
        val uri = Uri.Builder()
            .scheme("upi")
            .authority("pay")
            .appendQueryParameter("pa", trimmedUpi)
            .appendQueryParameter("pn", cleanName)
            .appendQueryParameter("am", rupeesDecimal)
            .appendQueryParameter("cu", "INR")
            .appendQueryParameter("tn", cleanNote)
            .build()
        return Result.success(uri)
    }

    /**
     * Builds a payment URI from a scanned UPI QR while preserving original NPCI merchant parameters
     * (`mc`, `mode`, `orgid`, `tr`, `tid`, `mid`, `msid`, `mtid`, `url`, `sign`, etc.).
     * Rebuilding from scratch without these parameters is a primary reason Google Pay rejects
     * merchant QR intents from third-party apps.
     */
    fun buildUpiPaymentUriFromScannedQr(
        rawUpiUri: String?,
        payeeUpiId: String,
        payeeName: String,
        amountPaise: Long,
        transactionNote: String
    ): Result<Uri> {
        val raw = rawUpiUri?.trim()
        if (!raw.isNullOrBlank() && raw.lowercase().startsWith("upi://")) {
            val original = runCatching { Uri.parse(raw) }.getOrNull()
            if (original != null) {
                if (amountPaise <= 0L) {
                    return Result.failure(IllegalArgumentException("Payment amount must be greater than ₹0.00"))
                }
                val origAmountPaise = original.getQueryParameter("am")
                    ?.let { parseInrToPaise(it) }
                    ?.takeIf { it > 0L }
                val hasCurrency = !original.getQueryParameter("cu").isNullOrBlank()
                // Exact match with original QR amount & currency -> return verbatim so cryptographic `sign` stays valid!
                if (origAmountPaise == amountPaise && hasCurrency) {
                    return Result.success(original)
                }

                // Preserve every original NPCI parameter, only updating `am` (and adding `cu=INR` if missing).
                // Drop `sign` only if modifying `am`, because a bank-signed QR won't match a tampered amount.
                val rupeesDecimal = "${amountPaise / 100L}.${(amountPaise % 100L).toString().padStart(2, '0')}"
                val builder = Uri.Builder()
                    .scheme(original.scheme ?: "upi")
                    .authority(original.authority ?: "pay")
                val names = original.queryParameterNames
                var wroteAmount = false
                var wroteCurrency = false
                for (key in names) {
                    val lower = key.lowercase()
                    if (lower == "sign" && origAmountPaise != amountPaise) continue
                    val value = original.getQueryParameter(key) ?: continue
                    when (lower) {
                        "am" -> {
                            builder.appendQueryParameter(key, rupeesDecimal)
                            wroteAmount = true
                        }
                        "cu" -> {
                            builder.appendQueryParameter(key, value.ifBlank { "INR" })
                            wroteCurrency = true
                        }
                        "tn" -> builder.appendQueryParameter(key, sanitizeUpiNote(value, "Payment"))
                        else -> builder.appendQueryParameter(key, value)
                    }
                }
                if (!wroteAmount) builder.appendQueryParameter("am", rupeesDecimal)
                if (!wroteCurrency) builder.appendQueryParameter("cu", "INR")
                return Result.success(builder.build())
            }
        }
        return buildUpiPaymentUri(
            payeeUpiId = payeeUpiId,
            payeeName = payeeName,
            amountPaise = amountPaise,
            transactionNote = transactionNote
        )
    }

    enum class UpiPaymentOutcome {
        SUCCESS,
        PENDING,
        FAILURE,
        CANCELLED
    }

    fun parseUpiPaymentStatus(response: String?, statusExtra: String? = null): UpiPaymentOutcome {
        val statusFromResponse = response
            ?.split('&')
            ?.firstOrNull { it.startsWith("Status=", ignoreCase = true) }
            ?.substringAfter('=')
            ?.trim()
            ?.uppercase()
        val normalized = (statusFromResponse ?: statusExtra?.trim()?.uppercase()).orEmpty()
        return when {
            normalized == "SUCCESS" -> UpiPaymentOutcome.SUCCESS
            normalized == "SUBMITTED" || normalized == "PENDING" -> UpiPaymentOutcome.PENDING
            normalized == "FAILURE" || normalized == "FAILED" -> UpiPaymentOutcome.FAILURE
            else -> UpiPaymentOutcome.CANCELLED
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
