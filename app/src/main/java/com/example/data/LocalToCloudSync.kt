package com.example.data

import android.util.Log
import com.example.data.local.LocalBudgetEntity
import com.example.data.local.LocalExpenseEntity
import com.example.data.local.LocalLedgerDao
import com.example.model.CategoryBudget
import com.example.model.Expense
import com.example.model.ExpenseCategory
import com.example.model.PaymentSource
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException

data class LocalSyncSummary(
    val syncedExpenses: Int = 0,
    val syncedBudgets: Int = 0,
    val pulledExpenses: Int = 0,
    val pulledBudgets: Int = 0,
    val failedCount: Int = 0
) {
    val totalSynced: Int get() = syncedExpenses + syncedBudgets
    val totalPulled: Int get() = pulledExpenses + pulledBudgets
}

object LocalToCloudSync {
    private const val TAG = "LocalToCloudSync"

    /**
     * Two-way reconciliation between local Room database and Firebase Firestore:
     * 1. Pushes any unsynced local expenses and budgets up to the user's Google account in Firestore.
     * 2. Pulls all historical expenses and budgets from Firestore into local Room so reinstalling
     *    a newer APK after deleting an older version restores all history locally and offline.
     */
    suspend fun syncPendingRecords(
        uid: String,
        dao: LocalLedgerDao,
        firestoreRepo: FirestoreExpenseRepository
    ): LocalSyncSummary {
        if (uid.isBlank() || Firebase.auth.currentUser?.uid != uid) {
            return LocalSyncSummary()
        }

        val pendingExpenses = dao.getUnsyncedExpenses()
        val pendingBudgets = dao.getUnsyncedBudgets()

        var syncedExpenses = 0
        var syncedBudgets = 0
        var failedCount = 0

        for (localExpense in pendingExpenses) {
            try {
                val res = firestoreRepo.upsertSyncedExpense(
                    userId = uid,
                    expenseId = localExpense.id,
                    expense = localExpense.toExpense(uid)
                )
                if (res.isSuccess) {
                    dao.markExpenseSynced(localExpense.id, System.currentTimeMillis())
                    syncedExpenses++
                } else {
                    failedCount++
                    Log.w(TAG, "Failed to sync local expense ${localExpense.id}", res.exceptionOrNull())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failedCount++
                Log.w(TAG, "Unexpected error syncing expense ${localExpense.id}", e)
            }
        }

        for (localBudget in pendingBudgets) {
            try {
                val res = firestoreRepo.upsertSyncedBudget(
                    userId = uid,
                    categoryKey = localBudget.category,
                    monthlyLimit = localBudget.monthlyLimit,
                    alertThresholdPercent = localBudget.alertThresholdPercent
                )
                if (res.isSuccess) {
                    dao.markBudgetSynced(localBudget.category, System.currentTimeMillis())
                    syncedBudgets++
                } else {
                    failedCount++
                    Log.w(TAG, "Failed to sync local budget ${localBudget.category}", res.exceptionOrNull())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failedCount++
                Log.w(TAG, "Unexpected error syncing budget ${localBudget.category}", e)
            }
        }

        var pulledExpenses = 0
        var pulledBudgets = 0

        try {
            val cloudExpensesResult = firestoreRepo.fetchAllExpensesOnce(uid)
            cloudExpensesResult.onSuccess { cloudExpenses ->
                pulledExpenses = mirrorCloudExpensesToLocal(cloudExpenses, dao)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed pulling cloud expenses to local cache", e)
        }

        try {
            val cloudBudgetsResult = firestoreRepo.fetchAllBudgetsOnce(uid)
            cloudBudgetsResult.onSuccess { cloudBudgets ->
                pulledBudgets = mirrorCloudBudgetsToLocal(cloudBudgets, dao)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed pulling cloud budgets to local cache", e)
        }

        return LocalSyncSummary(
            syncedExpenses = syncedExpenses,
            syncedBudgets = syncedBudgets,
            pulledExpenses = pulledExpenses,
            pulledBudgets = pulledBudgets,
            failedCount = failedCount
        )
    }

    /**
     * Mirrors cloud Firestore expenses into the local Room database so the user's complete
     * Google account history is always cached locally for offline viewing and JSON backups.
     * Returns the number of newly inserted or updated local rows.
     */
    suspend fun mirrorCloudExpensesToLocal(
        cloudExpenses: List<Expense>,
        dao: LocalLedgerDao
    ): Int {
        var newlyMirrored = 0
        val now = System.currentTimeMillis()
        for (expense in cloudExpenses) {
            val id = expense.id.trim()
            if (id.isEmpty()) continue
            val cleanTitle = expense.title.trim().take(120)
            if (cleanTitle.isEmpty() || expense.amount <= 0.0) continue

            val existingById = dao.getExpenseById(id)
            if (existingById != null && !existingById.syncedToCloud) {
                // Keep local unsynced changes until pushed
                continue
            }

            val createdMillis = expense.createdAt?.toDate()?.time
                ?: existingById?.createdAtMillis
                ?: expense.occurredAt.takeIf { it > 0L }
                ?: now
            val updatedMillis = expense.updatedAt?.toDate()?.time ?: now

            val entity = LocalExpenseEntity(
                id = id,
                title = cleanTitle,
                amount = expense.amount,
                category = ExpenseCategory.fromRaw(expense.category).name,
                paymentSource = PaymentSource.fromRaw(expense.paymentSource).name,
                upiId = expense.upiId?.trim()?.take(100)?.takeIf { it.isNotEmpty() },
                upiTxnRef = expense.upiTxnRef?.trim()?.take(100)?.takeIf { it.isNotEmpty() },
                note = expense.note?.trim()?.take(300)?.takeIf { it.isNotEmpty() },
                occurredAt = expense.occurredAt,
                recurringMonthly = expense.recurringMonthly,
                createdAtMillis = createdMillis,
                updatedAtMillis = updatedMillis,
                syncedToCloud = true
            )

            if (existingById == null) {
                newlyMirrored++
                dao.upsertExpense(entity)
            } else if (
                existingById.title != entity.title ||
                existingById.amount != entity.amount ||
                existingById.category != entity.category ||
                existingById.paymentSource != entity.paymentSource ||
                existingById.upiId != entity.upiId ||
                existingById.upiTxnRef != entity.upiTxnRef ||
                existingById.note != entity.note ||
                existingById.occurredAt != entity.occurredAt ||
                existingById.recurringMonthly != entity.recurringMonthly
            ) {
                newlyMirrored++
                dao.upsertExpense(entity)
            }
        }
        return newlyMirrored
    }

    /**
     * Mirrors cloud Firestore budgets into the local Room database.
     * Returns the number of newly inserted or updated local rows.
     */
    suspend fun mirrorCloudBudgetsToLocal(
        cloudBudgets: List<CategoryBudget>,
        dao: LocalLedgerDao
    ): Int {
        var newlyMirrored = 0
        val now = System.currentTimeMillis()
        for (budget in cloudBudgets) {
            val rawCat = budget.category.ifBlank { budget.id }.trim()
            if (rawCat.isEmpty() || budget.monthlyLimit <= 0.0) continue
            val validCategory = if (rawCat == CategoryBudget.BUDGET_OVERALL_KEY) {
                CategoryBudget.BUDGET_OVERALL_KEY
            } else {
                ExpenseCategory.fromRaw(rawCat).name
            }

            val existing = dao.getBudgetByCategory(validCategory)
            if (existing != null && !existing.syncedToCloud) {
                continue
            }

            val createdMillis = budget.createdAt?.toDate()?.time
                ?: existing?.createdAtMillis
                ?: now
            val updatedMillis = budget.updatedAt?.toDate()?.time ?: now

            val entity = LocalBudgetEntity(
                category = validCategory,
                monthlyLimit = budget.monthlyLimit,
                alertThresholdPercent = budget.alertThresholdPercent.coerceIn(10L, 100L),
                createdAtMillis = createdMillis,
                updatedAtMillis = updatedMillis,
                syncedToCloud = true
            )

            if (existing == null ||
                existing.monthlyLimit != entity.monthlyLimit ||
                existing.alertThresholdPercent != entity.alertThresholdPercent
            ) {
                newlyMirrored++
                dao.upsertBudget(entity)
            }
        }
        return newlyMirrored
    }
}
