package com.example.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.AppPreferences
import com.example.data.AppThemeMode
import com.example.data.FirestoreExpenseRepository
import com.example.data.LocalToCloudSync
import com.example.data.UserPreferencesRepository
import com.example.data.local.LOCAL_USER_ID
import com.example.data.local.LocalBudgetEntity
import com.example.data.local.LocalExpenseEntity
import com.example.data.local.LocalLedgerDao
import com.example.model.CategoryBudget
import com.example.model.Expense
import com.example.model.ExpenseCategory
import com.example.model.PaymentSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

data class ParsedBackupPayload(
    val expenses: List<LocalExpenseEntity>,
    val budgets: List<LocalBudgetEntity>,
    val preferences: AppPreferences?
)

data class BackupRestoreSummary(
    val importedExpenses: Int,
    val skippedDuplicateExpenses: Int,
    val importedBudgets: Int,
    val settingsRestored: Boolean,
    val syncedToCloudCount: Int = 0
)

object JsonBackupManager {
    private const val BACKUP_FORMAT = "mintledger_backup"
    private const val BACKUP_VERSION = 2

    fun defaultBackupFileName(nowMillis: Long = System.currentTimeMillis()): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))
        return "mintledger_backup_$dateStr.json"
    }

    /**
     * Serializes transactions, monthly budgets, and app settings into a portable JSON string.
     */
    fun serializeBackup(
        expenses: List<LocalExpenseEntity>,
        budgets: List<LocalBudgetEntity>,
        preferences: AppPreferences,
        exportedAtMillis: Long = System.currentTimeMillis()
    ): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"format\": ").append(escapeJsonString(BACKUP_FORMAT)).append(",\n")
        sb.append("  \"version\": ").append(BACKUP_VERSION).append(",\n")
        sb.append("  \"appName\": \"MintLedger\",\n")
        sb.append("  \"exportedAt\": ").append(exportedAtMillis).append(",\n")

        // 1. Settings
        sb.append("  \"settings\": {\n")
        sb.append("    \"themeMode\": ").append(escapeJsonString(preferences.themeMode.name)).append(",\n")
        sb.append("    \"autoDetectUpiNotifications\": ").append(preferences.autoDetectUpiNotifications).append(",\n")
        sb.append("    \"defaultUpiSource\": ").append(escapeJsonString(preferences.defaultUpiSource.name)).append(",\n")
        sb.append("    \"defaultCategory\": ").append(escapeJsonString(preferences.defaultCategory.name)).append(",\n")
        sb.append("    \"currencySymbol\": ").append(escapeJsonString(preferences.currencySymbol)).append("\n")
        sb.append("  },\n")

        // 2. Transactions
        val sortedExpenses = expenses.sortedByDescending { it.occurredAt }
        sb.append("  \"expenses\": [")
        if (sortedExpenses.isNotEmpty()) sb.append("\n")
        sortedExpenses.forEachIndexed { index, exp ->
            sb.append("    {\n")
            sb.append("      \"id\": ").append(escapeJsonString(exp.id)).append(",\n")
            sb.append("      \"title\": ").append(escapeJsonString(exp.title)).append(",\n")
            sb.append("      \"amount\": ").append(exp.amount).append(",\n")
            sb.append("      \"category\": ").append(escapeJsonString(exp.category)).append(",\n")
            sb.append("      \"paymentSource\": ").append(escapeJsonString(exp.paymentSource)).append(",\n")
            if (!exp.upiId.isNullOrBlank()) {
                sb.append("      \"upiId\": ").append(escapeJsonString(exp.upiId)).append(",\n")
            }
            if (!exp.upiTxnRef.isNullOrBlank()) {
                sb.append("      \"upiTxnRef\": ").append(escapeJsonString(exp.upiTxnRef)).append(",\n")
            }
            if (!exp.note.isNullOrBlank()) {
                sb.append("      \"note\": ").append(escapeJsonString(exp.note)).append(",\n")
            }
            sb.append("      \"occurredAt\": ").append(exp.occurredAt).append(",\n")
            sb.append("      \"recurringMonthly\": ").append(exp.recurringMonthly).append(",\n")
            sb.append("      \"createdAtMillis\": ").append(exp.createdAtMillis).append(",\n")
            sb.append("      \"updatedAtMillis\": ").append(exp.updatedAtMillis).append("\n")
            sb.append("    }")
            if (index < sortedExpenses.lastIndex) sb.append(",")
            sb.append("\n")
        }
        sb.append(if (sortedExpenses.isNotEmpty()) "  ],\n" else "],\n")

        // 3. Monthly Budgets
        val sortedBudgets = budgets.sortedBy { it.category }
        sb.append("  \"budgets\": [")
        if (sortedBudgets.isNotEmpty()) sb.append("\n")
        sortedBudgets.forEachIndexed { index, budget ->
            sb.append("    {\n")
            sb.append("      \"category\": ").append(escapeJsonString(budget.category)).append(",\n")
            sb.append("      \"monthlyLimit\": ").append(budget.monthlyLimit).append(",\n")
            sb.append("      \"alertThresholdPercent\": ").append(budget.alertThresholdPercent).append(",\n")
            sb.append("      \"createdAtMillis\": ").append(budget.createdAtMillis).append(",\n")
            sb.append("      \"updatedAtMillis\": ").append(budget.updatedAtMillis).append("\n")
            sb.append("    }")
            if (index < sortedBudgets.lastIndex) sb.append(",")
            sb.append("\n")
        }
        sb.append(if (sortedBudgets.isNotEmpty()) "  ]\n" else "]\n")
        sb.append("}")
        return sb.toString()
    }

    /**
     * Parses a JSON backup string into validated entities and preferences.
     */
    @Suppress("UNCHECKED_CAST")
    fun parseBackup(
        jsonText: String,
        nowMillis: Long = System.currentTimeMillis()
    ): ParsedBackupPayload {
        val trimmed = jsonText.trim()
        require(trimmed.isNotEmpty()) { "Backup file is empty." }

        val parsedRoot = SimpleJsonParser(trimmed).parseValue()
        val expensesList: List<Map<String, Any?>>
        val budgetsList: List<Map<String, Any?>>
        var parsedPreferences: AppPreferences? = null

        when (parsedRoot) {
            is List<*> -> {
                expensesList = parsedRoot.filterIsInstance<Map<String, Any?>>()
                budgetsList = emptyList()
            }
            is Map<*, *> -> {
                val rootMap = parsedRoot as Map<String, Any?>
                val rawExpenses = (rootMap["expenses"] ?: rootMap["transactions"]) as? List<*>
                expensesList = rawExpenses?.filterIsInstance<Map<String, Any?>>().orEmpty()
                val rawBudgets = rootMap["budgets"] as? List<*>
                budgetsList = rawBudgets?.filterIsInstance<Map<String, Any?>>().orEmpty()

                val settingsMap = rootMap["settings"] as? Map<String, Any?>
                if (settingsMap != null) {
                    val themeRaw = settingsMap["themeMode"]?.toString() ?: AppThemeMode.SYSTEM.name
                    val themeMode = AppThemeMode.entries.firstOrNull {
                        it.name.equals(themeRaw, ignoreCase = true)
                    } ?: AppThemeMode.SYSTEM

                    val autoDetect = (settingsMap["autoDetectUpiNotifications"] as? Boolean)
                        ?: settingsMap["autoDetectUpiNotifications"]?.toString()?.toBooleanStrictOrNull()
                        ?: true
                    val upiSource = PaymentSource.fromRaw(
                        settingsMap["defaultUpiSource"]?.toString() ?: PaymentSource.GPAY.name
                    )
                    val defaultCat = ExpenseCategory.fromRaw(
                        settingsMap["defaultCategory"]?.toString() ?: ExpenseCategory.FOOD.name
                    )
                    val currencyRaw = settingsMap["currencySymbol"]?.toString() ?: "₹"
                    val currencySymbol = if (currencyRaw in UserPreferencesRepository.SUPPORTED_CURRENCIES) {
                        currencyRaw
                    } else {
                        "₹"
                    }
                    parsedPreferences = AppPreferences(
                        themeMode = themeMode,
                        autoDetectUpiNotifications = autoDetect,
                        defaultUpiSource = upiSource,
                        defaultCategory = defaultCat,
                        currencySymbol = currencySymbol
                    )
                }
            }
            else -> throw IllegalArgumentException("Invalid JSON backup structure.")
        }

        val expenses = mutableListOf<LocalExpenseEntity>()
        for (obj in expensesList) {
            val title = obj["title"]?.toString()?.trim()?.take(120).orEmpty()
            val amount = (obj["amount"] as? Number)?.toDouble()
                ?: obj["amount"]?.toString()?.toDoubleOrNull()
                ?: -1.0
            if (title.isEmpty() || amount.isNaN() || amount <= 0.0 || amount > 100_000_000.0) {
                continue
            }

            val rawId = obj["id"]?.toString()?.trim().orEmpty()
            val validId = if (rawId.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$"))) {
                rawId
            } else {
                UUID.randomUUID().toString()
            }

            val category = ExpenseCategory.fromRaw(obj["category"]?.toString()).name
            val paymentSource = PaymentSource.fromRaw(obj["paymentSource"]?.toString()).name
            val upiId = obj["upiId"]?.toString()?.trim()?.take(100)?.takeIf { it.isNotEmpty() }
            val upiTxnRef = obj["upiTxnRef"]?.toString()?.trim()?.take(100)?.takeIf { it.isNotEmpty() }
            val note = obj["note"]?.toString()?.trim()?.take(300)?.takeIf { it.isNotEmpty() }
            val occurredAt = ((obj["occurredAt"] as? Number)?.toLong()
                ?: obj["occurredAt"]?.toString()?.toLongOrNull()
                ?: nowMillis).takeIf { it > 0L } ?: nowMillis
            val recurringMonthly = (obj["recurringMonthly"] as? Boolean)
                ?: obj["recurringMonthly"]?.toString()?.toBooleanStrictOrNull()
                ?: false
            val createdAt = ((obj["createdAtMillis"] as? Number)?.toLong()
                ?: obj["createdAtMillis"]?.toString()?.toLongOrNull()
                ?: occurredAt).takeIf { it > 0L } ?: occurredAt
            val updatedAt = ((obj["updatedAtMillis"] as? Number)?.toLong()
                ?: obj["updatedAtMillis"]?.toString()?.toLongOrNull()
                ?: nowMillis).takeIf { it > 0L } ?: nowMillis

            expenses.add(
                LocalExpenseEntity(
                    id = validId,
                    title = title,
                    amount = amount,
                    category = category,
                    paymentSource = paymentSource,
                    upiId = upiId,
                    upiTxnRef = upiTxnRef,
                    note = note,
                    occurredAt = occurredAt,
                    recurringMonthly = recurringMonthly,
                    createdAtMillis = createdAt,
                    updatedAtMillis = updatedAt,
                    syncedToCloud = false
                )
            )
        }

        val budgets = mutableListOf<LocalBudgetEntity>()
        for (obj in budgetsList) {
            val rawCat = obj["category"]?.toString()?.trim().orEmpty()
            val limit = (obj["monthlyLimit"] as? Number)?.toDouble()
                ?: obj["monthlyLimit"]?.toString()?.toDoubleOrNull()
                ?: -1.0
            if (rawCat.isEmpty() || limit.isNaN() || limit <= 0.0 || limit > 100_000_000.0) {
                continue
            }
            val validCategory = if (rawCat.equals(CategoryBudget.BUDGET_OVERALL_KEY, ignoreCase = true)) {
                CategoryBudget.BUDGET_OVERALL_KEY
            } else {
                ExpenseCategory.fromRaw(rawCat).name
            }
            val threshold = ((obj["alertThresholdPercent"] as? Number)?.toLong()
                ?: obj["alertThresholdPercent"]?.toString()?.toLongOrNull()
                ?: 80L).coerceIn(10L, 100L)
            val createdAt = ((obj["createdAtMillis"] as? Number)?.toLong()
                ?: obj["createdAtMillis"]?.toString()?.toLongOrNull()
                ?: nowMillis).takeIf { it > 0L } ?: nowMillis
            val updatedAt = ((obj["updatedAtMillis"] as? Number)?.toLong()
                ?: obj["updatedAtMillis"]?.toString()?.toLongOrNull()
                ?: nowMillis).takeIf { it > 0L } ?: nowMillis

            budgets.add(
                LocalBudgetEntity(
                    category = validCategory,
                    monthlyLimit = limit,
                    alertThresholdPercent = threshold,
                    createdAtMillis = createdAt,
                    updatedAtMillis = updatedAt,
                    syncedToCloud = false
                )
            )
        }

        if (expenses.isEmpty() && budgets.isEmpty() && parsedPreferences == null) {
            throw IllegalArgumentException("No valid MintLedger transactions, budgets, or settings found in file.")
        }

        return ParsedBackupPayload(
            expenses = expenses,
            budgets = budgets,
            preferences = parsedPreferences
        )
    }

    /**
     * Merges a parsed backup payload into the local Room database, skipping duplicate transactions.
     */
    suspend fun mergePayloadIntoDatabase(
        payload: ParsedBackupPayload,
        dao: LocalLedgerDao,
        preferencesRepo: UserPreferencesRepository?,
        existingActiveExpenses: List<Expense> = emptyList()
    ): BackupRestoreSummary {
        val existingLocalExpenses = dao.getAllExpenses()
        val knownIds = (existingLocalExpenses.map { it.id } + existingActiveExpenses.map { it.id })
            .filter { it.isNotBlank() }
            .toMutableSet()
        val knownRefs = (existingLocalExpenses.mapNotNull { it.upiTxnRef } + existingActiveExpenses.mapNotNull { it.upiTxnRef })
            .filter { it.isNotBlank() }
            .toMutableSet()

        val existingSignatures = mutableListOf<ExpenseSignature>()
        existingLocalExpenses.forEach {
            existingSignatures.add(
                ExpenseSignature(
                    occurredAt = it.occurredAt,
                    amount = it.amount,
                    titleLower = it.title.trim().lowercase(Locale.getDefault()),
                    paymentSource = it.paymentSource
                )
            )
        }
        existingActiveExpenses.forEach {
            existingSignatures.add(
                ExpenseSignature(
                    occurredAt = it.occurredAt,
                    amount = it.amount,
                    titleLower = it.title.trim().lowercase(Locale.getDefault()),
                    paymentSource = it.paymentSource
                )
            )
        }

        var importedExpenses = 0
        var skippedDuplicates = 0

        for (candidate in payload.expenses) {
            val isDuplicateId = candidate.id in knownIds
            val isDuplicateRef = !candidate.upiTxnRef.isNullOrBlank() && candidate.upiTxnRef in knownRefs
            val candidateTitleLower = candidate.title.trim().lowercase(Locale.getDefault())
            val isDuplicateSig = existingSignatures.any { sig ->
                sig.occurredAt == candidate.occurredAt &&
                    abs(sig.amount - candidate.amount) < 0.01 &&
                    sig.titleLower == candidateTitleLower &&
                    sig.paymentSource == candidate.paymentSource
            }

            if (isDuplicateId || isDuplicateRef || isDuplicateSig) {
                skippedDuplicates++
                continue
            }

            dao.upsertExpense(candidate.copy(syncedToCloud = false))
            knownIds.add(candidate.id)
            candidate.upiTxnRef?.let { knownRefs.add(it) }
            existingSignatures.add(
                ExpenseSignature(
                    occurredAt = candidate.occurredAt,
                    amount = candidate.amount,
                    titleLower = candidateTitleLower,
                    paymentSource = candidate.paymentSource
                )
            )
            importedExpenses++
        }

        var importedBudgets = 0
        for (budget in payload.budgets) {
            val existing = dao.getBudgetByCategory(budget.category)
            if (existing == null ||
                abs(existing.monthlyLimit - budget.monthlyLimit) >= 0.01 ||
                existing.alertThresholdPercent != budget.alertThresholdPercent
            ) {
                dao.upsertBudget(budget.copy(syncedToCloud = false))
                importedBudgets++
            }
        }

        var settingsRestored = false
        payload.preferences?.let { prefs ->
            if (preferencesRepo != null) {
                preferencesRepo.setThemeMode(prefs.themeMode)
                preferencesRepo.setAutoDetectUpiNotifications(prefs.autoDetectUpiNotifications)
                preferencesRepo.setDefaultUpiSource(prefs.defaultUpiSource)
                preferencesRepo.setDefaultCategory(prefs.defaultCategory)
                preferencesRepo.setCurrencySymbol(prefs.currencySymbol)
                settingsRestored = true
            }
        }

        return BackupRestoreSummary(
            importedExpenses = importedExpenses,
            skippedDuplicateExpenses = skippedDuplicates,
            importedBudgets = importedBudgets,
            settingsRestored = settingsRestored
        )
    }

    /**
     * Collects all expenses and budgets (merging live memory state and local Room cache)
     * and writes the JSON backup to the user-selected URI.
     */
    suspend fun exportBackupToUri(
        context: Context,
        uri: Uri,
        activeExpenses: List<Expense>,
        activeBudgets: List<CategoryBudget>,
        dao: LocalLedgerDao,
        preferences: AppPreferences
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val mergedExpenses = collectAllExpensesForBackup(activeExpenses, dao)
            val mergedBudgets = collectAllBudgetsForBackup(activeBudgets, dao)
            val json = serializeBackup(
                expenses = mergedExpenses,
                budgets = mergedBudgets,
                preferences = preferences
            )
            val outStream = context.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("Could not open destination file for writing.")
            outStream.use { stream ->
                stream.write(json.toByteArray(Charsets.UTF_8))
                stream.flush()
            }
            Result.success(mergedExpenses.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Writes the full JSON backup to cacheDir/exports and opens Android's Share sheet.
     */
    suspend fun shareBackupFile(
        context: Context,
        activeExpenses: List<Expense>,
        activeBudgets: List<CategoryBudget>,
        dao: LocalLedgerDao,
        preferences: AppPreferences
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val mergedExpenses = collectAllExpensesForBackup(activeExpenses, dao)
            val mergedBudgets = collectAllBudgetsForBackup(activeBudgets, dao)
            val json = serializeBackup(
                expenses = mergedExpenses,
                budgets = mergedBudgets,
                preferences = preferences
            )

            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, defaultBackupFileName())
            file.writeText(json, Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "MintLedger JSON Backup")
                clipData = ClipData.newRawUri("MintLedger JSON Backup", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Share MintLedger JSON Backup").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(chooser)
            }
            Result.success(file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Reads a JSON backup from the selected URI, merges transactions/budgets/settings with duplicate
     * skipping, and syncs newly imported records to Firestore if signed in with Google.
     */
    suspend fun restoreBackupFromUri(
        context: Context,
        uri: Uri,
        activeExpenses: List<Expense>,
        dao: LocalLedgerDao,
        preferencesRepo: UserPreferencesRepository,
        currentUserId: String,
        firestoreRepo: FirestoreExpenseRepository?
    ): Result<BackupRestoreSummary> = withContext(Dispatchers.IO) {
        try {
            val inStream = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Could not open selected backup file.")
            val jsonText = inStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val payload = parseBackup(jsonText)

            val localSummary = mergePayloadIntoDatabase(
                payload = payload,
                dao = dao,
                preferencesRepo = preferencesRepo,
                existingActiveExpenses = activeExpenses
            )

            var syncedToCloud = 0
            if (currentUserId != LOCAL_USER_ID && firestoreRepo != null) {
                val syncSummary = LocalToCloudSync.syncPendingRecords(
                    uid = currentUserId,
                    dao = dao,
                    firestoreRepo = firestoreRepo
                )
                syncedToCloud = syncSummary.totalSynced
            }

            Result.success(localSummary.copy(syncedToCloudCount = syncedToCloud))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun collectAllExpensesForBackup(
        activeExpenses: List<Expense>,
        dao: LocalLedgerDao
    ): List<LocalExpenseEntity> {
        val byId = LinkedHashMap<String, LocalExpenseEntity>()
        val now = System.currentTimeMillis()

        for (exp in activeExpenses) {
            val id = exp.id.ifBlank { UUID.randomUUID().toString() }
            val createdMillis = exp.createdAt?.toDate()?.time ?: exp.occurredAt.takeIf { it > 0L } ?: now
            val updatedMillis = exp.updatedAt?.toDate()?.time ?: now
            byId[id] = LocalExpenseEntity(
                id = id,
                title = exp.title.trim(),
                amount = exp.amount,
                category = ExpenseCategory.fromRaw(exp.category).name,
                paymentSource = PaymentSource.fromRaw(exp.paymentSource).name,
                upiId = exp.upiId?.trim()?.takeIf { it.isNotEmpty() },
                upiTxnRef = exp.upiTxnRef?.trim()?.takeIf { it.isNotEmpty() },
                note = exp.note?.trim()?.takeIf { it.isNotEmpty() },
                occurredAt = exp.occurredAt,
                recurringMonthly = exp.recurringMonthly,
                createdAtMillis = createdMillis,
                updatedAtMillis = updatedMillis,
                syncedToCloud = true
            )
        }

        for (local in dao.getAllExpenses()) {
            if (!byId.containsKey(local.id)) {
                byId[local.id] = local
            }
        }

        return byId.values.sortedByDescending { it.occurredAt }
    }

    private suspend fun collectAllBudgetsForBackup(
        activeBudgets: List<CategoryBudget>,
        dao: LocalLedgerDao
    ): List<LocalBudgetEntity> {
        val byCategory = LinkedHashMap<String, LocalBudgetEntity>()
        val now = System.currentTimeMillis()

        for (budget in activeBudgets) {
            val key = budget.category.ifBlank { budget.id }.trim()
            if (key.isEmpty()) continue
            val createdMillis = budget.createdAt?.toDate()?.time ?: now
            val updatedMillis = budget.updatedAt?.toDate()?.time ?: now
            byCategory[key] = LocalBudgetEntity(
                category = key,
                monthlyLimit = budget.monthlyLimit,
                alertThresholdPercent = budget.alertThresholdPercent,
                createdAtMillis = createdMillis,
                updatedAtMillis = updatedMillis,
                syncedToCloud = true
            )
        }

        for (local in dao.getAllBudgets()) {
            if (!byCategory.containsKey(local.category)) {
                byCategory[local.category] = local
            }
        }

        return byCategory.values.toList()
    }

    private fun escapeJsonString(value: String): String {
        val sb = StringBuilder("\"")
        for (ch in value) {
            when (ch) {
                '\"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch < ' ') {
                        sb.append(String.format(Locale.US, "\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append("\"")
        return sb.toString()
    }

    private data class ExpenseSignature(
        val occurredAt: Long,
        val amount: Double,
        val titleLower: String,
        val paymentSource: String
    )
}

/**
 * Lightweight, zero-dependency recursive descent JSON parser that works identically
 * on Android devices (including Android Go) and pure JVM unit tests.
 */
private class SimpleJsonParser(private val input: String) {
    private var pos = 0

    fun parseValue(): Any? {
        skipWhitespace()
        if (pos >= input.length) throw IllegalArgumentException("Unexpected end of JSON")
        return when (val ch = input[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '\"' -> parseString()
            't', 'f' -> parseBoolean()
            'n' -> parseNull()
            else -> if (ch == '-' || ch.isDigit()) {
                parseNumber()
            } else {
                throw IllegalArgumentException("Unexpected character '$ch' at position $pos")
            }
        }
    }

    private fun parseObject(): Map<String, Any?> {
        val map = LinkedHashMap<String, Any?>()
        pos++ // consume '{'
        skipWhitespace()
        if (pos < input.length && input[pos] == '}') {
            pos++
            return map
        }
        while (pos < input.length) {
            skipWhitespace()
            val key = parseString()
            skipWhitespace()
            if (pos >= input.length || input[pos] != ':') {
                throw IllegalArgumentException("Expected ':' after key at position $pos")
            }
            pos++ // consume ':'
            val value = parseValue()
            map[key] = value
            skipWhitespace()
            if (pos < input.length && input[pos] == ',') {
                pos++
                continue
            } else if (pos < input.length && input[pos] == '}') {
                pos++
                return map
            } else {
                throw IllegalArgumentException("Expected ',' or '}' in object at position $pos")
            }
        }
        throw IllegalArgumentException("Unterminated JSON object")
    }

    private fun parseArray(): List<Any?> {
        val list = mutableListOf<Any?>()
        pos++ // consume '['
        skipWhitespace()
        if (pos < input.length && input[pos] == ']') {
            pos++
            return list
        }
        while (pos < input.length) {
            list.add(parseValue())
            skipWhitespace()
            if (pos < input.length && input[pos] == ',') {
                pos++
                continue
            } else if (pos < input.length && input[pos] == ']') {
                pos++
                return list
            } else {
                throw IllegalArgumentException("Expected ',' or ']' in array at position $pos")
            }
        }
        throw IllegalArgumentException("Unterminated JSON array")
    }

    private fun parseString(): String {
        if (input[pos] != '\"') throw IllegalArgumentException("Expected '\"' at position $pos")
        pos++ // consume opening quote
        val sb = StringBuilder()
        while (pos < input.length) {
            val ch = input[pos++]
            if (ch == '\"') {
                return sb.toString()
            } else if (ch == '\\') {
                if (pos >= input.length) throw IllegalArgumentException("Unterminated escape")
                when (val esc = input[pos++]) {
                    '\"' -> sb.append('\"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (pos + 4 > input.length) throw IllegalArgumentException("Invalid unicode escape")
                        val hex = input.substring(pos, pos + 4)
                        sb.append(hex.toInt(16).toChar())
                        pos += 4
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(ch)
            }
        }
        throw IllegalArgumentException("Unterminated JSON string")
    }

    private fun parseNumber(): Number {
        val start = pos
        if (input[pos] == '-') pos++
        while (pos < input.length && (input[pos].isDigit() || input[pos] in ".eE+-")) {
            pos++
        }
        val raw = input.substring(start, pos)
        return if (raw.contains('.') || raw.contains('e', ignoreCase = true)) {
            raw.toDouble()
        } else {
            raw.toLong()
        }
    }

    private fun parseBoolean(): Boolean {
        return if (input.startsWith("true", pos)) {
            pos += 4
            true
        } else if (input.startsWith("false", pos)) {
            pos += 5
            false
        } else {
            throw IllegalArgumentException("Invalid boolean token at position $pos")
        }
    }

    private fun parseNull(): Any? {
        if (input.startsWith("null", pos)) {
            pos += 4
            return null
        }
        throw IllegalArgumentException("Invalid null token at position $pos")
    }

    private fun skipWhitespace() {
        while (pos < input.length && input[pos].isWhitespace()) {
            pos++
        }
    }
}
