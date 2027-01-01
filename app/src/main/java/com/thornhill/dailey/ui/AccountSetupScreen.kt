package com.thornhill.dailey.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.thornhill.dailey.data.*
import java.util.Locale
import java.util.UUID

data class AccountSetupPayload(
    val mode: String,
    val primaryCurrency: String,
    val secondaryCurrency: String?,
    val currenciesToUpsert: List<CurrencyItem>,
    val newAccounts: List<AccountItem>,
    val removeCurrencyCodes: List<String>,
    val removeAccountIds: List<String>
)

@Composable
fun SetupCheckLoadingScreen(
    errorMsg: String?,
    onRetry: () -> Unit,
    onSignOut: () -> Unit
) {
    val p = rememberDaileyPalette()
    Scaffold { pad ->
        Box(Modifier.fillMaxSize().padding(pad).padding(24.dp), contentAlignment = Alignment.Center) {
            DaileyAccentCard(accent = if (errorMsg != null) p.red else p.blue) {
                Column(
                    Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Dailey", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                    if (errorMsg == null) {
                        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp, color = p.blue)
                        Text("Checking your account setup...", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text(errorMsg, style = MaterialTheme.typography.bodySmall, color = p.red, textAlign = TextAlign.Center)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onSignOut) { Text("Sign Out") }
                            Button(onClick = onRetry) { Text("Retry") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountryPickerDialog(
    title: String,
    selectedId: String?,
    excludedId: String?,
    onSelect: (CountryPreset) -> Unit,
    onDismiss: () -> Unit
) {
    val p = rememberDaileyPalette()
    var query by remember { mutableStateOf("") }
    val list = remember(query, excludedId) {
        val q = query.trim().lowercase()
        COUNTRY_PRESETS.filter { c ->
            if (c.id == excludedId) return@filter false
            q.isEmpty() || c.name.lowercase().contains(q) || c.currencyCode.lowercase().contains(q) || c.shortName.lowercase().contains(q)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DaileySearchBar(query = query, onQueryChange = { query = it }, placeholder = "Search country or currency...", modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(list, key = { it.id }) { c ->
                        val isSel = c.id == selectedId
                        Surface(
                            onClick = { onSelect(c); onDismiss() },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSel) p.blue.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = if (isSel) BorderStroke(1.dp, p.blue.copy(alpha = 0.55f)) else null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(c.name, fontSize = 14.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium)
                                    Text("${c.currencyCode} · Symbol: ${c.symbol}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (isSel) Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = p.blue)
                                else DaileyBadge(c.currencyCode, p.blue)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSetupScreen(
    existingData: AppData,
    isChangingExisting: Boolean,
    initialMode: String,
    initialPrimaryCurrency: String,
    initialSecondaryCurrency: String?,
    saving: Boolean,
    errorMsg: String?,
    onComplete: (AccountSetupPayload) -> Unit,
    onDismiss: (() -> Unit)? = null
) {
    val p = rememberDaileyPalette()
    val activeAccounts = remember(existingData.accounts) { existingData.accounts.filter { !it.isDeleted } }
    val activeCurCodes = remember(activeAccounts) { activeAccounts.map { it.currencyCode }.distinct() }
    val usedAccountIds = remember(existingData.transactions) {
        existingData.transactions.filter { !it.isDeleted }.flatMap { listOfNotNull(it.accountId, it.toAccountId) }.toSet()
    }

    var mode by remember { mutableStateOf(if (initialMode == "single") "single" else "multi") }
    var primaryCountry by remember {
        mutableStateOf(countryByCurrency(initialPrimaryCurrency) ?: countryById("IN")!!)
    }
    var secondaryCountry by remember {
        val initSec = initialSecondaryCurrency?.let { countryByCurrency(it) }
        val fallback = if (primaryCountry.id == "IN") countryById("AE")!! else countryById("IN")!!
        mutableStateOf(if (initSec != null && initSec.id != primaryCountry.id) initSec else fallback)
    }
    var singleBankName by remember { mutableStateOf("Primary Bank") }
    var singleAddCash by remember { mutableStateOf(false) }
    var multiPrimaryBank by remember { mutableStateOf("Primary Bank") }
    var multiSecondaryBank by remember { mutableStateOf("Home Bank") }
    var multiAddCash by remember { mutableStateOf(true) }
    var rateStr by remember(primaryCountry, secondaryCountry) {
        mutableStateOf(fmtRateInput(defaultUnitsPerPrimary(primaryCountry, secondaryCountry)))
    }
    var pickerTarget by remember { mutableStateOf<String?>(null) }

    val removableOtherAccounts = remember(activeAccounts, primaryCountry, usedAccountIds, isChangingExisting) {
        if (!isChangingExisting) emptyList()
        else activeAccounts.filter { it.currencyCode != primaryCountry.currencyCode && it.id !in usedAccountIds }
    }
    val lockedOtherAccounts = remember(activeAccounts, primaryCountry, usedAccountIds, isChangingExisting) {
        if (!isChangingExisting) emptyList()
        else activeAccounts.filter { it.currencyCode != primaryCountry.currencyCode && it.id in usedAccountIds }
    }
    val rateVal = rateStr.toDoubleOrNull()?.takeIf { it > 0.0 } ?: defaultUnitsPerPrimary(primaryCountry, secondaryCountry)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (isChangingExisting) "Country & Account Mode" else "Set Up Dailey", fontWeight = FontWeight.ExtraBold)
                        Text(if (isChangingExisting) "Switch Single or Multi-Country safely" else "Choose single or dual-country tracking", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                    if (isChangingExisting && onDismiss != null) {
                        IconButton(onClick = { if (!saving) onDismiss() }) { Icon(Icons.Default.Close, "Close") }
                    }
                }
            )
        },

        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 4.dp) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg, fontSize = 12.sp, color = p.red, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        enabled = !saving && (mode == "single" || rateVal > 0.0),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        onClick = {
                            val now = nowIso()
                            val payload = if (mode == "single") {
                                val c1 = primaryCountry
                                val curList = listOf(CurrencyItem(c1.currencyCode, c1.symbol, 1.0, true, now, true))
                                val hasC1 = activeAccounts.any { it.currencyCode == c1.currencyCode }
                                val accs = if (isChangingExisting && hasC1) emptyList() else buildList {
                                    val bName = singleBankName.trim().ifBlank { "Primary Bank" }
                                    add(AccountItem(UUID.randomUUID().toString(), bName, "bank", c1.currencyCode, updatedAt = now, isDirty = true))
                                    if (singleAddCash) add(AccountItem(UUID.randomUUID().toString(), "Cash", "cash", c1.currencyCode, updatedAt = now, isDirty = true))
                                }
                                val remAccIds = if (isChangingExisting && lockedOtherAccounts.isEmpty()) removableOtherAccounts.map { it.id } else emptyList()
                                val remCurs = if (!isChangingExisting) listOf("SAR", "INR", "USD").filter { it != c1.currencyCode }
                                    else if (lockedOtherAccounts.isEmpty()) existingData.currencies.map { it.code }.filter { it != c1.currencyCode }
                                    else emptyList()
                                AccountSetupPayload("single", c1.currencyCode, null, curList, accs, remCurs, remAccIds)
                            } else {
                                val c1 = primaryCountry
                                val c2 = secondaryCountry
                                val curList = listOf(
                                    CurrencyItem(c1.currencyCode, c1.symbol, 1.0, true, now, true),
                                    CurrencyItem(c2.currencyCode, c2.symbol, 1.0 / rateVal, false, now, true)
                                )
                                val hasC1 = activeAccounts.any { it.currencyCode == c1.currencyCode }
                                val hasC2 = activeAccounts.any { it.currencyCode == c2.currencyCode }
                                fun label(raw: String, fallback: String, cc: String): String {
                                    val base = raw.trim().ifBlank { fallback }
                                    return if (base.contains("($cc)", ignoreCase = true)) base else "$base ($cc)"
                                }
                                val accs = buildList {
                                    if (!isChangingExisting || !hasC1) {
                                        if (multiAddCash) add(AccountItem(UUID.randomUUID().toString(), "Cash (${c1.currencyCode})", "cash", c1.currencyCode, updatedAt = now, isDirty = true))
                                        add(AccountItem(UUID.randomUUID().toString(), label(multiPrimaryBank, "Primary Bank", c1.currencyCode), "bank", c1.currencyCode, updatedAt = now, isDirty = true))
                                    }
                                    if (!isChangingExisting || !hasC2) {
                                        if (multiAddCash) add(AccountItem(UUID.randomUUID().toString(), "Cash (${c2.currencyCode})", "cash", c2.currencyCode, updatedAt = now, isDirty = true))
                                        add(AccountItem(UUID.randomUUID().toString(), label(multiSecondaryBank, "Home Bank", c2.currencyCode), "bank", c2.currencyCode, updatedAt = now, isDirty = true))
                                    }
                                }
                                val keep = setOf(c1.currencyCode, c2.currencyCode)
                                val remCurs = if (!isChangingExisting) listOf("SAR", "INR", "USD").filter { it !in keep } else emptyList()
                                AccountSetupPayload("multi", c1.currencyCode, c2.currencyCode, curList, accs, remCurs, emptyList())
                            }
                            onComplete(payload)
                        }
                    ) {
                        if (saving) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("Setting up...")
                        } else {
                            Text(if (isChangingExisting) "Save Setup" else "Continue to Dailey", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("HOW DO YOU WANT TO USE DAILEY?", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

            DaileyAccentCard(accent = p.green, highlighted = mode == "single", onClick = { mode = "single" }) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Single Country", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            DaileyBadge("1 CURRENCY", p.green)
                        }
                        Text("One account & currency (e.g., India INR only). Clean & simple with all categories, cards & reports.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    RadioButton(selected = mode == "single", onClick = { mode = "single" })
                }
            }

            DaileyAccentCard(accent = p.blue, highlighted = mode == "multi", onClick = { mode = "multi" }) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Multi-Country (2)", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            DaileyBadge("EXPATS / REMITTANCE", p.blue)
                        }
                        Text("Track two countries simultaneously (e.g., Saudi + India, UAE + India, Saudi + Qatar) with transfers.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    RadioButton(selected = mode == "multi", onClick = { mode = "multi" })
                }
            }

            if (mode == "single") {
                DaileyAccentCard(accent = p.green) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("SINGLE COUNTRY SETUP", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = p.green)
                        OutlinedTextField(
                            value = "${primaryCountry.name} (${primaryCountry.currencyCode} · ${primaryCountry.symbol})",
                            onValueChange = {}, readOnly = true, label = { Text("Your Country & Currency") },
                            trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null) },
                            modifier = Modifier.fillMaxWidth().clickable { pickerTarget = "single" },
                            enabled = false, colors = OutlinedTextFieldDefaults.colors(disabledTextColor = MaterialTheme.colorScheme.onSurface, disabledBorderColor = MaterialTheme.colorScheme.outline, disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant, disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                        val alreadyHas = isChangingExisting && primaryCountry.currencyCode in activeCurCodes
                        if (!alreadyHas) {
                            OutlinedTextField(value = singleBankName, onValueChange = { singleBankName = it }, label = { Text("Account Name (e.g., SBI Bank, HDFC)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Also add a Cash account (optional)", fontSize = 13.sp, modifier = Modifier.weight(1f))
                                Switch(checked = singleAddCash, onCheckedChange = { singleAddCash = it })
                            }
                        } else {
                            DaileyBadge("Existing ${primaryCountry.currencyCode} accounts kept intact", p.green)
                        }
                        if (lockedOtherAccounts.isNotEmpty()) {
                            Surface(color = p.amber.copy(alpha = 0.14f), shape = RoundedCornerShape(10.dp)) {
                                Text("Note: ${lockedOtherAccounts.size} account(s) in other currencies have transactions and will stay untouched to protect your history.", fontSize = 11.sp, color = p.amber, modifier = Modifier.padding(10.dp))
                            }
                        }
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            val accPreview = if (alreadyHas) "Existing ${primaryCountry.currencyCode} account(s)"
                                else if (singleAddCash) "${singleBankName.ifBlank { "Primary Bank" }}, Cash"
                                else singleBankName.ifBlank { "Primary Bank" }
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("Will set up: ${primaryCountry.shortName} (${primaryCountry.currencyCode}) · $accPreview", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("All categories, subcategories, income sources & cards included.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            } else {
                DaileyAccentCard(accent = p.blue) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("POPULAR PAIRS", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = p.blue)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            POPULAR_COUNTRY_PAIRS.forEach { pair ->
                                val isSel = primaryCountry.id == pair.primaryId && secondaryCountry.id == pair.secondaryId
                                DaileyFilterPill(pair.label, isSel, p.blue, {
                                    countryById(pair.primaryId)?.let { primaryCountry = it }
                                    countryById(pair.secondaryId)?.let { secondaryCountry = it }
                                })
                            }
                        }
                        OutlinedTextField(
                            value = "${primaryCountry.name} (${primaryCountry.currencyCode})",
                            onValueChange = {}, readOnly = true, label = { Text("Primary / Work Country") },
                            trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null) },
                            modifier = Modifier.fillMaxWidth().clickable { pickerTarget = "primary" },
                            enabled = false, colors = OutlinedTextFieldDefaults.colors(disabledTextColor = MaterialTheme.colorScheme.onSurface, disabledBorderColor = MaterialTheme.colorScheme.outline, disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant, disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                        OutlinedTextField(
                            value = "${secondaryCountry.name} (${secondaryCountry.currencyCode})",
                            onValueChange = {}, readOnly = true, label = { Text("Second / Home Country") },
                            trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null) },
                            modifier = Modifier.fillMaxWidth().clickable { pickerTarget = "secondary" },
                            enabled = false, colors = OutlinedTextFieldDefaults.colors(disabledTextColor = MaterialTheme.colorScheme.onSurface, disabledBorderColor = MaterialTheme.colorScheme.outline, disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant, disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                        OutlinedTextField(
                            value = rateStr, onValueChange = { rateStr = it },
                            label = { Text("1 ${primaryCountry.currencyCode} = ? ${secondaryCountry.currencyCode}") },
                            supportingText = {
                                val inv = if (rateVal > 0.0) 1.0 / rateVal else 1.0
                                Text("Approx. default (editable) · 1 ${secondaryCountry.currencyCode} ≈ ${String.format(Locale.US, "%.4f", inv)} ${primaryCountry.currencyCode}")
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        val hasC1 = isChangingExisting && primaryCountry.currencyCode in activeCurCodes
                        val hasC2 = isChangingExisting && secondaryCountry.currencyCode in activeCurCodes
                        if (!hasC1) OutlinedTextField(value = multiPrimaryBank, onValueChange = { multiPrimaryBank = it }, label = { Text("${primaryCountry.shortName} Bank Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        if (!hasC2) OutlinedTextField(value = multiSecondaryBank, onValueChange = { multiSecondaryBank = it }, label = { Text("${secondaryCountry.shortName} Bank Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        if (!hasC1 || !hasC2) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Include Cash wallets for new country", fontSize = 13.sp, modifier = Modifier.weight(1f))
                                Switch(checked = multiAddCash, onCheckedChange = { multiAddCash = it })
                            }
                        }
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("${primaryCountry.shortName} (${primaryCountry.currencyCode})  +  ${secondaryCountry.shortName} (${secondaryCountry.currencyCode})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.blue)
                                Text("Separate balances, cross-currency transfers & all preset categories ready.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    pickerTarget?.let { target ->
        CountryPickerDialog(
            title = when (target) { "single" -> "Select Country"; "primary" -> "Primary / Work Country"; else -> "Second / Home Country" },
            selectedId = if (target == "secondary") secondaryCountry.id else primaryCountry.id,
            excludedId = when (target) { "primary" -> secondaryCountry.id; "secondary" -> primaryCountry.id; else -> null },
            onSelect = { c ->
                when (target) {
                    "single" -> primaryCountry = c
                    "primary" -> primaryCountry = c
                    "secondary" -> secondaryCountry = c
                }
            },
            onDismiss = { pickerTarget = null }
        )
    }
}

@Composable
fun AccountSetupDialog(
    existingData: AppData,
    initialMode: String,
    initialPrimaryCurrency: String,
    initialSecondaryCurrency: String?,
    saving: Boolean,
    errorMsg: String?,
    onComplete: (AccountSetupPayload) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = { if (!saving) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        AccountSetupScreen(
            existingData = existingData, isChangingExisting = true,
            initialMode = initialMode, initialPrimaryCurrency = initialPrimaryCurrency,
            initialSecondaryCurrency = initialSecondaryCurrency, saving = saving, errorMsg = errorMsg,
            onComplete = onComplete, onDismiss = onDismiss
        )
    }
}
