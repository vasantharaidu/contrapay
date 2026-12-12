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
import com.example.domain.ContraPaiseEngine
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
    onMarkBillPaid: (RecurringBill) -> Unit,
    onDeleteBill: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalContraSurfaceTokens.current
    val todayDay = remember { Calendar.getInstance().get(Calendar.DAY_OF_MONTH) }

    var showBudgetDialog by remember { mutableStateOf(false) }
    var showBillDialog by remember { mutableStateOf(false) }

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

        // Section 2: Recurring Bills & Subscriptions
        item(key = "bills_section_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Recurring Bills & Subscriptions", style = MaterialTheme.typography.titleMedium)
                FilledTonalButton(
                    onClick = { showBillDialog = true },
                    modifier = Modifier.testTag("add_bill_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Bill")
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
                            text = "Add electricity, broadband, rent, or EMI due dates to get reminders and record verified payments in one tap.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(data.bills, key = { it.id }) { bill ->
                val isPaidThisMonth = bill.lastPaidMonthKey == data.currentMonthKey
                val daysDelta = bill.dueDayOfMonth - todayDay
                val (dueLabel, dueTone, dueIcon) = when {
                    isPaidThisMonth -> Triple("Paid (${data.currentMonthKey})", BadgeTone.RECEIVABLE, Icons.Default.CheckCircle)
                    daysDelta < 0 -> Triple("Overdue ${-daysDelta}d", BadgeTone.OWED, Icons.Default.Warning)
                    daysDelta <= 3 -> Triple("Due in ${daysDelta}d", BadgeTone.AWAITING, Icons.Default.NotificationsActive)
                    else -> Triple("Due Day ${bill.dueDayOfMonth}", BadgeTone.NEUTRAL, Icons.Default.CalendarMonth)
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
                                    text = ContraPaiseEngine.formatInr(bill.amountPaise),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                                Spacer(Modifier.height(4.dp))
                                SemanticStatusPill(label = dueLabel, tone = dueTone, icon = dueIcon)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!isPaidThisMonth && !bill.payeeUpiId.isNullOrBlank()) {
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
                                                onShowMessage("UPI opened — tap Mark Paid once payment succeeds")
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
                            if (!isPaidThisMonth) {
                                Button(
                                    onClick = { onMarkBillPaid(bill) },
                                    modifier = Modifier.weight(1f).height(44.dp)
                                ) {
                                    Text("Mark Paid")
                                }
                            } else {
                                Text(
                                    text = "Verified debit logged for ${data.currentMonthKey}",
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
            onDismiss = { showBillDialog = false },
            onSave = { title, cat, amountPaise, dueDay, wallet, upi, freq ->
                onSaveBill(null, title, cat, amountPaise, dueDay, wallet, upi, freq, true)
                showBillDialog = false
            }
        )
    }
}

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
    onDismiss: () -> Unit,
    onSave: (String, LedgerCategory, Long, Int, AccountWallet, String?, BillFrequency) -> Unit
) {
    val categories = remember { LedgerCategory.entries.filter { it.budgetEligible } }
    var title by remember { mutableStateOf("") }
    var amountInput by remember { mutableStateOf("") }
    var dueDayInput by remember { mutableStateOf("5") }
    var payeeUpi by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(LedgerCategory.UTILITIES) }
    var selectedWallet by remember { mutableStateOf(wallets.first()) }
    var selectedFreq by remember { mutableStateOf(BillFrequency.MONTHLY) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Recurring Bill") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Bill Name (e.g. TNEB / ACT Broadband)") },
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
                    OutlinedTextField(
                        value = dueDayInput,
                        onValueChange = { dueDayInput = it.filter(Char::isDigit).take(2) },
                        label = { Text("Due Day") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = payeeUpi,
                    onValueChange = { payeeUpi = it },
                    label = { Text("Payee UPI ID (optional)") },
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
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BillFrequency.entries.forEach { f ->
                        FilterChip(
                            selected = selectedFreq == f,
                            onClick = { selectedFreq = f },
                            label = { Text(f.displayName) }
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
                    val dueDay = dueDayInput.toIntOrNull()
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
                }
            ) {
                Text("Save Bill")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
