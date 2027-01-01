package com.thornhill.dailey.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.thornhill.dailey.BuildConfig
import com.thornhill.dailey.data.*
import java.util.UUID

fun cleanAccountLabel(acc: AccountItem): String =
    if (acc.name.contains("(${acc.currencyCode})", ignoreCase = true)) acc.name
    else "${acc.name} (${acc.currencyCode})"

@Composable
fun AccountEditorDialog(
    existing: AccountItem?,
    currencies: List<CurrencyItem>,
    onDismiss: () -> Unit,
    onSave: (AccountItem) -> Unit,
    onDelete: ((AccountItem) -> Unit)? = null
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var group by remember { mutableStateOf(existing?.groupType ?: "bank") }
    var currency by remember { mutableStateOf(existing?.currencyCode ?: currencies.firstOrNull()?.code ?: "SAR") }
    var opening by remember { mutableStateOf(existing?.openingBalance?.toString() ?: "0") }
    var cardLimit by remember { mutableStateOf(existing?.cardLimit?.toString() ?: "") }
    var settleDay by remember { mutableStateOf(existing?.settlementDay?.toString() ?: "") }
    var dueDay by remember { mutableStateOf(existing?.dueDay?.toString() ?: "") }
    var includeInTotal by remember { mutableStateOf(existing?.isIncludedInTotal ?: true) }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (existing == null) "Add Account" else "Edit Account")
                if (existing != null && onDelete != null) {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (confirmDelete && existing != null) {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Remove \"${existing.name}\" from active accounts?", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onDelete?.invoke(existing) },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                ) { Text("Remove") }
                                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Account Name (e.g., Al Rajhi, SBI)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Type", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("cash", "bank", "card", "savings", "wallet", "loan").forEach { g ->
                        FilterChip(selected = group == g, onClick = { group = g }, label = { Text(g.replaceFirstChar { it.uppercase() }) })
                    }
                }
                Text("Currency", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    currencies.forEach { c ->
                        FilterChip(selected = currency == c.code, onClick = { currency = c.code }, label = { Text(c.code) })
                    }
                }
                OutlinedTextField(
                    value = opening,
                    onValueChange = { opening = it },
                    label = { Text("Opening Balance") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (group == "card") {
                    OutlinedTextField(
                        value = cardLimit,
                        onValueChange = { cardLimit = it },
                        label = { Text("Card Limit (Optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = settleDay,
                            onValueChange = { settleDay = it },
                            label = { Text("Stmt Day") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = dueDay,
                            onValueChange = { dueDay = it },
                            label = { Text("Due Day") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Include in Net Balance", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = includeInTotal, onCheckedChange = { includeInTotal = it })
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    val saved = (existing ?: AccountItem(
                        id = UUID.randomUUID().toString(),
                        name = name.trim(),
                        groupType = group,
                        currencyCode = currency
                    )).copy(
                        name = name.trim(),
                        groupType = group,
                        currencyCode = currency,
                        openingBalance = opening.toDoubleOrNull() ?: 0.0,
                        cardLimit = if (group == "card") cardLimit.toDoubleOrNull() else null,
                        settlementDay = if (group == "card") settleDay.toIntOrNull()?.coerceIn(1, 31) else null,
                        dueDay = if (group == "card") dueDay.toIntOrNull()?.coerceIn(1, 31) else null,
                        isIncludedInTotal = includeInTotal,
                        isDeleted = false,
                        updatedAt = nowIso(),
                        isDirty = true
                    )
                    onSave(saved)
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun CategoryEditorDialog(
    existing: CategoryItem?,
    initialType: String,
    initialParentId: String?,
    allCategories: List<CategoryItem>,
    onDismiss: () -> Unit,
    onSave: (CategoryItem) -> Unit,
    onDelete: ((CategoryItem) -> Unit)? = null
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: initialType) }
    var parentId by remember { mutableStateOf(if (existing != null) existing.parentId else initialParentId) }
    var confirmDelete by remember { mutableStateOf(false) }

    val parents = remember(allCategories, type, existing) {
        allCategories.filter { !it.isDeleted && it.type == type && it.parentId == null && it.id != existing?.id }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        existing != null && existing.type == "income" -> "Edit Income Source"
                        existing != null -> "Edit Category"
                        type == "income" -> "Add Income Source"
                        else -> "Add Expense Category"
                    }
                )
                if (existing != null && onDelete != null) {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (confirmDelete && existing != null) {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Remove \"${existing.name}\"?", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onDelete?.invoke(existing) },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                ) { Text("Remove") }
                                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
                            }
                        }
                    }
                }
                if (existing == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = type == "expense", onClick = { type = "expense"; parentId = null }, label = { Text("Expense") })
                        FilterChip(selected = type == "income", onClick = { type = "income"; parentId = null }, label = { Text("Income Source") })
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (type == "income") "Source Name (e.g., Salary, Shop)" else "Category Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (type == "expense" && parents.isNotEmpty()) {
                    Text("Parent Category (optional for subcategory)", style = MaterialTheme.typography.labelSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = parentId == null, onClick = { parentId = null }, label = { Text("Top-level") })
                        parents.forEach { p ->
                            FilterChip(selected = parentId == p.id, onClick = { parentId = p.id }, label = { Text(p.name) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    val saved = (existing ?: CategoryItem(
                        id = UUID.randomUUID().toString(),
                        slug = "custom-${UUID.randomUUID().toString().take(12)}",
                        type = type,
                        name = name.trim(),
                        sortOrder = 99
                    )).copy(
                        parentId = if (type == "expense") parentId else null,
                        type = type,
                        name = name.trim(),
                        isDeleted = false,
                        updatedAt = nowIso(),
                        isDirty = true
                    )
                    onSave(saved)
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryManagerDialog(
    data: AppData,
    initialType: String,
    onDismiss: () -> Unit,
    onUpsertCategory: (CategoryItem) -> Unit,
    onDeleteCategory: (CategoryItem) -> Unit
) {
    var activeType by remember { mutableStateOf(initialType) }
    var editingCat by remember { mutableStateOf<CategoryItem?>(null) }
    var addingCat by remember { mutableStateOf(false) }
    var addParentId by remember { mutableStateOf<String?>(null) }

    val activeCats = remember(data.categories, activeType) {
        data.categories.filter { !it.isDeleted && it.type == activeType }
    }
    val parents = remember(activeCats) { activeCats.filter { it.parentId == null } }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Sources & Categories") },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") } },
                    actions = {
                        TextButton(onClick = { editingCat = null; addParentId = null; addingCat = true }) {
                            Text("+ Add")
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    FilterChip(selected = activeType == "income", onClick = { activeType = "income" }, label = { Text("Income Sources") })
                    FilterChip(selected = activeType == "expense", onClick = { activeType = "expense" }, label = { Text("Expense Categories") })
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(parents, key = { it.id }) { p ->
                        val subs = activeCats.filter { it.parentId == p.id }
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(p.name, fontWeight = FontWeight.SemiBold)
                                    Row {
                                        if (activeType == "expense") {
                                            IconButton(onClick = { editingCat = null; addParentId = p.id; addingCat = true }) {
                                                Icon(Icons.Default.Add, "Add sub", Modifier.size(18.dp))
                                            }
                                        }
                                        IconButton(onClick = { editingCat = p; addingCat = true }) {
                                            Icon(Icons.Default.Edit, "Edit", Modifier.size(18.dp))
                                        }
                                    }
                                }
                                subs.forEach { s ->
                                    HorizontalDivider()
                                    Row(
                                        Modifier.fillMaxWidth().padding(start = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(s.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        IconButton(onClick = { editingCat = s; addingCat = true }) {
                                            Icon(Icons.Default.Edit, "Edit sub", Modifier.size(16.dp))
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

    if (addingCat) {
        CategoryEditorDialog(
            existing = editingCat,
            initialType = activeType,
            initialParentId = addParentId,
            allCategories = data.categories,
            onDismiss = { addingCat = false; editingCat = null },
            onSave = { cat -> onUpsertCategory(cat); addingCat = false; editingCat = null },
            onDelete = { cat -> onDeleteCategory(cat); addingCat = false; editingCat = null }
        )
    }
}

@Composable
fun AccountsScreen(
    data: AppData,
    displayCurrency: String,
    onAccountClick: (String) -> Unit,
    onUpsertAccount: (AccountItem) -> Unit,
    onDeleteAccount: (AccountItem) -> Unit
) {
    val active = remember(data.accounts) { data.accounts.filter { !it.isDeleted } }
    val balances = remember(data.accounts, data.transactions) { computeBalances(data.accounts, data.transactions) }
    var editing by remember { mutableStateOf<AccountItem?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Accounts", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            FilledTonalButton(onClick = { editing = null; showEditor = true }) {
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
                    Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(acc.name, fontWeight = FontWeight.Medium)
                            Text(
                                "${acc.groupType.replaceFirstChar { it.uppercase() }} · ${acc.currencyCode}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                fmtMoney(bal, acc.currencyCode, data.currencies),
                                fontWeight = FontWeight.Bold,
                                color = if (bal < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            if (acc.currencyCode != displayCurrency) {
                                Text(
                                    "≈ ${fmtMoney(convertAmount(bal, acc.currencyCode, displayCurrency, data.currencies), displayCurrency, data.currencies)}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        IconButton(onClick = { editing = acc; showEditor = true }) {
                            Icon(Icons.Default.Edit, "Edit account", Modifier.size(18.dp))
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

@Composable
fun MoreScreen(
    email: String,
    data: AppData,
    displayCurrency: String,
    monthStartDay: Int,
    lastSync: String,
    syncing: Boolean,
    updateStatus: String,
    checkingUpdate: Boolean,
    onCheckUpdate: () -> Unit,
    onSync: () -> Unit,
    onDisplayCurrencyChange: (String) -> Unit,
    onUpdateCurrency: (CurrencyItem) -> Unit,
    onMonthStartChange: (Int) -> Unit,
    onUpsertCategory: (CategoryItem) -> Unit,
    onDeleteCategory: (CategoryItem) -> Unit,
    onExportCsv: () -> Unit,
    onSignOut: () -> Unit
) {
    var editingCurrency by remember { mutableStateOf<CurrencyItem?>(null) }
    var manageType by remember { mutableStateOf<String?>(null) }
    var showPdfDialog by remember { mutableStateOf(false) }

    val incomeCount = remember(data.categories) { data.categories.count { !it.isDeleted && it.type == "income" && it.parentId == null } }
    val expCount = remember(data.categories) { data.categories.count { !it.isDeleted && it.type == "expense" } }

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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onSync,
                            enabled = !syncing,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.weight(0.85f).height(38.dp)
                        ) {
                            if (syncing) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            else Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (syncing) "..." else "Sync", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
                        FilledTonalButton(
                            onClick = { showPdfDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.weight(1.08f).height(38.dp)
                        ) {
                            Text("Share PDF", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = onExportCsv,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.weight(1.07f).height(38.dp)
                        ) {
                            Text("Share CSV", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("App Updates", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Dailey v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(updateStatus, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FilledTonalButton(onClick = onCheckUpdate, enabled = !checkingUpdate) {
                        Text(if (checkingUpdate) "Checking..." else "Check for Updates")
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Income Sources & Categories", fontWeight = FontWeight.SemiBold)
                    Text("$incomeCount income sources · $expCount expense categories/subcategories", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { manageType = "income" }) { Text("Edit Income Sources") }
                        OutlinedButton(onClick = { manageType = "expense" }) { Text("Edit Categories") }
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

    manageType?.let { t ->
        CategoryManagerDialog(
            data = data,
            initialType = t,
            onDismiss = { manageType = null },
            onUpsertCategory = onUpsertCategory,
            onDeleteCategory = onDeleteCategory
        )
    }

    if (showPdfDialog) {
        PdfExportDialog(
            data = data,
            email = email,
            monthStartDay = monthStartDay,
            onDismiss = { showPdfDialog = false }
        )
    }
}
