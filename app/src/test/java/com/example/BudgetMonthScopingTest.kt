package com.example

import com.example.data.BillFrequency
import com.example.data.BudgetPeriod
import com.example.data.BudgetReminderHelper
import com.example.data.LedgerCategory
import com.example.data.MonthlyBudget
import com.example.data.RecurringBill
import com.example.viewmodel.CategoryBudgetProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class BudgetMonthScopingTest {

    private fun calOf(year: Int, monthOneBased: Int, day: Int): Calendar {
        return Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthOneBased - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    @Test
    fun daysUntilMonthlyDueHandlesMonthRolloverWithoutFalseOverdue() {
        val dec31 = calOf(2026, 12, 31)

        // Jan 1, 2027 evaluated on Dec 31, 2026 must be +1 (Due Tomorrow), NOT -30 (Overdue 30d)
        assertEquals(1, BudgetReminderHelper.daysUntilMonthlyDue("2027-01", 1, dec31))

        // Dec 1, 2026 evaluated on Dec 31, 2026 is legitimately -30
        assertEquals(-30, BudgetReminderHelper.daysUntilMonthlyDue("2026-12", 1, dec31))

        // Dec 31, 2026 evaluated on Dec 31, 2026 is 0 (Due Today)
        assertEquals(0, BudgetReminderHelper.daysUntilMonthlyDue("2026-12", 31, dec31))

        // Feb 31, 2027 clamps to Feb 28, 2027 => 31 (Jan) + 28 (Feb) = 59 days ahead
        assertEquals(59, BudgetReminderHelper.daysUntilMonthlyDue("2027-02", 31, dec31))
    }

    @Test
    fun recurringBillsAreStrictlyScopedToTheirMonthKey() {
        val decBill = RecurringBill(
            id = "bill_dec_grt",
            title = "GRT",
            amountPaise = 700_000L,
            dueDayOfMonth = 1,
            frequency = BillFrequency.MONTHLY.name,
            monthKey = "2026-12"
        )
        val janBill = RecurringBill(
            id = "bill_jan_grt",
            title = "GRT",
            amountPaise = 700_000L,
            dueDayOfMonth = 1,
            frequency = BillFrequency.MONTHLY.name,
            monthKey = "2027-01"
        )
        val legacyUnscopedBill = RecurringBill(
            id = "bill_legacy",
            title = "Legacy Electricity",
            amountPaise = 150_000L,
            dueDayOfMonth = 5,
            frequency = BillFrequency.MONTHLY.name,
            monthKey = null
        )

        val currentMonthKey = "2026-12"
        val decVisible = listOf(decBill, janBill, legacyUnscopedBill)
            .filter { it.belongsToMonth("2026-12", currentMonthKey) }
            .map { it.id }
        val janVisible = listOf(decBill, janBill, legacyUnscopedBill)
            .filter { it.belongsToMonth("2027-01", currentMonthKey) }
            .map { it.id }

        assertEquals(listOf("bill_dec_grt", "bill_legacy"), decVisible)
        assertEquals(listOf("bill_jan_grt"), janVisible)

        // Simulating delete in Dec leaves Jan intact
        val remainingAfterDecDelete = listOf(decBill, janBill).filterNot { it.id == decBill.id }
        assertTrue(remainingAfterDecDelete.any { it.id == "bill_jan_grt" && it.belongsToMonth("2027-01", currentMonthKey) })
        assertFalse(remainingAfterDecDelete.any { it.belongsToMonth("2026-12", currentMonthKey) })
    }

    @Test
    fun computeDueRemindersDoesNotMarkFutureMonthBillsOrBudgetsOverdue() {
        val dec31 = calOf(2026, 12, 31)
        val currentMonthKey = "2026-12"

        val janSoonBill = RecurringBill(
            id = "jan_grt",
            title = "GRT",
            amountPaise = 700_000L,
            dueDayOfMonth = 1,
            frequency = BillFrequency.MONTHLY.name,
            monthKey = "2027-01",
            active = true,
            reminderEnabled = true,
            reminderDaysBefore = 2
        )
        val janLaterBill = RecurringBill(
            id = "jan_rent",
            title = "House Rent",
            amountPaise = 1_800_000L,
            dueDayOfMonth = 15,
            frequency = BillFrequency.MONTHLY.name,
            monthKey = "2027-01",
            active = true,
            reminderEnabled = true,
            reminderDaysBefore = 2
        )
        val janWeeklyBill = RecurringBill(
            id = "jan_milk",
            title = "Milk Delivery",
            amountPaise = 42_000L,
            dueDayOfMonth = 1,
            weeklyDays = listOf(1, 3, 5),
            frequency = BillFrequency.WEEKLY.name,
            monthKey = "2027-01",
            active = true,
            reminderEnabled = true,
            reminderDaysBefore = 2
        )
        val decOverdueBill = RecurringBill(
            id = "dec_tuition",
            title = "Tuition",
            amountPaise = 520_000L,
            dueDayOfMonth = 1,
            frequency = BillFrequency.MONTHLY.name,
            monthKey = "2026-12",
            active = true,
            reminderEnabled = true,
            reminderDaysBefore = 2
        )
        val janBudget = CategoryBudgetProgress(
            budget = MonthlyBudget(
                id = "b_jan_1",
                title = "Salary Plan",
                category = LedgerCategory.GROCERIES.name,
                limitPaise = 13_000_000L,
                monthKey = "2027-01",
                budgetPeriod = BudgetPeriod.MONTHLY.name,
                dueDayOfMonth = 1,
                reminderEnabled = true,
                reminderDaysBefore = 2
            ),
            spentPaise = 0L
        )

        val reminders = BudgetReminderHelper.computeDueReminders(
            budgets = listOf(janBudget),
            bills = listOf(janSoonBill, janLaterBill, janWeeklyBill, decOverdueBill),
            currentMonthKey = currentMonthKey,
            todayCalendar = dec31
        )

        val grtRem = reminders.first { it.id == "bill_jan_grt" }
        assertEquals(1, grtRem.daysUntilDue)
        assertFalse(grtRem.isOverdue)
        assertTrue(grtRem.scheduleText.contains("2027-01"))

        val budgetRem = reminders.first { it.id == "budget_b_jan_1" }
        assertEquals(1, budgetRem.daysUntilDue)
        assertFalse(budgetRem.isOverdue)
        assertTrue(budgetRem.scheduleText.contains("2027-01"))

        val tuitionRem = reminders.first { it.id == "bill_dec_tuition" }
        assertEquals(-30, tuitionRem.daysUntilDue)
        assertTrue(tuitionRem.isOverdue)

        // Future mid-month bill & future weekly bill must not alert on Dec 31
        assertFalse(reminders.any { it.id == "bill_jan_rent" })
        assertFalse(reminders.any { it.id == "bill_jan_milk" })
    }
}
