package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.attemptAutoSignIn
import com.example.auth.authStateFlow
import com.example.data.AppThemeMode
import com.example.data.FirestoreExpenseRepository
import com.example.data.UserPreferencesRepository
import com.example.data.local.LOCAL_USER_ID
import com.example.data.local.MintLedgerDatabase
import com.example.data.local.RoomExpenseRepository
import com.example.ui.AppLaunchAction
import com.example.ui.MainAppShell
import com.example.ui.theme.MintLedgerTheme
import com.example.viewmodel.ExpenseTrackerViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    private var pendingLaunchAction by mutableStateOf<AppLaunchAction?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensureFirebaseInitialized()
        val preferencesRepo = UserPreferencesRepository.getInstance(this)
        if (savedInstanceState == null) {
            pendingLaunchAction = parseLaunchAction(intent)
        }
        runCatching { enableEdgeToEdge() }
        setContent {
            val prefs by preferencesRepo.preferencesFlow.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val useDarkTheme = when (prefs.themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            MintLedgerTheme(darkTheme = useDarkTheme) {
                AppNavigation(
                    launchAction = pendingLaunchAction,
                    onConsumeLaunchAction = { pendingLaunchAction = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseLaunchAction(intent)?.let { action ->
            pendingLaunchAction = action
        }
    }

    private fun parseLaunchAction(intent: Intent?): AppLaunchAction? {
        return when (intent?.action) {
            ACTION_SHORTCUT_PAY_UPI -> AppLaunchAction.PAY_UPI
            ACTION_SHORTCUT_ADD_CASH -> AppLaunchAction.ADD_CASH
            else -> null
        }
    }

    private fun ensureFirebaseInitialized() {
        if (FirebaseApp.getApps(this).isEmpty()) {
            val options = FirebaseOptions.Builder()
                .setProjectId("gen-lang-client-0313633432")
                .setApplicationId("1:309815279150:android:5e0f5a14d0030e7c9529bf")
                .setApiKey("AIzaSyBRsfcW2K77kNCpteBlGkx9iXtyqYxA4RE")
                .setStorageBucket("gen-lang-client-0313633432.firebasestorage.app")
                .setGcmSenderId("309815279150")
                .build()
            FirebaseApp.initializeApp(this, options)
        }
    }

    companion object {
        const val ACTION_SHORTCUT_PAY_UPI = "com.example.ACTION_SHORTCUT_PAY_UPI"
        const val ACTION_SHORTCUT_ADD_CASH = "com.example.ACTION_SHORTCUT_ADD_CASH"
    }
}

@Composable
fun AppNavigation(
    auth: FirebaseAuth = Firebase.auth,
    launchAction: AppLaunchAction? = null,
    onConsumeLaunchAction: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)
    var hasAttemptedSilentAuth by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!hasAttemptedSilentAuth && auth.currentUser == null) {
            hasAttemptedSilentAuth = true
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { },
                onUnauthenticated = { },
                scope = scope
            )
        }
    }

    val user = currentUser
    val sessionKey = user?.uid ?: LOCAL_USER_ID

    key(sessionKey) {
        val viewModel: ExpenseTrackerViewModel = viewModel(
            key = sessionKey,
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY]) {
                        "APPLICATION_KEY missing from CreationExtras"
                    }
                    val localDao = MintLedgerDatabase.getInstance(app).localLedgerDao()
                    if (user != null) {
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        ExpenseTrackerViewModel(
                            repository = FirestoreExpenseRepository(db),
                            currentUserId = user.uid,
                            localSyncDao = localDao
                        )
                    } else {
                        ExpenseTrackerViewModel(
                            repository = RoomExpenseRepository(localDao),
                            currentUserId = LOCAL_USER_ID,
                            localSyncDao = null
                        )
                    }
                }
            }
        )
        MainAppShell(
            viewModel = viewModel,
            isSignedIn = user != null,
            userEmail = user?.email,
            userDisplayName = user?.displayName,
            launchAction = launchAction,
            onConsumeLaunchAction = onConsumeLaunchAction,
            onSignedOut = { }
        )
    }
}
