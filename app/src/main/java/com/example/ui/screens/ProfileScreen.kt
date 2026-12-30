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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.AppLanguage
import com.example.data.CopyPersona
import com.example.data.DiagnosticLogStore
import com.example.data.EntryType
import com.example.data.StatementExporter
import com.example.domain.ContraPaiseEngine
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.ui.theme.LocalContraThemeConfig
import com.example.viewmodel.ContraDashboardData
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ProfileSubScreen {
    NONE,
    ANALYTICS_CHARTS,
    THEME_STUDIO,
    STATEMENT_ANALYZER,
    STATEMENTS,
    ARCHIVES,
    APP_UPDATE,
    CRASH_DIAGNOSIS,
    HELP,
    FEEDBACK
}

@Composable
fun ProfileScreen(
    data: ContraDashboardData,
    memberUserId: String,
    userEmail: String?,
    archivesCount: Int,
    onSaveProfile: (name: String, phone: String?, upiId: String?, lang: AppLanguage, persona: CopyPersona) -> Unit,
    onOpenSubScreen: (ProfileSubScreen) -> Unit,
    onOpenInvite: () -> Unit,
    onClearAllData: () -> Unit,
    onDeleteAccount: () -> Unit,
    onSignOut: () -> Unit,
    updateAvailableVersion: String? = null,
    autoUpdateEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val config = LocalContraThemeConfig.current
    val profile = data.profile
    val displayName = profile?.displayName?.ifBlank { "ContraPay User" } ?: "ContraPay User"
    var showEditProfile by remember { mutableStateOf(false) }
    var showClearDataConfirm by remember { mutableStateOf(false) }
    var showDeleteAccountConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "profile_title") {
            Text("Profile & Studio", style = MaterialTheme.typography.headlineMedium)
        }

        // User Profile Card (Name, +91 Phone, UPI ID)
        item(key = "profile_card") {
            ContraCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = displayName.take(1).uppercase(),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(displayName, style = MaterialTheme.typography.titleLarge)
                            if (!userEmail.isNullOrBlank()) {
                                Text(
                                    text = userEmail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "Member ID: $memberUserId",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = { showEditProfile = true },
                            modifier = Modifier.testTag("edit_profile_button")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit profile")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SemanticStatusPill(
                            label = profile?.phone?.takeIf { it.isNotBlank() } ?: "Add +91 mobile",
                            tone = if (profile?.phone.isNullOrBlank()) BadgeTone.AWAITING else BadgeTone.RECEIVABLE
                        )
                        SemanticStatusPill(
                            label = profile?.upiId?.takeIf { it.isNotBlank() } ?: "Add UPI ID",
                            tone = if (profile?.upiId.isNullOrBlank()) BadgeTone.AWAITING else BadgeTone.CONTRA
                        )
                    }
                }
            }
        }

        // Prominent Charts & Spending Analytics Card
        item(key = "menu_analytics_charts") {
            ProfileMenuCard(
                icon = Icons.Default.BarChart,
                title = "Charts, Trends & Who Spent More",
                subtitle = "Monthly & Yearly trends, Online Purchases, Donut & Per-Person budget comparison",
                badge = "Charts",
                badgeTone = BadgeTone.CONTRA,
                onClick = { onOpenSubScreen(ProfileSubScreen.ANALYTICS_CHARTS) },
                testTag = "menu_analytics_charts"
            )
        }

        // Prominent Invite Friends, Share App Download Link & Groups Card
        item(key = "menu_invite_friends") {
            ProfileMenuCard(
                icon = Icons.Default.GroupAdd,
                title = "Share App Link & Invite Friends",
                subtitle = if (data.groups.isEmpty()) "Share direct app download file link via WhatsApp or Share" else "Share app download link & invite codes for ${data.groups.size} group(s)",
                badge = "Share",
                onClick = onOpenInvite,
                testTag = "menu_invite_friends"
            )
        }

        // Prominent Menu Cards
        item(key = "menu_theme_studio") {
            ProfileMenuCard(
                icon = Icons.Default.Palette,
                title = "Theme Studio",
                subtitle = "${config.themePack.displayName} • ${config.effectiveLayout.displayName} • ${config.language.nativeLabel}",
                badge = "10 Packs",
                onClick = { onOpenSubScreen(ProfileSubScreen.THEME_STUDIO) },
                testTag = "menu_theme_studio"
            )
        }

        item(key = "menu_statement_analyzer") {
            ProfileMenuCard(
                icon = Icons.Default.TableChart,
                title = "Read GPay & Bank Statements",
                subtitle = "Upload PDF, CSV, Excel, GPay export or screenshot to categorize & view details",
                badge = "Import",
                badgeTone = BadgeTone.CONTRA,
                onClick = { onOpenSubScreen(ProfileSubScreen.STATEMENT_ANALYZER) },
                testTag = "menu_statement_analyzer"
            )
        }

        item(key = "menu_statements") {
            ProfileMenuCard(
                icon = Icons.Default.Description,
                title = "Financial Statements (Excel / CSV / PDF)",
                subtitle = "Monthly Excel reconciliation workbook (.xlsx) + CSV & PDF statements",
                badge = "Excel",
                onClick = { onOpenSubScreen(ProfileSubScreen.STATEMENTS) },
                testTag = "menu_statements"
            )
        }

        item(key = "menu_app_update") {
            ProfileMenuCard(
                icon = Icons.Default.SystemUpdate,
                title = "App Update",
                subtitle = if (updateAvailableVersion != null) {
                    "Update ready: $updateAvailableVersion • Installed v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})"
                } else {
                    "v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE}) • ${if (autoUpdateEnabled) "Auto-check ON" else "Manual update mode"}"
                },
                badge = if (updateAvailableVersion != null) "Update" else "v${BuildConfig.VERSION_NAME}",
                badgeTone = if (updateAvailableVersion != null) BadgeTone.AWAITING else BadgeTone.NEUTRAL,
                onClick = { onOpenSubScreen(ProfileSubScreen.APP_UPDATE) },
                testTag = "menu_app_update"
            )
        }

        item(key = "menu_crash_diagnosis") {
            ProfileMenuCard(
                icon = Icons.Default.BugReport,
                title = "Crash Diagnosis",
                subtitle = "${DiagnosticLogStore.events.size} diagnostic events captured",
                badge = if (DiagnosticLogStore.events.isEmpty()) "Healthy" else "Inspect",
                onClick = { onOpenSubScreen(ProfileSubScreen.CRASH_DIAGNOSIS) },
                testTag = "menu_crash_diagnosis"
            )
        }

        item(key = "menu_help") {
            ProfileMenuCard(
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                title = "FAQ & User Guide",
                subtitle = "Searchable answers for budgets, daily expenses, bill scan, charts & groups",
                badge = "FAQ",
                onClick = { onOpenSubScreen(ProfileSubScreen.HELP) },
                testTag = "menu_help"
            )
        }

        item(key = "menu_feedback") {
            ProfileMenuCard(
                icon = Icons.Default.Feedback,
                title = "Send Feedback & Rate App",
                subtitle = "Request features, report issues, or share your star rating",
                badge = "Rate",
                badgeTone = BadgeTone.RECEIVABLE,
                onClick = { onOpenSubScreen(ProfileSubScreen.FEEDBACK) },
                testTag = "menu_feedback"
            )
        }

        item(key = "menu_archives") {
            ProfileMenuCard(
                icon = Icons.Default.Archive,
                title = "Archived Data & Restore",
                subtitle = if (archivesCount > 0) {
                    "$archivesCount saved backup snapshot(s) ready to view or restore anytime"
                } else {
                    "Auto-saved before Clear Data or Delete Account, or save a manual backup"
                },
                badge = if (archivesCount > 0) "$archivesCount Saved" else "Vault",
                badgeTone = if (archivesCount > 0) BadgeTone.RECEIVABLE else BadgeTone.NEUTRAL,
                onClick = { onOpenSubScreen(ProfileSubScreen.ARCHIVES) },
                testTag = "menu_archives"
            )
        }

        item(key = "menu_clear_all_data") {
            ProfileMenuCard(
                icon = Icons.Default.DeleteForever,
                title = "Clear All Data & Start Fresh",
                subtitle = "Saves an automatic cloud archive first, then resets active ledger to ₹0.00",
                badge = "Archive + Reset",
                onClick = { showClearDataConfirm = true },
                testTag = "menu_clear_all_data"
            )
        }

        item(key = "menu_delete_account") {
            ProfileMenuCard(
                icon = Icons.Default.PersonRemove,
                title = "Delete Account",
                subtitle = "Archives your data & keeps your Member User ID so you can return & restore later",
                badge = "Deactivate",
                badgeTone = BadgeTone.OWED,
                onClick = { showDeleteAccountConfirm = true },
                testTag = "menu_delete_account"
            )
        }

        item(key = "sign_out_btn") {
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Sign Out")
            }
        }
    }

    if (showEditProfile) {
        EditProfileDialog(
            initialName = displayName,
            initialPhone = profile?.phone ?: "+91 ",
            initialUpi = profile?.upiId ?: "",
            onDismiss = { showEditProfile = false },
            onSave = { name, phone, upi ->
                onSaveProfile(name, phone, upi, config.language, config.copyPersona)
                showEditProfile = false
            }
        )
    }

    if (showClearDataConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDataConfirm = false },
            icon = {
                Icon(
                    Icons.Default.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Archive & Clear All Data?") },
            text = {
                Text(
                    text = "Before clearing, ContraPay will automatically store a cloud Archive Snapshot of your current entries (${data.entries.size}), budgets (${data.budgets.size}), recurring bills (${data.bills.size}), contacts (${data.contacts.size}), and wallets.\n\nThen your active ledger resets to ₹0.00. You can view or restore your archived details anytime from Archived Data & Restore.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDataConfirm = false
                        onClearAllData()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_clear_all_data_button")
                ) {
                    Text("Archive & Start Fresh")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showDeleteAccountConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountConfirm = false },
            icon = {
                Icon(
                    Icons.Default.PersonRemove,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Delete Account?") },
            text = {
                Text(
                    text = "Your Member User ID ($memberUserId) will be preserved, and a complete archive of your entries (${data.entries.size}), budgets (${data.budgets.size}), bills (${data.bills.size}), contacts (${data.contacts.size}), and wallets will be saved before deactivating your account and signing you out.\n\nIf you decide to use ContraPay again later with this Google account, you will keep your Member ID and can view or restore all archived data.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAccountConfirm = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_account_button")
                ) {
                    Text("Archive & Delete Account")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ProfileMenuCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String,
    onClick: () -> Unit,
    testTag: String,
    badgeTone: BadgeTone = BadgeTone.NEUTRAL
) {
    ContraCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(21.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SemanticStatusPill(label = badge, tone = badgeTone)
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EditProfileDialog(
    initialName: String,
    initialPhone: String,
    initialUpi: String,
    onDismiss: () -> Unit,
    onSave: (String, String?, String?) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var phone by remember { mutableStateOf(initialPhone) }
    var upi by remember { mutableStateOf(initialUpi) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("+91 Mobile Number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = upi,
                    onValueChange = { upi = it },
                    label = { Text("Your UPI ID (e.g. name@okaxis)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val safePhone = phone.trim().takeIf { it.any(Char::isDigit) && it != "+91" }
                    onSave(name.trim().ifBlank { "ContraPay User" }, safePhone, upi.trim().takeIf { it.isNotEmpty() })
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinancialStatementsSubScreen(
    data: ContraDashboardData,
    carryForwardEnabled: Boolean = false,
    onToggleCarryForward: (Boolean) -> Unit = {},
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val ownerName = data.profile?.displayName?.ifBlank { "ContraPay User" } ?: "ContraPay User"
    val monthFmt = remember { SimpleDateFormat("yyyy-MM", Locale.US) }

    val availableMonths = remember(data.entries, data.currentMonthKey) {
        val fromEntries = data.entries.map { monthFmt.format(Date(it.entryDateMillis)) }
        (listOf(data.currentMonthKey) + fromEntries)
            .distinct()
            .sortedDescending() + listOf("ALL")
    }
    var selectedMonth by remember(data.currentMonthKey) { mutableStateOf(data.currentMonthKey) }

    val periodBalances = remember(data, selectedMonth, carryForwardEnabled) {
        StatementExporter.computePeriodBalances(
            data = data,
            monthKey = selectedMonth,
            carryForwardPreviousClosing = carryForwardEnabled
        )
    }
    val periodCredits = periodBalances.periodCreditsPaise
    val periodDebits = periodBalances.periodDebitsPaise
    val periodNetFlow = periodCredits - periodDebits

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Monthly Reports & Excel") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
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
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "month_selector") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Select Reporting Period", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(availableMonths, key = { it }) { m ->
                            val label = when (m) {
                                "ALL" -> "All Time"
                                data.currentMonthKey -> "$m (Current)"
                                else -> m
                            }
                            FilterChip(
                                selected = selectedMonth == m,
                                onClick = { selectedMonth = m },
                                label = { Text(label) },
                                modifier = Modifier.testTag("export_period_$m")
                            )
                        }
                    }
                }
            }

            item(key = "reconciliation_preview") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (selectedMonth == "ALL") "All-Time Reconciliation" else "Reconciliation ($selectedMonth)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            SemanticStatusPill(label = "${periodBalances.rows.size} Entries", tone = BadgeTone.CONTRA)
                        }

                        // Opening & Closing Balance Row (reconciled identically across PDF, Excel & CSV)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "Opening Balance",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = ContraPaiseEngine.formatInr(periodBalances.openingBalancePaise),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Closing Balance",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = ContraPaiseEngine.formatInr(periodBalances.closingBalancePaise),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        if (selectedMonth != "ALL") {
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
                                            text = "Carry forward prior month closing",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "Prior closing: ${ContraPaiseEngine.formatInr(periodBalances.previousMonthClosingPaise)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = carryForwardEnabled,
                                        onCheckedChange = onToggleCarryForward,
                                        modifier = Modifier.testTag("statement_carry_forward_switch")
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Varavu (Credits)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = ContraPaiseEngine.formatInr(periodCredits),
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum")
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Selavu (Debits)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = ContraPaiseEngine.formatInr(periodDebits),
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum")
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Period Net", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = ContraPaiseEngine.formatInr(periodNetFlow, includeSign = true),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
                                )
                            }
                        }
                        Text(
                            text = "Opening, Running & Closing Balances are included in Excel (.xlsx), PDF, and CSV statements. Includes ${data.wallets.size} wallets, ${data.budgets.size} budgets, ${data.bills.size} recurring bills, and ${data.contraSummaries.size} contra contacts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item(key = "excel_workbook_card") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.TableChart, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Executive Excel Reconciliation (.xlsx)", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "Generates a styled 5-sheet Excel workbook with Opening & Closing balances, chronological running balance formulas, frozen headers, and Indian Rupee (₹) formatting:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "• Executive Summary & Wallet Opening/Closing Reconciliation\n• Monthly Cashbook with Opening, Running & Closing Balances\n• Budgets & Recurring (Budget vs Spent & Remaining)\n• Contra Net-Off & Mutual IOU Reconciliation\n• Shared Groups Directory",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Button(
                            onClick = {
                                StatementExporter.exportMonthlyExcelAndShare(
                                    context = context,
                                    ownerName = ownerName,
                                    monthKey = selectedMonth,
                                    data = data,
                                    carryForwardPreviousClosing = carryForwardEnabled
                                )
                                    .onSuccess { onShowMessage("Exported $it") }
                                    .onFailure { onShowMessage(it.localizedMessage ?: "Excel export failed") }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("export_excel_button")
                        ) {
                            Icon(Icons.Default.TableChart, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Export Monthly Excel Workbook (.xlsx)")
                        }
                    }
                }
            }

            item(key = "csv_pdf_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            StatementExporter.exportCsvAndShare(
                                context = context,
                                ownerName = ownerName,
                                monthKey = selectedMonth,
                                data = data,
                                carryForwardPreviousClosing = carryForwardEnabled
                            )
                                .onSuccess { onShowMessage("Exported $it") }
                                .onFailure { onShowMessage(it.localizedMessage ?: "CSV export failed") }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("export_csv_button")
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("CSV")
                    }

                    FilledTonalButton(
                        onClick = {
                            StatementExporter.exportPdfAndShare(
                                context = context,
                                ownerName = ownerName,
                                monthKey = selectedMonth,
                                data = data,
                                carryForwardPreviousClosing = carryForwardEnabled
                            )
                                .onSuccess { onShowMessage("Exported $it") }
                                .onFailure { onShowMessage(it.localizedMessage ?: "PDF export failed") }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("export_pdf_button")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("PDF")
                    }
                }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrashDiagnosisSubScreen(onBack: () -> Unit) {
    var events by remember { mutableStateOf(DiagnosticLogStore.events) }
    val fmt = remember { SimpleDateFormat("dd MMM HH:mm:ss", Locale.US) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Crash Diagnosis") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (events.isNotEmpty()) {
                        TextButton(onClick = {
                            DiagnosticLogStore.clear()
                            events = emptyList()
                        }) {
                            Text("Clear")
                        }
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
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Ledger Health Diagnostics", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (events.isEmpty()) "All Firestore listeners and paise calculations are healthy with 0 recorded errors."
                            else "${events.size} diagnostic event(s) logged during this session.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            items(events) { evt ->
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "${evt.operation.uppercase()} • ${evt.path}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(evt.message, style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = fmt.format(Date(evt.timestampMillis)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

