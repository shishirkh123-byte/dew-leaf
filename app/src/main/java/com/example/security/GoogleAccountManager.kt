package com.example.security

import android.app.Activity
import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "GoogleAccountMgr"
const val GOOGLE_SIGNIN_WEB_URL =
    "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fwww.google.com"
const val GOOGLE_MANAGE_ACCOUNT_URL = "https://myaccount.google.com"
const val GOOGLE_ADD_ACCOUNT_URL =
    "https://accounts.google.com/AddSession?continue=https%3A%2F%2Fwww.google.com"
const val GOOGLE_PASSWORDS_URL = "https://passwords.google.com"
const val GOOGLE_LOGOUT_URL = "https://accounts.google.com/Logout"

data class GoogleAccountState(
    val isSignedIn: Boolean = false,
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val isWebSessionSignedIn: Boolean = false,
    val isLoading: Boolean = false
)

class GoogleAccountManager(private val appContext: Context) {

    private val _state = MutableStateFlow(GoogleAccountState())
    val state: StateFlow<GoogleAccountState> = _state.asStateFlow()

    private var authStateRegistered = false

    fun initialize(scope: CoroutineScope) {
        refreshFromCurrentState()
        if (isFirebaseConfigured() && !authStateRegistered) {
            authStateRegistered = true
            runCatching {
                Firebase.auth.addAuthStateListener {
                    refreshFromCurrentState()
                }
            }
        }
        attemptAutoSignIn(scope)
    }

    fun refreshFromCurrentState() {
        val firebaseUser = if (isFirebaseConfigured()) {
            runCatching { Firebase.auth.currentUser }.getOrNull()
        } else {
            null
        }
        val webSignedIn = hasGoogleWebCookies()
        _state.value = _state.value.copy(
            isSignedIn = firebaseUser != null,
            displayName = firebaseUser?.displayName.orEmpty(),
            email = firebaseUser?.email.orEmpty(),
            photoUrl = firebaseUser?.photoUrl?.toString(),
            isWebSessionSignedIn = webSignedIn
        )
    }

    private fun isFirebaseConfigured(): Boolean {
        return runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false)
    }

    private fun resolveWebClientId(): String {
        return runCatching {
            val resId = appContext.resources.getIdentifier(
                "default_web_client_id",
                "string",
                appContext.packageName
            )
            if (resId != 0) appContext.getString(resId).trim() else ""
        }.getOrDefault("")
    }

    private fun hasGoogleWebCookies(): Boolean {
        return runCatching {
            val cm = CookieManager.getInstance()
            val accountsCookies = cm.getCookie("https://accounts.google.com").orEmpty()
            val googleCookies = cm.getCookie("https://www.google.com").orEmpty()
            val combined = "$accountsCookies;$googleCookies"
            combined.contains("SID=") ||
                combined.contains("SAPISID=") ||
                combined.contains("__Secure-1PSID=") ||
                combined.contains("__Secure-3PSID=")
        }.getOrDefault(false)
    }

    private fun attemptAutoSignIn(scope: CoroutineScope) {
        if (!isFirebaseConfigured()) return
        if (runCatching { Firebase.auth.currentUser != null }.getOrDefault(false)) return
        val clientId = resolveWebClientId()
        if (clientId.isBlank()) return

        val credentialManager = CredentialManager.create(appContext)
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
                val cred = credentialManager.getCredential(appContext, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    Firebase.auth.signInWithCredential(
                        GoogleAuthProvider.getCredential(token, null)
                    ).await()
                    refreshFromCurrentState()
                }
            } catch (_: Exception) {
                // Silent check only; interactive fallback remains visible in header & menu
            }
        }
    }

    fun signInWithGoogle(
        activity: Activity?,
        scope: CoroutineScope,
        onOpenWebSignIn: (String) -> Unit,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val clientId = resolveWebClientId()
        if (!isFirebaseConfigured() || clientId.isBlank() || activity == null) {
            onOpenWebSignIn(GOOGLE_SIGNIN_WEB_URL)
            return
        }

        val credentialManager = CredentialManager.create(activity)
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        _state.value = _state.value.copy(isLoading = true)
        scope.launch {
            try {
                val cred = credentialManager.getCredential(activity, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                    Firebase.auth.signInWithCredential(
                        GoogleAuthProvider.getCredential(googleCred.idToken, null)
                    ).await()
                    refreshFromCurrentState()
                    _state.value = _state.value.copy(isLoading = false)
                    val who = googleCred.displayName ?: googleCred.id
                    onSuccess("Signed in as $who")
                } else {
                    _state.value = _state.value.copy(isLoading = false)
                    onError("Unexpected Google credential response")
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
                _state.value = _state.value.copy(isLoading = false)
            } catch (e: Exception) {
                Log.e(TAG, "Native Google Sign-In failed; opening web sign-in fallback", e)
                _state.value = _state.value.copy(isLoading = false)
                onOpenWebSignIn(GOOGLE_SIGNIN_WEB_URL)
            }
        }
    }

    fun signOut(
        scope: CoroutineScope,
        onComplete: () -> Unit
    ) {
        val credentialManager = CredentialManager.create(appContext)
        _state.value = _state.value.copy(isLoading = true)
        scope.launch {
            withContext(NonCancellable) {
                try {
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to clear credential state: ${e.message}")
                } finally {
                    if (isFirebaseConfigured()) {
                        runCatching { Firebase.auth.signOut() }
                    }
                    withContext(Dispatchers.Main) {
                        clearGoogleWebCookies()
                        refreshFromCurrentState()
                        _state.value = _state.value.copy(isLoading = false)
                        onComplete()
                    }
                }
            }
        }
    }

    private fun clearGoogleWebCookies() {
        runCatching {
            val cm = CookieManager.getInstance()
            val domains = listOf("https://accounts.google.com", "https://www.google.com", "https://.google.com")
            for (domain in domains) {
                val cookies = cm.getCookie(domain)?.split(";") ?: continue
                for (cookie in cookies) {
                    val name = cookie.substringBefore("=").trim()
                    if (name.isNotEmpty()) {
                        cm.setCookie(domain, "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/")
                    }
                }
            }
            cm.flush()
        }
    }
}
