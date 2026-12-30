package com.example.domain

import android.content.Context
import android.net.Uri
import com.example.data.EntryType
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

enum class StatementSource(val label: String) {
    GPAY_HISTORY("GPay Statement"),
    BANK_CSV_EXCEL("Bank CSV / Excel"),
    BANK_PDF("Bank PDF"),
    BANK_SMS_TEXT("Bank / UPI Text"),
    SCREENSHOT_OCR("GPay / Bank Screenshot")
}

data class ParsedStatementTransaction(
    val id: String,
    val title: String,
    val rawDetails: String,
    val amountPaise: Long,
    val entryType: EntryType,
    val category: LedgerCategory,
    val categoryReason: String,
    val dateMillis: Long,
    val dateLabel: String,
    val payeeUpiId: String? = null,
    val referenceId: String? = null,
    val paymentChannel: String? = null,
    val source: StatementSource,
    val isDuplicateCandidate: Boolean = false,
    val selected: Boolean = true,
    val customCategoryName: String? = null,
    val learnedFromPast: Boolean = false,
    val hasExplicitTime: Boolean = false
) {
    val effectiveCategoryLabel: String
        get() = customCategoryName?.takeIf { it.isNotBlank() } ?: category.displayName

    val monthKey: String
        get() = SimpleDateFormat("yyyy-MM", Locale.US).format(Date(dateMillis))

    val monthLabel: String
        get() = SimpleDateFormat("MMM yyyy", Locale.US).format(Date(dateMillis))
}

data class CategorySpendBreakdown(
    val category: LedgerCategory,
    val totalPaise: Long,
    val count: Int,
    val sharePercent: Int,
    val customCategoryName: String? = null
) {
    val displayName: String
        get() = customCategoryName?.takeIf { it.isNotBlank() } ?: category.displayName
}

data class StatementAnalysisSummary(
    val sourceLabel: String,
    val sourceType: StatementSource,
    val transactions: List<ParsedStatementTransaction>,
    val parseHints: List<String> = emptyList()
) {
    val totalExpensePaise: Long
        get() = transactions.filter { it.entryType == EntryType.DEBIT_SELAVU }.sumOf { it.amountPaise }

    val totalIncomePaise: Long
        get() = transactions.filter { it.entryType == EntryType.CREDIT_VARAVU }.sumOf { it.amountPaise }

    val debitCount: Int
        get() = transactions.count { it.entryType == EntryType.DEBIT_SELAVU }

    val creditCount: Int
        get() = transactions.count { it.entryType == EntryType.CREDIT_VARAVU }

    val duplicateCount: Int
        get() = transactions.count { it.isDuplicateCandidate }

    val selfTransferCount: Int
        get() = transactions.count { it.entryType == EntryType.CONTRA_OFFSET }

    val selectedCount: Int
        get() = transactions.count { it.selected }

    val availableMonths: List<Pair<String, String>>
        get() = transactions
            .groupBy { it.monthKey }
            .entries
            .sortedByDescending { it.key }
            .map { (key, list) -> key to list.first().monthLabel }

    val categoryBreakdown: List<CategorySpendBreakdown>
        get() = computeCategoryBreakdown(transactions)

    companion object {
        fun computeCategoryBreakdown(transactions: List<ParsedStatementTransaction>): List<CategorySpendBreakdown> {
            val debits = transactions.filter { it.entryType == EntryType.DEBIT_SELAVU }
            val total = debits.sumOf { it.amountPaise }.coerceAtLeast(1L)
            return debits
                .groupBy { it.effectiveCategoryLabel }
                .map { (_, items) ->
                    val first = items.first()
                    val sum = items.sumOf { it.amountPaise }
                    val pct = ((sum * 100L) / total).toInt().coerceIn(0, 100)
                    CategorySpendBreakdown(
                        category = first.category,
                        totalPaise = sum,
                        count = items.size,
                        sharePercent = pct,
                        customCategoryName = first.customCategoryName?.takeIf { it.isNotBlank() }
                    )
                }
                .sortedByDescending { it.totalPaise }
        }
    }
}

object StatementExpenseParser {

    data class ParsedDateTime(
        val millis: Long,
        val hasExplicitTime: Boolean
    )

    private val UPI_REGEX = Regex("""\b([a-zA-Z0-9._-]{2,}@[a-zA-Z]{2,}(?:\.[a-zA-Z]{2,})?)\b""")
    private val REF_REGEX = Regex("""(?i)(?:upi\s*(?:txn|ref(?:erence)?|transaction)?\s*(?:id|no|number)?[:#\s-]*|utr[:#\s-]*|rrn[:#\s-]*|ref(?:erence)?\s*(?:no|id|number)?[:#\s-]*)([A-Z0-9]{8,24})""")
    private val GPAY_ROW_HEADER_REGEX = Regex(
        """^\s*(\d{1,2}\s+[A-Za-z]{3,9},?\s*\d{4})\s+(Paid to|Sent to|Received from|Self transfer to|Self transfer from|Refund from)\s+(.+?)\s+(?:[+-]\s*)?(?:₹|Rs\.?|INR)\s*([0-9,]+(?:\.\d{1,2})?)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val GPAY_TIME_REGEX = Regex(
        """(?i)\b(?:at\s+)?(\d{1,2}[:.]\d{2}(?::\d{2})?[\s\u00A0\u202F]*[AP]\.?M\.?|\d{1,2}:\d{2}(?::\d{2})?)\b"""
    )
    private val GPAY_BANK_LINE_REGEX = Regex("""^(?:Paid by|Paid to|Debited from|Credited to)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val CURRENCY_AMOUNT_REGEX = Regex("""(?i)(?:₹|rs\.?|inr)\s*([0-9,]+(?:\.\d{1,2})?)""")
    private val TRAILING_NUMBER_REGEX = Regex("""([+-]?\(?\d[\d,]*(?:\.\d{1,2})?\)?)\s*(?:dr|cr)?$""", RegexOption.IGNORE_CASE)
    private val LEADING_DATE_REGEX = Regex(
        """^\s*(\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{1,2}[-\s][A-Za-z]{3,9},?[-\s]\d{2,4}|\d{4}-\d{2}-\d{2})(?:[\s\u00A0\u202F,]+(?:at\s+)?(\d{1,2}[:.]\d{2}(?::\d{2})?(?:[\s\u00A0\u202F]*[AP]\.?M\.?)?))?(?:[\s\u00A0\u202F]+(.*))?$""",
        RegexOption.IGNORE_CASE
    )
    private val INLINE_DATE_REGEX = Regex(
        """\b(\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{1,2}[-\s][A-Za-z]{3,9}[-\s,]*\d{2,4}|[A-Za-z]{3,9}\s+\d{1,2},?\s*\d{4}|\d{4}-\d{2}-\d{2})\b"""
    )

    fun formatStatementDateLabel(millis: Long, hasExplicitTime: Boolean): String {
        val pattern = if (hasExplicitTime) "dd MMM yyyy, hh:mm a" else "dd MMM yyyy"
        return SimpleDateFormat(pattern, Locale.US).format(Date(millis))
    }

    suspend fun parseFromUri(
        context: Context,
        uri: Uri,
        existingEntries: List<LedgerEntry> = emptyList(),
        learnedMappings: Map<String, com.example.data.LearnedCategoryRule> = emptyMap()
    ): Result<StatementAnalysisSummary> = runCatching {
        val fileName = StatementPdfAndFileReader.queryDisplayName(context, uri) ?: "Uploaded Statement"
        val rawBytes = StatementPdfAndFileReader.readBytesFromUri(context, uri)
        if (rawBytes.isEmpty()) error("Selected file is empty.")

        if (StatementPdfAndFileReader.isLegacyXls(rawBytes)) {
            error("Legacy .xls format is not supported. Please export as Excel (.xlsx), CSV (.csv), or PDF.")
        }

        val summary = when {
            StatementPdfAndFileReader.isPdf(rawBytes) -> {
                when (val pdfExtract = StatementPdfAndFileReader.extractTextFromPdfBytes(rawBytes)) {
                    PdfTextExtractionResult.PasswordProtected -> {
                        val ocrText = StatementPdfAndFileReader.extractTextFromPdfUriWithOcr(context, uri).getOrThrow()
                        parseFreeformText(ocrText, StatementSource.BANK_PDF, fileName)
                    }
                    is PdfTextExtractionResult.ExtractedText -> {
                        runCatching {
                            parseFreeformText(pdfExtract.text, StatementSource.BANK_PDF, fileName)
                        }.getOrElse {
                            val ocrText = StatementPdfAndFileReader.extractTextFromPdfUriWithOcr(context, uri).getOrThrow()
                            parseFreeformText(ocrText, StatementSource.BANK_PDF, fileName)
                        }
                    }
                    is PdfTextExtractionResult.NeedsOcr -> {
                        val ocrText = StatementPdfAndFileReader.extractTextFromPdfUriWithOcr(context, uri).getOrThrow()
                        parseFreeformText(ocrText, StatementSource.BANK_PDF, fileName)
                    }
                }
            }
            StatementPdfAndFileReader.isImageBytes(rawBytes) -> {
                val ocrText = StatementPdfAndFileReader.extractTextFromImageUriWithOcr(context, uri).getOrThrow()
                parseFreeformText(ocrText, StatementSource.SCREENSHOT_OCR, fileName)
            }
            else -> {
                parseRawBytes(rawBytes, fileName)
            }
        }

        val smartApplied = applySmartCategoriesFromHistory(summary, existingEntries, learnedMappings)
        markDuplicatesAgainstLedger(smartApplied, existingEntries)
    }

    suspend fun parseScreenshotImageUri(
        context: Context,
        uri: Uri,
        existingEntries: List<LedgerEntry> = emptyList(),
        learnedMappings: Map<String, com.example.data.LearnedCategoryRule> = emptyMap()
    ): Result<StatementAnalysisSummary> = runCatching {
        val fileName = StatementPdfAndFileReader.queryDisplayName(context, uri) ?: "Statement Screenshot"
        val ocrText = StatementPdfAndFileReader.extractTextFromImageUriWithOcr(context, uri).getOrThrow()
        val summary = parseFreeformText(ocrText, StatementSource.SCREENSHOT_OCR, fileName)
        val smartApplied = applySmartCategoriesFromHistory(summary, existingEntries, learnedMappings)
        markDuplicatesAgainstLedger(smartApplied, existingEntries)
    }

    /**
     * Learns merchant/UPI category choices from past ledger entries (e.g. last month's edits)
     * and saved local preferences, falling back to built-in rules when no prior history exists.
     */
    fun applySmartCategoriesFromHistory(
        summary: StatementAnalysisSummary,
        existingEntries: List<LedgerEntry>,
        learnedMappings: Map<String, com.example.data.LearnedCategoryRule> = emptyMap()
    ): StatementAnalysisSummary {
        if (summary.transactions.isEmpty() || (existingEntries.isEmpty() && learnedMappings.isEmpty())) {
            return summary
        }

        val monthFmt = SimpleDateFormat("MMM yyyy", Locale.US)
        val historyByTitle = HashMap<String, Pair<LedgerEntry, String>>()
        val historyByUpi = HashMap<String, Pair<LedgerEntry, String>>()

        existingEntries
            .sortedByDescending { it.entryDateMillis }
            .forEach { entry ->
                if (entry.entryTypeEnum == EntryType.CONTRA_OFFSET) return@forEach
                val mLabel = monthFmt.format(Date(entry.entryDateMillis))
                val normTitle = com.example.data.StatementCategoryStore.normalizeMerchantKey(entry.title)
                if (normTitle.length >= 3 && !historyByTitle.containsKey(normTitle)) {
                    historyByTitle[normTitle] = entry to mLabel
                }
                val entryUpi = UPI_REGEX.find(entry.note.orEmpty())?.groupValues?.get(1)?.lowercase(Locale.US)
                if (!entryUpi.isNullOrBlank() && !historyByUpi.containsKey(entryUpi)) {
                    historyByUpi[entryUpi] = entry to mLabel
                }
            }

        var learnedCount = 0
        val updated = summary.transactions.map { tx ->
            if (tx.entryType == EntryType.CONTRA_OFFSET) return@map tx

            val normTitle = com.example.data.StatementCategoryStore.normalizeMerchantKey(tx.title)
            val txUpi = tx.payeeUpiId?.lowercase(Locale.US)

            // 1. Explicit user-saved / edited rules always win over older automatic guesses
            val savedRule = (txUpi?.let { learnedMappings[it] })
                ?: learnedMappings[normTitle]
                ?: findPrefixLearnedMatch(normTitle, learnedMappings)
            if (savedRule != null) {
                learnedCount++
                return@map tx.copy(
                    category = savedRule.baseCategory,
                    customCategoryName = savedRule.customCategoryName,
                    categoryReason = "Smart match from your category edit",
                    learnedFromPast = true
                )
            }

            // 2. Fall back to past ledger history (exact UPI, exact merchant, or brand prefix)
            val historyMatch = (txUpi?.let { historyByUpi[it] })
                ?: historyByTitle[normTitle]
                ?: findPrefixHistoryMatch(normTitle, tx.entryType, historyByTitle)
            if (historyMatch != null && historyMatch.first.entryTypeEnum == tx.entryType) {
                val (prevEntry, prevMonth) = historyMatch
                val prevCustom = prevEntry.customCategoryName
                val prevCat = prevEntry.categoryEnum
                if (prevCustom != null || prevCat != LedgerCategory.OTHER || tx.category == LedgerCategory.OTHER) {
                    learnedCount++
                    return@map tx.copy(
                        category = prevCat,
                        customCategoryName = prevCustom,
                        categoryReason = "Smart match from $prevMonth",
                        learnedFromPast = true
                    )
                }
            }

            tx
        }

        val hints = if (learnedCount > 0) {
            summary.parseHints + "Auto-matched $learnedCount transaction(s) from your category history."
        } else {
            summary.parseHints
        }
        return summary.copy(transactions = updated, parseHints = hints)
    }

    private fun findPrefixLearnedMatch(
        normTitle: String,
        learnedMappings: Map<String, com.example.data.LearnedCategoryRule>
    ): com.example.data.LearnedCategoryRule? {
        if (normTitle.length < 5 || learnedMappings.isEmpty()) return null
        return learnedMappings.entries
            .filter { (k, _) -> k.length >= 5 && !isGenericMerchantKey(k) }
            .sortedByDescending { it.key.length }
            .firstOrNull { (k, _) ->
                normTitle.startsWith("$k ") || k.startsWith("$normTitle ")
            }
            ?.value
    }

    private fun findPrefixHistoryMatch(
        normTitle: String,
        entryType: EntryType,
        historyByTitle: Map<String, Pair<LedgerEntry, String>>
    ): Pair<LedgerEntry, String>? {
        if (normTitle.length < 5 || historyByTitle.isEmpty()) return null
        return historyByTitle.entries
            .filter { (k, pair) ->
                k.length >= 5 &&
                    pair.first.entryTypeEnum == entryType &&
                    !isGenericMerchantKey(k) &&
                    (pair.first.customCategoryName != null || pair.first.categoryEnum != LedgerCategory.OTHER)
            }
            .sortedByDescending { it.key.length }
            .firstOrNull { (k, _) ->
                normTitle.startsWith("$k ") || k.startsWith("$normTitle ")
            }
            ?.value
    }

    private fun isGenericMerchantKey(key: String): Boolean {
        return key in setOf(
            "payment", "transfer", "bank transfer", "upi payment", "online order",
            "self transfer", "bill payment", "cash withdrawal", "credit card"
        )
    }

    fun parseRawBytes(rawBytes: ByteArray, sourceLabel: String = "Uploaded Statement"): StatementAnalysisSummary {
        if (rawBytes.isEmpty()) error("Selected file is empty.")
        if (StatementPdfAndFileReader.isLegacyXls(rawBytes)) {
            error("Legacy .xls format is not supported. Please save as Excel (.xlsx) or CSV (.csv).")
        }
        if (StatementPdfAndFileReader.isZipXlsx(rawBytes)) {
            val sheets = StatementPdfAndFileReader.parseXlsxSheets(rawBytes)
            for (sheet in sheets) {
                val parsed = parseTableRows(sheet, StatementSource.BANK_CSV_EXCEL, sourceLabel)
                if (parsed.transactions.isNotEmpty()) return parsed
            }
            error("No transactions found inside Excel (.xlsx) file. Ensure columns include Date, Description/Narration, and Debit/Credit/Amount.")
        }
        if (StatementPdfAndFileReader.isPdf(rawBytes)) {
            return when (val pdfRes = StatementPdfAndFileReader.extractTextFromPdfBytes(rawBytes)) {
                PdfTextExtractionResult.PasswordProtected ->
                    error("This PDF is password-protected. Unlock it first or upload CSV / Excel (.xlsx).")
                is PdfTextExtractionResult.ExtractedText ->
                    parseFreeformText(pdfRes.text, StatementSource.BANK_PDF, sourceLabel)
                is PdfTextExtractionResult.NeedsOcr ->
                    error(pdfRes.reason)
            }
        }

        val text = StatementPdfAndFileReader.decodeUtfText(rawBytes)
        return parseTextContent(text, sourceLabel)
    }

    fun parseTextContent(
        rawText: String,
        sourceLabel: String = "Pasted Statement",
        preferredSource: StatementSource? = null
    ): StatementAnalysisSummary {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) error("No statement text provided.")

        // 1. Google Takeout GPay JSON
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            val jsonParsed = runCatching { parseGpayJson(trimmed, sourceLabel) }.getOrNull()
            if (jsonParsed != null && jsonParsed.transactions.isNotEmpty()) return jsonParsed
        }

        // 2. Google Takeout GPay HTML
        if (trimmed.contains("<html", ignoreCase = true) || trimmed.contains("<div", ignoreCase = true)) {
            val htmlText = stripHtmlToLines(trimmed)
            val htmlParsed = runCatching { parseFreeformText(htmlText, StatementSource.GPAY_HISTORY, sourceLabel) }.getOrNull()
            if (htmlParsed != null && htmlParsed.transactions.isNotEmpty()) return htmlParsed
        }

        // 3. Structured CSV / TSV / Semicolon-delimited table
        val lines = trimmed.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val looksLikeDelimited = lines.take(20).count { it.count { ch -> ch == ',' || ch == '\t' || ch == ';' } >= 2 } >= 2
        if (looksLikeDelimited) {
            val table = lines.filter { it.isNotBlank() }.map { splitDelimitedLine(it) }
            val csvParsed = runCatching {
                parseTableRows(table, preferredSource ?: StatementSource.BANK_CSV_EXCEL, sourceLabel)
            }.getOrNull()
            if (csvParsed != null && csvParsed.transactions.isNotEmpty()) return csvParsed
        }

        // 4. Freeform Bank PDF / GPay History / Bank SMS text
        return parseFreeformText(trimmed, preferredSource ?: detectTextSource(trimmed), sourceLabel)
    }

    fun markDuplicatesAgainstLedger(
        summary: StatementAnalysisSummary,
        existingEntries: List<LedgerEntry>
    ): StatementAnalysisSummary {
        if (existingEntries.isEmpty() || summary.transactions.isEmpty()) return summary
        val updated = summary.transactions.map { tx ->
            val isDup = existingEntries.any { existing ->
                val sameAmount = existing.amountPaise == tx.amountPaise
                val sameType = existing.entryTypeEnum == tx.entryType
                val closeDate = abs(existing.entryDateMillis - tx.dateMillis) <= 36L * 3600L * 1000L
                if (!sameAmount || !sameType || !closeDate) return@any false

                val refMatch = !tx.referenceId.isNullOrBlank() &&
                    (existing.note?.contains(tx.referenceId, ignoreCase = true) == true)
                val titleTokens = tx.title.lowercase(Locale.US).split(Regex("[^a-z0-9]+")).filter { it.length >= 3 }
                val existingLower = "${existing.title} ${existing.note.orEmpty()}".lowercase(Locale.US)
                val nameMatch = titleTokens.any { existingLower.contains(it) } ||
                    existing.title.equals(tx.title, ignoreCase = true)
                refMatch || nameMatch
            }
            if (isDup) tx.copy(isDuplicateCandidate = true, selected = false) else tx
        }
        return summary.copy(transactions = updated)
    }

    // ==================== 1. TABULAR BANK & GPAY CSV / XLSX PARSER ====================

    fun parseTableRows(
        table: List<List<String>>,
        sourceType: StatementSource,
        sourceLabel: String
    ): StatementAnalysisSummary {
        if (table.isEmpty()) return StatementAnalysisSummary(sourceLabel, sourceType, emptyList())

        var headerIdx = -1
        val scanLimit = minOf(table.size, 30)
        for (i in 0 until scanLimit) {
            val row = table[i]
            if (row.count { it.isNotBlank() } >= 3 && looksLikeStatementHeader(row)) {
                headerIdx = i
                break
            }
        }
        if (headerIdx < 0) {
            // Try 2-column header fallback (Date/Description/Amount)
            for (i in 0 until scanLimit) {
                val row = table[i]
                if (row.count { it.isNotBlank() } >= 2 && looksLikeStatementHeader(row)) {
                    headerIdx = i
                    break
                }
            }
        }

        val headers = if (headerIdx >= 0) table[headerIdx].map { it.lowercase(Locale.US).trim() } else emptyList()
        val dateCol = headers.indexOfFirst {
            it == "date" || it.contains("txn date") || it.contains("transaction date") ||
                it.contains("tran date") || it.contains("value date") || it.contains("val date") ||
                it.contains("posting date") || it.contains("date")
        }
        val timeCol = headers.indexOfFirst {
            it == "time" || it.contains("txn time") || it.contains("transaction time") ||
                it.contains("tran time") || it.contains("value time") || it == "timestamp"
        }.takeIf { it != dateCol } ?: -1
        val descCol = headers.indexOfFirst {
            it.contains("narration") || it.contains("particular") || it.contains("description") ||
                it.contains("remark") || it.contains("detail") || it.contains("memo") ||
                it.contains("merchant") || it.contains("payee") || it.contains("to / from")
        }
        val debitCol = headers.indexOfFirst {
            (it.contains("debit") && !it.contains("credit")) ||
                it.contains("withdrawal") || it == "dr" || it == "dr." ||
                it.contains("debit amt") || it.contains("paid") || it.contains("outflow")
        }
        val creditCol = headers.indexOfFirst {
            (it.contains("credit") && !it.contains("debit")) ||
                it.contains("deposit") || it == "cr" || it == "cr." ||
                it.contains("credit amt") || it.contains("received") || it.contains("inflow")
        }
        val amountCol = headers.indexOfFirst {
            it == "amount" || it.contains("txn amount") || it.contains("transaction amount") ||
                it == "amt" || it.contains("amount(") || it.contains("inr") || it.contains("value")
        }
        val typeCol = headers.indexOfFirst {
            it == "type" || it.contains("dr/cr") || it.contains("cr/dr") ||
                it.contains("d/c") || it.contains("txn type") || it.contains("debit/credit")
        }
        val refCol = headers.indexOfFirst {
            it.contains("ref") || it.contains("utr") || it.contains("chq") ||
                it.contains("cheque") || it.contains("rrn") || it.contains("transaction id") || it.contains("txn id")
        }
        val balanceCol = headers.indexOfFirst {
            it.contains("balance") || it.contains("closing") || it == "bal"
        }

        val effectiveStart = if (headerIdx >= 0) headerIdx + 1 else 0
        val out = mutableListOf<ParsedStatementTransaction>()
        var isGpayCsv = headers.any { it.contains("transaction id") || it.contains("gpay") || it.contains("google pay") }

        for (r in effectiveStart until table.size) {
            val cells = table[r].map { it.trim() }
            if (cells.all { it.isBlank() }) continue
            if (cells.count { it.isNotBlank() } >= 3 && looksLikeStatementHeader(cells)) continue

            val joinedRowLower = cells.joinToString(" ").lowercase(Locale.US)
            if (joinedRowLower.startsWith("opening balance") ||
                joinedRowLower.startsWith("closing balance") ||
                joinedRowLower.startsWith("total") ||
                joinedRowLower.contains("statement summary") ||
                joinedRowLower.contains("brought forward") ||
                joinedRowLower.contains("carried forward")
            ) {
                continue
            }

            val rawDate = cells.getOrNull(dateCol)?.takeIf { dateCol >= 0 }
                ?: cells.firstOrNull { parseDateTimeWithMeta(it) != null }
                ?: continue
            val rawTime = cells.getOrNull(timeCol)?.takeIf { timeCol >= 0 && it.isNotBlank() }
            val parsedDateTime = combineExcelOrTextDateTime(rawDate, rawTime) ?: continue
            val dateMillis = parsedDateTime.millis

            val narration = buildString {
                if (descCol >= 0 && !cells.getOrNull(descCol).isNullOrBlank()) {
                    append(cells[descCol])
                } else {
                    val candidates = cells.filterIndexed { idx, v ->
                        idx != dateCol && idx != timeCol && idx != debitCol && idx != creditCol && idx != amountCol &&
                            idx != balanceCol && idx != typeCol && v.any(Char::isLetter)
                    }
                    append(candidates.joinToString(" • "))
                }
            }.trim()

            if (narration.isBlank() && refCol < 0) continue

            val refText = cells.getOrNull(refCol)?.takeIf { refCol >= 0 && it.isNotBlank() }

            val debitVal = cells.getOrNull(debitCol)?.takeIf { debitCol >= 0 }?.let { parseSignedAmount(it) }
            val creditVal = cells.getOrNull(creditCol)?.takeIf { creditCol >= 0 }?.let { parseSignedAmount(it) }

            var resolvedPaise: Long? = null
            var resolvedType: EntryType? = null

            if (debitVal != null && debitVal.paise > 0L && (creditVal == null || creditVal.paise == 0L)) {
                resolvedPaise = debitVal.paise
                resolvedType = EntryType.DEBIT_SELAVU
            } else if (creditVal != null && creditVal.paise > 0L && (debitVal == null || debitVal.paise == 0L)) {
                resolvedPaise = creditVal.paise
                resolvedType = EntryType.CREDIT_VARAVU
            } else if (amountCol >= 0) {
                val amtParsed = cells.getOrNull(amountCol)?.let { parseSignedAmount(it) }
                if (amtParsed != null && amtParsed.paise > 0L) {
                    val typeCell = cells.getOrNull(typeCol)?.lowercase(Locale.US).orEmpty()
                    val isCr = when {
                        typeCell.contains("cr") || typeCell.contains("credit") || typeCell.contains("received") || typeCell.contains("deposit") -> true
                        typeCell.contains("dr") || typeCell.contains("debit") || typeCell.contains("paid") || typeCell.contains("sent") -> false
                        amtParsed.explicitType != null -> amtParsed.explicitType == EntryType.CREDIT_VARAVU
                        else -> inferCreditFromNarration(narration)
                    }
                    resolvedPaise = amtParsed.paise
                    resolvedType = if (isCr) EntryType.CREDIT_VARAVU else EntryType.DEBIT_SELAVU
                }
            }

            if (resolvedPaise == null || resolvedPaise <= 0L || resolvedType == null) continue

            if (narration.contains("gpay", ignoreCase = true) || narration.contains("google pay", ignoreCase = true)) {
                isGpayCsv = true
            }

            out.add(
                buildParsedTransaction(
                    index = out.size,
                    rawNarration = listOfNotNull(narration.takeIf { it.isNotBlank() }, refText?.let { "Ref: $it" }).joinToString(" | "),
                    explicitTitle = null,
                    explicitRef = refText,
                    amountPaise = resolvedPaise,
                    entryType = resolvedType,
                    dateMillis = dateMillis,
                    source = if (isGpayCsv) StatementSource.GPAY_HISTORY else sourceType,
                    hasExplicitTime = parsedDateTime.hasExplicitTime
                )
            )
        }

        val finalType = if (isGpayCsv) StatementSource.GPAY_HISTORY else sourceType
        val hints = if (out.isEmpty()) {
            listOf("Could not detect transaction rows. Ensure columns include Date, Particulars/Narration, and Debit/Credit or Amount.")
        } else emptyList()
        return StatementAnalysisSummary(sourceLabel, finalType, out.sortedByDescending { it.dateMillis }, hints)
    }

    private fun looksLikeStatementHeader(row: List<String>): Boolean {
        val joined = row.joinToString(" ").lowercase(Locale.US)
        val hasDate = joined.contains("date")
        val hasDesc = joined.contains("narration") || joined.contains("description") ||
            joined.contains("particular") || joined.contains("remark") ||
            joined.contains("detail") || joined.contains("merchant") || joined.contains("title")
        val hasAmt = joined.contains("debit") || joined.contains("credit") ||
            joined.contains("withdrawal") || joined.contains("deposit") ||
            joined.contains("amount") || joined.contains("paid") || joined.contains("balance")
        return hasDate && (hasDesc || hasAmt)
    }

    // ==================== 2. GOOGLE TAKEOUT GPAY JSON PARSER ====================

    fun parseGpayJson(jsonText: String, sourceLabel: String = "GPay Takeout JSON"): StatementAnalysisSummary {
        val root = MiniJsonParser.parse(jsonText)
        val records = when (root) {
            is JsonVal.Arr -> root.items.mapNotNull { it as? JsonVal.Obj }
            is JsonVal.Obj -> {
                val nested = listOf("transactions", "items", "records", "activity", "MyActivity")
                    .firstNotNullOfOrNull { key -> (root.map[key] as? JsonVal.Arr)?.items }
                nested?.mapNotNull { it as? JsonVal.Obj } ?: listOf(root)
            }
            else -> emptyList()
        }

        val parsed = mutableListOf<ParsedStatementTransaction>()
        for (obj in records) {
            val title = obj.str("title") ?: obj.str("description") ?: obj.str("merchant") ?: continue
            val timeRaw = obj.str("time") ?: obj.str("date") ?: obj.str("timestamp")
            val parsedDateTime = timeRaw?.let { parseDateTimeWithMeta(it) }
                ?: ParsedDateTime(System.currentTimeMillis(), hasExplicitTime = true)
            val dateMillis = parsedDateTime.millis
            val subtitlesText = (obj.map["subtitles"] as? JsonVal.Arr)?.items
                ?.mapNotNull { (it as? JsonVal.Obj)?.str("name") ?: (it as? JsonVal.Str)?.value }
                ?.joinToString(" • ")
                .orEmpty()
            val detailsObjText = obj.str("details").orEmpty()
            val combinedText = listOf(title, subtitlesText, detailsObjText).filter { it.isNotBlank() }.joinToString(" | ")

            val amountPaise = extractPrimaryCurrencyPaise(combinedText) ?: continue
            val lower = combinedText.lowercase(Locale.US)
            val isCredit = lower.startsWith("received") || lower.contains("received ₹") ||
                lower.contains("received rs") || lower.contains("cashback") || lower.contains("refund")
            val entryType = if (isCredit) EntryType.CREDIT_VARAVU else EntryType.DEBIT_SELAVU

            val cleanMerchant = extractGpayCounterparty(title) ?: cleanNarrationToMerchant(title)
            parsed.add(
                buildParsedTransaction(
                    index = parsed.size,
                    rawNarration = combinedText,
                    explicitTitle = cleanMerchant,
                    explicitRef = extractRefId(combinedText),
                    amountPaise = amountPaise,
                    entryType = entryType,
                    dateMillis = dateMillis,
                    source = StatementSource.GPAY_HISTORY,
                    hasExplicitTime = parsedDateTime.hasExplicitTime
                )
            )
        }

        return StatementAnalysisSummary(
            sourceLabel = sourceLabel,
            sourceType = StatementSource.GPAY_HISTORY,
            transactions = parsed.sortedByDescending { it.dateMillis }
        )
    }

    // ==================== 3. BANK PDF / GPAY HISTORY / SMS FREEFORM PARSER ====================

    fun parseFreeformText(
        rawText: String,
        sourceType: StatementSource,
        sourceLabel: String
    ): StatementAnalysisSummary {
        val lines = rawText
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        // Strategy 0: Official Google Pay statement PDF / text rows
        // ("01 Nov, 2026 Paid to <Merchant> ₹37" + time + "UPI reference number: ..." + "Paid by <Bank>")
        val gpayOfficialRows = parseGpayStatementLines(lines, sourceType)
        if (gpayOfficialRows.isNotEmpty()) {
            val resolvedSource = if (sourceType == StatementSource.SCREENSHOT_OCR) sourceType else StatementSource.GPAY_HISTORY
            val selfCount = gpayOfficialRows.count { it.entryType == EntryType.CONTRA_OFFSET }
            val hints = buildList {
                if (selfCount > 0) {
                    add("$selfCount self transfer(s) detected and excluded from expense/income totals to match your Google Pay statement.")
                }
            }
            return StatementAnalysisSummary(
                sourceLabel = sourceLabel,
                sourceType = resolvedSource,
                transactions = gpayOfficialRows.sortedByDescending { it.dateMillis },
                parseHints = hints
            )
        }

        // Strategy A: Bank statement date-led rows (multi-line wrapped narration supported)
        val bankRows = parseDateAnchoredBankLines(lines, sourceType)
        // Strategy B: GPay transaction history blocks (Paid to / Received from + ₹ + date)
        val gpayRows = parseGpayActivityBlocks(lines, sourceType)
        // Strategy C: Bank / UPI SMS alerts
        val smsRows = parseBankSmsLines(lines, sourceType)

        val bestRows = listOf(bankRows, gpayRows, smsRows)
            .maxByOrNull { it.size }
            .orEmpty()

        val resolvedSource = when {
            bestRows === gpayRows && gpayRows.isNotEmpty() && sourceType != StatementSource.SCREENSHOT_OCR -> StatementSource.GPAY_HISTORY
            else -> sourceType
        }

        if (bestRows.isEmpty()) {
            error("No recognizable GPay or Bank transactions found in '$sourceLabel'. Try uploading a bank CSV/Excel, GPay Takeout JSON, or clearer PDF/screenshot.")
        }

        return StatementAnalysisSummary(
            sourceLabel = sourceLabel,
            sourceType = resolvedSource,
            transactions = bestRows.sortedByDescending { it.dateMillis }
        )
    }

    private fun parseGpayStatementLines(
        lines: List<String>,
        sourceType: StatementSource
    ): List<ParsedStatementTransaction> {
        val out = mutableListOf<ParsedStatementTransaction>()
        var i = 0
        while (i < lines.size) {
            val headerMatch = GPAY_ROW_HEADER_REGEX.find(lines[i])
            if (headerMatch == null) {
                i++
                continue
            }

            val dateStr = headerMatch.groupValues[1].trim()
            val actionVerb = headerMatch.groupValues[2].trim()
            val merchant = headerMatch.groupValues[3].trim()
            val amountRaw = headerMatch.groupValues[4].trim()
            val amountPaise = parseSignedAmount(amountRaw)?.paise ?: 0L
            if (amountPaise <= 0L) {
                i++
                continue
            }

            val detailLines = mutableListOf<String>()
            var j = i + 1
            while (j < lines.size && detailLines.size < 6) {
                val nextLine = lines[j]
                val nextLower = nextLine.lowercase(Locale.US)
                if (GPAY_ROW_HEADER_REGEX.containsMatchIn(nextLine) ||
                    nextLower.startsWith("note:") ||
                    nextLower.startsWith("page ") ||
                    nextLower.startsWith("date & time") ||
                    nextLower.startsWith("transaction statement") ||
                    nextLower.startsWith("sent received")
                ) {
                    break
                }
                detailLines.add(nextLine)
                j++
            }

            val timeStr = detailLines.firstNotNullOfOrNull { GPAY_TIME_REGEX.find(it)?.groupValues?.get(1) }
            val parsedDateTime = if (timeStr != null) {
                parseDateTimeWithMeta("$dateStr $timeStr")
                    ?: parseDateTimeWithMeta(dateStr)
                    ?: ParsedDateTime(System.currentTimeMillis(), hasExplicitTime = false)
            } else {
                parseDateTimeWithMeta(dateStr)
                    ?: ParsedDateTime(System.currentTimeMillis(), hasExplicitTime = false)
            }
            val dateMillis = parsedDateTime.millis

            val detailsJoined = detailLines.joinToString(" | ")
            val refId = extractRefId(detailsJoined)
            val bankName = detailLines.firstNotNullOfOrNull { dl ->
                GPAY_BANK_LINE_REGEX.find(dl)?.groupValues?.get(1)?.trim()
            }
            val channel = if (!bankName.isNullOrBlank()) "GPay • $bankName" else "GPay"

            val actionLower = actionVerb.lowercase(Locale.US)
            val isSelfTransfer = actionLower.startsWith("self transfer")
            val isCredit = actionLower.startsWith("received") || actionLower.startsWith("refund")
            val entryType = when {
                isSelfTransfer -> EntryType.CONTRA_OFFSET
                isCredit -> EntryType.CREDIT_VARAVU
                else -> EntryType.DEBIT_SELAVU
            }

            val rawNarration = buildList {
                add("$actionVerb $merchant")
                if (!bankName.isNullOrBlank()) {
                    add(if (isCredit) "Paid to $bankName" else "Paid by $bankName")
                }
                if (timeStr != null) add(timeStr)
            }.joinToString(" | ")

            out.add(
                buildParsedTransaction(
                    index = out.size,
                    rawNarration = rawNarration,
                    explicitTitle = merchant.ifBlank { actionVerb },
                    explicitRef = refId,
                    amountPaise = amountPaise,
                    entryType = entryType,
                    dateMillis = dateMillis,
                    source = if (sourceType == StatementSource.SCREENSHOT_OCR) sourceType else StatementSource.GPAY_HISTORY,
                    explicitChannel = channel,
                    explicitSelected = !isSelfTransfer,
                    explicitCategory = if (isSelfTransfer) {
                        LedgerCategory.CONTRA_IOU to "Self transfer (excluded from totals)"
                    } else {
                        null
                    },
                    hasExplicitTime = parsedDateTime.hasExplicitTime
                )
            )
            i = j
        }
        return out
    }

    private fun parseDateAnchoredBankLines(
        lines: List<String>,
        sourceType: StatementSource
    ): List<ParsedStatementTransaction> {
        val groupedRows = mutableListOf<Pair<String, StringBuilder>>()
        for (line in lines) {
            val lower = line.lowercase(Locale.US)
            if (lower.startsWith("page ") || lower.startsWith("opening balance") || lower.startsWith("closing balance")) {
                continue
            }
            val dateMatch = LEADING_DATE_REGEX.find(line)
            if (dateMatch != null && parseDateTimeWithMeta(dateMatch.groupValues[1]) != null) {
                val rawDatePart = dateMatch.groupValues[1].trim()
                val rawTimePart = dateMatch.groupValues[2].trim()
                val combinedDateTime = if (rawTimePart.isNotEmpty()) "$rawDatePart $rawTimePart" else rawDatePart
                groupedRows.add(combinedDateTime to StringBuilder(dateMatch.groupValues[3].trim()))
            } else if (groupedRows.isNotEmpty()) {
                val prev = groupedRows.last().second
                if (prev.length < 320 && !lower.contains("statement of account") && !lower.startsWith("balance brought")) {
                    if (prev.isNotEmpty()) prev.append(' ')
                    prev.append(line)
                }
            }
        }

        if (groupedRows.isEmpty()) return emptyList()

        val out = mutableListOf<ParsedStatementTransaction>()
        var previousBalancePaise: Long? = null

        for ((rawDate, bodySb) in groupedRows) {
            val body = bodySb.toString().trim()
            val parsedDateTime = parseDateTimeWithMeta(rawDate)?.let { dt ->
                if (dt.hasExplicitTime) dt else extractDateTimeFromText(body, fallbackDateStr = rawDate) ?: dt
            } ?: continue
            val dateMillis = parsedDateTime.millis
            if (body.isBlank()) continue
            val lowerBody = body.lowercase(Locale.US)
            if (lowerBody.startsWith("opening balance") || lowerBody.startsWith("closing balance")) {
                // Capture opening balance if present to boost Dr/Cr inference on row #1
                val balNum = extractTrailingNumberTokens(body).lastOrNull()
                if (balNum != null) previousBalancePaise = balNum.paise
                continue
            }

            val numericTokens = extractTrailingNumberTokens(body)
            if (numericTokens.isEmpty()) continue

            // Filter plausible transaction figures (> 0 and <= 10 crore)
            val validNums = numericTokens.filter { it.paise in 100L..1_000_000_000L }
            if (validNums.isEmpty()) continue

            var txnAmountPaise: Long? = null
            var entryType: EntryType? = null
            var currentBalancePaise: Long? = null
            var narrationCutIdx = body.length

            if (validNums.size >= 2) {
                // Common Bank PDF pattern: "<Narration> <TxnAmount> <RunningBalance>"
                // or "<Narration> <Debit> <Credit> <RunningBalance>"
                val last = validNums.last()
                val secondLast = validNums[validNums.size - 2]
                currentBalancePaise = last.paise
                txnAmountPaise = secondLast.paise
                narrationCutIdx = secondLast.startIndex

                entryType = when {
                    secondLast.explicitType != null -> secondLast.explicitType
                    previousBalancePaise != null -> {
                        val diffDebit = abs((previousBalancePaise - txnAmountPaise) - currentBalancePaise)
                        val diffCredit = abs((previousBalancePaise + txnAmountPaise) - currentBalancePaise)
                        when {
                            diffDebit <= 200L -> EntryType.DEBIT_SELAVU
                            diffCredit <= 200L -> EntryType.CREDIT_VARAVU
                            else -> if (inferCreditFromNarration(body)) EntryType.CREDIT_VARAVU else EntryType.DEBIT_SELAVU
                        }
                    }
                    else -> if (inferCreditFromNarration(body)) EntryType.CREDIT_VARAVU else EntryType.DEBIT_SELAVU
                }
            } else {
                val only = validNums.first()
                txnAmountPaise = only.paise
                narrationCutIdx = only.startIndex
                entryType = only.explicitType ?: if (inferCreditFromNarration(body)) {
                    EntryType.CREDIT_VARAVU
                } else {
                    EntryType.DEBIT_SELAVU
                }
            }

            if (currentBalancePaise != null) {
                previousBalancePaise = currentBalancePaise
            }

            val cleanBodyNarration = body.substring(0, narrationCutIdx.coerceIn(0, body.length)).trim()
                .ifBlank { body }

            if (txnAmountPaise > 0L) {
                out.add(
                    buildParsedTransaction(
                        index = out.size,
                        rawNarration = cleanBodyNarration,
                        explicitTitle = null,
                        explicitRef = extractRefId(body),
                        amountPaise = txnAmountPaise,
                        entryType = entryType,
                        dateMillis = dateMillis,
                        source = sourceType,
                        hasExplicitTime = parsedDateTime.hasExplicitTime
                    )
                )
            }
        }
        return out
    }

    private fun parseGpayActivityBlocks(
        lines: List<String>,
        sourceType: StatementSource
    ): List<ParsedStatementTransaction> {
        val out = mutableListOf<ParsedStatementTransaction>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val lower = line.lowercase(Locale.US)
            val isPaidLine = lower.startsWith("paid to ") || lower.startsWith("sent to ") ||
                lower.startsWith("self transfer to ") || lower.startsWith("self transfer from ") ||
                lower.contains("paid ₹") || lower.contains("sent ₹") ||
                lower.startsWith("received from ") || lower.contains("received ₹") ||
                lower.startsWith("cashback") || lower.startsWith("refund from ")

            if (!isPaidLine) {
                i++
                continue
            }

            // Collect 1..4 neighbor lines belonging to this GPay card/row
            val block = mutableListOf(line)
            var j = i + 1
            while (j < lines.size && block.size < 5) {
                val nextLower = lines[j].lowercase(Locale.US)
                if (nextLower.startsWith("paid to ") || nextLower.startsWith("sent to ") ||
                    nextLower.startsWith("self transfer to ") || nextLower.startsWith("self transfer from ") ||
                    nextLower.startsWith("received from ") || nextLower.startsWith("refund from ")
                ) {
                    break
                }
                block.add(lines[j])
                j++
            }

            val blockText = block.joinToString(" | ")
            val amountPaise = extractPrimaryCurrencyPaise(blockText)
                ?: block.firstNotNullOfOrNull { parseSignedAmount(it)?.paise }

            if (amountPaise != null && amountPaise in 100L..1_000_000_000L) {
                val isSelfTransfer = lower.startsWith("self transfer")
                val isCredit = lower.startsWith("received") || lower.contains("received ₹") ||
                    lower.startsWith("cashback") || lower.startsWith("refund") ||
                    blockText.contains("+ ₹") || blockText.contains("+₹")
                val entryType = when {
                    isSelfTransfer -> EntryType.CONTRA_OFFSET
                    isCredit -> EntryType.CREDIT_VARAVU
                    else -> EntryType.DEBIT_SELAVU
                }
                val parsedDateTime = extractDateTimeFromText(blockText)
                    ?: ParsedDateTime(System.currentTimeMillis(), hasExplicitTime = false)
                val dateMillis = parsedDateTime.millis
                val merchant = extractGpayCounterparty(line)
                    ?: block.getOrNull(1)?.takeIf { !it.contains("₹") && it.any(Char::isLetter) }?.take(60)
                    ?: cleanNarrationToMerchant(line)

                out.add(
                    buildParsedTransaction(
                        index = out.size,
                        rawNarration = blockText,
                        explicitTitle = merchant,
                        explicitRef = extractRefId(blockText),
                        amountPaise = amountPaise,
                        entryType = entryType,
                        dateMillis = dateMillis,
                        source = if (sourceType == StatementSource.SCREENSHOT_OCR) sourceType else StatementSource.GPAY_HISTORY,
                        explicitSelected = !isSelfTransfer,
                        explicitCategory = if (isSelfTransfer) {
                            LedgerCategory.CONTRA_IOU to "Self transfer (excluded from totals)"
                        } else {
                            null
                        },
                        hasExplicitTime = parsedDateTime.hasExplicitTime
                    )
                )
                i = j
                continue
            }
            i++
        }
        return out
    }

    private fun parseBankSmsLines(
        lines: List<String>,
        sourceType: StatementSource
    ): List<ParsedStatementTransaction> {
        val out = mutableListOf<ParsedStatementTransaction>()
        for (line in lines) {
            val lower = line.lowercase(Locale.US)
            val looksLikeBankAlert = lower.contains("debited") || lower.contains("credited") ||
                lower.contains("spent") || lower.contains("withdrawn") ||
                lower.contains("received") || lower.contains("paid") || lower.contains("txn")
            if (!looksLikeBankAlert) continue

            val amountPaise = extractPrimaryCurrencyPaise(line) ?: continue
            val isCredit = lower.contains("credited") || lower.contains("received") ||
                lower.contains("deposited") || lower.contains("refund") || lower.contains("cashback")
            val entryType = if (isCredit) EntryType.CREDIT_VARAVU else EntryType.DEBIT_SELAVU

            val parsedDateTime = extractDateTimeFromText(line)
                ?: ParsedDateTime(System.currentTimeMillis(), hasExplicitTime = false)
            val dateMillis = parsedDateTime.millis

            val merchantHint = extractSmsPayee(line)
            out.add(
                buildParsedTransaction(
                    index = out.size,
                    rawNarration = line,
                    explicitTitle = merchantHint,
                    explicitRef = extractRefId(line),
                    amountPaise = amountPaise,
                    entryType = entryType,
                    dateMillis = dateMillis,
                    source = sourceType,
                    hasExplicitTime = parsedDateTime.hasExplicitTime
                )
            )
        }
        return out
    }

    // ==================== 4. CATEGORIZATION & DETAILS BUILDER ====================

    private fun buildParsedTransaction(
        index: Int,
        rawNarration: String,
        explicitTitle: String?,
        explicitRef: String?,
        amountPaise: Long,
        entryType: EntryType,
        dateMillis: Long,
        source: StatementSource,
        explicitChannel: String? = null,
        explicitSelected: Boolean = true,
        explicitCategory: Pair<LedgerCategory, String>? = null,
        hasExplicitTime: Boolean = false
    ): ParsedStatementTransaction {
        val upiId = UPI_REGEX.find(rawNarration)?.groupValues?.get(1)
        val refId = explicitRef ?: extractRefId(rawNarration)
        val channel = explicitChannel ?: detectPaymentChannel(rawNarration, source)
        val cleanTitle = (explicitTitle?.takeIf { it.isNotBlank() } ?: cleanNarrationToMerchant(rawNarration))
            .trim()
            .ifBlank { if (entryType == EntryType.CREDIT_VARAVU) "Credit / Deposit" else "Bank / UPI Expense" }
            .take(100)

        val (category, reason) = explicitCategory ?: inferDetailedCategory(
            title = cleanTitle,
            narration = rawNarration,
            upiId = upiId,
            entryType = entryType
        )

        val dateLabel = formatStatementDateLabel(dateMillis, hasExplicitTime)
        val detailParts = buildList {
            if (channel != null) add(channel)
            if (!upiId.isNullOrBlank()) add("UPI: $upiId")
            if (!refId.isNullOrBlank()) add("Ref: $refId")
            val trimmedRaw = rawNarration.replace(Regex("""\s+"""), " ").trim()
            if (trimmedRaw.isNotBlank() && !trimmedRaw.equals(cleanTitle, ignoreCase = true)) {
                add(trimmedRaw.take(160))
            }
        }

        return ParsedStatementTransaction(
            id = "stmt_${index}_${dateMillis}_${amountPaise}",
            title = cleanTitle,
            rawDetails = detailParts.joinToString(" • ").ifBlank { cleanTitle },
            amountPaise = amountPaise,
            entryType = entryType,
            category = category,
            categoryReason = reason,
            dateMillis = dateMillis,
            dateLabel = dateLabel,
            payeeUpiId = upiId,
            referenceId = refId,
            paymentChannel = channel,
            source = source,
            selected = explicitSelected,
            hasExplicitTime = hasExplicitTime
        )
    }

    fun inferDetailedCategory(
        title: String,
        narration: String,
        upiId: String? = null,
        entryType: EntryType = EntryType.DEBIT_SELAVU
    ): Pair<LedgerCategory, String> {
        val combined = "$title $narration ${upiId.orEmpty()}".lowercase(Locale.US)

        if (entryType == EntryType.CREDIT_VARAVU) {
            return when {
                listOf("salary", "payroll", "stipend", "wages", "bonus", "neft", "imps").any { combined.contains(it) } &&
                    !combined.contains("refund") -> LedgerCategory.SALARY_INCOME to "Salary / Bank Credit"
                listOf("dividend", "interest", "int.pd", "cashback", "reward").any { combined.contains(it) } ->
                    LedgerCategory.SALARY_INCOME to "Interest / Cashback Credit"
                listOf("refund", "reversal", "rev/").any { combined.contains(it) } ->
                    LedgerCategory.SALARY_INCOME to "Merchant Refund"
                else -> LedgerCategory.SALARY_INCOME to "Money Received"
            }
        }

        val diningKeywords = listOf(
            "zomato", "swiggy", "eatsure", "dominos", "pizza", "burger", "kfc", "mcdonald",
            "starbucks", "cafe", "coffee", "tea stall", "tea shop", "tea", "bakery", "biryani",
            "restaurant", "hotel", "mess", "canteen", "kitchen", "bhavan", "saravana", "sweets",
            "dining", "dine in", "tiffin", "tiffen", "cool bar", "juice", "hotpuffs", "hot puff",
            "puffs", "treat spot", "snacks", "bilal"
        )
        val groceryKeywords = listOf(
            "dmart", "bigbasket", "blinkit", "zepto", "instamart", "jiomart", "milk", "aavin",
            "heritage", "vegetable", "fruit", "kirana", "grocery", "groceries", "supermarket",
            "super store", "provisions", "more retail", "reliance smart", "reliance retail",
            "spencer", "broilers", "chicken", "mutton", "egg store", "eggs", "flower shop",
            "stores", "traders"
        )
        val fuelKeywords = listOf(
            "petrol", "diesel", "fuel", "hpcl", "bpcl", "iocl", "indianoil", "indian oil",
            "bharat petroleum", "shell", "nayara", "cng", "fastag", "toll", "uber", "ola",
            "rapido", "irctc", "metro", "redbus", "indigo", "makemytrip", "service station",
            "puncture"
        )
        val telecomKeywords = listOf(
            "airtel", "jio", "vodafone", "vi ", "bsnl", "act fibernet", "actcorp", "hathway",
            "broadband", "fiber", "wifi", "recharge", "dth", "tata play", "sun direct",
            "netflix", "spotify", "youtube", "hotstar", "prime video"
        )
        val utilityKeywords = listOf(
            "tangedco", "tnpdcl", "bescom", "mseb", "mahadiscom", "bwssb", "adani electricity",
            "tata power", "electricity", "eb bill", "power bill", "indane", "bharatgas", "hp gas",
            "cylinder", "water bill", "maintenance", "rent", "house rent", "pg rent", "apollo",
            "pharmeasy", "1mg", "netmeds", "hospital", "pharmacy", "medical", "clinic",
            "news mart", "newspaper"
        )
        val emiKeywords = listOf(
            "emi", "loan", "bajaj", "bajajfinserv", "cred", "credit card", "card bill", "nach",
            "ach/", "ecs/", "sip", "mutual fund", "lic", "insurance", "prudential", "installment",
            "jar gold", "hdfc card", "sbi card", "icici card", "axis card"
        )
        val shoppingKeywords = listOf(
            "amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "tatacliq", "croma",
            "decathlon", "bookmyshow", "pvr", "inox", "cinema", "movie", "textiles", "appliances",
            "apple", "google play", "steam", "shopping", "ecom"
        )

        val ruleMatch: Pair<LedgerCategory, String>? = when {
            diningKeywords.firstOrNull { combined.contains(it) } != null -> {
                val kw = diningKeywords.first { combined.contains(it) }
                LedgerCategory.DINING to "Food & Dining ($kw)"
            }
            groceryKeywords.firstOrNull { combined.contains(it) } != null -> {
                val kw = groceryKeywords.first { combined.contains(it) }
                LedgerCategory.GROCERIES to "Groceries ($kw)"
            }
            fuelKeywords.firstOrNull { combined.contains(it) } != null -> {
                val kw = fuelKeywords.first { combined.contains(it) }
                LedgerCategory.FUEL to "Fuel & Commute ($kw)"
            }
            telecomKeywords.firstOrNull { combined.contains(it) } != null -> {
                val kw = telecomKeywords.first { combined.contains(it) }
                LedgerCategory.BROADBAND_MOBILE to "Telecom / Subscriptions ($kw)"
            }
            utilityKeywords.firstOrNull { combined.contains(it) } != null -> {
                val kw = utilityKeywords.first { combined.contains(it) }
                LedgerCategory.UTILITIES to "Utilities & Bills ($kw)"
            }
            emiKeywords.firstOrNull { combined.contains(it) } != null -> {
                val kw = emiKeywords.first { combined.contains(it) }
                LedgerCategory.EMIS to "EMIs / Insurance / Auto-Debit ($kw)"
            }
            shoppingKeywords.firstOrNull { combined.contains(it) } != null -> {
                val kw = shoppingKeywords.first { combined.contains(it) }
                LedgerCategory.ONLINE_SHOPPING to "Shopping & Entertainment ($kw)"
            }
            else -> null
        }

        if (ruleMatch != null) return ruleMatch

        val fallbackCat = ScanExpenseParser.inferCategory(combined, null)
        return if (fallbackCat != LedgerCategory.OTHER) {
            fallbackCat to "Matched ${fallbackCat.displayName}"
        } else {
            LedgerCategory.OTHER to if (upiId != null) "General UPI Transfer" else "General Bank Expense"
        }
    }

    // ==================== HELPER UTILITIES ====================

    private fun extractGpayCounterparty(line: String): String? {
        val m1 = Regex("""(?i)(?:paid|sent|transferred)\s+(?:(?:₹|rs\.?|inr)\s*[0-9,]+(?:\.\d{1,2})?\s+)?(?:to\s+)?(.+)""").find(line)
        val m2 = Regex("""(?i)(?:received|refund)\s+(?:(?:₹|rs\.?|inr)\s*[0-9,]+(?:\.\d{1,2})?\s+)?(?:from\s+)?(.+)""").find(line)
        val raw = (m1 ?: m2)?.groupValues?.get(1)?.trim() ?: return null
        val cleaned = raw
            .replace(Regex("""(?i)\busing\s+.*$"""), "")
            .replace(Regex("""(?i)\bvia\s+.*$"""), "")
            .replace(Regex("""(?i)\bon\s+\d.*$"""), "")
            .replace(Regex("""(?:₹|rs\.?|inr)\s*[0-9,]+(?:\.\d{1,2})?""", RegexOption.IGNORE_CASE), "")
            .trim(' ', '-', ':', '|', '.', ',')
        return cleaned.takeIf { it.length >= 2 && it.any(Char::isLetter) }?.take(60)
    }

    private fun extractSmsPayee(line: String): String? {
        val m = Regex("""(?i)(?:\bto\s+VPA\s+|\bto\s+|\bat\s+|\bfrom\s+|\bby\s+)([A-Za-z0-9@._&\s-]{2,45}?)(?=\s+(?:on\s+\d|ref|upi|avl|bal|\(|$))""").find(line)
        val raw = m?.groupValues?.get(1)?.trim() ?: return null
        return if (raw.contains("@")) {
            prettifyUpiHandle(raw)
        } else {
            raw.takeIf { it.any(Char::isLetter) }?.take(60)
        }
    }

    fun cleanNarrationToMerchant(narration: String): String {
        val trimmed = narration.trim()
        if (trimmed.isBlank()) return "Bank Expense"

        // Typical Indian UPI narration: UPI/DR/432198765432/SWIGGY/YESB/swiggy@ybl/Food
        // or UPI-ZOMATO-zomato@okicici-432198765432-UPI
        if (trimmed.startsWith("UPI", ignoreCase = true) || trimmed.contains("/UPI", ignoreCase = true)) {
            val parts = trimmed.split('/', '-', '|')
                .map { it.trim() }
                .filter { it.isNotBlank() }
            val meaningful = parts.firstOrNull { token ->
                val up = token.uppercase(Locale.US)
                up != "UPI" && up != "P2M" && up != "P2A" && up != "DR" && up != "CR" &&
                    up != "TRANSFER" && up != "PAYMENT" && up != "IN" && up != "OUT" &&
                    !up.matches(Regex("""\d{6,}""")) &&
                    !up.matches(Regex("""^[A-Z]{4}0[A-Z0-9]{6}$""")) &&
                    !up.matches(Regex("""^[A-Z]{4}$""")) &&
                    !token.contains("@") &&
                    token.any(Char::isLetter)
            }
            if (meaningful != null) return formatMerchantCasing(meaningful).take(60)
            val upiMatch = UPI_REGEX.find(trimmed)?.groupValues?.get(1)
            if (upiMatch != null) return prettifyUpiHandle(upiMatch)
        }

        // IMPS / NEFT / RTGS / ACH / POS formats
        val cleaned = trimmed
            .replace(Regex("""(?i)\b(?:IMPS|NEFT|RTGS|POS|ATM|ACH|NACH|ECS|MMT|MOB|FT)[/\s-]*\d*[/\s-]*"""), " ")
            .replace(UPI_REGEX, " ")
            .replace(Regex("""\b\d{8,}\b"""), " ")
            .replace(Regex("""[/|]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '-', ':', '.', ',')

        return if (cleaned.any(Char::isLetter)) formatMerchantCasing(cleaned).take(60) else trimmed.take(60)
    }

    private fun prettifyUpiHandle(upi: String): String {
        val local = upi.substringBefore('@')
            .replace(Regex("""[._-]+"""), " ")
            .replace(Regex("""\d{4,}$"""), "")
            .trim()
        return if (local.any(Char::isLetter)) formatMerchantCasing(local).take(60) else upi.take(60)
    }

    private fun formatMerchantCasing(input: String): String {
        val words = input.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        return words.joinToString(" ") { word ->
            if (word.length <= 3 && word.all(Char::isUpperCase)) word
            else word.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) }
        }
    }

    private fun detectPaymentChannel(narration: String, source: StatementSource): String? {
        val upper = narration.uppercase(Locale.US)
        val lower = narration.lowercase(Locale.US)
        return when {
            source == StatementSource.GPAY_HISTORY -> "GPay"
            upper.contains("GPAY") || upper.contains("GOOGLE PAY") ||
                lower.contains("@okicici") || lower.contains("@okhdfcbank") ||
                lower.contains("@oksbi") || lower.contains("@okaxis") -> "GPay / UPI"
            upper.contains("PHONEPE") || lower.contains("@ybl") ||
                lower.contains("@ibl") || lower.contains("@axl") -> "PhonePe / UPI"
            upper.contains("PAYTM") || lower.contains("@paytm") ||
                lower.contains("@ptsbi") || lower.contains("@pthdfc") ||
                lower.contains("@ptaxis") -> "Paytm / UPI"
            upper.contains("AMAZON PAY") || lower.contains("@apl") -> "Amazon Pay / UPI"
            upper.contains("CRED") || lower.contains("@axisb") -> "CRED / UPI"
            upper.contains("BHIM") || lower.endsWith("@upi") || lower.contains("@upi ") -> "BHIM / UPI"
            upper.contains("WHATSAPP") || lower.contains("@waicici") || lower.contains("@waaxis") -> "WhatsApp / UPI"
            upper.contains("UPI") || UPI_REGEX.containsMatchIn(narration) -> "UPI"
            upper.contains("IMPS") -> "IMPS"
            upper.contains("NEFT") -> "NEFT"
            upper.contains("RTGS") -> "RTGS"
            upper.contains("ATM") -> "ATM"
            upper.contains("POS") || upper.contains("CARD") || upper.contains("VISA") || upper.contains("MASTERCARD") -> "Card"
            upper.contains("ACH") || upper.contains("NACH") || upper.contains("ECS") -> "Auto-Debit"
            else -> "Bank"
        }
    }

    private fun extractRefId(text: String): String? =
        REF_REGEX.find(text)?.groupValues?.get(1)?.take(24)

    private fun inferCreditFromNarration(narration: String): Boolean {
        val lower = narration.lowercase(Locale.US)
        return lower.contains("cr/") || lower.contains("/cr/") || lower.contains("credited") ||
            lower.contains("salary") || lower.contains("received from") ||
            lower.contains("refund") || lower.contains("cashback") ||
            lower.contains("int.pd") || lower.contains("interest credit") || lower.contains("dividend")
    }

    private data class ParsedNumToken(
        val paise: Long,
        val explicitType: EntryType?,
        val startIndex: Int = 0
    )

    private fun parseSignedAmount(raw: String): ParsedNumToken? {
        val s = raw.trim()
        if (s.isBlank() || s == "-" || s == "--") return null
        val lower = s.lowercase(Locale.US)
        val explicitType = when {
            lower.endsWith("cr") || lower.contains("(cr)") || s.startsWith("+") -> EntryType.CREDIT_VARAVU
            lower.endsWith("dr") || lower.contains("(dr)") || s.startsWith("-") || (s.startsWith("(") && s.endsWith(")")) -> EntryType.DEBIT_SELAVU
            else -> null
        }
        val numOnly = s
            .replace("₹", "")
            .replace("Rs.", "", ignoreCase = true)
            .replace("Rs", "", ignoreCase = true)
            .replace("INR", "", ignoreCase = true)
            .replace(Regex("""(?i)\b(?:dr|cr)\b"""), "")
            .replace("(", "")
            .replace(")", "")
            .replace("+", "")
            .replace("-", "")
            .replace(",", "")
            .trim()
        if (numOnly.isBlank()) return null
        val bd = runCatching { BigDecimal(numOnly) }.getOrNull() ?: return null
        if (bd < BigDecimal.ZERO) return null
        val paise = bd.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).toLong()
        return ParsedNumToken(paise = paise, explicitType = explicitType)
    }

    private fun extractPrimaryCurrencyPaise(text: String): Long? {
        val matches = CURRENCY_AMOUNT_REGEX.findAll(text)
            .mapNotNull { m -> parseSignedAmount(m.groupValues[1])?.paise }
            .filter { it in 100L..1_000_000_000L }
            .toList()
        return matches.firstOrNull()
    }

    private fun extractTrailingNumberTokens(line: String): List<ParsedNumToken> {
        val regex = Regex("""([+-]?\(?\d{1,3}(?:,\d{2,3})+(?:\.\d{1,2})?\)?|[+-]?\(?\d+\.\d{1,2}\)?)(?:\s*(Dr|Cr))?""", RegexOption.IGNORE_CASE)
        return regex.findAll(line).mapNotNull { match ->
            val parsed = parseSignedAmount(match.value) ?: return@mapNotNull null
            if (parsed.paise <= 0L) return@mapNotNull null
            parsed.copy(startIndex = match.range.first)
        }.toList()
    }

    private fun detectTextSource(text: String): StatementSource {
        val lower = text.lowercase(Locale.US)
        return when {
            lower.contains("google pay") || lower.contains("gpay") || lower.contains("paid to ") -> StatementSource.GPAY_HISTORY
            else -> StatementSource.BANK_SMS_TEXT
        }
    }

    fun splitDelimitedLine(line: String): List<String> {
        val delimiter = when {
            line.contains('\t') -> '\t'
            line.count { it == ';' } > line.count { it == ',' } -> ';'
            else -> ','
        }
        val cells = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    cells.add(cur.toString().trim())
                    cur.setLength(0)
                }
                else -> cur.append(ch)
            }
            i++
        }
        cells.add(cur.toString().trim())
        return cells
    }

    private fun stripHtmlToLines(html: String): String {
        return html
            .replace(Regex("""(?is)<script[^>]*>.*?</script>"""), "\n")
            .replace(Regex("""(?is)<style[^>]*>.*?</style>"""), "\n")
            .replace(Regex("""(?i)<(?:br|p|div|li|tr|td|th|h[1-6])[^>]*>"""), "\n")
            .replace(Regex("""<[^>]+>"""), " ")
            .replace("&#8377;", "₹")
            .replace("&amp;", "&")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n{2,}"""), "\n")
            .trim()
    }

    private fun normalizeDateTimeString(raw: String): String {
        return raw
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
            .replace('\u2009', ' ')
            .replace(",", " ")
            .replace(Regex("""(?i)\bat\s+"""), " ")
            .replace(Regex("""(?i)\b([ap])\.m\.?\b""")) { "${it.groupValues[1].uppercase(Locale.US)}M" }
            .replace(Regex("""(\d{1,2})\.(\d{2})(?=:\d{2}|\s*[AP]M\b)""", RegexOption.IGNORE_CASE)) {
                "${it.groupValues[1]}:${it.groupValues[2]}"
            }
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    internal fun combineExcelOrTextDateTime(rawDate: String, rawTime: String?): ParsedDateTime? {
        val dateTrim = rawDate.trim()
        val timeTrim = rawTime?.trim().orEmpty()
        if (timeTrim.isEmpty()) return parseDateTimeWithMeta(dateTrim)

        // Excel time-only serial fraction (e.g. 0.75 == 18:00:00)
        timeTrim.toDoubleOrNull()?.let { frac ->
            if (frac >= 0.0 && frac < 1.0) {
                val baseDate = parseDateTimeWithMeta(dateTrim) ?: return null
                val totalSeconds = (frac * 86_400.0 + 0.5).toInt().coerceIn(0, 86_399)
                val cal = Calendar.getInstance(Locale.US).apply {
                    timeInMillis = baseDate.millis
                    set(Calendar.HOUR_OF_DAY, totalSeconds / 3600)
                    set(Calendar.MINUTE, (totalSeconds % 3600) / 60)
                    set(Calendar.SECOND, totalSeconds % 60)
                    set(Calendar.MILLISECOND, 0)
                }
                return ParsedDateTime(cal.timeInMillis, hasExplicitTime = true)
            }
        }

        // ISO date-time inside time column itself
        parseDateTimeWithMeta(timeTrim)?.let { if (it.hasExplicitTime) return it }

        return parseDateTimeWithMeta("$dateTrim $timeTrim") ?: parseDateTimeWithMeta(dateTrim)
    }

    fun extractDateTimeFromText(text: String, fallbackDateStr: String? = null): ParsedDateTime? {
        val cleaned = text
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
            .replace('\u2009', ' ')
        val dateStr = fallbackDateStr?.trim()?.takeIf { it.isNotEmpty() }
            ?: INLINE_DATE_REGEX.find(cleaned)?.groupValues?.get(1)
            ?: return null

        val timeMatch = GPAY_TIME_REGEX.find(cleaned)
        if (timeMatch != null) {
            val timeStr = timeMatch.groupValues[1]
            parseDateTimeWithMeta("$dateStr $timeStr")?.let {
                if (it.hasExplicitTime) return it
            }
        }
        return parseDateTimeWithMeta(dateStr)
    }

    fun parseFlexibleDateMillis(raw: String): Long? = parseDateTimeWithMeta(raw)?.millis

    internal fun parseDateTimeWithMeta(raw: String): ParsedDateTime? {
        val s = raw
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
            .replace('\u2009', ' ')
            .trim()
            .replace(Regex("""\s+"""), " ")
        if (s.isBlank()) return null

        // Excel 1900 date serial (e.g. 45658 or 45658.75 -> 18:00)
        s.toDoubleOrNull()?.let { serial ->
            if (serial in 30_000.0..75_000.0) {
                val wholeDays = serial.toInt()
                val frac = serial - wholeDays
                val hasTime = frac > 0.0001
                val cal = Calendar.getInstance(Locale.US).apply {
                    if (hasTime) {
                        val totalSeconds = (frac * 86_400.0 + 0.5).toInt().coerceIn(0, 86_399)
                        set(1899, Calendar.DECEMBER, 30, 0, 0, 0)
                        set(Calendar.MILLISECOND, 0)
                        add(Calendar.DAY_OF_YEAR, wholeDays)
                        add(Calendar.SECOND, totalSeconds)
                    } else {
                        set(1899, Calendar.DECEMBER, 30, 12, 0, 0)
                        set(Calendar.MILLISECOND, 0)
                        add(Calendar.DAY_OF_YEAR, wholeDays)
                    }
                }
                return ParsedDateTime(cal.timeInMillis, hasExplicitTime = hasTime)
            }
        }

        // ISO-8601 (e.g. 2026-12-15T14:32:10Z, 2026-12-15T14:32:10.123+05:30, 2026-12-15T14:32)
        val isoRegex = Regex("""^(\d{4}-\d{2}-\d{2})T(\d{2}:\d{2}(?::\d{2})?)(?:\.\d+)?(Z|[+-]\d{2}:?\d{2})?$""", RegexOption.IGNORE_CASE)
        isoRegex.matchEntire(s)?.let { m ->
            val datePart = m.groupValues[1]
            val timePart = m.groupValues[2].let { if (it.count { ch -> ch == ':' } == 1) "$it:00" else it }
            val tzPart = m.groupValues[3]
            val tz = when {
                tzPart.equals("Z", ignoreCase = true) -> TimeZone.getTimeZone("UTC")
                tzPart.startsWith("+") || tzPart.startsWith("-") -> {
                    val normOffset = if (tzPart.contains(":")) tzPart else "${tzPart.substring(0, 3)}:${tzPart.substring(3)}"
                    TimeZone.getTimeZone("GMT$normOffset")
                }
                else -> TimeZone.getDefault()
            }
            runCatching {
                val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                    isLenient = false
                    timeZone = tz
                }
                fmt.parse("${datePart}T$timePart")?.time
            }.getOrNull()?.let { return ParsedDateTime(it, hasExplicitTime = true) }
        }

        val normalized = normalizeDateTimeString(s)

        // IMPORTANT: Try Date+Time formats FIRST so SimpleDateFormat never stops on a date-only prefix
        val dateTimeFormats = listOf(
            "dd/MM/yyyy hh:mm:ss a",
            "dd-MM-yyyy hh:mm:ss a",
            "dd/MM/yyyy HH:mm:ss",
            "dd-MM-yyyy HH:mm:ss",
            "dd/MM/yyyy hh:mm a",
            "dd-MM-yyyy hh:mm a",
            "dd/MM/yyyy HH:mm",
            "dd-MM-yyyy HH:mm",
            "dd/MM/yy hh:mm:ss a",
            "dd-MM-yy hh:mm:ss a",
            "dd/MM/yy HH:mm:ss",
            "dd-MM-yy HH:mm:ss",
            "dd/MM/yy hh:mm a",
            "dd-MM-yy hh:mm a",
            "dd/MM/yy HH:mm",
            "dd-MM-yy HH:mm",
            "yyyy-MM-dd hh:mm:ss a",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd hh:mm a",
            "yyyy-MM-dd HH:mm",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy/MM/dd HH:mm",
            "dd MMM yyyy hh:mm:ss a",
            "dd-MMM-yyyy hh:mm:ss a",
            "dd MMM yyyy HH:mm:ss",
            "dd-MMM-yyyy HH:mm:ss",
            "dd MMM yyyy hh:mm a",
            "dd-MMM-yyyy hh:mm a",
            "dd MMM yyyy HH:mm",
            "dd-MMM-yyyy HH:mm",
            "dd MMM yy hh:mm a",
            "dd-MMM-yy hh:mm a",
            "dd MMM yy HH:mm",
            "dd-MMM-yy HH:mm",
            "MMM dd yyyy hh:mm:ss a",
            "MMM dd yyyy HH:mm:ss",
            "MMM dd yyyy hh:mm a",
            "MMM dd yyyy HH:mm",
            "MMMM dd yyyy hh:mm a",
            "MMMM dd yyyy HH:mm"
        )
        for (pattern in dateTimeFormats) {
            val parsed = runCatching {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                fmt.parse(normalized)?.time
            }.getOrNull()
            if (parsed != null) return ParsedDateTime(parsed, hasExplicitTime = true)
        }

        // Date-only fallback: pin to 12:00 PM local noon so dates never look like 12:00 AM midnight
        val dateOnlyFormats = listOf(
            "dd/MM/yyyy",
            "dd-MM-yyyy",
            "dd/MM/yy",
            "dd-MM-yy",
            "dd MMM yyyy",
            "dd-MMM-yyyy",
            "dd MMM yy",
            "dd-MMM-yy",
            "yyyy-MM-dd",
            "yyyy/MM/dd",
            "MMM dd yyyy",
            "MMMM dd yyyy"
        )
        for (pattern in dateOnlyFormats) {
            val parsed = runCatching {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                fmt.parse(normalized)
            }.getOrNull()
            if (parsed != null) {
                val noonCal = Calendar.getInstance(Locale.US).apply {
                    time = parsed
                    set(Calendar.HOUR_OF_DAY, 12)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                return ParsedDateTime(noonCal.timeInMillis, hasExplicitTime = false)
            }
        }
        return null
    }
}

// ==================== ZERO-DEPENDENCY MINI JSON PARSER ====================

private sealed interface JsonVal {
    data class Obj(val map: Map<String, JsonVal>) : JsonVal
    data class Arr(val items: List<JsonVal>) : JsonVal
    data class Str(val value: String) : JsonVal
    data class Num(val raw: String) : JsonVal
    data class Bool(val value: Boolean) : JsonVal
    data object Null : JsonVal
}

private fun JsonVal.Obj.str(key: String): String? = (map[key] as? JsonVal.Str)?.value

private class MiniJsonParser(private val src: String) {
    private var pos = 0

    companion object {
        fun parse(input: String): JsonVal = MiniJsonParser(input).parseValue()
    }

    private fun skipWs() {
        while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    private fun parseValue(): JsonVal {
        skipWs()
        if (pos >= src.length) return JsonVal.Null
        return when (val c = src[pos]) {
            '{' -> parseObj()
            '[' -> parseArr()
            '"' -> JsonVal.Str(parseString())
            't', 'f' -> parseBool()
            'n' -> parseNull()
            '-', in '0'..'9' -> parseNum()
            else -> error("Unexpected JSON char '$c' at $pos")
        }
    }

    private fun parseObj(): JsonVal.Obj {
        pos++ // '{'
        val map = LinkedHashMap<String, JsonVal>()
        skipWs()
        if (pos < src.length && src[pos] == '}') {
            pos++
            return JsonVal.Obj(map)
        }
        while (pos < src.length) {
            skipWs()
            if (src[pos] != '"') break
            val key = parseString()
            skipWs()
            if (pos < src.length && src[pos] == ':') pos++
            val value = parseValue()
            map[key] = value
            skipWs()
            if (pos < src.length && src[pos] == ',') {
                pos++
            } else {
                if (pos < src.length && src[pos] == '}') pos++
                break
            }
        }
        return JsonVal.Obj(map)
    }

    private fun parseArr(): JsonVal.Arr {
        pos++ // '['
        val list = mutableListOf<JsonVal>()
        skipWs()
        if (pos < src.length && src[pos] == ']') {
            pos++
            return JsonVal.Arr(list)
        }
        while (pos < src.length) {
            list.add(parseValue())
            skipWs()
            if (pos < src.length && src[pos] == ',') {
                pos++
            } else {
                if (pos < src.length && src[pos] == ']') pos++
                break
            }
        }
        return JsonVal.Arr(list)
    }

    private fun parseString(): String {
        pos++ // '"'
        val sb = StringBuilder()
        while (pos < src.length) {
            val c = src[pos++]
            when (c) {
                '"' -> return sb.toString()
                '\\' -> if (pos < src.length) {
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> if (pos + 4 <= src.length) {
                            val code = src.substring(pos, pos + 4).toIntOrNull(16)
                            if (code != null) sb.append(code.toChar())
                            pos += 4
                        }
                        else -> sb.append(esc)
                    }
                }
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun parseBool(): JsonVal.Bool {
        return if (src.startsWith("true", pos)) {
            pos += 4
            JsonVal.Bool(true)
        } else {
            pos += 5
            JsonVal.Bool(false)
        }
    }

    private fun parseNull(): JsonVal.Null {
        pos += 4
        return JsonVal.Null
    }

    private fun parseNum(): JsonVal.Num {
        val start = pos
        while (pos < src.length && (src[pos].isDigit() || src[pos] in ".-+eE")) pos++
        return JsonVal.Num(src.substring(start, pos))
    }
}
