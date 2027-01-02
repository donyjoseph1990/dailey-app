package com.thornhill.dailey.sync

import android.content.Context

class SessionStore(context: Context) {
    private val sp = context.getSharedPreferences("dailey_prefs", Context.MODE_PRIVATE)

    var accessToken: String?
        get() = sp.getString("access_token", null)
        set(v) = sp.edit().putString("access_token", v).apply()

    var refreshToken: String?
        get() = sp.getString("refresh_token", null)
        set(v) = sp.edit().putString("refresh_token", v).apply()

    var expiresAtSec: Long
        get() = sp.getLong("expires_at", 0L)
        set(v) = sp.edit().putLong("expires_at", v).apply()

    var userId: String?
        get() = sp.getString("user_id", null)
        set(v) = sp.edit().putString("user_id", v).apply()

    var email: String?
        get() = sp.getString("email", null)
        set(v) = sp.edit().putString("email", v).apply()

    var displayCurrency: String
        get() = sp.getString("display_currency", "SAR") ?: "SAR"
        set(v) = sp.edit().putString("display_currency", v).apply()

    var monthStartDay: Int
        get() = sp.getInt("month_start_day", 1).coerceIn(1, 28)
        set(v) = sp.edit().putInt("month_start_day", v.coerceIn(1, 28)).apply()

    var lastSyncAt: String
        get() = sp.getString("last_sync_at", "Not synced yet") ?: "Not synced yet"
        set(v) = sp.edit().putString("last_sync_at", v).apply()

    var seededUserId: String?
        get() = sp.getString("seeded_user_id", null)
        set(v) = sp.edit().putString("seeded_user_id", v).apply()

    var accountMode: String
        get() = sp.getString("account_mode", "multi") ?: "multi"
        set(v) = sp.edit().putString("account_mode", v).apply()

    var primaryCurrency: String
        get() = sp.getString("primary_currency", "SAR") ?: "SAR"
        set(v) = sp.edit().putString("primary_currency", v).apply()

    var secondaryCurrency: String?
        get() = sp.getString("secondary_currency", null)
        set(v) = sp.edit().putString("secondary_currency", v).apply()

    var setupDoneUserId: String?
        get() = sp.getString("setup_done_user_id", null)
        set(v) = sp.edit().putString("setup_done_user_id", v).apply()

    var smsAutoDetectEnabled: Boolean
        get() = sp.getBoolean("sms_auto_detect_enabled", true)
        set(v) = sp.edit().putBoolean("sms_auto_detect_enabled", v).apply()

    fun isLoggedIn(): Boolean = !accessToken.isNullOrBlank() && !userId.isNullOrBlank()

    fun saveAuth(token: String, refresh: String, expiresIn: Long, uid: String, userEmail: String) {
        sp.edit()
            .putString("access_token", token)
            .putString("refresh_token", refresh)
            .putLong("expires_at", (System.currentTimeMillis() / 1000L) + expiresIn)
            .putString("user_id", uid)
            .putString("email", userEmail)
            .apply()
    }

    fun clearAuth() {
        sp.edit()
            .remove("access_token")
            .remove("refresh_token")
            .remove("expires_at")
            .remove("user_id")
            .remove("email")
            .remove("seeded_user_id")
            .remove("setup_done_user_id")
            .remove("secondary_currency")
            .remove("account_mode")
            .remove("primary_currency")
            .putString("last_sync_at", "Not synced yet")
            .apply()
    }
}
