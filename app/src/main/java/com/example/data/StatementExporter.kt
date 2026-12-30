package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.domain.CategorySpendBreakdown
import com.example.domain.ContraPaiseEngine
import com.example.domain.ParsedStatementTransaction
import com.example.viewmodel.ContraDashboardData
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StatementLedgerRow(
    val entry: LedgerEntry,
    val creditPaise: Long,
    val debitPaise: Long,
    val runningBalancePaise: Long
)

data class WalletPeriodBalance(
    val wallet: AccountWallet,
    val openingBalancePaise: Long,
    val periodCreditsPaise: Long,
    val periodDebitsPaise: Long,
    val closingBalancePaise: Long
)

data class PeriodBalanceSummary(
    val periodKey: String,
    val periodLabel: String,
    val openingBalancePaise: Long,
    val periodCreditsPaise: Long,
    val periodDebitsPaise: Long,
    val closingBalancePaise: Long,
    val previousMonthClosingPaise: Long,
    val carryForwardApplied: Boolean,
    val rows: List<StatementLedgerRow>,
    val walletBalances: List<WalletPeriodBalance>
)

object StatementExporter {

    private const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    private val dateFormatter = SimpleDateFormat("dd MMM yyyy", Locale("en", "IN"))
    private val monthKeyFormatter = SimpleDateFormat("yyyy-MM", Locale.US)
    private val fileStampFormatter = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)

    /**
     * Single source of truth for period Opening Balance, chronological Running Balance,
     * and Closing Balance across PDF, Excel (.xlsx), CSV, and UI Preview.
     * Supports optional carry-forward of prior month's closing balance per user preference.
     * All calculations stay in exact Long paise.
     */
    fun computePeriodBalances(
        data: ContraDashboardData,
        monthKey: String,
        carryForwardPreviousClosing: Boolean = true
    ): PeriodBalanceSummary {
        val isAllTime = monthKey == "ALL"
        val periodLabel = if (isAllTime) "All Time" else monthKey

        val sortedAll = data.entries.sortedWith(
            compareBy<LedgerEntry> { it.entryDateMillis }.thenBy { it.createdAt?.seconds ?: 0L }
        )

        val priorEntries = if (isAllTime) {
            emptyList()
        } else {
            sortedAll.filter { monthKeyFormatter.format(Date(it.entryDateMillis)) < monthKey }
        }

        val periodEntries = if (isAllTime) {
            sortedAll
        } else {
            sortedAll.filter { monthKeyFormatter.format(Date(it.entryDateMillis)) == monthKey }
        }

        val baseOpeningPaise = data.wallets.sumOf { it.wallet.openingBalancePaise }
        val priorCredits = priorEntries
            .filter { it.entryTypeEnum == EntryType.CREDIT_VARAVU }
            .sumOf { it.amountPaise }
        val priorDebits = priorEntries
            .filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }
            .sumOf { it.amountPaise }

        val previousClosingPaise = baseOpeningPaise + priorCredits - priorDebits
        val applyCarryForward = isAllTime || carryForwardPreviousClosing
        val openingBalancePaise = if (applyCarryForward) previousClosingPaise else 0L

        var running = openingBalancePaise
        var periodCredits = 0L
        var periodDebits = 0L

        val ledgerRows = periodEntries.map { entry ->
            val credit = if (entry.entryTypeEnum == EntryType.CREDIT_VARAVU) entry.amountPaise else 0L
            val debit = if (entry.entryTypeEnum == EntryType.DEBIT_SELAVU) entry.amountPaise else 0L
            periodCredits += credit
            periodDebits += debit
            running = running + credit - debit
            StatementLedgerRow(
                entry = entry,
                creditPaise = credit,
                debitPaise = debit,
                runningBalancePaise = running
            )
        }

        val closingBalancePaise = openingBalancePaise + periodCredits - periodDebits

        val walletBalances = data.wallets.map { ws ->
            val wId = ws.wallet.id
            val wPriorCred = priorEntries
                .filter { it.walletId == wId && it.entryTypeEnum == EntryType.CREDIT_VARAVU }
                .sumOf { it.amountPaise }
            val wPriorDeb = priorEntries
                .filter { it.walletId == wId && it.entryTypeEnum == EntryType.DEBIT_SELAVU }
                .sumOf { it.amountPaise }
            val wOpening = if (applyCarryForward) {
                ws.wallet.openingBalancePaise + wPriorCred - wPriorDeb
            } else {
                0L
            }

            val wPeriodCred = periodEntries
                .filter { it.walletId == wId && it.entryTypeEnum == EntryType.CREDIT_VARAVU }
                .sumOf { it.amountPaise }
            val wPeriodDeb = periodEntries
                .filter { it.walletId == wId && it.entryTypeEnum == EntryType.DEBIT_SELAVU }
                .sumOf { it.amountPaise }
            val wClosing = wOpening + wPeriodCred - wPeriodDeb

            WalletPeriodBalance(
                wallet = ws.wallet,
                openingBalancePaise = wOpening,
                periodCreditsPaise = wPeriodCred,
                periodDebitsPaise = wPeriodDeb,
                closingBalancePaise = wClosing
            )
        }

        return PeriodBalanceSummary(
            periodKey = monthKey,
            periodLabel = periodLabel,
            openingBalancePaise = openingBalancePaise,
            periodCreditsPaise = periodCredits,
            periodDebitsPaise = periodDebits,
            closingBalancePaise = closingBalancePaise,
            previousMonthClosingPaise = previousClosingPaise,
            carryForwardApplied = applyCarryForward,
            rows = ledgerRows,
            walletBalances = walletBalances
        )
    }

    fun exportMonthlyExcelAndShare(
        context: Context,
        ownerName: String,
        monthKey: String,
        data: ContraDashboardData,
        carryForwardPreviousClosing: Boolean = true
    ): Result<String> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safePeriod = monthKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val file = File(exportDir, "ContraPay_Reconciliation_${safePeriod}_${fileStampFormatter.format(Date())}.xlsx")
            ExcelWorkbookExporter.writeMonthlyReconciliationWorkbook(
                outFile = file,
                ownerName = ownerName,
                monthKey = monthKey,
                data = data,
                carryForwardPreviousClosing = carryForwardPreviousClosing
            )
            shareFile(context, file, XLSX_MIME, "ContraPay Monthly Excel Report ($monthKey)")
            Result.success(file.name)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun writeRecurringTemplateToUri(context: Context, uri: android.net.Uri): Result<Unit> {
        return runCatching {
            val out = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                ?: context.contentResolver.openOutputStream(uri)
                ?: error("Could not open selected destination to save Excel template")
            out.use { stream ->
                ExcelWorkbookExporter.writeRecurringImportTemplateToStream(stream)
            }
        }
    }

    fun buildRecurringTemplateCsv(): String = buildString {
        appendLine("Title,Budget Amount (INR),Frequency,Due Day (Mon-Sun or 1-31),Category,Payee UPI ID (Optional)")
        appendLine("Daily Newspaper,300,Daily,1,Other,")
        appendLine("Milk Delivery,420,Weekly,Sun,Groceries,")
        appendLine("Fresh Fruits,500,Weekly,Sat,Groceries,")
        appendLine("Vegetables & Greens,600,Weekly,Wed,Groceries,")
        appendLine("ACT Fibernet,1179,Monthly,15,Broadband / Mobile,actfibernet@icici")
        appendLine("Electricity EB Bill,1850,Monthly,5,Utilities,")
    }

    fun writeRecurringTemplateCsvToUri(context: Context, uri: android.net.Uri): Result<Unit> {
        return runCatching {
            val out = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                ?: context.contentResolver.openOutputStream(uri)
                ?: error("Could not open selected destination to save CSV template")
            out.use { stream ->
                stream.write(buildRecurringTemplateCsv().toByteArray(Charsets.UTF_8))
            }
        }
    }

    fun exportRecurringTemplateXlsxAndShare(context: Context): Result<String> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "ContraPay_Recurring_Import_Template.xlsx")
            ExcelWorkbookExporter.writeRecurringImportTemplate(file)
            shareFile(context, file, XLSX_MIME, "ContraPay Recurring Expenses Excel Template")
            Result.success(file.name)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportCsvAndShare(
        context: Context,
        ownerName: String,
        monthKey: String,
        data: ContraDashboardData,
        carryForwardPreviousClosing: Boolean = true
    ): Result<String> {
        return try {
            val summary = computePeriodBalances(data, monthKey, carryForwardPreviousClosing)
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safePeriod = monthKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val file = File(exportDir, "ContraPay_Statement_${safePeriod}_${fileStampFormatter.format(Date())}.csv")

            val sb = StringBuilder()
            sb.appendLine("Date,Title,Type,Category,Wallet,Contact,ContraDirection,Status,CreditINR,DebitINR,RunningBalanceINR,AmountPaise,RunningBalancePaise,Note")

            // Opening Balance row
            sb.appendLine(
                listOf(
                    csvEscape(summary.periodLabel),
                    csvEscape("OPENING BALANCE (Brought Forward)"),
                    "OPENING_BALANCE",
                    "",
                    "All Wallets",
                    "",
                    "NONE",
                    "BROUGHT_FORWARD",
                    "",
                    "",
                    csvEscape(ContraPaiseEngine.formatInr(summary.openingBalancePaise)),
                    summary.openingBalancePaise.toString(),
                    summary.openingBalancePaise.toString(),
                    csvEscape("Opening balance for ${summary.periodLabel}")
                ).joinToString(",")
            )

            // Chronological ledger entries with Running Balance
            summary.rows.forEach { r ->
                val e = r.entry
                val date = dateFormatter.format(Date(e.entryDateMillis))
                val row = listOf(
                    csvEscape(date),
                    csvEscape(e.title),
                    e.entryType,
                    e.category,
                    csvEscape(e.walletName),
                    csvEscape(e.contactName.orEmpty()),
                    e.contraDirection,
                    e.settlementStatus,
                    if (r.creditPaise > 0L) csvEscape(ContraPaiseEngine.formatInr(r.creditPaise)) else "",
                    if (r.debitPaise > 0L) csvEscape(ContraPaiseEngine.formatInr(r.debitPaise)) else "",
                    csvEscape(ContraPaiseEngine.formatInr(r.runningBalancePaise)),
                    e.amountPaise.toString(),
                    r.runningBalancePaise.toString(),
                    csvEscape(e.note.orEmpty())
                ).joinToString(",")
                sb.appendLine(row)
            }

            // Closing Balance row
            sb.appendLine(
                listOf(
                    csvEscape(summary.periodLabel),
                    csvEscape("CLOSING BALANCE (Carried Forward)"),
                    "CLOSING_BALANCE",
                    "",
                    "All Wallets",
                    "",
                    "NONE",
                    "CARRIED_FORWARD",
                    csvEscape(ContraPaiseEngine.formatInr(summary.periodCreditsPaise)),
                    csvEscape(ContraPaiseEngine.formatInr(summary.periodDebitsPaise)),
                    csvEscape(ContraPaiseEngine.formatInr(summary.closingBalancePaise)),
                    summary.closingBalancePaise.toString(),
                    summary.closingBalancePaise.toString(),
                    csvEscape("Opening + Credits - Debits (${summary.rows.size} entries)")
                ).joinToString(",")
            )

            file.writeText(sb.toString())
            shareFile(context, file, "text/csv", "ContraPay CSV Statement ($ownerName - ${summary.periodLabel})")
            Result.success(file.name)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportPdfAndShare(
        context: Context,
        ownerName: String,
        monthKey: String,
        data: ContraDashboardData,
        carryForwardPreviousClosing: Boolean = true
    ): Result<String> {
        return try {
            val summary = computePeriodBalances(data, monthKey, carryForwardPreviousClosing)
            val netPosition = data.netPosition
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safePeriod = monthKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val file = File(exportDir, "ContraPay_Statement_${safePeriod}_${fileStampFormatter.format(Date())}.pdf")

            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            var page = document.startPage(pageInfo)
            var canvas = page.canvas

            val titlePaint = Paint().apply {
                color = Color.rgb(11, 31, 58)
                textSize = 19f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subPaint = Paint().apply {
                color = Color.rgb(71, 85, 105)
                textSize = 10.5f
            }
            val bodyPaint = Paint().apply {
                color = Color.rgb(15, 23, 42)
                textSize = 9.5f
            }
            val boldPaint = Paint().apply {
                color = Color.rgb(15, 23, 42)
                textSize = 10f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val creditPaint = Paint().apply {
                color = Color.rgb(15, 118, 110)
                textSize = 9.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val debitPaint = Paint().apply {
                color = Color.rgb(185, 28, 28)
                textSize = 9.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val dividerPaint = Paint().apply {
                color = Color.rgb(203, 213, 225)
                strokeWidth = 1f
            }
            val bandFillPaint = Paint().apply {
                color = Color.rgb(241, 245, 249)
                style = Paint.Style.FILL
            }
            val highlightFillPaint = Paint().apply {
                color = Color.rgb(224, 242, 254)
                style = Paint.Style.FILL
            }

            fun drawTableHeader(yStart: Float): Float {
                canvas.drawRect(32f, yStart - 13f, pageWidth - 32f, yStart + 6f, bandFillPaint)
                canvas.drawText("Date", 36f, yStart, boldPaint)
                canvas.drawText("Description & Wallet", 104f, yStart, boldPaint)
                canvas.drawText("Credit (+)", 320f, yStart, boldPaint)
                canvas.drawText("Debit (-)", 400f, yStart, boldPaint)
                canvas.drawText("Balance", 482f, yStart, boldPaint)
                canvas.drawLine(32f, yStart + 6f, pageWidth - 32f, yStart + 6f, dividerPaint)
                return yStart + 18f
            }

            fun ensureSpace(currentY: Float, needed: Float): Float {
                if (currentY + needed <= pageHeight - 40f) return currentY
                document.finishPage(page)
                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                canvas.drawText("ContraPay Statement (${summary.periodLabel}) — Page $pageNumber", 36f, 36f, subPaint)
                return drawTableHeader(56f)
            }

            var y = 44f
            canvas.drawText("ContraPay Financial Statement", 36f, y, titlePaint)
            y += 18f
            canvas.drawText(
                "Account Holder: $ownerName  •  Period: ${summary.periodLabel}  •  Generated ${dateFormatter.format(Date())}",
                36f,
                y,
                subPaint
            )
            y += 14f

            // Highlighted Opening & Closing Balance Summary Card
            canvas.drawRect(32f, y, pageWidth - 32f, y + 66f, highlightFillPaint)
            canvas.drawLine(32f, y, pageWidth - 32f, y, dividerPaint)
            canvas.drawLine(32f, y + 66f, pageWidth - 32f, y + 66f, dividerPaint)

            val boxY1 = y + 18f
            canvas.drawText("Opening Balance: ${ContraPaiseEngine.formatInr(summary.openingBalancePaise)}", 42f, boxY1, boldPaint)
            canvas.drawText("Closing Balance: ${ContraPaiseEngine.formatInr(summary.closingBalancePaise)}", 312f, boxY1, boldPaint)

            val boxY2 = y + 36f
            canvas.drawText("Total Credits (+): ${ContraPaiseEngine.formatInr(summary.periodCreditsPaise)}", 42f, boxY2, creditPaint)
            canvas.drawText("Total Debits (-): ${ContraPaiseEngine.formatInr(summary.periodDebitsPaise)}", 312f, boxY2, debitPaint)

            val boxY3 = y + 54f
            canvas.drawText("Net Cash Worth: ${ContraPaiseEngine.formatInr(netPosition.netWorthPaise)}", 42f, boxY3, bodyPaint)
            canvas.drawText(
                "Contra Rec: ${ContraPaiseEngine.formatInr(netPosition.totalReceivablesPaise)}  |  Pay: ${ContraPaiseEngine.formatInr(netPosition.totalPayablesPaise)}",
                312f,
                boxY3,
                bodyPaint
            )
            y += 84f

            // Ledger Table Header
            y = drawTableHeader(y)

            // Opening Balance Ledger Row
            canvas.drawRect(32f, y - 12f, pageWidth - 32f, y + 6f, bandFillPaint)
            canvas.drawText(summary.periodLabel.take(10), 36f, y, boldPaint)
            canvas.drawText("OPENING BALANCE (Brought Forward)", 104f, y, boldPaint)
            canvas.drawText("—", 320f, y, bodyPaint)
            canvas.drawText("—", 400f, y, bodyPaint)
            canvas.drawText(ContraPaiseEngine.formatInr(summary.openingBalancePaise), 482f, y, boldPaint)
            canvas.drawLine(32f, y + 6f, pageWidth - 32f, y + 6f, dividerPaint)
            y += 18f

            // Chronological Transactions with Running Balance
            summary.rows.forEach { row ->
                y = ensureSpace(y, 24f)
                val entry = row.entry
                canvas.drawText(dateFormatter.format(Date(entry.entryDateMillis)), 36f, y, bodyPaint)
                val desc = "${entry.title.take(26)} (${entry.walletName.take(10)})"
                canvas.drawText(desc, 104f, y, bodyPaint)
                if (row.creditPaise > 0L) {
                    canvas.drawText(ContraPaiseEngine.formatInr(row.creditPaise), 320f, y, creditPaint)
                } else {
                    canvas.drawText("—", 320f, y, bodyPaint)
                }
                if (row.debitPaise > 0L) {
                    canvas.drawText(ContraPaiseEngine.formatInr(row.debitPaise), 400f, y, debitPaint)
                } else {
                    canvas.drawText("—", 400f, y, bodyPaint)
                }
                canvas.drawText(ContraPaiseEngine.formatInr(row.runningBalancePaise), 482f, y, boldPaint)
                canvas.drawLine(32f, y + 6f, pageWidth - 32f, y + 6f, dividerPaint)
                y += 18f
            }

            // Closing Balance Ledger Row
            y = ensureSpace(y, 26f)
            canvas.drawRect(32f, y - 12f, pageWidth - 32f, y + 8f, highlightFillPaint)
            canvas.drawText(summary.periodLabel.take(10), 36f, y, boldPaint)
            canvas.drawText("CLOSING BALANCE (${summary.rows.size} entries)", 104f, y, boldPaint)
            canvas.drawText(ContraPaiseEngine.formatInr(summary.periodCreditsPaise), 320f, y, creditPaint)
            canvas.drawText(ContraPaiseEngine.formatInr(summary.periodDebitsPaise), 400f, y, debitPaint)
            canvas.drawText(ContraPaiseEngine.formatInr(summary.closingBalancePaise), 482f, y, boldPaint)
            canvas.drawLine(32f, y + 8f, pageWidth - 32f, y + 8f, dividerPaint)

            document.finishPage(page)
            FileOutputStream(file).use { out -> document.writeTo(out) }
            document.close()

            shareFile(context, file, "application/pdf", "ContraPay PDF Statement ($ownerName - ${summary.periodLabel})")
            Result.success(file.name)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportCategorizedStatementExcelAndShare(
        context: Context,
        periodLabel: String,
        sourceLabel: String,
        transactions: List<ParsedStatementTransaction>,
        breakdown: List<CategorySpendBreakdown>
    ): Result<String> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safePeriod = periodLabel.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val file = File(exportDir, "ContraPay_Category_Report_${safePeriod}_${fileStampFormatter.format(Date())}.xlsx")
            ExcelWorkbookExporter.writeCategorizedStatementWorkbook(
                outFile = file,
                periodLabel = periodLabel,
                sourceLabel = sourceLabel,
                transactions = transactions,
                breakdown = breakdown
            )
            shareFile(context, file, XLSX_MIME, "Category Expense Report Excel ($periodLabel)")
            Result.success(file.name)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportCategorizedStatementPdfAndShare(
        context: Context,
        periodLabel: String,
        sourceLabel: String,
        transactions: List<ParsedStatementTransaction>,
        breakdown: List<CategorySpendBreakdown>
    ): Result<String> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safePeriod = periodLabel.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val file = File(exportDir, "ContraPay_Category_Report_${safePeriod}_${fileStampFormatter.format(Date())}.pdf")

            val totalExpensePaise = transactions.filter { it.entryType == EntryType.DEBIT_SELAVU }.sumOf { it.amountPaise }
            val totalCreditPaise = transactions.filter { it.entryType == EntryType.CREDIT_VARAVU }.sumOf { it.amountPaise }

            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            var page = document.startPage(pageInfo)
            var canvas = page.canvas

            val titlePaint = Paint().apply {
                color = Color.rgb(11, 31, 58)
                textSize = 18f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subPaint = Paint().apply {
                color = Color.rgb(71, 85, 105)
                textSize = 10f
            }
            val boldPaint = Paint().apply {
                color = Color.rgb(15, 23, 42)
                textSize = 10f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint().apply {
                color = Color.rgb(15, 23, 42)
                textSize = 9f
            }
            val creditPaint = Paint().apply {
                color = Color.rgb(15, 118, 110)
                textSize = 9.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val debitPaint = Paint().apply {
                color = Color.rgb(185, 28, 28)
                textSize = 9.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val dividerPaint = Paint().apply {
                color = Color.rgb(203, 213, 225)
                strokeWidth = 1f
            }
            val bandFillPaint = Paint().apply {
                color = Color.rgb(241, 245, 249)
                style = Paint.Style.FILL
            }
            val highlightFillPaint = Paint().apply {
                color = Color.rgb(224, 242, 254)
                style = Paint.Style.FILL
            }

            fun ensurePageSpace(currentY: Float, needed: Float, drawDetailHeader: Boolean = false): Float {
                if (currentY + needed <= pageHeight - 40f) return currentY
                document.finishPage(page)
                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                canvas.drawText("Category Expense Report ($periodLabel) — Page $pageNumber", 36f, 36f, subPaint)
                var nextY = 56f
                if (drawDetailHeader) {
                    canvas.drawRect(32f, nextY - 12f, pageWidth - 32f, nextY + 6f, bandFillPaint)
                    canvas.drawText("Date", 36f, nextY, boldPaint)
                    canvas.drawText("Merchant & Details", 104f, nextY, boldPaint)
                    canvas.drawText("Category", 356f, nextY, boldPaint)
                    canvas.drawText("Amount", 482f, nextY, boldPaint)
                    canvas.drawLine(32f, nextY + 6f, pageWidth - 32f, nextY + 6f, dividerPaint)
                    nextY += 18f
                }
                return nextY
            }

            var y = 44f
            canvas.drawText("Category-Wise Monthly Expense Report", 36f, y, titlePaint)
            y += 17f
            canvas.drawText(
                "Period: $periodLabel  •  Source: ${sourceLabel.take(36)}  •  Generated ${dateFormatter.format(Date())}",
                36f,
                y,
                subPaint
            )
            y += 14f

            canvas.drawRect(32f, y, pageWidth - 32f, y + 44f, highlightFillPaint)
            canvas.drawLine(32f, y, pageWidth - 32f, y, dividerPaint)
            canvas.drawLine(32f, y + 44f, pageWidth - 32f, y + 44f, dividerPaint)
            canvas.drawText("Total Expenses: ${ContraPaiseEngine.formatInr(totalExpensePaise)}", 42f, y + 18f, debitPaint)
            canvas.drawText("Total Credits: ${ContraPaiseEngine.formatInr(totalCreditPaise)}", 312f, y + 18f, creditPaint)
            canvas.drawText("Transactions: ${transactions.size} across ${breakdown.size} expense categories", 42f, y + 35f, bodyPaint)
            y += 62f

            // Category Breakdown Table
            canvas.drawText("Category Breakdown", 36f, y, boldPaint)
            y += 14f
            canvas.drawRect(32f, y - 12f, pageWidth - 32f, y + 6f, bandFillPaint)
            canvas.drawText("Category", 36f, y, boldPaint)
            canvas.drawText("Items", 260f, y, boldPaint)
            canvas.drawText("Share", 340f, y, boldPaint)
            canvas.drawText("Total Expense", 450f, y, boldPaint)
            canvas.drawLine(32f, y + 6f, pageWidth - 32f, y + 6f, dividerPaint)
            y += 18f

            breakdown.forEach { slice ->
                y = ensurePageSpace(y, 20f)
                canvas.drawText(slice.category.displayName, 36f, y, bodyPaint)
                canvas.drawText(slice.count.toString(), 260f, y, bodyPaint)
                canvas.drawText("${slice.sharePercent}%", 340f, y, bodyPaint)
                canvas.drawText(ContraPaiseEngine.formatInr(slice.totalPaise), 450f, y, debitPaint)
                canvas.drawLine(32f, y + 6f, pageWidth - 32f, y + 6f, dividerPaint)
                y += 18f
            }

            y += 14f
            y = ensurePageSpace(y, 44f)
            canvas.drawText("Detailed Expense Lines", 36f, y, boldPaint)
            y += 14f
            canvas.drawRect(32f, y - 12f, pageWidth - 32f, y + 6f, bandFillPaint)
            canvas.drawText("Date", 36f, y, boldPaint)
            canvas.drawText("Merchant & Details", 104f, y, boldPaint)
            canvas.drawText("Category", 356f, y, boldPaint)
            canvas.drawText("Amount", 482f, y, boldPaint)
            canvas.drawLine(32f, y + 6f, pageWidth - 32f, y + 6f, dividerPaint)
            y += 18f

            transactions.forEach { tx ->
                y = ensurePageSpace(y, 28f, drawDetailHeader = true)
                canvas.drawText(tx.dateLabel.take(11), 36f, y, bodyPaint)
                canvas.drawText(tx.title.take(36), 104f, y, boldPaint)
                canvas.drawText(tx.category.displayName.take(18), 356f, y, bodyPaint)
                val isCr = tx.entryType == EntryType.CREDIT_VARAVU
                canvas.drawText(
                    (if (isCr) "+" else "-") + ContraPaiseEngine.formatInr(tx.amountPaise),
                    482f,
                    y,
                    if (isCr) creditPaint else debitPaint
                )
                val subDetail = listOfNotNull(tx.paymentChannel, tx.payeeUpiId, tx.rawDetails)
                    .joinToString(" • ")
                    .take(58)
                canvas.drawText(subDetail, 104f, y + 10f, subPaint)
                canvas.drawLine(32f, y + 15f, pageWidth - 32f, y + 15f, dividerPaint)
                y += 26f
            }

            document.finishPage(page)
            FileOutputStream(file).use { out -> document.writeTo(out) }
            document.close()

            shareFile(context, file, "application/pdf", "Category Expense Report PDF ($periodLabel)")
            Result.success(file.name)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun shareFile(context: Context, file: File, mimeType: String, subject: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share $subject").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun csvEscape(raw: String): String {
        val escaped = raw.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
