package com.example.data

import org.json.JSONArray
import org.json.JSONObject

data class RestorableArchiveData(
    val wallets: List<AccountWallet> = emptyList(),
    val contacts: List<ContraContact> = emptyList(),
    val entries: List<LedgerEntry> = emptyList(),
    val budgets: List<MonthlyBudget> = emptyList(),
    val bills: List<RecurringBill> = emptyList(),
    val truncatedEntries: Int = 0
)

/**
 * Compact, zero-dependency JSON serializer for cloud Archive Snapshots stored under
 * /users/{userId}/archives/{archiveId}. Preserves exact Long paise amounts and safely
 * bounds payload size below Firestore's 1 MB document limit.
 */
object DataArchiveSerializer {

    private const val MAX_PAYLOAD_BYTES = 680_000

    fun serialize(
        wallets: List<AccountWallet>,
        contacts: List<ContraContact>,
        entries: List<LedgerEntry>,
        budgets: List<MonthlyBudget>,
        bills: List<RecurringBill>
    ): String {
        val sortedEntries = entries.sortedByDescending { it.entryDateMillis }
        var entryLimit = sortedEntries.size
        var jsonString = buildJson(wallets, contacts, sortedEntries, budgets, bills, 0)

        // If an unusually huge ledger exceeds the safe document limit, keep the newest entries
        while (jsonString.toByteArray(Charsets.UTF_8).size > MAX_PAYLOAD_BYTES && entryLimit > 50) {
            entryLimit = (entryLimit * 0.75).toInt().coerceAtLeast(50)
            val truncated = (sortedEntries.size - entryLimit).coerceAtLeast(0)
            jsonString = buildJson(
                wallets = wallets,
                contacts = contacts,
                entries = sortedEntries.take(entryLimit),
                budgets = budgets,
                bills = bills,
                truncatedEntries = truncated
            )
        }
        return jsonString
    }

    private fun buildJson(
        wallets: List<AccountWallet>,
        contacts: List<ContraContact>,
        entries: List<LedgerEntry>,
        budgets: List<MonthlyBudget>,
        bills: List<RecurringBill>,
        truncatedEntries: Int
    ): String {
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("truncatedEntries", truncatedEntries)

        val walletsArr = JSONArray()
        wallets.forEach { w ->
            walletsArr.put(
                JSONObject().apply {
                    put("id", w.id)
                    put("name", w.name)
                    put("walletType", w.walletType)
                    put("openingBalancePaise", w.openingBalancePaise)
                }
            )
        }
        root.put("wallets", walletsArr)

        val contactsArr = JSONArray()
        contacts.forEach { c ->
            contactsArr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    c.phone?.let { put("phone", it) }
                    c.upiId?.let { put("upiId", it) }
                    c.note?.let { put("note", it) }
                }
            )
        }
        root.put("contacts", contactsArr)

        val entriesArr = JSONArray()
        entries.forEach { e ->
            entriesArr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("title", e.title)
                    put("entryType", e.entryType)
                    put("amountPaise", e.amountPaise)
                    put("category", e.category)
                    put("walletId", e.walletId)
                    put("walletName", e.walletName)
                    e.contactId?.let { put("contactId", it) }
                    e.contactName?.let { put("contactName", it) }
                    put("contraDirection", e.contraDirection)
                    put("settlementStatus", e.settlementStatus)
                    e.note?.let { put("note", it) }
                    e.budgetId?.let { put("budgetId", it) }
                    e.budgetTitle?.let { put("budgetTitle", it) }
                    e.spentByName?.let { put("spentByName", it) }
                    e.receiptPath?.let { put("receiptPath", it) }
                    put("entryDateMillis", e.entryDateMillis)
                }
            )
        }
        root.put("entries", entriesArr)

        val budgetsArr = JSONArray()
        budgets.forEach { b ->
            budgetsArr.put(
                JSONObject().apply {
                    put("id", b.id)
                    put("category", b.category)
                    put("limitPaise", b.limitPaise)
                    put("alertThresholdPct", b.alertThresholdPct)
                    put("monthKey", b.monthKey)
                    b.title?.let { put("title", it) }
                    put("budgetPeriod", b.budgetPeriod)
                    put("occasionType", b.occasionType)
                    b.weekKey?.let { put("weekKey", it) }
                    b.dueDayOfMonth?.let { put("dueDayOfMonth", it) }
                    if (b.weeklyDays.isNotEmpty()) {
                        put("weeklyDays", JSONArray(b.weeklyDays.filter { it in 1..7 }.distinct().sorted()))
                    }
                    put("reminderEnabled", b.reminderEnabled)
                    put("reminderDaysBefore", b.reminderDaysBefore)
                    put("mandatory", b.mandatory)
                }
            )
        }
        root.put("budgets", budgetsArr)

        val billsArr = JSONArray()
        bills.forEach { bill ->
            billsArr.put(
                JSONObject().apply {
                    put("id", bill.id)
                    put("title", bill.title)
                    put("category", bill.category)
                    put("amountPaise", bill.amountPaise)
                    put("dueDayOfMonth", bill.dueDayOfMonth)
                    if (bill.weeklyDays.isNotEmpty()) {
                        put("weeklyDays", JSONArray(bill.weeklyDays.filter { it in 1..7 }.distinct().sorted()))
                    }
                    put("walletId", bill.walletId)
                    put("walletName", bill.walletName)
                    bill.payeeUpiId?.let { put("payeeUpiId", it) }
                    put("frequency", bill.frequency)
                    bill.monthKey?.let { put("monthKey", it) }
                    bill.lastPaidMonthKey?.let { put("lastPaidMonthKey", it) }
                    bill.lastActualPaidPaise?.let { put("lastActualPaidPaise", it) }
                    put("active", bill.active)
                    put("reminderEnabled", bill.reminderEnabled)
                    put("reminderDaysBefore", bill.reminderDaysBefore)
                }
            )
        }
        root.put("bills", billsArr)

        return root.toString()
    }

    fun deserialize(payloadJson: String, userId: String = ""): RestorableArchiveData {
        if (payloadJson.isBlank()) return RestorableArchiveData()
        return runCatching {
            val root = JSONObject(payloadJson)
            val truncated = root.optInt("truncatedEntries", 0)

            val wallets = mutableListOf<AccountWallet>()
            val walletsArr = root.optJSONArray("wallets") ?: JSONArray()
            for (i in 0 until walletsArr.length()) {
                val o = walletsArr.optJSONObject(i) ?: continue
                wallets.add(
                    AccountWallet(
                        id = o.optString("id", ""),
                        userId = userId,
                        name = o.optString("name", "Account"),
                        walletType = o.optString("walletType", WalletType.BANK.name),
                        openingBalancePaise = o.optLong("openingBalancePaise", 0L)
                    )
                )
            }

            val contacts = mutableListOf<ContraContact>()
            val contactsArr = root.optJSONArray("contacts") ?: JSONArray()
            for (i in 0 until contactsArr.length()) {
                val o = contactsArr.optJSONObject(i) ?: continue
                contacts.add(
                    ContraContact(
                        id = o.optString("id", ""),
                        userId = userId,
                        name = o.optString("name", "Contact"),
                        phone = o.optNullableString("phone"),
                        upiId = o.optNullableString("upiId"),
                        note = o.optNullableString("note")
                    )
                )
            }

            val entries = mutableListOf<LedgerEntry>()
            val entriesArr = root.optJSONArray("entries") ?: JSONArray()
            for (i in 0 until entriesArr.length()) {
                val o = entriesArr.optJSONObject(i) ?: continue
                val amt = o.optLong("amountPaise", 0L)
                if (amt <= 0L) continue
                entries.add(
                    LedgerEntry(
                        id = o.optString("id", ""),
                        userId = userId,
                        title = o.optString("title", "Entry"),
                        entryType = o.optString("entryType", EntryType.DEBIT_SELAVU.name),
                        amountPaise = amt,
                        category = o.optString("category", LedgerCategory.OTHER.name),
                        walletId = o.optString("walletId", "wallet_bank"),
                        walletName = o.optString("walletName", "Primary Bank"),
                        contactId = o.optNullableString("contactId"),
                        contactName = o.optNullableString("contactName"),
                        contraDirection = o.optString("contraDirection", ContraDirection.NONE.name),
                        settlementStatus = o.optString("settlementStatus", SettlementStatus.NONE.name),
                        note = o.optNullableString("note"),
                        budgetId = o.optNullableString("budgetId"),
                        budgetTitle = o.optNullableString("budgetTitle"),
                        spentByName = o.optNullableString("spentByName"),
                        receiptPath = o.optNullableString("receiptPath"),
                        entryDateMillis = o.optLong("entryDateMillis", System.currentTimeMillis()).coerceAtLeast(1L)
                    )
                )
            }

            val budgets = mutableListOf<MonthlyBudget>()
            val budgetsArr = root.optJSONArray("budgets") ?: JSONArray()
            for (i in 0 until budgetsArr.length()) {
                val o = budgetsArr.optJSONObject(i) ?: continue
                val limit = o.optLong("limitPaise", 0L)
                if (limit <= 0L) continue
                budgets.add(
                    MonthlyBudget(
                        id = o.optString("id", ""),
                        userId = userId,
                        category = o.optString("category", LedgerCategory.OTHER.name),
                        limitPaise = limit,
                        alertThresholdPct = o.optInt("alertThresholdPct", 80).coerceIn(50, 100),
                        monthKey = o.optString("monthKey", "2026-12"),
                        title = o.optNullableString("title"),
                        budgetPeriod = o.optString("budgetPeriod", BudgetPeriod.MONTHLY.name),
                        occasionType = o.optString("occasionType", OccasionType.NONE.name),
                        weekKey = o.optNullableString("weekKey"),
                        dueDayOfMonth = if (o.has("dueDayOfMonth") && !o.isNull("dueDayOfMonth")) {
                            o.optInt("dueDayOfMonth", 1).coerceIn(1, 31)
                        } else null,
                        weeklyDays = o.optIntList("weeklyDays"),
                        reminderEnabled = o.optBoolean("reminderEnabled", false),
                        reminderDaysBefore = o.optInt("reminderDaysBefore", 2).coerceIn(0, 14),
                        mandatory = o.optBoolean("mandatory", true)
                    )
                )
            }

            val bills = mutableListOf<RecurringBill>()
            val billsArr = root.optJSONArray("bills") ?: JSONArray()
            for (i in 0 until billsArr.length()) {
                val o = billsArr.optJSONObject(i) ?: continue
                val amt = o.optLong("amountPaise", 0L)
                if (amt <= 0L) continue
                bills.add(
                    RecurringBill(
                        id = o.optString("id", ""),
                        userId = userId,
                        title = o.optString("title", "Bill"),
                        category = o.optString("category", LedgerCategory.UTILITIES.name),
                        amountPaise = amt,
                        dueDayOfMonth = o.optInt("dueDayOfMonth", 1).coerceIn(1, 31),
                        weeklyDays = o.optIntList("weeklyDays"),
                        walletId = o.optString("walletId", "wallet_bank"),
                        walletName = o.optString("walletName", "Primary Bank"),
                        payeeUpiId = o.optNullableString("payeeUpiId"),
                        frequency = o.optString("frequency", BillFrequency.MONTHLY.name),
                        monthKey = o.optNullableString("monthKey"),
                        lastPaidMonthKey = o.optNullableString("lastPaidMonthKey"),
                        lastActualPaidPaise = if (o.has("lastActualPaidPaise") && !o.isNull("lastActualPaidPaise")) {
                            o.optLong("lastActualPaidPaise", 0L).takeIf { it > 0L }
                        } else null,
                        active = o.optBoolean("active", true),
                        reminderEnabled = o.optBoolean("reminderEnabled", false),
                        reminderDaysBefore = o.optInt("reminderDaysBefore", 2).coerceIn(0, 14)
                    )
                )
            }

            RestorableArchiveData(
                wallets = wallets,
                contacts = contacts,
                entries = entries,
                budgets = budgets,
                bills = bills,
                truncatedEntries = truncated
            )
        }.getOrElse { RestorableArchiveData() }
    }

    private fun JSONObject.optIntList(key: String): List<Int> {
        val arr = optJSONArray(key) ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val v = arr.optInt(i, -1)
                if (v in 1..7) add(v)
            }
        }.distinct().sorted()
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key, "").trim().takeIf { it.isNotEmpty() && it != "null" }
    }
}
