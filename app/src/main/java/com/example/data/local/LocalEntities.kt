package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.CategoryBudget
import com.example.model.Expense
import com.google.firebase.Timestamp
import java.util.Date

@Entity(tableName = "local_expenses")
data class LocalExpenseEntity(
    @PrimaryKey val id: String,
    val title: String,
    val amount: Double,
    val category: String,
    val paymentSource: String,
    val upiId: String? = null,
    val upiTxnRef: String? = null,
    val note: String? = null,
    val occurredAt: Long,
    val recurringMonthly: Boolean = false,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val syncedToCloud: Boolean = false
) {
    fun toExpense(userId: String = LOCAL_USER_ID): Expense = Expense(
        id = id,
        userId = userId,
        title = title,
        amount = amount,
        category = category,
        paymentSource = paymentSource,
        upiId = upiId,
        upiTxnRef = upiTxnRef,
        note = note,
        occurredAt = occurredAt,
        recurringMonthly = recurringMonthly,
        createdAt = Timestamp(Date(createdAtMillis)),
        updatedAt = Timestamp(Date(updatedAtMillis))
    )
}

@Entity(tableName = "local_budgets")
data class LocalBudgetEntity(
    @PrimaryKey val category: String,
    val monthlyLimit: Double,
    val alertThresholdPercent: Long,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val syncedToCloud: Boolean = false
) {
    fun toCategoryBudget(userId: String = LOCAL_USER_ID): CategoryBudget = CategoryBudget(
        id = category,
        userId = userId,
        category = category,
        monthlyLimit = monthlyLimit,
        alertThresholdPercent = alertThresholdPercent,
        createdAt = Timestamp(Date(createdAtMillis)),
        updatedAt = Timestamp(Date(updatedAtMillis))
    )
}

const val LOCAL_USER_ID = "local"
