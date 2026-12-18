package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.BillFrequency
import com.example.data.BudgetPeriod
import com.example.data.BudgetReminderHelper
import com.example.data.LedgerCategory
import com.example.data.MonthlyBudget
import com.example.data.OccasionType
import com.example.domain.ContraPaiseEngine

/**
 * Unified Create / Edit Budget Dialog supporting:
 *  - Monthly Category Budgets (for any selected YYYY-MM month)
 *  - Weekly Category Budgets (ISO week key)
 *  - Occasion / Event Budgets (Marriage, Trip, Festival, Home Function, Custom)
 *  - Optional Due Date & Payment Reminder (on or N days before due date)
 */
@OptIn(ExperimentalLayoutApi::class)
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
        weekKey: String?,
        dueDayOfMonth: Int?,
        weeklyDays: List<Int>,
        reminderEnabled: Boolean,
        reminderDaysBefore: Int,
        mandatory: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val categories = remember { LedgerCategory.entries.filter { it.budgetEligible } }
    val occasionOptions = remember { OccasionType.entries.filter { it != OccasionType.NONE } }
    val currentWeek = remember { BillFrequency.currentWeekKey() }
    val reminderLeadOptions = remember { listOf(0, 1, 2, 3, 5) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Granted or denied — in-app & calendar reminders remain active either way */ }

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
    var reminderEnabled by remember(existingBudget?.id) {
        mutableStateOf(existingBudget?.reminderEnabled ?: false)
    }
    var dueDayInput by remember(existingBudget?.id) {
        mutableStateOf(existingBudget?.dueDayOfMonth?.toString() ?: "")
    }
    var selectedWeeklyDays by remember(existingBudget?.id, initialPeriod) {
        mutableStateOf(
            if (existingBudget != null && existingBudget.budgetPeriodEnum == BudgetPeriod.WEEKLY) {
                existingBudget.effectiveWeeklyDays
            } else {
                listOf(BillFrequency.todayWeekdayOneToSeven())
            }
        )
    }
    var reminderDaysBefore by remember(existingBudget?.id) {
        mutableIntStateOf((existingBudget?.reminderDaysBefore ?: 2).coerceIn(0, 14))
    }
    var isMandatory by remember(existingBudget?.id) {
        mutableStateOf(existingBudget?.mandatory ?: true)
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                    Text(
                        text = "Expense / Due Days (tap multiple, e.g. Mon, Wed, Sat):",
                        style = MaterialTheme.typography.labelMedium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        (1..7).forEach { day ->
                            val isSelected = day in selectedWeeklyDays
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedWeeklyDays = if (isSelected) {
                                        if (selectedWeeklyDays.size > 1) {
                                            selectedWeeklyDays - day
                                        } else {
                                            selectedWeeklyDays
                                        }
                                    } else {
                                        (selectedWeeklyDays + day).distinct().sorted()
                                    }
                                },
                                label = { Text(BillFrequency.weekdayShortLabel(day)) },
                                modifier = Modifier.testTag("budget_weekday_$day")
                            )
                        }
                    }
                    Text(
                        text = "Selected: ${BillFrequency.formatWeeklyDaysLabel(selectedWeeklyDays)} (${selectedWeeklyDays.size}×/week)",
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
                        label = { Text("Occasion Name (e.g. Sister's Marriage, Ooty Trip)") },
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

                if (period == BudgetPeriod.MONTHLY) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Budget Item Name (optional, e.g. Rent, EB Bill)") },
                        placeholder = { Text(selectedCategory.displayName) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("monthly_budget_title_input")
                    )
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

                // Mandatory vs Optional Expense Priority Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Priority:",
                        style = MaterialTheme.typography.labelMedium
                    )
                    FilterChip(
                        selected = isMandatory,
                        onClick = { isMandatory = true },
                        label = { Text("Mandatory") },
                        modifier = Modifier.testTag("budget_priority_mandatory")
                    )
                    FilterChip(
                        selected = !isMandatory,
                        onClick = { isMandatory = false },
                        label = { Text("Optional") },
                        modifier = Modifier.testTag("budget_priority_optional")
                    )
                }

                // Due-Date Payment Reminder Section
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Payment Due Reminder",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = "Alert on or before due date",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = reminderEnabled,
                                onCheckedChange = { enabled ->
                                    reminderEnabled = enabled
                                    if (enabled && dueDayInput.isBlank()) {
                                        dueDayInput = "5"
                                    }
                                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        !BudgetReminderHelper.hasNotificationPermission(context)
                                    ) {
                                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                modifier = Modifier.testTag("budget_reminder_switch")
                            )
                        }

                        if (reminderEnabled) {
                            if (period != BudgetPeriod.WEEKLY) {
                                OutlinedTextField(
                                    value = dueDayInput,
                                    onValueChange = { dueDayInput = it.filter(Char::isDigit).take(2) },
                                    label = { Text("Due Day of Month (1–31)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("budget_due_day_input")
                                )
                            } else {
                                Text(
                                    text = "Due days: ${BillFrequency.formatWeeklyDaysLabel(selectedWeeklyDays)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = "Remind me:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(reminderLeadOptions) { days ->
                                    val label = if (days == 0) "On due day" else "${days}d before"
                                    FilterChip(
                                        selected = reminderDaysBefore == days,
                                        onClick = { reminderDaysBefore = days },
                                        label = { Text(label) },
                                        modifier = Modifier.testTag("budget_remind_days_$days")
                                    )
                                }
                            }
                        }
                    }
                }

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
                    val parsedDueDay = if (period == BudgetPeriod.WEEKLY) {
                        selectedWeeklyDays.firstOrNull()
                    } else {
                        dueDayInput.toIntOrNull()
                    }
                    when {
                        paise == null || paise <= 0L -> error = "Enter a valid positive INR limit"
                        period == BudgetPeriod.OCCASION && titleInput.isBlank() -> error = "Enter an occasion name"
                        period != BudgetPeriod.WEEKLY && reminderEnabled && (parsedDueDay == null || parsedDueDay !in 1..31) ->
                            error = "Enter a valid due day between 1 and 31"
                        else -> onSave(
                            existingBudget?.id,
                            if (period == BudgetPeriod.OCCASION) LedgerCategory.OTHER else selectedCategory,
                            paise,
                            threshold.toInt(),
                            targetMonth,
                            period,
                            if (period == BudgetPeriod.OCCASION) occasionType else OccasionType.NONE,
                            when (period) {
                                BudgetPeriod.OCCASION -> titleInput.trim()
                                BudgetPeriod.MONTHLY -> titleInput.trim().takeIf { it.isNotBlank() }
                                BudgetPeriod.WEEKLY -> existingBudget?.title
                            },
                            if (period == BudgetPeriod.WEEKLY) (existingBudget?.weekKey ?: currentWeek) else null,
                            if (period == BudgetPeriod.WEEKLY) {
                                selectedWeeklyDays.firstOrNull()
                            } else if (reminderEnabled) {
                                parsedDueDay
                            } else {
                                parsedDueDay?.takeIf { it in 1..31 }
                            },
                            if (period == BudgetPeriod.WEEKLY) selectedWeeklyDays else emptyList(),
                            reminderEnabled,
                            reminderDaysBefore,
                            isMandatory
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
