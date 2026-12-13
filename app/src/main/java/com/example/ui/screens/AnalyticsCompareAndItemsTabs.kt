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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.EntryType
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import com.example.domain.ContraPaiseEngine
import com.example.domain.ExpenseItemGroup
import com.example.domain.ExpenseItemNormalizer
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.ui.components.categoryIcon
import com.example.ui.components.formatShortDate
import com.example.ui.theme.LocalContraSurfaceTokens
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

private enum class ComparisonPeriodMode(val label: String) {
    MONTH("Month"),
    QUARTER("Quarter"),
    YEAR("Year")
}

private data class PeriodWindow(
    val label: String,
    val startMillis: Long,
    val endExclusiveMillis: Long
)

private data class ComparisonDeltaRow(
    val key: String,
    val title: String,
    val category: LedgerCategory,
    val previousPaise: Long,
    val currentPaise: Long,
    val previousCount: Int,
    val currentCount: Int
) {
    val deltaPaise: Long get() = currentPaise - previousPaise
}

private data class PeriodComparisonSnapshot(
    val previousWindow: PeriodWindow,
    val currentWindow: PeriodWindow,
    val prevExpensePaise: Long,
    val currExpensePaise: Long,
    val prevIncomePaise: Long,
    val currIncomePaise: Long,
    val prevNetPaise: Long,
    val currNetPaise: Long,
    val categoryDeltas: List<ComparisonDeltaRow>,
    val itemDeltas: List<ComparisonDeltaRow>
)

@Composable
fun GroupedExpenseItemsList(
    filteredDebits: List<LedgerEntry>,
    windowLabel: String,
    modifier: Modifier = Modifier
) {
    val tokens = LocalContraSurfaceTokens.current
    val groups = remember(filteredDebits) {
        ExpenseItemNormalizer.groupDebitEntriesByItem(filteredDebits)
    }
    val totalSpendPaise = remember(groups) { groups.sumOf { it.totalPaise } }
    var expandedGroupName by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ContraCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocalOffer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Smart Expense Items ($windowLabel)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    SemanticStatusPill(
                        label = "${groups.size} items",
                        tone = BadgeTone.CONTRA
                    )
                }
                Text(
                    text = "Entries like \"chicken 1 kg\" & \"chicken 4 kg\" auto-group under Chicken, and \"veg\" / \"vegetables\" group under Vegetables. Tap any item to inspect entries.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (groups.isNotEmpty()) {
                    val top = groups.first()
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Top Item Group",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "${top.canonicalName} (${top.entryCount} ${if (top.entryCount == 1) "entry" else "entries"})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Text(
                                text = ContraPaiseEngine.formatInr(top.totalPaise),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }

        if (groups.isEmpty()) {
            ContraCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "No expenses logged in ${windowLabel.lowercase(Locale.US)} yet. Add expenses like \"chicken 1 kg\" or \"veg\" to see smart grouping here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(18.dp)
                )
            }
        } else {
            groups.forEach { group ->
                val isExpanded = expandedGroupName == group.canonicalName
                val share = if (totalSpendPaise > 0L) {
                    (group.totalPaise.toDouble() / totalSpendPaise.toDouble()).toFloat().coerceIn(0f, 1f)
                } else 0f
                val pctInt = (share * 100f).toInt()

                ExpenseItemGroupCard(
                    group = group,
                    share = share,
                    sharePctInt = pctInt,
                    expanded = isExpanded,
                    owedColor = tokens.owedAccent,
                    onToggleExpand = {
                        expandedGroupName = if (isExpanded) null else group.canonicalName
                    }
                )
            }
        }
    }
}

@Composable
private fun ExpenseItemGroupCard(
    group: ExpenseItemGroup,
    share: Float,
    sharePctInt: Int,
    expanded: Boolean,
    owedColor: Color,
    onToggleExpand: () -> Unit
) {
    ContraCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleExpand)
            .testTag("grouped_item_card_${group.canonicalName.lowercase(Locale.US).replace(" ", "_")}")
    ) {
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
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categoryIcon(group.primaryCategory),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.canonicalName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${group.entryCount} ${if (group.entryCount == 1) "purchase" else "purchases"} • Avg ${ContraPaiseEngine.formatInr(group.averagePaise)} • $sharePctInt%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = ContraPaiseEngine.formatInr(group.totalPaise),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = owedColor
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse entries" else "Expand entries",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            LinearProgressIndicator(
                progress = { share },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            if (expanded) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    group.entries.forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val byTag = entry.spentByName?.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""
                                Text(
                                    text = "${formatShortDate(entry.entryDateMillis)} • ${entry.walletName}$byTag",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = ContraPaiseEngine.formatInr(entry.amountPaise),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PeriodComparisonTab(
    entries: List<LedgerEntry>
) {
    val tokens = LocalContraSurfaceTokens.current
    var mode by remember { mutableStateOf(ComparisonPeriodMode.MONTH) }
    var showItemsBreakdown by remember { mutableStateOf(true) }

    val snapshot = remember(entries, mode) {
        computePeriodComparison(entries, mode)
    }

    val spendDelta = snapshot.currExpensePaise - snapshot.prevExpensePaise
    val incomeDelta = snapshot.currIncomePaise - snapshot.prevIncomePaise
    val netDelta = snapshot.currNetPaise - snapshot.prevNetPaise

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "compare_mode_selector") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ComparisonPeriodMode.entries) { option ->
                        FilterChip(
                            selected = mode == option,
                            onClick = { mode = option },
                            label = {
                                Text(
                                    when (option) {
                                        ComparisonPeriodMode.MONTH -> "Last Month vs Current"
                                        ComparisonPeriodMode.QUARTER -> "Last Qtr vs Current Qtr"
                                        ComparisonPeriodMode.YEAR -> "Last Year vs Current Year"
                                    }
                                )
                            },
                            modifier = Modifier.testTag("compare_mode_${option.name.lowercase(Locale.US)}")
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CompareArrows,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${snapshot.previousWindow.label}  vs  ${snapshot.currentWindow.label}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Top KPI Comparison Cards (Spend, Income, Net Savings)
        item(key = "compare_kpis") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ComparisonMetricHeroCard(
                    metricTitle = "Total Spending (Selavu)",
                    prevLabel = snapshot.previousWindow.label,
                    currLabel = snapshot.currentWindow.label,
                    prevPaise = snapshot.prevExpensePaise,
                    currPaise = snapshot.currExpensePaise,
                    deltaPaise = spendDelta,
                    lowerIsBetter = true,
                    positiveColor = tokens.receivableAccent,
                    negativeColor = tokens.owedAccent
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CompactComparisonCard(
                        title = "Income (Varavu)",
                        prevPaise = snapshot.prevIncomePaise,
                        currPaise = snapshot.currIncomePaise,
                        deltaPaise = incomeDelta,
                        lowerIsBetter = false,
                        positiveColor = tokens.receivableAccent,
                        negativeColor = tokens.owedAccent,
                        modifier = Modifier.weight(1f)
                    )
                    CompactComparisonCard(
                        title = "Net Balance",
                        prevPaise = snapshot.prevNetPaise,
                        currPaise = snapshot.currNetPaise,
                        deltaPaise = netDelta,
                        lowerIsBetter = false,
                        positiveColor = tokens.receivableAccent,
                        negativeColor = tokens.owedAccent,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Visual Paired Bar Chart (Previous vs Current)
        item(key = "compare_paired_chart") {
            PairedComparisonChartCard(
                snapshot = snapshot,
                prevColor = MaterialTheme.colorScheme.outline,
                currExpenseColor = tokens.owedAccent,
                currIncomeColor = tokens.receivableAccent
            )
        }

        // Breakdown toggle: Smart Items vs Categories
        item(key = "compare_breakdown_toggle") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = showItemsBreakdown,
                    onClick = { showItemsBreakdown = true },
                    label = { Text("By Smart Item (${snapshot.itemDeltas.size})") },
                    modifier = Modifier.testTag("compare_toggle_items")
                )
                FilterChip(
                    selected = !showItemsBreakdown,
                    onClick = { showItemsBreakdown = false },
                    label = { Text("By Category (${snapshot.categoryDeltas.size})") },
                    modifier = Modifier.testTag("compare_toggle_categories")
                )
            }
        }

        val activeRows = if (showItemsBreakdown) snapshot.itemDeltas else snapshot.categoryDeltas
        if (activeRows.isEmpty()) {
            item(key = "compare_empty") {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No expenses recorded across ${snapshot.previousWindow.label} or ${snapshot.currentWindow.label} yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            val maxRowAmount = activeRows.maxOfOrNull { maxOf(it.previousPaise, it.currentPaise) }?.coerceAtLeast(1L) ?: 1L
            items(activeRows, key = { it.key }) { row ->
                ComparisonBreakdownRowCard(
                    row = row,
                    prevLabel = snapshot.previousWindow.label,
                    currLabel = snapshot.currentWindow.label,
                    maxPaise = maxRowAmount,
                    goodColor = tokens.receivableAccent,
                    badColor = tokens.owedAccent
                )
            }
        }
    }
}

@Composable
private fun ComparisonMetricHeroCard(
    metricTitle: String,
    prevLabel: String,
    currLabel: String,
    prevPaise: Long,
    currPaise: Long,
    deltaPaise: Long,
    lowerIsBetter: Boolean,
    positiveColor: Color,
    negativeColor: Color
) {
    val isGood = if (lowerIsBetter) deltaPaise <= 0L else deltaPaise >= 0L
    val pctLabel = formatDeltaPercent(prevPaise, currPaise)
    val tone = when {
        deltaPaise == 0L -> BadgeTone.NEUTRAL
        isGood -> BadgeTone.RECEIVABLE
        else -> BadgeTone.OWED
    }
    val deltaPrefix = if (deltaPaise > 0L) "+" else if (deltaPaise < 0L) "-" else ""
    val deltaText = if (deltaPaise == 0L) {
        "No change"
    } else {
        "$deltaPrefix${ContraPaiseEngine.formatInr(abs(deltaPaise))} ($pctLabel)"
    }

    ContraCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = metricTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                SemanticStatusPill(
                    label = deltaText,
                    tone = tone,
                    icon = if (deltaPaise > 0L) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = prevLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = ContraPaiseEngine.formatInr(prevPaise),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = currLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = ContraPaiseEngine.formatInr(currPaise),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (deltaPaise == 0L) MaterialTheme.colorScheme.onSurface else if (isGood) positiveColor else negativeColor
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactComparisonCard(
    title: String,
    prevPaise: Long,
    currPaise: Long,
    deltaPaise: Long,
    lowerIsBetter: Boolean,
    positiveColor: Color,
    negativeColor: Color,
    modifier: Modifier = Modifier
) {
    val isGood = if (lowerIsBetter) deltaPaise <= 0L else deltaPaise >= 0L
    val deltaColor = when {
        deltaPaise == 0L -> MaterialTheme.colorScheme.onSurfaceVariant
        isGood -> positiveColor
        else -> negativeColor
    }
    ContraCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = ContraPaiseEngine.formatInr(currPaise),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                )
            )
            Text(
                text = "Prev: ${ContraPaiseEngine.formatInr(prevPaise)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${ContraPaiseEngine.formatInr(deltaPaise, includeSign = true)} (${formatDeltaPercent(prevPaise, currPaise)})",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum"
                ),
                color = deltaColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PairedComparisonChartCard(
    snapshot: PeriodComparisonSnapshot,
    prevColor: Color,
    currExpenseColor: Color,
    currIncomeColor: Color
) {
    val maxVal = maxOf(
        snapshot.prevIncomePaise,
        snapshot.currIncomePaise,
        snapshot.prevExpensePaise,
        snapshot.currExpensePaise,
        100L
    )
    ContraCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Side-by-Side Comparison Chart",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LegendDot(color = prevColor.copy(alpha = 0.55f), label = snapshot.previousWindow.label)
                LegendDot(color = currIncomeColor, label = "Curr Income")
                LegendDot(color = currExpenseColor, label = "Curr Spend")
            }

            // Paired horizontal bars for Income and Expense
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PairedBarVisual(
                    label = "Income (Varavu)",
                    prevPaise = snapshot.prevIncomePaise,
                    currPaise = snapshot.currIncomePaise,
                    maxPaise = maxVal,
                    prevColor = prevColor.copy(alpha = 0.5f),
                    currColor = currIncomeColor
                )
                PairedBarVisual(
                    label = "Spend (Selavu)",
                    prevPaise = snapshot.prevExpensePaise,
                    currPaise = snapshot.currExpensePaise,
                    maxPaise = maxVal,
                    prevColor = prevColor.copy(alpha = 0.5f),
                    currColor = currExpenseColor
                )
            }
        }
    }
}

@Composable
private fun PairedBarVisual(
    label: String,
    prevPaise: Long,
    currPaise: Long,
    maxPaise: Long,
    prevColor: Color,
    currColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
            Text(
                text = "${ContraPaiseEngine.formatInr(prevPaise)} → ${ContraPaiseEngine.formatInr(currPaise)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
        ) {
            val prevFrac = (prevPaise.toFloat() / maxPaise.toFloat()).coerceIn(if (prevPaise > 0L) 0.04f else 0f, 1f)
            val currFrac = (currPaise.toFloat() / maxPaise.toFloat()).coerceIn(if (currPaise > 0L) 0.04f else 0f, 1f)
            val barH = 12.dp.toPx()
            val gap = 6.dp.toPx()
            val trackColor = prevColor.copy(alpha = 0.14f)

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, 0f),
                size = Size(size.width, barH),
                cornerRadius = CornerRadius(6f, 6f)
            )
            if (prevFrac > 0f) {
                drawRoundRect(
                    color = prevColor,
                    topLeft = Offset(0f, 0f),
                    size = Size(size.width * prevFrac, barH),
                    cornerRadius = CornerRadius(6f, 6f)
                )
            }
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, barH + gap),
                size = Size(size.width, barH),
                cornerRadius = CornerRadius(6f, 6f)
            )
            if (currFrac > 0f) {
                drawRoundRect(
                    color = currColor,
                    topLeft = Offset(0f, barH + gap),
                    size = Size(size.width * currFrac, barH),
                    cornerRadius = CornerRadius(6f, 6f)
                )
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
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ComparisonBreakdownRowCard(
    row: ComparisonDeltaRow,
    prevLabel: String,
    currLabel: String,
    maxPaise: Long,
    goodColor: Color,
    badColor: Color
) {
    val delta = row.deltaPaise
    val pct = formatDeltaPercent(row.previousPaise, row.currentPaise)
    val deltaColor = when {
        delta == 0L -> MaterialTheme.colorScheme.onSurfaceVariant
        delta < 0L -> goodColor
        else -> badColor
    }
    val prevFrac = (row.previousPaise.toFloat() / maxPaise.toFloat()).coerceIn(0f, 1f)
    val currFrac = (row.currentPaise.toFloat() / maxPaise.toFloat()).coerceIn(0f, 1f)

    ContraCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categoryIcon(row.category),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$prevLabel: ${ContraPaiseEngine.formatInr(row.previousPaise)}  →  $currLabel: ${ContraPaiseEngine.formatInr(row.currentPaise)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = ContraPaiseEngine.formatInr(delta, includeSign = true),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = deltaColor
                    )
                    Text(
                        text = pct,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = deltaColor
                    )
                }
            }
            // Mini dual progress bars
            LinearProgressIndicator(
                progress = { prevFrac },
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
            LinearProgressIndicator(
                progress = { currFrac },
                color = if (delta <= 0L) goodColor else badColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }
    }
}

private fun formatDeltaPercent(prevPaise: Long, currPaise: Long): String {
    if (prevPaise == 0L && currPaise == 0L) return "0%"
    if (prevPaise == 0L) return "New"
    val diff = currPaise - prevPaise
    val pct = ((diff * 100L) / abs(prevPaise)).toInt()
    return if (pct > 0) "+$pct%" else "$pct%"
}

private fun computePeriodComparison(
    entries: List<LedgerEntry>,
    mode: ComparisonPeriodMode
): PeriodComparisonSnapshot {
    val (prevWin, currWin) = buildComparisonWindows(mode)

    val prevEntries = entries.filter { it.entryDateMillis in prevWin.startMillis until prevWin.endExclusiveMillis }
    val currEntries = entries.filter { it.entryDateMillis in currWin.startMillis until currWin.endExclusiveMillis }

    val prevIncome = prevEntries.filter { it.entryTypeEnum == EntryType.CREDIT_VARAVU }.sumOf { it.amountPaise }
    val currIncome = currEntries.filter { it.entryTypeEnum == EntryType.CREDIT_VARAVU }.sumOf { it.amountPaise }
    val prevExpense = prevEntries.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }.sumOf { it.amountPaise }
    val currExpense = currEntries.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }.sumOf { it.amountPaise }

    val prevDebits = prevEntries.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }
    val currDebits = currEntries.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }

    // Category deltas
    val prevByCat = prevDebits.groupBy { it.categoryEnum }
    val currByCat = currDebits.groupBy { it.categoryEnum }
    val allCats = (prevByCat.keys + currByCat.keys).distinct()
    val categoryDeltas = allCats.map { cat ->
        val pList = prevByCat[cat].orEmpty()
        val cList = currByCat[cat].orEmpty()
        ComparisonDeltaRow(
            key = "cat_${cat.name}",
            title = cat.displayName,
            category = cat,
            previousPaise = pList.sumOf { it.amountPaise },
            currentPaise = cList.sumOf { it.amountPaise },
            previousCount = pList.size,
            currentCount = cList.size
        )
    }.sortedByDescending { maxOf(it.currentPaise, it.previousPaise) }

    // Smart grouped item deltas
    val prevItems = ExpenseItemNormalizer.groupDebitEntriesByItem(prevDebits).associateBy { it.canonicalName }
    val currItems = ExpenseItemNormalizer.groupDebitEntriesByItem(currDebits).associateBy { it.canonicalName }
    val allItemNames = (prevItems.keys + currItems.keys).distinct()
    val itemDeltas = allItemNames.map { name ->
        val p = prevItems[name]
        val c = currItems[name]
        ComparisonDeltaRow(
            key = "item_$name",
            title = name,
            category = c?.primaryCategory ?: p?.primaryCategory ?: LedgerCategory.OTHER,
            previousPaise = p?.totalPaise ?: 0L,
            currentPaise = c?.totalPaise ?: 0L,
            previousCount = p?.entryCount ?: 0,
            currentCount = c?.entryCount ?: 0
        )
    }.sortedByDescending { maxOf(it.currentPaise, it.previousPaise) }

    return PeriodComparisonSnapshot(
        previousWindow = prevWin,
        currentWindow = currWin,
        prevExpensePaise = prevExpense,
        currExpensePaise = currExpense,
        prevIncomePaise = prevIncome,
        currIncomePaise = currIncome,
        prevNetPaise = prevIncome - prevExpense,
        currNetPaise = currIncome - currExpense,
        categoryDeltas = categoryDeltas,
        itemDeltas = itemDeltas
    )
}

private fun buildComparisonWindows(mode: ComparisonPeriodMode): Pair<PeriodWindow, PeriodWindow> {
    val now = Calendar.getInstance()
    val year = now.get(Calendar.YEAR)
    val month = now.get(Calendar.MONTH) // 0-indexed

    return when (mode) {
        ComparisonPeriodMode.MONTH -> {
            val fmt = SimpleDateFormat("MMM yyyy", Locale("en", "IN"))
            val currStart = startOfMonth(year, month)
            val currEnd = (currStart.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
            val prevStart = (currStart.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
            Pair(
                PeriodWindow(fmt.format(prevStart.time), prevStart.timeInMillis, currStart.timeInMillis),
                PeriodWindow(fmt.format(currStart.time), currStart.timeInMillis, currEnd.timeInMillis)
            )
        }
        ComparisonPeriodMode.QUARTER -> {
            val currQ = (month / 3) + 1 // 1..4
            val currStartMonth = (currQ - 1) * 3
            val currStart = startOfMonth(year, currStartMonth)
            val currEnd = (currStart.clone() as Calendar).apply { add(Calendar.MONTH, 3) }
            val prevStart = (currStart.clone() as Calendar).apply { add(Calendar.MONTH, -3) }
            val prevQ = if (currQ == 1) 4 else currQ - 1
            val prevYear = if (currQ == 1) year - 1 else year
            Pair(
                PeriodWindow("Q$prevQ $prevYear", prevStart.timeInMillis, currStart.timeInMillis),
                PeriodWindow("Q$currQ $year", currStart.timeInMillis, currEnd.timeInMillis)
            )
        }
        ComparisonPeriodMode.YEAR -> {
            val currStart = startOfMonth(year, Calendar.JANUARY)
            val currEnd = startOfMonth(year + 1, Calendar.JANUARY)
            val prevStart = startOfMonth(year - 1, Calendar.JANUARY)
            Pair(
                PeriodWindow("${year - 1}", prevStart.timeInMillis, currStart.timeInMillis),
                PeriodWindow("$year", currStart.timeInMillis, currEnd.timeInMillis)
            )
        }
    }
}

private fun startOfMonth(year: Int, monthZeroBased: Int): Calendar = Calendar.getInstance().apply {
    set(Calendar.YEAR, year)
    set(Calendar.MONTH, monthZeroBased)
    set(Calendar.DAY_OF_MONTH, 1)
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}
