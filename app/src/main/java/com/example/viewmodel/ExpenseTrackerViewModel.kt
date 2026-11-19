package com.example.viewmodel

import android.content.Intent
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FirestoreExpenseRepository
import com.example.model.AnalyticsPeriod
import com.example.model.AnalyticsSummary
import com.example.model.BudgetAlertStatus
import com.example.model.BudgetEvaluation
import com.example.model.CategoryBudget
import com.example.model.Expense
import com.example.model.ExpenseCategory
import com.example.model.PaymentFilter
import com.example.model.PaymentSource
import com.example.model.PendingUpiDraft
import com.example.model.UiState
import com.example.upi.UpiLauncherService
import com.example.upi.UpiPaymentOutcome
import com.example.util.AnalyticsCalculator
import com.example.util.Formatters
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AnalyticsControlState(
    val period: AnalyticsPeriod = AnalyticsPeriod.MONTHLY,
    val periodOffset: Int = 0,
    val paymentFilter: PaymentFilter = PaymentFilter.ALL
)

data class AmbiguousUpiPrompt(
    val draft: PendingUpiDraft,
    val message: String
)

class ExpenseTrackerViewModel(
    private val repository: FirestoreExpenseRepository,
    private val currentUserId: String
) : ViewModel() {

    val expensesState: StateFlow<UiState<List<Expense>>> = repository.observeExpenses(currentUserId)
        .map<List<Expense>, UiState<List<Expense>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing expenses", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load expenses"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val budgetsState: StateFlow<UiState<List<CategoryBudget>>> = repository.observeBudgets(currentUserId)
        .map<List<CategoryBudget>, UiState<List<CategoryBudget>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing budgets", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load budgets"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _analyticsControl = MutableStateFlow(AnalyticsControlState())
    val analyticsControl: StateFlow<AnalyticsControlState> = _analyticsControl.asStateFlow()

    private val _dashboardFilter = MutableStateFlow(PaymentFilter.ALL)
    val dashboardFilter: StateFlow<PaymentFilter> = _dashboardFilter.asStateFlow()

    private val _pendingUpiDraft = MutableStateFlow<PendingUpiDraft?>(null)
    val pendingUpiDraft: StateFlow<PendingUpiDraft?> = _pendingUpiDraft.asStateFlow()

    private val _ambiguousUpiPrompt = MutableStateFlow<AmbiguousUpiPrompt?>(null)
    val ambiguousUpiPrompt: StateFlow<AmbiguousUpiPrompt?> = _ambiguousUpiPrompt.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    val analyticsSummary: StateFlow<AnalyticsSummary?> = combine(
        expensesState,
        _analyticsControl
    ) { expState, control ->
        val expenses = (expState as? UiState.Success)?.data ?: return@combine null
        AnalyticsCalculator.computeAnalytics(
            allExpenses = expenses,
            period = control.period,
            periodOffset = control.periodOffset,
            paymentFilter = control.paymentFilter
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null
    )

    val budgetEvaluations: StateFlow<List<BudgetEvaluation>> = combine(
        expensesState,
        budgetsState
    ) { expState, budState ->
        val expenses = (expState as? UiState.Success)?.data ?: emptyList()
        val budgets = (budState as? UiState.Success)?.data ?: emptyList()
        AnalyticsCalculator.evaluateMonthlyBudgets(expenses, budgets)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList()
    )

    val currentMonthSummary: StateFlow<AnalyticsSummary?> = expensesState.map { expState ->
        val expenses = (expState as? UiState.Success)?.data ?: return@map null
        AnalyticsCalculator.computeAnalytics(
            allExpenses = expenses,
            period = AnalyticsPeriod.MONTHLY,
            periodOffset = 0,
            paymentFilter = PaymentFilter.ALL
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null
    )

    val recentUpiPayees: StateFlow<List<Pair<String, String>>> = expensesState.map { expState ->
        val expenses = (expState as? UiState.Success)?.data ?: emptyList()
        expenses
            .filter { !it.upiId.isNullOrBlank() }
            .distinctBy { it.upiId!!.trim().lowercase() }
            .take(5)
            .map { it.title to it.upiId!!.trim() }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList()
    )

    fun setAnalyticsPeriod(period: AnalyticsPeriod) {
        _analyticsControl.value = _analyticsControl.value.copy(period = period, periodOffset = 0)
    }

    fun shiftAnalyticsPeriod(delta: Int) {
        val nextOffset = (_analyticsControl.value.periodOffset + delta).coerceAtMost(0)
        _analyticsControl.value = _analyticsControl.value.copy(periodOffset = nextOffset)
    }

    fun setAnalyticsPaymentFilter(filter: PaymentFilter) {
        _analyticsControl.value = _analyticsControl.value.copy(paymentFilter = filter)
    }

    fun setDashboardFilter(filter: PaymentFilter) {
        _dashboardFilter.value = filter
    }

    fun saveManualExpense(
        existingId: String?,
        title: String,
        amount: Double,
        category: ExpenseCategory,
        paymentSource: PaymentSource,
        upiId: String?,
        note: String?,
        occurredAt: Long,
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val expense = Expense(
                id = existingId.orEmpty(),
                userId = currentUserId,
                title = title.trim(),
                amount = amount,
                category = category.name,
                paymentSource = paymentSource.name,
                upiId = upiId?.trim()?.takeIf { it.isNotEmpty() },
                note = note?.trim()?.takeIf { it.isNotEmpty() },
                occurredAt = occurredAt
            )
            val result = if (existingId.isNullOrBlank()) {
                repository.addExpense(currentUserId, expense).map { Unit }
            } else {
                repository.updateExpense(currentUserId, existingId, expense)
            }
            _isSaving.value = false
            result.onSuccess {
                onComplete()
                if (existingId.isNullOrBlank()) {
                    emitPostSaveMessage(expense)
                } else {
                    _snackbarEvents.tryEmit("Expense updated")
                }
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Failed to save expense")
            }
        }
    }

    fun deleteExpense(expenseId: String, onComplete: () -> Unit) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deleteExpense(currentUserId, expenseId)
            _isSaving.value = false
            result.onSuccess {
                onComplete()
                _snackbarEvents.tryEmit("Expense deleted")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Failed to delete expense")
            }
        }
    }

    fun prepareUpiDraft(draft: PendingUpiDraft) {
        _pendingUpiDraft.value = draft
    }

    fun showNoUpiAppConfirmation(draft: PendingUpiDraft, reason: String) {
        _pendingUpiDraft.value = null
        _ambiguousUpiPrompt.value = AmbiguousUpiPrompt(
            draft = draft,
            message = reason
        )
    }

    fun handleUpiActivityResult(resultCode: Int, data: Intent?) {
        val draft = _pendingUpiDraft.value ?: return
        _pendingUpiDraft.value = null
        when (val outcome = UpiLauncherService.parseUpiActivityResult(resultCode, data)) {
            is UpiPaymentOutcome.Success -> {
                logUpiPayment(draft, outcome.txnId ?: outcome.txnRef ?: draft.txnRef)
            }
            is UpiPaymentOutcome.Submitted -> {
                logUpiPayment(draft, outcome.txnId ?: outcome.txnRef ?: draft.txnRef)
            }
            is UpiPaymentOutcome.Failed -> {
                _snackbarEvents.tryEmit(outcome.reason)
            }
            is UpiPaymentOutcome.Ambiguous -> {
                _ambiguousUpiPrompt.value = AmbiguousUpiPrompt(draft = draft, message = outcome.message)
            }
        }
    }

    fun confirmAmbiguousUpiPayment() {
        val prompt = _ambiguousUpiPrompt.value ?: return
        _ambiguousUpiPrompt.value = null
        logUpiPayment(prompt.draft, prompt.draft.txnRef)
    }

    fun dismissAmbiguousUpiPrompt() {
        _ambiguousUpiPrompt.value = null
    }

    private fun logUpiPayment(draft: PendingUpiDraft, txnRef: String?) {
        viewModelScope.launch {
            _isSaving.value = true
            val expense = Expense(
                userId = currentUserId,
                title = draft.payeeName.trim(),
                amount = draft.amount,
                category = draft.category.name,
                paymentSource = draft.paymentSource.name,
                upiId = draft.upiId.trim(),
                upiTxnRef = txnRef,
                note = draft.note?.trim()?.takeIf { it.isNotEmpty() },
                occurredAt = System.currentTimeMillis()
            )
            val res = repository.addExpense(currentUserId, expense)
            _isSaving.value = false
            res.onSuccess {
                emitPostSaveMessage(expense)
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Payment succeeded, but cloud save failed")
            }
        }
    }

    fun saveBudget(
        categoryKey: String,
        monthlyLimit: Double,
        alertThresholdPercent: Long,
        existingCreatedAt: Timestamp?,
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val res = repository.saveBudget(
                userId = currentUserId,
                categoryKey = categoryKey,
                monthlyLimit = monthlyLimit,
                alertThresholdPercent = alertThresholdPercent,
                existingCreatedAt = existingCreatedAt
            )
            _isSaving.value = false
            res.onSuccess {
                onComplete()
                _snackbarEvents.tryEmit("Budget saved")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Failed to save budget")
            }
        }
    }

    fun deleteBudget(categoryKey: String, onComplete: () -> Unit) {
        viewModelScope.launch {
            _isSaving.value = true
            val res = repository.deleteBudget(currentUserId, categoryKey)
            _isSaving.value = false
            res.onSuccess {
                onComplete()
                _snackbarEvents.tryEmit("Budget removed")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Failed to remove budget")
            }
        }
    }

    private fun emitPostSaveMessage(savedExpense: Expense) {
        val currentExpenses = (expensesState.value as? UiState.Success)?.data.orEmpty() + savedExpense
        val budgets = (budgetsState.value as? UiState.Success)?.data.orEmpty()
        val evals = AnalyticsCalculator.evaluateMonthlyBudgets(currentExpenses, budgets)
        val catEval = evals.firstOrNull { it.categoryKey == savedExpense.category }
        val overallEval = evals.firstOrNull { it.categoryKey == CategoryBudget.BUDGET_OVERALL_KEY }

        val alertEval = listOfNotNull(catEval, overallEval)
            .firstOrNull { it.status == BudgetAlertStatus.OVERSPENT }
            ?: listOfNotNull(catEval, overallEval)
                .firstOrNull { it.status == BudgetAlertStatus.WARNING }

        val formattedAmt = Formatters.formatInr(savedExpense.amount)
        val sourceLabel = savedExpense.resolvedPaymentSource().shortLabel
        val msg = when (alertEval?.status) {
            BudgetAlertStatus.OVERSPENT ->
                "Logged $formattedAmt ($sourceLabel) • Alert: ${alertEval.displayName} exceeded ${Formatters.formatInr(alertEval.limit)}!"
            BudgetAlertStatus.WARNING ->
                "Logged $formattedAmt ($sourceLabel) • Heads up: ${alertEval.displayName} at ${alertEval.percentUsed.toInt()}% of budget"
            else ->
                "Logged $formattedAmt via $sourceLabel"
        }
        _snackbarEvents.tryEmit(msg)
    }

    private companion object {
        const val TAG = "ExpenseTrackerVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
