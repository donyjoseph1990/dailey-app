package com.thornhill.dailey.sync

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class WalletNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        val isWallet = pkg.startsWith("com.samsung.android.spay") ||
            pkg.startsWith("com.samsung.android.samsungpay")
        if (!isWallet) return
        val n = sbn.notification ?: return
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val body = if (bigText.length >= text.length && bigText.isNotBlank()) bigText else text
        if (body.isBlank()) return
        val ts = if (sbn.postTime > 0L) sbn.postTime else System.currentTimeMillis()
        SmsEngine.handleWalletNotification(applicationContext, title, body, ts)
    }
}
