package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.BudgetPeriod
import com.example.data.EntryType
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import com.example.data.MonthlyBudget
import com.example.data.RecurringBill
import com.example.domain.ContraPaiseEngine
import com.example.domain.ExpenseItemNormalizer
import com.example.ui.theme.LocalContraSurfaceTokens
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class PlannedMonthlyBudgetItem(
    val category: LedgerCategory,
    val title: String? = null,
    val limitPaise: Long,
    val mandatory: Boolean = true,
    val alertThresholdPct: Int = 80,
    val dueDayOfMonth: Int? = null,
    val reminderEnabled: Boolean = false,
    val reminderDaysBefore: Int = 2
)

private enum class BudgetReferenceSource(val label: String) {
    PREVIOUS_BUDGETS("Last / Prior Month"),
    PRIOR_EXPENSES("Last Month Spend"),
    RECURRING_REFERENCE("Recurring Bills"),
    ALL_CATEGORIES("All Categories")
}

private data class ReferenceBudgetSeed(
    val itemKey: String,
    val category: LedgerCategory,
    val title: String?,
    val displayTitle: String,
    val suggestedLimitPaise: Long,
    val defaultMandatory: Boolean,
    val alertThresholdPct: Int,
    val dueDayOfMonth: Int?,
    val reminderEnabled: Boolean,
    val reminderDaysBefore: Int,
    val sourceNote: String,
    val isCustomAdded: Boolean = false
)

fun shiftMonthKey(monthKey: String, deltaMonths: Int): String {
    val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
    val parsed = runCatching { fmt.parse(monthKey) }.getOrNull()
    val cal = Calendar.getInstance().apply {
        if (parsed != null) time = parsed
        set(Calendar.DAY_OF_MONTH, 1)
        add(Calendar.MONTH, deltaMonths)
    }
    return fmt.format(cal.time)
}

private fun budgetSeedItemKey(category: LedgerCategory, title: String?): String {
    val cleanTitle = title?.trim()?.lowercase(Locale.US)?.replace(Regex("\\s+"), " ")
    return if (cleanTitle.isNullOrBlank() || cleanTitle == category.displayName.lowercase(Locale.US)) {
        "${category.name}::"
    } else {
        "${category.name}::$cleanTitle"
    }
}

private fun formatPaiseForInput(paise: Long): String {
    if (paise <= 0L) return ""
    val rupees = paise / 100L
    val rem = paise % 100L
    return if (rem == 0L) rupees.toString() else "$rupees.${rem.toString().padStart(2, '0')}"
}

/**
 * Derives clean accounting monthly budget line items from actual DEBIT_SELAVU expenses
 * in a specific month (e.g. Chicken, Vegetables, House Rent, EB Bill), with Paid status reset to Unpaid.
 */
fun buildExpenseDerivedBudgetItems(
    allEntries: List<LedgerEntry>,
    sourceMonthKey: String
): List<PlannedMonthlyBudgetItem> {
    val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
    val monthDebits = allEntries.filter { entry ->
        entry.entryTypeEnum == EntryType.DEBIT_SELAVU &&
            entry.amountPaise > 0L &&
            entry.categoryEnum.budgetEligible &&
            fmt.format(Date(entry.entryDateMillis)) == sourceMonthKey
    }
    if (monthDebits.isEmpty()) return emptyList()

    data class GroupAcc(
        val category: LedgerCategory,
        val displayTitle: String,
        val totalPaise: Long
    )

    val grouped = LinkedHashMap<String, GroupAcc>()
    monthDebits.forEach { entry ->
        val rawTitle = entry.budgetTitle?.takeIf { it.isNotBlank() } ?: entry.title
        val normalized = ExpenseItemNormalizer.normalizeItemName(rawTitle, entry.categoryEnum)
        val cleanName = normalized.trim().take(80).ifBlank { entry.categoryEnum.displayName }
        val key = budgetSeedItemKey(entry.categoryEnum, cleanName)
        val prev = grouped[key]
        grouped[key] = if (prev == null) {
            GroupAcc(entry.categoryEnum, cleanName, entry.amountPaise)
        } else {
            prev.copy(totalPaise = prev.totalPaise + entry.amountPaise)
        }
    }

    return grouped.values
        .sortedByDescending { it.totalPaise }
        .map { acc ->
            val titleOrNull = acc.displayTitle.takeUnless {
                it.equals(acc.category.displayName, ignoreCase = true)
            }
            PlannedMonthlyBudgetItem(
                category = acc.category,
                title = titleOrNull,
                limitPaise = acc.totalPaise,
                mandatory = acc.category in setOf(
                    LedgerCategory.GROCERIES,
                    LedgerCategory.UTILITIES,
                    LedgerCategory.EMIS,
                    LedgerCategory.BROADBAND_MOBILE
                ),
                alertThresholdPct = 80,
                dueDayOfMonth = null,
                reminderEnabled = false,
                reminderDaysBefore = 2
            )
        }
}

private fun buildStarterHouseholdSeeds(targetMonthKey: String): List<ReferenceBudgetSeed> {
    val starters = listOf(
        Triple(LedgerCategory.UTILITIES, "House Rent", 12_000_00L),
        Triple(LedgerCategory.UTILITIES, "Electricity EB Bill", 1_800_00L),
        Triple(LedgerCategory.GROCERIES, "Groceries & Vegetables", 6_000_00L),
        Triple(LedgerCategory.BROADBAND_MOBILE, "Broadband & Mobile", 1_200_00L),
        Triple(LedgerCategory.FUEL, "Petrol / Commute", 2_500_00L),
        Triple(LedgerCategory.DINING, "Dining & Snacks", 2_000_00L)
    )
    return starters.mapIndexed { idx, (cat, name, paise) ->
        ReferenceBudgetSeed(
            itemKey = budgetSeedItemKey(cat, name),
            category = cat,
            title = name,
            displayTitle = name,
            suggestedLimitPaise = paise,
            defaultMandatory = idx < 4,
            alertThresholdPct = 80,
            dueDayOfMonth = if (idx == 0) 5 else null,
            reminderEnabled = false,
            reminderDaysBefore = 2,
            sourceNote = "Starter template for $targetMonthKey • Unpaid",
            isCustomAdded = true
        )
    }
}

/**
 * Chartered-Accountant-Grade "Copy Last Month Budget" Carry-Forward Dialog:
 *  - Uses a single full-height scrollable LazyColumn with sticky Header and sticky Action Bar
 *    so budget items ALWAYS load visibly and never get crushed on smaller screens.
 *  - Copies EVERY budget line item AS-IS (exact item name, category, budgeted amount, Mandatory/Optional,
 *    due day & reminder) EXCEPT Paid Status — every copied item starts strictly at UNPAID (₹0.00 spent).
 *  - Automatically falls back to Last Month's actual Expenses (allEntries) or Recurring Bills
 *    if the prior month had no formal MonthlyBudget documents saved yet.
 */
@Composable
fun CopyMonthlyBudgetDialog(
    initialTargetMonthKey: String,
    currentMonthKey: String,
    availableMonths: List<String>,
    allBudgets: List<MonthlyBudget>,
    allEntries: List<LedgerEntry>,
    recurringBills: List<RecurringBill>,
    onDismiss: () -> Unit,
    onSavePlannedBudgets: (
        targetMonthKey: String,
        items: List<PlannedMonthlyBudgetItem>,
        overwriteExisting: Boolean
    ) -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val monthlyBudgets = remember(allBudgets) {
        allBudgets.filter { it.budgetPeriodEnum == BudgetPeriod.MONTHLY }
    }

    val monthsWithExpenses = remember(allEntries) {
        val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
        allEntries
            .filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU && it.amountPaise > 0L && it.categoryEnum.budgetEligible }
            .map { fmt.format(Date(it.entryDateMillis)) }
            .distinct()
            .sortedDescending()
    }

    val targetMonthOptions = remember(availableMonths, initialTargetMonthKey, currentMonthKey, monthsWithExpenses) {
        val next1 = shiftMonthKey(currentMonthKey, 1)
        val next2 = shiftMonthKey(currentMonthKey, 2)
        val prev1 = shiftMonthKey(currentMonthKey, -1)
        (availableMonths + monthsWithExpenses + listOf(prev1, currentMonthKey, initialTargetMonthKey, next1, next2))
            .distinct()
            .sortedDescending()
    }

    val smartPair = remember(initialTargetMonthKey, monthlyBudgets, monthsWithExpenses) {
        val prev = shiftMonthKey(initialTargetMonthKey, -1)
        val next = shiftMonthKey(initialTargetMonthKey, 1)
        val targetHasBudgets = monthlyBudgets.any { it.monthKey == initialTargetMonthKey }
        val prevHasBudgets = monthlyBudgets.any { it.monthKey == prev }
        val prevHasExpenses = prev in monthsWithExpenses
        val anyEarlierBudgetMonth = monthlyBudgets
            .map { it.monthKey }
            .distinct()
            .sortedDescending()
            .firstOrNull { it < initialTargetMonthKey }
        val anyEarlierExpenseMonth = monthsWithExpenses.firstOrNull { it < initialTargetMonthKey }
        when {
            prevHasBudgets && !targetHasBudgets -> prev to initialTargetMonthKey
            anyEarlierBudgetMonth != null && !targetHasBudgets -> anyEarlierBudgetMonth to initialTargetMonthKey
            prevHasExpenses && !targetHasBudgets -> prev to initialTargetMonthKey
            anyEarlierExpenseMonth != null && !targetHasBudgets -> anyEarlierExpenseMonth to initialTargetMonthKey
            targetHasBudgets && !prevHasBudgets -> initialTargetMonthKey to next
            prevHasBudgets -> prev to initialTargetMonthKey
            else -> prev to initialTargetMonthKey
        }
    }

    var selectedTargetMonth by remember(initialTargetMonthKey) { mutableStateOf(smartPair.second) }
    var selectedSourceMonth by remember(initialTargetMonthKey) { mutableStateOf(smartPair.first) }

    val activeRecurringSeeds = remember(recurringBills) {
        recurringBills
            .filter { it.active && it.categoryEnum.budgetEligible && it.amountPaise > 0L }
            .sortedBy { it.dueDayOfMonth }
            .map { bill ->
                val cleanTitle = bill.title.trim().take(80)
                val key = budgetSeedItemKey(bill.categoryEnum, cleanTitle)
                ReferenceBudgetSeed(
                    itemKey = key,
                    category = bill.categoryEnum,
                    title = cleanTitle.takeUnless { it.equals(bill.categoryEnum.displayName, ignoreCase = true) },
                    displayTitle = cleanTitle.ifBlank { bill.categoryEnum.displayName },
                    suggestedLimitPaise = bill.amountPaise, // BUDGETED amount only — NEVER lastActualPaidPaise!
                    defaultMandatory = true,
                    alertThresholdPct = 80,
                    dueDayOfMonth = bill.dueDayOfMonth.takeIf { it in 1..31 },
                    reminderEnabled = bill.reminderEnabled,
                    reminderDaysBefore = bill.reminderDaysBefore.coerceIn(0, 14),
                    sourceNote = "${bill.frequencyEnum.displayName} bill • Resets to Unpaid"
                )
            }
            .distinctBy { it.itemKey }
    }

    val monthsWithBudgets = remember(monthlyBudgets, selectedTargetMonth) {
        monthlyBudgets
            .map { it.monthKey }
            .filter { it != selectedTargetMonth }
            .distinct()
            .sortedDescending()
    }

    val monthsWithAnyPriorData = remember(monthsWithBudgets, monthsWithExpenses, selectedTargetMonth) {
        (monthsWithBudgets + monthsWithExpenses.filter { it != selectedTargetMonth })
            .distinct()
            .sortedDescending()
    }

    val prevOfTarget = remember(selectedTargetMonth) { shiftMonthKey(selectedTargetMonth, -1) }

    val candidateSourceMonths = remember(prevOfTarget, monthsWithAnyPriorData, selectedSourceMonth, selectedTargetMonth) {
        buildList {
            if (prevOfTarget != selectedTargetMonth && prevOfTarget in monthsWithAnyPriorData) add(prevOfTarget)
            addAll(monthsWithAnyPriorData)
            if (selectedSourceMonth != selectedTargetMonth && selectedSourceMonth !in this) add(selectedSourceMonth)
            if (prevOfTarget != selectedTargetMonth && prevOfTarget !in this) add(prevOfTarget)
        }.distinct()
    }

    val defaultMode = remember(monthsWithBudgets, monthsWithExpenses, activeRecurringSeeds) {
        when {
            monthsWithBudgets.isNotEmpty() -> BudgetReferenceSource.PREVIOUS_BUDGETS
            monthsWithExpenses.isNotEmpty() -> BudgetReferenceSource.PRIOR_EXPENSES
            activeRecurringSeeds.isNotEmpty() -> BudgetReferenceSource.RECURRING_REFERENCE
            else -> BudgetReferenceSource.ALL_CATEGORIES
        }
    }

    var selectedMode by remember(initialTargetMonthKey) { mutableStateOf(defaultMode) }
    var includeRecurringBillsToo by remember { mutableStateOf(false) }
    var overwriteExisting by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    // Inline "+ Add Budget Item" inside the copy sheet
    var showInlineAdd by remember { mutableStateOf(false) }
    var newItemTitle by remember { mutableStateOf("") }
    var newItemAmount by remember { mutableStateOf("") }
    var newItemCategory by remember { mutableStateOf(LedgerCategory.UTILITIES) }
    var newItemMandatory by remember { mutableStateOf(true) }
    val customAddedSeeds = remember { mutableStateListOf<ReferenceBudgetSeed>() }

    // Keep source month valid whenever target month changes
    LaunchedEffect(selectedTargetMonth, monthsWithAnyPriorData) {
        if (selectedSourceMonth == selectedTargetMonth ||
            (selectedSourceMonth !in monthsWithAnyPriorData && monthsWithAnyPriorData.isNotEmpty())
        ) {
            selectedSourceMonth = when {
                prevOfTarget in monthsWithAnyPriorData -> prevOfTarget
                monthsWithAnyPriorData.isNotEmpty() ->
                    monthsWithAnyPriorData.firstOrNull { it < selectedTargetMonth } ?: monthsWithAnyPriorData.first()
                else -> prevOfTarget
            }
        }
    }

    val targetExistingByKey = remember(monthlyBudgets, selectedTargetMonth) {
        monthlyBudgets
            .filter { it.monthKey == selectedTargetMonth }
            .associateBy { budgetSeedItemKey(it.categoryEnum, it.title) }
    }

    val sourceExpenseSeeds = remember(allEntries, selectedSourceMonth) {
        buildExpenseDerivedBudgetItems(allEntries, selectedSourceMonth).map { item ->
            val key = budgetSeedItemKey(item.category, item.title)
            ReferenceBudgetSeed(
                itemKey = key,
                category = item.category,
                title = item.title,
                displayTitle = item.title?.takeIf { it.isNotBlank() } ?: item.category.displayName,
                suggestedLimitPaise = item.limitPaise,
                defaultMandatory = item.mandatory,
                alertThresholdPct = item.alertThresholdPct,
                dueDayOfMonth = item.dueDayOfMonth,
                reminderEnabled = item.reminderEnabled,
                reminderDaysBefore = item.reminderDaysBefore,
                sourceNote = "From $selectedSourceMonth spend • Resets to Unpaid"
            )
        }
    }

    // Build clean accounting line-item seeds (NEVER copies paid status or spent history!)
    val baseSeeds: List<ReferenceBudgetSeed> = remember(
        selectedMode,
        selectedSourceMonth,
        monthlyBudgets,
        sourceExpenseSeeds,
        activeRecurringSeeds,
        includeRecurringBillsToo
    ) {
        val allBudgetCategories = LedgerCategory.entries.filter { it.budgetEligible }
        when (selectedMode) {
            BudgetReferenceSource.PREVIOUS_BUDGETS -> {
                val fromMonth = monthlyBudgets
                    .filter { it.monthKey == selectedSourceMonth }
                    .sortedWith(
                        compareByDescending<MonthlyBudget> { it.mandatory }
                            .thenBy { it.displayTitle.lowercase(Locale.US) }
                    )
                    .map { b ->
                        val key = budgetSeedItemKey(b.categoryEnum, b.title)
                        ReferenceBudgetSeed(
                            itemKey = key,
                            category = b.categoryEnum,
                            title = b.title,
                            displayTitle = b.displayTitle,
                            suggestedLimitPaise = b.limitPaise,
                            defaultMandatory = b.mandatory,
                            alertThresholdPct = b.alertThresholdPct,
                            dueDayOfMonth = b.dueDayOfMonth,
                            reminderEnabled = b.reminderEnabled,
                            reminderDaysBefore = b.reminderDaysBefore,
                            sourceNote = "From $selectedSourceMonth budget • Resets to Unpaid"
                        )
                    }
                    .distinctBy { it.itemKey }
                val fromKeys = fromMonth.map { it.itemKey }.toSet()
                when {
                    fromMonth.isNotEmpty() -> {
                        val extras = if (includeRecurringBillsToo) {
                            activeRecurringSeeds.filter { it.itemKey !in fromKeys }
                        } else {
                            emptyList()
                        }
                        fromMonth + extras
                    }
                    sourceExpenseSeeds.isNotEmpty() -> {
                        // Seamless accounting fallback: pull actual expenses from sourceMonth!
                        val expKeys = sourceExpenseSeeds.map { it.itemKey }.toSet()
                        val extras = if (includeRecurringBillsToo) {
                            activeRecurringSeeds.filter { it.itemKey !in expKeys }
                        } else {
                            emptyList()
                        }
                        sourceExpenseSeeds + extras
                    }
                    activeRecurringSeeds.isNotEmpty() -> activeRecurringSeeds
                    else -> allBudgetCategories.map { cat ->
                        ReferenceBudgetSeed(
                            itemKey = budgetSeedItemKey(cat, null),
                            category = cat,
                            title = null,
                            displayTitle = cat.displayName,
                            suggestedLimitPaise = 0L,
                            defaultMandatory = cat in setOf(
                                LedgerCategory.GROCERIES,
                                LedgerCategory.UTILITIES,
                                LedgerCategory.EMIS,
                                LedgerCategory.BROADBAND_MOBILE
                            ),
                            alertThresholdPct = 80,
                            dueDayOfMonth = null,
                            reminderEnabled = false,
                            reminderDaysBefore = 2,
                            sourceNote = "No budget or spend in $selectedSourceMonth — enter amount"
                        )
                    }
                }
            }
            BudgetReferenceSource.PRIOR_EXPENSES -> {
                if (sourceExpenseSeeds.isNotEmpty()) {
                    sourceExpenseSeeds
                } else {
                    allBudgetCategories.map { cat ->
                        ReferenceBudgetSeed(
                            itemKey = budgetSeedItemKey(cat, null),
                            category = cat,
                            title = null,
                            displayTitle = cat.displayName,
                            suggestedLimitPaise = 0L,
                            defaultMandatory = cat in setOf(
                                LedgerCategory.GROCERIES,
                                LedgerCategory.UTILITIES,
                                LedgerCategory.EMIS,
                                LedgerCategory.BROADBAND_MOBILE
                            ),
                            alertThresholdPct = 80,
                            dueDayOfMonth = null,
                            reminderEnabled = false,
                            reminderDaysBefore = 2,
                            sourceNote = "No expenses logged in $selectedSourceMonth — pick another month or enter amount"
                        )
                    }
                }
            }
            BudgetReferenceSource.RECURRING_REFERENCE -> {
                if (activeRecurringSeeds.isNotEmpty()) {
                    activeRecurringSeeds
                } else {
                    allBudgetCategories.map { cat ->
                        ReferenceBudgetSeed(
                            itemKey = budgetSeedItemKey(cat, null),
                            category = cat,
                            title = null,
                            displayTitle = cat.displayName,
                            suggestedLimitPaise = 0L,
                            defaultMandatory = true,
                            alertThresholdPct = 80,
                            dueDayOfMonth = null,
                            reminderEnabled = false,
                            reminderDaysBefore = 2,
                            sourceNote = "No recurring bills yet — enter amount"
                        )
                    }
                }
            }
            BudgetReferenceSource.ALL_CATEGORIES -> {
                val latestByCat = monthlyBudgets
                    .filter { it.monthKey != selectedTargetMonth }
                    .sortedByDescending { it.monthKey }
                    .groupBy { it.categoryEnum }
                    .mapValues { (_, list) -> list.first() }
                allBudgetCategories.map { cat ->
                    val ref = latestByCat[cat]
                    ReferenceBudgetSeed(
                        itemKey = budgetSeedItemKey(cat, null),
                        category = cat,
                        title = null,
                        displayTitle = cat.displayName,
                        suggestedLimitPaise = ref?.limitPaise ?: 0L,
                        defaultMandatory = ref?.mandatory ?: (cat in setOf(
                            LedgerCategory.GROCERIES,
                            LedgerCategory.UTILITIES,
                            LedgerCategory.EMIS,
                            LedgerCategory.BROADBAND_MOBILE
                        )),
                        alertThresholdPct = ref?.alertThresholdPct ?: 80,
                        dueDayOfMonth = ref?.dueDayOfMonth,
                        reminderEnabled = ref?.reminderEnabled ?: false,
                        reminderDaysBefore = ref?.reminderDaysBefore ?: 2,
                        sourceNote = ref?.let { "Ref from ${it.monthKey} • Resets to Unpaid" } ?: "Enter monthly budget"
                    )
                }
            }
        }
    }

    val seeds: List<ReferenceBudgetSeed> = remember(baseSeeds, customAddedSeeds.toList()) {
        val customKeys = customAddedSeeds.map { it.itemKey }.toSet()
        (customAddedSeeds.toList() + baseSeeds.filter { it.itemKey !in customKeys }).distinctBy { it.itemKey }
    }

    // Synchronous initial population so Frame 1 ALREADY displays checked items & amounts (zero blank state!)
    val selectedMap = remember(selectedMode, selectedSourceMonth, selectedTargetMonth, includeRecurringBillsToo, overwriteExisting, baseSeeds, targetExistingByKey) {
        mutableStateMapOf<String, Boolean>().apply {
            baseSeeds.forEach { seed ->
                val existsInTarget = seed.itemKey in targetExistingByKey
                val hasSuggested = seed.suggestedLimitPaise > 0L
                put(seed.itemKey, hasSuggested && (!existsInTarget || overwriteExisting))
            }
            customAddedSeeds.forEach { seed ->
                val existsInTarget = seed.itemKey in targetExistingByKey
                put(seed.itemKey, seed.suggestedLimitPaise > 0L && (!existsInTarget || overwriteExisting))
            }
        }
    }
    val mandatoryMap = remember(selectedMode, selectedSourceMonth, selectedTargetMonth, includeRecurringBillsToo, overwriteExisting, baseSeeds) {
        mutableStateMapOf<String, Boolean>().apply {
            baseSeeds.forEach { put(it.itemKey, it.defaultMandatory) }
            customAddedSeeds.forEach { put(it.itemKey, it.defaultMandatory) }
        }
    }
    val amountInputMap = remember(selectedMode, selectedSourceMonth, selectedTargetMonth, includeRecurringBillsToo, overwriteExisting, baseSeeds) {
        mutableStateMapOf<String, String>().apply {
            baseSeeds.forEach { put(it.itemKey, formatPaiseForInput(it.suggestedLimitPaise)) }
            customAddedSeeds.forEach { put(it.itemKey, formatPaiseForInput(it.suggestedLimitPaise)) }
        }
    }

    val chosenItems: List<PlannedMonthlyBudgetItem> = seeds.mapNotNull { seed ->
        if (selectedMap[seed.itemKey] != true) return@mapNotNull null
        val parsed = ContraPaiseEngine.parseInrToPaise(amountInputMap[seed.itemKey].orEmpty()) ?: 0L
        if (parsed <= 0L) return@mapNotNull null
        PlannedMonthlyBudgetItem(
            category = seed.category,
            title = seed.title,
            limitPaise = parsed,
            mandatory = mandatoryMap[seed.itemKey] ?: true,
            alertThresholdPct = seed.alertThresholdPct,
            dueDayOfMonth = seed.dueDayOfMonth,
            reminderEnabled = seed.reminderEnabled,
            reminderDaysBefore = seed.reminderDaysBefore
        )
    }

    val selectedCount = seeds.count { selectedMap[it.itemKey] == true }
    val mandatoryTotalPaise = chosenItems.filter { it.mandatory }.sumOf { it.limitPaise }
    val optionalTotalPaise = chosenItems.filter { !it.mandatory }.sumOf { it.limitPaise }
    val grandTotalPaise = mandatoryTotalPaise + optionalTotalPaise
    val existingOverlapCount = seeds.count { it.itemKey in targetExistingByKey }
    val hasAnySuggestedAmounts = seeds.any { it.suggestedLimitPaise > 0L }
    val extraRecurringAvailable = remember(activeRecurringSeeds, monthlyBudgets, selectedSourceMonth) {
        val existingSourceKeys = monthlyBudgets
            .filter { it.monthKey == selectedSourceMonth }
            .map { budgetSeedItemKey(it.categoryEnum, it.title) }
            .toSet()
        activeRecurringSeeds.count { it.itemKey !in existingSourceKeys }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f)
                .imePadding()
                .padding(vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                // Sticky Compact Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Copy Budget Schedule",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Copies items as-is with Paid status reset to Unpaid (₹0).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

                // Single Unified Scrollable Body — items NEVER get crushed off-screen!
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    // 1. COPY TO (Target Month) Picker
                    item(key = "target_month_picker") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Copy To Month (Target):",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(targetMonthOptions, key = { "to_$it" }) { m ->
                                    val countInTarget = monthlyBudgets.count { it.monthKey == m }
                                    val label = buildString {
                                        append(m)
                                        if (m == currentMonthKey) append(" (Now)")
                                        if (countInTarget > 0) append(" • $countInTarget")
                                    }
                                    FilterChip(
                                        selected = selectedTargetMonth == m,
                                        onClick = {
                                            selectedTargetMonth = m
                                            validationError = null
                                        },
                                        label = { Text(label) },
                                        modifier = Modifier.testTag("copy_budget_target_$m")
                                    )
                                }
                            }
                        }
                    }

                    // 2. COPY FROM (Source Type + Source Month)
                    item(key = "source_picker") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Copy From:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(BudgetReferenceSource.entries) { mode ->
                                    val label = when (mode) {
                                        BudgetReferenceSource.RECURRING_REFERENCE ->
                                            if (activeRecurringSeeds.isNotEmpty()) "${mode.label} (${activeRecurringSeeds.size})" else mode.label
                                        BudgetReferenceSource.PRIOR_EXPENSES ->
                                            if (sourceExpenseSeeds.isNotEmpty()) "${mode.label} (${sourceExpenseSeeds.size})" else mode.label
                                        else -> mode.label
                                    }
                                    FilterChip(
                                        selected = selectedMode == mode,
                                        onClick = {
                                            selectedMode = mode
                                            validationError = null
                                        },
                                        label = { Text(label) },
                                        modifier = Modifier.testTag("budget_ref_mode_${mode.name.lowercase()}")
                                    )
                                }
                            }

                            if ((selectedMode == BudgetReferenceSource.PREVIOUS_BUDGETS ||
                                    selectedMode == BudgetReferenceSource.PRIOR_EXPENSES) &&
                                candidateSourceMonths.isNotEmpty()
                            ) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(candidateSourceMonths, key = { "from_$it" }) { m ->
                                        val bCount = monthlyBudgets.count { it.monthKey == m }
                                        val hasExp = m in monthsWithExpenses
                                        val suffix = when {
                                            bCount > 0 -> " • $bCount"
                                            hasExp -> " • Spend"
                                            else -> ""
                                        }
                                        val label = if (m == prevOfTarget) "Last Month ($m$suffix)" else "$m$suffix"
                                        FilterChip(
                                            selected = selectedSourceMonth == m,
                                            onClick = {
                                                selectedSourceMonth = m
                                                validationError = null
                                            },
                                            label = { Text(label) },
                                            modifier = Modifier.testTag("copy_budget_source_$m")
                                        )
                                    }
                                }
                                if (selectedMode == BudgetReferenceSource.PREVIOUS_BUDGETS && extraRecurringAvailable > 0) {
                                    FilterChip(
                                        selected = includeRecurringBillsToo,
                                        onClick = { includeRecurringBillsToo = !includeRecurringBillsToo },
                                        label = {
                                            Text(
                                                if (includeRecurringBillsToo) {
                                                    "Included +$extraRecurringAvailable Recurring Bills"
                                                } else {
                                                    "+ Also include $extraRecurringAvailable Recurring Bills"
                                                }
                                            )
                                        },
                                        modifier = Modifier.testTag("include_recurring_bills_chip")
                                    )
                                }
                            }
                        }
                    }

                    // 3. Live Planned Totals Strip (Mandatory vs Optional vs Total)
                    item(key = "totals_strip") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Mandatory", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Text(
                                        text = ContraPaiseEngine.formatInr(mandatoryTotalPaise),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Optional", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Text(
                                        text = ContraPaiseEngine.formatInr(optionalTotalPaise),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("To Copy (${chosenItems.size})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Text(
                                        text = ContraPaiseEngine.formatInr(grandTotalPaise),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                        color = tokens.receivableAccent
                                    )
                                }
                            }
                        }
                    }

                    // 4. Starter Household Budget Shortcut when user has no prior amounts yet
                    if (!hasAnySuggestedAmounts) {
                        item(key = "starter_shortcut") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "No budgets or expenses found in $selectedSourceMonth yet.",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Pick another month above, enter amounts below, or load a ready-to-edit Household Starter Budget.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FilledTonalButton(
                                        onClick = {
                                            val starters = buildStarterHouseholdSeeds(selectedTargetMonth)
                                            starters.forEach { seed ->
                                                customAddedSeeds.removeAll { it.itemKey == seed.itemKey }
                                                customAddedSeeds.add(seed)
                                                selectedMap[seed.itemKey] = true
                                                mandatoryMap[seed.itemKey] = seed.defaultMandatory
                                                amountInputMap[seed.itemKey] = formatPaiseForInput(seed.suggestedLimitPaise)
                                            }
                                            validationError = null
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("load_starter_budget_button")
                                    ) {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Load Starter Household Budget (6 items)")
                                    }
                                }
                            }
                        }
                    }

                    // 5. Replace/Update toggle whenever target month already has matching items
                    if (existingOverlapCount > 0) {
                        item(key = "overwrite_toggle") {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Update $existingOverlapCount matching item(s) in $selectedTargetMonth",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = if (overwriteExisting) {
                                                "Will update budgeted limits & mandatory flags"
                                            } else {
                                                "Turn ON to update existing items, or pick another Target Month above"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = overwriteExisting,
                                        onCheckedChange = { overwriteExisting = it },
                                        modifier = Modifier.testTag("copy_budget_overwrite_switch")
                                    )
                                }
                            }
                        }
                    }

                    // 6. Budget Items Header + Inline Quick-Add
                    item(key = "items_header_and_add") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Budget Items (${seeds.size}) — Uncheck to exclude",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(
                                    onClick = { showInlineAdd = !showInlineAdd },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.testTag("copy_dialog_toggle_inline_add")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(2.dp))
                                    Text(if (showInlineAdd) "Hide" else "Add Item")
                                }
                            }

                            if (showInlineAdd) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedTextField(
                                                value = newItemTitle,
                                                onValueChange = { newItemTitle = it },
                                                label = { Text("Item Name (e.g. Rent)") },
                                                singleLine = true,
                                                modifier = Modifier.weight(1.3f)
                                            )
                                            OutlinedTextField(
                                                value = newItemAmount,
                                                onValueChange = { newItemAmount = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                                label = { Text("Amount") },
                                                prefix = { Text("₹") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            items(LedgerCategory.entries.filter { it.budgetEligible }) { cat ->
                                                FilterChip(
                                                    selected = newItemCategory == cat,
                                                    onClick = { newItemCategory = cat },
                                                    label = { Text(cat.displayName) }
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            FilterChip(
                                                selected = newItemMandatory,
                                                onClick = { newItemMandatory = !newItemMandatory },
                                                label = { Text(if (newItemMandatory) "Mandatory" else "Optional") }
                                            )
                                            Button(
                                                onClick = {
                                                    val paise = ContraPaiseEngine.parseInrToPaise(newItemAmount) ?: 0L
                                                    val cleanName = newItemTitle.trim().take(80)
                                                    if (paise <= 0L) {
                                                        validationError = "Enter a valid ₹ amount for the new item."
                                                    } else {
                                                        val key = budgetSeedItemKey(newItemCategory, cleanName.ifBlank { null })
                                                        val display = cleanName.ifBlank { newItemCategory.displayName }
                                                        val newSeed = ReferenceBudgetSeed(
                                                            itemKey = key,
                                                            category = newItemCategory,
                                                            title = cleanName.takeIf { it.isNotBlank() && !it.equals(newItemCategory.displayName, ignoreCase = true) },
                                                            displayTitle = display,
                                                            suggestedLimitPaise = paise,
                                                            defaultMandatory = newItemMandatory,
                                                            alertThresholdPct = 80,
                                                            dueDayOfMonth = null,
                                                            reminderEnabled = false,
                                                            reminderDaysBefore = 2,
                                                            sourceNote = "Added for $selectedTargetMonth • Unpaid",
                                                            isCustomAdded = true
                                                        )
                                                        customAddedSeeds.removeAll { it.itemKey == key }
                                                        customAddedSeeds.add(0, newSeed)
                                                        selectedMap[key] = true
                                                        mandatoryMap[key] = newItemMandatory
                                                        amountInputMap[key] = formatPaiseForInput(paise)
                                                        newItemTitle = ""
                                                        newItemAmount = ""
                                                        showInlineAdd = false
                                                        validationError = null
                                                    }
                                                }
                                            ) { Text("Add to List") }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 7. Editable Line-Item Checklist Cards (ALWAYS visible & smoothly scrollable!)
                    items(seeds, key = { "seed_${it.itemKey}" }) { seed ->
                        val exists = targetExistingByKey[seed.itemKey]
                        val editable = exists == null || overwriteExisting
                        val checked = selectedMap[seed.itemKey] == true
                        val isMandatory = mandatoryMap[seed.itemKey] ?: true
                        val amtText = amountInputMap[seed.itemKey].orEmpty()

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (checked) {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        enabled = editable,
                                        onCheckedChange = { nowChecked ->
                                            selectedMap[seed.itemKey] = nowChecked
                                            if (nowChecked && amtText.isBlank()) {
                                                amountInputMap[seed.itemKey] = "1000"
                                            }
                                            validationError = null
                                        },
                                        modifier = Modifier.testTag("plan_budget_check_${seed.itemKey}")
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = seed.displayTitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        val catPrefix = if (!seed.title.isNullOrBlank()) "${seed.category.displayName} • " else ""
                                        Text(
                                            text = when {
                                                exists != null && !overwriteExisting ->
                                                    "${catPrefix}Already in $selectedTargetMonth (${ContraPaiseEngine.formatInr(exists.limitPaise)})"
                                                exists != null ->
                                                    "${catPrefix}Will update from ${ContraPaiseEngine.formatInr(exists.limitPaise)}"
                                                else -> "$catPrefix${seed.sourceNote}"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (exists == null) tokens.receivableAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FilterChip(
                                        selected = isMandatory,
                                        enabled = editable,
                                        onClick = { mandatoryMap[seed.itemKey] = !isMandatory },
                                        label = {
                                            Text(
                                                text = if (isMandatory) "Mandatory" else "Optional",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        modifier = Modifier.testTag("plan_budget_mandatory_${seed.itemKey}")
                                    )
                                    if (seed.isCustomAdded) {
                                        IconButton(
                                            onClick = {
                                                customAddedSeeds.removeAll { it.itemKey == seed.itemKey }
                                                selectedMap.remove(seed.itemKey)
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Remove ${seed.displayTitle}",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                if (editable) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        IconButton(
                                            onClick = {
                                                val curr = ContraPaiseEngine.parseInrToPaise(amtText) ?: 0L
                                                val next = (curr - 50_000L).coerceAtLeast(10_000L)
                                                amountInputMap[seed.itemKey] = formatPaiseForInput(next)
                                                selectedMap[seed.itemKey] = true
                                                validationError = null
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Default.Remove, contentDescription = "Decrease ${seed.displayTitle} budget")
                                        }
                                        OutlinedTextField(
                                            value = amtText,
                                            onValueChange = { raw ->
                                                val cleaned = raw.filter { it.isDigit() || it == '.' }
                                                amountInputMap[seed.itemKey] = cleaned
                                                val p = ContraPaiseEngine.parseInrToPaise(cleaned) ?: 0L
                                                if (p > 0L) selectedMap[seed.itemKey] = true
                                                validationError = null
                                            },
                                            prefix = { Text("₹") },
                                            placeholder = { Text("Enter amount") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("plan_budget_amount_${seed.itemKey}")
                                        )
                                        IconButton(
                                            onClick = {
                                                val curr = ContraPaiseEngine.parseInrToPaise(amtText) ?: 0L
                                                val next = curr + 50_000L
                                                amountInputMap[seed.itemKey] = formatPaiseForInput(next)
                                                selectedMap[seed.itemKey] = true
                                                validationError = null
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = "Increase ${seed.displayTitle} budget")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Sticky Bottom Error + Action Bar
                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) { Text("Cancel") }
                    Button(
                        onClick = {
                            if (selectedCount == 0) {
                                validationError = if (existingOverlapCount > 0 && !overwriteExisting) {
                                    "Pick another Target Month above or turn on Update existing items."
                                } else {
                                    "Select at least one budget item to copy."
                                }
                            } else if (chosenItems.size < selectedCount) {
                                validationError = "Enter a valid positive ₹ amount for every checked item."
                            } else {
                                onSavePlannedBudgets(selectedTargetMonth, chosenItems, overwriteExisting)
                            }
                        },
                        enabled = selectedCount > 0,
                        modifier = Modifier
                            .weight(1.7f)
                            .height(48.dp)
                            .testTag("confirm_copy_last_month_budget_button")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy ${chosenItems.size} to $selectedTargetMonth")
                    }
                }
            }
        }
    }
}
