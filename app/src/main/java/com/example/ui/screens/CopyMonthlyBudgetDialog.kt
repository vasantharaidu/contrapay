package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import com.example.data.LedgerCategory
import com.example.data.MonthlyBudget
import com.example.data.RecurringBill
import com.example.domain.ContraPaiseEngine
import com.example.ui.theme.LocalContraSurfaceTokens
import java.text.SimpleDateFormat
import java.util.Calendar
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
    val sourceNote: String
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
 * Chartered-Accountant-Grade "Copy Last Month Budget" Carry-Forward Dialog:
 *  - Copies EVERY budget line item AS-IS (exact item name, category, budgeted amount, Mandatory/Optional,
 *    due day & reminder) EXCEPT Paid Status — every copied item starts strictly at UNPAID (₹0.00 spent).
 *  - Preserves multiple named line items inside the same category (e.g. House Rent & Electricity Bill under Utilities).
 *  - Includes explicit Copy From -> Copy To month selectors so users never hit a dead-end when opening
 *    from an already-budgeted month (auto-defaults to copying Current Month -> Next Month!).
 *  - Also lets users copy individual Recurring Bills (from Excel/CSV template upload) or add new items inline.
 *  - After copying, automatically switches the screen to the target month so users can add, edit, or remove any item.
 */
@Composable
fun CopyMonthlyBudgetDialog(
    initialTargetMonthKey: String,
    currentMonthKey: String,
    availableMonths: List<String>,
    allBudgets: List<MonthlyBudget>,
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

    val targetMonthOptions = remember(availableMonths, initialTargetMonthKey, currentMonthKey) {
        val next1 = shiftMonthKey(currentMonthKey, 1)
        val next2 = shiftMonthKey(currentMonthKey, 2)
        val prev1 = shiftMonthKey(currentMonthKey, -1)
        (availableMonths + listOf(prev1, currentMonthKey, initialTargetMonthKey, next1, next2))
            .distinct()
            .sortedDescending()
    }

    // Smart accounting default:
    //  - If initialTargetMonthKey is empty and an earlier month has budgets -> Copy From earlier -> To initialTargetMonthKey
    //  - If initialTargetMonthKey already has budgets AND its previous month is empty -> Copy From initialTargetMonthKey -> To nextMonth!
    val smartPair = remember(initialTargetMonthKey, monthlyBudgets) {
        val prev = shiftMonthKey(initialTargetMonthKey, -1)
        val next = shiftMonthKey(initialTargetMonthKey, 1)
        val targetHasBudgets = monthlyBudgets.any { it.monthKey == initialTargetMonthKey }
        val prevHasBudgets = monthlyBudgets.any { it.monthKey == prev }
        val anyEarlierMonth = monthlyBudgets
            .map { it.monthKey }
            .distinct()
            .sortedDescending()
            .firstOrNull { it < initialTargetMonthKey }
        when {
            prevHasBudgets && !targetHasBudgets -> prev to initialTargetMonthKey
            anyEarlierMonth != null && !targetHasBudgets -> anyEarlierMonth to initialTargetMonthKey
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

    val prevOfTarget = remember(selectedTargetMonth) { shiftMonthKey(selectedTargetMonth, -1) }

    val candidateSourceMonths = remember(prevOfTarget, monthsWithBudgets, selectedSourceMonth, selectedTargetMonth) {
        buildList {
            if (prevOfTarget != selectedTargetMonth && prevOfTarget in monthsWithBudgets) add(prevOfTarget)
            addAll(monthsWithBudgets)
            if (selectedSourceMonth != selectedTargetMonth && selectedSourceMonth !in this) add(selectedSourceMonth)
            if (prevOfTarget != selectedTargetMonth && prevOfTarget !in this) add(prevOfTarget)
        }.distinct()
    }

    val defaultMode = remember(monthsWithBudgets, activeRecurringSeeds) {
        when {
            monthsWithBudgets.isNotEmpty() -> BudgetReferenceSource.PREVIOUS_BUDGETS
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
    LaunchedEffect(selectedTargetMonth, monthsWithBudgets) {
        if (selectedSourceMonth == selectedTargetMonth ||
            (selectedSourceMonth !in monthsWithBudgets && monthsWithBudgets.isNotEmpty())
        ) {
            selectedSourceMonth = when {
                prevOfTarget in monthsWithBudgets -> prevOfTarget
                monthsWithBudgets.isNotEmpty() -> monthsWithBudgets.firstOrNull { it < selectedTargetMonth } ?: monthsWithBudgets.first()
                else -> prevOfTarget
            }
        }
    }

    val targetExistingByKey = remember(monthlyBudgets, selectedTargetMonth) {
        monthlyBudgets
            .filter { it.monthKey == selectedTargetMonth }
            .associateBy { budgetSeedItemKey(it.categoryEnum, it.title) }
    }

    // Build clean accounting line-item seeds (NEVER copies paid status or spent history!)
    val seeds: List<ReferenceBudgetSeed> = remember(
        selectedMode,
        selectedSourceMonth,
        monthlyBudgets,
        activeRecurringSeeds,
        includeRecurringBillsToo,
        customAddedSeeds.toList()
    ) {
        val allBudgetCategories = LedgerCategory.entries.filter { it.budgetEligible }
        val baseSeeds = when (selectedMode) {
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
                            sourceNote = "From $selectedSourceMonth • Resets to Unpaid"
                        )
                    }
                val fromKeys = fromMonth.map { it.itemKey }.toSet()
                if (fromMonth.isNotEmpty()) {
                    val extras = if (includeRecurringBillsToo) {
                        activeRecurringSeeds.filter { it.itemKey !in fromKeys }
                    } else {
                        emptyList()
                    }
                    fromMonth + extras
                } else if (activeRecurringSeeds.isNotEmpty()) {
                    // Fallback gracefully to Recurring Bills if chosen month had no budgets
                    activeRecurringSeeds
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
                            sourceNote = "No budget in $selectedSourceMonth — enter amount"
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
        val baseKeys = baseSeeds.map { it.itemKey }.toSet()
        baseSeeds + customAddedSeeds.filter { it.itemKey !in baseKeys }
    }

    val selectedMap = remember { mutableStateMapOf<String, Boolean>() }
    val mandatoryMap = remember { mutableStateMapOf<String, Boolean>() }
    val amountInputMap = remember { mutableStateMapOf<String, String>() }

    LaunchedEffect(selectedMode, selectedSourceMonth, selectedTargetMonth, seeds, targetExistingByKey, overwriteExisting) {
        validationError = null
        val validKeys = seeds.map { it.itemKey }.toSet()
        selectedMap.keys.toList().forEach { if (it !in validKeys) selectedMap.remove(it) }
        mandatoryMap.keys.toList().forEach { if (it !in validKeys) mandatoryMap.remove(it) }
        amountInputMap.keys.toList().forEach { if (it !in validKeys) amountInputMap.remove(it) }

        seeds.forEach { seed ->
            val existsInTarget = seed.itemKey in targetExistingByKey
            val hasSuggested = seed.suggestedLimitPaise > 0L
            selectedMap[seed.itemKey] = hasSuggested && (!existsInTarget || overwriteExisting)
            mandatoryMap[seed.itemKey] = seed.defaultMandatory
            amountInputMap[seed.itemKey] = formatPaiseForInput(seed.suggestedLimitPaise)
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
    val extraRecurringAvailable = remember(activeRecurringSeeds, monthlyBudgets, selectedSourceMonth) {
        val existingSourceKeys = monthlyBudgets
            .filter { it.monthKey == selectedSourceMonth }
            .map { budgetSeedItemKey(it.categoryEnum, it.title) }
            .toSet()
        activeRecurringSeeds.count { it.itemKey !in existingSourceKeys }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 710.dp)
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
                            text = "Copies every item as-is with Paid status reset to Unpaid (₹0). Add, adjust, or remove anytime.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }

                // COPY TO (Target Month) Picker — always visible so user can copy into Current OR Next Month cleanly!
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
                                onClick = { selectedTargetMonth = m },
                                label = { Text(label) },
                                modifier = Modifier.testTag("copy_budget_target_$m")
                            )
                        }
                    }
                }

                // COPY FROM (Source Type + Source Month)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                                else -> mode.label
                            }
                            FilterChip(
                                selected = selectedMode == mode,
                                onClick = { selectedMode = mode },
                                label = { Text(label) },
                                modifier = Modifier.testTag("budget_ref_mode_${mode.name.lowercase()}")
                            )
                        }
                    }

                    if (selectedMode == BudgetReferenceSource.PREVIOUS_BUDGETS && candidateSourceMonths.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(candidateSourceMonths, key = { "from_$it" }) { m ->
                                val count = monthlyBudgets.count { it.monthKey == m }
                                val label = when {
                                    m == prevOfTarget && count > 0 -> "Last Month ($m • $count)"
                                    m == prevOfTarget -> "Last Month ($m)"
                                    count > 0 -> "$m ($count)"
                                    else -> m
                                }
                                FilterChip(
                                    selected = selectedSourceMonth == m,
                                    onClick = { selectedSourceMonth = m },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("copy_budget_source_$m")
                                )
                            }
                        }
                        if (extraRecurringAvailable > 0) {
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

                // Live Planned Totals Strip (Mandatory vs Optional vs Total)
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

                // Replace/Update toggle whenever target month already has matching items
                if (existingOverlapCount > 0) {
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

                // Inline Quick-Add new budget line item right inside the Copy sheet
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
                                                sourceNote = "Added for $selectedTargetMonth • Unpaid"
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

                HorizontalDivider()

                // Editable Line-Item Checklist: Include + Mandatory/Optional + Inline Editable Amount (-500 / ₹ / +500)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 120.dp, max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(seeds, key = { it.itemKey }) { seed ->
                        val exists = targetExistingByKey[seed.itemKey]
                        val editable = exists == null || overwriteExisting
                        val checked = selectedMap[seed.itemKey] == true
                        val isMandatory = mandatoryMap[seed.itemKey] ?: true
                        val amtText = amountInputMap[seed.itemKey].orEmpty()

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (checked) {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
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

                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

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
