package com.example.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ExpenseRepository
import com.example.data.FirestoreExpenseRepository
import com.example.data.LocalToCloudSync
import com.example.data.UserPreferencesRepository
import com.example.data.local.LOCAL_USER_ID
import com.example.data.local.LocalLedgerDao
import com.example.model.AnalyticsPeriod
import com.example.model.AnalyticsSummary
import com.example.model.BudgetAlertStatus
import com.example.model.BudgetEvaluation
import com.example.model.CategoryBudget
import com.example.model.Expense
import com.example.model.ExpenseCategory
import com.example.model.LedgerPaymentFilter
import com.example.model.PaymentFilter
import com.example.model.PaymentSource
import com.example.model.PendingUpiDraft
import com.example.model.RecurringBillItem
import com.example.model.UiState
import com.example.upi.UpiAutoDetectionCoordinator
import com.example.upi.UpiLauncherService
import com.example.upi.UpiPaymentOutcome
import com.example.util.AnalyticsCalculator
import com.example.util.CsvExporter
import com.example.util.Formatters
import com.example.util.JsonBackupManager
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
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
    private val repository: ExpenseRepository,
    private val currentUserId: String,
    private val localSyncDao: LocalLedgerDao? = null
) : ViewModel() {

    val expensesState: StateFlow<UiState<List<Expense>>> = repository.observeExpenses(currentUserId)
        .onEach { cloudExpenses ->
            val dao = localSyncDao
            if (currentUserId != LOCAL_USER_ID && dao != null) {
                runCatching {
                    LocalToCloudSync.mirrorCloudExpensesToLocal(cloudExpenses, dao)
                }
            }
        }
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
        .onEach { cloudBudgets ->
            val dao = localSyncDao
            if (currentUserId != LOCAL_USER_ID && dao != null) {
                runCatching {
                    LocalToCloudSync.mirrorCloudBudgetsToLocal(cloudBudgets, dao)
                }
            }
        }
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

    private val _dashboardPaymentFilter = MutableStateFlow(LedgerPaymentFilter.ALL)
    val dashboardPaymentFilter: StateFlow<LedgerPaymentFilter> = _dashboardPaymentFilter.asStateFlow()

    private val _dashboardCategoryFilter = MutableStateFlow<ExpenseCategory?>(null)
    val dashboardCategoryFilter: StateFlow<ExpenseCategory?> = _dashboardCategoryFilter.asStateFlow()

    private val _pendingUpiDraft = MutableStateFlow<PendingUpiDraft?>(null)
    val pendingUpiDraft: StateFlow<PendingUpiDraft?> = _pendingUpiDraft.asStateFlow()

    private val _ambiguousUpiPrompt = MutableStateFlow<AmbiguousUpiPrompt?>(null)
    val ambiguousUpiPrompt: StateFlow<AmbiguousUpiPrompt?> = _ambiguousUpiPrompt.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _snackbarChannel = Channel<String>(Channel.BUFFERED)
    val snackbarEvents: Flow<String> = _snackbarChannel.receiveAsFlow()

    init {
        viewModelScope.launch {
            UpiAutoDetectionCoordinator.autoLoggedEvents.collect { autoExpense ->
                val formatted = Formatters.formatInr(autoExpense.amount)
                val appLabel = autoExpense.resolvedPaymentSource().shortLabel
                _snackbarChannel.trySend(
                    "Auto-detected $formatted to ${autoExpense.title} via $appLabel (Verified ⓘ)"
                )
            }
        }

        if (currentUserId != LOCAL_USER_ID && localSyncDao != null && repository is FirestoreExpenseRepository) {
            viewModelScope.launch {
                _isSyncing.value = true
                val summary = LocalToCloudSync.syncPendingRecords(
                    uid = currentUserId,
                    dao = localSyncDao,
                    firestoreRepo = repository
                )
                _isSyncing.value = false
                if (summary.totalSynced > 0 && summary.failedCount == 0) {
                    val parts = buildList {
                        if (summary.syncedExpenses > 0) {
                            add("${summary.syncedExpenses} expense${if (summary.syncedExpenses == 1) "" else "s"}")
                        }
                        if (summary.syncedBudgets > 0) {
                            add("${summary.syncedBudgets} budget${if (summary.syncedBudgets == 1) "" else "s"}")
                        }
                    }.joinToString(" & ")
                    _snackbarChannel.trySend("Synced $parts to your Google account")
                } else if (summary.totalPulled > 0 && summary.failedCount == 0) {
                    _snackbarChannel.trySend(
                        "Restored ${summary.totalPulled} cloud item(s) from your Google account"
                    )
                } else if (summary.totalSynced > 0 && summary.failedCount > 0) {
                    _snackbarChannel.trySend(
                        "Synced ${summary.totalSynced} local item(s); ${summary.failedCount} could not sync yet"
                    )
                } else if (summary.failedCount > 0) {
                    _snackbarChannel.trySend(
                        "Could not sync ${summary.failedCount} local item(s) to cloud yet"
                    )
                }
            }
        }
    }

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

    val recurringBills: StateFlow<List<RecurringBillItem>> = expensesState.map { expState ->
        val expenses = (expState as? UiState.Success)?.data ?: emptyList()
        AnalyticsCalculator.computeRecurringBills(expenses)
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

    fun setDashboardPaymentFilter(filter: LedgerPaymentFilter) {
        _dashboardPaymentFilter.value = filter
    }

    fun setDashboardCategoryFilter(category: ExpenseCategory?) {
        _dashboardCategoryFilter.value = category
    }

    fun clearDashboardFilters() {
        _dashboardPaymentFilter.value = LedgerPaymentFilter.ALL
        _dashboardCategoryFilter.value = null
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
        recurringMonthly: Boolean = false,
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
                occurredAt = occurredAt,
                recurringMonthly = recurringMonthly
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
                    _snackbarChannel.trySend("Expense updated")
                }
            }.onFailure { err ->
                _snackbarChannel.trySend(err.localizedMessage ?: "Failed to save expense")
            }
        }
    }

    fun logRecurringBillNow(bill: RecurringBillItem) {
        val template = bill.latestExpense
        viewModelScope.launch {
            _isSaving.value = true
            val expense = Expense(
                userId = currentUserId,
                title = template.title,
                amount = template.amount,
                category = template.category,
                paymentSource = template.paymentSource,
                upiId = template.upiId,
                note = template.note,
                occurredAt = System.currentTimeMillis(),
                recurringMonthly = true
            )
            val res = repository.addExpense(currentUserId, expense)
            _isSaving.value = false
            res.onSuccess {
                emitPostSaveMessage(expense)
            }.onFailure { err ->
                _snackbarChannel.trySend(err.localizedMessage ?: "Failed to log recurring bill")
            }
        }
    }

    fun stopRecurringBill(expense: Expense) {
        if (expense.id.isBlank()) return
        viewModelScope.launch {
            _isSaving.value = true
            val updated = expense.copy(recurringMonthly = false)
            val res = repository.updateExpense(currentUserId, expense.id, updated)
            _isSaving.value = false
            res.onSuccess {
                _snackbarChannel.trySend("Stopped monthly repeat for ${expense.title}")
            }.onFailure { err ->
                _snackbarChannel.trySend(err.localizedMessage ?: "Failed to update recurring bill")
            }
        }
    }

    fun exportSelectedPeriodCsv(context: Context) {
        val allExpenses = (expensesState.value as? UiState.Success)?.data
        if (allExpenses == null) {
            _snackbarChannel.trySend("Expenses are still loading")
            return
        }
        val control = _analyticsControl.value
        val (periodLabel, periodExpenses) = AnalyticsCalculator.filterExpensesForPeriod(
            allExpenses = allExpenses,
            period = control.period,
            periodOffset = control.periodOffset,
            paymentFilter = control.paymentFilter
        )
        if (periodExpenses.isEmpty()) {
            _snackbarChannel.trySend("No expenses in $periodLabel to export")
            return
        }
        CsvExporter.exportExpensesAndShare(
            context = context,
            expenses = periodExpenses,
            periodLabel = periodLabel
        ).onFailure { err ->
            _snackbarChannel.trySend(err.localizedMessage ?: "Could not export CSV")
        }
    }

    fun simulateAutoUpiNotification(context: Context) {
        viewModelScope.launch {
            val res = UpiAutoDetectionCoordinator.simulateTestNotification(context)
            res.onFailure { err ->
                _snackbarChannel.trySend(err.localizedMessage ?: "Could not simulate UPI notification")
            }
        }
    }

    fun exportJsonBackupToUri(
        context: Context,
        uri: Uri,
        dao: LocalLedgerDao,
        preferencesRepo: UserPreferencesRepository
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val activeExpenses = (expensesState.value as? UiState.Success)?.data.orEmpty()
            val activeBudgets = (budgetsState.value as? UiState.Success)?.data.orEmpty()
            val prefs = preferencesRepo.preferencesFlow.value
            val result = JsonBackupManager.exportBackupToUri(
                context = context,
                uri = uri,
                activeExpenses = activeExpenses,
                activeBudgets = activeBudgets,
                dao = dao,
                preferences = prefs
            )
            _isSaving.value = false
            result.onSuccess { count ->
                _snackbarChannel.trySend("Saved JSON backup ($count transaction${if (count == 1) "" else "s"} + budgets & settings)")
            }.onFailure { err ->
                _snackbarChannel.trySend(err.localizedMessage ?: "Could not save JSON backup")
            }
        }
    }

    fun shareJsonBackup(
        context: Context,
        dao: LocalLedgerDao,
        preferencesRepo: UserPreferencesRepository
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val activeExpenses = (expensesState.value as? UiState.Success)?.data.orEmpty()
            val activeBudgets = (budgetsState.value as? UiState.Success)?.data.orEmpty()
            val prefs = preferencesRepo.preferencesFlow.value
            val result = JsonBackupManager.shareBackupFile(
                context = context,
                activeExpenses = activeExpenses,
                activeBudgets = activeBudgets,
                dao = dao,
                preferences = prefs
            )
            _isSaving.value = false
            result.onFailure { err ->
                _snackbarChannel.trySend(err.localizedMessage ?: "Could not share JSON backup")
            }
        }
    }

    fun restoreJsonBackupFromUri(
        context: Context,
        uri: Uri,
        dao: LocalLedgerDao,
        preferencesRepo: UserPreferencesRepository
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val activeExpenses = (expensesState.value as? UiState.Success)?.data.orEmpty()
            val firestoreRepo = repository as? FirestoreExpenseRepository
            val result = JsonBackupManager.restoreBackupFromUri(
                context = context,
                uri = uri,
                activeExpenses = activeExpenses,
                dao = dao,
                preferencesRepo = preferencesRepo,
                currentUserId = currentUserId,
                firestoreRepo = firestoreRepo
            )
            _isSaving.value = false
            result.onSuccess { summary ->
                val msg = buildString {
                    append("Restored ${summary.importedExpenses} transaction(s)")
                    if (summary.importedBudgets > 0) {
                        append(", ${summary.importedBudgets} budget(s)")
                    }
                    if (summary.settingsRestored) {
                        append(" & settings")
                    }
                    if (summary.skippedDuplicateExpenses > 0) {
                        append(" (${summary.skippedDuplicateExpenses} duplicate(s) skipped)")
                    }
                    if (summary.syncedToCloudCount > 0) {
                        append(" • Synced to Google")
                    }
                }
                _snackbarChannel.trySend(msg)
            }.onFailure { err ->
                _snackbarChannel.trySend(err.localizedMessage ?: "Failed to restore JSON backup")
            }
        }
    }

    fun syncWithGoogleAccountNow(dao: LocalLedgerDao) {
        val firestoreRepo = repository as? FirestoreExpenseRepository
        if (currentUserId == LOCAL_USER_ID || firestoreRepo == null) {
            _snackbarChannel.trySend("Sign in with Google first to sync with the cloud")
            return
        }
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            val summary = LocalToCloudSync.syncPendingRecords(
                uid = currentUserId,
                dao = dao,
                firestoreRepo = firestoreRepo
            )
            _isSyncing.value = false
            when {
                summary.failedCount > 0 -> {
                    _snackbarChannel.trySend(
                        "Sync finished with ${summary.failedCount} error(s) (${summary.totalSynced} uploaded, ${summary.totalPulled} restored)"
                    )
                }
                summary.totalSynced > 0 || summary.totalPulled > 0 -> {
                    _snackbarChannel.trySend(
                        "Google Sync complete: ${summary.totalSynced} uploaded, ${summary.totalPulled} restored to device"
                    )
                }
                else -> {
                    val total = (expensesState.value as? UiState.Success)?.data?.size ?: 0
                    _snackbarChannel.trySend(
                        "Google Cloud Sync up to date ($total transaction${if (total == 1) "" else "s"} backed up)"
                    )
                }
            }
        }
    }

    fun clearLocalDeviceData(dao: LocalLedgerDao) {
        viewModelScope.launch {
            runCatching {
                dao.clearAllExpenses()
                dao.clearAllBudgets()
            }.onSuccess {
                _snackbarChannel.trySend("Cleared local expenses and budgets on this device")
            }.onFailure { err ->
                _snackbarChannel.trySend(err.localizedMessage ?: "Failed to clear local data")
            }
        }
    }

    fun deleteExpense(expenseId: String, onComplete: () -> Unit) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deleteExpense(currentUserId, expenseId)
            if (result.isSuccess && localSyncDao != null) {
                runCatching { localSyncDao.deleteExpenseById(expenseId) }
            }
            _isSaving.value = false
            result.onSuccess {
                onComplete()
                _snackbarChannel.trySend("Expense deleted")
            }.onFailure { err ->
                _snackbarChannel.trySend(err.localizedMessage ?: "Failed to delete expense")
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
                _snackbarChannel.trySend(outcome.reason)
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
                _snackbarChannel.trySend(
                    err.localizedMessage ?: "Payment succeeded, but saving the expense failed"
                )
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
                _snackbarChannel.trySend("Budget saved")
            }.onFailure { err ->
                _snackbarChannel.trySend(err.localizedMessage ?: "Failed to save budget")
            }
        }
    }

    fun deleteBudget(categoryKey: String, onComplete: () -> Unit) {
        viewModelScope.launch {
            _isSaving.value = true
            val res = repository.deleteBudget(currentUserId, categoryKey)
            if (res.isSuccess && localSyncDao != null) {
                runCatching { localSyncDao.deleteBudgetByCategory(categoryKey) }
            }
            _isSaving.value = false
            res.onSuccess {
                onComplete()
                _snackbarChannel.trySend("Budget removed")
            }.onFailure { err ->
                _snackbarChannel.trySend(err.localizedMessage ?: "Failed to remove budget")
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
        _snackbarChannel.trySend(msg)
    }

    private companion object {
        const val TAG = "ExpenseTrackerVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
