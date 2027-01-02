package com.thornhill.dailey.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class PendingSmsTx(
    val id: String,
    val dedupKey: String,
    val sender: String,
    val bankName: String,
    val accountMask: String? = null,
    val txKind: String, // "debit" or "credit"
    val amount: Double,
    val currencyCode: String,
    val merchant: String? = null,
    val rawBody: String,
    val txAtIso: String,
    val status: String = "pending", // "pending", "added", "ignored"
    val matchedAccountId: String? = null,
    val createdAt: String = nowIso()
)

class SmsDb(context: Context) : SQLiteOpenHelper(context, "dailey_sms.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS pending_sms_tx(
                id TEXT PRIMARY KEY,
                dedup_key TEXT UNIQUE NOT NULL,
                sender TEXT NOT NULL,
                bank_name TEXT NOT NULL,
                account_mask TEXT,
                tx_kind TEXT NOT NULL,
                amount REAL NOT NULL,
                currency_code TEXT NOT NULL,
                merchant TEXT,
                raw_body TEXT NOT NULL,
                tx_at_iso TEXT NOT NULL,
                status TEXT NOT NULL DEFAULT 'pending',
                matched_account_id TEXT,
                created_at TEXT NOT NULL
            )
        """.trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized
    fun insertIfNew(item: PendingSmsTx): Boolean {
        val cv = ContentValues().apply {
            put("id", item.id)
            put("dedup_key", item.dedupKey)
            put("sender", item.sender)
            put("bank_name", item.bankName)
            if (item.accountMask.isNullOrBlank()) putNull("account_mask") else put("account_mask", item.accountMask)
            put("tx_kind", item.txKind)
            put("amount", item.amount)
            put("currency_code", item.currencyCode)
            if (item.merchant.isNullOrBlank()) putNull("merchant") else put("merchant", item.merchant)
            put("raw_body", item.rawBody)
            put("tx_at_iso", item.txAtIso)
            put("status", item.status)
            if (item.matchedAccountId.isNullOrBlank()) putNull("matched_account_id") else put("matched_account_id", item.matchedAccountId)
            put("created_at", item.createdAt)
        }
        val rowId = writableDatabase.insertWithOnConflict("pending_sms_tx", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        return rowId != -1L
    }

    @Synchronized
    fun loadPending(): List<PendingSmsTx> = queryRows("SELECT * FROM pending_sms_tx WHERE status='pending' ORDER BY tx_at_iso DESC")

    @Synchronized
    fun loadHandled(limit: Int = 30): List<PendingSmsTx> =
        queryRows("SELECT * FROM pending_sms_tx WHERE status!='pending' ORDER BY tx_at_iso DESC LIMIT $limit")

    @Synchronized
    fun findById(id: String): PendingSmsTx? =
        queryRows("SELECT * FROM pending_sms_tx WHERE id=?", arrayOf(id)).firstOrNull()

    @Synchronized
    fun updateStatus(id: String, status: String) {
        val cv = ContentValues().apply { put("status", status) }
        writableDatabase.update("pending_sms_tx", cv, "id=?", arrayOf(id))
    }

    @Synchronized
    fun clearAll() {
        writableDatabase.delete("pending_sms_tx", null, null)
    }

    private fun queryRows(sql: String, args: Array<String>? = null): List<PendingSmsTx> {
        val out = mutableListOf<PendingSmsTx>()
        readableDatabase.rawQuery(sql, args).use { c ->
            fun s(col: String): String? {
                val i = c.getColumnIndex(col)
                return if (i < 0 || c.isNull(i)) null else c.getString(i)
            }
            while (c.moveToNext()) {
                out.add(PendingSmsTx(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    dedupKey = c.getString(c.getColumnIndexOrThrow("dedup_key")),
                    sender = c.getString(c.getColumnIndexOrThrow("sender")),
                    bankName = c.getString(c.getColumnIndexOrThrow("bank_name")),
                    accountMask = s("account_mask"),
                    txKind = c.getString(c.getColumnIndexOrThrow("tx_kind")),
                    amount = c.getDouble(c.getColumnIndexOrThrow("amount")),
                    currencyCode = c.getString(c.getColumnIndexOrThrow("currency_code")),
                    merchant = s("merchant"),
                    rawBody = c.getString(c.getColumnIndexOrThrow("raw_body")),
                    txAtIso = c.getString(c.getColumnIndexOrThrow("tx_at_iso")),
                    status = c.getString(c.getColumnIndexOrThrow("status")),
                    matchedAccountId = s("matched_account_id"),
                    createdAt = c.getString(c.getColumnIndexOrThrow("created_at"))
                ))
            }
        }
        return out
    }
}
