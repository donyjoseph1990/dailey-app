package com.thornhill.dailey.data

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CurrencyItem(
    val code: String,
    val symbol: String,
    val rateToBase: Double,
    val isBase: Boolean,
    val updatedAt: String = nowIso(),
    val isDirty: Boolean = false
)

data class AccountItem(
    val id: String,
    val name: String,
    val groupType: String,
    val currencyCode: String,
    val openingBalance: Double = 0.0,
    val cardLimit: Double? = null,
    val settlementDay: Int? = null,
    val dueDay: Int? = null,
    val isIncludedInTotal: Boolean = true,
    val isDeleted: Boolean = false,
    val updatedAt: String = nowIso(),
    val isDirty: Boolean = false
)

data class CategoryItem(
    val id: String,
    val slug: String,
    val parentId: String? = null,
    val type: String,
    val name: String,
    val iconKey: String = "tag",
    val sortOrder: Int = 0,
    val isDeleted: Boolean = false,
    val updatedAt: String = nowIso(),
    val isDirty: Boolean = false
)

data class TransactionItem(
    val id: String,
    val txType: String,
    val accountId: String,
    val toAccountId: String? = null,
    val categoryId: String? = null,
    val sourcePoolId: String? = null,
    val amount: Double,
    val currencyCode: String,
    val toAmount: Double? = null,
    val toCurrencyCode: String? = null,
    val exchangeRate: Double = 1.0,
    val title: String? = null,
    val note: String? = null,
    val txAt: String = nowIso(),
    val receiptUri: String? = null,
    val isBookmark: Boolean = false,
    val isDeleted: Boolean = false,
    val updatedAt: String = nowIso(),
    val isDirty: Boolean = false
)

data class AppData(
    val currencies: List<CurrencyItem> = emptyList(),
    val accounts: List<AccountItem> = emptyList(),
    val categories: List<CategoryItem> = emptyList(),
    val transactions: List<TransactionItem> = emptyList()
)

enum class PeriodFilter(val label: String) {
    THIS_MONTH("This Month"),
    LAST_30("Last 30d"),
    ALL_TIME("All Time")
}

fun nowIso(): String = Instant.now().toString()

fun parseInstant(raw: String): Instant = runCatching {
    OffsetDateTime.parse(raw).toInstant()
}.getOrElse {
    runCatching { Instant.parse(raw) }.getOrElse { Instant.now() }
}

private val dtFmt = DateTimeFormatter.ofPattern("dd MMM, hh:mm a", Locale.US)
private val dayFmt = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.US)

fun fmtDateTime(iso: String): String =
    parseInstant(iso).atZone(ZoneId.systemDefault()).format(dtFmt)

fun fmtDateHeader(iso: String): String {
    val d = parseInstant(iso).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (d) {
        today -> "Today · ${d.format(dayFmt)}"
        today.minusDays(1) -> "Yesterday · ${d.format(dayFmt)}"
        else -> d.format(dayFmt)
    }
}

fun fmtAmount(v: Double): String = String.format(Locale.US, "%,.2f", v)

fun fmtMoney(v: Double, code: String, currencies: List<CurrencyItem>): String {
    val sym = currencies.firstOrNull { it.code == code }?.symbol ?: code
    val sign = if (v < 0) "-" else ""
    val sep = if (sym.length > 1) "$sym " else sym
    return "$sign$sep${fmtAmount(kotlin.math.abs(v))}"
}

fun convertAmount(
    amount: Double,
    fromCode: String,
    toCode: String,
    currencies: List<CurrencyItem>
): Double {
    if (fromCode == toCode) return amount
    val fromRate = currencies.firstOrNull { it.code == fromCode }?.rateToBase?.takeIf { it > 0.0 } ?: 1.0
    val toRate = currencies.firstOrNull { it.code == toCode }?.rateToBase?.takeIf { it > 0.0 } ?: 1.0
    return (amount * fromRate) / toRate
}

fun periodStartInstant(filter: PeriodFilter, monthStartDay: Int): Instant? {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    return when (filter) {
        PeriodFilter.ALL_TIME -> null
        PeriodFilter.LAST_30 -> today.minusDays(29).atStartOfDay(zone).toInstant()
        PeriodFilter.THIS_MONTH -> {
            val safeDay = monthStartDay.coerceIn(1, 28)
            val start = if (today.dayOfMonth >= safeDay) {
                today.withDayOfMonth(safeDay)
            } else {
                today.minusMonths(1).withDayOfMonth(safeDay)
            }
            start.atStartOfDay(zone).toInstant()
        }
    }
}

fun computeBalances(
    accounts: List<AccountItem>,
    transactions: List<TransactionItem>
): Map<String, Double> {
    val map = accounts.filter { !it.isDeleted }.associate { it.id to it.openingBalance }.toMutableMap()
    for (tx in transactions) {
        if (tx.isDeleted) continue
        when (tx.txType) {
            "income" -> map[tx.accountId]?.let { map[tx.accountId] = it + tx.amount }
            "expense" -> map[tx.accountId]?.let { map[tx.accountId] = it - tx.amount }
            "transfer" -> {
                map[tx.accountId]?.let { map[tx.accountId] = it - tx.amount }
                val dest = tx.toAccountId
                if (dest != null && map.containsKey(dest)) {
                    val credited = tx.toAmount ?: (tx.amount * tx.exchangeRate)
                    map[dest] = (map[dest] ?: 0.0) + credited
                }
            }
        }
    }
    return map
}
