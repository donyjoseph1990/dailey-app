package com.thornhill.dailey.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thornhill.dailey.data.*

@Composable
fun HistoryScreen(
    data: AppData,
    displayCurrency: String,
    filterAccountId: String?,
    filterCategoryId: String?,
    filterPoolId: String?,
    onClearFilters: () -> Unit,
    onEditTx: (TransactionItem) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf("all") }

    val accMap = remember(data.accounts) { data.accounts.associateBy { it.id } }
    val catMap = remember(data.categories) { data.categories.associateBy { it.id } }

    val filtered = remember(data.transactions, query, typeFilter, filterAccountId, filterCategoryId, filterPoolId) {
        data.transactions.filter { tx ->
            if (tx.isDeleted) return@filter false
            if (typeFilter != "all" && tx.txType != typeFilter) return@filter false
            if (filterAccountId != null && tx.accountId != filterAccountId && tx.toAccountId != filterAccountId) return@filter false
            if (filterCategoryId != null && tx.categoryId != filterCategoryId) return@filter false
            if (filterPoolId != null && tx.id != filterPoolId && tx.sourcePoolId != filterPoolId) return@filter false
            if (query.isNotBlank()) {
                val q = query.trim().lowercase()
                val catName = catMap[tx.categoryId]?.name?.lowercase() ?: ""
                val accName = accMap[tx.accountId]?.name?.lowercase() ?: ""
                val match = (tx.title ?: "").lowercase().contains(q) ||
                    (tx.note ?: "").lowercase().contains(q) ||
                    catName.contains(q) || accName.contains(q)
                if (!match) return@filter false
            }
            true
        }
    }

    val grouped = remember(filtered) { filtered.groupBy { fmtDateHeader(it.txAt) } }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        Text("History", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            placeholder = { Text("Search notes, category, account...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("all" to "All", "expense" to "Expense", "income" to "Income", "transfer" to "Transfer").forEach { (k, label) ->
                FilterChip(selected = typeFilter == k, onClick = { typeFilter = k }, label = { Text(label) })
            }
        }
        if (filterAccountId != null || filterCategoryId != null || filterPoolId != null) {
            InputChip(
                selected = true,
                onClick = onClearFilters,
                label = {
                    val label = when {
                        filterAccountId != null -> "Account: ${accMap[filterAccountId]?.name ?: ""}"
                        filterCategoryId != null -> "Category: ${catMap[filterCategoryId]?.name ?: ""}"
                        else -> "Income Pool Filter"
                    }
                    Text(label)
                },
                trailingIcon = { Icon(Icons.Default.Close, "Clear", Modifier.size(16.dp)) }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (grouped.isEmpty()) {
                item {
                    Text("No entries found.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 24.dp))
                }
            }
            grouped.forEach { (dayLabel, list) ->
                item {
                    Text(dayLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                }
                items(list, key = { it.id }) { tx ->
                    val label = when (tx.txType) {
                        "transfer" -> "Transfer: ${accMap[tx.accountId]?.name ?: ""} → ${accMap[tx.toAccountId]?.name ?: ""}"
                        else -> catMap[tx.categoryId]?.name ?: tx.title ?: tx.txType.replaceFirstChar { it.uppercase() }
                    }
                    val sub = buildString {
                        append(fmtDateTime(tx.txAt))
                        accMap[tx.accountId]?.name?.let { append(" · $it") }
                        tx.title?.takeIf { it.isNotBlank() && it != label }?.let { append(" · $it") }
                    }
                    val amtColor = when (tx.txType) {
                        "income" -> MaterialTheme.colorScheme.primary
                        "expense" -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    Card(modifier = Modifier.fillMaxWidth().clickable { onEditTx(tx) }) {
                        Row(
                            modifier = Modifier.padding(14.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(label, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = (if (tx.txType == "expense") "-" else if (tx.txType == "income") "+" else "") +
                                        fmtMoney(tx.amount, tx.currencyCode, data.currencies),
                                    color = amtColor,
                                    fontWeight = FontWeight.Bold
                                )
                                if (tx.isDirty) {
                                    Text("Pending sync", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
