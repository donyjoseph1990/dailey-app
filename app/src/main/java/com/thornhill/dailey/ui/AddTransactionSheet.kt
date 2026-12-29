package com.thornhill.dailey.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.thornhill.dailey.data.*
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private enum class EntryPanel { NONE, AMOUNT, ACCOUNT, TO_ACCOUNT, CATEGORY, POOL }

private val mmDateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy (EEE)", Locale.US)
private val mmTimeFmt = DateTimeFormatter.ofPattern("hh:mm a", Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionDialog(
    data: AppData,
    editing: TransactionItem?,
    initialType: String,
    onDismiss: () -> Unit,
    onSave: (TransactionItem) -> Unit,
    onSaveContinue: (TransactionItem) -> Unit,
    onDelete: ((String) -> Unit)?,
    onUpsertAccount: (AccountItem) -> Unit,
    onDeleteAccount: (AccountItem) -> Unit,
    onUpsertCategory: (CategoryItem) -> Unit,
    onDeleteCategory: (CategoryItem) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    val activeAccounts = remember(data.accounts) { data.accounts.filter { !it.isDeleted } }
    val activeCats = remember(data.categories) { data.categories.filter { !it.isDeleted } }
    val balances = remember(data.accounts, data.transactions) { computeBalances(data.accounts, data.transactions) }

    var txType by remember { mutableStateOf(editing?.txType ?: initialType) }
    var expr by remember {
        mutableStateOf(
            editing?.amount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: ""
        )
    }
    var accountId by remember { mutableStateOf(editing?.accountId ?: activeAccounts.firstOrNull()?.id ?: "") }
    var toAccountId by remember {
        mutableStateOf(editing?.toAccountId ?: activeAccounts.firstOrNull { it.id != accountId }?.id ?: "")
    }
    var toAmountText by remember { mutableStateOf(editing?.toAmount?.toString() ?: "") }
    var selectedCatId by remember { mutableStateOf(editing?.categoryId) }
    var browseParentId by remember { mutableStateOf<String?>(null) }
    var selectedPoolId by remember { mutableStateOf(editing?.sourcePoolId) }
    var note by remember { mutableStateOf(editing?.note ?: "") }
    var txAtIso by remember { mutableStateOf(editing?.txAt ?: nowIso()) }
    var activePanel by remember { mutableStateOf(if (editing == null) EntryPanel.AMOUNT else EntryPanel.NONE) }
    var editGridMode by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var savedFlash by remember { mutableStateOf<String?>(null) }

    var showAccEditor by remember { mutableStateOf(false) }
    var editingAcc by remember { mutableStateOf<AccountItem?>(null) }
    var showCatEditor by remember { mutableStateOf(false) }
    var editingCat by remember { mutableStateOf<CategoryItem?>(null) }

    // Safety if currently selected account/category was deleted inside picker
    LaunchedEffect(activeAccounts) {
        if (activeAccounts.none { it.id == accountId }) accountId = activeAccounts.firstOrNull()?.id ?: ""
        if (activeAccounts.none { it.id == toAccountId }) toAccountId = activeAccounts.firstOrNull { it.id != accountId }?.id ?: ""
    }
    LaunchedEffect(activeCats) {
        if (selectedCatId != null && activeCats.none { it.id == selectedCatId }) selectedCatId = null
    }

    val fromAcc = activeAccounts.firstOrNull { it.id == accountId }
    val toAcc = activeAccounts.firstOrNull { it.id == toAccountId }
    val selectedCat = activeCats.firstOrNull { it.id == selectedCatId }
    val catParent = selectedCat?.parentId?.let { pid -> activeCats.firstOrNull { it.id == pid } }
    val evaluated = evalExpression(expr) ?: 0.0
    val isCrossCurrency = txType == "transfer" && fromAcc != null && toAcc != null && fromAcc.currencyCode != toAcc.currencyCode
    val recentIncomes = remember(data.transactions) {
        data.transactions.filter { !it.isDeleted && it.txType == "income" }.take(12)
    }

    LaunchedEffect(expr, accountId, toAccountId, txType) {
        if (isCrossCurrency && evaluated > 0 && fromAcc != null && toAcc != null && editing == null) {
            toAmountText = String.format(Locale.US, "%.2f", convertAmount(evaluated, fromAcc.currencyCode, toAcc.currencyCode, data.currencies))
        }
    }

    val accent = when (txType) {
        "income" -> Color(0xFF2196F3)
        "expense" -> Color(0xFFEF5350)
        else -> Color(0xFF26A69A)
    }

    fun openPanel(p: EntryPanel) {
        focusManager.clearFocus()
        keyboard?.hide()
        editGridMode = false
        if (p != EntryPanel.CATEGORY) browseParentId = null
        activePanel = p
        savedFlash = null
    }

    fun submit(keepOpen: Boolean) {
        if (evaluated <= 0.0) {
            errorMsg = "Enter an amount greater than 0"
            openPanel(EntryPanel.AMOUNT)
            return
        }
        if (fromAcc == null) {
            errorMsg = "Select an account"
            openPanel(EntryPanel.ACCOUNT)
            return
        }
        if (txType == "transfer" && (toAcc == null || toAcc.id == fromAcc.id)) {
            errorMsg = "Select a different destination account"
            openPanel(EntryPanel.TO_ACCOUNT)
            return
        }
        val destAmt = if (isCrossCurrency) {
            toAmountText.toDoubleOrNull()?.takeIf { it > 0 }
                ?: convertAmount(evaluated, fromAcc.currencyCode, toAcc!!.currencyCode, data.currencies)
        } else if (txType == "transfer") evaluated else null
        val rate = if (isCrossCurrency && destAmt != null && evaluated > 0) destAmt / evaluated else 1.0

        val tx = TransactionItem(
            id = editing?.id ?: UUID.randomUUID().toString(),
            txType = txType,
            accountId = fromAcc.id,
            toAccountId = if (txType == "transfer") toAcc?.id else null,
            categoryId = if (txType == "transfer") null else selectedCatId,
            sourcePoolId = if (txType == "expense") selectedPoolId else null,
            amount = evaluated,
            currencyCode = fromAcc.currencyCode,
            toAmount = destAmt,
            toCurrencyCode = if (txType == "transfer") toAcc?.currencyCode else null,
            exchangeRate = rate,
            title = editing?.title,
            note = note.trim().ifBlank { null },
            txAt = txAtIso,
            updatedAt = nowIso(),
            isDirty = true
        )
        errorMsg = null
        if (keepOpen) {
            onSaveContinue(tx)
            expr = ""
            note = ""
            txAtIso = nowIso()
            savedFlash = "Saved! Enter next entry."
            openPanel(EntryPanel.AMOUNT)
        } else {
            onSave(tx)
        }
    }

    val zdt = parseInstant(txAtIso).atZone(ZoneId.systemDefault())
    val categoryDisplay = when {
        selectedCat == null -> "Select"
        catParent != null -> "${catParent.name} › ${selectedCat.name}"
        else -> selectedCat.name
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = when (txType) {
                                "income" -> if (editing == null) "Income" else "Edit Income"
                                "expense" -> if (editing == null) "Expense" else "Edit Expense"
                                else -> if (editing == null) "Transfer" else "Edit Transfer"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") } },
                    actions = {
                        if (editing != null && onDelete != null) {
                            IconButton(onClick = { onDelete(editing.id) }) {
                                Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
            ) {
                // Money Manager 3-tab selector
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        Triple("income", "Income", Color(0xFF2196F3)),
                        Triple("expense", "Expense", Color(0xFFEF5350)),
                        Triple("transfer", "Transfer", Color(0xFF26A69A))
                    ).forEach { (key, label, color) ->
                        val selected = txType == key
                        Surface(
                            onClick = {
                                txType = key
                                if (editing == null) { selectedCatId = null; browseParentId = null }
                                if (activePanel == EntryPanel.CATEGORY || activePanel == EntryPanel.TO_ACCOUNT) {
                                    activePanel = EntryPanel.AMOUNT
                                }
                                errorMsg = null
                            },
                            modifier = Modifier.weight(1f).height(38.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) color.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) color else MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) color else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                            }
                        }
                    }
                }

                // Compact Form Area
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    MmFormRow(
                        label = "Date",
                        value = "${zdt.format(mmDateFmt)}   ${zdt.format(mmTimeFmt)}",
                        focused = false,
                        accent = accent,
                        onClick = {
                            DatePickerDialog(context, { _, y, m, d ->
                                TimePickerDialog(context, { _, hh, mm ->
                                    txAtIso = ZonedDateTime.of(y, m + 1, d, hh, mm, 0, 0, ZoneId.systemDefault())
                                        .toInstant().toString()
                                }, zdt.hour, zdt.minute, false).show()
                            }, zdt.year, zdt.monthValue - 1, zdt.dayOfMonth).show()
                        }
                    )

                    MmFormRow(
                        label = "Amount",
                        value = if (expr.isBlank()) "0" else if (expr.any { it in listOf('+', '-', '×', '÷') }) "$expr = ${fmtAmount(evaluated)}" else fmtAmount(evaluated),
                        prefix = fromAcc?.currencyCode ?: "SAR",
                        isAmount = true,
                        focused = activePanel == EntryPanel.AMOUNT,
                        accent = accent,
                        onClick = { openPanel(EntryPanel.AMOUNT) }
                    )

                    if (txType != "transfer") {
                        MmFormRow(
                            label = if (txType == "income") "Source" else "Category",
                            value = categoryDisplay,
                            placeholder = selectedCat == null,
                            focused = activePanel == EntryPanel.CATEGORY,
                            accent = accent,
                            onClick = { openPanel(EntryPanel.CATEGORY) }
                        )
                    }

                    MmFormRow(
                        label = if (txType == "transfer") "From" else "Account",
                        value = fromAcc?.name ?: "Select",
                        placeholder = fromAcc == null,
                        focused = activePanel == EntryPanel.ACCOUNT,
                        accent = accent,
                        onClick = { openPanel(EntryPanel.ACCOUNT) }
                    )

                    if (txType == "transfer") {
                        MmFormRow(
                            label = "To",
                            value = toAcc?.name ?: "Select",
                            placeholder = toAcc == null,
                            focused = activePanel == EntryPanel.TO_ACCOUNT,
                            accent = accent,
                            onClick = { openPanel(EntryPanel.TO_ACCOUNT) }
                        )
                        if (isCrossCurrency && toAcc != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Received", modifier = Modifier.width(82.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                OutlinedTextField(
                                    value = toAmountText,
                                    onValueChange = { toAmountText = it },
                                    singleLine = true,
                                    placeholder = { Text("Amount in ${toAcc.currencyCode}") },
                                    modifier = Modifier.weight(1f).onFocusChanged { if (it.isFocused) activePanel = EntryPanel.NONE }
                                )
                            }
                        }
                    }

                    if (txType == "expense" && recentIncomes.isNotEmpty()) {
                        val poolLabel = recentIncomes.firstOrNull { it.id == selectedPoolId }?.let { inc ->
                            val nm = activeCats.firstOrNull { it.id == inc.categoryId }?.name ?: "Income"
                            "$nm (${fmtAmount(inc.amount)} ${inc.currencyCode})"
                        } ?: "None (optional)"
                        MmFormRow(
                            label = "From Pool",
                            value = poolLabel,
                            placeholder = selectedPoolId == null,
                            focused = activePanel == EntryPanel.POOL,
                            accent = accent,
                            onClick = { openPanel(EntryPanel.POOL) }
                        )
                    }

                    // Note field only (Title removed!)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Note", modifier = Modifier.width(82.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            placeholder = { Text("Add a note (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).onFocusChanged {
                                if (it.isFocused) activePanel = EntryPanel.NONE
                            }
                        )
                    }

                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    }
                    if (!savedFlash.isNullOrBlank()) {
                        Text(savedFlash!!, color = Color(0xFF4CAF50), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    }
                }

                // Pinned Save / Continue buttons
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { submit(keepOpen = false) },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.4f).height(46.dp)
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                    }
                    if (editing == null) {
                        OutlinedButton(
                            onClick = { submit(keepOpen = true) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, accent),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Text("Continue", color = accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Bottom-docked Money Manager Picker / Keypad
                if (activePanel != EntryPanel.NONE) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().height(248.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 4.dp
                    ) {
                        when (activePanel) {
                            EntryPanel.AMOUNT -> {
                                Box(Modifier.fillMaxSize().padding(8.dp)) {
                                    CalculatorKeypad(
                                        expression = expr,
                                        onExpressionChange = { expr = it },
                                        accentColor = accent,
                                        onDone = {
                                            activePanel = when {
                                                txType != "transfer" && selectedCatId == null -> EntryPanel.CATEGORY
                                                fromAcc == null -> EntryPanel.ACCOUNT
                                                else -> EntryPanel.NONE
                                            }
                                        }
                                    )
                                }
                            }
                            EntryPanel.ACCOUNT, EntryPanel.TO_ACCOUNT -> {
                                val isDest = activePanel == EntryPanel.TO_ACCOUNT
                                val list = if (isDest) activeAccounts.filter { it.id != accountId } else activeAccounts
                                Column(Modifier.fillMaxSize()) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            if (editGridMode) "Tap account to edit" else if (isDest) "To Account" else "Select Account",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Row {
                                            TextButton(onClick = { editGridMode = !editGridMode }) {
                                                Text(if (editGridMode) "Done" else "Edit", color = accent)
                                            }
                                            IconButton(onClick = { editingAcc = null; showAccEditor = true }) {
                                                Icon(Icons.Default.Add, "Add account")
                                            }
                                            IconButton(onClick = { activePanel = EntryPanel.NONE }) {
                                                Icon(Icons.Default.Close, "Close")
                                            }
                                        }
                                    }
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(3),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(list, key = { it.id }) { acc ->
                                            val isSelected = if (isDest) toAccountId == acc.id else accountId == acc.id
                                            val bal = balances[acc.id] ?: 0.0
                                            Surface(
                                                onClick = {
                                                    if (editGridMode) {
                                                        editingAcc = acc
                                                        showAccEditor = true
                                                    } else if (isDest) {
                                                        toAccountId = acc.id
                                                        activePanel = EntryPanel.NONE
                                                    } else {
                                                        accountId = acc.id
                                                        activePanel = when {
                                                            txType == "transfer" -> EntryPanel.TO_ACCOUNT
                                                            evaluated <= 0.0 -> EntryPanel.AMOUNT
                                                            else -> EntryPanel.NONE
                                                        }
                                                    }
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (isSelected && !editGridMode) accent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHighest,
                                                border = if (editGridMode) BorderStroke(1.dp, accent.copy(alpha = 0.6f)) else null
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(8.dp).fillMaxWidth(),
                                                    horizontalAlignment = Alignment.CenterHorizontally
                                                ) {
                                                    Text(acc.name, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                                    Text(
                                                        fmtMoney(bal, acc.currencyCode, data.currencies),
                                                        fontSize = 10.sp,
                                                        color = if (editGridMode) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            EntryPanel.CATEGORY -> {
                                val typeCats = activeCats.filter { it.type == txType }
                                val parents = typeCats.filter { it.parentId == null }
                                val shownList = if (browseParentId == null) parents else typeCats.filter { it.parentId == browseParentId }
                                val browsingParent = browseParentId?.let { pid -> typeCats.firstOrNull { it.id == pid } }

                                Column(Modifier.fillMaxSize()) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (browsingParent != null) {
                                                TextButton(onClick = { browseParentId = null }) { Text("← Back", color = accent) }
                                            } else {
                                                Text(
                                                    if (editGridMode) "Tap item to edit" else if (txType == "income") "Income Source" else "Category",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                        Row {
                                            TextButton(onClick = { editGridMode = !editGridMode }) {
                                                Text(if (editGridMode) "Done" else "Edit", color = accent)
                                            }
                                            IconButton(onClick = { editingCat = null; showCatEditor = true }) {
                                                Icon(Icons.Default.Add, "Add category")
                                            }
                                            IconButton(onClick = { activePanel = EntryPanel.NONE }) {
                                                Icon(Icons.Default.Close, "Close")
                                            }
                                        }
                                    }
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(3),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        if (browsingParent != null && !editGridMode) {
                                            item {
                                                Surface(
                                                    onClick = {
                                                        selectedCatId = browsingParent.id
                                                        activePanel = if (fromAcc == null) EntryPanel.ACCOUNT else EntryPanel.NONE
                                                    },
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = accent.copy(alpha = 0.16f)
                                                ) {
                                                    Box(Modifier.padding(10.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                        Text("All ${browsingParent.name}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = accent, maxLines = 2, textAlign = TextAlign.Center)
                                                    }
                                                }
                                            }
                                        }
                                        items(shownList, key = { it.id }) { item ->
                                            val hasKids = txType == "expense" && item.parentId == null && typeCats.any { it.parentId == item.id }
                                            val isSelected = selectedCatId == item.id
                                            Surface(
                                                onClick = {
                                                    if (editGridMode) {
                                                        editingCat = item
                                                        showCatEditor = true
                                                    } else if (hasKids) {
                                                        selectedCatId = item.id
                                                        browseParentId = item.id
                                                    } else {
                                                        selectedCatId = item.id
                                                        activePanel = if (evaluated <= 0.0) EntryPanel.AMOUNT else EntryPanel.NONE
                                                    }
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (isSelected && !editGridMode) accent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHighest,
                                                border = if (editGridMode) BorderStroke(1.dp, accent.copy(alpha = 0.6f)) else null
                                            ) {
                                                Box(Modifier.padding(horizontal = 6.dp, vertical = 12.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = if (hasKids && !editGridMode) "${item.name} ›" else item.name,
                                                        fontSize = 12.sp,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                        textAlign = TextAlign.Center
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            EntryPanel.POOL -> {
                                Column(Modifier.fillMaxSize()) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Link to Income Pool", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                        IconButton(onClick = { activePanel = EntryPanel.NONE }) { Icon(Icons.Default.Close, "Close") }
                                    }
                                    LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        item {
                                            Surface(
                                                onClick = { selectedPoolId = null; activePanel = EntryPanel.NONE },
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (selectedPoolId == null) accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHighest,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text("None", Modifier.padding(12.dp), fontWeight = FontWeight.Medium)
                                            }
                                        }
                                        items(recentIncomes, key = { it.id }) { inc ->
                                            val src = activeCats.firstOrNull { it.id == inc.categoryId }?.name ?: "Income"
                                            Surface(
                                                onClick = { selectedPoolId = inc.id; activePanel = EntryPanel.NONE },
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (selectedPoolId == inc.id) accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHighest,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(Modifier.padding(12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Column {
                                                        Text(src, fontWeight = FontWeight.Medium)
                                                        Text(fmtDateTime(inc.txAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                    Text(fmtMoney(inc.amount, inc.currencyCode, data.currencies), fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            EntryPanel.NONE -> Unit
                        }
                    }
                }
            }
        }
    }

    if (showAccEditor) {
        AccountEditorDialog(
            existing = editingAcc,
            currencies = data.currencies,
            onDismiss = { showAccEditor = false; editingAcc = null },
            onSave = { acc ->
                onUpsertAccount(acc)
                if (editingAcc == null) accountId = acc.id
                showAccEditor = false
                editingAcc = null
                editGridMode = false
            },
            onDelete = { acc ->
                onDeleteAccount(acc)
                showAccEditor = false
                editingAcc = null
                editGridMode = false
            }
        )
    }

    if (showCatEditor) {
        CategoryEditorDialog(
            existing = editingCat,
            initialType = txType.takeIf { it == "income" || it == "expense" } ?: "expense",
            initialParentId = browseParentId,
            allCategories = data.categories,
            onDismiss = { showCatEditor = false; editingCat = null },
            onSave = { cat ->
                onUpsertCategory(cat)
                if (editingCat == null) selectedCatId = cat.id
                showCatEditor = false
                editingCat = null
                editGridMode = false
            },
            onDelete = { cat ->
                onDeleteCategory(cat)
                showCatEditor = false
                editingCat = null
                editGridMode = false
            }
        )
    }
}

@Composable
private fun MmFormRow(
    label: String,
    value: String,
    prefix: String? = null,
    isAmount: Boolean = false,
    placeholder: Boolean = false,
    focused: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                modifier = Modifier.width(82.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = if (focused) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal
            )
            if (!prefix.isNullOrBlank()) {
                Text(
                    text = "$prefix ",
                    fontSize = 13.sp,
                    color = accent,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = value,
                modifier = Modifier.weight(1f),
                fontSize = if (isAmount) 20.sp else 15.sp,
                fontWeight = if (isAmount) FontWeight.Bold else FontWeight.Medium,
                color = when {
                    placeholder -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    isAmount -> accent
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (focused) 2.dp else 1.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(if (focused) accent else MaterialTheme.colorScheme.outlineVariant)
        )
    }
}
