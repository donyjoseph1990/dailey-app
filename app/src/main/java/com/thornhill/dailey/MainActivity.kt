package com.thornhill.dailey

import android.Manifest
import android.content.Intent
import android.content.IntentFilter
import android.content.Context
import android.content.BroadcastReceiver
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

private enum class SetupGate { CHECKING, NEEDS_SETUP, READY }

class MainActivity : ComponentActivity() {
    private var resumeTick by mutableStateOf(0)
    private var openRecurringTick by mutableStateOf(0)
    private var openSmsTick by mutableStateOf(0)
    private var openSmsId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.getBooleanExtra(RecurringEngine.EXTRA_OPEN_RECURRING, false) == true) openRecurringTick++
        if (intent?.getBooleanExtra(SmsEngine.EXTRA_OPEN_SMS, false) == true) { openSmsId = intent.getStringExtra(SmsEngine.EXTRA_SMS_ID); openSmsTick++ }
        setContent { DaileyTheme { DaileyRoot(resumeTick = resumeTick, openRecurringTick = openRecurringTick, openSmsTick = openSmsTick, openSmsId = openSmsId) } }
    }
    override fun onResume() { super.onResume(); resumeTick++ }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent)
        if (intent.getBooleanExtra(RecurringEngine.EXTRA_OPEN_RECURRING, false)) openRecurringTick++
        if (intent.getBooleanExtra(SmsEngine.EXTRA_OPEN_SMS, false)) { openSmsId = intent.getStringExtra(SmsEngine.EXTRA_SMS_ID); openSmsTick++ }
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
private fun DaileyRoot(resumeTick: Int, openRecurringTick: Int, openSmsTick: Int, openSmsId: String?) {
    val context = LocalContext.current
    val session = remember { SessionStore(context) }
    val db = remember { DaileyDb(context) }
    val recurringDb = remember { RecurringDb(context) }
    val smsDb = remember { SmsDb(context) }
    val api = remember { SupabaseClient(session, db) }
    val exec = remember { Executors.newSingleThreadExecutor() }
    val updateExec = remember { Executors.newSingleThreadExecutor() }
    val main = remember { Handler(Looper.getMainLooper()) }
    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    DisposableEffect(Unit) { onDispose { exec.shutdown(); updateExec.shutdown() } }

    var loggedIn by remember { mutableStateOf(session.isLoggedIn()) }
    var setupGate by remember { mutableStateOf(SetupGate.CHECKING) }
    var setupCheckError by remember { mutableStateOf<String?>(null) }
    var setupSaving by remember { mutableStateOf(false) }
    var setupSaveError by remember { mutableStateOf<String?>(null) }
    var showSetupSheet by remember { mutableStateOf(false) }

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
    var pendingSmsList by remember { mutableStateOf(smsDb.loadPending()) }
    var handledSmsList by remember { mutableStateOf(smsDb.loadHandled()) }
    var showSmsInbox by remember { mutableStateOf(false) }
    var dismissedSmsIds by remember { mutableStateOf(setOf<String>()) }
    var selectedSmsId by remember { mutableStateOf<String?>(null) }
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

    fun reloadLocal() { appData = db.loadAll(); recurringRules = recurringDb.loadAll(); pendingSmsList = smsDb.loadPending(); handledSmsList = smsDb.loadHandled() }

    fun runSync() {
        if (syncing || !session.isLoggedIn()) return
        syncing = true
        exec.execute {
            val res = api.seedAndSync()
            main.post {
                syncing = false; reloadLocal()
                syncStatus = if (res.ok) "Synced · ${res.data}" else (res.error ?: "Offline")
            }
        }
    }

    fun runSetupCheck() {
        setupCheckError = null; setupGate = SetupGate.CHECKING
        exec.execute {
            val res = api.checkAccountSetupState()
            main.post {
                if (res.ok) {
                    displayCurrency = session.displayCurrency
                    setupGate = if (res.data == true) SetupGate.READY else SetupGate.NEEDS_SETUP
                } else setupCheckError = res.error ?: "Unable to check account setup"
            }
        }
    }

    fun applySetup(payload: AccountSetupPayload) {
        if (setupSaving) return
        setupSaving = true; setupSaveError = null
        exec.execute {
            val res = api.applyAccountSetup(
                mode = payload.mode, primaryCurrency = payload.primaryCurrency,
                secondaryCurrency = payload.secondaryCurrency, currencies = payload.currenciesToUpsert,
                newAccounts = payload.newAccounts, removeCurrencyCodes = payload.removeCurrencyCodes,
                removeAccountIds = payload.removeAccountIds
            )
            main.post {
                setupSaving = false
                if (res.ok) {
                    displayCurrency = session.displayCurrency; reloadLocal()
                    syncStatus = "Synced · ${res.data}"; showSetupSheet = false; setupGate = SetupGate.READY
                } else setupSaveError = res.error ?: "Setup failed. Please retry."
            }
        }
    }

    fun checkUpdate(manual: Boolean) {
        if (checkingUpdate) return
        checkingUpdate = true; if (manual) updateStatus = "Checking for updates..."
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
            val res = UpdateManager.downloadApk(context, info) { done, total -> main.post { dlBytes = done; dlTotal = total } }
            main.post {
                dlInProgress = false; val file = res.file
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
    LaunchedEffect(resumeTick) { if (loggedIn && setupGate == SetupGate.READY) reloadLocal() }
    LaunchedEffect(openRecurringTick) { if (openRecurringTick > 0 && loggedIn && setupGate == SetupGate.READY) { dismissedIds = emptySet(); reloadLocal() } }
    LaunchedEffect(openSmsTick, setupGate) { if (openSmsTick > 0 && loggedIn && setupGate == SetupGate.READY) { dismissedSmsIds = emptySet(); selectedSmsId = openSmsId; reloadLocal() } }
    DisposableEffect(context) {
        val rx = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val id = i.getStringExtra(SmsEngine.EXTRA_SMS_ID)
                if (id != null) { dismissedSmsIds = dismissedSmsIds - id; selectedSmsId = id }
                reloadLocal()
            }
        }
        ContextCompat.registerReceiver(context, rx, IntentFilter(SmsEngine.ACTION_SMS_PARSED), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(rx) } }
    }
    LaunchedEffect(loggedIn) {
        if (loggedIn) {
            val uid = session.userId
            val localAccounts = db.loadAll().accounts.filter { !it.isDeleted }
            when {
                uid != null && session.setupDoneUserId == uid -> { displayCurrency = session.displayCurrency; setupGate = SetupGate.READY }
                uid != null && localAccounts.isNotEmpty() -> {
                    val curs = localAccounts.map { it.currencyCode }.distinct()
                    if (curs.size == 1) { session.accountMode = "single"; session.primaryCurrency = curs[0]; session.secondaryCurrency = null; session.displayCurrency = curs[0] }
                    else { session.accountMode = "multi"; val pCur = if (session.displayCurrency in curs) session.displayCurrency else curs[0]; session.primaryCurrency = pCur; session.secondaryCurrency = curs.firstOrNull { it != pCur } }
                    session.seededUserId = uid; session.setupDoneUserId = uid; displayCurrency = session.displayCurrency; setupGate = SetupGate.READY
                }
                else -> runSetupCheck()
            }
        }
    }
    LaunchedEffect(loggedIn, setupGate) {
        if (loggedIn && setupGate == SetupGate.READY) {
            reloadLocal(); RecurringEngine.createChannel(context); SmsEngine.createChannel(context)
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            RecurringEngine.scheduleNextCheck(context); RecurringEngine.checkAndNotifyDueRules(context); runSync()
        }
    }

    val dueRulesNow = remember(recurringRules, appData) {
        recurringRules.mapNotNull { r -> val (st, sal) = evaluateRuleStatus(r, appData); if (st == RuleState.DUE) r to sal else null }
    }
    val promptPair = dueRulesNow.firstOrNull { !dismissedIds.contains(it.first.id) }
    val smsPromptItem = remember(pendingSmsList, dismissedSmsIds, selectedSmsId) {
        selectedSmsId?.let { id -> pendingSmsList.firstOrNull { it.id == id } }
            ?: pendingSmsList.firstOrNull { it.id !in dismissedSmsIds }
    }

    fun doSignOut() {
        db.clearAll(); recurringDb.clearAll(); smsDb.clearAll(); session.clearAuth()
        appData = AppData(); recurringRules = emptyList(); pendingSmsList = emptyList(); handledSmsList = emptyList(); showSmsInbox = false; dismissedSmsIds = emptySet(); selectedSmsId = null; showSetupSheet = false
        setupSaveError = null; setupCheckError = null; setupGate = SetupGate.CHECKING
        authError = null; authInfo = null; authSuggestRegister = false; tab = 0; loggedIn = false
    }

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
    } else if (setupGate == SetupGate.CHECKING) {
        SetupCheckLoadingScreen(errorMsg = setupCheckError, onRetry = { runSetupCheck() }, onSignOut = { doSignOut() })
    } else if (setupGate == SetupGate.NEEDS_SETUP) {
        AccountSetupScreen(
            existingData = appData, isChangingExisting = false, initialMode = "multi",
            initialPrimaryCurrency = "SAR", initialSecondaryCurrency = "INR",
            saving = setupSaving, errorMsg = setupSaveError, onComplete = { applySetup(it) }
        )
    } else {
        BackHandler(enabled = !showEntry && !showUpdateDialog && !showRecurring && !showSetupSheet && !showSmsInbox && promptPair == null && smsPromptItem == null && tab != 0) {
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
                    FloatingActionButton(onClick = { editingTx = null; entryInitialType = "expense"; showEntry = true }) { Icon(Icons.Default.Add, "Add Entry") }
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
            Box(Modifier.padding(innerPadding)) {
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
                        data = appData, displayCurrency = displayCurrency, filterAccountId = filterAccId,
                        filterCategoryId = filterCatId, filterPoolId = filterPoolId,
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
                        onOpenSetup = { setupSaveError = null; showSetupSheet = true },
                        smsPendingCount = pendingSmsList.size,
                        smsActive = session.smsAutoDetectEnabled && SmsEngine.hasReceivePermission(context),
                        onOpenSms = { reloadLocal(); showSmsInbox = true },
                        onSignOut = { doSignOut() }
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
        if (showSetupSheet) {
            AccountSetupDialog(
                existingData = appData, initialMode = session.accountMode,
                initialPrimaryCurrency = session.primaryCurrency, initialSecondaryCurrency = session.secondaryCurrency,
                saving = setupSaving, errorMsg = setupSaveError, onComplete = { applySetup(it) },
                onDismiss = { showSetupSheet = false; setupSaveError = null }
            )
        }
        if (promptPair != null && !showEntry && !showRecurring && !showSetupSheet && !showSmsInbox && smsPromptItem == null && !showUpdateDialog) {
            DueBillPromptDialog(
                rule = promptPair.first, salaryPool = promptPair.second, currencies = appData.currencies,
                onYesPaid = { RecurringEngine.markRulePaid(context, promptPair.first.id, showConfirmationNotif = false); reloadLocal(); runSync() },
                onNoLater = { dismissedIds = dismissedIds + promptPair.first.id; RecurringEngine.dismissRuleToday(context, promptPair.first.id) }
            )
        }
        if (showSmsInbox) {
            SmsInboxDialog(
                data = appData, pendingList = pendingSmsList, handledList = handledSmsList,
                onConfirmAdd = { item, t, accId, catId, note ->
                    if (SmsEngine.confirmAndAdd(context, item, t, accId, catId, note)) {
                        if (selectedSmsId == item.id) selectedSmsId = null
                        reloadLocal()
                        if (t == "income") RecurringEngine.checkAndNotifyDueRules(context)
                        runSync()
                    }
                },
                onIgnore = { item ->
                    SmsEngine.ignoreSms(context, item.id)
                    if (selectedSmsId == item.id) selectedSmsId = null
                    reloadLocal()
                },
                onChanged = { reloadLocal() },
                onDismiss = { showSmsInbox = false }
            )
        }
        if (smsPromptItem != null && !showEntry && !showRecurring && !showSetupSheet && !showSmsInbox && !showUpdateDialog) {
            val pos = if (pendingSmsList.size > 1) "${pendingSmsList.indexOfFirst { it.id == smsPromptItem.id } + 1} of ${pendingSmsList.size}" else null
            SmsTxPromptDialog(
                item = smsPromptItem, pendingPositionLabel = pos, data = appData,
                onConfirmAdd = { t, accId, catId, note ->
                    if (SmsEngine.confirmAndAdd(context, smsPromptItem, t, accId, catId, note)) {
                        selectedSmsId = null; reloadLocal()
                        if (t == "income") RecurringEngine.checkAndNotifyDueRules(context)
                        runSync()
                    }
                },
                onIgnore = {
                    SmsEngine.ignoreSms(context, smsPromptItem.id)
                    selectedSmsId = null; reloadLocal()
                },
                onLater = {
                    dismissedSmsIds = dismissedSmsIds + smsPromptItem.id
                    if (selectedSmsId == smsPromptItem.id) selectedSmsId = null
                }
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
