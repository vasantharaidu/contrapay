package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppLanguage
import com.example.data.CopyPersona
import com.example.domain.ContraPaiseEngine
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.ui.components.UnifiedLedgerRow
import com.example.ui.theme.ActiveThemeConfig
import com.example.ui.theme.ContraLayoutMode
import com.example.ui.theme.ContraPayAppTheme
import com.example.ui.theme.ContraThemePack
import com.example.ui.theme.ContraTypographyStyle
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.ui.theme.resolveMaterialScheme
import com.example.ui.theme.resolveSurfaceTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeStudioScreen(
    currentConfig: ActiveThemeConfig,
    onBack: () -> Unit,
    onApply: (ActiveThemeConfig) -> Unit,
    onReset: () -> Unit
) {
    var draft by remember(currentConfig) { mutableStateOf(currentConfig) }
    var previewTab by remember { mutableIntStateOf(0) } // 0 = Home, 1 = Contra, 2 = Bills

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Theme Studio") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("theme_studio_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            draft = ActiveThemeConfig()
                            onReset()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("theme_studio_reset")
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reset")
                    }
                    Button(
                        onClick = { onApply(draft) },
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .testTag("theme_studio_apply")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Apply Theme", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Sandboxed Live Preview Stage (Home / Contra Ledger / Bills)
            item(key = "live_preview_stage") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Sandboxed Live Preview", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Home", "Contra", "Bills").forEachIndexed { idx, label ->
                                FilterChip(
                                    selected = previewTab == idx,
                                    onClick = { previewTab = idx },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }

                    // Isolated nested ContraPayAppTheme rendering the draft config live!
                    ContraPayAppTheme(config = draft) {
                        SandboxedPreviewStage(
                            draft = draft,
                            previewTab = previewTab
                        )
                    }
                }
            }

            // 2. All 10 Unified Theme Packs
            item(key = "theme_packs_title") {
                Column {
                    Text("10 Unified Theme Packs", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Each pack bundles colors, surface physics, typography & layout",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(ContraThemePack.entries, key = { it.id }) { pack ->
                val isSelected = draft.themePack == pack
                val packScheme = remember(pack) { resolveMaterialScheme(pack) }
                val packTokens = remember(pack) { resolveSurfaceTokens(pack) }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            draft = draft.copy(
                                themePack = pack,
                                layoutOverride = null,
                                typographyOverride = null
                            )
                        }
                        .testTag("theme_pack_${pack.id}"),
                    shape = RoundedCornerShape(18.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Visual swatch preview of the pack's surface + border + primary/accent
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(packTokens.cornerRadius.coerceAtMost(16.dp)))
                                .background(Brush.linearGradient(packTokens.backgroundGradient))
                                .padding(6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = packTokens.cardSurface,
                                border = BorderStroke(packTokens.borderWidth.coerceAtMost(2.dp), packTokens.cardBorder),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Row(
                                    modifier = Modifier.padding(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(packScheme.primary))
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(packTokens.receivableAccent))
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = pack.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (pack == ContraThemePack.LIQUID_GLASS) {
                                    SemanticStatusPill(label = "Default", tone = BadgeTone.CONTRA)
                                }
                            }
                            Text(
                                text = pack.tagline,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${pack.defaultLayout.displayName} • ${pack.defaultTypography.displayName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected theme",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // 3. Independent Layout Override (5 Layouts)
            item(key = "layout_override") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Structural Layout Override (5 Modes)", style = MaterialTheme.typography.titleMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = draft.layoutOverride == null,
                                onClick = { draft = draft.copy(layoutOverride = null) },
                                label = { Text("Pack Default (${draft.themePack.defaultLayout.displayName})") }
                            )
                        }
                        items(ContraLayoutMode.entries) { mode ->
                            FilterChip(
                                selected = draft.layoutOverride == mode,
                                onClick = { draft = draft.copy(layoutOverride = mode) },
                                label = { Text(mode.displayName) }
                            )
                        }
                    }
                }
            }

            // 4. Independent Typography Override (5 Bundled Google Font Families)
            item(key = "typography_override") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Typography Style Override (5 Fonts)", style = MaterialTheme.typography.titleMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = draft.typographyOverride == null,
                                onClick = { draft = draft.copy(typographyOverride = null) },
                                label = { Text("Pack Default") }
                            )
                        }
                        items(ContraTypographyStyle.entries) { style ->
                            FilterChip(
                                selected = draft.typographyOverride == style,
                                onClick = { draft = draft.copy(typographyOverride = style) },
                                label = { Text(style.displayName) }
                            )
                        }
                    }
                }
            }

            // 5. Language (English / Tamil / Tanglish) & 6 Local AI Copy Personas
            item(key = "language_and_personas") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Language (English / தமிழ் / Tanglish)", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = draft.language == lang,
                                onClick = { draft = draft.copy(language = lang) },
                                label = { Text(lang.nativeLabel) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("Reminder Copy Persona (6 Local Templates)", style = MaterialTheme.typography.titleMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(CopyPersona.entries) { persona ->
                            FilterChip(
                                selected = draft.copyPersona == persona,
                                onClick = { draft = draft.copy(copyPersona = persona) },
                                label = { Text(persona.displayName) }
                            )
                        }
                    }

                    val sampleReminder = remember(draft.copyPersona, draft.language) {
                        ContraPaiseEngine.buildReminderDraft(
                            persona = draft.copyPersona,
                            language = draft.language,
                            contactName = "Arjun",
                            theyOwePaise = 85000L,
                            youOwePaise = 120000L,
                            contraOffsetPaise = 85000L,
                            netAmountPaise = -35000L,
                            senderUpiId = "vasanth@upi"
                        )
                    }
                    ContraCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Preview: ${draft.copyPersona.displayName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = sampleReminder,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SandboxedPreviewStage(
    draft: ActiveThemeConfig,
    previewTab: Int
) {
    val tokens = LocalContraSurfaceTokens.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(tokens.backgroundGradient))
                .padding(14.dp)
        ) {
            when (previewTab) {
                0 -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ContraCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "${draft.themePack.displayName} • ${draft.effectiveLayout.displayName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = ContraPaiseEngine.formatInr(4825000L),
                                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SemanticStatusPill("Varavu ₹12,450.00", BadgeTone.RECEIVABLE)
                                    SemanticStatusPill("Selavu ₹4,200.00", BadgeTone.OWED)
                                }
                            }
                        }
                        UnifiedLedgerRow(
                            icon = Icons.Default.ShoppingCart,
                            title = "Organic Groceries",
                            subtitle = "UPI Wallet • 12 Dec",
                            amountPaise = 184550L,
                            statusLabel = "Debit / Selavu",
                            tone = BadgeTone.OWED,
                            amountPrefix = "-",
                            onClick = {}
                        )
                    }
                }
                1 -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            shape = RoundedCornerShape(tokens.cornerRadius),
                            color = tokens.contraContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Contra Net-Off • Arjun", style = MaterialTheme.typography.titleSmall, color = tokens.contraAccent)
                                Text(
                                    "You owe ₹1,200.00 & Arjun owes ₹850.00 → Contra Offset ₹850.00 → Net Payable ₹350.00",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        UnifiedLedgerRow(
                            icon = Icons.Default.CompareArrows,
                            title = "Arjun • Mutual Contra",
                            subtitle = "UPI Link Sent • +91 9876543210",
                            amountPaise = 35000L,
                            statusLabel = "Awaiting confirmation",
                            tone = BadgeTone.AWAITING,
                            onClick = {}
                        )
                    }
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ContraCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Groceries Budget", style = MaterialTheme.typography.titleSmall)
                                    SemanticStatusPill("Safe (64%)", BadgeTone.RECEIVABLE)
                                }
                                LinearProgressIndicator(
                                    progress = { 0.64f },
                                    color = tokens.receivableAccent,
                                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                                )
                            }
                        }
                        UnifiedLedgerRow(
                            icon = Icons.Default.Bolt,
                            title = "TNEB Electricity Bill",
                            subtitle = "Monthly • Due Day 15",
                            amountPaise = 234000L,
                            statusLabel = "Due in 3d",
                            tone = BadgeTone.AWAITING,
                            onClick = {}
                        )
                    }
                }
            }
        }
    }
}
