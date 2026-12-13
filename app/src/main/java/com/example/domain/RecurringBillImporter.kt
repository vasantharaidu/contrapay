package com.example.domain

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.example.data.BillFrequency
import com.example.data.LedgerCategory
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

data class ParsedRecurringBillRow(
    val title: String,
    val budgetPaise: Long,
    val frequency: BillFrequency,
    val dueDay: Int,
    val category: LedgerCategory,
    val payeeUpiId: String? = null
)

/**
 * Zero-dependency pure-Kotlin parser for importing recurring expenses from:
 *  - Excel spreadsheets (.xlsx via ZipInputStream + XmlPullParser)
 *  - CSV spreadsheets (.csv)
 *  - Notepad / plain text lists (.txt or direct pasted text)
 *
 * Uses pure Long paise arithmetic (via ContraPaiseEngine.parseInrToPaise) to avoid floating-point errors.
 */
object RecurringBillImporter {

    fun sampleNotepadTemplate(): String = """
        Newspaper, 300, Daily, 1, Other
        Milk Delivery, 420, Weekly, Sun, Groceries
        Fresh Fruits, 500, Weekly, Sat, Groceries
        Vegetables & Greens, 600, Weekly, Wed, Groceries
        ACT Fibernet, 1179, Monthly, 15, Broadband, actfibernet@icici
        Electricity EB Bill, 1850, Monthly, 5, Utilities
        House Rent, 18000, Monthly, 1, Other
    """.trimIndent()

    fun parseFromUri(context: Context, uri: Uri): Result<List<ParsedRecurringBillRow>> {
        return runCatching {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes()
            } ?: error("Could not read selected file. Try saving the file to Downloads first.")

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
                error("No valid recurring expenses found in file. Expected columns: Title, Budget Amount, Frequency (Daily/Weekly/Monthly), Due Day, Category.")
            }
            parsed
        }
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
        var firstSheetXml: ByteArray? = null
        var fallbackSheetXml: ByteArray? = null

        ZipInputStream(BufferedInputStream(ByteArrayInputStream(bytes))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.trimStart('/').lowercase(Locale.US)
                when {
                    name == "xl/sharedstrings.xml" -> sharedStringsXml = zis.readBytes()
                    name == "xl/worksheets/sheet1.xml" -> firstSheetXml = zis.readBytes()
                    name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") && fallbackSheetXml == null -> {
                        fallbackSheetXml = zis.readBytes()
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sheetBytes = firstSheetXml ?: fallbackSheetXml
            ?: error("Could not locate worksheet data inside Excel (.xlsx) file")
        val sharedStrings = sharedStringsXml?.let { parseSharedStrings(ByteArrayInputStream(it)) } ?: emptyList()
        val tableRows = parseWorksheetRows(ByteArrayInputStream(sheetBytes), sharedStrings)
        return convertTableRowsToBills(tableRows)
    }

    private fun parseSharedStrings(stream: InputStream): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, "UTF-8")

        var inSi = false
        var inT = false
        val current = StringBuilder()
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = localName(parser.name)
                    if (tag == "si") {
                        inSi = true
                        current.setLength(0)
                    } else if (inSi && tag == "t") {
                        inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && inT) current.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    val tag = localName(parser.name)
                    if (tag == "t") {
                        inT = false
                    } else if (tag == "si") {
                        list.add(current.toString().trim())
                        inSi = false
                    }
                }
            }
            eventType = parser.next()
        }
        return list
    }

    private fun parseWorksheetRows(stream: InputStream, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, "UTF-8")

        var currentRow = mutableListOf<String>()
        var cellType = ""
        var cellColIndex = -1
        var inValue = false
        var inInlineText = false
        var inFormula = false
        val cellText = StringBuilder()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (localName(parser.name)) {
                        "row" -> currentRow = mutableListOf()
                        "c" -> {
                            cellType = parser.getAttributeValue(null, "t").orEmpty()
                            val ref = parser.getAttributeValue(null, "r").orEmpty()
                            cellColIndex = columnRefToIndex(ref, currentRow.size)
                            cellText.setLength(0)
                            inValue = false
                            inInlineText = false
                            inFormula = false
                        }
                        "f" -> inFormula = true
                        "v" -> inValue = true
                        "t" -> inInlineText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (!inFormula && (inValue || inInlineText)) {
                        cellText.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (localName(parser.name)) {
                        "f" -> inFormula = false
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
            }
            eventType = parser.next()
        }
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

        // Scan up to the first 6 rows to locate the real multi-column header row
        // (so banner/title rows like "ContraPay — Recurring Expenses Import Template" in Row 1 are skipped cleanly).
        var titleCol = 0
        var amountCol = 1
        var freqCol = 2
        var dueCol = 3
        var catCol = 4
        var upiCol = 5
        var headerIndex = -1

        val scanLimit = minOf(table.size, 6)
        for (idx in 0 until scanLimit) {
            val row = table[idx]
            val nonBlankCount = row.count { it.isNotBlank() }
            if (nonBlankCount >= 2 && isHeaderRow(row)) {
                headerIndex = idx
                break
            }
        }
        // Fallback: if no multi-column header found, check if row 0 is a single-row header
        if (headerIndex < 0 && isHeaderRow(table.first()) && table.first().count { it.isNotBlank() } >= 2) {
            headerIndex = 0
        }

        val startIndex = if (headerIndex >= 0) {
            val headerRow = table[headerIndex]
            val lower = headerRow.map { it.lowercase(Locale.US).trim() }
            titleCol = lower.indexOfFirst {
                it.contains("title") || it.contains("bill") || it.contains("name") || it.contains("expense") || it.contains("item") || it.contains("particular")
            }.takeIf { it >= 0 } ?: 0
            amountCol = lower.indexOfFirst {
                it.contains("budget") || it.contains("amount") || it.contains("inr") || it.contains("rs") || it.contains("cost") || it.contains("price") || it.contains("₹")
            }.takeIf { it >= 0 } ?: 1
            freqCol = lower.indexOfFirst {
                it.contains("freq") || it.contains("cycle") || it.contains("period") || it.contains("repeat") || it.contains("schedule")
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

        val rawTitle = cells.getOrNull(titleCol).orEmpty().trim()
        val rawAmount = cells.getOrNull(amountCol).orEmpty().trim()
        val parsedAmount = parseCellAmountPaise(rawAmount)
            ?: cells.firstNotNullOfOrNull { cell ->
                if (cell == rawTitle) null else parseCellAmountPaise(cell)
            }
            ?: return null

        if (rawTitle.isBlank() || parsedAmount <= 0L) return null
        if (rawTitle.equals("total", ignoreCase = true) || rawTitle.startsWith("grand total", ignoreCase = true)) {
            return null
        }

        val combinedMeta = cells.joinToString(" ")
        val freqCell = if (freqCol >= 0) cells.getOrNull(freqCol).orEmpty() else ""
        val frequency = parseFrequency(freqCell) ?: parseFrequency(combinedMeta) ?: inferFrequencyFromTitle(rawTitle)

        val dueCell = if (dueCol >= 0) cells.getOrNull(dueCol).orEmpty() else ""
        val dueDay = parseDueDay(dueCell, frequency)
            ?: (if (!hasHeader) cells.drop(2).firstNotNullOfOrNull { parseDueDay(it, frequency) } else null)
            ?: if (frequency == BillFrequency.WEEKLY) BillFrequency.todayWeekdayOneToSeven() else 1

        val catCell = if (catCol >= 0) cells.getOrNull(catCol).orEmpty() else ""
        val category = parseCategory(catCell)
            ?: (if (!hasHeader) cells.drop(2).firstNotNullOfOrNull { parseCategory(it) } else null)
            ?: inferBudgetCategory(rawTitle)

        val upiCell = if (upiCol >= 0) cells.getOrNull(upiCol).orEmpty() else ""
        val upiId = extractUpiId(upiCell) ?: cells.firstNotNullOfOrNull { extractUpiId(it) }

        return ParsedRecurringBillRow(
            title = rawTitle.take(80),
            budgetPaise = parsedAmount,
            frequency = frequency,
            dueDay = dueDay,
            category = category,
            payeeUpiId = upiId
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
        val dueDay = parseDueDay(tail, frequency)
            ?: if (frequency == BillFrequency.WEEKLY) BillFrequency.todayWeekdayOneToSeven() else 1
        val category = parseCategory(tail) ?: inferBudgetCategory(cleanedTitle)

        return ParsedRecurringBillRow(
            title = cleanedTitle,
            budgetPaise = budgetPaise,
            frequency = frequency,
            dueDay = dueDay,
            category = category,
            payeeUpiId = upi
        )
    }

    private fun isHeaderRow(cells: List<String>): Boolean {
        val joined = cells.joinToString(" ").lowercase(Locale.US)
        val hasTitleWord = joined.contains("title") || joined.contains("bill") || joined.contains("expense") || joined.contains("item") || joined.contains("name")
        val hasAmountWord = joined.contains("amount") || joined.contains("budget") || joined.contains("inr") || joined.contains("price") || joined.contains("cost")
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
        val result = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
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

    private fun parseCellAmountPaise(cell: String): Long? {
        val cleaned = cell
            .replace("₹", "")
            .replace("Rs.", "", ignoreCase = true)
            .replace("Rs", "", ignoreCase = true)
            .replace("INR", "", ignoreCase = true)
            .replace(",", "")
            .trim()
        if (cleaned.isEmpty()) return null
        if (!cleaned.matches(Regex("""^\d+(?:\.\d{1,6})?$"""))) return null
        // Round safely to 2 decimals if Excel serialized floating notation like 420.000000
        val dot = cleaned.indexOf('.')
        val normalized = if (dot >= 0 && cleaned.length > dot + 3) {
            cleaned.substring(0, dot + 3)
        } else {
            cleaned
        }
        return ContraPaiseEngine.parseInrToPaise(normalized)?.takeIf { it > 0L }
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

    private fun parseDueDay(raw: String, frequency: BillFrequency): Int? {
        val s = raw.lowercase(Locale.US).trim()
        if (s.isEmpty()) return null
        val weekday = when {
            s.contains("mon") -> 1
            s.contains("tue") -> 2
            s.contains("wed") -> 3
            s.contains("thu") -> 4
            s.contains("fri") -> 5
            s.contains("sat") -> 6
            s.contains("sun") -> 7
            else -> null
        }
        if (weekday != null) return weekday

        val numMatch = Regex("""\b(\d{1,2})\b""").find(s)
        val num = numMatch?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return if (frequency == BillFrequency.WEEKLY) {
            if (num in 1..7) num else null
        } else {
            if (num in 1..31) num else null
        }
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
