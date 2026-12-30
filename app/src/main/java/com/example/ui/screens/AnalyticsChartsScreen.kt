package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BudgetPeriod
import com.example.data.EntryType
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import com.example.data.MonthlyBudget
import com.example.data.WalletType
import com.example.domain.ContraPaiseEngine
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.ui.components.categoryIcon
import com.example.ui.components.formatShortDate
import com.example.ui.theme.LocalContraSurfaceTokens
import com.example.viewmodel.ContraDashboardData
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private data class PeriodTrendBucket(
    val key: String,
    val shortLabel: String,
    val fullLabel: String,
    val incomePaise: Long,
    val expensePaise: Long,
    val onlinePaise: Long,
    val onlineCount: Int
)

private data class CategorySlice(
    val category: LedgerCategory,
    val displayLabel: String,
    val amountPaise: Long,
    val entryCount: Int,
    val sharePct: Float,
    val color: Color
)

private data class PersonSpendRank(
    val personName: String,
    val totalPaise: Long,
    val entryCount: Int,
    val sharePct: Float,
    val diffFromAveragePaise: Long
)

private enum class TrendGranularity(val label: String) {
    MONTHLY_6("Monthly (6M)"),
    MONTHLY_12("Monthly (12M)"),
    YEARLY("Yearly")
}

internal enum class CategoryWindow(val label: String) {
    LAST_MONTH("Last Month"),
    THIS_MONTH("This Month"),
    THIS_QUARTER("This Quarter"),
    LAST_6_MONTHS("Last 6 Months"),
    THIS_YEAR("This Year"),
    ALL_TIME("All Time")
}

internal fun matchesAnalyticsWindow(
    entryMonthKey: String,
    window: CategoryWindow,
    currentMonthKey: String
): Boolean {
    if (window == CategoryWindow.ALL_TIME) return true
    val curParts = currentMonthKey.split("-")
    val curYear = curParts.getOrNull(0)?.toIntOrNull() ?: return true
    val curMonth = curParts.getOrNull(1)?.toIntOrNull() ?: return true
    val entParts = entryMonthKey.split("-")
    val entYear = entParts.getOrNull(0)?.toIntOrNull() ?: return false
    val entMonth = entParts.getOrNull(1)?.toIntOrNull() ?: return false

    val curYm = curYear * 12 + (curMonth - 1)
    val entYm = entYear * 12 + (entMonth - 1)

    return when (window) {
        CategoryWindow.LAST_MONTH -> entYm == curYm - 1
        CategoryWindow.THIS_MONTH -> entYm == curYm
        CategoryWindow.THIS_QUARTER -> entYear == curYear && ((entMonth - 1) / 3) == ((curMonth - 1) / 3)
        CategoryWindow.LAST_6_MONTHS -> entYm in (curYm - 5)..curYm
        CategoryWindow.THIS_YEAR -> entYear == curYear
        CategoryWindow.ALL_TIME -> true
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsChartsScreen(
    data: ContraDashboardData,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedAccountFilterKey by remember { mutableStateOf(AnalyticsAccountFilterKeys.ALL) }
    val tabTitles = listOf("Trend", "Compare", "Items", "Person", "Accounts")

    val allWallets = remember(data.wallets) { data.wallets.map { it.wallet } }
    val hasCreditCards = remember(allWallets) { allWallets.any { it.walletTypeEnum == WalletType.CREDIT_CARD } }
    val hasBanks = remember(allWallets) { allWallets.any { it.walletTypeEnum == WalletType.BANK } }
    val filteredEntries = remember(data.entries, allWallets, selectedAccountFilterKey) {
        filterEntriesByAccountSelection(data.entries, allWallets, selectedAccountFilterKey)
    }

    val selfDisplayName = remember(data.profile) {
        data.profile?.displayName?.trim()?.substringBefore(" ")?.takeIf { it.isNotEmpty() } ?: "Self"
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Charts & Comparisons") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("charts_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent
            ) {
                tabTitles.forEachIndexed { index, label ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        icon = {
                            Icon(
                                imageVector = when (index) {
                                    0 -> Icons.Default.BarChart
                                    1 -> Icons.Default.CompareArrows
                                    2 -> Icons.Default.PieChart
                                    3 -> Icons.Default.Group
                                    else -> Icons.Default.AccountBalance
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier.testTag("charts_tab_$index")
                    )
                }
            }

            if (selectedTab != 4 && allWallets.size > 1) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "acct_filter_all") {
                        FilterChip(
                            selected = selectedAccountFilterKey == AnalyticsAccountFilterKeys.ALL,
                            onClick = { selectedAccountFilterKey = AnalyticsAccountFilterKeys.ALL },
                            label = { Text("All Accounts") },
                            modifier = Modifier.testTag("charts_acct_all")
                        )
                    }
                    if (hasCreditCards) {
                        item(key = "acct_filter_cards") {
                            FilterChip(
                                selected = selectedAccountFilterKey == AnalyticsAccountFilterKeys.CREDIT_CARDS,
                                onClick = { selectedAccountFilterKey = AnalyticsAccountFilterKeys.CREDIT_CARDS },
                                leadingIcon = {
                                    Icon(Icons.Default.CreditCard, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("Credit Cards") },
                                modifier = Modifier.testTag("charts_acct_credit_cards")
                            )
                        }
                    }
                    if (hasBanks) {
                        item(key = "acct_filter_banks") {
                            FilterChip(
                                selected = selectedAccountFilterKey == AnalyticsAccountFilterKeys.SAVINGS_BANKS,
                                onClick = { selectedAccountFilterKey = AnalyticsAccountFilterKeys.SAVINGS_BANKS },
                                leadingIcon = {
                                    Icon(Icons.Default.AccountBalance, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("Savings") },
                                modifier = Modifier.testTag("charts_acct_savings")
                            )
                        }
                    }
                    items(allWallets, key = { "acct_filter_${it.id}" }) { wallet ->
                        val key = AnalyticsAccountFilterKeys.forWallet(wallet.id)
                        FilterChip(
                            selected = selectedAccountFilterKey == key,
                            onClick = { selectedAccountFilterKey = key },
                            label = { Text(wallet.name, maxLines = 1) },
                            modifier = Modifier.testTag("charts_acct_wallet_${wallet.id}")
                        )
                    }
                }
            }

            when (selectedTab) {
                0 -> SpendingTrendTab(entries = filteredEntries)
                1 -> PeriodComparisonTab(entries = filteredEntries)
                2 -> CategoriesAndOnlineTab(
                    entries = filteredEntries,
                    currentMonthKey = data.currentMonthKey
                )
                3 -> SpendByPersonTab(
                    entries = filteredEntries,
                    budgets = data.budgets.map { it.budget },
                    currentMonthKey = data.currentMonthKey,
                    selfDisplayName = selfDisplayName
                )
                else -> AccountsBreakdownTab(
                    entries = data.entries,
                    wallets = allWallets,
                    currentMonthKey = data.currentMonthKey,
                    activeAccountFilterKey = selectedAccountFilterKey,
                    onSelectAccountFilter = { newKey ->
                        selectedAccountFilterKey = newKey
                        if (newKey != AnalyticsAccountFilterKeys.ALL) {
                            selectedTab = 2 // Jump right into Items/Categories filtered by that card or savings account!
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun SpendingTrendTab(entries: List<LedgerEntry>) {
    val tokens = LocalContraSurfaceTokens.current
    var granularity by remember { mutableStateOf(TrendGranularity.MONTHLY_6) }

    val buckets = remember(entries, granularity) {
        buildTrendBuckets(entries, granularity)
    }

    var selectedBucketIndex by remember(granularity, buckets.size) {
        mutableIntStateOf((buckets.size - 1).coerceAtLeast(0))
    }
    val focusedBucket = buckets.getOrNull(selectedBucketIndex) ?: buckets.lastOrNull()

    val totalPeriodIncome = remember(buckets) { buckets.sumOf { it.incomePaise } }
    val totalPeriodExpense = remember(buckets) { buckets.sumOf { it.expensePaise } }
    val totalPeriodOnline = remember(buckets) { buckets.sumOf { it.onlinePaise } }
    val avgExpensePaise = remember(buckets, totalPeriodExpense) {
        if (buckets.isEmpty()) 0L else totalPeriodExpense / buckets.size.toLong()
    }
    val peakBucket = remember(buckets) { buckets.maxByOrNull { it.expensePaise } }

    // Compare most recent two buckets for trend badge
    val deltaFromPrev = remember(buckets) {
        if (buckets.size >= 2) {
            buckets.last().expensePaise - buckets[buckets.size - 2].expensePaise
        } else 0L
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "granularity_row") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(TrendGranularity.entries) { option ->
                    FilterChip(
                        selected = granularity == option,
                        onClick = { granularity = option },
                        label = { Text(option.label) },
                        modifier = Modifier.testTag("trend_filter_${option.name.lowercase()}")
                    )
                }
            }
        }

        // KPI Summary Strip
        item(key = "trend_kpis") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ContraCard(modifier = Modifier.weight(1f)) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Total Expenses",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = ContraPaiseEngine.formatInr(totalPeriodExpense),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = tokens.owedAccent
                        )
                        Text(
                            text = "Avg ${ContraPaiseEngine.formatInr(avgExpensePaise)} / ${if (granularity == TrendGranularity.YEARLY) "yr" else "mo"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                ContraCard(modifier = Modifier.weight(1f)) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Total Income",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = ContraPaiseEngine.formatInr(totalPeriodIncome),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = tokens.receivableAccent
                        )
                        val net = totalPeriodIncome - totalPeriodExpense
                        Text(
                            text = "Net ${if (net >= 0L) "+" else "-"}${ContraPaiseEngine.formatInr(abs(net))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (net >= 0L) tokens.receivableAccent else tokens.owedAccent
                        )
                    }
                }
            }
        }

        // Bar + Trend Line Chart Card
        item(key = "trend_chart_card") {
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
                                text = if (granularity == TrendGranularity.YEARLY) "Yearly Income vs Spending Trend" else "Monthly Income vs Spending Trend",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Tap any period pill below to inspect exact figures",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (deltaFromPrev != 0L) {
                            SemanticStatusPill(
                                label = if (deltaFromPrev > 0L) "+${ContraPaiseEngine.formatInr(deltaFromPrev)}" else "-${ContraPaiseEngine.formatInr(abs(deltaFromPrev))}",
                                tone = if (deltaFromPrev > 0L) BadgeTone.OWED else BadgeTone.RECEIVABLE,
                                icon = if (deltaFromPrev > 0L) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown
                            )
                        }
                    }

                    // Legend
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LegendDot(color = tokens.receivableAccent, label = "Income")
                        LegendDot(color = tokens.owedAccent, label = "Expenses")
                        LegendDot(color = MaterialTheme.colorScheme.primary, label = "Spend Trend")
                    }

                    IncomeExpenseTrendCanvas(
                        buckets = buckets,
                        selectedIndex = selectedBucketIndex,
                        incomeColor = tokens.receivableAccent,
                        expenseColor = tokens.owedAccent,
                        trendLineColor = MaterialTheme.colorScheme.primary,
                        gridColor = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                    )

                    // Interactive period selector chips
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(buckets) { idx, bucket ->
                            FilterChip(
                                selected = idx == selectedBucketIndex,
                                onClick = { selectedBucketIndex = idx },
                                label = { Text(bucket.shortLabel) }
                            )
                        }
                    }

                    // Focused Period Breakdown Strip
                    if (focusedBucket != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${focusedBucket.fullLabel} Snapshot",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    MetricMini("Income", focusedBucket.incomePaise, tokens.receivableAccent)
                                    MetricMini("Expenses", focusedBucket.expensePaise, tokens.owedAccent)
                                    MetricMini("Online", focusedBucket.onlinePaise, MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Dedicated Online Purchase Highlight Card
        item(key = "online_purchase_highlight") {
            val onlineSharePct = if (totalPeriodExpense > 0L) {
                ((totalPeriodOnline * 100L) / totalPeriodExpense).toInt()
            } else 0
            ContraCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ShoppingBag,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Online Purchases (${granularity.label})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${buckets.sumOf { it.onlineCount }} online orders • $onlineSharePct% of total spending",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = ContraPaiseEngine.formatInr(totalPeriodOnline),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (peakBucket != null && peakBucket.expensePaise > 0L) {
            item(key = "peak_period_note") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Highest Spending Period", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(peakBucket.fullLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = ContraPaiseEngine.formatInr(peakBucket.expensePaise),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                            color = tokens.owedAccent
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IncomeExpenseTrendCanvas(
    buckets: List<PeriodTrendBucket>,
    selectedIndex: Int,
    incomeColor: Color,
    expenseColor: Color,
    trendLineColor: Color,
    gridColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (buckets.isEmpty()) return@Canvas
        val w = size.width
        val h = size.height
        val padTop = 14.dp.toPx()
        val padBottom = 16.dp.toPx()
        val chartH = (h - padTop - padBottom).coerceAtLeast(1f)

        val maxVal = buckets.maxOf { maxOf(it.incomePaise, it.expensePaise) }.coerceAtLeast(100L)

        // Subtle horizontal guide lines
        for (i in 0..3) {
            val y = padTop + (chartH * i / 3f)
            drawLine(
                color = gridColor.copy(alpha = 0.45f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        val slotW = w / buckets.size.toFloat()
        val barGroupW = (slotW * 0.66f).coerceAtMost(38.dp.toPx())
        val singleBarW = (barGroupW / 2.2f).coerceAtLeast(4.dp.toPx())
        val gapW = (barGroupW - singleBarW * 2f).coerceAtLeast(2.dp.toPx())

        val trendPoints = mutableListOf<Offset>()

        buckets.forEachIndexed { idx, bucket ->
            val centerX = slotW * idx + slotW / 2f
            val isSelected = idx == selectedIndex
            val alpha = if (isSelected) 1f else 0.62f

            if (isSelected) {
                drawRoundRect(
                    color = trendLineColor.copy(alpha = 0.08f),
                    topLeft = Offset(slotW * idx + 2.dp.toPx(), padTop - 4.dp.toPx()),
                    size = Size((slotW - 4.dp.toPx()).coerceAtLeast(2f), chartH + 8.dp.toPx()),
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                )
            }

            val incRatio = (bucket.incomePaise.toDouble() / maxVal.toDouble()).toFloat().coerceIn(0f, 1f)
            val expRatio = (bucket.expensePaise.toDouble() / maxVal.toDouble()).toFloat().coerceIn(0f, 1f)

            val incH = (chartH * incRatio).coerceAtLeast(if (bucket.incomePaise > 0L) 3.dp.toPx() else 0f)
            val expH = (chartH * expRatio).coerceAtLeast(if (bucket.expensePaise > 0L) 3.dp.toPx() else 0f)

            val leftStart = centerX - (singleBarW * 2f + gapW) / 2f

            if (incH > 0f) {
                drawRoundRect(
                    color = incomeColor.copy(alpha = alpha),
                    topLeft = Offset(leftStart, padTop + chartH - incH),
                    size = Size(singleBarW, incH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }
            if (expH > 0f) {
                drawRoundRect(
                    color = expenseColor.copy(alpha = alpha),
                    topLeft = Offset(leftStart + singleBarW + gapW, padTop + chartH - expH),
                    size = Size(singleBarW, expH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }

            trendPoints += Offset(centerX, padTop + chartH - expH)
        }

        // Draw expense trend polyline connecting bucket peaks
        if (trendPoints.size >= 2) {
            val path = Path().apply {
                moveTo(trendPoints.first().x, trendPoints.first().y)
                for (i in 1 until trendPoints.size) {
                    lineTo(trendPoints[i].x, trendPoints[i].y)
                }
            }
            drawPath(
                path = path,
                color = trendLineColor,
                style = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
        trendPoints.forEachIndexed { idx, pt ->
            drawCircle(
                color = trendLineColor,
                radius = if (idx == selectedIndex) 5.dp.toPx() else 3.2.dp.toPx(),
                center = pt
            )
        }
    }
}

@Composable
private fun CategoriesAndOnlineTab(
    entries: List<LedgerEntry>,
    currentMonthKey: String
) {
    val tokens = LocalContraSurfaceTokens.current
    var window by remember { mutableStateOf(CategoryWindow.THIS_MONTH) }

    val filteredDebits = remember(entries, window, currentMonthKey) {
        val monthFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        entries.filter { e ->
            e.entryTypeEnum == EntryType.DEBIT_SELAVU &&
                matchesAnalyticsWindow(monthFmt.format(Date(e.entryDateMillis)), window, currentMonthKey)
        }
    }

    val totalSpendPaise = remember(filteredDebits) { filteredDebits.sumOf { it.amountPaise } }
    val palette = listOf(
        Color(0xFF00796B),
        Color(0xFFE65100),
        Color(0xFF3949AB),
        Color(0xFFC2185B),
        Color(0xFF00838F),
        Color(0xFF558B2F),
        Color(0xFF6A1B9A),
        Color(0xFFD84315),
        Color(0xFF455A64)
    )

    val slices = remember(filteredDebits, totalSpendPaise) {
        filteredDebits
            .groupBy { it.effectiveCategoryLabel }
            .entries
            .map { (label, list) ->
                val sum = list.sumOf { it.amountPaise }
                val baseCat = list.first().categoryEnum
                Triple(label to baseCat, sum, list.size)
            }
            .sortedByDescending { it.second }
            .mapIndexed { idx, (labelAndCat, sum, count) ->
                val share = if (totalSpendPaise > 0L) (sum.toDouble() / totalSpendPaise.toDouble()).toFloat() else 0f
                CategorySlice(
                    category = labelAndCat.second,
                    displayLabel = labelAndCat.first,
                    amountPaise = sum,
                    entryCount = count,
                    sharePct = share,
                    color = palette[idx % palette.size]
                )
            }
    }

    val onlineEntries = remember(filteredDebits) {
        filteredDebits.filter { it.categoryEnum == LedgerCategory.ONLINE_SHOPPING }
            .sortedByDescending { it.entryDateMillis }
    }

    var showSmartItemsView by remember { mutableStateOf(true) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "cat_window_chips") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CategoryWindow.entries) { opt ->
                        FilterChip(
                            selected = window == opt,
                            onClick = { window = opt },
                            label = { Text(opt.label) },
                            modifier = Modifier.testTag("items_window_${opt.name.lowercase()}")
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = showSmartItemsView,
                        onClick = { showSmartItemsView = true },
                        label = { Text("Smart Grouped Items") },
                        modifier = Modifier.testTag("items_view_smart_grouped")
                    )
                    FilterChip(
                        selected = !showSmartItemsView,
                        onClick = { showSmartItemsView = false },
                        label = { Text("Categories & Online") },
                        modifier = Modifier.testTag("items_view_categories")
                    )
                }
            }
        }

        if (showSmartItemsView) {
            item(key = "smart_grouped_items_section") {
                GroupedExpenseItemsList(
                    filteredDebits = filteredDebits,
                    windowLabel = window.label
                )
            }
        } else {
        item(key = "donut_card") {
            ContraCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Spending Breakdown (${window.label})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (slices.isEmpty()) {
                        Text(
                            text = "No expenses recorded in ${window.label.lowercase()} yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier.size(196.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val strokePx = 28.dp.toPx()
                                val arcSize = Size(size.width - strokePx, size.height - strokePx)
                                val topLeft = Offset(strokePx / 2f, strokePx / 2f)
                                var startAngle = -90f
                                slices.forEach { slice ->
                                    val sweep = (slice.sharePct * 360f).coerceAtLeast(2f)
                                    drawArc(
                                        color = slice.color,
                                        startAngle = startAngle,
                                        sweepAngle = (sweep - 1.5f).coerceAtLeast(1f),
                                        useCenter = false,
                                        topLeft = topLeft,
                                        size = arcSize,
                                        style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                                    )
                                    startAngle += sweep
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Total Spend",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = ContraPaiseEngine.formatInr(totalSpendPaise),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        items(slices, key = { it.displayLabel }) { slice ->
            val pctInt = (slice.sharePct * 100f).toInt()
            ContraCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(slice.color.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = categoryIcon(slice.category),
                                contentDescription = null,
                                tint = slice.color,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = slice.displayLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${slice.entryCount} ${if (slice.entryCount == 1) "expense" else "expenses"} • $pctInt% of spend",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = ContraPaiseEngine.formatInr(slice.amountPaise),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                    LinearProgressIndicator(
                        progress = { slice.sharePct.coerceIn(0f, 1f) },
                        color = slice.color,
                        trackColor = slice.color.copy(alpha = 0.14f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }
        }

        if (onlineEntries.isNotEmpty()) {
            item(key = "online_orders_header") {
                Text(
                    text = "Recent Online Purchases (${onlineEntries.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            items(onlineEntries.take(8), key = { "online_${it.id}" }) { order ->
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(order.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val by = order.spentByName?.takeIf { it.isNotBlank() }?.let { "By $it • " } ?: ""
                            Text(
                                text = "$by${order.walletName} • ${formatShortDate(order.entryDateMillis)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = ContraPaiseEngine.formatInr(order.amountPaise),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                            color = tokens.owedAccent
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SpendByPersonTab(
    entries: List<LedgerEntry>,
    budgets: List<MonthlyBudget>,
    currentMonthKey: String,
    selfDisplayName: String
) {
    val tokens = LocalContraSurfaceTokens.current
    // Filter keys: CategoryWindow.name or "BUDGET:<budgetId>"
    var selectedScopeKey by remember { mutableStateOf(CategoryWindow.THIS_MONTH.name) }

    val selectedBudget = remember(selectedScopeKey, budgets) {
        if (selectedScopeKey.startsWith("BUDGET:")) {
            val id = selectedScopeKey.removePrefix("BUDGET:")
            budgets.firstOrNull { it.id == id }
        } else null
    }
    val selectedTimeWindow = remember(selectedScopeKey) {
        CategoryWindow.entries.firstOrNull { it.name == selectedScopeKey }
    }

    val scopedDebits = remember(entries, selectedTimeWindow, selectedBudget, currentMonthKey) {
        val monthFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        entries.filter { e ->
            if (e.entryTypeEnum != EntryType.DEBIT_SELAVU) return@filter false
            when {
                selectedTimeWindow != null ->
                    matchesAnalyticsWindow(monthFmt.format(Date(e.entryDateMillis)), selectedTimeWindow, currentMonthKey)
                selectedBudget != null -> {
                    when (selectedBudget.budgetPeriodEnum) {
                        BudgetPeriod.OCCASION -> e.budgetId == selectedBudget.id
                        BudgetPeriod.WEEKLY -> {
                            val wk = selectedBudget.weekKey ?: com.example.data.BillFrequency.currentWeekKey()
                            val entryWk = com.example.data.BillFrequency.weekKeyForMillis(e.entryDateMillis)
                            e.budgetId == selectedBudget.id || (e.budgetId.isNullOrBlank() && e.categoryEnum == selectedBudget.categoryEnum && entryWk == wk)
                        }
                        BudgetPeriod.MONTHLY -> {
                            e.budgetId == selectedBudget.id ||
                                (e.budgetId.isNullOrBlank() && e.categoryEnum == selectedBudget.categoryEnum && monthFmt.format(Date(e.entryDateMillis)) == selectedBudget.monthKey)
                        }
                    }
                }
                else -> true
            }
        }
    }

    val rankings = remember(scopedDebits, selfDisplayName) {
        val grouped = scopedDebits.groupBy { entry ->
            entry.spentByName?.trim()?.takeIf { it.isNotEmpty() } ?: selfDisplayName
        }
        val total = scopedDebits.sumOf { it.amountPaise }
        val avg = if (grouped.isNotEmpty()) total / grouped.size.toLong() else 0L
        grouped.entries
            .map { (person, list) ->
                val sum = list.sumOf { it.amountPaise }
                val share = if (total > 0L) (sum.toDouble() / total.toDouble()).toFloat() else 0f
                PersonSpendRank(
                    personName = person,
                    totalPaise = sum,
                    entryCount = list.size,
                    sharePct = share,
                    diffFromAveragePaise = sum - avg
                )
            }
            .sortedByDescending { it.totalPaise }
    }

    val totalScopedPaise = remember(scopedDebits) { scopedDebits.sumOf { it.amountPaise } }
    val avgPerPersonPaise = remember(rankings, totalScopedPaise) {
        if (rankings.isEmpty()) 0L else totalScopedPaise / rankings.size.toLong()
    }
    val topSpender = rankings.firstOrNull()
    val lowestSpender = rankings.lastOrNull()
    val maxPersonPaise = (topSpender?.totalPaise ?: 1L).coerceAtLeast(1L)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Scope filter chips: All, This Month, This Year, + Every Budget/Occasion
        item(key = "person_scope_chips") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Compare Spend Per Person In:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CategoryWindow.entries, key = { it.name }) { opt ->
                        FilterChip(
                            selected = selectedScopeKey == opt.name,
                            onClick = { selectedScopeKey = opt.name },
                            label = { Text(opt.label) },
                            modifier = Modifier.testTag("person_scope_${opt.name.lowercase()}")
                        )
                    }
                    items(budgets, key = { it.id }) { budget ->
                        val chipKey = "BUDGET:${budget.id}"
                        FilterChip(
                            selected = selectedScopeKey == chipKey,
                            onClick = { selectedScopeKey = chipKey },
                            label = { Text(budget.displayTitle) }
                        )
                    }
                }
            }
        }

        if (rankings.isEmpty()) {
            item(key = "empty_person_state") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("No Expenses in This Scope Yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "When recording any expense, pick a person under \"Spent By (Person in Budget)\" (e.g. Self, Spouse, Mom, Dad, Kids) to compare who spent more or less.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            // Who Spent Most vs Who Spent Least Banner
            item(key = "who_spent_most_least") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ContraCard(modifier = Modifier.weight(1f)) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            SemanticStatusPill(
                                label = "Spent Most",
                                tone = BadgeTone.OWED,
                                icon = Icons.AutoMirrored.Filled.TrendingUp
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = topSpender?.personName ?: "-",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = ContraPaiseEngine.formatInr(topSpender?.totalPaise ?: 0L),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = tokens.owedAccent
                            )
                            Text(
                                text = "${((topSpender?.sharePct ?: 0f) * 100f).toInt()}% of spend",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    ContraCard(modifier = Modifier.weight(1f)) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            SemanticStatusPill(
                                label = "Spent Least",
                                tone = BadgeTone.RECEIVABLE,
                                icon = Icons.AutoMirrored.Filled.TrendingDown
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = lowestSpender?.personName ?: "-",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = ContraPaiseEngine.formatInr(lowestSpender?.totalPaise ?: 0L),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = tokens.receivableAccent
                            )
                            Text(
                                text = "${((lowestSpender?.sharePct ?: 0f) * 100f).toInt()}% of spend",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Spread & Average Summary Card
            item(key = "spread_avg_summary") {
                val spreadPaise = (topSpender?.totalPaise ?: 0L) - (lowestSpender?.totalPaise ?: 0L)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, tokens.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MetricMini("Total", totalScopedPaise, MaterialTheme.colorScheme.onSurface)
                        MetricMini("Avg / Person", avgPerPersonPaise, MaterialTheme.colorScheme.primary)
                        MetricMini("More vs Less Gap", spreadPaise, tokens.owedAccent)
                    }
                }
            }

            // Ranked Person Comparison Cards
            itemsIndexed(rankings, key = { _, item -> item.personName }) { index, person ->
                val isTop = index == 0 && rankings.size > 1
                val isLowest = index == rankings.lastIndex && rankings.size > 1
                val barRatio = (person.totalPaise.toDouble() / maxPersonPaise.toDouble()).toFloat().coerceIn(0.04f, 1f)
                val barColor = when {
                    isTop -> tokens.owedAccent
                    isLowest -> tokens.receivableAccent
                    else -> MaterialTheme.colorScheme.primary
                }

                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(barColor.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "#${index + 1}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = barColor
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = person.personName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (isTop) {
                                        SemanticStatusPill(label = "Highest", tone = BadgeTone.OWED)
                                    } else if (isLowest) {
                                        SemanticStatusPill(label = "Lowest", tone = BadgeTone.RECEIVABLE)
                                    }
                                }
                                Text(
                                    text = "${person.entryCount} ${if (person.entryCount == 1) "entry" else "entries"} • ${(person.sharePct * 100f).toInt()}% share",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = ContraPaiseEngine.formatInr(person.totalPaise),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                                if (rankings.size > 1 && person.diffFromAveragePaise != 0L) {
                                    val isAbove = person.diffFromAveragePaise > 0L
                                    Text(
                                        text = "${if (isAbove) "+" else "-"}${ContraPaiseEngine.formatInr(abs(person.diffFromAveragePaise))} vs avg",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = if (isAbove) tokens.owedAccent else tokens.receivableAccent
                                    )
                                }
                            }
                        }

                        LinearProgressIndicator(
                            progress = { barRatio },
                            color = barColor,
                            trackColor = barColor.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun MetricMini(label: String, amountPaise: Long, valueColor: Color) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = ContraPaiseEngine.formatInr(amountPaise),
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = valueColor
        )
    }
}

private fun buildTrendBuckets(
    entries: List<LedgerEntry>,
    granularity: TrendGranularity
): List<PeriodTrendBucket> {
    val monthKeyFmt = SimpleDateFormat("yyyy-MM", Locale.US)
    val shortMonthFmt = SimpleDateFormat("MMM", Locale.US)
    val fullMonthFmt = SimpleDateFormat("MMMM yyyy", Locale.US)
    val yearFmt = SimpleDateFormat("yyyy", Locale.US)

    if (granularity == TrendGranularity.YEARLY) {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val yearsFromEntries = entries.mapNotNull {
            yearFmt.format(Date(it.entryDateMillis)).toIntOrNull()
        }
        val minYear = (yearsFromEntries.minOrNull() ?: (currentYear - 2)).coerceAtMost(currentYear - 2)
        val maxYear = (yearsFromEntries.maxOrNull() ?: currentYear).coerceAtLeast(currentYear)
        return (minYear..maxYear).map { yr ->
            val key = yr.toString()
            val matching = entries.filter { yearFmt.format(Date(it.entryDateMillis)) == key }
            val income = matching.filter { it.entryTypeEnum == EntryType.CREDIT_VARAVU }.sumOf { it.amountPaise }
            val expense = matching.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }.sumOf { it.amountPaise }
            val online = matching.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU && it.categoryEnum == LedgerCategory.ONLINE_SHOPPING }
            PeriodTrendBucket(
                key = key,
                shortLabel = key,
                fullLabel = "Year $key",
                incomePaise = income,
                expensePaise = expense,
                onlinePaise = online.sumOf { it.amountPaise },
                onlineCount = online.size
            )
        }
    }

    val monthCount = if (granularity == TrendGranularity.MONTHLY_12) 12 else 6
    val cal = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1)
        add(Calendar.MONTH, -(monthCount - 1))
    }

    return (0 until monthCount).map {
        val date = cal.time
        val key = monthKeyFmt.format(date)
        val shortLabel = shortMonthFmt.format(date)
        val fullLabel = fullMonthFmt.format(date)
        val matching = entries.filter { monthKeyFmt.format(Date(it.entryDateMillis)) == key }
        val income = matching.filter { it.entryTypeEnum == EntryType.CREDIT_VARAVU }.sumOf { it.amountPaise }
        val expense = matching.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }.sumOf { it.amountPaise }
        val online = matching.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU && it.categoryEnum == LedgerCategory.ONLINE_SHOPPING }
        cal.add(Calendar.MONTH, 1)
        PeriodTrendBucket(
            key = key,
            shortLabel = shortLabel,
            fullLabel = fullLabel,
            incomePaise = income,
            expensePaise = expense,
            onlinePaise = online.sumOf { it.amountPaise },
            onlineCount = online.size
        )
    }
}
