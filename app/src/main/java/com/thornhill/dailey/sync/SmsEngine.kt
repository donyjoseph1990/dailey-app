package com.thornhill.dailey.sync

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.thornhill.dailey.MainActivity
import com.thornhill.dailey.data.*
import java.util.Locale
import java.util.UUID

object SmsEngine {
    const val CHANNEL_ID = "dailey_sms_alerts"
    const val ACTION_SMS_IGNORE = "com.thornhill.dailey.ACTION_SMS_IGNORE"
    const val ACTION_SMS_PARSED = "com.thornhill.dailey.ACTION_SMS_PARSED"
    const val EXTRA_OPEN_SMS = "extra_open_sms"
    const val EXTRA_SMS_ID = "extra_sms_id"

    private fun notifId(smsId: String): Int = 20000 + (smsId.hashCode() and 0x7FFF)

    fun createChannel(context: Context) {
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CHANNEL_ID, "Bank SMS Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Confirm detected bank debit/credit SMS as Expense or Income"
        }
        mgr.createNotificationChannel(ch)
    }

    fun hasReceivePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasReadPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    private fun canNotify(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    fun matchAccount(item: PendingSmsTx, accounts: List<AccountItem>): AccountItem? {
        val active = accounts.filter { !it.isDeleted }
        if (active.isEmpty()) return null
        val sameCur = active.filter { it.currencyCode.equals(item.currencyCode, true) }
        val pool = if (sameCur.isNotEmpty()) sameCur else active
        val digits = item.accountMask?.filter { it.isDigit() }
        if (!digits.isNullOrBlank()) {
            pool.firstOrNull { it.name.contains(digits) }?.let { return it }
        }
        val bankWords = item.bankName.lowercase(Locale.US).split(" ").filter { it.length >= 3 && it != "bank" }
        if (bankWords.isNotEmpty()) {
            pool.firstOrNull { acc -> bankWords.any { acc.name.lowercase(Locale.US).contains(it) } }?.let { return it }
        }
        return pool.firstOrNull { it.groupType == "bank" }
            ?: pool.firstOrNull { it.groupType == "card" }
            ?: pool.firstOrNull { it.groupType == "wallet" }
            ?: pool.firstOrNull()
    }

    fun suggestCategoryId(item: PendingSmsTx, txType: String, categories: List<CategoryItem>): String? {
        val active = categories.filter { !it.isDeleted && it.type == txType }
        if (active.isEmpty()) return null
        val hay = "${item.merchant.orEmpty()} ${item.rawBody}".lowercase(Locale.US)
        if (txType == "income") {
            return when {
                hay.contains("salary") || hay.contains("راتب") -> active.firstOrNull { it.slug == "inc-salary" || it.name.contains("salary", true) }?.id
                hay.contains("refund") || hay.contains("cashback") || hay.contains("استرداد") -> active.firstOrNull { it.slug == "inc-refund" || it.name.contains("refund", true) }?.id
                else -> null
            }
        }
        return when {
            hay.contains("emi") || hay.contains("loan") || hay.contains("bajaj") || hay.contains("moneyview") ->
                active.firstOrNull { it.slug == "exp-debt" || it.name.contains("emi", true) }?.id
            hay.contains("fuel") || hay.contains("petrol") || hay.contains("aldrees") || hay.contains("sasco") ->
                active.firstOrNull { it.slug == "exp-trans-fuel" || it.name.contains("fuel", true) }?.id
            hay.contains("pharmacy") || hay.contains("clinic") || hay.contains("hospital") || hay.contains("nahdi") ->
                active.firstOrNull { it.slug == "exp-hlth-med" || it.name.contains("medicine", true) }?.id
            hay.contains("electric") || hay.contains("kahraba") || hay.contains("sec ") ->
                active.firstOrNull { it.slug == "exp-bills-elec" || it.name.contains("electricity", true) }?.id
            else -> null
        }
    }

    fun handleIncomingSms(context: Context, sender: String, body: String, timestampMs: Long): Boolean {
        val session = SessionStore(context)
        if (!session.isLoggedIn() || !session.smsAutoDetectEnabled) return false
        val parsed = SmsParser.parse(sender, body, timestampMs) ?: return false
        val data = DaileyDb(context).loadAll()
        val matched = matchAccount(parsed, data.accounts)
        val item = parsed.copy(matchedAccountId = matched?.id)
        val inserted = SmsDb(context).insertIfNew(item)
        if (!inserted) return false
        createChannel(context)
        postSmsNotification(context, item, data.currencies)
        context.sendBroadcast(Intent(ACTION_SMS_PARSED).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_SMS_ID, item.id)
        })
        return true
    }

    fun handleWalletNotification(context: Context, title: String, body: String, timestampMs: Long): Boolean {
        return runCatching {
            val session = SessionStore(context)
            if (!session.isLoggedIn() || !session.smsAutoDetectEnabled) return@runCatching false
            val parsed = SmsParser.parseWalletNotification(title, body, timestampMs) ?: return@runCatching false
            val data = DaileyDb(context).loadAll()
            val matched = matchAccount(parsed, data.accounts)
            val item = parsed.copy(matchedAccountId = matched?.id)
            if (!SmsDb(context).insertIfNew(item)) return@runCatching false
            createChannel(context)
            postSmsNotification(context, item, data.currencies)
            context.sendBroadcast(Intent(ACTION_SMS_PARSED).apply {
                setPackage(context.packageName)
                putExtra(EXTRA_SMS_ID, item.id)
            })
            true
        }.getOrElse {
            android.util.Log.e("DaileyWallet", "Failed handling wallet notification", it)
            false
        }
    }

    fun scanRecentInbox(context: Context, daysBack: Int = 7): Int {
        if (!hasReadPermission(context)) return 0
        val session = SessionStore(context)
        if (!session.isLoggedIn()) return 0
        val sinceMs = System.currentTimeMillis() - (daysBack * 24L * 60L * 60L * 1000L)
        val smsDb = SmsDb(context)
        val data = DaileyDb(context).loadAll()
        var found = 0
        runCatching {
            val proj = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI, proj,
                "${Telephony.Sms.DATE} >= ?", arrayOf(sinceMs.toString()),
                "${Telephony.Sms.DATE} DESC"
            )?.use { c ->
                val aIdx = c.getColumnIndex(Telephony.Sms.ADDRESS)
                val bIdx = c.getColumnIndex(Telephony.Sms.BODY)
                val dIdx = c.getColumnIndex(Telephony.Sms.DATE)
                while (c.moveToNext()) {
                    val sender = if (aIdx >= 0 && !c.isNull(aIdx)) c.getString(aIdx) else ""
                    val body = if (bIdx >= 0 && !c.isNull(bIdx)) c.getString(bIdx) else ""
                    val ts = if (dIdx >= 0 && !c.isNull(dIdx)) c.getLong(dIdx) else System.currentTimeMillis()
                    val parsed = SmsParser.parse(sender, body, ts) ?: continue
                    val matched = matchAccount(parsed, data.accounts)
                    if (smsDb.insertIfNew(parsed.copy(matchedAccountId = matched?.id))) found++
                }
            }
        }
        return found
    }

    @SuppressLint("MissingPermission")
    private fun postSmsNotification(context: Context, item: PendingSmsTx, currencies: List<CurrencyItem>) {
        if (!canNotify(context)) return
        val nid = notifId(item.id)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_SMS, true)
            putExtra(EXTRA_SMS_ID, item.id)
        }
        val openPi = PendingIntent.getActivity(context, nid, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val ignPi = PendingIntent.getBroadcast(
            context, nid + 1,
            Intent(context, RecurringReceiver::class.java).apply { action = ACTION_SMS_IGNORE; putExtra(EXTRA_SMS_ID, item.id) },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val maskPart = item.accountMask?.let { " $it" } ?: ""
        val kindWord = if (item.txKind == "credit") "Credit" else "Debit"
        val amtTxt = fmtMoney(item.amount, item.currencyCode, currencies)
        val merchPart = item.merchant?.let { " · $it" } ?: ""
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("${item.bankName}$maskPart · $amtTxt")
            .setContentText("$kindWord ${if (item.sender.startsWith("Samsung Wallet")) "Wallet" else "SMS"}$merchPart — Tap to add as ${if (item.txKind == "credit") "Income" else "Expense"}?")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(0, "Review & Add", openPi)
            .addAction(0, "Ignore", ignPi)
            .build()
        NotificationManagerCompat.from(context).notify(nid, notif)
    }

    fun confirmAndAdd(
        context: Context,
        item: PendingSmsTx,
        txType: String,
        accountId: String,
        categoryId: String?,
        noteText: String
    ): Boolean {
        val db = DaileyDb(context)
        val data = db.loadAll()
        val acc = data.accounts.firstOrNull { !it.isDeleted && it.id == accountId } ?: return false
        val tx = TransactionItem(
            id = UUID.randomUUID().toString(),
            txType = txType,
            accountId = acc.id,
            categoryId = categoryId,
            amount = item.amount,
            currencyCode = acc.currencyCode,
            title = item.merchant ?: item.bankName,
            note = noteText.trim().ifBlank { null },
            txAt = item.txAtIso,
            updatedAt = nowIso(),
            isDirty = true
        )
        db.upsertTransaction(tx, markDirty = true)
        SmsDb(context).updateStatus(item.id, "added")
        NotificationManagerCompat.from(context).cancel(notifId(item.id))
        return true
    }

    fun ignoreSms(context: Context, smsId: String) {
        SmsDb(context).updateStatus(smsId, "ignored")
        NotificationManagerCompat.from(context).cancel(notifId(smsId))
    }
}
