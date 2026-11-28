package com.example.model

import androidx.annotation.Keep
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.BrandCardColor
import com.example.ui.theme.BrandCashColor
import com.example.ui.theme.BrandGPayColor
import com.example.ui.theme.BrandNaviColor
import com.example.ui.theme.BrandPaytmColor
import com.example.ui.theme.BrandPhonePeColor
import com.example.ui.theme.CatBillsColor
import com.example.ui.theme.CatEntertainmentColor
import com.example.ui.theme.CatFoodColor
import com.example.ui.theme.CatGroceriesColor
import com.example.ui.theme.CatHealthColor
import com.example.ui.theme.CatOtherColor
import com.example.ui.theme.CatShoppingColor
import com.example.ui.theme.CatTransferColor
import com.example.ui.theme.CatTransportColor
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.SlateSecondary
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

enum class ExpenseCategory(
    val displayName: String,
    val shortName: String,
    val icon: ImageVector,
    val color: Color
) {
    FOOD("Food & Dining", "Food", Icons.Rounded.Restaurant, CatFoodColor),
    GROCERIES("Groceries", "Groceries", Icons.Rounded.ShoppingCart, CatGroceriesColor),
    TRANSPORT("Transport & Fuel", "Transport", Icons.Rounded.DirectionsCar, CatTransportColor),
    SHOPPING("Shopping", "Shopping", Icons.Rounded.ShoppingBag, CatShoppingColor),
    BILLS("Bills & Utilities", "Bills", Icons.Rounded.ReceiptLong, CatBillsColor),
    ENTERTAINMENT("Entertainment", "Fun", Icons.Rounded.Movie, CatEntertainmentColor),
    HEALTH("Health & Medical", "Health", Icons.Rounded.LocalHospital, CatHealthColor),
    TRANSFER("Transfers & P2P", "Transfer", Icons.Rounded.SwapHoriz, CatTransferColor),
    OTHER("Other", "Other", Icons.Rounded.AccountBalanceWallet, CatOtherColor);

    companion object {
        fun fromRaw(raw: String?): ExpenseCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class PaymentSource(
    val displayName: String,
    val shortLabel: String,
    val packageName: String?,
    val accentColor: Color,
    val icon: ImageVector
) {
    CASH("Cash", "Cash", null, BrandCashColor, Icons.Rounded.Payments),
    GPAY("Google Pay", "GPay", "com.google.android.apps.nbu.paisa.user", BrandGPayColor, Icons.Rounded.AccountBalanceWallet),
    NAVI("Navi UPI", "Navi", "com.naviapp", BrandNaviColor, Icons.Rounded.AccountBalanceWallet),
    PHONEPE("PhonePe", "PhonePe", "com.phonepe.app", BrandPhonePeColor, Icons.Rounded.AccountBalanceWallet),
    PAYTM("Paytm", "Paytm", "net.one97.paytm", BrandPaytmColor, Icons.Rounded.AccountBalanceWallet),
    BHIM("BHIM UPI", "BHIM", "in.org.npci.upiapp", EmeraldPrimary, Icons.Rounded.AccountBalanceWallet),
    UPI_OTHER("Other UPI", "UPI", null, EmeraldPrimary, Icons.Rounded.AccountBalanceWallet),
    CARD("Card", "Card", null, BrandCardColor, Icons.Rounded.CreditCard),
    BANK_TRANSFER("Bank Transfer", "Bank", null, SlateSecondary, Icons.Rounded.AccountBalance);

    fun supportsUpiChannel(): Boolean =
        this == GPAY || this == NAVI || this == PHONEPE || this == PAYTM || this == BHIM || this == UPI_OTHER

    companion object {
        val upiApps: List<PaymentSource> = listOf(GPAY, NAVI, PHONEPE, PAYTM, BHIM, UPI_OTHER)

        fun fromRaw(raw: String?): PaymentSource =
            entries.firstOrNull { it.name == raw } ?: CASH

        fun fromPackageName(pkg: String?): PaymentSource =
            entries.firstOrNull { it.packageName != null && it.packageName == pkg } ?: UPI_OTHER
    }
}

data class VerifiedDetectionInfo(
    val title: String,
    val explanation: String,
    val sourceMethod: String,
    val referenceId: String
)

@Keep
@IgnoreExtraProperties
data class Expense(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val category: String = ExpenseCategory.OTHER.name,
    val paymentSource: String = PaymentSource.CASH.name,
    val upiId: String? = null,
    val upiTxnRef: String? = null,
    val note: String? = null,
    val occurredAt: Long = 0L,
    val recurringMonthly: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedCategory(): ExpenseCategory = ExpenseCategory.fromRaw(category)
    fun resolvedPaymentSource(): PaymentSource = PaymentSource.fromRaw(paymentSource)

    fun isAutoDetectedVerified(): Boolean =
        !upiTxnRef.isNullOrBlank()

    fun isNotificationAutoDetected(): Boolean =
        upiTxnRef?.startsWith(AUTO_NOTIF_PREFIX) == true

    fun verifiedDetectionInfo(): VerifiedDetectionInfo {
        val src = resolvedPaymentSource().displayName
        val rawRef = upiTxnRef.orEmpty()
        return if (isNotificationAutoDetected()) {
            val cleanRef = rawRef.removePrefix(AUTO_NOTIF_PREFIX).ifBlank { "AUTO" }
            VerifiedDetectionInfo(
                title = "Verified Auto-Detected Payment",
                explanation = "This amount, payee, and payment method were captured automatically by MintLedger from a $src payment notification on your device rather than typed manually.",
                sourceMethod = "$src Notification Auto-Detect",
                referenceId = cleanRef
            )
        } else {
            VerifiedDetectionInfo(
                title = "Verified UPI Payment",
                explanation = "This transaction was automatically logged after launching and completing a payment flow through $src.",
                sourceMethod = "$src Direct UPI Callback",
                referenceId = rawRef.ifBlank { "UPI-DIRECT" }
            )
        }
    }

    companion object {
        const val AUTO_NOTIF_PREFIX = "AUTO-NOTIF-"
    }
}

@Keep
@IgnoreExtraProperties
data class CategoryBudget(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = BUDGET_OVERALL_KEY,
    val monthlyLimit: Double = 0.0,
    val alertThresholdPercent: Long = 80L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    companion object {
        const val BUDGET_OVERALL_KEY = "OVERALL"
    }
}

enum class AnalyticsPeriod(val label: String) {
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    YEARLY("Yearly")
}

enum class AnalyticsChartMode(val label: String) {
    TREND("Trend"),
    TIME_OF_DAY("Time of Day"),
    DAY_OF_WEEK("Day of Week"),
    CUMULATIVE("Cumulative")
}

enum class TimeOfDaySlot(
    val shortLabel: String,
    val rangeLabel: String
) {
    MORNING("Morning", "6 AM – 12 PM"),
    AFTERNOON("Afternoon", "12 PM – 5 PM"),
    EVENING("Evening", "5 PM – 9 PM"),
    NIGHT("Night", "9 PM – 6 AM")
}

data class TimeOfDayBucket(
    val slot: TimeOfDaySlot,
    val amount: Double,
    val count: Int,
    val sharePercent: Float
)

data class DayOfWeekBucket(
    val shortLabel: String,
    val fullDayName: String,
    val amount: Double,
    val count: Int,
    val sharePercent: Float,
    val isWeekend: Boolean
)

data class CumulativeSpendPoint(
    val label: String,
    val fullLabel: String,
    val currentCumulative: Double,
    val previousCumulative: Double,
    val bucketAmount: Double
)

data class MerchantSpendItem(
    val merchantName: String,
    val amount: Double,
    val count: Int,
    val sharePercent: Float,
    val primaryCategory: ExpenseCategory
)

data class SpendingVelocityMetrics(
    val dailyAverage: Double,
    val projectedPeriodTotal: Double,
    val activeDaysCount: Int,
    val totalDaysInPeriod: Int,
    val weekdaySpend: Double,
    val weekendSpend: Double,
    val weekendSharePercent: Float,
    val peakDayLabel: String?,
    val peakTimeSlotLabel: String?
)

enum class PaymentFilter(val label: String) {
    ALL("All"),
    UPI("UPI"),
    CASH("Cash"),
    CARD_BANK("Card & Bank")
}

enum class LedgerPaymentFilter(val label: String) {
    ALL("All"),
    GPAY("GPay"),
    PHONEPE("PhonePe"),
    PAYTM("Paytm"),
    NAVI("Navi"),
    CASH("Cash"),
    OTHER("Other")
}

enum class LedgerDateFilterMode(val label: String) {
    ALL("All Dates"),
    TODAY("Today"),
    LAST_7_DAYS("Last 7 Days"),
    THIS_MONTH("This Month"),
    SINGLE_DATE("Pick Date"),
    CUSTOM_RANGE("Date Range")
}

data class LedgerDateFilterState(
    val mode: LedgerDateFilterMode = LedgerDateFilterMode.ALL,
    val selectedDateMillis: Long? = null,
    val rangeStartMillis: Long? = null,
    val rangeEndMillis: Long? = null
) {
    val isActive: Boolean
        get() = mode != LedgerDateFilterMode.ALL
}

enum class RecurringBillStatus {
    DUE_NOW,
    UPCOMING,
    PAID_THIS_MONTH
}

data class RecurringBillItem(
    val latestExpense: Expense,
    val dueDayOfMonth: Int,
    val nextDueMillis: Long,
    val status: RecurringBillStatus
)

enum class BudgetAlertStatus {
    HEALTHY,
    WARNING,
    OVERSPENT
}

data class BudgetEvaluation(
    val categoryKey: String,
    val displayName: String,
    val spent: Double,
    val limit: Double,
    val thresholdPercent: Long,
    val percentUsed: Float,
    val status: BudgetAlertStatus,
    val category: ExpenseCategory?,
    val budget: CategoryBudget
)

data class ChartBucket(
    val label: String,
    val fullLabel: String,
    val amount: Double,
    val count: Int
)

data class CategoryBreakdownItem(
    val category: ExpenseCategory,
    val amount: Double,
    val sharePercent: Float,
    val count: Int
)

data class PaymentSourceBreakdownItem(
    val source: PaymentSource,
    val amount: Double,
    val sharePercent: Float,
    val count: Int
)

data class AnalyticsSummary(
    val periodLabel: String,
    val totalSpent: Double,
    val previousPeriodSpent: Double,
    val deltaPercent: Float?,
    val averagePerBucket: Double,
    val averageLabel: String,
    val transactionCount: Int,
    val topCategory: CategoryBreakdownItem?,
    val buckets: List<ChartBucket>,
    val timeOfDayBuckets: List<TimeOfDayBucket> = emptyList(),
    val dayOfWeekBuckets: List<DayOfWeekBucket> = emptyList(),
    val cumulativePoints: List<CumulativeSpendPoint> = emptyList(),
    val velocityMetrics: SpendingVelocityMetrics? = null,
    val topMerchants: List<MerchantSpendItem> = emptyList(),
    val largestExpenses: List<Expense> = emptyList(),
    val categoryBreakdown: List<CategoryBreakdownItem>,
    val paymentBreakdown: List<PaymentSourceBreakdownItem>
)

data class InstalledUpiApp(
    val source: PaymentSource,
    val packageName: String?,
    val displayLabel: String,
    val installed: Boolean
)

data class PendingUpiDraft(
    val payeeName: String,
    val upiId: String,
    val amount: Double,
    val category: ExpenseCategory,
    val paymentSource: PaymentSource,
    val note: String?,
    val txnRef: String
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
