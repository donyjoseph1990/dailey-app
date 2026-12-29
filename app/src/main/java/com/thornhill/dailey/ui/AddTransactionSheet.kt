package com.thornhill.dailey.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.thornhill.dailey.data.*
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionDialog(
    data: AppData,
    editing: TransactionItem?,
    initialType: String,
    onDismiss: () -> Unit,
    onSave: (TransactionItem) -> Unit,
    onDelete: ((String) -> Unit)?
) {
    val context = LocalContext.current
    val activeAccounts = remember(data.accounts) { data.accounts.filter { !it.isDeleted } }
    val activeCats = remember(data.categories) { data.categories.filter { !it.isDeleted } }

    var txType by remember { mutableStateOf(editing?.txType ?: initialType) }
    var expr by remember {
        mutableStateOf(
            editing?.amount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: ""
        )
    }
    var accountId by remember {
        mutableStateOf(editing?.accountId ?: activeAccounts.firstOrNull()?.id ?: "")
    }
    var toAccountId by remember {
        mutableStateOf(editing?.toAccountId ?: activeAccounts.firstOrNull { it.id != accountId }?.id ?: "")
    }
    var toAmountText by remember {
        mutableStateOf(editing?.toAmount?.toString() ?: "")
    }
    var selectedParentId by remember {
        val cat = activeCats.firstOrNull { it.id == editing?.categoryId }
        mutableStateOf(cat?.parentId ?: cat?.id)
    }
    var selectedCatId by remember { mutableStateOf(editing?.categoryId) }
    var selectedPoolId by remember { mutableStateOf(editing?.sourcePoolId) }
    var title by remember { mutableStateOf(editing?.title ?: "") }
    var note by remember { mutableStateOf(editing?.note ?: "") }
    var txAtIso by remember { mutableStateOf(editing?.txAt ?: nowIso()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val fromAcc = activeAccounts.firstOrNull { it.id == accountId }
    val toAcc = activeAccounts.firstOrNull { it.id == toAccountId }
    val evaluated = evalExpression(expr) ?: 0.0
    val isCrossCurrency = txType == "transfer" && fromAcc != null && toAcc != null && fromAcc.currencyCode != toAcc.currencyCode
    val recentIncomes = remember(data.transactions) {
        data.transactions.filter { !it.isDeleted && it.txType == "income" }.take(8)
    }

    LaunchedEffect(expr, accountId, toAccountId, txType) {
        if (isCrossCurrency && evaluated > 0 && fromAcc != null && toAcc != null) {
            val est = convertAmount(evaluated, fromAcc.currencyCode, toAcc.currencyCode, data.currencies)
            if (editing == null) toAmountText = String.format(java.util.Locale.US, "%.2f", est)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (editing == null) "New Entry" else "Edit Entry") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") }
                    },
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
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("expense" to "Expense", "income" to "Income", "transfer" to "Transfer").forEach { (k, label) ->
                        FilterChip(
                            selected = txType == k,
                            onClick = {
                                txType = k
                                if (editing == null) { selectedParentId = null; selectedCatId = null }
                            },
                            label = { Text(label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Amount display
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Amount (${fromAcc?.currencyCode ?: "SAR"})",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = expr.ifBlank { "0" },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (expr.any { it in listOf('+', '-', '×', '÷') }) {
                            Text(
                                text = "= ${fmtAmount(evaluated)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                CalculatorKeypad(expression = expr, onExpressionChange = { expr = it })

                // Account picker
                Text(if (txType == "transfer") "From Account" else "Account", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    activeAccounts.forEach { acc ->
                        FilterChip(
                            selected = accountId == acc.id,
                            onClick = { accountId = acc.id },
                            label = { Text("${acc.name} (${acc.currencyCode})") }
                        )
                    }
                }

                if (txType == "transfer") {
                    Text("To Account", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        activeAccounts.filter { it.id != accountId }.forEach { acc ->
                            FilterChip(
                                selected = toAccountId == acc.id,
                                onClick = { toAccountId = acc.id },
                                label = { Text("${acc.name} (${acc.currencyCode})") }
                            )
                        }
                    }
                    if (isCrossCurrency && toAcc != null) {
                        OutlinedTextField(
                            value = toAmountText,
                            onValueChange = { toAmountText = it },
                            label = { Text("Received Amount (${toAcc.currencyCode})") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    // Categories
                    val parents = activeCats.filter { it.type == txType && it.parentId == null }
                    Text(if (txType == "income") "Income Source" else "Category", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        parents.forEach { p ->
                            FilterChip(
                                selected = selectedParentId == p.id || selectedCatId == p.id,
                                onClick = {
                                    selectedParentId = p.id
                                    selectedCatId = p.id
                                },
                                label = { Text(p.name) }
                            )
                        }
                    }

                    val subs = activeCats.filter { it.type == txType && it.parentId == selectedParentId && selectedParentId != null }
                    if (subs.isNotEmpty()) {
                        Text("Subcategory", style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            subs.forEach { sub ->
                                FilterChip(
                                    selected = selectedCatId == sub.id,
                                    onClick = { selectedCatId = sub.id },
                                    label = { Text(sub.name) }
                                )
                            }
                        }
                    }

                    if (txType == "expense" && recentIncomes.isNotEmpty()) {
                        Text("Link to Income Source (Optional)", style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = selectedPoolId == null,
                                onClick = { selectedPoolId = null },
                                label = { Text("None") }
                            )
                            recentIncomes.forEach { inc ->
                                val src = activeCats.firstOrNull { it.id == inc.categoryId }?.name ?: "Income"
                                FilterChip(
                                    selected = selectedPoolId == inc.id,
                                    onClick = { selectedPoolId = inc.id },
                                    label = { Text("$src ${fmtAmount(inc.amount)} ${inc.currencyCode}") }
                                )
                            }
                        }
                    }
                }

                // Date & Time picker button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Date & Time: ${fmtDateTime(txAtIso)}", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = {
                        val z = parseInstant(txAtIso).atZone(ZoneId.systemDefault())
                        DatePickerDialog(context, { _, y, m, d ->
                            TimePickerDialog(context, { _, hh, mm ->
                                txAtIso = ZonedDateTime.of(y, m + 1, d, hh, mm, 0, 0, ZoneId.systemDefault())
                                    .toInstant().toString()
                            }, z.hour, z.minute, false).show()
                        }, z.year, z.monthValue - 1, z.dayOfMonth).show()
                    }) { Text("Change") }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title / Merchant (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (Optional)") },
                    modifier = Modifier.fillMaxWidth()
                )

                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Button(
                    onClick = {
                        if (evaluated <= 0.0) { errorMsg = "Enter an amount greater than 0"; return@Button }
                        if (fromAcc == null) { errorMsg = "Select an account"; return@Button }
                        if (txType == "transfer" && (toAcc == null || toAcc.id == fromAcc.id)) {
                            errorMsg = "Select a different destination account"; return@Button
                        }
                        val destAmt = if (isCrossCurrency) {
                            toAmountText.toDoubleOrNull()?.takeIf { it > 0 }
                                ?: convertAmount(evaluated, fromAcc.currencyCode, toAcc!!.currencyCode, data.currencies)
                        } else if (txType == "transfer") evaluated else null
                        val rate = if (isCrossCurrency && destAmt != null && evaluated > 0) destAmt / evaluated else 1.0

                        onSave(TransactionItem(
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
                            title = title.trim().ifBlank { null },
                            note = note.trim().ifBlank { null },
                            txAt = txAtIso,
                            updatedAt = nowIso(),
                            isDirty = true
                        ))
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) { Text("Save Entry", fontWeight = FontWeight.SemiBold) }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
