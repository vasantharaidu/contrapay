package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.BuildConfig
import com.example.R
import com.example.data.AdminAuthHelper
import com.example.data.AdminConfig
import com.example.data.AppReleaseNote
import com.example.data.AppUpdateManager
import com.example.data.ContraPayRepository
import com.example.data.DiagnosticLogStore
import com.example.data.GitHubRepoOverview
import com.example.data.UpdateCheckState
import com.example.data.UserFeedback
import com.example.ui.auth.onGoogleSignInClicked
import com.example.ui.auth.signOutUser
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.viewmodel.ContraDashboardData
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface AdminGateState {
    data object LoadingConfig : AdminGateState
    data object NeedsAdminGoogleSignIn : AdminGateState
    data class AccessDenied(val signedInEmail: String?) : AdminGateState
    data object SetupPasscode : AdminGateState
    data class VerifyPasscode(val config: AdminConfig) : AdminGateState
    data class Unlocked(val config: AdminConfig) : AdminGateState
    data class ConfigError(val message: String) : AdminGateState
}

/**
 * Separate Administrator Login & Console.
 *
 * Strictly protected by:
 * 1) Verified Firebase Google Sign-In matching AdminAuthHelper.ADMIN_EMAIL (enforced in Firestore rules).
 * 2) Salted iterated SHA-256 Admin Passcode stored in Firestore `/adminConfig/primary` (zero hardcoded secrets).
 * 3) In-memory-only unlocked state that automatically re-locks when leaving the console.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminConsoleScreen(
    updateState: UpdateCheckState,
    onCheckUpdatesNow: () -> Unit,
    dashboardData: ContraDashboardData? = null,
    feedbackHistory: List<UserFeedback> = emptyList(),
    isStandaloneAuthEntry: Boolean = false,
    onOpenUserApp: (() -> Unit)? = null,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val repository = remember(context) { ContraPayRepository(context.applicationContext) }

    var gateState by remember { mutableStateOf<AdminGateState>(AdminGateState.LoadingConfig) }
    var authBusy by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    var reloadCounter by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadCounter) {
        val user = Firebase.auth.currentUser
        if (user == null) {
            gateState = AdminGateState.NeedsAdminGoogleSignIn
            return@LaunchedEffect
        }
        val email = user.email
        if (!AdminAuthHelper.isAdminEmail(email)) {
            gateState = AdminGateState.AccessDenied(email)
            return@LaunchedEffect
        }
        gateState = AdminGateState.LoadingConfig
        val configResult = repository.getAdminConfig()
        configResult
            .onSuccess { cfg ->
                gateState = if (cfg == null || cfg.passcodeHash.length != 64) {
                    AdminGateState.SetupPasscode
                } else {
                    AdminGateState.VerifyPasscode(cfg)
                }
            }
            .onFailure { err ->
                gateState = AdminGateState.ConfigError(
                    err.localizedMessage ?: "Unable to verify administrator configuration."
                )
            }
    }

    val launchAdminGoogleSignIn: () -> Unit = {
        authError = null
        authBusy = true
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                authBusy = false
                val signedInUser = Firebase.auth.currentUser
                if (signedInUser != null && AdminAuthHelper.isAdminEmail(signedInUser.email)) {
                    reloadCounter++
                } else {
                    val rejectedEmail = signedInUser?.email
                    if (isStandaloneAuthEntry) {
                        signOutUser(credentialManager, scope) {
                            gateState = AdminGateState.AccessDenied(rejectedEmail)
                        }
                    } else {
                        gateState = AdminGateState.AccessDenied(rejectedEmail)
                    }
                    authError = "Access denied: ${rejectedEmail ?: "This account"} is not an authorized administrator."
                }
            },
            onAuthError = { msg ->
                authBusy = false
                authError = msg
            },
            scope = scope,
            onAuthCancelled = { authBusy = false }
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (gateState is AdminGateState.Unlocked) "Admin Console" else "Admin Login"
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("admin_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    val unlocked = gateState as? AdminGateState.Unlocked
                    if (unlocked != null) {
                        IconButton(
                            onClick = {
                                gateState = AdminGateState.VerifyPasscode(unlocked.config)
                                onShowMessage("Admin Console locked")
                            },
                            modifier = Modifier.testTag("admin_lock_action")
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = "Lock Admin Console")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            when (val state = gateState) {
                AdminGateState.LoadingConfig -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text("Verifying administrator access…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                AdminGateState.NeedsAdminGoogleSignIn -> {
                    AdminGoogleSignInCard(
                        authBusy = authBusy,
                        errorMessage = authError,
                        onSignInClick = launchAdminGoogleSignIn,
                        onBack = onBack
                    )
                }

                is AdminGateState.AccessDenied -> {
                    AdminAccessDeniedCard(
                        signedInEmail = state.signedInEmail,
                        isStandaloneAuthEntry = isStandaloneAuthEntry,
                        authBusy = authBusy,
                        onSwitchAccount = {
                            if (isStandaloneAuthEntry) {
                                launchAdminGoogleSignIn()
                            } else {
                                onBack()
                            }
                        },
                        onBack = onBack
                    )
                }

                is AdminGateState.ConfigError -> {
                    AdminErrorCard(
                        message = state.message,
                        onRetry = { reloadCounter++ },
                        onBack = onBack
                    )
                }

                AdminGateState.SetupPasscode -> {
                    AdminPasscodeSetupCard(
                        onPasscodeCreated = { newPasscode ->
                            val user = Firebase.auth.currentUser ?: return@AdminPasscodeSetupCard
                            val email = user.email ?: return@AdminPasscodeSetupCard
                            val salt = AdminAuthHelper.generateSaltHex()
                            val hash = AdminAuthHelper.hashPasscode(salt, newPasscode)
                            scope.launch {
                                repository.saveAdminConfig(user.uid, email, salt, hash)
                                    .onSuccess {
                                        val cfg = AdminConfig(
                                            adminUid = user.uid,
                                            adminEmail = email.lowercase(),
                                            passcodeSalt = salt,
                                            passcodeHash = hash
                                        )
                                        gateState = AdminGateState.Unlocked(cfg)
                                        onShowMessage("Admin passcode created and Console unlocked")
                                    }
                                    .onFailure { err ->
                                        onShowMessage(err.localizedMessage ?: "Failed to save admin passcode")
                                    }
                            }
                        }
                    )
                }

                is AdminGateState.VerifyPasscode -> {
                    AdminPasscodeVerifyCard(
                        adminEmail = state.config.adminEmail,
                        config = state.config,
                        onVerified = {
                            gateState = AdminGateState.Unlocked(state.config)
                        }
                    )
                }

                is AdminGateState.Unlocked -> {
                    UnlockedAdminDashboard(
                        adminConfig = state.config,
                        repository = repository,
                        updateState = updateState,
                        onCheckUpdatesNow = onCheckUpdatesNow,
                        dashboardData = dashboardData,
                        feedbackHistory = feedbackHistory,
                        onOpenUserApp = onOpenUserApp,
                        onConfigUpdated = { updated ->
                            gateState = AdminGateState.Unlocked(updated)
                        },
                        onLockSession = {
                            gateState = AdminGateState.VerifyPasscode(state.config)
                            onShowMessage("Admin session locked")
                        },
                        onShowMessage = onShowMessage
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminGoogleSignInCard(
    authBusy: Boolean,
    errorMessage: String?,
    onSignInClick: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ContraCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.AdminPanelSettings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column {
                        Text("Administrator Sign-In", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "Restricted to authorized ContraPay administrator",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    "Sign in with your verified administrator Google account first, then enter your Admin Passcode to unlock GitHub repository data, release builds, full version history, and system diagnostics.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Button(
                    onClick = onSignInClick,
                    enabled = !authBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("admin_google_sign_in_button")
                ) {
                    if (authBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Default.Security, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Continue with Admin Google Account")
                    }
                }
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Back to User Sign-In")
                }
            }
        }
    }
}

@Composable
private fun AdminAccessDeniedCard(
    signedInEmail: String?,
    isStandaloneAuthEntry: Boolean,
    authBusy: Boolean,
    onSwitchAccount: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .padding(20.dp)
    ) {
        ContraCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Text(
                        "Administrator Access Denied",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    text = "The account ${signedInEmail ?: "(unknown)"} does not have administrator privileges for ContraPay. Regular users can check for updates from Profile -> App Update.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isStandaloneAuthEntry) {
                    Button(
                        onClick = onSwitchAccount,
                        enabled = !authBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Try Another Google Account")
                    }
                }
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Return")
                }
            }
        }
    }
}

@Composable
private fun AdminErrorCard(
    message: String,
    onRetry: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .padding(20.dp)
    ) {
        ContraCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Could Not Load Admin Portal", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onRetry, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Retry")
                    }
                    OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Back")
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminPasscodeSetupCard(
    onPasscodeCreated: (String) -> Unit
) {
    var passcode by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .padding(20.dp)
    ) {
        ContraCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("First-Time Admin Passcode Setup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Stored securely as a salted SHA-256 hash in Cloud Firestore",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedTextField(
                    value = passcode,
                    onValueChange = { passcode = it; errorMsg = null },
                    label = { Text("Create Admin Passcode (min ${AdminAuthHelper.MIN_PASSCODE_LENGTH} chars)") },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(
                                if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPass) "Hide passcode" else "Show passcode"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_setup_passcode_input")
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it; errorMsg = null },
                    label = { Text("Confirm Admin Passcode") },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_setup_confirm_input")
                )
                if (errorMsg != null) {
                    Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Button(
                    onClick = {
                        when {
                            passcode.length < AdminAuthHelper.MIN_PASSCODE_LENGTH ->
                                errorMsg = "Passcode must be at least ${AdminAuthHelper.MIN_PASSCODE_LENGTH} characters."
                            passcode != confirm ->
                                errorMsg = "Passcodes do not match."
                            else -> {
                                saving = true
                                onPasscodeCreated(passcode)
                            }
                        }
                    },
                    enabled = !saving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("admin_setup_save_button")
                ) {
                    Text(if (saving) "Securing Passcode…" else "Save Passcode & Unlock Console")
                }
            }
        }
    }
}

@Composable
private fun AdminPasscodeVerifyCard(
    adminEmail: String,
    config: AdminConfig,
    onVerified: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var passcode by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var failedAttempts by remember { mutableIntStateOf(0) }
    var cooldownSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(cooldownSeconds) {
        if (cooldownSeconds > 0) {
            delay(1000L)
            cooldownSeconds--
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .padding(20.dp)
    ) {
        ContraCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.AdminPanelSettings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Column {
                        Text("Unlock Admin Console", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Verified: $adminEmail",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedTextField(
                    value = passcode,
                    onValueChange = { passcode = it; errorMsg = null },
                    label = { Text("Enter Admin Passcode") },
                    singleLine = true,
                    enabled = cooldownSeconds == 0,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(
                                if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPass) "Hide passcode" else "Show passcode"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_verify_passcode_input")
                )
                if (cooldownSeconds > 0) {
                    Text(
                        "Too many failed attempts. Try again in ${cooldownSeconds}s.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (errorMsg != null) {
                    Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Button(
                    onClick = {
                        if (cooldownSeconds > 0) return@Button
                        scope.launch {
                            val ok = AdminAuthHelper.verifyPasscode(
                                saltHex = config.passcodeSalt,
                                expectedHashHex = config.passcodeHash,
                                candidatePasscode = passcode
                            )
                            if (ok) {
                                failedAttempts = 0
                                passcode = ""
                                onVerified()
                            } else {
                                failedAttempts++
                                passcode = ""
                                if (failedAttempts >= 4) {
                                    cooldownSeconds = 15
                                    errorMsg = "Incorrect passcode."
                                } else {
                                    errorMsg = "Incorrect Admin Passcode. Please try again."
                                }
                            }
                        }
                    },
                    enabled = cooldownSeconds == 0 && passcode.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("admin_unlock_button")
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Unlock Admin Console")
                }
            }
        }
    }
}

@Composable
private fun UnlockedAdminDashboard(
    adminConfig: AdminConfig,
    repository: ContraPayRepository,
    updateState: UpdateCheckState,
    onCheckUpdatesNow: () -> Unit,
    dashboardData: ContraDashboardData?,
    feedbackHistory: List<UserFeedback>,
    onOpenUserApp: (() -> Unit)?,
    onConfigUpdated: (AdminConfig) -> Unit,
    onLockSession: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }

    var repoOverview by remember { mutableStateOf<GitHubRepoOverview?>(null) }
    var repoLoading by remember { mutableStateOf(true) }
    var repoError by remember { mutableStateOf<String?>(null) }
    var showChangePasscodeDialog by remember { mutableStateOf(false) }

    val refreshGitHubData: () -> Unit = {
        scope.launch {
            repoLoading = true
            repoError = null
            AppUpdateManager.fetchAdminGitHubOverview()
                .onSuccess { repoOverview = it }
                .onFailure { repoError = it.localizedMessage ?: "Failed to load GitHub data" }
            repoLoading = false
        }
    }

    LaunchedEffect(Unit) {
        refreshGitHubData()
    }

    val historyList = remember(updateState, repoOverview) {
        val remote = repoOverview?.remoteReleases.orEmpty() + repoOverview?.remoteTags.orEmpty()
        when {
            remote.isNotEmpty() -> AppUpdateManager.mergeReleaseHistories(remote, AppUpdateManager.bundledVersionHistory)
            updateState is UpdateCheckState.UpdateAvailable -> updateState.history
            updateState is UpdateCheckState.UpToDate -> updateState.history
            updateState is UpdateCheckState.Error -> updateState.history
            else -> AppUpdateManager.bundledVersionHistory
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
    ) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = Color.Transparent
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("GitHub") },
                icon = { Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("admin_tab_github")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("History") },
                icon = { Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("admin_tab_history")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("System") },
                icon = { Icon(Icons.Default.Storage, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("admin_tab_system")
            )
        }

        when (selectedTab) {
            0 -> AdminGitHubTab(
                overview = repoOverview,
                isLoading = repoLoading,
                error = repoError,
                onRefresh = {
                    refreshGitHubData()
                    onCheckUpdatesNow()
                },
                onOpenUrl = { url ->
                    AppUpdateManager.openVerifiedUpdateUrl(context, url)
                        .onFailure { onShowMessage("Could not open browser link") }
                }
            )
            1 -> AdminVersionHistoryTab(
                historyList = historyList,
                currentVersion = BuildConfig.VERSION_NAME,
                onRefresh = {
                    refreshGitHubData()
                    onCheckUpdatesNow()
                },
                onOpenUrl = { url ->
                    AppUpdateManager.openVerifiedUpdateUrl(context, url)
                        .onFailure { onShowMessage("Could not open browser link") }
                }
            )
            else -> AdminSystemDataTab(
                adminEmail = adminConfig.adminEmail,
                dashboardData = dashboardData,
                feedbackHistory = feedbackHistory,
                onOpenUserApp = onOpenUserApp,
                onChangePasscode = { showChangePasscodeDialog = true },
                onLockSession = onLockSession
            )
        }
    }

    if (showChangePasscodeDialog) {
        ChangeAdminPasscodeDialog(
            onDismiss = { showChangePasscodeDialog = false },
            onSave = { newPasscode ->
                val user = Firebase.auth.currentUser
                if (user != null && user.email != null) {
                    val salt = AdminAuthHelper.generateSaltHex()
                    val hash = AdminAuthHelper.hashPasscode(salt, newPasscode)
                    scope.launch {
                        repository.saveAdminConfig(user.uid, user.email!!, salt, hash)
                            .onSuccess {
                                onConfigUpdated(
                                    adminConfig.copy(
                                        adminUid = user.uid,
                                        passcodeSalt = salt,
                                        passcodeHash = hash
                                    )
                                )
                                showChangePasscodeDialog = false
                                onShowMessage("Admin passcode updated")
                            }
                            .onFailure { err ->
                                onShowMessage(err.localizedMessage ?: "Failed to update passcode")
                            }
                    }
                }
            }
        )
    }
}

@Composable
private fun AdminGitHubTab(
    overview: GitHubRepoOverview?,
    isLoading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "gh_repo_card") {
            ContraCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = overview?.fullName ?: "${AppUpdateManager.REPO_OWNER}/${AppUpdateManager.REPO_NAME}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = overview?.description ?: "ContraPay GitHub Repository & Release Channel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onRefresh, enabled = !isLoading) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh GitHub Data")
                        }
                    }

                    if (isLoading) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Syncing live GitHub repository data…", style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (error != null) {
                        Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    } else if (overview != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SemanticStatusPill(label = overview.visibility, tone = BadgeTone.CONTRA)
                            SemanticStatusPill(label = "Branch: ${overview.defaultBranch}", tone = BadgeTone.NEUTRAL)
                            SemanticStatusPill(label = "${overview.remoteReleases.size} Releases", tone = BadgeTone.RECEIVABLE)
                        }
                        Text(
                            text = "Stars: ${overview.stars}  •  Forks: ${overview.forks}  •  Open Issues: ${overview.openIssues}\nLast pushed: ${overview.lastPushedAt}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Direct GitHub Channel Buttons (Admin-only)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { onOpenUrl(AppUpdateManager.REPO_BASE_URL) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("admin_open_repo_btn")
                        ) {
                            Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Repo", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = { onOpenUrl(AppUpdateManager.RELEASES_PAGE_URL) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("admin_open_releases_btn")
                        ) {
                            Icon(Icons.Default.NewReleases, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Releases", maxLines = 1)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onOpenUrl(AppUpdateManager.ACTIONS_PAGE_URL) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("admin_open_actions_btn")
                        ) {
                            Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("APK Builds", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { onOpenUrl(AppUpdateManager.COMMITS_PAGE_URL) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("admin_open_commits_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Commits", maxLines = 1)
                        }
                    }
                }
            }
        }

        val releases = overview?.remoteReleases.orEmpty()
        if (releases.isNotEmpty()) {
            item(key = "gh_releases_header") {
                Text(
                    "Live GitHub Releases (${releases.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(releases, key = { "rel_${it.normalizedVersion}" }) { rel ->
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("v${rel.normalizedVersion} • ${rel.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(rel.releaseDate, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (rel.apkDownloadUrl != null) {
                                Button(
                                    onClick = { onOpenUrl(rel.apkDownloadUrl) },
                                    modifier = Modifier.height(40.dp)
                                ) {
                                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("APK")
                                }
                            }
                            OutlinedButton(
                                onClick = { onOpenUrl(rel.releaseUrl ?: AppUpdateManager.RELEASES_PAGE_URL) },
                                modifier = Modifier.height(40.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("GitHub Release")
                            }
                        }
                    }
                }
            }
        }

        val commits = overview?.recentCommits.orEmpty()
        item(key = "gh_commits_header") {
            Text(
                "Recent GitHub Commits (${commits.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        if (commits.isEmpty()) {
            item(key = "gh_commits_empty") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (isLoading) "Loading commits…" else "No public commits returned (repository may be private or rate-limited). Use the buttons above to open GitHub directly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(commits, key = { it.shaShort + it.dateLabel }) { commit ->
                ContraCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onOpenUrl(commit.htmlUrl) }
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = commit.shaShort,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${commit.author} • ${commit.dateLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(commit.message, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminVersionHistoryTab(
    historyList: List<AppReleaseNote>,
    currentVersion: String,
    onRefresh: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "vh_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "Full Version History (${historyList.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Admin-only changelog & GitHub release archive",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh Version History")
                }
            }
        }

        items(historyList, key = { "vh_${it.normalizedVersion}" }) { note ->
            val cmp = AppUpdateManager.compareVersions(note.versionName, currentVersion)
            AdminVersionHistoryCard(
                note = note,
                isInstalled = cmp == 0,
                isNewer = cmp > 0,
                onOpenLink = { url -> onOpenUrl(url) }
            )
        }
    }
}

@Composable
private fun AdminVersionHistoryCard(
    note: AppReleaseNote,
    isInstalled: Boolean,
    isNewer: Boolean,
    onOpenLink: (String) -> Unit
) {
    var expanded by remember(note.normalizedVersion) { mutableStateOf(isInstalled || isNewer) }

    ContraCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = { expanded = !expanded }
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "v${note.normalizedVersion}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (isInstalled) {
                        SemanticStatusPill(label = "Installed", tone = BadgeTone.RECEIVABLE)
                    } else if (isNewer) {
                        SemanticStatusPill(label = "New Update", tone = BadgeTone.AWAITING)
                    }
                    if (note.isFromRemote) {
                        SemanticStatusPill(label = "GitHub", tone = BadgeTone.CONTRA)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = note.releaseDate,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = note.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    note.highlights.forEach { bullet ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text("•", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(bullet, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                val targetUrl = note.apkDownloadUrl ?: note.releaseUrl
                if (targetUrl != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { onOpenLink(targetUrl) }) {
                            Icon(
                                imageVector = if (note.apkDownloadUrl != null) Icons.Default.CloudDownload else Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (note.apkDownloadUrl != null) "Download APK" else "View on GitHub")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminSystemDataTab(
    adminEmail: String,
    dashboardData: ContraDashboardData?,
    feedbackHistory: List<UserFeedback>,
    onOpenUserApp: (() -> Unit)?,
    onChangePasscode: () -> Unit,
    onLockSession: () -> Unit
) {
    val context = LocalContext.current
    val dbId = remember(context) {
        runCatching { context.getString(R.string.firestore_database_id) }.getOrDefault("(default)")
    }
    var events by remember { mutableStateOf(DiagnosticLogStore.events) }
    val fmt = remember { SimpleDateFormat("dd MMM HH:mm:ss", Locale.US) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "sys_build_info") {
            ContraCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("App & Build Telemetry", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Application ID: ${BuildConfig.APPLICATION_ID}", style = MaterialTheme.typography.bodySmall)
                    Text("Version: v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodySmall)
                    Text("Firestore DB: $dbId", style = MaterialTheme.typography.bodySmall)
                    Text("Verified Admin: $adminEmail", style = MaterialTheme.typography.bodySmall)
                    Text("GitHub Repo: ${AppUpdateManager.REPO_OWNER}/${AppUpdateManager.REPO_NAME}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (dashboardData != null) {
            item(key = "sys_data_counts") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Account Data Summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Wallets: ${dashboardData.wallets.size}  •  Entries: ${dashboardData.entries.size}  •  Budgets: ${dashboardData.budgets.size}\nRecurring Bills: ${dashboardData.bills.size}  •  Contacts: ${dashboardData.contacts.size}  •  Groups: ${dashboardData.groups.size}\nFeedback Submitted: ${feedbackHistory.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item(key = "sys_security_actions") {
            ContraCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Admin Security Controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onChangePasscode,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("admin_change_passcode_btn")
                        ) {
                            Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Change PIN")
                        }
                        OutlinedButton(
                            onClick = onLockSession,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("admin_lock_session_btn")
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Lock Now")
                        }
                    }
                    if (onOpenUserApp != null) {
                        Button(
                            onClick = onOpenUserApp,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_open_user_app_btn")
                        ) {
                            Text("Switch to ContraPay User App")
                        }
                    }
                }
            }
        }

        item(key = "sys_diag_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.BugReport, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Diagnostic Events (${events.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                if (events.isNotEmpty()) {
                    TextButton(onClick = {
                        DiagnosticLogStore.clear()
                        events = emptyList()
                    }) {
                        Text("Clear")
                    }
                }
            }
        }

        if (events.isEmpty()) {
            item(key = "sys_diag_empty") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "0 errors captured in this session.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(events) { evt ->
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("${evt.operation.uppercase()} • ${evt.path}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text(evt.message, style = MaterialTheme.typography.bodySmall)
                        Text(fmt.format(Date(evt.timestampMillis)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangeAdminPasscodeDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var newPass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change Admin Passcode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = newPass,
                    onValueChange = { newPass = it; err = null },
                    label = { Text("New Passcode (min ${AdminAuthHelper.MIN_PASSCODE_LENGTH} chars)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it; err = null },
                    label = { Text("Confirm New Passcode") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                if (err != null) {
                    Text(err!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        newPass.length < AdminAuthHelper.MIN_PASSCODE_LENGTH ->
                            err = "Passcode must be at least ${AdminAuthHelper.MIN_PASSCODE_LENGTH} characters."
                        newPass != confirm ->
                            err = "Passcodes do not match."
                        else -> onSave(newPass)
                    }
                }
            ) {
                Text("Update")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
