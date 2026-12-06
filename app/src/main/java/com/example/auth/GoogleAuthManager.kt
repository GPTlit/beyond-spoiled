package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun resolveFirebaseAuth(context: Context): FirebaseAuth? {
    return try {
        if (FirebaseApp.getApps(context).isNotEmpty()) {
            Firebase.auth
        } else {
            null
        }
    } catch (_: Throwable) {
        null
    }
}

class GoogleAuthManager(
    private val context: Context,
    private val auth: FirebaseAuth? = resolveFirebaseAuth(context)
) {
    private val credentialManager by lazy { CredentialManager.create(context) }

    val currentUser: FirebaseUser?
        get() = try {
            auth?.currentUser
        } catch (_: Throwable) {
            null
        }

    fun observeAuthState(onChange: (FirebaseUser?) -> Unit): () -> Unit {
        val firebaseAuth = auth ?: return {}
        val listener = FirebaseAuth.AuthStateListener { state ->
            onChange(state.currentUser)
        }
        firebaseAuth.addAuthStateListener(listener)
        return { firebaseAuth.removeAuthStateListener(listener) }
    }

    private fun resolveWebClientId(): String? {
        return try {
            context.getString(com.example.R.string.default_web_client_id).takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun attemptAutoSignIn(): FirebaseUser? {
        val firebaseAuth = auth ?: return null
        if (firebaseAuth.currentUser != null) return firebaseAuth.currentUser
        val activityContext = context.findActivity() ?: context
        return try {
            val clientId = resolveWebClientId() ?: return null
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(clientId)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val result = credentialManager.getCredential(activityContext, request)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val authResult = firebaseAuth.signInWithCredential(
                    GoogleAuthProvider.getCredential(idToken, null)
                ).await()
                authResult.user
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun isHuaweiOrMissingGms(): Pair<Boolean, Boolean> {
        val mfr = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        val isHuawei = mfr.contains("huawei") || brand.contains("huawei") || mfr.contains("honor") || brand.contains("honor")
        val gmsMissing = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS
        }.getOrDefault(false)
        return isHuawei to gmsMissing
    }

    suspend fun signInWithGoogle(): Result<FirebaseUser> {
        val firebaseAuth = auth
            ?: return Result.failure(
                IllegalStateException("Firebase is not initialized. Please rebuild the app with google-services.json.")
            )

        val (isHuawei, gmsMissing) = isHuaweiOrMissingGms()
        if (gmsMissing) {
            val hint = if (isHuawei) {
                "Google Play Services is missing on this Huawei device (HMS-only). Install GMS/microG on compatible Huawei models, or use a GMS Android phone."
            } else {
                "Google Play Services is unavailable or outdated on this device. Update Google Play Services to sign in with Google."
            }
            return Result.failure(IllegalStateException(hint))
        }

        val activityContext = context.findActivity() ?: context

        return try {
            val serverClientId = resolveWebClientId()
                ?: return Result.failure(
                    IllegalStateException("Firebase is not initialized. Please rebuild the app with google-services.json.")
                )
            val googleIdOption = GetSignInWithGoogleOption.Builder(serverClientId)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val result: GetCredentialResponse = credentialManager.getCredential(
                request = request,
                context = activityContext
            )

            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val idToken = googleIdTokenCredential.idToken

                val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
                val authResult = firebaseAuth.signInWithCredential(firebaseCredential).await()
                val user = authResult.user

                if (user != null) {
                    Result.success(user)
                } else {
                    Result.failure(Exception("Failed to sign in with Firebase user."))
                }
            } else {
                Result.failure(Exception("Unexpected credential type: ${credential.type}"))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled or dismissed: ${e.message}", e)
            Result.failure(Exception("Sign-in cancelled. Please choose a Google account to continue."))
        } catch (e: NoCredentialException) {
            Log.w("Auth", "No Google account available on device: ${e.message}", e)
            val msg = if (isHuawei) {
                "Huawei devices without official Google Mobile Services cannot use Google Credential Manager unless GMS/microG is configured. You can also sign in on a GMS phone."
            } else {
                "No Google account found on this device. Add a Google account in device Settings first."
            }
            Result.failure(Exception(msg))
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            val errMsg = if (isHuawei && (e.message?.contains("provider", ignoreCase = true) == true || e.message?.contains("GMS", ignoreCase = true) == true)) {
                "Google Sign-In requires Google Mobile Services (not built into newer Huawei HMS phones)."
            } else {
                e.message ?: "Google Sign-In failed"
            }
            Result.failure(Exception(errMsg, e))
        }
    }

    suspend fun acquireFreshGoogleIdToken(): String? {
        val activityContext = context.findActivity() ?: context
        val serverClientId = resolveWebClientId() ?: return null

        // First try authorized account auto-select silently
        val silentToken = runCatching {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(serverClientId)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val response = credentialManager.getCredential(activityContext, request)
            val cred = response.credential
            if (cred is CustomCredential &&
                cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                GoogleIdTokenCredential.createFrom(cred.data).idToken
            } else {
                null
            }
        }.getOrNull()
        if (!silentToken.isNullOrBlank()) return silentToken

        // Fallback to explicit Google account picker if user needs to confirm account
        return runCatching {
            val option = GetSignInWithGoogleOption.Builder(serverClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()
            val response = credentialManager.getCredential(activityContext, request)
            val cred = response.credential
            if (cred is CustomCredential &&
                cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                GoogleIdTokenCredential.createFrom(cred.data).idToken
            } else {
                null
            }
        }.getOrNull()
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                try {
                    auth?.signOut()
                } catch (_: Throwable) {
                }
            }
        }
    }
}
