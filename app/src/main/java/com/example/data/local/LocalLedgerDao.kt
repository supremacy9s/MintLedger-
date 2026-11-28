package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalLedgerDao {
    @Query("SELECT * FROM local_expenses ORDER BY occurredAt DESC")
    fun observeExpenses(): Flow<List<LocalExpenseEntity>>

    @Query("SELECT * FROM local_budgets")
    fun observeBudgets(): Flow<List<LocalBudgetEntity>>

    @Query("SELECT * FROM local_expenses ORDER BY occurredAt DESC")
    suspend fun getAllExpenses(): List<LocalExpenseEntity>

    @Query("SELECT * FROM local_budgets")
    suspend fun getAllBudgets(): List<LocalBudgetEntity>

    @Query("SELECT * FROM local_expenses WHERE id = :id LIMIT 1")
    suspend fun getExpenseById(id: String): LocalExpenseEntity?

    @Query("SELECT * FROM local_budgets WHERE category = :category LIMIT 1")
    suspend fun getBudgetByCategory(category: String): LocalBudgetEntity?

    @Query("SELECT * FROM local_expenses WHERE syncedToCloud = 0 ORDER BY occurredAt DESC")
    suspend fun getUnsyncedExpenses(): List<LocalExpenseEntity>

    @Query("SELECT * FROM local_budgets WHERE syncedToCloud = 0")
    suspend fun getUnsyncedBudgets(): List<LocalBudgetEntity>

    @Query(
        "SELECT * FROM local_expenses WHERE occurredAt >= :minOccurredAt AND ABS(amount - :amount) < 0.01 AND paymentSource = :paymentSource LIMIT 1"
    )
    suspend fun findRecentDuplicate(
        minOccurredAt: Long,
        amount: Double,
        paymentSource: String
    ): LocalExpenseEntity?

    @Query(
        "SELECT * FROM local_expenses WHERE occurredAt = :occurredAt AND ABS(amount - :amount) < 0.01 AND LOWER(title) = LOWER(:title) AND paymentSource = :paymentSource LIMIT 1"
    )
    suspend fun findExactDuplicate(
        occurredAt: Long,
        amount: Double,
        title: String,
        paymentSource: String
    ): LocalExpenseEntity?

    @Query(
        "SELECT * FROM local_expenses WHERE upiTxnRef IS NOT NULL AND upiTxnRef = :upiTxnRef LIMIT 1"
    )
    suspend fun findExpenseByUpiTxnRef(upiTxnRef: String): LocalExpenseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpense(expense: LocalExpenseEntity)

    @Query("DELETE FROM local_expenses WHERE id = :id")
    suspend fun deleteExpenseById(id: String)

    @Query("DELETE FROM local_expenses")
    suspend fun clearAllExpenses()

    @Query("UPDATE local_expenses SET syncedToCloud = 1, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun markExpenseSynced(id: String, updatedAt: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(budget: LocalBudgetEntity)

    @Query("DELETE FROM local_budgets WHERE category = :category")
    suspend fun deleteBudgetByCategory(category: String)

    @Query("DELETE FROM local_budgets")
    suspend fun clearAllBudgets()

    @Query("UPDATE local_budgets SET syncedToCloud = 1, updatedAtMillis = :updatedAt WHERE category = :category")
    suspend fun markBudgetSynced(category: String, updatedAt: Long)
}
