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
    val balances = remember(data.accounts, data.transactions) { computeBalances(data.accounts, data.transactions) }

    val startInstant = remember(period, monthStartDay) { periodStartInstant(period, monthStartDay) }
    val periodTxs = remember(data.transactions, startInstant) {
        data.transactions.filter { tx ->
            !tx.isDeleted && (startInstant == null || !parseInstant(tx.txAt).isBefore(startInstant))
        }
    }

    val incomeTxs = remember(periodTxs) { periodTxs.filter { it.txType == "income" } }
    val expenseTxs = remember(periodTxs) { periodTxs.filter { it.txType == "expense" } }

    val totalNetBase = remember(activeAccounts, balances, displayCurrency, data.currencies) {
        activeAccounts.filter { it.isIncludedInTotal }.sumOf { acc ->
            convertAmount(balances[acc.id] ?: 0.0, acc.currencyCode, displayCurrency, data.currencies)
        }
    }
    val cardDueBase = remember(activeAccounts, balances, displayCurrency, data.currencies) {
        activeAccounts.filter { it.groupType == "card" && (balances[it.id] ?: 0.0) < 0.0 }.sumOf { acc ->
            convertAmount(-(balances[acc.id] ?: 0.0), acc.currencyCode, displayCurrency, data.currencies)
        }
    }
    val perCurrencyTotals = remember(activeAccounts, balances) {
        activeAccounts.filter { it.isIncludedInTotal }
            .groupBy { it.currencyCode }
            .mapValues { (_, list) -> list.sumOf { balances[it.id] ?: 0.0 } }
    }

    val totalIncome = remember(incomeTxs, displayCurrency, data.currencies) {
        incomeTxs.sumOf { convertAmount(it.amount, it.currencyCode, displayCurrency, data.currencies) }
    }
    val totalExpense = remember(expenseTxs, displayCurrency, data.currencies) {
        expenseTxs.sumOf { convertAmount(it.amount, it.currencyCode, displayCurrency, data.currencies) }
    }
    val spentRatio = if (totalIncome > 0) (totalExpense / totalIncome).toFloat() else if (totalExpense > 0) 1f else 0f

    // Group expenses by parent category
    val parentExpenseTotals = remember(expenseTxs, catMap, displayCurrency, data.currencies) {
        val grouped = mutableMapOf<String, MutableList<TransactionItem>>()
        for (tx in expenseTxs) {
            val cat = catMap[tx.categoryId]
            val pId = cat?.parentId ?: cat?.id ?: "uncategorized"
            grouped.getOrPut(pId) { mutableListOf() }.add(tx)
        }
        grouped.map { (pId, list) ->
            val sum = list.sumOf { convertAmount(it.amount, it.currencyCode, displayCurrency, data.currencies) }
            Triple(pId, catMap[pId]?.name ?: "Uncategorized", sum to list)
        }.sortedByDescending { it.third.first }
    }

    var expandedParent by remember { mutableStateOf<String?>(null) }
    var showAllIncomes by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp)
    ) {
        // Header + sync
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

        // Period selector
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PeriodFilter.entries.forEach { pf ->
                    FilterChip(selected = period == pf, onClick = { onPeriodChange(pf) }, label = { Text(pf.label) })
                }
            }
        }

        // Card 1: Net Balance
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Net Balance ($displayCurrency)", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = fmtMoney(totalNetBase, displayCurrency, data.currencies),
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold
                    )
                    if (perCurrencyTotals.isNotEmpty()) {
                        Text(
                            text = perCurrencyTotals.entries.joinToString("  •  ") { (code, amt) ->
                                fmtMoney(amt, code, data.currencies)
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (cardDueBase > 0.01) {
                        Text(
                            text = "Card Due: ${fmtMoney(cardDueBase, displayCurrency, data.currencies)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // Card 2: Income (Source + Date/Time + Pool spent/left)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Income Sources", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = fmtMoney(totalIncome, displayCurrency, data.currencies),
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
                            val linkedExpenses = data.transactions.filter { !it.isDeleted && it.txType == "expense" && it.sourcePoolId == inc.id }
                            val spentFromPool = linkedExpenses.sumOf {
                                convertAmount(it.amount, it.currencyCode, inc.currencyCode, data.currencies)
                            }
                            HorizontalDivider()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onIncomePoolClick(inc.id) }
                                    .padding(vertical = 4.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(srcName, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(fmtMoney(inc.amount, inc.currencyCode, data.currencies), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                }
                                Text("${fmtDateTime(inc.txAt)} · $accName", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (linkedExpenses.isNotEmpty()) {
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

        // Card 3: Expense vs Income
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Expenses", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = fmtMoney(totalExpense, displayCurrency, data.currencies),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        FilledTonalButton(onClick = { onQuickAdd("expense") }) { Text("+ Expense") }
                    }
                    LinearProgressIndicator(
                        progress = { spentRatio.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
                        color = if (spentRatio > 1f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                    val pct = (spentRatio * 100).toInt()
                    val leftNet = totalIncome - totalExpense
                    Text(
                        text = if (totalIncome > 0) "$pct% of income spent  •  Balance: ${fmtMoney(leftNet, displayCurrency, data.currencies)}"
                        else "Balance this period: ${fmtMoney(leftNet, displayCurrency, data.currencies)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (parentExpenseTotals.isEmpty()) {
                        Text("No expenses recorded in this period.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        parentExpenseTotals.forEach { (pId, pName, pair) ->
                            val (sum, txList) = pair
                            HorizontalDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expandedParent = if (expandedParent == pId) null else pId }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        if (expandedParent == pId) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        null, modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(pName, fontWeight = FontWeight.Medium)
                                }
                                Text(fmtMoney(sum, displayCurrency, data.currencies), fontWeight = FontWeight.SemiBold)
                            }
                            if (expandedParent == pId) {
                                val subTotals = txList.groupBy { it.categoryId ?: pId }.map { (cid, list) ->
                                    val cName = catMap[cid]?.name ?: pName
                                    val cSum = list.sumOf { convertAmount(it.amount, it.currencyCode, displayCurrency, data.currencies) }
                                    Triple(cid, cName, cSum)
                                }.sortedByDescending { it.third }
                                subTotals.forEach { (cid, cName, cSum) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { if (cid != "uncategorized") onCategoryClick(cid) }
                                            .padding(start = 26.dp, top = 2.dp, bottom = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(cName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(fmtMoney(cSum, displayCurrency, data.currencies), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Card 4: Account Balances
        item {
            Text("Accounts (Where is the balance?)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        items(activeAccounts, key = { it.id }) { acc ->
            val bal = balances[acc.id] ?: 0.0
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onAccountClick(acc.id) }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(acc.name, fontWeight = FontWeight.Medium)
                        Text("${acc.groupType.replaceFirstChar { it.uppercase() }} · ${acc.currencyCode}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = fmtMoney(bal, acc.currencyCode, data.currencies),
                            fontWeight = FontWeight.Bold,
                            color = if (bal < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                        if (acc.currencyCode != displayCurrency) {
                            val conv = convertAmount(bal, acc.currencyCode, displayCurrency, data.currencies)
                            Text("≈ ${fmtMoney(conv, displayCurrency, data.currencies)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
