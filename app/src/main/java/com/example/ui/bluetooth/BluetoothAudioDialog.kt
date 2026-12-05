package com.example.ui.bluetooth

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.bluetooth.BluetoothAudioController
import com.example.bluetooth.BluetoothAudioDeviceItem
import com.example.bluetooth.BluetoothAudioUiState
import com.example.bluetooth.BtBondState
import com.example.ui.tv.tvFocusable

@Composable
fun BluetoothAudioDialog(
    onDismiss: () -> Unit,
    controllerOverride: BluetoothAudioController? = null,
    isAudioToPhoneActive: Boolean = false,
    onToggleAudioToPhone: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember(context, controllerOverride) {
        controllerOverride ?: BluetoothAudioController(context)
    }
    val uiState by controller.uiState.collectAsState()

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        controller.refreshDevicesAndRoutes()
        if (controller.hasRequiredPermissions()) {
            controller.startScan()
        }
    }

    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        controller.refreshDevicesAndRoutes()
        if (result.resultCode == android.app.Activity.RESULT_OK && controller.hasRequiredPermissions()) {
            controller.startScan()
        }
    }

    DisposableEffect(controller, lifecycleOwner) {
        controller.start()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                controller.refreshDevicesAndRoutes()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.stop()
        }
    }

    BackHandler(onBack = onDismiss)

    BluetoothAudioDialogContent(
        uiState = uiState,
        onDismiss = onDismiss,
        onGrantPermissions = {
            val perms = controller.requiredRuntimePermissions()
            if (perms.isNotEmpty()) {
                permissionsLauncher.launch(perms)
            } else {
                controller.refreshDevicesAndRoutes()
            }
        },
        onEnableBluetooth = {
            runCatching { enableBtLauncher.launch(controller.enableBluetoothIntent()) }
        },
        onToggleScan = {
            if (uiState.isScanning) {
                controller.stopScan()
            } else if (!uiState.hasPermissions) {
                val perms = controller.requiredRuntimePermissions()
                if (perms.isNotEmpty()) permissionsLauncher.launch(perms)
            } else {
                controller.startScan()
            }
        },
        onPairOrConnect = { controller.pairAndConnect(it.address) },
        onDisconnect = { controller.disconnectDevice(it.address) },
        onForget = { controller.forgetDevice(it.address) },
        onOpenSystemSettings = {
            runCatching { context.startActivity(controller.systemBluetoothSettingsIntent()) }
        },
        isAudioToPhoneActive = isAudioToPhoneActive,
        onToggleAudioToPhone = onToggleAudioToPhone
    )
}

@Composable
fun BluetoothAudioDialogContent(
    uiState: BluetoothAudioUiState,
    onDismiss: () -> Unit,
    onGrantPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onToggleScan: () -> Unit,
    onPairOrConnect: (BluetoothAudioDeviceItem) -> Unit,
    onDisconnect: (BluetoothAudioDeviceItem) -> Unit,
    onForget: (BluetoothAudioDeviceItem) -> Unit,
    onOpenSystemSettings: () -> Unit,
    isAudioToPhoneActive: Boolean = false,
    onToggleAudioToPhone: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060606))
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("bluetooth_audio_dialog"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1A1A1A))
                            .border(1.dp, Color(0xFF363636), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (uiState.activeBluetoothProductName != null) {
                                Icons.Default.BluetoothConnected
                            } else {
                                Icons.Default.Headphones
                            },
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.bt_audio_title),
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.bt_audio_subtitle),
                            color = Color(0xFFA2A2A2),
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(Color(0xFF161616))
                        .tvFocusable(shape = CircleShape, focusScale = 1.08f)
                        .testTag("bt_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Active Route + AirPods Tip Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF121212))
                    .border(1.dp, Color(0xFF282828), RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.BluetoothAudio,
                        contentDescription = null,
                        tint = if (uiState.activeBluetoothProductName != null) Color(0xFF4ADE80) else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = uiState.activeAudioRouteLabel,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("bt_active_route_label")
                    )
                }
                Text(
                    text = stringResource(R.string.bt_audio_airpods_tip),
                    color = Color(0xFFB5B5B5),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp
                )
                if (uiState.connectedAudioCount >= 2) {
                    Text(
                        text = "Dual Bluetooth Audio Active (${uiState.connectedAudioCount} headsets connected)",
                        color = Color(0xFF4ADE80),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("bt_dual_audio_active_label")
                    )
                }
                if (!uiState.dualAudioHint.isNullOrBlank()) {
                    Text(
                        text = uiState.dualAudioHint,
                        color = Color(0xFFFBBF24),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.testTag("bt_dual_audio_hint_label")
                    )
                }
                if (!uiState.statusMessage.isNullOrBlank()) {
                    Text(
                        text = uiState.statusMessage,
                        color = Color(0xFFE5E5E5),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                if (onToggleAudioToPhone != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onToggleAudioToPhone,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isAudioToPhoneActive) Color(0xFF4ADE80) else Color(0xFF222228),
                            contentColor = if (isAudioToPhoneActive) Color.Black else Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .tvFocusable(shape = RoundedCornerShape(12.dp))
                            .testTag("bt_send_sound_to_phone_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhoneAndroid,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isAudioToPhoneActive) {
                                "Sending Sound to Phone (Wi-Fi) · Tap to Stop"
                            } else {
                                "Send Sound to Phone (Wi-Fi) for AirPods"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Action Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    !uiState.isBluetoothSupported -> {
                        Text(
                            text = "Bluetooth hardware unavailable on this device.",
                            color = Color(0xFFA0A0A0),
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    !uiState.hasPermissions -> {
                        Button(
                            onClick = onGrantPermissions,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .tvFocusable(shape = RoundedCornerShape(12.dp))
                                .testTag("bt_grant_permission_button")
                        ) {
                            Text(
                                text = stringResource(R.string.bt_audio_grant_permission),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    !uiState.isBluetoothEnabled -> {
                        Button(
                            onClick = onEnableBluetooth,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .tvFocusable(shape = RoundedCornerShape(12.dp))
                                .testTag("bt_enable_button")
                        ) {
                            Text(
                                text = stringResource(R.string.bt_audio_enable_bt),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    else -> {
                        Button(
                            onClick = onToggleScan,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .tvFocusable(shape = RoundedCornerShape(12.dp))
                                .testTag("bt_scan_button")
                        ) {
                            if (uiState.isScanning) {
                                CircularProgressIndicator(
                                    color = Color.Black,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.bt_audio_stop_scan),
                                    fontWeight = FontWeight.Bold
                                )
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.bt_audio_scan),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onOpenSystemSettings,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .tvFocusable(shape = RoundedCornerShape(12.dp))
                        .testTag("bt_system_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.bt_audio_system_settings),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            if (uiState.isScanning && uiState.scanPhaseLabel.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = uiState.scanPhaseLabel,
                    color = Color(0xFFBDBDBD),
                    fontSize = 12.sp,
                    modifier = Modifier.testTag("bt_scan_phase_label")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Device Lists
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (uiState.pairedDevices.isNotEmpty()) {
                    item(key = "header_paired") {
                        Text(
                            text = "PAIRED & PROTECTED DEVICES (${uiState.pairedDevices.size})",
                            color = Color(0xFF9C9C9C),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                    }
                    items(uiState.pairedDevices, key = { "paired_${it.address}" }) { item ->
                        BluetoothDeviceCard(
                            item = item,
                            onPairOrConnect = { onPairOrConnect(item) },
                            onDisconnect = { onDisconnect(item) },
                            onForget = { onForget(item) }
                        )
                    }
                }

                item(key = "header_nearby") {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "ALL NEARBY BLUETOOTH DEVICES (${uiState.nearbyDevices.size})",
                        color = Color(0xFF9C9C9C),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                }

                if (uiState.nearbyDevices.isEmpty()) {
                    item(key = "nearby_empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF101010))
                                .border(1.dp, Color(0xFF222222), RoundedCornerShape(14.dp))
                                .padding(18.dp)
                        ) {
                            Text(
                                text = if (uiState.isScanning) {
                                    "Scanning Classic & BLE for all earbuds, clone AirPods, speakers & remotes…"
                                } else {
                                    "Tap Scan Devices with your AirPods or Bluetooth buds case open in pairing mode."
                                },
                                color = Color(0xFF9E9E9E),
                                fontSize = 13.sp
                            )
                        }
                    }
                } else {
                    items(uiState.nearbyDevices, key = { "nearby_${it.address}" }) { item ->
                        BluetoothDeviceCard(
                            item = item,
                            onPairOrConnect = { onPairOrConnect(item) },
                            onDisconnect = { onDisconnect(item) },
                            onForget = { onForget(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BluetoothDeviceCard(
    item: BluetoothAudioDeviceItem,
    onPairOrConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onForget: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF121212))
            .border(
                width = 1.dp,
                color = if (item.isConnectedAudio || item.isLikelyAirPods) Color(0xFF3A3A3A) else Color(0xFF242424),
                shape = RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("bt_device_${item.address}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (item.isConnectedAudio) Color.White else Color(0xFF1E1E1E)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (item.isAudioDevice || item.isLikelyAirPods) {
                    Icons.Default.Headphones
                } else {
                    Icons.Default.Bluetooth
                },
                contentDescription = null,
                tint = if (item.isConnectedAudio) Color.Black else Color.White,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = buildList {
                add(item.deviceTypeLabel)
                if (item.isVoiceRemoteOrHid) add("Voice Remote Protected")
                else if (item.isBleDevice) add("BLE")
                if (item.isConnectedAudio) add("Connected")
                else if (item.bondState == BtBondState.BONDING) add("Pairing…")
                else if (item.bondState == BtBondState.BONDED) add("Paired")
                if (item.rssi != null) add("${item.rssi} dBm")
            }.joinToString(" · ")
            Text(
                text = meta,
                color = if (item.isConnectedAudio) Color(0xFF4ADE80) else Color(0xFFA0A0A0),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (item.isConnectedAudio) {
                OutlinedButton(
                    onClick = onDisconnect,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .tvFocusable(shape = RoundedCornerShape(10.dp))
                ) {
                    Text(
                        text = stringResource(R.string.bt_audio_disconnect),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                Button(
                    onClick = onPairOrConnect,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .tvFocusable(shape = RoundedCornerShape(10.dp))
                ) {
                    Text(
                        text = if (item.bondState == BtBondState.BONDED) {
                            stringResource(R.string.bt_audio_connect)
                        } else {
                            stringResource(R.string.bt_audio_pair_connect)
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (item.bondState == BtBondState.BONDED && !item.isVoiceRemoteOrHid) {
                TextButton(
                    onClick = onForget,
                    modifier = Modifier
                        .height(44.dp)
                        .tvFocusable(shape = RoundedCornerShape(10.dp))
                ) {
                    Text(
                        text = stringResource(R.string.bt_audio_forget),
                        color = Color(0xFFAAAAAA),
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}
