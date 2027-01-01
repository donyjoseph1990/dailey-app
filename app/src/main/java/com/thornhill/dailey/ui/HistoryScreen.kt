package com.thornhill.dailey.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thornhill.dailey.data.*

private fun extractTargetBank(note: String?): String? {
    if (note.isNullOrBlank()) return null
    val idx = note.indexOf("→ ")
    if (idx < 0) return null
    return note.substring(idx + 2).trim().takeIf { it.isNotBlank() }
}

private fun noteWithoutTargetBank(note: String?): String? {
    if (note.isNullOrBlank()) return null
    val idx = note.indexOf(" · → ")
    return if (idx >= 0) note.substring(0, idx).trim().takeIf { it.isNotBlank() }
    else if (note.trimStart().startsWith("→ ")) null
    else note.trim().takeIf { it.isNotBlank() }
}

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
    val p = rememberDaileyPalette()
    var query by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf("all") }
    var localCatId by remember { mutableStateOf<String?>(null) }
    var showCatPicker by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

    LaunchedEffect(filterCategoryId) { if (filterCategoryId != null) localCatId = null }
    val activeCatId = localCatId ?: filterCategoryId

    val accMap = remember(data.accounts) { data.accounts.associateBy { it.id } }
    val catMap = remember(data.categories) { data.categories.associateBy { it.id } }
    val pickerCats = remember(data.categories, typeFilter) {
        data.categories.filter { !it.isDeleted && (typeFilter == "all" || it.type == typeFilter) }
    }

    val filtered = remember(data.transactions, query, typeFilter, filterAccountId, activeCatId, filterPoolId, catMap, accMap) {
        val q = query.trim().lowercase()
        data.transactions.filter { tx ->
            if (tx.isDeleted) return@filter false
            if (typeFilter != "all" && tx.txType != typeFilter) return@filter false
            if (filterAccountId != null && tx.accountId != filterAccountId && tx.toAccountId != filterAccountId) return@filter false
            if (activeCatId != null && tx.categoryId != activeCatId && catMap[tx.categoryId]?.parentId != activeCatId) return@filter false
            if (filterPoolId != null && tx.id != filterPoolId && tx.sourcePoolId != filterPoolId) return@filter false
            if (q.isNotEmpty()) {
                val cat = catMap[tx.categoryId]
                val parent = cat?.parentId?.let { catMap[it] }
                val match = (tx.title ?: "").lowercase().contains(q) ||
                    (tx.note ?: "").lowercase().contains(q) ||
                    (cat?.name?.lowercase()?.contains(q) == true) ||
                    (parent?.name?.lowercase()?.contains(q) == true) ||
                    (accMap[tx.accountId]?.name?.lowercase()?.contains(q) == true) ||
                    (accMap[tx.toAccountId]?.name?.lowercase()?.contains(q) == true)
                if (!match) return@filter false
            }
            true
        }
    }

    val visibleIds = remember(filtered) { filtered.map { it.id }.toSet() }
    val activeSelected = remember(selectedIds, visibleIds) { selectedIds.intersect(visibleIds) }
    val allVisibleSelected = visibleIds.isNotEmpty() && activeSelected.size == visibleIds.size
    val incTotals = remember(filtered) { sumByCurrency(filtered.filter { it.txType == "income" }) }
    val expTotals = remember(filtered) { sumByCurrency(filtered.filter { it.txType == "expense" }) }
    val hasAnyFilter = query.isNotBlank() || typeFilter != "all" || filterAccountId != null || activeCatId != null || filterPoolId != null

    fun exitSelection() { selectedIds = emptySet(); selectionMode = false }
    BackHandler(enabled = selectionMode) { exitSelection() }
    val grouped = remember(filtered) { filtered.groupBy { fmtDateHeader(it.txAt) } }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.height(4.dp))
        if (selectionMode) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { exitSelection() }) { Icon(Icons.Default.Close, "Cancel selection") }
                    Text("${activeSelected.size} selected", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { selectedIds = if (allVisibleSelected) emptySet() else visibleIds }, enabled = visibleIds.isNotEmpty()) {
                        Text(if (allVisibleSelected) "Clear" else "All", fontWeight = FontWeight.SemiBold)
                    }
                    IconButton(onClick = { confirmDelete = true }, enabled = activeSelected.isNotEmpty()) {
                        Icon(Icons.Default.Delete, "Delete selected", tint = if (activeSelected.isNotEmpty()) p.red else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("History", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                if (filtered.isNotEmpty()) {
                    Surface(onClick = { selectionMode = true }, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.height(34.dp)) {
                        Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                            Text("Select", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.blue)
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            DaileySearchBar(query = query, onQueryChange = { query = it }, placeholder = "Search note, bank, category...", modifier = Modifier.weight(1f))
            Surface(
                onClick = { showCatPicker = true },
                shape = RoundedCornerShape(22.dp),
                color = if (activeCatId != null) p.blue.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.height(44.dp)
            ) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        activeCatId?.let { catMap[it]?.name } ?: "Category",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (activeCatId != null) FontWeight.Bold else FontWeight.Medium,
                        color = if (activeCatId != null) p.blue else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 92.dp)
                    )
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(16.dp), tint = if (activeCatId != null) p.blue else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DaileyFilterPill("All", typeFilter == "all", p.blue, { typeFilter = "all" })
            DaileyFilterPill("Expense", typeFilter == "expense", p.red, { typeFilter = "expense" })
            DaileyFilterPill("Income", typeFilter == "income", p.green, { typeFilter = "income" })
            DaileyFilterPill("Transfer", typeFilter == "transfer", p.teal, { typeFilter = "transfer" })
            if (filterAccountId != null || filterPoolId != null) {
                val chipTxt = if (filterAccountId != null) "Acc: ${accMap[filterAccountId]?.name ?: ""}" else "Pool"
                Surface(onClick = onClearFilters, shape = RoundedCornerShape(20.dp), color = p.amber.copy(alpha = 0.18f), modifier = Modifier.height(34.dp)) {
                    Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(chipTxt, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.amber)
                        Icon(Icons.Default.Close, "Clear", Modifier.size(14.dp), tint = p.amber)
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${filtered.size} entries", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (hasAnyFilter) {
                    Text("Reset", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = p.blue, modifier = Modifier.clickable {
                        query = ""; typeFilter = "all"; localCatId = null; onClearFilters()
                    })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (incTotals.isNotEmpty()) Text("+${fmtCurrencyMap(incTotals, data.currencies, displayCurrency)}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.green, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (expTotals.isNotEmpty()) Text("-${fmtCurrencyMap(expTotals, data.currencies, displayCurrency)}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.red, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 2.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (grouped.isEmpty()) {
                item {
                    Text("No entries match your search/filter.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 24.dp))
                }
            }
            grouped.forEach { (dayLabel, list) ->
                item(key = "hdr_$dayLabel") {
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(dayLabel.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, color = p.blue)
                        Text("${list.size}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(list, key = { it.id }) { tx ->
                    val isSelected = activeSelected.contains(tx.id)
                    val accent = txTypeColor(tx.txType, p)
                    val cat = catMap[tx.categoryId]
                    val parent = cat?.parentId?.let { catMap[it] }
                    val titleText = when (tx.txType) {
                        "transfer" -> "${accMap[tx.accountId]?.name ?: ""} → ${accMap[tx.toAccountId]?.name ?: ""}"
                        else -> if (parent != null) cat.name else (cat?.name ?: tx.title ?: tx.txType.replaceFirstChar { it.uppercase() })
                    }
                    val targetBank = extractTargetBank(tx.note)
                    val cleanNote = noteWithoutTargetBank(tx.note)
                    val amtPrefix = when (tx.txType) { "expense" -> "-"; "income" -> "+"; else -> "" }

                    DaileyAccentCard(
                        accent = if (isSelected) p.blue else accent,
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        highlighted = isSelected,
                        onClick = {
                            if (selectionMode) selectedIds = if (isSelected) selectedIds - tx.id else selectedIds + tx.id
                            else onEditTx(tx)
                        },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            selectionMode = true
                            selectedIds = if (isSelected) selectedIds - tx.id else selectedIds + tx.id
                        }
                    ) {
                        Row(Modifier.fillMaxWidth().padding(start = if (selectionMode) 2.dp else 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (selectionMode) {
                                Checkbox(checked = isSelected, onCheckedChange = { c -> selectedIds = if (c) selectedIds + tx.id else selectedIds - tx.id })
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(titleText, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                    Text("$amtPrefix${fmtMoney(tx.amount, tx.currencyCode, data.currencies)}", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = accent)
                                }
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    DaileyBadge(tx.txType.uppercase(), accent)
                                    if (parent != null) DaileyBadge(parent.name, MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (targetBank != null) DaileyBadge("→ $targetBank", p.teal)
                                    if (tx.isDirty) DaileyBadge("PENDING SYNC", p.amber)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    val leftFoot = buildString {
                                        append(fmtDateTime(tx.txAt))
                                        accMap[tx.accountId]?.name?.let { append(" · $it") }
                                    }
                                    Text(leftFoot, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                    if (cleanNote != null && !cleanNote.equals(titleText, ignoreCase = true)) {
                                        Text(cleanNote, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCatPicker) {
        DaileyCategoryPickerDialog(
            title = "Filter by Category",
            categories = pickerCats,
            selectedCategoryId = activeCatId,
            onSelect = { id -> localCatId = id; if (id == null && filterCategoryId != null) onClearFilters() },
            onDismiss = { showCatPicker = false }
        )
    }

    if (confirmDelete && activeSelected.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${activeSelected.size} ${if (activeSelected.size == 1) "entry" else "entries"}?", fontWeight = FontWeight.Bold) },
            text = { Text("Selected entries will be removed from History and balances, and synced to cloud.") },
            confirmButton = {
                Button(
                    onClick = { onDeleteTransactions(activeSelected.toList()); confirmDelete = false; exitSelection() },
                    colors = ButtonDefaults.buttonColors(containerColor = p.red, contentColor = MaterialTheme.colorScheme.onError)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}
