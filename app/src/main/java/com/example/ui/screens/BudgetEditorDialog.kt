package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.BillFrequency
import com.example.data.BudgetPeriod
import com.example.data.LedgerCategory
import com.example.data.MonthlyBudget
import com.example.data.OccasionType
import com.example.domain.ContraPaiseEngine

/**
 * Unified Create / Edit Budget Dialog supporting:
 *  - Monthly Category Budgets (for any selected YYYY-MM month)
 *  - Weekly Category Budgets (ISO week key)
 *  - Occasion / Event Budgets (Marriage, Trip, Festival, Home Function, Custom)
 */
@Composable
fun BudgetEditorDialog(
    existingBudget: MonthlyBudget? = null,
    initialPeriod: BudgetPeriod = BudgetPeriod.MONTHLY,
    initialOccasion: OccasionType = OccasionType.MARRIAGE,
    selectedMonthKey: String,
    availableMonths: List<String>,
    onDismiss: () -> Unit,
    onSave: (
        budgetId: String?,
        category: LedgerCategory,
        limitPaise: Long,
        thresholdPct: Int,
        monthKey: String,
        period: BudgetPeriod,
        occasionType: OccasionType,
        title: String?,
        weekKey: String?
    ) -> Unit
) {
    val categories = remember { LedgerCategory.entries.filter { it.budgetEligible } }
    val occasionOptions = remember { OccasionType.entries.filter { it != OccasionType.NONE } }
    val currentWeek = remember { BillFrequency.currentWeekKey() }

    val isEditing = existingBudget != null

    var period by remember(existingBudget?.id, initialPeriod) {
        mutableStateOf(existingBudget?.budgetPeriodEnum ?: initialPeriod)
    }
    var occasionType by remember(existingBudget?.id, initialOccasion) {
        mutableStateOf(
            if (existingBudget != null && existingBudget.occasionTypeEnum != OccasionType.NONE) {
                existingBudget.occasionTypeEnum
            } else {
                initialOccasion
            }
        )
    }
    var titleInput by remember(existingBudget?.id, initialOccasion) {
        mutableStateOf(
            existingBudget?.title
                ?: if (initialPeriod == BudgetPeriod.OCCASION) initialOccasion.defaultTitle else ""
        )
    }
    var selectedCategory by remember(existingBudget?.id) {
        mutableStateOf(
            existingBudget?.categoryEnum
                ?: if (initialPeriod == BudgetPeriod.OCCASION) LedgerCategory.OTHER else LedgerCategory.GROCERIES
        )
    }
    var targetMonth by remember(existingBudget?.id, selectedMonthKey) {
        mutableStateOf(existingBudget?.monthKey?.takeIf { it.isNotBlank() } ?: selectedMonthKey)
    }
    var limitInput by remember(existingBudget?.id) {
        mutableStateOf(
            if (existingBudget != null) {
                val r = existingBudget.limitPaise / 100L
                val p = existingBudget.limitPaise % 100L
                if (p == 0L) r.toString() else "$r.${p.toString().padStart(2, '0')}"
            } else if (initialPeriod == BudgetPeriod.OCCASION) {
                "50000"
            } else if (initialPeriod == BudgetPeriod.WEEKLY) {
                "2500"
            } else {
                "8000"
            }
        )
    }
    var threshold by remember(existingBudget?.id) {
        mutableFloatStateOf((existingBudget?.alertThresholdPct ?: 80).toFloat())
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    isEditing -> "Edit Budget"
                    period == BudgetPeriod.WEEKLY -> "Set Weekly Budget"
                    period == BudgetPeriod.OCCASION -> "Set Occasion / Event Budget"
                    else -> "Set Monthly Budget"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!isEditing) {
                    Text("Budget Type", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(BudgetPeriod.entries) { p ->
                            FilterChip(
                                selected = period == p,
                                onClick = {
                                    period = p
                                    if (p == BudgetPeriod.OCCASION && titleInput.isBlank()) {
                                        titleInput = occasionType.defaultTitle
                                    }
                                },
                                label = { Text(p.displayName) },
                                modifier = Modifier.testTag("budget_period_chip_${p.name.lowercase()}")
                            )
                        }
                    }
                }

                if (period == BudgetPeriod.MONTHLY && !isEditing) {
                    Text("Month", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(availableMonths) { m ->
                            FilterChip(
                                selected = targetMonth == m,
                                onClick = { targetMonth = m },
                                label = { Text(m) }
                            )
                        }
                    }
                }

                if (period == BudgetPeriod.WEEKLY) {
                    Text(
                        text = "Applies to ISO Week $currentWeek",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (period == BudgetPeriod.OCCASION) {
                    Text("Occasion Type", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(occasionOptions) { occ ->
                            FilterChip(
                                selected = occasionType == occ,
                                onClick = {
                                    occasionType = occ
                                    if (titleInput.isBlank() || occasionOptions.any { it.defaultTitle == titleInput }) {
                                        titleInput = occ.defaultTitle
                                    }
                                },
                                label = { Text(occ.displayName) },
                                modifier = Modifier.testTag("occasion_chip_${occ.name.lowercase()}")
                            )
                        }
                    }
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Occasion Name (e.g. Sister's Marriage, Ooty Trip, Diwali)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("occasion_title_input")
                    )
                }

                if (period != BudgetPeriod.OCCASION && !isEditing) {
                    Text("Category", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(categories) { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat.displayName) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = limitInput,
                    onValueChange = { limitInput = it },
                    label = {
                        Text(
                            when (period) {
                                BudgetPeriod.WEEKLY -> "Weekly Limit (INR)"
                                BudgetPeriod.OCCASION -> "Total Event Budget (INR)"
                                BudgetPeriod.MONTHLY -> "Monthly Limit (INR)"
                            }
                        )
                    },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("budget_limit_input")
                )

                Text(
                    "Safe Warning Threshold: ${threshold.toInt()}%",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = threshold,
                    onValueChange = { threshold = it },
                    valueRange = 50f..95f
                )
                if (error != null) {
                    Text(
                        text = error!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val paise = ContraPaiseEngine.parseInrToPaise(limitInput)
                    when {
                        paise == null || paise <= 0L -> error = "Enter a valid positive INR limit"
                        period == BudgetPeriod.OCCASION && titleInput.isBlank() -> error = "Enter an occasion name"
                        else -> onSave(
                            existingBudget?.id,
                            if (period == BudgetPeriod.OCCASION) LedgerCategory.OTHER else selectedCategory,
                            paise,
                            threshold.toInt(),
                            targetMonth,
                            period,
                            if (period == BudgetPeriod.OCCASION) occasionType else OccasionType.NONE,
                            if (period == BudgetPeriod.OCCASION) titleInput.trim() else existingBudget?.title,
                            if (period == BudgetPeriod.WEEKLY) (existingBudget?.weekKey ?: currentWeek) else null
                        )
                    }
                },
                modifier = Modifier.testTag("save_budget_button")
            ) {
                Text(if (isEditing) "Update Budget" else "Save Budget")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
