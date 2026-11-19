package com.example.util

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object Formatters {
    private val indianLocale = Locale("en", "IN")

    fun formatInr(amount: Double, showDecimalsIfWhole: Boolean = false): String {
        val nf = NumberFormat.getCurrencyInstance(indianLocale)
        val isWhole = abs(amount - amount.toLong()) < 0.005
        nf.maximumFractionDigits = if (isWhole && !showDecimalsIfWhole) 0 else 2
        nf.minimumFractionDigits = if (isWhole && !showDecimalsIfWhole) 0 else 2
        return nf.format(amount)
    }

    fun formatCompactInr(amount: Double): String {
        val absVal = abs(amount)
        val sign = if (amount < 0) "-" else ""
        return when {
            absVal >= 10_000_000 -> String.format(Locale.US, "%s₹%.1fCr", sign, absVal / 10_000_000.0)
            absVal >= 100_000 -> String.format(Locale.US, "%s₹%.1fL", sign, absVal / 100_000.0)
            absVal >= 1_000 -> String.format(Locale.US, "%s₹%.1fk", sign, absVal / 1_000.0)
            else -> formatInr(amount)
        }
    }

    fun formatDayHeader(epochMillis: Long): String {
        val nowCal = Calendar.getInstance()
        val targetCal = Calendar.getInstance().apply { timeInMillis = epochMillis }
        if (nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
            nowCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)
        ) {
            return "Today"
        }
        nowCal.add(Calendar.DAY_OF_YEAR, -1)
        if (nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
            nowCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)
        ) {
            return "Yesterday"
        }
        val fmt = SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault())
        return fmt.format(Date(epochMillis))
    }

    fun formatTime(epochMillis: Long): String {
        val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
        return fmt.format(Date(epochMillis))
    }

    fun formatShortDate(epochMillis: Long): String {
        val fmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        return fmt.format(Date(epochMillis))
    }

    fun formatMonthYear(epochMillis: Long): String {
        val fmt = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
        return fmt.format(Date(epochMillis))
    }

    fun isValidUpiId(upiId: String): Boolean {
        val trimmed = upiId.trim()
        return trimmed.matches(Regex("^[a-zA-Z0-9.\\-_]{2,64}@[a-zA-Z0-9.\\-]{2,64}$"))
    }
}
