package com.example.bluetooth

import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice

enum class BtDiscoverySource {
    BONDED,
    CLASSIC,
    BLE
}

enum class BtBondState {
    NONE,
    BONDING,
    BONDED
}

data class BluetoothAudioDeviceItem(
    val address: String,
    val name: String,
    val isLikelyAirPods: Boolean,
    val isAudioDevice: Boolean,
    val rssi: Int?,
    val bondState: BtBondState,
    val isConnectedAudio: Boolean,
    val source: BtDiscoverySource,
    val deviceTypeLabel: String,
    val isBleDevice: Boolean = false,
    val isDualMode: Boolean = false,
    val isVoiceRemoteOrHid: Boolean = false
)

data class BluetoothAudioUiState(
    val isBluetoothSupported: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val hasPermissions: Boolean = false,
    val isScanning: Boolean = false,
    val scanPhaseLabel: String = "",
    val activeAudioRouteLabel: String = "TV Speaker",
    val activeBluetoothProductName: String? = null,
    val connectedAudioCount: Int = 0,
    val connectedDeviceNames: List<String> = emptyList(),
    val dualAudioHint: String? = null,
    val statusMessage: String? = null,
    val pairedDevices: List<BluetoothAudioDeviceItem> = emptyList(),
    val nearbyDevices: List<BluetoothAudioDeviceItem> = emptyList()
)

object BluetoothAudioClassifier {
    const val APPLE_MANUFACTURER_ID = 0x004C

    private val appleNameKeywords = listOf("airpods", "beats", "powerbeats", "studio buds", "solo")
    private val audioNameKeywords = listOf(
        "airpods", "pods", "buds", "tws", "pro 2", "pro2", "pro 3", "i12", "i99", "a6s", "f9",
        "headphone", "headset", "earphone", "earbud", "speaker", "soundbar", "soundcore",
        "sony", "bose", "jbl", "marshall", "sennheiser", "skullcandy", "audio", "wh-", "wf-",
        "qcy", "haylou", "edifier", "baseus", "ugreen", "anker", "xiaomi", "redmi", "realme",
        "lenovo", "tozo", "jabra", "oneplus", "galaxy buds", "freebuds", "wireless", "bt-"
    )
    private val voiceRemoteKeywords = listOf(
        "remote", "voice", "rcu", "controller", "gamepad", "keyboard", "mouse", "mi rc", "shield"
    )
    private val audioServiceUuidPrefixes = listOf(
        "0000110b", // A2DP Audio Sink
        "0000110d", // Advanced Audio Distribution
        "00001108", // Headset
        "0000111e", // Handsfree
        "0000184e", // ASCS LE Audio
        "0000184d", // PACS LE Audio
        "00001850", // BASS LE Audio
        "00001853", // TMAP LE Audio
        "00001846", // CSIS Coordinated Set (Dual earbuds)
        "00001844"  // Volume Control Service
    )
    private val hidServiceUuidPrefixes = listOf(
        "00001124", // Classic HID
        "00001812"  // BLE HID over GATT (Voice Remotes)
    )

    fun isLikelyAirPodsOrAppleAudio(
        deviceName: String?,
        appleManufacturerData: ByteArray?
    ): Boolean {
        val lower = deviceName?.lowercase().orEmpty()
        if (appleNameKeywords.any { lower.contains(it) }) {
            return true
        }
        if (appleManufacturerData != null && appleManufacturerData.isNotEmpty()) {
            // Apple Continuity / Proximity Pairing type 0x07 = AirPods & Beats audio accessories
            val packetType = appleManufacturerData[0].toInt() and 0xFF
            if (packetType == 0x07 || packetType == 0x12) {
                return true
            }
        }
        return false
    }

    fun isLikelyAudioDevice(
        deviceName: String?,
        majorDeviceClass: Int?,
        deviceClass: Int?,
        appleManufacturerData: ByteArray?,
        serviceUuids: List<String> = emptyList()
    ): Boolean {
        if (isLikelyAirPodsOrAppleAudio(deviceName, appleManufacturerData)) return true
        if (majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO) return true
        if (deviceClass == BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET ||
            deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES ||
            deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE ||
            deviceClass == BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER ||
            deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO ||
            deviceClass == BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO
        ) {
            return true
        }
        if (serviceUuids.any { uuid ->
                val norm = uuid.lowercase()
                audioServiceUuidPrefixes.any { norm.startsWith(it) }
            }
        ) {
            return true
        }
        val lower = deviceName?.lowercase().orEmpty()
        return audioNameKeywords.any { lower.contains(it) }
    }

    fun isLikelyVoiceRemoteOrHid(
        deviceName: String?,
        majorDeviceClass: Int?,
        serviceUuids: List<String> = emptyList()
    ): Boolean {
        if (majorDeviceClass == BluetoothClass.Device.Major.PERIPHERAL) return true
        if (serviceUuids.any { uuid ->
                val norm = uuid.lowercase()
                hidServiceUuidPrefixes.any { norm.startsWith(it) }
            }
        ) {
            return true
        }
        val lower = deviceName?.lowercase().orEmpty()
        return voiceRemoteKeywords.any { lower.contains(it) }
    }

    fun classifyDisplayItem(
        address: String,
        rawName: String?,
        majorDeviceClass: Int?,
        deviceClass: Int?,
        appleManufacturerData: ByteArray?,
        rssi: Int?,
        bondState: BtBondState,
        isConnectedAudio: Boolean,
        source: BtDiscoverySource,
        serviceUuids: List<String> = emptyList(),
        deviceType: Int? = null
    ): BluetoothAudioDeviceItem {
        val isAirPods = isLikelyAirPodsOrAppleAudio(rawName, appleManufacturerData)
        val isAudio = isLikelyAudioDevice(rawName, majorDeviceClass, deviceClass, appleManufacturerData, serviceUuids)
        val isVoiceRemote = !isAudio && isLikelyVoiceRemoteOrHid(rawName, majorDeviceClass, serviceUuids)
        val isBle = source == BtDiscoverySource.BLE ||
            deviceType == BluetoothDevice.DEVICE_TYPE_LE
        val isDual = deviceType == BluetoothDevice.DEVICE_TYPE_DUAL
        val macTail = address.takeLast(5)
        val cleanName = rawName?.trim()?.takeIf { it.isNotBlank() } ?: when {
            isAirPods -> "AirPods ($macTail)"
            isAudio -> "Wireless Earbuds ($macTail)"
            isVoiceRemote -> "Voice Remote ($macTail)"
            isBle -> "BLE Device ($macTail)"
            else -> "Bluetooth Device ($macTail)"
        }
        val label = when {
            isAirPods -> "AirPods / Apple Audio"
            majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO &&
                deviceClass == BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER -> "Bluetooth Speaker"
            isAudio && isDual -> "Dual-Mode Buds / Audio"
            isAudio && isBle -> "BLE Audio / Earbuds"
            isAudio -> "Headphones / Earbuds"
            isVoiceRemote -> "Voice Remote / HID"
            isDual -> "Dual-Mode Bluetooth"
            isBle -> "BLE Accessory / Buds"
            else -> "Bluetooth Device"
        }
        return BluetoothAudioDeviceItem(
            address = address,
            name = cleanName,
            isLikelyAirPods = isAirPods,
            isAudioDevice = isAudio,
            rssi = rssi,
            bondState = bondState,
            isConnectedAudio = isConnectedAudio,
            source = source,
            deviceTypeLabel = label,
            isBleDevice = isBle,
            isDualMode = isDual,
            isVoiceRemoteOrHid = isVoiceRemote
        )
    }

    fun mapBondState(androidBondState: Int): BtBondState = when (androidBondState) {
        BluetoothDevice.BOND_BONDED -> BtBondState.BONDED
        BluetoothDevice.BOND_BONDING -> BtBondState.BONDING
        else -> BtBondState.NONE
    }

    fun sortDevicesForAudioUi(items: List<BluetoothAudioDeviceItem>): List<BluetoothAudioDeviceItem> {
        return items.sortedWith(
            compareByDescending<BluetoothAudioDeviceItem> { it.isConnectedAudio }
                .thenByDescending { it.isLikelyAirPods }
                .thenByDescending { it.isAudioDevice }
                .thenByDescending { !it.name.startsWith("BLE Device") && !it.name.startsWith("Bluetooth Device") }
                .thenBy { it.isVoiceRemoteOrHid }
                .thenByDescending { it.rssi ?: -120 }
                .thenBy { it.name.lowercase() }
        )
    }
}
