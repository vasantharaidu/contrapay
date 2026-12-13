package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AppUpdateManager
import com.example.data.ContraContact
import com.example.data.ContraPayRepository
import com.example.data.LedgerEntry
import com.example.data.MonthlyBudget
import com.example.data.ThemePreferencesStore
import com.example.data.UpdateCheckState
import com.example.data.UpdatePreferences
import com.example.data.UpdatePreferencesStore
import com.example.domain.ScannedExpenseDraft
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.ContraCard
import com.example.ui.components.localizedTabLabel
import com.example.ui.screens.AnalyticsChartsScreen
import com.example.ui.screens.AppUpdateSubScreen
import com.example.ui.screens.BillsBudgetsScreen
import com.example.ui.screens.ContraScreen
import com.example.ui.screens.CrashDiagnosisSubScreen
import com.example.ui.screens.FinancialStatementsSubScreen
import com.example.ui.screens.GroupDetailScreen
import com.example.ui.screens.HelpFaqFeedbackScreen
import com.example.ui.screens.InviteShareDialog
import com.example.ui.screens.LedgerHomeScreen
import com.example.ui.screens.NewEntrySheet
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ProfileSubScreen
import com.example.ui.screens.ScanExpenseScreen
import com.example.ui.screens.ThemeStudioScreen
import com.example.ui.screens.UpdateAvailableDialog
import com.example.ui.theme.ActiveThemeConfig
import com.example.ui.theme.ContraPayAppTheme
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.viewmodel.ContraPayViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ContraPayRoot()
        }
    }
}

@Composable
private fun ContraPayRoot() {
    val context = LocalContext.current
    val themeStore = remember(context) { ThemePreferencesStore(context.applicationContext) }
    val persistedTheme by themeStore.themeConfigFlow.collectAsStateWithLifecycle(initialValue = ActiveThemeConfig())

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    ContraPayAppTheme(config = persistedTheme) {
        val user = currentUser
        if (user == null) {
            AuthScreen(
                onAuthSuccess = { currentUser = Firebase.auth.currentUser }
            )
        } else {
            val uid = user.uid
            key(uid) {
                AuthenticatedContraPayShell(
                    currentUserId = uid,
                    userDisplayName = user.displayName ?: "ContraPay User",
                    userEmail = user.email
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedContraPayShell(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: ContraPayViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = ContraPayRepository.createConfiguredFirestore(databaseId)
                ContraPayViewModel(
                    repository = ContraPayRepository(db),
                    themeStore = ThemePreferencesStore(app),
                    currentUserId = currentUserId,
                    defaultDisplayName = userDisplayName
                )
            }
        }
    )

    val dashboardUiState by viewModel.dashboardState.collectAsStateWithLifecycle()
    val themeConfig by viewModel.themeConfig.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val selectedGroupId by viewModel.selectedGroupId.collectAsStateWithLifecycle()
    val selectedGroupExpenses by viewModel.selectedGroupExpenses.collectAsStateWithLifecycle()
    val feedbackHistory by viewModel.feedbackHistory.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastMessage) {
        val msg = toastMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var activeSubScreen by remember { mutableStateOf(ProfileSubScreen.NONE) }
    var showNewEntrySheet by remember { mutableStateOf(false) }
    var showAppInviteDialog by remember { mutableStateOf(false) }
    var showScannerScreen by remember { mutableStateOf(false) }
    var scannedDraft by remember { mutableStateOf<ScannedExpenseDraft?>(null) }
    var editingEntry by remember { mutableStateOf<LedgerEntry?>(null) }
    var preselectedContact by remember { mutableStateOf<ContraContact?>(null) }
    var preselectedBudget by remember { mutableStateOf<MonthlyBudget?>(null) }

    // App Update checker (Auto-check on launch + Manual check + Version History)
    val updateStore = remember(context) { UpdatePreferencesStore(context.applicationContext) }
    val updatePrefs by updateStore.preferencesFlow.collectAsStateWithLifecycle(initialValue = UpdatePreferences())
    var updateCheckState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }
    var showAutoUpdateDialog by remember { mutableStateOf(false) }
    var hasAutoCheckedOnLaunch by remember { mutableStateOf(false) }

    val triggerUpdateCheck: (Boolean) -> Unit = { isAutoLaunch ->
        scope.launch {
            updateCheckState = UpdateCheckState.Checking
            val result = AppUpdateManager.checkForUpdates()
            updateCheckState = result
            if (result !is UpdateCheckState.Error) {
                updateStore.recordCheckTimestamp()
            }
            when (result) {
                is UpdateCheckState.UpdateAvailable -> {
                    val latestTag = result.latestRelease.normalizedVersion
                    if (isAutoLaunch) {
                        if (latestTag != updatePrefs.dismissedVersionTag) {
                            showAutoUpdateDialog = true
                        }
                    } else {
                        viewModel.showMessage("Update ready: ContraPay v$latestTag")
                    }
                }
                is UpdateCheckState.UpToDate -> {
                    if (!isAutoLaunch) {
                        viewModel.showMessage("ContraPay v${result.currentVersion} is up to date")
                    }
                }
                is UpdateCheckState.Error -> {
                    if (!isAutoLaunch) {
                        viewModel.showMessage(result.message)
                    }
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(updatePrefs.autoCheckOnLaunch) {
        if (updatePrefs.autoCheckOnLaunch && !hasAutoCheckedOnLaunch) {
            hasAutoCheckedOnLaunch = true
            triggerUpdateCheck(true)
        }
    }

    if (activeSubScreen != ProfileSubScreen.NONE) {
        BackHandler { activeSubScreen = ProfileSubScreen.NONE }
    }

    val tokens = LocalContraSurfaceTokens.current

    // Render full-screen sub-destinations from Profile & Studio cleanly
    if (activeSubScreen != ProfileSubScreen.NONE) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(tokens.backgroundGradient))
        ) {
            when (activeSubScreen) {
                ProfileSubScreen.ANALYTICS_CHARTS -> {
                    val data = (dashboardUiState as? UiState.Success)?.data
                    if (data != null) {
                        AnalyticsChartsScreen(
                            data = data,
                            onBack = { activeSubScreen = ProfileSubScreen.NONE }
                        )
                    } else {
                        activeSubScreen = ProfileSubScreen.NONE
                    }
                }
                ProfileSubScreen.THEME_STUDIO -> ThemeStudioScreen(
                    currentConfig = themeConfig,
                    onBack = { activeSubScreen = ProfileSubScreen.NONE },
                    onApply = { newCfg ->
                        viewModel.applyThemeConfig(newCfg)
                        activeSubScreen = ProfileSubScreen.NONE
                    },
                    onReset = { viewModel.resetThemeConfig() }
                )
                ProfileSubScreen.STATEMENTS -> {
                    val data = (dashboardUiState as? UiState.Success)?.data
                    if (data != null) {
                        FinancialStatementsSubScreen(
                            data = data,
                            onBack = { activeSubScreen = ProfileSubScreen.NONE },
                            onShowMessage = { viewModel.showMessage(it) }
                        )
                    } else {
                        activeSubScreen = ProfileSubScreen.NONE
                    }
                }
                ProfileSubScreen.APP_UPDATE -> AppUpdateSubScreen(
                    updateState = updateCheckState,
                    updatePrefs = updatePrefs,
                    onCheckNow = { triggerUpdateCheck(false) },
                    onToggleAutoCheck = { enabled ->
                        scope.launch {
                            updateStore.setAutoCheckOnLaunch(enabled)
                            viewModel.showMessage(
                                if (enabled) "Auto-check updates enabled" else "Switched to manual update checks"
                            )
                        }
                    },
                    onShowMessage = { viewModel.showMessage(it) },
                    onBack = { activeSubScreen = ProfileSubScreen.NONE }
                )
                ProfileSubScreen.CRASH_DIAGNOSIS -> CrashDiagnosisSubScreen(
                    onBack = { activeSubScreen = ProfileSubScreen.NONE }
                )
                ProfileSubScreen.HELP -> HelpFaqFeedbackScreen(
                    initialTab = 0,
                    feedbackHistory = feedbackHistory,
                    userEmail = userEmail,
                    onSubmitFeedback = { cat, rating, subj, msg ->
                        viewModel.submitFeedback(cat, rating, subj, msg)
                    },
                    onDeleteFeedback = { viewModel.deleteFeedback(it) },
                    onShowMessage = { viewModel.showMessage(it) },
                    onBack = { activeSubScreen = ProfileSubScreen.NONE }
                )
                ProfileSubScreen.FEEDBACK -> HelpFaqFeedbackScreen(
                    initialTab = 1,
                    feedbackHistory = feedbackHistory,
                    userEmail = userEmail,
                    onSubmitFeedback = { cat, rating, subj, msg ->
                        viewModel.submitFeedback(cat, rating, subj, msg)
                    },
                    onDeleteFeedback = { viewModel.deleteFeedback(it) },
                    onShowMessage = { viewModel.showMessage(it) },
                    onBack = { activeSubScreen = ProfileSubScreen.NONE }
                )
                ProfileSubScreen.NONE -> Unit
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
            )
        }
        return
    }

    if (showScannerScreen) {
        Box(modifier = Modifier.fillMaxSize()) {
            ScanExpenseScreen(
                onBack = { showScannerScreen = false },
                onUseDraftForRecording = { draft ->
                    showScannerScreen = false
                    editingEntry = null
                    preselectedContact = null
                    scannedDraft = draft
                    showNewEntrySheet = true
                },
                onShowMessage = { viewModel.showMessage(it) }
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
            )
        }
        return
    }

    // Render full-screen Group Detail screen when a shared group is selected
    val successData = (dashboardUiState as? UiState.Success)?.data
    val selectedGroup = remember(successData, selectedGroupId) {
        if (selectedGroupId == null || successData == null) null
        else (successData.groups + successData.archivedGroups).firstOrNull { it.id == selectedGroupId }
    }
    if (selectedGroup != null && successData != null) {
        val ownerName = successData.profile?.displayName?.ifBlank { userDisplayName } ?: userDisplayName
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(tokens.backgroundGradient))
        ) {
            GroupDetailScreen(
                group = selectedGroup,
                expenses = selectedGroupExpenses,
                currentUserId = currentUserId,
                currentUserName = ownerName,
                onBack = { viewModel.selectGroup(null) },
                onSaveExpense = { existing, title, amountPaise, category, paidByUid, participantUids, note ->
                    viewModel.saveGroupExpense(
                        group = selectedGroup,
                        existingExpense = existing,
                        title = title,
                        amountPaise = amountPaise,
                        category = category,
                        paidByUid = paidByUid,
                        participantUids = participantUids,
                        note = note
                    )
                },
                onDeleteExpense = { expenseId ->
                    viewModel.deleteGroupExpense(selectedGroup, expenseId)
                },
                onRequestSettlement = { fromUid, toUid, amountPaise, note ->
                    viewModel.requestGroupSettlement(selectedGroup, fromUid, toUid, amountPaise, note)
                },
                onRecordConfirmedSettlement = { fromUid, toUid, amountPaise, note ->
                    viewModel.recordConfirmedGroupSettlement(selectedGroup, fromUid, toUid, amountPaise, note)
                },
                onConfirmSettlementExpense = { expenseId ->
                    viewModel.confirmGroupSettlement(selectedGroup, expenseId)
                },
                onArchiveSoloGroup = { viewModel.archiveSoloGroup(selectedGroup) },
                onLeaveGroup = { viewModel.leaveGroup(selectedGroup) },
                onShowMessage = { viewModel.showMessage(it) }
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
            )
        }
        return
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(tokens.backgroundGradient))
    ) {
        val isWideScreen = maxWidth >= 680.dp

        val tabIconsFilled = listOf(
            Icons.Filled.Home,
            Icons.Filled.CompareArrows,
            Icons.Filled.CalendarMonth,
            Icons.Filled.Person
        )
        val tabIconsOutlined = listOf(
            Icons.Outlined.Home,
            Icons.Outlined.CompareArrows,
            Icons.Outlined.CalendarMonth,
            Icons.Outlined.Person
        )

        val openNewEntry = { contact: ContraContact? ->
            editingEntry = null
            preselectedContact = contact
            preselectedBudget = null
            showNewEntrySheet = true
        }

        val mainContent: @Composable (Modifier) -> Unit = { contentModifier ->
            Box(
                modifier = contentModifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                when (val state = dashboardUiState) {
                    UiState.Loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                CircularProgressIndicator()
                                Text("Syncing ContraPay ledger...", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    is UiState.Error -> {
                        Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                            ContraCard(modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp)) {
                                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Ledger Sync Issue", style = MaterialTheme.typography.titleMedium)
                                    Text(state.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                    is UiState.Success -> {
                        val data = state.data
                        Box(modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)) {
                            when (selectedTab) {
                                0 -> LedgerHomeScreen(
                                    data = data,
                                    onRecordEntry = { openNewEntry(null) },
                                    onContraSettle = { selectedTab = 1 },
                                    onOpenProfile = { selectedTab = 3 },
                                    onOpenScanner = { showScannerScreen = true },
                                    onOpenCharts = { activeSubScreen = ProfileSubScreen.ANALYTICS_CHARTS },
                                    onOpenBudgets = { selectedTab = 2 },
                                    onOpenFaq = { activeSubScreen = ProfileSubScreen.HELP },
                                    onOpenFeedback = { activeSubScreen = ProfileSubScreen.FEEDBACK },
                                    onOpenGroups = { selectedTab = 1 },
                                    onOpenInvite = { showAppInviteDialog = true },
                                    onEditEntry = { entry ->
                                        editingEntry = entry
                                        preselectedContact = null
                                        scannedDraft = null
                                        showNewEntrySheet = true
                                    },
                                    onSaveWallet = { id, name, type, opening ->
                                        viewModel.upsertWallet(id, name, type, opening)
                                    }
                                )
                                1 -> ContraScreen(
                                    data = data,
                                    onSaveContact = { id, name, phone, upi, note ->
                                        viewModel.upsertContact(id, name, phone, upi, note)
                                    },
                                    onRecordIouForContact = { contact -> openNewEntry(contact) },
                                    onExecuteContraNetOff = { summary, wallet ->
                                        viewModel.executeContraNetOff(summary, wallet)
                                    },
                                    onMarkAwaitingConfirmation = { ids, note ->
                                        viewModel.markAwaitingConfirmation(ids, note)
                                    },
                                    onConfirmSettlement = { summary, wallet ->
                                        viewModel.confirmSettlement(summary, wallet)
                                    },
                                    onCreateGroup = { name, type, desc ->
                                        viewModel.createGroup(name, type, desc)
                                    },
                                    onJoinGroup = { code ->
                                        viewModel.joinGroupByCode(code)
                                    },
                                    onOpenGroup = { grp ->
                                        viewModel.selectGroup(grp.id)
                                    },
                                    onShowMessage = { viewModel.showMessage(it) }
                                )
                                2 -> BillsBudgetsScreen(
                                    data = data,
                                    onSaveBudget = { id, cat, limit, threshold, mKey, period, occ, title, wKey ->
                                        viewModel.upsertBudget(id, cat, limit, threshold, mKey, period, occ, title, wKey)
                                    },
                                    onCopyMonthlyBudgets = { src, dst ->
                                        viewModel.copyMonthlyBudgets(src, dst)
                                    },
                                    onAddExpenseForBudget = { budget ->
                                        editingEntry = null
                                        preselectedContact = null
                                        scannedDraft = null
                                        preselectedBudget = budget
                                        showNewEntrySheet = true
                                    },
                                    onDeleteBudget = { viewModel.deleteBudget(it) },
                                    onSaveBill = { id, title, cat, amt, day, wallet, upi, freq, active ->
                                        viewModel.upsertBill(id, title, cat, amt, day, wallet, upi, freq, active)
                                    },
                                    onMarkBillPaid = { bill, actualPaise ->
                                        viewModel.markBillPaid(bill, actualPaise)
                                    },
                                    onLogDailySpend = { bill, spendPaise, note ->
                                        viewModel.logDailyBillSpend(bill, spendPaise, note)
                                    },
                                    onImportBills = { rows, wallet ->
                                        viewModel.importRecurringBills(rows, wallet)
                                    },
                                    onDeleteBill = { viewModel.deleteBill(it) },
                                    onOpenCharts = { activeSubScreen = ProfileSubScreen.ANALYTICS_CHARTS },
                                    onShowMessage = { viewModel.showMessage(it) }
                                )
                                else -> ProfileScreen(
                                    data = data,
                                    userEmail = userEmail,
                                    onSaveProfile = { name, phone, upi, lang, persona ->
                                        viewModel.saveProfile(name, phone, upi, lang, persona)
                                    },
                                    onOpenSubScreen = { activeSubScreen = it },
                                    onOpenInvite = { showAppInviteDialog = true },
                                    onClearAllData = { viewModel.clearAllDataAndStartFresh() },
                                    onSignOut = { signOutUser(credentialManager, scope) },
                                    updateAvailableVersion = (updateCheckState as? UpdateCheckState.UpdateAvailable)?.latestRelease?.normalizedVersion,
                                    autoUpdateEnabled = updatePrefs.autoCheckOnLaunch
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isWideScreen) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    modifier = Modifier
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.statusBars),
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    header = {
                        Spacer(Modifier.height(8.dp))
                        FloatingActionButton(
                            onClick = { openNewEntry(null) },
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.testTag("central_add_entry_fab")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Record New Entry")
                        }
                    }
                ) {
                    (0..3).forEach { idx ->
                        NavigationRailItem(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            icon = {
                                Icon(
                                    imageVector = if (selectedTab == idx) tabIconsFilled[idx] else tabIconsOutlined[idx],
                                    contentDescription = localizedTabLabel(idx, themeConfig.language)
                                )
                            },
                            label = { Text(localizedTabLabel(idx, themeConfig.language)) },
                            modifier = Modifier.testTag("nav_tab_$idx")
                        )
                    }
                }
                Scaffold(
                    containerColor = Color.Transparent,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    contentWindowInsets = WindowInsets.statusBars
                ) { innerPadding ->
                    mainContent(Modifier.padding(innerPadding))
                }
            }
        } else {
            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.statusBars,
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(if (selectedTab == 0) tabIconsFilled[0] else tabIconsOutlined[0], contentDescription = null) },
                            label = { Text(localizedTabLabel(0, themeConfig.language), maxLines = 1) },
                            modifier = Modifier.testTag("nav_tab_0")
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(if (selectedTab == 1) tabIconsFilled[1] else tabIconsOutlined[1], contentDescription = null) },
                            label = { Text(localizedTabLabel(1, themeConfig.language), maxLines = 1) },
                            modifier = Modifier.testTag("nav_tab_1")
                        )
                        // Central "+" New Entry CTA integrated ergonomically between the 4 tabs
                        Box(
                            modifier = Modifier.padding(horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            FloatingActionButton(
                                onClick = { openNewEntry(null) },
                                shape = CircleShape,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier
                                    .size(52.dp)
                                    .testTag("central_add_entry_fab")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Record New Entry")
                            }
                        }
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(if (selectedTab == 2) tabIconsFilled[2] else tabIconsOutlined[2], contentDescription = null) },
                            label = { Text(localizedTabLabel(2, themeConfig.language), maxLines = 1) },
                            modifier = Modifier.testTag("nav_tab_2")
                        )
                        NavigationBarItem(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            icon = { Icon(if (selectedTab == 3) tabIconsFilled[3] else tabIconsOutlined[3], contentDescription = null) },
                            label = { Text(localizedTabLabel(3, themeConfig.language), maxLines = 1) },
                            modifier = Modifier.testTag("nav_tab_3")
                        )
                    }
                }
            ) { innerPadding ->
                mainContent(Modifier.padding(innerPadding))
            }
        }
    }

    val currentData = (dashboardUiState as? UiState.Success)?.data
    if (showNewEntrySheet && currentData != null) {
        NewEntrySheet(
            existingEntry = editingEntry,
            preselectedContact = preselectedContact,
            wallets = currentData.wallets.map { it.wallet },
            contacts = currentData.contacts,
            activeBudgets = currentData.budgets.map { it.budget },
            preselectedBudget = preselectedBudget,
            prefilledDraft = scannedDraft,
            defaultSelfName = currentData.profile?.displayName?.ifBlank { userDisplayName } ?: userDisplayName,
            onOpenScanner = {
                showNewEntrySheet = false
                showScannerScreen = true
            },
            onDismiss = {
                showNewEntrySheet = false
                editingEntry = null
                preselectedContact = null
                preselectedBudget = null
                scannedDraft = null
            },
            onSave = { id, title, type, paise, cat, wallet, contact, dir, status, note, dateMillis, budgetId, budgetTitle, spentByName, receiptPath ->
                viewModel.saveEntry(
                    existingEntryId = id,
                    title = title,
                    entryType = type,
                    amountPaise = paise,
                    category = cat,
                    wallet = wallet,
                    contact = contact,
                    contraDirection = dir,
                    settlementStatus = status,
                    note = note,
                    entryDateMillis = dateMillis,
                    budgetId = budgetId,
                    budgetTitle = budgetTitle,
                    spentByName = spentByName,
                    receiptPath = receiptPath
                )
                showNewEntrySheet = false
                editingEntry = null
                preselectedContact = null
                preselectedBudget = null
                scannedDraft = null
            },
            onDelete = { entryId ->
                viewModel.deleteEntry(entryId)
                showNewEntrySheet = false
                editingEntry = null
                preselectedBudget = null
                scannedDraft = null
            }
        )
    }

    if (showAppInviteDialog && currentData != null) {
        val ownerName = currentData.profile?.displayName?.ifBlank { userDisplayName } ?: userDisplayName
        InviteShareDialog(
            inviterName = ownerName,
            targetGroup = null,
            availableGroups = currentData.groups,
            initialPhone = null,
            onDismiss = { showAppInviteDialog = false },
            onShowMessage = { viewModel.showMessage(it) }
        )
    }

    val availableUpdate = updateCheckState as? UpdateCheckState.UpdateAvailable
    if (showAutoUpdateDialog && availableUpdate != null) {
        UpdateAvailableDialog(
            currentVersion = availableUpdate.currentVersion,
            latestRelease = availableUpdate.latestRelease,
            onUpdateNow = {
                showAutoUpdateDialog = false
                val targetUrl = availableUpdate.latestRelease.apkDownloadUrl
                    ?: availableUpdate.latestRelease.releaseUrl
                    ?: AppUpdateManager.RELEASES_PAGE_URL
                AppUpdateManager.openVerifiedUpdateUrl(context, targetUrl)
                    .onFailure { viewModel.showMessage("Could not open browser for update") }
            },
            onOpenVersionHistory = {
                showAutoUpdateDialog = false
                activeSubScreen = ProfileSubScreen.APP_UPDATE
            },
            onLater = {
                showAutoUpdateDialog = false
                scope.launch {
                    updateStore.setDismissedVersion(availableUpdate.latestRelease.normalizedVersion)
                }
            }
        )
    }
}
