package com.thornhill.dailey.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thornhill.dailey.data.*
import java.util.Locale

private fun currencyLabel(code: String): String = when (code.uppercase(Locale.US)) {
    "SAR" -> "Saudi Balance (SAR)"
    "INR" -> "India Balance (INR)"
    "USD" -> "US Balance (USD)"
    else -> "$code Balance"
}

private fun orderCurrencies(codes: Collection<String>, primary: String): List<String> =
    codes.distinct().sortedWith(compareBy<String>({ it != primary }, { it != "SAR" }, { it != "INR" }, { it }))

private fun sumByCurrency(list: List<TransactionItem>): Map<String, Double> =
    list.groupBy { it.currencyCode }.mapValues { (_, items) -> items.sumOf { it.amount } }

private fun fmtCurrencyMap(
    totals: Map<String, Double>,
    currencies: List<CurrencyItem>,
    primary: String
): String {
    if (totals.isEmpty()) return fmtMoney(0.0, primary, currencies)
    return orderCurrencies(totals.keys, primary).joinToString("  •  ") { code ->
        fmtMoney(totals[code] ?: 0.0, code, currencies)
    }
}

private fun fmtPct(part: Double, whole: Double): String {
    val pct = (part / whole) * 100.0
    return if (pct > 0.0 && pct < 1.0) String.format(Locale.US, "%.1f%%", pct)
    else "${pct.toInt()}%"
}

@Composable
fun DashboardScreen(
    data: AppData,
    displayCurrency: String,
    monthStartDay: Int,
    period: PeriodFilter,
    onPeriodChange: (PeriodFilter) -> Unit,
    syncStatus: String,
    syncing: Boolean,
    onSyncClick: () -> Unit,
    onAccountClick: (String) -> Unit,
    onCategoryClick: (String) -> Unit,
    onIncomePoolClick: (String) -> Unit,
    onQuickAdd: (String) -> Unit
) {
    val activeAccounts = remember(data.accounts) { data.accounts.filter { !it.isDeleted } }
    val activeCats = remember(data.categories) { data.categories.filter { !it.isDeleted } }
    val catMap = remember(activeCats) { activeCats.associateBy { it.id } }
    val accMap = remember(activeAccounts) { activeAccounts.associateBy { it.id } }
    val balances = remember(data.accounts, data.transactions) {
        computeBalances(data.accounts, data.transactions)
    }

    val startInstant = remember(period, monthStartDay) { periodStartInstant(period, monthStartDay) }
    val periodTxs = remember(data.transactions, startInstant) {
        data.transactions.filter { tx ->
            !tx.isDeleted && (startInstant == null || !parseInstant(tx.txAt).isBefore(startInstant))
        }
    }
    val incomeTxs = remember(periodTxs) { periodTxs.filter { it.txType == "income" } }
    val expenseTxs = remember(periodTxs) { periodTxs.filter { it.txType == "expense" } }
    val transferTxs = remember(periodTxs) { periodTxs.filter { it.txType == "transfer" } }

    val currencyCodes = remember(activeAccounts, displayCurrency) {
        val codes = activeAccounts.map { it.currencyCode }
        if (codes.isEmpty()) listOf(displayCurrency) else orderCurrencies(codes, displayCurrency)
    }
    val perCurrencyBalances = remember(activeAccounts, balances) {
        activeAccounts.groupBy { it.currencyCode }
            .mapValues { (_, list) -> list.sumOf { balances[it.id] ?: 0.0 } }
    }
    val cardDueByCurrency = remember(activeAccounts, balances) {
        activeAccounts.filter { it.groupType == "card" && (balances[it.id] ?: 0.0) < 0.0 }
            .groupBy { it.currencyCode }
            .mapValues { (_, list) -> list.sumOf { -(balances[it.id] ?: 0.0) } }
    }
    val incomeByCur = remember(incomeTxs) { sumByCurrency(incomeTxs) }
    val expenseByCur = remember(expenseTxs) { sumByCurrency(expenseTxs) }
    val crossTransfers = remember(transferTxs, accMap) {
        val sent = mutableMapOf<String, Double>()
        val recv = mutableMapOf<String, Double>()
        for (tx in transferTxs) {
            val destCur = tx.toCurrencyCode ?: accMap[tx.toAccountId]?.currencyCode ?: tx.currencyCode
            if (tx.currencyCode != destCur) {
                sent[tx.currencyCode] = (sent[tx.currencyCode] ?: 0.0) + tx.amount
                recv[destCur] = (recv[destCur] ?: 0.0) + (tx.toAmount ?: (tx.amount * tx.exchangeRate))
            }
        }
        sent to recv
    }
    val sentByCur = crossTransfers.first
    val recvByCur = crossTransfers.second

    val parentExpenseTotals = remember(expenseTxs, catMap) {
        val grouped = mutableMapOf<String, MutableList<TransactionItem>>()
        for (tx in expenseTxs) {
            val cat = catMap[tx.categoryId]
            val pId = cat?.parentId ?: cat?.id ?: "uncategorized"
            grouped.getOrPut(pId) { mutableListOf() }.add(tx)
        }
        grouped.map { (pId, list) ->
            Triple(pId, catMap[pId]?.name ?: "Uncategorized", sumByCurrency(list) to list)
        }.sortedByDescending { it.third.first.values.sum() }
    }

    var expandedParent by remember { mutableStateOf<String?>(null) }
    var showAllIncomes by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Dailey", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(syncStatus, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onSyncClick, enabled = !syncing) {
                    if (syncing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Default.Refresh, "Sync")
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PeriodFilter.entries.forEach { pf ->
                    FilterChip(selected = period == pf, onClick = { onPeriodChange(pf) }, label = { Text(pf.label) })
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Balances", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    currencyCodes.forEachIndexed { idx, code ->
                        if (idx > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f))
                        }
                        val bal = perCurrencyBalances[code] ?: 0.0
                        val inc = incomeByCur[code] ?: 0.0
                        val exp = expenseByCur[code] ?: 0.0
                        val sent = sentByCur[code] ?: 0.0
                        val recv = recvByCur[code] ?: 0.0
                        val due = cardDueByCurrency[code] ?: 0.0
                        val parts = buildList {
                            if (inc > 0.0) add("In: +${fmtMoney(inc, code, data.currencies)}")
                            if (exp > 0.0) add("Exp: -${fmtMoney(exp, code, data.currencies)}")
                            if (sent > 0.0) add("Sent: -${fmtMoney(sent, code, data.currencies)}")
                            if (recv > 0.0) add("Recv: +${fmtMoney(recv, code, data.currencies)}")
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(currencyLabel(code), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                                Text(
                                    text = fmtMoney(bal, code, data.currencies),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (bal < 0.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            if (parts.isNotEmpty()) {
                                Text(
                                    text = parts.joinToString("  •  "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            }
                            if (due > 0.01) {
                                Text(
                                    text = "Card Due: ${fmtMoney(due, code, data.currencies)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Income Sources", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = fmtCurrencyMap(incomeByCur, data.currencies, displayCurrency),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        FilledTonalButton(onClick = { onQuickAdd("income") }) { Text("+ Income") }
                    }
                    if (incomeTxs.isEmpty()) {
                        Text("No income recorded in this period.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        val listToShow = if (showAllIncomes) incomeTxs else incomeTxs.take(5)
                        listToShow.forEach { inc ->
                            val srcName = catMap[inc.categoryId]?.name ?: inc.title ?: "Income"
                            val accName = accMap[inc.accountId]?.name ?: ""
                            val linked = data.transactions.filter { !it.isDeleted && it.txType == "expense" && it.sourcePoolId == inc.id }
                            val spentFromPool = linked.sumOf {
                                convertAmount(it.amount, it.currencyCode, inc.currencyCode, data.currencies)
                            }
                            HorizontalDivider()
                            Column(
                                modifier = Modifier.fillMaxWidth().clickable { onIncomePoolClick(inc.id) }.padding(vertical = 4.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(srcName, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(fmtMoney(inc.amount, inc.currencyCode, data.currencies), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                }
                                Text("${fmtDateTime(inc.txAt)} · $accName", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (linked.isNotEmpty()) {
                                    val left = inc.amount - spentFromPool
                                    Text(
                                        text = "Spent: ${fmtMoney(spentFromPool, inc.currencyCode, data.currencies)}  •  Left: ${fmtMoney(left, inc.currencyCode, data.currencies)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (left < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (incomeTxs.size > 5) {
                            TextButton(onClick = { showAllIncomes = !showAllIncomes }) {
                                Text(if (showAllIncomes) "Show less" else "Show all ${incomeTxs.size} incomes")
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Expenses", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(fmtCurrencyMap(expenseByCur, data.currencies, displayCurrency), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(onClick = { onQuickAdd("expense") }) { Text("+ Expense") }
                    }
                    orderCurrencies(incomeByCur.keys + expenseByCur.keys, displayCurrency).forEach { code ->
                        val inc = incomeByCur[code] ?: 0.0
                        val exp = expenseByCur[code] ?: 0.0
                        if (inc > 0.0 || exp > 0.0) {
                            val ratio = if (inc > 0.0) (exp / inc).toFloat() else 1f
                            LinearProgressIndicator(
                                progress = { ratio.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                color = if (ratio > 1f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                            val label = if (inc > 0.0) "$code: ${fmtPct(exp, inc)} of income spent" else "$code: ${fmtMoney(exp, code, data.currencies)} spent"
                            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (parentExpenseTotals.isEmpty()) {
                        Text("No expenses recorded in this period.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        parentExpenseTotals.forEach { (pId, pName, pair) ->
                            val (sumMap, txList) = pair
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { expandedParent = if (expandedParent == pId) null else pId }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Icon(if (expandedParent == pId) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(pName, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(fmtCurrencyMap(sumMap, data.currencies, displayCurrency), fontWeight = FontWeight.SemiBold)
                            }
                            if (expandedParent == pId) {
                                val subTotals = txList.groupBy { it.categoryId ?: pId }.map { (cid, list) ->
                                    Triple(cid, catMap[cid]?.name ?: pName, sumByCurrency(list))
                                }.sortedByDescending { it.third.values.sum() }
                                subTotals.forEach { (cid, cName, cMap) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clickable { if (cid != "uncategorized") onCategoryClick(cid) }.padding(start = 26.dp, top = 2.dp, bottom = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(cName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(fmtCurrencyMap(cMap, data.currencies, displayCurrency), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Accounts (Where is the balance?)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        items(activeAccounts, key = { it.id }) { acc ->
            val bal = balances[acc.id] ?: 0.0
            Card(modifier = Modifier.fillMaxWidth().clickable { onAccountClick(acc.id) }) {
                Row(
                    modifier = Modifier.padding(14.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(acc.name, fontWeight = FontWeight.Medium)
                        Text(
                            text = "${acc.groupType.replaceFirstChar { it.uppercase() }} · ${acc.currencyCode}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = fmtMoney(bal, acc.currencyCode, data.currencies),
                        fontWeight = FontWeight.Bold,
                        color = if (bal < 0.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
