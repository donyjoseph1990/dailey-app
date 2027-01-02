package com.thornhill.dailey.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.thornhill.dailey.data.*
import com.thornhill.dailey.sync.*

@Composable
fun SmsTxPromptDialog(
    item: PendingSmsTx,
    pendingPositionLabel: String? = null,
    data: AppData,
    onConfirmAdd: (txType: String, accountId: String, categoryId: String?, note: String) -> Unit,
    onIgnore: () -> Unit,
    onLater: () -> Unit
) {
    val p = rememberDaileyPalette()
    val activeAccounts = remember(data.accounts) { data.accounts.filter { !it.isDeleted } }
    val catMap = remember(data.categories) { data.categories.associateBy { it.id } }

    var txType by remember(item.id) { mutableStateOf(if (item.txKind == "credit") "income" else "expense") }
    var accountId by remember(item.id) {
        val initial = item.matchedAccountId?.takeIf { id -> activeAccounts.any { it.id == id } }
            ?: SmsEngine.matchAccount(item, activeAccounts)?.id
            ?: activeAccounts.firstOrNull()?.id ?: ""
        mutableStateOf(initial)
    }
    var categoryId by remember(item.id) { mutableStateOf(SmsEngine.suggestCategoryId(item, txType, data.categories)) }
    var note by remember(item.id) {
        val parts = listOfNotNull(item.merchant, item.accountMask?.let { "A/C $it" })
        mutableStateOf(if (parts.isNotEmpty()) parts.joinToString(" · ") else item.bankName)
    }
    var showAccMenu by remember { mutableStateOf(false) }
    var showCatPicker by remember { mutableStateOf(false) }
    var showRaw by remember { mutableStateOf(false) }

    val selectedAcc = activeAccounts.firstOrNull { it.id == accountId }
    val accent = if (txType == "income") p.green else p.red
    val isDebit = item.txKind == "debit"
    val typeCats = remember(data.categories, txType) { data.categories.filter { !it.isDeleted && it.type == txType } }
    val catLabel = categoryId?.let { id ->
        val c = catMap[id]
        val par = c?.parentId?.let { catMap[it] }
        when { c == null -> "Optional"; par != null -> "${par.name} › ${c.name}"; else -> c.name }
    } ?: "Select (Optional)"

    Dialog(onDismissRequest = onLater, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    DaileyBadge(if (isDebit) "DEBIT SMS DETECTED" else "CREDIT SMS DETECTED", if (isDebit) p.red else p.green)
                    if (!pendingPositionLabel.isNullOrBlank()) DaileyBadge(pendingPositionLabel, p.blue)
                }
                Text(
                    item.bankName,
                    fontSize = 22.sp, fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center
                )
                if (!item.accountMask.isNullOrBlank()) {
                    DaileyBadge("Account ${item.accountMask}", p.teal)
                }
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 12.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            (if (isDebit) "-" else "+") + fmtMoney(item.amount, item.currencyCode, data.currencies),
                            fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = if (isDebit) p.red else p.green
                        )
                        if (!item.merchant.isNullOrBlank()) {
                            Text(item.merchant, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.DateRange, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(fmtDateTime(item.txAtIso), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DaileyFilterPill("Expense", txType == "expense", p.red, { txType = "expense"; categoryId = SmsEngine.suggestCategoryId(item, "expense", data.categories) }, Modifier.weight(1f))
                    DaileyFilterPill("Income", txType == "income", p.green, { txType = "income"; categoryId = SmsEngine.suggestCategoryId(item, "income", data.categories) }, Modifier.weight(1f))
                }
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
                if (selectedAcc != null && !selectedAcc.currencyCode.equals(item.currencyCode, true)) {
                    Text(
                        "Currency mismatch: SMS is ${item.currencyCode}, account is ${selectedAcc.currencyCode}. Switch account if needed.",
                        fontSize = 11.sp, color = p.amber, textAlign = TextAlign.Center
                    )
                }
                OutlinedTextField(
                    value = catLabel, onValueChange = {}, readOnly = true,
                    label = { Text(if (txType == "income") "Income Source" else "Category") },
                    trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null) },
                    modifier = Modifier.fillMaxWidth().clickable { showCatPicker = true },
                    enabled = false, colors = OutlinedTextFieldDefaults.colors(disabledTextColor = MaterialTheme.colorScheme.onSurface, disabledBorderColor = MaterialTheme.colorScheme.outline, disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant, disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant)
                )
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { showRaw = !showRaw }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (showRaw) "Hide SMS text" else "View original SMS (local only)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (showRaw) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(item.rawBody, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(10.dp))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onIgnore, modifier = Modifier.weight(0.85f)) { Text("Ignore", color = p.red) }
                    OutlinedButton(onClick = onLater, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(0.9f).height(44.dp)) { Text("Later") }
                    Button(
                        enabled = selectedAcc != null,
                        onClick = { onConfirmAdd(txType, accountId, categoryId, note) },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.45f).height(44.dp)
                    ) { Text(if (txType == "income") "Add Income" else "Add Expense", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
    if (showCatPicker) {
        DaileyCategoryPickerDialog(
            title = if (txType == "income") "Select Income Source" else "Select Category",
            categories = typeCats, selectedCategoryId = categoryId,
            onSelect = { categoryId = it }, onDismiss = { showCatPicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsInboxDialog(
    data: AppData,
    pendingList: List<PendingSmsTx>,
    handledList: List<PendingSmsTx>,
    onConfirmAdd: (PendingSmsTx, String, String, String?, String) -> Unit,
    onIgnore: (PendingSmsTx) -> Unit,
    onChanged: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val p = rememberDaileyPalette()
    val session = remember { SessionStore(context) }

    var autoEnabled by remember { mutableStateOf(session.smsAutoDetectEnabled) }
    var hasReceive by remember { mutableStateOf(SmsEngine.hasReceivePermission(context)) }
    var hasRead by remember { mutableStateOf(SmsEngine.hasReadPermission(context)) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var reviewing by remember { mutableStateOf<PendingSmsTx?>(null) }
    var showHandled by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasReceive = SmsEngine.hasReceivePermission(context)
        hasRead = SmsEngine.hasReadPermission(context)
        if (hasRead) {
            scanning = true
            Thread {
                val n = SmsEngine.scanRecentInbox(context, 7)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    scanning = false
                    statusMsg = if (n > 0) "Found $n new bank SMS alert(s)." else "No new bank SMS found in last 7 days."
                    onChanged()
                }
            }.start()
        } else if (!hasReceive) {
            statusMsg = "Permission denied. On Android 13+, open App Info → ⋮ → Allow restricted settings."
        }
        onChanged()
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Bank SMS Alerts", fontWeight = FontWeight.ExtraBold) },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") } },
                    actions = {
                        IconButton(
                            enabled = !scanning,
                            onClick = {
                                if (!hasRead) {
                                    permLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS))
                                } else {
                                    scanning = true
                                    Thread {
                                        val n = SmsEngine.scanRecentInbox(context, 7)
                                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                                            scanning = false
                                            statusMsg = if (n > 0) "Found $n new bank SMS alert(s)." else "No new bank SMS found in last 7 days."
                                            onChanged()
                                        }
                                    }.start()
                                }
                            }
                        ) {
                            if (scanning) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Default.Refresh, "Scan Inbox")
                        }
                    }
                )
            }
        ) { pad ->
            LazyColumn(
                Modifier.fillMaxSize().padding(pad).padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
            ) {
                item {
                    DaileyAccentCard(accent = if (hasReceive && autoEnabled) p.green else p.amber) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text("Auto-Detect Bank SMS", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Text("Parsed 100% locally. Always asks before adding.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = autoEnabled,
                                    onCheckedChange = { on ->
                                        autoEnabled = on; session.smsAutoDetectEnabled = on
                                        if (on && !hasReceive) permLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS))
                                        onChanged()
                                    }
                                )
                            }
                            if (!hasReceive || !hasRead) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.Warning, null, Modifier.size(15.dp), tint = p.amber)
                                    Text("SMS permission needed (Android 13+ sideload: enable 'Allow restricted settings' in App Info if blocked).", fontSize = 11.sp, color = p.amber)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = !scanning,
                                    onClick = { permLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)) }
                                ) { Text(if (hasRead && hasReceive) "Scan Last 7 Days" else "Grant SMS Permission") }
                            }
                            if (!statusMsg.isNullOrBlank()) {
                                Text(statusMsg!!, fontSize = 11.sp, color = p.blue, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                item {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("PENDING CONFIRMATION", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = p.blue)
                        DaileyBadge("${pendingList.size}", p.blue)
                    }
                }
                if (pendingList.isEmpty()) {
                    item {
                        Text(
                            "No pending bank SMS right now. New debit/credit SMS alerts will pop up automatically.",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                } else {
                    items(pendingList, key = { it.id }) { item ->
                        val isDebit = item.txKind == "debit"
                        val accent = if (isDebit) p.red else p.green
                        DaileyAccentCard(accent = accent, onClick = { reviewing = item }) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(item.bankName, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(end = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text((if (isDebit) "-" else "+") + fmtMoney(item.amount, item.currencyCode, data.currencies), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = accent)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    DaileyBadge(if (isDebit) "DEBIT" else "CREDIT", accent)
                                    item.accountMask?.let { DaileyBadge("A/C $it", p.teal) }
                                    item.merchant?.let { DaileyBadge(it, MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(fmtDateTime(item.txAtIso), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TextButton(onClick = { onIgnore(item) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) { Text("Ignore", fontSize = 12.sp, color = p.red) }
                                        FilledTonalButton(onClick = { reviewing = item }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp), modifier = Modifier.height(32.dp)) { Text("Review & Add", fontSize = 12.sp) }
                                    }
                                }
                            }
                        }
                    }
                }
                if (handledList.isNotEmpty()) {
                    item {
                        TextButton(onClick = { showHandled = !showHandled }, contentPadding = PaddingValues(0.dp)) {
                            Text(if (showHandled) "Hide Handled (${handledList.size})" else "Show Handled (${handledList.size})", fontSize = 12.sp)
                        }
                    }
                    if (showHandled) {
                        items(handledList, key = { "h_${it.id}" }) { item ->
                            val isAdded = item.status == "added"
                            val col = if (isAdded) p.green else MaterialTheme.colorScheme.outline
                            DaileyAccentCard(accent = col) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text("${item.bankName}${item.accountMask?.let { " $it" } ?: ""}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(fmtDateTime(item.txAtIso), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(fmtMoney(item.amount, item.currencyCode, data.currencies), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        DaileyBadge(if (isAdded) "ADDED" else "IGNORED", col)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    reviewing?.let { item ->
        SmsTxPromptDialog(
            item = item, data = data,
            onConfirmAdd = { t, aId, cId, note -> onConfirmAdd(item, t, aId, cId, note); reviewing = null },
            onIgnore = { onIgnore(item); reviewing = null },
            onLater = { reviewing = null }
        )
    }
}
