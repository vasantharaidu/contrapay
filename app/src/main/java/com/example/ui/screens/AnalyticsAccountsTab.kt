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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AccountWallet
import com.example.data.EntryType
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import com.example.data.WalletType
import com.example.domain.ContraPaiseEngine
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.ui.components.categoryIcon
import com.example.ui.components.walletIcon
import com.example.ui.theme.LocalContraSurfaceTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object AnalyticsAccountFilterKeys {
    const val ALL = "ALL"
    const val SAVINGS_BANKS = "TYPE:BANK"
    const val CREDIT_CARDS = "TYPE:CREDIT_CARD"
    const val UPI_CASH = "TYPE:UPI_CASH"

    fun forWallet(walletId: String): String = "WALLET:$walletId"
}

internal fun filterEntriesByAccountSelection(
    entries: List<LedgerEntry>,
    wallets: List<AccountWallet>,
    filterKey: String
): List<LedgerEntry> {
    if (filterKey == AnalyticsAccountFilterKeys.ALL) return entries
    val walletById = wallets.associateBy { it.id }
    val walletByName = wallets.associateBy { it.name.trim().lowercase(Locale.US) }

    fun resolveWalletType(entry: LedgerEntry): WalletType? {
        return walletById[entry.walletId]?.walletTypeEnum
            ?: walletByName[entry.walletName.trim().lowercase(Locale.US)]?.walletTypeEnum
    }

    return when {
        filterKey == AnalyticsAccountFilterKeys.SAVINGS_BANKS ->
            entries.filter { resolveWalletType(it) == WalletType.BANK }
        filterKey == AnalyticsAccountFilterKeys.CREDIT_CARDS ->
            entries.filter { resolveWalletType(it) == WalletType.CREDIT_CARD }
        filterKey == AnalyticsAccountFilterKeys.UPI_CASH ->
            entries.filter {
                val t = resolveWalletType(it)
                t == WalletType.UPI || t == WalletType.CASH
            }
        filterKey.startsWith("WALLET:") -> {
            val targetId = filterKey.removePrefix("WALLET:")
            val targetName = walletById[targetId]?.name?.trim()?.lowercase(Locale.US)
            entries.filter {
                it.walletId == targetId ||
                    (!targetName.isNullOrEmpty() && it.walletName.trim().lowercase(Locale.US) == targetName)
            }
        }
        else -> entries
    }
}

internal data class AccountCategorySpend(
    val displayLabel: String,
    val baseCategory: LedgerCategory,
    val amountPaise: Long,
    val count: Int,
    val sharePct: Float
)

internal data class AccountPeriodSummary(
    val wallet: AccountWallet,
    val incomePaise: Long,
    val expensePaise: Long,
    val transferCount: Int,
    val entryCount: Int,
    val expenseSharePct: Float,
    val categories: List<AccountCategorySpend>
) {
    val netPaise: Long get() = incomePaise - expensePaise
}

internal fun computeAccountSummaries(
    entries: List<LedgerEntry>,
    wallets: List<AccountWallet>,
    window: CategoryWindow,
    currentMonthKey: String
): List<AccountPeriodSummary> {
    val monthFmt = SimpleDateFormat("yyyy-MM", Locale.US)
    val windowed = entries.filter {
        matchesAnalyticsWindow(monthFmt.format(Date(it.entryDateMillis)), window, currentMonthKey)
    }
    val totalAllExpenses = windowed
        .filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }
        .sumOf { it.amountPaise }

    return wallets.map { wallet ->
        val normName = wallet.name.trim().lowercase(Locale.US)
        val matched = windowed.filter {
            it.walletId == wallet.id ||
                (it.walletId.isBlank() && it.walletName.trim().lowercase(Locale.US) == normName)
        }
        val income = matched.filter { it.entryTypeEnum == EntryType.CREDIT_VARAVU }.sumOf { it.amountPaise }
        val debits = matched.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }
        val expense = debits.sumOf { it.amountPaise }
        val transfers = matched.count { it.entryTypeEnum == EntryType.CONTRA_OFFSET }

        val categories = debits
            .groupBy { it.effectiveCategoryLabel }
            .entries
            .map { (label, list) ->
                val sum = list.sumOf { it.amountPaise }
                AccountCategorySpend(
                    displayLabel = label,
                    baseCategory = list.first().categoryEnum,
                    amountPaise = sum,
                    count = list.size,
                    sharePct = if (expense > 0L) (sum.toDouble() / expense.toDouble()).toFloat() else 0f
                )
            }
            .sortedByDescending { it.amountPaise }

        AccountPeriodSummary(
            wallet = wallet,
            incomePaise = income,
            expensePaise = expense,
            transferCount = transfers,
            entryCount = matched.size,
            expenseSharePct = if (totalAllExpenses > 0L) (expense.toDouble() / totalAllExpenses.toDouble()).toFloat() else 0f,
            categories = categories
        )
    }.sortedWith(
        compareBy<AccountPeriodSummary> {
            when (it.wallet.walletTypeEnum) {
                WalletType.CREDIT_CARD -> 0
                WalletType.BANK -> 1
                WalletType.UPI -> 2
                WalletType.CASH -> 3
            }
        }.thenByDescending { it.expensePaise + it.incomePaise }
    )
}

@Composable
internal fun AccountsBreakdownTab(
    entries: List<LedgerEntry>,
    wallets: List<AccountWallet>,
    currentMonthKey: String,
    activeAccountFilterKey: String,
    onSelectAccountFilter: (String) -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    var window by remember { mutableStateOf(CategoryWindow.THIS_MONTH) }
    var expandedWalletId by remember { mutableStateOf<String?>(null) }

    val summaries = remember(entries, wallets, window, currentMonthKey) {
        computeAccountSummaries(entries, wallets, window, currentMonthKey)
    }

    val creditCardSummaries = remember(summaries) {
        summaries.filter { it.wallet.walletTypeEnum == WalletType.CREDIT_CARD }
    }
    val bankSummaries = remember(summaries) {
        summaries.filter { it.wallet.walletTypeEnum == WalletType.BANK }
    }
    val otherWalletSummaries = remember(summaries) {
        summaries.filter {
            it.wallet.walletTypeEnum != WalletType.CREDIT_CARD &&
                it.wallet.walletTypeEnum != WalletType.BANK
        }
    }

    val consolidatedIncome = remember(summaries) { summaries.sumOf { it.incomePaise } }
    val consolidatedExpense = remember(summaries) { summaries.sumOf { it.expensePaise } }
    val cardExpenseTotal = remember(creditCardSummaries) { creditCardSummaries.sumOf { it.expensePaise } }
    val bankExpenseTotal = remember(bankSummaries) { bankSummaries.sumOf { it.expensePaise } }
    val bankIncomeTotal = remember(bankSummaries) { bankSummaries.sumOf { it.incomePaise } }
    val transferCount = remember(summaries) { summaries.sumOf { it.transferCount } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("accounts_breakdown_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "accounts_window_chips") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(CategoryWindow.entries, key = { it.name }) { opt ->
                    FilterChip(
                        selected = window == opt,
                        onClick = { window = opt },
                        label = { Text(opt.label) },
                        modifier = Modifier.testTag("accounts_window_${opt.name.lowercase()}")
                    )
                }
            }
        }

        // Consolidated All Accounts Summary Card
        item(key = "consolidated_summary_card") {
            ContraCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("consolidated_accounts_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Consolidated (${window.label})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${bankSummaries.size} bank • ${creditCardSummaries.size} credit card • ${otherWalletSummaries.size} cash/UPI",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (activeAccountFilterKey != AnalyticsAccountFilterKeys.ALL) {
                            FilterChip(
                                selected = false,
                                onClick = { onSelectAccountFilter(AnalyticsAccountFilterKeys.ALL) },
                                label = { Text("Reset") },
                                modifier = Modifier.testTag("accounts_reset_filter_btn")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MetricMini("All Income", consolidatedIncome, tokens.receivableAccent)
                        MetricMini("All Expenses", consolidatedExpense, tokens.owedAccent)
                        val net = consolidatedIncome - consolidatedExpense
                        MetricMini(
                            label = "Net Cash Flow",
                            amountPaise = net,
                            valueColor = if (net >= 0L) tokens.receivableAccent else tokens.owedAccent
                        )
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    onSelectAccountFilter(AnalyticsAccountFilterKeys.CREDIT_CARDS)
                                }
                                .testTag("summary_credit_cards_bucket")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.CreditCard,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Credit Cards (${creditCardSummaries.size})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = ContraPaiseEngine.formatInr(cardExpenseTotal),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = tokens.owedAccent
                                )
                                Text(
                                    text = "Total spend • Tap to filter",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    onSelectAccountFilter(AnalyticsAccountFilterKeys.SAVINGS_BANKS)
                                }
                                .testTag("summary_savings_banks_bucket")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.AccountBalance,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Savings Banks (${bankSummaries.size})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = ContraPaiseEngine.formatInr(bankExpenseTotal),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = tokens.owedAccent
                                )
                                Text(
                                    text = "In: ${ContraPaiseEngine.formatInr(bankIncomeTotal)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.receivableAccent
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (transferCount > 0) {
                                "$transferCount self-transfer / card bill payment(s) marked as Contra Offset are excluded so spending is never double-counted."
                            } else {
                                "Tip: Record credit card bill payments and self-transfers between your savings accounts as 'Contra Offset' so they aren't double-counted as expenses."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (creditCardSummaries.isNotEmpty()) {
            item(key = "header_credit_cards") {
                Text(
                    text = "Credit Cards (${creditCardSummaries.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            items(creditCardSummaries, key = { "cc_${it.wallet.id}" }) { summary ->
                AccountSummaryCard(
                    summary = summary,
                    isExpanded = expandedWalletId == summary.wallet.id,
                    isFilterActive = activeAccountFilterKey == AnalyticsAccountFilterKeys.forWallet(summary.wallet.id),
                    onToggleExpand = {
                        expandedWalletId = if (expandedWalletId == summary.wallet.id) null else summary.wallet.id
                    },
                    onFilterAllCharts = {
                        val key = AnalyticsAccountFilterKeys.forWallet(summary.wallet.id)
                        onSelectAccountFilter(
                            if (activeAccountFilterKey == key) AnalyticsAccountFilterKeys.ALL else key
                        )
                    }
                )
            }
        }

        if (bankSummaries.isNotEmpty()) {
            item(key = "header_banks") {
                Text(
                    text = "Savings & Bank Accounts (${bankSummaries.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            items(bankSummaries, key = { "bank_${it.wallet.id}" }) { summary ->
                AccountSummaryCard(
                    summary = summary,
                    isExpanded = expandedWalletId == summary.wallet.id,
                    isFilterActive = activeAccountFilterKey == AnalyticsAccountFilterKeys.forWallet(summary.wallet.id),
                    onToggleExpand = {
                        expandedWalletId = if (expandedWalletId == summary.wallet.id) null else summary.wallet.id
                    },
                    onFilterAllCharts = {
                        val key = AnalyticsAccountFilterKeys.forWallet(summary.wallet.id)
                        onSelectAccountFilter(
                            if (activeAccountFilterKey == key) AnalyticsAccountFilterKeys.ALL else key
                        )
                    }
                )
            }
        }

        if (otherWalletSummaries.isNotEmpty()) {
            item(key = "header_other_wallets") {
                Text(
                    text = "Cash & UPI Wallets (${otherWalletSummaries.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            items(otherWalletSummaries, key = { "other_${it.wallet.id}" }) { summary ->
                AccountSummaryCard(
                    summary = summary,
                    isExpanded = expandedWalletId == summary.wallet.id,
                    isFilterActive = activeAccountFilterKey == AnalyticsAccountFilterKeys.forWallet(summary.wallet.id),
                    onToggleExpand = {
                        expandedWalletId = if (expandedWalletId == summary.wallet.id) null else summary.wallet.id
                    },
                    onFilterAllCharts = {
                        val key = AnalyticsAccountFilterKeys.forWallet(summary.wallet.id)
                        onSelectAccountFilter(
                            if (activeAccountFilterKey == key) AnalyticsAccountFilterKeys.ALL else key
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun AccountSummaryCard(
    summary: AccountPeriodSummary,
    isExpanded: Boolean,
    isFilterActive: Boolean,
    onToggleExpand: () -> Unit,
    onFilterAllCharts: () -> Unit
) {
    val tokens = LocalContraSurfaceTokens.current
    val pctShare = (summary.expenseSharePct * 100f).toInt()
    val isCard = summary.wallet.walletTypeEnum == WalletType.CREDIT_CARD

    ContraCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("account_summary_card_${summary.wallet.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (isCard) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = walletIcon(summary.wallet.walletTypeEnum),
                        contentDescription = null,
                        tint = if (isCard) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = summary.wallet.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isFilterActive) {
                            SemanticStatusPill(label = "Filtered", tone = BadgeTone.CONTRA)
                        }
                    }
                    Text(
                        text = "${summary.wallet.walletTypeEnum.displayName} • ${summary.entryCount} entries • $pctShare% of spend",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = ContraPaiseEngine.formatInr(summary.expensePaise),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = tokens.owedAccent
                    )
                    if (summary.incomePaise > 0L) {
                        Text(
                            text = "+${ContraPaiseEngine.formatInr(summary.incomePaise)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = tokens.receivableAccent
                        )
                    }
                }
            }

            if (summary.expensePaise > 0L) {
                LinearProgressIndicator(
                    progress = { summary.expenseSharePct.coerceIn(0.02f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onToggleExpand,
                    enabled = summary.categories.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("expand_account_cats_${summary.wallet.id}")
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isExpanded) "Hide Categories" else "Categories (${summary.categories.size})",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onFilterAllCharts,
                    border = if (isFilterActive) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("filter_charts_account_${summary.wallet.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.FilterAlt,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isFilterActive) "Show All" else "Filter Charts",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isExpanded && summary.categories.isNotEmpty()) {
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    summary.categories.forEach { catSlice ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = categoryIcon(catSlice.baseCategory),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = catSlice.displayLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${catSlice.count} txn • ${(catSlice.sharePct * 100f).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = ContraPaiseEngine.formatInr(catSlice.amountPaise),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = tokens.owedAccent
                            )
                        }
                    }
                }
            }
        }
    }
}
