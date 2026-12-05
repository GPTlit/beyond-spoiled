package com.example.remote

import android.content.Context
import com.example.R
import com.example.auth.GoogleAuthManager
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.KeyPair
import java.util.concurrent.TimeUnit

sealed interface TvQrAuthStatus {
    data object Idle : TvQrAuthStatus
    data class WaitingForPhoneScan(
        val sessionId: String,
        val qrUri: String,
        val expiresAtMs: Long
    ) : TvQrAuthStatus
    data object Authenticating : TvQrAuthStatus
    data class Approved(val accountDisplay: String) : TvQrAuthStatus
    data class Rejected(val reason: String) : TvQrAuthStatus
    data class Error(val message: String) : TvQrAuthStatus
}

class TvAuthHandoffManager(
    private val context: Context,
    private val devicesStore: PairedDevicesStore
) {
    private val _tvAuthStatus = MutableStateFlow<TvQrAuthStatus>(TvQrAuthStatus.Idle)
    val tvAuthStatus: StateFlow<TvQrAuthStatus> = _tvAuthStatus.asStateFlow()

    private data class ActiveTvAuthSession(
        val sessionId: String,
        val challenge: String,
        val ecdhKeyPair: KeyPair,
        val expiresAtMs: Long,
        var consumed: Boolean = false
    )

    @Volatile
    private var activeSession: ActiveTvAuthSession? = null

    fun createSignInQrSession(
        host: String,
        port: Int,
        ttlMs: Long = AUTH_SESSION_TTL_MS
    ): RemoteQrPayload.AuthSignInRequest {
        val sid = RemoteCrypto.generateOpaqueId(12)
        val chal = RemoteCrypto.generateOpaqueId(16)
        val keyPair = RemoteCrypto.generateEcdhKeyPair()
        val exp = System.currentTimeMillis() + ttlMs
        activeSession = ActiveTvAuthSession(
            sessionId = sid,
            challenge = chal,
            ecdhKeyPair = keyPair,
            expiresAtMs = exp,
            consumed = false
        )
        val request = RemoteQrPayload.AuthSignInRequest(
            version = RemoteQrPayload.PROTOCOL_VERSION,
            sessionId = sid,
            challenge = chal,
            tvId = devicesStore.getOrCreateTvId(),
            tvName = devicesStore.getTvDeviceName(),
            host = host,
            port = port,
            tvEcdhPublicKey = RemoteCrypto.encodePublicKey(keyPair.public),
            expiresAtMs = exp
        )
        _tvAuthStatus.value = TvQrAuthStatus.WaitingForPhoneScan(
            sessionId = sid,
            qrUri = request.toUriString(),
            expiresAtMs = exp
        )
        return request
    }

    fun resetTvAuthSession() {
        activeSession = null
        _tvAuthStatus.value = TvQrAuthStatus.Idle
    }

    @Synchronized
    fun handleIncomingRejection(sessionId: String, challenge: String) {
        val sess = activeSession ?: return
        if (sess.sessionId == sessionId && RemoteCrypto.constantTimeEquals(sess.challenge, challenge)) {
            sess.consumed = true
            _tvAuthStatus.value = TvQrAuthStatus.Rejected("Sign-in request was rejected on phone.")
        }
    }

    fun handleIncomingApproval(
        packet: AuthApprovalPacket,
        onSignInSuccess: suspend (FirebaseUser) -> Unit
    ): Pair<Boolean, String> {
        val sess = synchronized(this) {
            val current = activeSession
                ?: return false to "No active sign-in QR session on TV"
            if (current.consumed) {
                return false to "Sign-in QR code has already been used"
            }
            if (System.currentTimeMillis() > current.expiresAtMs) {
                current.consumed = true
                _tvAuthStatus.value = TvQrAuthStatus.Error("Sign-in QR code expired")
                return false to "Sign-in QR code expired"
            }
            if (current.sessionId != packet.sessionId ||
                !RemoteCrypto.constantTimeEquals(current.challenge, packet.challenge)
            ) {
                return false to "Invalid sign-in session challenge"
            }
            current.consumed = true
            current
        }

        val idToken = runCatching {
            val phonePub = RemoteCrypto.decodePublicKey(packet.phoneEcdhPublicKey)
            val aesKey = RemoteCrypto.deriveSessionAesKey(
                ownPrivateKey = sess.ecdhKeyPair.private,
                peerPublicKey = phonePub,
                sessionContext = "${sess.sessionId}:${sess.challenge}"
            )
            val aad = "${sess.sessionId}|${sess.challenge}".toByteArray(Charsets.UTF_8)
            val plainBytes = RemoteCrypto.decryptAesGcm(aesKey, packet.iv, packet.ciphertext, aad)
            JSONObject(String(plainBytes, Charsets.UTF_8)).optString("idToken", "")
        }.getOrElse { err ->
            _tvAuthStatus.value = TvQrAuthStatus.Error("Encrypted credential verification failed")
            return false to (err.message ?: "Decryption failed")
        }

        if (idToken.isBlank()) {
            _tvAuthStatus.value = TvQrAuthStatus.Error("Missing Google credential token")
            return false to "Missing Google credential token"
        }

        _tvAuthStatus.value = TvQrAuthStatus.Authenticating
        return runCatching {
            val auth = if (FirebaseApp.getApps(context).isNotEmpty()) {
                Firebase.auth
            } else {
                null
            }
            if (auth == null) {
                _tvAuthStatus.value = TvQrAuthStatus.Error("Firebase Auth not configured")
                return false to "Firebase Auth not configured"
            }
            val result = com.google.android.gms.tasks.Tasks.await(
                auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null))
            )
            val signedInUser = result.user
            if (signedInUser != null) {
                val label = signedInUser.displayName?.takeIf { it.isNotBlank() }
                    ?: signedInUser.email
                    ?: packet.displayName.ifBlank { "Beyond Member" }
                kotlinx.coroutines.runBlocking {
                    onSignInSuccess(signedInUser)
                }
                _tvAuthStatus.value = TvQrAuthStatus.Approved(label)
                true to "Signed in on TV as $label"
            } else {
                _tvAuthStatus.value = TvQrAuthStatus.Error("TV sign-in returned no user")
                false to "No Firebase user returned"
            }
        }.getOrElse { err ->
            _tvAuthStatus.value = TvQrAuthStatus.Error(err.message ?: "TV sign-in failed")
            false to (err.message ?: "TV sign-in failed")
        }
    }

    /**
     * Phone-side: obtains a fresh Google ID Token via CredentialManager, encrypts it with ECDH + AES-GCM
     * bound to the single-use QR challenge, sends approval to TV, and records linked TV in owner Firestore.
     */
    suspend fun approveFromPhone(
        activityContext: Context,
        request: RemoteQrPayload.AuthSignInRequest,
        currentUser: FirebaseUser?
    ): Result<String> = withContext(Dispatchers.IO) {
        if (System.currentTimeMillis() > request.expiresAtMs) {
            return@withContext Result.failure(IllegalStateException("This sign-in QR code has expired. Generate a new one on TV."))
        }
        val user = currentUser
            ?: return@withContext Result.failure(IllegalStateException("Sign in with Google on this phone first."))

        val idToken = obtainGoogleIdTokenForHandoff(activityContext)
            ?: return@withContext Result.failure(IllegalStateException("Unable to verify Google account credential on this device."))

        val phoneKeyPair = RemoteCrypto.generateEcdhKeyPair()
        val tvPub = runCatching { RemoteCrypto.decodePublicKey(request.tvEcdhPublicKey) }.getOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid TV key in QR code."))

        val aesKey = RemoteCrypto.deriveSessionAesKey(
            ownPrivateKey = phoneKeyPair.private,
            peerPublicKey = tvPub,
            sessionContext = "${request.sessionId}:${request.challenge}"
        )
        val payloadJson = JSONObject().apply {
            put("idToken", idToken)
            put("uid", user.uid)
        }.toString().toByteArray(Charsets.UTF_8)
        val aad = "${request.sessionId}|${request.challenge}".toByteArray(Charsets.UTF_8)
        val (iv, ciphertext) = RemoteCrypto.encryptAesGcm(aesKey, payloadJson, aad)

        val message = JSONObject().apply {
            put("type", "auth_approve")
            put("sid", request.sessionId)
            put("chal", request.challenge)
            put("phonePubKey", RemoteCrypto.encodePublicKey(phoneKeyPair.public))
            put("iv", iv)
            put("ciphertext", ciphertext)
            put("uid", user.uid)
            put("displayName", user.displayName.orEmpty())
            put("email", user.email.orEmpty())
        }

        val ackResult = sendOneShotAuthMessage(request.host, request.port, message)
        if (ackResult.isSuccess) {
            recordLinkedTvInFirestore(user, request)
        }
        ackResult
    }

    suspend fun rejectFromPhone(request: RemoteQrPayload.AuthSignInRequest): Result<String> =
        withContext(Dispatchers.IO) {
            val message = JSONObject().apply {
                put("type", "auth_reject")
                put("sid", request.sessionId)
                put("chal", request.challenge)
            }
            sendOneShotAuthMessage(request.host, request.port, message)
        }

    private suspend fun obtainGoogleIdTokenForHandoff(activityContext: Context): String? {
        val manager = GoogleAuthManager(activityContext)
        return manager.acquireFreshGoogleIdToken()
    }

    private suspend fun sendOneShotAuthMessage(
        host: String,
        port: Int,
        payload: JSONObject
    ): Result<String> {
        val deferred = CompletableDeferred<Result<String>>()
        val client = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder().url("ws://$host:$port/remote").build()
        val ws = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(payload.toString())
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val json = runCatching { JSONObject(text) }.getOrNull() ?: return
                    if (json.optString("type") == "auth_ack") {
                        val accepted = json.optBoolean("accepted", false)
                        val msg = json.optString("message", if (accepted) "Approved" else "Rejected")
                        if (!deferred.isCompleted) {
                            deferred.complete(
                                if (accepted) Result.success(msg)
                                else Result.failure(IllegalStateException(msg))
                            )
                        }
                        webSocket.close(1000, "Done")
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (!deferred.isCompleted) {
                        deferred.complete(
                            Result.failure(IllegalStateException(t.message ?: "Could not reach TV over Wi-Fi"))
                        )
                    }
                }
            }
        )

        return withTimeoutOrNull(12_000L) {
            deferred.await()
        } ?: run {
            ws.cancel()
            Result.failure(IllegalStateException("Timed out waiting for TV response"))
        }
    }

    private suspend fun recordLinkedTvInFirestore(
        user: FirebaseUser,
        request: RemoteQrPayload.AuthSignInRequest
    ) {
        runCatching {
            val dbId = context.getString(R.string.firestore_database_id)
            if (dbId.isBlank() || FirebaseApp.getApps(context).isEmpty()) return
            val db = FirebaseFirestore.getInstance(dbId)
            val safeTvId = request.tvId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128).ifBlank { "tv_device" }
            db.collection("users")
                .document(user.uid)
                .collection("linked_tvs")
                .document(safeTvId)
                .set(
                    mapOf(
                        "ownerId" to user.uid,
                        "tvId" to safeTvId,
                        "tvName" to request.tvName.take(80),
                        "approvedViaQr" to true,
                        "lastApprovedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
        }
    }

    companion object {
        const val AUTH_SESSION_TTL_MS = 3 * 60_000L
    }
}
