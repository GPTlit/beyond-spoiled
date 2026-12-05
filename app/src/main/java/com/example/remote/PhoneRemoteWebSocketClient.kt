package com.example.remote

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class PhoneRemoteWebSocketClient(
    private val devicesStore: PairedDevicesStore,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build(),
    private val onAudioFrameReceived: (ByteArray) -> Unit = {},
    private val onAudioStreamStopped: () -> Unit = {},
    private val onTvAudioStateUpdated: (active: Boolean, muteTv: Boolean) -> Unit = { _, _ -> }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connectionState = MutableStateFlow<RemoteConnectionState>(RemoteConnectionState.Idle)
    val connectionState: StateFlow<RemoteConnectionState> = _connectionState.asStateFlow()

    private val _tvState = MutableStateFlow(TvRemoteState())
    val tvState: StateFlow<TvRemoteState> = _tvState.asStateFlow()

    @Volatile
    private var activeWebSocket: WebSocket? = null

    @Volatile
    private var activeTarget: ConnectionTarget? = null

    @Volatile
    private var userRequestedDisconnect = false

    private var reconnectJob: Job? = null
    private val isSocketOpen = AtomicBoolean(false)

    // 60 FPS touchpad coalescing (~16ms window)
    private val moveLock = Any()
    private var pendingMoveDx = 0f
    private var pendingMoveDy = 0f
    private var moveFlushScheduled = false

    private val scrollLock = Any()
    private var pendingScrollDx = 0f
    private var pendingScrollDy = 0f
    private var scrollFlushScheduled = false

    private data class ConnectionTarget(
        val host: String,
        val port: Int,
        val tvId: String,
        val tvName: String,
        val pairingCode: String?,
        val authToken: String?
    )

    fun connectWithPairInvite(invite: RemoteQrPayload.PairInvite) {
        val target = ConnectionTarget(
            host = invite.host,
            port = invite.port,
            tvId = invite.tvId,
            tvName = invite.tvName,
            pairingCode = invite.pairingCode,
            authToken = devicesStore.getSavedTvs().firstOrNull { it.tvId == invite.tvId }?.authToken
        )
        startConnection(target, attempt = 0)
    }

    fun connectToSavedTv(device: SavedTvDevice) {
        val target = ConnectionTarget(
            host = device.host,
            port = device.port,
            tvId = device.tvId,
            tvName = device.tvName,
            pairingCode = null,
            authToken = device.authToken
        )
        startConnection(target, attempt = 0)
    }

    fun connectManual(host: String, port: Int, pairingCode: String, tvName: String = "Beyond TV") {
        val saved = devicesStore.getSavedTvs().firstOrNull { it.host == host && it.port == port }
        val target = ConnectionTarget(
            host = host.trim(),
            port = port,
            tvId = saved?.tvId ?: "manual_${host.trim()}_$port",
            tvName = tvName,
            pairingCode = pairingCode.trim().takeIf { it.isNotBlank() },
            authToken = saved?.authToken
        )
        startConnection(target, attempt = 0)
    }

    fun disconnect() {
        userRequestedDisconnect = true
        reconnectJob?.cancel()
        reconnectJob = null
        activeTarget = null
        isSocketOpen.set(false)
        onAudioStreamStopped()
        runCatching { activeWebSocket?.close(1000, "User disconnected") }
        activeWebSocket = null
        _connectionState.value = RemoteConnectionState.Disconnected("Disconnected")
    }

    fun sendCommand(command: RemoteCommand) {
        when (command) {
            is RemoteCommand.TouchMove -> {
                enqueueThrottledTouchMove(command.dx, command.dy)
                return
            }
            is RemoteCommand.TwoFingerScroll -> {
                enqueueThrottledTwoFingerScroll(command)
                return
            }
            else -> {
                val socket = activeWebSocket ?: return
                socket.send(command.toWireJson().toString())
            }
        }
    }

    private fun enqueueThrottledTouchMove(dx: Float, dy: Float) {
        synchronized(moveLock) {
            pendingMoveDx += dx
            pendingMoveDy += dy
            if (moveFlushScheduled) return
            moveFlushScheduled = true
        }
        scope.launch {
            delay(16L) // ~60 FPS coalescing
            val (flushDx, flushDy) = synchronized(moveLock) {
                val out = pendingMoveDx to pendingMoveDy
                pendingMoveDx = 0f
                pendingMoveDy = 0f
                moveFlushScheduled = false
                out
            }
            if (flushDx != 0f || flushDy != 0f) {
                activeWebSocket?.send(RemoteCommand.TouchMove(flushDx, flushDy).toWireJson().toString())
            }
        }
    }

    private fun enqueueThrottledTwoFingerScroll(cmd: RemoteCommand.TwoFingerScroll) {
        if (cmd.phase == "start" || cmd.phase == "end") {
            val (pendingDx, pendingDy) = synchronized(scrollLock) {
                val out = pendingScrollDx to pendingScrollDy
                pendingScrollDx = 0f
                pendingScrollDy = 0f
                scrollFlushScheduled = false
                out
            }
            if (cmd.phase == "end" && (pendingDx != 0f || pendingDy != 0f)) {
                activeWebSocket?.send(RemoteCommand.TwoFingerScroll(pendingDx, pendingDy, "move").toWireJson().toString())
            }
            activeWebSocket?.send(cmd.toWireJson().toString())
            return
        }

        synchronized(scrollLock) {
            pendingScrollDx += cmd.dx
            pendingScrollDy += cmd.dy
            if (scrollFlushScheduled) return
            scrollFlushScheduled = true
        }
        scope.launch {
            delay(16L)
            val (flushDx, flushDy) = synchronized(scrollLock) {
                val out = pendingScrollDx to pendingScrollDy
                pendingScrollDx = 0f
                pendingScrollDy = 0f
                scrollFlushScheduled = false
                out
            }
            if (flushDx != 0f || flushDy != 0f) {
                activeWebSocket?.send(RemoteCommand.TwoFingerScroll(flushDx, flushDy, "move").toWireJson().toString())
            }
        }
    }

    private fun startConnection(target: ConnectionTarget, attempt: Int) {
        userRequestedDisconnect = false
        reconnectJob?.cancel()
        activeTarget = target
        isSocketOpen.set(false)
        runCatching { activeWebSocket?.cancel() }
        activeWebSocket = null

        _connectionState.value = if (attempt == 0) {
            RemoteConnectionState.Connecting(target.tvName)
        } else {
            RemoteConnectionState.Reconnecting(target.tvName, attempt)
        }

        val url = "ws://${target.host}:${target.port}/remote"
        val request = Request.Builder().url(url).build()

        activeWebSocket = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    isSocketOpen.set(true)
                    val hello = JSONObject().apply {
                        put("type", "pair_hello")
                        put("clientId", devicesStore.getOrCreatePhoneClientId())
                        put("clientName", devicesStore.getPhoneDeviceName())
                        if (!target.pairingCode.isNullOrBlank()) {
                            put("pairingCode", target.pairingCode)
                        }
                        if (!target.authToken.isNullOrBlank()) {
                            put("authToken", target.authToken)
                        }
                    }
                    webSocket.send(hello.toString())
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val json = runCatching { JSONObject(text) }.getOrNull() ?: return
                    when (json.optString("type")) {
                        "pair_ack" -> {
                            val accepted = json.optBoolean("accepted", false)
                            if (accepted) {
                                val token = json.optString("authToken", target.authToken.orEmpty())
                                val tvId = json.optString("tvId", target.tvId).ifBlank { target.tvId }
                                val tvName = json.optString("tvName", target.tvName).ifBlank { target.tvName }
                                val updatedTarget = target.copy(
                                    tvId = tvId,
                                    tvName = tvName,
                                    pairingCode = null,
                                    authToken = token
                                )
                                activeTarget = updatedTarget
                                if (token.isNotBlank()) {
                                    devicesStore.saveOrUpdateTv(
                                        SavedTvDevice(
                                            tvId = tvId,
                                            tvName = tvName,
                                            host = target.host,
                                            port = target.port,
                                            authToken = token,
                                            lastConnectedMs = System.currentTimeMillis()
                                        )
                                    )
                                }
                                _connectionState.value = RemoteConnectionState.Connected(
                                    tvId = tvId,
                                    tvName = tvName,
                                    host = target.host,
                                    port = target.port
                                )
                            } else {
                                val reason = json.optString("reason", "Pairing rejected by TV")
                                userRequestedDisconnect = true
                                _connectionState.value = RemoteConnectionState.Error(reason)
                                webSocket.close(1008, reason)
                            }
                        }

                        "tv_state" -> {
                            val stateObj = json.optJSONObject("state") ?: return
                            val parsedState = TvRemoteState.fromJson(stateObj)
                            _tvState.value = parsedState
                            onTvAudioStateUpdated(
                                parsedState.audioToPhoneActive,
                                parsedState.muteTvSpeakersForAudioBridge
                            )
                        }
                    }
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    onAudioFrameReceived(bytes.toByteArray())
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    isSocketOpen.set(false)
                    onAudioStreamStopped()
                    webSocket.close(1000, null)
                    handleSocketDropped(reason.ifBlank { "TV connection closed" }, attempt)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    isSocketOpen.set(false)
                    onAudioStreamStopped()
                    handleSocketDropped(t.message ?: "Unable to reach TV over Wi-Fi", attempt)
                }
            }
        )
    }

    private fun handleSocketDropped(reason: String, previousAttempt: Int) {
        if (userRequestedDisconnect) return
        val currentTarget = activeTarget ?: return
        // Only auto-reconnect if we have a saved authToken or initial handshake is retrying cleanly
        if (previousAttempt < MAX_RECONNECT_ATTEMPTS && !currentTarget.authToken.isNullOrBlank()) {
            val nextAttempt = previousAttempt + 1
            val backoffMs = (1_000L * (1 shl (nextAttempt - 1))).coerceAtMost(8_000L)
            _connectionState.value = RemoteConnectionState.Reconnecting(currentTarget.tvName, nextAttempt)
            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                delay(backoffMs)
                if (!userRequestedDisconnect && activeTarget != null) {
                    startConnection(currentTarget, nextAttempt)
                }
            }
        } else {
            _connectionState.value = if (currentTarget.authToken.isNullOrBlank()) {
                RemoteConnectionState.Error(reason)
            } else {
                RemoteConnectionState.Disconnected(reason)
            }
        }
    }

    companion object {
        private const val MAX_RECONNECT_ATTEMPTS = 4
    }
}
