package com.thornhill.dailey.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class RecurringRule(
    val id: String,
    val title: String,
    val amount: Double,
    val currencyCode: String,
    val accountId: String,
    val categoryId: String? = null,
    val dueDay: Int,
    val remindHour: Int = 9,
    val remindMinute: Int = 0,
    val requireSalary: Boolean = true,
    val startPeriod: String,
    val lastPaidPeriod: String? = null,
    val lastNotifiedDate: String? = null,
    val isActive: Boolean = true,
    val isDeleted: Boolean = false,
    val updatedAt: String = nowIso(),
    val endDate: String? = null,
    val targetBank: String? = null
)

enum class RuleState { PAUSED, PAID, UPCOMING, WAITING_SALARY, DUE, COMPLETED }

private val dueFmt = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.US)

fun computeStartPeriod(dueDay: Int, today: LocalDate = LocalDate.now()): String {
    val ym = YearMonth.from(today)
    val eff = dueDay.coerceIn(1, ym.lengthOfMonth())
    return if (eff >= today.dayOfMonth) ym.toString() else ym.plusMonths(1).toString()
}

fun parseEndDate(raw: String?): LocalDate? =
    raw?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

fun fmtEndDate(raw: String?): String? = parseEndDate(raw)?.format(dueFmt)

fun isRuleCompleted(rule: RecurringRule, today: LocalDate = LocalDate.now()): Boolean {
    val endLd = parseEndDate(rule.endDate) ?: return false
    val endYm = YearMonth.from(endLd)
    val lastPaidYm = rule.lastPaidPeriod?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
    if (lastPaidYm != null && !lastPaidYm.isBefore(endYm)) return true
    return YearMonth.from(today).isAfter(endYm)
}

fun remainingPaymentsCount(rule: RecurringRule, today: LocalDate = LocalDate.now()): Int? {
    val endYm = parseEndDate(rule.endDate)?.let { YearMonth.from(it) } ?: return null
    val ym = YearMonth.from(today)
    val startYm = runCatching { YearMonth.parse(rule.startPeriod) }.getOrElse { ym }
    val nextYm = when {
        rule.lastPaidPeriod == ym.toString() -> ym.plusMonths(1)
        ym.isBefore(startYm) -> startYm
        else -> ym
    }
    if (nextYm.isAfter(endYm)) return 0
    return ((endYm.year - nextYm.year) * 12 + (endYm.monthValue - nextYm.monthValue) + 1).coerceAtLeast(0)
}

fun nextDueDateOrNull(rule: RecurringRule, today: LocalDate = LocalDate.now()): String? {
    if (isRuleCompleted(rule, today)) return null
    val ym = YearMonth.from(today)
    val startYm = runCatching { YearMonth.parse(rule.startPeriod) }.getOrElse { ym }
    val targetYm = when {
        rule.lastPaidPeriod == ym.toString() -> ym.plusMonths(1)
        ym.isBefore(startYm) -> startYm
        else -> ym
    }
    val endYm = parseEndDate(rule.endDate)?.let { YearMonth.from(it) }
    if (endYm != null && targetYm.isAfter(endYm)) return null
    return targetYm.atDay(rule.dueDay.coerceIn(1, targetYm.lengthOfMonth())).format(dueFmt)
}

fun nextDueDateLabel(rule: RecurringRule, today: LocalDate = LocalDate.now()): String =
    nextDueDateOrNull(rule, today) ?: "Completed"

fun findQualifyingSalary(rule: RecurringRule, data: AppData, today: LocalDate = LocalDate.now()): TransactionItem? {
    val prevYm = YearMonth.from(today).minusMonths(1)
    val prevDue = prevYm.atDay(rule.dueDay.coerceIn(1, prevYm.lengthOfMonth()))
    val catMap = data.categories.associateBy { it.id }
    val candidates = data.transactions.filter { tx ->
        if (tx.isDeleted || tx.txType != "income") return@filter false
        val cat = catMap[tx.categoryId]
        val isSalary = cat?.slug == "inc-salary" ||
            (cat?.name?.contains("salary", ignoreCase = true) == true) ||
            (tx.title?.contains("salary", ignoreCase = true) == true) ||
            (tx.note?.contains("salary", ignoreCase = true) == true)
        if (!isSalary) return@filter false
        val txDate = parseInstant(tx.txAt).atZone(ZoneId.systemDefault()).toLocalDate()
        txDate.isAfter(prevDue) && !txDate.isAfter(today.plusDays(1))
    }.sortedByDescending { parseInstant(it.txAt) }
    return candidates.firstOrNull { it.currencyCode == rule.currencyCode } ?: candidates.firstOrNull()
}

fun evaluateRuleStatus(rule: RecurringRule, data: AppData, today: LocalDate = LocalDate.now()): Pair<RuleState, TransactionItem?> {
    if (!rule.isActive) return RuleState.PAUSED to null
    if (isRuleCompleted(rule, today)) return RuleState.COMPLETED to null
    val ym = YearMonth.from(today)
    if (rule.lastPaidPeriod == ym.toString()) return RuleState.PAID to null
    val startYm = runCatching { YearMonth.parse(rule.startPeriod) }.getOrElse { ym }
    if (ym.isBefore(startYm)) return RuleState.UPCOMING to null
    if (today.dayOfMonth < rule.dueDay.coerceIn(1, ym.lengthOfMonth())) return RuleState.UPCOMING to null
    val salary = findQualifyingSalary(rule, data, today)
    return if (rule.requireSalary && salary == null) RuleState.WAITING_SALARY to null
    else RuleState.DUE to salary
}

class RecurringDb(context: Context) : SQLiteOpenHelper(context, "dailey_recurring.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS recurring_rules(
                id TEXT PRIMARY KEY, title TEXT NOT NULL, amount REAL NOT NULL,
                currency_code TEXT NOT NULL, account_id TEXT NOT NULL, category_id TEXT,
                due_day INTEGER NOT NULL, remind_hour INTEGER NOT NULL DEFAULT 9,
                remind_minute INTEGER NOT NULL DEFAULT 0, require_salary INTEGER NOT NULL DEFAULT 1,
                start_period TEXT NOT NULL, last_paid_period TEXT, last_notified_date TEXT,
                is_active INTEGER NOT NULL DEFAULT 1, is_deleted INTEGER NOT NULL DEFAULT 0,
                updated_at TEXT NOT NULL, end_date TEXT, target_bank TEXT
            )
        """.trimIndent())
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            runCatching { db.execSQL("ALTER TABLE recurring_rules ADD COLUMN end_date TEXT") }
        }
        if (oldVersion < 3) {
            runCatching { db.execSQL("ALTER TABLE recurring_rules ADD COLUMN target_bank TEXT") }
        }
    }

    @Synchronized
    fun upsertRule(r: RecurringRule) {
        val cv = ContentValues().apply {
            put("id", r.id)
            put("title", r.title)
            put("amount", r.amount)
            put("currency_code", r.currencyCode)
            put("account_id", r.accountId)
            if (r.categoryId == null) putNull("category_id") else put("category_id", r.categoryId)
            put("due_day", r.dueDay)
            put("remind_hour", r.remindHour)
            put("remind_minute", r.remindMinute)
            put("require_salary", if (r.requireSalary) 1 else 0)
            put("start_period", r.startPeriod)
            if (r.lastPaidPeriod == null) putNull("last_paid_period") else put("last_paid_period", r.lastPaidPeriod)
            if (r.lastNotifiedDate == null) putNull("last_notified_date") else put("last_notified_date", r.lastNotifiedDate)
            put("is_active", if (r.isActive) 1 else 0)
            put("is_deleted", if (r.isDeleted) 1 else 0)
            put("updated_at", r.updatedAt)
            if (r.endDate.isNullOrBlank()) putNull("end_date") else put("end_date", r.endDate)
            if (r.targetBank.isNullOrBlank()) putNull("target_bank") else put("target_bank", r.targetBank.trim())
        }
        writableDatabase.insertWithOnConflict("recurring_rules", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun softDeleteRule(id: String) {
        val cv = ContentValues().apply { put("is_deleted", 1); put("updated_at", nowIso()) }
        writableDatabase.update("recurring_rules", cv, "id=?", arrayOf(id))
    }

    @Synchronized
    fun clearAll() {
        writableDatabase.delete("recurring_rules", null, null)
    }

    @Synchronized
    fun findById(id: String): RecurringRule? = loadAll().firstOrNull { it.id == id }

    @Synchronized
    fun loadAll(): List<RecurringRule> {
        val out = mutableListOf<RecurringRule>()
        readableDatabase.rawQuery("SELECT * FROM recurring_rules WHERE is_deleted=0 ORDER BY due_day ASC, title ASC", null).use { c ->
            fun s(col: String): String? { val i = c.getColumnIndex(col); return if (i < 0 || c.isNull(i)) null else c.getString(i) }
            while (c.moveToNext()) {
                out.add(RecurringRule(
                    id = c.getString(c.getColumnIndexOrThrow("id")),
                    title = c.getString(c.getColumnIndexOrThrow("title")),
                    amount = c.getDouble(c.getColumnIndexOrThrow("amount")),
                    currencyCode = c.getString(c.getColumnIndexOrThrow("currency_code")),
                    accountId = c.getString(c.getColumnIndexOrThrow("account_id")),
                    categoryId = s("category_id"),
                    dueDay = c.getInt(c.getColumnIndexOrThrow("due_day")),
                    remindHour = c.getInt(c.getColumnIndexOrThrow("remind_hour")),
                    remindMinute = c.getInt(c.getColumnIndexOrThrow("remind_minute")),
                    requireSalary = c.getInt(c.getColumnIndexOrThrow("require_salary")) == 1,
                    startPeriod = c.getString(c.getColumnIndexOrThrow("start_period")),
                    lastPaidPeriod = s("last_paid_period"),
                    lastNotifiedDate = s("last_notified_date"),
                    isActive = c.getInt(c.getColumnIndexOrThrow("is_active")) == 1,
                    isDeleted = c.getInt(c.getColumnIndexOrThrow("is_deleted")) == 1,
                    updatedAt = c.getString(c.getColumnIndexOrThrow("updated_at")),
                    endDate = s("end_date"),
                    targetBank = s("target_bank")
                ))
            }
        }
        return out
    }
}
