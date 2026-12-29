package com.thornhill.dailey

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.thornhill.dailey.data.*
import com.thornhill.dailey.sync.SessionStore
import com.thornhill.dailey.sync.SupabaseClient
import com.thornhill.dailey.ui.*
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DaileyTheme {
                DaileyRoot()
            }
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
private fun DaileyRoot() {
    val context = LocalContext.current
    val session = remember { SessionStore(context) }
    val db = remember { DaileyDb(context) }
    val api = remember { SupabaseClient(session, db) }
    val exec = remember { Executors.newSingleThreadExecutor() }
    val main = remember { Handler(Looper.getMainLooper()) }

    DisposableEffect(Unit) { onDispose { exec.shutdown() } }

    var loggedIn by remember { mutableStateOf(session.isLoggedIn()) }
    var authLoading by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var authInfo by remember { mutableStateOf<String?>(null) }
    var authSuggestRegister by remember { mutableStateOf(false) }
    var authShakeTick by remember { mutableStateOf(0) }
    var authAutoSignInTick by remember { mutableStateOf(0) }

    var appData by remember { mutableStateOf(db.loadAll()) }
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

    fun reloadLocal() { appData = db.loadAll() }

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

    fun upsertAccount(acc: AccountItem) {
        db.upsertAccount(acc, markDirty = true)
        reloadLocal()
        runSync()
    }

    fun deleteAccount(acc: AccountItem) {
        db.upsertAccount(acc.copy(isDeleted = true, updatedAt = nowIso(), isDirty = true), markDirty = true)
        reloadLocal()
        runSync()
    }

    fun upsertCategory(cat: CategoryItem) {
        db.upsertCategory(cat, markDirty = true)
        reloadLocal()
        runSync()
    }

    fun deleteCategory(cat: CategoryItem) {
        db.upsertCategory(cat.copy(isDeleted = true, updatedAt = nowIso(), isDirty = true), markDirty = true)
        reloadLocal()
        runSync()
    }

    LaunchedEffect(loggedIn) {
        if (loggedIn) {
            reloadLocal()
            runSync()
        }
    }

    if (!loggedIn) {
        AuthScreen(
            loading = authLoading,
            errorMsg = authError,
            infoMsg = authInfo,
            suggestRegister = authSuggestRegister,
            shakeTick = authShakeTick,
            autoSignInTick = authAutoSignInTick,
            onClearMessages = {
                authError = null
                authInfo = null
                authSuggestRegister = false
            },
            onSignIn = { em, pw ->
                authLoading = true
                authError = null
                authInfo = null
                authSuggestRegister = false
                exec.execute {
                    val res = api.signIn(em, pw)
                    main.post {
                        authLoading = false
                        if (res.ok) {
                            loggedIn = true
                        } else {
                            authShakeTick++
                            when (res.code) {
                                "USER_NOT_FOUND" -> {
                                    authInfo = res.error
                                    authSuggestRegister = true
                                }
                                "MAYBE_NEW_USER" -> {
                                    authError = res.error
                                    authSuggestRegister = true
                                }
                                else -> authError = res.error
                            }
                        }
                    }
                }
            },
            onSignUp = { em, pw ->
                authLoading = true
                authError = null
                authInfo = null
                authSuggestRegister = false
                exec.execute {
                    val res = api.signUp(em, pw)
                    main.post {
                        authLoading = false
                        if (res.ok) {
                            if (res.data == "SIGNED_IN") loggedIn = true else authInfo = res.data
                        } else {
                            authShakeTick++
                            authError = res.error
                            if (res.code == "USER_EXISTS") authAutoSignInTick++
                        }
                    }
                }
            }
        )
        return
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editingTx = null
                entryInitialType = "expense"
                showEntry = true
            }) { Icon(Icons.Default.Add, "Add Entry") }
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
                    data = appData,
                    displayCurrency = displayCurrency,
                    monthStartDay = monthStartDay,
                    period = period,
                    onPeriodChange = { period = it },
                    syncStatus = syncStatus,
                    syncing = syncing,
                    onSyncClick = { runSync() },
                    onAccountClick = { id -> filterAccId = id; filterCatId = null; filterPoolId = null; tab = 1 },
                    onCategoryClick = { id -> filterCatId = id; filterAccId = null; filterPoolId = null; tab = 1 },
                    onIncomePoolClick = { id -> filterPoolId = id; filterAccId = null; filterCatId = null; tab = 1 },
                    onQuickAdd = { t -> editingTx = null; entryInitialType = t; showEntry = true }
                )
                1 -> HistoryScreen(
                    data = appData,
                    displayCurrency = displayCurrency,
                    filterAccountId = filterAccId,
                    filterCategoryId = filterCatId,
                    filterPoolId = filterPoolId,
                    onClearFilters = { filterAccId = null; filterCatId = null; filterPoolId = null },
                    onEditTx = { tx -> editingTx = tx; entryInitialType = tx.txType; showEntry = true }
                )
                2 -> AccountsScreen(
                    data = appData,
                    displayCurrency = displayCurrency,
                    onAccountClick = { id -> filterAccId = id; filterCatId = null; filterPoolId = null; tab = 1 },
                    onUpsertAccount = { upsertAccount(it) },
                    onDeleteAccount = { deleteAccount(it) }
                )
                3 -> MoreScreen(
                    email = session.email ?: "",
                    data = appData,
                    displayCurrency = displayCurrency,
                    monthStartDay = monthStartDay,
                    lastSync = syncStatus,
                    syncing = syncing,
                    onSync = { runSync() },
                    onDisplayCurrencyChange = { code -> displayCurrency = code; session.displayCurrency = code },
                    onUpdateCurrency = { cur -> db.upsertCurrency(cur, markDirty = true); reloadLocal(); runSync() },
                    onMonthStartChange = { d -> monthStartDay = d; session.monthStartDay = d },
                    onUpsertCategory = { upsertCategory(it) },
                    onDeleteCategory = { deleteCategory(it) },
                    onExportCsv = {
                        val accMap = appData.accounts.associateBy { it.id }
                        val catMap = appData.categories.associateBy { it.id }
                        val sb = StringBuilder("Date,Type,Account,Category,Amount,Currency,Note\n")
                        appData.transactions.filter { !it.isDeleted }.forEach { t ->
                            val clean = { s: String? -> "\"${(s ?: "").replace("\"", "\"\"")}\"" }
                            sb.append("${t.txAt},${t.txType},${clean(accMap[t.accountId]?.name)},${clean(catMap[t.categoryId]?.name)},${t.amount},${t.currencyCode},${clean(t.note)}\n")
                        }
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_SUBJECT, "Dailey Export")
                            putExtra(Intent.EXTRA_TEXT, sb.toString())
                        }
                        context.startActivity(Intent.createChooser(send, "Share Dailey CSV"))
                    },
                    onSignOut = {
                        db.clearAll()
                        session.clearAuth()
                        appData = AppData()
                        authError = null
                        authInfo = null
                        authSuggestRegister = false
                        loggedIn = false
                    }
                )
            }
        }
    }

    if (showEntry) {
        AddTransactionDialog(
            data = appData,
            editing = editingTx,
            initialType = entryInitialType,
            onDismiss = { showEntry = false },
            onSave = { tx ->
                db.upsertTransaction(tx, markDirty = true)
                showEntry = false
                reloadLocal()
                runSync()
            },
            onSaveContinue = { tx ->
                db.upsertTransaction(tx, markDirty = true)
                reloadLocal()
                runSync()
            },
            onDelete = { id ->
                db.softDeleteTransaction(id)
                showEntry = false
                reloadLocal()
                runSync()
            },
            onUpsertAccount = { upsertAccount(it) },
            onDeleteAccount = { deleteAccount(it) },
            onUpsertCategory = { upsertCategory(it) },
            onDeleteCategory = { deleteCategory(it) }
        )
    }
}
