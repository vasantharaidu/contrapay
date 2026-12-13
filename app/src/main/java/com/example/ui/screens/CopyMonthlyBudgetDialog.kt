package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.BudgetPeriod
import com.example.data.EntryType
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import com.example.data.MonthlyBudget
import com.example.domain.ContraPaiseEngine
import com.example.ui.theme.LocalContraSurfaceTokens
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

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

@Composable
fun CopyMonthlyBudgetDialog(
    targetMonthKey: String,
    allBudgets: List<MonthlyBudget>,
    allEntries: List<LedgerEntry>,
    onDismiss: () -> Unit,
    onCopyBudgets: (sourceMonthKey: String, targetMonthKey: String, selectedCategories: Set<String>, overwriteExisting: Boolean) -> Unit,
    onCopyFromSpend: (sourceMonthKey: String, targetMonthKey: String, categoryAmountsPaise: Map<LedgerCategory, Long>, overwriteExisting: Boolean) -> Unit,
    onSwitchToMonth: (String) -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val prevMonthKey = remember(targetMonthKey) { shiftMonthKey(targetMonthKey, -1) }
    val nextMonthKey = remember(targetMonthKey) { shiftMonthKey(targetMonthKey, 1) }

    val monthlyBudgets = remember(allBudgets) {
        allBudgets.filter { it.budgetPeriodEnum == BudgetPeriod.MONTHLY }
    }
    val targetExistingByCat = remember(monthlyBudgets, targetMonthKey) {
        monthlyBudgets.filter { it.monthKey == targetMonthKey }.associateBy { it.category }
    }
    val monthsWithBudgets = remember(monthlyBudgets, targetMonthKey) {
        monthlyBudgets
            .map { it.monthKey }
            .filter { it != targetMonthKey }
            .distinct()
            .sortedDescending()
    }
    val monthFmt = remember { SimpleDateFormat("yyyy-MM", Locale.US) }
    val monthsWithExpenses = remember(allEntries, targetMonthKey) {
        allEntries
            .filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU && it.categoryEnum.budgetEligible }
            .map { monthFmt.format(Date(it.entryDateMillis)) }
            .filter { it != targetMonthKey }
            .distinct()
            .sortedDescending()
    }

    val candidateSourceMonths = remember(prevMonthKey, monthsWithBudgets, monthsWithExpenses) {
        buildList {
            add(prevMonthKey)
            addAll(monthsWithBudgets)
            addAll(monthsWithExpenses)
        }.distinct()
    }

    val defaultSource = remember(prevMonthKey, monthsWithBudgets) {
        when {
            prevMonthKey in monthsWithBudgets -> prevMonthKey
            monthsWithBudgets.isNotEmpty() -> monthsWithBudgets.firstOrNull { it < targetMonthKey } ?: monthsWithBudgets.first()
            else -> prevMonthKey
        }
    }

    var selectedSourceMonth by remember(targetMonthKey) { mutableStateOf(defaultSource) }
    var overwriteExisting by remember { mutableStateOf(false) }

    val sourceBudgets = remember(monthlyBudgets, selectedSourceMonth) {
        monthlyBudgets
            .filter { it.monthKey == selectedSourceMonth }
            .sortedBy { it.displayTitle.lowercase(Locale.US) }
    }

    val sourceSpendByCategory = remember(allEntries, selectedSourceMonth) {
        allEntries
            .filter {
                it.entryTypeEnum == EntryType.DEBIT_SELAVU &&
                    it.categoryEnum.budgetEligible &&
                    monthFmt.format(Date(it.entryDateMillis)) == selectedSourceMonth
            }
            .groupBy { it.categoryEnum }
            .mapValues { (_, list) -> list.sumOf { it.amountPaise } }
            .filterValues { it > 0L }
            .entries
            .sortedByDescending { it.value }
    }

    val selectedBudgetCats = remember { mutableStateMapOf<String, Boolean>() }
    val selectedSpendCats = remember { mutableStateMapOf<LedgerCategory, Boolean>() }

    LaunchedEffect(selectedSourceMonth, sourceBudgets, targetExistingByCat, overwriteExisting) {
        selectedBudgetCats.clear()
        sourceBudgets.forEach { b ->
            val existsInTarget = b.category in targetExistingByCat
            selectedBudgetCats[b.category] = !existsInTarget || overwriteExisting
        }
    }

    LaunchedEffect(selectedSourceMonth, sourceSpendByCategory, targetExistingByCat, overwriteExisting) {
        selectedSpendCats.clear()
        sourceSpendByCategory.forEach { (cat, _) ->
            val existsInTarget = cat.name in targetExistingByCat
            selectedSpendCats[cat] = !existsInTarget || overwriteExisting
        }
    }

    val chosenBudgetCategories = sourceBudgets
        .filter { selectedBudgetCats[it.category] == true }
        .map { it.category }
        .toSet()

    val chosenSpendMap = sourceSpendByCategory
        .filter { selectedSpendCats[it.key] == true }
        .associate { it.key to it.value }

    val canCopyToNextMonth = targetExistingByCat.isNotEmpty()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 620.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Copy Last Month Budget",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Copy budget limits into $targetMonthKey",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }

                // Source Month Picker
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Copy from month:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(candidateSourceMonths, key = { it }) { m ->
                            val count = monthlyBudgets.count { it.monthKey == m }
                            val label = when {
                                m == prevMonthKey && count > 0 -> "Last Month ($m • $count)"
                                m == prevMonthKey -> "Last Month ($m)"
                                count > 0 -> "$m ($count)"
                                else -> "$m (Spend)"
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

                // Overwrite toggle (only relevant if target month already has budgets)
                if (targetExistingByCat.isNotEmpty() && (sourceBudgets.isNotEmpty() || sourceSpendByCategory.isNotEmpty())) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Update existing budgets in $targetMonthKey",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (overwriteExisting) "Existing limits will be updated" else "Existing categories are skipped safely",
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

                when {
                    sourceBudgets.isNotEmpty() -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Budgets in $selectedSourceMonth (${sourceBudgets.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = ContraPaiseEngine.formatInr(sourceBudgets.filter { selectedBudgetCats[it.category] == true }.sumOf { it.limitPaise }),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        HorizontalDivider()
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .heightIn(min = 72.dp, max = 240.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(sourceBudgets, key = { it.id.ifBlank { "${it.monthKey}_${it.category}" } }) { b ->
                                val exists = targetExistingByCat[b.category]
                                val enabled = exists == null || overwriteExisting
                                val checked = selectedBudgetCats[b.category] == true
                                val statusText = when {
                                    exists == null -> "Will copy as new"
                                    overwriteExisting -> "Will update (${ContraPaiseEngine.formatInr(exists.limitPaise)} → ${ContraPaiseEngine.formatInr(b.limitPaise)})"
                                    else -> "Already in $targetMonthKey (skipped)"
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        enabled = enabled,
                                        onCheckedChange = { selectedBudgetCats[b.category] = it }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = b.displayTitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = statusText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (exists == null) tokens.receivableAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = ContraPaiseEngine.formatInr(b.limitPaise),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        )
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) { Text("Cancel") }
                            Button(
                                onClick = {
                                    onCopyBudgets(selectedSourceMonth, targetMonthKey, chosenBudgetCategories, overwriteExisting)
                                },
                                enabled = chosenBudgetCategories.isNotEmpty(),
                                modifier = Modifier
                                    .weight(1.5f)
                                    .height(48.dp)
                                    .testTag("confirm_copy_last_month_budget_button")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy (${chosenBudgetCategories.size})")
                            }
                        }
                    }

                    sourceSpendByCategory.isNotEmpty() -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No saved budgets in $selectedSourceMonth — you can copy your actual category spending from $selectedSourceMonth as $targetMonthKey budgets!",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        HorizontalDivider()
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .heightIn(min = 72.dp, max = 230.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(sourceSpendByCategory, key = { it.key.name }) { (cat, spentPaise) ->
                                val exists = targetExistingByCat[cat.name]
                                val enabled = exists == null || overwriteExisting
                                val checked = selectedSpendCats[cat] == true
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        enabled = enabled,
                                        onCheckedChange = { selectedSpendCats[cat] = it }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cat.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = if (exists == null) "From $selectedSourceMonth spend" else if (overwriteExisting) "Will update limit" else "Already exists (skipped)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = ContraPaiseEngine.formatInr(spentPaise),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        )
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) { Text("Cancel") }
                            Button(
                                onClick = {
                                    onCopyFromSpend(selectedSourceMonth, targetMonthKey, chosenSpendMap, overwriteExisting)
                                },
                                enabled = chosenSpendMap.isNotEmpty(),
                                modifier = Modifier
                                    .weight(1.5f)
                                    .height(48.dp)
                                    .testTag("confirm_copy_spend_budget_button")
                            ) {
                                Text("Create (${chosenSpendMap.size})")
                            }
                        }
                    }

                    else -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "No budgets or expenses found in $selectedSourceMonth",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (canCopyToNextMonth) {
                                        "You already have ${targetExistingByCat.size} budget(s) in $targetMonthKey. You can copy them forward to $nextMonthKey, or switch to $selectedSourceMonth to add past budgets."
                                    } else {
                                        "Create monthly budgets in $targetMonthKey (or $selectedSourceMonth) first — then you can copy them into any future month with one tap."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (canCopyToNextMonth) {
                            Button(
                                onClick = {
                                    onCopyBudgets(
                                        targetMonthKey,
                                        nextMonthKey,
                                        targetExistingByCat.keys,
                                        false
                                    )
                                    onSwitchToMonth(nextMonthKey)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("copy_current_to_next_month_button")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy $targetMonthKey Budgets → $nextMonthKey")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) { Text("Close") }
                            FilledTonalButton(
                                onClick = { onSwitchToMonth(selectedSourceMonth) },
                                modifier = Modifier.weight(1.2f).height(48.dp)
                            ) {
                                Text("View $selectedSourceMonth")
                            }
                        }
                    }
                }
            }
        }
    }
}
