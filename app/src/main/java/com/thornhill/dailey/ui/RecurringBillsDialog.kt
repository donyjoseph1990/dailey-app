package com.thornhill.dailey.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.thornhill.dailey.data.*
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.UUID

private fun fmtTime12(h: Int, m: Int): String {
    val ampm = if (h < 12) "AM" else "PM"
    val hr = when { h == 0 -> 12; h > 12 -> h - 12; else -> h }
    return String.format(Locale.US, "%d:%02d %s", hr, m, ampm)
}

private fun paidMonthShort(rule: RecurringRule, today: LocalDate): String {
    val ym = rule.lastPaidPeriod?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: YearMonth.from(today)
    return ym.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.US)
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

private fun isSavingsLike(catId: String?, title: String, catMap: Map<String, CategoryItem>): Boolean {
    val cat = catId?.let { catMap[it] }
    val parent = cat?.parentId?.let { catMap[it] }
    val text = listOfNotNull(cat?.name, parent?.name, title).joinToString(" ").lowercase()
    val keywords = listOf("saving", "chitty", "lic", "insurance", "deposit", "invest", "gold", "recurring")
    if (keywords.any { text.contains(it) }) return true
    return Regex("\\b(rd|fd|ppf|sip)\\b").containsMatchIn(text)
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
    val statusRed = if (isDark) Color(0xFFEF5350) else Color(0xFFD32F2F)
    val nextBlue = if (isDark) Color(0xFF64B5F6) else Color(0xFF1565C0)
    val emiGreen = if (isDark) Color(0xFF66BB6A) else Color(0xFF2E7D32)
    val waitAmber = if (isDark) Color(0xFFFFB74D) else Color(0xFFEF6C00)
    val bankTeal = if (isDark) Color(0xFF4DD0E1) else Color(0xFF00838F)

    val filteredRules = remember(rules, searchQuery, filterCatId, catMap, accMap, data, today) {
        val q = searchQuery.trim().lowercase()
        val matched = rules.filter { rule ->
            val cat = catMap[rule.categoryId]
            val parent = cat?.parentId?.let { catMap[it] }
            if (filterCatId != null && rule.categoryId != filterCatId && cat?.parentId != filterCatId) return@filter false
            if (q.isNotEmpty()) {
                val accName = accMap[rule.accountId]?.name?.lowercase() ?: ""
                val bankName = rule.targetBank?.lowercase() ?: ""
                val hit = rule.title.lowercase().contains(q) ||
                    (cat?.name?.lowercase()?.contains(q) == true) ||
                    (parent?.name?.lowercase()?.contains(q) == true) ||
                    accName.contains(q) || bankName.contains(q)
                if (!hit) return@filter false
            }
            true
        }
        matched.sortedWith(compareBy({
            when (evaluateRuleStatus(it, data, today).first) {
                RuleState.DUE -> 0
                RuleState.WAITING_SALARY -> 1
                RuleState.UPCOMING -> 2
                RuleState.PAID -> 3
                RuleState.PAUSED -> 4
                RuleState.COMPLETED -> 5
            }
        }, { it.dueDay }, { it.title.lowercase() }))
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
            Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.weight(1f).height(44.dp)) {
                        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Search, "Search", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (searchQuery.isEmpty()) {
                                    Text("Search bills...", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                BasicTextField(
                                    value = searchQuery, onValueChange = { searchQuery = it }, singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                Icon(Icons.Default.Close, "Clear", Modifier.size(18.dp).clickable { searchQuery = "" }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Surface(
                        onClick = { showFilterPicker = true },
                        shape = RoundedCornerShape(22.dp),
                        color = if (filterCatId != null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.height(44.dp)
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(filterCatId?.let { catMap[it]?.name } ?: "Category", style = MaterialTheme.typography.labelLarge, fontWeight = if (filterCatId != null) FontWeight.SemiBold else FontWeight.Medium, color = if (filterCatId != null) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 92.dp))
                            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(16.dp), tint = if (filterCatId != null) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (rules.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (hasFilter) "${filteredRules.size} of ${rules.size} bills" else "${rules.size} bills", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (hasFilter) {
                                Text("Reset", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { searchQuery = ""; filterCatId = null })
                            }
                        }
                        val sumText = if (activeTotals.isEmpty()) "No active total" else activeTotals.entries.joinToString("  •  ") { (c, v) -> fmtMoney(v, c, data.currencies) }
                        Text(sumText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                if (filteredRules.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(top = 28.dp), contentAlignment = Alignment.TopCenter) {
                        Text(
                            if (rules.isEmpty()) "No monthly bills yet. Tap + to add Chitty, EMI, or Rent." else "No bills match your search/filter.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(top = 2.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(filteredRules, key = { it.id }) { rule ->
                            val (state, _) = evaluateRuleStatus(rule, data, today)
                            val accName = accMap[rule.accountId]?.let { cleanAccountLabel(it) } ?: ""
                            val catLabel = categoryDisplayLabel(rule.categoryId, catMap, "No category")
                            val nextDate = nextDueDateOrNull(rule, today)
                            val endText = fmtEndDate(rule.endDate)
                            val remCount = remainingPaymentsCount(rule, today)
                            val endPrefix = if (isEmiRule(rule, catMap)) "Last EMI" else "Ends"
                            val accent = when (state) {
                                RuleState.DUE -> statusRed
                                RuleState.PAID -> nextBlue
                                RuleState.WAITING_SALARY -> waitAmber
                                RuleState.UPCOMING -> nextBlue.copy(alpha = 0.8f)
                                RuleState.COMPLETED -> emiGreen
                                RuleState.PAUSED -> MaterialTheme.colorScheme.outline
                            }
                            val statusText = when (state) {
                                RuleState.DUE -> "DUE NOW"
                                RuleState.PAID -> "PAID · ${paidMonthShort(rule, today)}"
                                RuleState.WAITING_SALARY -> "WAITING SALARY"
                                RuleState.UPCOMING -> "UPCOMING"
                                RuleState.COMPLETED -> "COMPLETED"
                                RuleState.PAUSED -> "PAUSED"
                            }

                            Surface(
                                onClick = { editing = rule; showEditor = true },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = if (state == RuleState.DUE) BorderStroke(1.dp, statusRed.copy(alpha = 0.45f)) else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                                    Box(Modifier.width(4.dp).fillMaxHeight().background(accent))
                                    Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(rule.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                            Text(fmtMoney(rule.amount, rule.currencyCode, data.currencies), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = if (state == RuleState.DUE) statusRed else MaterialTheme.colorScheme.onSurface)
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Row(Modifier.weight(1f).padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Surface(color = accent.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                                                    Text(statusText, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
                                                }
                                                if (nextDate != null && state != RuleState.PAUSED) {
                                                    Text("Next: $nextDate", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = nextBlue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                            if (state == RuleState.DUE) {
                                                Button(
                                                    onClick = { onMarkPaid(rule) },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.height(32.dp)
                                                ) { Text("Yes, Paid", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                                            }
                                        }
                                        if (endText != null || !rule.targetBank.isNullOrBlank()) {
                                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                if (endText != null) {
                                                    Surface(color = emiGreen.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp)) {
                                                        val leftTxt = if (state != RuleState.COMPLETED && remCount != null && remCount > 0) " · $remCount left" else ""
                                                        Text("$endPrefix: $endText$leftTxt", modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = emiGreen, maxLines = 1)
                                                    }
                                                }
                                                if (!rule.targetBank.isNullOrBlank()) {
                                                    Surface(color = bankTeal.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp)) {
                                                        Text("→ ${rule.targetBank}", modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = bankTeal, maxLines = 1)
                                                    }
                                                }
                                            }
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(if (accName.isNotEmpty()) "$catLabel · $accName" else catLabel, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                            val salTag = if (rule.requireSalary) " · Sal" else ""
                                            Text("Day ${rule.dueDay} · ${fmtTime12(rule.remindHour, rule.remindMinute)}$salTag", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f), maxLines = 1)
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
    val bankSuggestions = remember(activeAccounts) {
        val sav = activeAccounts.filter { it.groupType == "savings" }
        if (sav.isNotEmpty()) sav else activeAccounts.filter { it.groupType == "bank" }
    }

    var title by remember { mutableStateOf(existing?.title ?: "") }
    var amountStr by remember { mutableStateOf(existing?.amount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    var accountId by remember { mutableStateOf(existing?.accountId ?: activeAccounts.firstOrNull()?.id) }
    var categoryId by remember { mutableStateOf(existing?.categoryId) }
    var targetBank by remember { mutableStateOf(existing?.targetBank ?: "") }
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
    val isSav = isSavingsLike(categoryId, title, catMap)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (existing == null) "Add Monthly Bill" else "Edit Monthly Bill", fontWeight = FontWeight.Bold)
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
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title (e.g., Bajaj EMI, Rent, LIC)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = amountStr, onValueChange = { amountStr = it },
                    label = { Text("Amount (${selectedAcc?.currencyCode ?: "SAR"})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Box(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = selectedAcc?.let { cleanAccountLabel(it) } ?: "Select account",
                        onValueChange = {}, readOnly = true, label = { Text("Pay From Account") },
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
                OutlinedTextField(
                    value = targetBank, onValueChange = { targetBank = it },
                    label = { Text(if (isSav) "Savings Bank / Policy (e.g., SBI, HDFC RD)" else "Destination Bank (Optional)") },
                    placeholder = { Text("Which bank is this saved to?") },
                    trailingIcon = { if (targetBank.isNotEmpty()) IconButton(onClick = { targetBank = "" }) { Icon(Icons.Default.Close, "Clear bank", Modifier.size(18.dp)) } },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                if (bankSuggestions.isNotEmpty() && (isSav || targetBank.isNotBlank())) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        bankSuggestions.forEach { acc ->
                            FilterChip(selected = targetBank.equals(acc.name, ignoreCase = true), onClick = { targetBank = acc.name }, label = { Text(acc.name, maxLines = 1) })
                        }
                    }
                }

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
                        isActive = isActive, isDeleted = false, updatedAt = nowIso(),
                        endDate = endDateStr, targetBank = targetBank.trim().ifBlank { null }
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
    val isDark = isSystemInDarkTheme()
    val dueRed = if (isDark) Color(0xFFEF5350) else Color(0xFFD32F2F)
    val emiGreen = if (isDark) Color(0xFF66BB6A) else Color(0xFF2E7D32)
    val bankTeal = if (isDark) Color(0xFF4DD0E1) else Color(0xFF00838F)
    val dueDateText = remember(rule) { nextDueDateLabel(rule) }

    Dialog(onDismissRequest = onNoLater) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(color = dueRed.copy(alpha = 0.14f), shape = RoundedCornerShape(20.dp)) {
                    Text("DUE TODAY", modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = dueRed)
                }
                Text(rule.title, fontSize = 23.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 14.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(fmtMoney(rule.amount, rule.currencyCode, currencies), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = dueRed)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.DateRange, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Due: $dueDateText", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
                if (!rule.targetBank.isNullOrBlank() || !rule.endDate.isNullOrBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        fmtEndDate(rule.endDate)?.let { end ->
                            Surface(color = emiGreen.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp)) {
                                Text("Last: $end", modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = emiGreen)
                            }
                        }
                        if (!rule.targetBank.isNullOrBlank()) {
                            Surface(color = bankTeal.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp)) {
                                Text("→ ${rule.targetBank}", modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = bankTeal)
                            }
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Have you paid this bill?", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (salaryPool != null) {
                        Text("Salary pool: ${fmtMoney(salaryPool.amount, salaryPool.currencyCode, currencies)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onNoLater, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).height(44.dp)) {
                        Text("Later", fontWeight = FontWeight.Medium)
                    }
                    Button(onClick = onYesPaid, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1.4f).height(44.dp)) {
                        Text("Yes, Paid", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
