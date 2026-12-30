package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AccountWallet
import com.example.data.EntryType
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import com.example.data.StatementExporter
import com.example.domain.CategorySpendBreakdown
import com.example.domain.ContraPaiseEngine
import com.example.domain.ParsedStatementTransaction
import com.example.domain.StatementAnalysisSummary
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.ui.components.categoryIcon
import com.example.ui.components.formatShortDate
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.viewmodel.StatementImportUiState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private enum class TxTypeFilter(val label: String) {
    ALL("All"),
    EXPENSES("Expenses"),
    CREDITS("Credits")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatementImportScreen(
    state: StatementImportUiState,
    wallets: List<AccountWallet>,
    existingEntries: List<LedgerEntry> = emptyList(),
    customCategories: List<String> = emptyList(),
    onRequestPickFile: () -> Unit,
    onRequestPickScreenshot: () -> Unit,
    onAnalyzeText: (rawText: String, sourceLabel: String) -> Unit,
    onToggleSelectItem: (String) -> Unit,
    onSelectAll: (Boolean, LedgerCategory?, String?) -> Unit,
    onUpdateItemCategory: (String, LedgerCategory, String?) -> Unit,
    onUpdateItemDateTime: (String, Long) -> Unit = { _, _ -> },
    onAddCustomCategory: (String, (String) -> Unit) -> Unit = { _, _ -> },
    onDeleteImportedMonth: (monthKey: String, monthLabel: String) -> Unit = { _, _ -> },
    onEditImportedEntry: (LedgerEntry) -> Unit = {},
    onImportSelected: (AccountWallet) -> Unit,
    onClearAnalysis: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val tokens = LocalContraSurfaceTokens.current
    var showPasteBox by rememberSaveable { mutableStateOf(false) }
    var pastedText by rememberSaveable { mutableStateOf("") }
    var selectedMonthKey by remember { mutableStateOf("ALL") }
    var selectedCategoryFilter by remember { mutableStateOf<LedgerCategory?>(null) }
    var selectedCategoryFilterLabel by remember { mutableStateOf<String?>(null) }
    var selectedTypeFilter by remember { mutableStateOf(TxTypeFilter.ALL) }
    var selectedWalletId by rememberSaveable(wallets) {
        mutableStateOf(wallets.firstOrNull()?.id.orEmpty())
    }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var addCategoryTargetTxId by remember { mutableStateOf<String?>(null) }
    var newCategoryDraft by remember { mutableStateOf("") }
    var pendingDeleteMonth by remember { mutableStateOf<Pair<String, String>?>(null) }
    var expandedImportedMonthKey by remember { mutableStateOf<String?>(null) }
    var dateTimeTargetTx by remember { mutableStateOf<ParsedStatementTransaction?>(null) }
    var dateTimeWorkingMillis by remember { mutableStateOf(0L) }
    var showTxDatePicker by remember { mutableStateOf(false) }
    var showTxTimePicker by remember { mutableStateOf(false) }

    val chosenWallet = remember(wallets, selectedWalletId) {
        wallets.firstOrNull { it.id == selectedWalletId } ?: wallets.firstOrNull()
    }

    val importedMonthGroups = remember(existingEntries) {
        val monthParseFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val monthDisplayFmt = SimpleDateFormat("MMM yyyy", Locale("en", "IN"))
        existingEntries
            .filter { it.isImported }
            .groupBy { it.entryMonthKey }
            .entries
            .sortedByDescending { it.key }
            .map { (mKey, list) ->
                val label = runCatching {
                    monthParseFmt.parse(mKey)?.let { monthDisplayFmt.format(it) }
                }.getOrNull() ?: mKey
                val sources = list.mapNotNull { it.importSourceLabel?.removePrefix("Imported from ") }
                    .distinct()
                    .joinToString(", ")
                    .ifBlank { "Statement" }
                val expensePaise = list.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }.sumOf { it.amountPaise }
                val creditPaise = list.filter { it.entryTypeEnum == EntryType.CREDIT_VARAVU }.sumOf { it.amountPaise }
                ImportedMonthSummary(
                    monthKey = mKey,
                    monthLabel = label,
                    sourcesLabel = "Imported from $sources",
                    entries = list.sortedByDescending { it.entryDateMillis },
                    expensePaise = expensePaise,
                    creditPaise = creditPaise
                )
            }
    }

    val summary = state.summary
    val availableMonths = remember(summary) { summary?.availableMonths.orEmpty() }
    val monthScopedTransactions = remember(summary, selectedMonthKey) {
        val all = summary?.transactions.orEmpty()
        if (selectedMonthKey == "ALL" || availableMonths.none { it.first == selectedMonthKey }) {
            all
        } else {
            all.filter { it.monthKey == selectedMonthKey }
        }
    }
    val monthCategoryBreakdown = remember(monthScopedTransactions) {
        StatementAnalysisSummary.computeCategoryBreakdown(monthScopedTransactions)
    }
    val monthPeriodLabel = remember(selectedMonthKey, availableMonths) {
        if (selectedMonthKey == "ALL") "All Months"
        else availableMonths.firstOrNull { it.first == selectedMonthKey }?.second ?: selectedMonthKey
    }
    val filteredTransactions = remember(monthScopedTransactions, selectedCategoryFilterLabel, selectedTypeFilter) {
        monthScopedTransactions.filter { tx ->
            val catOk = selectedCategoryFilterLabel == null ||
                tx.effectiveCategoryLabel.equals(selectedCategoryFilterLabel, ignoreCase = true)
            val typeOk = when (selectedTypeFilter) {
                TxTypeFilter.ALL -> true
                TxTypeFilter.EXPENSES -> tx.entryType == EntryType.DEBIT_SELAVU
                TxTypeFilter.CREDITS -> tx.entryType == EntryType.CREDIT_VARAVU
            }
            catOk && typeOk
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "GPay & Bank Statement Reader",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Auto-categorize expenses & inspect full details",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("statement_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (summary != null) {
                        IconButton(
                            onClick = {
                                selectedCategoryFilter = null
                                selectedCategoryFilterLabel = null
                                selectedTypeFilter = TxTypeFilter.ALL
                                onClearAnalysis()
                            },
                            modifier = Modifier.testTag("statement_clear_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Clear & Upload Another")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        bottomBar = {
            if (summary != null && chosenWallet != null) {
                Surface(
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onImportSelected(chosenWallet) },
                            enabled = !state.isImporting && summary.selectedCount > 0,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("statement_import_confirm_button")
                        ) {
                            if (state.isImporting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Importing to ${chosenWallet.name}...")
                            } else {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Import ${summary.selectedCount} Selected to ${chosenWallet.name}")
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Upload / Screenshot / Paste Card
            item(key = "statement_upload_card") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AccountBalance,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Upload Statement or GPay History",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Supports PDF, CSV, Excel (.xlsx), GPay Takeout JSON/HTML, Screenshots & Bank SMS",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Button(
                            onClick = onRequestPickFile,
                            enabled = !state.isAnalyzing && !state.isImporting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("statement_pick_file_button")
                        ) {
                            Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Upload PDF / CSV / Excel / GPay",
                                maxLines = 2,
                                textAlign = TextAlign.Center
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onRequestPickScreenshot,
                                enabled = !state.isAnalyzing && !state.isImporting,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("statement_pick_screenshot_button")
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Screenshot", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { showPasteBox = !showPasteBox },
                                enabled = !state.isAnalyzing && !state.isImporting,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("statement_toggle_paste_button")
                            ) {
                                Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Paste Text", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(
                                    if (showPasteBox) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        if (showPasteBox) {
                            OutlinedTextField(
                                value = pastedText,
                                onValueChange = { pastedText = it },
                                label = { Text("Paste GPay history, Bank SMS, or CSV lines") },
                                placeholder = {
                                    Text("e.g.\nPaid to Swiggy ₹450.00 15 Dec 2026\nRs.1299 debited from A/c XX1234 to VPA amazon@icici")
                                },
                                minLines = 4,
                                maxLines = 8,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("statement_paste_input")
                            )
                            Button(
                                onClick = {
                                    if (pastedText.isNotBlank()) {
                                        selectedCategoryFilter = null
                                        selectedCategoryFilterLabel = null
                                        selectedTypeFilter = TxTypeFilter.ALL
                                        onAnalyzeText(pastedText, "Pasted GPay / Bank Text")
                                    }
                                },
                                enabled = pastedText.isNotBlank() && !state.isAnalyzing,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("statement_analyze_text_button")
                            ) {
                                Text("Read & Categorize Pasted Text")
                            }
                        }

                        if (state.isAnalyzing) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text(
                                    text = state.statusText ?: "Reading statement & categorizing expenses...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        } else if (!state.statusText.isNullOrBlank() && summary == null) {
                            SemanticStatusPill(label = state.statusText, tone = BadgeTone.RECEIVABLE)
                        }

                        if (!state.errorText.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("statement_error_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = state.errorText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Tip: Paying across GPay, PhonePe, Paytm or CRED? Upload your linked Bank Statement (PDF / CSV / Excel) to capture ALL UPI apps in one monthly category report. If PDF is locked, print -> Save as PDF without password.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (summary != null) {
                // 2. Statement Totals & Month Filter Card
                item(key = "statement_summary_card") {
                    val monthExpensePaise = monthScopedTransactions
                        .filter { it.entryType == EntryType.DEBIT_SELAVU }
                        .sumOf { it.amountPaise }
                    val monthIncomePaise = monthScopedTransactions
                        .filter { it.entryType == EntryType.CREDIT_VARAVU }
                        .sumOf { it.amountPaise }
                    val netPaise = monthIncomePaise - monthExpensePaise
                    ContraCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("statement_summary_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = summary.sourceLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            val expCount = monthScopedTransactions.count { it.entryType == EntryType.DEBIT_SELAVU }
                                            val crCount = monthScopedTransactions.count { it.entryType == EntryType.CREDIT_VARAVU }
                                            val selfCount = monthScopedTransactions.count { it.entryType == EntryType.CONTRA_OFFSET }
                                            append("$monthPeriodLabel • $expCount expenses • $crCount credits")
                                            if (selfCount > 0) append(" • $selfCount self transfer(s) excluded")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                SemanticStatusPill(
                                    label = summary.sourceType.label,
                                    tone = BadgeTone.CONTRA
                                )
                            }

                            if (summary.selfTransferCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("statement_self_transfer_notice")
                                ) {
                                    Text(
                                        text = "${summary.selfTransferCount} self transfer(s) detected and excluded from totals & categories to match your Google Pay summary.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }

                            if (availableMonths.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    item(key = "month_all") {
                                        FilterChip(
                                            selected = selectedMonthKey == "ALL",
                                            onClick = { selectedMonthKey = "ALL" },
                                            label = { Text("All Months") },
                                            modifier = Modifier.testTag("statement_month_all")
                                        )
                                    }
                                    items(availableMonths, key = { it.first }) { (mKey, mLabel) ->
                                        FilterChip(
                                            selected = selectedMonthKey == mKey,
                                            onClick = { selectedMonthKey = mKey },
                                            label = { Text(mLabel) },
                                            modifier = Modifier.testTag("statement_month_$mKey")
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "Total Expenses",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = ContraPaiseEngine.formatInr(monthExpensePaise),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = tokens.owedAccent
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "Total Credits",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = ContraPaiseEngine.formatInr(monthIncomePaise),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = tokens.receivableAccent
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "Net Flow",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = ContraPaiseEngine.formatInr(netPaise, includeSign = true),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = if (netPaise >= 0L) tokens.receivableAccent else tokens.owedAccent
                                    )
                                }
                            }

                            if (summary.duplicateCount > 0) {
                                SemanticStatusPill(
                                    label = "${summary.duplicateCount} already recorded in ledger (unchecked automatically)",
                                    tone = BadgeTone.AWAITING
                                )
                            }
                        }
                    }
                }

                // 3. Category Breakdown Section + Direct Export to PDF / Excel
                if (monthCategoryBreakdown.isNotEmpty()) {
                    item(key = "statement_category_breakdown") {
                        ContraCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("statement_category_breakdown")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Category-Wise ($monthPeriodLabel)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(
                                            onClick = {
                                                addCategoryTargetTxId = null
                                                newCategoryDraft = ""
                                                showAddCategoryDialog = true
                                            },
                                            modifier = Modifier.testTag("statement_add_category_btn")
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Category")
                                        }
                                        if (selectedCategoryFilterLabel != null) {
                                            TextButton(
                                                onClick = {
                                                    selectedCategoryFilter = null
                                                    selectedCategoryFilterLabel = null
                                                },
                                                modifier = Modifier.testTag("statement_clear_cat_filter")
                                            ) {
                                                Text("Show All")
                                            }
                                        }
                                    }
                                }

                                monthCategoryBreakdown.forEach { slice ->
                                    val isSelected = selectedCategoryFilterLabel != null &&
                                        selectedCategoryFilterLabel.equals(slice.displayName, ignoreCase = true)
                                    CategoryBreakdownRow(
                                        slice = slice,
                                        isSelected = isSelected,
                                        onClick = {
                                            if (isSelected) {
                                                selectedCategoryFilter = null
                                                selectedCategoryFilterLabel = null
                                            } else {
                                                selectedCategoryFilter = slice.category
                                                selectedCategoryFilterLabel = slice.displayName
                                            }
                                            selectedTypeFilter = TxTypeFilter.EXPENSES
                                        }
                                    )
                                }

                                HorizontalDivider()

                                Text(
                                    text = "Export Categorized Monthly Report",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            StatementExporter.exportCategorizedStatementExcelAndShare(
                                                context = context,
                                                periodLabel = monthPeriodLabel,
                                                sourceLabel = summary.sourceLabel,
                                                transactions = monthScopedTransactions,
                                                breakdown = monthCategoryBreakdown
                                            ).onFailure {
                                                onShowMessage(it.localizedMessage ?: "Excel export failed")
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("statement_export_excel_button")
                                    ) {
                                        Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Export Excel", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            StatementExporter.exportCategorizedStatementPdfAndShare(
                                                context = context,
                                                periodLabel = monthPeriodLabel,
                                                sourceLabel = summary.sourceLabel,
                                                transactions = monthScopedTransactions,
                                                breakdown = monthCategoryBreakdown
                                            ).onFailure {
                                                onShowMessage(it.localizedMessage ?: "PDF export failed")
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("statement_export_pdf_button")
                                    ) {
                                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Export PDF", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Target Wallet + Filter + Select All Strip
                item(key = "statement_controls_bar") {
                    ContraCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (wallets.isNotEmpty()) {
                                Text(
                                    text = "Import Destination Wallet",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(wallets, key = { it.id }) { wallet ->
                                        FilterChip(
                                            selected = chosenWallet?.id == wallet.id,
                                            onClick = { selectedWalletId = wallet.id },
                                            label = { Text(wallet.name) },
                                            modifier = Modifier.testTag("statement_wallet_${wallet.id}")
                                        )
                                    }
                                }
                                HorizontalDivider()
                            }

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(TxTypeFilter.entries, key = { it.name }) { typeFilter ->
                                    FilterChip(
                                        selected = selectedTypeFilter == typeFilter,
                                        onClick = {
                                            selectedTypeFilter = typeFilter
                                            if (typeFilter == TxTypeFilter.CREDITS) {
                                                selectedCategoryFilter = null
                                                selectedCategoryFilterLabel = null
                                            }
                                        },
                                        label = { Text(typeFilter.label) },
                                        modifier = Modifier.testTag("statement_filter_${typeFilter.name.lowercase()}")
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Expense Details (${filteredTransactions.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(
                                        onClick = { onSelectAll(true, selectedCategoryFilter, selectedCategoryFilterLabel) },
                                        modifier = Modifier.testTag("statement_select_all_btn")
                                    ) {
                                        Text("Select All")
                                    }
                                    TextButton(
                                        onClick = { onSelectAll(false, selectedCategoryFilter, selectedCategoryFilterLabel) },
                                        modifier = Modifier.testTag("statement_unselect_all_btn")
                                    ) {
                                        Icon(Icons.Default.ClearAll, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("None")
                                    }
                                }
                            }
                        }
                    }
                }

                // 5. Detailed Line-by-Line Transactions with Editable Category & Full Narration Details
                items(
                    items = filteredTransactions,
                    key = { it.id }
                ) { tx ->
                    StatementTransactionDetailCard(
                        tx = tx,
                        customCategories = customCategories,
                        onToggleSelect = { onToggleSelectItem(tx.id) },
                        onChangeCategory = { cat, customName -> onUpdateItemCategory(tx.id, cat, customName) },
                        onEditDateTime = {
                            dateTimeTargetTx = tx
                            dateTimeWorkingMillis = tx.dateMillis
                            showTxDatePicker = true
                        },
                        onRequestAddCategory = {
                            addCategoryTargetTxId = tx.id
                            newCategoryDraft = ""
                            showAddCategoryDialog = true
                        }
                    )
                }
            } else if (!state.isAnalyzing) {
                item(key = "statement_empty_guide") {
                    ContraCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ReceiptLong,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "What this reader extracts automatically",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "• GPay Exports & Screenshots: Merchant/Payee name, Paid vs Received, UPI Transaction ID, and exact date & time.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "• Bank Statements (PDF, CSV, Excel): Skips bank headers/balances, reads Debit vs Credit, cleans UPI/IMPS/NEFT/Card narrations, and keeps full bank details.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "• Smart Category Summary: Groups spending using your past months' history & custom categories, with 1-tap editing before saving.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 6. Previously Imported Months (Edit individual rows or delete an entire imported month to re-upload cleanly)
            if (importedMonthGroups.isNotEmpty()) {
                item(key = "previously_imported_months_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Imported Months (${importedMonthGroups.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Edit past imported entries or delete a month to re-upload (manual entries stay safe)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                items(importedMonthGroups, key = { "imp_month_${it.monthKey}" }) { group ->
                    val isExpanded = expandedImportedMonthKey == group.monthKey
                    ImportedMonthCard(
                        group = group,
                        isExpanded = isExpanded,
                        onToggleExpand = {
                            expandedImportedMonthKey = if (isExpanded) null else group.monthKey
                        },
                        onEditEntry = onEditImportedEntry,
                        onDeleteMonth = {
                            pendingDeleteMonth = group.monthKey to group.monthLabel
                        }
                    )
                }
            }
        }
    }

    if (showAddCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showAddCategoryDialog = false },
            title = { Text("Add Custom Category") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Create a category like Medical, Kids School, Rent, or Pet Care. ContraPay will remember it for future months.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newCategoryDraft,
                        onValueChange = { newCategoryDraft = it.take(32) },
                        label = { Text("Category Name") },
                        placeholder = { Text("e.g. Medical, School Fees") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("statement_new_category_input")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cleaned = newCategoryDraft.trim().replace(Regex("""\s+"""), " ")
                            .replace("[", "").replace("]", "").take(32)
                        val targetId = addCategoryTargetTxId
                        if (cleaned.length >= 2) {
                            onAddCustomCategory(cleaned) { savedName ->
                                if (targetId != null) {
                                    onUpdateItemCategory(targetId, LedgerCategory.OTHER, savedName)
                                }
                            }
                            showAddCategoryDialog = false
                            addCategoryTargetTxId = null
                        }
                    },
                    enabled = newCategoryDraft.trim().length >= 2,
                    modifier = Modifier.testTag("statement_confirm_new_category_btn")
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddCategoryDialog = false
                    addCategoryTargetTxId = null
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    pendingDeleteMonth?.let { (mKey, mLabel) ->
        val count = importedMonthGroups.firstOrNull { it.monthKey == mKey }?.entries?.size ?: 0
        AlertDialog(
            onDismissRequest = { pendingDeleteMonth = null },
            title = { Text("Delete $mLabel Imports?") },
            text = {
                Text(
                    "This deletes $count imported transaction(s) from $mLabel (GPay / Bank Statement) so you can re-upload a complete statement cleanly. Your manually added entries will NOT be touched."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteImportedMonth(mKey, mLabel)
                        if (expandedImportedMonthKey == mKey) expandedImportedMonthKey = null
                        pendingDeleteMonth = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_imported_month_btn")
                ) {
                    Text("Delete $mLabel")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteMonth = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    val activeDateTarget = dateTimeTargetTx
    if (showTxDatePicker && activeDateTarget != null) {
        val localCal = remember(dateTimeWorkingMillis) {
            Calendar.getInstance().apply { timeInMillis = dateTimeWorkingMillis }
        }
        val initialUtcMillis = remember(dateTimeWorkingMillis) {
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(
                    localCal.get(Calendar.YEAR),
                    localCal.get(Calendar.MONTH),
                    localCal.get(Calendar.DAY_OF_MONTH)
                )
            }.timeInMillis
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
        DatePickerDialog(
            onDismissRequest = {
                showTxDatePicker = false
                dateTimeTargetTx = null
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedUtc = datePickerState.selectedDateMillis
                        if (selectedUtc != null) {
                            val utcPicked = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = selectedUtc
                            }
                            val merged = Calendar.getInstance().apply {
                                timeInMillis = dateTimeWorkingMillis
                                set(Calendar.YEAR, utcPicked.get(Calendar.YEAR))
                                set(Calendar.MONTH, utcPicked.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, utcPicked.get(Calendar.DAY_OF_MONTH))
                            }
                            dateTimeWorkingMillis = merged.timeInMillis
                        }
                        showTxDatePicker = false
                        showTxTimePicker = true
                    },
                    modifier = Modifier.testTag("confirm_stmt_date_button")
                ) {
                    Text("Next: Time")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showTxDatePicker = false
                        dateTimeTargetTx = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTxTimePicker && activeDateTarget != null) {
        val localCal = remember(dateTimeWorkingMillis) {
            Calendar.getInstance().apply { timeInMillis = dateTimeWorkingMillis }
        }
        val timePickerState = rememberTimePickerState(
            initialHour = localCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = localCal.get(Calendar.MINUTE),
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = {
                showTxTimePicker = false
                dateTimeTargetTx = null
            },
            title = { Text("Set Exact Time") },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TimePicker(state = timePickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val merged = Calendar.getInstance().apply {
                            timeInMillis = dateTimeWorkingMillis
                            set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                            set(Calendar.MINUTE, timePickerState.minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        onUpdateItemDateTime(activeDateTarget.id, merged.timeInMillis)
                        showTxTimePicker = false
                        dateTimeTargetTx = null
                    },
                    modifier = Modifier.testTag("confirm_stmt_time_button")
                ) {
                    Text("Save Date & Time")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        // Save date change even if user skips adjusting time
                        onUpdateItemDateTime(activeDateTarget.id, dateTimeWorkingMillis)
                        showTxTimePicker = false
                        dateTimeTargetTx = null
                    }
                ) {
                    Text("Keep Time")
                }
            }
        )
    }
}

private data class ImportedMonthSummary(
    val monthKey: String,
    val monthLabel: String,
    val sourcesLabel: String,
    val entries: List<LedgerEntry>,
    val expensePaise: Long,
    val creditPaise: Long
)

@Composable
private fun ImportedMonthCard(
    group: ImportedMonthSummary,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onEditEntry: (LedgerEntry) -> Unit,
    onDeleteMonth: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    ContraCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("imported_month_card_${group.monthKey}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.monthLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${group.entries.size} entries • ${group.sourcesLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = ContraPaiseEngine.formatInr(group.expensePaise),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = tokens.owedAccent
                    )
                    if (group.creditPaise > 0L) {
                        Text(
                            text = "+${ContraPaiseEngine.formatInr(group.creditPaise)} credits",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = tokens.receivableAccent
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onToggleExpand,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("view_imported_month_${group.monthKey}")
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (isExpanded) "Hide Rows" else "View / Edit", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onDeleteMonth,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("delete_imported_month_${group.monthKey}")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete Month", maxLines = 1)
                }
            }

            if (isExpanded) {
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    group.entries.forEach { entry ->
                        val isCredit = entry.entryTypeEnum == EntryType.CREDIT_VARAVU
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onEditEntry(entry) }
                                .testTag("edit_imported_entry_${entry.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append(formatShortDate(entry.entryDateMillis))
                                            append(" • ")
                                            append(entry.effectiveCategoryLabel)
                                            entry.importSourceLabel?.let { append(" • $it") }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = (if (isCredit) "+" else "-") + ContraPaiseEngine.formatInr(entry.amountPaise),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = if (isCredit) tokens.receivableAccent else tokens.owedAccent
                                )
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit imported entry",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryBreakdownRow(
    slice: CategorySpendBreakdown,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("statement_cat_row_${slice.displayName.lowercase().replace(' ', '_')}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categoryIcon(slice.category),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = slice.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${slice.count} ${if (slice.count == 1) "expense" else "expenses"} • ${slice.sharePercent}% of spend",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = ContraPaiseEngine.formatInr(slice.totalPaise),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = tokens.owedAccent
                )
            }
            LinearProgressIndicator(
                progress = { (slice.sharePercent / 100f).coerceIn(0.02f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
            )
        }
    }
}

@Composable
private fun StatementTransactionDetailCard(
    tx: ParsedStatementTransaction,
    customCategories: List<String>,
    onToggleSelect: () -> Unit,
    onChangeCategory: (LedgerCategory, String?) -> Unit,
    onEditDateTime: () -> Unit,
    onRequestAddCategory: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    var showCategoryMenu by remember { mutableStateOf(false) }
    val isCredit = tx.entryType == EntryType.CREDIT_VARAVU
    val isSelfTransfer = tx.entryType == EntryType.CONTRA_OFFSET
    val amountAccent = when {
        isSelfTransfer -> MaterialTheme.colorScheme.onSurfaceVariant
        isCredit -> tokens.receivableAccent
        else -> tokens.owedAccent
    }
    val amountPrefix = when {
        isSelfTransfer -> ""
        isCredit -> "+"
        else -> "-"
    }
    val typeLabel = when {
        isSelfTransfer -> "Self Transfer"
        isCredit -> "Credit"
        else -> "Expense"
    }

    ContraCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("statement_tx_card_${tx.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(
                    checked = tx.selected,
                    onCheckedChange = { onToggleSelect() },
                    modifier = Modifier.testTag("statement_tx_check_${tx.id}")
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tx.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onEditDateTime)
                            .padding(vertical = 2.dp, horizontal = 2.dp)
                            .testTag("statement_tx_date_btn_${tx.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = "Edit date and time",
                            tint = if (tx.hasExplicitTime) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = buildString {
                                append(tx.dateLabel)
                                if (!tx.hasExplicitTime) append(" • Add time")
                                tx.paymentChannel?.let { append(" • $it") }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (tx.hasExplicitTime) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = amountPrefix + ContraPaiseEngine.formatInr(tx.amountPaise),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = amountAccent
                    )
                    Text(
                        text = typeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = amountAccent
                    )
                }
            }

            // Full narration / UPI / reference details
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Expense Details",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = tx.rawDetails,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!tx.payeeUpiId.isNullOrBlank()) {
                        Text(
                            text = "UPI ID: ${tx.payeeUpiId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Category picker + duplicate status pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { showCategoryMenu = true }
                            .testTag("statement_tx_cat_btn_${tx.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = categoryIcon(tx.category),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = tx.effectiveCategoryLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Icon(
                                imageVector = Icons.Default.SwapVert,
                                contentDescription = "Change category",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showCategoryMenu,
                        onDismissRequest = { showCategoryMenu = false }
                    ) {
                        LedgerCategory.entries.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat.displayName) },
                                leadingIcon = {
                                    Icon(categoryIcon(cat), contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    onChangeCategory(cat, null)
                                    showCategoryMenu = false
                                }
                            )
                        }
                        if (customCategories.isNotEmpty()) {
                            HorizontalDivider()
                            customCategories.forEach { customName ->
                                DropdownMenuItem(
                                    text = { Text(customName) },
                                    leadingIcon = {
                                        Icon(categoryIcon(LedgerCategory.OTHER), contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    onClick = {
                                        onChangeCategory(LedgerCategory.OTHER, customName)
                                        showCategoryMenu = false
                                    }
                                )
                            }
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Add Category...", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary) },
                            leadingIcon = {
                                Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showCategoryMenu = false
                                onRequestAddCategory()
                            }
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (tx.learnedFromPast) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = "Smart category match",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Text(
                            text = tx.categoryReason,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (tx.learnedFromPast) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (tx.isDuplicateCandidate) {
                        SemanticStatusPill(label = "Already in Ledger", tone = BadgeTone.AWAITING)
                    }
                }
            }
        }
    }
}
