package com.example

import com.example.data.AccountWallet
import com.example.data.EntryType
import com.example.data.LearnedCategoryRule
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import com.example.data.StatementEntryMeta
import com.example.data.WalletType
import com.example.domain.PdfTextExtractionResult
import com.example.domain.ScanExpenseParser
import com.example.domain.StatementAnalysisSummary
import com.example.domain.StatementExpenseParser
import com.example.domain.StatementPdfAndFileReader
import com.example.domain.StatementSource
import com.example.ui.screens.AnalyticsAccountFilterKeys
import com.example.ui.screens.CategoryWindow
import com.example.ui.screens.computeAccountSummaries
import com.example.ui.screens.filterEntriesByAccountSelection
import com.example.ui.screens.matchesAnalyticsWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StatementExpenseParserTest {

    @Test
    fun parsesIndianBankCsvWithMetadataHeaderAndCategorizesSpend() {
        val csv = """
            HDFC BANK LTD - ACCOUNT STATEMENT
            Account No: XXXX1234,IFSC: HDFC0000123
            Statement Period: 01/12/2026 to 15/12/2026

            Date,Narration,Chq./Ref.No.,Withdrawal Amt.,Deposit Amt.,Closing Balance
            01/12/2026,NEFT-CR-ACME TECH SOLUTIONS SALARY,UTR99887766,,85000.00,95000.00
            03/12/2026,UPI/DR/432100112233/SWIGGY/YESB/swiggy@ybl/Lunch,432100112233,450.50,,94549.50
            05/12/2026,UPI/DR/432100445566/DMART/ICIC/dmart@icici/Groceries,432100445566,"1,250.00",,93299.50
            07/12/2026,UPI/DR/432100778899/HPCL PETROL/SBIN/hpcl@sbi,432100778899,"2,100.00",,91199.50
            10/12/2026,UPI/DR/432100990011/ACT FIBERNET/AIRT/actcorp@ybl,432100990011,"1,179.00",,90020.50
            Closing Balance,,,,,90020.50
        """.trimIndent()

        val summary = StatementExpenseParser.parseTextContent(csv, "hdfc_dec.csv")

        assertEquals(5, summary.transactions.size)
        assertEquals(4, summary.debitCount)
        assertEquals(1, summary.creditCount)
        assertEquals(8_500_000L, summary.totalIncomePaise)
        assertEquals(45_050L + 125_000L + 210_000L + 117_900L, summary.totalExpensePaise)

        val swiggy = summary.transactions.first { it.title.contains("Swiggy", ignoreCase = true) }
        assertEquals(LedgerCategory.DINING, swiggy.category)
        assertEquals(45_050L, swiggy.amountPaise)
        assertEquals("swiggy@ybl", swiggy.payeeUpiId)
        assertTrue(swiggy.rawDetails.contains("432100112233"))

        val dmart = summary.transactions.first { it.title.contains("Dmart", ignoreCase = true) }
        assertEquals(LedgerCategory.GROCERIES, dmart.category)

        val fuel = summary.transactions.first { it.title.contains("Hpcl", ignoreCase = true) }
        assertEquals(LedgerCategory.FUEL, fuel.category)

        val act = summary.transactions.first { it.title.contains("Act", ignoreCase = true) }
        assertEquals(LedgerCategory.BROADBAND_MOBILE, act.category)

        val breakdown = summary.categoryBreakdown
        assertEquals(4, breakdown.size)
        assertEquals(LedgerCategory.FUEL, breakdown.first().category)
        assertEquals(210_000L, breakdown.first().totalPaise)
    }

    @Test
    fun parsesXlsxBankStatementWithExcelSerialDates() {
        val xlsxBytes = buildMinimalXlsx(
            sharedStrings = listOf(
                "Txn Date", "Particulars", "Debit", "Credit",
                "UPI/ZOMATO/zomato@okicici/Dinner", "TANGEDCO EB BILL PAYMENT"
            ),
            rowsXml = """
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c>
                  <c r="B1" t="s"><v>1</v></c>
                  <c r="C1" t="s"><v>2</v></c>
                  <c r="D1" t="s"><v>3</v></c>
                </row>
                <row r="2">
                  <c r="A2"><v>46005</v></c>
                  <c r="B2" t="s"><v>4</v></c>
                  <c r="C2"><v>640.00</v></c>
                  <c r="D2"><v></v></c>
                </row>
                <row r="3">
                  <c r="A3"><v>46006</v></c>
                  <c r="B3" t="s"><v>5</v></c>
                  <c r="C3"><v>1850</v></c>
                  <c r="D3"><v></v></c>
                </row>
            """.trimIndent()
        )

        val summary = StatementExpenseParser.parseRawBytes(xlsxBytes, "icici_stmt.xlsx")
        assertEquals(2, summary.transactions.size)
        assertEquals(249_000L, summary.totalExpensePaise)
        assertTrue(summary.transactions.any { it.category == LedgerCategory.DINING && it.amountPaise == 64_000L })
        assertTrue(summary.transactions.any { it.category == LedgerCategory.UTILITIES && it.amountPaise == 185_000L })
    }

    @Test
    fun parsesGooglePayTakeoutJsonAndActivityText() {
        val gpayJson = """
            [
              {
                "title": "Paid ₹389.00 to Blinkit using HDFC Bank ****1234",
                "time": "2026-12-14T10:15:00Z",
                "subtitles": [{"name": "Completed • UPI Transaction ID: 434912345678"}]
              },
              {
                "title": "Received ₹2,500.00 from Karthik Raja",
                "time": "2026-12-13T18:20:00Z",
                "subtitles": [{"name": "Completed"}]
              },
              {
                "title": "Paid ₹1,499.00 to Amazon India",
                "time": "2026-12-12T12:00:00Z"
              }
            ]
        """.trimIndent()

        val summary = StatementExpenseParser.parseTextContent(gpayJson, "My Activity.json")
        assertEquals(StatementSource.GPAY_HISTORY, summary.sourceType)
        assertEquals(3, summary.transactions.size)
        assertEquals(188_800L, summary.totalExpensePaise)
        assertEquals(250_000L, summary.totalIncomePaise)

        val blinkit = summary.transactions.first { it.title.contains("Blinkit") }
        assertEquals(LedgerCategory.GROCERIES, blinkit.category)
        assertEquals("434912345678", blinkit.referenceId)

        val amazon = summary.transactions.first { it.title.contains("Amazon") }
        assertEquals(LedgerCategory.ONLINE_SHOPPING, amazon.category)
    }

    @Test
    fun parsesGpayCopiedActivityAndBankSmsAlerts() {
        val pasted = """
            Paid to Zomato
            ₹520.00
            15 Dec 2026, 8:40 PM
            UPI transaction ID: 435099887766

            Received from Priya
            + ₹1,500.00
            14 Dec 2026, 2:10 PM
        """.trimIndent()

        val gpaySummary = StatementExpenseParser.parseTextContent(pasted, "GPay Copy")
        assertEquals(2, gpaySummary.transactions.size)
        assertEquals(52_000L, gpaySummary.totalExpensePaise)
        assertEquals(150_000L, gpaySummary.totalIncomePaise)
        assertEquals(LedgerCategory.DINING, gpaySummary.transactions.first { it.entryType == EntryType.DEBIT_SELAVU }.category)

        val smsText = """
            Rs.799.00 debited from A/c XX4321 on 15-12-2026 to VPA airtel@icici (UPI Ref 435011223344)
            Credited Rs.12,000.00 to A/c XX4321 on 10-12-2026 by NEFT/CONSULTING
        """.trimIndent()

        val smsSummary = StatementExpenseParser.parseTextContent(smsText, "Bank SMS")
        assertEquals(2, smsSummary.transactions.size)
        assertEquals(79_900L, smsSummary.totalExpensePaise)
        assertEquals(1_200_000L, smsSummary.totalIncomePaise)
        assertEquals(LedgerCategory.BROADBAND_MOBILE, smsSummary.transactions.first { it.entryType == EntryType.DEBIT_SELAVU }.category)
    }

    @Test
    fun parsesBankPdfDateAnchoredTextUsingRunningBalanceDeltaAndCompressedStream() {
        val pdfTextStream = """
            BT
            /F1 10 Tf
            1 0 0 1 40 740 Tm
            (Opening Balance 10,000.00) Tj
            0 -16 Td
            (02/12/2026 UPI/DR/112233445/SWIGGY/swiggy@ybl 450.00 9,550.00) Tj
            0 -16 Td
            (04/12/2026 NEFT/CR/REF889900/ACME BONUS 2,000.00 11,550.00) Tj
            0 -16 Td
            (06/12/2026 UPI/DR/998877665/BAJAJ EMI AUTO DEBIT 1,550.00 10,000.00) Tj
            ET
        """.trimIndent()

        val compressedStream = compressZlib(pdfTextStream.toByteArray(Charsets.ISO_8859_1))
        val fakePdf = ByteArrayOutputStream().apply {
            write("%PDF-1.4\n1 0 obj << /Length ${compressedStream.size} /Filter /FlateDecode >>\nstream\n".toByteArray(Charsets.ISO_8859_1))
            write(compressedStream)
            write("\nendstream\nendobj\n%%EOF".toByteArray(Charsets.ISO_8859_1))
        }.toByteArray()

        val extracted = StatementPdfAndFileReader.extractTextFromPdfBytes(fakePdf)
        assertTrue(extracted is PdfTextExtractionResult.ExtractedText)

        val summary = StatementExpenseParser.parseRawBytes(fakePdf, "sbi_statement.pdf")
        assertEquals(3, summary.transactions.size)
        assertEquals(200_000L, summary.totalIncomePaise)
        assertEquals(45_000L + 155_000L, summary.totalExpensePaise)
        assertTrue(summary.transactions.any { it.category == LedgerCategory.DINING && it.amountPaise == 45_000L })
        assertTrue(summary.transactions.any { it.category == LedgerCategory.EMIS && it.amountPaise == 155_000L })
    }

    @Test
    fun flagsDuplicateCandidatesAlreadyRecordedInLedger() {
        val sampleTime = StatementExpenseParser.parseFlexibleDateMillis("15/12/2026")!!
        val existing = listOf(
            LedgerEntry(
                id = "e1",
                title = "Swiggy",
                entryType = EntryType.DEBIT_SELAVU.name,
                amountPaise = 45_000L,
                category = LedgerCategory.DINING.name,
                note = "Ref: 435099887766",
                entryDateMillis = sampleTime
            )
        )
        val csv = """
            Date,Narration,Debit,Credit
            15/12/2026,UPI/DR/435099887766/SWIGGY/swiggy@ybl,450.00,
            15/12/2026,UPI/DR/435099887799/ZEPTO/zepto@ybl,320.00,
        """.trimIndent()

        val parsed = StatementExpenseParser.parseTextContent(csv, "bank.csv")
        val deduped = StatementExpenseParser.markDuplicatesAgainstLedger(parsed, existing)

        assertEquals(1, deduped.duplicateCount)
        val swiggy = deduped.transactions.first { it.title.contains("Swiggy", ignoreCase = true) }
        val zepto = deduped.transactions.first { it.title.contains("Zepto", ignoreCase = true) }
        assertTrue(swiggy.isDuplicateCandidate)
        assertFalse(swiggy.selected)
        assertFalse(zepto.isDuplicateCandidate)
        assertTrue(zepto.selected)
    }

    @Test
    fun detectsMultipleLinkedUpiAppsAndGroupsByMonth() {
        val csv = """
            Date,Narration,Debit,Credit
            05/12/2026,UPI/DR/1001/SWIGGY/swiggy@okicici,420.00,
            12/12/2026,UPI/DR/1002/DMART/dmart@ybl,980.00,
            18/12/2026,UPI/DR/1003/JIO RECHARGE/jio@paytm,299.00,
            22/11/2026,UPI/DR/1004/AMAZON/amazon@apl,1500.00,
        """.trimIndent()

        val summary = StatementExpenseParser.parseTextContent(csv, "all_upi_bank.csv")
        assertEquals(4, summary.transactions.size)
        assertEquals(listOf("2026-12", "2026-11"), summary.availableMonths.map { it.first })

        val channels = summary.transactions.mapNotNull { it.paymentChannel }
        assertTrue(channels.any { it.contains("GPay") })
        assertTrue(channels.any { it.contains("PhonePe") })
        assertTrue(channels.any { it.contains("Paytm") })
        assertTrue(channels.any { it.contains("Amazon Pay") })

        val decOnly = summary.transactions.filter { it.monthKey == "2026-12" }
        val decBreakdown = StatementAnalysisSummary.computeCategoryBreakdown(decOnly)
        assertEquals(3, decBreakdown.size)
        assertEquals(98_000L, decBreakdown.first { it.category == LedgerCategory.GROCERIES }.totalPaise)
    }

    @Test
    fun parsesGpayOfficialToUnicodeCmapPdfWithSelfTransferAndCategories() {
        val sampleLines = listOf(
            "01 Nov, 2026 Paid to Tamil Nadu Power (TNPDCL) ₹729",
            "07:56 AM UPI reference number: 667175021938",
            "Paid by Axis Bank 2403",
            "01 Nov, 2026 Received from Google Pay rewards ₹1",
            "07:59 AM UPI reference number: 277112613056",
            "Paid to Axis Bank 2403",
            "01 Nov, 2026 Self transfer to Axis Bank 2403 ₹15,000",
            "09:24 AM UPI reference number: 132169012727",
            "Paid by Bank of Baroda 9072",
            "02 Nov, 2026 Paid to REVATHI STORES 1 ₹245.50",
            "06:12 PM UPI reference number: 667299881122",
            "Paid by Axis Bank 2403"
        )
        val cmapPdf = buildMinimalCmapPdf(sampleLines)
        val extracted = StatementPdfAndFileReader.extractTextFromPdfBytes(cmapPdf)
        assertTrue(extracted is PdfTextExtractionResult.ExtractedText)

        val summary = StatementExpenseParser.parseRawBytes(cmapPdf, "Gpay test.pdf")
        assertEquals(StatementSource.GPAY_HISTORY, summary.sourceType)
        assertEquals(4, summary.transactions.size)
        assertEquals(2, summary.debitCount)
        assertEquals(1, summary.creditCount)
        assertEquals(1, summary.selfTransferCount)
        assertEquals(72_900L + 24_550L, summary.totalExpensePaise)
        assertEquals(100L, summary.totalIncomePaise)

        val tnpdcl = summary.transactions.first { it.title.contains("TNPDCL") }
        assertEquals(LedgerCategory.UTILITIES, tnpdcl.category)
        assertEquals("667175021938", tnpdcl.referenceId)
        assertTrue(tnpdcl.paymentChannel.orEmpty().contains("Axis Bank 2403"))

        val revathi = summary.transactions.first { it.title.contains("REVATHI STORES 1") }
        assertEquals(LedgerCategory.GROCERIES, revathi.category)
        assertEquals(24_550L, revathi.amountPaise)

        val selfTransfer = summary.transactions.first { it.entryType == EntryType.CONTRA_OFFSET }
        assertFalse(selfTransfer.selected)
        assertEquals(LedgerCategory.CONTRA_IOU, selfTransfer.category)
    }

    @Test
    fun verifiesRealUploadedGpayPdfWhenPresent() {
        val candidates = listOf(
            java.io.File("public/assets/aistudio/gpay_statement_20261101_20261130__1__dc5594f2.pdf"),
            java.io.File("../public/assets/aistudio/gpay_statement_20261101_20261130__1__dc5594f2.pdf")
        )
        val realPdf = candidates.firstOrNull { it.exists() } ?: return
        val bytes = realPdf.readBytes()

        val extracted = StatementPdfAndFileReader.extractTextFromPdfBytes(bytes)
        assertTrue("Expected ExtractedText, got $extracted", extracted is PdfTextExtractionResult.ExtractedText)

        val summary = StatementExpenseParser.parseRawBytes(bytes, realPdf.name)
        assertEquals(StatementSource.GPAY_HISTORY, summary.sourceType)
        assertEquals(265, summary.transactions.size)
        assertEquals(10_759_122L, summary.totalExpensePaise)
        assertEquals(34_300L, summary.totalIncomePaise)
        assertEquals(2, summary.selfTransferCount)
        assertEquals(listOf("2026-11"), summary.availableMonths.map { it.first })
        assertTrue(summary.transactions.any { it.category == LedgerCategory.UTILITIES && it.title.contains("TNPDCL", ignoreCase = true) })
        assertTrue(summary.transactions.any { it.category == LedgerCategory.BROADBAND_MOBILE && it.title.contains("Airtel", ignoreCase = true) })
        assertTrue(summary.transactions.any { it.category == LedgerCategory.EMIS && it.title.contains("Prudential", ignoreCase = true) })
        assertTrue(summary.transactions.any { it.category == LedgerCategory.GROCERIES && it.title.contains("Zepto", ignoreCase = true) })
        assertTrue(summary.transactions.all { it.entryType != EntryType.CONTRA_OFFSET || !it.selected })
    }

    private fun buildMinimalCmapPdf(lines: List<String>): ByteArray {
        val uniqueChars = lines.joinToString("").toCharArray().distinct()
        val charToGid = uniqueChars.withIndex().associate { (idx, ch) -> ch to (idx + 1) }

        val cmapText = buildString {
            append("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n")
            append("${charToGid.size} beginbfchar\n")
            for ((ch, gid) in charToGid) {
                append(String.format("<%04X> <%04X>\n", gid, ch.code))
            }
            append("endbfchar\nendcmap\n")
        }
        val cmapCompressed = compressZlib(cmapText.toByteArray(Charsets.ISO_8859_1))

        val contentText = buildString {
            var y = 780
            for (line in lines) {
                val hex = line.toCharArray().joinToString("") { String.format("%04X", charToGid.getValue(it)) }
                append("q 1 0 0 1 0 0 cm BT /F5 11 Tf 40 $y Td [<$hex>]TJ ET Q\n")
                y -= 16
            }
        }
        val contentCompressed = compressZlib(contentText.toByteArray(Charsets.ISO_8859_1))

        val out = ByteArrayOutputStream()
        fun writeStr(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
        writeStr("%PDF-1.4\n")
        writeStr("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")
        writeStr("2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n")
        writeStr("3 0 obj << /Type /Page /Parent 2 0 R /Resources << /Font << /F5 5 0 R >> >> /Contents 4 0 R >> endobj\n")
        writeStr("4 0 obj << /Length ${contentCompressed.size} /Filter /FlateDecode >>\nstream\n")
        out.write(contentCompressed)
        writeStr("\nendstream\nendobj\n")
        writeStr("5 0 obj << /Type /Font /Subtype /Type0 /Name /F5 /ToUnicode 6 0 R /DescendantFonts [ << /Type /Font >> ] >> endobj\n")
        writeStr("6 0 obj << /Length ${cmapCompressed.size} /Filter /FlateDecode >>\nstream\n")
        out.write(cmapCompressed)
        writeStr("\nendstream\nendobj\n%%EOF")
        return out.toByteArray()
    }

    private fun compressZlib(input: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val count = deflater.deflate(buf)
            out.write(buf, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun buildMinimalXlsx(sharedStrings: List<String>, rowsXml: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            val ssXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
                sharedStrings.forEach { s ->
                    append("<si><t>${s.replace("&", "&amp;").replace("<", "&lt;")}</t></si>")
                }
                append("</sst>")
            }
            zos.write(ssXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            val sheetXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
                append("""<sheetData>""")
                append(rowsXml)
                append("""</sheetData>""")
                append("""</worksheet>""")
            }
            zos.write(sheetXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return out.toByteArray()
    }

    @Test
    fun formatsExtractsAndPreservesStatementEntryMetaWithin240Chars() {
        val longBody = "UPI/DR/123456789012/APOLLO PHARMACY CHENNAI " + "x".repeat(260)
        val formatted = StatementEntryMeta.formatTaggedNote(
            importSourceLabel = "GPay",
            customCategoryName = "Medical",
            bodyNote = longBody
        )
        assertTrue(formatted != null && formatted.length <= 240)
        assertEquals("Imported from GPay", StatementEntryMeta.extractImportSource(formatted))
        assertEquals("Medical", StatementEntryMeta.extractCustomCategory(formatted))
        assertTrue(StatementEntryMeta.stripMetaTags(formatted).startsWith("UPI/DR/123456789012/APOLLO"))
        assertFalse(StatementEntryMeta.stripMetaTags(formatted).contains("[Imported from"))
        assertFalse(StatementEntryMeta.stripMetaTags(formatted).contains("[Category:"))
    }

    @Test
    fun appliesSmartCategoriesFromPastLedgerAndSavedMappingsAndGroupsCustomCategories() {
        val novMillis = StatementExpenseParser.parseFlexibleDateMillis("10/11/2026")!!
        val pastEntries = listOf(
            LedgerEntry(
                id = "past_1",
                title = "Apollo Pharmacy",
                entryType = EntryType.DEBIT_SELAVU.name,
                amountPaise = 85_000L,
                category = LedgerCategory.OTHER.name,
                note = "[Imported from GPay] [Category: Medical] Medicine",
                entryDateMillis = novMillis
            )
        )
        val savedMappings = mapOf(
            "sunshine school" to LearnedCategoryRule(
                baseCategory = LedgerCategory.OTHER,
                customCategoryName = "School Fees"
            )
        )
        val csv = """
            Date,Narration,Debit,Credit
            05/12/2026,UPI/DR/5551/APOLLO PHARMACY/apollo@icici,640.00,
            08/12/2026,UPI/DR/5552/SUNSHINE SCHOOL/sunshine@hdfc,2500.00,
            10/12/2026,UPI/DR/5553/SWIGGY/swiggy@okaxis,450.00,
        """.trimIndent()

        val parsed = StatementExpenseParser.parseTextContent(csv, "dec_bank.csv")
        val smart = StatementExpenseParser.applySmartCategoriesFromHistory(parsed, pastEntries, savedMappings)

        val apollo = smart.transactions.first { it.title.contains("Apollo", ignoreCase = true) }
        val school = smart.transactions.first { it.title.contains("Sunshine", ignoreCase = true) }
        assertEquals("Medical", apollo.effectiveCategoryLabel)
        assertTrue(apollo.learnedFromPast)
        assertEquals("School Fees", school.effectiveCategoryLabel)
        assertTrue(school.learnedFromPast)

        val breakdown = StatementAnalysisSummary.computeCategoryBreakdown(smart.transactions)
        assertTrue(breakdown.any { it.displayName == "Medical" && it.totalPaise == 64_000L })
        assertTrue(breakdown.any { it.displayName == "School Fees" && it.totalPaise == 250_000L })
        assertTrue(breakdown.any { it.displayName == LedgerCategory.DINING.displayName && it.totalPaise == 45_000L })
    }

    @Test
    fun matchesExpandedAnalyticsTimeWindowsIncludingYearRollover() {
        // Current month: Dec 2026
        assertTrue(matchesAnalyticsWindow("2026-11", CategoryWindow.LAST_MONTH, "2026-12"))
        assertFalse(matchesAnalyticsWindow("2026-12", CategoryWindow.LAST_MONTH, "2026-12"))
        assertTrue(matchesAnalyticsWindow("2026-12", CategoryWindow.THIS_MONTH, "2026-12"))
        assertTrue(matchesAnalyticsWindow("2026-10", CategoryWindow.THIS_QUARTER, "2026-12"))
        assertFalse(matchesAnalyticsWindow("2026-09", CategoryWindow.THIS_QUARTER, "2026-12"))
        assertTrue(matchesAnalyticsWindow("2026-07", CategoryWindow.LAST_6_MONTHS, "2026-12"))
        assertFalse(matchesAnalyticsWindow("2026-06", CategoryWindow.LAST_6_MONTHS, "2026-12"))
        assertTrue(matchesAnalyticsWindow("2026-01", CategoryWindow.THIS_YEAR, "2026-12"))
        assertFalse(matchesAnalyticsWindow("2025-12", CategoryWindow.THIS_YEAR, "2026-12"))
        assertTrue(matchesAnalyticsWindow("2024-03", CategoryWindow.ALL_TIME, "2026-12"))

        // Year rollover: Jan 2026
        assertTrue(matchesAnalyticsWindow("2025-12", CategoryWindow.LAST_MONTH, "2026-01"))
        assertTrue(matchesAnalyticsWindow("2026-01", CategoryWindow.THIS_QUARTER, "2026-01"))
        assertFalse(matchesAnalyticsWindow("2025-12", CategoryWindow.THIS_QUARTER, "2026-01"))
        assertTrue(matchesAnalyticsWindow("2025-08", CategoryWindow.LAST_6_MONTHS, "2026-01"))
        assertFalse(matchesAnalyticsWindow("2025-07", CategoryWindow.LAST_6_MONTHS, "2026-01"))
    }

    @Test
    fun consolidatesTwoCreditCardsAndThreeSavingsAccountsWithoutDoubleCountingTransfers() {
        val decMillis = StatementExpenseParser.parseFlexibleDateMillis("12/12/2026")!!
        val wallets = listOf(
            AccountWallet(id = "cc1", name = "HDFC Card", walletType = WalletType.CREDIT_CARD.name),
            AccountWallet(id = "cc2", name = "ICICI Card", walletType = WalletType.CREDIT_CARD.name),
            AccountWallet(id = "sb1", name = "SBI Savings", walletType = WalletType.BANK.name),
            AccountWallet(id = "sb2", name = "HDFC Savings", walletType = WalletType.BANK.name),
            AccountWallet(id = "sb3", name = "Axis Savings", walletType = WalletType.BANK.name)
        )
        val entries = listOf(
            LedgerEntry(id = "e1", title = "Swiggy", entryType = EntryType.DEBIT_SELAVU.name, amountPaise = 50_000L, category = LedgerCategory.DINING.name, walletId = "cc1", walletName = "HDFC Card", entryDateMillis = decMillis),
            LedgerEntry(id = "e2", title = "Amazon", entryType = EntryType.DEBIT_SELAVU.name, amountPaise = 200_000L, category = LedgerCategory.ONLINE_SHOPPING.name, walletId = "cc2", walletName = "ICICI Card", entryDateMillis = decMillis),
            LedgerEntry(id = "e3", title = "Salary", entryType = EntryType.CREDIT_VARAVU.name, amountPaise = 8_000_000L, category = LedgerCategory.SALARY_INCOME.name, walletId = "sb1", walletName = "SBI Savings", entryDateMillis = decMillis),
            LedgerEntry(id = "e4", title = "Rent", entryType = EntryType.DEBIT_SELAVU.name, amountPaise = 1_500_000L, category = LedgerCategory.OTHER.name, note = "[Category: Rent]", walletId = "sb2", walletName = "HDFC Savings", entryDateMillis = decMillis),
            LedgerEntry(id = "e5", title = "DMart", entryType = EntryType.DEBIT_SELAVU.name, amountPaise = 300_000L, category = LedgerCategory.GROCERIES.name, walletId = "sb3", walletName = "Axis Savings", entryDateMillis = decMillis),
            // Credit card bill payment recorded as CONTRA_OFFSET -> must NOT double-count as expense!
            LedgerEntry(id = "e6", title = "HDFC Card Bill Payment", entryType = EntryType.CONTRA_OFFSET.name, amountPaise = 50_000L, category = LedgerCategory.CONTRA_IOU.name, walletId = "sb1", walletName = "SBI Savings", entryDateMillis = decMillis)
        )

        val cardsOnly = filterEntriesByAccountSelection(entries, wallets, AnalyticsAccountFilterKeys.CREDIT_CARDS)
        assertEquals(250_000L, cardsOnly.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }.sumOf { it.amountPaise })

        val banksOnly = filterEntriesByAccountSelection(entries, wallets, AnalyticsAccountFilterKeys.SAVINGS_BANKS)
        assertEquals(1_800_000L, banksOnly.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }.sumOf { it.amountPaise })
        assertEquals(8_000_000L, banksOnly.filter { it.entryTypeEnum == EntryType.CREDIT_VARAVU }.sumOf { it.amountPaise })

        val singleCard = filterEntriesByAccountSelection(entries, wallets, AnalyticsAccountFilterKeys.forWallet("cc1"))
        assertEquals(1, singleCard.size)
        assertEquals(50_000L, singleCard.first().amountPaise)

        val summaries = computeAccountSummaries(entries, wallets, CategoryWindow.THIS_MONTH, "2026-12")
        assertEquals(5, summaries.size)
        assertEquals(2_050_000L, summaries.sumOf { it.expensePaise })
        assertEquals(8_000_000L, summaries.sumOf { it.incomePaise })
        assertEquals(1, summaries.sumOf { it.transferCount })

        val hdfcBank = summaries.first { it.wallet.id == "sb2" }
        assertEquals("Rent", hdfcBank.categories.first().displayLabel)
    }

    @Test
    fun learnedMappingsOverrideOldHistoryAndSupportPrefixMatching() {
        val novMillis = StatementExpenseParser.parseFlexibleDateMillis("10/11/2026")!!
        val oldEntries = listOf(
            LedgerEntry(
                id = "old_1",
                title = "Juice Club",
                entryType = EntryType.DEBIT_SELAVU.name,
                amountPaise = 3_700L,
                category = LedgerCategory.DINING.name,
                entryDateMillis = novMillis
            )
        )
        // User changed category post-upload to a new custom category "Juice & Snacks"
        val learnedMappings = mapOf(
            "juice club" to LearnedCategoryRule(
                baseCategory = LedgerCategory.OTHER,
                customCategoryName = "Juice & Snacks"
            )
        )
        val csv = """
            Date,Narration,Debit,Credit
            05/12/2026,UPI/DR/7001/JUICE CLUB SRINIVASAN/juice@okaxis,37.00,
        """.trimIndent()

        val parsed = StatementExpenseParser.parseTextContent(csv, "dec_gpay.csv")
        val smart = StatementExpenseParser.applySmartCategoriesFromHistory(parsed, oldEntries, learnedMappings)

        val item = smart.transactions.single()
        assertEquals("Juice & Snacks", item.effectiveCategoryLabel)
        assertTrue(item.learnedFromPast)
    }

    @Test
    fun parsesExactDateAndTimeAcrossFormatsWithoutDroppingTime() {
        // 1. Narrow no-break space + dot time separator + PM
        val gpayDt = StatementExpenseParser.parseDateTimeWithMeta("01 Nov, 2026 09.42\u202FPM")
        assertNotNull(gpayDt)
        assertTrue(gpayDt!!.hasExplicitTime)
        Calendar.getInstance().apply {
            timeInMillis = gpayDt.millis
            assertEquals(2026, get(Calendar.YEAR))
            assertEquals(Calendar.NOVEMBER, get(Calendar.MONTH))
            assertEquals(1, get(Calendar.DAY_OF_MONTH))
            assertEquals(21, get(Calendar.HOUR_OF_DAY))
            assertEquals(42, get(Calendar.MINUTE))
        }

        // 2. 24-hour date+time must NOT truncate to midnight
        val bankDt = StatementExpenseParser.parseDateTimeWithMeta("15/12/2026 14:32:10")
        assertNotNull(bankDt)
        assertTrue(bankDt!!.hasExplicitTime)
        Calendar.getInstance().apply {
            timeInMillis = bankDt.millis
            assertEquals(14, get(Calendar.HOUR_OF_DAY))
            assertEquals(32, get(Calendar.MINUTE))
            assertEquals(10, get(Calendar.SECOND))
        }

        // 3. Date-only pins to 12:00 PM local noon with hasExplicitTime == false
        val dateOnly = StatementExpenseParser.parseDateTimeWithMeta("15/12/2026")
        assertNotNull(dateOnly)
        assertFalse(dateOnly!!.hasExplicitTime)
        Calendar.getInstance().apply {
            timeInMillis = dateOnly.millis
            assertEquals(12, get(Calendar.HOUR_OF_DAY))
            assertEquals(0, get(Calendar.MINUTE))
        }

        // 4. ISO-8601 with +05:30 offset equals exact same instant as UTC equivalent (09:02:10Z)
        val isoOffset = StatementExpenseParser.parseDateTimeWithMeta("2026-12-15T14:32:10+05:30")
        val isoUtc = StatementExpenseParser.parseDateTimeWithMeta("2026-12-15T09:02:10Z")
        assertNotNull(isoOffset)
        assertNotNull(isoUtc)
        assertTrue(isoOffset!!.hasExplicitTime)
        assertEquals(isoUtc!!.millis, isoOffset.millis)

        // 5. Excel serial with fractional time (0.75 == 18:00:00) vs whole day (12:00:00)
        val excelWithTime = StatementExpenseParser.parseDateTimeWithMeta("45658.75")
        assertNotNull(excelWithTime)
        assertTrue(excelWithTime!!.hasExplicitTime)
        Calendar.getInstance().apply {
            timeInMillis = excelWithTime.millis
            assertEquals(18, get(Calendar.HOUR_OF_DAY))
            assertEquals(0, get(Calendar.MINUTE))
        }
        val excelDateOnly = StatementExpenseParser.parseDateTimeWithMeta("45658")
        assertNotNull(excelDateOnly)
        assertFalse(excelDateOnly!!.hasExplicitTime)
        Calendar.getInstance().apply {
            timeInMillis = excelDateOnly.millis
            assertEquals(12, get(Calendar.HOUR_OF_DAY))
        }

        // 6. CSV with separate Time column
        val csvWithTime = """
            Date,Time,Narration,Debit,Credit
            05/12/2026,08:15 PM,Swiggy Food Order,420.00,
        """.trimIndent()
        val csvSummary = StatementExpenseParser.parseTextContent(csvWithTime, "bank_time.csv")
        val csvItem = csvSummary.transactions.single()
        assertTrue(csvItem.hasExplicitTime)
        assertEquals("05 Dec 2026, 08:15 PM", csvItem.dateLabel)

        // 7. Bank PDF row with leading date and time
        val bankPdfText = """
            12/12/2026 07:45 AM UPI/DR/99911122/APOLLO/apollo@okicici 250.00 10000.00
        """.trimIndent()
        val bankPdfSummary = StatementExpenseParser.parseFreeformText(bankPdfText, StatementSource.BANK_PDF, "hdfc.pdf")
        val bankItem = bankPdfSummary.transactions.single()
        assertTrue(bankItem.hasExplicitTime)
        assertEquals("12 Dec 2026, 07:45 AM", bankItem.dateLabel)

        // 8. Official GPay PDF row with narrow no-break space
        val gpayPdfText = """
            01 Nov, 2026 Paid to Chai Point ₹37
            09:42${'\u202F'}PM
            UPI transaction ID: 612345678901
            Paid by HDFC Bank 1234
        """.trimIndent()
        val gpaySummary = StatementExpenseParser.parseFreeformText(gpayPdfText, StatementSource.BANK_PDF, "gpay.pdf")
        val gpayItem = gpaySummary.transactions.single()
        assertTrue(gpayItem.hasExplicitTime)
        assertEquals("01 Nov 2026, 09:42 PM", gpayItem.dateLabel)

        // 9. Receipt OCR draft preserves printed date & time
        val receiptOcr = """
            Saravana Bhavan
            Date: 10/11/2026 Time: 01:25 PM
            Grand Total: ₹340.00
        """.trimIndent()
        val draft = ScanExpenseParser.parseReceiptOcrText(receiptOcr)
        assertNotNull(draft.entryDateMillis)
        Calendar.getInstance().apply {
            timeInMillis = draft.entryDateMillis!!
            assertEquals(2026, get(Calendar.YEAR))
            assertEquals(Calendar.NOVEMBER, get(Calendar.MONTH))
            assertEquals(10, get(Calendar.DAY_OF_MONTH))
            assertEquals(13, get(Calendar.HOUR_OF_DAY))
            assertEquals(25, get(Calendar.MINUTE))
        }
        // Keep TimeZone imported usage clean if needed
        assertNotNull(TimeZone.getDefault())
    }
}
