package com.thornhill.dailey.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.ui.unit.sp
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
    val p = rememberDaileyPalette()
    val activeAccounts = remember(data.accounts) { data.accounts.filter { !it.isDeleted } }
    val activeCats = remember(data.categories) { data.categories.filter { !it.isDeleted } }
    val catMap = remember(activeCats) { activeCats.associateBy { it.id } }
    val accMap = remember(activeAccounts) { activeAccounts.associateBy { it.id } }
    val balances = remember(data.accounts, data.transactions) { computeBalances(data.accounts, data.transactions) }

    val startInstant = remember(period, monthStartDay) { periodStartInstant(period, monthStartDay) }
    val periodTxs = remember(data.transactions, startInstant) {
        data.transactions.filter { !it.isDeleted && (startInstant == null || !parseInstant(it.txAt).isBefore(startInstant)) }
    }
    val incomeTxs = remember(periodTxs) { periodTxs.filter { it.txType == "income" } }
    val expenseTxs = remember(periodTxs) { periodTxs.filter { it.txType == "expense" } }
    val transferTxs = remember(periodTxs) { periodTxs.filter { it.txType == "transfer" } }
    val linkedByPool = remember(data.transactions) {
        data.transactions.filter { !it.isDeleted && it.txType == "expense" && it.sourcePoolId != null }.groupBy { it.sourcePoolId!! }
    }

    val currencyCodes = remember(activeAccounts, displayCurrency) {
        val codes = activeAccounts.map { it.currencyCode }
        if (codes.isEmpty()) listOf(displayCurrency) else orderCurrencies(codes, displayCurrency)
    }
    val perCurrencyBalances = remember(activeAccounts, balances) {
        activeAccounts.groupBy { it.currencyCode }.mapValues { (_, list) -> list.sumOf { balances[it.id] ?: 0.0 } }
    }
    val cardDueByCurrency = remember(activeAccounts, balances) {
        activeAccounts.filter { it.groupType == "card" && (balances[it.id] ?: 0.0) < 0.0 }
            .groupBy { it.currencyCode }.mapValues { (_, list) -> list.sumOf { -(balances[it.id] ?: 0.0) } }
    }
    val incomeByCur = remember(incomeTxs) { sumByCurrency(incomeTxs) }
    val expenseByCur = remember(expenseTxs) { sumByCurrency(expenseTxs) }
    val (sentByCur, recvByCur) = remember(transferTxs, accMap) {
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
    val expenseGroupsByCur = remember(expenseTxs, catMap) {
        expenseTxs.groupBy { it.currencyCode }.map { (code, curList) ->
            val curTotal = curList.sumOf { it.amount }
            val curLatest = curList.maxOfOrNull { parseInstant(it.txAt).toEpochMilli() } ?: 0L
            val parents = curList.groupBy { tx ->
                val cat = catMap[tx.categoryId]
                cat?.parentId ?: cat?.id ?: "uncategorized"
            }.map { (pId, pList) ->
                val pSum = pList.sumOf { it.amount }
                val pLatest = pList.maxOfOrNull { parseInstant(it.txAt).toEpochMilli() } ?: 0L
                Triple(pId to (catMap[pId]?.name ?: "Uncategorized"), pSum to pLatest, pList)
            }.sortedByDescending { it.second.second }
            Triple(code to curTotal, curLatest, parents)
        }.sortedByDescending { it.second }
    }

    var expandedParent by remember { mutableStateOf<String?>(null) }
    var showAllIncomes by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 112.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Dailey", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val dotColor = if (syncing) p.amber else if (syncStatus.startsWith("Synced")) p.green else p.amber
                        Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                        Text(syncStatus, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Surface(
                    onClick = onSyncClick, enabled = !syncing, shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.height(38.dp)
                ) {
                    Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (syncing) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Default.Refresh, "Sync", Modifier.size(16.dp), tint = p.blue)
                        Text(if (syncing) "Syncing" else "Sync", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }

        item {
            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    PeriodFilter.entries.forEach { pf ->
                        val sel = period == pf
                        Surface(
                            onClick = { onPeriodChange(pf) }, shape = RoundedCornerShape(18.dp),
                            color = if (sel) p.blue.copy(alpha = 0.2f) else androidx.compose.ui.graphics.Color.Transparent,
                            modifier = Modifier.weight(1f).height(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(pf.label, fontSize = 12.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) p.blue else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        item {
            DaileyAccentCard(accent = p.blue, highlighted = true) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (currencyCodes.size <= 1) "BALANCE" else "BALANCES", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = p.blue)
                        DaileyBadge("${period.label.uppercase()}", p.blue)
                    }
                    currencyCodes.forEachIndexed { idx, code ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        val bal = perCurrencyBalances[code] ?: 0.0
                        val inc = incomeByCur[code] ?: 0.0
                        val exp = expenseByCur[code] ?: 0.0
                        val sent = sentByCur[code] ?: 0.0
                        val recv = recvByCur[code] ?: 0.0
                        val due = cardDueByCurrency[code] ?: 0.0
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(currencyLabel(code), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    fmtMoney(bal, code, data.currencies), fontSize = 23.sp, fontWeight = FontWeight.ExtraBold,
                                    color = if (bal < 0.0) p.red else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (inc > 0.0 || exp > 0.0 || sent > 0.0 || recv > 0.0 || due > 0.01) {
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (inc > 0.0) DaileyBadge("In +${fmtMoney(inc, code, data.currencies)}", p.green)
                                    if (exp > 0.0) DaileyBadge("Exp -${fmtMoney(exp, code, data.currencies)}", p.red)
                                    if (sent > 0.0) DaileyBadge("Sent -${fmtMoney(sent, code, data.currencies)}", p.amber)
                                    if (recv > 0.0) DaileyBadge("Recv +${fmtMoney(recv, code, data.currencies)}", p.teal)
                                    if (due > 0.01) DaileyBadge("Card Due ${fmtMoney(due, code, data.currencies)}", p.red)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            DaileyAccentCard(accent = p.green) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("INCOME SOURCES", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = p.green)
                            Text(fmtCurrencyMap(incomeByCur, data.currencies, displayCurrency), fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Surface(onClick = { onQuickAdd("income") }, shape = RoundedCornerShape(10.dp), color = p.green.copy(alpha = 0.16f)) {
                            Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Icon(Icons.Default.Add, null, Modifier.size(14.dp), tint = p.green)
                                Text("Income", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.green)
                            }
                        }
                    }
                    if (incomeTxs.isEmpty()) {
                        Text("No income recorded in this period.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        val listToShow = if (showAllIncomes) incomeTxs else incomeTxs.take(5)
                        listToShow.forEach { inc ->
                            val srcName = catMap[inc.categoryId]?.name ?: inc.title ?: "Income"
                            val accName = accMap[inc.accountId]?.name ?: ""
                            val linked = linkedByPool[inc.id].orEmpty()
                            val spentFromPool = linked.sumOf { convertAmount(it.amount, it.currencyCode, inc.currencyCode, data.currencies) }
                            val ratio = if (inc.amount > 0.0) (spentFromPool / inc.amount).toFloat() else 0f

                            Surface(
                                onClick = { onIncomePoolClick(inc.id) },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(srcName, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                        Text("+${fmtMoney(inc.amount, inc.currencyCode, data.currencies)}", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = p.green)
                                    }
                                    Text("${fmtDateTime(inc.txAt)} · $accName", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (linked.isNotEmpty()) {
                                        val left = inc.amount - spentFromPool
                                        LinearProgressIndicator(
                                            progress = { ratio.coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                            color = if (left < 0.0) p.red else p.blue,
                                            trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            DaileyBadge("Spent ${fmtMoney(spentFromPool, inc.currencyCode, data.currencies)}", p.red)
                                            DaileyBadge("Left ${fmtMoney(left, inc.currencyCode, data.currencies)}", if (left < 0.0) p.red else p.green)
                                        }
                                    }
                                }
                            }
                        }
                        if (incomeTxs.size > 5) {
                            TextButton(onClick = { showAllIncomes = !showAllIncomes }, contentPadding = PaddingValues(0.dp)) {
                                Text(if (showAllIncomes) "Show less" else "Show all ${incomeTxs.size} incomes", fontSize = 12.sp, color = p.green)
                            }
                        }
                    }
                }
            }
        }

        item {
            DaileyAccentCard(accent = p.red) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("EXPENSES", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = p.red)
                            Text(
                                if (expenseGroupsByCur.size > 1) "Separate by currency · Latest first" else "Latest first",
                                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(onClick = { onQuickAdd("expense") }, shape = RoundedCornerShape(10.dp), color = p.red.copy(alpha = 0.16f)) {
                            Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Icon(Icons.Default.Add, null, Modifier.size(14.dp), tint = p.red)
                                Text("Expense", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.red)
                            }
                        }
                    }
                    if (expenseGroupsByCur.isEmpty()) {
                        Text("No expenses recorded in this period.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        expenseGroupsByCur.forEachIndexed { idx, (codeTotal, _, parents) ->
                            val (code, curTotal) = codeTotal
                            val inc = incomeByCur[code] ?: 0.0
                            val ratio = if (inc > 0.0) (curTotal / inc).toFloat() else 1f
                            val barColor = if (inc > 0.0 && curTotal > inc) p.red else p.blue
                            if (idx > 0) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(code, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
                                    DaileyBadge(
                                        text = if (inc > 0.0) "${fmtMoney(curTotal, code, data.currencies)} · ${fmtPct(curTotal, inc)} spent"
                                        else "${fmtMoney(curTotal, code, data.currencies)} spent",
                                        color = barColor
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { ratio.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                                    color = barColor,
                                    trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                )
                                parents.forEach { (idName, sumLatest, txList) ->
                                    val (pId, pName) = idName
                                    val pSum = sumLatest.first
                                    val latestIso = txList.maxByOrNull { parseInstant(it.txAt).toEpochMilli() }?.txAt
                                    val share = (pSum / curTotal.coerceAtLeast(0.01)).toFloat().coerceIn(0f, 1f)
                                    val expKey = "${code}_$pId"
                                    val isExp = expandedParent == expKey
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (isExp) 0.9f else 0.55f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(Modifier.fillMaxWidth()) {
                                            Column(
                                                Modifier.fillMaxWidth().clickable { expandedParent = if (isExp) null else expKey }.padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                        Icon(if (isExp) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        Spacer(Modifier.width(4.dp))
                                                        Column {
                                                            Text(pName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            if (latestIso != null) {
                                                                Text(fmtDateTime(latestIso), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f), maxLines = 1)
                                                            }
                                                        }
                                                    }
                                                    Text(fmtMoney(pSum, code, data.currencies), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.red)
                                                }
                                                LinearProgressIndicator(
                                                    progress = { share },
                                                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                                                    color = p.red.copy(alpha = 0.75f),
                                                    trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                                                )
                                            }
                                            if (isExp) {
                                                val subTotals = txList.groupBy { it.categoryId ?: pId }.map { (cid, list) ->
                                                    val sLatest = list.maxOfOrNull { parseInstant(it.txAt).toEpochMilli() } ?: 0L
                                                    Triple(cid, catMap[cid]?.name ?: pName, list.sumOf { it.amount } to sLatest)
                                                }.sortedByDescending { it.third.second }
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                                Column(Modifier.padding(start = 26.dp, end = 10.dp, top = 6.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    subTotals.forEach { (cid, cName, cSumLatest) ->
                                                        Row(
                                                            Modifier.fillMaxWidth().clickable { if (cid != "uncategorized") onCategoryClick(cid) },
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(cName, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                                            Text(fmtMoney(cSumLatest.first, code, data.currencies), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (activeAccounts.size == 1) "ACCOUNT" else "ACCOUNTS", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                DaileyBadge("${activeAccounts.size} active", p.blue)
            }
        }
        items(activeAccounts, key = { it.id }) { acc ->
            val bal = balances[acc.id] ?: 0.0
            val grpColor = accountGroupColor(acc.groupType, p)
            DaileyAccentCard(accent = grpColor, onClick = { onAccountClick(acc.id) }) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(acc.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Text(fmtMoney(bal, acc.currencyCode, data.currencies), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = if (bal < 0.0) p.red else MaterialTheme.colorScheme.onSurface)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DaileyBadge(acc.groupType.uppercase(), grpColor)
                        DaileyBadge(acc.currencyCode, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
