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
    PREVIOUS_BUDGETS("Last / Prior Budget"),
    RECURRING_REFERENCE("Recurring Bills Ref"),
    ALL_CATEGORIES("All Categories")
}

private data class ReferenceBudgetSeed(
    val category: LedgerCategory,
    val title: String?,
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

private fun formatPaiseForInput(paise: Long): String {
    if (paise <= 0L) return ""
    val rupees = paise / 100L
    val rem = paise % 100L
    return if (rem == 0L) rupees.toString() else "$rupees.${rem.toString().padStart(2, '0')}"
}

/**
 * Smart Monthly Budget Reference & Planner Dialog:
 *  - NEVER copies paid details, paid status, or spent history — every budget created starts clean at ₹0 spent!
 *  - Lets users copy existing budgets from last month / any earlier month, OR reuse saved Recurring Bills
 *    as a monthly reference (no need to re-upload an Excel/CSV template every month!), OR plan all categories
 *    even if no budget amount was added previously.
 *  - Inline editable INR budget amount with -500 / +500 quick steppers to increase or decrease limits freely.
 *  - Per-item Include checkbox AND Mandatory / Optional toggle so the user decides which expenses are mandatory.
 */
@Composable
fun CopyMonthlyBudgetDialog(
    targetMonthKey: String,
    allBudgets: List<MonthlyBudget>,
    recurringBills: List<RecurringBill>,
    onDismiss: () -> Unit,
    onSavePlannedBudgets: (
        targetMonthKey: String,
        items: List<PlannedMonthlyBudgetItem>,
        overwriteExisting: Boolean
    ) -> Unit,
    onSwitchToMonth: (String) -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val prevMonthKey = remember(targetMonthKey) { shiftMonthKey(targetMonthKey, -1) }
    val nextMonthKey = remember(targetMonthKey) { shiftMonthKey(targetMonthKey, 1) }

    val monthlyBudgets = remember(allBudgets) {
        allBudgets.filter { it.budgetPeriodEnum == BudgetPeriod.MONTHLY }
    }
    val targetExistingByCat = remember(monthlyBudgets, targetMonthKey) {
        monthlyBudgets.filter { it.monthKey == targetMonthKey }.associateBy { it.categoryEnum }
    }
    val monthsWithBudgets = remember(monthlyBudgets, targetMonthKey) {
        monthlyBudgets
            .map { it.monthKey }
            .filter { it != targetMonthKey }
            .distinct()
            .sortedDescending()
    }
    val candidateSourceMonths = remember(prevMonthKey, monthsWithBudgets) {
        buildList {
            if (prevMonthKey in monthsWithBudgets) add(prevMonthKey)
            addAll(monthsWithBudgets)
            if (prevMonthKey !in monthsWithBudgets) add(prevMonthKey)
        }.distinct()
    }
    val defaultSourceMonth = remember(prevMonthKey, monthsWithBudgets) {
        when {
            prevMonthKey in monthsWithBudgets -> prevMonthKey
            monthsWithBudgets.isNotEmpty() -> monthsWithBudgets.firstOrNull { it < targetMonthKey } ?: monthsWithBudgets.first()
            else -> prevMonthKey
        }
    }

    // Active recurring bills aggregated purely by BUDGETED amount (NEVER lastPaidMonthKey / lastActualPaidPaise!)
    val recurringByCat = remember(recurringBills) {
        recurringBills
            .filter { it.active && it.categoryEnum.budgetEligible && it.amountPaise > 0L }
            .groupBy { it.categoryEnum }
            .mapValues { (cat, bills) ->
                val sum = bills.sumOf { it.amountPaise }
                val firstDue = bills.firstOrNull { it.dueDayOfMonth in 1..31 }
                ReferenceBudgetSeed(
                    category = cat,
                    title = null,
                    suggestedLimitPaise = sum,
                    defaultMandatory = true,
                    alertThresholdPct = 80,
                    dueDayOfMonth = firstDue?.dueDayOfMonth,
                    reminderEnabled = firstDue?.reminderEnabled ?: false,
                    reminderDaysBefore = firstDue?.reminderDaysBefore ?: 2,
                    sourceNote = "${bills.size} recurring bill(s) reference"
                )
            }
    }

    val defaultMode = remember(monthsWithBudgets, recurringByCat) {
        when {
            monthsWithBudgets.isNotEmpty() -> BudgetReferenceSource.PREVIOUS_BUDGETS
            recurringByCat.isNotEmpty() -> BudgetReferenceSource.RECURRING_REFERENCE
            else -> BudgetReferenceSource.ALL_CATEGORIES
        }
    }

    var selectedMode by remember(targetMonthKey) { mutableStateOf(defaultMode) }
    var selectedSourceMonth by remember(targetMonthKey) { mutableStateOf(defaultSourceMonth) }
    var overwriteExisting by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val latestExistingBudgetByCat = remember(monthlyBudgets, targetMonthKey) {
        monthlyBudgets
            .filter { it.monthKey != targetMonthKey }
            .sortedByDescending { it.monthKey }
            .groupBy { it.categoryEnum }
            .mapValues { (_, list) -> list.first() }
    }

    // Build clean reference seeds (NEVER copies paid details!)
    val seeds: List<ReferenceBudgetSeed> = remember(
        selectedMode,
        selectedSourceMonth,
        monthlyBudgets,
        recurringByCat,
        latestExistingBudgetByCat
    ) {
        val allBudgetCategories = LedgerCategory.entries.filter { it.budgetEligible }
        when (selectedMode) {
            BudgetReferenceSource.PREVIOUS_BUDGETS -> {
                val fromMonth = monthlyBudgets
                    .filter { it.monthKey == selectedSourceMonth }
                    .associateBy { it.categoryEnum }
                if (fromMonth.isNotEmpty()) {
                    val primary = fromMonth.values
                        .sortedBy { it.displayTitle.lowercase(Locale.US) }
                        .map { b ->
                            ReferenceBudgetSeed(
                                category = b.categoryEnum,
                                title = b.title,
                                suggestedLimitPaise = b.limitPaise,
                                defaultMandatory = b.mandatory,
                                alertThresholdPct = b.alertThresholdPct,
                                dueDayOfMonth = b.dueDayOfMonth,
                                reminderEnabled = b.reminderEnabled,
                                reminderDaysBefore = b.reminderDaysBefore,
                                sourceNote = "Budget from $selectedSourceMonth (₹0 spent)"
                            )
                        }
                    // Also append remaining categories (unchecked by default) so user can add new items anytime
                    val extras = allBudgetCategories
                        .filter { it !in fromMonth }
                        .map { cat ->
                            val rec = recurringByCat[cat]
                            ReferenceBudgetSeed(
                                category = cat,
                                title = null,
                                suggestedLimitPaise = rec?.suggestedLimitPaise ?: 0L,
                                defaultMandatory = false,
                                alertThresholdPct = 80,
                                dueDayOfMonth = rec?.dueDayOfMonth,
                                reminderEnabled = rec?.reminderEnabled ?: false,
                                reminderDaysBefore = rec?.reminderDaysBefore ?: 2,
                                sourceNote = rec?.sourceNote ?: "Not in $selectedSourceMonth — enter amount to add"
                            )
                        }
                    primary + extras
                } else {
                    // Even if selected source month had no saved budget amounts, still let user plan from all categories + recurring refs!
                    allBudgetCategories.map { cat ->
                        val fallbackBudget = latestExistingBudgetByCat[cat]
                        val rec = recurringByCat[cat]
                        ReferenceBudgetSeed(
                            category = cat,
                            title = fallbackBudget?.title,
                            suggestedLimitPaise = fallbackBudget?.limitPaise ?: rec?.suggestedLimitPaise ?: 0L,
                            defaultMandatory = fallbackBudget?.mandatory ?: (rec != null),
                            alertThresholdPct = fallbackBudget?.alertThresholdPct ?: 80,
                            dueDayOfMonth = fallbackBudget?.dueDayOfMonth ?: rec?.dueDayOfMonth,
                            reminderEnabled = fallbackBudget?.reminderEnabled ?: (rec?.reminderEnabled ?: false),
                            reminderDaysBefore = fallbackBudget?.reminderDaysBefore ?: (rec?.reminderDaysBefore ?: 2),
                            sourceNote = when {
                                fallbackBudget != null -> "Ref from ${fallbackBudget.monthKey} budget"
                                rec != null -> rec.sourceNote
                                else -> "No prior budget — enter amount"
                            }
                        )
                    }
                }
            }
            BudgetReferenceSource.RECURRING_REFERENCE -> {
                val primary = recurringByCat.values.sortedByDescending { it.suggestedLimitPaise }
                val extras = allBudgetCategories
                    .filter { it !in recurringByCat }
                    .map { cat ->
                        val fallbackBudget = latestExistingBudgetByCat[cat]
                        ReferenceBudgetSeed(
                            category = cat,
                            title = fallbackBudget?.title,
                            suggestedLimitPaise = fallbackBudget?.limitPaise ?: 0L,
                            defaultMandatory = false,
                            alertThresholdPct = fallbackBudget?.alertThresholdPct ?: 80,
                            dueDayOfMonth = fallbackBudget?.dueDayOfMonth,
                            reminderEnabled = fallbackBudget?.reminderEnabled ?: false,
                            reminderDaysBefore = fallbackBudget?.reminderDaysBefore ?: 2,
                            sourceNote = fallbackBudget?.let { "Ref from ${it.monthKey} budget" } ?: "Optional — enter amount"
                        )
                    }
                primary + extras
            }
            BudgetReferenceSource.ALL_CATEGORIES -> {
                allBudgetCategories.map { cat ->
                    val fallbackBudget = latestExistingBudgetByCat[cat]
                    val rec = recurringByCat[cat]
                    ReferenceBudgetSeed(
                        category = cat,
                        title = fallbackBudget?.title,
                        suggestedLimitPaise = fallbackBudget?.limitPaise ?: rec?.suggestedLimitPaise ?: 0L,
                        defaultMandatory = fallbackBudget?.mandatory ?: (cat in setOf(
                            LedgerCategory.GROCERIES,
                            LedgerCategory.UTILITIES,
                            LedgerCategory.EMIS,
                            LedgerCategory.BROADBAND_MOBILE
                        )),
                        alertThresholdPct = fallbackBudget?.alertThresholdPct ?: 80,
                        dueDayOfMonth = fallbackBudget?.dueDayOfMonth ?: rec?.dueDayOfMonth,
                        reminderEnabled = fallbackBudget?.reminderEnabled ?: (rec?.reminderEnabled ?: false),
                        reminderDaysBefore = fallbackBudget?.reminderDaysBefore ?: (rec?.reminderDaysBefore ?: 2),
                        sourceNote = when {
                            fallbackBudget != null -> "Ref from ${fallbackBudget.monthKey} budget"
                            rec != null -> rec.sourceNote
                            else -> "Enter budget amount"
                        }
                    )
                }
            }
        }
    }

    val selectedMap = remember { mutableStateMapOf<LedgerCategory, Boolean>() }
    val mandatoryMap = remember { mutableStateMapOf<LedgerCategory, Boolean>() }
    val amountInputMap = remember { mutableStateMapOf<LedgerCategory, String>() }

    LaunchedEffect(selectedMode, selectedSourceMonth, seeds, targetExistingByCat, overwriteExisting) {
        validationError = null
        selectedMap.clear()
        mandatoryMap.clear()
        amountInputMap.clear()
        seeds.forEach { seed ->
            val existsInTarget = seed.category in targetExistingByCat
            val hasSuggested = seed.suggestedLimitPaise > 0L
            selectedMap[seed.category] = hasSuggested && (!existsInTarget || overwriteExisting)
            mandatoryMap[seed.category] = seed.defaultMandatory
            amountInputMap[seed.category] = formatPaiseForInput(seed.suggestedLimitPaise)
        }
    }

    val chosenItems: List<PlannedMonthlyBudgetItem> = seeds.mapNotNull { seed ->
        if (selectedMap[seed.category] != true) return@mapNotNull null
        val parsed = ContraPaiseEngine.parseInrToPaise(amountInputMap[seed.category].orEmpty()) ?: 0L
        if (parsed <= 0L) return@mapNotNull null
        PlannedMonthlyBudgetItem(
            category = seed.category,
            title = seed.title,
            limitPaise = parsed,
            mandatory = mandatoryMap[seed.category] ?: true,
            alertThresholdPct = seed.alertThresholdPct,
            dueDayOfMonth = seed.dueDayOfMonth,
            reminderEnabled = seed.reminderEnabled,
            reminderDaysBefore = seed.reminderDaysBefore
        )
    }

    val selectedCount = seeds.count { selectedMap[it.category] == true }
    val mandatoryTotalPaise = chosenItems.filter { it.mandatory }.sumOf { it.limitPaise }
    val optionalTotalPaise = chosenItems.filter { !it.mandatory }.sumOf { it.limitPaise }
    val grandTotalPaise = mandatoryTotalPaise + optionalTotalPaise
    val canPlanNextMonth = targetExistingByCat.isNotEmpty()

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
                .heightIn(max = 680.dp)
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
                            text = "Plan Budget for $targetMonthKey",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Copies budget limits only (never paid/spent details). Adjust amounts & mark Mandatory.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }

                // Reference Source Selector (use prior budgets, recurring bills reference, or all categories)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(BudgetReferenceSource.entries) { mode ->
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("budget_ref_mode_${mode.name.lowercase()}")
                        )
                    }
                }

                // Source Month Picker when in PREVIOUS_BUDGETS mode
                if (selectedMode == BudgetReferenceSource.PREVIOUS_BUDGETS && candidateSourceMonths.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(candidateSourceMonths, key = { it }) { m ->
                            val count = monthlyBudgets.count { it.monthKey == m }
                            val label = when {
                                m == prevMonthKey && count > 0 -> "Last Month ($m • $count)"
                                m == prevMonthKey -> "Last Month ($m)"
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
                            Text("Planned Total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(
                                text = ContraPaiseEngine.formatInr(grandTotalPaise),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                color = tokens.receivableAccent
                            )
                        }
                    }
                }

                // Overwrite toggle if target month already has budgets
                if (targetExistingByCat.isNotEmpty()) {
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
                                    text = "Update existing $targetMonthKey budgets",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (overwriteExisting) "Will update limits & mandatory flags" else "Existing categories skipped safely",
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

                HorizontalDivider()

                // Editable Checklist: Include + Mandatory/Optional + Inline Editable Amount (-500 / ₹ input / +500)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 120.dp, max = 310.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(seeds, key = { it.category.name }) { seed ->
                        val exists = targetExistingByCat[seed.category]
                        val editable = exists == null || overwriteExisting
                        val checked = selectedMap[seed.category] == true
                        val isMandatory = mandatoryMap[seed.category] ?: true
                        val amtText = amountInputMap[seed.category].orEmpty()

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
                                            selectedMap[seed.category] = nowChecked
                                            if (nowChecked && amtText.isBlank()) {
                                                amountInputMap[seed.category] = "1000"
                                            }
                                            validationError = null
                                        },
                                        modifier = Modifier.testTag("plan_budget_check_${seed.category.name.lowercase()}")
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = seed.title?.takeIf { it.isNotBlank() } ?: seed.category.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = when {
                                                exists != null && !overwriteExisting -> "Already in $targetMonthKey (${ContraPaiseEngine.formatInr(exists.limitPaise)})"
                                                exists != null -> "Will update from ${ContraPaiseEngine.formatInr(exists.limitPaise)}"
                                                else -> seed.sourceNote
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (exists == null) tokens.receivableAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FilterChip(
                                        selected = isMandatory,
                                        enabled = editable,
                                        onClick = { mandatoryMap[seed.category] = !isMandatory },
                                        label = {
                                            Text(
                                                text = if (isMandatory) "Mandatory" else "Optional",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        modifier = Modifier.testTag("plan_budget_mandatory_${seed.category.name.lowercase()}")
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
                                                amountInputMap[seed.category] = formatPaiseForInput(next)
                                                selectedMap[seed.category] = true
                                                validationError = null
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Default.Remove, contentDescription = "Decrease ${seed.category.displayName} budget")
                                        }
                                        OutlinedTextField(
                                            value = amtText,
                                            onValueChange = { raw ->
                                                val cleaned = raw.filter { it.isDigit() || it == '.' }
                                                amountInputMap[seed.category] = cleaned
                                                val p = ContraPaiseEngine.parseInrToPaise(cleaned) ?: 0L
                                                if (p > 0L) selectedMap[seed.category] = true
                                                validationError = null
                                            },
                                            prefix = { Text("₹") },
                                            placeholder = { Text("Enter amount") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("plan_budget_amount_${seed.category.name.lowercase()}")
                                        )
                                        IconButton(
                                            onClick = {
                                                val curr = ContraPaiseEngine.parseInrToPaise(amtText) ?: 0L
                                                val next = curr + 50_000L
                                                amountInputMap[seed.category] = formatPaiseForInput(next)
                                                selectedMap[seed.category] = true
                                                validationError = null
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = "Increase ${seed.category.displayName} budget")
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

                if (canPlanNextMonth) {
                    TextButton(
                        onClick = { onSwitchToMonth(nextMonthKey) },
                        modifier = Modifier
                            .align(Alignment.End)
                            .testTag("switch_to_next_month_plan_button")
                    ) {
                        Text("Switch to Plan Next Month ($nextMonthKey) →")
                    }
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
                                validationError = "Select at least one expense category to budget."
                            } else if (chosenItems.size < selectedCount) {
                                validationError = "Enter a valid positive ₹ amount for every checked category."
                            } else {
                                onSavePlannedBudgets(targetMonthKey, chosenItems, overwriteExisting)
                            }
                        },
                        enabled = selectedCount > 0,
                        modifier = Modifier
                            .weight(1.6f)
                            .height(48.dp)
                            .testTag("confirm_copy_last_month_budget_button")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save ${chosenItems.size} Budget(s)")
                    }
                }
            }
        }
    }
}
