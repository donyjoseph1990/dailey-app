package com.thornhill.dailey.sync

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.thornhill.dailey.MainActivity
import com.thornhill.dailey.data.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

object RecurringEngine {
    const val CHANNEL_ID = "dailey_recurring_bills"
    const val ACTION_CHECK_DUE = "com.thornhill.dailey.ACTION_CHECK_DUE"
    const val ACTION_MARK_PAID = "com.thornhill.dailey.ACTION_MARK_PAID"
    const val ACTION_DISMISS = "com.thornhill.dailey.ACTION_DISMISS"
    const val EXTRA_RULE_ID = "extra_rule_id"
    const val EXTRA_OPEN_RECURRING = "extra_open_recurring"
    private const val ALARM_REQ = 7701

    private fun notifId(ruleId: String): Int = 10000 + (ruleId.hashCode() and 0x7FFF)

    fun createChannel(context: Context) {
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CHANNEL_ID, "Monthly Bills & Chitty", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Monthly reminders for Chitty, EMI, and Loans after Salary credit"
        }
        mgr.createNotificationChannel(ch)
    }

    private fun canNotify(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    fun scheduleNextCheck(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, RecurringReceiver::class.java).apply { action = ACTION_CHECK_DUE }
        val pi = PendingIntent.getBroadcast(context, ALARM_REQ, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val today = LocalDate.now()
        val rules = RecurringDb(context).loadAll().filter { it.isActive && !isRuleCompleted(it, today) }
        val now = ZonedDateTime.now(ZoneId.systemDefault())
        val times = if (rules.isEmpty()) listOf(9 to 0) else rules.map { it.remindHour to it.remindMinute }.distinct()
        val nextZdt = times.map { (h, m) ->
            val cand = now.toLocalDate().atTime(h, m).atZone(now.zone)
            if (cand.isAfter(now.plusSeconds(15))) cand else cand.plusDays(1)
        }.minByOrNull { it.toInstant().toEpochMilli() } ?: now.plusDays(1)
        val triggerMs = nextZdt.toInstant().toEpochMilli()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            }
        }
    }

    fun pendingDueRules(context: Context): List<Pair<RecurringRule, TransactionItem?>> {
        val data = DaileyDb(context).loadAll()
        val today = LocalDate.now()
        return RecurringDb(context).loadAll().mapNotNull { rule ->
            val (state, salary) = evaluateRuleStatus(rule, data, today)
            if (state == RuleState.DUE) rule to salary else null
        }
    }

    fun checkAndNotifyDueRules(context: Context) {
        createChannel(context)
        val recDb = RecurringDb(context)
        val data = DaileyDb(context).loadAll()
        val today = LocalDate.now()
        val todayStr = today.toString()
        val now = ZonedDateTime.now()
        recDb.loadAll().forEach { rule ->
            val (state, _) = evaluateRuleStatus(rule, data, today)
            val timeReached = now.hour > rule.remindHour || (now.hour == rule.remindHour && now.minute >= rule.remindMinute)
            if (state == RuleState.DUE && rule.lastNotifiedDate != todayStr && (timeReached || rule.startPeriod == YearMonth.from(today).toString())) {
                postDueNotification(context, rule, data.currencies)
                recDb.upsertRule(rule.copy(lastNotifiedDate = todayStr, updatedAt = nowIso()))
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun postDueNotification(context: Context, rule: RecurringRule, currencies: List<CurrencyItem>) {
        if (!canNotify(context)) return
        val nid = notifId(rule.id)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_RECURRING, true)
        }
        val openPi = PendingIntent.getActivity(context, nid, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val paidPi = PendingIntent.getBroadcast(
            context, nid + 1,
            Intent(context, RecurringReceiver::class.java).apply { action = ACTION_MARK_PAID; putExtra(EXTRA_RULE_ID, rule.id) },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val noPi = PendingIntent.getBroadcast(
            context, nid + 2,
            Intent(context, RecurringReceiver::class.java).apply { action = ACTION_DISMISS; putExtra(EXTRA_RULE_ID, rule.id) },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val bankPart = rule.targetBank?.trim()?.takeIf { it.isNotBlank() }?.let { " · → $it" } ?: ""
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("${rule.title} · ${fmtMoney(rule.amount, rule.currencyCode, currencies)}")
            .setContentText("Due: ${nextDueDateLabel(rule)}$bankPart · Paid?")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(0, "Yes, Paid", paidPi)
            .addAction(0, "No / Later", noPi)
            .build()
        NotificationManagerCompat.from(context).notify(nid, notif)
    }

    @SuppressLint("MissingPermission")
    fun markRulePaid(context: Context, ruleId: String, showConfirmationNotif: Boolean = false): Boolean {
        val recDb = RecurringDb(context)
        val rule = recDb.findById(ruleId) ?: return false
        val today = LocalDate.now()
        val curPeriod = YearMonth.from(today).toString()
        if (rule.lastPaidPeriod == curPeriod) return false
        val daileyDb = DaileyDb(context)
        val data = daileyDb.loadAll()
        val salaryPool = findQualifyingSalary(rule, data, today)
        val monthName = today.month.getDisplayName(TextStyle.FULL, Locale.US)
        val bankPart = rule.targetBank?.trim()?.takeIf { it.isNotBlank() }?.let { " · → $it" } ?: ""
        val autoNote = "${rule.title} $monthName$bankPart"

        val tx = TransactionItem(
            id = UUID.randomUUID().toString(),
            txType = "expense",
            accountId = rule.accountId,
            categoryId = rule.categoryId,
            sourcePoolId = salaryPool?.takeIf { it.currencyCode == rule.currencyCode }?.id,
            amount = rule.amount,
            currencyCode = rule.currencyCode,
            title = rule.title,
            note = autoNote,
            txAt = nowIso(),
            updatedAt = nowIso(),
            isDirty = true
        )
        daileyDb.upsertTransaction(tx, markDirty = true)
        recDb.upsertRule(rule.copy(lastPaidPeriod = curPeriod, lastNotifiedDate = today.toString(), updatedAt = nowIso()))
        NotificationManagerCompat.from(context).cancel(notifId(rule.id))

        if (showConfirmationNotif && canNotify(context)) {
            createChannel(context)
            val amtText = fmtMoney(rule.amount, rule.currencyCode, data.currencies)
            val conf = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Paid: ${rule.title}")
                .setContentText("$amtText$bankPart added to History")
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(notifId(rule.id) + 5000, conf)
        }
        return true
    }

    fun dismissRuleToday(context: Context, ruleId: String) {
        val recDb = RecurringDb(context)
        recDb.findById(ruleId)?.let {
            recDb.upsertRule(it.copy(lastNotifiedDate = LocalDate.now().toString(), updatedAt = nowIso()))
        }
        NotificationManagerCompat.from(context).cancel(notifId(ruleId))
    }
}
