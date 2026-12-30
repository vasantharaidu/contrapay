package com.example.data

import com.example.domain.CategorySpendBreakdown
import com.example.domain.ContraPaiseEngine
import com.example.domain.ParsedStatementTransaction
import com.example.viewmodel.ContraDashboardData
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure-Kotlin OOXML (.xlsx) workbook builder — zero third-party POI bloat.
 * Produces genuine, multi-sheet Excel workbooks with:
 *  - Branded Executive Navy headers & indigo section bands
 *  - Zebra-striped data rows with crisp slate borders
 *  - Native Indian Rupee currency formatting (₹#,##0.00) & percentage formatting
 *  - Live Excel =SUM(...) reconciliation formulas
 *  - Frozen header panes and fitted column widths
 *
 * All monetary math stays in exact Long paise; decimal strings are formatted directly via /100 and %100.
 */
object ExcelWorkbookExporter {

    // Style indices matching stylesXml()
    private const val ST_NORMAL = 0
    private const val ST_BANNER = 1
    private const val ST_SUBTITLE = 2
    private const val ST_SECTION = 3
    private const val ST_HEADER = 4
    private const val ST_DATA = 5
    private const val ST_DATA_ALT = 6
    private const val ST_INR = 7
    private const val ST_INR_ALT = 8
    private const val ST_INR_POS = 9
    private const val ST_INR_NEG = 10
    private const val ST_TOTAL_LABEL = 11
    private const val ST_TOTAL_INR = 12
    private const val ST_PCT = 13
    private const val ST_META_KEY = 14
    private const val ST_META_VAL = 15

    private sealed interface XCell {
        val style: Int
        data class Text(val value: String, override val style: Int = ST_DATA) : XCell
        data class Paise(val paise: Long, override val style: Int = ST_INR) : XCell
        data class WholeNumber(val value: Long, override val style: Int = ST_DATA) : XCell
        data class PercentInt(val pct: Int, override val style: Int = ST_PCT) : XCell
        data class Formula(val formula: String, override val style: Int = ST_TOTAL_INR) : XCell
    }

    private data class XRow(
        val cells: List<XCell>,
        val heightPt: Int? = null
    )

    private data class XSheet(
        val name: String,
        val colWidths: List<Int>,
        val rows: List<XRow>,
        val mergedRanges: List<String> = emptyList(),
        val freezeRows: Int = 0
    )

    fun writeMonthlyReconciliationWorkbook(
        outFile: File,
        ownerName: String,
        monthKey: String, // "YYYY-MM" or "ALL"
        data: ContraDashboardData,
        carryForwardPreviousClosing: Boolean = true
    ) {
        val dateFmt = SimpleDateFormat("dd-MMM-yyyy", Locale.US)
        val generatedAt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date())
        val balanceSummary = StatementExporter.computePeriodBalances(data, monthKey, carryForwardPreviousClosing)
        val filteredEntries = balanceSummary.rows.map { it.entry }

        val periodLabel = if (monthKey == "ALL") "All-Time Complete Ledger" else "Monthly Reconciliation — $monthKey"

        val sheets = listOf(
            buildExecutiveSummarySheet(ownerName, periodLabel, generatedAt, monthKey, balanceSummary, filteredEntries, data),
            buildMonthlyExpensesSheet(periodLabel, balanceSummary, dateFmt),
            buildBudgetsAndRecurringSheet(periodLabel, monthKey, filteredEntries, data),
            buildContraReconciliationSheet(periodLabel, data),
            buildSharedGroupsSheet(periodLabel, data)
        )

        writeWorkbookZip(outFile, sheets)
    }

    fun writeCategorizedStatementWorkbook(
        outFile: File,
        periodLabel: String,
        sourceLabel: String,
        transactions: List<ParsedStatementTransaction>,
        breakdown: List<CategorySpendBreakdown>
    ) {
        val generatedAt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date())
        val totalExpensePaise = transactions.filter { it.entryType == EntryType.DEBIT_SELAVU }.sumOf { it.amountPaise }
        val totalCreditPaise = transactions.filter { it.entryType == EntryType.CREDIT_VARAVU }.sumOf { it.amountPaise }

        val summaryRows = mutableListOf<XRow>()
        summaryRows += XRow(
            cells = listOf(
                XCell.Text("ContraPay — Category-Wise Monthly Expense Report", ST_BANNER),
                XCell.Text("", ST_BANNER),
                XCell.Text("", ST_BANNER),
                XCell.Text("", ST_BANNER)
            ),
            heightPt = 28
        )
        summaryRows += XRow(
            cells = listOf(
                XCell.Text("Period: $periodLabel  •  Source: $sourceLabel  •  Generated $generatedAt", ST_SUBTITLE),
                XCell.Text("", ST_SUBTITLE),
                XCell.Text("", ST_SUBTITLE),
                XCell.Text("", ST_SUBTITLE)
            ),
            heightPt = 20
        )
        summaryRows += XRow(listOf(XCell.Text("Total Expenses (Debit)", ST_META_KEY), XCell.Paise(totalExpensePaise, ST_INR_NEG), XCell.Text("Total Credits / Refunds", ST_META_KEY), XCell.Paise(totalCreditPaise, ST_INR_POS)))
        summaryRows += XRow(listOf(XCell.Text("Transactions Count", ST_META_KEY), XCell.WholeNumber(transactions.size.toLong(), ST_META_VAL), XCell.Text("Categories Count", ST_META_KEY), XCell.WholeNumber(breakdown.size.toLong(), ST_META_VAL)))
        summaryRows += XRow(emptyList())
        summaryRows += XRow(
            cells = listOf(
                XCell.Text("Category", ST_HEADER),
                XCell.Text("Expense Count", ST_HEADER),
                XCell.Text("Share (%)", ST_HEADER),
                XCell.Text("Total Amount (INR)", ST_HEADER)
            ),
            heightPt = 22
        )

        val firstDataRow = summaryRows.size + 1
        breakdown.forEachIndexed { idx, slice ->
            val alt = idx % 2 == 1
            summaryRows += XRow(
                listOf(
                    XCell.Text(slice.category.displayName, if (alt) ST_DATA_ALT else ST_DATA),
                    XCell.WholeNumber(slice.count.toLong(), if (alt) ST_DATA_ALT else ST_DATA),
                    XCell.PercentInt(slice.sharePercent, ST_PCT),
                    XCell.Paise(slice.totalPaise, if (alt) ST_INR_ALT else ST_INR)
                )
            )
        }
        val lastDataRow = summaryRows.size
        summaryRows += XRow(
            listOf(
                XCell.Text("TOTAL MONTHLY EXPENSES", ST_TOTAL_LABEL),
                XCell.Formula("SUM(B$firstDataRow:B$lastDataRow)", ST_TOTAL_LABEL),
                XCell.Text("100%", ST_TOTAL_LABEL),
                XCell.Formula("SUM(D$firstDataRow:D$lastDataRow)", ST_TOTAL_INR)
            )
        )

        val detailRows = mutableListOf<XRow>()
        detailRows += XRow(
            cells = listOf(
                XCell.Text("Detailed Categorized Expenses — $periodLabel", ST_BANNER),
                XCell.Text("", ST_BANNER),
                XCell.Text("", ST_BANNER),
                XCell.Text("", ST_BANNER),
                XCell.Text("", ST_BANNER),
                XCell.Text("", ST_BANNER),
                XCell.Text("", ST_BANNER)
            ),
            heightPt = 26
        )
        detailRows += XRow(
            cells = listOf(
                XCell.Text("Date", ST_HEADER),
                XCell.Text("Merchant / Payee", ST_HEADER),
                XCell.Text("Category", ST_HEADER),
                XCell.Text("Type", ST_HEADER),
                XCell.Text("UPI / App Channel", ST_HEADER),
                XCell.Text("Expense Details & UPI ID", ST_HEADER),
                XCell.Text("Amount (INR)", ST_HEADER)
            ),
            heightPt = 22
        )
        transactions.forEachIndexed { idx, tx ->
            val alt = idx % 2 == 1
            val textStyle = if (alt) ST_DATA_ALT else ST_DATA
            val amtStyle = if (tx.entryType == EntryType.CREDIT_VARAVU) ST_INR_POS else if (alt) ST_INR_ALT else ST_INR
            detailRows += XRow(
                listOf(
                    XCell.Text(tx.dateLabel, textStyle),
                    XCell.Text(tx.title, textStyle),
                    XCell.Text(tx.category.displayName, textStyle),
                    XCell.Text(if (tx.entryType == EntryType.CREDIT_VARAVU) "Credit" else "Expense", textStyle),
                    XCell.Text(tx.paymentChannel ?: tx.source.label, textStyle),
                    XCell.Text(tx.rawDetails, textStyle),
                    XCell.Paise(tx.amountPaise, amtStyle)
                )
            )
        }

        val sheets = listOf(
            XSheet(
                name = "Category Summary",
                colWidths = listOf(28, 18, 14, 22),
                rows = summaryRows,
                mergedRanges = listOf("A1:D1", "A2:D2"),
                freezeRows = 6
            ),
            XSheet(
                name = "Expense Details",
                colWidths = listOf(16, 26, 22, 12, 18, 48, 18),
                rows = detailRows,
                mergedRanges = listOf("A1:G1"),
                freezeRows = 2
            )
        )
        writeWorkbookZip(outFile, sheets)
    }

    fun writeRecurringImportTemplate(outFile: File) {
        FileOutputStream(outFile).use { fos ->
            writeRecurringImportTemplateToStream(fos)
        }
    }

    fun writeRecurringImportTemplateToStream(outStream: java.io.OutputStream) {
        val rows = listOf(
            XRow(
                cells = listOf(
                    XCell.Text("ContraPay — Recurring Expenses Import Template", ST_BANNER),
                    XCell.Text("", ST_BANNER),
                    XCell.Text("", ST_BANNER),
                    XCell.Text("", ST_BANNER),
                    XCell.Text("", ST_BANNER),
                    XCell.Text("", ST_BANNER)
                ),
                heightPt = 28
            ),
            XRow(
                cells = listOf(
                    XCell.Text("Title", ST_HEADER),
                    XCell.Text("Budget Amount (INR)", ST_HEADER),
                    XCell.Text("Frequency", ST_HEADER),
                    XCell.Text("Due Day (Mon-Sun or 1-31)", ST_HEADER),
                    XCell.Text("Category", ST_HEADER),
                    XCell.Text("Payee UPI ID (Optional)", ST_HEADER)
                ),
                heightPt = 22
            ),
            XRow(
                listOf(
                    XCell.Text("Daily Newspaper", ST_DATA),
                    XCell.Paise(30000L, ST_INR),
                    XCell.Text("Daily", ST_DATA),
                    XCell.WholeNumber(1L, ST_DATA),
                    XCell.Text("Other", ST_DATA),
                    XCell.Text("", ST_DATA)
                )
            ),
            XRow(
                listOf(
                    XCell.Text("Milk Delivery", ST_DATA_ALT),
                    XCell.Paise(42000L, ST_INR_ALT),
                    XCell.Text("Weekly", ST_DATA_ALT),
                    XCell.Text("Sun", ST_DATA_ALT),
                    XCell.Text("Groceries", ST_DATA_ALT),
                    XCell.Text("", ST_DATA_ALT)
                )
            ),
            XRow(
                listOf(
                    XCell.Text("Fresh Fruits", ST_DATA),
                    XCell.Paise(50000L, ST_INR),
                    XCell.Text("Weekly", ST_DATA),
                    XCell.Text("Sat", ST_DATA),
                    XCell.Text("Groceries", ST_DATA),
                    XCell.Text("", ST_DATA)
                )
            ),
            XRow(
                listOf(
                    XCell.Text("Vegetables & Greens", ST_DATA_ALT),
                    XCell.Paise(60000L, ST_INR_ALT),
                    XCell.Text("Weekly", ST_DATA_ALT),
                    XCell.Text("Wed", ST_DATA_ALT),
                    XCell.Text("Groceries", ST_DATA_ALT),
                    XCell.Text("", ST_DATA_ALT)
                )
            ),
            XRow(
                listOf(
                    XCell.Text("ACT Fibernet", ST_DATA),
                    XCell.Paise(117900L, ST_INR),
                    XCell.Text("Monthly", ST_DATA),
                    XCell.WholeNumber(15L, ST_DATA),
                    XCell.Text("Broadband / Mobile", ST_DATA),
                    XCell.Text("actfibernet@icici", ST_DATA)
                )
            ),
            XRow(
                listOf(
                    XCell.Text("Electricity EB Bill", ST_DATA_ALT),
                    XCell.Paise(185000L, ST_INR_ALT),
                    XCell.Text("Monthly", ST_DATA_ALT),
                    XCell.WholeNumber(5L, ST_DATA_ALT),
                    XCell.Text("Utilities", ST_DATA_ALT),
                    XCell.Text("", ST_DATA_ALT)
                )
            )
        )

        val sheet = XSheet(
            name = "Recurring Template",
            colWidths = listOf(28, 20, 14, 24, 20, 26),
            rows = rows,
            mergedRanges = listOf("A1:F1"),
            freezeRows = 2
        )
        writeWorkbookZipToStream(outStream, listOf(sheet))
    }

    private fun buildExecutiveSummarySheet(
        ownerName: String,
        periodLabel: String,
        generatedAt: String,
        monthKey: String,
        balanceSummary: PeriodBalanceSummary,
        filteredEntries: List<LedgerEntry>,
        data: ContraDashboardData
    ): XSheet {
        val rows = mutableListOf<XRow>()
        val merges = mutableListOf<String>()

        // Row 1: Executive Banner
        rows += XRow(
            listOf(
                XCell.Text("CONTRAPAY — MONTHLY FINANCIAL & RECONCILIATION REPORT", ST_BANNER),
                XCell.Text("", ST_BANNER),
                XCell.Text("", ST_BANNER),
                XCell.Text("", ST_BANNER),
                XCell.Text("", ST_BANNER),
                XCell.Text("", ST_BANNER)
            ),
            heightPt = 30
        )
        merges += "A1:F1"

        // Row 2: Subtitle
        rows += XRow(
            listOf(
                XCell.Text("$periodLabel  |  Account Holder: $ownerName  |  Generated: $generatedAt", ST_SUBTITLE),
                XCell.Text("", ST_SUBTITLE),
                XCell.Text("", ST_SUBTITLE),
                XCell.Text("", ST_SUBTITLE),
                XCell.Text("", ST_SUBTITLE),
                XCell.Text("", ST_SUBTITLE)
            ),
            heightPt = 20
        )
        merges += "A2:F2"

        rows += XRow(listOf(XCell.Text("", ST_NORMAL)))

        val periodCredits = balanceSummary.periodCreditsPaise
        val periodDebits = balanceSummary.periodDebitsPaise
        val periodNetCashflow = periodCredits - periodDebits

        val totalRecurringBudget = data.bills.filter { it.active }.sumOf { it.amountPaise }
        val totalRecurringActual = data.bills.filter { it.active }.sumOf { bill ->
            if (bill.frequencyEnum == BillFrequency.DAILY) {
                data.dailyBillSpentPaise[bill.id] ?: 0L
            } else {
                bill.lastActualPaidPaise ?: 0L
            }
        }

        // Section 1: Executive Reconciliation KPIs (including Opening & Closing Balances)
        val sec1Row = rows.size + 1
        rows += sectionRow("1. EXECUTIVE CASHFLOW, OPENING & CLOSING BALANCE RECONCILIATION", 6)
        merges += "A$sec1Row:F$sec1Row"

        rows += XRow(
            listOf(
                XCell.Text("Reconciliation Metric", ST_HEADER),
                XCell.Text("Amount (INR)", ST_HEADER),
                XCell.Text("Count / Notes", ST_HEADER),
                XCell.Text("Balance & Contra Metric", ST_HEADER),
                XCell.Text("Amount (INR)", ST_HEADER),
                XCell.Text("Status", ST_HEADER)
            ),
            heightPt = 22
        )

        rows += XRow(
            listOf(
                XCell.Text("Opening Balance (Brought Forward)", ST_META_KEY),
                XCell.Paise(balanceSummary.openingBalancePaise, ST_INR),
                XCell.Text("Start of ${balanceSummary.periodLabel}", ST_DATA),
                XCell.Text("Closing Balance (Carried Forward)", ST_META_KEY),
                XCell.Paise(
                    balanceSummary.closingBalancePaise,
                    if (balanceSummary.closingBalancePaise >= 0L) ST_INR_POS else ST_INR_NEG
                ),
                XCell.Text("Opening + Credits - Debits", ST_DATA)
            )
        )
        rows += XRow(
            listOf(
                XCell.Text("Period Income (Varavu / Credits)", ST_META_KEY),
                XCell.Paise(periodCredits, ST_INR_POS),
                XCell.Text("${filteredEntries.count { it.entryTypeEnum == EntryType.CREDIT_VARAVU }} credit entries", ST_DATA_ALT),
                XCell.Text("Contra Receivables (They Owe You)", ST_META_KEY),
                XCell.Paise(data.netPosition.totalReceivablesPaise, ST_INR_POS),
                XCell.Text("${data.contraSummaries.count { it.netBalancePaise > 0L }} contacts", ST_DATA_ALT)
            )
        )
        rows += XRow(
            listOf(
                XCell.Text("Period Expenses (Selavu / Debits)", ST_META_KEY),
                XCell.Paise(periodDebits, ST_INR_NEG),
                XCell.Text("${filteredEntries.count { it.entryTypeEnum == EntryType.DEBIT_SELAVU }} debit entries", ST_DATA),
                XCell.Text("Contra Payables (You Owe Them)", ST_META_KEY),
                XCell.Paise(data.netPosition.totalPayablesPaise, ST_INR_NEG),
                XCell.Text("${data.contraSummaries.count { it.netBalancePaise < 0L }} contacts", ST_DATA)
            )
        )
        rows += XRow(
            listOf(
                XCell.Text("Period Net Savings / Cashflow", ST_META_KEY),
                XCell.Paise(periodNetCashflow, if (periodNetCashflow >= 0L) ST_INR_POS else ST_INR_NEG),
                XCell.Text("Credits minus Debits (${balanceSummary.periodLabel})", ST_DATA_ALT),
                XCell.Text("Net Worth (Wallets + Net Contra)", ST_META_KEY),
                XCell.Paise(data.netPosition.netWorthPaise, if (data.netPosition.netWorthPaise >= 0L) ST_INR_POS else ST_INR_NEG),
                XCell.Text("Contra Netted: ${ContraPaiseEngine.formatInr(data.netPosition.totalContraNettedPaise)}", ST_DATA_ALT)
            )
        )
        rows += XRow(
            listOf(
                XCell.Text("Active Recurring Bills Budget", ST_META_KEY),
                XCell.Paise(totalRecurringBudget, ST_INR),
                XCell.Text("Spent / Paid: ${ContraPaiseEngine.formatInr(totalRecurringActual)}", ST_DATA),
                XCell.Text("Active Wallets Tracked", ST_META_KEY),
                XCell.WholeNumber(data.wallets.size.toLong(), ST_DATA),
                XCell.Text("${filteredEntries.size} entries in period", ST_DATA)
            )
        )

        rows += XRow(listOf(XCell.Text("", ST_NORMAL)))

        // Section 2: Wallet-by-Wallet Opening & Closing Balance Reconciliation
        val sec2Row = rows.size + 1
        rows += sectionRow("2. WALLET-BY-WALLET OPENING & CLOSING BALANCE (${balanceSummary.periodLabel})", 6)
        merges += "A$sec2Row:F$sec2Row"

        rows += XRow(
            listOf(
                XCell.Text("Wallet Name", ST_HEADER),
                XCell.Text("Type", ST_HEADER),
                XCell.Text("Opening Balance", ST_HEADER),
                XCell.Text("Period Credits (+)", ST_HEADER),
                XCell.Text("Period Debits (-)", ST_HEADER),
                XCell.Text("Closing Balance", ST_HEADER)
            ),
            heightPt = 22
        )

        val walletStartRow = rows.size + 1
        balanceSummary.walletBalances.forEachIndexed { idx, wb ->
            val alt = idx % 2 == 1
            val txtStyle = if (alt) ST_DATA_ALT else ST_DATA
            val inrStyle = if (alt) ST_INR_ALT else ST_INR
            val r = rows.size + 1
            rows += XRow(
                listOf(
                    XCell.Text(wb.wallet.name, txtStyle),
                    XCell.Text(wb.wallet.walletTypeEnum.displayName, txtStyle),
                    XCell.Paise(wb.openingBalancePaise, inrStyle),
                    XCell.Paise(wb.periodCreditsPaise, ST_INR_POS),
                    XCell.Paise(wb.periodDebitsPaise, ST_INR_NEG),
                    XCell.Formula("C$r+D$r-E$r", if (wb.closingBalancePaise >= 0L) ST_INR_POS else ST_INR_NEG)
                )
            )
        }
        val walletEndRow = rows.size
        if (balanceSummary.walletBalances.isNotEmpty()) {
            rows += XRow(
                listOf(
                    XCell.Text("TOTAL OPENING & CLOSING BALANCES", ST_TOTAL_LABEL),
                    XCell.Text("${balanceSummary.walletBalances.size} Accounts", ST_TOTAL_LABEL),
                    XCell.Formula("SUM(C$walletStartRow:C$walletEndRow)", ST_TOTAL_INR),
                    XCell.Formula("SUM(D$walletStartRow:D$walletEndRow)", ST_TOTAL_INR),
                    XCell.Formula("SUM(E$walletStartRow:E$walletEndRow)", ST_TOTAL_INR),
                    XCell.Formula("SUM(F$walletStartRow:F$walletEndRow)", ST_TOTAL_INR)
                ),
                heightPt = 22
            )
        }

        rows += XRow(listOf(XCell.Text("", ST_NORMAL)))

        // Section 3: Category Spend Breakdown for Selected Period
        val sec3Row = rows.size + 1
        rows += sectionRow("3. CATEGORY EXPENSE BREAKDOWN ($monthKey)", 6)
        merges += "A$sec3Row:F$sec3Row"

        rows += XRow(
            listOf(
                XCell.Text("Category", ST_HEADER),
                XCell.Text("Transactions", ST_HEADER),
                XCell.Text("Total Debit (INR)", ST_HEADER),
                XCell.Text("Share of Spend", ST_HEADER),
                XCell.Text("Monthly Budget", ST_HEADER),
                XCell.Text("Budget Variance", ST_HEADER)
            ),
            heightPt = 22
        )

        val budgetMap = data.budgets.associateBy { it.budget.categoryEnum }
        val categoryDebits = filteredEntries
            .filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }
            .groupBy { it.categoryEnum }
            .entries
            .sortedByDescending { (_, list) -> list.sumOf { it.amountPaise } }

        val catStartRow = rows.size + 1
        categoryDebits.forEachIndexed { idx, (cat, list) ->
            val alt = idx % 2 == 1
            val txtStyle = if (alt) ST_DATA_ALT else ST_DATA
            val inrStyle = if (alt) ST_INR_ALT else ST_INR
            val spent = list.sumOf { it.amountPaise }
            val sharePct = if (periodDebits > 0L) ((spent * 100L) / periodDebits).toInt() else 0
            val budgetLimit = budgetMap[cat]?.budget?.limitPaise ?: 0L
            val variance = if (budgetLimit > 0L) budgetLimit - spent else 0L
            rows += XRow(
                listOf(
                    XCell.Text(cat.displayName, txtStyle),
                    XCell.WholeNumber(list.size.toLong(), txtStyle),
                    XCell.Paise(spent, inrStyle),
                    XCell.PercentInt(sharePct, ST_PCT),
                    if (budgetLimit > 0L) XCell.Paise(budgetLimit, inrStyle) else XCell.Text("Not Set", txtStyle),
                    if (budgetLimit > 0L) XCell.Paise(variance, if (variance >= 0L) ST_INR_POS else ST_INR_NEG) else XCell.Text("—", txtStyle)
                )
            )
        }
        val catEndRow = rows.size
        if (categoryDebits.isNotEmpty()) {
            rows += XRow(
                listOf(
                    XCell.Text("TOTAL CATEGORY EXPENSES", ST_TOTAL_LABEL),
                    XCell.Formula("SUM(B$catStartRow:B$catEndRow)", ST_TOTAL_LABEL),
                    XCell.Formula("SUM(C$catStartRow:C$catEndRow)", ST_TOTAL_INR),
                    XCell.PercentInt(100, ST_TOTAL_LABEL),
                    XCell.Text("", ST_TOTAL_LABEL),
                    XCell.Text("", ST_TOTAL_LABEL)
                ),
                heightPt = 22
            )
        }

        return XSheet(
            name = "Executive Summary",
            colWidths = listOf(32, 18, 22, 30, 18, 20),
            rows = rows,
            mergedRanges = merges,
            freezeRows = 2
        )
    }

    private fun buildMonthlyExpensesSheet(
        periodLabel: String,
        balanceSummary: PeriodBalanceSummary,
        dateFmt: SimpleDateFormat
    ): XSheet {
        val rows = mutableListOf<XRow>()
        val merges = mutableListOf("A1:L1")

        rows += XRow(
            listOf(XCell.Text("MONTHLY CASHBOOK & RUNNING BALANCE — $periodLabel", ST_BANNER)) +
                List(11) { XCell.Text("", ST_BANNER) },
            heightPt = 28
        )
        rows += XRow(
            listOf(
                XCell.Text("Date", ST_HEADER),
                XCell.Text("Title / Description", ST_HEADER),
                XCell.Text("Entry Type", ST_HEADER),
                XCell.Text("Category", ST_HEADER),
                XCell.Text("Wallet", ST_HEADER),
                XCell.Text("Contact", ST_HEADER),
                XCell.Text("Contra Direction", ST_HEADER),
                XCell.Text("Status", ST_HEADER),
                XCell.Text("Credit / Varavu (₹)", ST_HEADER),
                XCell.Text("Debit / Selavu (₹)", ST_HEADER),
                XCell.Text("Running Balance (₹)", ST_HEADER),
                XCell.Text("Notes", ST_HEADER)
            ),
            heightPt = 22
        )

        // Row 3: Opening Balance Brought Forward
        val openingRowNum = rows.size + 1
        rows += XRow(
            listOf(
                XCell.Text(balanceSummary.periodLabel, ST_TOTAL_LABEL),
                XCell.Text("OPENING BALANCE (Brought Forward)", ST_TOTAL_LABEL),
                XCell.Text("Opening", ST_TOTAL_LABEL),
                XCell.Text("", ST_TOTAL_LABEL),
                XCell.Text("All Wallets", ST_TOTAL_LABEL),
                XCell.Text("—", ST_TOTAL_LABEL),
                XCell.Text("—", ST_TOTAL_LABEL),
                XCell.Text("Brought Forward", ST_TOTAL_LABEL),
                XCell.Paise(0L, ST_TOTAL_INR),
                XCell.Paise(0L, ST_TOTAL_INR),
                XCell.Paise(balanceSummary.openingBalancePaise, ST_TOTAL_INR),
                XCell.Text("Start balance for ${balanceSummary.periodLabel}", ST_TOTAL_LABEL)
            ),
            heightPt = 21
        )

        val txStartRow = rows.size + 1
        balanceSummary.rows.forEachIndexed { idx, ledgerRow ->
            val entry = ledgerRow.entry
            val alt = idx % 2 == 1
            val txt = if (alt) ST_DATA_ALT else ST_DATA
            val currentRowNum = rows.size + 1
            val prevRowNum = currentRowNum - 1
            rows += XRow(
                listOf(
                    XCell.Text(dateFmt.format(Date(entry.entryDateMillis)), txt),
                    XCell.Text(entry.title, txt),
                    XCell.Text(entry.entryTypeEnum.enLabel, txt),
                    XCell.Text(entry.categoryEnum.displayName, txt),
                    XCell.Text(entry.walletName, txt),
                    XCell.Text(entry.contactName ?: "—", txt),
                    XCell.Text(entry.contraDirectionEnum.displayName, txt),
                    XCell.Text(entry.settlementStatusEnum.enLabel, txt),
                    XCell.Paise(ledgerRow.creditPaise, if (ledgerRow.creditPaise > 0L) ST_INR_POS else if (alt) ST_INR_ALT else ST_INR),
                    XCell.Paise(ledgerRow.debitPaise, if (ledgerRow.debitPaise > 0L) ST_INR_NEG else if (alt) ST_INR_ALT else ST_INR),
                    XCell.Formula(
                        "K$prevRowNum+I$currentRowNum-J$currentRowNum",
                        if (ledgerRow.runningBalancePaise >= 0L) (if (alt) ST_INR_ALT else ST_INR) else ST_INR_NEG
                    ),
                    XCell.Text(
                        buildList {
                            entry.spentByName?.takeIf { it.isNotBlank() }?.let { add("Spent by: $it") }
                            if (!entry.receiptPath.isNullOrBlank()) add("Bill attached")
                            entry.note?.takeIf { it.isNotBlank() }?.let { add(it) }
                        }.joinToString(" | "),
                        txt
                    )
                )
            )
        }
        val txEndRow = rows.size
        val closingRowNum = rows.size + 1

        // Final Row: Closing Balance Carried Forward
        val creditTotalCell = if (balanceSummary.rows.isNotEmpty()) {
            XCell.Formula("SUM(I$txStartRow:I$txEndRow)", ST_TOTAL_INR)
        } else {
            XCell.Paise(0L, ST_TOTAL_INR)
        }
        val debitTotalCell = if (balanceSummary.rows.isNotEmpty()) {
            XCell.Formula("SUM(J$txStartRow:J$txEndRow)", ST_TOTAL_INR)
        } else {
            XCell.Paise(0L, ST_TOTAL_INR)
        }
        rows += XRow(
            listOf(
                XCell.Text(balanceSummary.periodLabel, ST_TOTAL_LABEL),
                XCell.Text("CLOSING BALANCE (Carried Forward — ${balanceSummary.rows.size} entries)", ST_TOTAL_LABEL),
                XCell.Text("Closing", ST_TOTAL_LABEL),
                XCell.Text("", ST_TOTAL_LABEL),
                XCell.Text("All Wallets", ST_TOTAL_LABEL),
                XCell.Text("—", ST_TOTAL_LABEL),
                XCell.Text("—", ST_TOTAL_LABEL),
                XCell.Text("Carried Forward", ST_TOTAL_LABEL),
                creditTotalCell,
                debitTotalCell,
                XCell.Formula("K$openingRowNum+I$closingRowNum-J$closingRowNum", ST_TOTAL_INR),
                XCell.Text("Opening + Credits - Debits", ST_TOTAL_LABEL)
            ),
            heightPt = 22
        )

        return XSheet(
            name = "Monthly Expenses",
            colWidths = listOf(14, 30, 16, 18, 16, 18, 22, 18, 16, 16, 18, 30),
            rows = rows,
            mergedRanges = merges,
            freezeRows = 2
        )
    }

    private fun buildBudgetsAndRecurringSheet(
        periodLabel: String,
        monthKey: String,
        filteredEntries: List<LedgerEntry>,
        data: ContraDashboardData
    ): XSheet {
        val rows = mutableListOf<XRow>()
        val merges = mutableListOf("A1:I1")

        rows += XRow(
            listOf(XCell.Text("BUDGETS & RECURRING PAYMENTS RECONCILIATION — $periodLabel", ST_BANNER)) +
                List(8) { XCell.Text("", ST_BANNER) },
            heightPt = 28
        )

        // Part A: Monthly, Weekly & Occasion Budgets
        val secA = rows.size + 1
        rows += sectionRow("A. BUDGETS VS ACTUAL SPEND (MONTHLY, WEEKLY & OCCASIONS)", 9)
        merges += "A$secA:I$secA"

        rows += XRow(
            listOf(
                XCell.Text("Budget Name / Category", ST_HEADER),
                XCell.Text("Cadence / Period", ST_HEADER),
                XCell.Text("Budget Limit (₹)", ST_HEADER),
                XCell.Text("Actual Spent (₹)", ST_HEADER),
                XCell.Text("Variance (₹)", ST_HEADER),
                XCell.Text("Used %", ST_HEADER),
                XCell.Text("Alert %", ST_HEADER),
                XCell.Text("Status", ST_HEADER),
                XCell.Text("Notes", ST_HEADER)
            ),
            heightPt = 22
        )

        val monthSpentByCategory = filteredEntries
            .filter {
                it.entryTypeEnum == EntryType.DEBIT_SELAVU &&
                    (it.budgetId.isNullOrBlank() || it.budgetId.startsWith("daily_"))
            }
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amountPaise } }

        val bStart = rows.size + 1
        data.budgets.forEachIndexed { idx, bp ->
            val alt = idx % 2 == 1
            val txt = if (alt) ST_DATA_ALT else ST_DATA
            val inr = if (alt) ST_INR_ALT else ST_INR
            val spent = if (bp.budget.budgetPeriodEnum == BudgetPeriod.MONTHLY && monthKey != "ALL" && monthKey != bp.budget.monthKey) {
                monthSpentByCategory[bp.budget.category] ?: 0L
            } else {
                bp.spentPaise
            }
            val periodBadge = when (bp.budget.budgetPeriodEnum) {
                BudgetPeriod.MONTHLY -> "Monthly (${bp.budget.monthKey})"
                BudgetPeriod.WEEKLY -> "Weekly (${bp.budget.weekKey ?: BillFrequency.currentWeekKey()})"
                BudgetPeriod.OCCASION -> "Occasion (${bp.budget.occasionTypeEnum.displayName})"
            }
            val variance = bp.budget.limitPaise - spent
            val pct = if (bp.budget.limitPaise > 0L) ((spent * 100L) / bp.budget.limitPaise).toInt() else 0
            val status = when {
                pct >= 100 -> "OVER BUDGET"
                pct >= bp.budget.alertThresholdPct -> "NEAR LIMIT"
                else -> "ON TRACK"
            }
            val r = rows.size + 1
            rows += XRow(
                listOf(
                    XCell.Text(bp.budget.displayTitle, txt),
                    XCell.Text(periodBadge, txt),
                    XCell.Paise(bp.budget.limitPaise, inr),
                    XCell.Paise(spent, inr),
                    XCell.Formula("C$r-D$r", if (variance >= 0L) ST_INR_POS else ST_INR_NEG),
                    XCell.PercentInt(pct, ST_PCT),
                    XCell.PercentInt(bp.budget.alertThresholdPct, ST_PCT),
                    XCell.Text(status, txt),
                    XCell.Text(if (variance >= 0L) "Within limit" else "Exceeded by ${ContraPaiseEngine.formatInr(-variance)}", txt)
                )
            )
        }
        val bEnd = rows.size
        if (data.budgets.isNotEmpty()) {
            rows += XRow(
                listOf(
                    XCell.Text("TOTAL BUDGETS", ST_TOTAL_LABEL),
                    XCell.Text("${data.budgets.size} Categories", ST_TOTAL_LABEL),
                    XCell.Formula("SUM(C$bStart:C$bEnd)", ST_TOTAL_INR),
                    XCell.Formula("SUM(D$bStart:D$bEnd)", ST_TOTAL_INR),
                    XCell.Formula("SUM(E$bStart:E$bEnd)", ST_TOTAL_INR),
                    XCell.Text("", ST_TOTAL_LABEL),
                    XCell.Text("", ST_TOTAL_LABEL),
                    XCell.Text("", ST_TOTAL_LABEL),
                    XCell.Text("", ST_TOTAL_LABEL)
                ),
                heightPt = 22
            )
        }

        rows += XRow(listOf(XCell.Text("", ST_NORMAL)))

        // Part B: Recurring Payments (Daily Running, Weekly & Monthly) Budget vs Spent / Remaining
        val secB = rows.size + 1
        rows += sectionRow("B. RECURRING EXPENSES (DAILY RUNNING, WEEKLY & MONTHLY) — BUDGET VS SPENT & REMAINING", 9)
        merges += "A$secB:I$secB"

        rows += XRow(
            listOf(
                XCell.Text("Recurring Item", ST_HEADER),
                XCell.Text("Category", ST_HEADER),
                XCell.Text("Frequency", ST_HEADER),
                XCell.Text("Schedule", ST_HEADER),
                XCell.Text("Budgeted (₹)", ST_HEADER),
                XCell.Text("Spent / Paid (₹)", ST_HEADER),
                XCell.Text("Remaining (₹)", ST_HEADER),
                XCell.Text("Cycle", ST_HEADER),
                XCell.Text("Status", ST_HEADER)
            ),
            heightPt = 22
        )

        val currentWeek = BillFrequency.currentWeekKey()
        val rStart = rows.size + 1
        data.bills.forEachIndexed { idx, bill ->
            val alt = idx % 2 == 1
            val txt = if (alt) ST_DATA_ALT else ST_DATA
            val inr = if (alt) ST_INR_ALT else ST_INR
            val isDaily = bill.frequencyEnum == BillFrequency.DAILY
            val isWeekly = bill.frequencyEnum == BillFrequency.WEEKLY
            val expectedCycle = if (isWeekly) currentWeek else data.currentMonthKey
            val paidNow = !isDaily && bill.lastPaidMonthKey == expectedCycle
            val schedule = when (bill.frequencyEnum) {
                BillFrequency.DAILY -> "Daily (Running)"
                BillFrequency.WEEKLY -> "Every ${BillFrequency.weekdayShortLabel(bill.dueDayOfMonth)}"
                else -> "Day ${bill.dueDayOfMonth}"
            }
            val actualPaid = if (isDaily) {
                data.dailyBillSpentPaise[bill.id] ?: 0L
            } else {
                bill.lastActualPaidPaise ?: if (paidNow) bill.amountPaise else 0L
            }
            val remaining = bill.amountPaise - actualPaid
            val r = rows.size + 1
            val status = when {
                !bill.active -> "PAUSED"
                isDaily && remaining < 0L -> "DAILY (OVER BUDGET)"
                isDaily -> "DAILY RUNNING"
                paidNow && remaining < 0L -> "PAID (OVER BUDGET)"
                paidNow && remaining > 0L -> "PAID (UNDER BUDGET)"
                paidNow -> "PAID (ON BUDGET)"
                else -> "PENDING"
            }
            val cycleDisplay = if (isDaily) data.currentMonthKey else (bill.lastPaidMonthKey ?: "Not paid yet")
            rows += XRow(
                listOf(
                    XCell.Text(bill.title, txt),
                    XCell.Text(bill.categoryEnum.displayName, txt),
                    XCell.Text(bill.frequencyEnum.displayName, txt),
                    XCell.Text(schedule, txt),
                    XCell.Paise(bill.amountPaise, inr),
                    XCell.Paise(actualPaid, inr),
                    XCell.Formula("E$r-F$r", if (remaining >= 0L) ST_INR_POS else ST_INR_NEG),
                    XCell.Text(cycleDisplay, txt),
                    XCell.Text(status, txt)
                )
            )
        }
        val rEnd = rows.size
        if (data.bills.isNotEmpty()) {
            rows += XRow(
                listOf(
                    XCell.Text("TOTAL RECURRING BILLS", ST_TOTAL_LABEL),
                    XCell.Text("${data.bills.size} Bills", ST_TOTAL_LABEL),
                    XCell.Text("", ST_TOTAL_LABEL),
                    XCell.Text("", ST_TOTAL_LABEL),
                    XCell.Formula("SUM(E$rStart:E$rEnd)", ST_TOTAL_INR),
                    XCell.Formula("SUM(F$rStart:F$rEnd)", ST_TOTAL_INR),
                    XCell.Formula("SUM(G$rStart:G$rEnd)", ST_TOTAL_INR),
                    XCell.Text("", ST_TOTAL_LABEL),
                    XCell.Text("", ST_TOTAL_LABEL)
                ),
                heightPt = 22
            )
        }

        return XSheet(
            name = "Budgets & Recurring",
            colWidths = listOf(26, 18, 16, 16, 16, 16, 16, 18, 22),
            rows = rows,
            mergedRanges = merges,
            freezeRows = 1
        )
    }

    private fun buildContraReconciliationSheet(
        periodLabel: String,
        data: ContraDashboardData
    ): XSheet {
        val rows = mutableListOf<XRow>()
        val merges = mutableListOf("A1:I1")

        rows += XRow(
            listOf(XCell.Text("CONTRA NET-OFF & MUTUAL IOU RECONCILIATION — $periodLabel", ST_BANNER)) +
                List(8) { XCell.Text("", ST_BANNER) },
            heightPt = 28
        )
        rows += XRow(
            listOf(
                XCell.Text("Contact Name", ST_HEADER),
                XCell.Text("Phone", ST_HEADER),
                XCell.Text("UPI ID", ST_HEADER),
                XCell.Text("They Owe You (₹)", ST_HEADER),
                XCell.Text("You Owe Them (₹)", ST_HEADER),
                XCell.Text("Contra Offset (₹)", ST_HEADER),
                XCell.Text("Awaiting Confirm (₹)", ST_HEADER),
                XCell.Text("Net Balance (₹)", ST_HEADER),
                XCell.Text("Reconciliation Status", ST_HEADER)
            ),
            heightPt = 22
        )

        val startRow = rows.size + 1
        data.contraSummaries.forEachIndexed { idx, s ->
            val alt = idx % 2 == 1
            val txt = if (alt) ST_DATA_ALT else ST_DATA
            val inr = if (alt) ST_INR_ALT else ST_INR
            val r = rows.size + 1
            val status = when {
                s.awaitingConfirmationPaise > 0L -> "Awaiting Confirmation"
                s.netBalancePaise > 0L -> "Receivable (Varavu)"
                s.netBalancePaise < 0L -> "Payable (Selavu)"
                else -> "Settled"
            }
            rows += XRow(
                listOf(
                    XCell.Text(s.contact.name, txt),
                    XCell.Text(s.contact.phone ?: "—", txt),
                    XCell.Text(s.contact.upiId ?: "—", txt),
                    XCell.Paise(s.theyOweYouPaise, ST_INR_POS),
                    XCell.Paise(s.youOweThemPaise, ST_INR_NEG),
                    XCell.Paise(s.contraOffsetPaise, inr),
                    XCell.Paise(s.awaitingConfirmationPaise, inr),
                    XCell.Formula("D$r-E$r", if (s.netBalancePaise >= 0L) ST_INR_POS else ST_INR_NEG),
                    XCell.Text(status, txt)
                )
            )
        }
        val endRow = rows.size
        if (data.contraSummaries.isNotEmpty()) {
            rows += XRow(
                listOf(
                    XCell.Text("TOTAL CONTRA SUMMARY", ST_TOTAL_LABEL),
                    XCell.Text("${data.contraSummaries.size} Contacts", ST_TOTAL_LABEL),
                    XCell.Text("", ST_TOTAL_LABEL),
                    XCell.Formula("SUM(D$startRow:D$endRow)", ST_TOTAL_INR),
                    XCell.Formula("SUM(E$startRow:E$endRow)", ST_TOTAL_INR),
                    XCell.Formula("SUM(F$startRow:F$endRow)", ST_TOTAL_INR),
                    XCell.Formula("SUM(G$startRow:G$endRow)", ST_TOTAL_INR),
                    XCell.Formula("SUM(H$startRow:H$endRow)", ST_TOTAL_INR),
                    XCell.Text("Net Position", ST_TOTAL_LABEL)
                ),
                heightPt = 22
            )
        }

        return XSheet(
            name = "Contra Reconciliation",
            colWidths = listOf(24, 16, 24, 18, 18, 18, 18, 18, 22),
            rows = rows,
            mergedRanges = merges,
            freezeRows = 2
        )
    }

    private fun buildSharedGroupsSheet(
        periodLabel: String,
        data: ContraDashboardData
    ): XSheet {
        val rows = mutableListOf<XRow>()
        val merges = mutableListOf("A1:F1")

        rows += XRow(
            listOf(XCell.Text("SHARED GROUPS DIRECTORY & STATUS — $periodLabel", ST_BANNER)) +
                List(5) { XCell.Text("", ST_BANNER) },
            heightPt = 28
        )
        rows += XRow(
            listOf(
                XCell.Text("Group Name", ST_HEADER),
                XCell.Text("Group Type", ST_HEADER),
                XCell.Text("Invite Code", ST_HEADER),
                XCell.Text("Members Count", ST_HEADER),
                XCell.Text("Members", ST_HEADER),
                XCell.Text("Status", ST_HEADER)
            ),
            heightPt = 22
        )

        val allGroups = data.groups + data.archivedGroups
        allGroups.forEachIndexed { idx, group ->
            val alt = idx % 2 == 1
            val txt = if (alt) ST_DATA_ALT else ST_DATA
            val names = group.memberUids.mapNotNull { group.memberNames[it] }.joinToString(", ")
            rows += XRow(
                listOf(
                    XCell.Text(group.name, txt),
                    XCell.Text(group.groupTypeEnum.displayName, txt),
                    XCell.Text(group.inviteCode, txt),
                    XCell.WholeNumber(group.memberUids.size.toLong(), txt),
                    XCell.Text(names.ifBlank { "—" }, txt),
                    XCell.Text(if (group.archived) "Archived (Logs Preserved)" else "Active", txt)
                )
            )
        }

        return XSheet(
            name = "Shared Groups",
            colWidths = listOf(26, 16, 14, 15, 38, 24),
            rows = rows,
            mergedRanges = merges,
            freezeRows = 2
        )
    }

    private fun sectionRow(title: String, colCount: Int): XRow = XRow(
        cells = listOf(XCell.Text(title, ST_SECTION)) + List((colCount - 1).coerceAtLeast(0)) { XCell.Text("", ST_SECTION) },
        heightPt = 22
    )

    private fun writeWorkbookZip(outFile: File, sheets: List<XSheet>) {
        FileOutputStream(outFile).use { fos ->
            writeWorkbookZipToStream(fos, sheets)
        }
    }

    private fun writeWorkbookZipToStream(outStream: java.io.OutputStream, sheets: List<XSheet>) {
        ZipOutputStream(BufferedOutputStream(outStream)).use { zos ->
            putXmlEntry(zos, "[Content_Types].xml", contentTypesXml(sheets.size))
            putXmlEntry(zos, "_rels/.rels", rootRelsXml())
            putXmlEntry(zos, "xl/workbook.xml", workbookXml(sheets))
            putXmlEntry(zos, "xl/_rels/workbook.xml.rels", workbookRelsXml(sheets.size))
            putXmlEntry(zos, "xl/styles.xml", stylesXml())
            sheets.forEachIndexed { index, sheet ->
                putXmlEntry(zos, "xl/worksheets/sheet${index + 1}.xml", worksheetXml(sheet))
            }
        }
    }

    private fun putXmlEntry(zos: ZipOutputStream, path: String, xml: String) {
        zos.putNextEntry(ZipEntry(path))
        zos.write(xml.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun contentTypesXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("""</Types>""")
    }

    private fun rootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private fun workbookXml(sheets: List<XSheet>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("""<sheets>""")
        sheets.forEachIndexed { idx, sheet ->
            val safeName = sanitizeSheetName(sheet.name)
            append("""<sheet name="${xmlEscape(safeName)}" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>""")
        }
        append("""</sheets></workbook>""")
    }

    private fun workbookRelsXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("""</Relationships>""")
    }

    private fun stylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="2">
    <numFmt numFmtId="164" formatCode="₹#,##0.00;[Red]-₹#,##0.00;₹0.00"/>
    <numFmt numFmtId="165" formatCode="0&quot;%&quot;"/>
  </numFmts>
  <fonts count="8">
    <font><sz val="10"/><color rgb="FF0F172A"/><name val="Calibri"/></font>
    <font><b/><sz val="14"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><i/><sz val="10"/><color rgb="FFCBD5E1"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FF0F766E"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FFB91C1C"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FF0F172A"/><name val="Calibri"/></font>
  </fonts>
  <fills count="8">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0F172A"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF1E293B"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF1D4ED8"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF334155"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFF8FAFC"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE0F2FE"/></patternFill></fill>
  </fills>
  <borders count="3">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFE2E8F0"/></left>
      <right style="thin"><color rgb="FFE2E8F0"/></right>
      <top style="thin"><color rgb="FFE2E8F0"/></top>
      <bottom style="thin"><color rgb="FFE2E8F0"/></bottom>
    </border>
    <border>
      <left style="thin"><color rgb="FF94A3B8"/></left>
      <right style="thin"><color rgb="FF94A3B8"/></right>
      <top style="medium"><color rgb="FF0F172A"/></top>
      <bottom style="double"><color rgb="FF0F172A"/></bottom>
    </border>
  </borders>
  <cellStyleXfs count="1">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
  </cellStyleXfs>
  <cellXfs count="16">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment vertical="center" horizontal="left"/></xf>
    <xf numFmtId="0" fontId="2" fillId="3" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment vertical="center" horizontal="left"/></xf>
    <xf numFmtId="0" fontId="3" fillId="4" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment vertical="center" horizontal="left"/></xf>
    <xf numFmtId="0" fontId="4" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" horizontal="left" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>
    <xf numFmtId="0" fontId="0" fillId="6" borderId="1" xfId="0" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" horizontal="right"/></xf>
    <xf numFmtId="164" fontId="0" fillId="6" borderId="1" xfId="0" applyNumberFormat="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" horizontal="right"/></xf>
    <xf numFmtId="164" fontId="5" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" horizontal="right"/></xf>
    <xf numFmtId="164" fontId="6" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" horizontal="right"/></xf>
    <xf numFmtId="0" fontId="7" fillId="7" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" horizontal="left"/></xf>
    <xf numFmtId="164" fontId="7" fillId="7" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" horizontal="right"/></xf>
    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" horizontal="right"/></xf>
    <xf numFmtId="0" fontId="7" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" horizontal="left"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="center" horizontal="left"/></xf>
  </cellXfs>
</styleSheet>"""

    private fun worksheetXml(sheet: XSheet): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        if (sheet.freezeRows > 0) {
            append("""<sheetViews><sheetView workbookViewId="0">""")
            append("""<pane ySplit="${sheet.freezeRows}" topLeftCell="A${sheet.freezeRows + 1}" activePane="bottomLeft" state="frozen"/>""")
            append("""</sheetView></sheetViews>""")
        }
        append("""<cols>""")
        sheet.colWidths.forEachIndexed { index, width ->
            val colNum = index + 1
            append("""<col min="$colNum" max="$colNum" width="$width" customWidth="1"/>""")
        }
        append("""</cols>""")
        append("""<sheetData>""")
        sheet.rows.forEachIndexed { rowIndex, row ->
            val rNum = rowIndex + 1
            val htAttr = if (row.heightPt != null) """ ht="${row.heightPt}" customHeight="1"""" else ""
            append("""<row r="$rNum"$htAttr>""")
            row.cells.forEachIndexed { colIndex, cell ->
                val ref = "${colLetter(colIndex)}$rNum"
                when (cell) {
                    is XCell.Text -> {
                        append("""<c r="$ref" s="${cell.style}" t="inlineStr"><is><t xml:space="preserve">${xmlEscape(cell.value)}</t></is></c>""")
                    }
                    is XCell.Paise -> {
                        append("""<c r="$ref" s="${cell.style}"><v>${paiseToDecimalString(cell.paise)}</v></c>""")
                    }
                    is XCell.WholeNumber -> {
                        append("""<c r="$ref" s="${cell.style}"><v>${cell.value}</v></c>""")
                    }
                    is XCell.PercentInt -> {
                        append("""<c r="$ref" s="${cell.style}"><v>${cell.pct}</v></c>""")
                    }
                    is XCell.Formula -> {
                        append("""<c r="$ref" s="${cell.style}"><f>${xmlEscape(cell.formula)}</f></c>""")
                    }
                }
            }
            append("""</row>""")
        }
        append("""</sheetData>""")
        if (sheet.mergedRanges.isNotEmpty()) {
            append("""<mergeCells count="${sheet.mergedRanges.size}">""")
            sheet.mergedRanges.forEach { range ->
                append("""<mergeCell ref="$range"/>""")
            }
            append("""</mergeCells>""")
        }
        append("""</worksheet>""")
    }

    /**
     * Exact Long-paise decimal formatter (ZERO Float/Double conversion).
     */
    private fun paiseToDecimalString(paise: Long): String {
        val negative = paise < 0L
        val abs = if (paise == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(paise)
        val rupees = abs / 100L
        val rem = abs % 100L
        val prefix = if (negative) "-" else ""
        return "$prefix$rupees.${rem.toString().padStart(2, '0')}"
    }

    private fun colLetter(zeroBasedIndex: Int): String {
        var n = zeroBasedIndex + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.insert(0, ('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private fun sanitizeSheetName(name: String): String =
        name.replace(Regex("""[:\\/?*\[\]]"""), " ").trim().take(31).ifBlank { "Sheet" }

    private fun xmlEscape(raw: String): String = buildString(raw.length + 16) {
        for (ch in raw) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (ch.code >= 0x20 || ch == '\n' || ch == '\r' || ch == '\t') append(ch)
            }
        }
    }
}
