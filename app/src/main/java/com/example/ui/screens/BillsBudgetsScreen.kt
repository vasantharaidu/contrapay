package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.AccountWallet
import com.example.data.BillFrequency
import com.example.data.BudgetPeriod
import com.example.data.BudgetReminderHelper
import com.example.data.DueReminderItem
import com.example.data.LedgerCategory
import com.example.data.MonthlyBudget
import com.example.data.OccasionType
import com.example.data.RecurringBill
import com.example.data.StatementExporter
import com.example.domain.ContraPaiseEngine
import com.example.domain.ParsedRecurringBillRow
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.ui.components.UpiPaymentGuideCard
import com.example.ui.components.categoryIcon
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.viewmodel.CategoryBudgetProgress
import com.example.viewmodel.ContraDashboardData
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun BillsBudgetsScreen(
    data: ContraDashboardData,
    onSaveBudget: (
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
    ) -> Unit,
    onSavePlannedMonthlyBudgets: (
        targetMonthKey: String,
        items: List<PlannedMonthlyBudgetItem>,
        overwriteExisting: Boolean
    ) -> Unit,
    onMarkBudgetPaid: (MonthlyBudget, Long, AccountWallet) -> Unit,
    onAddExpenseForBudget: (MonthlyBudget) -> Unit,
    onDeleteBudget: (String) -> Unit,
    onSaveBill: (
        billId: String?,
        title: String,
        category: LedgerCategory,
        amountPaise: Long,
        dueDay: Int,
        weeklyDays: List<Int>,
        wallet: AccountWallet,
        payeeUpiId: String?,
        frequency: BillFrequency,
        active: Boolean,
        reminderEnabled: Boolean,
        reminderDaysBefore: Int,
        monthKey: String
    ) -> Unit,
    onMarkBillPaid: (RecurringBill, Long) -> Unit,
    onLogDailySpend: (RecurringBill, Long, String?) -> Unit,
    onImportBills: (List<ParsedRecurringBillRow>, AccountWallet, String) -> Unit,
    showImportDialog: Boolean,
    onShowImportDialogChange: (Boolean) -> Unit,
    templateImportState: com.example.viewmodel.TemplateImportUiState,
    onRequestPickTemplateFile: () -> Unit,
    onRequestSaveExcelTemplate: () -> Unit,
    onRequestSaveCsvTemplate: () -> Unit,
    onParseTemplateText: (rawText: String, sourceLabel: String) -> Unit,
    onDeleteBill: (String) -> Unit,
    onOpenCharts: () -> Unit = {},
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalContraSurfaceTokens.current
    val todayWeekday = remember { BillFrequency.todayWeekdayOneToSeven() }
    val currentWeekKey = remember { BillFrequency.currentWeekKey() }

    val dueReminders = remember(data.budgets, data.bills, data.currentMonthKey) {
        BudgetReminderHelper.computeDueReminders(data.budgets, data.bills, data.currentMonthKey)
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val sent = BudgetReminderHelper.postSummaryNotificationIfDue(context, dueReminders)
            onShowMessage(if (sent) "Payment reminder notification sent" else "Notifications enabled for due reminders")
        } else {
            onShowMessage("Notification permission denied — use Calendar alert or in-app reminder banner")
        }
    }

    val availableMonths = remember(data.budgets, data.bills, data.currentMonthKey) {
        val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val generated = (-2..2).map { offset ->
            Calendar.getInstance().apply {
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, offset)
            }.let { fmt.format(it.time) }
        }
        val fromBudgets = data.budgets
            .filter { it.budget.budgetPeriodEnum == BudgetPeriod.MONTHLY }
            .map { it.budget.monthKey }
        val fromBills = data.bills.mapNotNull { it.monthKey?.trim()?.takeIf { m -> m.matches(Regex("^\\d{4}-\\d{2}$")) } }
        (generated + fromBudgets + fromBills + listOf(data.currentMonthKey))
            .distinct()
            .sortedDescending()
    }

    var selectedBudgetTabName by rememberSaveable { mutableStateOf(BudgetPeriod.MONTHLY.name) }
    val selectedBudgetTab = remember(selectedBudgetTabName) {
        BudgetPeriod.entries.firstOrNull { it.name == selectedBudgetTabName } ?: BudgetPeriod.MONTHLY
    }
    var selectedMonthKey by rememberSaveable(data.currentMonthKey) { mutableStateOf(data.currentMonthKey) }

    var showBudgetDialog by remember { mutableStateOf(false) }
    var showCopyBudgetDialog by remember { mutableStateOf(false) }
    var editingBudget by remember { mutableStateOf<MonthlyBudget?>(null) }
    var payingBudgetItem by remember { mutableStateOf<CategoryBudgetProgress?>(null) }
    var dialogInitialOccasion by remember { mutableStateOf(OccasionType.MARRIAGE) }

    var showBillDialog by remember { mutableStateOf(false) }
    var editingBill by remember { mutableStateOf<RecurringBill?>(null) }
    var billPreset by remember { mutableStateOf<RecurringBillPreset?>(null) }
    var payingBill by remember { mutableStateOf<RecurringBill?>(null) }
    var loggingDailyBill by remember { mutableStateOf<RecurringBill?>(null) }

    val filteredBudgets = remember(data.budgets, selectedBudgetTab, selectedMonthKey, currentWeekKey) {
        when (selectedBudgetTab) {
            BudgetPeriod.MONTHLY -> data.budgets.filter {
                it.budget.budgetPeriodEnum == BudgetPeriod.MONTHLY && it.budget.monthKey == selectedMonthKey
            }
            BudgetPeriod.WEEKLY -> data.budgets.filter {
                it.budget.budgetPeriodEnum == BudgetPeriod.WEEKLY
            }
            BudgetPeriod.OCCASION -> data.budgets.filter {
                it.budget.budgetPeriodEnum == BudgetPeriod.OCCASION
            }
        }
    }

    val filteredBills = remember(data.bills, selectedMonthKey, data.currentMonthKey) {
        data.bills.filter { it.belongsToMonth(selectedMonthKey, data.currentMonthKey) }
    }

    val previousMonthKey = remember(selectedMonthKey) { shiftMonthKey(selectedMonthKey, -1) }
    val prevMonthBudgetCount = remember(data.budgets, previousMonthKey) {
        data.budgets.count { it.budget.budgetPeriodEnum == BudgetPeriod.MONTHLY && it.budget.monthKey == previousMonthKey }
    }
    // Most recent other month that has monthly budgets (for helpful badge on Copy Last Month Budget button)
    val repullSourceMonth = remember(data.budgets, selectedMonthKey, previousMonthKey) {
        if (prevMonthBudgetCount > 0) {
            previousMonthKey
        } else {
            data.budgets
                .filter { it.budget.budgetPeriodEnum == BudgetPeriod.MONTHLY && it.budget.monthKey != selectedMonthKey }
                .map { it.budget.monthKey }
                .distinct()
                .sortedDescending()
                .firstOrNull { it < selectedMonthKey }
                ?: data.budgets
                    .filter { it.budget.budgetPeriodEnum == BudgetPeriod.MONTHLY && it.budget.monthKey != selectedMonthKey }
                    .map { it.budget.monthKey }
                    .distinct()
                    .sortedDescending()
                    .firstOrNull()
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "bills_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Bills & Budgets", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "Monthly, weekly, daily & occasion budgets + recurring payments",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onOpenCharts,
                    modifier = Modifier.testTag("bills_open_charts_button")
                ) {
                    Icon(Icons.Default.BarChart, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Charts")
                }
            }
        }

        // Due & Upcoming Payment Reminders Card (for any budgeted item or bill with reminders enabled)
        if (dueReminders.isNotEmpty()) {
            item(key = "due_reminders_banner") {
                DuePaymentRemindersCard(
                    reminders = dueReminders,
                    onActOnReminder = { item ->
                        when {
                            item.sourceBill != null -> payingBill = item.sourceBill
                            item.sourceBudget != null -> onAddExpenseForBudget(item.sourceBudget)
                        }
                    },
                    onAddToCalendar = { item ->
                        val itemWeeklyDays = when {
                            item.sourceBill?.frequencyEnum == BillFrequency.WEEKLY -> item.sourceBill.effectiveWeeklyDays
                            item.sourceBudget?.budgetPeriodEnum == BudgetPeriod.WEEKLY -> item.sourceBudget.effectiveWeeklyDays
                            else -> emptyList()
                        }
                        val itemTargetMonth = when {
                            item.sourceBill != null -> item.sourceBill.effectiveMonthKey(data.currentMonthKey)
                            item.sourceBudget?.budgetPeriodEnum == BudgetPeriod.MONTHLY -> item.sourceBudget.monthKey
                            else -> data.currentMonthKey
                        }
                        BudgetReminderHelper.openCalendarReminderIntent(
                            context = context,
                            title = item.title,
                            amountPaise = item.amountPaise,
                            dueDayOfMonth = item.dueDayOfMonth,
                            reminderDaysBefore = item.reminderDaysBefore,
                            weeklyDays = itemWeeklyDays,
                            targetMonthKey = itemTargetMonth
                        ).onFailure {
                            onShowMessage("No Calendar app available on device")
                        }
                    },
                    onNotifyNow = {
                        if (BudgetReminderHelper.hasNotificationPermission(context)) {
                            val sent = BudgetReminderHelper.postSummaryNotificationIfDue(context, dueReminders)
                            onShowMessage(if (sent) "Payment reminder notification sent" else "Could not post notification")
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                )
            }
        }

        // Section 1: Flexible Budgets (Monthly / Weekly / Occasions)
        item(key = "budgets_section_header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Budgets", style = MaterialTheme.typography.titleMedium)
                    FilledTonalButton(
                        onClick = {
                            editingBudget = null
                            dialogInitialOccasion = OccasionType.MARRIAGE
                            showBudgetDialog = true
                        },
                        modifier = Modifier.testTag("add_budget_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Set Budget")
                    }
                }

                // Budget Period Tabs: Monthly | Weekly | Occasions
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(BudgetPeriod.entries) { period ->
                        val count = when (period) {
                            BudgetPeriod.MONTHLY -> data.budgets.count {
                                it.budget.budgetPeriodEnum == BudgetPeriod.MONTHLY && it.budget.monthKey == selectedMonthKey
                            }
                            BudgetPeriod.WEEKLY -> data.budgets.count { it.budget.budgetPeriodEnum == BudgetPeriod.WEEKLY }
                            BudgetPeriod.OCCASION -> data.budgets.count { it.budget.budgetPeriodEnum == BudgetPeriod.OCCASION }
                        }
                        FilterChip(
                            selected = selectedBudgetTab == period,
                            onClick = { selectedBudgetTabName = period.name },
                            label = { Text("${period.displayName} ($count)") },
                            modifier = Modifier.testTag("budget_tab_${period.name.lowercase()}")
                        )
                    }
                }

                if (selectedBudgetTab == BudgetPeriod.MONTHLY) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(availableMonths, key = { it }) { m ->
                            val monthBudgetCount = data.budgets.count {
                                it.budget.budgetPeriodEnum == BudgetPeriod.MONTHLY && it.budget.monthKey == m
                            }
                            val label = buildString {
                                append(m)
                                if (m == data.currentMonthKey) append(" (Now)")
                                if (monthBudgetCount > 0) append(" • $monthBudgetCount")
                            }
                            FilterChip(
                                selected = selectedMonthKey == m,
                                onClick = { selectedMonthKey = m },
                                label = { Text(label) },
                                modifier = Modifier.testTag("budget_month_$m")
                            )
                        }
                    }
                    val nextMonthFromSelected = remember(selectedMonthKey) { shiftMonthKey(selectedMonthKey, 1) }
                    val copyButtonLabel = when {
                        prevMonthBudgetCount > 0 -> "Copy Last Month Budget ($previousMonthKey → $selectedMonthKey • $prevMonthBudgetCount)"
                        repullSourceMonth != null -> "Copy Budget ($repullSourceMonth → $selectedMonthKey)"
                        filteredBudgets.isNotEmpty() -> "Copy $selectedMonthKey Budget → Next Month ($nextMonthFromSelected)"
                        data.bills.any { it.active } -> "Copy Recurring Bills as $selectedMonthKey Budget"
                        else -> "Copy / Plan Monthly Budget ($selectedMonthKey)"
                    }
                    OutlinedButton(
                        onClick = { showCopyBudgetDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("repull_monthly_budgets_button")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(copyButtonLabel)
                    }

                    // Monthly Accounting Control Sheet Summary (Budgeted vs Paid/Spent vs Remaining + Paid count)
                    if (filteredBudgets.isNotEmpty()) {
                        val totalBudgeted = filteredBudgets.sumOf { it.budget.limitPaise }
                        val mandatoryTotal = filteredBudgets.filter { it.budget.mandatory }.sumOf { it.budget.limitPaise }
                        val optionalTotal = filteredBudgets.filter { !it.budget.mandatory }.sumOf { it.budget.limitPaise }
                        val spentTotal = filteredBudgets.sumOf { it.spentPaise }
                        val remainingTotal = totalBudgeted - spentTotal
                        val paidCount = filteredBudgets.count { it.spentPaise >= it.budget.limitPaise }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text("Budgeted", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            text = ContraPaiseEngine.formatInr(totalBudgeted),
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("Paid ($paidCount/${filteredBudgets.size})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            text = ContraPaiseEngine.formatInr(spentTotal),
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = if (remainingTotal >= 0L) "Balance Left" else "Over Budget",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = ContraPaiseEngine.formatInr(kotlin.math.abs(remainingTotal)),
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                            color = if (remainingTotal >= 0L) tokens.receivableAccent else tokens.owedAccent
                                        )
                                    }
                                }
                                Text(
                                    text = "Mandatory: ${ContraPaiseEngine.formatInr(mandatoryTotal)}  •  Optional: ${ContraPaiseEngine.formatInr(optionalTotal)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (selectedBudgetTab == BudgetPeriod.OCCASION) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            listOf(
                                OccasionType.MARRIAGE to "+ Marriage",
                                OccasionType.TRIP to "+ Trip",
                                OccasionType.FESTIVAL to "+ Festival",
                                OccasionType.HOME_EVENT to "+ Function"
                            )
                        ) { (occ, label) ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    editingBudget = null
                                    dialogInitialOccasion = occ
                                    showBudgetDialog = true
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("quick_occasion_${occ.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        if (filteredBudgets.isEmpty()) {
            item(key = "empty_budgets") {
                val quickSourceBudgets = remember(data.budgets, repullSourceMonth) {
                    if (repullSourceMonth == null) emptyList()
                    else data.budgets
                        .map { it.budget }
                        .filter { it.budgetPeriodEnum == BudgetPeriod.MONTHLY && it.monthKey == repullSourceMonth }
                }
                val quickPrevExpenseItems = remember(data.entries, previousMonthKey) {
                    buildExpenseDerivedBudgetItems(data.entries, previousMonthKey)
                }
                val quickRecurringBills = remember(data.bills) {
                    data.bills.filter { it.active && it.categoryEnum.budgetEligible && it.amountPaise > 0L }
                }
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = when (selectedBudgetTab) {
                                BudgetPeriod.MONTHLY -> "No monthly budgets set for $selectedMonthKey"
                                BudgetPeriod.WEEKLY -> "No weekly budgets set ($currentWeekKey)"
                                BudgetPeriod.OCCASION -> "No occasion budgets set yet"
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = when (selectedBudgetTab) {
                                BudgetPeriod.MONTHLY -> "Copy last month's budget as-is (all items start Unpaid at ₹0) — then add, edit, or remove any item for $selectedMonthKey."
                                BudgetPeriod.WEEKLY -> "Set weekly spending caps for Groceries, Dining, Fuel, and more for $currentWeekKey."
                                BudgetPeriod.OCCASION -> "Create dedicated budgets for Marriage, Trips, Festivals, or Home Functions and add expenses directly into them."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (selectedBudgetTab == BudgetPeriod.MONTHLY &&
                            (quickSourceBudgets.isNotEmpty() || quickPrevExpenseItems.isNotEmpty() || quickRecurringBills.isNotEmpty())
                        ) {
                            val quickItems = when {
                                quickSourceBudgets.isNotEmpty() -> quickSourceBudgets.map { b ->
                                    PlannedMonthlyBudgetItem(
                                        category = b.categoryEnum,
                                        title = b.title,
                                        limitPaise = b.limitPaise,
                                        mandatory = b.mandatory,
                                        alertThresholdPct = b.alertThresholdPct,
                                        dueDayOfMonth = b.dueDayOfMonth,
                                        reminderEnabled = b.reminderEnabled,
                                        reminderDaysBefore = b.reminderDaysBefore
                                    )
                                }
                                quickPrevExpenseItems.isNotEmpty() -> quickPrevExpenseItems
                                else -> quickRecurringBills.map { bill ->
                                    PlannedMonthlyBudgetItem(
                                        category = bill.categoryEnum,
                                        title = bill.title.trim().take(80),
                                        limitPaise = bill.amountPaise,
                                        mandatory = true,
                                        alertThresholdPct = 80,
                                        dueDayOfMonth = bill.dueDayOfMonth.takeIf { it in 1..31 },
                                        reminderEnabled = bill.reminderEnabled,
                                        reminderDaysBefore = bill.reminderDaysBefore.coerceIn(0, 14)
                                    )
                                }
                            }
                            val quickLabel = when {
                                quickSourceBudgets.isNotEmpty() ->
                                    "Copy $repullSourceMonth As-Is (${quickItems.size} items, Unpaid)"
                                quickPrevExpenseItems.isNotEmpty() ->
                                    "Copy $previousMonthKey Spend as Budget (${quickItems.size} items, Unpaid)"
                                else ->
                                    "Copy Recurring Bills (${quickItems.size} items, Unpaid)"
                            }
                            Button(
                                onClick = {
                                    onSavePlannedMonthlyBudgets(selectedMonthKey, quickItems, false)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("one_tap_copy_last_month_as_is_button")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(quickLabel)
                            }
                            OutlinedButton(
                                onClick = { showCopyBudgetDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("review_before_copy_button")
                            ) {
                                Text("Review & Adjust Amounts Before Copying")
                            }
                        } else if (selectedBudgetTab == BudgetPeriod.MONTHLY) {
                            OutlinedButton(
                                onClick = { showCopyBudgetDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("open_budget_planner_empty_button")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Plan Monthly Budget / Load Starter")
                            }
                        }
                    }
                }
            }
        } else {
            items(filteredBudgets, key = { it.budget.id }) { item ->
                BudgetProgressCard(
                    item = item,
                    canMarkPaid = item.budget.budgetPeriodEnum == BudgetPeriod.MONTHLY &&
                        item.remainingPaise > 0L &&
                        data.wallets.isNotEmpty(),
                    onMarkPaid = { payingBudgetItem = item },
                    onEdit = {
                        editingBudget = item.budget
                        showBudgetDialog = true
                    },
                    onAddExpense = { onAddExpenseForBudget(item.budget) },
                    onAddCalendarAlert = {
                        val dueDay = item.budget.dueDayOfMonth ?: 5
                        val weeklyDays = if (item.budget.budgetPeriodEnum == BudgetPeriod.WEEKLY) {
                            item.budget.effectiveWeeklyDays
                        } else emptyList()
                        BudgetReminderHelper.openCalendarReminderIntent(
                            context = context,
                            title = item.budget.displayTitle,
                            amountPaise = item.remainingPaise.coerceAtLeast(0L).takeIf { it > 0L } ?: item.budget.limitPaise,
                            dueDayOfMonth = dueDay,
                            reminderDaysBefore = item.budget.reminderDaysBefore,
                            weeklyDays = weeklyDays
                        ).onFailure { onShowMessage("No Calendar app detected") }
                    },
                    onDelete = { onDeleteBudget(item.budget.id) }
                )
            }
        }

        // Section 2: Recurring Bills & Subscriptions (Scoped to selected month)
        item(key = "bills_section_header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recurring Bills & Weekly Essentials",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    SemanticStatusPill(
                        label = when {
                            selectedMonthKey == data.currentMonthKey -> "$selectedMonthKey (Now)"
                            selectedMonthKey > data.currentMonthKey -> "$selectedMonthKey (Upcoming)"
                            else -> selectedMonthKey
                        },
                        tone = if (selectedMonthKey > data.currentMonthKey) BadgeTone.CONTRA else BadgeTone.NEUTRAL
                    )
                }
                if (selectedBudgetTab != BudgetPeriod.MONTHLY) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(availableMonths, key = { "bills_month_$it" }) { m ->
                            val monthBillCount = data.bills.count { it.belongsToMonth(m, data.currentMonthKey) }
                            val label = buildString {
                                append(m)
                                if (m == data.currentMonthKey) append(" (Now)")
                                if (monthBillCount > 0) append(" • $monthBillCount")
                            }
                            FilterChip(
                                selected = selectedMonthKey == m,
                                onClick = { selectedMonthKey = m },
                                label = { Text(label) },
                                modifier = Modifier.testTag("bills_month_$m")
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            if (data.wallets.isEmpty()) {
                                onShowMessage("Add a wallet first before importing recurring bills")
                            } else {
                                onShowImportDialogChange(true)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_bills_button")
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Excel / Notepad")
                    }
                    FilledTonalButton(
                        onClick = {
                            editingBill = null
                            billPreset = null
                            showBillDialog = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_bill_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Bill")
                    }
                }
            }
        }

        // Recurring Budget vs Actual / Running Spend summary card (for selectedMonthKey)
        if (filteredBills.isNotEmpty()) {
            item(key = "recurring_budget_actual_summary") {
                val dailyBills = filteredBills.filter { it.frequencyEnum == BillFrequency.DAILY }
                val fixedBills = filteredBills.filter { it.frequencyEnum != BillFrequency.DAILY }
                val totalBudget = filteredBills.sumOf { it.amountPaise }
                val paidFixedBills = fixedBills.filter { bill ->
                    val billMonth = bill.effectiveMonthKey(data.currentMonthKey)
                    if (bill.frequencyEnum == BillFrequency.WEEKLY) {
                        if (billMonth != data.currentMonthKey) {
                            bill.lastPaidMonthKey == billMonth
                        } else {
                            BillFrequency.evaluateWeeklySchedule(
                                weeklyDays = bill.effectiveWeeklyDays,
                                todayWeekday = todayWeekday,
                                currentWeekKey = currentWeekKey,
                                lastPaidMonthKey = bill.lastPaidMonthKey,
                                fallbackDay = bill.dueDayOfMonth
                            ).isAllPaidThisWeek
                        }
                    } else {
                        bill.lastPaidMonthKey == billMonth
                    }
                }
                val fixedActualSum = paidFixedBills.sumOf { it.lastActualPaidPaise ?: it.amountPaise }
                val dailySpentSum = dailyBills.sumOf { data.dailyBillSpentPaise[it.id] ?: 0L }
                val totalSpentSum = fixedActualSum + dailySpentSum
                val remainingTotal = totalBudget - totalSpentSum
                val statusPillText = if (dailyBills.isNotEmpty()) {
                    "${paidFixedBills.size}/${fixedBills.size} Paid • ${dailyBills.size} Daily"
                } else {
                    "${paidFixedBills.size}/${fixedBills.size} Paid"
                }
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Recurring Budget vs Spent", style = MaterialTheme.typography.titleSmall)
                            SemanticStatusPill(
                                label = statusPillText,
                                tone = if (paidFixedBills.size == fixedBills.size && remainingTotal >= 0L) BadgeTone.RECEIVABLE else BadgeTone.NEUTRAL
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Budgeted", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = ContraPaiseEngine.formatInr(totalBudget),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Spent / Paid", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = ContraPaiseEngine.formatInr(totalSpentSum),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = if (remainingTotal >= 0L) "Remaining" else "Over Budget",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = ContraPaiseEngine.formatInr(kotlin.math.abs(remainingTotal)),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                    color = if (remainingTotal >= 0L) tokens.receivableAccent else tokens.owedAccent
                                )
                            }
                        }
                    }
                }
            }
        }

        // One-tap Daily & Weekly Household Essentials presets (Newspaper, Daily Milk, Tea, Weekly Fruits, Veggies)
        item(key = "weekly_bill_presets") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Quick Add Daily & Weekly Essentials:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(HOUSEHOLD_ESSENTIAL_PRESETS, key = { it.title }) { preset ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                if (data.wallets.isEmpty()) {
                                    onShowMessage("Add a wallet first before creating a recurring expense")
                                } else {
                                    editingBill = null
                                    billPreset = preset
                                    showBillDialog = true
                                }
                            },
                            label = { Text("+ ${preset.chipLabel}") },
                            modifier = Modifier.testTag("preset_${preset.title.lowercase().replace(" ", "_")}")
                        )
                    }
                }
            }
        }

        if (filteredBills.isEmpty()) {
            item(key = "empty_bills") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("No recurring bills for $selectedMonthKey", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Add bills or import from Excel / Notepad for $selectedMonthKey — deleting or editing here will not affect other months.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            if (filteredBills.any { !it.payeeUpiId.isNullOrBlank() }) {
                item(key = "bills_upi_guide") {
                    UpiPaymentGuideCard(
                        isMerchantQr = false,
                        initiallyExpanded = false,
                        testTag = "bills_upi_guide_card"
                    )
                }
            }
            items(filteredBills, key = { it.id }) { bill ->
                val billMonthKey = bill.effectiveMonthKey(data.currentMonthKey)
                val isDaily = bill.frequencyEnum == BillFrequency.DAILY
                val isWeekly = bill.frequencyEnum == BillFrequency.WEEKLY
                val isFutureMonth = billMonthKey > data.currentMonthKey
                val weeklySchedule = if (isWeekly && !isFutureMonth) {
                    BillFrequency.evaluateWeeklySchedule(
                        weeklyDays = bill.effectiveWeeklyDays,
                        todayWeekday = todayWeekday,
                        currentWeekKey = currentWeekKey,
                        lastPaidMonthKey = bill.lastPaidMonthKey,
                        fallbackDay = bill.dueDayOfMonth
                    )
                } else null
                val activeCycleKey = weeklySchedule?.activeCycleKey ?: billMonthKey
                val isPaidThisCycle = when {
                    isDaily -> false
                    weeklySchedule != null -> weeklySchedule.isAllPaidThisWeek
                    else -> bill.lastPaidMonthKey == billMonthKey
                }

                if (isDaily) {
                    val dailySpent = data.dailyBillSpentPaise[bill.id] ?: 0L
                    val dailyRemaining = bill.amountPaise - dailySpent
                    val dailyPct = if (bill.amountPaise > 0L) {
                        ((dailySpent * 100L) / bill.amountPaise).toInt().coerceAtLeast(0)
                    } else 0
                    val dailyProgress = (dailyPct / 100f).coerceIn(0f, 1f)
                    val (dailyPill, dailyTone, dailyBarColor) = when {
                        dailyRemaining < 0L -> Triple("Over ($dailyPct%)", BadgeTone.OWED, tokens.owedAccent)
                        dailyPct >= 80 -> Triple("Near Limit ($dailyPct%)", BadgeTone.AWAITING, tokens.awaitingAccent)
                        else -> Triple("Daily Running ($dailyPct%)", BadgeTone.CONTRA, tokens.receivableAccent)
                    }

                    ContraCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("daily_bill_card_${bill.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = categoryIcon(bill.categoryEnum),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bill.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "Daily Expense • ${bill.walletName} • $billMonthKey",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                SemanticStatusPill(label = dailyPill, tone = dailyTone)
                            }

                            // Spent & Remaining breakdown (never marked as paid)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Budget", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = ContraPaiseEngine.formatInr(bill.amountPaise),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Spent", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = ContraPaiseEngine.formatInr(dailySpent),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = if (dailyRemaining >= 0L) "Remaining" else "Over by",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = ContraPaiseEngine.formatInr(kotlin.math.abs(dailyRemaining)),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                        color = if (dailyRemaining >= 0L) tokens.receivableAccent else tokens.owedAccent
                                    )
                                }
                            }

                            LinearProgressIndicator(
                                progress = { dailyProgress },
                                color = dailyBarColor,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalButton(
                                    onClick = { loggingDailyBill = bill },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .testTag("log_daily_spend_${bill.id}")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Log Daily Spend")
                                }
                                IconButton(
                                    onClick = {
                                        editingBill = bill
                                        billPreset = null
                                        showBillDialog = true
                                    }
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit daily expense ${bill.title}")
                                }
                                IconButton(onClick = { onDeleteBill(bill.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete daily expense ${bill.title}")
                                }
                            }
                        }
                    }
                } else {
                    val weeklyDaysLabel = if (isWeekly) {
                        BillFrequency.formatWeeklyDaysLabel(bill.effectiveWeeklyDays, bill.dueDayOfMonth)
                    } else ""
                    val (dueLabel, dueTone, dueIcon) = when {
                        isPaidThisCycle -> {
                            val paidLabel = if (weeklySchedule != null) "Paid ($currentWeekKey)" else "Paid ($billMonthKey)"
                            Triple(paidLabel, BadgeTone.RECEIVABLE, Icons.Default.CheckCircle)
                        }
                        isWeekly && isFutureMonth -> {
                            val label = if (bill.effectiveWeeklyDays.size > 1) "$weeklyDaysLabel" else "Scheduled"
                            Triple(label, BadgeTone.NEUTRAL, Icons.Default.CalendarMonth)
                        }
                        weeklySchedule != null -> {
                            val targetName = BillFrequency.weekdayShortLabel(weeklySchedule.targetWeekday)
                            val delta = weeklySchedule.daysDelta
                            when {
                                delta == 0 -> Triple("Due Today ($targetName)", BadgeTone.AWAITING, Icons.Default.NotificationsActive)
                                delta < 0 -> Triple("Overdue ${-delta}d ($targetName)", BadgeTone.OWED, Icons.Default.Warning)
                                delta <= 2 -> Triple("Due in ${delta}d ($targetName)", BadgeTone.AWAITING, Icons.Default.NotificationsActive)
                                bill.effectiveWeeklyDays.size > 1 -> Triple(weeklyDaysLabel, BadgeTone.NEUTRAL, Icons.Default.CalendarMonth)
                                else -> Triple("Every $targetName", BadgeTone.NEUTRAL, Icons.Default.CalendarMonth)
                            }
                        }
                        else -> {
                            val daysDelta = BudgetReminderHelper.daysUntilMonthlyDue(billMonthKey, bill.dueDayOfMonth)
                            when {
                                daysDelta < 0 -> Triple("Overdue ${-daysDelta}d", BadgeTone.OWED, Icons.Default.Warning)
                                daysDelta == 0 -> Triple("Due Today", BadgeTone.AWAITING, Icons.Default.NotificationsActive)
                                daysDelta == 1 -> Triple("Due Tomorrow", BadgeTone.AWAITING, Icons.Default.NotificationsActive)
                                daysDelta <= 3 -> Triple("Due in ${daysDelta}d", BadgeTone.AWAITING, Icons.Default.NotificationsActive)
                                else -> Triple("Due Day ${bill.dueDayOfMonth}", BadgeTone.NEUTRAL, Icons.Default.CalendarMonth)
                            }
                        }
                    }

                    ContraCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = categoryIcon(bill.categoryEnum),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bill.title, style = MaterialTheme.typography.titleMedium)
                                    val schedulePrefix = if (isWeekly && bill.effectiveWeeklyDays.size > 1) {
                                        "Weekly ($weeklyDaysLabel)"
                                    } else {
                                        bill.frequencyEnum.displayName
                                    }
                                    val paidMidWeekTag = if (weeklySchedule != null && !isPaidThisCycle && weeklySchedule.paidThroughDay != null) {
                                        " • Paid ${BillFrequency.weekdayShortLabel(weeklySchedule.paidThroughDay)}"
                                    } else ""
                                    val reminderTag = if (bill.reminderEnabled) {
                                        val lead = if (bill.reminderDaysBefore == 0) "on due day" else "${bill.reminderDaysBefore}d before"
                                        " • Remind $lead"
                                    } else ""
                                    Text(
                                        text = "$schedulePrefix • $billMonthKey • ${bill.walletName}$paidMidWeekTag$reminderTag",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "Budget ${ContraPaiseEngine.formatInr(bill.amountPaise)}",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        )
                                    )
                                    if (isPaidThisCycle && bill.lastActualPaidPaise != null) {
                                        val actual = bill.lastActualPaidPaise
                                        val diff = bill.amountPaise - actual
                                        val varianceTag = when {
                                            diff == 0L -> "On Budget"
                                            diff > 0L -> "Saved ${ContraPaiseEngine.formatInr(diff)}"
                                            else -> "Over ${ContraPaiseEngine.formatInr(-diff)}"
                                        }
                                        Text(
                                            text = "Paid ${ContraPaiseEngine.formatInr(actual)} • $varianceTag",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = if (diff >= 0L) tokens.receivableAccent else tokens.owedAccent
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    SemanticStatusPill(label = dueLabel, tone = dueTone, icon = dueIcon)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!isPaidThisCycle && !bill.payeeUpiId.isNullOrBlank()) {
                                    FilledTonalButton(
                                        onClick = {
                                            ContraPaiseEngine.buildUpiPaymentUri(
                                                payeeUpiId = bill.payeeUpiId,
                                                payeeName = bill.title,
                                                amountPaise = bill.amountPaise,
                                                transactionNote = "${bill.title} bill"
                                            ).onSuccess { uri ->
                                                try {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    )
                                                    onShowMessage("UPI opened — tap Mark Paid to enter actual paid amount")
                                                } catch (_: Exception) {
                                                    onShowMessage("No UPI app detected")
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f).height(44.dp)
                                    ) {
                                        Text("Pay UPI")
                                    }
                                }
                                if (!isPaidThisCycle) {
                                    val markPaidLabel = if (weeklySchedule != null && bill.effectiveWeeklyDays.size > 1) {
                                        "Mark Paid (${BillFrequency.weekdayShortLabel(weeklySchedule.targetWeekday)})"
                                    } else {
                                        "Mark Paid"
                                    }
                                    Button(
                                        onClick = { payingBill = bill },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .testTag("mark_bill_paid_${bill.id}")
                                    ) {
                                        Text(markPaidLabel)
                                    }
                                } else {
                                    val actualDisplay = ContraPaiseEngine.formatInr(bill.lastActualPaidPaise ?: bill.amountPaise)
                                    Text(
                                        text = "Actual paid $actualDisplay logged ($activeCycleKey)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.receivableAccent,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (bill.reminderEnabled) {
                                    IconButton(
                                        onClick = {
                                            BudgetReminderHelper.openCalendarReminderIntent(
                                                context = context,
                                                title = bill.title,
                                                amountPaise = bill.amountPaise,
                                                dueDayOfMonth = weeklySchedule?.targetWeekday ?: bill.dueDayOfMonth,
                                                reminderDaysBefore = bill.reminderDaysBefore,
                                                weeklyDays = if (isWeekly) bill.effectiveWeeklyDays else emptyList(),
                                                targetMonthKey = billMonthKey
                                            ).onFailure { onShowMessage("No Calendar app detected") }
                                        }
                                    ) {
                                        Icon(
                                            Icons.Default.EventAvailable,
                                            contentDescription = "Add calendar reminder for ${bill.title}"
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        editingBill = bill
                                        billPreset = null
                                        showBillDialog = true
                                    }
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit bill ${bill.title}")
                                }
                                IconButton(onClick = { onDeleteBill(bill.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete bill ${bill.title}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBudgetDialog) {
        BudgetEditorDialog(
            existingBudget = editingBudget,
            initialPeriod = editingBudget?.budgetPeriodEnum ?: selectedBudgetTab,
            initialOccasion = dialogInitialOccasion,
            selectedMonthKey = selectedMonthKey,
            availableMonths = availableMonths,
            onDismiss = {
                showBudgetDialog = false
                editingBudget = null
            },
            onSave = { id, cat, limitPaise, threshold, mKey, period, occ, title, wKey, dueDay, weeklyDays, remEnabled, remDays, mandatory ->
                onSaveBudget(id, cat, limitPaise, threshold, mKey, period, occ, title, wKey, dueDay, weeklyDays, remEnabled, remDays, mandatory)
                showBudgetDialog = false
                editingBudget = null
            }
        )
    }

    if (showCopyBudgetDialog) {
        CopyMonthlyBudgetDialog(
            initialTargetMonthKey = selectedMonthKey,
            currentMonthKey = data.currentMonthKey,
            availableMonths = availableMonths,
            allBudgets = data.budgets.map { it.budget },
            allEntries = data.entries,
            recurringBills = data.bills,
            onDismiss = { showCopyBudgetDialog = false },
            onSavePlannedBudgets = { dst, items, overwrite ->
                selectedMonthKey = dst
                onSavePlannedMonthlyBudgets(dst, items, overwrite)
                showCopyBudgetDialog = false
            }
        )
    }

    val budgetBeingPaid = payingBudgetItem
    if (budgetBeingPaid != null && data.wallets.isNotEmpty()) {
        MarkBudgetPaidDialog(
            item = budgetBeingPaid,
            wallets = data.wallets.map { it.wallet },
            onDismiss = { payingBudgetItem = null },
            onConfirm = { actualPaise, wallet ->
                onMarkBudgetPaid(budgetBeingPaid.budget, actualPaise, wallet)
                payingBudgetItem = null
            }
        )
    }

    if (showBillDialog && data.wallets.isNotEmpty()) {
        AddBillDialog(
            wallets = data.wallets.map { it.wallet },
            existingBill = editingBill,
            preset = billPreset,
            initialMonthKey = editingBill?.effectiveMonthKey(data.currentMonthKey) ?: selectedMonthKey,
            currentMonthKey = data.currentMonthKey,
            availableMonths = availableMonths,
            onDismiss = {
                showBillDialog = false
                editingBill = null
                billPreset = null
            },
            onSave = { title, cat, amountPaise, dueDay, weeklyDays, wallet, upi, freq, remEnabled, remDays, billMonth ->
                onSaveBill(editingBill?.id, title, cat, amountPaise, dueDay, weeklyDays, wallet, upi, freq, true, remEnabled, remDays, billMonth)
                selectedMonthKey = billMonth
                showBillDialog = false
                editingBill = null
                billPreset = null
            }
        )
    }

    if (showImportDialog && data.wallets.isNotEmpty()) {
        ImportRecurringBillsDialog(
            wallets = data.wallets.map { it.wallet },
            existingBills = data.bills,
            initialMonthKey = selectedMonthKey,
            currentMonthKey = data.currentMonthKey,
            availableMonths = availableMonths,
            importState = templateImportState,
            onRequestPickFile = onRequestPickTemplateFile,
            onRequestSaveExcelTemplate = onRequestSaveExcelTemplate,
            onRequestSaveCsvTemplate = onRequestSaveCsvTemplate,
            onParseText = onParseTemplateText,
            onDismiss = { onShowImportDialogChange(false) },
            onImportSelected = { rows, wallet, targetMonth ->
                selectedMonthKey = targetMonth
                onImportBills(rows, wallet, targetMonth)
                onShowImportDialogChange(false)
            },
            onDownloadExcelTemplate = {
                StatementExporter.exportRecurringTemplateXlsxAndShare(context)
                    .onFailure { onShowMessage(it.localizedMessage ?: "Failed to generate Excel template") }
            },
            onShowMessage = onShowMessage
        )
    }

    val billBeingPaid = payingBill
    if (billBeingPaid != null) {
        val billMonth = billBeingPaid.effectiveMonthKey(data.currentMonthKey)
        val cycle = if (billBeingPaid.frequencyEnum == BillFrequency.WEEKLY && billMonth == data.currentMonthKey) {
            BillFrequency.evaluateWeeklySchedule(
                weeklyDays = billBeingPaid.effectiveWeeklyDays,
                todayWeekday = todayWeekday,
                currentWeekKey = currentWeekKey,
                lastPaidMonthKey = billBeingPaid.lastPaidMonthKey,
                fallbackDay = billBeingPaid.dueDayOfMonth
            ).activeCycleKey
        } else {
            billMonth
        }
        RecordRecurringPaymentDialog(
            bill = billBeingPaid,
            cycleKey = cycle,
            onDismiss = { payingBill = null },
            onConfirm = { actualPaise ->
                onMarkBillPaid(billBeingPaid, actualPaise)
                payingBill = null
            }
        )
    }

    val dailyBillForLog = loggingDailyBill
    if (dailyBillForLog != null) {
        LogDailyExpenseDialog(
            bill = dailyBillForLog,
            spentSoFarPaise = data.dailyBillSpentPaise[dailyBillForLog.id] ?: 0L,
            monthKey = dailyBillForLog.effectiveMonthKey(data.currentMonthKey),
            onDismiss = { loggingDailyBill = null },
            onConfirm = { spendPaise, note ->
                onLogDailySpend(dailyBillForLog, spendPaise, note)
                loggingDailyBill = null
            }
        )
    }
}

private data class RecurringBillPreset(
    val chipLabel: String,
    val title: String,
    val suggestedAmount: String,
    val category: LedgerCategory,
    val frequency: BillFrequency,
    val defaultWeekday: Int = 1
)

private val HOUSEHOLD_ESSENTIAL_PRESETS = listOf(
    RecurringBillPreset("Newspaper (Daily)", "Daily Newspaper", "300", LedgerCategory.OTHER, BillFrequency.DAILY),
    RecurringBillPreset("Daily Milk", "Daily Milk", "1500", LedgerCategory.GROCERIES, BillFrequency.DAILY),
    RecurringBillPreset("Tea / Coffee (Daily)", "Daily Tea & Coffee", "600", LedgerCategory.DINING, BillFrequency.DAILY),
    RecurringBillPreset("Milk (Weekly)", "Weekly Milk Delivery", "420", LedgerCategory.GROCERIES, BillFrequency.WEEKLY, 7),
    RecurringBillPreset("Fruits", "Weekly Fruits Basket", "500", LedgerCategory.GROCERIES, BillFrequency.WEEKLY, 6),
    RecurringBillPreset("Veggies", "Weekly Fresh Veggies", "600", LedgerCategory.GROCERIES, BillFrequency.WEEKLY, 7),
    RecurringBillPreset("Eggs / Dairy", "Weekly Eggs & Curd", "250", LedgerCategory.GROCERIES, BillFrequency.WEEKLY, 1),
    RecurringBillPreset("Water Cans", "Weekly Drinking Water", "180", LedgerCategory.UTILITIES, BillFrequency.WEEKLY, 3)
)

@Composable
private fun DuePaymentRemindersCard(
    reminders: List<DueReminderItem>,
    onActOnReminder: (DueReminderItem) -> Unit,
    onAddToCalendar: (DueReminderItem) -> Unit,
    onNotifyNow: () -> Unit
) {
    ContraCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("due_payment_reminders_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.NotificationsActive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Due Payment Reminders (${reminders.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                TextButton(
                    onClick = onNotifyNow,
                    modifier = Modifier.testTag("send_due_reminders_notification_button")
                ) {
                    Text("Notify Now")
                }
            }

            reminders.take(5).forEach { item ->
                val tone = when {
                    item.isOverdue -> BadgeTone.OWED
                    item.isDueToday -> BadgeTone.AWAITING
                    else -> BadgeTone.CONTRA
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${item.scheduleText} • ${ContraPaiseEngine.formatInr(item.amountPaise)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        SemanticStatusPill(
                            label = when {
                                item.isOverdue -> "Overdue"
                                item.isDueToday -> "Today"
                                else -> "In ${item.daysUntilDue}d"
                            },
                            tone = tone
                        )
                        IconButton(onClick = { onAddToCalendar(item) }) {
                            Icon(
                                imageVector = Icons.Default.EventAvailable,
                                contentDescription = "Add ${item.title} reminder to Calendar"
                            )
                        }
                        FilledTonalButton(
                            onClick = { onActOnReminder(item) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(if (item.isBudget) "Log" else "Pay")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BudgetProgressCard(
    item: CategoryBudgetProgress,
    canMarkPaid: Boolean = false,
    onMarkPaid: () -> Unit = {},
    onEdit: () -> Unit,
    onAddExpense: () -> Unit,
    onAddCalendarAlert: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val pct = item.percentUsed
    val remainingPaise = item.remainingPaise
    val progress = (pct / 100f).coerceIn(0f, 1f)
    val (statusLabel, tone, barColor) = when {
        item.spentPaise <= 0L -> Triple("Unpaid", BadgeTone.NEUTRAL, MaterialTheme.colorScheme.outline)
        item.spentPaise > item.budget.limitPaise -> Triple("Over ($pct%)", BadgeTone.OWED, tokens.owedAccent)
        item.spentPaise == item.budget.limitPaise -> Triple("Paid (100%)", BadgeTone.RECEIVABLE, tokens.receivableAccent)
        pct >= item.budget.alertThresholdPct -> Triple("Near Limit ($pct%)", BadgeTone.AWAITING, tokens.awaitingAccent)
        else -> Triple("Partial ($pct%)", BadgeTone.CONTRA, tokens.receivableAccent)
    }
    val subtitlePeriod = when (item.budget.budgetPeriodEnum) {
        BudgetPeriod.MONTHLY -> {
            val catTag = if (!item.budget.title.isNullOrBlank()) "${item.budget.categoryEnum.displayName} • " else ""
            "${catTag}Monthly • ${item.budget.monthKey}"
        }
        BudgetPeriod.WEEKLY -> {
            val daysText = if (item.budget.effectiveWeeklyDays.isNotEmpty()) {
                " (${BillFrequency.formatWeeklyDaysLabel(item.budget.effectiveWeeklyDays)})"
            } else ""
            "Weekly$daysText • ${item.budget.weekKey ?: BillFrequency.currentWeekKey()}"
        }
        BudgetPeriod.OCCASION -> item.budget.occasionTypeEnum.displayName
    }

    ContraCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categoryIcon(item.budget.categoryEnum),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(item.budget.displayTitle, style = MaterialTheme.typography.titleSmall)
                        SemanticStatusPill(
                            label = if (item.budget.mandatory) "Mandatory" else "Optional",
                            tone = if (item.budget.mandatory) BadgeTone.CONTRA else BadgeTone.NEUTRAL
                        )
                    }
                    Text(
                        text = subtitlePeriod,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SemanticStatusPill(label = statusLabel, tone = tone)
            }

            if (item.budget.reminderEnabled && (item.budget.dueDayOfMonth != null || item.budget.effectiveWeeklyDays.isNotEmpty())) {
                val leadText = if (item.budget.reminderDaysBefore == 0) {
                    "on due day"
                } else {
                    "${item.budget.reminderDaysBefore}d before"
                }
                val dueInfo = if (item.budget.budgetPeriodEnum == BudgetPeriod.WEEKLY) {
                    "Every ${BillFrequency.formatWeeklyDaysLabel(item.budget.effectiveWeeklyDays)}"
                } else {
                    "Due Day ${item.budget.dueDayOfMonth}"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Alarm,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "$dueInfo • Remind $leadText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onAddCalendarAlert,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("Calendar", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            // Explicit Budget, Spent, and Remaining metrics strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Budget", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = ContraPaiseEngine.formatInr(item.budget.limitPaise),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Spent", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = ContraPaiseEngine.formatInr(item.spentPaise),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (remainingPaise >= 0L) "Remaining" else "Over by",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = ContraPaiseEngine.formatInr(kotlin.math.abs(remainingPaise)),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                        color = if (remainingPaise >= 0L) tokens.receivableAccent else tokens.owedAccent
                    )
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                color = barColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canMarkPaid) {
                    Button(
                        onClick = onMarkPaid,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("mark_budget_paid_${item.budget.id}")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mark Paid")
                    }
                }
                FilledTonalButton(
                    onClick = onAddExpense,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("add_expense_budget_${item.budget.id}")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (canMarkPaid) "Expense" else "Add Expense")
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("edit_budget_${item.budget.id}")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit budget ${item.budget.displayTitle}", modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_budget_${item.budget.id}")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove budget ${item.budget.displayTitle}", modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun MarkBudgetPaidDialog(
    item: CategoryBudgetProgress,
    wallets: List<AccountWallet>,
    onDismiss: () -> Unit,
    onConfirm: (actualPaidPaise: Long, wallet: AccountWallet) -> Unit
) {
    val suggestedPaise = item.remainingPaise.takeIf { it > 0L } ?: item.budget.limitPaise
    var amountInput by remember(item.budget.id) {
        val r = suggestedPaise / 100L
        val p = suggestedPaise % 100L
        mutableStateOf(if (p == 0L) r.toString() else "$r.${p.toString().padStart(2, '0')}")
    }
    var selectedWallet by remember(item.budget.id, wallets) { mutableStateOf(wallets.first()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mark Budget Paid") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${item.budget.displayTitle} (${item.budget.monthKey})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Budget: ${ContraPaiseEngine.formatInr(item.budget.limitPaise)} • Already Paid: ${ContraPaiseEngine.formatInr(item.spentPaise)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = amountInput,
                    onValueChange = {
                        amountInput = it.filter { ch -> ch.isDigit() || ch == '.' }
                        error = null
                    },
                    label = { Text("Actual Paid Amount (INR)") },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mark_budget_paid_amount_input")
                )
                Text("Pay From Wallet:", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(wallets, key = { it.id }) { w ->
                        FilterChip(
                            selected = selectedWallet.id == w.id,
                            onClick = { selectedWallet = w },
                            label = { Text(w.name) }
                        )
                    }
                }
                if (error != null) {
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val paise = ContraPaiseEngine.parseInrToPaise(amountInput)
                    if (paise == null || paise <= 0L) {
                        error = "Enter a valid positive INR amount"
                    } else {
                        onConfirm(paise, selectedWallet)
                    }
                },
                modifier = Modifier.testTag("confirm_mark_budget_paid_button")
            ) {
                Text("Record Payment")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddBillDialog(
    wallets: List<AccountWallet>,
    existingBill: RecurringBill? = null,
    preset: RecurringBillPreset? = null,
    initialMonthKey: String,
    currentMonthKey: String,
    availableMonths: List<String>,
    onDismiss: () -> Unit,
    onSave: (String, LedgerCategory, Long, Int, List<Int>, AccountWallet, String?, BillFrequency, Boolean, Int, String) -> Unit
) {
    val context = LocalContext.current
    val categories = remember { LedgerCategory.entries.filter { it.budgetEligible } }
    val reminderLeadOptions = remember { listOf(0, 1, 2, 3, 5) }
    val isEditing = existingBill != null

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* handled gracefully */ }

    var selectedMonthKey by remember(existingBill?.id, initialMonthKey) {
        mutableStateOf(initialMonthKey)
    }
    var title by remember(existingBill?.id, preset) {
        mutableStateOf(existingBill?.title ?: preset?.title ?: "")
    }
    var amountInput by remember(existingBill?.id, preset) {
        mutableStateOf(
            when {
                existingBill != null -> {
                    val r = existingBill.amountPaise / 100L
                    val p = existingBill.amountPaise % 100L
                    if (p == 0L) r.toString() else "$r.${p.toString().padStart(2, '0')}"
                }
                preset != null -> preset.suggestedAmount
                else -> ""
            }
        )
    }
    var dueDayInput by remember(existingBill?.id) {
        mutableStateOf((existingBill?.dueDayOfMonth ?: 5).toString())
    }
    var selectedWeekdays by remember(existingBill?.id, preset) {
        mutableStateOf(
            if (existingBill != null && existingBill.frequencyEnum == BillFrequency.WEEKLY) {
                existingBill.effectiveWeeklyDays
            } else {
                listOf(preset?.defaultWeekday ?: 7)
            }
        )
    }
    var payeeUpi by remember(existingBill?.id) { mutableStateOf(existingBill?.payeeUpiId ?: "") }
    var selectedCategory by remember(existingBill?.id, preset) {
        mutableStateOf(existingBill?.categoryEnum ?: preset?.category ?: LedgerCategory.UTILITIES)
    }
    var selectedWallet by remember(existingBill?.id, wallets) {
        mutableStateOf(wallets.firstOrNull { it.id == existingBill?.walletId } ?: wallets.first())
    }
    var selectedFreq by remember(existingBill?.id, preset) {
        mutableStateOf(
            existingBill?.frequencyEnum
                ?: preset?.frequency
                ?: BillFrequency.MONTHLY
        )
    }
    var reminderEnabled by remember(existingBill?.id, preset) {
        mutableStateOf(existingBill?.reminderEnabled ?: (selectedFreq != BillFrequency.DAILY))
    }
    var reminderDaysBefore by remember(existingBill?.id) {
        mutableIntStateOf((existingBill?.reminderDaysBefore ?: 2).coerceIn(0, 14))
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    isEditing -> "Edit Recurring Expense"
                    selectedFreq == BillFrequency.DAILY -> "Add Daily Running Expense"
                    selectedFreq == BillFrequency.WEEKLY -> "Add Weekly Recurring Bill"
                    else -> "Add Recurring Bill"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(BillFrequency.entries) { f ->
                        FilterChip(
                            selected = selectedFreq == f,
                            onClick = { selectedFreq = f },
                            label = { Text(f.displayName) },
                            modifier = Modifier.testTag("bill_freq_${f.name.lowercase()}")
                        )
                    }
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item(key = "bill_month_label") {
                        Text(
                            text = "Month:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(availableMonths, key = { "dialog_bill_month_$it" }) { m ->
                        FilterChip(
                            selected = selectedMonthKey == m,
                            onClick = { selectedMonthKey = m },
                            label = { Text(if (m == currentMonthKey) "$m (Now)" else m) },
                            modifier = Modifier.testTag("bill_dialog_month_$m")
                        )
                    }
                }
                if (selectedFreq == BillFrequency.DAILY) {
                    Text(
                        text = "Daily expenses (like Newspaper, Milk, Tea) track Spent vs Remaining for $selectedMonthKey and are never marked as Paid.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = {
                        Text(
                            when (selectedFreq) {
                                BillFrequency.DAILY -> "Daily Item (e.g. Newspaper, Milk, Tea)"
                                BillFrequency.WEEKLY -> "Item / Bill (e.g. Milk, Fruits, Veggies)"
                                else -> "Bill Name (e.g. TNEB / ACT Broadband)"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text(if (selectedFreq == BillFrequency.DAILY) "Monthly Budget" else "Budget Amount") },
                        prefix = { Text("₹") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1.4f)
                    )
                    if (selectedFreq != BillFrequency.WEEKLY && selectedFreq != BillFrequency.DAILY) {
                        OutlinedTextField(
                            value = dueDayInput,
                            onValueChange = { dueDayInput = it.filter(Char::isDigit).take(2) },
                            label = { Text("Due Day") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (selectedFreq == BillFrequency.WEEKLY) {
                    Text(
                        text = "Repeat Days (tap one or more, e.g. Mon, Wed, Sat):",
                        style = MaterialTheme.typography.labelMedium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        (1..7).forEach { day ->
                            val isSelected = day in selectedWeekdays
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedWeekdays = if (isSelected) {
                                        if (selectedWeekdays.size > 1) {
                                            selectedWeekdays - day
                                        } else {
                                            selectedWeekdays
                                        }
                                    } else {
                                        (selectedWeekdays + day).distinct().sorted()
                                    }
                                },
                                label = { Text(BillFrequency.weekdayShortLabel(day)) },
                                modifier = Modifier.testTag("bill_weekday_$day")
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = selectedWeekdays == listOf(1, 3, 6),
                            onClick = { selectedWeekdays = listOf(1, 3, 6) },
                            label = { Text("Mon/Wed/Sat") },
                            modifier = Modifier.testTag("bill_preset_mon_wed_sat")
                        )
                        FilterChip(
                            selected = selectedWeekdays == listOf(1, 2, 3, 4, 5),
                            onClick = { selectedWeekdays = listOf(1, 2, 3, 4, 5) },
                            label = { Text("Weekdays") },
                            modifier = Modifier.testTag("bill_preset_weekdays")
                        )
                        FilterChip(
                            selected = selectedWeekdays == listOf(6, 7),
                            onClick = { selectedWeekdays = listOf(6, 7) },
                            label = { Text("Weekends") },
                            modifier = Modifier.testTag("bill_preset_weekends")
                        )
                    }
                    Text(
                        text = "Selected: ${BillFrequency.formatWeeklyDaysLabel(selectedWeekdays)} (${selectedWeekdays.size}×/week)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (selectedFreq != BillFrequency.DAILY) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Remind on or before due date",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = reminderEnabled,
                                    onCheckedChange = { enabled ->
                                        reminderEnabled = enabled
                                        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            !BudgetReminderHelper.hasNotificationPermission(context)
                                        ) {
                                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    },
                                    modifier = Modifier.testTag("bill_reminder_switch")
                                )
                            }
                            if (reminderEnabled) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(reminderLeadOptions) { days ->
                                        val label = if (days == 0) "On due day" else "${days}d before"
                                        FilterChip(
                                            selected = reminderDaysBefore == days,
                                            onClick = { reminderDaysBefore = days },
                                            label = { Text(label) },
                                            modifier = Modifier.testTag("bill_remind_days_$days")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = payeeUpi,
                    onValueChange = { payeeUpi = it },
                    label = { Text("Vendor / Payee UPI ID (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.displayName) }
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(wallets) { w ->
                        FilterChip(
                            selected = selectedWallet.id == w.id,
                            onClick = { selectedWallet = w },
                            label = { Text(w.name) }
                        )
                    }
                }
                if (error != null) {
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val paise = ContraPaiseEngine.parseInrToPaise(amountInput)
                    val normalizedWeeklyDays = if (selectedFreq == BillFrequency.WEEKLY) {
                        BillFrequency.normalizeWeeklyDays(selectedWeekdays, 1)
                    } else {
                        emptyList()
                    }
                    val dueDay = when (selectedFreq) {
                        BillFrequency.DAILY -> 1
                        BillFrequency.WEEKLY -> normalizedWeeklyDays.first()
                        else -> dueDayInput.toIntOrNull()
                    }
                    when {
                        title.isBlank() -> error = "Title is required"
                        paise == null || paise <= 0L -> error = "Enter valid INR amount"
                        dueDay == null || dueDay !in 1..31 -> error = "Due day must be between 1 and 31"
                        else -> onSave(
                            title.trim(),
                            selectedCategory,
                            paise,
                            dueDay,
                            normalizedWeeklyDays,
                            selectedWallet,
                            payeeUpi.trim().takeIf { it.isNotEmpty() },
                            selectedFreq,
                            if (selectedFreq == BillFrequency.DAILY) false else reminderEnabled,
                            reminderDaysBefore,
                            selectedMonthKey
                        )
                    }
                },
                modifier = Modifier.testTag("save_bill_button")
            ) {
                Text(if (isEditing) "Update" else "Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
