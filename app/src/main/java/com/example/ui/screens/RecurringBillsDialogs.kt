package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.AccountWallet
import com.example.data.BillFrequency
import com.example.data.RecurringBill
import com.example.domain.ContraPaiseEngine
import com.example.domain.ParsedRecurringBillRow
import com.example.domain.RecurringBillImporter
import com.example.ui.theme.LocalContraSurfaceTokens
import kotlinx.coroutines.launch

/**
 * Dialog shown when tapping "Mark Paid" on a recurring bill so the user can enter the
 * ACTUAL amount paid and immediately compare it against the recurring BUDGET.
 */
@Composable
fun RecordRecurringPaymentDialog(
    bill: RecurringBill,
    cycleKey: String,
    onDismiss: () -> Unit,
    onConfirm: (actualPaidPaise: Long) -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val initialInr = remember(bill) {
        val rupees = bill.amountPaise / 100L
        val rem = bill.amountPaise % 100L
        if (rem == 0L) rupees.toString() else "$rupees.${rem.toString().padStart(2, '0')}"
    }
    var actualInput by remember(bill) { mutableStateOf(initialInr) }
    var error by remember { mutableStateOf<String?>(null) }

    val parsedActualPaise = remember(actualInput) { ContraPaiseEngine.parseInrToPaise(actualInput) }
    val variancePaise = remember(parsedActualPaise, bill.amountPaise) {
        if (parsedActualPaise != null && parsedActualPaise > 0L) {
            bill.amountPaise - parsedActualPaise
        } else {
            null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Payment: ${bill.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Cycle: $cycleKey • Wallet: ${bill.walletName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Budgeted Amount", style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = ContraPaiseEngine.formatInr(bill.amountPaise),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                }
                OutlinedTextField(
                    value = actualInput,
                    onValueChange = {
                        actualInput = it
                        error = null
                    },
                    label = { Text("Actual Paid Amount (INR)") },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("recurring_actual_paid_input")
                )
                if (variancePaise != null) {
                    val (label, accent) = when {
                        variancePaise == 0L -> "Exact Match — On Budget" to tokens.receivableAccent
                        variancePaise > 0L -> "Under Budget — Saved ${ContraPaiseEngine.formatInr(variancePaise)}" to tokens.receivableAccent
                        else -> "Over Budget by ${ContraPaiseEngine.formatInr(-variancePaise)}" to tokens.owedAccent
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = accent
                    )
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
                    val actual = ContraPaiseEngine.parseInrToPaise(actualInput)
                    if (actual == null || actual <= 0L) {
                        error = "Enter a valid positive INR amount"
                    } else {
                        onConfirm(actual)
                    }
                },
                modifier = Modifier.testTag("confirm_recurring_actual_paid_button")
            ) {
                Text("Confirm Paid")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Dialog for logging an individual spend against a DAILY running expense (e.g. Newspaper, Tea, Daily Milk).
 * Never marks the expense as "Paid" — updates running Spent and Remaining amounts live.
 */
@Composable
fun LogDailyExpenseDialog(
    bill: RecurringBill,
    spentSoFarPaise: Long,
    monthKey: String,
    onDismiss: () -> Unit,
    onConfirm: (spendPaise: Long, note: String?) -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    var amountInput by remember(bill.id) { mutableStateOf("") }
    var noteInput by remember(bill.id) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val parsedSpendPaise = remember(amountInput) { ContraPaiseEngine.parseInrToPaise(amountInput) }
    val currentRemaining = bill.amountPaise - spentSoFarPaise
    val projectedSpent = spentSoFarPaise + (parsedSpendPaise ?: 0L)
    val projectedRemaining = bill.amountPaise - projectedSpent

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Daily Spend: ${bill.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Daily running expense ($monthKey) • Wallet: ${bill.walletName}\nThis adds to your monthly spent total without marking the item paid.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                text = ContraPaiseEngine.formatInr(spentSoFarPaise),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = if (currentRemaining >= 0L) "Remaining" else "Over by",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = ContraPaiseEngine.formatInr(kotlin.math.abs(currentRemaining)),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                color = if (currentRemaining >= 0L) tokens.receivableAccent else tokens.owedAccent
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = amountInput,
                    onValueChange = {
                        amountInput = it
                        error = null
                    },
                    label = { Text("Today's Spend Amount (INR)") },
                    placeholder = { Text("e.g. 10") },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("daily_spend_amount_input")
                )
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    label = { Text("Note (optional)") },
                    placeholder = { Text("e.g. Morning newspaper") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (parsedSpendPaise != null && parsedSpendPaise > 0L) {
                    val previewText = if (projectedRemaining >= 0L) {
                        "After this spend: Spent ${ContraPaiseEngine.formatInr(projectedSpent)} • Remaining ${ContraPaiseEngine.formatInr(projectedRemaining)}"
                    } else {
                        "After this spend: Spent ${ContraPaiseEngine.formatInr(projectedSpent)} • Over budget by ${ContraPaiseEngine.formatInr(-projectedRemaining)}"
                    }
                    Text(
                        text = previewText,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                        color = if (projectedRemaining >= 0L) tokens.receivableAccent else tokens.owedAccent
                    )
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
                    val spend = ContraPaiseEngine.parseInrToPaise(amountInput)
                    if (spend == null || spend <= 0L) {
                        error = "Enter a valid positive INR amount"
                    } else {
                        onConfirm(spend, noteInput.trim().takeIf { it.isNotEmpty() })
                    }
                },
                modifier = Modifier.testTag("confirm_daily_spend_button")
            ) {
                Text("Add Spend")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Zero-permission Excel (.xlsx), CSV (.csv), and Notepad (.txt / direct paste) importer
 * for loading recurring expenses in bulk with live preview and selective import.
 */
private enum class ImportMatchStatus {
    NEW,
    UPDATE,
    DUPLICATE_SAME
}

private fun normBillKey(title: String, frequency: BillFrequency): String =
    "${title.trim().lowercase().replace(Regex("\\s+"), " ")}|${frequency.name}"

@Composable
fun ImportRecurringBillsDialog(
    wallets: List<AccountWallet>,
    existingBills: List<RecurringBill>,
    onDismiss: () -> Unit,
    onImportSelected: (List<ParsedRecurringBillRow>, AccountWallet) -> Unit,
    onDownloadExcelTemplate: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalContraSurfaceTokens.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var mode by remember { mutableIntStateOf(0) } // 0 = File (.xlsx/.csv/.txt), 1 = Notepad Paste
    var notepadText by remember { mutableStateOf("") }
    var selectedWallet by remember { mutableStateOf(wallets.first()) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var isLoadingFile by remember { mutableStateOf(false) }

    val existingByKey = remember(existingBills) {
        existingBills.associateBy { normBillKey(it.title, it.frequencyEnum) }
    }

    val parsedRows = remember { mutableStateListOf<ParsedRecurringBillRow>() }
    val matchStatuses = remember { mutableStateListOf<ImportMatchStatus>() }
    val selectedFlags = remember { mutableStateListOf<Boolean>() }

    fun loadParsedRows(rows: List<ParsedRecurringBillRow>, sourceLabel: String) {
        parsedRows.clear()
        matchStatuses.clear()
        selectedFlags.clear()
        val seenInFile = mutableSetOf<String>()
        var newCnt = 0
        var updCnt = 0
        var dupCnt = 0
        rows.forEach { row ->
            val key = normBillKey(row.title, row.frequency)
            val existing = existingByKey[key]
            val match = when {
                !seenInFile.add(key) -> ImportMatchStatus.DUPLICATE_SAME
                existing == null -> ImportMatchStatus.NEW
                existing.amountPaise == row.budgetPaise &&
                    existing.dueDayOfMonth == row.dueDay &&
                    existing.categoryEnum == row.category &&
                    (existing.payeeUpiId ?: "") == (row.payeeUpiId ?: "") -> ImportMatchStatus.DUPLICATE_SAME
                else -> ImportMatchStatus.UPDATE
            }
            when (match) {
                ImportMatchStatus.NEW -> newCnt++
                ImportMatchStatus.UPDATE -> updCnt++
                ImportMatchStatus.DUPLICATE_SAME -> dupCnt++
            }
            parsedRows.add(row)
            matchStatuses.add(match)
            // Exact duplicates are unchecked by default so reloading never creates duplicates!
            selectedFlags.add(match != ImportMatchStatus.DUPLICATE_SAME)
        }
        errorText = null
        statusText = "$sourceLabel: ${rows.size} row(s) found • $newCnt new, $updCnt updates, $dupCnt duplicates skipped"
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isLoadingFile = true
        errorText = null
        statusText = "Reading selected file..."
        scope.launch {
            val fileName = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
                }.getOrNull() ?: "File"
            }
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                RecurringBillImporter.parseFromUri(context, uri)
            }
            isLoadingFile = false
            result
                .onSuccess { rows -> loadParsedRows(rows, "Loaded $fileName") }
                .onFailure { err ->
                    statusText = null
                    errorText = err.localizedMessage ?: "Could not parse $fileName"
                }
        }
    }

    val saveTemplateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.example.data.StatementExporter.writeRecurringTemplateToUri(context, uri)
            }
            result
                .onSuccess {
                    errorText = null
                    statusText = "Template saved! Edit in Excel/Sheets, then tap Choose File to upload."
                    onShowMessage("Excel template saved to device")
                }
                .onFailure { err ->
                    errorText = err.localizedMessage ?: "Could not save Excel template"
                }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Load Recurring Expenses") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        label = { Text("Excel / CSV / TXT") },
                        modifier = Modifier.weight(1f).testTag("import_mode_file")
                    )
                    FilterChip(
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        label = { Text("Notepad Paste") },
                        modifier = Modifier.weight(1f).testTag("import_mode_notepad")
                    )
                }

                if (mode == 0) {
                    Text(
                        text = "Choose any Excel (.xlsx), CSV (.csv), or Notepad (.txt) file from Downloads or Drive. You can also save the starter Excel template directly to your device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                // Use */* so Android Files/Downloads/Drive never greys out .xlsx, .csv, or .txt files
                                openDocLauncher.launch(arrayOf("*/*"))
                            },
                            enabled = !isLoadingFile,
                            modifier = Modifier.weight(1f).testTag("pick_recurring_file_button")
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isLoadingFile) "Loading..." else "Choose File")
                        }
                        OutlinedButton(
                            onClick = {
                                try {
                                    saveTemplateLauncher.launch("ContraPay_Recurring_Import_Template.xlsx")
                                } catch (_: Exception) {
                                    onDownloadExcelTemplate()
                                    onShowMessage("Sample Excel template ready to share or save")
                                }
                            },
                            enabled = !isLoadingFile,
                            modifier = Modifier.testTag("download_recurring_template_button")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Template")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                val rows = RecurringBillImporter.parsePlainTextOrCsv(
                                    RecurringBillImporter.sampleNotepadTemplate()
                                )
                                loadParsedRows(rows, "Starter template loaded")
                            },
                            modifier = Modifier.testTag("load_builtin_template_preview_button")
                        ) {
                            Text("Load Starter List")
                        }
                        TextButton(
                            onClick = {
                                onDownloadExcelTemplate()
                                onShowMessage("Sample Excel template ready to share")
                            },
                            modifier = Modifier.testTag("share_recurring_template_button")
                        ) {
                            Text("Share .xlsx")
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = notepadText,
                        onValueChange = { notepadText = it },
                        label = { Text("Paste Notepad / CSV lines") },
                        placeholder = { Text("Milk, 420, Weekly, Sun, Groceries") },
                        minLines = 4,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("notepad_paste_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val rows = RecurringBillImporter.parsePlainTextOrCsv(notepadText)
                                if (rows.isEmpty()) {
                                    errorText = "No valid rows found. Format: Title, Amount, Weekly/Monthly, Day"
                                } else {
                                    loadParsedRows(rows, "Notepad parsed")
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("parse_notepad_button")
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Parse List")
                        }
                        OutlinedButton(
                            onClick = {
                                notepadText = RecurringBillImporter.sampleNotepadTemplate()
                            },
                            modifier = Modifier.testTag("load_sample_notepad_button")
                        ) {
                            Text("Sample")
                        }
                    }
                }

                if (isLoadingFile) {
                    androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (wallets.isNotEmpty()) {
                    Text("Default Payment Wallet:", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(wallets, key = { it.id }) { w ->
                            FilterChip(
                                selected = selectedWallet.id == w.id,
                                onClick = { selectedWallet = w },
                                label = { Text(w.name) }
                            )
                        }
                    }
                }

                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (statusText != null) {
                    Text(
                        text = statusText!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (parsedRows.isNotEmpty()) {
                    HorizontalDivider()
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 210.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(parsedRows) { index, row ->
                            val checked = selectedFlags.getOrElse(index) { false }
                            val match = matchStatuses.getOrElse(index) { ImportMatchStatus.NEW }
                            val existing = existingByKey[normBillKey(row.title, row.frequency)]
                            val schedule = when (row.frequency) {
                                BillFrequency.DAILY -> "Daily • Running Spend"
                                BillFrequency.WEEKLY -> "Weekly • Every ${BillFrequency.weekdayShortLabel(row.dueDay)}"
                                else -> "${row.frequency.displayName} • Day ${row.dueDay}"
                            }
                            val (statusBadge, statusColor) = when (match) {
                                ImportMatchStatus.NEW -> "New" to tokens.receivableAccent
                                ImportMatchStatus.UPDATE -> {
                                    val oldTxt = existing?.let { ContraPaiseEngine.formatInr(it.amountPaise) } ?: ""
                                    "Update ($oldTxt → ${ContraPaiseEngine.formatInr(row.budgetPaise)})" to MaterialTheme.colorScheme.primary
                                }
                                ImportMatchStatus.DUPLICATE_SAME -> "Duplicate (Same value — skipped)" to MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    enabled = match != ImportMatchStatus.DUPLICATE_SAME,
                                    onCheckedChange = { isChecked ->
                                        if (index < selectedFlags.size) {
                                            selectedFlags[index] = isChecked
                                        }
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = row.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "$schedule • ${row.category.displayName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = statusBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = statusColor
                                    )
                                }
                                Text(
                                    text = ContraPaiseEngine.formatInr(row.budgetPaise),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val chosen = parsedRows.filterIndexed { idx, _ -> selectedFlags.getOrElse(idx) { false } }
            Button(
                onClick = { onImportSelected(chosen, selectedWallet) },
                enabled = chosen.isNotEmpty(),
                modifier = Modifier.testTag("confirm_import_bills_button")
            ) {
                Text("Import (${chosen.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
