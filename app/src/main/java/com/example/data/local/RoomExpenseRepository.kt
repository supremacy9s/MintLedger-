package com.example.data.local

import com.example.data.ExpenseRepository
import com.example.model.CategoryBudget
import com.example.model.Expense
import com.example.model.ExpenseCategory
import com.example.model.PaymentSource
import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class RoomExpenseRepository(
    private val dao: LocalLedgerDao
) : ExpenseRepository {

    override fun observeExpenses(userId: String): Flow<List<Expense>> =
        dao.observeExpenses().map { list ->
            list.map { it.toExpense(userId) }
        }

    override fun observeBudgets(userId: String): Flow<List<CategoryBudget>> =
        dao.observeBudgets().map { list ->
            list.map { it.toCategoryBudget(userId) }
        }

    override suspend fun addExpense(userId: String, expense: Expense): Result<String> {
        return try {
            val cleanTitle = expense.title.trim()
            require(cleanTitle.isNotEmpty() && cleanTitle.length <= 120) {
                "Title must be between 1 and 120 characters."
            }
            require(expense.amount > 0.0 && expense.amount <= 100_000_000.0) {
                "Amount must be greater than zero."
            }
            require(expense.occurredAt > 0L) { "Expense timestamp must be positive." }
            val validatedCategory = ExpenseCategory.fromRaw(expense.category).name
            val validatedSource = PaymentSource.fromRaw(expense.paymentSource).name
            val now = System.currentTimeMillis()
            val generatedId = UUID.randomUUID().toString()

            val entity = LocalExpenseEntity(
                id = generatedId,
                title = cleanTitle,
                amount = expense.amount,
                category = validatedCategory,
                paymentSource = validatedSource,
                upiId = expense.upiId?.trim()?.take(100)?.takeIf { it.isNotEmpty() },
                upiTxnRef = expense.upiTxnRef?.trim()?.take(100)?.takeIf { it.isNotEmpty() },
                note = expense.note?.trim()?.take(300)?.takeIf { it.isNotEmpty() },
                occurredAt = expense.occurredAt,
                recurringMonthly = expense.recurringMonthly,
                createdAtMillis = now,
                updatedAtMillis = now,
                syncedToCloud = false
            )
            dao.upsertExpense(entity)
            Result.success(generatedId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updateExpense(userId: String, expenseId: String, updated: Expense): Result<Unit> {
        return try {
            require(expenseId.isNotBlank()) { "Expense ID must not be blank." }
            val cleanTitle = updated.title.trim()
            require(cleanTitle.isNotEmpty() && cleanTitle.length <= 120) {
                "Title must be between 1 and 120 characters."
            }
            require(updated.amount > 0.0 && updated.amount <= 100_000_000.0) {
                "Amount must be greater than zero."
            }
            require(updated.occurredAt > 0L) { "Expense timestamp must be positive." }
            val validatedCategory = ExpenseCategory.fromRaw(updated.category).name
            val validatedSource = PaymentSource.fromRaw(updated.paymentSource).name
            val now = System.currentTimeMillis()
            val existing = dao.getExpenseById(expenseId)

            val entity = LocalExpenseEntity(
                id = expenseId,
                title = cleanTitle,
                amount = updated.amount,
                category = validatedCategory,
                paymentSource = validatedSource,
                upiId = updated.upiId?.trim()?.take(100)?.takeIf { it.isNotEmpty() },
                upiTxnRef = updated.upiTxnRef?.trim()?.take(100)?.takeIf { it.isNotEmpty() },
                note = updated.note?.trim()?.take(300)?.takeIf { it.isNotEmpty() },
                occurredAt = updated.occurredAt,
                recurringMonthly = updated.recurringMonthly,
                createdAtMillis = existing?.createdAtMillis ?: now,
                updatedAtMillis = now,
                syncedToCloud = false
            )
            dao.upsertExpense(entity)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteExpense(userId: String, expenseId: String): Result<Unit> {
        return try {
            require(expenseId.isNotBlank()) { "Expense ID must not be blank." }
            dao.deleteExpenseById(expenseId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun saveBudget(
        userId: String,
        categoryKey: String,
        monthlyLimit: Double,
        alertThresholdPercent: Long,
        existingCreatedAt: Timestamp?
    ): Result<Unit> {
        return try {
            val validCategory = if (categoryKey == CategoryBudget.BUDGET_OVERALL_KEY) {
                CategoryBudget.BUDGET_OVERALL_KEY
            } else {
                ExpenseCategory.fromRaw(categoryKey).name
            }
            require(monthlyLimit > 0.0 && monthlyLimit <= 100_000_000.0) {
                "Budget limit must be greater than zero."
            }
            val clampedThreshold = alertThresholdPercent.coerceIn(10L, 100L)
            val now = System.currentTimeMillis()
            val existing = dao.getBudgetByCategory(validCategory)

            val entity = LocalBudgetEntity(
                category = validCategory,
                monthlyLimit = monthlyLimit,
                alertThresholdPercent = clampedThreshold,
                createdAtMillis = existing?.createdAtMillis ?: existingCreatedAt?.toDate()?.time ?: now,
                updatedAtMillis = now,
                syncedToCloud = false
            )
            dao.upsertBudget(entity)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteBudget(userId: String, categoryKey: String): Result<Unit> {
        return try {
            require(categoryKey.isNotBlank()) { "Budget ID must not be blank." }
            dao.deleteBudgetByCategory(categoryKey)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
