package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CurrencyRupee
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.GroupExpense
import com.example.data.GroupExpenseKind
import com.example.data.LedgerCategory
import com.example.data.SettlementStatus
import com.example.data.SharedGroup
import com.example.domain.ContraPaiseEngine
import com.example.domain.GroupSettlementTransfer
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.ui.components.UpiPaymentGuideCard
import com.example.ui.components.categoryIcon
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.ui.theme.LocalContraThemeConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupDetailScreen(
    group: SharedGroup,
    expenses: List<GroupExpense>,
    currentUserId: String,
    currentUserName: String,
    onBack: () -> Unit,
    onSaveExpense: (
        existing: GroupExpense?,
        title: String,
        amountPaise: Long,
        category: LedgerCategory,
        paidByUid: String,
        participantUids: List<String>,
        note: String?
    ) -> Unit,
    onDeleteExpense: (expenseId: String) -> Unit,
    onRequestSettlement: (fromUid: String, toUid: String, amountPaise: Long, note: String?) -> Unit,
    onRecordConfirmedSettlement: (fromUid: String, toUid: String, amountPaise: Long, note: String?) -> Unit,
    onConfirmSettlementExpense: (expenseId: String) -> Unit,
    onArchiveSoloGroup: () -> Unit,
    onLeaveGroup: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val tokens = LocalContraSurfaceTokens.current
    val config = LocalContraThemeConfig.current
    val summary = remember(group, expenses) { ContraPaiseEngine.computeGroupContraSummary(group, expenses) }
    val pendingRequests = remember(expenses) {
        expenses.filter {
            it.expenseKindEnum == GroupExpenseKind.SETTLEMENT &&
                it.settlementStatusEnum == SettlementStatus.AWAITING_CONFIRMATION
        }
    }
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }

    var showInviteDialog by remember { mutableStateOf(false) }
    var showExpenseDialog by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<GroupExpense?>(null) }
    var showSettlementDialog by remember { mutableStateOf(false) }
    var prefilledTransfer by remember { mutableStateOf<GroupSettlementTransfer?>(null) }
    var showDeleteOrLeaveConfirm by remember { mutableStateOf(false) }

    val canDeleteGroup = group.memberUids.size == 1

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(group.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${group.groupTypeEnum.displayName} • ${group.memberUids.size} member(s) • Code ${group.inviteCode}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("group_detail_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Groups")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showInviteDialog = true },
                        modifier = Modifier.testTag("group_detail_invite_icon")
                    ) {
                        Icon(Icons.Default.GroupAdd, contentDescription = "Invite to group")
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Invite Code & Quick Actions Card
            item(key = "invite_bar") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "GROUP TOTAL SPENT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = ContraPaiseEngine.formatInr(summary.totalExpensePaise),
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = tokens.contraContainer,
                                onClick = {
                                    copyToClipboard(context, "ContraPay Group Invite Code", group.inviteCode)
                                    onShowMessage("Copied invite code ${group.inviteCode}")
                                },
                                modifier = Modifier.testTag("group_invite_code_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = group.inviteCode,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = tokens.contraAccent
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy invite code",
                                        tint = tokens.contraAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    editingExpense = null
                                    showExpenseDialog = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .testTag("add_group_expense_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Expense", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = {
                                    prefilledTransfer = null
                                    showSettlementDialog = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .testTag("request_group_settlement_button")
                            ) {
                                Icon(Icons.Default.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Settle Req", maxLines = 1)
                            }
                        }

                        OutlinedButton(
                            onClick = { showInviteDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .testTag("invite_members_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Invite Members via WhatsApp / Share Link")
                        }
                    }
                }
            }

            // 2. Members & Live Paise Net Balances
            item(key = "members_card") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Members & Net Balances (${group.memberUids.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                        group.memberUids.forEach { uid ->
                            val name = group.memberNames[uid] ?: "Member"
                            val upi = group.memberUpis[uid]
                            val netPaise = summary.netBalanceByUid[uid] ?: 0L
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = name.take(1).uppercase(),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (uid == currentUserId) "$name (You)" else name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = upi?.takeIf { it.isNotBlank() } ?: "No UPI ID added yet",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = ContraPaiseEngine.formatInr(netPaise, includeSign = true),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = when {
                                            netPaise > 0L -> tokens.receivableAccent
                                            netPaise < 0L -> tokens.owedAccent
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                    val statusText = when {
                                        netPaise > 0L -> "Gets back"
                                        netPaise < 0L -> "Owes"
                                        else -> "Settled"
                                    }
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Pending Settlement Requests (Awaiting Confirmation)
            if (pendingRequests.isNotEmpty()) {
                item(key = "pending_settlements_header") {
                    Text(
                        text = "Pending Settlement Requests (${pendingRequests.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                items(pendingRequests, key = { "pending_${it.id}" }) { req ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(tokens.cornerRadius),
                        color = tokens.awaitingContainer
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
                                    Text(req.title, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = req.note ?: "Awaiting confirmation",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = ContraPaiseEngine.formatInr(req.amountPaise),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = tokens.awaitingAccent
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onConfirmSettlementExpense(req.id) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .testTag("confirm_group_settlement_${req.id}")
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Confirm Settled")
                                }
                                OutlinedButton(
                                    onClick = { onDeleteExpense(req.id) },
                                    modifier = Modifier.height(42.dp)
                                ) {
                                    Text("Remove")
                                }
                            }
                        }
                    }
                }
            }

            // 4. Simplified Contra Net-Off Settlement Plan
            if (summary.simplifiedTransfers.isNotEmpty()) {
                item(key = "contra_plan_header") {
                    Text(
                        text = "Contra Net-Off Settlement Plan",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                if (summary.simplifiedTransfers.any { !it.toUpiId.isNullOrBlank() }) {
                    item(key = "group_upi_guide") {
                        UpiPaymentGuideCard(
                            isMerchantQr = false,
                            initiallyExpanded = false,
                            testTag = "group_upi_guide_card"
                        )
                    }
                }
                items(
                    summary.simplifiedTransfers,
                    key = { "tx_${it.fromUid}_${it.toUid}" }
                ) { tx ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(tokens.cornerRadius),
                        color = tokens.contraContainer
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${tx.fromName} owes ${tx.toName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = tokens.contraAccent,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = ContraPaiseEngine.formatInr(tx.amountPaise),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = tokens.contraAccent
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (!tx.toUpiId.isNullOrBlank()) {
                                    Button(
                                        onClick = {
                                            ContraPaiseEngine.buildUpiPaymentUri(
                                                payeeUpiId = tx.toUpiId,
                                                payeeName = tx.toName,
                                                amountPaise = tx.amountPaise,
                                                transactionNote = "${group.name} Contra Settle"
                                            ).onSuccess { uri ->
                                                // Strictly log as AWAITING_CONFIRMATION — never auto-settled!
                                                onRequestSettlement(
                                                    tx.fromUid,
                                                    tx.toUid,
                                                    tx.amountPaise,
                                                    "UPI payment launched — awaiting confirmation"
                                                )
                                                try {
                                                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                    context.startActivity(intent)
                                                } catch (_: Exception) {
                                                    onShowMessage("No UPI app detected. Settlement request logged as Awaiting confirmation.")
                                                }
                                            }.onFailure {
                                                onShowMessage(it.localizedMessage ?: "Invalid UPI ID")
                                            }
                                        },
                                        modifier = Modifier.weight(1f).height(42.dp)
                                    ) {
                                        Icon(Icons.Default.CurrencyRupee, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text("Pay UPI", maxLines = 1)
                                    }
                                }
                                FilledTonalButton(
                                    onClick = {
                                        prefilledTransfer = tx
                                        showSettlementDialog = true
                                    },
                                    modifier = Modifier.weight(1f).height(42.dp)
                                ) {
                                    Text("Settle Req", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val msg = ContraPaiseEngine.buildReminderDraft(
                                            persona = config.copyPersona,
                                            language = config.language,
                                            contactName = tx.fromName,
                                            theyOwePaise = tx.amountPaise,
                                            youOwePaise = 0L,
                                            contraOffsetPaise = 0L,
                                            netAmountPaise = tx.amountPaise,
                                            senderUpiId = tx.toUpiId
                                        ) + "\nGroup: ${group.name} (Code: ${group.inviteCode})"
                                        val waUri = ContraPaiseEngine.buildWhatsAppShareUri(null, msg)
                                        try {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, waUri).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                            )
                                        } catch (_: Exception) {
                                            shareTextIntent(context, msg, "Group Settlement Reminder")
                                        }
                                    },
                                    modifier = Modifier.height(42.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send WhatsApp reminder", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            // 5. All Group Expense & Settlement Logs (Any member can edit, modify, or delete!)
            item(key = "logs_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Group Expense & Settlement Logs",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "${expenses.size} logs • Tap to edit",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (expenses.isEmpty()) {
                item(key = "empty_group_logs") {
                    ContraCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("No Group Expenses Yet", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Add a shared expense or invite friends using code ${group.inviteCode}. All members can add, edit, modify, or delete expenses.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(expenses, key = { it.id }) { exp ->
                    val isSettlement = exp.expenseKindEnum == GroupExpenseKind.SETTLEMENT
                    val (badgeText, badgeTone, badgeIcon) = when {
                        isSettlement && exp.settlementStatusEnum == SettlementStatus.SETTLED ->
                            Triple("Settled", BadgeTone.RECEIVABLE, Icons.Default.CheckCircle)
                        isSettlement ->
                            Triple("Awaiting confirmation", BadgeTone.AWAITING, Icons.Default.Schedule)
                        else ->
                            Triple("Split ${exp.participantUids.size}", BadgeTone.CONTRA, Icons.Default.CompareArrows)
                    }
                    ContraCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("group_expense_row_${exp.id}"),
                        onClick = {
                            editingExpense = exp
                            showExpenseDialog = true
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isSettlement) tokens.contraContainer else MaterialTheme.colorScheme.primaryContainer
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isSettlement) Icons.Default.CompareArrows else categoryIcon(exp.categoryEnum),
                                    contentDescription = null,
                                    tint = if (isSettlement) tokens.contraAccent else MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = exp.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Paid by ${exp.paidByName} • ${dateFmt.format(Date(exp.expenseDateMillis))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!exp.note.isNullOrBlank()) {
                                    Text(
                                        text = exp.note,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = ContraPaiseEngine.formatInr(exp.amountPaise),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                                SemanticStatusPill(label = badgeText, tone = badgeTone, icon = badgeIcon)
                            }
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit expense",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 6. Group Governance Card (Delete only allowed when 1 member; logs preserved!)
            item(key = "group_governance") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Group Controls & Log Retention", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (canDeleteGroup) {
                                "You are the only member in this group. Deleting archives it from your active list while preserving all ${expenses.size} expense logs — anyone who rejoins with code ${group.inviteCode} can still see all logs."
                            } else {
                                "Delete Group is locked while ${group.memberUids.size} members are active (allowed only when 1 member remains). You can leave anytime — all logs stay preserved if you rejoin with code ${group.inviteCode}."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        if (canDeleteGroup) {
                            OutlinedButton(
                                onClick = { showDeleteOrLeaveConfirm = true },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .testTag("delete_solo_group_button")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Delete Group (Keep Logs for Rejoin)")
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showDeleteOrLeaveConfirm = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                        .testTag("leave_group_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Leave Group")
                                }
                                OutlinedButton(
                                    onClick = {},
                                    enabled = false,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                        .testTag("delete_group_disabled_button")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Delete (1 Only)")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showInviteDialog) {
        InviteShareDialog(
            inviterName = currentUserName,
            targetGroup = group,
            onDismiss = { showInviteDialog = false },
            onShowMessage = onShowMessage
        )
    }

    if (showExpenseDialog) {
        GroupExpenseEditorDialog(
            group = group,
            currentUserId = currentUserId,
            existing = editingExpense,
            onDismiss = {
                showExpenseDialog = false
                editingExpense = null
            },
            onSave = { title, paise, cat, paidBy, participants, note ->
                onSaveExpense(editingExpense, title, paise, cat, paidBy, participants, note)
                showExpenseDialog = false
                editingExpense = null
            },
            onDelete = { expenseId ->
                onDeleteExpense(expenseId)
                showExpenseDialog = false
                editingExpense = null
            }
        )
    }

    if (showSettlementDialog) {
        GroupSettlementRequestDialog(
            group = group,
            currentUserId = currentUserId,
            initialFromUid = prefilledTransfer?.fromUid,
            initialToUid = prefilledTransfer?.toUid,
            initialAmountPaise = prefilledTransfer?.amountPaise,
            onDismiss = {
                showSettlementDialog = false
                prefilledTransfer = null
            },
            onSubmitRequest = { fromUid, toUid, paise, note, confirmed ->
                if (confirmed) {
                    onRecordConfirmedSettlement(fromUid, toUid, paise, note)
                } else {
                    onRequestSettlement(fromUid, toUid, paise, note)
                }
                showSettlementDialog = false
                prefilledTransfer = null
            }
        )
    }

    if (showDeleteOrLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteOrLeaveConfirm = false },
            title = { Text(if (canDeleteGroup) "Delete Group?" else "Leave Group?") },
            text = {
                Text(
                    if (canDeleteGroup) {
                        "This removes '${group.name}' from your active list while preserving all ${expenses.size} logs. If you or any member rejoins later using code ${group.inviteCode}, every log will still be available."
                    } else {
                        "You will leave '${group.name}'. All ${expenses.size} logs remain intact for other members, and you can rejoin anytime using code ${group.inviteCode}."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteOrLeaveConfirm = false
                        if (canDeleteGroup) onArchiveSoloGroup() else onLeaveGroup()
                    }
                ) {
                    Text(if (canDeleteGroup) "Delete & Preserve Logs" else "Leave Group")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteOrLeaveConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
