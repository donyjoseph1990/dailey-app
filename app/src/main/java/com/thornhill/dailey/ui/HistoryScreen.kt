package com.thornhill.dailey.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thornhill.dailey.data.*

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(
    data: AppData,
    displayCurrency: String,
    filterAccountId: String?,
    filterCategoryId: String?,
    filterPoolId: String?,
    onClearFilters: () -> Unit,
    onEditTx: (TransactionItem) -> Unit,
    onDeleteTransactions: (List<String>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf("all") }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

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
                val toAccName = accMap[tx.toAccountId]?.name?.lowercase() ?: ""
                val match = (tx.title ?: "").lowercase().contains(q) ||
                    (tx.note ?: "").lowercase().contains(q) ||
                    catName.contains(q) || accName.contains(q) || toAccName.contains(q)
                if (!match) return@filter false
            }
            true
        }
    }

    val visibleIds = remember(filtered) { filtered.map { it.id }.toSet() }
    val activeSelected = remember(selectedIds, visibleIds) { selectedIds.intersect(visibleIds) }
    val allVisibleSelected = visibleIds.isNotEmpty() && activeSelected.size == visibleIds.size

    fun exitSelection() {
        selectedIds = emptySet()
        selectionMode = false
    }

    BackHandler(enabled = selectionMode) {
        exitSelection()
    }

    val grouped = remember(filtered) { filtered.groupBy { fmtDateHeader(it.txAt) } }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))

        if (selectionMode) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { exitSelection() }) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel selection")
                    }
                    Text(
                        text = "${activeSelected.size} selected",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            selectedIds = if (allVisibleSelected) emptySet() else visibleIds
                        },
                        enabled = visibleIds.isNotEmpty()
                    ) {
                        Text(if (allVisibleSelected) "Clear" else "All")
                    }
                    IconButton(
                        onClick = { confirmDelete = true },
                        enabled = activeSelected.isNotEmpty()
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete selected",
                            tint = if (activeSelected.isNotEmpty()) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("History", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                if (filtered.isNotEmpty()) {
                    TextButton(onClick = { selectionMode = true }) {
                        Text("Select")
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            placeholder = { Text("Search note, category, account...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
                    Text(
                        "No entries found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 24.dp)
                    )
                }
            }
            grouped.forEach { (dayLabel, list) ->
                item {
                    Text(
                        dayLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(list, key = { it.id }) { tx ->
                    val isSelected = activeSelected.contains(tx.id)
                    val label = when (tx.txType) {
                        "transfer" -> "${accMap[tx.accountId]?.name ?: ""} → ${accMap[tx.toAccountId]?.name ?: ""}"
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
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CardDefaults.shape)
                            .combinedClickable(
                                onClick = {
                                    if (selectionMode) {
                                        selectedIds = if (isSelected) selectedIds - tx.id else selectedIds + tx.id
                                    } else {
                                        onEditTx(tx)
                                    }
                                },
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    selectionMode = true
                                    selectedIds = if (isSelected) selectedIds - tx.id else selectedIds + tx.id
                                }
                            ),
                        colors = if (isSelected) {
                            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                        } else {
                            CardDefaults.cardColors()
                        },
                        border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(
                                    start = if (selectionMode) 4.dp else 14.dp,
                                    end = 14.dp,
                                    top = 14.dp,
                                    bottom = 14.dp
                                )
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (selectionMode) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { checked ->
                                        selectedIds = if (checked) selectedIds + tx.id else selectedIds - tx.id
                                    }
                                )
                            }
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

    if (confirmDelete && activeSelected.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = {
                Text("Delete ${activeSelected.size} ${if (activeSelected.size == 1) "entry" else "entries"}?")
            },
            text = {
                Text("Selected entries will be removed from History and balances, and synced to cloud.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteTransactions(activeSelected.toList())
                        confirmDelete = false
                        exitSelection()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
