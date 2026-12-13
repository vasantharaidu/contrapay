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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ArchiveReason
import com.example.data.DataArchiveSerializer
import com.example.data.DataArchiveSnapshot
import com.example.domain.ContraPaiseEngine
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchivesSubScreen(
    memberUserId: String,
    archives: List<DataArchiveSnapshot>,
    onCreateBackupNow: () -> Unit,
    onRestoreArchive: (DataArchiveSnapshot) -> Unit,
    onDeleteArchive: (String) -> Unit,
    onBack: () -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US) }
    var previewingArchive by remember { mutableStateOf<DataArchiveSnapshot?>(null) }
    var restoringArchive by remember { mutableStateOf<DataArchiveSnapshot?>(null) }
    var deletingArchive by remember { mutableStateOf<DataArchiveSnapshot?>(null) }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Archived Data & Backups") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("archives_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "archives_hero") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Archive,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Cloud Archive Vault",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Member ID: $memberUserId",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Text(
                            text = "Every time you clear data or delete your account, ContraPay stores a snapshot here tied to your Member User ID so you can view or restore your details anytime.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onCreateBackupNow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("create_manual_archive_button")
                        ) {
                            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save Backup Snapshot Now")
                        }
                    }
                }
            }

            if (archives.isEmpty()) {
                item(key = "empty_archives") {
                    ContraCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("No archives saved yet", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Tap Save Backup Snapshot Now above, or archives will be created automatically before Clear Data or Delete Account.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(archives, key = { it.id }) { archive ->
                    ArchiveSnapshotCard(
                        archive = archive,
                        timeFmt = timeFmt,
                        onPreview = { previewingArchive = archive },
                        onRestore = { restoringArchive = archive },
                        onDelete = { deletingArchive = archive }
                    )
                }
            }
        }
    }

    val previewTarget = previewingArchive
    if (previewTarget != null) {
        ArchivePreviewDialog(
            archive = previewTarget,
            onDismiss = { previewingArchive = null },
            onRestore = {
                previewingArchive = null
                restoringArchive = previewTarget
            }
        )
    }

    val restoreTarget = restoringArchive
    if (restoreTarget != null) {
        AlertDialog(
            onDismissRequest = { restoringArchive = null },
            icon = { Icon(Icons.Default.Restore, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Restore Archived Data?") },
            text = {
                Text(
                    text = "This will restore ${restoreTarget.entriesCount} entries, ${restoreTarget.budgetsCount} budgets, ${restoreTarget.billsCount} recurring bills, ${restoreTarget.contactsCount} contacts, and ${restoreTarget.walletsCount} wallets from \"${restoreTarget.label}\".",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        restoringArchive = null
                        onRestoreArchive(restoreTarget)
                    },
                    modifier = Modifier.testTag("confirm_restore_archive_button")
                ) {
                    Text("Restore Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { restoringArchive = null }) { Text("Cancel") }
            }
        )
    }

    val deleteTarget = deletingArchive
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { deletingArchive = null },
            icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete Archive Snapshot?") },
            text = {
                Text(
                    text = "Permanently remove \"${deleteTarget.label}\"? Your active ledger data will not be affected.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deletingArchive = null
                        onDeleteArchive(deleteTarget.id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deletingArchive = null }) { Text("Cancel") }
            }
        )
    }
}

/**
 * Shown when a returning user whose account was previously deleted/deactivated signs back in with Google.
 * Preserves their exact Member User ID and gives 1-tap access to inspect or restore their archived data!
 */
@Composable
fun AccountReactivationScreen(
    memberUserId: String,
    displayName: String,
    deactivatedAtMillis: Long?,
    archives: List<DataArchiveSnapshot>,
    onReactivateWithRestore: (DataArchiveSnapshot) -> Unit,
    onReactivateFresh: () -> Unit,
    onSignOut: () -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US) }
    var previewingArchive by remember { mutableStateOf<DataArchiveSnapshot?>(null) }
    val latestArchive = archives.firstOrNull()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 24.dp)
        ) {
            item(key = "welcome_back_hero") {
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
                                    imageVector = Icons.Default.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Welcome Back, $displayName",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Preserved Member ID: $memberUserId",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Text(
                            text = buildString {
                                append("Your account was previously deactivated")
                                if (deactivatedAtMillis != null && deactivatedAtMillis > 0L) {
                                    append(" on ${timeFmt.format(Date(deactivatedAtMillis))}")
                                }
                                append(". Your Member User ID and ${archives.size} archive snapshot(s) were safely preserved. Choose how you would like to continue:")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (latestArchive != null) {
                            Button(
                                onClick = { onReactivateWithRestore(latestArchive) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("reactivate_and_restore_latest_button")
                            ) {
                                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Reactivate & Restore Latest Archive")
                            }
                        }

                        FilledTonalButton(
                            onClick = onReactivateFresh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("reactivate_fresh_button")
                        ) {
                            Text("Reactivate Fresh (Keep Archives in Settings)")
                        }

                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("reactivate_sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Sign Out")
                        }
                    }
                }
            }

            if (archives.isNotEmpty()) {
                item(key = "reactivate_archives_header") {
                    Text(
                        text = "Your Preserved Archives (${archives.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                items(archives, key = { it.id }) { archive ->
                    ArchiveSnapshotCard(
                        archive = archive,
                        timeFmt = timeFmt,
                        onPreview = { previewingArchive = archive },
                        onRestore = { onReactivateWithRestore(archive) },
                        onDelete = null
                    )
                }
            }
        }
    }

    val previewTarget = previewingArchive
    if (previewTarget != null) {
        ArchivePreviewDialog(
            archive = previewTarget,
            onDismiss = { previewingArchive = null },
            onRestore = {
                previewingArchive = null
                onReactivateWithRestore(previewTarget)
            }
        )
    }
}

@Composable
private fun ArchiveSnapshotCard(
    archive: DataArchiveSnapshot,
    timeFmt: SimpleDateFormat,
    onPreview: () -> Unit,
    onRestore: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val badgeTone = when (archive.reasonEnum) {
        ArchiveReason.ACCOUNT_DELETED -> BadgeTone.OWED
        ArchiveReason.CLEAR_DATA -> BadgeTone.AWAITING
        ArchiveReason.MANUAL_BACKUP -> BadgeTone.RECEIVABLE
    }
    val dateLabel = archive.createdAt?.toDate()?.let { timeFmt.format(it) } ?: "Saved"

    ContraCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("archive_card_${archive.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = archive.label.ifBlank { archive.reasonEnum.displayName },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SemanticStatusPill(label = archive.reasonEnum.displayName, tone = badgeTone)
            }

            Text(
                text = "${archive.entriesCount} entries • ${archive.budgetsCount} budgets • ${archive.billsCount} bills • ${archive.contactsCount} contacts • ${archive.walletsCount} wallets",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Snapshot Balance: ${ContraPaiseEngine.formatInr(archive.totalBalancePaise)}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
                if (archive.restoredAtMillis != null && archive.restoredAtMillis > 0L) {
                    SemanticStatusPill(label = "Restored", tone = BadgeTone.RECEIVABLE)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onPreview,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("preview_archive_${archive.id}")
                ) {
                    Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("View")
                }
                FilledTonalButton(
                    onClick = onRestore,
                    modifier = Modifier
                        .weight(1.2f)
                        .height(44.dp)
                        .testTag("restore_archive_${archive.id}")
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Restore")
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete archive ${archive.label}",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchivePreviewDialog(
    archive: DataArchiveSnapshot,
    onDismiss: () -> Unit,
    onRestore: () -> Unit
) {
    val parsed = remember(archive.id, archive.payloadJson) {
        DataArchiveSerializer.deserialize(archive.payloadJson, archive.userId)
    }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 620.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Archived Details",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = archive.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }

                HorizontalDivider()

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 120.dp, max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (parsed.budgets.isNotEmpty()) {
                        item(key = "hdr_budgets") {
                            Text("Budgets (${parsed.budgets.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        items(parsed.budgets.take(20)) { b ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${b.displayTitle} (${b.monthKey}${if (b.mandatory) " • Mandatory" else " • Optional"})",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = ContraPaiseEngine.formatInr(b.limitPaise),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (parsed.bills.isNotEmpty()) {
                        item(key = "hdr_bills") {
                            Spacer(Modifier.height(4.dp))
                            Text("Recurring Bills (${parsed.bills.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        items(parsed.bills.take(20)) { bill ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${bill.title} (${bill.frequencyEnum.displayName})",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = ContraPaiseEngine.formatInr(bill.amountPaise),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (parsed.entries.isNotEmpty()) {
                        item(key = "hdr_entries") {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Recent Ledger Entries (${parsed.entries.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        items(parsed.entries.take(30)) { e ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${e.title} • ${dateFmt.format(Date(e.entryDateMillis))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = ContraPaiseEngine.formatInr(e.amountPaise),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (parsed.entries.isEmpty() && parsed.budgets.isEmpty() && parsed.bills.isEmpty()) {
                        item(key = "empty_preview") {
                            Text(
                                text = "This archive contains ${parsed.wallets.size} wallet(s) and ${parsed.contacts.size} contact(s).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text("Close") }
                    Button(
                        onClick = onRestore,
                        modifier = Modifier.weight(1.3f).height(48.dp)
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Restore Archive")
                    }
                }
            }
        }
    }
}
