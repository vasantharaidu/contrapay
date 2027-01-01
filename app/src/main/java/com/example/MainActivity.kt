package com.example

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AccountStatus
import com.example.data.AppUpdateManager
import com.example.data.BudgetReminderHelper
import com.example.data.CarryForwardPreferences
import com.example.data.CarryForwardPreferencesStore
import com.example.data.ContraContact
import com.example.data.ContraPayRepository
import com.example.data.GitHubApkInstallState
import com.example.data.GitHubApkInstaller
import com.example.data.InAppUpdateMode
import com.example.data.LedgerEntry
import com.example.data.MonthlyBudget
import com.example.data.OnboardingPreferencesStore
import com.example.data.PlayInAppUpdateController
import com.example.data.PlayInAppUpdateState
import com.example.data.ThemePreferencesStore
import com.example.data.UpdateCheckState
import com.example.data.UpdatePreferences
import com.example.data.UpdatePreferencesStore
import com.example.domain.ScannedExpenseDraft
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.ContraCard
import com.example.ui.components.localizedTabLabel
import com.example.ui.screens.AccountReactivationScreen
import com.example.ui.screens.AdminConsoleScreen
import com.example.ui.screens.AnalyticsChartsScreen
import com.example.ui.screens.AppUpdateSubScreen
import com.example.ui.screens.ArchivesSubScreen
import com.example.ui.screens.BillsBudgetsScreen
import com.example.ui.screens.ContraScreen
import com.example.ui.screens.CrashDiagnosisSubScreen
import com.example.ui.screens.FinancialStatementsSubScreen
import com.example.ui.screens.FlexibleUpdateReadyDialog
import com.example.ui.screens.GettingStartedOnboardingScreen
import com.example.ui.screens.GroupDetailScreen
import com.example.ui.screens.HelpFaqFeedbackScreen
import com.example.ui.screens.InviteShareDialog
import com.example.ui.screens.LedgerHomeScreen
import com.example.ui.screens.NewEntrySheet
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ProfileSubScreen
import com.example.ui.screens.ScanExpenseScreen
import com.example.ui.screens.StatementImportScreen
import com.example.ui.screens.ThemeStudioScreen
import com.example.ui.screens.UpdateAvailableDialog
import com.example.ui.components.AnimatedContraPayLogo
import com.example.ui.theme.ActiveThemeConfig
import com.example.ui.theme.ContraPayAppTheme
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.viewmodel.ContraPayViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class IncomingSharedStatement(
    val id: Long,
    val fileUri: Uri? = null,
    val isImage: Boolean = false,
    val plainText: String? = null,
    val sourceLabel: String = "Shared Statement"
)

class MainActivity : ComponentActivity() {
    private val _incomingShared = MutableStateFlow<IncomingSharedStatement?>(null)
    private val incomingShared: StateFlow<IncomingSharedStatement?> = _incomingShared.asStateFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        setContent {
            val shared by incomingShared.collectAsStateWithLifecycle()
            ContraPayRoot(
                incomingShared = shared,
                onConsumeIncomingShared = { _incomingShared.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        val mime = intent.type?.lowercase().orEmpty()

        when (action) {
            Intent.ACTION_VIEW -> {
                val rawUri = intent.data ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri ?: return
                dispatchIncomingUri(rawUri, mime)
            }
            Intent.ACTION_SEND -> {
                val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                if (streamUri != null) {
                    dispatchIncomingUri(streamUri, mime)
                } else {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                    if (!sharedText.isNullOrBlank()) {
                        _incomingShared.value = IncomingSharedStatement(
                            id = System.nanoTime(),
                            plainText = sharedText,
                            sourceLabel = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() }
                                ?: "Shared Bank / UPI Text"
                        )
                    }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                val firstUri = uris?.firstOrNull()
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                    ?: return
                dispatchIncomingUri(firstUri, mime)
            }
        }
    }

    private fun dispatchIncomingUri(rawUri: Uri, declaredMime: String) {
        val resolvedMime = runCatching { contentResolver.getType(rawUri)?.lowercase().orEmpty() }.getOrDefault("")
            .ifBlank { declaredMime }
        val displayName = com.example.domain.StatementPdfAndFileReader.queryDisplayName(this, rawUri)
            ?.takeIf { it.isNotBlank() }
            ?: "shared_statement"
        val safeName = displayName.replace(Regex("""[^A-Za-z0-9._ -]"""), "_").take(80).ifBlank { "shared_statement" }
        val lowerName = safeName.lowercase()
        val isImage = resolvedMime.startsWith("image/") ||
            lowerName.endsWith(".png") || lowerName.endsWith(".jpg") ||
            lowerName.endsWith(".jpeg") || lowerName.endsWith(".webp")

        // Copy off the main thread into private app cache while temporary URI read permission is active
        // so opening after Google Sign-In or Activity recreation never hits SecurityException.
        lifecycleScope.launch(Dispatchers.IO) {
            val cachedUri = runCatching {
                val rootDir = File(cacheDir, "shared_imports").apply { mkdirs() }
                val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
                rootDir.listFiles()?.forEach { old ->
                    if (old.lastModified() < cutoff) old.deleteRecursively()
                }
                val dir = File(rootDir, System.currentTimeMillis().toString()).apply { mkdirs() }
                val target = File(dir, safeName)
                contentResolver.openInputStream(rawUri)?.use { input ->
                    target.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: error("Empty stream")
                Uri.fromFile(target)
            }.getOrElse { rawUri }

            _incomingShared.value = IncomingSharedStatement(
                id = System.nanoTime(),
                fileUri = cachedUri,
                isImage = isImage,
                sourceLabel = displayName
            )
        }
    }
}

@Composable
private fun ContraPayRoot(
    incomingShared: IncomingSharedStatement? = null,
    onConsumeIncomingShared: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val themeStore = remember(context) { ThemePreferencesStore(context.applicationContext) }
    val onboardingStore = remember(context) { OnboardingPreferencesStore(context.applicationContext) }
    val persistedTheme by themeStore.themeConfigFlow.collectAsStateWithLifecycle(initialValue = ActiveThemeConfig())
    val completedOnboardingUids by onboardingStore.completedUidsFlow.collectAsStateWithLifecycle(initialValue = null)

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var isSigningOut by remember { mutableStateOf(false) }
    var hasExplicitlySignedOut by remember { mutableStateOf(false) }
    var authSessionNonce by remember { mutableIntStateOf(0) }
    var inStandaloneAdminPortal by remember { mutableStateOf(false) }
    var forceOnboardingForSession by remember { mutableStateOf(false) }

    // Register template file-picker and save launchers UNCONDITIONALLY at the root
    // and store URIs in rememberSaveable so Activity recreation during SAF never drops returned URIs.
    var pendingPickedTemplateUriStr by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var pendingSaveXlsxTemplateUriStr by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var pendingSaveCsvTemplateUriStr by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var pendingTemplateLauncherError by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }

    val pendingPickedTemplateUri = remember(pendingPickedTemplateUriStr) {
        pendingPickedTemplateUriStr?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }
    val pendingSaveXlsxTemplateUri = remember(pendingSaveXlsxTemplateUriStr) {
        pendingSaveXlsxTemplateUriStr?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }
    val pendingSaveCsvTemplateUri = remember(pendingSaveCsvTemplateUriStr) {
        pendingSaveCsvTemplateUriStr?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }

    val rootOpenDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) pendingPickedTemplateUriStr = uri.toString()
    }
    val rootGetContentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) pendingPickedTemplateUriStr = uri.toString()
    }
    val rootSaveXlsxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        if (uri != null) pendingSaveXlsxTemplateUriStr = uri.toString()
    }
    val rootSaveCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) pendingSaveCsvTemplateUriStr = uri.toString()
    }

    val launchPickTemplateFile: () -> Unit = {
        try {
            rootOpenDocLauncher.launch(arrayOf("*/*"))
        } catch (_: Exception) {
            try {
                rootGetContentLauncher.launch("*/*")
            } catch (_: Exception) {
                pendingTemplateLauncherError = "No file picker found on device. Use Notepad Paste or Quick Starter List instead."
            }
        }
    }
    val launchSaveXlsxTemplate: () -> Unit = {
        try {
            rootSaveXlsxLauncher.launch("ContraPay_Recurring_Import_Template.xlsx")
        } catch (_: Exception) {
            com.example.data.StatementExporter.exportRecurringTemplateXlsxAndShare(context)
                .onFailure {
                    pendingTemplateLauncherError = it.localizedMessage ?: "Could not save Excel template"
                }
        }
    }
    val launchSaveCsvTemplate: () -> Unit = {
        try {
            rootSaveCsvLauncher.launch("ContraPay_Recurring_Template.csv")
        } catch (_: Exception) {
            pendingTemplateLauncherError = "Could not open save picker — tap Quick Starter List or Notepad Paste."
        }
    }

    var pendingPickedStatementUriStr by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPickedStatementImageUriStr by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var pendingIncomingStatementText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var pendingIncomingStatementTextLabel by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("Shared Statement") }
    var pendingStatementLauncherError by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(incomingShared?.id) {
        val shared = incomingShared ?: return@LaunchedEffect
        when {
            shared.fileUri != null && shared.isImage -> {
                pendingPickedStatementImageUriStr = shared.fileUri.toString()
            }
            shared.fileUri != null -> {
                pendingPickedStatementUriStr = shared.fileUri.toString()
            }
            !shared.plainText.isNullOrBlank() -> {
                pendingIncomingStatementText = shared.plainText
                pendingIncomingStatementTextLabel = shared.sourceLabel
            }
        }
        onConsumeIncomingShared()
    }

    val pendingPickedStatementUri = remember(pendingPickedStatementUriStr) {
        pendingPickedStatementUriStr?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }
    val pendingPickedStatementImageUri = remember(pendingPickedStatementImageUriStr) {
        pendingPickedStatementImageUriStr?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }

    val statementDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) pendingPickedStatementUriStr = uri.toString()
    }
    val statementGetContentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) pendingPickedStatementUriStr = uri.toString()
    }
    val statementPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) pendingPickedStatementImageUriStr = uri.toString()
    }

    val launchPickStatementFile: () -> Unit = {
        try {
            statementDocLauncher.launch(
                arrayOf(
                    "application/pdf",
                    "text/csv",
                    "text/comma-separated-values",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/json",
                    "text/plain",
                    "text/html",
                    "*/*"
                )
            )
        } catch (_: Exception) {
            try {
                statementGetContentLauncher.launch("*/*")
            } catch (_: Exception) {
                pendingStatementLauncherError = "No file picker found on device. Use Paste Text or Screenshot instead."
            }
        }
    }
    val launchPickStatementScreenshot: () -> Unit = {
        try {
            statementPhotoLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (_: Exception) {
            pendingStatementLauncherError = "Could not open photo picker — try Upload Statement File or Paste Text."
        }
    }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            val nextUser = auth.currentUser
            if (!isSigningOut) {
                val prevUid = currentUser?.uid
                currentUser = nextUser
                if (nextUser != null && nextUser.uid != prevUid) {
                    authSessionNonce++
                }
            }
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val performSafeSignOut: () -> Unit = {
        if (!isSigningOut) {
            isSigningOut = true
            hasExplicitlySignedOut = true
            inStandaloneAdminPortal = false
            forceOnboardingForSession = false
            scope.launch {
                // Allow AuthenticatedContraPayShell to unmount & detach all Firestore listeners
                // BEFORE invalidating the Firebase Auth token (prevents PERMISSION_DENIED race).
                delay(180L)
                signOutUser(credentialManager, scope) {
                    currentUser = null
                    authSessionNonce++
                    isSigningOut = false
                }
            }
        }
    }

    var showOpeningSplash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(2200L)
        showOpeningSplash = false
    }

    ContraPayAppTheme(config = persistedTheme) {
        val tokens = LocalContraSurfaceTokens.current
        val signedInUser = currentUser
        val loadedCompletedUids = completedOnboardingUids
        val needsOnboarding = signedInUser != null && (
            forceOnboardingForSession ||
                (loadedCompletedUids != null && signedInUser.uid !in loadedCompletedUids)
            )

        Box(modifier = Modifier.fillMaxSize()) {
        when {
            isSigningOut -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(tokens.backgroundGradient)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text("Signing out safely…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            inStandaloneAdminPortal -> {
                val adminSnackbar = remember { SnackbarHostState() }
                var standaloneUpdateState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(tokens.backgroundGradient))
                ) {
                    AdminConsoleScreen(
                        updateState = standaloneUpdateState,
                        onCheckUpdatesNow = {
                            scope.launch {
                                standaloneUpdateState = UpdateCheckState.Checking
                                standaloneUpdateState = AppUpdateManager.checkForUpdates()
                            }
                        },
                        isStandaloneAuthEntry = true,
                        onOpenUserApp = if (currentUser != null) {
                            {
                                inStandaloneAdminPortal = false
                                hasExplicitlySignedOut = false
                                authSessionNonce++
                            }
                        } else null,
                        onShowMessage = { msg -> scope.launch { adminSnackbar.showSnackbar(msg) } },
                        onBack = {
                            inStandaloneAdminPortal = false
                            // If admin signed in solely to inspect Admin Console, return cleanly to AuthScreen
                            if (Firebase.auth.currentUser != null && hasExplicitlySignedOut) {
                                performSafeSignOut()
                            } else {
                                currentUser = Firebase.auth.currentUser
                            }
                        }
                    )
                    SnackbarHost(
                        hostState = adminSnackbar,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    )
                }
            }
            signedInUser == null -> {
                AuthScreen(
                    onAuthSuccess = { isNewAccountFlow ->
                        hasExplicitlySignedOut = false
                        val nextUser = Firebase.auth.currentUser
                        if (isNewAccountFlow && nextUser != null) {
                            forceOnboardingForSession = true
                            scope.launch { onboardingStore.resetForUser(nextUser.uid) }
                        }
                        currentUser = nextUser
                        authSessionNonce++
                    },
                    onAdminLoginClick = {
                        hasExplicitlySignedOut = true
                        inStandaloneAdminPortal = true
                    },
                    allowAutoSignIn = !hasExplicitlySignedOut
                )
            }
            loadedCompletedUids == null && !forceOnboardingForSession -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(tokens.backgroundGradient)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            needsOnboarding -> {
                // Pre-initialize starter wallets & profile quietly while user views the Getting Started tour
                LaunchedEffect(signedInUser.uid) {
                    val repo = ContraPayRepository(context.applicationContext)
                    repo.ensureUserInitialized(
                        userId = signedInUser.uid,
                        defaultDisplayName = signedInUser.displayName ?: "ContraPay User"
                    )
                }
                GettingStartedOnboardingScreen(
                    userDisplayName = signedInUser.displayName ?: "ContraPay User",
                    onFinishOnboarding = {
                        forceOnboardingForSession = false
                        scope.launch {
                            onboardingStore.markCompleted(signedInUser.uid)
                        }
                    }
                )
            }
            else -> {
                val uid = signedInUser.uid
                key(uid, authSessionNonce) {
                    AuthenticatedContraPayShell(
                        currentUserId = uid,
                        userDisplayName = signedInUser.displayName ?: "ContraPay User",
                        userEmail = signedInUser.email,
                        authSessionNonce = authSessionNonce,
                        pendingPickedTemplateUri = pendingPickedTemplateUri,
                        onConsumePickedTemplateUri = { pendingPickedTemplateUriStr = null },
                        pendingSaveXlsxTemplateUri = pendingSaveXlsxTemplateUri,
                        onConsumeSaveXlsxTemplateUri = { pendingSaveXlsxTemplateUriStr = null },
                        pendingSaveCsvTemplateUri = pendingSaveCsvTemplateUri,
                        onConsumeSaveCsvTemplateUri = { pendingSaveCsvTemplateUriStr = null },
                        pendingTemplateLauncherError = pendingTemplateLauncherError,
                        onConsumeTemplateLauncherError = { pendingTemplateLauncherError = null },
                        onRequestPickTemplateFile = launchPickTemplateFile,
                        onRequestSaveExcelTemplate = launchSaveXlsxTemplate,
                        onRequestSaveCsvTemplate = launchSaveCsvTemplate,
                        pendingPickedStatementUri = pendingPickedStatementUri,
                        onConsumePickedStatementUri = { pendingPickedStatementUriStr = null },
                        pendingPickedStatementImageUri = pendingPickedStatementImageUri,
                        onConsumePickedStatementImageUri = { pendingPickedStatementImageUriStr = null },
                        pendingIncomingStatementText = pendingIncomingStatementText,
                        pendingIncomingStatementTextLabel = pendingIncomingStatementTextLabel,
                        onConsumeIncomingStatementText = { pendingIncomingStatementText = null },
                        pendingStatementLauncherError = pendingStatementLauncherError,
                        onConsumeStatementLauncherError = { pendingStatementLauncherError = null },
                        onRequestPickStatementFile = launchPickStatementFile,
                        onRequestPickStatementScreenshot = launchPickStatementScreenshot,
                        onRequestSignOut = performSafeSignOut
                    )
                }
            }
        }

        // Opening Splash Screen featuring the animated ContraPay GIF logo
        AnimatedVisibility(
            visible = showOpeningSplash,
            exit = fadeOut(animationSpec = tween(durationMillis = 360))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFF1F1F2))
                    .clickable { showOpeningSplash = false }
                    .testTag("opening_splash_screen"),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContraPayLogo(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .height(260.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .testTag("opening_splash_logo"),
                    loopInfinitely = true,
                    contentDescriptionText = "ContraPay opening logo"
                )
            }
        }
        }
    }
}

@Composable
private fun AuthenticatedContraPayShell(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String?,
    authSessionNonce: Int,
    pendingPickedTemplateUri: Uri?,
    onConsumePickedTemplateUri: () -> Unit,
    pendingSaveXlsxTemplateUri: Uri?,
    onConsumeSaveXlsxTemplateUri: () -> Unit,
    pendingSaveCsvTemplateUri: Uri?,
    onConsumeSaveCsvTemplateUri: () -> Unit,
    pendingTemplateLauncherError: String?,
    onConsumeTemplateLauncherError: () -> Unit,
    onRequestPickTemplateFile: () -> Unit,
    onRequestSaveExcelTemplate: () -> Unit,
    onRequestSaveCsvTemplate: () -> Unit,
    pendingPickedStatementUri: Uri?,
    onConsumePickedStatementUri: () -> Unit,
    pendingPickedStatementImageUri: Uri?,
    onConsumePickedStatementImageUri: () -> Unit,
    pendingIncomingStatementText: String?,
    pendingIncomingStatementTextLabel: String,
    onConsumeIncomingStatementText: () -> Unit,
    pendingStatementLauncherError: String?,
    onConsumeStatementLauncherError: () -> Unit,
    onRequestPickStatementFile: () -> Unit,
    onRequestPickStatementScreenshot: () -> Unit,
    onRequestSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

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
    val archives by viewModel.archives.collectAsStateWithLifecycle()
    val templateImportState by viewModel.templateImportState.collectAsStateWithLifecycle()
    val statementImportState by viewModel.statementImportState.collectAsStateWithLifecycle()

    val safeSignOut: () -> Unit = {
        viewModel.stopListenersForSignOut()
        onRequestSignOut()
    }

    // Ensure a fresh sign-in session never remains stuck on a stale error from a prior session
    LaunchedEffect(currentUserId, authSessionNonce) {
        if (viewModel.dashboardState.value is UiState.Error) {
            viewModel.retrySync()
        }
    }

    LaunchedEffect(currentUserId) {
        viewModel.attachCategoryStore(context)
    }
    val categoryPrefs by viewModel.customCategoryPrefs.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastMessage) {
        val msg = toastMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    var selectedTab by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var showImportTemplateDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(pendingPickedTemplateUri) {
        val uri = pendingPickedTemplateUri
        if (uri != null) {
            selectedTab = 2
            showImportTemplateDialog = true
            viewModel.loadRecurringTemplateFromUri(context, uri)
            onConsumePickedTemplateUri()
        }
    }
    LaunchedEffect(pendingSaveXlsxTemplateUri) {
        val uri = pendingSaveXlsxTemplateUri
        if (uri != null) {
            viewModel.saveExcelTemplateToUri(context, uri)
            onConsumeSaveXlsxTemplateUri()
        }
    }
    LaunchedEffect(pendingSaveCsvTemplateUri) {
        val uri = pendingSaveCsvTemplateUri
        if (uri != null) {
            viewModel.saveCsvTemplateToUri(context, uri)
            onConsumeSaveCsvTemplateUri()
        }
    }
    LaunchedEffect(pendingTemplateLauncherError) {
        val err = pendingTemplateLauncherError
        if (err != null) {
            viewModel.setTemplateImportError(err)
            onConsumeTemplateLauncherError()
        }
    }

    var activeSubScreen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(ProfileSubScreen.NONE) }

    LaunchedEffect(pendingPickedStatementUri) {
        val uri = pendingPickedStatementUri
        if (uri != null) {
            activeSubScreen = ProfileSubScreen.STATEMENT_ANALYZER
            viewModel.analyzeStatementUri(context, uri)
            onConsumePickedStatementUri()
        }
    }
    LaunchedEffect(pendingPickedStatementImageUri) {
        val uri = pendingPickedStatementImageUri
        if (uri != null) {
            activeSubScreen = ProfileSubScreen.STATEMENT_ANALYZER
            viewModel.analyzeStatementScreenshotUri(context, uri)
            onConsumePickedStatementImageUri()
        }
    }
    LaunchedEffect(pendingIncomingStatementText) {
        val text = pendingIncomingStatementText
        if (!text.isNullOrBlank()) {
            activeSubScreen = ProfileSubScreen.STATEMENT_ANALYZER
            viewModel.analyzeStatementText(text, sourceLabel = pendingIncomingStatementTextLabel)
            onConsumeIncomingStatementText()
        }
    }
    LaunchedEffect(pendingStatementLauncherError) {
        val err = pendingStatementLauncherError
        if (err != null) {
            viewModel.setStatementImportError(err)
            onConsumeStatementLauncherError()
        }
    }
    var showNewEntrySheet by remember { mutableStateOf(false) }
    var showAppInviteDialog by remember { mutableStateOf(false) }
    var showScannerScreen by remember { mutableStateOf(false) }
    var scannedDraft by remember { mutableStateOf<ScannedExpenseDraft?>(null) }
    var editingEntry by remember { mutableStateOf<LedgerEntry?>(null) }
    var preselectedContact by remember { mutableStateOf<ContraContact?>(null) }
    var preselectedBudget by remember { mutableStateOf<MonthlyBudget?>(null) }

    // App Update checker (Google Play In-App Updates + GitHub fallback for direct builds)
    val updateStore = remember(context) { UpdatePreferencesStore(context.applicationContext) }
    val updatePrefs by updateStore.preferencesFlow.collectAsStateWithLifecycle(initialValue = UpdatePreferences())
    val playUpdateController = remember(context) { PlayInAppUpdateController(context.applicationContext) }
    val playUpdateState by playUpdateController.state.collectAsStateWithLifecycle()
    val gitHubApkInstaller = remember(context) { GitHubApkInstaller.getInstance(context.applicationContext) }
    val gitHubInstallState by gitHubApkInstaller.state.collectAsStateWithLifecycle()
    val playUpdateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        playUpdateController.onUpdateFlowResult(result.resultCode)
    }
    var dismissFlexibleRestartPrompt by remember { mutableStateOf(false) }
    var dismissGitHubReadyPrompt by remember { mutableStateOf(false) }
    var hasAutoCheckedOnLaunch by remember { mutableStateOf(false) }
    var hasAutoStartedGitHubDownload by remember { mutableStateOf(false) }

    val activity = context as? Activity
    val latestUpdatePrefs by rememberUpdatedState(updatePrefs)
    val latestActivity by rememberUpdatedState(activity)
    val lifecycleOwner = LocalLifecycleOwner.current
    var triggerUpdateCheckRef by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    DisposableEffect(lifecycleOwner, playUpdateController, gitHubApkInstaller) {
        playUpdateController.register()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                playUpdateController.resumePendingUpdateIfNeeded(playUpdateLauncher)
                gitHubApkInstaller.resumePendingInstallIfPermitted(
                    activityContext = latestActivity
                ) { msg ->
                    viewModel.showMessage(msg)
                }
                val staleAfterMs = 6L * 60L * 60L * 1000L
                val isStale = System.currentTimeMillis() - latestUpdatePrefs.lastCheckedMillis > staleAfterMs
                if (latestUpdatePrefs.autoCheckOnLaunch && isStale && hasAutoCheckedOnLaunch) {
                    triggerUpdateCheckRef?.invoke(true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            playUpdateController.unregister()
        }
    }

    LaunchedEffect(playUpdateState) {
        if (playUpdateState is PlayInAppUpdateState.DownloadedReadyToInstall) {
            dismissFlexibleRestartPrompt = false
        }
    }

    LaunchedEffect(gitHubInstallState) {
        if (gitHubInstallState is GitHubApkInstallState.NeedsInstallPermission ||
            gitHubInstallState is GitHubApkInstallState.ReadyToInstall
        ) {
            dismissGitHubReadyPrompt = false
        }
    }

    val carryForwardStore = remember(context) { CarryForwardPreferencesStore(context.applicationContext) }
    val carryForwardPrefs by carryForwardStore.preferencesFlow.collectAsStateWithLifecycle(initialValue = CarryForwardPreferences())
    var updateCheckState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }
    var showAutoUpdateDialog by remember { mutableStateOf(false) }
    var hasNotifiedRemindersThisSession by remember { mutableStateOf(false) }

    val toggleCarryForward: (Boolean) -> Unit = { enabled ->
        scope.launch {
            carryForwardStore.setCarryForwardEnabled(enabled)
            viewModel.showMessage(
                if (enabled) "Last month's closing balance carried forward" else "Carry-forward turned off (fresh month balance)"
            )
        }
    }

    // Quietly post a local summary notification once per session if any budgeted item or bill is due soon
    LaunchedEffect(dashboardUiState) {
        val loaded = (dashboardUiState as? UiState.Success)?.data
        if (loaded != null && !hasNotifiedRemindersThisSession) {
            val due = BudgetReminderHelper.computeDueReminders(loaded.budgets, loaded.bills, loaded.currentMonthKey)
            if (due.isNotEmpty() && BudgetReminderHelper.hasNotificationPermission(context)) {
                BudgetReminderHelper.postSummaryNotificationIfDue(context, due)
            }
            hasNotifiedRemindersThisSession = true
        }
    }

    val triggerUpdateCheck: (Boolean) -> Unit = { isAutoLaunch ->
        // 1. Check Google Play In-App Updates first (finds, downloads & installs right inside app without a separate file)
        val autoStartMode = if (isAutoLaunch && updatePrefs.autoCheckOnLaunch) {
            updatePrefs.installMode
        } else {
            null
        }
        var autoFlowLaunched = false
        playUpdateController.checkPlayUpdate(
            autoStartMode = autoStartMode,
            launcher = playUpdateLauncher,
            onAutoStarted = { launched -> autoFlowLaunched = launched }
        ) { playResult ->
            if (playResult is PlayInAppUpdateState.ReadyToUpdate) {
                scope.launch { runCatching { updateStore.recordCheckTimestamp() } }
                if (isAutoLaunch) {
                    if (!autoFlowLaunched &&
                        playResult.availableVersionCode.toString() != updatePrefs.dismissedVersionTag
                    ) {
                        showAutoUpdateDialog = true
                    }
                } else {
                    viewModel.showMessage("In-app update ready (Build #${playResult.availableVersionCode})")
                    showAutoUpdateDialog = true
                }
            } else if (playResult is PlayInAppUpdateState.UpToDateOnPlay) {
                scope.launch { runCatching { updateStore.recordCheckTimestamp() } }
            }
        }

        // 2. Also run remote release/build check (supports direct GitHub test builds outside Play Store)
        scope.launch {
            updateCheckState = UpdateCheckState.Checking
            val result = AppUpdateManager.checkForUpdates()
            updateCheckState = result
            if (result !is UpdateCheckState.Error) {
                runCatching { updateStore.recordCheckTimestamp() }
            }
            val currentPlayState = playUpdateController.state.value
            val hasPlayFlow = currentPlayState is PlayInAppUpdateState.ReadyToUpdate ||
                currentPlayState is PlayInAppUpdateState.Downloading ||
                currentPlayState is PlayInAppUpdateState.DownloadedReadyToInstall ||
                currentPlayState is PlayInAppUpdateState.Installing
            val isPlayManagedUpToDate = currentPlayState is PlayInAppUpdateState.UpToDateOnPlay
            when (result) {
                is UpdateCheckState.UpdateAvailable -> {
                    val latestTag = result.latestRelease.normalizedVersion
                    val canDirectDownload = !result.latestRelease.isActionsBuild ||
                        result.latestRelease.buildNumber != null
                    if (isAutoLaunch) {
                        if (!hasPlayFlow && !isPlayManagedUpToDate && latestTag != updatePrefs.dismissedVersionTag) {
                            if (updatePrefs.installMode == InAppUpdateMode.AUTOMATIC_IMMEDIATE &&
                                canDirectDownload &&
                                !hasAutoStartedGitHubDownload &&
                                !gitHubApkInstaller.isBusy()
                            ) {
                                hasAutoStartedGitHubDownload = true
                                viewModel.showMessage("Downloading ContraPay ${result.latestRelease.displayVersionLabel} in background…")
                                gitHubApkInstaller.startDownloadAndInstall(
                                    release = result.latestRelease,
                                    cachedUpdateState = result,
                                    autoLaunchInstallerWhenReady = false,
                                    activityContext = activity,
                                    onStatusMessage = { msg -> viewModel.showMessage(msg) }
                                )
                            } else {
                                showAutoUpdateDialog = true
                            }
                        }
                    } else if (!hasPlayFlow && !isPlayManagedUpToDate) {
                        if (updatePrefs.installMode == InAppUpdateMode.AUTOMATIC_IMMEDIATE &&
                            canDirectDownload &&
                            !gitHubApkInstaller.isBusy()
                        ) {
                            viewModel.showMessage("Downloading ContraPay ${result.latestRelease.displayVersionLabel} inside app…")
                            gitHubApkInstaller.startDownloadAndInstall(
                                release = result.latestRelease,
                                cachedUpdateState = result,
                                autoLaunchInstallerWhenReady = false,
                                activityContext = activity,
                                onStatusMessage = { msg -> viewModel.showMessage(msg) }
                            )
                        } else {
                            viewModel.showMessage("Update ready: ContraPay ${result.latestRelease.displayVersionLabel}")
                        }
                    }
                }
                is UpdateCheckState.UpToDate -> {
                    if (!isAutoLaunch && currentPlayState !is PlayInAppUpdateState.ReadyToUpdate) {
                        viewModel.showMessage("ContraPay v${result.currentVersion} is up to date")
                    }
                }
                is UpdateCheckState.Error -> {
                    if (!isAutoLaunch &&
                        currentPlayState !is PlayInAppUpdateState.ReadyToUpdate &&
                        currentPlayState !is PlayInAppUpdateState.UpToDateOnPlay
                    ) {
                        viewModel.showMessage(result.message)
                    }
                }
                else -> Unit
            }
        }
    }
    triggerUpdateCheckRef = triggerUpdateCheck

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
                ProfileSubScreen.STATEMENT_ANALYZER -> {
                    val data = (dashboardUiState as? UiState.Success)?.data
                    val wallets = data?.wallets?.map { it.wallet }.orEmpty()
                    StatementImportScreen(
                        state = statementImportState,
                        wallets = wallets,
                        existingEntries = data?.entries.orEmpty(),
                        customCategories = categoryPrefs.customCategories,
                        onRequestPickFile = onRequestPickStatementFile,
                        onRequestPickScreenshot = onRequestPickStatementScreenshot,
                        onAnalyzeText = { rawText, label ->
                            viewModel.analyzeStatementText(rawText, label)
                        },
                        onToggleSelectItem = { txId ->
                            viewModel.toggleStatementItemSelected(txId)
                        },
                        onSelectAll = { selected, filterCat, filterLabel ->
                            viewModel.setAllStatementItemsSelected(selected, filterCat, filterLabel)
                        },
                        onUpdateItemCategory = { txId, cat, customName ->
                            viewModel.updateStatementItemCategory(txId, cat, customName)
                        },
                        onUpdateItemDateTime = { txId, millis ->
                            viewModel.updateStatementItemDateTime(txId, millis)
                        },
                        onAddCustomCategory = { name, onAdded ->
                            viewModel.addCustomCategory(name, onAdded)
                        },
                        onDeleteImportedMonth = { monthKey, monthLabel ->
                            viewModel.deleteImportedEntriesForMonth(monthKey, monthLabel)
                        },
                        onEditImportedEntry = { entry ->
                            editingEntry = entry
                            preselectedContact = null
                            preselectedBudget = null
                            scannedDraft = null
                            showNewEntrySheet = true
                        },
                        onImportSelected = { wallet ->
                            viewModel.importAnalyzedTransactions(wallet) {
                                activeSubScreen = ProfileSubScreen.NONE
                            }
                        },
                        onClearAnalysis = { viewModel.clearAnalyzedStatement() },
                        onShowMessage = { viewModel.showMessage(it) },
                        onBack = { activeSubScreen = ProfileSubScreen.NONE }
                    )
                }
                ProfileSubScreen.STATEMENTS -> {
                    val data = (dashboardUiState as? UiState.Success)?.data
                    if (data != null) {
                        FinancialStatementsSubScreen(
                            data = data,
                            carryForwardEnabled = carryForwardPrefs.carryForwardEnabled,
                            onToggleCarryForward = toggleCarryForward,
                            onBack = { activeSubScreen = ProfileSubScreen.NONE },
                            onShowMessage = { viewModel.showMessage(it) }
                        )
                    } else {
                        activeSubScreen = ProfileSubScreen.NONE
                    }
                }
                ProfileSubScreen.ARCHIVES -> ArchivesSubScreen(
                    memberUserId = currentUserId,
                    archives = archives,
                    onCreateBackupNow = { viewModel.createManualArchiveBackup() },
                    onRestoreArchive = { archive ->
                        viewModel.restoreArchive(archive)
                        activeSubScreen = ProfileSubScreen.NONE
                    },
                    onDeleteArchive = { archiveId -> viewModel.deleteArchive(archiveId) },
                    onBack = { activeSubScreen = ProfileSubScreen.NONE }
                )
                ProfileSubScreen.APP_UPDATE -> AppUpdateSubScreen(
                    updateState = updateCheckState,
                    playUpdateState = playUpdateState,
                    gitHubInstallState = gitHubInstallState,
                    updatePrefs = updatePrefs,
                    onCheckNow = { triggerUpdateCheck(false) },
                    onStartInAppUpdate = { chosenMode ->
                        val launched = playUpdateController.startInAppUpdate(playUpdateLauncher, chosenMode)
                        if (!launched) {
                            val latestRelease = (updateCheckState as? UpdateCheckState.UpdateAvailable)?.latestRelease
                            if (latestRelease != null && (!latestRelease.isActionsBuild || latestRelease.buildNumber != null)) {
                                gitHubApkInstaller.startDownloadAndInstall(
                                    release = latestRelease,
                                    cachedUpdateState = updateCheckState,
                                    autoLaunchInstallerWhenReady = false,
                                    activityContext = activity,
                                    onStatusMessage = { msg -> viewModel.showMessage(msg) }
                                )
                            } else {
                                viewModel.showMessage("Checking latest update availability…")
                                triggerUpdateCheck(false)
                            }
                        }
                    },
                    onCompleteFlexibleInstall = {
                        playUpdateController.completeFlexibleUpdate()
                    },
                    onStartGitHubInstall = { release ->
                        gitHubApkInstaller.startDownloadAndInstall(
                            release = release,
                            cachedUpdateState = updateCheckState,
                            autoLaunchInstallerWhenReady = false,
                            activityContext = activity,
                            onStatusMessage = { msg -> viewModel.showMessage(msg) }
                        )
                    },
                    onInstallDownloadedGitHubApk = {
                        gitHubApkInstaller.installDownloadedApk(
                            activityContext = activity
                        ) { msg -> viewModel.showMessage(msg) }
                    },
                    onGrantInstallPermission = {
                        gitHubApkInstaller.openInstallUnknownAppsSettings()
                            .onFailure { viewModel.showMessage("Open Settings → Install unknown apps to allow ContraPay") }
                    },
                    onCancelGitHubDownload = {
                        gitHubApkInstaller.cancelDownload()
                        viewModel.showMessage("Update download cancelled")
                    },
                    onSelectInstallMode = { mode ->
                        scope.launch {
                            updateStore.setInstallMode(mode)
                            viewModel.showMessage(
                                if (mode == InAppUpdateMode.AUTOMATIC_IMMEDIATE) {
                                    "Automatic inside-app update enabled"
                                } else {
                                    "Manual inside-app install enabled"
                                }
                            )
                        }
                    },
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
            // Allow editing/deleting imported past-month entries right from Statement Analyzer
            val subData = (dashboardUiState as? UiState.Success)?.data
            if (activeSubScreen == ProfileSubScreen.STATEMENT_ANALYZER && showNewEntrySheet && subData != null) {
                NewEntrySheet(
                    existingEntry = editingEntry,
                    preselectedContact = preselectedContact,
                    wallets = subData.wallets.map { it.wallet },
                    contacts = subData.contacts,
                    activeBudgets = subData.budgets.map { it.budget },
                    preselectedBudget = preselectedBudget,
                    prefilledDraft = scannedDraft,
                    defaultSelfName = subData.profile?.displayName?.ifBlank { userDisplayName } ?: userDisplayName,
                    customCategories = categoryPrefs.customCategories,
                    onAddCustomCategory = { viewModel.addCustomCategory(it) },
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
        }
        return
    }

    // If user previously deleted/deactivated their account and just signed back in with the same Member User ID,
    // present Welcome Back screen with immediate access to view or restore their archived data!
    val loadedProfile = (dashboardUiState as? UiState.Success)?.data?.profile
    if (loadedProfile?.accountStatusEnum == AccountStatus.DEACTIVATED) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(tokens.backgroundGradient))
        ) {
            AccountReactivationScreen(
                memberUserId = currentUserId,
                displayName = loadedProfile.displayName.ifBlank { userDisplayName },
                deactivatedAtMillis = loadedProfile.deactivatedAtMillis,
                archives = archives,
                onReactivateWithRestore = { archive -> viewModel.reactivateAccount(archive) },
                onReactivateFresh = { viewModel.reactivateAccount(null) },
                onSignOut = safeSignOut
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
                        var showSlowSyncRecovery by remember { mutableStateOf(false) }
                        LaunchedEffect(currentUserId, authSessionNonce) {
                            showSlowSyncRecovery = false
                            delay(7_000L)
                            showSlowSyncRecovery = true
                        }
                        Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator()
                                Text("Syncing ContraPay ledger...", style = MaterialTheme.typography.bodySmall)
                                if (showSlowSyncRecovery) {
                                    Text(
                                        text = "Taking longer than usual — check your connection or retry sync.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(
                                            onClick = {
                                                showSlowSyncRecovery = false
                                                viewModel.retrySync()
                                            },
                                            modifier = Modifier.testTag("slow_sync_retry_button")
                                        ) {
                                            Text("Retry Sync")
                                        }
                                        OutlinedButton(
                                            onClick = safeSignOut,
                                            modifier = Modifier.testTag("slow_sync_sign_out_button")
                                        ) {
                                            Text("Sign Out")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is UiState.Error -> {
                        Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                            ContraCard(modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp)) {
                                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Ledger Sync Issue", style = MaterialTheme.typography.titleMedium)
                                    Text(state.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Button(
                                            onClick = { viewModel.retrySync() },
                                            modifier = Modifier.weight(1f).height(48.dp).testTag("retry_ledger_sync_button")
                                        ) {
                                            Text("Retry Sync")
                                        }
                                        OutlinedButton(
                                            onClick = safeSignOut,
                                            modifier = Modifier.weight(1f).height(48.dp).testTag("error_sign_out_button")
                                        ) {
                                            Text("Sign Out")
                                        }
                                    }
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
                                    carryForwardEnabled = carryForwardPrefs.carryForwardEnabled,
                                    onToggleCarryForward = toggleCarryForward,
                                    onRecordEntry = { openNewEntry(null) },
                                    onContraSettle = { selectedTab = 1 },
                                    onOpenProfile = { selectedTab = 3 },
                                    onOpenScanner = { showScannerScreen = true },
                                    onOpenStatementReader = { activeSubScreen = ProfileSubScreen.STATEMENT_ANALYZER },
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
                                    onSaveBudget = { id, cat, limit, threshold, mKey, period, occ, title, wKey, dueDay, weeklyDays, remEnabled, remDays, mandatory ->
                                        viewModel.upsertBudget(
                                            budgetId = id,
                                            category = cat,
                                            limitPaise = limit,
                                            alertThresholdPct = threshold,
                                            monthKey = mKey,
                                            budgetPeriod = period,
                                            occasionType = occ,
                                            title = title,
                                            weekKey = wKey,
                                            dueDayOfMonth = dueDay,
                                            weeklyDays = weeklyDays,
                                            reminderEnabled = remEnabled,
                                            reminderDaysBefore = remDays,
                                            mandatory = mandatory
                                        )
                                    },
                                    onSavePlannedMonthlyBudgets = { dst, items, overwrite ->
                                        viewModel.savePlannedMonthlyBudgets(dst, items, overwrite)
                                    },
                                    onMarkBudgetPaid = { budget, actualPaise, wallet ->
                                        viewModel.markMonthlyBudgetPaid(budget, actualPaise, wallet)
                                    },
                                    onAddExpenseForBudget = { budget ->
                                        editingEntry = null
                                        preselectedContact = null
                                        scannedDraft = null
                                        preselectedBudget = budget
                                        showNewEntrySheet = true
                                    },
                                    onDeleteBudget = { viewModel.deleteBudget(it) },
                                    onSaveBill = { id, title, cat, amt, day, weeklyDays, wallet, upi, freq, active, remEnabled, remDays, billMonth ->
                                        viewModel.upsertBill(
                                            billId = id,
                                            title = title,
                                            category = cat,
                                            amountPaise = amt,
                                            dueDayOfMonth = day,
                                            weeklyDays = weeklyDays,
                                            wallet = wallet,
                                            payeeUpiId = upi,
                                            frequency = freq,
                                            active = active,
                                            reminderEnabled = remEnabled,
                                            reminderDaysBefore = remDays,
                                            monthKey = billMonth
                                        )
                                    },
                                    onMarkBillPaid = { bill, actualPaise ->
                                        viewModel.markBillPaid(bill, actualPaise)
                                    },
                                    onLogDailySpend = { bill, spendPaise, note ->
                                        viewModel.logDailyBillSpend(bill, spendPaise, note)
                                    },
                                    onImportBills = { rows, wallet, targetMonth ->
                                        viewModel.importRecurringBills(rows, wallet, targetMonth)
                                    },
                                    showImportDialog = showImportTemplateDialog,
                                    onShowImportDialogChange = { show -> showImportTemplateDialog = show },
                                    templateImportState = templateImportState,
                                    onRequestPickTemplateFile = onRequestPickTemplateFile,
                                    onRequestSaveExcelTemplate = onRequestSaveExcelTemplate,
                                    onRequestSaveCsvTemplate = onRequestSaveCsvTemplate,
                                    onParseTemplateText = { raw, label ->
                                        viewModel.loadRecurringTemplateFromText(raw, label)
                                    },
                                    onDeleteBill = { viewModel.deleteBill(it) },
                                    onOpenCharts = { activeSubScreen = ProfileSubScreen.ANALYTICS_CHARTS },
                                    onShowMessage = { viewModel.showMessage(it) }
                                )
                                else -> ProfileScreen(
                                    data = data,
                                    memberUserId = currentUserId,
                                    userEmail = userEmail,
                                    archivesCount = archives.size,
                                    onSaveProfile = { name, phone, upi, lang, persona ->
                                        viewModel.saveProfile(name, phone, upi, lang, persona)
                                    },
                                    onOpenSubScreen = { activeSubScreen = it },
                                    onOpenInvite = { showAppInviteDialog = true },
                                    onClearAllData = { viewModel.clearAllDataAndStartFresh() },
                                    onDeleteAccount = {
                                        viewModel.deactivateAccountWithArchive {
                                            safeSignOut()
                                        }
                                    },
                                    onSignOut = safeSignOut,
                                    updateAvailableVersion = when {
                                        playUpdateState is PlayInAppUpdateState.ReadyToUpdate ->
                                            "Build #${(playUpdateState as PlayInAppUpdateState.ReadyToUpdate).availableVersionCode}"
                                        playUpdateState is PlayInAppUpdateState.DownloadedReadyToInstall ->
                                            "Ready to Install"
                                        else -> (updateCheckState as? UpdateCheckState.UpdateAvailable)?.latestRelease?.displayVersionLabel
                                    },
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
            customCategories = categoryPrefs.customCategories,
            onAddCustomCategory = { viewModel.addCustomCategory(it) },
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
        val cachedDownloadUrl = AppUpdateManager.resolveShareDownloadFromState(updateCheckState)?.downloadUrl
        InviteShareDialog(
            inviterName = ownerName,
            targetGroup = null,
            availableGroups = currentData.groups,
            initialPhone = null,
            initialDownloadUrl = cachedDownloadUrl,
            onDismiss = { showAppInviteDialog = false },
            onShowMessage = { viewModel.showMessage(it) }
        )
    }

    val availableUpdate = updateCheckState as? UpdateCheckState.UpdateAvailable
    val playReadyState = playUpdateState as? PlayInAppUpdateState.ReadyToUpdate
    val playReady = playReadyState != null
    val canInAppGitHubInstall = availableUpdate != null &&
        (!availableUpdate.latestRelease.isActionsBuild || availableUpdate.latestRelease.buildNumber != null)
    val dialogRelease = availableUpdate?.latestRelease ?: playReadyState?.let {
        com.example.data.AppReleaseNote(
            versionName = BuildConfig.VERSION_NAME,
            releaseDate = "Latest",
            title = "In-App Update Ready",
            highlights = listOf("Downloads and installs directly inside ContraPay."),
            buildNumber = it.availableVersionCode,
            isActionsBuild = true
        )
    }
    if (showAutoUpdateDialog && dialogRelease != null && (playReady || availableUpdate != null)) {
        UpdateAvailableDialog(
            currentVersion = availableUpdate?.currentVersion ?: BuildConfig.VERSION_NAME,
            latestRelease = dialogRelease,
            isNativeInAppSupported = playReady || canInAppGitHubInstall,
            onUpdateNow = {
                showAutoUpdateDialog = false
                if (playReady && playUpdateController.startInAppUpdate(playUpdateLauncher, updatePrefs.installMode)) {
                    return@UpdateAvailableDialog
                }
                if (canInAppGitHubInstall && availableUpdate != null) {
                    viewModel.showMessage("Downloading ${availableUpdate.latestRelease.displayVersionLabel} inside app…")
                    gitHubApkInstaller.startDownloadAndInstall(
                        release = availableUpdate.latestRelease,
                        cachedUpdateState = availableUpdate,
                        autoLaunchInstallerWhenReady = false,
                        activityContext = activity,
                        onStatusMessage = { msg -> viewModel.showMessage(msg) }
                    )
                    activeSubScreen = ProfileSubScreen.APP_UPDATE
                    return@UpdateAvailableDialog
                }
                val targetUrl = availableUpdate?.latestRelease?.apkDownloadUrl
                    ?: availableUpdate?.latestRelease?.releaseUrl
                    ?: AppUpdateManager.RELEASES_PAGE_URL
                AppUpdateManager.openVerifiedUpdateUrl(context, targetUrl)
                    .onFailure { viewModel.showMessage("Could not open browser for update") }
            },
            onLater = {
                showAutoUpdateDialog = false
                val dismissKey = if (playReadyState != null) {
                    playReadyState.availableVersionCode.toString()
                } else {
                    dialogRelease.normalizedVersion
                }
                scope.launch {
                    updateStore.setDismissedVersion(dismissKey)
                }
            }
        )
    }

    if (playUpdateState is PlayInAppUpdateState.DownloadedReadyToInstall && !dismissFlexibleRestartPrompt) {
        FlexibleUpdateReadyDialog(
            onRestartAndInstall = {
                dismissFlexibleRestartPrompt = true
                playUpdateController.completeFlexibleUpdate()
            },
            onLater = { dismissFlexibleRestartPrompt = true }
        )
    }

    val currentGitHubState = gitHubInstallState
    if (activeSubScreen != ProfileSubScreen.APP_UPDATE && !dismissGitHubReadyPrompt) {
        when (currentGitHubState) {
            is GitHubApkInstallState.NeedsInstallPermission -> {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { dismissGitHubReadyPrompt = true },
                    title = { androidx.compose.material3.Text("Allow Update Install") },
                    text = {
                        androidx.compose.material3.Text(
                            "${currentGitHubState.versionLabel} is downloaded inside ContraPay. Enable \"Allow from this source\" once so the installer can launch automatically."
                        )
                    },
                    confirmButton = {
                        androidx.compose.material3.Button(
                            onClick = {
                                dismissGitHubReadyPrompt = true
                                gitHubApkInstaller.openInstallUnknownAppsSettings()
                                    .onFailure { viewModel.showMessage("Open Settings → Install unknown apps to allow ContraPay") }
                            },
                            modifier = Modifier.testTag("github_dialog_allow_install_button")
                        ) {
                            androidx.compose.material3.Text("Allow & Install")
                        }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(
                            onClick = { dismissGitHubReadyPrompt = true },
                            modifier = Modifier.testTag("github_dialog_allow_later_button")
                        ) {
                            androidx.compose.material3.Text("Later")
                        }
                    }
                )
            }
            is GitHubApkInstallState.ReadyToInstall -> {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { dismissGitHubReadyPrompt = true },
                    title = { androidx.compose.material3.Text("Update Ready to Install") },
                    text = {
                        androidx.compose.material3.Text(
                            "${currentGitHubState.versionLabel} has finished downloading inside ContraPay. Tap Install Now — Android will briefly close ContraPay to apply the update, then tap Open to return with all your data safe."
                        )
                    },
                    confirmButton = {
                        androidx.compose.material3.Button(
                            onClick = {
                                dismissGitHubReadyPrompt = true
                                gitHubApkInstaller.installDownloadedApk(
                                    activityContext = activity
                                ) { msg -> viewModel.showMessage(msg) }
                            },
                            modifier = Modifier.testTag("github_dialog_install_now_button")
                        ) {
                            androidx.compose.material3.Text("Install Now")
                        }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(
                            onClick = { dismissGitHubReadyPrompt = true },
                            modifier = Modifier.testTag("github_dialog_install_later_button")
                        ) {
                            androidx.compose.material3.Text("Later")
                        }
                    }
                )
            }
            else -> Unit
        }
    }
}
