package com.example

import com.example.model.Expense
import com.example.model.ExpenseCategory
import com.example.model.LedgerPaymentFilter
import com.example.model.PaymentSource
import com.example.model.RecurringBillStatus
import com.example.upi.UpiQrParser
import com.example.util.AnalyticsCalculator
import com.example.util.CsvExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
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
    fun `ledger filters match merchant note amount payment method and category`() {
        val expenses = listOf(
            Expense(
                id = "1",
                title = "Zepto Groceries",
                amount = 640.0,
                category = ExpenseCategory.GROCERIES.name,
                paymentSource = PaymentSource.GPAY.name,
                note = "Milk and bread",
                occurredAt = 1000L
            ),
            Expense(
                id = "2",
                title = "Auto Rickshaw",
                amount = 85.0,
                category = ExpenseCategory.TRANSPORT.name,
                paymentSource = PaymentSource.CASH.name,
                note = "Station drop",
                occurredAt = 2000L
            ),
            Expense(
                id = "3",
                title = "Airtel Fiber",
                amount = 999.0,
                category = ExpenseCategory.BILLS.name,
                paymentSource = PaymentSource.NAVI.name,
                occurredAt = 3000L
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
}
