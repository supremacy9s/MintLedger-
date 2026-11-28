package com.example.upi

import com.example.model.Expense
import com.example.model.ExpenseCategory
import com.example.model.PaymentSource
import java.util.Locale

data class ParsedUpiNotification(
    val payeeName: String,
    val amount: Double,
    val paymentSource: PaymentSource,
    val category: ExpenseCategory,
    val upiId: String?,
    val upiTxnRef: String,
    val summaryNote: String,
    val occurredAt: Long
)

object UpiNotificationParser {

    private val smsAndBankPackages = setOf(
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.mms"
    )

    private val ignoredPhrases = listOf(
        "otp", "one time password", "verification code",
        "received", "credited", "cashback", "refund", "reward",
        "request from", "collect request", "has requested", "requested ₹", "requested rs",
        "failed", "declined", "unsuccessful", "could not be", "pending"
    )

    private val debitPhrases = listOf(
        "paid", "sent", "debited", "payment of", "transferred", "spent", "completed"
    )

    // Matches ₹ 250, ₹1,240.50, Rs. 450, Rs 99, INR 1500.00
    private val amountRegex = Regex(
        """(?:₹|Rs\.?|INR)\s*([0-9]{1,3}(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    private val payeeToRegex = Regex(
        """(?:paid|sent|transferred|debited|payment)(?:\s+[^\n]{0,40}?)?\s+(?:to|at)\s+([A-Za-z0-9][A-Za-z0-9 .&'_\-/]{1,50}?)(?:\s+(?:on|via|using|from|ref|upi|txn|for|a/c|ac\b)|\s*[•.,|\n]|$)""",
        RegexOption.IGNORE_CASE
    )

    private val vpaRegex = Regex(
        """([a-zA-Z0-9.\-_]{2,64}@[a-zA-Z0-9.\-]{2,64})"""
    )

    private val refRegex = Regex(
        """(?:UPI\s*Ref(?:\s*No\.?)?|Ref(?:\s*No\.?)?|Txn(?:\s*ID)?|UTR)\s*[:\-]?\s*([A-Za-z0-9]{6,24})""",
        RegexOption.IGNORE_CASE
    )

    fun isSupportedPackage(packageName: String): Boolean {
        val pkg = packageName.lowercase(Locale.getDefault())
        if (PaymentSource.entries.any { it.packageName?.equals(pkg, ignoreCase = true) == true }) {
            return true
        }
        if (pkg in smsAndBankPackages) return true
        return pkg.contains("upi") || pkg.contains("bank") || pkg.contains("pay") || pkg.contains("paisa")
    }

    fun parse(
        packageName: String,
        title: String?,
        text: String?,
        bigText: String? = null,
        fallbackCategory: ExpenseCategory = ExpenseCategory.OTHER,
        nowMillis: Long = System.currentTimeMillis()
    ): ParsedUpiNotification? {
        if (!isSupportedPackage(packageName)) return null

        val cleanTitle = title?.trim().orEmpty()
        val body = (bigText?.trim()?.takeIf { it.isNotEmpty() } ?: text?.trim().orEmpty())
        val combined = "$cleanTitle $body".trim()
        if (combined.length < 6) return null

        val lower = combined.lowercase(Locale.getDefault())

        // Reject OTPs, credits, refunds, collect requests, or failed payments
        if (ignoredPhrases.any { lower.contains(it) }) {
            return null
        }

        // Require an explicit debit indicator
        if (debitPhrases.none { lower.contains(it) }) {
            return null
        }

        // Extract positive amount
        val amountMatch = amountRegex.find(combined) ?: return null
        val rawAmount = amountMatch.groupValues[1].replace(",", "")
        val amount = rawAmount.toDoubleOrNull()?.takeIf { it > 0.0 && it <= 100_000_000.0 } ?: return null

        val paymentSource = resolvePaymentSource(packageName, lower)
        val vpa = vpaRegex.find(combined)?.groupValues?.get(1)
        val payeeName = extractPayeeName(cleanTitle, body, combined, vpa, paymentSource)
        val rawRef = refRegex.find(combined)?.groupValues?.get(1)
            ?: "${paymentSource.name}-${nowMillis / 1000}"
        val taggedRef = "${Expense.AUTO_NOTIF_PREFIX}$rawRef".take(100)

        val detectedCategory = SmartCategoryDetector.detectCategory(
            payeeName = payeeName,
            note = combined,
            fallback = fallbackCategory
        )

        return ParsedUpiNotification(
            payeeName = payeeName.take(120),
            amount = amount,
            paymentSource = paymentSource,
            category = detectedCategory,
            upiId = vpa?.take(100),
            upiTxnRef = taggedRef,
            summaryNote = "Auto-detected from ${paymentSource.displayName} notification",
            occurredAt = nowMillis
        )
    }

    private fun resolvePaymentSource(packageName: String, lowerText: String): PaymentSource {
        val byPkg = PaymentSource.fromPackageName(packageName)
        if (byPkg != PaymentSource.UPI_OTHER) return byPkg
        return when {
            lowerText.contains("google pay") || lowerText.contains("gpay") -> PaymentSource.GPAY
            lowerText.contains("phonepe") -> PaymentSource.PHONEPE
            lowerText.contains("paytm") -> PaymentSource.PAYTM
            lowerText.contains("navi") -> PaymentSource.NAVI
            lowerText.contains("bhim") -> PaymentSource.BHIM
            else -> PaymentSource.UPI_OTHER
        }
    }

    private fun extractPayeeName(
        title: String,
        body: String,
        combined: String,
        vpa: String?,
        source: PaymentSource
    ): String {
        val fromRegex = payeeToRegex.find(combined)?.groupValues?.get(1)?.trim()
        if (!fromRegex.isNullOrBlank() && !isGenericTitle(fromRegex, source)) {
            return cleanMerchantTitle(fromRegex)
        }

        // Check if notification title itself is the merchant name (e.g., "Paid Swiggy" or "Zepto")
        val strippedTitle = title
            .replace(Regex("^(?:Paid|Sent to|Payment to)\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
        if (strippedTitle.isNotBlank() &&
            !isGenericTitle(strippedTitle, source) &&
            !amountRegex.containsMatchIn(strippedTitle)
        ) {
            return cleanMerchantTitle(strippedTitle)
        }

        if (!vpa.isNullOrBlank()) {
            return vpa.substringBefore('@')
                .replace('.', ' ')
                .replace('_', ' ')
                .trim()
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                .ifBlank { "${source.shortLabel} Merchant" }
        }

        return "${source.shortLabel} Payment"
    }

    private fun isGenericTitle(candidate: String, source: PaymentSource): Boolean {
        val lower = candidate.lowercase(Locale.getDefault()).trim()
        val genericNames = setOf(
            "google pay", "gpay", "phonepe", "paytm", "navi", "navi upi", "bhim",
            "upi", "payment successful", "transaction successful", "money sent",
            "payment complete", "bank", "alert", source.displayName.lowercase(Locale.getDefault())
        )
        return lower in genericNames || lower.length < 2
    }

    private fun cleanMerchantTitle(raw: String): String {
        return raw
            .replace(Regex("\\s+"), " ")
            .trim(' ', '.', ',', '-', ':')
            .ifBlank { "UPI Merchant" }
    }
}
