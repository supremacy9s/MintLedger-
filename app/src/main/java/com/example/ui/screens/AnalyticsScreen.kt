package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AnalyticsChartMode
import com.example.model.AnalyticsPeriod
import com.example.model.AnalyticsSummary
import com.example.model.BudgetEvaluation
import com.example.model.Expense
import com.example.model.MerchantSpendItem
import com.example.model.PaymentFilter
import com.example.model.SpendingVelocityMetrics
import com.example.ui.components.CategoryDonutChart
import com.example.ui.components.CumulativeSpendLineChart
import com.example.ui.components.DayOfWeekSpendChart
import com.example.ui.components.InteractiveSpendBarChart
import com.example.ui.components.PaymentSourceProportionalBar
import com.example.ui.components.TimeOfDaySpendChart
import com.example.ui.components.VerifiedExpenseBadge
import com.example.ui.components.VerifiedExpenseInfoDialog
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.OverspendCoral
import com.example.ui.theme.OverspendCoralBg
import com.example.ui.theme.TabularAmountSmall
import com.example.ui.theme.TabularAmountTitle
import com.example.util.Formatters
import com.example.viewmodel.AnalyticsControlState
import java.util.Calendar
import kotlin.math.abs

@Composable
fun AnalyticsScreen(
    controlState: AnalyticsControlState,
    summary: AnalyticsSummary?,
    overallBudget: BudgetEvaluation?,
    onSelectPeriod: (AnalyticsPeriod) -> Unit,
    onShiftPeriod: (Int) -> Unit,
    onSelectPaymentFilter: (PaymentFilter) -> Unit,
    onExportCsv: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeChartMode by remember { mutableStateOf(AnalyticsChartMode.TREND) }
    var selectedChartIndex by remember { mutableStateOf<Int?>(null) }
    var verifiedInfoExpense by remember { mutableStateOf<Expense?>(null) }

    LaunchedEffect(
        controlState.period,
        controlState.periodOffset,
        controlState.paymentFilter,
        activeChartMode
    ) {
        selectedChartIndex = null
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AnalyticsPeriod.entries.forEachIndexed { idx, period ->
                        SegmentedButton(
                            selected = controlState.period == period,
                            onClick = { onSelectPeriod(period) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = AnalyticsPeriod.entries.size
                            ),
                            modifier = Modifier.testTag("analytics_period_${period.name.lowercase()}")
                        ) {
                            Text(period.label)
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PaymentFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = controlState.paymentFilter == filter,
                            onClick = { onSelectPaymentFilter(filter) },
                            label = { Text(filter.label) },
                            modifier = Modifier.testTag("analytics_filter_${filter.name.lowercase()}")
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(
                                onClick = { onShiftPeriod(-1) },
                                modifier = Modifier.testTag("analytics_prev_period")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = "Previous period"
                                )
                            }

                            Text(
                                text = summary?.periodLabel ?: "Loading…",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            IconButton(
                                onClick = { onShiftPeriod(1) },
                                enabled = controlState.periodOffset < 0,
                                modifier = Modifier.testTag("analytics_next_period")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Next period"
                                )
                            }
                        }
                    }

                    FilledTonalButton(
                        onClick = onExportCsv,
                        enabled = (summary?.transactionCount ?: 0) > 0,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("export_csv_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FileDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.export_csv),
                            maxLines = 1
                        )
                    }
                }
            }

            if (summary != null) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiCard(
                            title = "Total Spend",
                            value = Formatters.formatInr(summary.totalSpent),
                            badge = summary.deltaPercent?.let { delta ->
                                val arrow = if (delta >= 0f) "▲" else "▼"
                                "$arrow ${abs(delta).toInt()}% vs prev"
                            } ?: "${summary.transactionCount} txns",
                            badgePositive = (summary.deltaPercent ?: 0f) <= 0f,
                            modifier = Modifier.weight(1f)
                        )
                        KpiCard(
                            title = summary.averageLabel,
                            value = Formatters.formatInr(summary.averagePerBucket),
                            badge = summary.topCategory?.let { "Top: ${it.category.shortName}" } ?: "No data",
                            badgePositive = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Multi-View Chart Card with Switcher
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = when (activeChartMode) {
                                        AnalyticsChartMode.TREND -> "${controlState.period.label} Spend Trend"
                                        AnalyticsChartMode.TIME_OF_DAY -> "Spend by Time of Day"
                                        AnalyticsChartMode.DAY_OF_WEEK -> "Spend by Day of Week"
                                        AnalyticsChartMode.CUMULATIVE -> "Cumulative Pacing vs Prev"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Tap to inspect",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // Chart Mode Switcher Chips
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AnalyticsChartMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = activeChartMode == mode,
                                        onClick = { activeChartMode = mode },
                                        label = { Text(mode.label) },
                                        modifier = Modifier.testTag("chart_mode_${mode.name.lowercase()}")
                                    )
                                }
                            }

                            when (activeChartMode) {
                                AnalyticsChartMode.TREND -> {
                                    InteractiveSpendBarChart(
                                        buckets = summary.buckets,
                                        selectedIndex = selectedChartIndex,
                                        onSelectIndex = { selectedChartIndex = it }
                                    )
                                }
                                AnalyticsChartMode.TIME_OF_DAY -> {
                                    TimeOfDaySpendChart(
                                        buckets = summary.timeOfDayBuckets,
                                        selectedIndex = selectedChartIndex,
                                        onSelectIndex = { selectedChartIndex = it }
                                    )
                                }
                                AnalyticsChartMode.DAY_OF_WEEK -> {
                                    DayOfWeekSpendChart(
                                        buckets = summary.dayOfWeekBuckets,
                                        selectedIndex = selectedChartIndex,
                                        onSelectIndex = { selectedChartIndex = it }
                                    )
                                }
                                AnalyticsChartMode.CUMULATIVE -> {
                                    CumulativeSpendLineChart(
                                        points = summary.cumulativePoints,
                                        selectedIndex = selectedChartIndex,
                                        onSelectIndex = { selectedChartIndex = it }
                                    )
                                }
                            }
                        }
                    }
                }

                if (summary.transactionCount == 0) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BarChart,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "No expenses recorded in ${summary.periodLabel}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Add a Cash spend or pay via UPI to see your breakdown here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    // Spending Velocity, Projection & Habits Card
                    val velocity = summary.velocityMetrics
                    if (velocity != null) {
                        item {
                            VelocityAndInsightsCard(
                                velocity = velocity,
                                period = controlState.period,
                                isCurrentPeriod = controlState.periodOffset == 0,
                                overallBudget = overallBudget
                            )
                        }
                    }

                    // Category Breakdown
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Text(
                                    text = "Category Breakdown",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CategoryDonutChart(
                                        items = summary.categoryBreakdown,
                                        totalSpent = summary.totalSpent
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    summary.categoryBreakdown.forEach { item ->
                                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(10.dp)
                                                            .clip(CircleShape)
                                                            .background(item.category.color)
                                                    )
                                                    Text(
                                                        text = item.category.displayName,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "(${item.count})",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Text(
                                                    text = "${Formatters.formatInr(item.amount)} • ${item.sharePercent.toInt()}%",
                                                    style = TabularAmountSmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                            LinearProgressIndicator(
                                                progress = { (item.sharePercent / 100f).coerceIn(0f, 1f) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(3.dp)),
                                                color = item.category.color,
                                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                                strokeCap = StrokeCap.Round
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Payment Methods Breakdown
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "Payment Methods (UPI vs Cash & Card)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                PaymentSourceProportionalBar(
                                    items = summary.paymentBreakdown,
                                    totalSpent = summary.totalSpent
                                )
                            }
                        }
                    }

                    // Top Merchants Leaderboard
                    if (summary.topMerchants.isNotEmpty()) {
                        item {
                            TopMerchantsCard(merchants = summary.topMerchants)
                        }
                    }

                    // Largest Individual Expenses
                    if (summary.largestExpenses.isNotEmpty()) {
                        item {
                            LargestExpensesCard(
                                expenses = summary.largestExpenses,
                                onShowVerifiedInfo = { verifiedInfoExpense = it }
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    val infoExpense = verifiedInfoExpense
    if (infoExpense != null) {
        VerifiedExpenseInfoDialog(
            expense = infoExpense,
            onDismiss = { verifiedInfoExpense = null }
        )
    }
}

@Composable
private fun VelocityAndInsightsCard(
    velocity: SpendingVelocityMetrics,
    period: AnalyticsPeriod,
    isCurrentPeriod: Boolean,
    overallBudget: BudgetEvaluation?
) {
    val safeDailyAllowance = remember(overallBudget, isCurrentPeriod) {
        if (overallBudget == null || !isCurrentPeriod) return@remember null
        val cal = Calendar.getInstance()
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val currentDay = cal.get(Calendar.DAY_OF_MONTH)
        val remainingDays = (maxDay - currentDay + 1).coerceAtLeast(1)
        val remainingBudget = (overallBudget.limit - overallBudget.spent).coerceAtLeast(0.0)
        remainingBudget / remainingDays.toDouble()
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("velocity_insights_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Insights,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Spending Velocity & Habits",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (isCurrentPeriod) "Projected ${period.label}" else "Daily Velocity",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = Formatters.formatInr(
                                if (isCurrentPeriod) velocity.projectedPeriodTotal else velocity.dailyAverage
                            ),
                            style = TabularAmountTitle,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${Formatters.formatInr(velocity.dailyAverage)}/day pace",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (safeDailyAllowance != null) "Safe Daily Allowance" else "Active Spend Days",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (safeDailyAllowance != null) {
                                "${Formatters.formatInr(safeDailyAllowance)}/day"
                            } else {
                                "${velocity.activeDaysCount} / ${velocity.totalDaysInPeriod} days"
                            },
                            style = TabularAmountTitle,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (safeDailyAllowance != null) {
                                "To stay within budget"
                            } else {
                                "Weekend share: ${velocity.weekendSharePercent.toInt()}%"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (velocity.peakDayLabel != null || velocity.peakTimeSlotLabel != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Peak day: ${velocity.peakDayLabel ?: "—"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Peak time: ${velocity.peakTimeSlotLabel ?: "—"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopMerchantsCard(
    merchants: List<MerchantSpendItem>
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("top_merchants_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Storefront,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Top Merchants & Payees",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            merchants.forEachIndexed { index, item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(item.primaryCategory.color.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "#${index + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = item.primaryCategory.color
                            )
                        }
                        Column {
                            Text(
                                text = item.merchantName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${item.count} txn${if (item.count == 1) "" else "s"} • ${item.primaryCategory.shortName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = Formatters.formatInr(item.amount),
                            style = TabularAmountSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${item.sharePercent.toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LargestExpensesCard(
    expenses: List<Expense>,
    onShowVerifiedInfo: (Expense) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("largest_expenses_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ReceiptLong,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Largest Single Expenses",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            expenses.forEach { expense ->
                val cat = expense.resolvedCategory()
                val src = expense.resolvedPaymentSource()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(cat.color.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = cat.icon,
                                contentDescription = null,
                                tint = cat.color,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = expense.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${src.shortLabel} • ${Formatters.formatShortDate(expense.occurredAt)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (expense.isAutoDetectedVerified()) {
                                    VerifiedExpenseBadge(
                                        onClickInfo = { onShowVerifiedInfo(expense) }
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = Formatters.formatInr(expense.amount),
                        style = TabularAmountSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun KpiCard(
    title: String,
    value: String,
    badge: String,
    badgePositive: Boolean,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = TabularAmountTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (badgePositive) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                } else {
                    OverspendCoralBg
                }
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (badgePositive) EmeraldPrimary else OverspendCoral,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
