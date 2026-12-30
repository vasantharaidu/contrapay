package com.example.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AccountWallet
import com.example.data.BudgetReminderHelper
import com.example.data.EntryType
import com.example.data.LedgerEntry
import com.example.data.StatementExporter
import com.example.data.WalletType
import com.example.domain.ContraPaiseEngine
import com.example.domain.WalletBalanceSummary
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.LedgerEntryRow
import com.example.ui.components.SemanticStatusPill
import com.example.ui.components.localizedContraSettleLabel
import com.example.ui.components.localizedHeroTitle
import com.example.ui.components.localizedPayablesLabel
import com.example.ui.components.localizedReceivablesLabel
import com.example.ui.components.localizedRecordEntryLabel
import com.example.ui.components.walletIcon
import com.example.ui.theme.ContraLayoutMode
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.ui.theme.LocalContraThemeConfig
import com.example.viewmodel.ContraDashboardData

@Composable
fun LedgerHomeScreen(
    data: ContraDashboardData,
    carryForwardEnabled: Boolean = false,
    onToggleCarryForward: (Boolean) -> Unit = {},
    onRecordEntry: () -> Unit,
    onContraSettle: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenStatementReader: () -> Unit = {},
    onOpenCharts: () -> Unit,
    onOpenBudgets: () -> Unit,
    onOpenFaq: () -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenGroups: () -> Unit,
    onOpenInvite: () -> Unit,
    onEditEntry: (LedgerEntry) -> Unit,
    onSaveWallet: (walletId: String?, name: String, type: WalletType, openingBalancePaise: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val config = LocalContraThemeConfig.current
    val tokens = LocalContraSurfaceTokens.current
    val layout = config.effectiveLayout
    val displayName = data.profile?.displayName?.ifBlank { "Account Holder" } ?: "Account Holder"

    val monthlySummary = remember(data, carryForwardEnabled) {
        StatementExporter.computePeriodBalances(
            data = data,
            monthKey = data.currentMonthKey,
            carryForwardPreviousClosing = carryForwardEnabled
        )
    }
    val dueReminders = remember(data.budgets, data.bills, data.currentMonthKey) {
        BudgetReminderHelper.computeDueReminders(data.budgets, data.bills, data.currentMonthKey)
    }

    var editingWallet by remember { mutableStateOf<AccountWallet?>(null) }
    var showAddWalletDialog by remember { mutableStateOf(false) }
    var entrySourceFilter by remember { mutableStateOf(0) } // 0 = All, 1 = Manual, 2 = Imported

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top Greeting + Profile Avatar Shortcut
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ContraPay Home",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Vanakkam, ${displayName.substringBefore(" ")}",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenCharts)
                            .testTag("home_charts_shortcut")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.BarChart,
                                contentDescription = "Open Spending Charts and Trends",
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenScanner)
                            .testTag("home_scan_shortcut")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = "Scan UPI QR or Receipt to record expense",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenProfile)
                            .testTag("home_profile_shortcut")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = "Open Profile and Theme Studio",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Net Position Hero Card — adapts visually across the 5 Structural Layouts!
        item(key = "hero") {
            when (layout) {
                ContraLayoutMode.COMPACT_LEDGER -> CompactNetPositionBar(
                    data = data,
                    onRecordEntry = onRecordEntry,
                    onContraSettle = onContraSettle
                )
                ContraLayoutMode.CHART_DASHBOARD -> ChartDashboardHeroCard(
                    data = data,
                    onRecordEntry = onRecordEntry,
                    onContraSettle = onContraSettle
                )
                ContraLayoutMode.SWIPE_DECK_RADIAL -> SwipeRadialHeroCard(
                    data = data,
                    onRecordEntry = onRecordEntry,
                    onContraSettle = onContraSettle
                )
                ContraLayoutMode.COLLAPSING_HERO -> CollapsingEditorialHeroCard(
                    data = data,
                    onRecordEntry = onRecordEntry,
                    onContraSettle = onContraSettle
                )
                ContraLayoutMode.BENTO_GRID -> BentoNetPositionHeroCard(
                    data = data,
                    onRecordEntry = onRecordEntry,
                    onContraSettle = onContraSettle
                )
            }
        }

        // Due Payment Reminders Strip (only visible when any budgeted item or bill is due soon/overdue)
        if (dueReminders.isNotEmpty()) {
            item(key = "home_due_reminders_strip") {
                val firstDue = dueReminders.first()
                ContraCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_due_reminders_banner"),
                    onClick = onOpenBudgets
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (firstDue.isOverdue) tokens.owedContainer else tokens.awaitingContainer
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = if (firstDue.isOverdue) tokens.owedAccent else tokens.awaitingAccent
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (dueReminders.size == 1) {
                                    "Reminder: ${firstDue.title}"
                                } else {
                                    "${dueReminders.size} Budgeted Payments Due Soon"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${firstDue.scheduleText} • ${ContraPaiseEngine.formatInr(firstDue.amountPaise)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SemanticStatusPill(
                            label = if (firstDue.isOverdue) "Overdue" else "Due Soon",
                            tone = if (firstDue.isOverdue) BadgeTone.OWED else BadgeTone.AWAITING
                        )
                    }
                }
            }
        }

        // Monthly Balance & Optional Last Month Closing Balance Carry-Forward Card
        item(key = "home_monthly_carry_forward_card") {
            val thisMonthNet = monthlySummary.periodCreditsPaise - monthlySummary.periodDebitsPaise
            ContraCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_carry_forward_card")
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Month Summary (${data.currentMonthKey})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (carryForwardEnabled) {
                                    "Includes carried-forward closing balance"
                                } else {
                                    "Fresh month view (carry-forward optional)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        SemanticStatusPill(
                            label = if (carryForwardEnabled) "Carried Forward" else "Fresh Month",
                            tone = if (carryForwardEnabled) BadgeTone.CONTRA else BadgeTone.NEUTRAL
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Opening",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = ContraPaiseEngine.formatInr(monthlySummary.openingBalancePaise),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Month Net",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = ContraPaiseEngine.formatInr(thisMonthNet, includeSign = true),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = if (thisMonthNet >= 0L) tokens.receivableAccent else tokens.owedAccent
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Closing",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = ContraPaiseEngine.formatInr(monthlySummary.closingBalancePaise),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = if (monthlySummary.closingBalancePaise >= 0L) MaterialTheme.colorScheme.primary else tokens.owedAccent
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Carry forward last month's closing",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Prior closing: ${ContraPaiseEngine.formatInr(monthlySummary.previousMonthClosingPaise)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = carryForwardEnabled,
                                onCheckedChange = onToggleCarryForward,
                                modifier = Modifier.testTag("home_carry_forward_switch")
                            )
                        }
                    }
                }
            }
        }

        // App Home Quick Actions Hub (1-Tap access to Charts, Scan Bill, Budgets, FAQ & Feedback)
        item(key = "home_quick_hub") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HomeQuickActionTile(
                        icon = Icons.Default.BarChart,
                        title = "Charts & Trends",
                        subtitle = "Monthly, Yearly & Person",
                        onClick = onOpenCharts,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_quick_charts")
                    )
                    HomeQuickActionTile(
                        icon = Icons.Default.QrCodeScanner,
                        title = "Scan & Attach",
                        subtitle = "Bill OCR & UPI QR",
                        onClick = onOpenScanner,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_quick_scan")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HomeQuickActionTile(
                        icon = Icons.Default.CalendarMonth,
                        title = "Budgets & Daily",
                        subtitle = "Spent & Remaining",
                        onClick = onOpenBudgets,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_quick_budgets")
                    )
                    HomeQuickActionTile(
                        icon = Icons.AutoMirrored.Filled.HelpOutline,
                        title = "FAQ & Feedback",
                        subtitle = "Guide, Help & Rate",
                        onClick = onOpenFaq,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_quick_faq")
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenStatementReader)
                        .testTag("home_quick_statement_reader")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Read GPay & Bank Statement",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Upload PDF, CSV, Excel or Screenshot to categorize & view expense details",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenFeedback)
                        .testTag("home_quick_feedback_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Feedback,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Have an idea or issue? Tap here to share Feedback",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Account Wallets Horizontal Strip
        item(key = "wallets_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Account Wallets",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                TextButton(
                    onClick = { showAddWalletDialog = true },
                    modifier = Modifier.testTag("add_wallet_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Wallet")
                }
            }
        }

        item(key = "wallets_strip") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                items(data.wallets, key = { it.wallet.id }) { summary ->
                    WalletTileCard(
                        summary = summary,
                        onClick = { editingWallet = summary.wallet }
                    )
                }
            }
        }

        // Shared Groups & Invite Quick Card
        item(key = "groups_invite_banner") {
            ContraCard(
                modifier = Modifier.fillMaxWidth().testTag("home_groups_banner"),
                onClick = onOpenGroups
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (data.groups.isEmpty()) "Shared Groups & Invites" else "${data.groups.size} Active Shared Group(s)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (data.groups.isEmpty()) {
                                "Create a group or join with a 6-char invite code to share expenses & logs"
                            } else {
                                data.groups.take(2).joinToString(" • ") { "${it.name} (${it.inviteCode})" }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = onOpenInvite,
                        modifier = Modifier.testTag("home_invite_button")
                    ) {
                        Text("Invite")
                    }
                }
            }
        }

        // Recent Entries Section
        item(key = "recent_header") {
            val manualEntries = remember(data.entries) { data.entries.filter { !it.isImported } }
            val importedEntries = remember(data.entries) { data.entries.filter { it.isImported } }
            val manualSpend = remember(manualEntries) {
                manualEntries.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }.sumOf { it.amountPaise }
            }
            val importedSpend = remember(importedEntries) {
                importedEntries.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }.sumOf { it.amountPaise }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent Cashbook Entries",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${data.entries.size} total",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (importedEntries.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item(key = "src_all") {
                            FilterChip(
                                selected = entrySourceFilter == 0,
                                onClick = { entrySourceFilter = 0 },
                                label = { Text("All (${data.entries.size})") },
                                modifier = Modifier.testTag("home_filter_src_all")
                            )
                        }
                        item(key = "src_manual") {
                            FilterChip(
                                selected = entrySourceFilter == 1,
                                onClick = { entrySourceFilter = 1 },
                                label = { Text("Manual (${manualEntries.size})") },
                                modifier = Modifier.testTag("home_filter_src_manual")
                            )
                        }
                        item(key = "src_imported") {
                            FilterChip(
                                selected = entrySourceFilter == 2,
                                onClick = { entrySourceFilter = 2 },
                                label = { Text("Imported (${importedEntries.size})") },
                                modifier = Modifier.testTag("home_filter_src_imported")
                            )
                        }
                    }
                    Text(
                        text = "Spent • Manual: ${ContraPaiseEngine.formatInr(manualSpend)}  |  Imported: ${ContraPaiseEngine.formatInr(importedSpend)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (data.entries.isEmpty()) {
            item(key = "empty_entries") {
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
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.ReceiptLong,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Text(
                            text = "Your cashbook is clean & ready",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Tap + Record Entry to log a Varavu (credit), Selavu (debit), or mutual Contra IOU in exact paise.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = onRecordEntry,
                            shape = RoundedCornerShape(tokens.cornerRadius),
                            modifier = Modifier.testTag("empty_record_entry_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(localizedRecordEntryLabel(config.language))
                        }
                    }
                }
            }
        } else {
            val filteredEntries = when (entrySourceFilter) {
                1 -> data.entries.filter { !it.isImported }
                2 -> data.entries.filter { it.isImported }
                else -> data.entries
            }
            if (filteredEntries.isEmpty()) {
                item(key = "empty_filtered_entries") {
                    Text(
                        text = if (entrySourceFilter == 1) "No manually added entries yet." else "No imported entries yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            } else {
                items(filteredEntries.take(30), key = { it.id }) { entry ->
                    LedgerEntryRow(
                        entry = entry,
                        onClick = { onEditEntry(entry) },
                        modifier = Modifier.testTag("ledger_entry_${entry.id}")
                    )
                }
            }
        }
    }

    if (showAddWalletDialog || editingWallet != null) {
        WalletEditorDialog(
            existing = editingWallet,
            onDismiss = {
                showAddWalletDialog = false
                editingWallet = null
            },
            onSave = { name, type, openingPaise ->
                onSaveWallet(editingWallet?.id, name, type, openingPaise)
                showAddWalletDialog = false
                editingWallet = null
            }
        )
    }
}

@Composable
private fun BentoNetPositionHeroCard(
    data: ContraDashboardData,
    onRecordEntry: () -> Unit,
    onContraSettle: () -> Unit
) {
    val language = LocalContraThemeConfig.current.language
    val tokens = LocalContraSurfaceTokens.current
    val pos = data.netPosition

    ContraCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column {
                Text(
                    text = localizedHeroTitle(language),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = ContraPaiseEngine.formatInr(pos.netWorthPaise),
                    style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("hero_net_worth_amount")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = tokens.receivableContainer
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = localizedReceivablesLabel(language),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.receivableAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = ContraPaiseEngine.formatInr(pos.totalReceivablesPaise),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = tokens.receivableAccent
                        )
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = tokens.owedContainer
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = localizedPayablesLabel(language),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.owedAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = ContraPaiseEngine.formatInr(pos.totalPayablesPaise),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = tokens.owedAccent
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRecordEntry,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("hero_record_entry_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(localizedRecordEntryLabel(language), maxLines = 1)
                }
                FilledTonalButton(
                    onClick = onContraSettle,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("hero_contra_settle_button")
                ) {
                    Icon(Icons.Default.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(localizedContraSettleLabel(language), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ChartDashboardHeroCard(
    data: ContraDashboardData,
    onRecordEntry: () -> Unit,
    onContraSettle: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val pos = data.netPosition
    val maxFlow = maxOf(pos.totalMonthCreditsPaise, pos.totalMonthDebitsPaise, 100L)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BentoNetPositionHeroCard(data, onRecordEntry, onContraSettle)
        ContraCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Monthly Cashflow Pulse (${data.currentMonthKey})",
                    style = MaterialTheme.typography.titleSmall
                )
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    val creditRatio = (pos.totalMonthCreditsPaise.toFloat() / maxFlow.toFloat()).coerceIn(0.05f, 1f)
                    val debitRatio = (pos.totalMonthDebitsPaise.toFloat() / maxFlow.toFloat()).coerceIn(0.05f, 1f)
                    val barHeight = 14.dp.toPx()
                    drawRoundRect(
                        color = tokens.receivableContainer,
                        topLeft = Offset(0f, 2f),
                        size = Size(size.width, barHeight),
                        cornerRadius = CornerRadius(8f, 8f)
                    )
                    drawRoundRect(
                        color = tokens.receivableAccent,
                        topLeft = Offset(0f, 2f),
                        size = Size(size.width * creditRatio, barHeight),
                        cornerRadius = CornerRadius(8f, 8f)
                    )
                    val y2 = barHeight + 12.dp.toPx()
                    drawRoundRect(
                        color = tokens.owedContainer,
                        topLeft = Offset(0f, y2),
                        size = Size(size.width, barHeight),
                        cornerRadius = CornerRadius(8f, 8f)
                    )
                    drawRoundRect(
                        color = tokens.owedAccent,
                        topLeft = Offset(0f, y2),
                        size = Size(size.width * debitRatio, barHeight),
                        cornerRadius = CornerRadius(8f, 8f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Varavu: ${ContraPaiseEngine.formatInr(pos.totalMonthCreditsPaise)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.receivableAccent
                    )
                    Text(
                        text = "Selavu: ${ContraPaiseEngine.formatInr(pos.totalMonthDebitsPaise)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.owedAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun SwipeRadialHeroCard(
    data: ContraDashboardData,
    onRecordEntry: () -> Unit,
    onContraSettle: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val pos = data.netPosition
    val totalIou = (pos.totalReceivablesPaise + pos.totalPayablesPaise).coerceAtLeast(1L)
    val sweepAngle = ((pos.totalReceivablesPaise.toFloat() / totalIou.toFloat()) * 360f).coerceIn(18f, 342f)

    ContraCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(modifier = Modifier.size(74.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                        drawArc(
                            color = tokens.owedAccent,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = stroke
                        )
                        drawArc(
                            color = tokens.receivableAccent,
                            startAngle = -90f,
                            sweepAngle = sweepAngle,
                            useCenter = false,
                            style = stroke
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.CompareArrows,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Net Cash Position", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = ContraPaiseEngine.formatInr(pos.netWorthPaise),
                        style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum")
                    )
                    Text(
                        text = "Contra Netted: ${ContraPaiseEngine.formatInr(pos.totalContraNettedPaise)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.contraAccent
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onRecordEntry, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text("+ Record Entry")
                }
                FilledTonalButton(onClick = onContraSettle, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text("Contra Settle")
                }
            }
        }
    }
}

@Composable
private fun CompactNetPositionBar(
    data: ContraDashboardData,
    onRecordEntry: () -> Unit,
    onContraSettle: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val pos = data.netPosition
    ContraCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text("NET POSITION", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = ContraPaiseEngine.formatInr(pos.netWorthPaise),
                        style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum")
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Varavu ${ContraPaiseEngine.formatInr(pos.totalReceivablesPaise)}", style = MaterialTheme.typography.labelSmall, color = tokens.receivableAccent)
                    Text("Selavu ${ContraPaiseEngine.formatInr(pos.totalPayablesPaise)}", style = MaterialTheme.typography.labelSmall, color = tokens.owedAccent)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRecordEntry, modifier = Modifier.weight(1f).height(48.dp)) { Text("+ Record Entry") }
                FilledTonalButton(onClick = onContraSettle, modifier = Modifier.weight(1f).height(48.dp)) { Text("Contra Settle") }
            }
        }
    }
}

@Composable
private fun CollapsingEditorialHeroCard(
    data: ContraDashboardData,
    onRecordEntry: () -> Unit,
    onContraSettle: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val pos = data.netPosition
    ContraCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "HOUSEHOLD NET WORTH",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = ContraPaiseEngine.formatInr(pos.netWorthPaise),
                style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Text("Varavu ${ContraPaiseEngine.formatInr(pos.totalReceivablesPaise)}", style = MaterialTheme.typography.labelMedium, color = tokens.receivableAccent)
                Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Selavu ${ContraPaiseEngine.formatInr(pos.totalPayablesPaise)}", style = MaterialTheme.typography.labelMedium, color = tokens.owedAccent)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onRecordEntry, modifier = Modifier.weight(1f).height(48.dp)) { Text("+ Record Entry") }
                FilledTonalButton(onClick = onContraSettle, modifier = Modifier.weight(1f).height(48.dp)) { Text("Contra Settle") }
            }
        }
    }
}

@Composable
private fun WalletTileCard(
    summary: WalletBalanceSummary,
    onClick: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    ContraCard(
        modifier = Modifier
            .width(156.dp)
            .testTag("wallet_card_${summary.wallet.id}"),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = walletIcon(summary.wallet.walletTypeEnum),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = summary.wallet.walletTypeEnum.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Text(
                text = summary.wallet.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = ContraPaiseEngine.formatInr(summary.liveBalancePaise),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = if (summary.liveBalancePaise < 0L) tokens.owedAccent else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun WalletEditorDialog(
    existing: AccountWallet?,
    onDismiss: () -> Unit,
    onSave: (String, WalletType, Long) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var selectedType by remember { mutableStateOf(existing?.walletTypeEnum ?: WalletType.BANK) }
    var openingStr by remember {
        mutableStateOf(
            if (existing != null) {
                val p = existing.openingBalancePaise
                val sign = if (p < 0) "-" else ""
                val absP = kotlin.math.abs(p)
                "$sign${absP / 100L}.${(absP % 100L).toString().padStart(2, '0')}"
            } else {
                "0.00"
            }
        )
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Account Wallet" else "Edit ${existing.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Wallet Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = openingStr,
                    onValueChange = { openingStr = it },
                    label = { Text("Opening Balance (INR)") },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WalletType.entries.take(2).forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
                            label = { Text(type.displayName) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WalletType.entries.drop(2).forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
                            label = { Text(type.displayName) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (errorText != null) {
                    Text(errorText!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val paise = ContraPaiseEngine.parseInrToPaise(openingStr, allowNegative = true)
                    if (name.isBlank()) {
                        errorText = "Enter a wallet name"
                    } else if (paise == null) {
                        errorText = "Enter a valid INR amount (e.g. 5000.00)"
                    } else {
                        onSave(name.trim(), selectedType, paise)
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
private fun HomeQuickActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ContraCard(
        modifier = modifier,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

