package com.thornhill.dailey.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thornhill.dailey.data.*

@Composable
fun DaileyAccountsScreen(
    data: AppData,
    displayCurrency: String,
    onAccountClick: (String) -> Unit,
    onUpsertAccount: (AccountItem) -> Unit,
    onDeleteAccount: (AccountItem) -> Unit
) {
    val p = rememberDaileyPalette()
    var query by remember { mutableStateOf("") }
    var groupFilter by remember { mutableStateOf("all") }
    var editing by remember { mutableStateOf<AccountItem?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    val active = remember(data.accounts) { data.accounts.filter { !it.isDeleted } }
    val balances = remember(data.accounts, data.transactions) { computeBalances(data.accounts, data.transactions) }

    val filtered = remember(active, query, groupFilter, displayCurrency) {
        val q = query.trim().lowercase()
        active.filter { acc ->
            if (groupFilter != "all" && !acc.groupType.equals(groupFilter, ignoreCase = true)) return@filter false
            if (q.isNotEmpty()) {
                val hit = acc.name.lowercase().contains(q) ||
                    acc.groupType.lowercase().contains(q) ||
                    acc.currencyCode.lowercase().contains(q)
                if (!hit) return@filter false
            }
            true
        }.sortedWith(compareBy({ it.currencyCode != displayCurrency }, { it.currencyCode != "SAR" }, { it.currencyCode }, { it.groupType }, { it.name.lowercase() }))
    }
    val totalsByCur = remember(filtered, balances) {
        filtered.groupBy { it.currencyCode }.mapValues { (_, list) -> list.sumOf { balances[it.id] ?: 0.0 } }
    }
    val hasFilter = query.isNotBlank() || groupFilter != "all"

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Accounts", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Surface(onClick = { editing = null; showEditor = true }, shape = RoundedCornerShape(20.dp), color = p.blue.copy(alpha = 0.18f), modifier = Modifier.height(36.dp)) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.Add, null, Modifier.size(16.dp), tint = p.blue)
                    Text("Add", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.blue)
                }
            }
        }

        DaileySearchBar(query = query, onQueryChange = { query = it }, placeholder = "Search bank, savings, currency...", modifier = Modifier.fillMaxWidth())

        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("all" to "All", "bank" to "Bank", "cash" to "Cash", "savings" to "Savings", "card" to "Card", "wallet" to "Wallet", "loan" to "Loan").forEach { (key, lbl) ->
                val col = if (key == "all") p.blue else accountGroupColor(key, p)
                DaileyFilterPill(lbl, groupFilter == key, col, { groupFilter = key })
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (hasFilter) "${filtered.size} of ${active.size} accounts" else "${active.size} accounts", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (hasFilter) {
                    Text("Reset", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = p.blue, modifier = Modifier.clickable { query = ""; groupFilter = "all" })
                }
            }
            Text(
                if (totalsByCur.isEmpty()) "—" else fmtCurrencyMap(totalsByCur, data.currencies, displayCurrency),
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }

        LazyColumn(contentPadding = PaddingValues(top = 2.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
            if (filtered.isEmpty()) {
                item {
                    Text("No accounts match your search/filter.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 24.dp))
                }
            }
            items(filtered, key = { it.id }) { acc ->
                val bal = balances[acc.id] ?: 0.0
                val accent = accountGroupColor(acc.groupType, p)
                DaileyAccentCard(accent = if (bal < 0.0 && acc.groupType == "card") p.red else accent, onClick = { onAccountClick(acc.id) }) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(acc.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                            Text(fmtMoney(bal, acc.currencyCode, data.currencies), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = if (bal < 0.0) p.red else MaterialTheme.colorScheme.onSurface)
                        }
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            DaileyBadge(acc.groupType.uppercase(), accent)
                            DaileyBadge(acc.currencyCode, MaterialTheme.colorScheme.onSurfaceVariant)
                            if (acc.groupType == "card" && acc.cardLimit != null && acc.cardLimit > 0.0) {
                                DaileyBadge("Limit ${fmtMoney(acc.cardLimit, acc.currencyCode, data.currencies)}", p.blue)
                            }
                            if (!acc.isIncludedInTotal) DaileyBadge("EXCLUDED", p.amber)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            val hint = if (acc.groupType == "card" && acc.dueDay != null) "Stmt ${acc.settlementDay ?: "—"} · Due day ${acc.dueDay}" else "Tap to view transactions"
                            Text(hint, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Surface(onClick = { editing = acc; showEditor = true }, shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Default.Edit, "Edit", Modifier.size(13.dp), tint = accent)
                                    Text("Edit", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = accent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        AccountEditorDialog(
            existing = editing,
            currencies = data.currencies,
            onDismiss = { showEditor = false; editing = null },
            onSave = { acc -> onUpsertAccount(acc); showEditor = false; editing = null },
            onDelete = { acc -> onDeleteAccount(acc); showEditor = false; editing = null }
        )
    }
}
