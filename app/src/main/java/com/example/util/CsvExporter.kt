package com.example.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.model.Expense
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CsvExporter {

    fun exportExpensesAndShare(
        context: Context,
        expenses: List<Expense>,
        periodLabel: String
    ): Result<Int> {
        return runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            // Keep cache minimal on low-storage Android Go devices by pruning old CSV files
            exportDir.listFiles()?.forEach { oldFile ->
                if (oldFile.isFile && oldFile.name.endsWith(".csv")) {
                    oldFile.delete()
                }
            }

            val safeLabel = periodLabel
                .replace(Regex("[^a-zA-Z0-9]+"), "_")
                .trim('_')
                .ifBlank { "Monthly" }
            val file = File(exportDir, "MintLedger_$safeLabel.csv")

            val dateFormatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            val sortedExpenses = expenses.sortedByDescending { it.occurredAt }

            val csvBuilder = StringBuilder()
            csvBuilder.append("Date,Merchant,Category,Payment Method,Amount,Notes\n")
            sortedExpenses.forEach { expense ->
                val dateStr = dateFormatter.format(Date(expense.occurredAt))
                val merchant = escapeCsvCell(expense.title)
                val category = escapeCsvCell(expense.resolvedCategory().displayName)
                val payment = escapeCsvCell(expense.resolvedPaymentSource().displayName)
                val amount = String.format(Locale.US, "%.2f", expense.amount)
                val notes = escapeCsvCell(expense.note.orEmpty())
                csvBuilder.append(dateStr)
                    .append(',')
                    .append(merchant)
                    .append(',')
                    .append(category)
                    .append(',')
                    .append(payment)
                    .append(',')
                    .append(amount)
                    .append(',')
                    .append(notes)
                    .append('\n')
            }

            file.writeText(csvBuilder.toString(), Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "MintLedger Expenses — $periodLabel")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "MintLedger expense report for $periodLabel (${sortedExpenses.size} transactions)."
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooser = Intent.createChooser(shareIntent, "Export $periodLabel CSV").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            sortedExpenses.size
        }
    }

    internal fun escapeCsvCell(raw: String): String {
        val sanitized = if (raw.isNotEmpty() && raw[0] in charArrayOf('=', '+', '-', '@')) {
            "'$raw"
        } else {
            raw
        }
        val needsQuoting = sanitized.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuoting) {
            "\"${sanitized.replace("\"", "\"\"")}\""
        } else {
            sanitized
        }
    }
}
