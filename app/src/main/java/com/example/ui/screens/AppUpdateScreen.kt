package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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

/**
 * Clean regular-user App Update screen.
 * Shows only installed app version, auto/manual update check controls, and update download CTA.
 * Version history and repository/build details are restricted strictly to the Admin Console.
 */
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

    LaunchedEffect(Unit) {
        if (updateState is UpdateCheckState.Idle) {
            onCheckNow()
        }
    }

    val currentVersion = BuildConfig.VERSION_NAME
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
                        enabled = updateState !is UpdateCheckState.Checking,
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
            // 1. Current Version & Live Update Status Card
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
                                        imageVector = Icons.Default.SystemUpdate,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "ContraPay v$currentVersion (Build #${BuildConfig.VERSION_CODE})",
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
                            when (updateState) {
                                is UpdateCheckState.UpdateAvailable -> SemanticStatusPill(
                                    label = "Update Ready",
                                    tone = BadgeTone.AWAITING
                                )
                                is UpdateCheckState.UpToDate -> SemanticStatusPill(
                                    label = "Latest",
                                    tone = BadgeTone.RECEIVABLE
                                )
                                is UpdateCheckState.Checking -> SemanticStatusPill(
                                    label = "Checking",
                                    tone = BadgeTone.CONTRA
                                )
                                is UpdateCheckState.Error -> SemanticStatusPill(
                                    label = "Retry",
                                    tone = BadgeTone.OWED
                                )
                                UpdateCheckState.Idle -> SemanticStatusPill(
                                    label = "Installed",
                                    tone = BadgeTone.NEUTRAL
                                )
                            }
                        }

                        // Live status banner
                        when (updateState) {
                            is UpdateCheckState.UpdateAvailable -> {
                                val latest = updateState.latestRelease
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
                                    Text(
                                        text = "A newer version of ContraPay is ready to install with the latest improvements and fixes.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Button(
                                        onClick = {
                                            val targetUrl = latest.apkDownloadUrl
                                                ?: latest.releaseUrl
                                                ?: AppUpdateManager.RELEASES_PAGE_URL
                                            AppUpdateManager.openVerifiedUpdateUrl(context, targetUrl)
                                                .onFailure { onShowMessage("Could not open update download link") }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("download_latest_update_button")
                                    ) {
                                        Icon(Icons.Default.CloudDownload, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Download ${latest.displayVersionLabel} Update")
                                    }
                                }
                            }
                            is UpdateCheckState.UpToDate -> {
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
                            is UpdateCheckState.Error -> {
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
                            UpdateCheckState.Checking -> {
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
                            UpdateCheckState.Idle -> {
                                Text(
                                    text = "Tap Check for Updates below to make sure you have the latest version of ContraPay.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Manual Check Button
                        Button(
                            onClick = onCheckNow,
                            enabled = updateState !is UpdateCheckState.Checking,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("manual_check_updates_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (updateState is UpdateCheckState.Checking) "Checking…"
                                else "Check for Updates Now"
                            )
                        }
                    }
                }
            }

            // 2. Auto-Update vs Manual-Update Mode Toggle Card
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
                                text = "Auto-Check Updates on Launch",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (updatePrefs.autoCheckOnLaunch) {
                                    "Auto mode active: ContraPay checks for updates automatically when opened."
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
                    text = "You are on v$currentVersion (Build #${BuildConfig.VERSION_CODE}). A newer version of ContraPay (${latestRelease.displayVersionLabel}) is available to download and install.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onUpdateNow,
                modifier = Modifier.testTag("dialog_update_now_button")
            ) {
                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Update Now")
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
