package com.example

import com.example.data.BillFrequency
import com.example.data.ExcelWorkbookExporter
import com.example.data.LedgerCategory
import com.example.data.StatementExporter
import com.example.domain.RecurringBillImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RecurringBillImporterTest {

    @Test
    fun roundTripGeneratedExcelTemplateParsesAllSixRows() {
        val baos = ByteArrayOutputStream()
        ExcelWorkbookExporter.writeRecurringImportTemplateToStream(baos)
        val xlsxBytes = baos.toByteArray()
        assertTrue("Generated xlsx should be non-empty", xlsxBytes.size > 500)

        val rows = RecurringBillImporter.parseBytes(xlsxBytes)
        assertEquals(6, rows.size)

        assertEquals("Daily Newspaper", rows[0].title)
        assertEquals(30000L, rows[0].budgetPaise)
        assertEquals(BillFrequency.DAILY, rows[0].frequency)
        assertEquals(1, rows[0].dueDay)

        assertEquals("Milk Delivery", rows[1].title)
        assertEquals(42000L, rows[1].budgetPaise)
        assertEquals(BillFrequency.WEEKLY, rows[1].frequency)
        assertEquals(7, rows[1].dueDay) // Sun
        assertEquals(LedgerCategory.GROCERIES, rows[1].category)

        assertEquals("ACT Fibernet", rows[4].title)
        assertEquals(117900L, rows[4].budgetPaise)
        assertEquals(BillFrequency.MONTHLY, rows[4].frequency)
        assertEquals(15, rows[4].dueDay)
        assertEquals("actfibernet@icici", rows[4].payeeUpiId)
    }

    @Test
    fun roundTripGeneratedCsvTemplateParsesAllSixRows() {
        val csv = StatementExporter.buildRecurringTemplateCsv()
        val rows = RecurringBillImporter.parseBytes(csv.toByteArray(Charsets.UTF_8))
        assertEquals(6, rows.size)
        assertEquals("Daily Newspaper", rows[0].title)
        assertEquals(30000L, rows[0].budgetPaise)
        assertEquals("Electricity EB Bill", rows[5].title)
        assertEquals(185000L, rows[5].budgetPaise)
    }

    @Test
    fun parsesExcelEditedSharedStringsFloatsScientificAndSheet2() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="8" uniqueCount="8">
                  <si><t>Description</t></si>
                  <si><t>Monthly Amount</t></si>
                  <si><t>Frequency</t></si>
                  <si><t>Due Day</t></si>
                  <si><t>Chicken</t><rPh sb="0" eb="1"><t>IGNORE_ME</t></rPh></si>
                  <si><t>Weekly</t></si>
                  <si><t>Sun</t></si>
                  <si><t>House Rent</t></si>
                </sst>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zos.closeEntry()

            // Sheet 1 is an empty instructions tab (should auto-fallback to Sheet 2!)
            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1"><c r="A1" t="inlineStr"><is><t>Instructions Sheet</t></is></c></row>
                  </sheetData>
                </worksheet>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zos.closeEntry()

            // Sheet 2 has real rows with IEEE-754 float artifact + scientific notation + formula
            zos.putNextEntry(ZipEntry("xl/worksheets/sheet2.xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1">
                      <c r="A1" t="s"><v>0</v></c>
                      <c r="B1" t="s"><v>1</v></c>
                      <c r="C1" t="s"><v>2</v></c>
                      <c r="D1" t="s"><v>3</v></c>
                    </row>
                    <row r="2">
                      <c r="A2" t="s"><v>4</v></c>
                      <c r="B2"><v>420.00000000000006</v></c>
                      <c r="C2" t="s"><v>5</v></c>
                      <c r="D2" t="s"><v>6</v></c>
                    </row>
                    <row r="3">
                      <c r="A3" t="s"><v>7</v></c>
                      <c r="B3"><f>9000*2</f><v>1.8E4</v></c>
                      <c r="C3" t="inlineStr"><is><t>Monthly</t></is></c>
                      <c r="D3"><v>5.0</v></c>
                    </row>
                  </sheetData>
                </worksheet>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zos.closeEntry()
        }

        val rows = RecurringBillImporter.parseBytes(baos.toByteArray())
        assertEquals(2, rows.size)
        assertEquals("Chicken", rows[0].title)
        assertEquals(42000L, rows[0].budgetPaise)
        assertEquals(BillFrequency.WEEKLY, rows[0].frequency)
        assertEquals(7, rows[0].dueDay)

        assertEquals("House Rent", rows[1].title)
        assertEquals(1800000L, rows[1].budgetPaise)
        assertEquals(BillFrequency.MONTHLY, rows[1].frequency)
        assertEquals(5, rows[1].dueDay)
    }

    @Test
    fun parsesCsvWithBomSerialNumbersAndRupeeSlashDash() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val body = """
            1, Milk Delivery, Rs. 450/-, Weekly, Sun, Groceries
            2, Broadband, ₹1,199.50, Monthly, 10, Broadband
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val rows = RecurringBillImporter.parseBytes(bom + body)
        assertEquals(2, rows.size)
        assertEquals("Milk Delivery", rows[0].title)
        assertEquals(45000L, rows[0].budgetPaise)
        assertEquals("Broadband", rows[1].title)
        assertEquals(119950L, rows[1].budgetPaise)
    }

    @Test
    fun parsesMultiWeekdaySchedulesFromCsvAndNotepad() {
        val text = """
            Chicken, 900, Weekly, "Mon, Wed, Sat", Groceries
            Gym Trainer, 1500, Weekly, Mon Wed Sat, Other
            Fresh Veggies, 600, Weekly, Mon/Wed/Sat, Groceries
            Tea Snacks 250 weekly tue thu sat Dining
        """.trimIndent()
        val rows = RecurringBillImporter.parsePlainTextOrCsv(text)
        assertEquals(4, rows.size)

        assertEquals(listOf(1, 3, 6), rows[0].weeklyDays)
        assertEquals(1, rows[0].dueDay)
        assertEquals(BillFrequency.WEEKLY, rows[0].frequency)

        assertEquals(listOf(1, 3, 6), rows[1].weeklyDays)
        assertEquals(listOf(1, 3, 6), rows[2].weeklyDays)
        assertEquals(listOf(2, 4, 6), rows[3].weeklyDays)
    }

    @Test
    fun evaluatesMultiWeekdayWeeklyScheduleAcrossWeek() {
        val monWedSat = listOf(1, 3, 6)
        assertEquals("Mon, Wed, Sat", BillFrequency.formatWeeklyDaysLabel(monWedSat))

        // On Monday, nothing paid yet -> Due Today (Mon)
        val monUnpaid = BillFrequency.evaluateWeeklySchedule(monWedSat, todayWeekday = 1, currentWeekKey = "2026-W51", lastPaidMonthKey = null)
        assertEquals(1, monUnpaid.targetWeekday)
        assertEquals(0, monUnpaid.daysDelta)
        assertEquals("2026-W51-1", monUnpaid.activeCycleKey)
        assertEquals(false, monUnpaid.isAllPaidThisWeek)

        // After paying Monday ("2026-W51-1"), on Tuesday -> Due in 1d (Wed), not overdue
        val tueAfterMonPaid = BillFrequency.evaluateWeeklySchedule(monWedSat, todayWeekday = 2, currentWeekKey = "2026-W51", lastPaidMonthKey = "2026-W51-1")
        assertEquals(3, tueAfterMonPaid.targetWeekday)
        assertEquals(1, tueAfterMonPaid.daysDelta)
        assertEquals("2026-W51-3", tueAfterMonPaid.activeCycleKey)
        assertEquals(false, tueAfterMonPaid.isAllPaidThisWeek)

        // On Thursday without paying Wed -> Overdue 1d (Wed)
        val thuMissedWed = BillFrequency.evaluateWeeklySchedule(monWedSat, todayWeekday = 4, currentWeekKey = "2026-W51", lastPaidMonthKey = "2026-W51-1")
        assertEquals(3, thuMissedWed.targetWeekday)
        assertEquals(-1, thuMissedWed.daysDelta)

        // After paying Saturday ("2026-W51-6") -> All paid for the week
        val satAllPaid = BillFrequency.evaluateWeeklySchedule(monWedSat, todayWeekday = 6, currentWeekKey = "2026-W51", lastPaidMonthKey = "2026-W51-6")
        assertEquals(true, satAllPaid.isAllPaidThisWeek)
    }
}
