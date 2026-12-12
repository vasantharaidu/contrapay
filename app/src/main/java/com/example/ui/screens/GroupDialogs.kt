package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.GroupExpense
import com.example.data.GroupType
import com.example.data.LedgerCategory
import com.example.data.SharedGroup
import com.example.domain.ContraPaiseEngine
import com.example.ui.theme.LocalContraThemeConfig

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateGroupDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, type: GroupType, description: String?) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(GroupType.HOUSEHOLD) }
    var description by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Shared Group") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("Group Name (e.g. Chennai Flatmates)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("create_group_name_input")
                )
                Text("Group Type", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    GroupType.entries.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
                            label = { Text(type.displayName) }
                        )
                    }
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "A unique 6-character Invite Code is generated automatically so friends & family can join anytime and view all logs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        error = "Enter a group name"
                    } else {
                        onCreate(name.trim(), selectedType, description.trim().takeIf { it.isNotEmpty() })
                    }
                },
                modifier = Modifier.testTag("confirm_create_group_button")
            ) {
                Text("Create & Get Invite Code")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun JoinGroupDialog(
    initialCode: String = "",
    onDismiss: () -> Unit,
    onJoin: (inviteCode: String) -> Unit
) {
    var code by remember { mutableStateOf(initialCode) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Join Group via Invite Code") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter the 6-character invite code shared with you. You will immediately sync all current and historical group expense logs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = {
                        code = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(12)
                        error = null
                    },
                    label = { Text("Invite Code (e.g. CP7K9M)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth().testTag("join_group_code_input")
                )
                if (error != null) {
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (code.length < 6) {
                        error = "Enter at least a 6-character invite code"
                    } else {
                        onJoin(code)
                    }
                },
                modifier = Modifier.testTag("confirm_join_group_button")
            ) {
                Text("Join Group")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InviteShareDialog(
    inviterName: String,
    targetGroup: SharedGroup?,
    availableGroups: List<SharedGroup> = emptyList(),
    initialPhone: String? = null,
    onDismiss: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val language = LocalContraThemeConfig.current.language

    var selectedGroup by remember { mutableStateOf(targetGroup) }
    var phone by remember { mutableStateOf(initialPhone ?: "") }
    var message by remember(selectedGroup, language) {
        mutableStateOf(
            ContraPaiseEngine.buildAppInviteMessage(
                inviterName = inviterName,
                optionalGroup = selectedGroup,
                language = language
            )
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (selectedGroup != null) "Invite to ${selectedGroup!!.name}" else "Invite to ContraPay"
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (targetGroup == null && availableGroups.isNotEmpty()) {
                    Text("Include a Group Invite Code (optional)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = selectedGroup == null,
                            onClick = { selectedGroup = null },
                            label = { Text("App Only") }
                        )
                        availableGroups.forEach { grp ->
                            FilterChip(
                                selected = selectedGroup?.id == grp.id,
                                onClick = { selectedGroup = grp },
                                label = { Text("${grp.name} (${grp.inviteCode})") }
                            )
                        }
                    }
                }

                selectedGroup?.let { grp ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "GROUP INVITE CODE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = grp.inviteCode,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    copyToClipboard(context, "ContraPay Invite Code", grp.inviteCode)
                                    onShowMessage("Copied invite code ${grp.inviteCode}")
                                },
                                modifier = Modifier.testTag("copy_invite_code_button")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("+91 Mobile (optional for direct WhatsApp)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text("Editable Invite Message") },
                    minLines = 4,
                    maxLines = 7,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val waUri = ContraPaiseEngine.buildWhatsAppShareUri(phone.takeIf { it.isNotBlank() }, message)
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, waUri).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) {
                                shareTextIntent(context, message, "Invite to ContraPay")
                            }
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f).height(46.dp).testTag("send_whatsapp_invite_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("WhatsApp", maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = {
                            shareTextIntent(context, message, "Invite to ContraPay")
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f).height(46.dp).testTag("native_share_invite_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share", maxLines = 1)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupExpenseEditorDialog(
    group: SharedGroup,
    currentUserId: String,
    existing: GroupExpense?,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        amountPaise: Long,
        category: LedgerCategory,
        paidByUid: String,
        participantUids: List<String>,
        note: String?
    ) -> Unit,
    onDelete: ((String) -> Unit)? = null
) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var amountStr by remember {
        mutableStateOf(
            if (existing != null) {
                "${existing.amountPaise / 100L}.${(existing.amountPaise % 100L).toString().padStart(2, '0')}"
            } else {
                ""
            }
        )
    }
    var selectedCategory by remember { mutableStateOf(existing?.categoryEnum ?: LedgerCategory.GROCERIES) }
    var paidByUid by remember {
        mutableStateOf(
            existing?.paidByUid?.takeIf { it in group.memberUids }
                ?: currentUserId.takeIf { it in group.memberUids }
                ?: group.memberUids.firstOrNull().orEmpty()
        )
    }
    var selectedParticipants by remember {
        mutableStateOf(
            existing?.participantUids?.filter { it in group.memberUids }?.toSet()
                ?.takeIf { it.isNotEmpty() }
                ?: group.memberUids.toSet()
        )
    }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    val parsedPaise = ContraPaiseEngine.parseInrToPaise(amountStr) ?: 0L
    val splitPreview = if (parsedPaise > 0L && selectedParticipants.isNotEmpty()) {
        val perHead = parsedPaise / selectedParticipants.size.toLong()
        "Equal split: ~${ContraPaiseEngine.formatInr(perHead)} × ${selectedParticipants.size} member(s)"
    } else {
        "Select participants for exact Long paise equal split"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (existing == null) "Add Group Expense" else "Edit Group Expense")
                if (existing != null && onDelete != null) {
                    IconButton(
                        onClick = { onDelete(existing.id) },
                        modifier = Modifier.testTag("delete_group_expense_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete group expense",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; error = null },
                    label = { Text("Expense Title (e.g. Groceries, EB Bill)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("group_expense_title_input")
                )
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it; error = null },
                    label = { Text("Amount (INR)") },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("group_expense_amount_input")
                )

                Text("Category", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LedgerCategory.entries.filter { it != LedgerCategory.SALARY_INCOME }.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.displayName) }
                        )
                    }
                }

                Text("Paid By", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    group.memberUids.forEach { uid ->
                        val memberName = group.memberNames[uid] ?: "Member"
                        val label = if (uid == currentUserId) "$memberName (You)" else memberName
                        FilterChip(
                            selected = paidByUid == uid,
                            onClick = { paidByUid = uid },
                            label = { Text(label) }
                        )
                    }
                }

                Text("Split Between", style = MaterialTheme.typography.labelMedium)
                Text(
                    text = splitPreview,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary
                )
                group.memberUids.forEach { uid ->
                    val memberName = group.memberNames[uid] ?: "Member"
                    val checked = uid in selectedParticipants
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selectedParticipants = if (isChecked) {
                                    selectedParticipants + uid
                                } else {
                                    selectedParticipants - uid
                                }
                            }
                        )
                        Text(
                            text = if (uid == currentUserId) "$memberName (You)" else memberName,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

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
                    val paise = ContraPaiseEngine.parseInrToPaise(amountStr)
                    when {
                        title.isBlank() -> error = "Enter an expense title"
                        paise == null || paise <= 0L -> error = "Enter a valid positive INR amount"
                        selectedParticipants.isEmpty() -> error = "Select at least 1 member to split with"
                        else -> onSave(
                            title.trim(),
                            paise,
                            selectedCategory,
                            paidByUid,
                            selectedParticipants.toList(),
                            note.trim().takeIf { it.isNotEmpty() }
                        )
                    }
                },
                modifier = Modifier.testTag("save_group_expense_button")
            ) {
                Text(if (existing == null) "Add Expense" else "Update Expense")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupSettlementRequestDialog(
    group: SharedGroup,
    currentUserId: String,
    initialFromUid: String? = null,
    initialToUid: String? = null,
    initialAmountPaise: Long? = null,
    onDismiss: () -> Unit,
    onSubmitRequest: (fromUid: String, toUid: String, amountPaise: Long, note: String?, markConfirmedImmediately: Boolean) -> Unit
) {
    val members = group.memberUids
    var fromUid by remember {
        mutableStateOf(
            initialFromUid?.takeIf { it in members }
                ?: currentUserId.takeIf { it in members }
                ?: members.firstOrNull().orEmpty()
        )
    }
    var toUid by remember {
        mutableStateOf(
            initialToUid?.takeIf { it in members && it != fromUid }
                ?: members.firstOrNull { it != fromUid }
                ?: members.firstOrNull().orEmpty()
        )
    }
    var amountStr by remember {
        mutableStateOf(
            if (initialAmountPaise != null && initialAmountPaise > 0L) {
                "${initialAmountPaise / 100L}.${(initialAmountPaise % 100L).toString().padStart(2, '0')}"
            } else {
                ""
            }
        )
    }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Group Settlement Request") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (members.size < 2) {
                    Text(
                        text = "Invite at least one more member to request or confirm a settlement between group members.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text("Payer (Who Pays)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        members.forEach { uid ->
                            val name = group.memberNames[uid] ?: "Member"
                            FilterChip(
                                selected = fromUid == uid,
                                onClick = {
                                    fromUid = uid
                                    if (toUid == uid) {
                                        toUid = members.firstOrNull { it != uid } ?: uid
                                    }
                                },
                                label = { Text(if (uid == currentUserId) "$name (You)" else name) }
                            )
                        }
                    }

                    Text("Receiver (Who Receives)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        members.filter { it != fromUid }.forEach { uid ->
                            val name = group.memberNames[uid] ?: "Member"
                            FilterChip(
                                selected = toUid == uid,
                                onClick = { toUid = uid },
                                label = { Text(if (uid == currentUserId) "$name (You)" else name) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it; error = null },
                        label = { Text("Settlement Amount (INR)") },
                        prefix = { Text("₹") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().testTag("settlement_request_amount_input")
                    )

                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Note (e.g. Sent via GPay / Cash)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Settlement requests stay 'Awaiting confirmation' until confirmed Settled.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (error != null) {
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            if (members.size >= 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val paise = ContraPaiseEngine.parseInrToPaise(amountStr)
                            if (paise == null || paise <= 0L) {
                                error = "Enter a valid positive INR amount"
                            } else if (fromUid == toUid) {
                                error = "Select two different members"
                            } else {
                                onSubmitRequest(fromUid, toUid, paise, note.trim().takeIf { it.isNotEmpty() }, true)
                            }
                        }
                    ) {
                        Text("Mark Settled")
                    }
                    Button(
                        onClick = {
                            val paise = ContraPaiseEngine.parseInrToPaise(amountStr)
                            if (paise == null || paise <= 0L) {
                                error = "Enter a valid positive INR amount"
                            } else if (fromUid == toUid) {
                                error = "Select two different members"
                            } else {
                                onSubmitRequest(fromUid, toUid, paise, note.trim().takeIf { it.isNotEmpty() }, false)
                            }
                        },
                        modifier = Modifier.testTag("submit_settlement_request_button")
                    ) {
                        Text("Send Request")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

internal fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

internal fun shareTextIntent(context: Context, text: String, chooserTitle: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}
