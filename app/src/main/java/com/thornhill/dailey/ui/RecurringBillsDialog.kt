package com.thornhill.dailey.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.thornhill.dailey.data.*
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

private fun fmtTime12(h: Int, m: Int): String {
    val ampm = if (h < 12) "AM" else "PM"
    val hr = when { h == 0 -> 12; h > 12 -> h - 12; else -> h }
    return String.format(Locale.US, "%02d:%02d %s", hr, m, ampm)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringBillsDialog(
    rules: List<RecurringRule>,
    data: AppData,
    onDismiss: () -> Unit,
    onSaveRule: (RecurringRule) -> Unit,
    onDeleteRule: (String) -> Unit,
    onMarkPaid: (RecurringRule) -> Unit
) {
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<RecurringRule?>(null) }
    val accMap = remember(data.accounts) { data.accounts.associateBy { it.id } }
    val catMap = remember(data.categories) { data.categories.associateBy { it.id } }
    val today = remember { LocalDate.now() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Monthly Bills", fontWeight = FontWeight.Bold) },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") } },
                    actions = { IconButton(onClick = { editing = null; showEditor = true }) { Icon(Icons.Default.Add, "Add bill") } }
                )
            }
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp)) {
                Text(
                    "Chitty, EMI & Loan reminders. When 'Require Salary' is ON, Dailey asks only after Salary is credited.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                if (rules.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Button(onClick = { editing = null; showEditor = true }) {
                            Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Add Chitty / EMI / Loan")
                        }
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                        items(rules, key = { it.id }) { rule ->
                            val (state, _) = evaluateRuleStatus(rule, data, today)
                            val cat = catMap[rule.categoryId]
                            val parent = cat?.parentId?.let { catMap[it] }
                            val catText = when {
                                cat == null -> "No category"
                                parent != null -> "${parent.name} › ${cat.name}"
                                else -> cat.name
                            }
                            val statusText = when (state) {
                                RuleState.DUE -> "Due · Confirm paid"
                                RuleState.WAITING_SALARY -> "Waiting for Salary"
                                RuleState.PAID -> "Paid for ${today.month.name.lowercase().replaceFirstChar { it.uppercase() }}"
                                RuleState.UPCOMING -> "Next: ${nextDueDateLabel(rule, today)}"
                                RuleState.PAUSED -> "Paused"
                            }
                            val statusColor = when (state) {
                                RuleState.DUE -> MaterialTheme.colorScheme.error
                                RuleState.PAID -> MaterialTheme.colorScheme.primary
                                RuleState.WAITING_SALARY -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Card(modifier = Modifier.fillMaxWidth().clickable { editing = rule; showEditor = true }) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(rule.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                        Text(fmtMoney(rule.amount, rule.currencyCode, data.currencies), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                    }
                                    Text("$catText · ${accMap[rule.accountId]?.name ?: ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Every month day ${rule.dueDay} · ${fmtTime12(rule.remindHour, rule.remindMinute)} · Salary check: ${if (rule.requireSalary) "ON" else "OFF"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(statusText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = statusColor)
                                        if (state == RuleState.DUE) {
                                            FilledTonalButton(onClick = { onMarkPaid(rule) }) { Text("Yes, Paid") }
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
    if (showEditor) {
        RecurringRuleEditorDialog(
            existing = editing,
            data = data,
            onDismiss = { showEditor = false; editing = null },
            onSave = { onSaveRule(it); showEditor = false; editing = null },
            onDelete = { onDeleteRule(it); showEditor = false; editing = null }
        )
    }
}

@Composable
private fun RecurringRuleEditorDialog(
    existing: RecurringRule?,
    data: AppData,
    onDismiss: () -> Unit,
    onSave: (RecurringRule) -> Unit,
    onDelete: (String) -> Unit
) {
    val context = LocalContext.current
    val activeAccs = remember(data.accounts) { data.accounts.filter { !it.isDeleted } }
    val expCats = remember(data.categories) { data.categories.filter { !it.isDeleted && it.type == "expense" } }
    val catMap = remember(expCats) { expCats.associateBy { it.id } }

    var title by remember { mutableStateOf(existing?.title ?: "") }
    var amountText by remember { mutableStateOf(existing?.amount?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() } ?: "") }
    var accountId by remember { mutableStateOf(existing?.accountId ?: activeAccs.firstOrNull()?.id ?: "") }
    var categoryId by remember { mutableStateOf(existing?.categoryId) }
    var dueDayText by remember { mutableStateOf((existing?.dueDay ?: 1).toString()) }
    var hour by remember { mutableStateOf(existing?.remindHour ?: 9) }
    var minute by remember { mutableStateOf(existing?.remindMinute ?: 0) }
    var requireSalary by remember { mutableStateOf(existing?.requireSalary ?: true) }
    var isActive by remember { mutableStateOf(existing?.isActive ?: true) }
    var accMenu by remember { mutableStateOf(false) }
    var catMenu by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    val selAcc = activeAccs.firstOrNull { it.id == accountId }
    val selCat = catMap[categoryId]
    val selCatText = selCat?.let { c -> c.parentId?.let { "${catMap[it]?.name ?: ""} › ${c.name}" } ?: c.name } ?: "Select category"
    val previewDay = dueDayText.toIntOrNull()?.coerceIn(1, 31) ?: 1

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (existing == null) "Add Monthly Bill" else "Edit Monthly Bill", fontWeight = FontWeight.Bold)
                if (existing != null) IconButton(onClick = { onDelete(existing.id) }) { Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it; err = null }, label = { Text("Title (e.g. Chitty, Car EMI)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = amountText, onValueChange = { amountText = it; err = null }, label = { Text("Amount (${selAcc?.currencyCode ?: "SAR"})") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                Box {
                    OutlinedButton(onClick = { catMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(selCatText, modifier = Modifier.weight(1f)); Icon(Icons.Default.KeyboardArrowDown, null)
                    }
                    DropdownMenu(expanded = catMenu, onDismissRequest = { catMenu = false }) {
                        DropdownMenuItem(text = { Text("No category") }, onClick = { categoryId = null; catMenu = false })
                        expCats.sortedBy { c -> c.parentId?.let { "${catMap[it]?.name ?: ""}_${c.name}" } ?: c.name }.forEach { c ->
                            val lbl = c.parentId?.let { "${catMap[it]?.name ?: ""} › ${c.name}" } ?: c.name
                            DropdownMenuItem(text = { Text(lbl) }, onClick = { categoryId = c.id; catMenu = false })
                        }
                    }
                }
                Box {
                    OutlinedButton(onClick = { accMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(selAcc?.let { "${it.name} (${it.currencyCode})" } ?: "Select account", modifier = Modifier.weight(1f))
                        Icon(Icons.Default.KeyboardArrowDown, null)
                    }
                    DropdownMenu(expanded = accMenu, onDismissRequest = { accMenu = false }) {
                        activeAccs.forEach { a ->
                            DropdownMenuItem(text = { Text("${a.name} (${a.currencyCode})") }, onClick = { accountId = a.id; accMenu = false })
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = dueDayText, onValueChange = { dueDayText = it.filter(Char::isDigit).take(2) }, label = { Text("Day (1-31)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { TimePickerDialog(context, { _, h, m -> hour = h; minute = m }, hour, minute, false).show() }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.DateRange, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text(fmtTime12(hour, minute))
                    }
                }
                if (existing == null) {
                    val sample = RecurringRule(id = "", title = "", amount = 0.0, currencyCode = "SAR", accountId = "", dueDay = previewDay, startPeriod = computeStartPeriod(previewDay))
                    Text("First due: ${nextDueDateLabel(sample)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Only ask after Salary credit", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = requireSalary, onCheckedChange = { requireSalary = it })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Active", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = isActive, onCheckedChange = { isActive = it })
                }
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = {
            Button(onClick = {
                val t = title.trim()
                val amt = amountText.toDoubleOrNull() ?: 0.0
                val day = dueDayText.toIntOrNull()?.coerceIn(1, 31) ?: 0
                if (t.isEmpty() || amt <= 0.0 || selAcc == null || day !in 1..31) {
                    err = "Enter title, valid amount, account, and day (1-31)."; return@Button
                }
                onSave(RecurringRule(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    title = t, amount = amt, currencyCode = selAcc.currencyCode, accountId = selAcc.id,
                    categoryId = categoryId, dueDay = day, remindHour = hour, remindMinute = minute,
                    requireSalary = requireSalary, startPeriod = existing?.startPeriod ?: computeStartPeriod(day),
                    lastPaidPeriod = existing?.lastPaidPeriod, lastNotifiedDate = existing?.lastNotifiedDate,
                    isActive = isActive, updatedAt = nowIso()
                ))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun DueBillPromptDialog(
    rule: RecurringRule,
    salaryPool: TransactionItem?,
    currencies: List<CurrencyItem>,
    onYesPaid: () -> Unit,
    onNoLater: () -> Unit
) {
    val amtText = fmtMoney(rule.amount, rule.currencyCode, currencies)
    AlertDialog(
        onDismissRequest = onNoLater,
        title = { Text("Due Today: ${rule.title}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Today is the due date for ${rule.title} ($amtText). Have you paid it? Mark as paid?")
                if (salaryPool != null) {
                    Text("Salary Pool: ${fmtMoney(salaryPool.amount, salaryPool.currencyCode, currencies)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        confirmButton = { Button(onClick = onYesPaid) { Text("Yes, Paid") } },
        dismissButton = { TextButton(onClick = onNoLater) { Text("No / Later") } }
    )
}
