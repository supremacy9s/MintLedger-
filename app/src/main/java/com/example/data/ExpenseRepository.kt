package com.example.data

import com.example.model.CategoryBudget
import com.example.model.Expense
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow

interface ExpenseRepository {
    fun observeExpenses(userId: String): Flow<List<Expense>>
    fun observeBudgets(userId: String): Flow<List<CategoryBudget>>
    suspend fun addExpense(userId: String, expense: Expense): Result<String>
    suspend fun updateExpense(userId: String, expenseId: String, updated: Expense): Result<Unit>
    suspend fun deleteExpense(userId: String, expenseId: String): Result<Unit>
    suspend fun saveBudget(
        userId: String,
        categoryKey: String,
        monthlyLimit: Double,
        alertThresholdPercent: Long,
        existingCreatedAt: Timestamp?
    ): Result<Unit>
    suspend fun deleteBudget(userId: String, categoryKey: String): Result<Unit>
}
