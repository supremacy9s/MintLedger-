package com.example.util

import com.example.model.AnalyticsPeriod
import com.example.model.AnalyticsSummary
import com.example.model.BudgetAlertStatus
import com.example.model.BudgetEvaluation
import com.example.model.CategoryBreakdownItem
import com.example.model.CategoryBudget
import com.example.model.ChartBucket
import com.example.model.CumulativeSpendPoint
import com.example.model.DayOfWeekBucket
import com.example.model.Expense
import com.example.model.ExpenseCategory
import com.example.model.LedgerDateFilterMode
import com.example.model.LedgerDateFilterState
import com.example.model.LedgerPaymentFilter
import com.example.model.MerchantSpendItem
import com.example.model.PaymentFilter
import com.example.model.PaymentSource
import com.example.model.PaymentSourceBreakdownItem
import com.example.model.RecurringBillItem
import com.example.model.RecurringBillStatus
import com.example.model.SpendingVelocityMetrics
import com.example.model.TimeOfDayBucket
import com.example.model.TimeOfDaySlot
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

    fun filterExpensesForLedger(
        expenses: List<Expense>,
        paymentFilter: LedgerPaymentFilter,
        categoryFilter: ExpenseCategory?,
        searchQuery: String,
        dateFilter: LedgerDateFilterState = LedgerDateFilterState(),
        nowMillis: Long = System.currentTimeMillis()
    ): List<Expense> {
        val byPayment = when (paymentFilter) {
            LedgerPaymentFilter.ALL -> expenses
            LedgerPaymentFilter.GPAY -> expenses.filter { it.resolvedPaymentSource() == PaymentSource.GPAY }
            LedgerPaymentFilter.PHONEPE -> expenses.filter { it.resolvedPaymentSource() == PaymentSource.PHONEPE }
            LedgerPaymentFilter.PAYTM -> expenses.filter { it.resolvedPaymentSource() == PaymentSource.PAYTM }
            LedgerPaymentFilter.NAVI -> expenses.filter { it.resolvedPaymentSource() == PaymentSource.NAVI }
            LedgerPaymentFilter.CASH -> expenses.filter { it.resolvedPaymentSource() == PaymentSource.CASH }
            LedgerPaymentFilter.OTHER -> expenses.filter {
                val src = it.resolvedPaymentSource()
                src == PaymentSource.BHIM || src == PaymentSource.UPI_OTHER ||
                    src == PaymentSource.CARD || src == PaymentSource.BANK_TRANSFER
            }
        }

        val byCategory = if (categoryFilter == null) {
            byPayment
        } else {
            byPayment.filter { it.resolvedCategory() == categoryFilter }
        }

        val byDate = filterByLedgerDate(byCategory, dateFilter, nowMillis)

        val q = searchQuery.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) return byDate

        return byDate.filter { expense ->
            val amtRaw = expense.amount.toString()
            val amtWhole = if (expense.amount % 1.0 == 0.0) expense.amount.toLong().toString() else ""
            val amtFormatted = Formatters.formatInr(expense.amount).lowercase(Locale.getDefault())
            val searchableDate = Formatters.buildSearchableDateText(expense.occurredAt, nowMillis)
            expense.title.lowercase(Locale.getDefault()).contains(q) ||
                (expense.note?.lowercase(Locale.getDefault())?.contains(q) == true) ||
                (expense.upiId?.lowercase(Locale.getDefault())?.contains(q) == true) ||
                (expense.upiTxnRef?.lowercase(Locale.getDefault())?.contains(q) == true) ||
                expense.resolvedCategory().displayName.lowercase(Locale.getDefault()).contains(q) ||
                expense.resolvedPaymentSource().displayName.lowercase(Locale.getDefault()).contains(q) ||
                amtRaw.contains(q) ||
                (amtWhole.isNotEmpty() && amtWhole.contains(q)) ||
                amtFormatted.contains(q) ||
                searchableDate.contains(q)
        }
    }

    private fun filterByLedgerDate(
        expenses: List<Expense>,
        dateFilter: LedgerDateFilterState,
        nowMillis: Long
    ): List<Expense> {
        return when (dateFilter.mode) {
            LedgerDateFilterMode.ALL -> expenses

            LedgerDateFilterMode.TODAY -> {
                val (start, end) = resolveDayBounds(nowMillis)
                expenses.filter { it.occurredAt in start..end }
            }

            LedgerDateFilterMode.LAST_7_DAYS -> {
                val (_, endOfToday) = resolveDayBounds(nowMillis)
                val startCal = Calendar.getInstance().apply {
                    timeInMillis = nowMillis
                    add(Calendar.DAY_OF_YEAR, -6)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                expenses.filter { it.occurredAt in startCal.timeInMillis..endOfToday }
            }

            LedgerDateFilterMode.THIS_MONTH -> {
                val startCal = Calendar.getInstance().apply {
                    timeInMillis = nowMillis
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val endCal = (startCal.clone() as Calendar).apply {
                    add(Calendar.MONTH, 1)
                }
                expenses.filter { it.occurredAt in startCal.timeInMillis until endCal.timeInMillis }
            }

            LedgerDateFilterMode.SINGLE_DATE -> {
                val target = dateFilter.selectedDateMillis ?: return expenses
                val (start, end) = resolveDayBounds(target)
                expenses.filter { it.occurredAt in start..end }
            }

            LedgerDateFilterMode.CUSTOM_RANGE -> {
                val rawStart = dateFilter.rangeStartMillis ?: return expenses
                val rawEnd = dateFilter.rangeEndMillis ?: rawStart
                val minMillis = minOf(rawStart, rawEnd)
                val maxMillis = maxOf(rawStart, rawEnd)
                val (start, _) = resolveDayBounds(minMillis)
                val (_, end) = resolveDayBounds(maxMillis)
                expenses.filter { it.occurredAt in start..end }
            }
        }
    }

    private fun resolveDayBounds(epochMillis: Long): Pair<Long, Long> {
        val startCal = Calendar.getInstance().apply {
            timeInMillis = epochMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endCal = (startCal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return startCal.timeInMillis to endCal.timeInMillis
    }

    fun filterExpensesForPeriod(
        allExpenses: List<Expense>,
        period: AnalyticsPeriod,
        periodOffset: Int,
        paymentFilter: PaymentFilter,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<String, List<Expense>> {
        val filtered = filterByPaymentMode(allExpenses, paymentFilter)
        val (startMillis, endMillis, _, periodLabel) = resolvePeriodBounds(
            period = period,
            offset = periodOffset,
            nowMillis = nowMillis
        )
        return periodLabel to filtered.filter { it.occurredAt in startMillis until endMillis }
    }

    fun computeRecurringBills(
        expenses: List<Expense>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<RecurringBillItem> {
        val recurring = expenses.filter { it.recurringMonthly }
        if (recurring.isEmpty()) return emptyList()

        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val currentYear = nowCal.get(Calendar.YEAR)
        val currentMonth = nowCal.get(Calendar.MONTH)
        val currentDay = nowCal.get(Calendar.DAY_OF_MONTH)
        val currentMonthMaxDay = nowCal.getActualMaximum(Calendar.DAY_OF_MONTH)

        val grouped = recurring.groupBy { exp ->
            "${exp.title.trim().lowercase(Locale.getDefault())}|${exp.category}|${exp.paymentSource}"
        }

        return grouped.values.mapNotNull { group ->
            val latest = group.maxByOrNull { it.occurredAt } ?: return@mapNotNull null
            val latestCal = Calendar.getInstance().apply { timeInMillis = latest.occurredAt }
            val anchorDay = latestCal.get(Calendar.DAY_OF_MONTH).coerceIn(1, 31)

            val loggedThisMonth = latestCal.get(Calendar.YEAR) == currentYear &&
                latestCal.get(Calendar.MONTH) == currentMonth

            if (loggedThisMonth) {
                val nextCal = (nowCal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                    add(Calendar.MONTH, 1)
                    val maxNext = getActualMaximum(Calendar.DAY_OF_MONTH)
                    set(Calendar.DAY_OF_MONTH, minOf(anchorDay, maxNext))
                    set(Calendar.HOUR_OF_DAY, 9)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                RecurringBillItem(
                    latestExpense = latest,
                    dueDayOfMonth = anchorDay,
                    nextDueMillis = nextCal.timeInMillis,
                    status = RecurringBillStatus.PAID_THIS_MONTH
                )
            } else {
                val thisMonthDueDay = minOf(anchorDay, currentMonthMaxDay)
                val dueCal = (nowCal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, thisMonthDueDay)
                    set(Calendar.HOUR_OF_DAY, 9)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val status = if (currentDay >= thisMonthDueDay) {
                    RecurringBillStatus.DUE_NOW
                } else {
                    RecurringBillStatus.UPCOMING
                }
                RecurringBillItem(
                    latestExpense = latest,
                    dueDayOfMonth = anchorDay,
                    nextDueMillis = dueCal.timeInMillis,
                    status = status
                )
            }
        }.sortedWith(
            compareBy<RecurringBillItem> { it.status.ordinal }
                .thenBy { it.nextDueMillis }
        )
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
        val prevBuckets = buildBuckets(period, prevStartMillis, prevExpenses)

        val timeOfDayBuckets = buildTimeOfDayBuckets(currentExpenses, totalSpent)
        val dayOfWeekBuckets = buildDayOfWeekBuckets(currentExpenses, totalSpent)
        val cumulativePoints = buildCumulativePoints(buckets, prevBuckets)
        val velocityMetrics = buildVelocityMetrics(
            period = period,
            periodOffset = periodOffset,
            startMillis = startMillis,
            endMillis = endMillis,
            nowMillis = nowMillis,
            currentExpenses = currentExpenses,
            totalSpent = totalSpent,
            dayOfWeekBuckets = dayOfWeekBuckets,
            timeOfDayBuckets = timeOfDayBuckets
        )
        val topMerchants = buildTopMerchants(currentExpenses, totalSpent)
        val largestExpenses = currentExpenses
            .sortedByDescending { it.amount }
            .take(5)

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
            timeOfDayBuckets = timeOfDayBuckets,
            dayOfWeekBuckets = dayOfWeekBuckets,
            cumulativePoints = cumulativePoints,
            velocityMetrics = velocityMetrics,
            topMerchants = topMerchants,
            largestExpenses = largestExpenses,
            categoryBreakdown = categoryBreakdown,
            paymentBreakdown = paymentBreakdown
        )
    }

    private fun buildTimeOfDayBuckets(
        expenses: List<Expense>,
        totalSpent: Double
    ): List<TimeOfDayBucket> {
        val cal = Calendar.getInstance()
        val bySlot = expenses.groupBy { exp ->
            cal.timeInMillis = exp.occurredAt
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            when (hour) {
                in 6..11 -> TimeOfDaySlot.MORNING
                in 12..16 -> TimeOfDaySlot.AFTERNOON
                in 17..20 -> TimeOfDaySlot.EVENING
                else -> TimeOfDaySlot.NIGHT
            }
        }
        return TimeOfDaySlot.entries.map { slot ->
            val list = bySlot[slot].orEmpty()
            val sum = list.sumOf { it.amount }
            TimeOfDayBucket(
                slot = slot,
                amount = sum,
                count = list.size,
                sharePercent = if (totalSpent > 0.0) ((sum / totalSpent) * 100.0).toFloat() else 0f
            )
        }
    }

    private fun buildDayOfWeekBuckets(
        expenses: List<Expense>,
        totalSpent: Double
    ): List<DayOfWeekBucket> {
        val dayConfigs = listOf(
            Triple(Calendar.MONDAY, "Mon", "Monday"),
            Triple(Calendar.TUESDAY, "Tue", "Tuesday"),
            Triple(Calendar.WEDNESDAY, "Wed", "Wednesday"),
            Triple(Calendar.THURSDAY, "Thu", "Thursday"),
            Triple(Calendar.FRIDAY, "Fri", "Friday"),
            Triple(Calendar.SATURDAY, "Sat", "Saturday"),
            Triple(Calendar.SUNDAY, "Sun", "Sunday")
        )
        val cal = Calendar.getInstance()
        val byDow = expenses.groupBy { exp ->
            cal.timeInMillis = exp.occurredAt
            cal.get(Calendar.DAY_OF_WEEK)
        }
        return dayConfigs.map { (calDay, shortLabel, fullName) ->
            val list = byDow[calDay].orEmpty()
            val sum = list.sumOf { it.amount }
            val isWeekend = calDay == Calendar.SATURDAY || calDay == Calendar.SUNDAY
            DayOfWeekBucket(
                shortLabel = shortLabel,
                fullDayName = fullName,
                amount = sum,
                count = list.size,
                sharePercent = if (totalSpent > 0.0) ((sum / totalSpent) * 100.0).toFloat() else 0f,
                isWeekend = isWeekend
            )
        }
    }

    private fun buildCumulativePoints(
        currentBuckets: List<ChartBucket>,
        prevBuckets: List<ChartBucket>
    ): List<CumulativeSpendPoint> {
        var runningCurrent = 0.0
        var runningPrev = 0.0
        val maxSize = currentBuckets.size
        return (0 until maxSize).map { idx ->
            val curBucket = currentBuckets[idx]
            val prevAmount = prevBuckets.getOrNull(idx)?.amount ?: 0.0
            runningCurrent += curBucket.amount
            runningPrev += prevAmount
            CumulativeSpendPoint(
                label = curBucket.label,
                fullLabel = curBucket.fullLabel,
                currentCumulative = runningCurrent,
                previousCumulative = runningPrev,
                bucketAmount = curBucket.amount
            )
        }
    }

    private fun buildVelocityMetrics(
        period: AnalyticsPeriod,
        periodOffset: Int,
        startMillis: Long,
        endMillis: Long,
        nowMillis: Long,
        currentExpenses: List<Expense>,
        totalSpent: Double,
        dayOfWeekBuckets: List<DayOfWeekBucket>,
        timeOfDayBuckets: List<TimeOfDayBucket>
    ): SpendingVelocityMetrics {
        val millisPerDay = 86_400_000L
        val totalDays = ((endMillis - startMillis) / millisPerDay).toInt().coerceAtLeast(1)
        val elapsedDays = if (periodOffset == 0 && nowMillis in startMillis until endMillis) {
            (((nowMillis - startMillis) / millisPerDay).toInt() + 1).coerceIn(1, totalDays)
        } else {
            totalDays
        }

        val dailyBurn = totalSpent / elapsedDays.toDouble()
        val projectedTotal = if (periodOffset == 0) {
            dailyBurn * totalDays.toDouble()
        } else {
            totalSpent
        }

        val cal = Calendar.getInstance()
        val activeDays = currentExpenses.map { exp ->
            cal.timeInMillis = exp.occurredAt
            "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
        }.distinct().size

        val weekendSpend = dayOfWeekBuckets.filter { it.isWeekend }.sumOf { it.amount }
        val weekdaySpend = (totalSpent - weekendSpend).coerceAtLeast(0.0)
        val weekendShare = if (totalSpent > 0.0) ((weekendSpend / totalSpent) * 100.0).toFloat() else 0f

        val peakDay = dayOfWeekBuckets.maxByOrNull { it.amount }?.takeIf { it.amount > 0.0 }?.fullDayName
        val peakSlot = timeOfDayBuckets.maxByOrNull { it.amount }?.takeIf { it.amount > 0.0 }?.slot?.shortLabel

        return SpendingVelocityMetrics(
            dailyAverage = dailyBurn,
            projectedPeriodTotal = projectedTotal,
            activeDaysCount = activeDays,
            totalDaysInPeriod = totalDays,
            weekdaySpend = weekdaySpend,
            weekendSpend = weekendSpend,
            weekendSharePercent = weekendShare,
            peakDayLabel = peakDay,
            peakTimeSlotLabel = peakSlot
        )
    }

    private fun buildTopMerchants(
        expenses: List<Expense>,
        totalSpent: Double
    ): List<MerchantSpendItem> {
        if (expenses.isEmpty()) return emptyList()
        return expenses
            .groupBy { it.title.trim().lowercase(Locale.getDefault()) }
            .values
            .mapNotNull { list ->
                val first = list.firstOrNull() ?: return@mapNotNull null
                val sum = list.sumOf { it.amount }
                val primaryCategory = list
                    .groupBy { it.resolvedCategory() }
                    .maxByOrNull { (_, items) -> items.size }
                    ?.key ?: first.resolvedCategory()
                MerchantSpendItem(
                    merchantName = first.title.trim(),
                    amount = sum,
                    count = list.size,
                    sharePercent = if (totalSpent > 0.0) ((sum / totalSpent) * 100.0).toFloat() else 0f,
                    primaryCategory = primaryCategory
                )
            }
            .sortedByDescending { it.amount }
            .take(5)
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
