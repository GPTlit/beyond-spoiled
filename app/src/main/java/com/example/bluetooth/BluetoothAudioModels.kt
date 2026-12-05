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
    val deviceTypeLabel: String
)

data class BluetoothAudioUiState(
    val isBluetoothSupported: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val hasPermissions: Boolean = false,
    val isScanning: Boolean = false,
    val scanPhaseLabel: String = "",
    val activeAudioRouteLabel: String = "TV Speaker",
    val activeBluetoothProductName: String? = null,
    val statusMessage: String? = null,
    val pairedDevices: List<BluetoothAudioDeviceItem> = emptyList(),
    val nearbyDevices: List<BluetoothAudioDeviceItem> = emptyList()
)

object BluetoothAudioClassifier {
    const val APPLE_MANUFACTURER_ID = 0x004C

    private val appleNameKeywords = listOf("airpods", "beats", "powerbeats", "studio buds", "solo")
    private val audioNameKeywords = listOf(
        "airpods", "pods", "buds", "headphone", "headset", "earphone", "earbud",
        "speaker", "soundbar", "sony", "bose", "jbl", "marshall", "sennheiser",
        "ankersoundcore", "soundcore", "skullcandy", "audio", "wh-", "wf-"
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
        appleManufacturerData: ByteArray?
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
        val lower = deviceName?.lowercase().orEmpty()
        return audioNameKeywords.any { lower.contains(it) }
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
        source: BtDiscoverySource
    ): BluetoothAudioDeviceItem {
        val isAirPods = isLikelyAirPodsOrAppleAudio(rawName, appleManufacturerData)
        val isAudio = isLikelyAudioDevice(rawName, majorDeviceClass, deviceClass, appleManufacturerData)
        val macTail = address.takeLast(5)
        val cleanName = rawName?.trim()?.takeIf { it.isNotBlank() } ?: when {
            isAirPods -> "AirPods ($macTail)"
            isAudio -> "Bluetooth Audio ($macTail)"
            else -> "Bluetooth Device ($macTail)"
        }
        val label = when {
            isAirPods -> "AirPods / Apple Audio"
            majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO &&
                deviceClass == BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER -> "Bluetooth Speaker"
            isAudio -> "Headphones / Audio"
            majorDeviceClass == BluetoothClass.Device.Major.PERIPHERAL -> "Remote / Accessory"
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
            deviceTypeLabel = label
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
                .thenByDescending { it.rssi ?: -120 }
                .thenBy { it.name.lowercase() }
        )
    }
}
