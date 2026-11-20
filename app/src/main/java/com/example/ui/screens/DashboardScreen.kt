package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AnalyticsSummary
import com.example.model.BudgetAlertStatus
import com.example.model.BudgetEvaluation
import com.example.model.CategoryBudget
import com.example.model.Expense
import com.example.model.ExpenseCategory
import com.example.model.InstalledUpiApp
import com.example.model.LedgerPaymentFilter
import com.example.model.PaymentSource
import com.example.model.RecurringBillItem
import com.example.model.RecurringBillStatus
import com.example.model.UiState
import com.example.ui.theme.DarkEmeraldPrimaryContainer
import com.example.ui.theme.OverspendCoral
import com.example.ui.theme.OverspendCoralBg
import com.example.ui.theme.TabularAmountHero
import com.example.ui.theme.TabularAmountTitle
import com.example.ui.theme.TealTertiary
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberBg
import com.example.util.AnalyticsCalculator
import com.example.util.Formatters

@Composable
fun DashboardScreen(
    expensesState: UiState<List<Expense>>,
    monthSummary: AnalyticsSummary?,
    budgetEvaluations: List<BudgetEvaluation>,
    recurringBills: List<RecurringBillItem>,
    installedUpiApps: List<InstalledUpiApp>,
    activePaymentFilter: LedgerPaymentFilter,
    activeCategoryFilter: ExpenseCategory?,
    onSelectPaymentFilter: (LedgerPaymentFilter) -> Unit,
    onSelectCategoryFilter: (ExpenseCategory?) -> Unit,
    onClearFilters: () -> Unit,
    onOpenManualAdd: () -> Unit,
    onOpenUpiPay: (PaymentSource) -> Unit,
    onOpenQrScanner: () -> Unit,
    onLogRecurringBill: (RecurringBillItem) -> Unit,
    onEditExpense: (Expense) -> Unit,
    onNavigateToBudgets: () -> Unit,
    onNavigateToAnalytics: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (expensesState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            is UiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Could not load ledger",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = expensesState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            is UiState.Success -> {
                val allExpenses = expensesState.data
                val filteredExpenses = remember(
                    allExpenses,
                    activePaymentFilter,
                    activeCategoryFilter,
                    searchQuery
                ) {
                    AnalyticsCalculator.filterExpensesForLedger(
                        expenses = allExpenses,
                        paymentFilter = activePaymentFilter,
                        categoryFilter = activeCategoryFilter,
                        searchQuery = searchQuery
                    )
                }
                val groupedByDay = remember(filteredExpenses) {
                    filteredExpenses.groupBy { Formatters.formatDayHeader(it.occurredAt) }
                }

                val overallBudget = budgetEvaluations.firstOrNull {
                    it.categoryKey == CategoryBudget.BUDGET_OVERALL_KEY
                }
                val alertEvaluations = budgetEvaluations.filter {
                    it.status == BudgetAlertStatus.OVERSPENT || it.status == BudgetAlertStatus.WARNING
                }
                val actionableBills = remember(recurringBills) {
                    recurringBills.filter { it.status != RecurringBillStatus.PAID_THIS_MONTH }
                }
                val hasActiveFilters = searchQuery.isNotBlank() ||
                    activePaymentFilter != LedgerPaymentFilter.ALL ||
                    activeCategoryFilter != null

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        MonthlySpendHeroCard(
                            monthSummary = monthSummary,
                            overallBudget = overallBudget,
                            onViewAnalytics = onNavigateToAnalytics,
                            onSetBudget = onNavigateToBudgets
                        )
                    }

                    if (alertEvaluations.isNotEmpty()) {
                        item {
                            BudgetAlertBanner(
                                alerts = alertEvaluations,
                                onClick = onNavigateToBudgets
                            )
                        }
                    }

                    if (actionableBills.isNotEmpty()) {
                        item {
                            UpcomingRecurringBillsSummaryCard(
                                bills = actionableBills,
                                onLogBill = onLogRecurringBill,
                                onViewAll = onNavigateToBudgets
                            )
                        }
                    }

                    item {
                        QuickPayAndManualCard(
                            installedUpiApps = installedUpiApps,
                            onOpenManualAdd = onOpenManualAdd,
                            onOpenUpiPay = onOpenUpiPay,
                            onOpenQrScanner = onOpenQrScanner
                        )
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search merchant, note, or amount") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = null
                                    )
                                },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(
                                            onClick = { searchQuery = "" },
                                            modifier = Modifier.testTag("clear_search_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Clear search"
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("dashboard_search_input")
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LedgerPaymentFilter.entries.forEach { filter ->
                                    FilterChip(
                                        selected = activePaymentFilter == filter,
                                        onClick = { onSelectPaymentFilter(filter) },
                                        label = { Text(filter.label) },
                                        modifier = Modifier.testTag("dashboard_filter_${filter.name.lowercase()}")
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = activeCategoryFilter == null,
                                    onClick = { onSelectCategoryFilter(null) },
                                    label = { Text("All Categories") },
                                    modifier = Modifier.testTag("dashboard_category_all")
                                )
                                ExpenseCategory.entries.forEach { category ->
                                    val selected = activeCategoryFilter == category
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            onSelectCategoryFilter(if (selected) null else category)
                                        },
                                        label = { Text(category.shortName) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = category.icon,
                                                contentDescription = null,
                                                tint = if (selected) {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                } else {
                                                    category.color
                                                },
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("dashboard_category_${category.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }

                    if (filteredExpenses.isEmpty()) {
                        item {
                            EmptyLedgerCard(
                                hasAnyExpenses = allExpenses.isNotEmpty(),
                                hasActiveFilters = hasActiveFilters,
                                onClearFilters = {
                                    searchQuery = ""
                                    onClearFilters()
                                },
                                onOpenManualAdd = onOpenManualAdd,
                                onOpenUpiPay = { onOpenUpiPay(PaymentSource.GPAY) }
                            )
                        }
                    } else {
                        groupedByDay.forEach { (dayLabel, dayExpenses) ->
                            item(key = "header_$dayLabel") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = dayLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = Formatters.formatInr(dayExpenses.sumOf { it.amount }),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            items(
                                items = dayExpenses,
                                key = { it.id.ifEmpty { "${it.occurredAt}_${it.title}_${it.amount}" } }
                            ) { expense ->
                                ExpenseTransactionRow(
                                    expense = expense,
                                    onClick = { onEditExpense(expense) }
                                )
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(72.dp)) }
                }
            }
        }
    }
}

@Composable
private fun MonthlySpendHeroCard(
    monthSummary: AnalyticsSummary?,
    overallBudget: BudgetEvaluation?,
    onViewAnalytics: () -> Unit,
    onSetBudget: () -> Unit
) {
    val spent = monthSummary?.totalSpent ?: 0.0
    val count = monthSummary?.transactionCount ?: 0
    val monthTitle = monthSummary?.periodLabel ?: Formatters.formatMonthYear(System.currentTimeMillis())

    Surface(
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth(),
        shadowElevation = 2.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            DarkEmeraldPrimaryContainer,
                            TealTertiary.copy(alpha = 0.92f)
                        )
                    )
                )
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$monthTitle Spend",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(onClick = onViewAnalytics)
                    ) {
                        Text(
                            text = "$count txns • Insights →",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Text(
                    text = Formatters.formatInr(spent),
                    style = TabularAmountHero,
                    color = Color.White
                )

                if (overallBudget != null) {
                    val progress = (overallBudget.percentUsed / 100f).coerceIn(0f, 1f)
                    val remaining = overallBudget.limit - overallBudget.spent
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = when (overallBudget.status) {
                                BudgetAlertStatus.OVERSPENT -> OverspendCoralBg
                                BudgetAlertStatus.WARNING -> WarningAmberBg
                                BudgetAlertStatus.HEALTHY -> Color(0xFF6EE7B7)
                            },
                            trackColor = Color.White.copy(alpha = 0.22f),
                            strokeCap = StrokeCap.Round
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (remaining >= 0) {
                                    "${Formatters.formatInr(remaining)} left of ${Formatters.formatInr(overallBudget.limit)}"
                                } else {
                                    "Over budget by ${Formatters.formatInr(-remaining)}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            Text(
                                text = "${overallBudget.percentUsed.toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "No overall monthly cap set",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.82f)
                        )
                        TextButton(
                            onClick = onSetBudget,
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                        ) {
                            Text("Set Budget")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BudgetAlertBanner(
    alerts: List<BudgetEvaluation>,
    onClick: () -> Unit
) {
    val overspentCount = alerts.count { it.status == BudgetAlertStatus.OVERSPENT }
    val isOverspent = overspentCount > 0
    val containerColor = if (isOverspent) OverspendCoralBg else WarningAmberBg
    val contentColor = if (isOverspent) OverspendCoral else WarningAmber
    val topAlert = alerts.first()

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("dashboard_budget_alert_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = "Budget alert",
                tint = contentColor
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isOverspent) {
                        "${topAlert.displayName} is over budget (${topAlert.percentUsed.toInt()}%)"
                    } else {
                        "${topAlert.displayName} reached ${topAlert.percentUsed.toInt()}% of budget"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = contentColor
                )
                if (alerts.size > 1) {
                    Text(
                        text = "+${alerts.size - 1} more budget alert${if (alerts.size > 2) "s" else ""} • Tap to review",
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.9f)
                    )
                }
            }
        }
    }
}

@Composable
private fun UpcomingRecurringBillsSummaryCard(
    bills: List<RecurringBillItem>,
    onLogBill: (RecurringBillItem) -> Unit,
    onViewAll: () -> Unit
) {
    val leadBill = bills.first()
    val isDue = leadBill.status == RecurringBillStatus.DUE_NOW
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_recurring_summary_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (isDue) WarningAmberBg else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (isDue) WarningAmber.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Repeat,
                        contentDescription = null,
                        tint = if (isDue) WarningAmber else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "${bills.size} Upcoming / Due Bill${if (bills.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                TextButton(onClick = onViewAll) {
                    Text("View all")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = leadBill.latestExpense.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${Formatters.formatInr(leadBill.latestExpense.amount)} • " +
                            if (isDue) {
                                "Due now (Day ${leadBill.dueDayOfMonth})"
                            } else {
                                "Due ${Formatters.formatShortDate(leadBill.nextDueMillis)}"
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isDue) WarningAmber else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = { onLogBill(leadBill) },
                    modifier = Modifier.testTag("dashboard_log_recurring_button")
                ) {
                    Text("Log Now")
                }
            }
        }
    }
}

@Composable
private fun QuickPayAndManualCard(
    installedUpiApps: List<InstalledUpiApp>,
    onOpenManualAdd: () -> Unit,
    onOpenUpiPay: (PaymentSource) -> Unit,
    onOpenQrScanner: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpenManualAdd,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("add_manual_expense_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Cash / Manual", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Button(
                    onClick = { onOpenUpiPay(PaymentSource.GPAY) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("pay_via_upi_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pay via UPI", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onOpenQrScanner)
                        .testTag("quick_scan_qr_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = "Scan UPI QR",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Scan QR",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                installedUpiApps.forEach { app ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { onOpenUpiPay(app.source) }
                            .testTag("quick_upi_${app.source.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(app.source.accentColor)
                            )
                            Text(
                                text = app.displayLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpenseTransactionRow(
    expense: Expense,
    onClick: () -> Unit
) {
    val category = expense.resolvedCategory()
    val source = expense.resolvedPaymentSource()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("expense_row_${expense.id}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(category.color.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = category.icon,
                    contentDescription = category.displayName,
                    tint = category.color,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = expense.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = source.accentColor.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = source.shortLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = source.accentColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${category.shortName} • ${Formatters.formatTime(expense.occurredAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (expense.recurringMonthly) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = "Monthly",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            Text(
                text = "-${Formatters.formatInr(expense.amount)}",
                style = TabularAmountTitle,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun EmptyLedgerCard(
    hasAnyExpenses: Boolean,
    hasActiveFilters: Boolean,
    onClearFilters: () -> Unit,
    onOpenManualAdd: () -> Unit,
    onOpenUpiPay: () -> Unit
) {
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Payments,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = if (hasAnyExpenses) "No matching expenses" else "Start your MintLedger",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (hasAnyExpenses) {
                    "Try clearing your search or switching the payment or category filter."
                } else {
                    "Pay through GPay or Navi to auto-log transactions, or tap Cash / Manual to add offline payments."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (hasAnyExpenses && hasActiveFilters) {
                FilledTonalButton(onClick = onClearFilters) {
                    Text("Clear Filters")
                }
            } else if (!hasAnyExpenses) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick = onOpenManualAdd) {
                        Text("Add Cash")
                    }
                    Button(onClick = onOpenUpiPay) {
                        Text("Pay via UPI")
                    }
                }
            }
        }
    }
}
