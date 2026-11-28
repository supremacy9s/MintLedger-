package com.example.upi

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.example.R
import com.example.data.FirestoreExpenseRepository
import com.example.data.UserPreferencesRepository
import com.example.data.local.LOCAL_USER_ID
import com.example.data.local.LocalExpenseEntity
import com.example.data.local.MintLedgerDatabase
import com.example.model.Expense
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object UpiAutoDetectionCoordinator {
    private const val TAG = "UpiAutoDetect"
    private const val DEDUP_WINDOW_MILLIS = 90_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recentSignatures = ConcurrentHashMap<String, Long>()

    private val _autoLoggedEvents = MutableSharedFlow<Expense>(extraBufferCapacity = 8)
    val autoLoggedEvents: SharedFlow<Expense> = _autoLoggedEvents.asSharedFlow()

    fun isNotificationListenerEnabled(context: Context): Boolean {
        return runCatching {
            val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(context)
            context.packageName in enabledPackages
        }.getOrDefault(false)
    }

    fun processIncomingNotification(
        context: Context,
        packageName: String,
        title: String?,
        text: String?,
        bigText: String? = null
    ) {
        val prefs = UserPreferencesRepository.getInstance(context).preferencesFlow.value
        if (!prefs.autoDetectUpiNotifications) return

        val parsed = UpiNotificationParser.parse(
            packageName = packageName,
            title = title,
            text = text,
            bigText = bigText,
            fallbackCategory = prefs.defaultCategory
        ) ?: return

        scope.launch {
            saveParsedNotificationIfNew(context.applicationContext, parsed)
        }
    }

    suspend fun simulateTestNotification(context: Context): Result<Expense> {
        val prefs = UserPreferencesRepository.getInstance(context).preferencesFlow.value
        val samples = listOf(
            Triple(
                "com.google.android.apps.nbu.paisa.user",
                "Google Pay",
                "Paid ₹185 to Swiggy via UPI. UPI Ref: 432918273645"
            ),
            Triple(
                "com.phonepe.app",
                "PhonePe",
                "Sent ₹340 to Zepto Groceries from your bank account. UTR: 432999881122"
            ),
            Triple(
                "com.naviapp",
                "Navi UPI",
                "Paid ₹220 to Uber Ride via UPI. Ref No 432955443321"
            ),
            Triple(
                "net.one97.paytm",
                "Paytm",
                "Paid ₹799 to Airtel Broadband via UPI. Ref: 432977665544"
            )
        )
        val pick = samples.random()
        val parsed = UpiNotificationParser.parse(
            packageName = pick.first,
            title = pick.second,
            text = pick.third,
            fallbackCategory = prefs.defaultCategory,
            nowMillis = System.currentTimeMillis()
        ) ?: return Result.failure(IllegalStateException("Unable to parse test notification"))

        return saveParsedNotificationIfNew(
            context = context.applicationContext,
            parsed = parsed,
            bypassDedup = true
        )
    }

    private suspend fun saveParsedNotificationIfNew(
        context: Context,
        parsed: ParsedUpiNotification,
        bypassDedup: Boolean = false
    ): Result<Expense> {
        return runCatching {
            val now = parsed.occurredAt
            val signature = "${parsed.paymentSource.name}|${String.format(Locale.US, "%.2f", parsed.amount)}|${parsed.payeeName.lowercase(Locale.getDefault())}"

            if (!bypassDedup) {
                val previousTime = recentSignatures[signature]
                if (previousTime != null && (now - previousTime) < DEDUP_WINDOW_MILLIS) {
                    throw IllegalStateException("Duplicate UPI notification ignored")
                }
            }

            val dao = MintLedgerDatabase.getInstance(context).localLedgerDao()
            if (!bypassDedup) {
                val recentInDb = dao.findRecentDuplicate(
                    minOccurredAt = now - DEDUP_WINDOW_MILLIS,
                    amount = parsed.amount,
                    paymentSource = parsed.paymentSource.name
                )
                if (recentInDb != null) {
                    recentSignatures[signature] = now
                    throw IllegalStateException("Matching expense already logged recently")
                }
            }

            recentSignatures[signature] = now
            val expenseId = UUID.randomUUID().toString()
            val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
            val userId = currentUser?.uid ?: LOCAL_USER_ID

            val localEntity = LocalExpenseEntity(
                id = expenseId,
                title = parsed.payeeName,
                amount = parsed.amount,
                category = parsed.category.name,
                paymentSource = parsed.paymentSource.name,
                upiId = parsed.upiId,
                upiTxnRef = parsed.upiTxnRef,
                note = parsed.summaryNote,
                occurredAt = now,
                recurringMonthly = false,
                createdAtMillis = now,
                updatedAtMillis = now,
                syncedToCloud = false
            )
            dao.upsertExpense(localEntity)

            val domainExpense = localEntity.toExpense(userId)

            if (currentUser != null) {
                runCatching {
                    val databaseId = context.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(databaseId)
                    val firestoreRepo = FirestoreExpenseRepository(db)
                    val syncRes = firestoreRepo.upsertSyncedExpense(
                        userId = currentUser.uid,
                        expenseId = expenseId,
                        expense = domainExpense
                    )
                    if (syncRes.isSuccess) {
                        dao.markExpenseSynced(expenseId, System.currentTimeMillis())
                    }
                }.onFailure { e ->
                    Log.w(TAG, "Saved auto-detected UPI expense locally; cloud sync deferred", e)
                }
            }

            _autoLoggedEvents.tryEmit(domainExpense)
            domainExpense
        }
    }
}

class UpiNotificationListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        val pkg = notification.packageName ?: return
        if (pkg == applicationContext.packageName) return

        val extras = notification.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()

        UpiAutoDetectionCoordinator.processIncomingNotification(
            context = applicationContext,
            packageName = pkg,
            title = title,
            text = text,
            bigText = bigText
        )
    }
}
