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
 * Zero-permission Excel (.xlsx), CSV (.csv), and Notepad (.txt / direct paste) importer
 * for loading recurring expenses in bulk with live preview and selective import.
 */
@Composable
fun ImportRecurringBillsDialog(
    wallets: List<AccountWallet>,
    onDismiss: () -> Unit,
    onImportSelected: (List<ParsedRecurringBillRow>, AccountWallet) -> Unit,
    onDownloadExcelTemplate: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var mode by remember { mutableIntStateOf(0) } // 0 = File (.xlsx/.csv/.txt), 1 = Notepad Paste
    var notepadText by remember { mutableStateOf("") }
    var selectedWallet by remember { mutableStateOf(wallets.first()) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val parsedRows = remember { mutableStateListOf<ParsedRecurringBillRow>() }
    val selectedFlags = remember { mutableStateListOf<Boolean>() }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        RecurringBillImporter.parseFromUri(context, uri)
            .onSuccess { rows ->
                parsedRows.clear()
                selectedFlags.clear()
                parsedRows.addAll(rows)
                repeat(rows.size) { selectedFlags.add(true) }
                errorText = null
                statusText = "Loaded ${rows.size} recurring expense${if (rows.size == 1) "" else "s"} from file"
            }
            .onFailure { err ->
                errorText = err.localizedMessage ?: "Could not parse selected file"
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
                        text = "Pick an Excel (.xlsx), CSV (.csv), or Notepad (.txt) file with columns like Title, Budget Amount, Weekly/Monthly, Due Day, Category.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                openDocLauncher.launch(
                                    arrayOf(
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                        "text/csv",
                                        "text/comma-separated-values",
                                        "text/plain",
                                        "application/octet-stream"
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f).testTag("pick_recurring_file_button")
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Choose File")
                        }
                        OutlinedButton(
                            onClick = {
                                onDownloadExcelTemplate()
                                onShowMessage("Sample Excel template ready to share or save")
                            },
                            modifier = Modifier.testTag("download_recurring_template_button")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Template")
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
                                    parsedRows.clear()
                                    selectedFlags.clear()
                                    parsedRows.addAll(rows)
                                    repeat(rows.size) { selectedFlags.add(true) }
                                    errorText = null
                                    statusText = "Parsed ${rows.size} item${if (rows.size == 1) "" else "s"} from Notepad"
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
                            val checked = selectedFlags.getOrElse(index) { true }
                            val schedule = if (row.frequency == BillFrequency.WEEKLY) {
                                "Weekly • Every ${BillFrequency.weekdayShortLabel(row.dueDay)}"
                            } else {
                                "${row.frequency.displayName} • Day ${row.dueDay}"
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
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
