package com.example.domain

import android.content.Context
import android.net.Uri
import com.example.data.BillFrequency
import com.example.data.LedgerCategory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import java.io.InputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

data class ParsedRecurringBillRow(
    val title: String,
    val budgetPaise: Long,
    val frequency: BillFrequency,
    val dueDay: Int,
    val category: LedgerCategory,
    val payeeUpiId: String? = null,
    val weeklyDays: List<Int> = emptyList()
)

/**
 * Zero-dependency pure-Kotlin parser for importing recurring expenses from:
 *  - Excel spreadsheets (.xlsx via ZipInputStream + XmlPullParser, multi-sheet, sharedStrings + inlineStr)
 *  - Google Sheets virtual documents exported via ContentResolver openTypedAssetFileDescriptor
 *  - CSV spreadsheets (.csv)
 *  - Notepad / plain text lists (.txt or direct pasted text)
 *
 * Uses exact BigDecimal -> Long paise conversion (never Float/Double) to avoid floating-point errors.
 */
object RecurringBillImporter {

    private const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    fun sampleNotepadTemplate(): String = """
        Daily Newspaper, 300, Daily, 1, Other
        Milk Delivery, 420, Weekly, Sun, Groceries
        Fresh Fruits, 500, Weekly, Sat, Groceries
        Vegetables & Greens, 600, Weekly, Mon Wed Sat, Groceries
        ACT Fibernet, 1179, Monthly, 15, Broadband, actfibernet@icici
        Electricity EB Bill, 1850, Monthly, 5, Utilities
        House Rent, 18000, Monthly, 1, Other
    """.trimIndent()

    fun parseFromUri(context: Context, uri: Uri): Result<List<ParsedRecurringBillRow>> {
        return runCatching {
            val rawBytes = readBytesFromUri(context, uri)
            parseBytes(rawBytes)
        }
    }

    /**
     * Multi-strategy URI byte reader supporting:
     *  1. Standard local/SAF documents (openInputStream)
     *  2. Google Drive / Google Sheets virtual documents (openTypedAssetFileDescriptor -> .xlsx / .csv / .txt)
     *  3. File descriptor fallback (openFileDescriptor)
     */
    private fun readBytesFromUri(context: Context, uri: Uri): ByteArray {
        val resolver = context.contentResolver

        // Strategy 1: Standard openInputStream
        val direct = runCatching {
            resolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (direct != null && direct.isNotEmpty()) return direct

        // Strategy 2: Virtual document export (e.g. Google Sheets in Google Drive)
        val advertisedTypes = runCatching { resolver.getStreamTypes(uri, "*/*") }.getOrNull().orEmpty().toList()
        val candidateMimes = buildList {
            add(XLSX_MIME)
            add("text/csv")
            add("text/comma-separated-values")
            add("text/plain")
            addAll(advertisedTypes)
        }.distinct()

        for (mime in candidateMimes) {
            val virtualBytes = runCatching {
                resolver.openTypedAssetFileDescriptor(uri, mime, null)?.use { afd ->
                    afd.createInputStream().use { it.readBytes() }
                }
            }.getOrNull()
            if (virtualBytes != null && virtualBytes.isNotEmpty()) return virtualBytes
        }

        // Strategy 3: ParcelFileDescriptor fallback
        val pfdBytes = runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { it.readBytes() }
            }
        }.getOrNull()
        if (pfdBytes != null && pfdBytes.isNotEmpty()) return pfdBytes

        error("Could not read selected file. Please save the template to Downloads or export as Excel (.xlsx) / CSV (.csv) and try again.")
    }

    fun parseBytes(rawBytes: ByteArray): List<ParsedRecurringBillRow> {
        if (rawBytes.isEmpty()) error("Selected file is empty.")

        // Detect legacy binary .xls (OLE2 Compound Document: D0 CF 11 E0)
        val isLegacyXls = rawBytes.size >= 4 &&
            rawBytes[0] == 0xD0.toByte() &&
            rawBytes[1] == 0xCF.toByte() &&
            rawBytes[2] == 0x11.toByte() &&
            rawBytes[3] == 0xE0.toByte()
        if (isLegacyXls) {
            error("Legacy .xls format is not supported. Please save the file as Excel (.xlsx) or CSV (.csv) and upload again.")
        }

        // Detect .xlsx (ZIP magic bytes: 'P', 'K')
        val isZipXlsx = rawBytes.size >= 4 &&
            rawBytes[0] == 0x50.toByte() &&
            rawBytes[1] == 0x4B.toByte()

        val parsed = if (isZipXlsx) {
            parseXlsxBytes(rawBytes)
        } else {
            val text = decodeUtfText(rawBytes)
            parsePlainTextOrCsv(text)
        }

        if (parsed.isEmpty()) {
            error("No valid recurring expenses found. Expected columns: Title, Budget Amount, Frequency (Daily/Weekly/Monthly), Due Day, Category.")
        }
        return parsed
    }

    fun parsePlainTextOrCsv(rawText: String): List<ParsedRecurringBillRow> {
        val lines = rawText
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }

        val rows = lines.map { splitLineIntoCells(it) }
        return convertTableRowsToBills(rows)
    }

    private fun parseXlsxBytes(bytes: ByteArray): List<ParsedRecurringBillRow> {
        var sharedStringsXml: ByteArray? = null
        val worksheetEntries = mutableListOf<Pair<String, ByteArray>>()

        ZipInputStream(BufferedInputStream(ByteArrayInputStream(bytes))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.replace('\\', '/').removePrefix("./").trimStart('/').lowercase(Locale.US)
                when {
                    name == "xl/sharedstrings.xml" -> sharedStringsXml = zis.readBytes()
                    name.startsWith("xl/worksheets/") && name.endsWith(".xml") -> {
                        worksheetEntries.add(name to zis.readBytes())
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (worksheetEntries.isEmpty()) {
            error("Could not locate worksheet data inside Excel (.xlsx) file. Make sure it is a valid .xlsx workbook.")
        }

        // Order sheets naturally: sheet1.xml, sheet2.xml, ...
        val orderedSheets = worksheetEntries.sortedWith(
            compareBy<Pair<String, ByteArray>> { (name, _) ->
                Regex("""sheet(\d+)\.xml$""").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE
            }.thenBy { it.first }
        )

        val sharedStrings = sharedStringsXml?.let { parseSharedStrings(ByteArrayInputStream(it)) } ?: emptyList()

        // Try each worksheet in order; return the first sheet that yields valid recurring rows
        for ((_, sheetBytes) in orderedSheets) {
            val tableRows = parseWorksheetRows(ByteArrayInputStream(sheetBytes), sharedStrings)
            val parsed = convertTableRowsToBills(tableRows)
            if (parsed.isNotEmpty()) {
                return parsed
            }
        }
        return emptyList()
    }

    private fun createSaxParser(): javax.xml.parsers.SAXParser {
        return runCatching {
            SAXParserFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            }.newSAXParser()
        }.getOrElse {
            SAXParserFactory.newInstance().newSAXParser()
        }
    }

    private fun getAttr(attributes: Attributes?, target: String): String {
        if (attributes == null) return ""
        for (i in 0 until attributes.length) {
            val rawName = attributes.getQName(i).takeIf { !it.isNullOrEmpty() } ?: attributes.getLocalName(i)
            if (localName(rawName) == target) {
                return attributes.getValue(i).orEmpty()
            }
        }
        return attributes.getValue(target).orEmpty()
    }

    private fun parseSharedStrings(stream: InputStream): List<String> {
        val list = mutableListOf<String>()
        val saxParser = createSaxParser()
        saxParser.parse(stream, object : DefaultHandler() {
            private var inSi = false
            private var inT = false
            private var inRPh = false
            private val current = StringBuilder()

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                when (localName(qName?.ifEmpty { localName } ?: localName)) {
                    "si" -> {
                        inSi = true
                        inRPh = false
                        current.setLength(0)
                    }
                    "rph" -> if (inSi) inRPh = true
                    "t" -> if (inSi && !inRPh) inT = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inSi && inT && !inRPh) {
                    current.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (localName(qName?.ifEmpty { localName } ?: localName)) {
                    "t" -> inT = false
                    "rph" -> inRPh = false
                    "si" -> {
                        list.add(current.toString().trim())
                        inSi = false
                        inRPh = false
                    }
                }
            }
        })
        return list
    }

    private fun parseWorksheetRows(stream: InputStream, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val saxParser = createSaxParser()
        saxParser.parse(stream, object : DefaultHandler() {
            private var currentRow = mutableListOf<String>()
            private var cellType = ""
            private var cellColIndex = -1
            private var inValue = false
            private var inInlineText = false
            private var inFormula = false
            private var inRPh = false
            private val cellText = StringBuilder()

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                when (localName(qName?.ifEmpty { localName } ?: localName)) {
                    "row" -> currentRow = mutableListOf()
                    "c" -> {
                        cellType = getAttr(attributes, "t")
                        val ref = getAttr(attributes, "r")
                        cellColIndex = columnRefToIndex(ref, currentRow.size)
                        cellText.setLength(0)
                        inValue = false
                        inInlineText = false
                        inFormula = false
                        inRPh = false
                    }
                    "f" -> inFormula = true
                    "rph" -> inRPh = true
                    "v" -> inValue = true
                    "t" -> if (!inRPh) inInlineText = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (!inFormula && !inRPh && (inValue || inInlineText)) {
                    cellText.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (localName(qName?.ifEmpty { localName } ?: localName)) {
                    "f" -> inFormula = false
                    "rph" -> inRPh = false
                    "v" -> inValue = false
                    "t" -> inInlineText = false
                    "c" -> {
                        val raw = cellText.toString().trim()
                        val resolved = when (cellType) {
                            "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                            "b" -> if (raw == "1") "TRUE" else "FALSE"
                            else -> raw
                        }
                        if (cellColIndex >= 0) {
                            while (currentRow.size <= cellColIndex) {
                                currentRow.add("")
                            }
                            currentRow[cellColIndex] = resolved.trim()
                        }
                        cellColIndex = -1
                        cellType = ""
                    }
                    "row" -> {
                        if (currentRow.any { it.isNotBlank() }) {
                            rows.add(currentRow.toList())
                        }
                    }
                }
            }
        })
        return rows
    }

    private fun columnRefToIndex(ref: String, fallback: Int): Int {
        val letters = ref.takeWhile { it.isLetter() }.uppercase(Locale.US)
        if (letters.isEmpty()) return fallback
        var col = 0
        for (ch in letters) {
            col = col * 26 + (ch - 'A' + 1)
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun localName(rawName: String?): String {
        val s = rawName ?: return ""
        val idx = s.lastIndexOf(':')
        return if (idx >= 0) s.substring(idx + 1).lowercase(Locale.US) else s.lowercase(Locale.US)
    }

    private fun convertTableRowsToBills(table: List<List<String>>): List<ParsedRecurringBillRow> {
        if (table.isEmpty()) return emptyList()

        // Scan up to the first 10 rows to locate the real multi-column header row
        // (so banner/title/instruction rows like "ContraPay — Recurring Expenses Import Template" are skipped cleanly).
        var titleCol = 0
        var amountCol = 1
        var freqCol = 2
        var dueCol = 3
        var catCol = 4
        var upiCol = 5
        var headerIndex = -1

        val scanLimit = minOf(table.size, 10)
        for (idx in 0 until scanLimit) {
            val row = table[idx]
            val nonBlankCount = row.count { it.isNotBlank() }
            if (nonBlankCount >= 2 && isHeaderRow(row)) {
                headerIndex = idx
                break
            }
        }

        val startIndex = if (headerIndex >= 0) {
            val headerRow = table[headerIndex]
            val lower = headerRow.map { it.lowercase(Locale.US).trim() }
            titleCol = lower.indexOfFirst {
                it.contains("title") || it.contains("bill") || it.contains("name") ||
                    it.contains("expense") || it.contains("item") || it.contains("particular") ||
                    it.contains("desc")
            }.takeIf { it >= 0 } ?: 0
            amountCol = lower.indexOfFirst {
                it.contains("budget") || it.contains("amount") || it.contains("inr") ||
                    it.contains("rs") || it.contains("cost") || it.contains("price") ||
                    it.contains("₹") || it.contains("value") || it.contains("fee") ||
                    it.contains("limit") || it.contains("rupee")
            }.takeIf { it >= 0 } ?: (if (titleCol == 0) 1 else titleCol + 1)
            freqCol = lower.indexOfFirst {
                it.contains("freq") || it.contains("cycle") || it.contains("period") ||
                    it.contains("repeat") || it.contains("schedule")
            }
            dueCol = lower.indexOfFirst {
                it.contains("due") || it.contains("day") || it.contains("date") || it.contains("weekday")
            }
            catCol = lower.indexOfFirst {
                it.contains("cat") || it.contains("type") || it.contains("group")
            }
            upiCol = lower.indexOfFirst {
                it.contains("upi") || it.contains("vpa") || it.contains("payee")
            }
            headerIndex + 1
        } else {
            0
        }

        val results = mutableListOf<ParsedRecurringBillRow>()
        for (i in startIndex until table.size) {
            val cells = table[i].map { it.trim() }
            if (cells.all { it.isBlank() }) continue
            // Skip repeated header rows or banner rows gracefully
            if (cells.count { it.isNotBlank() } >= 2 && isHeaderRow(cells)) continue

            val parsedRow = parseStructuredRow(
                cells = cells,
                hasHeader = headerIndex >= 0,
                titleCol = titleCol,
                amountCol = amountCol,
                freqCol = freqCol,
                dueCol = dueCol,
                catCol = catCol,
                upiCol = upiCol
            )
            if (parsedRow != null) {
                results.add(parsedRow)
            }
        }
        return results
    }

    private fun parseStructuredRow(
        cells: List<String>,
        hasHeader: Boolean,
        titleCol: Int,
        amountCol: Int,
        freqCol: Int,
        dueCol: Int,
        catCol: Int,
        upiCol: Int
    ): ParsedRecurringBillRow? {
        if (cells.isEmpty()) return null

        // Single-cell notepad fallback: e.g. "Milk 420 weekly sun" or "Fruits - ₹500"
        if (cells.size == 1) {
            return parseSingleLineNotepad(cells[0])
        }

        // If there is no header and Col 0 is blank or a serial number (e.g. "1", "2") while Col 1 is text, shift right by 1
        val shift = if (!hasHeader &&
            cells.size >= 3 &&
            (cells[0].isBlank() || cells[0].matches(Regex("""^\d{1,3}\.?$"""))) &&
            parseCellAmountPaise(cells[1]) == null &&
            cells[1].any { it.isLetter() }
        ) 1 else 0

        val effectiveTitleCol = titleCol + shift
        val effectiveAmountCol = amountCol + shift
        val effectiveFreqCol = if (freqCol >= 0) freqCol + shift else -1
        val effectiveDueCol = if (dueCol >= 0) dueCol + shift else -1
        val effectiveCatCol = if (catCol >= 0) catCol + shift else -1
        val effectiveUpiCol = if (upiCol >= 0) upiCol + shift else -1

        val rawTitle = cells.getOrNull(effectiveTitleCol).orEmpty().trim()
        val rawAmount = cells.getOrNull(effectiveAmountCol).orEmpty().trim()
        val parsedAmount = parseCellAmountPaise(rawAmount)
            ?: cells.mapIndexedNotNull { idx, cell ->
                if (idx == effectiveTitleCol || idx == effectiveDueCol) null else parseCellAmountPaise(cell)
            }.firstOrNull()
            ?: return null

        if (rawTitle.isBlank() || parsedAmount <= 0L) return null
        if (rawTitle.equals("total", ignoreCase = true) ||
            rawTitle.startsWith("grand total", ignoreCase = true) ||
            rawTitle.startsWith("subtotal", ignoreCase = true)
        ) {
            return null
        }

        val combinedMeta = cells.joinToString(" ")
        val freqCell = if (effectiveFreqCol >= 0) cells.getOrNull(effectiveFreqCol).orEmpty() else ""
        val frequency = parseFrequency(freqCell) ?: parseFrequency(combinedMeta) ?: inferFrequencyFromTitle(rawTitle)

        val dueCell = if (effectiveDueCol >= 0) cells.getOrNull(effectiveDueCol).orEmpty() else ""
        val weeklyDays = if (frequency == BillFrequency.WEEKLY) {
            val fromDue = parseWeeklyDaysList(dueCell)
            val fromOtherCells = if (!hasHeader || fromDue.isEmpty()) {
                cells.drop(effectiveAmountCol + 1).flatMap { parseWeeklyDaysList(it) }
            } else {
                // Also gather adjacent trailing weekday cells when user pastes unquoted CSV like "Mon, Wed, Sat"
                cells.drop(effectiveDueCol + 1)
                    .takeWhile { parseCellAmountPaise(it) == null && extractUpiId(it) == null }
                    .flatMap { parseWeeklyDaysList(it) }
            }
            val combined = (fromDue + fromOtherCells).distinct().sorted()
            if (combined.isNotEmpty()) combined else listOf(BillFrequency.todayWeekdayOneToSeven())
        } else {
            emptyList()
        }
        val dueDay = if (frequency == BillFrequency.WEEKLY) {
            weeklyDays.first()
        } else {
            parseDueDay(dueCell, frequency)
                ?: (if (!hasHeader) cells.drop(effectiveAmountCol + 1).firstNotNullOfOrNull { parseDueDay(it, frequency) } else null)
                ?: 1
        }

        val catCell = if (effectiveCatCol >= 0) cells.getOrNull(effectiveCatCol).orEmpty() else ""
        val category = parseCategory(catCell)
            ?: (if (!hasHeader) cells.drop(effectiveAmountCol + 1).firstNotNullOfOrNull { parseCategory(it) } else null)
            ?: inferBudgetCategory(rawTitle)

        val upiCell = if (effectiveUpiCol >= 0) cells.getOrNull(effectiveUpiCol).orEmpty() else ""
        val upiId = extractUpiId(upiCell) ?: cells.firstNotNullOfOrNull { extractUpiId(it) }

        return ParsedRecurringBillRow(
            title = rawTitle.take(80),
            budgetPaise = parsedAmount,
            frequency = frequency,
            dueDay = dueDay,
            category = category,
            payeeUpiId = upiId,
            weeklyDays = weeklyDays
        )
    }

    private fun parseSingleLineNotepad(line: String): ParsedRecurringBillRow? {
        // Supports "Milk: 420 weekly sun", "Fruits - ₹500", "ACT Fibernet 1179 monthly 15"
        val upi = extractUpiId(line)
        val amountRegex = Regex("""(?:₹|Rs\.?|INR)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
        val matches = amountRegex.findAll(line).toList()
        val amountMatch = matches.firstOrNull { match ->
            val rawNum = match.groupValues[1].replace(",", "")
            val paise = ContraPaiseEngine.parseInrToPaise(rawNum)
            paise != null && paise >= 100L // at least ₹1.00
        } ?: return null

        val budgetPaise = ContraPaiseEngine.parseInrToPaise(amountMatch.groupValues[1].replace(",", ""))
            ?: return null

        val cleanedTitle = line
            .substring(0, amountMatch.range.first)
            .trim()
            .trimEnd('-', ':', '|', ',', '•', '*')
            .trim()
            .ifBlank {
                line.replace(amountMatch.value, "")
                    .replace(Regex("""\b(daily|everyday|weekly|monthly|quarterly|yearly|mon|tue|wed|thu|fri|sat|sun|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b""", RegexOption.IGNORE_CASE), "")
                    .trim(' ', '-', ':', '|', ',', '•')
            }
            .take(80)

        if (cleanedTitle.isBlank()) return null
        val tail = line.substring(amountMatch.range.last + 1)
        val frequency = parseFrequency(tail) ?: parseFrequency(line) ?: inferFrequencyFromTitle(cleanedTitle)
        val weeklyDays = if (frequency == BillFrequency.WEEKLY) {
            val found = parseWeeklyDaysList(tail).ifEmpty { parseWeeklyDaysList(line) }
            if (found.isNotEmpty()) found else listOf(BillFrequency.todayWeekdayOneToSeven())
        } else {
            emptyList()
        }
        val dueDay = if (frequency == BillFrequency.WEEKLY) {
            weeklyDays.first()
        } else {
            parseDueDay(tail, frequency) ?: 1
        }
        val category = parseCategory(tail) ?: inferBudgetCategory(cleanedTitle)

        return ParsedRecurringBillRow(
            title = cleanedTitle,
            budgetPaise = budgetPaise,
            frequency = frequency,
            dueDay = dueDay,
            category = category,
            payeeUpiId = upi,
            weeklyDays = weeklyDays
        )
    }

    private fun isHeaderRow(cells: List<String>): Boolean {
        val joined = cells.joinToString(" ").lowercase(Locale.US)
        val hasTitleWord = joined.contains("title") || joined.contains("bill") || joined.contains("expense") ||
            joined.contains("item") || joined.contains("name") || joined.contains("particular") || joined.contains("desc")
        val hasAmountWord = joined.contains("amount") || joined.contains("budget") || joined.contains("inr") ||
            joined.contains("price") || joined.contains("cost") || joined.contains("value") || joined.contains("rupee")
        val anyNumeric = cells.any { parseCellAmountPaise(it) != null }
        return (hasTitleWord && hasAmountWord) || (hasTitleWord && !anyNumeric)
    }

    private fun splitLineIntoCells(line: String): List<String> {
        return when {
            line.contains('\t') -> line.split('\t').map { it.trim().trim('"') }
            line.contains(',') -> splitCsvRespectingQuotes(line)
            line.contains('|') -> line.split('|').map { it.trim() }
            line.contains(';') -> line.split(';').map { it.trim() }
            line.contains(" - ") -> line.split(" - ").map { it.trim() }
            line.contains(':') && !line.contains("://") -> {
                val idx = line.indexOf(':')
                listOf(line.substring(0, idx).trim(), line.substring(idx + 1).trim())
            }
            else -> listOf(line)
        }
    }

    private fun splitCsvRespectingQuotes(line: String): List<String> {
        // Protect unquoted currency amounts with thousands commas (e.g. "₹1,199.50", "Rs. 1,25,000")
        // so they are not split into two separate CSV columns.
        val normalizedLine = Regex("""(?i)(₹|Rs\.?|INR)\s*\d{1,3}(?:,\d{2,3})+(?:\.\d{1,2})?""")
            .replace(line) { match -> match.value.replace(",", "") }

        val result = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < normalizedLine.length) {
            val ch = normalizedLine[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < normalizedLine.length && normalizedLine[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    result.add(sb.toString().trim())
                    sb.setLength(0)
                }
                else -> sb.append(ch)
            }
            i++
        }
        result.add(sb.toString().trim())
        return result
    }

    /**
     * Exact BigDecimal -> Long paise parser handling:
     *  - Standard integers & decimals ("420", "1179.50")
     *  - Excel IEEE-754 float artifacts ("420.00000000000006")
     *  - Excel scientific notation ("1.8E4", "1.85E+3")
     *  - Indian currency strings ("₹ 1,850.00", "Rs. 500/-", "INR 1200")
     */
    private fun parseCellAmountPaise(cell: String): Long? {
        val cleaned = cell
            .replace("\u00A0", " ")
            .replace("₹", "")
            .replace("Rs.", "", ignoreCase = true)
            .replace("Rs", "", ignoreCase = true)
            .replace("INR", "", ignoreCase = true)
            .replace("/-", "")
            .replace(",", "")
            .trim()
        if (cleaned.isEmpty()) return null
        if (!cleaned.matches(Regex("""^\d+(?:\.\d+)?(?:[eE][+-]?\d+)?$"""))) return null
        return runCatching {
            val bd = BigDecimal(cleaned)
            val paise = bd.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
            paise.takeIf { it in 1L..100_000_000_000L }
        }.getOrNull()
    }

    private fun parseFrequency(raw: String): BillFrequency? {
        val s = raw.lowercase(Locale.US)
        return when {
            s.contains("daily") || s.contains("everyday") || s.contains("per day") || s == "d" -> BillFrequency.DAILY
            s.contains("week") || s == "w" -> BillFrequency.WEEKLY
            s.contains("quarter") || s == "q" -> BillFrequency.QUARTERLY
            s.contains("year") || s.contains("annual") || s == "y" -> BillFrequency.YEARLY
            s.contains("month") || s == "m" -> BillFrequency.MONTHLY
            else -> null
        }
    }

    private fun inferFrequencyFromTitle(title: String): BillFrequency {
        val t = title.lowercase(Locale.US)
        return when {
            t.contains("newspaper") || t.contains("news paper") || t.contains("daily") ||
                t.contains("tea") || t.contains("coffee") || t.contains("flower") ||
                t.contains("commute") || t.contains("auto") -> BillFrequency.DAILY
            t.contains("milk") || t.contains("fruit") || t.contains("vegg") ||
                t.contains("vegetab") || t.contains("egg") || t.contains("curd") ||
                t.contains("water can") || t.contains("weekly") -> BillFrequency.WEEKLY
            else -> BillFrequency.MONTHLY
        }
    }

    private val WEEKDAY_WORD_REGEX = Regex(
        """\b(mon(?:day)?|tue(?:s|sday)?|wed(?:nesday)?|thu(?:rs|rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?|weekdays?|weekends?|everyday|all\s*days?)\b""",
        RegexOption.IGNORE_CASE
    )

    fun parseWeeklyDaysList(raw: String): List<Int> {
        val s = raw.lowercase(Locale.US).trim()
        if (s.isEmpty()) return emptyList()
        val found = linkedSetOf<Int>()

        WEEKDAY_WORD_REGEX.findAll(s).forEach { match ->
            val token = match.value.lowercase(Locale.US).replace(Regex("\\s+"), "")
            when {
                token.startsWith("mon") -> found.add(1)
                token.startsWith("tue") -> found.add(2)
                token.startsWith("wed") -> found.add(3)
                token.startsWith("thu") -> found.add(4)
                token.startsWith("fri") -> found.add(5)
                token.startsWith("sat") -> found.add(6)
                token.startsWith("sun") -> found.add(7)
                token.startsWith("weekday") -> found.addAll(1..5)
                token.startsWith("weekend") -> found.addAll(6..7)
                token == "everyday" || token == "alldays" || token == "allday" -> found.addAll(1..7)
            }
        }
        if (found.isNotEmpty()) return found.toList().sorted()

        // Numeric fallback if cell is purely day numbers (e.g. "1, 3, 6" or "7.0")
        if (s.matches(Regex("""^[1-7](?:\s*[,/\s&]+\s*[1-7])*$"""))) {
            Regex("""[1-7]""").findAll(s).forEach { m ->
                m.value.toIntOrNull()?.takeIf { it in 1..7 }?.let { found.add(it) }
            }
            if (found.isNotEmpty()) return found.toList().sorted()
        }
        val decimalInt = runCatching {
            BigDecimal(s.replace(",", "")).setScale(0, RoundingMode.HALF_UP).intValueExact()
        }.getOrNull()
        if (decimalInt != null && decimalInt in 1..7) {
            return listOf(decimalInt)
        }
        return emptyList()
    }

    private fun parseDueDay(raw: String, frequency: BillFrequency): Int? {
        if (frequency == BillFrequency.WEEKLY) {
            return parseWeeklyDaysList(raw).firstOrNull()
        }
        val s = raw.lowercase(Locale.US).trim()
        if (s.isEmpty()) return null
        val weekday = parseWeeklyDaysList(s).firstOrNull()
        if (weekday != null) return weekday

        // Handle Excel decimal integers like "15.0" or "5.00"
        val decimalInt = runCatching {
            val bd = BigDecimal(s.replace(",", ""))
            bd.setScale(0, RoundingMode.HALF_UP).intValueExact()
        }.getOrNull()
        val num = decimalInt ?: Regex("""\b(\d{1,2})\b""").find(s)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return if (num in 1..31) num else null
    }

    private fun parseCategory(raw: String): LedgerCategory? {
        val s = raw.lowercase(Locale.US).trim()
        if (s.isEmpty()) return null
        return when {
            s.contains("grocer") || s.contains("milk") || s.contains("fruit") || s.contains("veg") || s.contains("dairy") -> LedgerCategory.GROCERIES
            s.contains("util") || s.contains("electr") || s.contains("eb") || s.contains("water") || s.contains("gas") -> LedgerCategory.UTILITIES
            s.contains("broadband") || s.contains("mobile") || s.contains("internet") || s.contains("wifi") || s.contains("fiber") || s.contains("recharge") -> LedgerCategory.BROADBAND_MOBILE
            s.contains("fuel") || s.contains("petrol") || s.contains("diesel") -> LedgerCategory.FUEL
            s.contains("din") || s.contains("food") || s.contains("hotel") || s.contains("cafe") -> LedgerCategory.DINING
            s.contains("emi") || s.contains("loan") || s.contains("mortgage") -> LedgerCategory.EMIS
            s.contains("online") || s.contains("amazon") || s.contains("flipkart") || s.contains("shop") || s.contains("myntra") || s.contains("ecom") -> LedgerCategory.ONLINE_SHOPPING
            s.contains("other") || s.contains("rent") || s.contains("sub") -> LedgerCategory.OTHER
            else -> null
        }
    }

    private fun inferBudgetCategory(title: String): LedgerCategory {
        val inferred = ScanExpenseParser.inferCategory(title, null)
        return if (inferred.budgetEligible) inferred else LedgerCategory.OTHER
    }

    private fun extractUpiId(raw: String): String? {
        val match = Regex("""[a-zA-Z0-9._-]{2,}@[a-zA-Z0-9]{2,}""").find(raw)
        return match?.value?.take(80)
    }

    private fun decodeUtfText(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            // UTF-16 LE BOM (FF FE)
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            // UTF-16 BE BOM (FE FF)
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
        }
        // UTF-8 BOM (EF BB BF)
        val offset = if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) 3 else 0
        return String(bytes, offset, bytes.size - offset, Charsets.UTF_8)
    }
}
