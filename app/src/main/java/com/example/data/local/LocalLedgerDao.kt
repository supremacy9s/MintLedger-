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

    @Query("SELECT * FROM local_expenses WHERE id = :id LIMIT 1")
    suspend fun getExpenseById(id: String): LocalExpenseEntity?

    @Query("SELECT * FROM local_budgets WHERE category = :category LIMIT 1")
    suspend fun getBudgetByCategory(category: String): LocalBudgetEntity?

    @Query("SELECT * FROM local_expenses WHERE syncedToCloud = 0 ORDER BY occurredAt DESC")
    suspend fun getUnsyncedExpenses(): List<LocalExpenseEntity>

    @Query("SELECT * FROM local_budgets WHERE syncedToCloud = 0")
    suspend fun getUnsyncedBudgets(): List<LocalBudgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpense(expense: LocalExpenseEntity)

    @Query("DELETE FROM local_expenses WHERE id = :id")
    suspend fun deleteExpenseById(id: String)

    @Query("UPDATE local_expenses SET syncedToCloud = 1, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun markExpenseSynced(id: String, updatedAt: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(budget: LocalBudgetEntity)

    @Query("DELETE FROM local_budgets WHERE category = :category")
    suspend fun deleteBudgetByCategory(category: String)

    @Query("UPDATE local_budgets SET syncedToCloud = 1, updatedAtMillis = :updatedAt WHERE category = :category")
    suspend fun markBudgetSynced(category: String, updatedAt: Long)
}
