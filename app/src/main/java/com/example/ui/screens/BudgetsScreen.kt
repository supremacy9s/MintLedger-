package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BudgetAlertStatus
import com.example.model.BudgetEvaluation
import com.example.model.CategoryBudget
import com.example.model.Expense
import com.example.model.ExpenseCategory
import com.example.model.RecurringBillItem
import com.example.model.RecurringBillStatus
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldPrimaryContainer
import com.example.ui.theme.OverspendCoral
import com.example.ui.theme.OverspendCoralBg
import com.example.ui.theme.TabularAmountSmall
import com.example.ui.theme.TabularAmountTitle
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberBg
import com.example.util.Formatters

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BudgetsScreen(
    evaluations: List<BudgetEvaluation>,
    recurringBills: List<RecurringBillItem>,
    isSaving: Boolean,
    onEditBudget: (categoryKey: String, existing: CategoryBudget?) -> Unit,
    onLogRecurringBill: (RecurringBillItem) -> Unit,
    onEditRecurringExpense: (Expense) -> Unit,
    onStopRecurring: (Expense) -> Unit,
    modifier: Modifier = Modifier
) {
    val configuredKeys = evaluations.map { it.categoryKey }.toSet()
    val hasOverall = CategoryBudget.BUDGET_OVERALL_KEY in configuredKeys
    val unconfiguredCategories = ExpenseCategory.entries.filter { it.name !in configuredKeys }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Monthly Budgets & Alerts",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Get alerted automatically when spending crosses your warning threshold or exceeds 100%.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!hasOverall) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Overall Monthly Cap",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Track your total monthly spending limit on the Ledger hero card.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            FilledTonalButton(
                                onClick = { onEditBudget(CategoryBudget.BUDGET_OVERALL_KEY, null) },
                                modifier = Modifier.testTag("set_overall_budget_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Set")
                            }
                        }
                    }
                }
            }

            items(
                items = evaluations,
                key = { it.categoryKey }
            ) { eval ->
                BudgetEvaluationCard(
                    evaluation = eval,
                    onClick = { onEditBudget(eval.categoryKey, eval.budget) }
                )
            }

            if (unconfiguredCategories.isNotEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Add Category Budget",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                unconfiguredCategories.forEach { category ->
                                    AssistChip(
                                        onClick = { onEditBudget(category.name, null) },
                                        label = { Text(category.shortName) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = category.icon,
                                                contentDescription = null,
                                                tint = category.color,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("add_budget_${category.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Repeat,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Upcoming & Recurring Bills",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Text(
                        text = "Monthly bills marked \"Repeat monthly\" appear here for one-tap logging.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (recurringBills.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = "No recurring bills yet. Toggle \"Repeat monthly\" when logging rent, Wi-Fi, or subscriptions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(
                    items = recurringBills,
                    key = { "rec_${it.latestExpense.id}_${it.latestExpense.title}" }
                ) { bill ->
                    RecurringBillCard(
                        bill = bill,
                        isSaving = isSaving,
                        onLogNow = { onLogRecurringBill(bill) },
                        onClick = { onEditRecurringExpense(bill.latestExpense) },
                        onStopRecurring = { onStopRecurring(bill.latestExpense) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }
}

@Composable
private fun RecurringBillCard(
    bill: RecurringBillItem,
    isSaving: Boolean,
    onLogNow: () -> Unit,
    onClick: () -> Unit,
    onStopRecurring: () -> Unit
) {
    val expense = bill.latestExpense
    val category = expense.resolvedCategory()
    val (statusText, statusColor, statusBg) = when (bill.status) {
        RecurringBillStatus.DUE_NOW -> Triple("Due Now", OverspendCoral, OverspendCoralBg)
        RecurringBillStatus.UPCOMING -> Triple(
            "Due ${Formatters.formatShortDate(bill.nextDueMillis)}",
            WarningAmber,
            WarningAmberBg
        )
        RecurringBillStatus.PAID_THIS_MONTH -> Triple(
            "Paid • Next ${Formatters.formatShortDate(bill.nextDueMillis)}",
            EmeraldPrimary,
            EmeraldPrimaryContainer
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag("recurring_bill_card_${expense.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(category.color.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = category.icon,
                    contentDescription = category.displayName,
                    tint = category.color,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = expense.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${Formatters.formatInr(expense.amount)} • ${expense.resolvedPaymentSource().shortLabel} • Day ${bill.dueDayOfMonth}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = statusBg
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            if (bill.status != RecurringBillStatus.PAID_THIS_MONTH) {
                Button(
                    onClick = onLogNow,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("log_recurring_button_${expense.id}")
                ) {
                    Text("Log")
                }
            }

            IconButton(
                onClick = onStopRecurring,
                enabled = !isSaving,
                modifier = Modifier.testTag("stop_recurring_button_${expense.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Stop monthly repeat",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun BudgetEvaluationCard(
    evaluation: BudgetEvaluation,
    onClick: () -> Unit
) {
    val animatedProgress by animateFloatAsState(
        targetValue = (evaluation.percentUsed / 100f).coerceIn(0f, 1f),
        animationSpec = spring(),
        label = "budget_${evaluation.categoryKey}"
    )

    val (statusLabel, statusColor, statusBg, statusIcon) = when (evaluation.status) {
        BudgetAlertStatus.OVERSPENT -> Quad(
            "Overspent",
            OverspendCoral,
            OverspendCoralBg,
            Icons.Rounded.ErrorOutline
        )
        BudgetAlertStatus.WARNING -> Quad(
            "Near Limit",
            WarningAmber,
            WarningAmberBg,
            Icons.Rounded.WarningAmber
        )
        BudgetAlertStatus.HEALTHY -> Quad(
            "On Track",
            EmeraldPrimary,
            EmeraldPrimaryContainer,
            Icons.Rounded.CheckCircleOutline
        )
    }

    val remaining = evaluation.limit - evaluation.spent

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag("budget_card_${evaluation.categoryKey.lowercase()}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (evaluation.status == BudgetAlertStatus.OVERSPENT) {
                OverspendCoral.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val catIcon = evaluation.category?.icon ?: Icons.Rounded.AccountBalanceWallet
                    val catColor = evaluation.category?.color ?: MaterialTheme.colorScheme.primary
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(catColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = catIcon,
                            contentDescription = evaluation.displayName,
                            tint = catColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = evaluation.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Alert at ${evaluation.thresholdPercent}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = statusBg
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = statusColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = StrokeCap.Round
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${Formatters.formatInr(evaluation.spent)} / ${Formatters.formatInr(evaluation.limit)}",
                    style = TabularAmountTitle,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (remaining >= 0) {
                        "${Formatters.formatInr(remaining)} left"
                    } else {
                        "${Formatters.formatInr(-remaining)} over"
                    },
                    style = TabularAmountSmall,
                    color = statusColor,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
