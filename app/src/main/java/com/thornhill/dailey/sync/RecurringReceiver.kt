package com.thornhill.dailey.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.thornhill.dailey.data.DaileyDb

class RecurringReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pending = goAsync()
        Thread {
            try {
                when (action) {
                    Intent.ACTION_BOOT_COMPLETED, RecurringEngine.ACTION_CHECK_DUE -> {
                        RecurringEngine.checkAndNotifyDueRules(context)
                        RecurringEngine.scheduleNextCheck(context)
                    }
                    RecurringEngine.ACTION_MARK_PAID -> {
                        val ruleId = intent.getStringExtra(RecurringEngine.EXTRA_RULE_ID)
                        if (!ruleId.isNullOrBlank()) {
                            val ok = RecurringEngine.markRulePaid(context, ruleId, showConfirmationNotif = true)
                            if (ok) {
                                val session = SessionStore(context)
                                if (session.isLoggedIn()) {
                                    SupabaseClient(session, DaileyDb(context)).seedAndSync()
                                }
                            }
                        }
                    }
                    RecurringEngine.ACTION_DISMISS -> {
                        val ruleId = intent.getStringExtra(RecurringEngine.EXTRA_RULE_ID)
                        if (!ruleId.isNullOrBlank()) RecurringEngine.dismissRuleToday(context, ruleId)
                    }
                    SmsEngine.ACTION_SMS_IGNORE -> {
                        val smsId = intent.getStringExtra(SmsEngine.EXTRA_SMS_ID)
                        if (!smsId.isNullOrBlank()) SmsEngine.ignoreSms(context, smsId)
                    }
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
