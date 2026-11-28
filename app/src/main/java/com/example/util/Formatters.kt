package com.example.util

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object Formatters {
    private val indianLocale = Locale("en", "IN")

    @Volatile
    private var currencySymbol: String = "₹"

    fun setCurrencySymbol(symbol: String) {
        if (symbol.isNotBlank()) {
            currencySymbol = symbol.trim()
        }
    }

    fun getCurrencySymbol(): String = currencySymbol

    fun formatInr(amount: Double, showDecimalsIfWhole: Boolean = false): String {
        val nf = NumberFormat.getNumberInstance(indianLocale)
        val isWhole = abs(amount - amount.toLong()) < 0.005
        nf.maximumFractionDigits = if (isWhole && !showDecimalsIfWhole) 0 else 2
        nf.minimumFractionDigits = if (isWhole && !showDecimalsIfWhole) 0 else 2
        val sign = if (amount < 0) "-" else ""
        return "$sign$currencySymbol${nf.format(abs(amount))}"
    }

    fun formatCompactInr(amount: Double): String {
        val absVal = abs(amount)
        val sign = if (amount < 0) "-" else ""
        val sym = currencySymbol
        return when {
            absVal >= 10_000_000 -> String.format(Locale.US, "%s%s%.1fCr", sign, sym, absVal / 10_000_000.0)
            absVal >= 100_000 -> String.format(Locale.US, "%s%s%.1fL", sign, sym, absVal / 100_000.0)
            absVal >= 1_000 -> String.format(Locale.US, "%s%s%.1fk", sign, sym, absVal / 1_000.0)
            else -> formatInr(amount)
        }
    }

    fun formatDayHeader(epochMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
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

    fun formatCompactDate(epochMillis: Long): String {
        val fmt = SimpleDateFormat("dd MMM", Locale.getDefault())
        return fmt.format(Date(epochMillis))
    }

    fun formatShortDateRange(startMillis: Long, endMillis: Long): String {
        val startCal = Calendar.getInstance().apply { timeInMillis = startMillis }
        val endCal = Calendar.getInstance().apply { timeInMillis = endMillis }
        return if (startCal.get(Calendar.YEAR) == endCal.get(Calendar.YEAR)) {
            val startStr = SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(startMillis))
            val endStr = SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(endMillis))
            if (startStr == endStr) startStr else "$startStr – $endStr"
        } else {
            val startStr = SimpleDateFormat("dd MMM yy", Locale.getDefault()).format(Date(startMillis))
            val endStr = SimpleDateFormat("dd MMM yy", Locale.getDefault()).format(Date(endMillis))
            "$startStr – $endStr"
        }
    }

    fun formatMonthYear(epochMillis: Long): String {
        val fmt = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
        return fmt.format(Date(epochMillis))
    }

    fun buildSearchableDateText(
        epochMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val date = Date(epochMillis)
        val dayHeader = formatDayHeader(epochMillis, nowMillis)
        val patterns = SimpleDateFormat(
            "dd MMM yyyy | d MMM yyyy | MMM dd yyyy | MMM d | dd MMMM yyyy | d MMMM yyyy | MMMM yyyy | EEEE | EEE | yyyy-MM-dd | dd/MM/yyyy | d/M/yyyy | dd-MM-yyyy",
            Locale.US
        ).format(date)
        return "$dayHeader | $patterns".lowercase(Locale.getDefault())
    }

    fun isValidUpiId(upiId: String): Boolean {
        val trimmed = upiId.trim()
        return trimmed.matches(Regex("^[a-zA-Z0-9.\\-_]{2,64}@[a-zA-Z0-9.\\-]{2,64}$"))
    }
}
