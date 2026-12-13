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

    fun computeDueReminders(
        budgets: List<CategoryBudgetProgress>,
        bills: List<RecurringBill>,
        currentMonthKey: String
    ): List<DueReminderItem> {
        val cal = Calendar.getInstance()
        val todayDay = cal.get(Calendar.DAY_OF_MONTH)
        val maxDayInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val todayWeekday = BillFrequency.todayWeekdayOneToSeven()
        val currentWeekKey = BillFrequency.currentWeekKey()

        val reminders = mutableListOf<DueReminderItem>()

        // 1. Budget items with reminders enabled
        budgets.forEach { progress ->
            val b = progress.budget
            val dueDay = b.dueDayOfMonth ?: return@forEach
            if (!b.reminderEnabled) return@forEach

            val isActivePeriod = when (b.budgetPeriodEnum) {
                BudgetPeriod.MONTHLY -> b.monthKey == currentMonthKey
                BudgetPeriod.WEEKLY -> (b.weekKey ?: currentWeekKey) == currentWeekKey
                BudgetPeriod.OCCASION -> true
            }
            if (!isActivePeriod) return@forEach

            val clampedDue = dueDay.coerceIn(1, maxDayInMonth)
            val daysUntilDue = clampedDue - todayDay
            val window = b.reminderDaysBefore.coerceIn(0, 14)

            if (daysUntilDue <= window) {
                val scheduleText = when {
                    daysUntilDue < 0 -> "Overdue by ${-daysUntilDue}d (Due Day $dueDay)"
                    daysUntilDue == 0 -> "Due Today (Day $dueDay)"
                    else -> "Due in ${daysUntilDue}d (Day $dueDay)"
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

        // 2. Recurring bills with reminders enabled (and not yet paid this cycle)
        bills.forEach { bill ->
            if (!bill.active || !bill.reminderEnabled) return@forEach
            if (bill.frequencyEnum == BillFrequency.DAILY) return@forEach

            val isWeekly = bill.frequencyEnum == BillFrequency.WEEKLY
            val activeCycleKey = if (isWeekly) currentWeekKey else currentMonthKey
            if (bill.lastPaidMonthKey == activeCycleKey) return@forEach

            val window = bill.reminderDaysBefore.coerceIn(0, 14)
            val daysUntilDue = if (isWeekly) {
                val dueWeekday = bill.dueDayOfMonth.coerceIn(1, 7)
                dueWeekday - todayWeekday
            } else {
                val clampedDue = bill.dueDayOfMonth.coerceIn(1, maxDayInMonth)
                clampedDue - todayDay
            }

            if (daysUntilDue <= window) {
                val dueDescriptor = if (isWeekly) {
                    BillFrequency.weekdayShortLabel(bill.dueDayOfMonth.coerceIn(1, 7))
                } else {
                    "Day ${bill.dueDayOfMonth}"
                }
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
        reminderDaysBefore: Int
    ): Result<Unit> = runCatching {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
            set(Calendar.DAY_OF_MONTH, dueDayOfMonth.coerceIn(1, maxDay))
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            // Shift back by reminderDaysBefore if user wants advance reminder, or move to next month if passed
            add(Calendar.DAY_OF_YEAR, -reminderDaysBefore.coerceIn(0, 14))
            if (timeInMillis < now.timeInMillis - 60_000L) {
                timeInMillis = now.timeInMillis
                add(Calendar.MONTH, 1)
                val nextMax = getActualMaximum(Calendar.DAY_OF_MONTH)
                set(Calendar.DAY_OF_MONTH, dueDayOfMonth.coerceIn(1, nextMax))
                set(Calendar.HOUR_OF_DAY, 9)
                set(Calendar.MINUTE, 0)
                add(Calendar.DAY_OF_YEAR, -reminderDaysBefore.coerceIn(0, 14))
            }
        }
        val endMillis = target.timeInMillis + 30 * 60 * 1000L
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, "Pay $title (${ContraPaiseEngine.formatInr(amountPaise)})")
            putExtra(
                CalendarContract.Events.DESCRIPTION,
                "ContraPay budgeted payment reminder (Due Day $dueDayOfMonth • Reminder $reminderDaysBefore day(s) before)."
            )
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
