package com.thornhill.dailey.ui

import android.app.DatePickerDialog
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.thornhill.dailey.data.*
import com.thornhill.dailey.sync.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

private val pickDateFmt = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfExportDialog(
    data: AppData,
    email: String,
    monthStartDay: Int,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val exec = remember { Executors.newSingleThreadExecutor() }
    val main = remember { Handler(Looper.getMainLooper()) }
    DisposableEffect(Unit) { onDispose { exec.shutdown() } }

    val activeAccounts = remember(data.accounts) { data.accounts.filter { !it.isDeleted } }
    var reportTitle by remember { mutableStateOf("Dailey Financial Report") }
    var customNote by remember { mutableStateOf("") }
    var orientation by remember { mutableStateOf(PdfOrientation.PORTRAIT) }
    var layout by remember { mutableStateOf(PdfLayout.STANDARD) }
    var period by remember { mutableStateOf(PdfPeriod.THIS_MONTH) }
    var customFrom by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var customTo by remember { mutableStateOf(LocalDate.now()) }
    var incIncome by remember { mutableStateOf(true) }
    var incExpense by remember { mutableStateOf(true) }
    var incTransfer by remember { mutableStateOf(true) }
    var selectedAccIds by remember { mutableStateOf(setOf<String>()) }
    var selectedCols by remember {
        mutableStateOf(listOf(PdfColumn.DATE, PdfColumn.TYPE, PdfColumn.CATEGORY, PdfColumn.ACCOUNT, PdfColumn.AMOUNT, PdfColumn.NOTE))
    }
    var subPath by remember { mutableStateOf(true) }
    var incSummary by remember { mutableStateOf(true) }
    var incBreakdown by remember { mutableStateOf(true) }
    var incBalances by remember { mutableStateOf(false) }
    var incEmail by remember { mutableStateOf(true) }
    var newestFirst by remember { mutableStateOf(true) }
    var colorAmounts by remember { mutableStateOf(true) }
    var generating by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val opts = remember(
        reportTitle, customNote, orientation, layout, period, customFrom, customTo,
        incIncome, incExpense, incTransfer, selectedAccIds, selectedCols,
        subPath, incSummary, incBreakdown, incBalances, incEmail, newestFirst, colorAmounts
    ) {
        PdfExportOptions(
            reportTitle = reportTitle, customNote = customNote, orientation = orientation,
            layout = layout, period = period, customFrom = customFrom, customTo = customTo,
            includeIncome = incIncome, includeExpense = incExpense, includeTransfer = incTransfer,
            selectedAccountIds = selectedAccIds, columns = selectedCols,
            includeSubcategoryPath = subPath, includeSummary = incSummary,
            includeCategoryBreakdown = incBreakdown, includeAccountBalances = incBalances,
            includeUserEmail = incEmail, newestFirst = newestFirst, colorCodedAmounts = colorAmounts
        )
    }
    val matchedCount = remember(data, opts, monthStartDay) { PdfExporter.filterTransactions(data, opts, monthStartDay).size }
    val canGenerate = !generating && (
        (layout == PdfLayout.SUMMARY_ONLY && (incSummary || incBreakdown || incBalances) && (matchedCount > 0 || incBalances)) ||
            (layout != PdfLayout.SUMMARY_ONLY && selectedCols.isNotEmpty() && matchedCount > 0)
        )

    Dialog(onDismissRequest = { if (!generating) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Export PDF Report", fontWeight = FontWeight.Bold)
                            Text("$matchedCount entries match filters", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    navigationIcon = { IconButton(onClick = { if (!generating) onDismiss() }) { Icon(Icons.Default.Close, "Close") } }
                )
            },
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 4.dp) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("$matchedCount entries", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Text(if (layout == PdfLayout.SUMMARY_ONLY) "Summary only" else "${selectedCols.size} columns · ${orientation.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(
                            enabled = canGenerate,
                            onClick = {
                                generating = true; errorMsg = null
                                exec.execute {
                                    val res = PdfExporter.generatePdf(context, data, email, monthStartDay, opts)
                                    main.post {
                                        generating = false
                                        val file = res.file
                                        if (file != null) {
                                            val err = PdfExporter.sharePdf(context, file, reportTitle.trim().ifBlank { "Dailey PDF Report" })
                                            if (err != null) errorMsg = err else onDismiss()
                                        } else errorMsg = res.error ?: "PDF failed"
                                    }
                                }
                            }
                        ) {
                            if (generating) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            else Icon(Icons.Default.Share, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (generating) "Creating..." else "Share PDF")
                        }
                    }
                }
            }
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                PdfSectionCard("Report Details") {
                    OutlinedTextField(value = reportTitle, onValueChange = { reportTitle = it }, label = { Text("Report Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = customNote, onValueChange = { customNote = it }, label = { Text("Custom Note / Header Info (Optional)") }, maxLines = 2, modifier = Modifier.fillMaxWidth())
                }
                PdfSectionCard("Format & Layout") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PdfOrientation.entries.forEach { o -> FilterChip(selected = orientation == o, onClick = { orientation = o }, label = { Text(o.label) }, modifier = Modifier.weight(1f)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PdfLayout.entries.forEach { l -> FilterChip(selected = layout == l, onClick = { layout = l }, label = { Text(l.label, maxLines = 1) }, modifier = Modifier.weight(1f)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = newestFirst, onClick = { newestFirst = true }, label = { Text("Newest First") }, modifier = Modifier.weight(1f))
                        FilterChip(selected = !newestFirst, onClick = { newestFirst = false }, label = { Text("Oldest First") }, modifier = Modifier.weight(1f))
                    }
                    PdfToggleRow("Color-coded amounts (+ / -)", colorAmounts) { colorAmounts = it }
                }

                PdfSectionCard("Date Range & Filters") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PdfPeriod.entries.forEach { p -> FilterChip(selected = period == p, onClick = { period = p }, label = { Text(p.label, maxLines = 1) }) }
                    }
                    if (period == PdfPeriod.CUSTOM) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { DatePickerDialog(context, { _, y, m, d -> customFrom = LocalDate.of(y, m + 1, d) }, customFrom.year, customFrom.monthValue - 1, customFrom.dayOfMonth).show() }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.DateRange, null, Modifier.size(15.dp)); Spacer(Modifier.width(4.dp))
                                Text(customFrom.format(pickDateFmt), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                            OutlinedButton(onClick = { DatePickerDialog(context, { _, y, m, d -> customTo = LocalDate.of(y, m + 1, d) }, customTo.year, customTo.monthValue - 1, customTo.dayOfMonth).show() }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.DateRange, null, Modifier.size(15.dp)); Spacer(Modifier.width(4.dp))
                                Text(customTo.format(pickDateFmt), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }
                    }
                    Text("Types", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = incExpense, onClick = { incExpense = !incExpense }, label = { Text("Expense") }, modifier = Modifier.weight(1f))
                        FilterChip(selected = incIncome, onClick = { incIncome = !incIncome }, label = { Text("Income") }, modifier = Modifier.weight(1f))
                        FilterChip(selected = incTransfer, onClick = { incTransfer = !incTransfer }, label = { Text("Transfer") }, modifier = Modifier.weight(1f))
                    }
                    if (activeAccounts.isNotEmpty()) {
                        Text("Accounts (empty = All)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = selectedAccIds.isEmpty(), onClick = { selectedAccIds = emptySet() }, label = { Text("All") })
                            activeAccounts.forEach { acc ->
                                val isSel = acc.id in selectedAccIds
                                FilterChip(
                                    selected = isSel,
                                    onClick = { selectedAccIds = if (isSel) selectedAccIds - acc.id else selectedAccIds + acc.id },
                                    label = { Text(acc.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                }

                if (layout != PdfLayout.SUMMARY_ONLY) {
                    PdfSectionCard("Columns to Include") {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = { selectedCols = PdfColumn.entries.toList() }) { Text("Select All") }
                            TextButton(onClick = { selectedCols = listOf(PdfColumn.DATE, PdfColumn.TYPE, PdfColumn.CATEGORY, PdfColumn.ACCOUNT, PdfColumn.AMOUNT, PdfColumn.NOTE) }) { Text("Default") }
                            TextButton(onClick = { selectedCols = listOf(PdfColumn.DATE, PdfColumn.CATEGORY, PdfColumn.AMOUNT) }) { Text("Minimal") }
                        }
                        PdfColumn.entries.chunked(3).forEach { rowCols ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowCols.forEach { col ->
                                    val isSel = col in selectedCols
                                    FilterChip(
                                        selected = isSel,
                                        onClick = { selectedCols = if (isSel) selectedCols - col else selectedCols + col },
                                        leadingIcon = if (isSel) ({ Icon(Icons.Default.Check, null, Modifier.size(14.dp)) }) else null,
                                        label = { Text(col.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(3 - rowCols.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        if (selectedCols.isNotEmpty()) {
                            Text("Order: ${selectedCols.joinToString(" › ") { it.label }}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        } else {
                            Text("Select at least one column", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        }
                        if (orientation == PdfOrientation.PORTRAIT && selectedCols.size > 6) {
                            Text("Tip: Switch to Landscape for wider columns.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                        }
                        PdfToggleRow("Show full path (Parent › Subcategory)", subPath) { subPath = it }
                    }
                }
                PdfSectionCard("Extra Sections") {
                    PdfToggleRow("Summary cards (Income / Expense / Net)", incSummary) { incSummary = it }
                    PdfToggleRow("Category & Source breakdown", incBreakdown) { incBreakdown = it }
                    PdfToggleRow("Account balances snapshot", incBalances) { incBalances = it }
                    PdfToggleRow("Show account email in header", incEmail) { incEmail = it }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun PdfSectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun PdfToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
