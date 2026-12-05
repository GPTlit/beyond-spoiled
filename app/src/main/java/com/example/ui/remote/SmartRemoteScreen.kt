package com.example.ui.remote

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.remote.BeyondRemoteCoordinator
import com.example.remote.RemoteCommand
import com.example.remote.RemoteConnectionState
import com.example.remote.RemoteSection
import com.example.remote.RemoteTouchpadLogic
import com.example.remote.TouchpadZone
import com.example.remote.TvRemoteState
import com.example.remote.contextualOptionsFor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * Monochrome Phone Smart Remote UI:
 * - Strictly black (#000000), white (#FFFFFF), and subtle gray shades.
 * - Full-width Search bar + microphone voice search synced live to TV.
 * - Dynamic contextual options row near the search bar.
 * - Enormous continuous pure-white (#FFFFFF) touchpad with ONLY ONE thin (#D0D0D0) vertical line
 *   extending from the vertical midpoint down to the bottom edge (zero horizontal line).
 * - Dual slim side volume rails + 6 bottom navigation buttons (Home, Movies, Live, Anime, Downloads, Profile).
 */
@Composable
fun SmartRemoteScreen(
    onSwitchTvViaQr: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val connectionState by BeyondRemoteCoordinator.connectionStateFlow(context).collectAsState()
    val tvState by BeyondRemoteCoordinator.phoneTvStateFlow(context).collectAsState()
    val phoneAudioActive by BeyondRemoteCoordinator.phoneAudioBridgeActive.collectAsState()
    val isAudioToPhoneActive = tvState.audioToPhoneActive || phoneAudioActive

    var searchQuery by remember { mutableStateOf(tvState.searchQuery) }
    var isVoiceListening by remember { mutableStateOf(false) }
    var voiceErrorHint by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(tvState.searchQuery) {
        if (tvState.searchQuery != searchQuery && !tvState.isSearchOpen) {
            searchQuery = tvState.searchQuery
        }
    }

    val activeRecognizer = remember { mutableStateOf<SpeechRecognizer?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { activeRecognizer.value?.destroy() }
            activeRecognizer.value = null
        }
    }

    val voiceActivityLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isVoiceListening = false
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (spoken.isNotBlank()) {
            searchQuery = spoken
            BeyondRemoteCoordinator.sendRemoteCommand(
                context,
                RemoteCommand.UpdateSearchQuery(spoken, submit = true)
            )
        }
    }

    fun startVoiceRecognition() {
        voiceErrorHint = null
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            runCatching { activeRecognizer.value?.destroy() }
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            activeRecognizer.value = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isVoiceListening = true
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    isVoiceListening = false
                }
                override fun onError(error: Int) {
                    isVoiceListening = false
                    voiceErrorHint = "Voice input unavailable ($error)"
                }
                override fun onResults(results: Bundle?) {
                    isVoiceListening = false
                    val spoken = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (spoken.isNotBlank()) {
                        searchQuery = spoken
                        BeyondRemoteCoordinator.sendRemoteCommand(
                            context,
                            RemoteCommand.UpdateSearchQuery(spoken, submit = true)
                        )
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotBlank()) {
                        searchQuery = partial
                        BeyondRemoteCoordinator.sendRemoteCommand(
                            context,
                            RemoteCommand.UpdateSearchQuery(partial, submit = false)
                        )
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            isVoiceListening = true
            recognizer.startListening(intent)
        } else {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            }
            runCatching {
                isVoiceListening = true
                voiceActivityLauncher.launch(intent)
            }.onFailure {
                isVoiceListening = false
                voiceErrorHint = "Voice recognition not supported on this device"
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceRecognition()
        } else {
            voiceErrorHint = "Microphone permission needed for voice search"
        }
    }

    fun sendCmd(cmd: RemoteCommand) {
        BeyondRemoteCoordinator.sendRemoteCommand(context, cmd)
    }

    BackHandler(onBack = onClose)

    val tvNameLabel = when (val st = connectionState) {
        is RemoteConnectionState.Connected -> st.tvName
        is RemoteConnectionState.Reconnecting -> "${st.tvName} · Reconnecting (${st.attempt})"
        is RemoteConnectionState.Connecting -> "Connecting to ${st.tvName}…"
        is RemoteConnectionState.Disconnected -> "Connection lost · ${tvState.tvName}"
        is RemoteConnectionState.Error -> st.message
        RemoteConnectionState.Idle -> tvState.tvName
    }
    val isConnected = connectionState is RemoteConnectionState.Connected

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF000000))
            .statusBarsPadding()
            .testTag("smart_remote_screen")
    ) {
        // 1. Minimalist Top Status + Utility Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSwitchTvViaQr() }
                    .padding(vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isConnected) Color.White else Color(0xFF666666))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tvNameLabel,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isAudioToPhoneActive) Color.White else Color(0xFF161616))
                        .border(
                            width = 1.dp,
                            color = if (isAudioToPhoneActive) Color.White else Color(0xFF323232),
                            shape = RoundedCornerShape(999.dp)
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            BeyondRemoteCoordinator.toggleAudioToPhoneFromPhone(
                                context = context,
                                enabled = !isAudioToPhoneActive,
                                muteTvSpeakers = tvState.muteTvSpeakersForAudioBridge
                            )
                        }
                        .padding(horizontal = 10.dp)
                        .testTag("remote_audio_to_phone_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = stringResource(R.string.send_sound_to_phone_title),
                        tint = if (isAudioToPhoneActive) Color.Black else Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (isAudioToPhoneActive) "Audio On" else "Phone Audio",
                        color = if (isAudioToPhoneActive) Color.Black else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        sendCmd(RemoteCommand.NavigateBack)
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .testTag("remote_tv_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "TV Back",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }

                IconButton(
                    onClick = onSwitchTvViaQr,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .testTag("remote_switch_tv_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCodeScanner,
                        contentDescription = "Pair / Switch TV",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }

                IconButton(
                    onClick = {
                        BeyondRemoteCoordinator.disconnectPhoneRemote()
                        onClose()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .testTag("remote_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Remote",
                        tint = Color(0xFFB5B5B5),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // Lost connection / Reconnect banner when needed
        if (!isConnected && connectionState !is RemoteConnectionState.Connecting) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF161616))
                    .border(1.dp, Color(0xFF2F2F2F), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (connectionState is RemoteConnectionState.Reconnecting) {
                        stringResource(R.string.tv_remote_reconnecting)
                    } else {
                        stringResource(R.string.tv_remote_disconnected)
                    },
                    color = Color(0xFFD0D0D0),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Reconnect",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable { onSwitchTvViaQr() }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }

        if (isAudioToPhoneActive) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF141414))
                    .border(1.dp, Color(0xFF333333), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("remote_audio_bridge_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Playing on Phone · Bluetooth Ready",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (tvState.muteTvSpeakersForAudioBridge) Color.White else Color(0xFF222222))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            BeyondRemoteCoordinator.toggleAudioToPhoneFromPhone(
                                context = context,
                                enabled = true,
                                muteTvSpeakers = !tvState.muteTvSpeakersForAudioBridge
                            )
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("remote_audio_mute_tv_pill")
                ) {
                    Text(
                        text = if (tvState.muteTvSpeakersForAudioBridge) "TV Muted" else "TV + Phone",
                        color = if (tvState.muteTvSpeakersForAudioBridge) Color.Black else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 2. Full-Width Search Bar with Live Sync + Voice Microphone
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF141414))
                .border(1.dp, Color(0xFF2B2B2B), RoundedCornerShape(14.dp))
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = Color(0xFF9C9C9C),
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = if (isVoiceListening) "Listening…" else stringResource(R.string.tv_remote_search_hint),
                        color = Color(0xFF7B7B7B),
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { next ->
                        searchQuery = next
                        sendCmd(RemoteCommand.UpdateSearchQuery(next, submit = false))
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = Color.White,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            sendCmd(RemoteCommand.UpdateSearchQuery(searchQuery, submit = true))
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remote_search_input")
                )
            }

            if (searchQuery.isNotEmpty()) {
                IconButton(
                    onClick = {
                        searchQuery = ""
                        sendCmd(RemoteCommand.UpdateSearchQuery("", submit = false))
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("remote_search_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear search",
                        tint = Color(0xFF9E9E9E),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            IconButton(
                onClick = {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        startVoiceRecognition()
                    } else {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (isVoiceListening) Color.White else Color.Transparent)
                    .testTag("remote_voice_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = stringResource(R.string.tv_remote_voice_cd),
                    tint = if (isVoiceListening) Color.Black else Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (!voiceErrorHint.isNullOrBlank()) {
            Text(
                text = voiceErrorHint.orEmpty(),
                color = Color(0xFFA0A0A0),
                fontSize = 11.5.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
            )
        }

        // 3. Dynamic Contextual Options Row driven by current TV section
        val contextOptions = remember(tvState.activeSection, tvState.activeSubTab, tvState.isSearchOpen) {
            contextualOptionsFor(tvState)
        }
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .testTag("remote_context_row"),
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(contextOptions, key = { "${tvState.activeSection.wireName}_${it.id}" }) { option ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (option.isSelected) Color.White else Color(0xFF141414))
                        .border(
                            width = 1.dp,
                            color = if (option.isSelected) Color.White else Color(0xFF2B2B2B),
                            shape = RoundedCornerShape(999.dp)
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            sendCmd(
                                RemoteCommand.SelectContextOption(
                                    section = tvState.activeSection,
                                    optionId = option.id
                                )
                            )
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .testTag("remote_context_${option.id.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = option.label,
                        color = if (option.isSelected) Color.Black else Color(0xFFDADADA),
                        fontSize = 12.5.sp,
                        fontWeight = if (option.isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 4. Center: Dual Side Volume Rails + Large Continuous Pure-White Touchpad
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VolumeEdgeRail(
                volumeLevel = tvState.volumeLevel,
                maxVolumeLevel = tvState.maxVolumeLevel,
                onVolumeFractionChange = { frac ->
                    sendCmd(RemoteCommand.VolumeFraction(frac))
                },
                onVolumeStep = { step ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    sendCmd(RemoteCommand.VolumeDelta(step))
                },
                modifier = Modifier
                    .width(26.dp)
                    .fillMaxHeight()
                    .testTag("remote_volume_left")
            )

            Spacer(modifier = Modifier.width(6.dp))

            MonochromeTouchpad(
                tvState = tvState,
                onMove = { dx, dy ->
                    sendCmd(RemoteCommand.TouchMove(dx, dy))
                },
                onTwoFingerScroll = { dx, dy, phase ->
                    sendCmd(RemoteCommand.TwoFingerScroll(dx, dy, phase))
                },
                onSingleTap = { zone ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    sendCmd(RemoteCommand.TouchTap(zone))
                },
                onPlaybackCommand = { cmd ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    sendCmd(cmd)
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("remote_touchpad")
            )

            Spacer(modifier = Modifier.width(6.dp))

            VolumeEdgeRail(
                volumeLevel = tvState.volumeLevel,
                maxVolumeLevel = tvState.maxVolumeLevel,
                onVolumeFractionChange = { frac ->
                    sendCmd(RemoteCommand.VolumeFraction(frac))
                },
                onVolumeStep = { step ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    sendCmd(RemoteCommand.VolumeDelta(step))
                },
                modifier = Modifier
                    .width(26.dp)
                    .fillMaxHeight()
                    .testTag("remote_volume_right")
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 5. Bottom Navigation Bar: 6 Monochrome Buttons (Home, Movies, Live, Anime, Downloads, Profile)
        HorizontalDivider(thickness = 0.8.dp, color = Color(0xFF242424))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF000000))
                .navigationBarsPadding()
                .height(62.dp)
                .padding(horizontal = 4.dp)
                .testTag("remote_bottom_nav"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            val navItems = listOf(
                Triple(RemoteSection.HOME, Icons.Default.Home, "remote_nav_home"),
                Triple(RemoteSection.MOVIES, Icons.Default.Movie, "remote_nav_movies"),
                Triple(RemoteSection.LIVE, Icons.Default.LiveTv, "remote_nav_live"),
                Triple(RemoteSection.ANIME, Icons.Default.SmartDisplay, "remote_nav_anime"),
                Triple(RemoteSection.DOWNLOADS, Icons.Default.Download, "remote_nav_downloads"),
                Triple(RemoteSection.PROFILE, Icons.Default.Person, "remote_nav_profile")
            )

            navItems.forEach { (section, icon, tag) ->
                val selected = tvState.activeSection == section
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color(0xFF1A1A1A) else Color.Transparent)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (section == RemoteSection.HOME) {
                                sendCmd(RemoteCommand.NavigateHome)
                            } else {
                                sendCmd(RemoteCommand.NavigateSection(section))
                            }
                        }
                        .padding(vertical = 6.dp)
                        .testTag(tag),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = section.label,
                        tint = if (selected) Color.White else Color(0xFF888888),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = section.label,
                        color = if (selected) Color.White else Color(0xFF888888),
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Enormous continuous pure-white (#FFFFFF) touchpad with:
 * - ZERO horizontal dividing line
 * - ONLY ONE thin (1.dp) light-gray (#D0D0D0) vertical line extending from vertical midpoint down to bottom edge.
 */
@Composable
private fun MonochromeTouchpad(
    tvState: TvRemoteState,
    onMove: (Float, Float) -> Unit,
    onTwoFingerScroll: (Float, Float, String) -> Unit,
    onSingleTap: (TouchpadZone) -> Unit,
    onPlaybackCommand: (RemoteCommand) -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val latestIsPlayingVideo by rememberUpdatedState(tvState.isPlayingVideo)
    var padSize by remember { mutableStateOf(IntSize(1, 1)) }
    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
    var lastTapZone by remember { mutableStateOf<TouchpadZone?>(null) }
    var pendingSingleTapJob by remember { mutableStateOf<Job?>(null) }
    var activeSpeedHold by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFFFFFFFF))
            .onSizeChanged { padSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    val zone = RemoteTouchpadLogic.classifyZone(
                        x = downPos.x,
                        y = downPos.y,
                        widthPx = padSize.width.toFloat(),
                        heightPx = padSize.height.toFloat()
                    )

                    var movedBeyondSlop = false
                    var totalDistance = 0f
                    var speedHoldActivated = false
                    var isTwoFingerMode = false
                    var prevCentroid = Offset.Zero
                    var twoFingerIds: Set<PointerId> = emptySet()

                    val holdJob: Job? = if (latestIsPlayingVideo && zone == TouchpadZone.UPPER) {
                        coroutineScope.launch {
                            delay(340L)
                            if (!movedBeyondSlop && !isTwoFingerMode) {
                                speedHoldActivated = true
                                activeSpeedHold = true
                                RemoteTouchpadLogic.resolveHoldSpeedCommand(
                                    zone = zone,
                                    isPressed = true,
                                    isPlayingVideo = true
                                )?.let(onPlaybackCommand)
                            }
                        }
                    } else {
                        null
                    }

                    var lastPointerPos = downPos
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            event.changes.forEach { it.consume() }
                            if (isTwoFingerMode) {
                                onTwoFingerScroll(0f, 0f, "end")
                            }
                            break
                        }

                        if (pressed.size >= 2) {
                            movedBeyondSlop = true
                            holdJob?.cancel()
                            pendingSingleTapJob?.cancel()
                            if (speedHoldActivated) {
                                speedHoldActivated = false
                                activeSpeedHold = false
                                RemoteTouchpadLogic.resolveHoldSpeedCommand(
                                    zone = zone,
                                    isPressed = false,
                                    isPlayingVideo = true
                                )?.let(onPlaybackCommand)
                            }

                            val currentIds = pressed.map { it.id }.toSet()
                            val avgX = pressed.map { it.position.x }.average().toFloat()
                            val avgY = pressed.map { it.position.y }.average().toFloat()
                            val centroid = Offset(avgX, avgY)

                            if (!isTwoFingerMode) {
                                isTwoFingerMode = true
                                prevCentroid = centroid
                                twoFingerIds = currentIds
                                onTwoFingerScroll(0f, 0f, "start")
                            } else if (currentIds != twoFingerIds) {
                                prevCentroid = centroid
                                twoFingerIds = currentIds
                            } else {
                                val delta = centroid - prevCentroid
                                prevCentroid = centroid
                                if (delta != Offset.Zero) {
                                    onTwoFingerScroll(delta.x, delta.y, "move")
                                }
                            }
                            event.changes.forEach { it.consume() }
                        } else if (isTwoFingerMode) {
                            // Remaining 1 finger lifting out of 2-finger gesture: ignore cursor moves/taps
                            event.changes.forEach { it.consume() }
                        } else {
                            val change = event.changes.firstOrNull { it.id == down.id } ?: pressed.first()
                            val delta = change.positionChange()
                            if (delta != Offset.Zero) {
                                totalDistance += hypot(delta.x.toDouble(), delta.y.toDouble()).toFloat()
                                if (!movedBeyondSlop && totalDistance > viewConfiguration.touchSlop) {
                                    movedBeyondSlop = true
                                    holdJob?.cancel()
                                    val initialDelta = change.position - downPos
                                    if (initialDelta != Offset.Zero) {
                                        onMove(initialDelta.x, initialDelta.y)
                                    }
                                } else if (movedBeyondSlop) {
                                    onMove(delta.x, delta.y)
                                }
                                change.consume()
                            }
                            lastPointerPos = change.position
                        }
                    }

                    holdJob?.cancel()

                    if (isTwoFingerMode) {
                        // Two-finger scroll already ended cleanly
                    } else if (speedHoldActivated) {
                        activeSpeedHold = false
                        RemoteTouchpadLogic.resolveHoldSpeedCommand(
                            zone = zone,
                            isPressed = false,
                            isPlayingVideo = true
                        )?.let(onPlaybackCommand)
                    } else if (!movedBeyondSlop) {
                        val tapZone = RemoteTouchpadLogic.classifyZone(
                            x = lastPointerPos.x,
                            y = lastPointerPos.y,
                            widthPx = padSize.width.toFloat(),
                            heightPx = padSize.height.toFloat()
                        )
                        val now = System.currentTimeMillis()
                        if (latestIsPlayingVideo) {
                            val withinDoubleTapWindow = (now - lastTapTimeMs) <= 230L && lastTapZone == tapZone
                            if (withinDoubleTapWindow) {
                                pendingSingleTapJob?.cancel()
                                pendingSingleTapJob = null
                                lastTapTimeMs = 0L
                                lastTapZone = null
                                RemoteTouchpadLogic.resolveDoubleTapCommand(
                                    zone = tapZone,
                                    isPlayingVideo = true
                                )?.let(onPlaybackCommand)
                            } else {
                                lastTapTimeMs = now
                                lastTapZone = tapZone
                                pendingSingleTapJob?.cancel()
                                pendingSingleTapJob = coroutineScope.launch {
                                    delay(235L)
                                    lastTapTimeMs = 0L
                                    lastTapZone = null
                                    onSingleTap(tapZone)
                                }
                            }
                        } else {
                            onSingleTap(tapZone)
                        }
                    }
                }
            }
    ) {
        // ONLY ONE thin light-gray (#D0D0D0) vertical line starting from the vertical midpoint
        // and extending down to the bottom edge. Zero horizontal dividing line!
        Canvas(modifier = Modifier.fillMaxSize()) {
            val midX = size.width / 2f
            val midY = size.height / 2f
            drawLine(
                color = Color(0xFFD0D0D0),
                start = Offset(midX, midY),
                end = Offset(midX, size.height),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Subtle minimalist hint during active video playback only (high restraint)
        if (tvState.isPlayingVideo) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp, start = 14.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color(0xFF777777),
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (activeSpeedHold || tvState.playbackSpeed >= 1.9f) {
                        "2.0x"
                    } else if (tvState.mediaTitle.isNotBlank()) {
                        tvState.mediaTitle
                    } else {
                        "Hold 2x · Tap"
                    },
                    color = Color(0xFF777777),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun VolumeEdgeRail(
    volumeLevel: Int,
    maxVolumeLevel: Int,
    onVolumeFractionChange: (Float) -> Unit,
    onVolumeStep: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeMax = maxVolumeLevel.coerceAtLeast(1)
    val serverFraction = (volumeLevel.toFloat() / safeMax.toFloat()).coerceIn(0f, 1f)
    var localFraction by remember { mutableFloatStateOf(serverFraction) }
    var isDragging by remember { mutableStateOf(false) }
    var railHeightPx by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(serverFraction) {
        if (!isDragging) {
            localFraction = serverFraction
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF101010))
            .border(1.dp, Color(0xFF242424), RoundedCornerShape(16.dp))
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
            contentDescription = "Volume Up",
            tint = Color(0xFFC8C8C8),
            modifier = Modifier
                .size(18.dp)
                .clickable { onVolumeStep(1) }
        )

        Spacer(modifier = Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { railHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        isDragging = true
                        var currentFrac = RemoteTouchpadLogic.volumeFractionFromVerticalPosition(
                            y = down.position.y,
                            heightPx = railHeightPx
                        )
                        localFraction = currentFrac
                        onVolumeFractionChange(currentFrac)
                        var lastSentTime = 0L

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            currentFrac = RemoteTouchpadLogic.volumeFractionFromVerticalPosition(
                                y = change.position.y,
                                heightPx = railHeightPx
                            )
                            localFraction = currentFrac
                            val now = System.currentTimeMillis()
                            if (now - lastSentTime >= 60L) {
                                lastSentTime = now
                                onVolumeFractionChange(currentFrac)
                            }
                            change.consume()
                        }
                        onVolumeFractionChange(localFraction)
                        isDragging = false
                    }
                },
            contentAlignment = Alignment.BottomCenter
        ) {
            // Track
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFF2B2B2B))
            )
            // Active fill
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight(localFraction.coerceIn(0.03f, 1f))
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Icon(
            imageVector = Icons.AutoMirrored.Filled.VolumeDown,
            contentDescription = "Volume Down",
            tint = Color(0xFF9C9C9C),
            modifier = Modifier
                .size(18.dp)
                .clickable { onVolumeStep(-1) }
        )
    }
}
