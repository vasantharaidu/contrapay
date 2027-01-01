package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AppLanguage(val displayName: String, val nativeLabel: String) {
    EN("English", "English"),
    TA("Tamil", "தமிழ்"),
    TANGLISH("Tanglish", "Tanglish");

    companion object {
        fun fromRaw(raw: String?): AppLanguage =
            entries.firstOrNull { it.name == raw } ?: EN
    }
}

enum class CopyPersona(val displayName: String, val subtitle: String) {
    FRIENDLY("Friendly Companion", "Warm, polite everyday reminders (Default)"),
    POLITE_FORMAL("Polite Formal", "Courteous statement tone for colleagues"),
    CASUAL_TAMIL("Casual Tanglish", "Friendly Chennai-style conversational nudges"),
    DIRECT_PRO("Direct Accountant", "Crisp, clear ledger-first phrasing"),
    WARM_FAMILY("Warm Family", "Gentle household & family check-ins"),
    MINIMAL("Minimal Ledger", "Short single-line amount summary");

    companion object {
        fun fromRaw(raw: String?): CopyPersona =
            entries.firstOrNull { it.name == raw } ?: FRIENDLY
    }
}

enum class WalletType(val displayName: String) {
    BANK("Bank"),
    CASH("Cash"),
    UPI("UPI Wallet"),
    CREDIT_CARD("Credit Card");

    companion object {
        fun fromRaw(raw: String?): WalletType =
            entries.firstOrNull { it.name == raw } ?: BANK
    }
}

enum class EntryType(val enLabel: String, val taLabel: String, val tanglishLabel: String) {
    CREDIT_VARAVU("Credit / Varavu", "வரவு", "Varavu"),
    DEBIT_SELAVU("Debit / Selavu", "செலவு", "Selavu"),
    CONTRA_OFFSET("Contra Offset", "எதிர் சமன்", "Contra Offset");

    fun labelFor(language: AppLanguage): String = when (language) {
        AppLanguage.EN -> enLabel
        AppLanguage.TA -> taLabel
        AppLanguage.TANGLISH -> tanglishLabel
    }

    companion object {
        fun fromRaw(raw: String?): EntryType =
            entries.firstOrNull { it.name == raw } ?: DEBIT_SELAVU
    }
}

enum class LedgerCategory(val displayName: String, val budgetEligible: Boolean = true) {
    GROCERIES("Groceries", true),
    UTILITIES("Utilities", true),
    BROADBAND_MOBILE("Broadband / Mobile", true),
    FUEL("Fuel", true),
    DINING("Dining", true),
    EMIS("EMIs", true),
    ONLINE_SHOPPING("Online Purchase", true),
    SALARY_INCOME("Income / Varavu", false),
    CONTRA_IOU("Contra / IOU", false),
    OTHER("Other", true);

    companion object {
        fun fromRaw(raw: String?): LedgerCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class ContraDirection(val displayName: String) {
    NONE("Cashbook Only"),
    THEY_OWE_YOU("They owe you (Varavu)"),
    YOU_OWE_THEM("You owe them (Selavu)"),
    MUTUAL_OFFSET("Mutual Contra Offset");

    companion object {
        fun fromRaw(raw: String?): ContraDirection =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class SettlementStatus(val enLabel: String, val taLabel: String, val tanglishLabel: String) {
    NONE("Recorded", "பதிவு", "Recorded"),
    PAYMENT_REQUESTED("Payment requested", "கோரப்பட்டது", "Payment Requested"),
    AWAITING_CONFIRMATION("Awaiting confirmation", "உறுதிப்பாடு நிலுவை", "Confirm Pending"),
    SETTLED("Settled", "தீர்க்கப்பட்டது", "Settled");

    fun labelFor(language: AppLanguage): String = when (language) {
        AppLanguage.EN -> enLabel
        AppLanguage.TA -> taLabel
        AppLanguage.TANGLISH -> tanglishLabel
    }

    companion object {
        fun fromRaw(raw: String?): SettlementStatus =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class BillFrequency(val displayName: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    QUARTERLY("Quarterly"),
    YEARLY("Yearly");

    companion object {
        fun fromRaw(raw: String?): BillFrequency =
            entries.firstOrNull { it.name == raw } ?: MONTHLY

        private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

        fun weekdayShortLabel(dayOneToSeven: Int): String =
            WEEKDAYS.getOrElse((dayOneToSeven - 1).coerceIn(0, 6)) { "Sun" }

        fun todayWeekdayOneToSeven(): Int {
            val cal = java.util.Calendar.getInstance()
            return when (cal.get(java.util.Calendar.DAY_OF_WEEK)) {
                java.util.Calendar.MONDAY -> 1
                java.util.Calendar.TUESDAY -> 2
                java.util.Calendar.WEDNESDAY -> 3
                java.util.Calendar.THURSDAY -> 4
                java.util.Calendar.FRIDAY -> 5
                java.util.Calendar.SATURDAY -> 6
                else -> 7
            }
        }

        data class WeeklyScheduleStatus(
            val targetWeekday: Int,
            val daysDelta: Int,
            val activeCycleKey: String,
            val isAllPaidThisWeek: Boolean,
            val paidThroughDay: Int?,
            val unpaidDays: List<Int>
        )

        fun normalizeWeeklyDays(days: Iterable<Int>, fallbackDay: Int = 1): List<Int> {
            val cleaned = days.filter { it in 1..7 }.distinct().sorted()
            return if (cleaned.isNotEmpty()) cleaned else listOf(fallbackDay.coerceIn(1, 7))
        }

        fun formatWeeklyDaysLabel(days: Iterable<Int>, fallbackDay: Int = 1): String {
            val normalized = normalizeWeeklyDays(days, fallbackDay)
            return when {
                normalized.size == 7 -> "Every day"
                normalized == listOf(1, 2, 3, 4, 5) -> "Weekdays"
                normalized == listOf(6, 7) -> "Weekends"
                else -> normalized.joinToString(", ") { weekdayShortLabel(it) }
            }
        }

        fun evaluateWeeklySchedule(
            weeklyDays: Iterable<Int>,
            todayWeekday: Int,
            currentWeekKey: String,
            lastPaidMonthKey: String? = null,
            fallbackDay: Int = 1
        ): WeeklyScheduleStatus {
            val normalized = normalizeWeeklyDays(weeklyDays, fallbackDay)
            val safeToday = todayWeekday.coerceIn(1, 7)
            if (normalized.size == 1) {
                val target = normalized.first()
                val isPaid = lastPaidMonthKey == currentWeekKey ||
                    lastPaidMonthKey == "$currentWeekKey-$target"
                return WeeklyScheduleStatus(
                    targetWeekday = target,
                    daysDelta = target - safeToday,
                    activeCycleKey = currentWeekKey,
                    isAllPaidThisWeek = isPaid,
                    paidThroughDay = if (isPaid) target else null,
                    unpaidDays = if (isPaid) emptyList() else normalized
                )
            }

            if (lastPaidMonthKey == currentWeekKey) {
                val lastDay = normalized.last()
                return WeeklyScheduleStatus(
                    targetWeekday = lastDay,
                    daysDelta = 0,
                    activeCycleKey = "$currentWeekKey-$lastDay",
                    isAllPaidThisWeek = true,
                    paidThroughDay = lastDay,
                    unpaidDays = emptyList()
                )
            }

            val paidThrough = if (lastPaidMonthKey != null && lastPaidMonthKey.startsWith("$currentWeekKey-")) {
                lastPaidMonthKey.substringAfterLast("-").toIntOrNull()?.takeIf { it in 1..7 }
            } else {
                null
            }
            val unpaid = if (paidThrough != null) {
                normalized.filter { it > paidThrough }
            } else {
                normalized
            }

            if (unpaid.isEmpty()) {
                val lastDay = normalized.last()
                return WeeklyScheduleStatus(
                    targetWeekday = lastDay,
                    daysDelta = 0,
                    activeCycleKey = "$currentWeekKey-$lastDay",
                    isAllPaidThisWeek = true,
                    paidThroughDay = paidThrough ?: lastDay,
                    unpaidDays = emptyList()
                )
            }

            val target = when {
                safeToday in unpaid -> safeToday
                unpaid.any { it < safeToday } -> unpaid.last { it < safeToday }
                else -> unpaid.first()
            }
            return WeeklyScheduleStatus(
                targetWeekday = target,
                daysDelta = target - safeToday,
                activeCycleKey = "$currentWeekKey-$target",
                isAllPaidThisWeek = false,
                paidThroughDay = paidThrough,
                unpaidDays = unpaid
            )
        }

        fun currentWeekKey(): String {
            val cal = java.util.Calendar.getInstance().apply {
                firstDayOfWeek = java.util.Calendar.MONDAY
                minimalDaysInFirstWeek = 4
            }
            val year = cal.get(java.util.Calendar.YEAR)
            val week = cal.get(java.util.Calendar.WEEK_OF_YEAR)
            return "%04d-W%02d".format(java.util.Locale.US, year, week)
        }

        fun weekKeyForMillis(millis: Long): String {
            val cal = java.util.Calendar.getInstance().apply {
                firstDayOfWeek = java.util.Calendar.MONDAY
                minimalDaysInFirstWeek = 4
                timeInMillis = millis
            }
            val year = cal.get(java.util.Calendar.YEAR)
            val week = cal.get(java.util.Calendar.WEEK_OF_YEAR)
            return "%04d-W%02d".format(java.util.Locale.US, year, week)
        }
    }
}

enum class BudgetPeriod(val displayName: String) {
    MONTHLY("Monthly"),
    WEEKLY("Weekly"),
    OCCASION("Occasion / Event");

    companion object {
        fun fromRaw(raw: String?): BudgetPeriod =
            entries.firstOrNull { it.name == raw } ?: MONTHLY
    }
}

enum class OccasionType(val displayName: String, val defaultTitle: String) {
    NONE("General", ""),
    MARRIAGE("Marriage / Wedding", "Wedding Budget"),
    TRIP("Trip / Vacation", "Family Trip"),
    FESTIVAL("Festival", "Festival Celebrations"),
    HOME_EVENT("House / Function", "Home Function"),
    CUSTOM("Custom Occasion", "Special Occasion");

    companion object {
        fun fromRaw(raw: String?): OccasionType =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class AccountStatus(val displayName: String) {
    ACTIVE("Active"),
    DEACTIVATED("Deactivated");

    companion object {
        fun fromRaw(raw: String?): AccountStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

enum class ArchiveReason(val displayName: String) {
    CLEAR_DATA("Before Clear Data"),
    ACCOUNT_DELETED("Account Deleted"),
    MANUAL_BACKUP("Manual Backup");

    companion object {
        fun fromRaw(raw: String?): ArchiveReason =
            entries.firstOrNull { it.name == raw } ?: CLEAR_DATA
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val phone: String? = null,
    val upiId: String? = null,
    val language: String = AppLanguage.EN.name,
    val persona: String = CopyPersona.FRIENDLY.name,
    val accountStatus: String = AccountStatus.ACTIVE.name,
    val deactivatedAtMillis: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val languageEnum: AppLanguage get() = AppLanguage.fromRaw(language)
    val personaEnum: CopyPersona get() = CopyPersona.fromRaw(persona)
    val accountStatusEnum: AccountStatus get() = AccountStatus.fromRaw(accountStatus)
}

@Keep
@IgnoreExtraProperties
data class AccountWallet(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val walletType: String = WalletType.BANK.name,
    val openingBalancePaise: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val walletTypeEnum: WalletType get() = WalletType.fromRaw(walletType)
}

@Keep
@IgnoreExtraProperties
data class ContraContact(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val phone: String? = null,
    val upiId: String? = null,
    val note: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

object StatementEntryMeta {
    private val IMPORT_TAG_REGEX = Regex("""^\[(Imported from [^\]]+)\]\s*""")
    private val CATEGORY_TAG_REGEX = Regex("""\[Category:\s*([^\]]+)\]\s*""")
    private val ANY_IMPORT_TAG_REGEX = Regex("""\[(Imported from [^\]]+)\]\s*""")

    fun sourceTagFor(sourceName: String): String {
        val clean = sourceName.trim().removePrefix("Imported from ").ifEmpty { "Statement" }
        return "Imported from $clean"
    }

    fun formatTaggedNote(
        importSourceLabel: String?,
        customCategoryName: String?,
        bodyNote: String?,
        maxLen: Int = 240
    ): String? {
        val cleanBody = stripMetaTags(bodyNote)
        val prefix = buildString {
            if (!importSourceLabel.isNullOrBlank()) {
                val tag = sourceTagFor(importSourceLabel)
                append("[$tag] ")
            }
            if (!customCategoryName.isNullOrBlank()) {
                val safeCat = customCategoryName.trim().replace("[", "").replace("]", "").take(32)
                if (safeCat.isNotEmpty()) append("[Category: $safeCat] ")
            }
        }
        val availableBody = (maxLen - prefix.length).coerceAtLeast(0)
        val trimmedBody = if (cleanBody.length > availableBody) cleanBody.take(availableBody).trimEnd() else cleanBody
        return (prefix + trimmedBody).trim().takeIf { it.isNotEmpty() }
    }

    fun extractImportSource(note: String?): String? {
        if (note.isNullOrBlank()) return null
        return IMPORT_TAG_REGEX.find(note.trim())?.groupValues?.get(1)?.trim()
            ?: ANY_IMPORT_TAG_REGEX.find(note)?.groupValues?.get(1)?.trim()
    }

    fun extractCustomCategory(note: String?): String? {
        if (note.isNullOrBlank()) return null
        return CATEGORY_TAG_REGEX.find(note)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun stripMetaTags(note: String?): String {
        if (note.isNullOrBlank()) return ""
        return note
            .replace(ANY_IMPORT_TAG_REGEX, "")
            .replace(CATEGORY_TAG_REGEX, "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
    }
}

@Keep
@IgnoreExtraProperties
data class LedgerEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val entryType: String = EntryType.DEBIT_SELAVU.name,
    val amountPaise: Long = 0L,
    val category: String = LedgerCategory.OTHER.name,
    val walletId: String = "",
    val walletName: String = "",
    val contactId: String? = null,
    val contactName: String? = null,
    val contraDirection: String = ContraDirection.NONE.name,
    val settlementStatus: String = SettlementStatus.NONE.name,
    val note: String? = null,
    val budgetId: String? = null,
    val budgetTitle: String? = null,
    val spentByName: String? = null,
    val receiptPath: String? = null,
    val entryDateMillis: Long = System.currentTimeMillis(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val entryTypeEnum: EntryType get() = EntryType.fromRaw(entryType)
    val categoryEnum: LedgerCategory get() = LedgerCategory.fromRaw(category)
    val contraDirectionEnum: ContraDirection get() = ContraDirection.fromRaw(contraDirection)
    val settlementStatusEnum: SettlementStatus get() = SettlementStatus.fromRaw(settlementStatus)

    val importSourceLabel: String? get() = StatementEntryMeta.extractImportSource(note)
    val isImported: Boolean get() = importSourceLabel != null
    val customCategoryName: String? get() = StatementEntryMeta.extractCustomCategory(note)
    val effectiveCategoryLabel: String get() = customCategoryName ?: categoryEnum.displayName
    val cleanUserNote: String get() = StatementEntryMeta.stripMetaTags(note)
    val entryMonthKey: String
        get() = java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.US).format(java.util.Date(entryDateMillis))
}

@Keep
@IgnoreExtraProperties
data class MonthlyBudget(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = LedgerCategory.GROCERIES.name,
    val limitPaise: Long = 0L,
    val alertThresholdPct: Int = 80,
    val monthKey: String = "",
    val title: String? = null,
    val budgetPeriod: String = BudgetPeriod.MONTHLY.name,
    val occasionType: String = OccasionType.NONE.name,
    val weekKey: String? = null,
    val dueDayOfMonth: Int? = null,
    val weeklyDays: List<Int> = emptyList(),
    val reminderEnabled: Boolean = false,
    val reminderDaysBefore: Int = 2,
    val mandatory: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val categoryEnum: LedgerCategory get() = LedgerCategory.fromRaw(category)
    val budgetPeriodEnum: BudgetPeriod get() = BudgetPeriod.fromRaw(budgetPeriod)
    val occasionTypeEnum: OccasionType get() = OccasionType.fromRaw(occasionType)
    val effectiveWeeklyDays: List<Int>
        get() = if (budgetPeriodEnum == BudgetPeriod.WEEKLY) {
            BillFrequency.normalizeWeeklyDays(weeklyDays, dueDayOfMonth ?: 1)
        } else {
            emptyList()
        }
    val displayTitle: String
        get() = title?.trim()?.takeIf { it.isNotEmpty() } ?: categoryEnum.displayName
}

@Keep
@IgnoreExtraProperties
data class RecurringBill(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val category: String = LedgerCategory.UTILITIES.name,
    val amountPaise: Long = 0L,
    val dueDayOfMonth: Int = 1,
    val weeklyDays: List<Int> = emptyList(),
    val walletId: String = "",
    val walletName: String = "",
    val payeeUpiId: String? = null,
    val frequency: String = BillFrequency.MONTHLY.name,
    val monthKey: String? = null,
    val lastPaidMonthKey: String? = null,
    val lastActualPaidPaise: Long? = null,
    val active: Boolean = true,
    val reminderEnabled: Boolean = false,
    val reminderDaysBefore: Int = 2,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val categoryEnum: LedgerCategory get() = LedgerCategory.fromRaw(category)
    val frequencyEnum: BillFrequency get() = BillFrequency.fromRaw(frequency)
    val effectiveWeeklyDays: List<Int>
        get() = if (frequencyEnum == BillFrequency.WEEKLY) {
            BillFrequency.normalizeWeeklyDays(weeklyDays, dueDayOfMonth)
        } else {
            emptyList()
        }

    fun effectiveMonthKey(fallbackMonthKey: String): String {
        val candidate = monthKey?.trim()
        return if (candidate != null && MONTH_KEY_REGEX.matches(candidate)) candidate else fallbackMonthKey
    }

    fun belongsToMonth(targetMonthKey: String, currentMonthKey: String): Boolean =
        effectiveMonthKey(currentMonthKey) == targetMonthKey

    companion object {
        private val MONTH_KEY_REGEX = Regex("^\\d{4}-\\d{2}$")
    }
}

enum class GroupType(val displayName: String) {
    HOUSEHOLD("Household"),
    TRIP("Trip"),
    ROOMMATES("Roommates"),
    FRIENDS("Friends"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String?): GroupType =
            entries.firstOrNull { it.name == raw } ?: HOUSEHOLD
    }
}

enum class GroupExpenseKind(val displayName: String) {
    EXPENSE("Shared Expense"),
    SETTLEMENT("Settlement");

    companion object {
        fun fromRaw(raw: String?): GroupExpenseKind =
            entries.firstOrNull { it.name == raw } ?: EXPENSE
    }
}

@Keep
@IgnoreExtraProperties
data class SharedGroup(
    @DocumentId val id: String = "",
    val name: String = "",
    val groupType: String = GroupType.HOUSEHOLD.name,
    val description: String? = null,
    val inviteCode: String = "",
    val accessToken: String = "",
    val createdBy: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val memberUpis: Map<String, String> = emptyMap(),
    val archived: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val groupTypeEnum: GroupType get() = GroupType.fromRaw(groupType)
}

@Keep
@IgnoreExtraProperties
data class GroupInvite(
    @DocumentId val id: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val groupType: String = GroupType.HOUSEHOLD.name,
    val createdBy: String = "",
    val creatorName: String = "",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val groupTypeEnum: GroupType get() = GroupType.fromRaw(groupType)
}

@Keep
@IgnoreExtraProperties
data class GroupExpense(
    @DocumentId val id: String = "",
    val groupId: String = "",
    val accessToken: String = "",
    val title: String = "",
    val expenseKind: String = GroupExpenseKind.EXPENSE.name,
    val amountPaise: Long = 0L,
    val category: String = LedgerCategory.OTHER.name,
    val paidByUid: String = "",
    val paidByName: String = "",
    val participantUids: List<String> = emptyList(),
    val splitPaiseByUid: Map<String, Long> = emptyMap(),
    val settlementStatus: String = SettlementStatus.NONE.name,
    val note: String? = null,
    val createdBy: String = "",
    val expenseDateMillis: Long = System.currentTimeMillis(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val expenseKindEnum: GroupExpenseKind get() = GroupExpenseKind.fromRaw(expenseKind)
    val categoryEnum: LedgerCategory get() = LedgerCategory.fromRaw(category)
    val settlementStatusEnum: SettlementStatus get() = SettlementStatus.fromRaw(settlementStatus)
}

enum class FeedbackCategory(val displayName: String) {
    FEATURE("Feature Request"),
    BUG("Bug Report"),
    UI_UX("Design / UI"),
    PERFORMANCE("Performance"),
    GENERAL("General");

    companion object {
        fun fromRaw(raw: String?): FeedbackCategory =
            entries.firstOrNull { it.name == raw } ?: GENERAL
    }
}

@Keep
@IgnoreExtraProperties
data class UserFeedback(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = FeedbackCategory.GENERAL.name,
    val rating: Int = 5,
    val subject: String = "",
    val message: String = "",
    val appVersion: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val categoryEnum: FeedbackCategory get() = FeedbackCategory.fromRaw(category)
}

@Keep
@IgnoreExtraProperties
data class AdminConfig(
    @DocumentId val id: String = "primary",
    val adminUid: String = "",
    val adminEmail: String = "",
    val passcodeSalt: String = "",
    val passcodeHash: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DataArchiveSnapshot(
    @DocumentId val id: String = "",
    val userId: String = "",
    val memberUid: String = "",
    val reason: String = ArchiveReason.CLEAR_DATA.name,
    val label: String = "",
    val entriesCount: Int = 0,
    val budgetsCount: Int = 0,
    val billsCount: Int = 0,
    val contactsCount: Int = 0,
    val walletsCount: Int = 0,
    val totalBalancePaise: Long = 0L,
    val payloadJson: String = "",
    val restoredAtMillis: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val reasonEnum: ArchiveReason get() = ArchiveReason.fromRaw(reason)
}

internal fun Map<String, Any?>.toFirestorePayload(): Map<String, Any> {
    val result = LinkedHashMap<String, Any>()
    for ((k, v) in this) {
        if (v != null) {
            result[k] = v
        }
    }
    return result
}

internal fun serverTimestampValue(): Any = FieldValue.serverTimestamp()
