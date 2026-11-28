package com.example.upi

import com.example.util.Formatters
import java.net.URLDecoder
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

        val afterScheme = raw.substring(6)
        val hostPart = afterScheme.substringBefore('?').substringBefore('/').trim()
        if (!hostPart.equals("pay", ignoreCase = true)) return null

        val queryPart = afterScheme.substringAfter('?', "")
        if (queryPart.isEmpty()) return null

        val params = mutableMapOf<String, String>()
        for (pair in queryPart.split('&')) {
            if (pair.isBlank()) continue
            val key = pair.substringBefore('=').trim().lowercase(Locale.US)
            val rawVal = pair.substringAfter('=', "")
            val decoded = runCatching { URLDecoder.decode(rawVal, "UTF-8") }.getOrDefault(rawVal)
            if (key.isNotEmpty() && !params.containsKey(key)) {
                params[key] = decoded
            }
        }

        val pa = params["pa"]?.trim().orEmpty()
        if (!Formatters.isValidUpiId(pa)) return null

        val rawPn = params["pn"]?.trim().orEmpty()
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

        val amount = params["am"]
            ?.trim()
            ?.replace(",", "")
            ?.toDoubleOrNull()
            ?.takeIf { it > 0.0 && it <= 100_000_000.0 }

        val note = params["tn"]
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
