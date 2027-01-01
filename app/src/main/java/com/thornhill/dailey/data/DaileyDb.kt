package com.thornhill.dailey.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class DaileyDb(context: Context) : SQLiteOpenHelper(context, "dailey_local.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE currencies(
                code TEXT PRIMARY KEY,
                symbol TEXT NOT NULL,
                rate_to_base REAL NOT NULL,
                is_base INTEGER NOT NULL,
                updated_at TEXT NOT NULL,
                is_dirty INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE accounts(
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                group_type TEXT NOT NULL,
                currency_code TEXT NOT NULL,
                opening_balance REAL NOT NULL,
                card_limit REAL,
                settlement_day INTEGER,
                due_day INTEGER,
                is_included_in_total INTEGER NOT NULL,
                is_deleted INTEGER NOT NULL,
                updated_at TEXT NOT NULL,
                is_dirty INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE categories(
                id TEXT PRIMARY KEY,
                slug TEXT NOT NULL,
                parent_id TEXT,
                type TEXT NOT NULL,
                name TEXT NOT NULL,
                icon_key TEXT NOT NULL,
                sort_order INTEGER NOT NULL,
                is_deleted INTEGER NOT NULL,
                updated_at TEXT NOT NULL,
                is_dirty INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE transactions(
                id TEXT PRIMARY KEY,
                tx_type TEXT NOT NULL,
                account_id TEXT NOT NULL,
                to_account_id TEXT,
                category_id TEXT,
                source_pool_id TEXT,
                amount REAL NOT NULL,
                currency_code TEXT NOT NULL,
                to_amount REAL,
                to_currency_code TEXT,
                exchange_rate REAL NOT NULL,
                title TEXT,
                note TEXT,
                tx_at TEXT NOT NULL,
                receipt_uri TEXT,
                is_bookmark INTEGER NOT NULL,
                is_deleted INTEGER NOT NULL,
                updated_at TEXT NOT NULL,
                is_dirty INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized
    fun clearAll() {
        val db = writableDatabase
        db.delete("transactions", null, null)
        db.delete("categories", null, null)
        db.delete("accounts", null, null)
        db.delete("currencies", null, null)
    }

    @Synchronized
    fun upsertCurrency(c: CurrencyItem, markDirty: Boolean) {
        val cv = ContentValues().apply {
            put("code", c.code)
            put("symbol", c.symbol)
            put("rate_to_base", c.rateToBase)
            put("is_base", if (c.isBase) 1 else 0)
            put("updated_at", c.updatedAt)
            put("is_dirty", if (markDirty) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("currencies", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun upsertAccount(a: AccountItem, markDirty: Boolean) {
        val cv = ContentValues().apply {
            put("id", a.id)
            put("name", a.name)
            put("group_type", a.groupType)
            put("currency_code", a.currencyCode)
            put("opening_balance", a.openingBalance)
            if (a.cardLimit == null) putNull("card_limit") else put("card_limit", a.cardLimit)
            if (a.settlementDay == null) putNull("settlement_day") else put("settlement_day", a.settlementDay)
            if (a.dueDay == null) putNull("due_day") else put("due_day", a.dueDay)
            put("is_included_in_total", if (a.isIncludedInTotal) 1 else 0)
            put("is_deleted", if (a.isDeleted) 1 else 0)
            put("updated_at", a.updatedAt)
            put("is_dirty", if (markDirty) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("accounts", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun upsertCategory(c: CategoryItem, markDirty: Boolean) {
        val cv = ContentValues().apply {
            put("id", c.id)
            put("slug", c.slug)
            if (c.parentId == null) putNull("parent_id") else put("parent_id", c.parentId)
            put("type", c.type)
            put("name", c.name)
            put("icon_key", c.iconKey)
            put("sort_order", c.sortOrder)
            put("is_deleted", if (c.isDeleted) 1 else 0)
            put("updated_at", c.updatedAt)
            put("is_dirty", if (markDirty) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("categories", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun upsertTransaction(t: TransactionItem, markDirty: Boolean) {
        val cv = ContentValues().apply {
            put("id", t.id)
            put("tx_type", t.txType)
            put("account_id", t.accountId)
            if (t.toAccountId == null) putNull("to_account_id") else put("to_account_id", t.toAccountId)
            if (t.categoryId == null) putNull("category_id") else put("category_id", t.categoryId)
            if (t.sourcePoolId == null) putNull("source_pool_id") else put("source_pool_id", t.sourcePoolId)
            put("amount", t.amount)
            put("currency_code", t.currencyCode)
            if (t.toAmount == null) putNull("to_amount") else put("to_amount", t.toAmount)
            if (t.toCurrencyCode == null) putNull("to_currency_code") else put("to_currency_code", t.toCurrencyCode)
            put("exchange_rate", t.exchangeRate)
            if (t.title == null) putNull("title") else put("title", t.title)
            if (t.note == null) putNull("note") else put("note", t.note)
            put("tx_at", t.txAt)
            if (t.receiptUri == null) putNull("receipt_uri") else put("receipt_uri", t.receiptUri)
            put("is_bookmark", if (t.isBookmark) 1 else 0)
            put("is_deleted", if (t.isDeleted) 1 else 0)
            put("updated_at", t.updatedAt)
            put("is_dirty", if (markDirty) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("transactions", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun softDeleteTransaction(id: String) {
        val cv = ContentValues().apply {
            put("is_deleted", 1)
            put("updated_at", nowIso())
            put("is_dirty", 1)
        }
        writableDatabase.update("transactions", cv, "id=?", arrayOf(id))
    }

    @Synchronized
    fun markClean(table: String, keyCol: String, keyVal: String) {
        val cv = ContentValues().apply { put("is_dirty", 0) }
        writableDatabase.update(table, cv, "$keyCol=?", arrayOf(keyVal))
    }

    @Synchronized
    fun loadAll(): AppData = AppData(
        currencies = queryCurrencies(false),
        accounts = queryAccounts(false),
        categories = queryCategories(false),
        transactions = queryTransactions(false)
    )

    @Synchronized fun dirtyCurrencies() = queryCurrencies(true)
    @Synchronized fun dirtyAccounts() = queryAccounts(true)
    @Synchronized fun dirtyCategories() = queryCategories(true)
    @Synchronized fun dirtyTransactions() = queryTransactions(true)

    private fun queryCurrencies(onlyDirty: Boolean): List<CurrencyItem> {
        val sql = if (onlyDirty) "SELECT * FROM currencies WHERE is_dirty=1" else "SELECT * FROM currencies ORDER BY code ASC"
        val out = mutableListOf<CurrencyItem>()
        readableDatabase.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                out.add(CurrencyItem(
                    code = c.getString(c.getColumnIndexOrThrow("code")),
                    symbol = c.getString(c.getColumnIndexOrThrow("symbol")),
                    rateToBase = c.getDouble(c.getColumnIndexOrThrow("rate_to_base")),
                    isBase = c.getInt(c.getColumnIndexOrThrow("is_base")) == 1,
                    updatedAt = c.getString(c.getColumnIndexOrThrow("updated_at")),
                    isDirty = c.getInt(c.getColumnIndexOrThrow("is_dirty")) == 1
                ))
            }
        }
        return out
    }

    private fun queryAccounts(onlyDirty: Boolean): List<AccountItem> {
        val sql = if (onlyDirty) "SELECT * FROM accounts WHERE is_dirty=1" else "SELECT * FROM accounts ORDER BY name ASC"
        val out = mutableListOf<AccountItem>()
        readableDatabase.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                val limIdx = c.getColumnIndexOrThrow("card_limit")
                val setIdx = c.getColumnIndexOrThrow("settlement_day")
                val dueIdx = c.getColumnIndexOrThrow("due_day")
                out.add(AccountItem(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    name = c.getString(c.getColumnIndexOrThrow("name")),
                    groupType = c.getString(c.getColumnIndexOrThrow("group_type")),
                    currencyCode = c.getString(c.getColumnIndexOrThrow("currency_code")),
                    openingBalance = c.getDouble(c.getColumnIndexOrThrow("opening_balance")),
                    cardLimit = if (c.isNull(limIdx)) null else c.getDouble(limIdx),
                    settlementDay = if (c.isNull(setIdx)) null else c.getInt(setIdx),
                    dueDay = if (c.isNull(dueIdx)) null else c.getInt(dueIdx),
                    isIncludedInTotal = c.getInt(c.getColumnIndexOrThrow("is_included_in_total")) == 1,
                    isDeleted = c.getInt(c.getColumnIndexOrThrow("is_deleted")) == 1,
                    updatedAt = c.getString(c.getColumnIndexOrThrow("updated_at")),
                    isDirty = c.getInt(c.getColumnIndexOrThrow("is_dirty")) == 1
                ))
            }
        }
        return out
    }

    private fun queryCategories(onlyDirty: Boolean): List<CategoryItem> {
        val sql = if (onlyDirty) "SELECT * FROM categories WHERE is_dirty=1" else "SELECT * FROM categories ORDER BY sort_order ASC, name ASC"
        val out = mutableListOf<CategoryItem>()
        readableDatabase.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                val pidIdx = c.getColumnIndexOrThrow("parent_id")
                out.add(CategoryItem(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    slug = c.getString(c.getColumnIndexOrThrow("slug")),
                    parentId = if (c.isNull(pidIdx)) null else c.getString(pidIdx),
                    type = c.getString(c.getColumnIndexOrThrow("type")),
                    name = c.getString(c.getColumnIndexOrThrow("name")),
                    iconKey = c.getString(c.getColumnIndexOrThrow("icon_key")),
                    sortOrder = c.getInt(c.getColumnIndexOrThrow("sort_order")),
                    isDeleted = c.getInt(c.getColumnIndexOrThrow("is_deleted")) == 1,
                    updatedAt = c.getString(c.getColumnIndexOrThrow("updated_at")),
                    isDirty = c.getInt(c.getColumnIndexOrThrow("is_dirty")) == 1
                ))
            }
        }
        return out
    }

    private fun queryTransactions(onlyDirty: Boolean): List<TransactionItem> {
        val sql = if (onlyDirty) "SELECT * FROM transactions WHERE is_dirty=1" else "SELECT * FROM transactions ORDER BY tx_at DESC"
        val out = mutableListOf<TransactionItem>()
        readableDatabase.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                fun s(col: String): String? { val i = c.getColumnIndexOrThrow(col); return if (c.isNull(i)) null else c.getString(i) }
                fun d(col: String): Double? { val i = c.getColumnIndexOrThrow(col); return if (c.isNull(i)) null else c.getDouble(i) }
                out.add(TransactionItem(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    txType = c.getString(c.getColumnIndexOrThrow("tx_type")),
                    accountId = c.getString(c.getColumnIndexOrThrow("account_id")),
                    toAccountId = s("to_account_id"),
                    categoryId = s("category_id"),
                    sourcePoolId = s("source_pool_id"),
                    amount = c.getDouble(c.getColumnIndexOrThrow("amount")),
                    currencyCode = c.getString(c.getColumnIndexOrThrow("currency_code")),
                    toAmount = d("to_amount"),
                    toCurrencyCode = s("to_currency_code"),
                    exchangeRate = c.getDouble(c.getColumnIndexOrThrow("exchange_rate")),
                    title = s("title"),
                    note = s("note"),
                    txAt = c.getString(c.getColumnIndexOrThrow("tx_at")),
                    receiptUri = s("receipt_uri"),
                    isBookmark = c.getInt(c.getColumnIndexOrThrow("is_bookmark")) == 1,
                    isDeleted = c.getInt(c.getColumnIndexOrThrow("is_deleted")) == 1,
                    updatedAt = c.getString(c.getColumnIndexOrThrow("updated_at")),
                    isDirty = c.getInt(c.getColumnIndexOrThrow("is_dirty")) == 1
                ))
            }
        }
        return out
    }

    @Synchronized
    fun deleteCurrencyLocal(code: String) {
        writableDatabase.delete("currencies", "code=?", arrayOf(code))
    }
}
