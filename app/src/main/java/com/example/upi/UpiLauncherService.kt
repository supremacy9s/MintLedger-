package com.example.upi

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.example.model.InstalledUpiApp
import com.example.model.PaymentSource
import java.util.Locale
import java.util.UUID

sealed interface UpiPaymentOutcome {
    data class Success(val txnId: String?, val txnRef: String?) : UpiPaymentOutcome
    data class Submitted(val txnId: String?, val txnRef: String?) : UpiPaymentOutcome
    data class Failed(val reason: String) : UpiPaymentOutcome
    data class Ambiguous(val message: String) : UpiPaymentOutcome
}

object UpiLauncherService {

    private val priorityUpiSources = listOf(
        PaymentSource.GPAY,
        PaymentSource.NAVI,
        PaymentSource.PHONEPE,
        PaymentSource.PAYTM,
        PaymentSource.BHIM
    )

    fun detectUpiApps(context: Context): List<InstalledUpiApp> {
        val pm = context.packageManager
        val probeUri = Uri.parse("upi://pay?pa=probe@upi&pn=Probe&cu=INR")
        val probeIntent = Intent(Intent.ACTION_VIEW, probeUri)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(probeIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(probeIntent, 0)
        }
        val availablePackages = resolveInfos.mapNotNull { it.activityInfo?.packageName }.toSet()

        return priorityUpiSources.map { source ->
            val pkg = source.packageName
            val installed = pkg != null && (pkg in availablePackages || isPackageInstalled(pm, pkg))
            InstalledUpiApp(
                source = source,
                packageName = pkg,
                displayLabel = source.shortLabel,
                installed = installed
            )
        }
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun generateTxnRef(): String =
        "ML" + UUID.randomUUID().toString().replace("-", "").take(14).uppercase(Locale.US)

    fun buildUpiPayIntent(
        upiId: String,
        payeeName: String,
        amount: Double,
        note: String?,
        txnRef: String,
        targetPackage: String?
    ): Intent {
        val formattedAmount = String.format(Locale.US, "%.2f", amount)
        val uriBuilder = Uri.Builder()
            .scheme("upi")
            .authority("pay")
            .appendQueryParameter("pa", upiId.trim())
            .appendQueryParameter("pn", payeeName.trim())
            .appendQueryParameter("tr", txnRef)
            .appendQueryParameter("tn", note?.trim()?.takeIf { it.isNotEmpty() } ?: "MintLedger Expense")
            .appendQueryParameter("am", formattedAmount)
            .appendQueryParameter("cu", "INR")

        return Intent(Intent.ACTION_VIEW, uriBuilder.build()).apply {
            if (!targetPackage.isNullOrBlank()) {
                setPackage(targetPackage)
            }
        }
    }

    fun canHandleIntent(context: Context, intent: Intent): Boolean {
        val pm = context.packageManager
        val matches = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return matches.isNotEmpty()
    }

    fun parseUpiActivityResult(resultCode: Int, data: Intent?): UpiPaymentOutcome {
        if (data == null) {
            return if (resultCode == Activity.RESULT_CANCELED) {
                UpiPaymentOutcome.Ambiguous(
                    "Returned from UPI app without a status code. Did your payment go through?"
                )
            } else {
                UpiPaymentOutcome.Ambiguous(
                    "UPI app returned without transaction details. Confirm to log this payment."
                )
            }
        }

        val rawResponse = data.getStringExtra("response")
            ?: data.getStringExtra("Status")
            ?: ""

        if (rawResponse.isBlank()) {
            return UpiPaymentOutcome.Ambiguous(
                "UPI app did not include a confirmation string. Confirm if you completed the payment."
            )
        }

        val parsed = parseKeyValueResponse(rawResponse)
        val status = (parsed["status"] ?: data.getStringExtra("Status") ?: "")
            .trim()
            .uppercase(Locale.US)
        val txnId = parsed["txnid"] ?: parsed["approvalrefno"]
        val txnRef = parsed["txnref"] ?: data.getStringExtra("txnRef")

        return when (status) {
            "SUCCESS" -> UpiPaymentOutcome.Success(txnId = txnId, txnRef = txnRef)
            "SUBMITTED", "PENDING" -> UpiPaymentOutcome.Submitted(txnId = txnId, txnRef = txnRef)
            "FAILURE", "FAILED" -> UpiPaymentOutcome.Failed(
                reason = parsed["responsemessage"] ?: "UPI payment failed or was declined."
            )
            else -> {
                if (rawResponse.contains("SUCCESS", ignoreCase = true)) {
                    UpiPaymentOutcome.Success(txnId = txnId, txnRef = txnRef)
                } else if (rawResponse.contains("FAIL", ignoreCase = true)) {
                    UpiPaymentOutcome.Failed("UPI payment was not completed.")
                } else {
                    UpiPaymentOutcome.Ambiguous(
                        "Payment status was '$status'. Confirm below if money was debited."
                    )
                }
            }
        }
    }

    private fun parseKeyValueResponse(raw: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        raw.split("&").forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = pair.substring(0, idx).trim().lowercase(Locale.US)
                val value = pair.substring(idx + 1).trim()
                result[key] = value
            }
        }
        return result
    }
}
