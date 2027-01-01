package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.AppReleaseNote
import com.example.data.AppUpdateManager
import com.example.data.GitHubApkInstallState
import com.example.data.GitHubApkInstaller
import com.example.data.InAppUpdateMode
import com.example.data.PlayInAppUpdateState
import com.example.data.UpdateCheckState
import com.example.data.UpdatePreferences
import com.example.ui.components.AnimatedContraPayLogo
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException

/**
 * Clean regular-user App Update screen.
 * Supports official Google Play In-App Updates (Automatic Immediate & Manual Flexible) with live
 * in-app progress and one-tap Restart & Install, plus Play-compliant fallback for sideloaded builds.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUpdateSubScreen(
    updateState: UpdateCheckState,
    playUpdateState: PlayInAppUpdateState,
    gitHubInstallState: GitHubApkInstallState,
    updatePrefs: UpdatePreferences,
    onCheckNow: () -> Unit,
    onStartInAppUpdate: (InAppUpdateMode) -> Unit,
    onCompleteFlexibleInstall: () -> Unit,
    onStartGitHubInstall: (AppReleaseNote) -> Unit,
    onInstallDownloadedGitHubApk: () -> Unit,
    onGrantInstallPermission: () -> Unit,
    onCancelGitHubDownload: () -> Unit,
    onSelectInstallMode: (InAppUpdateMode) -> Unit,
    onToggleAutoCheck: (Boolean) -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val timeFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US) }
    val currentVersion = BuildConfig.VERSION_NAME

    val isGitHubDownloading = gitHubInstallState is GitHubApkInstallState.Resolving ||
        gitHubInstallState is GitHubApkInstallState.Downloading ||
        gitHubInstallState is GitHubApkInstallState.Verifying
    val isAnyDownloadActive = isGitHubDownloading ||
        playUpdateState is PlayInAppUpdateState.Downloading ||
        playUpdateState is PlayInAppUpdateState.Installing
    val isChecking = updateState is UpdateCheckState.Checking || playUpdateState is PlayInAppUpdateState.Checking
    val releaseHistory = remember(updateState) {
        when (updateState) {
            is UpdateCheckState.UpdateAvailable -> updateState.history
            is UpdateCheckState.UpToDate -> updateState.history
            is UpdateCheckState.Error -> updateState.history
            else -> AppUpdateManager.bundledVersionHistory
        }
    }
    val featuredRelease = remember(updateState, releaseHistory) {
        when (updateState) {
            is UpdateCheckState.UpdateAvailable -> updateState.latestRelease
            else -> releaseHistory.firstOrNull()
        }
    }

    var shareDownloadInfo by remember {
        mutableStateOf(
            AppUpdateManager.resolveShareDownloadFromState(updateState)
                ?: AppUpdateManager.ShareDownloadInfo(
                    downloadUrl = AppUpdateManager.LATEST_RELEASE_PAGE_URL,
                    versionLabel = "v$currentVersion",
                    isDirectApkFile = false
                )
        )
    }

    LaunchedEffect(Unit) {
        if (updateState is UpdateCheckState.Idle &&
            playUpdateState is PlayInAppUpdateState.Idle &&
            !isGitHubDownloading
        ) {
            onCheckNow()
        }
    }

    val shareFetchKey = when (updateState) {
        is UpdateCheckState.UpdateAvailable -> "avail:${updateState.latestRelease.normalizedVersion}:${updateState.latestRelease.buildNumber ?: 0}"
        is UpdateCheckState.UpToDate -> "uptodate:${updateState.latestVersion}"
        is UpdateCheckState.Error -> "error"
        UpdateCheckState.Checking -> "checking"
        UpdateCheckState.Idle -> "idle"
    }

    LaunchedEffect(shareFetchKey) {
        if (updateState is UpdateCheckState.Checking) return@LaunchedEffect
        val resolvedFromState = AppUpdateManager.resolveShareDownloadFromState(updateState)
        if (resolvedFromState != null) {
            shareDownloadInfo = resolvedFromState
            if (resolvedFromState.isDirectApkFile) return@LaunchedEffect
        }
        try {
            shareDownloadInfo = AppUpdateManager.fetchLatestShareDownloadInfo(updateState)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Keep existing safe fallback link without disrupting the App Update screen.
        }
    }
    val lastCheckedLabel = remember(updatePrefs.lastCheckedMillis, updateState) {
        val ts = when (updateState) {
            is UpdateCheckState.UpToDate -> updateState.checkedAtMillis
            is UpdateCheckState.UpdateAvailable -> updateState.checkedAtMillis
            is UpdateCheckState.Error -> updateState.checkedAtMillis
            else -> updatePrefs.lastCheckedMillis
        }
        if (ts > 0L) "Last checked: ${timeFmt.format(Date(ts))}" else "Not checked yet"
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("App Update") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("app_update_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = onCheckNow,
                        enabled = !isChecking,
                        modifier = Modifier.testTag("app_update_refresh_action")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Check for Updates")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Pangu / F-Droid-style Hero Status & Version Comparison Card
            item(key = "update_status_hero") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppUpdateLogoBanner(pauseAnimation = isAnyDownloadActive)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SystemUpdate,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "ContraPay",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = lastCheckedLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            when {
                                gitHubInstallState is GitHubApkInstallState.ReadyToInstall ->
                                    SemanticStatusPill(label = "Install Ready", tone = BadgeTone.RECEIVABLE)
                                gitHubInstallState is GitHubApkInstallState.NeedsInstallPermission ->
                                    SemanticStatusPill(label = "Allow Install", tone = BadgeTone.AWAITING)
                                gitHubInstallState is GitHubApkInstallState.Verifying ->
                                    SemanticStatusPill(label = "Verifying", tone = BadgeTone.CONTRA)
                                isGitHubDownloading ->
                                    SemanticStatusPill(label = "Downloading", tone = BadgeTone.CONTRA)
                                playUpdateState is PlayInAppUpdateState.DownloadedReadyToInstall ->
                                    SemanticStatusPill(label = "Install Ready", tone = BadgeTone.RECEIVABLE)
                                playUpdateState is PlayInAppUpdateState.Downloading ->
                                    SemanticStatusPill(label = "Downloading", tone = BadgeTone.CONTRA)
                                playUpdateState is PlayInAppUpdateState.Installing ->
                                    SemanticStatusPill(label = "Installing", tone = BadgeTone.CONTRA)
                                playUpdateState is PlayInAppUpdateState.ReadyToUpdate ->
                                    SemanticStatusPill(label = "In-App Update", tone = BadgeTone.AWAITING)
                                updateState is UpdateCheckState.UpdateAvailable ->
                                    SemanticStatusPill(label = "Update Ready", tone = BadgeTone.AWAITING)
                                isChecking ->
                                    SemanticStatusPill(label = "Checking", tone = BadgeTone.CONTRA)
                                playUpdateState is PlayInAppUpdateState.UpToDateOnPlay || updateState is UpdateCheckState.UpToDate ->
                                    SemanticStatusPill(label = "Latest", tone = BadgeTone.RECEIVABLE)
                                updateState is UpdateCheckState.Error ||
                                    playUpdateState is PlayInAppUpdateState.Failed ||
                                    gitHubInstallState is GitHubApkInstallState.Failed ->
                                    SemanticStatusPill(label = "Retry", tone = BadgeTone.OWED)
                                else ->
                                    SemanticStatusPill(label = "Installed", tone = BadgeTone.NEUTRAL)
                            }
                        }

                        // Side-by-side Version Comparison Strip
                        val targetVersionLabel = when {
                            playUpdateState is PlayInAppUpdateState.ReadyToUpdate ->
                                "Build #${playUpdateState.availableVersionCode}"
                            updateState is UpdateCheckState.UpdateAvailable ->
                                updateState.latestRelease.displayVersionLabel
                            else -> null
                        }
                        VersionComparisonRow(
                            currentLabel = "v$currentVersion (#${BuildConfig.VERSION_CODE})",
                            targetLabel = targetVersionLabel
                        )

                        // Native Google Play In-App Update states take priority when available
                        when (playUpdateState) {
                            is PlayInAppUpdateState.ReadyToUpdate -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "In-App Update Ready (Build #${playUpdateState.availableVersionCode})",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "Install directly inside ContraPay — no separate file download required.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    val primaryLabel = if (updatePrefs.installMode == InAppUpdateMode.AUTOMATIC_IMMEDIATE) {
                                        "Update Automatically Inside App"
                                    } else {
                                        "Download & Install Inside App"
                                    }
                                    Button(
                                        onClick = { onStartInAppUpdate(updatePrefs.installMode) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("start_in_app_update_button")
                                    ) {
                                        Icon(Icons.Default.SystemUpdate, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(primaryLabel)
                                    }
                                    if (playUpdateState.immediateAllowed && playUpdateState.flexibleAllowed) {
                                        val altMode = if (updatePrefs.installMode == InAppUpdateMode.AUTOMATIC_IMMEDIATE) {
                                            InAppUpdateMode.MANUAL_FLEXIBLE
                                        } else {
                                            InAppUpdateMode.AUTOMATIC_IMMEDIATE
                                        }
                                        val altLabel = if (altMode == InAppUpdateMode.MANUAL_FLEXIBLE) {
                                            "Download in Background (Manual Install)"
                                        } else {
                                            "Install Immediately Now"
                                        }
                                        OutlinedButton(
                                            onClick = { onStartInAppUpdate(altMode) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("start_alt_in_app_update_button")
                                        ) {
                                            Text(altLabel)
                                        }
                                    }
                                }
                            }

                            is PlayInAppUpdateState.Downloading -> {
                                val pct = (playUpdateState.progressFraction * 100f).toInt()
                                val downloadedMb = playUpdateState.bytesDownloaded / (1024f * 1024f)
                                val totalMb = playUpdateState.totalBytesToDownload / (1024f * 1024f)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (playUpdateState.totalBytesToDownload > 0L) {
                                            "Downloading update inside app… $pct% (%.1f / %.1f MB)".format(Locale.US, downloadedMb, totalMb)
                                        } else {
                                            "Starting in-app download…"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (playUpdateState.totalBytesToDownload > 0L) {
                                        LinearProgressIndicator(
                                            progress = { playUpdateState.progressFraction },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }
                                    Text(
                                        text = "You can continue using ContraPay while the update downloads.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            PlayInAppUpdateState.DownloadedReadyToInstall -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Update Downloaded & Ready to Install",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "Tap below to finish updating right inside ContraPay. Your data stays safe.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Button(
                                        onClick = onCompleteFlexibleInstall,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("complete_flexible_update_button")
                                    ) {
                                        Icon(Icons.Default.RestartAlt, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Restart & Install Update Now")
                                    }
                                }
                            }

                            PlayInAppUpdateState.Installing -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                                    Text(
                                        text = "Installing update… ContraPay will restart automatically.",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }

                            else -> {
                                when (gitHubInstallState) {
                                    is GitHubApkInstallState.Resolving,
                                    is GitHubApkInstallState.Downloading,
                                    is GitHubApkInstallState.Verifying,
                                    is GitHubApkInstallState.NeedsInstallPermission,
                                    is GitHubApkInstallState.ReadyToInstall,
                                    is GitHubApkInstallState.Failed -> {
                                        GitHubInstallStatusCard(
                                            state = gitHubInstallState,
                                            onCancel = onCancelGitHubDownload,
                                            onGrantPermission = onGrantInstallPermission,
                                            onInstallNow = onInstallDownloadedGitHubApk,
                                            onRetry = { release -> onStartGitHubInstall(release) },
                                            onOpenFallback = { url ->
                                                AppUpdateManager.openVerifiedUpdateUrl(context, url)
                                                    .onFailure { onShowMessage("Could not open update link") }
                                            }
                                        )
                                    }
                                    GitHubApkInstallState.Idle -> {
                                        RemoteUpdateStatusBanner(
                                            updateState = updateState,
                                            playUpdateState = playUpdateState,
                                            shareDownloadInfo = shareDownloadInfo,
                                            onStartGitHubInstall = onStartGitHubInstall,
                                            onOpenVerifiedLink = { url ->
                                                AppUpdateManager.openVerifiedUpdateUrl(context, url)
                                                    .onFailure { onShowMessage("Could not open update link") }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Manual Check Button (subtle when an update download/install card already owns the CTA)
                        if (isAnyDownloadActive) {
                            OutlinedButton(
                                onClick = onCheckNow,
                                enabled = false,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("manual_check_updates_button")
                            ) {
                                Text("Update in Progress…")
                            }
                        } else {
                            FilledTonalButton(
                                onClick = onCheckNow,
                                enabled = !isChecking,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("manual_check_updates_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (isChecking) "Checking…" else "Check for Updates Now")
                            }
                        }
                    }
                }
            }

            // 2. What's New / Release Notes Card (Pangu / F-Droid style scannable changelog)
            if (featuredRelease != null) {
                item(key = "whats_new_card") {
                    WhatsNewReleaseCard(
                        latestRelease = featuredRelease,
                        previousReleases = releaseHistory.filterNot {
                            it.normalizedVersion == featuredRelease.normalizedVersion &&
                                it.displayVersionLabel == featuredRelease.displayVersionLabel
                        },
                        isUpdateAvailable = updateState is UpdateCheckState.UpdateAvailable
                    )
                }
            }

            // 2. In-App Update Method Selector (Automatic Immediate vs Manual Flexible)
            item(key = "install_mode_card") {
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
                            Text(
                                text = "In-App Update Installation Mode",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            SemanticStatusPill(label = "Direct In-App", tone = BadgeTone.RECEIVABLE)
                        }
                        Text(
                            text = "Choose how ContraPay downloads and installs new GitHub releases directly inside the app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        InstallModeOptionRow(
                            title = "Automatic Update (Immediate)",
                            subtitle = "Automatically downloads new releases inside the app on launch and opens the installer when ready.",
                            selected = updatePrefs.installMode == InAppUpdateMode.AUTOMATIC_IMMEDIATE,
                            testTag = "update_mode_auto",
                            onClick = { onSelectInstallMode(InAppUpdateMode.AUTOMATIC_IMMEDIATE) }
                        )

                        InstallModeOptionRow(
                            title = "Manual In-App Install (Flexible)",
                            subtitle = "Alerts you when an update is found, then downloads and installs inside the app when you tap Update.",
                            selected = updatePrefs.installMode == InAppUpdateMode.MANUAL_FLEXIBLE,
                            testTag = "update_mode_manual",
                            onClick = { onSelectInstallMode(InAppUpdateMode.MANUAL_FLEXIBLE) }
                        )
                    }
                }
            }

            // 3. Auto-Check Toggle Card
            item(key = "auto_update_toggle_card") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Auto-Find & Update on Launch",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (updatePrefs.autoCheckOnLaunch) {
                                    "Active: ContraPay checks on launch (and when returning after 6 hours) and starts your chosen in-app update mode automatically."
                                } else {
                                    "Manual only: Updates are checked when you tap Check for Updates Now."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = updatePrefs.autoCheckOnLaunch,
                            onCheckedChange = onToggleAutoCheck,
                            modifier = Modifier.testTag("auto_update_switch")
                        )
                    }
                }
            }

            // 4. Share App Download File Link Card
            item(key = "share_app_download_card") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Share App Download Link",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (shareDownloadInfo.isDirectApkFile) {
                                "Share the direct APK installation file link (${shareDownloadInfo.versionLabel}) with family or group members."
                            } else {
                                "Share the latest ContraPay release download link so others can install the app file easily."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = shareDownloadInfo.downloadUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        copyToClipboard(context, "ContraPay Download Link", shareDownloadInfo.downloadUrl)
                                    }.onSuccess {
                                        onShowMessage("Copied app download link")
                                    }.onFailure {
                                        onShowMessage("Could not copy download link")
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("update_copy_download_link_button")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy Link", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = {
                                    val shareBody = "Download ContraPay App File (${shareDownloadInfo.versionLabel}):\n${shareDownloadInfo.downloadUrl}"
                                    AppUpdateManager.shareAppDownloadLink(context, shareBody)
                                        .onFailure { onShowMessage("Could not open share sheet") }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("share_app_download_link_button")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share App Link", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppUpdateLogoBanner(pauseAnimation: Boolean = false) {
    AnimatedContraPayLogo(
        modifier = Modifier
            .fillMaxWidth()
            .height(112.dp)
            .clip(RoundedCornerShape(14.dp))
            .testTag("app_update_animated_logo"),
        maxDecodeWidthPx = 240,
        enableAnimation = !pauseAnimation,
        contentDescriptionText = "ContraPay logo"
    )
}

@Composable
private fun VersionComparisonRow(
    currentLabel: String,
    targetLabel: String?
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Installed",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = currentLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (targetLabel != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "Latest",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = targetLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateStepProgressStrip(activeStep: Int) {
    // activeStep: 0 = Downloading, 1 = Verifying, 2 = Ready/Install
    val steps = listOf("Download", "Verify", "Install")
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEachIndexed { index, label ->
            val completed = index < activeStep
            val current = index == activeStep
            val circleColor = when {
                completed || current -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.surfaceVariant
            }
            val contentColor = when {
                completed || current -> MaterialTheme.colorScheme.onPrimary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(circleColor),
                    contentAlignment = Alignment.Center
                ) {
                    if (completed) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(14.dp)
                        )
                    } else {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = contentColor
                        )
                    }
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (current || completed) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            if (index < steps.lastIndex) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .height(2.dp)
                        .background(
                            if (index < activeStep) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        )
                )
            }
        }
    }
}

@Composable
private fun WhatsNewReleaseCard(
    latestRelease: AppReleaseNote,
    previousReleases: List<AppReleaseNote>,
    isUpdateAvailable: Boolean
) {
    var showOlder by remember { mutableStateOf(false) }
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
                Text(
                    text = if (isUpdateAvailable) {
                        "What's New in ${latestRelease.displayVersionLabel}"
                    } else {
                        "Release Notes (${latestRelease.displayVersionLabel})"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (latestRelease.releaseDate.isNotBlank()) {
                    Text(
                        text = latestRelease.releaseDate,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (latestRelease.title.isNotBlank()) {
                Text(
                    text = latestRelease.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                latestRelease.highlights.take(6).forEach { note ->
                    Text(
                        text = "• $note",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (previousReleases.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showOlder = !showOlder }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Previous Versions (${previousReleases.size})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = if (showOlder) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (showOlder) "Hide previous versions" else "Show previous versions",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                AnimatedVisibility(visible = showOlder) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        previousReleases.take(5).forEach { rel ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = rel.displayVersionLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = rel.releaseDate,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = rel.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstallModeOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun GitHubInstallStatusCard(
    state: GitHubApkInstallState,
    onCancel: () -> Unit,
    onGrantPermission: () -> Unit,
    onInstallNow: () -> Unit,
    onRetry: (AppReleaseNote) -> Unit,
    onOpenFallback: (String) -> Unit
) {
    when (state) {
        is GitHubApkInstallState.Resolving -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                UpdateStepProgressStrip(activeStep = 0)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                    Text(
                        text = "Connecting to GitHub for ${state.versionLabel}…",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        is GitHubApkInstallState.Downloading -> {
            val pct = (state.progressFraction * 100f).toInt()
            val downloadedMb = state.bytesDownloaded / (1024f * 1024f)
            val totalMb = state.totalBytes / (1024f * 1024f)
            val speedLabel = GitHubApkInstaller.formatSpeedLabel(state.bytesPerSecond)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                UpdateStepProgressStrip(activeStep = 0)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Downloading ${state.versionLabel}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (state.totalBytes > 0L) "$pct%" else "%.1f MB".format(Locale.US, downloadedMb),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (state.totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { state.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (state.totalBytes > 0L) {
                            "%.1f / %.1f MB".format(Locale.US, downloadedMb, totalMb)
                        } else {
                            "%.1f MB downloaded".format(Locale.US, downloadedMb)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (speedLabel.isNotBlank()) {
                        Text(
                            text = speedLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = "Stays inside ContraPay until you tap Install — you can cancel anytime.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("cancel_github_download_button")
                ) {
                    Text("Cancel Download")
                }
            }
        }

        is GitHubApkInstallState.Verifying -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                UpdateStepProgressStrip(activeStep = 1)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                    Text(
                        text = "Verifying ${state.versionLabel} package integrity…",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        is GitHubApkInstallState.NeedsInstallPermission -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                UpdateStepProgressStrip(activeStep = 2)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "One-Time Install Permission Needed",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Text(
                    text = "${state.versionLabel} is downloaded and verified! Enable \"Allow from this source\" once on the next screen, then return to finish installing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Button(
                    onClick = onGrantPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("allow_install_unknown_apps_button")
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Allow & Install ${state.versionLabel}")
                }
            }
        }

        is GitHubApkInstallState.ReadyToInstall -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                UpdateStepProgressStrip(activeStep = 2)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${state.versionLabel} Verified & Ready",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Text(
                    text = "Tap below to open Android's installer. Android will briefly restart ContraPay while applying the update — your data stays safe.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Button(
                    onClick = onInstallNow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("install_downloaded_github_apk_button")
                ) {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Install ${state.versionLabel} Now")
                }
            }
        }

        is GitHubApkInstallState.Failed -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (state.release != null) {
                    Button(
                        onClick = { onRetry(state.release) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("retry_github_in_app_update_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Retry In-App Download")
                    }
                }
                val fallback = state.fallbackUrl
                if (!fallback.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onOpenFallback(fallback) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("fallback_open_release_button")
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open Release in Browser")
                    }
                }
            }
        }

        GitHubApkInstallState.Idle -> Unit
    }
}

@Composable
private fun RemoteUpdateStatusBanner(
    updateState: UpdateCheckState,
    playUpdateState: PlayInAppUpdateState,
    shareDownloadInfo: AppUpdateManager.ShareDownloadInfo,
    onStartGitHubInstall: (AppReleaseNote) -> Unit,
    onOpenVerifiedLink: (String) -> Unit
) {
    when {
        playUpdateState is PlayInAppUpdateState.UpToDateOnPlay && updateState !is UpdateCheckState.UpdateAvailable -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "You're up to date!",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Google Play confirms you are running the latest version of ContraPay.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        updateState is UpdateCheckState.UpdateAvailable -> {
            val latest = updateState.latestRelease
            val resolvedDirectApkUrl = latest.apkDownloadUrl?.takeIf { it.isNotBlank() }
                ?: shareDownloadInfo.downloadUrl.takeIf {
                    shareDownloadInfo.isDirectApkFile &&
                        shareDownloadInfo.versionLabel.equals(latest.displayVersionLabel, ignoreCase = true)
                }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "New Version Available: ${latest.displayVersionLabel}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                val canInAppDownload = !latest.isActionsBuild || latest.buildNumber != null
                Text(
                    text = if (!canInAppDownload) {
                        "A newer workflow build is available. Open GitHub to inspect it or wait for the published release APK."
                    } else {
                        "Downloads directly inside ContraPay and opens Android's update prompt — no browser needed."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (canInAppDownload) {
                    Button(
                        onClick = { onStartGitHubInstall(latest) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("download_latest_update_button")
                    ) {
                        Icon(Icons.Default.SystemUpdate, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Download & Install ${latest.displayVersionLabel}")
                    }
                    TextButton(
                        onClick = {
                            val targetUrl = resolvedDirectApkUrl
                                ?: latest.releaseUrl
                                ?: AppUpdateManager.RELEASES_PAGE_URL
                            onOpenVerifiedLink(targetUrl)
                        },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .testTag("open_release_in_browser_link")
                    ) {
                        Text("Open Release Page in Browser")
                    }
                } else {
                    Button(
                        onClick = {
                            val targetUrl = resolvedDirectApkUrl
                                ?: latest.releaseUrl
                                ?: AppUpdateManager.RELEASES_PAGE_URL
                            onOpenVerifiedLink(targetUrl)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("download_latest_update_button")
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Open ${latest.displayVersionLabel}")
                    }
                }
            }
        }

        updateState is UpdateCheckState.UpToDate -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "You're up to date!",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = updateState.detailNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        updateState is UpdateCheckState.Error -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    text = updateState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }

        updateState is UpdateCheckState.Checking || playUpdateState is PlayInAppUpdateState.Checking -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.5.dp
                )
                Text(
                    text = "Checking for updates…",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        else -> {
            Text(
                text = "Tap Check for Updates below to make sure you have the latest version of ContraPay.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun UpdateAvailableDialog(
    currentVersion: String,
    latestRelease: AppReleaseNote,
    isNativeInAppSupported: Boolean = false,
    onUpdateNow: () -> Unit,
    onLater: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onLater,
        icon = {
            Icon(
                imageVector = Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Update Available: ${latestRelease.displayVersionLabel}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isNativeInAppSupported) {
                        "You are on v$currentVersion (Build #${BuildConfig.VERSION_CODE}). Update directly inside ContraPay without downloading a separate file."
                    } else {
                        "You are on v$currentVersion (Build #${BuildConfig.VERSION_CODE}). A newer version of ContraPay (${latestRelease.displayVersionLabel}) is available to install."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onUpdateNow,
                modifier = Modifier.testTag("dialog_update_now_button")
            ) {
                Icon(
                    if (isNativeInAppSupported) Icons.Default.SystemUpdate else Icons.Default.CloudDownload,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (isNativeInAppSupported) "Update In-App" else "Update Now")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onLater,
                modifier = Modifier.testTag("dialog_update_later_button")
            ) {
                Text("Later")
            }
        }
    )
}

@Composable
fun FlexibleUpdateReadyDialog(
    onRestartAndInstall: () -> Unit,
    onLater: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onLater,
        icon = {
            Icon(
                imageVector = Icons.Default.RestartAlt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Update Ready to Install") },
        text = {
            Text(
                text = "The latest ContraPay update has finished downloading inside the app. Restart now to apply it.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onRestartAndInstall,
                modifier = Modifier.testTag("dialog_restart_install_button")
            ) {
                Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Restart & Install")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onLater,
                modifier = Modifier.testTag("dialog_restart_later_button")
            ) {
                Text("Later")
            }
        }
    )
}
