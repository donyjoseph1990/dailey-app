package com.thornhill.dailey.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.thornhill.dailey.data.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

private fun fmtTime12(h: Int, m: Int): String {
    val ampm = if (h < 12) "AM" else "PM"
    val hr = when { h == 0 -> 12; h > 12 -> h - 12; else -> h }
    return String.format(Locale.US, "%02d:%02d %s", hr, m, ampm)
}

private fun paidMonthLabel(rule: RecurringRule, today: LocalDate): String {
    val ym = rule.lastPaidPeriod?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: YearMonth.from(today)
    return ym.month.getDisplayName(TextStyle.FULL, Locale.US)
}

private fun categoryDisplayLabel(catId: String?, catMap: Map<String, CategoryItem>, emptyLabel: String): String {
    val cat = catId?.let { catMap[it] } ?: return emptyLabel
    val parent = cat.parentId?.let { catMap[it] }
    return if (parent != null) "${parent.name} › ${cat.name}" else cat.name
}

private fun isEmiRule(rule: RecurringRule, catMap: Map<String, CategoryItem>): Boolean {
    val cat = catMap[rule.categoryId]
    val parent = cat?.parentId?.let { catMap[it] }
    return rule.title.contains("emi", ignoreCase = true) ||
        rule.title.contains("loan", ignoreCase = true) ||
        cat?.name?.contains("emi", ignoreCase = true) == true ||
        parent?.name?.contains("emi", ignoreCase = true) == true
}

@Composable
private fun CategoryHierarchyPickerDialog(
    title: String,
    noneLabel: String,
    mainOnlySubtitle: String,
    categories: List<CategoryItem>,
    selectedCategoryId: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var browseParent by remember { mutableStateOf<CategoryItem?>(null) }
    val parents = remember(categories) {
        categories.filter { it.parentId == null }.sortedWith(compareBy({ it.sortOrder }, { it.name.lowercase() }))
    }
    val selectedParentId = remember(selectedCategoryId, categories) {
        val sel = categories.firstOrNull { it.id == selectedCategoryId }
        sel?.parentId ?: sel?.id
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            if (browseParent == null) {
                Text(title, fontWeight = FontWeight.SemiBold)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { browseParent = null }, contentPadding = PaddingValues(end = 8.dp)) {
                        Text("← Back")
                    }
                    Text(browseParent!!.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        text = {
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val curParent = browseParent
                if (curParent == null) {
                    item {
                        Surface(
                            onClick = { onSelect(null); onDismiss() },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selectedCategoryId == null) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(noneLabel, Modifier.padding(horizontal = 12.dp, vertical = 12.dp), fontWeight = FontWeight.Medium) }
                    }
                    items(parents, key = { it.id }) { p ->
                        val subCount = categories.count { it.parentId == p.id }
                        val isHi = selectedParentId == p.id
                        Surface(
                            onClick = { if (subCount > 0) browseParent = p else { onSelect(p.id); onDismiss() } },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isHi) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(p.name, fontWeight = if (isHi) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
                                if (subCount > 0) Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    val subs = categories.filter { it.parentId == curParent.id }.sortedWith(compareBy({ it.sortOrder }, { it.name.lowercase() }))
                    item {
                        Surface(
                            onClick = { onSelect(curParent.id); onDismiss() },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selectedCategoryId == curParent.id) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(curParent.name, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                Text(mainOnlySubtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    item { HorizontalDivider(Modifier.padding(vertical = 4.dp)) }
                    items(subs, key = { it.id }) { s ->
                        val isSel = selectedCategoryId == s.id
                        Surface(
                            onClick = { onSelect(s.id); onDismiss() },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(s.name, Modifier.padding(horizontal = 12.dp, vertical = 12.dp), fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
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
    var searchQuery by remember { mutableStateOf("") }
    var filterCatId by remember { mutableStateOf<String?>(null) }
    var showFilterPicker by remember { mutableStateOf(false) }

    val accMap = remember(data.accounts) { data.accounts.associateBy { it.id } }
    val expCats = remember(data.categories) { data.categories.filter { !it.isDeleted && it.type == "expense" } }
    val catMap = remember(data.categories) { data.categories.associateBy { it.id } }
    val today = remember { LocalDate.now() }
    val isDark = isSystemInDarkTheme()
    val nextBlue = if (isDark) Color(0xFF64B5F6) else Color(0xFF1565C0)
    val emiGreen = if (isDark) Color(0xFF66BB6A) else Color(0xFF2E7D32)

    val filteredRules = remember(rules, searchQuery, filterCatId, catMap, accMap) {
        val q = searchQuery.trim().lowercase()
        rules.filter { rule ->
            val cat = catMap[rule.categoryId]
            val parent = cat?.parentId?.let { catMap[it] }
            if (filterCatId != null && rule.categoryId != filterCatId && cat?.parentId != filterCatId) return@filter false
            if (q.isNotEmpty()) {
                val accName = accMap[rule.accountId]?.name?.lowercase() ?: ""
                val hit = rule.title.lowercase().contains(q) ||
                    (cat?.name?.lowercase()?.contains(q) == true) ||
                    (parent?.name?.lowercase()?.contains(q) == true) ||
                    accName.contains(q)
                if (!hit) return@filter false
            }
            true
        }
    }
    val activeTotals = remember(filteredRules, data, today) {
        filteredRules.filter {
            val st = evaluateRuleStatus(it, data, today).first
            st != RuleState.COMPLETED && st != RuleState.PAUSED
        }.groupBy { it.currencyCode }.mapValues { (_, list) -> list.sumOf { it.amount } }
    }
    val hasFilter = searchQuery.isNotBlank() || filterCatId != null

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
            Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Default.Search, "Search") },
                    trailingIcon = { if (searchQuery.isNotEmpty()) IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Default.Close, "Clear") } },
                    placeholder = { Text("Search bill, category, subcategory...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = filterCatId != null,
                        onClick = { showFilterPicker = true },
                        label = { Text(categoryDisplayLabel(filterCatId, catMap, "All Categories"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(16.dp)) },
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (hasFilter) {
                        TextButton(onClick = { searchQuery = ""; filterCatId = null }) { Text("Reset") }
                    }
                }
                if (rules.isNotEmpty()) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(if (hasFilter) "Showing ${filteredRules.size} of ${rules.size}" else "${rules.size} bills", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val sumText = if (activeTotals.isEmpty()) "No active total" else activeTotals.entries.joinToString("  •  ") { (c, v) -> fmtMoney(v, c, data.currencies) }
                            Text(sumText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                if (filteredRules.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(top = 24.dp), contentAlignment = Alignment.TopCenter) {
                        Text(
                            if (rules.isEmpty()) "No monthly bills yet. Tap + to add Chitty, EMI, or Rent." else "No bills match your search/filter.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(filteredRules, key = { it.id }) { rule ->
                            val (state, _) = evaluateRuleStatus(rule, data, today)
                            val accName = accMap[rule.accountId]?.let { cleanAccountLabel(it) } ?: ""
                            val catLabel = categoryDisplayLabel(rule.categoryId, catMap, "No category")
                            val nextDate = nextDueDateOrNull(rule, today)
                            val endText = fmtEndDate(rule.endDate)
                            val remCount = remainingPaymentsCount(rule, today)
                            val endPrefix = if (isEmiRule(rule, catMap)) "Last EMI" else "Ends"

                            Card(modifier = Modifier.fillMaxWidth().clickable { editing = rule; showEditor = true }) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(rule.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(end = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(fmtMoney(rule.amount, rule.currencyCode, data.currencies), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Text(if (accName.isNotEmpty()) "$catLabel · $accName" else catLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Every month day ${rule.dueDay} · ${fmtTime12(rule.remindHour, rule.remindMinute)} · Salary check: ${if (rule.requireSalary) "ON" else "OFF"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            when (state) {
                                                RuleState.PAID -> {
                                                    Text("Paid for ${paidMonthLabel(rule, today)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = nextBlue)
                                                    if (nextDate != null) Text("Next: $nextDate", style = MaterialTheme.typography.labelMedium, color = nextBlue)
                                                }
                                                RuleState.DUE -> {
                                                    Text("Due · Confirm paid", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                                                    if (nextDate != null) Text("Next: $nextDate", style = MaterialTheme.typography.labelSmall, color = nextBlue)
                                                }
                                                RuleState.WAITING_SALARY -> {
                                                    Text("Waiting for Salary", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                                                    if (nextDate != null) Text("Next: $nextDate", style = MaterialTheme.typography.labelSmall, color = nextBlue)
                                                }
                                                RuleState.UPCOMING -> {
                                                    if (nextDate != null) Text("Next: $nextDate", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, color = nextBlue)
                                                }
                                                RuleState.PAUSED -> Text("Paused", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                RuleState.COMPLETED -> Text("Completed", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = emiGreen)
                                            }
                                            if (state == RuleState.DUE && endText != null) {
                                                Text("$endPrefix: $endText${if (remCount != null && remCount > 0) " ($remCount left)" else ""}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, color = emiGreen)
                                            }
                                        }
                                        if (state == RuleState.DUE) {
                                            FilledTonalButton(onClick = { onMarkPaid(rule) }) { Text("Yes, Paid") }
                                        } else if (endText != null) {
                                            Surface(color = emiGreen.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                                                Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), horizontalAlignment = Alignment.End) {
                                                    Text("$endPrefix: $endText", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = emiGreen)
                                                    if (state != RuleState.COMPLETED && remCount != null && remCount > 0) {
                                                        Text("$remCount left", style = MaterialTheme.typography.labelSmall, color = emiGreen.copy(alpha = 0.85f))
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
    if (showFilterPicker) {
        CategoryHierarchyPickerDialog(
            title = "Filter by Category", noneLabel = "All Categories", mainOnlySubtitle = "All bills in this category & subcategories",
            categories = expCats, selectedCategoryId = filterCatId,
            onSelect = { filterCatId = it }, onDismiss = { showFilterPicker = false }
        )
    }
    if (showEditor) {
        RecurringBillEditorDialog(
            existing = editing, data = data,
            onDismiss = { showEditor = false; editing = null },
            onSave = { r -> onSaveRule(r); showEditor = false; editing = null },
            onDelete = { id -> onDeleteRule(id); showEditor = false; editing = null }
        )
    }
}

@Composable
private fun RecurringBillEditorDialog(
    existing: RecurringRule?,
    data: AppData,
    onDismiss: () -> Unit,
    onSave: (RecurringRule) -> Unit,
    onDelete: (String) -> Unit
) {
    val context = LocalContext.current
    val activeAccounts = remember(data.accounts) { data.accounts.filter { !it.isDeleted } }
    val expCats = remember(data.categories) { data.categories.filter { !it.isDeleted && it.type == "expense" } }
    val catMap = remember(data.categories) { data.categories.associateBy { it.id } }

    var title by remember { mutableStateOf(existing?.title ?: "") }
    var amountStr by remember { mutableStateOf(existing?.amount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    var accountId by remember { mutableStateOf(existing?.accountId ?: activeAccounts.firstOrNull()?.id) }
    var categoryId by remember { mutableStateOf(existing?.categoryId) }
    var dueDayStr by remember { mutableStateOf((existing?.dueDay ?: LocalDate.now().dayOfMonth).toString()) }
    var remindHour by remember { mutableStateOf(existing?.remindHour ?: 9) }
    var remindMinute by remember { mutableStateOf(existing?.remindMinute ?: 0) }
    var requireSalary by remember { mutableStateOf(existing?.requireSalary ?: true) }
    var isActive by remember { mutableStateOf(existing?.isActive ?: true) }
    var endDateStr by remember { mutableStateOf(existing?.endDate) }
    var showAccMenu by remember { mutableStateOf(false) }
    var showCatPicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val selectedAcc = activeAccounts.firstOrNull { it.id == accountId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (existing == null) "Add Monthly Bill" else "Edit Monthly Bill")
                if (existing != null) {
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
                }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (confirmDelete && existing != null) {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(8.dp)) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Delete \"${existing.title}\" reminder?", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { onDelete(existing.id) }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Delete") }
                                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
                            }
                        }
                    }
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title (e.g., Moneyview EMI, Rent)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = amountStr, onValueChange = { amountStr = it },
                    label = { Text("Amount (${selectedAcc?.currencyCode ?: "SAR"})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Box(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = selectedAcc?.let { cleanAccountLabel(it) } ?: "Select account",
                        onValueChange = {}, readOnly = true, label = { Text("Account") },
                        trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null) },
                        modifier = Modifier.fillMaxWidth().clickable { showAccMenu = true },
                        enabled = false, colors = OutlinedTextFieldDefaults.colors(disabledTextColor = MaterialTheme.colorScheme.onSurface, disabledBorderColor = MaterialTheme.colorScheme.outline, disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant, disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    DropdownMenu(expanded = showAccMenu, onDismissRequest = { showAccMenu = false }) {
                        activeAccounts.forEach { acc ->
                            DropdownMenuItem(text = { Text(cleanAccountLabel(acc)) }, onClick = { accountId = acc.id; showAccMenu = false })
                        }
                    }
                }
                OutlinedTextField(
                    value = categoryDisplayLabel(categoryId, catMap, "No category"),
                    onValueChange = {}, readOnly = true, label = { Text("Category") },
                    trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null) },
                    modifier = Modifier.fillMaxWidth().clickable { showCatPicker = true },
                    enabled = false, colors = OutlinedTextFieldDefaults.colors(disabledTextColor = MaterialTheme.colorScheme.onSurface, disabledBorderColor = MaterialTheme.colorScheme.outline, disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant, disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = dueDayStr, onValueChange = { dueDayStr = it.filter { ch -> ch.isDigit() }.take(2) },
                        label = { Text("Due Day (1–31)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = { TimePickerDialog(context, { _, h, m -> remindHour = h; remindMinute = m }, remindHour, remindMinute, false).show() },
                        modifier = Modifier.weight(1f).height(56.dp)
                    ) {
                        Icon(Icons.Default.DateRange, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(fmtTime12(remindHour, remindMinute), maxLines = 1)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = fmtEndDate(endDateStr) ?: "No end date (repeats monthly)",
                        onValueChange = {}, readOnly = true, label = { Text("Last EMI / End Date (Optional)") },
                        trailingIcon = { Icon(Icons.Default.DateRange, null) },
                        modifier = Modifier.weight(1f).clickable {
                            val init = parseEndDate(endDateStr) ?: LocalDate.now()
                            DatePickerDialog(context, { _, y, m, d -> endDateStr = LocalDate.of(y, m + 1, d).toString() }, init.year, init.monthValue - 1, init.dayOfMonth).show()
                        },
                        enabled = false, colors = OutlinedTextFieldDefaults.colors(disabledTextColor = MaterialTheme.colorScheme.onSurface, disabledBorderColor = MaterialTheme.colorScheme.outline, disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant, disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    if (endDateStr != null) {
                        IconButton(onClick = { endDateStr = null }) { Icon(Icons.Default.Close, "Clear end date") }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Only ask after Salary credit", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = requireSalary, onCheckedChange = { requireSalary = it })
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Active", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isActive, onCheckedChange = { isActive = it })
                }
            }
        },
        confirmButton = {
            val amt = amountStr.toDoubleOrNull() ?: 0.0
            val due = dueDayStr.toIntOrNull()?.coerceIn(1, 31) ?: 1
            Button(
                enabled = title.isNotBlank() && amt > 0.0 && selectedAcc != null,
                onClick = {
                    val acc = selectedAcc!!
                    val saved = (existing ?: RecurringRule(
                        id = UUID.randomUUID().toString(), title = title.trim(), amount = amt,
                        currencyCode = acc.currencyCode, accountId = acc.id, dueDay = due,
                        startPeriod = computeStartPeriod(due)
                    )).copy(
                        title = title.trim(), amount = amt, currencyCode = acc.currencyCode,
                        accountId = acc.id, categoryId = categoryId, dueDay = due,
                        remindHour = remindHour, remindMinute = remindMinute, requireSalary = requireSalary,
                        isActive = isActive, isDeleted = false, updatedAt = nowIso(), endDate = endDateStr
                    )
                    onSave(saved)
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
    if (showCatPicker) {
        CategoryHierarchyPickerDialog(
            title = "Select Category", noneLabel = "No category", mainOnlySubtitle = "Select main category only",
            categories = expCats, selectedCategoryId = categoryId,
            onSelect = { categoryId = it }, onDismiss = { showCatPicker = false }
        )
    }
}

@Composable
fun DueBillPromptDialog(
    rule: RecurringRule,
    salaryPool: TransactionItem?,
    currencies: List<CurrencyItem>,
    onYesPaid: () -> Unit,
    onNoLater: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onNoLater,
        title = { Text("Bill Due: ${rule.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Today is the due date for ${rule.title} (${fmtMoney(rule.amount, rule.currencyCode, currencies)}). Have you paid it? Mark as paid?")
                if (salaryPool != null) {
                    Text("Salary detected: ${fmtMoney(salaryPool.amount, salaryPool.currencyCode, currencies)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                fmtEndDate(rule.endDate)?.let { end ->
                    Text("Last payment date: $end", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { Button(onClick = onYesPaid) { Text("Yes, Paid") } },
        dismissButton = { TextButton(onClick = onNoLater) { Text("No / Later") } }
    )
}
