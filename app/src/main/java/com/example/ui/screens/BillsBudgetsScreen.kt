package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import com.example.data.LedgerCategory
import com.example.data.RecurringBill
import com.example.data.StatementExporter
import com.example.domain.ContraPaiseEngine
import com.example.domain.ParsedRecurringBillRow
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.ui.components.categoryIcon
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.viewmodel.CategoryBudgetProgress
import com.example.viewmodel.ContraDashboardData
import java.util.Calendar

@Composable
fun BillsBudgetsScreen(
    data: ContraDashboardData,
    onSaveBudget: (budgetId: String?, category: LedgerCategory, limitPaise: Long, thresholdPct: Int) -> Unit,
    onDeleteBudget: (String) -> Unit,
    onSaveBill: (
        billId: String?,
        title: String,
        category: LedgerCategory,
        amountPaise: Long,
        dueDay: Int,
        wallet: AccountWallet,
        payeeUpiId: String?,
        frequency: BillFrequency,
        active: Boolean
    ) -> Unit,
    onMarkBillPaid: (RecurringBill, Long) -> Unit,
    onImportBills: (List<ParsedRecurringBillRow>, AccountWallet) -> Unit,
    onDeleteBill: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalContraSurfaceTokens.current
    val todayDay = remember { Calendar.getInstance().get(Calendar.DAY_OF_MONTH) }
    val todayWeekday = remember { BillFrequency.todayWeekdayOneToSeven() }
    val currentWeekKey = remember { BillFrequency.currentWeekKey() }

    var showBudgetDialog by remember { mutableStateOf(false) }
    var showBillDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var billPreset by remember { mutableStateOf<WeeklyBillPreset?>(null) }
    var payingBill by remember { mutableStateOf<RecurringBill?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "bills_header") {
            Column {
                Text("Bills & Budgets", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "Monthly category envelopes (${data.currentMonthKey}) & recurring due dates",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Section 1: Monthly Category Budgets
        item(key = "budgets_section_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Monthly Category Budgets", style = MaterialTheme.typography.titleMedium)
                FilledTonalButton(
                    onClick = { showBudgetDialog = true },
                    modifier = Modifier.testTag("add_budget_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Set Budget")
                }
            }
        }

        if (data.budgets.isEmpty()) {
            item(key = "empty_budgets") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("No monthly category budgets set", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Track Groceries, Utilities, Broadband/Mobile, Fuel, Dining, and EMIs with safe threshold warnings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(data.budgets, key = { it.budget.id }) { item ->
                BudgetProgressCard(
                    item = item,
                    onDelete = { onDeleteBudget(item.budget.id) }
                )
            }
        }

        // Section 2: Recurring Bills & Subscriptions (Weekly & Monthly)
        item(key = "bills_section_header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Recurring Bills & Weekly Essentials", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            if (data.wallets.isEmpty()) {
                                onShowMessage("Add a wallet first before importing recurring bills")
                            } else {
                                showImportDialog = true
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

        // Recurring Budget vs Actual Paid summary card
        if (data.bills.isNotEmpty()) {
            item(key = "recurring_budget_actual_summary") {
                val totalBudget = data.bills.sumOf { it.amountPaise }
                val paidBills = data.bills.filter { bill ->
                    val cycle = if (bill.frequencyEnum == BillFrequency.WEEKLY) currentWeekKey else data.currentMonthKey
                    bill.lastPaidMonthKey == cycle
                }
                val paidBudgetSum = paidBills.sumOf { it.amountPaise }
                val paidActualSum = paidBills.sumOf { it.lastActualPaidPaise ?: it.amountPaise }
                val variance = paidBudgetSum - paidActualSum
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
                            Text("Recurring Budget vs Actual", style = MaterialTheme.typography.titleSmall)
                            SemanticStatusPill(
                                label = "${paidBills.size}/${data.bills.size} Paid",
                                tone = if (paidBills.size == data.bills.size) BadgeTone.RECEIVABLE else BadgeTone.NEUTRAL
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Total Budgeted", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = ContraPaiseEngine.formatInr(totalBudget),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Actual Paid", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = ContraPaiseEngine.formatInr(paidActualSum),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = if (variance >= 0L) "Saved" else "Over Budget",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = ContraPaiseEngine.formatInr(kotlin.math.abs(variance)),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                    color = if (variance >= 0L) tokens.receivableAccent else tokens.owedAccent
                                )
                            }
                        }
                    }
                }
            }
        }

        // One-tap Weekly Household Essentials presets (Milk, Fruits, Veggies, etc.)
        item(key = "weekly_bill_presets") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Quick Add Weekly Recurring:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(WEEKLY_ESSENTIAL_PRESETS, key = { it.title }) { preset ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                if (data.wallets.isEmpty()) {
                                    onShowMessage("Add a wallet first before creating a recurring bill")
                                } else {
                                    billPreset = preset
                                    showBillDialog = true
                                }
                            },
                            label = { Text("+ ${preset.chipLabel}") },
                            modifier = Modifier.testTag("weekly_preset_${preset.title.lowercase().replace(" ", "_")}")
                        )
                    }
                }
            }
        }

        if (data.bills.isEmpty()) {
            item(key = "empty_bills") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("No recurring bills tracked yet", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Add weekly essentials like Milk, Fruits, and Veggies or monthly bills like electricity, broadband, rent, and EMIs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(data.bills, key = { it.id }) { bill ->
                val isWeekly = bill.frequencyEnum == BillFrequency.WEEKLY
                val activeCycleKey = if (isWeekly) currentWeekKey else data.currentMonthKey
                val isPaidThisCycle = bill.lastPaidMonthKey == activeCycleKey
                val (dueLabel, dueTone, dueIcon) = if (isWeekly) {
                    val dueWeekday = bill.dueDayOfMonth.coerceIn(1, 7)
                    val weekdayName = BillFrequency.weekdayShortLabel(dueWeekday)
                    val delta = dueWeekday - todayWeekday
                    when {
                        isPaidThisCycle -> Triple("Paid ($currentWeekKey)", BadgeTone.RECEIVABLE, Icons.Default.CheckCircle)
                        delta == 0 -> Triple("Due Today ($weekdayName)", BadgeTone.AWAITING, Icons.Default.NotificationsActive)
                        delta < 0 -> Triple("Overdue ${-delta}d ($weekdayName)", BadgeTone.OWED, Icons.Default.Warning)
                        delta <= 2 -> Triple("Due in ${delta}d ($weekdayName)", BadgeTone.AWAITING, Icons.Default.NotificationsActive)
                        else -> Triple("Every $weekdayName", BadgeTone.NEUTRAL, Icons.Default.CalendarMonth)
                    }
                } else {
                    val daysDelta = bill.dueDayOfMonth - todayDay
                    when {
                        isPaidThisCycle -> Triple("Paid (${data.currentMonthKey})", BadgeTone.RECEIVABLE, Icons.Default.CheckCircle)
                        daysDelta < 0 -> Triple("Overdue ${-daysDelta}d", BadgeTone.OWED, Icons.Default.Warning)
                        daysDelta <= 3 -> Triple("Due in ${daysDelta}d", BadgeTone.AWAITING, Icons.Default.NotificationsActive)
                        else -> Triple("Due Day ${bill.dueDayOfMonth}", BadgeTone.NEUTRAL, Icons.Default.CalendarMonth)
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
                                Text(
                                    text = "${bill.frequencyEnum.displayName} • ${bill.walletName}",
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
                                if (bill.lastActualPaidPaise != null) {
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                Button(
                                    onClick = { payingBill = bill },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .testTag("mark_bill_paid_${bill.id}")
                                ) {
                                    Text("Mark Paid")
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
                            IconButton(onClick = { onDeleteBill(bill.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete bill ${bill.title}")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBudgetDialog) {
        AddBudgetDialog(
            onDismiss = { showBudgetDialog = false },
            onSave = { cat, limitPaise, threshold ->
                onSaveBudget(null, cat, limitPaise, threshold)
                showBudgetDialog = false
            }
        )
    }

    if (showBillDialog && data.wallets.isNotEmpty()) {
        AddBillDialog(
            wallets = data.wallets.map { it.wallet },
            preset = billPreset,
            onDismiss = {
                showBillDialog = false
                billPreset = null
            },
            onSave = { title, cat, amountPaise, dueDay, wallet, upi, freq ->
                onSaveBill(null, title, cat, amountPaise, dueDay, wallet, upi, freq, true)
                showBillDialog = false
                billPreset = null
            }
        )
    }

    if (showImportDialog && data.wallets.isNotEmpty()) {
        ImportRecurringBillsDialog(
            wallets = data.wallets.map { it.wallet },
            onDismiss = { showImportDialog = false },
            onImportSelected = { rows, wallet ->
                onImportBills(rows, wallet)
                showImportDialog = false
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
        val cycle = if (billBeingPaid.frequencyEnum == BillFrequency.WEEKLY) currentWeekKey else data.currentMonthKey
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
}

private data class WeeklyBillPreset(
    val chipLabel: String,
    val title: String,
    val suggestedAmount: String,
    val category: LedgerCategory,
    val defaultWeekday: Int
)

private val WEEKLY_ESSENTIAL_PRESETS = listOf(
    WeeklyBillPreset("Milk", "Weekly Milk Delivery", "420", LedgerCategory.GROCERIES, 7),
    WeeklyBillPreset("Fruits", "Weekly Fruits Basket", "500", LedgerCategory.GROCERIES, 6),
    WeeklyBillPreset("Veggies", "Weekly Fresh Veggies", "600", LedgerCategory.GROCERIES, 7),
    WeeklyBillPreset("Eggs / Dairy", "Weekly Eggs & Curd", "250", LedgerCategory.GROCERIES, 1),
    WeeklyBillPreset("Water Cans", "Weekly Drinking Water", "180", LedgerCategory.UTILITIES, 3)
)

@Composable
private fun BudgetProgressCard(
    item: CategoryBudgetProgress,
    onDelete: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val pct = item.percentUsed
    val progress = (pct / 100f).coerceIn(0f, 1f)
    val (statusLabel, tone, barColor) = when {
        pct >= 100 -> Triple("Exceeded ($pct%)", BadgeTone.OWED, tokens.owedAccent)
        pct >= item.budget.alertThresholdPct -> Triple("Near Limit ($pct%)", BadgeTone.AWAITING, tokens.awaitingAccent)
        else -> Triple("Safe ($pct%)", BadgeTone.RECEIVABLE, tokens.receivableAccent)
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
                    Text(item.budget.categoryEnum.displayName, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${ContraPaiseEngine.formatInr(item.spentPaise)} of ${ContraPaiseEngine.formatInr(item.budget.limitPaise)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SemanticStatusPill(label = statusLabel, tone = tone)
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete budget", modifier = Modifier.size(18.dp))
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
        }
    }
}

@Composable
private fun AddBudgetDialog(
    onDismiss: () -> Unit,
    onSave: (LedgerCategory, Long, Int) -> Unit
) {
    val categories = remember { LedgerCategory.entries.filter { it.budgetEligible } }
    var selectedCategory by remember { mutableStateOf(LedgerCategory.GROCERIES) }
    var limitInput by remember { mutableStateOf("8000") }
    var threshold by remember { mutableFloatStateOf(80f) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set Monthly Budget") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.displayName) }
                        )
                    }
                }
                OutlinedTextField(
                    value = limitInput,
                    onValueChange = { limitInput = it },
                    label = { Text("Monthly Limit (INR)") },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Safe Warning Threshold: ${threshold.toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = threshold,
                    onValueChange = { threshold = it },
                    valueRange = 50f..95f
                )
                if (error != null) {
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val paise = ContraPaiseEngine.parseInrToPaise(limitInput)
                    if (paise == null || paise <= 0L) {
                        error = "Enter a valid positive INR limit"
                    } else {
                        onSave(selectedCategory, paise, threshold.toInt())
                    }
                }
            ) {
                Text("Save Budget")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddBillDialog(
    wallets: List<AccountWallet>,
    preset: WeeklyBillPreset? = null,
    onDismiss: () -> Unit,
    onSave: (String, LedgerCategory, Long, Int, AccountWallet, String?, BillFrequency) -> Unit
) {
    val categories = remember { LedgerCategory.entries.filter { it.budgetEligible } }
    var title by remember(preset) { mutableStateOf(preset?.title ?: "") }
    var amountInput by remember(preset) { mutableStateOf(preset?.suggestedAmount ?: "") }
    var dueDayInput by remember { mutableStateOf("5") }
    var selectedWeekday by remember(preset) { mutableStateOf(preset?.defaultWeekday ?: 7) }
    var payeeUpi by remember { mutableStateOf("") }
    var selectedCategory by remember(preset) { mutableStateOf(preset?.category ?: LedgerCategory.UTILITIES) }
    var selectedWallet by remember { mutableStateOf(wallets.first()) }
    var selectedFreq by remember(preset) {
        mutableStateOf(if (preset != null) BillFrequency.WEEKLY else BillFrequency.MONTHLY)
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (selectedFreq == BillFrequency.WEEKLY) "Add Weekly Recurring Bill" else "Add Recurring Bill")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = {
                        Text(
                            if (selectedFreq == BillFrequency.WEEKLY) {
                                "Item / Bill (e.g. Milk, Fruits, Veggies)"
                            } else {
                                "Bill Name (e.g. TNEB / ACT Broadband)"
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
                        label = { Text("Amount") },
                        prefix = { Text("₹") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1.4f)
                    )
                    if (selectedFreq != BillFrequency.WEEKLY) {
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
                    Text("Repeats Every:", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items((1..7).toList()) { day ->
                            FilterChip(
                                selected = selectedWeekday == day,
                                onClick = { selectedWeekday = day },
                                label = { Text(BillFrequency.weekdayShortLabel(day)) },
                                modifier = Modifier.testTag("bill_weekday_$day")
                            )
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
                    val dueDay = if (selectedFreq == BillFrequency.WEEKLY) {
                        selectedWeekday
                    } else {
                        dueDayInput.toIntOrNull()
                    }
                    when {
                        title.isBlank() -> error = "Bill title is required"
                        paise == null || paise <= 0L -> error = "Enter valid INR amount"
                        dueDay == null || dueDay !in 1..31 -> error = "Due day must be between 1 and 31"
                        else -> onSave(
                            title.trim(),
                            selectedCategory,
                            paise,
                            dueDay,
                            selectedWallet,
                            payeeUpi.trim().takeIf { it.isNotEmpty() },
                            selectedFreq
                        )
                    }
                },
                modifier = Modifier.testTag("save_bill_button")
            ) {
                Text("Save Bill")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
