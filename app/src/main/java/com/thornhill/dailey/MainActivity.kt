package com.thornhill.dailey

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.thornhill.dailey.data.*
import com.thornhill.dailey.sync.*
import com.thornhill.dailey.ui.*
import java.io.File
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private var resumeTick by mutableStateOf(0)
    private var openRecurringTick by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.getBooleanExtra(RecurringEngine.EXTRA_OPEN_RECURRING, false) == true) {
            openRecurringTick++
        }
        setContent {
            DaileyTheme { DaileyRoot(resumeTick = resumeTick, openRecurringTick = openRecurringTick) }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(RecurringEngine.EXTRA_OPEN_RECURRING, false)) {
            openRecurringTick++
        }
    }
}

@Composable
private fun DaileyTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
private fun DaileyRoot(resumeTick: Int, openRecurringTick: Int) {
    val context = LocalContext.current
    val session = remember { SessionStore(context) }
    val db = remember { DaileyDb(context) }
    val recurringDb = remember { RecurringDb(context) }
    val api = remember { SupabaseClient(session, db) }
    val exec = remember { Executors.newSingleThreadExecutor() }
    val updateExec = remember { Executors.newSingleThreadExecutor() }
    val main = remember { Handler(Looper.getMainLooper()) }
    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    DisposableEffect(Unit) { onDispose { exec.shutdown(); updateExec.shutdown() } }

    var loggedIn by remember { mutableStateOf(session.isLoggedIn()) }
    var authLoading by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var authInfo by remember { mutableStateOf<String?>(null) }
    var authSuggestRegister by remember { mutableStateOf(false) }
    var authShakeTick by remember { mutableStateOf(0) }
    var authAutoSignInTick by remember { mutableStateOf(0) }

    var appData by remember { mutableStateOf(db.loadAll()) }
    var recurringRules by remember { mutableStateOf(recurringDb.loadAll()) }
    var showRecurring by remember { mutableStateOf(false) }
    var dismissedIds by remember { mutableStateOf(setOf<String>()) }
    var tab by remember { mutableStateOf(0) }
    var period by remember { mutableStateOf(PeriodFilter.THIS_MONTH) }
    var displayCurrency by remember { mutableStateOf(session.displayCurrency) }
    var monthStartDay by remember { mutableStateOf(session.monthStartDay) }
    var syncStatus by remember { mutableStateOf(session.lastSyncAt) }
    var syncing by remember { mutableStateOf(false) }
    var filterAccId by remember { mutableStateOf<String?>(null) }
    var filterCatId by remember { mutableStateOf<String?>(null) }
    var filterPoolId by remember { mutableStateOf<String?>(null) }
    var showEntry by remember { mutableStateOf(false) }
    var entryInitialType by remember { mutableStateOf("expense") }
    var editingTx by remember { mutableStateOf<TransactionItem?>(null) }

    var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") }
    var dlInProgress by remember { mutableStateOf(false) }
    var dlBytes by remember { mutableStateOf(0L) }
    var dlTotal by remember { mutableStateOf(0L) }
    var dlError by remember { mutableStateOf<String?>(null) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var needsInstallPerm by remember { mutableStateOf(false) }

    fun reloadLocal() {
        appData = db.loadAll()
        recurringRules = recurringDb.loadAll()
    }

    fun runSync() {
        if (syncing || !session.isLoggedIn()) return
        syncing = true
        exec.execute {
            val res = api.seedAndSync()
            main.post {
                syncing = false
                reloadLocal()
                syncStatus = if (res.ok) "Synced · ${res.data}" else (res.error ?: "Offline")
            }
        }
    }

    fun checkUpdate(manual: Boolean) {
        if (checkingUpdate) return
        checkingUpdate = true
        if (manual) updateStatus = "Checking for updates..."
        updateExec.execute {
            val res = UpdateManager.checkForUpdate()
            main.post {
                checkingUpdate = false
                when {
                    res.update != null -> {
                        availableUpdate = res.update; dlError = null; downloadedApk = null; needsInstallPerm = false
                        updateStatus = "Update v${res.update.versionName} available"; showUpdateDialog = true
                    }
                    res.upToDate -> updateStatus = "Up to date (v${BuildConfig.VERSION_NAME})"
                    else -> updateStatus = if (manual) (res.error ?: "Update check failed") else "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
                }
            }
        }
    }
    fun startUpdateDownload(info: UpdateInfo) {
        if (dlInProgress) return
        dlInProgress = true; dlBytes = 0L; dlTotal = 0L; dlError = null; needsInstallPerm = false
        updateExec.execute {
            val res = UpdateManager.downloadApk(context, info) { done, total ->
                main.post { dlBytes = done; dlTotal = total }
            }
            main.post {
                dlInProgress = false
                val file = res.file
                if (file != null) {
                    downloadedApk = file
                    if (UpdateManager.canInstall(context)) UpdateManager.installApk(context, file)
                    else { needsInstallPerm = true; UpdateManager.openUnknownSourcesSettings(context) }
                } else dlError = res.error ?: "Download failed"
            }
        }
    }

    fun upsertAccount(acc: AccountItem) { db.upsertAccount(acc, markDirty = true); reloadLocal(); runSync() }
    fun deleteAccount(acc: AccountItem) { db.upsertAccount(acc.copy(isDeleted = true, updatedAt = nowIso(), isDirty = true), markDirty = true); reloadLocal(); runSync() }
    fun upsertCategory(cat: CategoryItem) { db.upsertCategory(cat, markDirty = true); reloadLocal(); runSync() }
    fun deleteCategory(cat: CategoryItem) { db.upsertCategory(cat.copy(isDeleted = true, updatedAt = nowIso(), isDirty = true), markDirty = true); reloadLocal(); runSync() }

    LaunchedEffect(Unit) { checkUpdate(manual = false) }
    LaunchedEffect(resumeTick) { if (loggedIn) reloadLocal() }
    LaunchedEffect(openRecurringTick) { if (openRecurringTick > 0 && loggedIn) { dismissedIds = emptySet(); reloadLocal() } }
    LaunchedEffect(loggedIn) {
        if (loggedIn) {
            reloadLocal()
            RecurringEngine.createChannel(context)
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            RecurringEngine.scheduleNextCheck(context)
            RecurringEngine.checkAndNotifyDueRules(context)
            runSync()
        }
    }

    val dueRulesNow = remember(recurringRules, appData) {
        recurringRules.mapNotNull { r ->
            val (state, sal) = evaluateRuleStatus(r, appData)
            if (state == RuleState.DUE) r to sal else null
        }
    }
    val promptPair = dueRulesNow.firstOrNull { !dismissedIds.contains(it.first.id) }

    if (!loggedIn) {
        AuthScreen(
            loading = authLoading, errorMsg = authError, infoMsg = authInfo,
            suggestRegister = authSuggestRegister, shakeTick = authShakeTick, autoSignInTick = authAutoSignInTick,
            onClearMessages = { authError = null; authInfo = null; authSuggestRegister = false },
            onSignIn = { em, pw ->
                authLoading = true; authError = null; authInfo = null; authSuggestRegister = false
                exec.execute {
                    val res = api.signIn(em, pw)
                    main.post {
                        authLoading = false
                        if (res.ok) loggedIn = true else {
                            authShakeTick++
                            when (res.code) {
                                "USER_NOT_FOUND" -> { authInfo = res.error; authSuggestRegister = true }
                                "MAYBE_NEW_USER" -> { authError = res.error; authSuggestRegister = true }
                                else -> authError = res.error
                            }
                        }
                    }
                }
            },
            onSignUp = { em, pw ->
                authLoading = true; authError = null; authInfo = null; authSuggestRegister = false
                exec.execute {
                    val res = api.signUp(em, pw)
                    main.post {
                        authLoading = false
                        if (res.ok) { if (res.data == "SIGNED_IN") loggedIn = true else authInfo = res.data }
                        else { authShakeTick++; authError = res.error; if (res.code == "USER_EXISTS") authAutoSignInTick++ }
                    }
                }
            }
        )
    } else {
        BackHandler(enabled = !showEntry && !showUpdateDialog && !showRecurring && promptPair == null && tab != 0) {
            filterAccId = null; filterCatId = null; filterPoolId = null; tab = 0
        }
        Scaffold(
            floatingActionButton = {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SmallFloatingActionButton(onClick = { reloadLocal(); showRecurring = true }) {
                        Box {
                            Icon(Icons.Default.Notifications, "Monthly Bills")
                            if (dueRulesNow.isNotEmpty()) {
                                Box(Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp).size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error))
                            }
                        }
                    }
                    FloatingActionButton(onClick = { editingTx = null; entryInitialType = "expense"; showEntry = true }) {
                        Icon(Icons.Default.Add, "Add Entry")
                    }
                }
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("Dashboard") })
                    NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Default.Menu, null) }, label = { Text("History") })
                    NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Default.Person, null) }, label = { Text("Accounts") })
                    NavigationBarItem(selected = tab == 3, onClick = { tab = 3 }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("More") })
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
                when (tab) {
                    0 -> DashboardScreen(
                        data = appData, displayCurrency = displayCurrency, monthStartDay = monthStartDay,
                        period = period, onPeriodChange = { period = it }, syncStatus = syncStatus, syncing = syncing,
                        onSyncClick = { runSync() },
                        onAccountClick = { id -> filterAccId = id; filterCatId = null; filterPoolId = null; tab = 1 },
                        onCategoryClick = { id -> filterCatId = id; filterAccId = null; filterPoolId = null; tab = 1 },
                        onIncomePoolClick = { id -> filterPoolId = id; filterAccId = null; filterCatId = null; tab = 1 },
                        onQuickAdd = { t -> editingTx = null; entryInitialType = t; showEntry = true }
                    )
                    1 -> HistoryScreen(
                        data = appData, displayCurrency = displayCurrency,
                        filterAccountId = filterAccId, filterCategoryId = filterCatId, filterPoolId = filterPoolId,
                        onClearFilters = { filterAccId = null; filterCatId = null; filterPoolId = null },
                        onEditTx = { tx -> editingTx = tx; entryInitialType = tx.txType; showEntry = true },
                        onDeleteTransactions = { ids -> ids.forEach { db.softDeleteTransaction(it) }; reloadLocal(); runSync() }
                    )
                    2 -> AccountsScreen(
                        data = appData, displayCurrency = displayCurrency,
                        onAccountClick = { id -> filterAccId = id; filterCatId = null; filterPoolId = null; tab = 1 },
                        onUpsertAccount = { upsertAccount(it) }, onDeleteAccount = { deleteAccount(it) }
                    )
                    3 -> MoreScreen(
                        email = session.email ?: "", data = appData, displayCurrency = displayCurrency,
                        monthStartDay = monthStartDay, lastSync = syncStatus, syncing = syncing,
                        updateStatus = updateStatus, checkingUpdate = checkingUpdate,
                        onCheckUpdate = { checkUpdate(manual = true) }, onSync = { runSync() },
                        onDisplayCurrencyChange = { code -> displayCurrency = code; session.displayCurrency = code },
                        onUpdateCurrency = { cur -> db.upsertCurrency(cur, markDirty = true); reloadLocal(); runSync() },
                        onMonthStartChange = { d -> monthStartDay = d; session.monthStartDay = d },
                        onUpsertCategory = { upsertCategory(it) }, onDeleteCategory = { deleteCategory(it) },
                        onExportCsv = {
                            val accMap = appData.accounts.associateBy { it.id }
                            val catMap = appData.categories.associateBy { it.id }
                            val sb = StringBuilder("Date,Type,Account,Category,Amount,Currency,Note\n")
                            appData.transactions.filter { !it.isDeleted }.forEach { t ->
                                val clean = { s: String? -> "\"${(s ?: "").replace("\"", "\"\"")}\"" }
                                sb.append("${t.txAt},${t.txType},${clean(accMap[t.accountId]?.name)},${clean(catMap[t.categoryId]?.name)},${t.amount},${t.currencyCode},${clean(t.note)}\n")
                            }
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                type = "text/csv"; putExtra(Intent.EXTRA_SUBJECT, "Dailey Export"); putExtra(Intent.EXTRA_TEXT, sb.toString())
                            }, "Share Dailey CSV"))
                        },
                        onSignOut = {
                            db.clearAll(); recurringDb.clearAll(); session.clearAuth(); appData = AppData(); recurringRules = emptyList()
                            authError = null; authInfo = null; authSuggestRegister = false; loggedIn = false
                        }
                    )
                }
            }
        }
        if (showEntry) {
            AddTransactionDialog(
                data = appData, editing = editingTx, initialType = entryInitialType, onDismiss = { showEntry = false },
                onSave = { tx -> db.upsertTransaction(tx, markDirty = true); showEntry = false; reloadLocal(); if (tx.txType == "income") RecurringEngine.checkAndNotifyDueRules(context); runSync() },
                onSaveContinue = { tx -> db.upsertTransaction(tx, markDirty = true); reloadLocal(); if (tx.txType == "income") RecurringEngine.checkAndNotifyDueRules(context); runSync() },
                onDelete = { id -> db.softDeleteTransaction(id); showEntry = false; reloadLocal(); runSync() },
                onUpsertAccount = { upsertAccount(it) }, onDeleteAccount = { deleteAccount(it) },
                onUpsertCategory = { upsertCategory(it) }, onDeleteCategory = { deleteCategory(it) }
            )
        }
        if (showRecurring) {
            RecurringBillsDialog(
                rules = recurringRules, data = appData, onDismiss = { showRecurring = false },
                onSaveRule = { r -> recurringDb.upsertRule(r); reloadLocal(); RecurringEngine.scheduleNextCheck(context); RecurringEngine.checkAndNotifyDueRules(context) },
                onDeleteRule = { id -> recurringDb.softDeleteRule(id); reloadLocal(); RecurringEngine.scheduleNextCheck(context) },
                onMarkPaid = { r -> RecurringEngine.markRulePaid(context, r.id, showConfirmationNotif = false); reloadLocal(); runSync() }
            )
        }
        if (promptPair != null && !showEntry && !showRecurring && !showUpdateDialog) {
            DueBillPromptDialog(
                rule = promptPair.first, salaryPool = promptPair.second, currencies = appData.currencies,
                onYesPaid = { RecurringEngine.markRulePaid(context, promptPair.first.id, showConfirmationNotif = false); reloadLocal(); runSync() },
                onNoLater = { dismissedIds = dismissedIds + promptPair.first.id; RecurringEngine.dismissRuleToday(context, promptPair.first.id) }
            )
        }
    }
    val pendingUpdate = availableUpdate
    if (showUpdateDialog && pendingUpdate != null) {
        UpdateDialog(
            info = pendingUpdate, downloading = dlInProgress, downloadedBytes = dlBytes, totalBytes = dlTotal,
            downloadedFile = downloadedApk, needsPermission = needsInstallPerm, errorMsg = dlError,
            onDownloadClick = { startUpdateDownload(pendingUpdate) },
            onInstallClick = {
                val file = downloadedApk
                if (file != null && file.exists()) {
                    if (UpdateManager.canInstall(context)) { needsInstallPerm = false; UpdateManager.installApk(context, file) }
                    else { needsInstallPerm = true; UpdateManager.openUnknownSourcesSettings(context) }
                } else startUpdateDownload(pendingUpdate)
            },
            onPermissionClick = { UpdateManager.openUnknownSourcesSettings(context) },
            onDismiss = { showUpdateDialog = false }
        )
    }
}
