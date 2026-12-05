package com.example.remote

import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class ActivePairInvite(
    val pairingCode: String,
    val expiresAtMs: Long,
    val used: Boolean = false
)

data class AuthApprovalPacket(
    val sessionId: String,
    val challenge: String,
    val phoneEcdhPublicKey: String,
    val iv: String,
    val ciphertext: String,
    val uid: String,
    val displayName: String,
    val email: String,
    val handle: String
)

class TvRemoteWebSocketServer(
    private val devicesStore: PairedDevicesStore,
    private val onCommandReceived: (RemoteCommand) -> Unit,
    private val onAuthApprovalReceived: (AuthApprovalPacket) -> Pair<Boolean, String>,
    private val onAuthRejectedReceived: (sessionId: String, challenge: String) -> Unit,
    private val onAudioSubscribersChanged: (Boolean) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)

    @Volatile
    private var serverSocket: ServerSocket? = null

    private class ClientSession(
        val socket: Socket,
        val output: OutputStream,
        @Volatile var authenticatedClientId: String? = null,
        @Volatile var authenticatedClientName: String? = null,
        @Volatile var audioStreamSubscribed: Boolean = false
    ) {
        val writeLock = Any()
    }

    private val sessions = ConcurrentHashMap<String, ClientSession>()

    private val _listeningPort = MutableStateFlow(0)
    val listeningPort: StateFlow<Int> = _listeningPort.asStateFlow()

    private val _localIpAddress = MutableStateFlow("127.0.0.1")
    val localIpAddress: StateFlow<String> = _localIpAddress.asStateFlow()

    private val _activeInvite = MutableStateFlow<ActivePairInvite?>(null)
    val activeInvite: StateFlow<ActivePairInvite?> = _activeInvite.asStateFlow()

    private val _authorizedClients = MutableStateFlow<List<AuthorizedRemoteClient>>(emptyList())
    val authorizedClients: StateFlow<List<AuthorizedRemoteClient>> = _authorizedClients.asStateFlow()

    private val _connectedCount = MutableStateFlow(0)
    val connectedCount: StateFlow<Int> = _connectedCount.asStateFlow()

    private val _serverEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val serverEvents: SharedFlow<String> = _serverEvents.asSharedFlow()

    @Volatile
    private var latestState: TvRemoteState = TvRemoteState(
        tvId = devicesStore.getOrCreateTvId(),
        tvName = devicesStore.getTvDeviceName()
    )

    fun start(bindAddress: InetAddress? = null, requestedPort: Int = 0): Int {
        if (running.get() && _listeningPort.value > 0) {
            refreshNetworkAddress()
            return _listeningPort.value
        }
        val socket = if (bindAddress != null) {
            ServerSocket(requestedPort, 16, bindAddress)
        } else {
            ServerSocket(requestedPort, 16)
        }
        serverSocket = socket
        running.set(true)
        _listeningPort.value = socket.localPort
        refreshNetworkAddress()
        if (_activeInvite.value == null) {
            regeneratePairingInvite()
        }
        refreshAuthorizedClientsList()

        scope.launch {
            while (running.get()) {
                val clientSocket = runCatching { socket.accept() }.getOrNull() ?: break
                scope.launch {
                    handleClientConnection(clientSocket)
                }
            }
        }
        return socket.localPort
    }

    fun stop() {
        running.set(false)
        _listeningPort.value = 0
        runCatching { serverSocket?.close() }
        serverSocket = null
        sessions.values.forEach { session ->
            runCatching { session.socket.close() }
        }
        sessions.clear()
        _connectedCount.value = 0
    }

    fun refreshNetworkAddress(): String {
        val ip = resolveLocalSiteIpv4() ?: "127.0.0.1"
        _localIpAddress.value = ip
        return ip
    }

    @Synchronized
    fun regeneratePairingInvite(ttlMs: Long = DEFAULT_PAIR_TTL_MS): ActivePairInvite {
        refreshNetworkAddress()
        val invite = ActivePairInvite(
            pairingCode = RemoteCrypto.generatePairingCode(8),
            expiresAtMs = System.currentTimeMillis() + ttlMs,
            used = false
        )
        _activeInvite.value = invite
        return invite
    }

    fun currentPairQrPayload(ttlMs: Long = DEFAULT_PAIR_TTL_MS): RemoteQrPayload.PairInvite {
        val now = System.currentTimeMillis()
        val existing = _activeInvite.value
        val invite = if (existing == null || existing.used || now > existing.expiresAtMs - 15_000L) {
            regeneratePairingInvite(ttlMs)
        } else {
            refreshNetworkAddress()
            existing
        }
        return RemoteQrPayload.PairInvite(
            version = RemoteQrPayload.PROTOCOL_VERSION,
            host = _localIpAddress.value,
            port = _listeningPort.value,
            tvId = devicesStore.getOrCreateTvId(),
            tvName = devicesStore.getTvDeviceName(),
            pairingCode = invite.pairingCode,
            expiresAtMs = invite.expiresAtMs
        )
    }

    fun updateTvState(state: TvRemoteState) {
        val merged = state.copy(
            tvId = devicesStore.getOrCreateTvId(),
            tvName = devicesStore.getTvDeviceName(),
            connectedClientsCount = _connectedCount.value,
            timestampMs = System.currentTimeMillis()
        )
        latestState = merged
        broadcastState(merged)
    }

    fun revokeClient(clientId: String) {
        devicesStore.revokeAuthorizedClient(clientId)
        sessions.entries
            .filter { it.value.authenticatedClientId == clientId }
            .forEach { (key, sess) ->
                sessions.remove(key)
                runCatching {
                    sendTextFrame(sess, JSONObject().apply {
                        put("type", "pair_ack")
                        put("accepted", false)
                        put("reason", "Device access revoked on TV")
                    }.toString())
                    sendCloseFrame(sess)
                    sess.socket.close()
                }
            }
        refreshAuthorizedClientsList()
    }

    fun hasAudioSubscribers(): Boolean =
        sessions.values.any { it.authenticatedClientId != null && it.audioStreamSubscribed }

    fun setAllAuthenticatedAudioSubscribed(enabled: Boolean): Int {
        var count = 0
        sessions.values.forEach { session ->
            if (session.authenticatedClientId != null) {
                session.audioStreamSubscribed = enabled
                count++
            }
        }
        onAudioSubscribersChanged(hasAudioSubscribers())
        return count
    }

    fun broadcastAudioFrame(frameBytes: ByteArray) {
        if (!running.get() || frameBytes.isEmpty()) return
        sessions.values.forEach { session ->
            if (session.authenticatedClientId != null && session.audioStreamSubscribed) {
                sendBinaryFrame(session, frameBytes)
            }
        }
    }

    private fun refreshAuthorizedClientsList() {
        val onlineIds = sessions.values.mapNotNull { it.authenticatedClientId }.toSet()
        _connectedCount.value = onlineIds.size
        _authorizedClients.value = devicesStore.getAuthorizedClients().map {
            it.copy(isCurrentlyOnline = it.clientId in onlineIds)
        }
        onAudioSubscribersChanged(hasAudioSubscribers())
    }

    private fun broadcastState(state: TvRemoteState) {
        val frameJson = JSONObject().apply {
            put("type", "tv_state")
            put("state", state.toJson())
        }.toString()
        sessions.values.forEach { session ->
            if (session.authenticatedClientId != null) {
                scope.launch {
                    sendTextFrame(session, frameJson)
                }
            }
        }
    }

    private fun handleClientConnection(socket: Socket) {
        val sessionKey = RemoteCrypto.generateOpaqueId(8)
        runCatching {
            socket.tcpNoDelay = true
            socket.soTimeout = 0
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()
            if (!performWebSocketHandshake(input, output)) {
                socket.close()
                return
            }

            val session = ClientSession(socket = socket, output = output)
            sessions[sessionKey] = session
            val dataIn = DataInputStream(input)
            var fragmentedText = ByteArrayOutputStream()
            var expectingContinuation = false

            while (running.get() && !socket.isClosed) {
                val b0 = try {
                    dataIn.readUnsignedByte()
                } catch (_: EOFException) {
                    break
                }
                val b1 = dataIn.readUnsignedByte()
                val fin = (b0 and 0x80) != 0
                val opcode = b0 and 0x0F
                val masked = (b1 and 0x80) != 0
                val len7 = b1 and 0x7F
                val payloadLen = when (len7) {
                    126 -> dataIn.readUnsignedShort().toLong()
                    127 -> dataIn.readLong()
                    else -> len7.toLong()
                }
                if (payloadLen < 0L || payloadLen > MAX_FRAME_BYTES) {
                    sendCloseFrame(session)
                    break
                }
                val maskKey = if (masked) {
                    ByteArray(4).also { dataIn.readFully(it) }
                } else {
                    null
                }
                val payload = ByteArray(payloadLen.toInt())
                dataIn.readFully(payload)
                if (maskKey != null) {
                    for (i in payload.indices) {
                        payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                    }
                }

                when (opcode) {
                    0x8 -> { // Close
                        sendCloseFrame(session)
                        break
                    }
                    0x9 -> { // Ping
                        sendPongFrame(session, payload)
                    }
                    0xA -> Unit // Pong
                    0x1 -> { // Text frame
                        if (fin && !expectingContinuation) {
                            handleIncomingText(session, String(payload, Charsets.UTF_8))
                        } else {
                            fragmentedText.reset()
                            fragmentedText.write(payload)
                            expectingContinuation = !fin
                            if (fin) {
                                handleIncomingText(
                                    session,
                                    String(fragmentedText.toByteArray(), Charsets.UTF_8)
                                )
                            }
                        }
                    }
                    0x0 -> { // Continuation
                        if (fragmentedText.size() + payload.size > MAX_FRAME_BYTES) {
                            sendCloseFrame(session)
                            break
                        }
                        fragmentedText.write(payload)
                        if (fin) {
                            expectingContinuation = false
                            handleIncomingText(
                                session,
                                String(fragmentedText.toByteArray(), Charsets.UTF_8)
                            )
                        }
                    }
                }
            }
        }
        val removed = sessions.remove(sessionKey)
        if (removed?.authenticatedClientId != null) {
            refreshAuthorizedClientsList()
            broadcastState(latestState.copy(connectedClientsCount = _connectedCount.value))
        }
        runCatching { socket.close() }
    }

    private fun performWebSocketHandshake(input: BufferedInputStream, output: OutputStream): Boolean {
        val headerLines = mutableListOf<String>()
        val lineBuf = ByteArrayOutputStream()
        var totalHeaderBytes = 0
        while (totalHeaderBytes < 8192) {
            val ch = input.read()
            if (ch == -1) return false
            totalHeaderBytes++
            if (ch == '\n'.code) {
                val line = lineBuf.toString("UTF-8").trimEnd('\r')
                lineBuf.reset()
                if (line.isEmpty()) break
                headerLines.add(line)
            } else {
                lineBuf.write(ch)
            }
        }
        val keyLine = headerLines.firstOrNull { it.startsWith("Sec-WebSocket-Key:", ignoreCase = true) }
            ?: return false
        val wsKey = keyLine.substringAfter(':').trim()
        if (wsKey.isBlank()) return false

        val sha1 = MessageDigest.getInstance("SHA-1")
            .digest((wsKey + WS_GUID).toByteArray(Charsets.UTF_8))
        val acceptKey = Base64.encodeToString(sha1, Base64.NO_WRAP)

        val response = buildString {
            append("HTTP/1.1 101 Switching Protocols\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Accept: ").append(acceptKey).append("\r\n\r\n")
        }
        output.write(response.toByteArray(Charsets.US_ASCII))
        output.flush()
        return true
    }

    private fun handleIncomingText(session: ClientSession, rawText: String) {
        val json = runCatching { JSONObject(rawText) }.getOrNull() ?: return
        val type = json.optString("type")
        when (type) {
            "ping" -> {
                sendTextFrame(session, JSONObject().apply { put("type", "pong") }.toString())
                return
            }

            "pair_hello" -> {
                handlePairHello(session, json)
                return
            }

            "auth_approve" -> {
                val packet = AuthApprovalPacket(
                    sessionId = json.optString("sid", "").trim(),
                    challenge = json.optString("chal", "").trim(),
                    phoneEcdhPublicKey = json.optString("phonePubKey", "").trim(),
                    iv = json.optString("iv", "").trim(),
                    ciphertext = json.optString("ciphertext", "").trim(),
                    uid = json.optString("uid", "").trim(),
                    displayName = json.optString("displayName", "").trim(),
                    email = json.optString("email", "").trim(),
                    handle = json.optString("handle", "").trim()
                )
                val (ok, msg) = onAuthApprovalReceived(packet)
                sendTextFrame(
                    session,
                    JSONObject().apply {
                        put("type", "auth_ack")
                        put("sid", packet.sessionId)
                        put("accepted", ok)
                        put("message", msg)
                    }.toString()
                )
                return
            }

            "auth_reject" -> {
                val sid = json.optString("sid", "").trim()
                val chal = json.optString("chal", "").trim()
                onAuthRejectedReceived(sid, chal)
                sendTextFrame(
                    session,
                    JSONObject().apply {
                        put("type", "auth_ack")
                        put("sid", sid)
                        put("accepted", false)
                        put("message", "Sign-in request rejected")
                    }.toString()
                )
                return
            }
        }

        // All remote-control commands require an authenticated pairing session
        if (session.authenticatedClientId == null) {
            sendTextFrame(
                session,
                JSONObject().apply {
                    put("type", "pair_ack")
                    put("accepted", false)
                    put("reason", "Authentication required")
                }.toString()
            )
            return
        }

        val cmd = RemoteCommand.fromWireJson(json) ?: return
        if (cmd is RemoteCommand.SetAudioToPhone) {
            session.audioStreamSubscribed = cmd.enabled
            onAudioSubscribersChanged(hasAudioSubscribers())
        }
        onCommandReceived(cmd)
    }

    @Synchronized
    private fun handlePairHello(session: ClientSession, json: JSONObject) {
        val clientId = json.optString("clientId", "").trim().take(64)
        val clientName = json.optString("clientName", "Beyond Phone").trim().ifBlank { "Beyond Phone" }.take(64)
        val presentedCode = json.optString("pairingCode", "").trim()
        val presentedToken = json.optString("authToken", "").trim()
        val tvId = devicesStore.getOrCreateTvId()
        val tvName = devicesStore.getTvDeviceName()

        if (clientId.isBlank()) {
            sendPairRejection(session, "Missing client identifier")
            return
        }

        // 1. Token reconnect for previously paired phone
        if (presentedToken.isNotBlank()) {
            val verified = devicesStore.verifyClientToken(clientId, presentedToken)
            if (verified != null) {
                session.authenticatedClientId = verified.clientId
                session.authenticatedClientName = clientName
                refreshAuthorizedClientsList()
                sendTextFrame(
                    session,
                    JSONObject().apply {
                        put("type", "pair_ack")
                        put("accepted", true)
                        put("authToken", presentedToken)
                        put("tvId", tvId)
                        put("tvName", tvName)
                    }.toString()
                )
                sendTextFrame(
                    session,
                    JSONObject().apply {
                        put("type", "tv_state")
                        put("state", latestState.copy(connectedClientsCount = _connectedCount.value).toJson())
                    }.toString()
                )
                _serverEvents.tryEmit("$clientName reconnected")
                return
            }
        }

        // 2. Single-use QR pairing code exchange
        val invite = _activeInvite.value
        val now = System.currentTimeMillis()
        if (invite == null || invite.used || now > invite.expiresAtMs) {
            sendPairRejection(session, "Pairing QR expired. Regenerate QR on TV.")
            return
        }
        if (!RemoteCrypto.constantTimeEquals(invite.pairingCode.uppercase(), presentedCode.uppercase())) {
            sendPairRejection(session, "Invalid pairing code")
            return
        }

        // Consume single-use code and rotate fresh invite immediately
        _activeInvite.value = invite.copy(used = true)
        val issuedToken = RemoteCrypto.generateAuthToken(32)
        devicesStore.saveAuthorizedClient(
            AuthorizedRemoteClient(
                clientId = clientId,
                clientName = clientName,
                tokenHashSha256 = RemoteCrypto.sha256Hex(issuedToken),
                pairedAtMs = now,
                isCurrentlyOnline = true
            )
        )
        session.authenticatedClientId = clientId
        session.authenticatedClientName = clientName
        refreshAuthorizedClientsList()
        regeneratePairingInvite()

        sendTextFrame(
            session,
            JSONObject().apply {
                put("type", "pair_ack")
                put("accepted", true)
                put("authToken", issuedToken)
                put("tvId", tvId)
                put("tvName", tvName)
            }.toString()
        )
        sendTextFrame(
            session,
            JSONObject().apply {
                put("type", "tv_state")
                put("state", latestState.copy(connectedClientsCount = _connectedCount.value).toJson())
            }.toString()
        )
        _serverEvents.tryEmit("$clientName paired")
    }

    private fun sendPairRejection(session: ClientSession, reason: String) {
        sendTextFrame(
            session,
            JSONObject().apply {
                put("type", "pair_ack")
                put("accepted", false)
                put("reason", reason)
            }.toString()
        )
    }

    private fun sendTextFrame(session: ClientSession, text: String) {
        sendFrame(session, 0x81, text.toByteArray(Charsets.UTF_8))
    }

    private fun sendBinaryFrame(session: ClientSession, payload: ByteArray) {
        sendFrame(session, 0x82, payload)
    }

    private fun sendPongFrame(session: ClientSession, payload: ByteArray) {
        sendFrame(session, 0x8A, payload.take(125).toByteArray())
    }

    private fun sendCloseFrame(session: ClientSession) {
        sendFrame(session, 0x88, ByteArray(0))
    }

    private fun sendFrame(session: ClientSession, firstByte: Int, payload: ByteArray) {
        synchronized(session.writeLock) {
            runCatching {
                val out = session.output
                out.write(firstByte)
                when {
                    payload.size < 126 -> out.write(payload.size)
                    payload.size <= 65535 -> {
                        out.write(126)
                        out.write((payload.size ushr 8) and 0xFF)
                        out.write(payload.size and 0xFF)
                    }
                    else -> {
                        out.write(127)
                        val len = payload.size.toLong()
                        for (shift in 56 downTo 0 step 8) {
                            out.write(((len ushr shift) and 0xFFL).toInt())
                        }
                    }
                }
                if (payload.isNotEmpty()) {
                    out.write(payload)
                }
                out.flush()
            }
        }
    }

    companion object {
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val MAX_FRAME_BYTES = 262_144L
        const val DEFAULT_PAIR_TTL_MS = 6 * 60_000L

        fun resolveLocalSiteIpv4(): String? {
            return runCatching {
                val candidates = mutableListOf<Pair<Int, String>>()
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
                while (interfaces.hasMoreElements()) {
                    val iface = interfaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val name = iface.name.lowercase()
                    val priority = when {
                        name.startsWith("wlan") || name.startsWith("eth") -> 3
                        name.startsWith("ap") || name.startsWith("sw") -> 2
                        else -> 1
                    }
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                            candidates.add(priority to (addr.hostAddress ?: continue))
                        }
                    }
                }
                candidates.maxByOrNull { it.first }?.second
            }.getOrNull()
        }
    }
}
