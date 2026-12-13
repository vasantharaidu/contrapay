package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.WarningAmber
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.AppReleaseNote
import com.example.data.AppUpdateManager
import com.example.data.UpdateCheckState
import com.example.data.UpdatePreferences
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUpdateSubScreen(
    updateState: UpdateCheckState,
    updatePrefs: UpdatePreferences,
    onCheckNow: () -> Unit,
    onToggleAutoCheck: (Boolean) -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val timeFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US) }

    val history = remember(updateState) {
        when (updateState) {
            is UpdateCheckState.UpdateAvailable -> updateState.history
            is UpdateCheckState.UpToDate -> updateState.history
            is UpdateCheckState.Error -> updateState.history
            UpdateCheckState.Idle, UpdateCheckState.Checking -> AppUpdateManager.bundledVersionHistory
        }
    }

    val isChecking = updateState is UpdateCheckState.Checking
    val currentNormalized = AppUpdateManager.normalizeVersion(BuildConfig.VERSION_NAME)

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("App Updates & History") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("app_update_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = onCheckNow,
                        enabled = !isChecking,
                        modifier = Modifier.testTag("refresh_update_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Check for updates")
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Installed Version & Live Update Status Card
            item(key = "update_status_hero") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val (icon, tint) = when (updateState) {
                                    is UpdateCheckState.UpdateAvailable -> Icons.Default.NewReleases to MaterialTheme.colorScheme.tertiary
                                    is UpdateCheckState.Error -> Icons.Default.WarningAmber to MaterialTheme.colorScheme.error
                                    else -> Icons.Default.CheckCircle to MaterialTheme.colorScheme.primary
                                }
                                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
                                Column {
                                    Text(
                                        text = when (updateState) {
                                            is UpdateCheckState.UpdateAvailable -> "New Version Available"
                                            is UpdateCheckState.Checking -> "Checking for Updates…"
                                            is UpdateCheckState.Error -> "Update Check Offline"
                                            is UpdateCheckState.UpToDate -> "ContraPay is Up to Date"
                                            UpdateCheckState.Idle -> "ContraPay v$currentNormalized"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Installed: v$currentNormalized (Build ${BuildConfig.VERSION_CODE})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            val (badgeLabel, badgeTone) = when (updateState) {
                                is UpdateCheckState.UpdateAvailable -> "v${updateState.latestRelease.normalizedVersion}" to BadgeTone.AWAITING
                                is UpdateCheckState.Checking -> "Syncing" to BadgeTone.CONTRA
                                is UpdateCheckState.Error -> "Retry" to BadgeTone.OWED
                                else -> "Latest" to BadgeTone.RECEIVABLE
                            }
                            SemanticStatusPill(label = badgeLabel, tone = badgeTone)
                        }

                        when (updateState) {
                            is UpdateCheckState.UpdateAvailable -> {
                                val rel = updateState.latestRelease
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${rel.title} (v${rel.normalizedVersion})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    rel.highlights.take(4).forEach { bullet ->
                                        Text(
                                            text = "• $bullet",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Button(
                                        onClick = {
                                            val target = rel.apkDownloadUrl ?: rel.releaseUrl ?: AppUpdateManager.RELEASES_PAGE_URL
                                            AppUpdateManager.openVerifiedUpdateUrl(context, target)
                                                .onFailure { onShowMessage("Could not open browser for update link") }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("download_latest_update_button")
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(if (rel.apkDownloadUrl != null) "Download v${rel.normalizedVersion} APK" else "Open v${rel.normalizedVersion} Release")
                                    }
                                }
                            }

                            is UpdateCheckState.UpToDate -> {
                                Text(
                                    text = updateState.detailNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            is UpdateCheckState.Error -> {
                                Text(
                                    text = updateState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            else -> Unit
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.CloudDone,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Package: ${BuildConfig.APPLICATION_ID} • Cloud Sync Active",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (updatePrefs.lastCheckedMillis > 0L) {
                            Text(
                                text = "Last checked: ${timeFmt.format(Date(updatePrefs.lastCheckedMillis))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        FilledTonalButton(
                            onClick = onCheckNow,
                            enabled = !isChecking,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("manual_check_update_button")
                        ) {
                            if (isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("Checking GitHub Releases…")
                            } else {
                                Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Check for Updates Now")
                            }
                        }
                    }
                }
            }

            // 2. Auto vs Manual Update Mode Settings Card
            item(key = "update_mode_card") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Auto-Check Updates on Launch",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (updatePrefs.autoCheckOnLaunch) {
                                        "Auto mode active: ContraPay checks for newer releases automatically when opened."
                                    } else {
                                        "Manual mode active: Updates are checked only when you tap Check for Updates Now."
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

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Text(
                            text = "Direct Download Channels",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    AppUpdateManager.openVerifiedUpdateUrl(context, AppUpdateManager.RELEASES_PAGE_URL)
                                        .onFailure { onShowMessage("Could not open Releases page") }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("open_releases_page_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Releases", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    AppUpdateManager.openVerifiedUpdateUrl(context, AppUpdateManager.ACTIONS_PAGE_URL)
                                        .onFailure { onShowMessage("Could not open APK Builds page") }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("open_actions_builds_button")
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("APK Builds", maxLines = 1)
                            }
                        }
                    }
                }
            }

            // 3. Version History Section Header
            item(key = "version_history_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Version History",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    SemanticStatusPill(label = "${history.size} Releases", tone = BadgeTone.CONTRA)
                }
            }

            // 4. Version History Timeline Items
            itemsIndexed(history, key = { idx, item -> "${item.normalizedVersion}_$idx" }) { index, release ->
                val cmp = AppUpdateManager.compareVersions(release.versionName, currentNormalized)
                val isInstalled = cmp == 0
                val isNewer = cmp > 0
                VersionHistoryCard(
                    release = release,
                    isInstalled = isInstalled,
                    isNewer = isNewer,
                    initiallyExpanded = index < 2 || isInstalled || isNewer,
                    onOpenRelease = { url ->
                        AppUpdateManager.openVerifiedUpdateUrl(context, url)
                            .onFailure { onShowMessage("Could not open release link") }
                    }
                )
            }
        }
    }
}

@Composable
private fun VersionHistoryCard(
    release: AppReleaseNote,
    isInstalled: Boolean,
    isNewer: Boolean,
    initiallyExpanded: Boolean,
    onOpenRelease: (String) -> Unit
) {
    var expanded by remember(release.normalizedVersion) { mutableStateOf(initiallyExpanded) }

    ContraCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("version_history_item_${release.normalizedVersion}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isNewer -> MaterialTheme.colorScheme.tertiary
                                    isInstalled -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outline
                                }
                            )
                    )
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "v${release.normalizedVersion}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            when {
                                isNewer -> SemanticStatusPill(label = "New Update", tone = BadgeTone.AWAITING)
                                isInstalled -> SemanticStatusPill(label = "Installed", tone = BadgeTone.RECEIVABLE)
                                release.isFromRemote -> SemanticStatusPill(label = "GitHub", tone = BadgeTone.CONTRA)
                                else -> SemanticStatusPill(label = release.releaseDate, tone = BadgeTone.NEUTRAL)
                            }
                        }
                        Text(
                            text = release.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse details" else "Expand details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Released: ${release.releaseDate}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    release.highlights.forEach { note ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    val targetUrl = release.apkDownloadUrl ?: release.releaseUrl
                    if (targetUrl != null && (isNewer || release.isFromRemote)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { onOpenRelease(targetUrl) }) {
                                Icon(
                                    imageVector = if (release.apkDownloadUrl != null) Icons.Default.Download else Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (release.apkDownloadUrl != null) "Download APK" else "View on GitHub")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UpdateAvailableDialog(
    currentVersion: String,
    latestRelease: AppReleaseNote,
    onUpdateNow: () -> Unit,
    onOpenVersionHistory: () -> Unit,
    onLater: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onLater,
        icon = {
            Icon(
                Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("ContraPay v${latestRelease.normalizedVersion} Available") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "You are on v${AppUpdateManager.normalizeVersion(currentVersion)}. Update to v${latestRelease.normalizedVersion} for the latest features and fixes:",
                    style = MaterialTheme.typography.bodyMedium
                )
                latestRelease.highlights.take(4).forEach { item ->
                    Text(
                        text = "• $item",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onUpdateNow,
                modifier = Modifier.testTag("dialog_update_now_button")
            ) {
                Text("Update Now")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onOpenVersionHistory,
                    modifier = Modifier.testTag("dialog_version_history_button")
                ) {
                    Text("History")
                }
                TextButton(
                    onClick = onLater,
                    modifier = Modifier.testTag("dialog_update_later_button")
                ) {
                    Text("Later")
                }
            }
        }
    )
}
