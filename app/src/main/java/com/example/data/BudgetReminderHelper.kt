package com.example.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CalendarContract
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.ContraPaiseEngine
import com.example.viewmodel.CategoryBudgetProgress
import java.util.Calendar

data class DueReminderItem(
    val id: String,
    val title: String,
    val isBudget: Boolean,
    val amountPaise: Long,
    val dueDayOfMonth: Int,
    val reminderDaysBefore: Int,
    val daysUntilDue: Int,
    val scheduleText: String,
    val sourceBudget: MonthlyBudget? = null,
    val sourceBill: RecurringBill? = null
) {
    val isOverdue: Boolean get() = daysUntilDue < 0
    val isDueToday: Boolean get() = daysUntilDue == 0
}

/**
 * Play-Policy-compliant due-date reminder engine for budgeted items & recurring bills.
 * Supports:
 *  - In-app due/upcoming reminder cards (overdue, due today, or within user's N-days-before window)
 *  - Local Android notification alerts (runtime POST_NOTIFICATIONS on API 33+, zero exact-alarm perms)
 *  - Zero-permission native Calendar event reminders via CalendarContract.Events.CONTENT_URI
 */
object BudgetReminderHelper {

    private const val CHANNEL_ID = "contrapay_due_reminders"
    private const val NOTIFICATION_ID = 4201

    private val MONTH_KEY_REGEX = Regex("^(\\d{4})-(\\d{2})$")

    /**
     * Exact calendar day delta from [todayCalendar] to the due date inside [targetMonthKey] (YYYY-MM).
     * Positive = due in the future, 0 = due today, negative = overdue.
     * Example: today 2026-12-31 and target 2027-01 Day 1 => +1 (NOT -30).
     */
    fun daysUntilMonthlyDue(
        targetMonthKey: String,
        dueDayOfMonth: Int,
        todayCalendar: Calendar = Calendar.getInstance()
    ): Int {
        val today = (todayCalendar.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val match = MONTH_KEY_REGEX.matchEntire(targetMonthKey.trim())
        val dueYear = match?.groupValues?.get(1)?.toIntOrNull() ?: today.get(Calendar.YEAR)
        val dueMonthZeroBased = (match?.groupValues?.get(2)?.toIntOrNull()?.minus(1))
            ?.takeIf { it in 0..11 } ?: today.get(Calendar.MONTH)
        val dueCal = Calendar.getInstance(today.timeZone).apply {
            clear()
            set(Calendar.YEAR, dueYear)
            set(Calendar.MONTH, dueMonthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
            val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
            set(Calendar.DAY_OF_MONTH, dueDayOfMonth.coerceIn(1, maxDay))
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val diffMillis = dueCal.timeInMillis - today.timeInMillis
        return kotlin.math.round(diffMillis / 86_400_000.0).toInt()
    }

    fun computeDueReminders(
        budgets: List<CategoryBudgetProgress>,
        bills: List<RecurringBill>,
        currentMonthKey: String,
        todayCalendar: Calendar = Calendar.getInstance()
    ): List<DueReminderItem> {
        val todayWeekday = run {
            when (todayCalendar.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> 1
                Calendar.TUESDAY -> 2
                Calendar.WEDNESDAY -> 3
                Calendar.THURSDAY -> 4
                Calendar.FRIDAY -> 5
                Calendar.SATURDAY -> 6
                else -> 7
            }
        }
        val currentWeekKey = BillFrequency.weekKeyForMillis(todayCalendar.timeInMillis)

        val reminders = mutableListOf<DueReminderItem>()

        // 1. Budget items with reminders enabled
        budgets.forEach { progress ->
            val b = progress.budget
            if (!b.reminderEnabled) return@forEach

            val isWeeklyBudget = b.budgetPeriodEnum == BudgetPeriod.WEEKLY
            val window = b.reminderDaysBefore.coerceIn(0, 14)

            if (isWeeklyBudget && b.effectiveWeeklyDays.isNotEmpty()) {
                if ((b.weekKey ?: currentWeekKey) != currentWeekKey) return@forEach
                val schedule = BillFrequency.evaluateWeeklySchedule(
                    weeklyDays = b.effectiveWeeklyDays,
                    todayWeekday = todayWeekday,
                    currentWeekKey = currentWeekKey,
                    lastPaidMonthKey = null,
                    fallbackDay = b.dueDayOfMonth ?: todayWeekday
                )
                val daysUntilDue = schedule.daysDelta
                if (daysUntilDue <= window) {
                    val dayName = BillFrequency.weekdayShortLabel(schedule.targetWeekday)
                    val fullDays = BillFrequency.formatWeeklyDaysLabel(b.effectiveWeeklyDays)
                    val scheduleText = when {
                        daysUntilDue < 0 -> "Overdue by ${-daysUntilDue}d ($dayName • $fullDays)"
                        daysUntilDue == 0 -> "Due Today ($dayName • $fullDays)"
                        else -> "Due in ${daysUntilDue}d ($dayName • $fullDays)"
                    }
                    reminders.add(
                        DueReminderItem(
                            id = "budget_${b.id}",
                            title = b.displayTitle,
                            isBudget = true,
                            amountPaise = progress.remainingPaise.coerceAtLeast(0L).takeIf { it > 0L } ?: b.limitPaise,
                            dueDayOfMonth = schedule.targetWeekday,
                            reminderDaysBefore = window,
                            daysUntilDue = daysUntilDue,
                            scheduleText = "$scheduleText • Weekly Budget",
                            sourceBudget = b
                        )
                    )
                }
                return@forEach
            }

            val dueDay = b.dueDayOfMonth ?: return@forEach
            val targetMonth = if (b.budgetPeriodEnum == BudgetPeriod.MONTHLY && b.monthKey.isNotBlank()) {
                b.monthKey
            } else {
                currentMonthKey
            }
            if (b.budgetPeriodEnum == BudgetPeriod.MONTHLY && targetMonth < currentMonthKey) {
                return@forEach
            }
            val daysUntilDue = daysUntilMonthlyDue(targetMonth, dueDay, todayCalendar)
            // Future-month budgets can only remind as upcoming (never overdue)
            if (b.budgetPeriodEnum == BudgetPeriod.MONTHLY && targetMonth > currentMonthKey && daysUntilDue < 0) {
                return@forEach
            }

            if (daysUntilDue <= window) {
                val monthSuffix = if (targetMonth != currentMonthKey) " • $targetMonth" else ""
                val scheduleText = when {
                    daysUntilDue < 0 -> "Overdue by ${-daysUntilDue}d (Due Day $dueDay$monthSuffix)"
                    daysUntilDue == 0 -> "Due Today (Day $dueDay$monthSuffix)"
                    else -> "Due in ${daysUntilDue}d (Day $dueDay$monthSuffix)"
                }
                reminders.add(
                    DueReminderItem(
                        id = "budget_${b.id}",
                        title = b.displayTitle,
                        isBudget = true,
                        amountPaise = progress.remainingPaise.coerceAtLeast(0L).takeIf { it > 0L } ?: b.limitPaise,
                        dueDayOfMonth = dueDay,
                        reminderDaysBefore = window,
                        daysUntilDue = daysUntilDue,
                        scheduleText = "$scheduleText • Budget",
                        sourceBudget = b
                    )
                )
            }
        }

        // 2. Recurring bills with reminders enabled (and not yet paid for their target cycle)
        bills.forEach { bill ->
            if (!bill.active || !bill.reminderEnabled) return@forEach
            if (bill.frequencyEnum == BillFrequency.DAILY) return@forEach

            val billMonthKey = bill.effectiveMonthKey(currentMonthKey)
            val isWeekly = bill.frequencyEnum == BillFrequency.WEEKLY
            val window = bill.reminderDaysBefore.coerceIn(0, 14)

            if (isWeekly) {
                // Skip weekly reminders scoped strictly to future or past months
                if (billMonthKey != currentMonthKey) return@forEach
                val schedule = BillFrequency.evaluateWeeklySchedule(
                    weeklyDays = bill.effectiveWeeklyDays,
                    todayWeekday = todayWeekday,
                    currentWeekKey = currentWeekKey,
                    lastPaidMonthKey = bill.lastPaidMonthKey,
                    fallbackDay = bill.dueDayOfMonth
                )
                if (schedule.isAllPaidThisWeek) return@forEach
                val daysUntilDue = schedule.daysDelta
                if (daysUntilDue <= window) {
                    val targetName = BillFrequency.weekdayShortLabel(schedule.targetWeekday)
                    val multiSuffix = if (bill.effectiveWeeklyDays.size > 1) {
                        " • ${BillFrequency.formatWeeklyDaysLabel(bill.effectiveWeeklyDays)}"
                    } else ""
                    val dueDescriptor = "$targetName$multiSuffix"
                    val scheduleText = when {
                        daysUntilDue < 0 -> "Overdue by ${-daysUntilDue}d ($dueDescriptor)"
                        daysUntilDue == 0 -> "Due Today ($dueDescriptor)"
                        else -> "Due in ${daysUntilDue}d ($dueDescriptor)"
                    }
                    reminders.add(
                        DueReminderItem(
                            id = "bill_${bill.id}",
                            title = bill.title,
                            isBudget = false,
                            amountPaise = bill.amountPaise,
                            dueDayOfMonth = schedule.targetWeekday,
                            reminderDaysBefore = window,
                            daysUntilDue = daysUntilDue,
                            scheduleText = "$scheduleText • ${bill.frequencyEnum.displayName}",
                            sourceBill = bill
                        )
                    )
                }
            } else {
                if (billMonthKey < currentMonthKey) return@forEach
                if (bill.lastPaidMonthKey == billMonthKey) return@forEach
                val daysUntilDue = daysUntilMonthlyDue(billMonthKey, bill.dueDayOfMonth, todayCalendar)
                // Future-month bills can appear as upcoming within window, never overdue
                if (billMonthKey > currentMonthKey && daysUntilDue < 0) return@forEach
                if (daysUntilDue <= window) {
                    val monthSuffix = if (billMonthKey != currentMonthKey) " • $billMonthKey" else ""
                    val dueDescriptor = "Day ${bill.dueDayOfMonth}$monthSuffix"
                    val scheduleText = when {
                        daysUntilDue < 0 -> "Overdue by ${-daysUntilDue}d ($dueDescriptor)"
                        daysUntilDue == 0 -> "Due Today ($dueDescriptor)"
                        else -> "Due in ${daysUntilDue}d ($dueDescriptor)"
                    }
                    reminders.add(
                        DueReminderItem(
                            id = "bill_${bill.id}",
                            title = bill.title,
                            isBudget = false,
                            amountPaise = bill.amountPaise,
                            dueDayOfMonth = bill.dueDayOfMonth,
                            reminderDaysBefore = window,
                            daysUntilDue = daysUntilDue,
                            scheduleText = "$scheduleText • ${bill.frequencyEnum.displayName}",
                            sourceBill = bill
                        )
                    )
                }
            }
        }

        return reminders.sortedWith(compareBy<DueReminderItem> { it.daysUntilDue }.thenBy { it.title.lowercase() })
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun postReminderNotification(
        context: Context,
        title: String,
        body: String
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun postSummaryNotificationIfDue(context: Context, reminders: List<DueReminderItem>): Boolean {
        if (reminders.isEmpty()) return false
        val first = reminders.first()
        val title = if (reminders.size == 1) {
            "Payment Reminder: ${first.title}"
        } else {
            "${reminders.size} Budgeted Payments Due Soon"
        }
        val body = reminders.take(3).joinToString(" • ") { item ->
            "${item.title} (${ContraPaiseEngine.formatInr(item.amountPaise)}, ${item.scheduleText.substringBefore(" •")})"
        }
        return postReminderNotification(context, title, body)
    }

    /**
     * Zero-permission native Calendar event creation so the user receives OS-level calendar alarms
     * on or before the due date without requiring any Android calendar or exact-alarm permissions.
     */
    fun openCalendarReminderIntent(
        context: Context,
        title: String,
        amountPaise: Long,
        dueDayOfMonth: Int,
        reminderDaysBefore: Int,
        weeklyDays: List<Int> = emptyList(),
        targetMonthKey: String? = null
    ): Result<Unit> = runCatching {
        val now = Calendar.getInstance()
        val normalizedWeekly = weeklyDays.filter { it in 1..7 }.distinct().sorted()
        val target = if (normalizedWeekly.isNotEmpty()) {
            val todayOneToSeven = BillFrequency.todayWeekdayOneToSeven()
            val targetWeekday = normalizedWeekly.firstOrNull { it >= todayOneToSeven } ?: normalizedWeekly.first()
            val daysAhead = (targetWeekday - todayOneToSeven + 7) % 7
            Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, daysAhead)
                set(Calendar.HOUR_OF_DAY, 9)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (daysAhead == 0 && timeInMillis < now.timeInMillis - 60_000L) {
                    val nextDay = normalizedWeekly.firstOrNull { it > todayOneToSeven }
                    val nextAhead = if (nextDay != null) (nextDay - todayOneToSeven) else (normalizedWeekly.first() - todayOneToSeven + 7)
                    timeInMillis = now.timeInMillis
                    add(Calendar.DAY_OF_YEAR, nextAhead)
                    set(Calendar.HOUR_OF_DAY, 9)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
            }
        } else {
            Calendar.getInstance().apply {
                val monthMatch = targetMonthKey?.trim()?.let { MONTH_KEY_REGEX.matchEntire(it) }
                if (monthMatch != null) {
                    val year = monthMatch.groupValues[1].toIntOrNull() ?: get(Calendar.YEAR)
                    val monthZero = (monthMatch.groupValues[2].toIntOrNull()?.minus(1))
                        ?.takeIf { it in 0..11 } ?: get(Calendar.MONTH)
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, monthZero)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
                set(Calendar.DAY_OF_MONTH, dueDayOfMonth.coerceIn(1, maxDay))
                set(Calendar.HOUR_OF_DAY, 9)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                // Shift back by reminderDaysBefore if user wants advance reminder, or move to next month if passed
                add(Calendar.DAY_OF_YEAR, -reminderDaysBefore.coerceIn(0, 14))
                if (monthMatch == null && timeInMillis < now.timeInMillis - 60_000L) {
                    timeInMillis = now.timeInMillis
                    add(Calendar.MONTH, 1)
                    val nextMax = getActualMaximum(Calendar.DAY_OF_MONTH)
                    set(Calendar.DAY_OF_MONTH, dueDayOfMonth.coerceIn(1, nextMax))
                    set(Calendar.HOUR_OF_DAY, 9)
                    set(Calendar.MINUTE, 0)
                    add(Calendar.DAY_OF_YEAR, -reminderDaysBefore.coerceIn(0, 14))
                }
            }
        }
        val endMillis = target.timeInMillis + 30 * 60 * 1000L
        val description = if (normalizedWeekly.isNotEmpty()) {
            val daysLabel = BillFrequency.formatWeeklyDaysLabel(normalizedWeekly)
            "ContraPay weekly payment reminder (Every $daysLabel)."
        } else {
            "ContraPay budgeted payment reminder (Due Day $dueDayOfMonth • Reminder $reminderDaysBefore day(s) before)."
        }
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, "Pay $title (${ContraPaiseEngine.formatInr(amountPaise)})")
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            if (normalizedWeekly.isNotEmpty()) {
                val rruleDays = normalizedWeekly.joinToString(",") { day ->
                    when (day) {
                        1 -> "MO"
                        2 -> "TU"
                        3 -> "WE"
                        4 -> "TH"
                        5 -> "FR"
                        6 -> "SA"
                        else -> "SU"
                    }
                }
                putExtra(CalendarContract.Events.RRULE, "FREQ=WEEKLY;BYDAY=$rruleDays")
            }
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, target.timeInMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Budget & Bill Due Reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Alerts on or before due dates for budgeted items and recurring bills."
                }
                manager.createNotificationChannel(channel)
            }
        }
    }
}
