package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.CurrencyRupee
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AccountWallet
import com.example.data.ContraContact
import com.example.domain.ContactContraSummary
import com.example.domain.ContraPaiseEngine
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.ui.components.UpiPaymentGuideCard
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.ui.theme.LocalContraThemeConfig
import com.example.viewmodel.ContraDashboardData
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import com.example.data.GroupType
import com.example.data.SharedGroup
import kotlin.math.abs

@Composable
fun ContraScreen(
    data: ContraDashboardData,
    onSaveContact: (id: String?, name: String, phone: String?, upiId: String?, note: String?) -> Unit,
    onRecordIouForContact: (ContraContact) -> Unit,
    onExecuteContraNetOff: (ContactContraSummary, AccountWallet) -> Unit,
    onMarkAwaitingConfirmation: (List<String>, String) -> Unit,
    onConfirmSettlement: (ContactContraSummary, AccountWallet) -> Unit,
    onCreateGroup: (name: String, type: GroupType, description: String?) -> Unit,
    onJoinGroup: (inviteCode: String) -> Unit,
    onOpenGroup: (SharedGroup) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalContraSurfaceTokens.current
    val config = LocalContraThemeConfig.current
    val defaultWallet = data.wallets.firstOrNull()?.wallet
    val currentUserName = data.profile?.displayName?.ifBlank { "ContraPay User" } ?: "ContraPay User"

    // 0 = Shared Groups, 1 = Personal IOUs
    var activeSegment by remember { mutableStateOf(0) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showJoinGroupDialog by remember { mutableStateOf(false) }
    var inviteTargetGroup by remember { mutableStateOf<SharedGroup?>(null) }
    var showGeneralInviteDialog by remember { mutableStateOf(false) }
    var inviteTargetPhone by remember { mutableStateOf<String?>(null) }

    var showContactDialog by remember { mutableStateOf(false) }
    var editingContact by remember { mutableStateOf<ContraContact?>(null) }
    var whatsAppTarget by remember { mutableStateOf<ContactContraSummary?>(null) }
    var confirmSettleTarget by remember { mutableStateOf<ContactContraSummary?>(null) }

    val nettableContacts = data.contraSummaries.filter { it.canContraNetOff }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "contra_header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Groups & Contra",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = "Shared groups, invite codes & mutual IOU net-offs",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            if (activeSegment == 0) {
                                showCreateGroupDialog = true
                            } else {
                                editingContact = null
                                showContactDialog = true
                            }
                        },
                        modifier = Modifier.testTag("add_contra_contact_button")
                    ) {
                        Icon(
                            imageVector = if (activeSegment == 0) Icons.Default.GroupAdd else Icons.Default.PersonAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (activeSegment == 0) "New Group" else "Contact")
                    }
                }

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = activeSegment == 0,
                        onClick = { activeSegment = 0 },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("segment_groups")
                    ) {
                        Text("Groups (${data.groups.size})", maxLines = 1)
                    }
                    SegmentedButton(
                        selected = activeSegment == 1,
                        onClick = { activeSegment = 1 },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("segment_personal_ious")
                    ) {
                        Text("Personal IOUs (${data.contraSummaries.size})", maxLines = 1)
                    }
                }
            }
        }

        if (activeSegment == 0) {
            // Quick Create / Join / Invite Action Strip
            item(key = "groups_quick_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { showCreateGroupDialog = true },
                        modifier = Modifier.weight(1f).height(46.dp).testTag("create_group_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Create Group", maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = { showJoinGroupDialog = true },
                        modifier = Modifier.weight(1f).height(46.dp).testTag("join_group_button")
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Join Code", maxLines = 1)
                    }
                }
            }

            if (data.groups.isEmpty()) {
                item(key = "empty_groups") {
                    ContraCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(tokens.contraContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Groups, contentDescription = null, tint = tokens.contraAccent)
                            }
                            Text("No Shared Groups Yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Create a household, trip, or roommate group to get an instant Invite Code, split expenses in exact paise, send settlement requests, and sync logs with all members.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { showCreateGroupDialog = true },
                                    modifier = Modifier.weight(1f).height(46.dp).testTag("empty_create_group_button")
                                ) {
                                    Text("Create Group")
                                }
                                OutlinedButton(
                                    onClick = { showJoinGroupDialog = true },
                                    modifier = Modifier.weight(1f).height(46.dp).testTag("empty_join_group_button")
                                ) {
                                    Text("Join via Code")
                                }
                            }
                        }
                    }
                }
            } else {
                items(data.groups, key = { "grp_${it.id}" }) { group ->
                    SharedGroupCard(
                        group = group,
                        onOpen = { onOpenGroup(group) },
                        onInvite = {
                            inviteTargetGroup = group
                            inviteTargetPhone = null
                            showGeneralInviteDialog = true
                        }
                    )
                }
            }

            // Archived Solo-Deleted Groups (logs preserved — 1-tap Rejoin!)
            if (data.archivedGroups.isNotEmpty()) {
                item(key = "archived_groups_header") {
                    Text(
                        text = "Archived Groups (Logs Preserved)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(data.archivedGroups, key = { "arch_${it.id}" }) { group ->
                    ContraCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(group.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Code: ${group.inviteCode} • All expense logs preserved",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = { onJoinGroup(group.inviteCode) },
                                modifier = Modifier.testTag("rejoin_archived_group_${group.id}")
                            ) {
                                Text("Rejoin")
                            }
                        }
                    }
                }
            }
        } else {
            // Personal IOUs Segment
            if (nettableContacts.isNotEmpty() && defaultWallet != null) {
                items(nettableContacts, key = { "netoff_${it.contact.id}" }) { summary ->
                    ContraNetOffHighlightCard(
                        summary = summary,
                        onExecuteNetOff = { onExecuteContraNetOff(summary, defaultWallet) }
                    )
                }
            }

            if (data.contraSummaries.isEmpty()) {
                item(key = "empty_contra") {
                    ContraCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(tokens.contraContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.CompareArrows, contentDescription = null, tint = tokens.contraAccent)
                            }
                            Text("No Contra Contacts Yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Add friends, roommates, or vendors with their +91 mobile and UPI ID to track mutual debits, credits, and instant Contra Net-Offs.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    editingContact = null
                                    showContactDialog = true
                                },
                                modifier = Modifier.testTag("empty_add_contact_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add First Contact")
                            }
                        }
                    }
                }
            } else {
                if (data.contraSummaries.any { !it.contact.upiId.isNullOrBlank() }) {
                    item(key = "contra_upi_guide") {
                        UpiPaymentGuideCard(
                            isMerchantQr = false,
                            initiallyExpanded = false,
                            testTag = "contra_upi_guide_card"
                        )
                    }
                }
                items(data.contraSummaries, key = { it.contact.id }) { summary ->
                    ContactLedgerCard(
                        summary = summary,
                        onEditContact = {
                            editingContact = summary.contact
                            showContactDialog = true
                        },
                        onInviteContact = {
                            inviteTargetGroup = null
                            inviteTargetPhone = summary.contact.phone
                            showGeneralInviteDialog = true
                        },
                        onAddIou = { onRecordIouForContact(summary.contact) },
                        onPayUpi = {
                            val upiId = summary.contact.upiId
                            val amtPaise = abs(summary.netBalancePaise)
                            if (upiId.isNullOrBlank()) {
                                onShowMessage("Add ${summary.contact.name}'s UPI ID first to pay via UPI")
                                editingContact = summary.contact
                                showContactDialog = true
                            } else {
                                ContraPaiseEngine.buildUpiPaymentUri(
                                    payeeUpiId = upiId,
                                    payeeName = summary.contact.name,
                                    amountPaise = amtPaise,
                                    transactionNote = "ContraPay net settlement"
                                ).onSuccess { uri ->
                                    onMarkAwaitingConfirmation(
                                        summary.pendingEntryIds,
                                        "UPI payment initiated — awaiting confirmation"
                                    )
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                        onShowMessage("No UPI app detected on device. Marked as Awaiting confirmation.")
                                    }
                                }.onFailure { err ->
                                    onShowMessage(err.localizedMessage ?: "Invalid UPI details")
                                }
                            }
                        },
                        onWhatsAppRemind = { whatsAppTarget = summary },
                        onConfirmSettled = { confirmSettleTarget = summary }
                    )
                }
            }
        }
    }

    if (showCreateGroupDialog) {
        CreateGroupDialog(
            onDismiss = { showCreateGroupDialog = false },
            onCreate = { name, type, desc ->
                onCreateGroup(name, type, desc)
                showCreateGroupDialog = false
            }
        )
    }

    if (showJoinGroupDialog) {
        JoinGroupDialog(
            onDismiss = { showJoinGroupDialog = false },
            onJoin = { code ->
                onJoinGroup(code)
                showJoinGroupDialog = false
            }
        )
    }

    if (showGeneralInviteDialog) {
        InviteShareDialog(
            inviterName = currentUserName,
            targetGroup = inviteTargetGroup,
            availableGroups = data.groups,
            initialPhone = inviteTargetPhone,
            onDismiss = {
                showGeneralInviteDialog = false
                inviteTargetGroup = null
                inviteTargetPhone = null
            },
            onShowMessage = onShowMessage
        )
    }

    if (showContactDialog) {
        ContactEditorDialog(
            existing = editingContact,
            onDismiss = { showContactDialog = false },
            onSave = { name, phone, upi, note ->
                onSaveContact(editingContact?.id, name, phone, upi, note)
                showContactDialog = false
            }
        )
    }

    whatsAppTarget?.let { target ->
        val draft = remember(target, config.copyPersona, config.language) {
            ContraPaiseEngine.buildReminderDraft(
                persona = config.copyPersona,
                language = config.language,
                contactName = target.contact.name,
                theyOwePaise = target.theyOweYouPaise,
                youOwePaise = target.youOweThemPaise,
                contraOffsetPaise = target.contraOffsetPaise,
                netAmountPaise = target.netBalancePaise,
                senderUpiId = data.profile?.upiId
            )
        }
        WhatsAppReminderPreviewDialog(
            contact = target.contact,
            initialMessage = draft,
            onDismiss = { whatsAppTarget = null },
            onLaunchWhatsApp = { finalMessage ->
                whatsAppTarget = null
                onMarkAwaitingConfirmation(
                    target.pendingEntryIds,
                    "Reminder sent via WhatsApp — awaiting confirmation"
                )
                val uriResult = ContraPaiseEngine.buildWhatsAppUri(target.contact.phone, finalMessage)
                uriResult.onSuccess { uri ->
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        launchFallbackShare(context, finalMessage)
                    }
                }.onFailure {
                    onShowMessage("No valid +91 phone saved — opening native share sheet")
                    launchFallbackShare(context, finalMessage)
                }
            }
        )
    }

    confirmSettleTarget?.let { target ->
        if (defaultWallet != null) {
            ConfirmSettlementDialog(
                summary = target,
                wallets = data.wallets.map { it.wallet },
                onDismiss = { confirmSettleTarget = null },
                onConfirm = { selectedWallet ->
                    onConfirmSettlement(target, selectedWallet)
                    confirmSettleTarget = null
                }
            )
        }
    }
}

private fun launchFallbackShare(context: android.content.Context, message: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, message)
    }
    val chooser = Intent.createChooser(sendIntent, "Share ContraPay Reminder").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}

@Composable
private fun ContraNetOffHighlightCard(
    summary: ContactContraSummary,
    onExecuteNetOff: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val residualText = when {
        summary.netBalancePaise == 0L -> "Net ₹0.00 (Fully Balanced!)"
        summary.netBalancePaise > 0L -> "Net Receivable ${ContraPaiseEngine.formatInr(summary.netBalancePaise)}"
        else -> "Net Payable ${ContraPaiseEngine.formatInr(abs(summary.netBalancePaise))}"
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("contra_net_off_card_${summary.contact.id}"),
        shape = RoundedCornerShape(tokens.cornerRadius),
        color = tokens.contraContainer
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.CompareArrows, contentDescription = null, tint = tokens.contraAccent)
                Text(
                    text = "One-Tap Contra Net-Off • ${summary.contact.name}",
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.contraAccent
                )
            }
            Text(
                text = "You owe ${ContraPaiseEngine.formatInr(summary.youOweThemPaise)} and ${summary.contact.name} owes you ${ContraPaiseEngine.formatInr(summary.theyOweYouPaise)} → Contra Offset ${ContraPaiseEngine.formatInr(summary.contraOffsetPaise)} → $residualText",
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface
            )
            Button(
                onClick = onExecuteNetOff,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("execute_contra_net_off_${summary.contact.id}")
            ) {
                Icon(Icons.Default.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Verify & Run Contra Net-Off (${ContraPaiseEngine.formatInr(summary.contraOffsetPaise)})")
            }
        }
    }
}

@Composable
private fun SharedGroupCard(
    group: SharedGroup,
    onOpen: () -> Unit,
    onInvite: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val memberCount = group.memberUids.size
    val memberLabel = if (memberCount == 1) "1 member" else "$memberCount members"

    ContraCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shared_group_card_${group.id}"),
        onClick = onOpen
    ) {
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
                        .clip(RoundedCornerShape(14.dp))
                        .background(tokens.contraContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Groups,
                        contentDescription = null,
                        tint = tokens.contraAccent
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${group.groupTypeEnum.displayName} • $memberLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FilledTonalButton(
                    onClick = onInvite,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("invite_group_btn_${group.id}")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Invite", maxLines = 1)
                }
            }

            if (!group.description.isNullOrBlank()) {
                Text(
                    text = group.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SemanticStatusPill(
                    label = "Code: ${group.inviteCode}",
                    tone = BadgeTone.CONTRA,
                    icon = Icons.Default.Key
                )
                Text(
                    text = "Tap to open expenses & settlements",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun ContactLedgerCard(
    summary: ContactContraSummary,
    onEditContact: () -> Unit,
    onInviteContact: () -> Unit,
    onAddIou: () -> Unit,
    onPayUpi: () -> Unit,
    onWhatsAppRemind: () -> Unit,
    onConfirmSettled: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val (statusLabel, tone, icon) = when {
        summary.isFullySettled -> Triple("Settled", BadgeTone.NEUTRAL, Icons.Default.CheckCircle)
        summary.awaitingConfirmationPaise > 0L -> Triple("Awaiting confirmation", BadgeTone.AWAITING, Icons.Default.Schedule)
        summary.netBalancePaise > 0L -> Triple("Credit / Varavu", BadgeTone.RECEIVABLE, Icons.Default.CheckCircle)
        summary.netBalancePaise < 0L -> Triple("Debit / Selavu", BadgeTone.OWED, Icons.Default.CurrencyRupee)
        else -> Triple("Contra Ready", BadgeTone.CONTRA, Icons.Default.CompareArrows)
    }

    ContraCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = summary.contact.name.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.contact.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOfNotNull(
                        summary.contact.phone?.takeIf { it.isNotBlank() },
                        summary.contact.upiId?.takeIf { it.isNotBlank() }
                    ).joinToString(" • ").ifBlank { "Tap edit to add +91 phone & UPI ID" }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onInviteContact,
                    modifier = Modifier.testTag("invite_contact_btn_${summary.contact.id}")
                ) {
                    Icon(Icons.Default.GroupAdd, contentDescription = "Invite ${summary.contact.name} to ContraPay or group")
                }
                IconButton(onClick = onEditContact) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit contact ${summary.contact.name}")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "They owe: ${ContraPaiseEngine.formatInr(summary.theyOweYouPaise)}  •  You owe: ${ContraPaiseEngine.formatInr(summary.youOweThemPaise)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Net: ${ContraPaiseEngine.formatInr(summary.netBalancePaise, includeSign = true)}",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = when {
                            summary.netBalancePaise > 0L -> tokens.receivableAccent
                            summary.netBalancePaise < 0L -> tokens.owedAccent
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
                SemanticStatusPill(label = statusLabel, tone = tone, icon = icon)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onAddIou,
                    modifier = Modifier.weight(1f).height(44.dp)
                ) {
                    Text("+ IOU", maxLines = 1)
                }
                if (summary.netBalancePaise < 0L) {
                    Button(
                        onClick = onPayUpi,
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Text("Pay UPI", maxLines = 1)
                    }
                } else if (summary.netBalancePaise > 0L) {
                    FilledTonalButton(
                        onClick = onWhatsAppRemind,
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remind", maxLines = 1)
                    }
                }
                if (!summary.isFullySettled) {
                    FilledTonalButton(
                        onClick = onConfirmSettled,
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Text("Confirm", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactEditorDialog(
    existing: ContraContact?,
    onDismiss: () -> Unit,
    onSave: (String, String?, String?, String?) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "+91 ") }
    var upiId by remember { mutableStateOf(existing?.upiId ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Contra Contact" else "Edit Contact") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("+91 Mobile Number (for WhatsApp)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = upiId,
                    onValueChange = { upiId = it },
                    label = { Text("UPI ID (e.g. arjun@okaxis)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank()) {
                        error = "Contact name is required"
                    } else {
                        val cleanedPhone = phone.trim().takeIf { it.any(Char::isDigit) && it != "+91" }
                        onSave(name.trim(), cleanedPhone, upiId.trim().takeIf { it.isNotEmpty() }, note.trim().takeIf { it.isNotEmpty() })
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun WhatsAppReminderPreviewDialog(
    contact: ContraContact,
    initialMessage: String,
    onDismiss: () -> Unit,
    onLaunchWhatsApp: (String) -> Unit
) {
    var message by remember { mutableStateOf(initialMessage) }
    val normalized = ContraPaiseEngine.normalizeIndianPhoneForWhatsApp(contact.phone)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("WhatsApp Reminder • ${contact.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (normalized != null) "Target: +$normalized (wa.me)" else "No valid +91 mobile saved — will use Android share chooser",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text("Editable Message Preview") },
                    minLines = 4,
                    maxLines = 7,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Sending marks balance as Awaiting confirmation until you explicitly confirm settlement.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = { onLaunchWhatsApp(message) }) {
                Text(if (normalized != null) "Open WhatsApp" else "Share Reminder")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ConfirmSettlementDialog(
    summary: ContactContraSummary,
    wallets: List<AccountWallet>,
    onDismiss: () -> Unit,
    onConfirm: (AccountWallet) -> Unit
) {
    var selectedWallet by remember { mutableStateOf(wallets.first()) }
    val directionText = if (summary.netBalancePaise >= 0L) {
        "Confirm you received ${ContraPaiseEngine.formatInr(summary.netBalancePaise)} from ${summary.contact.name}"
    } else {
        "Confirm you paid ${ContraPaiseEngine.formatInr(abs(summary.netBalancePaise))} to ${summary.contact.name}"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Confirm Verified Settlement") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(directionText, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "Select account wallet for the cashbook settlement entry:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                wallets.forEach { wallet ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.material3.RadioButton(
                            selected = selectedWallet.id == wallet.id,
                            onClick = { selectedWallet = wallet }
                        )
                        Text(wallet.name, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selectedWallet) }) {
                Text("Mark Settled")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
