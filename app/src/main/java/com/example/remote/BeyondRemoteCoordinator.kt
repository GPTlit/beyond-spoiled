package com.example.remote

import android.content.Context
import android.media.AudioManager
import androidx.annotation.OptIn
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

sealed interface TvRemoteAction {
    data class NavigateSection(val section: RemoteSection) : TvRemoteAction
    data class SelectContextOption(val section: RemoteSection, val optionId: String) : TvRemoteAction
    data class UpdateSearchQuery(val query: String, val submit: Boolean) : TvRemoteAction
    data object NavigateBack : TvRemoteAction
    data object NavigateHome : TvRemoteAction
    data class TouchMove(val dx: Float, val dy: Float) : TvRemoteAction
    data class TouchTap(val zone: TouchpadZone) : TvRemoteAction
    data class TwoFingerScroll(val dx: Float, val dy: Float, val phase: String) : TvRemoteAction
    data object MediaPlayPause : TvRemoteAction
    data class MediaSeekDelta(val deltaMs: Long) : TvRemoteAction
    data class MediaSetSpeed(val speed: Float) : TvRemoteAction
    data class AudioBridgeChanged(val active: Boolean, val muteTvSpeakers: Boolean) : TvRemoteAction
}

data class RemoteOsdFeedback(
    val text: String,
    val nonce: Int
)

object BeyondRemoteCoordinator {
    @Volatile
    private var initialized = false
    private lateinit var appContext: Context
    private lateinit var devicesStore: PairedDevicesStore
    private lateinit var nsdService: NsdDiscoveryService
    private lateinit var phoneClient: PhoneRemoteWebSocketClient
    private lateinit var authHandoffManager: TvAuthHandoffManager
    private lateinit var tvServer: TvRemoteWebSocketServer

    @Volatile
    var onTvUserSignedIn: (suspend (FirebaseUser) -> Unit)? = null

    private val _tvActions = MutableSharedFlow<TvRemoteAction>(extraBufferCapacity = 64)
    val tvActions: SharedFlow<TvRemoteAction> = _tvActions.asSharedFlow()

    private val _currentTvState = MutableStateFlow(TvRemoteState())
    val currentTvState: StateFlow<TvRemoteState> = _currentTvState.asStateFlow()

    private val _osdFeedback = MutableStateFlow<RemoteOsdFeedback?>(null)
    val osdFeedback: StateFlow<RemoteOsdFeedback?> = _osdFeedback.asStateFlow()
    private var osdNonce = 0

    private val _savedTvs = MutableStateFlow<List<SavedTvDevice>>(emptyList())
    val savedTvs: StateFlow<List<SavedTvDevice>> = _savedTvs.asStateFlow()

    private val _phoneAudioBridgeActive = MutableStateFlow(false)
    val phoneAudioBridgeActive: StateFlow<Boolean> = _phoneAudioBridgeActive.asStateFlow()

    @Volatile
    private var tvMuteWhenStreaming: Boolean = true

    @Volatile
    private var tvAudioPreferenceArmed: Boolean = false

    private val phoneAudioPlayer = PhoneAudioStreamPlayer()

    private val tvAudioCaptureSink = TvAudioStreamCaptureSink(
        isStreamingEnabled = {
            initialized && (_currentTvState.value.audioToPhoneActive || tvServer.hasAudioSubscribers())
        },
        isTvMutedProvider = { tvMuteWhenStreaming },
        onEncodedFrame = { frame ->
            if (initialized) {
                tvServer.broadcastAudioFrame(frame)
            }
        }
    )

    @Synchronized
    fun ensureInitialized(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        devicesStore = PairedDevicesStore(appContext)
        nsdService = NsdDiscoveryService(appContext)
        val wsClient = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(15, TimeUnit.SECONDS)
            .build()
        phoneClient = PhoneRemoteWebSocketClient(
            devicesStore = devicesStore,
            okHttpClient = wsClient,
            onAudioFrameReceived = { bytes ->
                phoneAudioPlayer.submitEncodedFrame(bytes)
            },
            onAudioStreamStopped = {
                _phoneAudioBridgeActive.value = false
                phoneAudioPlayer.stopAndRelease()
            },
            onTvAudioStateUpdated = { active, _ ->
                if (!active) {
                    _phoneAudioBridgeActive.value = false
                    phoneAudioPlayer.stopAndRelease()
                } else if (_phoneAudioBridgeActive.value || active) {
                    // When TV initiates audio sharing to connected phones, spin up Phone AudioTrack
                    _phoneAudioBridgeActive.value = true
                    phoneAudioPlayer.setActive(true)
                }
            }
        )
        authHandoffManager = TvAuthHandoffManager(appContext, devicesStore)
        tvServer = TvRemoteWebSocketServer(
            devicesStore = devicesStore,
            onCommandReceived = ::handleTvCommand,
            onAuthApprovalReceived = { packet ->
                authHandoffManager.handleIncomingApproval(packet) { user ->
                    onTvUserSignedIn?.invoke(user)
                }
            },
            onAuthRejectedReceived = { sid, chal ->
                authHandoffManager.handleIncomingRejection(sid, chal)
            },
            onAudioSubscribersChanged = { hasSubscribers ->
                if (tvAudioPreferenceArmed && !hasSubscribers && tvServer.connectedCount.value > 0) {
                    tvServer.setAllAuthenticatedAudioSubscribed(true)
                }
                val active = tvServer.hasAudioSubscribers()
                if (!active) {
                    tvAudioCaptureSink.clearPendingFrames()
                }
                val updated = _currentTvState.value.copy(
                    audioToPhoneActive = active,
                    muteTvSpeakersForAudioBridge = tvMuteWhenStreaming
                )
                _currentTvState.value = updated
                tvServer.updateTvState(updated)
                _tvActions.tryEmit(TvRemoteAction.AudioBridgeChanged(active, tvMuteWhenStreaming))
            }
        )
        _currentTvState.value = readInitialTvState()
        _savedTvs.value = devicesStore.getSavedTvs()
        initialized = true
    }

    private fun readInitialTvState(): TvRemoteState {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val vol = runCatching { am?.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrNull() ?: 5
        val max = runCatching { am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrNull()?.coerceAtLeast(1) ?: 15
        return TvRemoteState(
            tvId = devicesStore.getOrCreateTvId(),
            tvName = devicesStore.getTvDeviceName(),
            volumeLevel = vol,
            maxVolumeLevel = max
        )
    }

    fun connectionStateFlow(context: Context): StateFlow<RemoteConnectionState> {
        ensureInitialized(context)
        return phoneClient.connectionState
    }

    fun phoneTvStateFlow(context: Context): StateFlow<TvRemoteState> {
        ensureInitialized(context)
        return phoneClient.tvState
    }

    fun discoveredTvsFlow(context: Context): StateFlow<List<DiscoveredTvEndpoint>> {
        ensureInitialized(context)
        return nsdService.discoveredTvs
    }

    fun isDiscoveringFlow(context: Context): StateFlow<Boolean> {
        ensureInitialized(context)
        return nsdService.isDiscovering
    }

    fun tvAuthorizedClientsFlow(context: Context): StateFlow<List<AuthorizedRemoteClient>> {
        ensureInitialized(context)
        return tvServer.authorizedClients
    }

    fun tvConnectedCountFlow(context: Context): StateFlow<Int> {
        ensureInitialized(context)
        return tvServer.connectedCount
    }

    fun tvAuthStatusFlow(context: Context): StateFlow<TvQrAuthStatus> {
        ensureInitialized(context)
        return authHandoffManager.tvAuthStatus
    }

    fun ensureTvServerRunning(context: Context): Int {
        ensureInitialized(context)
        val port = tvServer.start()
        if (port in 1..65535) {
            nsdService.registerTvService(
                port = port,
                tvId = devicesStore.getOrCreateTvId(),
                tvName = devicesStore.getTvDeviceName()
            )
        }
        return port
    }

    @OptIn(UnstableApi::class)
    fun createTvAudioProcessor(): AudioProcessor = TeeAudioProcessor(tvAudioCaptureSink)

    fun setAudioToPhoneFromTv(
        context: Context,
        enabled: Boolean,
        muteTvSpeakers: Boolean = tvMuteWhenStreaming
    ): Int {
        ensureInitialized(context)
        tvAudioPreferenceArmed = enabled
        tvMuteWhenStreaming = muteTvSpeakers
        val subscribedCount = tvServer.setAllAuthenticatedAudioSubscribed(enabled)
        val active = enabled && subscribedCount > 0
        if (!active) {
            tvAudioCaptureSink.clearPendingFrames()
        }
        val updated = _currentTvState.value.copy(
            audioToPhoneActive = enabled,
            muteTvSpeakersForAudioBridge = muteTvSpeakers
        )
        _currentTvState.value = updated
        tvServer.updateTvState(updated)
        _tvActions.tryEmit(TvRemoteAction.AudioBridgeChanged(active = enabled, muteTvSpeakers = muteTvSpeakers))
        emitOsd(
            when {
                enabled && subscribedCount > 0 -> "Audio -> Phone"
                enabled -> "Audio -> Phone Ready"
                else -> "TV Speakers"
            }
        )
        return subscribedCount
    }

    fun toggleAudioToPhoneFromPhone(
        context: Context,
        enabled: Boolean,
        muteTvSpeakers: Boolean = true
    ) {
        ensureInitialized(context)
        _phoneAudioBridgeActive.value = enabled
        phoneAudioPlayer.setActive(enabled)
        phoneClient.sendCommand(RemoteCommand.SetAudioToPhone(enabled = enabled, muteTvSpeakers = muteTvSpeakers))
    }

    fun stopTvServer() {
        if (!initialized) return
        tvAudioPreferenceArmed = false
        tvAudioCaptureSink.clearPendingFrames()
        nsdService.unregisterTvService()
        tvServer.stop()
    }

    fun currentPairInvite(context: Context, forceRegenerate: Boolean = false): RemoteQrPayload.PairInvite {
        ensureTvServerRunning(context)
        if (forceRegenerate) {
            tvServer.regeneratePairingInvite()
        }
        return tvServer.currentPairQrPayload()
    }

    fun startSignInQrSession(context: Context): RemoteQrPayload.AuthSignInRequest {
        val port = ensureTvServerRunning(context)
        val host = tvServer.refreshNetworkAddress()
        return authHandoffManager.createSignInQrSession(host = host, port = port)
    }

    fun resetSignInQrSession(context: Context) {
        ensureInitialized(context)
        authHandoffManager.resetTvAuthSession()
    }

    fun revokeAuthorizedClient(context: Context, clientId: String) {
        ensureInitialized(context)
        tvServer.revokeClient(clientId)
    }

    fun publishTvState(
        context: Context,
        activeSection: RemoteSection,
        activeSubTab: String,
        isSearchOpen: Boolean,
        searchQuery: String,
        isPlayingVideo: Boolean,
        isVideoPaused: Boolean,
        playbackSpeed: Float,
        mediaTitle: String,
        signedInAccountName: String?
    ) {
        ensureInitialized(context)
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val vol = runCatching { am?.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrNull()
            ?: _currentTvState.value.volumeLevel
        val maxVol = runCatching { am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrNull()
            ?.coerceAtLeast(1) ?: _currentTvState.value.maxVolumeLevel

        val audioActive = tvServer.hasAudioSubscribers() || tvAudioPreferenceArmed
        val next = _currentTvState.value.copy(
            tvId = devicesStore.getOrCreateTvId(),
            tvName = devicesStore.getTvDeviceName(),
            activeSection = activeSection,
            activeSubTab = activeSubTab,
            isSearchOpen = isSearchOpen,
            searchQuery = searchQuery,
            isPlayingVideo = isPlayingVideo,
            isVideoPaused = isVideoPaused,
            playbackSpeed = playbackSpeed,
            mediaTitle = mediaTitle,
            volumeLevel = vol,
            maxVolumeLevel = maxVol,
            signedInAccountName = signedInAccountName,
            audioToPhoneActive = audioActive,
            muteTvSpeakersForAudioBridge = tvMuteWhenStreaming
        )
        _currentTvState.value = next
        tvServer.updateTvState(next)
    }

    // --- Phone-side API ---

    fun startPhoneDiscovery(context: Context) {
        ensureInitialized(context)
        _savedTvs.value = devicesStore.getSavedTvs()
        nsdService.startDiscovery(excludeTvId = devicesStore.getOrCreateTvId())
    }

    fun stopPhoneDiscovery() {
        if (!initialized) return
        nsdService.stopDiscovery()
    }

    fun connectWithPairInvite(context: Context, invite: RemoteQrPayload.PairInvite) {
        ensureInitialized(context)
        phoneClient.connectWithPairInvite(invite)
        _savedTvs.value = devicesStore.getSavedTvs()
    }

    fun connectToSavedTv(context: Context, device: SavedTvDevice) {
        ensureInitialized(context)
        phoneClient.connectToSavedTv(device)
    }

    fun connectToDiscoveredTv(
        context: Context,
        endpoint: DiscoveredTvEndpoint,
        pairingCode: String = ""
    ) {
        ensureInitialized(context)
        val saved = devicesStore.getSavedTvs().firstOrNull { it.tvId == endpoint.tvId }
        if (saved != null && pairingCode.isBlank()) {
            phoneClient.connectToSavedTv(saved.copy(host = endpoint.host, port = endpoint.port))
        } else {
            phoneClient.connectWithPairInvite(
                RemoteQrPayload.PairInvite(
                    version = RemoteQrPayload.PROTOCOL_VERSION,
                    host = endpoint.host,
                    port = endpoint.port,
                    tvId = endpoint.tvId,
                    tvName = endpoint.tvName,
                    pairingCode = pairingCode.trim(),
                    expiresAtMs = System.currentTimeMillis() + 60_000L
                )
            )
        }
    }

    fun connectManual(context: Context, host: String, port: Int, code: String) {
        ensureInitialized(context)
        phoneClient.connectManual(host = host, port = port, pairingCode = code)
    }

    fun removeSavedTv(context: Context, tvId: String) {
        ensureInitialized(context)
        devicesStore.removeSavedTv(tvId)
        _savedTvs.value = devicesStore.getSavedTvs()
    }

    fun disconnectPhoneRemote() {
        if (!initialized) return
        _phoneAudioBridgeActive.value = false
        phoneAudioPlayer.stopAndRelease()
        phoneClient.disconnect()
    }

    fun sendRemoteCommand(context: Context, command: RemoteCommand) {
        ensureInitialized(context)
        phoneClient.sendCommand(command)
    }

    suspend fun approveQrSignIn(
        activityContext: Context,
        request: RemoteQrPayload.AuthSignInRequest,
        currentUser: FirebaseUser?
    ): Result<String> {
        ensureInitialized(activityContext)
        return authHandoffManager.approveFromPhone(activityContext, request, currentUser)
    }

    suspend fun rejectQrSignIn(
        context: Context,
        request: RemoteQrPayload.AuthSignInRequest
    ): Result<String> {
        ensureInitialized(context)
        return authHandoffManager.rejectFromPhone(request)
    }

    fun emitOsd(text: String) {
        osdNonce += 1
        _osdFeedback.value = RemoteOsdFeedback(text = text, nonce = osdNonce)
    }

    private fun handleTvCommand(command: RemoteCommand) {
        when (command) {
            is RemoteCommand.NavigateSection -> {
                _tvActions.tryEmit(TvRemoteAction.NavigateSection(command.section))
            }
            is RemoteCommand.SelectContextOption -> {
                _tvActions.tryEmit(TvRemoteAction.SelectContextOption(command.section, command.optionId))
            }
            is RemoteCommand.UpdateSearchQuery -> {
                _tvActions.tryEmit(TvRemoteAction.UpdateSearchQuery(command.query, command.submit))
            }
            RemoteCommand.NavigateBack -> {
                _tvActions.tryEmit(TvRemoteAction.NavigateBack)
            }
            RemoteCommand.NavigateHome -> {
                _tvActions.tryEmit(TvRemoteAction.NavigateHome)
            }
            is RemoteCommand.TouchMove -> {
                _tvActions.tryEmit(TvRemoteAction.TouchMove(command.dx, command.dy))
            }
            is RemoteCommand.TouchTap -> {
                _tvActions.tryEmit(TvRemoteAction.TouchTap(command.zone))
            }
            is RemoteCommand.TwoFingerScroll -> {
                _tvActions.tryEmit(TvRemoteAction.TwoFingerScroll(command.dx, command.dy, command.phase))
            }
            RemoteCommand.MediaPlayPause -> {
                _tvActions.tryEmit(TvRemoteAction.MediaPlayPause)
            }
            is RemoteCommand.MediaSeekDelta -> {
                val sec = (command.deltaMs / 1000L).toInt()
                emitOsd(if (sec >= 0) "+${sec}s" else "${sec}s")
                _tvActions.tryEmit(TvRemoteAction.MediaSeekDelta(command.deltaMs))
            }
            is RemoteCommand.MediaSetSpeed -> {
                val label = if (command.speed >= 1.9f) "2.0x Speed" else "1.0x Normal"
                emitOsd(label)
                _tvActions.tryEmit(TvRemoteAction.MediaSetSpeed(command.speed))
            }
            is RemoteCommand.VolumeDelta -> {
                adjustTvVolumeByDelta(command.deltaSteps)
            }
            is RemoteCommand.VolumeFraction -> {
                setTvVolumeFraction(command.fraction)
            }
            is RemoteCommand.SetAudioToPhone -> {
                tvMuteWhenStreaming = command.muteTvSpeakers
                tvAudioPreferenceArmed = command.enabled
                val active = command.enabled && tvServer.hasAudioSubscribers()
                if (!active) {
                    tvAudioCaptureSink.clearPendingFrames()
                }
                val updated = _currentTvState.value.copy(
                    audioToPhoneActive = active,
                    muteTvSpeakersForAudioBridge = tvMuteWhenStreaming
                )
                _currentTvState.value = updated
                tvServer.updateTvState(updated)
                emitOsd(
                    if (active) {
                        if (tvMuteWhenStreaming) "Audio -> Phone" else "TV + Phone Audio"
                    } else {
                        "TV Speakers"
                    }
                )
                _tvActions.tryEmit(TvRemoteAction.AudioBridgeChanged(active, tvMuteWhenStreaming))
            }
        }
    }

    private fun adjustTvVolumeByDelta(deltaSteps: Int) {
        if (deltaSteps == 0) return
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            val direction = if (deltaSteps > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            repeat(kotlin.math.abs(deltaSteps).coerceAtMost(5)) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
            }
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val updated = _currentTvState.value.copy(volumeLevel = cur, maxVolumeLevel = max)
            _currentTvState.value = updated
            tvServer.updateTvState(updated)
            emitOsd("Vol ${(cur * 100) / max}%")
        }
    }

    private fun setTvVolumeFraction(fraction: Float) {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = RemoteTouchpadLogic.targetVolumeIndex(fraction, max)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
            val updated = _currentTvState.value.copy(volumeLevel = target, maxVolumeLevel = max)
            _currentTvState.value = updated
            tvServer.updateTvState(updated)
            emitOsd("Vol ${(target * 100) / max}%")
        }
    }
}
