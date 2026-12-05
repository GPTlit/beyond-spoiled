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
 * Manages Classic BR/EDR discovery, BLE AirPods beacon scanning, bonding, and A2DP/Headset
 * audio profile connections for Android TV devices where the stock accessory UI skips AirPods.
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
    private var pendingConnectAddress: String? = null

    private val discoveredMap = LinkedHashMap<String, BluetoothAudioDeviceItem>()

    private val _uiState = MutableStateFlow(BluetoothAudioUiState())
    val uiState: StateFlow<BluetoothAudioUiState> = _uiState.asStateFlow()

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            when (profile) {
                BluetoothProfile.A2DP -> a2dpProxy = proxy as? BluetoothA2dp
                BluetoothProfile.HEADSET -> headsetProxy = proxy as? BluetoothHeadset
            }
            refreshDevicesAndRoutes()
        }

        override fun onServiceDisconnected(profile: Int) {
            when (profile) {
                BluetoothProfile.A2DP -> a2dpProxy = null
                BluetoothProfile.HEADSET -> headsetProxy = null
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
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    refreshDevicesAndRoutes()
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    if (_uiState.value.scanPhaseLabel == "Scanning Bluetooth Audio…") {
                        _uiState.value = _uiState.value.copy(scanPhaseLabel = "Scanning AirPods / BLE…")
                    }
                }
                BluetoothDevice.ACTION_FOUND -> {
                    val device = getParcelableDevice(intent) ?: return
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
                        .takeIf { it != Short.MIN_VALUE }?.toInt()
                    recordClassicDevice(device, rssi)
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
                        setStatus("Pairing timed out. Ensure AirPods are flashing white and retry.")
                    }
                    refreshDevicesAndRoutes()
                }
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> {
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
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(appContext, btReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        audioManager?.registerAudioDeviceCallback(audioDeviceCallback, null)

        if (hasConnectPermission()) {
            runCatching {
                bluetoothAdapter?.getProfileProxy(appContext, profileListener, BluetoothProfile.A2DP)
                bluetoothAdapter?.getProfileProxy(appContext, profileListener, BluetoothProfile.HEADSET)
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
        }
        a2dpProxy = null
        headsetProxy = null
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
            setStatus("Grant Nearby Devices access so Beyond can find AirPods.")
            return
        }
        if (!adapter.isEnabled) {
            refreshDevicesAndRoutes()
            setStatus("Turn on Bluetooth first to scan for AirPods.")
            return
        }

        stopScan()
        discoveredMap.clear()
        refreshDevicesAndRoutes()

        // Sequential discovery required by Android Connectivity docs:
        // Phase 1: Classic BR/EDR inquiry (finds AirPods A2DP headset profile in pairing mode)
        // Phase 2: BLE scan (finds Apple 0x004C AirPods proximity beacons & LE Audio devices)
        scanJob = scope.launch {
            _uiState.value = _uiState.value.copy(
                isScanning = true,
                scanPhaseLabel = "Scanning Bluetooth Audio…",
                statusMessage = "Keep AirPods case open and hold setup button until LED flashes white."
            )
            val classicStarted = runCatching {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
                adapter.startDiscovery()
            }.getOrDefault(false)

            delay(if (classicStarted) 9_000L else 1_200L)

            runCatching {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
            }

            _uiState.value = _uiState.value.copy(scanPhaseLabel = "Scanning AirPods / BLE…")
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
        val displayName = safeName(device) ?: address
        val bondState = runCatching { device.bondState }.getOrDefault(BluetoothDevice.BOND_NONE)

        if (bondState != BluetoothDevice.BOND_BONDED) {
            pendingConnectAddress = address
            val started = runCatching { device.createBond() }.getOrDefault(false)
            if (started) {
                setStatus("Pairing with $displayName… Check TV prompt if shown.")
            } else {
                pendingConnectAddress = null
                setStatus("TV firmware blocked app-initiated pairing. Tap System Bluetooth Settings below.")
            }
            refreshDevicesAndRoutes()
        } else {
            connectAudioProfiles(device)
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnectDevice(address: String) {
        val adapter = bluetoothAdapter ?: return
        if (!hasConnectPermission()) return
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        val a2dpOk = invokeProfileMethod(a2dpProxy, "disconnect", device)
        val headsetOk = invokeProfileMethod(headsetProxy, "disconnect", device)
        if (a2dpOk || headsetOk) {
            setStatus("Disconnecting ${safeName(device) ?: "device"}…")
        } else {
            setStatus("Use System Bluetooth Settings to disconnect this TV accessory.")
        }
        refreshDevicesAndRoutes()
    }

    @SuppressLint("MissingPermission")
    fun forgetDevice(address: String) {
        val adapter = bluetoothAdapter ?: return
        if (!hasConnectPermission()) return
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        disconnectDevice(address)
        val removed = runCatching {
            val method = BluetoothDevice::class.java.getMethod("removeBond")
            (method.invoke(device) as? Boolean) ?: true
        }.getOrDefault(false)
        if (removed) {
            discoveredMap.remove(address)
            setStatus("Forgot ${safeName(device) ?: "device"}. Put AirPods back in pairing mode to re-pair.")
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
                val item = BluetoothAudioClassifier.classifyDisplayItem(
                    address = addr,
                    rawName = safeName(dev),
                    majorDeviceClass = btClass?.majorDeviceClass,
                    deviceClass = btClass?.deviceClass,
                    appleManufacturerData = null,
                    rssi = null,
                    bondState = BtBondState.BONDED,
                    isConnectedAudio = connectedAddresses.contains(addr),
                    source = BtDiscoverySource.BONDED
                )
                pairedList.add(item)
                discoveredMap.remove(addr)
            }
        }

        val nearbyList = discoveredMap.values.map { item ->
            item.copy(isConnectedAudio = connectedAddresses.contains(item.address))
        }

        val (routeLabel, activeProduct) = resolveActiveAudioRoute()

        _uiState.value = _uiState.value.copy(
            isBluetoothSupported = supported,
            isBluetoothEnabled = enabled,
            hasPermissions = permissionsOk,
            activeAudioRouteLabel = routeLabel,
            activeBluetoothProductName = activeProduct,
            pairedDevices = BluetoothAudioClassifier.sortDevicesForAudioUi(pairedList),
            nearbyDevices = BluetoothAudioClassifier.sortDevicesForAudioUi(nearbyList)
        )
    }

    @SuppressLint("MissingPermission")
    private fun connectAudioProfiles(device: BluetoothDevice) {
        val name = safeName(device) ?: "Audio Device"
        val a2dpOk = invokeProfileMethod(a2dpProxy, "connect", device)
        val headsetOk = invokeProfileMethod(headsetProxy, "connect", device)
        if (a2dpOk || headsetOk) {
            setStatus("Connecting audio to $name…")
        } else {
            setStatus("$name paired! If TV doesn't switch audio automatically, tap System Bluetooth Settings.")
        }
        scope.launch {
            delay(1_200L)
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
        val item = BluetoothAudioClassifier.classifyDisplayItem(
            address = addr,
            rawName = safeName(device),
            majorDeviceClass = btClass?.majorDeviceClass,
            deviceClass = btClass?.deviceClass,
            appleManufacturerData = null,
            rssi = rssi,
            bondState = bondState,
            isConnectedAudio = resolveConnectedProfileAddresses().contains(addr),
            source = BtDiscoverySource.CLASSIC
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
            source = BtDiscoverySource.BLE
        )
        // Prioritize audio / AirPods beacons and named BLE devices to avoid cluttering with unnamed TV remotes
        val existing = discoveredMap[addr]
        if (existing != null || item.isAudioDevice || item.isLikelyAirPods || bestName != null) {
            discoveredMap[addr] = mergeDevice(existing, item)
            refreshDevicesAndRoutes()
        }
    }

    private fun mergeDevice(
        existing: BluetoothAudioDeviceItem?,
        incoming: BluetoothAudioDeviceItem
    ): BluetoothAudioDeviceItem {
        if (existing == null) return incoming
        return incoming.copy(
            name = if (!existing.name.startsWith("Bluetooth Device") && !existing.name.startsWith("Bluetooth Audio")) {
                existing.name
            } else {
                incoming.name
            },
            isLikelyAirPods = existing.isLikelyAirPods || incoming.isLikelyAirPods,
            isAudioDevice = existing.isAudioDevice || incoming.isAudioDevice,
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
        return connected
    }

    private fun resolveActiveAudioRoute(): Pair<String, String?> {
        val outputs = runCatching {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        }.getOrDefault(emptyArray())

        val btOutput = outputs.firstOrNull { info ->
            val t = info.type
            t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (t == AudioDeviceInfo.TYPE_BLE_HEADSET || t == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        }
        return if (btOutput != null) {
            val product = btOutput.productName?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"
            "Audio Output: $product (Bluetooth)" to product
        } else {
            "Audio Output: TV Speaker" to null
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
}
