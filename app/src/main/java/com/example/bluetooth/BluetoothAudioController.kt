package com.example.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Manages Classic BR/EDR discovery, unfiltered BLE scanning (so clone/generic earbuds and all
 * nearby Bluetooth accessories appear), aggressive hardware bonding, A2DP/Headset/LE-Audio profile
 * connections, and Dual-Bluetooth vs Wi-Fi-to-Phone routing for Android TV.
 */
class BluetoothAudioController(context: Context) {
    private val appContext = context.applicationContext
    private val bluetoothManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? get() = bluetoothManager?.adapter
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var scanJob: Job? = null
    private var isStarted = false

    private var a2dpProxy: BluetoothA2dp? = null
    private var headsetProxy: BluetoothHeadset? = null
    private var leAudioProxy: BluetoothProfile? = null
    private var pendingConnectAddress: String? = null
    private var countBeforeConnectAttempt: Int = 0

    private val discoveredMap = LinkedHashMap<String, BluetoothAudioDeviceItem>()

    private val _uiState = MutableStateFlow(BluetoothAudioUiState())
    val uiState: StateFlow<BluetoothAudioUiState> = _uiState.asStateFlow()

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            when {
                profile == BluetoothProfile.A2DP -> a2dpProxy = proxy as? BluetoothA2dp
                profile == BluetoothProfile.HEADSET -> headsetProxy = proxy as? BluetoothHeadset
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && profile == BluetoothProfile.LE_AUDIO -> {
                    leAudioProxy = proxy
                }
            }
            refreshDevicesAndRoutes()
        }

        override fun onServiceDisconnected(profile: Int) {
            when {
                profile == BluetoothProfile.A2DP -> a2dpProxy = null
                profile == BluetoothProfile.HEADSET -> headsetProxy = null
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && profile == BluetoothProfile.LE_AUDIO -> {
                    leAudioProxy = null
                }
            }
            refreshDevicesAndRoutes()
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevicesAndRoutes()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevicesAndRoutes()
        }
    }

    private val bleScanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleBleResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            results.forEach(::handleBleResult)
        }
    }

    private val btReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    refreshDevicesAndRoutes()
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    if (_uiState.value.scanPhaseLabel == "Scanning Classic Bluetooth…") {
                        _uiState.value = _uiState.value.copy(scanPhaseLabel = "Scanning All BLE Devices…")
                    }
                }
                BluetoothDevice.ACTION_FOUND -> {
                    val device = getParcelableDevice(intent) ?: return
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
                        .takeIf { it != Short.MIN_VALUE }?.toInt()
                    recordClassicDevice(device, rssi)
                }
                BluetoothDevice.ACTION_NAME_CHANGED -> {
                    val device = getParcelableDevice(intent) ?: return
                    recordClassicDevice(device, null)
                }
                BluetoothDevice.ACTION_PAIRING_REQUEST -> {
                    val device = getParcelableDevice(intent) ?: return
                    val variant = intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, -1)
                    val devName = safeName(device) ?: safeAddress(device) ?: "Device"
                    // Attempt automatic consent confirmation when permitted on device OEM builds
                    if (variant == PAIRING_VARIANT_CONSENT) {
                        runCatching {
                            val confirm = BluetoothDevice::class.java.getMethod(
                                "setPairingConfirmation",
                                Boolean::class.javaPrimitiveType
                            )
                            confirm.invoke(device, true)
                        }
                    }
                    setStatus("Confirm pairing for $devName if a TV dialog appears.")
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device = getParcelableDevice(intent) ?: return
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    val addr = safeAddress(device) ?: return
                    if (bondState == BluetoothDevice.BOND_BONDED) {
                        if (pendingConnectAddress == addr) {
                            pendingConnectAddress = null
                            connectAudioProfiles(device)
                        } else {
                            setStatus("${safeName(device) ?: "Device"} paired. Tap Connect to route audio.")
                        }
                    } else if (bondState == BluetoothDevice.BOND_NONE && pendingConnectAddress == addr) {
                        pendingConnectAddress = null
                        setStatus("Pairing timed out. Put your earbuds in pairing mode and retry.")
                    }
                    refreshDevicesAndRoutes()
                }
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED,
                ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED -> {
                    refreshDevicesAndRoutes()
                }
            }
        }
    }

    fun start() {
        if (isStarted) {
            refreshDevicesAndRoutes()
            return
        }
        isStarted = true

        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_NAME_CHANGED)
            addAction(BluetoothDevice.ACTION_PAIRING_REQUEST)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(appContext, btReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        audioManager?.registerAudioDeviceCallback(audioDeviceCallback, null)

        if (hasConnectPermission()) {
            runCatching {
                bluetoothAdapter?.getProfileProxy(appContext, profileListener, BluetoothProfile.A2DP)
                bluetoothAdapter?.getProfileProxy(appContext, profileListener, BluetoothProfile.HEADSET)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    bluetoothAdapter?.getProfileProxy(appContext, profileListener, BluetoothProfile.LE_AUDIO)
                }
            }
        }
        refreshDevicesAndRoutes()
    }

    fun stop() {
        if (!isStarted) return
        isStarted = false
        stopScan()
        runCatching { appContext.unregisterReceiver(btReceiver) }
        runCatching { audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback) }
        runCatching {
            a2dpProxy?.let { bluetoothAdapter?.closeProfileProxy(BluetoothProfile.A2DP, it) }
            headsetProxy?.let { bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HEADSET, it) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                leAudioProxy?.let { bluetoothAdapter?.closeProfileProxy(BluetoothProfile.LE_AUDIO, it) }
            }
        }
        a2dpProxy = null
        headsetProxy = null
        leAudioProxy = null
    }

    fun hasRequiredPermissions(): Boolean = hasScanPermission() && hasConnectPermission()

    fun requiredRuntimePermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            emptyArray()
        }
    }

    fun enableBluetoothIntent(): Intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)

    fun systemBluetoothSettingsIntent(): Intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        val adapter = bluetoothAdapter
        if (adapter == null) {
            _uiState.value = _uiState.value.copy(
                isBluetoothSupported = false,
                statusMessage = "This device does not have a Bluetooth adapter."
            )
            return
        }
        if (!hasRequiredPermissions()) {
            refreshDevicesAndRoutes()
            setStatus("Grant Nearby Devices access so Beyond can list every Bluetooth device.")
            return
        }
        if (!adapter.isEnabled) {
            refreshDevicesAndRoutes()
            setStatus("Turn on Bluetooth first to scan nearby devices.")
            return
        }

        stopScan()
        discoveredMap.clear()
        refreshDevicesAndRoutes()

        // Sequential discovery:
        // Phase 1: Classic BR/EDR inquiry (discovers headphones, clone earbuds, speakers, controllers)
        // Phase 2: Unfiltered BLE scan (shows every BLE peripheral including clone AirPods without filtering)
        scanJob = scope.launch {
            _uiState.value = _uiState.value.copy(
                isScanning = true,
                scanPhaseLabel = "Scanning Classic Bluetooth…",
                statusMessage = "Showing every Classic & BLE Bluetooth device in pairing mode."
            )
            val classicStarted = runCatching {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
                adapter.startDiscovery()
            }.getOrDefault(false)

            delay(if (classicStarted) 9_000L else 1_200L)

            runCatching {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
            }

            _uiState.value = _uiState.value.copy(scanPhaseLabel = "Scanning All BLE Devices…")
            val scanner = runCatching { adapter.bluetoothLeScanner }.getOrNull()
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            val bleStarted = runCatching {
                scanner?.startScan(null, settings, bleScanCallback)
                scanner != null
            }.getOrDefault(false)

            if (bleStarted) {
                delay(9_000L)
                runCatching { scanner?.stopScan(bleScanCallback) }
            }

            _uiState.value = _uiState.value.copy(
                isScanning = false,
                scanPhaseLabel = ""
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        if (hasScanPermission()) {
            runCatching {
                if (bluetoothAdapter?.isDiscovering == true) {
                    bluetoothAdapter?.cancelDiscovery()
                }
            }
            runCatching {
                bluetoothAdapter?.bluetoothLeScanner?.stopScan(bleScanCallback)
            }
        }
        _uiState.value = _uiState.value.copy(isScanning = false, scanPhaseLabel = "")
    }

    @SuppressLint("MissingPermission")
    fun pairAndConnect(address: String) {
        val adapter = bluetoothAdapter ?: return
        if (!hasConnectPermission()) {
            setStatus("Grant Nearby Devices permission to pair & connect.")
            return
        }
        stopScan()
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        val knownItem = discoveredMap[address] ?: _uiState.value.pairedDevices.firstOrNull { it.address == address }
        val displayName = knownItem?.name ?: safeName(device) ?: address
        val bondState = runCatching { device.bondState }.getOrDefault(BluetoothDevice.BOND_NONE)
        countBeforeConnectAttempt = resolveConnectedProfileAddresses().size

        if (bondState != BluetoothDevice.BOND_BONDED) {
            pendingConnectAddress = address
            val started = initiateHardwareBond(device, preferBle = knownItem?.isBleDevice == true)
            if (started) {
                setStatus("Force-pairing $displayName in hardware… Keep buds out of case or flashing.")
            } else {
                pendingConnectAddress = null
                setStatus("TV firmware blocked direct pairing. Tap System Bluetooth Settings below.")
            }
            refreshDevicesAndRoutes()
        } else {
            connectAudioProfiles(device)
        }
    }

    @SuppressLint("MissingPermission")
    private fun initiateHardwareBond(device: BluetoothDevice, preferBle: Boolean): Boolean {
        if (runCatching { device.createBond() }.getOrDefault(false)) {
            return true
        }
        // Hardware transport fallback reflection: BREDR <-> LE <-> AUTO for third-party clone chips
        val transports = if (preferBle) {
            listOf(BluetoothDevice.TRANSPORT_LE, BluetoothDevice.TRANSPORT_AUTO, BluetoothDevice.TRANSPORT_BREDR)
        } else {
            listOf(BluetoothDevice.TRANSPORT_BREDR, BluetoothDevice.TRANSPORT_AUTO, BluetoothDevice.TRANSPORT_LE)
        }
        for (transport in transports) {
            val ok = runCatching {
                val method = BluetoothDevice::class.java.getMethod(
                    "createBond",
                    Int::class.javaPrimitiveType
                )
                (method.invoke(device, transport) as? Boolean) ?: false
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    @SuppressLint("MissingPermission")
    fun disconnectDevice(address: String) {
        val adapter = bluetoothAdapter ?: return
        if (!hasConnectPermission()) return
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        val a2dpOk = invokeProfileMethod(a2dpProxy, "disconnect", device)
        val headsetOk = invokeProfileMethod(headsetProxy, "disconnect", device)
        val leAudioOk = invokeProfileMethod(leAudioProxy, "disconnect", device)
        if (a2dpOk || headsetOk || leAudioOk) {
            setStatus("Disconnecting audio from ${safeName(device) ?: "device"} (voice remotes kept active)…")
        } else {
            setStatus("Use System Bluetooth Settings to disconnect this TV accessory.")
        }
        refreshDevicesAndRoutes()
    }

    @SuppressLint("MissingPermission")
    fun forgetDevice(address: String) {
        val adapter = bluetoothAdapter ?: return
        if (!hasConnectPermission()) return
        val item = _uiState.value.pairedDevices.firstOrNull { it.address == address }
        if (item?.isVoiceRemoteOrHid == true) {
            setStatus("Protected: ${item.name} is your Bluetooth Voice Remote. Use System Settings to unpair.")
            return
        }
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        disconnectDevice(address)
        val removed = runCatching {
            val method = BluetoothDevice::class.java.getMethod("removeBond")
            (method.invoke(device) as? Boolean) ?: true
        }.getOrDefault(false)
        if (removed) {
            discoveredMap.remove(address)
            setStatus("Forgot ${safeName(device) ?: "device"}. Put it back in pairing mode to re-pair.")
        } else {
            setStatus("Open System Bluetooth Settings to forget ${safeName(device) ?: "device"}.")
        }
        refreshDevicesAndRoutes()
    }

    @SuppressLint("MissingPermission")
    fun refreshDevicesAndRoutes() {
        val adapter = bluetoothAdapter
        val supported = adapter != null
        val enabled = runCatching { adapter?.isEnabled == true }.getOrDefault(false)
        val permissionsOk = hasRequiredPermissions()

        val connectedAddresses = resolveConnectedProfileAddresses()
        val pairedList = mutableListOf<BluetoothAudioDeviceItem>()

        if (supported && enabled && hasConnectPermission()) {
            val bonded = runCatching { adapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
            bonded.forEach { dev ->
                val addr = safeAddress(dev) ?: return@forEach
                val btClass = runCatching { dev.bluetoothClass }.getOrNull()
                val uuids = runCatching { dev.uuids?.map { it.uuid.toString() }.orEmpty() }.getOrDefault(emptyList())
                val devType = runCatching { dev.type }.getOrNull()
                val item = BluetoothAudioClassifier.classifyDisplayItem(
                    address = addr,
                    rawName = safeName(dev),
                    majorDeviceClass = btClass?.majorDeviceClass,
                    deviceClass = btClass?.deviceClass,
                    appleManufacturerData = null,
                    rssi = null,
                    bondState = BtBondState.BONDED,
                    isConnectedAudio = connectedAddresses.contains(addr),
                    source = BtDiscoverySource.BONDED,
                    serviceUuids = uuids,
                    deviceType = devType
                )
                pairedList.add(item)
                discoveredMap.remove(addr)
            }
        }

        val nearbyList = discoveredMap.values.map { item ->
            item.copy(isConnectedAudio = connectedAddresses.contains(item.address))
        }

        val connectedItems = (pairedList + nearbyList).filter { it.isConnectedAudio }
        val connectedCount = connectedItems.size
        val connectedNames = connectedItems.map { it.name }.distinct()
        val (routeLabel, activeProduct) = resolveActiveAudioRoute(connectedNames)

        val dualHint = when {
            connectedCount >= 2 ->
                "Dual Bluetooth Active ($connectedCount connected simultaneously)."
            connectedCount == 1 && countBeforeConnectAttempt >= 1 ->
                "This TV hardware only allows 1 Bluetooth audio sink at a time. Tap 'Send Sound to Phone' to stream TV audio to Phone + AirPods over Wi-Fi!"
            else -> _uiState.value.dualAudioHint
        }

        _uiState.value = _uiState.value.copy(
            isBluetoothSupported = supported,
            isBluetoothEnabled = enabled,
            hasPermissions = permissionsOk,
            activeAudioRouteLabel = routeLabel,
            activeBluetoothProductName = activeProduct,
            connectedAudioCount = connectedCount,
            connectedDeviceNames = connectedNames,
            dualAudioHint = dualHint,
            pairedDevices = BluetoothAudioClassifier.sortDevicesForAudioUi(pairedList),
            nearbyDevices = BluetoothAudioClassifier.sortDevicesForAudioUi(nearbyList)
        )
    }

    @SuppressLint("MissingPermission")
    private fun connectAudioProfiles(device: BluetoothDevice) {
        val name = safeName(device) ?: safeAddress(device) ?: "Audio Device"
        // Allow policy/priority on hardware before connecting WITHOUT disconnecting other active headsets
        setConnectionPolicyAllowed(a2dpProxy, device)
        setConnectionPolicyAllowed(headsetProxy, device)
        setConnectionPolicyAllowed(leAudioProxy, device)

        val a2dpOk = invokeProfileMethod(a2dpProxy, "connect", device)
        val headsetOk = invokeProfileMethod(headsetProxy, "connect", device)
        val leAudioOk = invokeProfileMethod(leAudioProxy, "connect", device)

        // Request active route when no other audio headset was already connected (preserving Dual BT attempts)
        if (countBeforeConnectAttempt == 0) {
            invokeProfileMethod(a2dpProxy, "setActiveDevice", device)
            invokeProfileMethod(leAudioProxy, "setActiveDevice", device)
        }

        if (a2dpOk || headsetOk || leAudioOk) {
            val dualNote = if (countBeforeConnectAttempt >= 1) " (attempting Dual Bluetooth)" else ""
            setStatus("Force-connecting audio profiles to $name$dualNote…")
        } else {
            setStatus("$name paired! Tap System Bluetooth Settings if TV doesn't route audio automatically.")
        }

        scope.launch {
            delay(1_400L)
            refreshDevicesAndRoutes()
            delay(1_600L)
            refreshDevicesAndRoutes()
        }
    }

    @SuppressLint("MissingPermission")
    private fun recordClassicDevice(device: BluetoothDevice, rssi: Int?) {
        if (!hasConnectPermission()) return
        val addr = safeAddress(device) ?: return
        val bondState = BluetoothAudioClassifier.mapBondState(
            runCatching { device.bondState }.getOrDefault(BluetoothDevice.BOND_NONE)
        )
        val btClass = runCatching { device.bluetoothClass }.getOrNull()
        val uuids = runCatching { device.uuids?.map { it.uuid.toString() }.orEmpty() }.getOrDefault(emptyList())
        val devType = runCatching { device.type }.getOrNull()
        val item = BluetoothAudioClassifier.classifyDisplayItem(
            address = addr,
            rawName = safeName(device),
            majorDeviceClass = btClass?.majorDeviceClass,
            deviceClass = btClass?.deviceClass,
            appleManufacturerData = null,
            rssi = rssi,
            bondState = bondState,
            isConnectedAudio = resolveConnectedProfileAddresses().contains(addr),
            source = BtDiscoverySource.CLASSIC,
            serviceUuids = uuids,
            deviceType = devType
        )
        discoveredMap[addr] = mergeDevice(discoveredMap[addr], item)
        refreshDevicesAndRoutes()
    }

    @SuppressLint("MissingPermission")
    private fun handleBleResult(result: ScanResult) {
        val device = result.device ?: return
        val addr = safeAddress(device) ?: return
        val appleData = result.scanRecord?.getManufacturerSpecificData(BluetoothAudioClassifier.APPLE_MANUFACTURER_ID)
        val recordName = runCatching { result.scanRecord?.deviceName }.getOrNull()
        val devName = if (hasConnectPermission()) safeName(device) else null
        val bestName = devName ?: recordName
        val btClass = if (hasConnectPermission()) runCatching { device.bluetoothClass }.getOrNull() else null
        val uuids = runCatching {
            result.scanRecord?.serviceUuids?.map { it.uuid.toString() }.orEmpty()
        }.getOrDefault(emptyList())
        val devType = if (hasConnectPermission()) runCatching { device.type }.getOrNull() else BluetoothDevice.DEVICE_TYPE_LE
        val bondState = if (hasConnectPermission()) {
            BluetoothAudioClassifier.mapBondState(
                runCatching { device.bondState }.getOrDefault(BluetoothDevice.BOND_NONE)
            )
        } else {
            BtBondState.NONE
        }

        val item = BluetoothAudioClassifier.classifyDisplayItem(
            address = addr,
            rawName = bestName,
            majorDeviceClass = btClass?.majorDeviceClass,
            deviceClass = btClass?.deviceClass,
            appleManufacturerData = appleData,
            rssi = result.rssi,
            bondState = bondState,
            isConnectedAudio = resolveConnectedProfileAddresses().contains(addr),
            source = BtDiscoverySource.BLE,
            serviceUuids = uuids,
            deviceType = devType
        )
        // Record EVERY BLE device (including generic/Chinese clone AirPods & unnamed accessories)
        discoveredMap[addr] = mergeDevice(discoveredMap[addr], item)
        refreshDevicesAndRoutes()
    }

    private fun mergeDevice(
        existing: BluetoothAudioDeviceItem?,
        incoming: BluetoothAudioDeviceItem
    ): BluetoothAudioDeviceItem {
        if (existing == null) return incoming
        val existingHasRealName = !existing.name.startsWith("Bluetooth Device") &&
            !existing.name.startsWith("BLE Device") &&
            !existing.name.startsWith("Bluetooth Audio") &&
            !existing.name.startsWith("Wireless Earbuds")
        val incomingHasRealName = !incoming.name.startsWith("Bluetooth Device") &&
            !incoming.name.startsWith("BLE Device") &&
            !incoming.name.startsWith("Bluetooth Audio") &&
            !incoming.name.startsWith("Wireless Earbuds")
        return incoming.copy(
            name = if (incomingHasRealName) incoming.name else if (existingHasRealName) existing.name else incoming.name,
            isLikelyAirPods = existing.isLikelyAirPods || incoming.isLikelyAirPods,
            isAudioDevice = existing.isAudioDevice || incoming.isAudioDevice,
            isDualMode = existing.isDualMode || incoming.isDualMode,
            isVoiceRemoteOrHid = (existing.isVoiceRemoteOrHid || incoming.isVoiceRemoteOrHid) && !(existing.isAudioDevice || incoming.isAudioDevice),
            rssi = incoming.rssi ?: existing.rssi
        )
    }

    @SuppressLint("MissingPermission")
    private fun resolveConnectedProfileAddresses(): Set<String> {
        if (!hasConnectPermission()) return emptySet()
        val connected = mutableSetOf<String>()
        runCatching {
            a2dpProxy?.connectedDevices?.forEach { dev ->
                safeAddress(dev)?.let(connected::add)
            }
        }
        runCatching {
            headsetProxy?.connectedDevices?.forEach { dev ->
                safeAddress(dev)?.let(connected::add)
            }
        }
        runCatching {
            leAudioProxy?.connectedDevices?.forEach { dev ->
                safeAddress(dev)?.let(connected::add)
            }
        }
        return connected
    }

    private fun resolveActiveAudioRoute(connectedNames: List<String>): Pair<String, String?> {
        val outputs = runCatching {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        }.getOrDefault(emptyArray())

        val btOutputs = outputs.filter { info ->
            val t = info.type
            t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (t == AudioDeviceInfo.TYPE_BLE_HEADSET || t == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        }
        val namesFromAudio = btOutputs.mapNotNull {
            it.productName?.toString()?.trim()?.takeIf { n -> n.isNotBlank() }
        }.distinct()
        val displayNames = if (connectedNames.isNotEmpty()) connectedNames else namesFromAudio
        return when {
            displayNames.size >= 2 -> {
                "Dual Bluetooth Audio: ${displayNames.take(2).joinToString(" + ")}" to displayNames.joinToString(" + ")
            }
            btOutputs.isNotEmpty() || displayNames.isNotEmpty() -> {
                val product = displayNames.firstOrNull() ?: "Bluetooth Audio"
                "Audio Output: $product (Bluetooth)" to product
            }
            else -> "Audio Output: TV Speaker" to null
        }
    }

    private fun setConnectionPolicyAllowed(proxy: Any?, device: BluetoothDevice) {
        if (proxy == null) return
        // CONNECTION_POLICY_ALLOWED = 100 (API 30+), PRIORITY_ON = 100 (legacy)
        runCatching {
            val policyMethod = proxy.javaClass.getMethod(
                "setConnectionPolicy",
                BluetoothDevice::class.java,
                Int::class.javaPrimitiveType
            )
            policyMethod.invoke(proxy, device, 100)
        }.onFailure {
            runCatching {
                val prioMethod = proxy.javaClass.getMethod(
                    "setPriority",
                    BluetoothDevice::class.java,
                    Int::class.javaPrimitiveType
                )
                prioMethod.invoke(proxy, device, 100)
            }
        }
    }

    private fun invokeProfileMethod(proxy: Any?, methodName: String, device: BluetoothDevice): Boolean {
        if (proxy == null) return false
        return runCatching {
            val method = proxy.javaClass.getMethod(methodName, BluetoothDevice::class.java)
            (method.invoke(proxy, device) as? Boolean) ?: true
        }.getOrDefault(false)
    }

    private fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    private fun safeName(device: BluetoothDevice): String? =
        runCatching { device.name }.getOrNull()

    private fun safeAddress(device: BluetoothDevice): String? =
        runCatching { device.address }.getOrNull()

    @Suppress("DEPRECATION")
    private fun getParcelableDevice(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }

    private fun setStatus(msg: String) {
        _uiState.value = _uiState.value.copy(statusMessage = msg)
    }

    companion object {
        private const val PAIRING_VARIANT_CONSENT = 3
        private const val ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED =
            "android.bluetooth.action.LE_AUDIO_CONNECTION_STATE_CHANGED"
    }
}
