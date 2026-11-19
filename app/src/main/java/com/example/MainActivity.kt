package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.authStateFlow
import com.example.data.FirestoreExpenseRepository
import com.example.ui.AuthScreen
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensureFirebaseInitialized()
        runCatching { enableEdgeToEdge() }
        setContent {
            MintLedgerTheme {
                AppNavigation()
            }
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
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { })
    } else {
        key(user.uid) {
            val viewModel: ExpenseTrackerViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        ExpenseTrackerViewModel(
                            repository = FirestoreExpenseRepository(db),
                            currentUserId = user.uid
                        )
                    }
                }
            )
            MainAppShell(
                viewModel = viewModel,
                userEmail = user.email,
                userDisplayName = user.displayName,
                onSignedOut = { }
            )
        }
    }
}
