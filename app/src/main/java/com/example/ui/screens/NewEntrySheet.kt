package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.data.AccountWallet
import com.example.data.BudgetPeriod
import com.example.data.ContraContact
import com.example.data.ContraDirection
import com.example.data.EntryType
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import com.example.data.MonthlyBudget
import com.example.data.ReceiptAttachmentStore
import com.example.data.SettlementStatus
import com.example.data.StatementEntryMeta
import com.example.domain.ContraPaiseEngine
import com.example.domain.ExpenseItemNormalizer
import com.example.domain.ScannedExpenseDraft
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.ui.theme.LocalContraThemeConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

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
    defaultSelfName: String = "Self",
    customCategories: List<String> = emptyList(),
    onAddCustomCategory: ((String) -> Unit)? = null,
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
        budgetTitle: String?,
        spentByName: String?,
        receiptPath: String?
    ) -> Unit,
    onDelete: (String) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tokens = LocalContraSurfaceTokens.current
    val language = LocalContraThemeConfig.current.language
    // Only lock settled Contra/IOU entries; imported GPay/Bank statement entries and cashbook entries stay editable & deletable
    val isLockedSettled = existingEntry?.settlementStatusEnum == SettlementStatus.SETTLED &&
        !existingEntry.isImported &&
        existingEntry.contactId != null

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
    var title by remember(existingEntry?.id, prefilledDraft, preselectedBudget?.id) {
        mutableStateOf(
            existingEntry?.title
                ?: prefilledDraft?.title
                ?: preselectedBudget?.title?.takeIf { it.isNotBlank() }
                ?: ""
        )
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
    var customCategoryName by remember(existingEntry?.id) {
        mutableStateOf(existingEntry?.customCategoryName)
    }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var newCategoryDraft by remember { mutableStateOf("") }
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
    var spentByName by remember(existingEntry?.id, prefilledDraft) {
        mutableStateOf(existingEntry?.spentByName ?: "")
    }
    var receiptPath by remember(existingEntry?.id, prefilledDraft) {
        mutableStateOf(existingEntry?.receiptPath ?: prefilledDraft?.receiptPath)
    }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var showFullReceiptDialog by remember { mutableStateOf(false) }
    var note by remember(existingEntry?.id, prefilledDraft) {
        mutableStateOf(existingEntry?.cleanUserNote ?: prefilledDraft?.note ?: "")
    }
    var entryDateMillis by remember(existingEntry?.id, prefilledDraft, preselectedBudget?.id) {
        val defaultMillis = when {
            existingEntry != null -> existingEntry.entryDateMillis
            preselectedBudget != null &&
                preselectedBudget.budgetPeriodEnum == com.example.data.BudgetPeriod.MONTHLY &&
                preselectedBudget.monthKey.isNotBlank() -> {
                val nowMonth = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
                if (preselectedBudget.monthKey == nowMonth) {
                    System.currentTimeMillis()
                } else {
                    val parsed = runCatching {
                        SimpleDateFormat("yyyy-MM", Locale.US).parse(preselectedBudget.monthKey)
                    }.getOrNull()
                    if (parsed != null) {
                        Calendar.getInstance().apply {
                            time = parsed
                            val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
                            set(Calendar.DAY_OF_MONTH, (preselectedBudget.dueDayOfMonth ?: 1).coerceIn(1, maxDay))
                            set(Calendar.HOUR_OF_DAY, 12)
                            set(Calendar.MINUTE, 0)
                        }.timeInMillis
                    } else {
                        System.currentTimeMillis()
                    }
                }
            }
            else -> System.currentTimeMillis()
        }
        mutableLongStateOf(defaultMillis)
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val dateDisplayFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale("en", "IN")) }
    val timeDisplayFmt = remember { SimpleDateFormat("hh:mm a", Locale("en", "IN")) }
    val parsedPaise = ContraPaiseEngine.parseInrToPaise(amountText)
    val autoGroupedItem = remember(title, category) {
        if (title.isBlank()) null else ExpenseItemNormalizer.normalizeItemName(title, category)
    }

    // Quick person chips for per-person budget spending tracking
    val personPresets = remember(defaultSelfName, contacts) {
        val selfLabel = defaultSelfName.trim().substringBefore(" ").ifBlank { "Self" }
        buildList {
            add(selfLabel)
            if (!selfLabel.equals("Self", ignoreCase = true)) add("Self")
            add("Spouse")
            add("Mom")
            add("Dad")
            add("Kids")
            contacts.take(6).forEach { c ->
                val short = c.name.trim()
                if (short.isNotEmpty() && none { it.equals(short, ignoreCase = true) }) {
                    add(short)
                }
            }
        }
    }

    // Zero-permission Android Photo Picker for attaching bill photo
    val billPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val saved = ReceiptAttachmentStore.saveFromUri(context, uri)
            if (saved != null) {
                receiptPath = saved
            } else {
                errorText = "Could not attach selected bill photo"
            }
        }
    }

    // Camera capture for attaching paper bill photo
    val takeBillPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        if (success && file != null && file.exists()) {
            val saved = ReceiptAttachmentStore.saveFromFile(context, file)
            runCatching { file.delete() }
            if (saved != null) {
                receiptPath = saved
            } else {
                errorText = "Could not save captured bill photo"
            }
        } else {
            runCatching { file?.delete() }
        }
        pendingCameraFile = null
    }

    val launchCameraCapture = {
        val (uri, file) = ReceiptAttachmentStore.createTempCameraCapture(context)
        pendingCameraFile = file
        takeBillPhotoLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            errorText = "Camera permission needed to snap bill photos, or use Pick Photo."
        }
    }

    val receiptThumbnail = remember(receiptPath) {
        ReceiptAttachmentStore.loadBitmap(receiptPath, maxDimension = 540)
    }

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
                        .height(48.dp)
                        .testTag("entry_sheet_scan_button")
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (prefilledDraft != null) "Re-scan UPI QR or Bill Receipt" else "Scan UPI QR or Bill to Auto-Fill & Attach"
                    )
                }
            }

            if (existingEntry?.importSourceLabel != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("entry_import_source_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.AccountBalance,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${existingEntry.importSourceLabel} • Editable & deletable",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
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
                            text = "This entry is verified as Settled and locked from edits to preserve double-entry integrity. You can still view its attached bill or delete it.",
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
                placeholder = { Text("e.g. Chicken 1 kg, Veg, Amazon Order, Split Dinner") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("entry_title_input")
            )

            if (autoGroupedItem != null && entryType == EntryType.DEBIT_SELAVU) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Label,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Auto-grouped item category: $autoGroupedItem",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Editable Date & Time Selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Date & Time",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!isLockedSettled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(
                                onClick = { entryDateMillis = System.currentTimeMillis() },
                                modifier = Modifier.testTag("entry_date_now_chip")
                            ) {
                                Text("Now", style = MaterialTheme.typography.labelMedium)
                            }
                            TextButton(
                                onClick = {
                                    val cal = Calendar.getInstance().apply {
                                        timeInMillis = System.currentTimeMillis()
                                        add(Calendar.DAY_OF_YEAR, -1)
                                    }
                                    entryDateMillis = cal.timeInMillis
                                },
                                modifier = Modifier.testTag("entry_date_yesterday_chip")
                            ) {
                                Text("Yesterday", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { if (!isLockedSettled) showDatePicker = true },
                        enabled = !isLockedSettled,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.15f)
                            .height(48.dp)
                            .testTag("entry_pick_date_button")
                    ) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = dateDisplayFmt.format(Date(entryDateMillis)),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = { if (!isLockedSettled) showTimePicker = true },
                        enabled = !isLockedSettled,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("entry_pick_time_button")
                    ) {
                        Icon(Icons.Default.AccessTime, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = timeDisplayFmt.format(Date(entryDateMillis)),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                }
            }

            // Categories (built-in + custom + add option)
            Text("Category", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val allCustomCategories = remember(customCategories, customCategoryName) {
                buildList {
                    addAll(customCategories)
                    val cur = customCategoryName?.trim()
                    if (!cur.isNullOrEmpty() && none { it.equals(cur, ignoreCase = true) }) {
                        add(cur)
                    }
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LedgerCategory.entries) { cat ->
                    FilterChip(
                        selected = customCategoryName == null && category == cat,
                        onClick = {
                            if (!isLockedSettled) {
                                category = cat
                                customCategoryName = null
                            }
                        },
                        label = { Text(cat.displayName) }
                    )
                }
                items(allCustomCategories, key = { "custom_$it" }) { customName ->
                    FilterChip(
                        selected = customCategoryName.equals(customName, ignoreCase = true),
                        onClick = {
                            if (!isLockedSettled) {
                                category = LedgerCategory.OTHER
                                customCategoryName = customName
                            }
                        },
                        label = { Text(customName) },
                        modifier = Modifier.testTag("entry_custom_cat_$customName")
                    )
                }
                if (!isLockedSettled && onAddCustomCategory != null) {
                    item(key = "add_custom_category_chip") {
                        FilterChip(
                            selected = false,
                            onClick = {
                                newCategoryDraft = ""
                                showAddCategoryDialog = true
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("Add Category") },
                            modifier = Modifier.testTag("entry_add_custom_category_chip")
                        )
                    }
                }
            }

            // Spent By (Person in Budget / Household) for who spent more or less analytics
            if (entryType == EntryType.DEBIT_SELAVU) {
                Text(
                    text = "Spent By (Person in Budget)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(personPresets) { person ->
                        FilterChip(
                            selected = spentByName.equals(person, ignoreCase = true),
                            onClick = {
                                if (!isLockedSettled) {
                                    spentByName = if (spentByName.equals(person, ignoreCase = true)) "" else person
                                }
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(person) }
                        )
                    }
                }
                OutlinedTextField(
                    value = spentByName,
                    onValueChange = { spentByName = it.take(60) },
                    enabled = !isLockedSettled,
                    label = { Text("Person Name (for Who Spent More / Less)") },
                    placeholder = { Text("Leave blank for Self, or type e.g. Priya, Arjun, Mom") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("entry_spent_by_input")
                )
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
                            BudgetPeriod.OCCASION -> budget.occasionTypeEnum.displayName.substringBefore(" ")
                            BudgetPeriod.WEEKLY -> "Weekly"
                            BudgetPeriod.MONTHLY -> budget.monthKey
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

            // Attach Bill / Receipt Photo Section
            Text(
                text = "Bill / Receipt Attachment (Optional)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, tokens.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (receiptThumbnail != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Image(
                                bitmap = receiptThumbnail.asImageBitmap(),
                                contentDescription = "Attached bill receipt preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showFullReceiptDialog = true }
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Receipt,
                                        contentDescription = null,
                                        tint = tokens.receivableAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Bill Receipt Attached",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = tokens.receivableAccent
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(
                                        onClick = { showFullReceiptDialog = true },
                                        modifier = Modifier.testTag("view_attached_bill_button")
                                    ) {
                                        Text("View Bill")
                                    }
                                    if (!isLockedSettled) {
                                        TextButton(
                                            onClick = { receiptPath = null },
                                            modifier = Modifier.testTag("remove_attached_bill_button")
                                        ) {
                                            Text("Remove", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    } else if (!receiptPath.isNullOrBlank()) {
                        Text(
                            text = "Bill was attached on another device (local photo file not on this device).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (!isLockedSettled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        launchCameraCapture()
                                    } else {
                                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("attach_bill_camera_button")
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Snap Bill", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    billPhotoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("attach_bill_gallery_button")
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pick Photo", maxLines = 1)
                            }
                        }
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
                                        StatementEntryMeta.formatTaggedNote(
                                            importSourceLabel = existingEntry?.importSourceLabel,
                                            customCategoryName = customCategoryName,
                                            bodyNote = note
                                        ),
                                        entryDateMillis,
                                        if (entryType == EntryType.DEBIT_SELAVU) selectedBudget?.id else null,
                                        if (entryType == EntryType.DEBIT_SELAVU) selectedBudget?.displayTitle else null,
                                        if (entryType == EntryType.DEBIT_SELAVU) spentByName.trim().takeIf { it.isNotEmpty() } else null,
                                        receiptPath?.takeIf { it.isNotBlank() }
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

    if (showDatePicker) {
        val localCal = remember(entryDateMillis) {
            Calendar.getInstance().apply { timeInMillis = entryDateMillis }
        }
        val initialUtcMillis = remember(entryDateMillis) {
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(
                    localCal.get(Calendar.YEAR),
                    localCal.get(Calendar.MONTH),
                    localCal.get(Calendar.DAY_OF_MONTH)
                )
            }.timeInMillis
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedUtc = datePickerState.selectedDateMillis
                        if (selectedUtc != null) {
                            val utcPicked = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = selectedUtc
                            }
                            val merged = Calendar.getInstance().apply {
                                timeInMillis = entryDateMillis
                                set(Calendar.YEAR, utcPicked.get(Calendar.YEAR))
                                set(Calendar.MONTH, utcPicked.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, utcPicked.get(Calendar.DAY_OF_MONTH))
                            }
                            entryDateMillis = merged.timeInMillis
                        }
                        showDatePicker = false
                    },
                    modifier = Modifier.testTag("confirm_entry_date_button")
                ) {
                    Text("Set Date")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        val localCal = remember(entryDateMillis) {
            Calendar.getInstance().apply { timeInMillis = entryDateMillis }
        }
        val timePickerState = rememberTimePickerState(
            initialHour = localCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = localCal.get(Calendar.MINUTE),
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Select Time") },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TimePicker(state = timePickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val merged = Calendar.getInstance().apply {
                            timeInMillis = entryDateMillis
                            set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                            set(Calendar.MINUTE, timePickerState.minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        entryDateMillis = merged.timeInMillis
                        showTimePicker = false
                    },
                    modifier = Modifier.testTag("confirm_entry_time_button")
                ) {
                    Text("Set Time")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            }
        )
    }

    if (showFullReceiptDialog && receiptPath != null) {
        val fullBmp = remember(receiptPath) {
            ReceiptAttachmentStore.loadBitmap(receiptPath, maxDimension = 1600)
        }
        Dialog(
            onDismissRequest = { showFullReceiptDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .padding(16.dp)
            ) {
                if (fullBmp != null) {
                    Image(
                        bitmap = fullBmp.asImageBitmap(),
                        contentDescription = "Full bill receipt photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 56.dp)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { showFullReceiptDialog = false },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close bill viewer", tint = Color.White)
                    }
                    Text(
                        text = title.ifBlank { "Attached Bill" },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    IconButton(
                        onClick = {
                            ReceiptAttachmentStore.shareReceipt(
                                context = context,
                                path = receiptPath,
                                title = title.ifBlank { "Expense" }
                            )
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share bill receipt", tint = Color.White)
                    }
                }
            }
        }
    }

    if (showAddCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showAddCategoryDialog = false },
            title = { Text("Add Custom Category") },
            text = {
                OutlinedTextField(
                    value = newCategoryDraft,
                    onValueChange = { newCategoryDraft = it.take(32) },
                    label = { Text("Category Name") },
                    placeholder = { Text("e.g. Medical, Kids School, Pet Care") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("entry_new_category_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cleaned = newCategoryDraft.trim().replace(Regex("""\s+"""), " ")
                            .replace("[", "").replace("]", "").take(32)
                        if (cleaned.length >= 2) {
                            onAddCustomCategory?.invoke(cleaned)
                            category = LedgerCategory.OTHER
                            customCategoryName = cleaned
                            showAddCategoryDialog = false
                        }
                    },
                    enabled = newCategoryDraft.trim().length >= 2,
                    modifier = Modifier.testTag("entry_confirm_new_category_btn")
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCategoryDialog = false }) { Text("Cancel") }
            }
        )
    }
}
