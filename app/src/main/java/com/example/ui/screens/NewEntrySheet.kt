package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.AccountWallet
import com.example.data.ContraContact
import com.example.data.ContraDirection
import com.example.data.EntryType
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import com.example.data.MonthlyBudget
import com.example.data.SettlementStatus
import com.example.domain.ContraPaiseEngine
import com.example.domain.ScannedExpenseDraft
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.ui.theme.LocalContraThemeConfig

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewEntrySheet(
    existingEntry: LedgerEntry?,
    preselectedContact: ContraContact?,
    wallets: List<AccountWallet>,
    contacts: List<ContraContact>,
    activeBudgets: List<MonthlyBudget> = emptyList(),
    preselectedBudget: MonthlyBudget? = null,
    prefilledDraft: ScannedExpenseDraft? = null,
    onOpenScanner: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (
        existingId: String?,
        title: String,
        entryType: EntryType,
        amountPaise: Long,
        category: LedgerCategory,
        wallet: AccountWallet,
        contact: ContraContact?,
        contraDirection: ContraDirection,
        settlementStatus: SettlementStatus,
        note: String?,
        entryDateMillis: Long,
        budgetId: String?,
        budgetTitle: String?
    ) -> Unit,
    onDelete: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tokens = LocalContraSurfaceTokens.current
    val language = LocalContraThemeConfig.current.language
    val isLockedSettled = existingEntry?.settlementStatusEnum == SettlementStatus.SETTLED

    var amountText by remember(existingEntry?.id, prefilledDraft) {
        mutableStateOf(
            when {
                existingEntry != null ->
                    "${existingEntry.amountPaise / 100L}.${(existingEntry.amountPaise % 100L).toString().padStart(2, '0')}"
                prefilledDraft?.amountPaise != null ->
                    "${prefilledDraft.amountPaise / 100L}.${(prefilledDraft.amountPaise % 100L).toString().padStart(2, '0')}"
                else -> ""
            }
        )
    }
    var title by remember(existingEntry?.id, prefilledDraft) {
        mutableStateOf(existingEntry?.title ?: prefilledDraft?.title ?: "")
    }
    var entryType by remember(existingEntry?.id, prefilledDraft) {
        mutableStateOf(
            existingEntry?.entryTypeEnum ?: EntryType.DEBIT_SELAVU
        )
    }
    var category by remember(existingEntry?.id, prefilledDraft, preselectedBudget?.id) {
        mutableStateOf(
            existingEntry?.categoryEnum
                ?: preselectedBudget?.categoryEnum
                ?: prefilledDraft?.category
                ?: if (preselectedContact != null) LedgerCategory.CONTRA_IOU else LedgerCategory.GROCERIES
        )
    }
    var selectedBudget by remember(existingEntry?.id, preselectedBudget?.id, activeBudgets) {
        mutableStateOf(
            activeBudgets.firstOrNull { it.id == existingEntry?.budgetId } ?: preselectedBudget
        )
    }
    var selectedWallet by remember(existingEntry?.id, prefilledDraft, wallets) {
        mutableStateOf(
            wallets.firstOrNull { it.id == existingEntry?.walletId }
                ?: prefilledDraft?.let { draft ->
                    wallets.firstOrNull { it.walletTypeEnum == draft.preferredWalletType }
                }
                ?: wallets.firstOrNull()
        )
    }
    var selectedContact by remember(existingEntry?.id, preselectedContact) {
        mutableStateOf(
            contacts.firstOrNull { it.id == existingEntry?.contactId } ?: preselectedContact
        )
    }
    var contraDirection by remember(existingEntry?.id, preselectedContact) {
        mutableStateOf(
            existingEntry?.contraDirectionEnum
                ?: if (preselectedContact != null) ContraDirection.THEY_OWE_YOU else ContraDirection.NONE
        )
    }
    var note by remember(existingEntry?.id, prefilledDraft) {
        mutableStateOf(existingEntry?.note ?: prefilledDraft?.note ?: "")
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    val parsedPaise = ContraPaiseEngine.parseInrToPaise(amountText)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (existingEntry == null) "Record Cashbook Entry" else "Edit Ledger Entry",
                    style = MaterialTheme.typography.titleLarge
                )
                if (parsedPaise != null && parsedPaise > 0L) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = ContraPaiseEngine.formatInr(parsedPaise),
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (existingEntry == null && onOpenScanner != null) {
                FilledTonalButton(
                    onClick = onOpenScanner,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("entry_sheet_scan_button")
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (prefilledDraft != null) "Re-scan UPI QR or Receipt" else "Scan UPI QR or Receipt to Auto-Fill"
                    )
                }
            }

            if (isLockedSettled) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tokens.receivableContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = tokens.receivableAccent, modifier = Modifier.size(18.dp))
                        Text(
                            text = "This entry is verified as Settled and locked from edits to preserve double-entry integrity. You can still delete it if needed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.receivableAccent
                        )
                    }
                }
            }

            // Large top INR input
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                enabled = !isLockedSettled,
                label = { Text("Amount (INR • exact paise)") },
                prefix = {
                    Text(
                        "₹ ",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                },
                textStyle = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("entry_amount_input")
            )

            // Entry Type (Credit / Varavu, Debit / Selavu, Contra Offset)
            Text("Entry Type", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EntryType.entries.forEach { type ->
                    FilterChip(
                        selected = entryType == type,
                        onClick = {
                            if (!isLockedSettled) {
                                entryType = type
                                if (type == EntryType.CREDIT_VARAVU && category == LedgerCategory.GROCERIES) {
                                    category = LedgerCategory.SALARY_INCOME
                                } else if (type == EntryType.CONTRA_OFFSET) {
                                    category = LedgerCategory.CONTRA_IOU
                                    if (contraDirection == ContraDirection.NONE) {
                                        contraDirection = ContraDirection.THEY_OWE_YOU
                                    }
                                }
                            }
                        },
                        label = { Text(type.labelFor(language), maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                enabled = !isLockedSettled,
                label = { Text("Title / Description") },
                placeholder = { Text("e.g. Monthly Groceries, Split Dinner, Rent") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("entry_title_input")
            )

            // Categories
            Text("Category", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LedgerCategory.entries) { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { if (!isLockedSettled) category = cat },
                        label = { Text(cat.displayName) }
                    )
                }
            }

            // Account Wallets
            if (wallets.isNotEmpty()) {
                Text("Account Wallet", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(wallets, key = { it.id }) { wallet ->
                        FilterChip(
                            selected = selectedWallet?.id == wallet.id,
                            onClick = { if (!isLockedSettled) selectedWallet = wallet },
                            label = { Text(wallet.name) }
                        )
                    }
                }
            }

            // Optional Contra Contact & IOU Direction
            if (contacts.isNotEmpty()) {
                Text("Contra Contact (Optional)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedContact == null,
                            onClick = {
                                if (!isLockedSettled) {
                                    selectedContact = null
                                    contraDirection = ContraDirection.NONE
                                }
                            },
                            label = { Text("None") }
                        )
                    }
                    items(contacts, key = { it.id }) { contact ->
                        FilterChip(
                            selected = selectedContact?.id == contact.id,
                            onClick = {
                                if (!isLockedSettled) {
                                    selectedContact = contact
                                    if (contraDirection == ContraDirection.NONE) {
                                        contraDirection = ContraDirection.THEY_OWE_YOU
                                    }
                                }
                            },
                            label = { Text(contact.name) }
                        )
                    }
                }

                if (selectedContact != null) {
                    Text("Mutual IOU Direction", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(ContraDirection.THEY_OWE_YOU, ContraDirection.YOU_OWE_THEM).forEach { dir ->
                            FilterChip(
                                selected = contraDirection == dir,
                                onClick = { if (!isLockedSettled) contraDirection = dir },
                                label = { Text(dir.displayName, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Optional Budget / Occasion Tag (Marriage, Trip, Festival, Monthly, Weekly)
            if (entryType == EntryType.DEBIT_SELAVU && activeBudgets.isNotEmpty()) {
                Text(
                    text = "Link to Budget / Occasion (Optional)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedBudget == null,
                            onClick = { if (!isLockedSettled) selectedBudget = null },
                            label = { Text("Auto by Category") }
                        )
                    }
                    items(activeBudgets, key = { it.id }) { budget ->
                        val suffix = when (budget.budgetPeriodEnum) {
                            com.example.data.BudgetPeriod.OCCASION -> budget.occasionTypeEnum.displayName.substringBefore(" ")
                            com.example.data.BudgetPeriod.WEEKLY -> "Weekly"
                            com.example.data.BudgetPeriod.MONTHLY -> budget.monthKey
                        }
                        FilterChip(
                            selected = selectedBudget?.id == budget.id,
                            onClick = {
                                if (!isLockedSettled) {
                                    selectedBudget = budget
                                    category = budget.categoryEnum
                                }
                            },
                            label = { Text("${budget.displayTitle} ($suffix)") }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                enabled = !isLockedSettled,
                label = { Text("Note (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (errorText != null) {
                Text(errorText!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (existingEntry != null) {
                    OutlinedButton(
                        onClick = { onDelete(existingEntry.id) },
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("delete_entry_button")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete entry", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Delete")
                    }
                }
                if (!isLockedSettled) {
                    Button(
                        onClick = {
                            val wallet = selectedWallet
                            val paise = ContraPaiseEngine.parseInrToPaise(amountText)
                            when {
                                paise == null || paise <= 0L -> errorText = "Enter a valid INR amount greater than ₹0.00"
                                title.isBlank() -> errorText = "Enter an entry title"
                                wallet == null -> errorText = "Select an account wallet"
                                else -> {
                                    val status = existingEntry?.settlementStatusEnum ?: if (selectedContact != null && contraDirection != ContraDirection.NONE) {
                                        SettlementStatus.PAYMENT_REQUESTED
                                    } else {
                                        SettlementStatus.NONE
                                    }
                                    onSave(
                                        existingEntry?.id,
                                        title.trim(),
                                        entryType,
                                        paise,
                                        category,
                                        wallet,
                                        selectedContact,
                                        if (selectedContact != null) contraDirection else ContraDirection.NONE,
                                        status,
                                        note.trim().takeIf { it.isNotEmpty() },
                                        existingEntry?.entryDateMillis ?: System.currentTimeMillis(),
                                        if (entryType == EntryType.DEBIT_SELAVU) selectedBudget?.id else null,
                                        if (entryType == EntryType.DEBIT_SELAVU) selectedBudget?.displayTitle else null
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(tokens.cornerRadius),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("save_entry_button")
                    ) {
                        Text(if (existingEntry == null) "Save Entry" else "Update Entry", fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
