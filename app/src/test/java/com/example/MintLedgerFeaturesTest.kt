package com.example

import com.example.data.AppPreferences
import com.example.data.AppThemeMode
import com.example.data.local.LocalBudgetEntity
import com.example.data.local.LocalExpenseEntity
import com.example.model.AnalyticsPeriod
import com.example.model.Expense
import com.example.model.ExpenseCategory
import com.example.model.LedgerDateFilterMode
import com.example.model.LedgerDateFilterState
import com.example.model.LedgerPaymentFilter
import com.example.model.PaymentFilter
import com.example.model.PaymentSource
import com.example.model.RecurringBillStatus
import com.example.upi.SmartCategoryDetector
import com.example.upi.UpiNotificationParser
import com.example.upi.UpiQrParser
import com.example.util.AnalyticsCalculator
import com.example.util.CsvExporter
import com.example.util.JsonBackupManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class MintLedgerFeaturesTest {

    @Test
    fun `upiQrParser parses full and minimal upi payloads`() {
        val full = UpiQrParser.parse(
            "upi://pay?pa=merchant@okicici&pn=Chai%20Point&am=145.50&tn=Evening%20snacks&cu=INR"
        )
        assertNotNull(full)
        assertEquals("merchant@okicici", full?.upiId)
        assertEquals("Chai Point", full?.payeeName)
        assertEquals(145.50, full?.amount ?: 0.0, 0.001)
        assertEquals("Evening snacks", full?.note)

        val minimal = UpiQrParser.parse("upi://pay?pa=rahul.sharma@ybl")
        assertNotNull(minimal)
        assertEquals("rahul.sharma@ybl", minimal?.upiId)
        assertEquals("Rahul sharma", minimal?.payeeName)
        assertNull(minimal?.amount)

        assertNull(UpiQrParser.parse("https://example.com/not-upi"))
        assertNull(UpiQrParser.parse("upi://pay?pn=MissingVpa"))
    }

    @Test
    fun `ledger filters match merchant note amount payment method category and date`() {
        val nov10Millis = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 10, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val nov14Millis = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 14, 18, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val nov15Millis = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 15, 11, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val expenses = listOf(
            Expense(
                id = "1",
                title = "Zepto Groceries",
                amount = 640.0,
                category = ExpenseCategory.GROCERIES.name,
                paymentSource = PaymentSource.GPAY.name,
                note = "Milk and bread",
                occurredAt = nov10Millis
            ),
            Expense(
                id = "2",
                title = "Auto Rickshaw",
                amount = 85.0,
                category = ExpenseCategory.TRANSPORT.name,
                paymentSource = PaymentSource.CASH.name,
                note = "Station drop",
                occurredAt = nov14Millis
            ),
            Expense(
                id = "3",
                title = "Airtel Fiber",
                amount = 999.0,
                category = ExpenseCategory.BILLS.name,
                paymentSource = PaymentSource.NAVI.name,
                occurredAt = nov15Millis
            )
        )

        val byGpay = AnalyticsCalculator.filterExpensesForLedger(
            expenses = expenses,
            paymentFilter = LedgerPaymentFilter.GPAY,
            categoryFilter = null,
            searchQuery = ""
        )
        assertEquals(listOf("1"), byGpay.map { it.id })

        val byAmount = AnalyticsCalculator.filterExpensesForLedger(
            expenses = expenses,
            paymentFilter = LedgerPaymentFilter.ALL,
            categoryFilter = null,
            searchQuery = "999"
        )
        assertEquals(listOf("3"), byAmount.map { it.id })

        val byNoteAndCategory = AnalyticsCalculator.filterExpensesForLedger(
            expenses = expenses,
            paymentFilter = LedgerPaymentFilter.CASH,
            categoryFilter = ExpenseCategory.TRANSPORT,
            searchQuery = "station"
        )
        assertEquals(listOf("2"), byNoteAndCategory.map { it.id })

        // Natural date text search in search bar
        val byDateQuery = AnalyticsCalculator.filterExpensesForLedger(
            expenses = expenses,
            paymentFilter = LedgerPaymentFilter.ALL,
            categoryFilter = null,
            searchQuery = "14 Nov 2026",
            nowMillis = nov15Millis
        )
        assertEquals(listOf("2"), byDateQuery.map { it.id })

        val byIsoDateQuery = AnalyticsCalculator.filterExpensesForLedger(
            expenses = expenses,
            paymentFilter = LedgerPaymentFilter.ALL,
            categoryFilter = null,
            searchQuery = "2026-11-10",
            nowMillis = nov15Millis
        )
        assertEquals(listOf("1"), byIsoDateQuery.map { it.id })

        val byTodayQuery = AnalyticsCalculator.filterExpensesForLedger(
            expenses = expenses,
            paymentFilter = LedgerPaymentFilter.ALL,
            categoryFilter = null,
            searchQuery = "Today",
            nowMillis = nov15Millis
        )
        assertEquals(listOf("3"), byTodayQuery.map { it.id })

        // Calendar single date & custom date range filters
        val bySingleDateFilter = AnalyticsCalculator.filterExpensesForLedger(
            expenses = expenses,
            paymentFilter = LedgerPaymentFilter.ALL,
            categoryFilter = null,
            searchQuery = "",
            dateFilter = LedgerDateFilterState(
                mode = LedgerDateFilterMode.SINGLE_DATE,
                selectedDateMillis = nov14Millis
            ),
            nowMillis = nov15Millis
        )
        assertEquals(listOf("2"), bySingleDateFilter.map { it.id })

        val byDateRangeFilter = AnalyticsCalculator.filterExpensesForLedger(
            expenses = expenses,
            paymentFilter = LedgerPaymentFilter.ALL,
            categoryFilter = null,
            searchQuery = "",
            dateFilter = LedgerDateFilterState(
                mode = LedgerDateFilterMode.CUSTOM_RANGE,
                rangeStartMillis = nov10Millis,
                rangeEndMillis = nov14Millis
            ),
            nowMillis = nov15Millis
        )
        assertEquals(listOf("1", "2"), byDateRangeFilter.map { it.id })
    }

    @Test
    fun `computeRecurringBills distinguishes due now upcoming and paid this month`() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 15, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val paidThisMonth = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 5, 10, 0, 0)
        }.timeInMillis
        val dueNowPrevMonth = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 10, 10, 0, 0)
        }.timeInMillis
        val upcomingPrevMonth = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 22, 10, 0, 0)
        }.timeInMillis

        val bills = AnalyticsCalculator.computeRecurringBills(
            expenses = listOf(
                Expense(
                    id = "paid",
                    title = "Rent",
                    amount = 15000.0,
                    category = ExpenseCategory.BILLS.name,
                    paymentSource = PaymentSource.BANK_TRANSFER.name,
                    occurredAt = paidThisMonth,
                    recurringMonthly = true
                ),
                Expense(
                    id = "due",
                    title = "Wi-Fi",
                    amount = 799.0,
                    category = ExpenseCategory.BILLS.name,
                    paymentSource = PaymentSource.GPAY.name,
                    occurredAt = dueNowPrevMonth,
                    recurringMonthly = true
                ),
                Expense(
                    id = "upcoming",
                    title = "Mobile Recharge",
                    amount = 299.0,
                    category = ExpenseCategory.BILLS.name,
                    paymentSource = PaymentSource.PHONEPE.name,
                    occurredAt = upcomingPrevMonth,
                    recurringMonthly = true
                )
            ),
            nowMillis = nowCal.timeInMillis
        )

        assertEquals(3, bills.size)
        assertEquals("due", bills[0].latestExpense.id)
        assertEquals(RecurringBillStatus.DUE_NOW, bills[0].status)
        assertEquals("upcoming", bills[1].latestExpense.id)
        assertEquals(RecurringBillStatus.UPCOMING, bills[1].status)
        assertEquals("paid", bills[2].latestExpense.id)
        assertEquals(RecurringBillStatus.PAID_THIS_MONTH, bills[2].status)
    }

    @Test
    fun `csvExporter escapes commas quotes and formula prefixes`() {
        assertEquals("Coffee", CsvExporter.escapeCsvCell("Coffee"))
        assertEquals("\"Milk, Bread\"", CsvExporter.escapeCsvCell("Milk, Bread"))
        assertEquals("\"Cafe \"\"Mint\"\"\"", CsvExporter.escapeCsvCell("Cafe \"Mint\""))
        assertEquals("'=SUM(A1:A2)", CsvExporter.escapeCsvCell("=SUM(A1:A2)"))
    }

    @Test
    fun `upiNotificationParser parses valid debit notifications and rejects credits or otps`() {
        val gpayDebit = UpiNotificationParser.parse(
            packageName = "com.google.android.apps.nbu.paisa.user",
            title = "Paid ₹340.00 to Swiggy",
            text = "UPI Ref No 432198765432 • Completed via Google Pay"
        )
        assertNotNull(gpayDebit)
        assertEquals(340.0, gpayDebit?.amount ?: 0.0, 0.001)
        assertEquals("Swiggy", gpayDebit?.payeeName)
        assertEquals(PaymentSource.GPAY, gpayDebit?.paymentSource)
        assertEquals(ExpenseCategory.FOOD, gpayDebit?.category)
        assertTrue(gpayDebit?.upiTxnRef?.startsWith(Expense.AUTO_NOTIF_PREFIX) == true)

        val autoDetectedExpense = Expense(
            id = "auto1",
            title = gpayDebit!!.payeeName,
            amount = gpayDebit.amount,
            category = gpayDebit.category.name,
            paymentSource = gpayDebit.paymentSource.name,
            upiTxnRef = gpayDebit.upiTxnRef
        )
        assertTrue(autoDetectedExpense.isAutoDetectedVerified())
        assertTrue(autoDetectedExpense.isNotificationAutoDetected())
        assertNotNull(autoDetectedExpense.verifiedDetectionInfo())

        val manualExpense = Expense(
            id = "manual1",
            title = "Tea",
            amount = 20.0,
            category = ExpenseCategory.FOOD.name,
            paymentSource = PaymentSource.CASH.name
        )
        assertFalse(manualExpense.isAutoDetectedVerified())

        val otpNotif = UpiNotificationParser.parse(
            packageName = "com.google.android.apps.nbu.paisa.user",
            title = "OTP for transaction",
            text = "Your OTP is 429182 for Rs 500 payment"
        )
        assertNull(otpNotif)

        val creditNotif = UpiNotificationParser.parse(
            packageName = "com.phonepe.app",
            title = "Received ₹500 from Rahul",
            text = "Credited to your bank account"
        )
        assertNull(creditNotif)
    }

    @Test
    fun `smartCategoryDetector classifies Indian merchants accurately`() {
        assertEquals(
            ExpenseCategory.FOOD,
            SmartCategoryDetector.detectCategory("Zomato Limited", "")
        )
        assertEquals(
            ExpenseCategory.GROCERIES,
            SmartCategoryDetector.detectCategory("Blinkit Groceries", "")
        )
        assertEquals(
            ExpenseCategory.TRANSPORT,
            SmartCategoryDetector.detectCategory("Uber India", "")
        )
        assertEquals(
            ExpenseCategory.BILLS,
            SmartCategoryDetector.detectCategory("Jio Fiber Recharge", "")
        )
        assertEquals(
            ExpenseCategory.HEALTH,
            SmartCategoryDetector.detectCategory("Apollo Pharmacy", "")
        )
    }

    @Test
    fun `computeAnalytics populates timeOfDay dayOfWeek cumulative velocity and topMerchants`() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 15, 19, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val morningMillis = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 10, 9, 15, 0)
        }.timeInMillis
        val eveningMillis = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 14, 20, 10, 0)
        }.timeInMillis

        val summary = AnalyticsCalculator.computeAnalytics(
            allExpenses = listOf(
                Expense(
                    id = "e1",
                    title = "Swiggy",
                    amount = 450.0,
                    category = ExpenseCategory.FOOD.name,
                    paymentSource = PaymentSource.GPAY.name,
                    occurredAt = eveningMillis,
                    upiTxnRef = "AUTO-NOTIF-4321"
                ),
                Expense(
                    id = "e2",
                    title = "Swiggy",
                    amount = 350.0,
                    category = ExpenseCategory.FOOD.name,
                    paymentSource = PaymentSource.GPAY.name,
                    occurredAt = morningMillis
                ),
                Expense(
                    id = "e3",
                    title = "Metro Card",
                    amount = 200.0,
                    category = ExpenseCategory.TRANSPORT.name,
                    paymentSource = PaymentSource.PHONEPE.name,
                    occurredAt = morningMillis
                )
            ),
            period = AnalyticsPeriod.MONTHLY,
            periodOffset = 0,
            paymentFilter = PaymentFilter.ALL,
            nowMillis = nowCal.timeInMillis
        )

        assertEquals(1000.0, summary.totalSpent, 0.001)
        assertEquals(4, summary.timeOfDayBuckets.size)
        assertEquals(7, summary.dayOfWeekBuckets.size)
        assertTrue(summary.cumulativePoints.isNotEmpty())
        assertEquals("Swiggy", summary.topMerchants.first().merchantName)
        assertEquals(800.0, summary.topMerchants.first().amount, 0.001)
        assertEquals(2, summary.topMerchants.first().count)
        assertEquals("e1", summary.largestExpenses.first().id)
        assertTrue((summary.velocityMetrics?.dailyAverage ?: 0.0) > 0.0)
    }

    @Test
    fun `jsonBackupManager serializes and parses transactions budgets and settings`() {
        val sampleExpenses = listOf(
            LocalExpenseEntity(
                id = "exp-101",
                title = "Swiggy Instamart",
                amount = 525.50,
                category = ExpenseCategory.GROCERIES.name,
                paymentSource = PaymentSource.GPAY.name,
                upiId = "swiggy@okaxis",
                upiTxnRef = "AUTO-NOTIF-987654321",
                note = "Weekly groceries",
                occurredAt = 1732700000000L,
                recurringMonthly = false,
                createdAtMillis = 1732700000000L,
                updatedAtMillis = 1732700000000L,
                syncedToCloud = true
            ),
            LocalExpenseEntity(
                id = "exp-102",
                title = "Airtel Fiber",
                amount = 999.0,
                category = ExpenseCategory.BILLS.name,
                paymentSource = PaymentSource.NAVI.name,
                occurredAt = 1732600000000L,
                recurringMonthly = true,
                createdAtMillis = 1732600000000L,
                updatedAtMillis = 1732600000000L,
                syncedToCloud = false
            )
        )
        val sampleBudgets = listOf(
            LocalBudgetEntity(
                category = "OVERALL",
                monthlyLimit = 25000.0,
                alertThresholdPercent = 80L,
                createdAtMillis = 1732000000000L,
                updatedAtMillis = 1732000000000L,
                syncedToCloud = true
            )
        )
        val samplePrefs = AppPreferences(
            themeMode = AppThemeMode.DARK,
            autoDetectUpiNotifications = true,
            defaultUpiSource = PaymentSource.PHONEPE,
            defaultCategory = ExpenseCategory.GROCERIES,
            currencySymbol = "₹"
        )

        val json = JsonBackupManager.serializeBackup(
            expenses = sampleExpenses,
            budgets = sampleBudgets,
            preferences = samplePrefs,
            exportedAtMillis = 1732750000000L
        )

        val parsed = JsonBackupManager.parseBackup(json)
        assertEquals(2, parsed.expenses.size)
        assertEquals("exp-101", parsed.expenses[0].id)
        assertEquals("Swiggy Instamart", parsed.expenses[0].title)
        assertEquals(525.50, parsed.expenses[0].amount, 0.001)
        assertEquals("AUTO-NOTIF-987654321", parsed.expenses[0].upiTxnRef)
        assertTrue(parsed.expenses[1].recurringMonthly)

        assertEquals(1, parsed.budgets.size)
        assertEquals("OVERALL", parsed.budgets[0].category)
        assertEquals(25000.0, parsed.budgets[0].monthlyLimit, 0.001)

        assertNotNull(parsed.preferences)
        assertEquals(AppThemeMode.DARK, parsed.preferences?.themeMode)
        assertEquals(PaymentSource.PHONEPE, parsed.preferences?.defaultUpiSource)
        assertEquals(ExpenseCategory.GROCERIES, parsed.preferences?.defaultCategory)
    }
}
