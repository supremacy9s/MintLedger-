package com.example.data

import android.content.Context
import com.example.R
import com.example.model.CategoryBudget
import com.example.model.Expense
import com.example.model.ExpenseCategory
import com.example.model.PaymentSource
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreExpenseRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : ExpenseRepository {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireAuthorizedUid(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user access." }
        return uid
    }

    override fun observeExpenses(userId: String): Flow<List<Expense>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/expenses"
        emitAll(
            db.collection("users").document(userId).collection("expenses")
                .orderBy("occurredAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Expense::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override fun observeBudgets(userId: String): Flow<List<CategoryBudget>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/budgets"
        emitAll(
            db.collection("users").document(userId).collection("budgets")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CategoryBudget::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun addExpense(userId: String, expense: Expense): Result<String> {
        var docPath = "users/$userId/expenses"
        return try {
            val uid = requireAuthorizedUid(userId)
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

            val docRef = db.collection("users").document(uid).collection("expenses").document()
            docPath = docRef.path

            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("title", cleanTitle)
                put("amount", expense.amount)
                put("category", validatedCategory)
                put("paymentSource", validatedSource)
                put("occurredAt", expense.occurredAt)
                put("recurringMonthly", expense.recurringMonthly)
                expense.upiId?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    put("upiId", it.take(100))
                }
                expense.upiTxnRef?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    put("upiTxnRef", it.take(100))
                }
                expense.note?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    put("note", it.take(300))
                }
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateExpense(userId: String, expenseId: String, updated: Expense): Result<Unit> {
        var docPath = "users/$userId/expenses/$expenseId"
        return try {
            val uid = requireAuthorizedUid(userId)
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

            val docRef = db.collection("users").document(uid).collection("expenses").document(expenseId)
            docPath = docRef.path

            val cleanUpiId = updated.upiId?.trim()?.take(100)?.takeIf { it.isNotEmpty() }
            val cleanTxnRef = updated.upiTxnRef?.trim()?.take(100)?.takeIf { it.isNotEmpty() }
            val cleanNote = updated.note?.trim()?.take(300)?.takeIf { it.isNotEmpty() }

            val updates = mapOf<String, Any>(
                "title" to cleanTitle,
                "amount" to updated.amount,
                "category" to validatedCategory,
                "paymentSource" to validatedSource,
                "occurredAt" to updated.occurredAt,
                "recurringMonthly" to updated.recurringMonthly,
                "upiId" to (cleanUpiId ?: FieldValue.delete()),
                "upiTxnRef" to (cleanTxnRef ?: FieldValue.delete()),
                "note" to (cleanNote ?: FieldValue.delete()),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteExpense(userId: String, expenseId: String): Result<Unit> {
        var docPath = "users/$userId/expenses/$expenseId"
        return try {
            val uid = requireAuthorizedUid(userId)
            require(expenseId.isNotBlank()) { "Expense ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("expenses").document(expenseId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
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
        var docPath = "users/$userId/budgets/$categoryKey"
        return try {
            val uid = requireAuthorizedUid(userId)
            val validCategory = if (categoryKey == CategoryBudget.BUDGET_OVERALL_KEY) {
                CategoryBudget.BUDGET_OVERALL_KEY
            } else {
                ExpenseCategory.fromRaw(categoryKey).name
            }
            require(monthlyLimit > 0.0 && monthlyLimit <= 100_000_000.0) {
                "Budget limit must be greater than zero."
            }
            val clampedThreshold = alertThresholdPercent.coerceIn(10L, 100L)

            val docRef = db.collection("users").document(uid)
                .collection("budgets").document(validCategory)
            docPath = docRef.path

            if (existingCreatedAt == null) {
                val payload = mapOf(
                    "userId" to uid,
                    "category" to validCategory,
                    "monthlyLimit" to monthlyLimit,
                    "alertThresholdPercent" to clampedThreshold,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val updates = mapOf(
                    "monthlyLimit" to monthlyLimit,
                    "alertThresholdPercent" to clampedThreshold,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteBudget(userId: String, categoryKey: String): Result<Unit> {
        var docPath = "users/$userId/budgets/$categoryKey"
        return try {
            val uid = requireAuthorizedUid(userId)
            require(categoryKey.isNotBlank()) { "Budget ID must not be blank." }
            val docRef = db.collection("users").document(uid)
                .collection("budgets").document(categoryKey)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertSyncedExpense(userId: String, expenseId: String, expense: Expense): Result<Unit> {
        var docPath = "users/$userId/expenses/$expenseId"
        return try {
            val uid = requireAuthorizedUid(userId)
            require(expenseId.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$"))) {
                "Synced expense ID is invalid for Firestore."
            }
            val docRef = db.collection("users").document(uid).collection("expenses").document(expenseId)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                updateExpense(uid, expenseId, expense)
            } else {
                val cleanTitle = expense.title.trim().take(120)
                require(cleanTitle.isNotEmpty()) { "Title must not be empty." }
                require(expense.amount > 0.0 && expense.amount <= 100_000_000.0) {
                    "Amount must be greater than zero."
                }
                require(expense.occurredAt > 0L) { "Expense timestamp must be positive." }
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("title", cleanTitle)
                    put("amount", expense.amount)
                    put("category", ExpenseCategory.fromRaw(expense.category).name)
                    put("paymentSource", PaymentSource.fromRaw(expense.paymentSource).name)
                    put("occurredAt", expense.occurredAt)
                    put("recurringMonthly", expense.recurringMonthly)
                    expense.upiId?.trim()?.takeIf { it.isNotEmpty() }?.let {
                        put("upiId", it.take(100))
                    }
                    expense.upiTxnRef?.trim()?.takeIf { it.isNotEmpty() }?.let {
                        put("upiTxnRef", it.take(100))
                    }
                    expense.note?.trim()?.takeIf { it.isNotEmpty() }?.let {
                        put("note", it.take(300))
                    }
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertSyncedBudget(
        userId: String,
        categoryKey: String,
        monthlyLimit: Double,
        alertThresholdPercent: Long
    ): Result<Unit> {
        var docPath = "users/$userId/budgets/$categoryKey"
        return try {
            val uid = requireAuthorizedUid(userId)
            val validCategory = if (categoryKey == CategoryBudget.BUDGET_OVERALL_KEY) {
                CategoryBudget.BUDGET_OVERALL_KEY
            } else {
                ExpenseCategory.fromRaw(categoryKey).name
            }
            val docRef = db.collection("users").document(uid)
                .collection("budgets").document(validCategory)
            docPath = docRef.path
            val existing = docRef.get().await()
            val existingCreatedAt = if (existing.exists()) existing.getTimestamp("createdAt") else null
            saveBudget(
                userId = uid,
                categoryKey = validCategory,
                monthlyLimit = monthlyLimit,
                alertThresholdPercent = alertThresholdPercent,
                existingCreatedAt = existingCreatedAt
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun fetchAllExpensesOnce(userId: String): Result<List<Expense>> {
        val docPath = "users/$userId/expenses"
        return try {
            val uid = requireAuthorizedUid(userId)
            val snapshot = db.collection("users")
                .document(uid)
                .collection("expenses")
                .orderBy("occurredAt", Query.Direction.DESCENDING)
                .get()
                .await()
            val list = snapshot.toObjects(
                Expense::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, docPath)
            Result.failure(e)
        }
    }

    suspend fun fetchAllBudgetsOnce(userId: String): Result<List<CategoryBudget>> {
        val docPath = "users/$userId/budgets"
        return try {
            val uid = requireAuthorizedUid(userId)
            val snapshot = db.collection("users")
                .document(uid)
                .collection("budgets")
                .get()
                .await()
            val list = snapshot.toObjects(
                CategoryBudget::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, docPath)
            Result.failure(e)
        }
    }
}
