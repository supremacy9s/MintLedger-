package com.example.upi

import android.net.Uri
import com.example.util.Formatters
import java.util.Locale

data class UpiQrPayload(
    val upiId: String,
    val payeeName: String,
    val amount: Double?,
    val note: String?
)

object UpiQrParser {

    fun parse(rawValue: String?): UpiQrPayload? {
        val raw = rawValue?.trim() ?: return null
        if (!raw.startsWith("upi://", ignoreCase = true)) return null

        val normalized = "upi://" + raw.substring(6)
        val uri = runCatching { Uri.parse(normalized) }.getOrNull() ?: return null
        if (!uri.host.equals("pay", ignoreCase = true)) return null

        val pa = uri.getQueryParameter("pa")?.trim().orEmpty()
        if (!Formatters.isValidUpiId(pa)) return null

        val rawPn = uri.getQueryParameter("pn")?.trim().orEmpty()
        val payeeName = if (rawPn.isNotEmpty()) {
            rawPn.take(120)
        } else {
            pa.substringBefore('@')
                .replace('.', ' ')
                .replace('_', ' ')
                .trim()
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                .ifBlank { pa }
                .take(120)
        }

        val amount = uri.getQueryParameter("am")
            ?.trim()
            ?.replace(",", "")
            ?.toDoubleOrNull()
            ?.takeIf { it > 0.0 && it <= 100_000_000.0 }

        val note = uri.getQueryParameter("tn")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.take(300)

        return UpiQrPayload(
            upiId = pa.take(100),
            payeeName = payeeName,
            amount = amount,
            note = note
        )
    }
}
