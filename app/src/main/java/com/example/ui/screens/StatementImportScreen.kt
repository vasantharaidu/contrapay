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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.data.StatementExporter
import com.example.domain.CategorySpendBreakdown
import com.example.domain.ContraPaiseEngine
import com.example.domain.ParsedStatementTransaction
import com.example.domain.StatementAnalysisSummary
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.ui.components.categoryIcon
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.viewmodel.StatementImportUiState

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
    onRequestPickFile: () -> Unit,
    onRequestPickScreenshot: () -> Unit,
    onAnalyzeText: (rawText: String, sourceLabel: String) -> Unit,
    onToggleSelectItem: (String) -> Unit,
    onSelectAll: (Boolean, LedgerCategory?) -> Unit,
    onUpdateItemCategory: (String, LedgerCategory) -> Unit,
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
    var selectedTypeFilter by remember { mutableStateOf(TxTypeFilter.ALL) }
    var selectedWalletId by rememberSaveable(wallets) {
        mutableStateOf(wallets.firstOrNull()?.id.orEmpty())
    }
    val chosenWallet = remember(wallets, selectedWalletId) {
        wallets.firstOrNull { it.id == selectedWalletId } ?: wallets.firstOrNull()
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
    val filteredTransactions = remember(monthScopedTransactions, selectedCategoryFilter, selectedTypeFilter) {
        monthScopedTransactions.filter { tx ->
            val catOk = selectedCategoryFilter == null || tx.category == selectedCategoryFilter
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
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (selectedCategoryFilter != null) {
                                        TextButton(
                                            onClick = { selectedCategoryFilter = null },
                                            modifier = Modifier.testTag("statement_clear_cat_filter")
                                        ) {
                                            Text("Show All")
                                        }
                                    } else {
                                        Text(
                                            text = "Tap category to filter",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                monthCategoryBreakdown.forEach { slice ->
                                    CategoryBreakdownRow(
                                        slice = slice,
                                        isSelected = selectedCategoryFilter == slice.category,
                                        onClick = {
                                            selectedCategoryFilter = if (selectedCategoryFilter == slice.category) {
                                                null
                                            } else {
                                                slice.category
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
                                        onClick = { onSelectAll(true, selectedCategoryFilter) },
                                        modifier = Modifier.testTag("statement_select_all_btn")
                                    ) {
                                        Text("Select All")
                                    }
                                    TextButton(
                                        onClick = { onSelectAll(false, selectedCategoryFilter) },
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
                        onToggleSelect = { onToggleSelectItem(tx.id) },
                        onChangeCategory = { cat -> onUpdateItemCategory(tx.id, cat) }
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
                                text = "• GPay Exports & Screenshots: Merchant/Payee name, Paid vs Received, UPI Transaction ID, and date.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "• Bank Statements (PDF, CSV, Excel): Skips bank headers/balances, reads Debit vs Credit, cleans UPI/IMPS/NEFT/Card narrations, and keeps full bank details.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "• Smart Category Summary: Groups spending into Dining, Groceries, Fuel, Utilities, Broadband, EMIs, and Online Shopping, with 1-tap category editing before saving.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
            .testTag("statement_cat_row_${slice.category.name}")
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
                        text = slice.category.displayName,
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
    onToggleSelect: () -> Unit,
    onChangeCategory: (LedgerCategory) -> Unit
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
                    Text(
                        text = tx.dateLabel + (tx.paymentChannel?.let { " • $it" } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                                text = tx.category.displayName,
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
                                    onChangeCategory(cat)
                                    showCategoryMenu = false
                                }
                            )
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = tx.categoryReason,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (tx.isDuplicateCandidate) {
                        SemanticStatusPill(label = "Already in Ledger", tone = BadgeTone.AWAITING)
                    }
                }
            }
        }
    }
}
