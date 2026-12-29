package com.thornhill.dailey.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.thornhill.dailey.data.*
import java.util.UUID

@Composable
fun AccountsScreen(
    data: AppData,
    displayCurrency: String,
    onAccountClick: (String) -> Unit,
    onAddAccount: (AccountItem) -> Unit
) {
    val active = remember(data.accounts) { data.accounts.filter { !it.isDeleted } }
    val balances = remember(data.accounts, data.transactions) { computeBalances(data.accounts, data.transactions) }
    var showAdd by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Accounts", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            FilledTonalButton(onClick = { showAdd = true }) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add")
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(active, key = { it.id }) { acc ->
                val bal = balances[acc.id] ?: 0.0
                Card(modifier = Modifier.fillMaxWidth().clickable { onAccountClick(acc.id) }) {
                    Row(Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(acc.name, fontWeight = FontWeight.Medium)
                            Text("${acc.groupType.replaceFirstChar { it.uppercase() }} · ${acc.currencyCode}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(fmtMoney(bal, acc.currencyCode, data.currencies), fontWeight = FontWeight.Bold, color = if (bal < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                            if (acc.currencyCode != displayCurrency) {
                                Text("≈ ${fmtMoney(convertAmount(bal, acc.currencyCode, displayCurrency, data.currencies), displayCurrency, data.currencies)}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var group by remember { mutableStateOf("bank") }
        var currency by remember { mutableStateOf(data.currencies.firstOrNull()?.code ?: "SAR") }
        var opening by remember { mutableStateOf("0") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add Account") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Account Name") }, singleLine = true)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("cash", "bank", "card", "savings", "wallet", "loan").forEach { g ->
                            FilterChip(selected = group == g, onClick = { group = g }, label = { Text(g.replaceFirstChar { it.uppercase() }) })
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        data.currencies.forEach { c ->
                            FilterChip(selected = currency == c.code, onClick = { currency = c.code }, label = { Text(c.code) })
                        }
                    }
                    OutlinedTextField(
                        value = opening, onValueChange = { opening = it },
                        label = { Text("Opening Balance") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        onAddAccount(AccountItem(
                            id = UUID.randomUUID().toString(),
                            name = name.trim(),
                            groupType = group,
                            currencyCode = currency,
                            openingBalance = opening.toDoubleOrNull() ?: 0.0,
                            updatedAt = nowIso(),
                            isDirty = true
                        ))
                        showAdd = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun MoreScreen(
    email: String,
    data: AppData,
    displayCurrency: String,
    monthStartDay: Int,
    lastSync: String,
    syncing: Boolean,
    onSync: () -> Unit,
    onDisplayCurrencyChange: (String) -> Unit,
    onUpdateCurrency: (CurrencyItem) -> Unit,
    onMonthStartChange: (Int) -> Unit,
    onAddCategory: (CategoryItem) -> Unit,
    onExportCsv: () -> Unit,
    onSignOut: () -> Unit
) {
    var editingCurrency by remember { mutableStateOf<CurrencyItem?>(null) }
    var showAddCat by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp)
    ) {
        item { Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(email, fontWeight = FontWeight.SemiBold)
                    Text("Last sync: $lastSync", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onSync, enabled = !syncing) {
                            Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (syncing) "Syncing..." else "Sync Now")
                        }
                        OutlinedButton(onClick = onExportCsv) { Text("Share CSV") }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Main Display Currency", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        data.currencies.forEach { c ->
                            FilterChip(selected = displayCurrency == c.code, onClick = { onDisplayCurrencyChange(c.code) }, label = { Text(c.code) })
                        }
                    }
                    Text("Exchange Rates (value in base currency)", style = MaterialTheme.typography.labelMedium)
                    data.currencies.forEach { c ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            val inv = if (c.rateToBase > 0) 1.0 / c.rateToBase else 1.0
                            Text("1 ${c.code} = ${c.rateToBase} base  (1 base ≈ ${fmtAmount(inv)} ${c.code})", style = MaterialTheme.typography.bodySmall)
                            if (!c.isBase) {
                                IconButton(onClick = { editingCurrency = c }) { Icon(Icons.Default.Edit, "Edit rate") }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Month Start Day (Salary Cycle): Day $monthStartDay", fontWeight = FontWeight.SemiBold)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 5, 10, 15, 20, 25, 28).forEach { d ->
                            FilterChip(selected = monthStartDay == d, onClick = { onMonthStartChange(d) }, label = { Text("Day $d") })
                        }
                    }
                    Button(onClick = { showAddCat = true }) { Text("+ Add Category / Subcategory") }
                }
            }
        }

        item {
            OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
                Text("Sign Out", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    editingCurrency?.let { cur ->
        var rateStr by remember { mutableStateOf(cur.rateToBase.toString()) }
        AlertDialog(
            onDismissRequest = { editingCurrency = null },
            title = { Text("Edit ${cur.code} Rate") },
            text = {
                OutlinedTextField(
                    value = rateStr,
                    onValueChange = { rateStr = it },
                    label = { Text("Value of 1 ${cur.code} in base currency") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val r = rateStr.toDoubleOrNull()?.takeIf { it > 0 }
                    if (r != null) {
                        onUpdateCurrency(cur.copy(rateToBase = r, updatedAt = nowIso(), isDirty = true))
                        editingCurrency = null
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingCurrency = null }) { Text("Cancel") } }
        )
    }

    if (showAddCat) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf("expense") }
        var parentId by remember { mutableStateOf<String?>(null) }
        val parents = data.categories.filter { !it.isDeleted && it.type == type && it.parentId == null }
        AlertDialog(
            onDismissRequest = { showAddCat = false },
            title = { Text("Add Category") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = type == "expense", onClick = { type = "expense"; parentId = null }, label = { Text("Expense") })
                        FilterChip(selected = type == "income", onClick = { type = "income"; parentId = null }, label = { Text("Income") })
                    }
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Category Name") }, singleLine = true)
                    Text("Parent (optional for subcategory)", style = MaterialTheme.typography.labelSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = parentId == null, onClick = { parentId = null }, label = { Text("Top-level") })
                        parents.forEach { p ->
                            FilterChip(selected = parentId == p.id, onClick = { parentId = p.id }, label = { Text(p.name) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        onAddCategory(CategoryItem(
                            id = UUID.randomUUID().toString(),
                            slug = "custom-${UUID.randomUUID().toString().take(12)}",
                            parentId = parentId,
                            type = type,
                            name = name.trim(),
                            sortOrder = 99,
                            updatedAt = nowIso(),
                            isDirty = true
                        ))
                        showAddCat = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddCat = false }) { Text("Cancel") } }
        )
    }
}
