package com.example.data

import android.util.Log
import com.example.data.local.LocalLedgerDao
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException

data class LocalSyncSummary(
    val syncedExpenses: Int = 0,
    val syncedBudgets: Int = 0,
    val failedCount: Int = 0
) {
    val totalSynced: Int get() = syncedExpenses + syncedBudgets
}

object LocalToCloudSync {
    private const val TAG = "LocalToCloudSync"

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
        if (pendingExpenses.isEmpty() && pendingBudgets.isEmpty()) {
            return LocalSyncSummary()
        }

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

        return LocalSyncSummary(
            syncedExpenses = syncedExpenses,
            syncedBudgets = syncedBudgets,
            failedCount = failedCount
        )
    }
}
