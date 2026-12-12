package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.domain.ContraPaiseEngine
import com.example.domain.NetPositionSummary
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object StatementExporter {

    private const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    private val dateFormatter = SimpleDateFormat("dd MMM yyyy", Locale("en", "IN"))
    private val fileStampFormatter = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)

    fun exportMonthlyExcelAndShare(
        context: Context,
        ownerName: String,
        monthKey: String,
        data: com.example.viewmodel.ContraDashboardData
    ): Result<String> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safePeriod = monthKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val file = File(exportDir, "ContraPay_Reconciliation_${safePeriod}_${fileStampFormatter.format(Date())}.xlsx")
            ExcelWorkbookExporter.writeMonthlyReconciliationWorkbook(
                outFile = file,
                ownerName = ownerName,
                monthKey = monthKey,
                data = data
            )
            shareFile(context, file, XLSX_MIME, "ContraPay Monthly Excel Report ($monthKey)")
            Result.success(file.name)
        } catch (e: Exception) {
            Result.failure(e)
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
        entries: List<LedgerEntry>
    ): Result<String> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "ContraPay_Statement_${fileStampFormatter.format(Date())}.csv")
            val sb = StringBuilder()
            sb.appendLine("Date,Title,Type,Category,Wallet,Contact,ContraDirection,Status,AmountPaise,AmountINR,Note")
            entries.forEach { e ->
                val date = dateFormatter.format(Date(e.entryDateMillis))
                val row = listOf(
                    date,
                    csvEscape(e.title),
                    e.entryType,
                    e.category,
                    csvEscape(e.walletName),
                    csvEscape(e.contactName.orEmpty()),
                    e.contraDirection,
                    e.settlementStatus,
                    e.amountPaise.toString(),
                    csvEscape(ContraPaiseEngine.formatInr(e.amountPaise)),
                    csvEscape(e.note.orEmpty())
                ).joinToString(",")
                sb.appendLine(row)
            }
            file.writeText(sb.toString())
            shareFile(context, file, "text/csv", "ContraPay CSV Statement ($ownerName)")
            Result.success(file.name)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportPdfAndShare(
        context: Context,
        ownerName: String,
        netPosition: NetPositionSummary,
        entries: List<LedgerEntry>
    ): Result<String> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "ContraPay_Statement_${fileStampFormatter.format(Date())}.pdf")

            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            var page = document.startPage(pageInfo)
            var canvas = page.canvas

            val titlePaint = Paint().apply {
                color = Color.rgb(11, 31, 58)
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subPaint = Paint().apply {
                color = Color.rgb(71, 85, 105)
                textSize = 11f
            }
            val bodyPaint = Paint().apply {
                color = Color.rgb(15, 23, 42)
                textSize = 10.5f
            }
            val boldPaint = Paint().apply {
                color = Color.rgb(15, 23, 42)
                textSize = 11f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val dividerPaint = Paint().apply {
                color = Color.rgb(203, 213, 225)
                strokeWidth = 1f
            }

            var y = 48f
            canvas.drawText("ContraPay Financial Statement", 36f, y, titlePaint)
            y += 20f
            canvas.drawText("Account Holder: $ownerName  •  Generated ${dateFormatter.format(Date())}", 36f, y, subPaint)
            y += 22f
            canvas.drawLine(36f, y, pageWidth - 36f, y, dividerPaint)
            y += 20f

            canvas.drawText("Net Cash Position: ${ContraPaiseEngine.formatInr(netPosition.netWorthPaise)}", 36f, y, boldPaint)
            canvas.drawText("Contra Netted: ${ContraPaiseEngine.formatInr(netPosition.totalContraNettedPaise)}", 310f, y, boldPaint)
            y += 18f
            canvas.drawText("Receivables (Varavu): ${ContraPaiseEngine.formatInr(netPosition.totalReceivablesPaise)}", 36f, y, bodyPaint)
            canvas.drawText("Payables (Selavu): ${ContraPaiseEngine.formatInr(netPosition.totalPayablesPaise)}", 310f, y, bodyPaint)
            y += 24f
            canvas.drawLine(36f, y, pageWidth - 36f, y, dividerPaint)
            y += 18f

            canvas.drawText("Date", 36f, y, boldPaint)
            canvas.drawText("Description & Account", 110f, y, boldPaint)
            canvas.drawText("Status", 360f, y, boldPaint)
            canvas.drawText("Amount (INR)", 470f, y, boldPaint)
            y += 14f

            entries.forEach { entry ->
                if (y > pageHeight - 54f) {
                    document.finishPage(page)
                    pageNumber++
                    pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                    page = document.startPage(pageInfo)
                    canvas = page.canvas
                    y = 48f
                }
                canvas.drawLine(36f, y, pageWidth - 36f, y, dividerPaint)
                y += 16f
                canvas.drawText(dateFormatter.format(Date(entry.entryDateMillis)), 36f, y, bodyPaint)
                val desc = "${entry.title.take(32)} (${entry.walletName.take(12)})"
                canvas.drawText(desc, 110f, y, bodyPaint)
                canvas.drawText(entry.entryTypeEnum.enLabel.take(16), 360f, y, bodyPaint)
                canvas.drawText(ContraPaiseEngine.formatInr(entry.amountPaise), 470f, y, boldPaint)
                y += 8f
            }

            document.finishPage(page)
            FileOutputStream(file).use { out -> document.writeTo(out) }
            document.close()

            shareFile(context, file, "application/pdf", "ContraPay PDF Statement ($ownerName)")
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
