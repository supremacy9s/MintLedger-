package com.example.util

import com.example.model.AnalyticsPeriod
import com.example.model.AnalyticsSummary
import com.example.model.BudgetAlertStatus
import com.example.model.BudgetEvaluation
import com.example.model.CategoryBreakdownItem
import com.example.model.CategoryBudget
import com.example.model.ChartBucket
import com.example.model.Expense
import com.example.model.ExpenseCategory
import com.example.model.PaymentFilter
import com.example.model.PaymentSource
import com.example.model.PaymentSourceBreakdownItem
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object AnalyticsCalculator {

    fun filterByPaymentMode(expenses: List<Expense>, filter: PaymentFilter): List<Expense> {
        return when (filter) {
            PaymentFilter.ALL -> expenses
            PaymentFilter.CASH -> expenses.filter { it.resolvedPaymentSource() == PaymentSource.CASH }
            PaymentFilter.UPI -> expenses.filter { it.resolvedPaymentSource().supportsUpiChannel() }
            PaymentFilter.CARD_BANK -> expenses.filter {
                val src = it.resolvedPaymentSource()
                src == PaymentSource.CARD || src == PaymentSource.BANK_TRANSFER
            }
        }
    }

    fun computeAnalytics(
        allExpenses: List<Expense>,
        period: AnalyticsPeriod,
        periodOffset: Int,
        paymentFilter: PaymentFilter,
        nowMillis: Long = System.currentTimeMillis()
    ): AnalyticsSummary {
        val filtered = filterByPaymentMode(allExpenses, paymentFilter)
        val (startMillis, endMillis, prevStartMillis, periodLabel) = resolvePeriodBounds(
            period = period,
            offset = periodOffset,
            nowMillis = nowMillis
        )

        val currentExpenses = filtered.filter { it.occurredAt in startMillis until endMillis }
        val prevExpenses = filtered.filter { it.occurredAt in prevStartMillis until startMillis }

        val totalSpent = currentExpenses.sumOf { it.amount }
        val prevSpent = prevExpenses.sumOf { it.amount }
        val deltaPercent = if (prevSpent > 0.01) {
            (((totalSpent - prevSpent) / prevSpent) * 100.0).toFloat()
        } else {
            null
        }

        val buckets = buildBuckets(period, startMillis, currentExpenses)

        val (avgValue, avgLabel) = when (period) {
            AnalyticsPeriod.WEEKLY -> (totalSpent / 7.0) to "Daily Avg"
            AnalyticsPeriod.MONTHLY -> {
                val cal = Calendar.getInstance().apply { timeInMillis = startMillis }
                val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH).coerceAtLeast(1)
                (totalSpent / days.toDouble()) to "Daily Avg"
            }
            AnalyticsPeriod.YEARLY -> (totalSpent / 12.0) to "Monthly Avg"
        }

        val categoryBreakdown = currentExpenses
            .groupBy { it.resolvedCategory() }
            .map { (cat, list) ->
                val sum = list.sumOf { it.amount }
                CategoryBreakdownItem(
                    category = cat,
                    amount = sum,
                    sharePercent = if (totalSpent > 0.0) ((sum / totalSpent) * 100.0).toFloat() else 0f,
                    count = list.size
                )
            }
            .sortedByDescending { it.amount }

        val paymentBreakdown = currentExpenses
            .groupBy { it.resolvedPaymentSource() }
            .map { (src, list) ->
                val sum = list.sumOf { it.amount }
                PaymentSourceBreakdownItem(
                    source = src,
                    amount = sum,
                    sharePercent = if (totalSpent > 0.0) ((sum / totalSpent) * 100.0).toFloat() else 0f,
                    count = list.size
                )
            }
            .sortedByDescending { it.amount }

        return AnalyticsSummary(
            periodLabel = periodLabel,
            totalSpent = totalSpent,
            previousPeriodSpent = prevSpent,
            deltaPercent = deltaPercent,
            averagePerBucket = avgValue,
            averageLabel = avgLabel,
            transactionCount = currentExpenses.size,
            topCategory = categoryBreakdown.firstOrNull(),
            buckets = buckets,
            categoryBreakdown = categoryBreakdown,
            paymentBreakdown = paymentBreakdown
        )
    }

    fun currentMonthBounds(nowMillis: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = cal.timeInMillis
        cal.add(Calendar.MONTH, 1)
        val end = cal.timeInMillis
        return start to end
    }

    fun evaluateMonthlyBudgets(
        expenses: List<Expense>,
        budgets: List<CategoryBudget>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<BudgetEvaluation> {
        val (monthStart, monthEnd) = currentMonthBounds(nowMillis)
        val monthExpenses = expenses.filter { it.occurredAt in monthStart until monthEnd }
        val totalMonthSpend = monthExpenses.sumOf { it.amount }
        val spendByCategory = monthExpenses
            .groupBy { it.resolvedCategory().name }
            .mapValues { (_, list) -> list.sumOf { it.amount } }

        return budgets.map { budget ->
            val isOverall = budget.category == CategoryBudget.BUDGET_OVERALL_KEY
            val categoryEnum = if (isOverall) null else ExpenseCategory.fromRaw(budget.category)
            val spent = if (isOverall) totalMonthSpend else (spendByCategory[budget.category] ?: 0.0)
            val pct = if (budget.monthlyLimit > 0.0) {
                ((spent / budget.monthlyLimit) * 100.0).toFloat()
            } else {
                0f
            }
            val status = when {
                pct >= 100f -> BudgetAlertStatus.OVERSPENT
                pct >= budget.alertThresholdPercent.toFloat() -> BudgetAlertStatus.WARNING
                else -> BudgetAlertStatus.HEALTHY
            }
            BudgetEvaluation(
                categoryKey = budget.category,
                displayName = if (isOverall) "Overall Monthly Budget" else categoryEnum?.displayName ?: budget.category,
                spent = spent,
                limit = budget.monthlyLimit,
                thresholdPercent = budget.alertThresholdPercent,
                percentUsed = pct,
                status = status,
                category = categoryEnum,
                budget = budget
            )
        }.sortedWith(
            compareByDescending<BudgetEvaluation> { it.categoryKey == CategoryBudget.BUDGET_OVERALL_KEY }
                .thenByDescending { it.percentUsed }
        )
    }

    private data class PeriodBounds(
        val start: Long,
        val end: Long,
        val prevStart: Long,
        val label: String
    )

    private fun resolvePeriodBounds(
        period: AnalyticsPeriod,
        offset: Int,
        nowMillis: Long
    ): PeriodBounds {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        return when (period) {
            AnalyticsPeriod.WEEKLY -> {
                cal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                if (cal.timeInMillis > nowMillis) {
                    cal.add(Calendar.WEEK_OF_YEAR, -1)
                }
                cal.add(Calendar.WEEK_OF_YEAR, offset)
                val start = cal.timeInMillis

                val endCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 7) }
                val end = endCal.timeInMillis

                val prevCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -7) }
                val prevStart = prevCal.timeInMillis

                val displayEnd = (endCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
                val df = SimpleDateFormat("dd MMM", Locale.getDefault())
                val yf = SimpleDateFormat("yyyy", Locale.getDefault())
                val label = "${df.format(Date(start))} – ${df.format(displayEnd.time)} ${yf.format(displayEnd.time)}"
                PeriodBounds(start, end, prevStart, label)
            }

            AnalyticsPeriod.MONTHLY -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.add(Calendar.MONTH, offset)
                val start = cal.timeInMillis

                val endCal = (cal.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
                val end = endCal.timeInMillis

                val prevCal = (cal.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
                val prevStart = prevCal.timeInMillis

                val label = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(start))
                PeriodBounds(start, end, prevStart, label)
            }

            AnalyticsPeriod.YEARLY -> {
                cal.set(Calendar.MONTH, Calendar.JANUARY)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.add(Calendar.YEAR, offset)
                val start = cal.timeInMillis

                val endCal = (cal.clone() as Calendar).apply { add(Calendar.YEAR, 1) }
                val end = endCal.timeInMillis

                val prevCal = (cal.clone() as Calendar).apply { add(Calendar.YEAR, -1) }
                val prevStart = prevCal.timeInMillis

                val label = SimpleDateFormat("yyyy", Locale.getDefault()).format(Date(start))
                PeriodBounds(start, end, prevStart, label)
            }
        }
    }

    private fun buildBuckets(
        period: AnalyticsPeriod,
        periodStartMillis: Long,
        expenses: List<Expense>
    ): List<ChartBucket> {
        val baseCal = Calendar.getInstance().apply { timeInMillis = periodStartMillis }
        return when (period) {
            AnalyticsPeriod.WEEKLY -> {
                val shortFmt = SimpleDateFormat("EEE", Locale.getDefault())
                val fullFmt = SimpleDateFormat("EEE, dd MMM", Locale.getDefault())
                (0 until 7).map { dayOffset ->
                    val dayStart = (baseCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, dayOffset) }
                    val dayEnd = (dayStart.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
                    val matching = expenses.filter { it.occurredAt in dayStart.timeInMillis until dayEnd.timeInMillis }
                    ChartBucket(
                        label = shortFmt.format(dayStart.time),
                        fullLabel = fullFmt.format(dayStart.time),
                        amount = matching.sumOf { it.amount },
                        count = matching.size
                    )
                }
            }

            AnalyticsPeriod.MONTHLY -> {
                val maxDay = baseCal.getActualMaximum(Calendar.DAY_OF_MONTH)
                val ranges = buildList {
                    add(1 to 7)
                    add(8 to 14)
                    add(15 to 21)
                    add(22 to minOf(28, maxDay))
                    if (maxDay > 28) add(29 to maxDay)
                }
                val monthShort = SimpleDateFormat("MMM", Locale.getDefault()).format(baseCal.time)
                ranges.mapIndexed { idx, (startDay, endDay) ->
                    val bucketStart = (baseCal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, startDay) }
                    val bucketEnd = (baseCal.clone() as Calendar).apply {
                        set(Calendar.DAY_OF_MONTH, endDay)
                        add(Calendar.DAY_OF_MONTH, 1)
                    }
                    val matching = expenses.filter { it.occurredAt in bucketStart.timeInMillis until bucketEnd.timeInMillis }
                    ChartBucket(
                        label = "W${idx + 1}",
                        fullLabel = "$monthShort $startDay–$endDay",
                        amount = matching.sumOf { it.amount },
                        count = matching.size
                    )
                }
            }

            AnalyticsPeriod.YEARLY -> {
                val shortFmt = SimpleDateFormat("MMM", Locale.getDefault())
                val fullFmt = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
                (0 until 12).map { monthIdx ->
                    val monthStart = (baseCal.clone() as Calendar).apply { set(Calendar.MONTH, monthIdx) }
                    val monthEnd = (monthStart.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
                    val matching = expenses.filter { it.occurredAt in monthStart.timeInMillis until monthEnd.timeInMillis }
                    ChartBucket(
                        label = shortFmt.format(monthStart.time).take(1),
                        fullLabel = fullFmt.format(monthStart.time),
                        amount = matching.sumOf { it.amount },
                        count = matching.size
                    )
                }
            }
        }
    }
}
