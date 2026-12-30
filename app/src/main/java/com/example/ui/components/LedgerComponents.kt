package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppLanguage
import com.example.data.EntryType
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import com.example.data.SettlementStatus
import com.example.data.WalletType
import com.example.domain.ContraPaiseEngine
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.ui.theme.LocalContraThemeConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BadgeTone { RECEIVABLE, OWED, CONTRA, AWAITING, NEUTRAL }

fun categoryIcon(category: LedgerCategory): ImageVector = when (category) {
    LedgerCategory.GROCERIES -> Icons.Default.ShoppingCart
    LedgerCategory.UTILITIES -> Icons.Default.Bolt
    LedgerCategory.BROADBAND_MOBILE -> Icons.Default.Wifi
    LedgerCategory.FUEL -> Icons.Default.LocalGasStation
    LedgerCategory.DINING -> Icons.Default.Restaurant
    LedgerCategory.EMIS -> Icons.Default.AccountBalance
    LedgerCategory.ONLINE_SHOPPING -> Icons.Default.ShoppingBag
    LedgerCategory.SALARY_INCOME -> Icons.Default.Payments
    LedgerCategory.CONTRA_IOU -> Icons.Default.CompareArrows
    LedgerCategory.OTHER -> Icons.Default.ReceiptLong
}

fun walletIcon(type: WalletType): ImageVector = when (type) {
    WalletType.BANK -> Icons.Default.AccountBalance
    WalletType.CASH -> Icons.Default.Payments
    WalletType.UPI -> Icons.Default.AccountBalanceWallet
    WalletType.CREDIT_CARD -> Icons.Default.CreditCard
}

private val shortDateFormat = SimpleDateFormat("dd MMM, hh:mm a", Locale("en", "IN"))

fun formatShortDate(millis: Long): String = shortDateFormat.format(Date(millis))

@Composable
fun localizedTabLabel(tabIndex: Int, language: AppLanguage): String = when (tabIndex) {
    0 -> when (language) {
        AppLanguage.EN -> stringResource(R.string.nav_ledger_en)
        AppLanguage.TA -> stringResource(R.string.nav_ledger_ta)
        AppLanguage.TANGLISH -> stringResource(R.string.nav_ledger_tanglish)
    }
    1 -> when (language) {
        AppLanguage.EN -> stringResource(R.string.nav_contra_en)
        AppLanguage.TA -> stringResource(R.string.nav_contra_ta)
        AppLanguage.TANGLISH -> stringResource(R.string.nav_contra_tanglish)
    }
    2 -> when (language) {
        AppLanguage.EN -> stringResource(R.string.nav_bills_en)
        AppLanguage.TA -> stringResource(R.string.nav_bills_ta)
        AppLanguage.TANGLISH -> stringResource(R.string.nav_bills_tanglish)
    }
    else -> when (language) {
        AppLanguage.EN -> stringResource(R.string.nav_profile_en)
        AppLanguage.TA -> stringResource(R.string.nav_profile_ta)
        AppLanguage.TANGLISH -> stringResource(R.string.nav_profile_tanglish)
    }
}

@Composable
fun localizedHeroTitle(language: AppLanguage): String = when (language) {
    AppLanguage.EN -> stringResource(R.string.hero_net_worth_en)
    AppLanguage.TA -> stringResource(R.string.hero_net_worth_ta)
    AppLanguage.TANGLISH -> stringResource(R.string.hero_net_worth_tanglish)
}

@Composable
fun localizedReceivablesLabel(language: AppLanguage): String = when (language) {
    AppLanguage.EN -> stringResource(R.string.label_receivables_en)
    AppLanguage.TA -> stringResource(R.string.label_receivables_ta)
    AppLanguage.TANGLISH -> stringResource(R.string.label_receivables_tanglish)
}

@Composable
fun localizedPayablesLabel(language: AppLanguage): String = when (language) {
    AppLanguage.EN -> stringResource(R.string.label_payables_en)
    AppLanguage.TA -> stringResource(R.string.label_payables_ta)
    AppLanguage.TANGLISH -> stringResource(R.string.label_payables_tanglish)
}

@Composable
fun localizedRecordEntryLabel(language: AppLanguage): String = when (language) {
    AppLanguage.EN -> stringResource(R.string.action_record_entry_en)
    AppLanguage.TA -> stringResource(R.string.action_record_entry_ta)
    AppLanguage.TANGLISH -> stringResource(R.string.action_record_entry_tanglish)
}

@Composable
fun localizedContraSettleLabel(language: AppLanguage): String = when (language) {
    AppLanguage.EN -> stringResource(R.string.action_contra_settle_en)
    AppLanguage.TA -> stringResource(R.string.action_contra_settle_ta)
    AppLanguage.TANGLISH -> stringResource(R.string.action_contra_settle_tanglish)
}

@Composable
fun ContraCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val baseModifier = if (onClick != null) {
        modifier.clickable(onClick = onClick)
    } else {
        modifier
    }
    Surface(
        modifier = baseModifier,
        shape = RoundedCornerShape(tokens.cornerRadius),
        color = tokens.cardSurface,
        border = BorderStroke(tokens.borderWidth, tokens.cardBorder),
        content = content
    )
}

@Composable
fun SemanticStatusPill(
    label: String,
    tone: BadgeTone,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LocalContraSurfaceTokens.current
    val (bg, fg) = when (tone) {
        BadgeTone.RECEIVABLE -> tokens.receivableContainer to tokens.receivableAccent
        BadgeTone.OWED -> tokens.owedContainer to tokens.owedAccent
        BadgeTone.CONTRA -> tokens.contraContainer to tokens.contraAccent
        BadgeTone.AWAITING -> tokens.awaitingContainer to tokens.awaitingAccent
        BadgeTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = fg,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * WExpenses-grade unified 3-zone ledger row (68.dp min height, 40.dp icon badge, tabular INR + semantic badge).
 */
@Composable
fun UnifiedLedgerRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    amountPaise: Long,
    statusLabel: String,
    tone: BadgeTone,
    statusIcon: ImageVector? = null,
    amountPrefix: String = "",
    sourceTagLabel: String? = null,
    isImportedEntry: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalContraSurfaceTokens.current
    val iconContainerBg = when (tone) {
        BadgeTone.RECEIVABLE -> tokens.receivableContainer
        BadgeTone.OWED -> tokens.owedContainer
        BadgeTone.CONTRA -> tokens.contraContainer
        BadgeTone.AWAITING -> tokens.awaitingContainer
        BadgeTone.NEUTRAL -> MaterialTheme.colorScheme.primaryContainer
    }
    val iconTint = when (tone) {
        BadgeTone.RECEIVABLE -> tokens.receivableAccent
        BadgeTone.OWED -> tokens.owedAccent
        BadgeTone.CONTRA -> tokens.contraAccent
        BadgeTone.AWAITING -> tokens.awaitingAccent
        BadgeTone.NEUTRAL -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val importedAccent = MaterialTheme.colorScheme.secondary
    val rowBg = if (isImportedEntry) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.16f)
    } else {
        tokens.cardSurface
    }
    val rowBorder = if (isImportedEntry) {
        BorderStroke(tokens.borderWidth, importedAccent.copy(alpha = 0.35f))
    } else {
        BorderStroke(tokens.borderWidth, tokens.cardBorder)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 68.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(tokens.cornerRadius),
        color = rowBg,
        border = rowBorder
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isImportedEntry) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .background(importedAccent.copy(alpha = 0.78f))
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Zone 1: Left 40.dp rounded category/account icon badge
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(iconContainerBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Zone 2: Center title + metadata + crisp Imported / Manual origin badge
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!sourceTagLabel.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(5.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isImportedEntry) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = if (isImportedEntry) Icons.Default.FileUpload else Icons.Default.Edit,
                                    contentDescription = null,
                                    tint = if (isImportedEntry) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = sourceTagLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isImportedEntry) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Zone 3: Right-aligned tabular INR amount + semantic status badge
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "$amountPrefix${ContraPaiseEngine.formatInr(amountPaise)}",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    SemanticStatusPill(
                        label = statusLabel,
                        tone = tone,
                        icon = statusIcon
                    )
                }
            }
        }
    }
}

@Composable
fun LedgerEntryRow(
    entry: LedgerEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val language = LocalContraThemeConfig.current.language
    val type = entry.entryTypeEnum
    val status = entry.settlementStatusEnum

    val (badgeLabel, badgeTone, badgeIcon) = when {
        status == SettlementStatus.AWAITING_CONFIRMATION ->
            Triple(status.labelFor(language), BadgeTone.AWAITING, Icons.Default.Schedule)
        status == SettlementStatus.PAYMENT_REQUESTED ->
            Triple(status.labelFor(language), BadgeTone.AWAITING, Icons.Default.Schedule)
        type == EntryType.CONTRA_OFFSET ->
            Triple(type.labelFor(language), BadgeTone.CONTRA, Icons.Default.CompareArrows)
        status == SettlementStatus.SETTLED && entry.contactId != null ->
            Triple(status.labelFor(language), BadgeTone.RECEIVABLE, Icons.Default.CheckCircle)
        type == EntryType.CREDIT_VARAVU ->
            Triple(type.labelFor(language), BadgeTone.RECEIVABLE, Icons.Default.ArrowDownward)
        else ->
            Triple(type.labelFor(language), BadgeTone.OWED, Icons.Default.ArrowUpward)
    }

    val prefix = when (type) {
        EntryType.CREDIT_VARAVU -> "+"
        EntryType.DEBIT_SELAVU -> "-"
        EntryType.CONTRA_OFFSET -> "⇄ "
    }

    val contactPart = entry.contactName?.takeIf { it.isNotBlank() }?.let { "$it • " } ?: ""
    val spentByPart = entry.spentByName?.takeIf { it.isNotBlank() }?.let { "By $it • " } ?: ""
    val customCatPart = entry.customCategoryName?.takeIf { it.isNotBlank() }?.let { "$it • " } ?: ""
    val itemGroupPart = if (type == EntryType.DEBIT_SELAVU && entry.customCategoryName.isNullOrBlank()) {
        val grouped = com.example.domain.ExpenseItemNormalizer.normalizeItemName(entry.title, entry.categoryEnum)
        if (!grouped.equals(entry.title.trim(), ignoreCase = true)) "$grouped • " else ""
    } else ""
    val billPart = if (!entry.receiptPath.isNullOrBlank()) " • Bill" else ""
    val subtitle = "$customCatPart$itemGroupPart$spentByPart$contactPart${entry.walletName} • ${formatShortDate(entry.entryDateMillis)}$billPart"

    val isImported = entry.isImported
    val originBadgeLabel = if (isImported) {
        val raw = entry.importSourceLabel.orEmpty()
        val shortSource = raw
            .removePrefix("Imported from ")
            .replace("Bank Statement", "Bank")
            .replace("Bank SMS", "SMS")
            .trim()
            .ifBlank { "Statement" }
        "Imported • $shortSource"
    } else {
        "Manual"
    }

    UnifiedLedgerRow(
        icon = categoryIcon(entry.categoryEnum),
        title = entry.title,
        subtitle = subtitle,
        amountPaise = entry.amountPaise,
        statusLabel = badgeLabel,
        tone = badgeTone,
        statusIcon = badgeIcon,
        amountPrefix = prefix,
        sourceTagLabel = originBadgeLabel,
        isImportedEntry = isImported,
        onClick = onClick,
        modifier = modifier
    )
}
