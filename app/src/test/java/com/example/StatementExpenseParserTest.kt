package com.example

import com.example.data.EntryType
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import com.example.domain.PdfTextExtractionResult
import com.example.domain.StatementAnalysisSummary
import com.example.domain.StatementExpenseParser
import com.example.domain.StatementPdfAndFileReader
import com.example.domain.StatementSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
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
}
