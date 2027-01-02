package com.thornhill.dailey.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (msgs.isNullOrEmpty()) return
        val grouped = msgs.groupBy { it.originatingAddress ?: "Bank" }
        val pending = goAsync()
        Thread {
            try {
                grouped.forEach { (sender, parts) ->
                    val fullBody = parts.joinToString("") { it.messageBody ?: "" }
                    val ts = parts.firstOrNull()?.timestampMillis ?: System.currentTimeMillis()
                    SmsEngine.handleIncomingSms(context, sender, fullBody, ts)
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
