package com.example.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "Auth"
private const val FALLBACK_WEB_CLIENT_ID =
    "309815279150-rfstdn0r3e5a7oh49mn3tudiq9cifbqq.apps.googleusercontent.com"

@SuppressLint("DiscouragedApi")
private fun resolveDefaultWebClientId(context: Context): String {
    val resId = context.resources.getIdentifier(
        "default_web_client_id",
        "string",
        context.packageName
    )
    if (resId != 0) {
        val value = context.getString(resId)
        if (value.isNotBlank()) return value
    }
    return FALLBACK_WEB_CLIENT_ID
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = try {
        resolveDefaultWebClientId(context)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val activityContext = context.findActivity() ?: context
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activityContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                if (token.isBlank()) {
                    onUnauthenticated()
                    return@launch
                }
                Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: (String) -> Unit = {},
    preferAlternateFlow: Boolean = false
) {
    val clientId = try {
        resolveDefaultWebClientId(context)
    } catch (_: Exception) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found.")
        return
    }
    val activityContext = context.findActivity()
    if (activityContext == null) {
        onAuthError("Unable to launch Google Sign-In because no Activity host was found for this screen.")
        return
    }

    scope.launch {
        try {
            val credential = if (preferAlternateFlow) {
                requestGoogleIdCredential(
                    activityContext = activityContext,
                    credentialManager = credentialManager,
                    clientId = clientId
                )
            } else {
                try {
                    requestSignInWithGoogleCredential(
                        activityContext = activityContext,
                        credentialManager = credentialManager,
                        clientId = clientId
                    )
                } catch (primaryError: GetCredentialException) {
                    if (shouldFallbackToGoogleIdOption(primaryError)) {
                        Log.w(
                            TAG,
                            "Primary SignInWithGoogle flow failed (${primaryError::class.java.simpleName}: ${primaryError.message}), trying GetGoogleIdOption fallback",
                            primaryError
                        )
                        requestGoogleIdCredential(
                            activityContext = activityContext,
                            credentialManager = credentialManager,
                            clientId = clientId
                        )
                    } else {
                        throw primaryError
                    }
                }
            }

            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleIdCred = GoogleIdTokenCredential.createFrom(credential.data)
                val token = googleIdCred.idToken
                if (token.isBlank()) {
                    onAuthError("Google returned an empty ID token. Please try again.")
                    return@launch
                }
                try {
                    val authResult = Firebase.auth.signInWithCredential(
                        GoogleAuthProvider.getCredential(token, null)
                    ).await()
                    if (authResult.user != null || Firebase.auth.currentUser != null) {
                        onAuthSuccess()
                    } else {
                        onAuthError("Firebase sign-in completed without an active user session.")
                    }
                } catch (authEx: FirebaseAuthException) {
                    Log.e(TAG, "FirebaseAuth signInWithCredential failed (${authEx.errorCode})", authEx)
                    onAuthError(
                        "Firebase rejected Google sign-in (${authEx.errorCode}): ${authEx.localizedMessage ?: "Check Web Client ID and SHA-1 fingerprint."}"
                    )
                } catch (netEx: FirebaseNetworkException) {
                    Log.e(TAG, "Network error during Firebase sign-in", netEx)
                    onAuthError("Network error while verifying your Google account. Check your internet connection and retry.")
                }
            } else {
                onAuthError("Unexpected credential type returned (${credential.type}). Try the alternate account picker.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            val detail = e.errorMessage?.toString()?.takeIf { it.isNotBlank() }
            val diagnostic = if (detail != null) {
                "Account selection did not complete ($detail). If picking an account closes immediately, ensure Google Play Services is up to date and your APK SHA-1 fingerprint matches Firebase OAuth settings, or tap Try Alternate Account Picker."
            } else {
                "Account selection was cancelled or closed before completion. If tapping your Google account does nothing, verify Google Play Services and your APK's SHA-1 OAuth configuration, or tap Try Alternate Account Picker."
            }
            onAuthCancelled(diagnostic)
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google credential available on device: ${e.message}", e)
            onAuthError(
                "No Google account credential could be used on this device. Make sure at least one Google account is signed in under Android Settings, or verify SHA-1/OAuth setup in Firebase."
            )
        } catch (e: GetCredentialProviderConfigurationException) {
            Log.e(TAG, "Credential provider configuration error", e)
            onAuthError(
                "Google Play Services credential provider is unavailable or needs updating on this device (${e.localizedMessage ?: "provider error"})."
            )
        } catch (e: GetCredentialUnsupportedException) {
            Log.e(TAG, "Credential Manager unsupported", e)
            onAuthError(
                "Credential Manager is not supported by the current Play Services version on this device."
            )
        } catch (e: GetCredentialInterruptedException) {
            Log.w(TAG, "Google Sign-In interrupted", e)
            onAuthError("Google Sign-In was interrupted before finishing. Please try again.")
        } catch (e: GetCredentialException) {
            Log.e(TAG, "Google Sign-In failed (${e::class.java.simpleName})", e)
            val detail = e.errorMessage?.toString()?.takeIf { it.isNotBlank() } ?: e.localizedMessage
            onAuthError("Google Sign-In failed (${e::class.java.simpleName}): ${detail ?: "Unknown credential error"}")
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed unexpectedly", e)
            onAuthError("${e::class.java.simpleName}: ${e.localizedMessage ?: "Sign in failed"}")
        }
    }
}

private suspend fun requestSignInWithGoogleCredential(
    activityContext: Activity,
    credentialManager: CredentialManager,
    clientId: String
) = credentialManager.getCredential(
    context = activityContext,
    request = GetCredentialRequest.Builder()
        .addCredentialOption(
            GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        )
        .build()
).credential

private suspend fun requestGoogleIdCredential(
    activityContext: Activity,
    credentialManager: CredentialManager,
    clientId: String
) = credentialManager.getCredential(
    context = activityContext,
    request = GetCredentialRequest.Builder()
        .addCredentialOption(
            GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(clientId)
                .setAutoSelectEnabled(false)
                .build()
        )
        .build()
).credential

private fun shouldFallbackToGoogleIdOption(error: GetCredentialException): Boolean {
    return error is NoCredentialException ||
        error is GetCredentialUnsupportedException ||
        error is GetCredentialProviderConfigurationException ||
        error is GetCredentialInterruptedException
}

fun signOutUser(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
