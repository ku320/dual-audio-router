package com.example.dualaudiorouter.model

import android.media.AudioDeviceInfo

enum class DeviceDirection {
    INPUT,
    OUTPUT
}

enum class DeviceCategory {
    WIRED_HEADSET_MIC,
    PHONE_MIC,
    BLUETOOTH_MIC,
    BLUETOOTH_OUTPUT,
    WIRED_HEADPHONES,
    PHONE_SPEAKER,
    PHONE_EARPIECE,
    USB_AUDIO,
    OTHER
}

enum class BluetoothProfileMode(val label: String, val description: String) {
    AUTO(
        label = "Auto",
        description = "Uses Media (A2DP) for output unless a Bluetooth mic or communication endpoint is chosen"
    ),
    MEDIA_A2DP(
        label = "Media (A2DP)",
        description = "Tests high-quality media playback path (MODE_NORMAL + USAGE_MEDIA)"
    ),
    COMMUNICATION_SCO_BLE(
        label = "Communication (SCO/BLE)",
        description = "Tests bidirectional call/voice path (MODE_IN_COMMUNICATION + communication device)"
    )
}

/**
 * Plain integer constants matching [AudioDeviceInfo] types so pure JVM unit tests
 * can exercise classification, filtering, and grouping without Android framework mocks.
 */
object AudioDeviceTypes {
    const val UNKNOWN = 0
    const val BUILTIN_EARPIECE = 1
    const val BUILTIN_SPEAKER = 2
    const val WIRED_HEADSET = 3
    const val WIRED_HEADPHONES = 4
    const val LINE_ANALOG = 5
    const val LINE_DIGITAL = 6
    const val BLUETOOTH_SCO = 7
    const val BLUETOOTH_A2DP = 8
    const val HDMI = 9
    const val HDMI_ARC = 10
    const val USB_DEVICE = 11
    const val USB_ACCESSORY = 12
    const val DOCK = 13
    const val FM = 14
    const val BUILTIN_MIC = 15
    const val FM_TUNER = 16
    const val TV_TUNER = 17
    const val TELEPHONY = 18
    const val AUX_LINE = 19
    const val IP = 20
    const val BUS = 21
    const val USB_HEADSET = 22
    const val HEARING_AID = 23
    const val BUILTIN_SPEAKER_SAFE = 24
    const val REMOTE_SUBMIX = 25
    const val BLE_HEADSET = 26
    const val BLE_SPEAKER = 27
    const val ECHO_REFERENCE = 28
    const val HDMI_EARC = 29
    const val BLE_BROADCAST = 30
}

data class AudioEndpoint(
    val id: Int,
    val direction: DeviceDirection,
    val type: Int,
    val typeLabel: String,
    val rawProductName: String,
    val address: String,
    val sampleRates: List<Int>,
    val channelCounts: List<Int>,
    val encodings: List<Int>,
    val category: DeviceCategory,
    val friendlyName: String,
    val stableKey: String,
    val isVirtualOrInternal: Boolean
) {
    val isBluetooth: Boolean
        get() = type == AudioDeviceTypes.BLUETOOTH_A2DP ||
            type == AudioDeviceTypes.BLUETOOTH_SCO ||
            type == AudioDeviceTypes.BLE_HEADSET ||
            type == AudioDeviceTypes.BLE_SPEAKER ||
            type == AudioDeviceTypes.BLE_BROADCAST ||
            type == AudioDeviceTypes.HEARING_AID

    val isCommunicationOnlyBluetooth: Boolean
        get() = type == AudioDeviceTypes.BLUETOOTH_SCO || type == AudioDeviceTypes.BLE_HEADSET

    val isMediaBluetooth: Boolean
        get() = type == AudioDeviceTypes.BLUETOOTH_A2DP ||
            type == AudioDeviceTypes.BLE_SPEAKER ||
            type == AudioDeviceTypes.BLE_BROADCAST
}

data class AudioDeviceGroup(
    val stableKey: String,
    val direction: DeviceDirection,
    val category: DeviceCategory,
    val displayName: String,
    val subtitle: String,
    val primaryEndpoint: AudioEndpoint,
    val endpoints: List<AudioEndpoint>
) {
    val isBluetooth: Boolean
        get() = endpoints.any { it.isBluetooth }

    val hasMultipleEndpoints: Boolean
        get() = endpoints.size > 1

    fun resolveEndpoint(
        preferredEndpointId: Int? = null,
        profileMode: BluetoothProfileMode = BluetoothProfileMode.AUTO
    ): AudioEndpoint {
        if (preferredEndpointId != null) {
            endpoints.firstOrNull { it.id == preferredEndpointId }?.let { return it }
        }
        if (isBluetooth && endpoints.size > 1) {
            when (profileMode) {
                BluetoothProfileMode.MEDIA_A2DP -> {
                    endpoints.firstOrNull { it.type == AudioDeviceTypes.BLUETOOTH_A2DP }?.let { return it }
                    endpoints.firstOrNull { it.isMediaBluetooth }?.let { return it }
                }
                BluetoothProfileMode.COMMUNICATION_SCO_BLE -> {
                    endpoints.firstOrNull { it.type == AudioDeviceTypes.BLE_HEADSET }?.let { return it }
                    endpoints.firstOrNull { it.type == AudioDeviceTypes.BLUETOOTH_SCO }?.let { return it }
                }
                BluetoothProfileMode.AUTO -> {
                    if (direction == DeviceDirection.OUTPUT) {
                        endpoints.firstOrNull { it.type == AudioDeviceTypes.BLUETOOTH_A2DP }?.let { return it }
                    } else {
                        endpoints.firstOrNull { it.isCommunicationOnlyBluetooth }?.let { return it }
                    }
                }
            }
        }
        return primaryEndpoint
    }
}

object AudioDeviceMapper {

    private val virtualOrInternalTypes = setOf(
        AudioDeviceTypes.UNKNOWN,
        AudioDeviceTypes.TELEPHONY,
        AudioDeviceTypes.REMOTE_SUBMIX,
        AudioDeviceTypes.FM,
        AudioDeviceTypes.FM_TUNER,
        AudioDeviceTypes.TV_TUNER,
        AudioDeviceTypes.IP,
        AudioDeviceTypes.BUS,
        AudioDeviceTypes.BUILTIN_SPEAKER_SAFE,
        AudioDeviceTypes.ECHO_REFERENCE
    )

    fun isVirtualOrInternal(type: Int): Boolean = type in virtualOrInternalTypes

    fun classify(type: Int, direction: DeviceDirection): DeviceCategory = when (type) {
        AudioDeviceTypes.WIRED_HEADSET ->
            if (direction == DeviceDirection.INPUT) DeviceCategory.WIRED_HEADSET_MIC else DeviceCategory.WIRED_HEADPHONES
        AudioDeviceTypes.WIRED_HEADPHONES,
        AudioDeviceTypes.LINE_ANALOG ->
            if (direction == DeviceDirection.INPUT) DeviceCategory.WIRED_HEADSET_MIC else DeviceCategory.WIRED_HEADPHONES
        AudioDeviceTypes.BUILTIN_MIC -> DeviceCategory.PHONE_MIC
        AudioDeviceTypes.BUILTIN_SPEAKER -> DeviceCategory.PHONE_SPEAKER
        AudioDeviceTypes.BUILTIN_EARPIECE -> DeviceCategory.PHONE_EARPIECE
        AudioDeviceTypes.BLUETOOTH_SCO,
        AudioDeviceTypes.BLUETOOTH_A2DP,
        AudioDeviceTypes.BLE_HEADSET,
        AudioDeviceTypes.BLE_SPEAKER,
        AudioDeviceTypes.BLE_BROADCAST,
        AudioDeviceTypes.HEARING_AID ->
            if (direction == DeviceDirection.INPUT) DeviceCategory.BLUETOOTH_MIC else DeviceCategory.BLUETOOTH_OUTPUT
        AudioDeviceTypes.USB_HEADSET,
        AudioDeviceTypes.USB_DEVICE,
        AudioDeviceTypes.USB_ACCESSORY -> DeviceCategory.USB_AUDIO
        else -> DeviceCategory.OTHER
    }

    fun typeLabel(type: Int): String = when (type) {
        AudioDeviceTypes.BUILTIN_EARPIECE -> "Built-in earpiece"
        AudioDeviceTypes.BUILTIN_SPEAKER -> "Built-in speaker"
        AudioDeviceTypes.WIRED_HEADSET -> "Wired headset"
        AudioDeviceTypes.WIRED_HEADPHONES -> "Wired headphones"
        AudioDeviceTypes.LINE_ANALOG -> "Analog line"
        AudioDeviceTypes.LINE_DIGITAL -> "Digital line"
        AudioDeviceTypes.BLUETOOTH_SCO -> "Bluetooth SCO"
        AudioDeviceTypes.BLUETOOTH_A2DP -> "Bluetooth A2DP"
        AudioDeviceTypes.HDMI -> "HDMI"
        AudioDeviceTypes.HDMI_ARC -> "HDMI ARC"
        AudioDeviceTypes.USB_DEVICE -> "USB audio"
        AudioDeviceTypes.USB_ACCESSORY -> "USB accessory"
        AudioDeviceTypes.DOCK -> "Dock"
        AudioDeviceTypes.FM -> "FM"
        AudioDeviceTypes.BUILTIN_MIC -> "Built-in microphone"
        AudioDeviceTypes.FM_TUNER -> "FM tuner"
        AudioDeviceTypes.TV_TUNER -> "TV tuner"
        AudioDeviceTypes.TELEPHONY -> "Telephony"
        AudioDeviceTypes.AUX_LINE -> "Aux line"
        AudioDeviceTypes.IP -> "IP audio"
        AudioDeviceTypes.BUS -> "Audio bus"
        AudioDeviceTypes.USB_HEADSET -> "USB headset"
        AudioDeviceTypes.HEARING_AID -> "Hearing aid"
        AudioDeviceTypes.BUILTIN_SPEAKER_SAFE -> "Safe speaker"
        AudioDeviceTypes.REMOTE_SUBMIX -> "Remote submix"
        AudioDeviceTypes.BLE_HEADSET -> "Bluetooth LE headset"
        AudioDeviceTypes.BLE_SPEAKER -> "Bluetooth LE speaker"
        AudioDeviceTypes.ECHO_REFERENCE -> "Echo reference"
        AudioDeviceTypes.HDMI_EARC -> "HDMI eARC"
        AudioDeviceTypes.BLE_BROADCAST -> "Bluetooth LE broadcast"
        else -> "Type $type"
    }

    fun isDeviceModelLikeName(name: String, deviceModel: String = ""): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return true
        if (deviceModel.isNotBlank() && trimmed.equals(deviceModel.trim(), ignoreCase = true)) {
            return true
        }
        // Common OEM model identifiers (e.g. RMX3870, SM-..., CPH..., Pixel ...) reported by AudioManager
        if (trimmed.matches(Regex("^(RMX|CPH|SM-|M2|2[1-9]0\\d|Pixel|moto)[A-Za-z0-9_-]*$", RegexOption.IGNORE_CASE))) {
            return true
        }
        return false
    }

    fun buildFriendlyName(
        rawProductName: String?,
        type: Int,
        direction: DeviceDirection,
        deviceModel: String = "",
        customName: String? = null
    ): String {
        if (!customName.isNullOrBlank()) return customName.trim()

        val raw = rawProductName?.trim().orEmpty()
        return when (type) {
            AudioDeviceTypes.BUILTIN_MIC -> "Phone microphone"
            AudioDeviceTypes.BUILTIN_SPEAKER -> "Phone speaker"
            AudioDeviceTypes.BUILTIN_EARPIECE -> "Phone earpiece"
            AudioDeviceTypes.WIRED_HEADSET ->
                if (direction == DeviceDirection.INPUT) {
                    if (raw.isNotEmpty() && !isDeviceModelLikeName(raw, deviceModel)) raw else "Wired earphone microphone"
                } else {
                    if (raw.isNotEmpty() && !isDeviceModelLikeName(raw, deviceModel)) raw else "Wired earphones"
                }
            AudioDeviceTypes.WIRED_HEADPHONES,
            AudioDeviceTypes.LINE_ANALOG ->
                if (direction == DeviceDirection.INPUT) "Wired microphone" else "Wired earphones"
            AudioDeviceTypes.BLUETOOTH_A2DP,
            AudioDeviceTypes.BLUETOOTH_SCO,
            AudioDeviceTypes.BLE_HEADSET,
            AudioDeviceTypes.BLE_SPEAKER,
            AudioDeviceTypes.BLE_BROADCAST,
            AudioDeviceTypes.HEARING_AID -> {
                if (raw.isNotEmpty() && !isDeviceModelLikeName(raw, deviceModel)) {
                    raw
                } else {
                    if (direction == DeviceDirection.INPUT) "Bluetooth microphone" else "Bluetooth earbuds"
                }
            }
            AudioDeviceTypes.USB_HEADSET,
            AudioDeviceTypes.USB_DEVICE,
            AudioDeviceTypes.USB_ACCESSORY ->
                if (raw.isNotEmpty() && !isDeviceModelLikeName(raw, deviceModel)) raw else "USB audio device"
            else ->
                if (raw.isNotEmpty() && !isDeviceModelLikeName(raw, deviceModel)) raw else typeLabel(type)
        }
    }

    fun buildStableKey(
        direction: DeviceDirection,
        category: DeviceCategory,
        type: Int,
        rawProductName: String,
        address: String,
        deviceModel: String = ""
    ): String {
        val normalizedAddress = address.trim().lowercase()
        if (normalizedAddress.isNotEmpty()) {
            return "${direction.name}:${category.name}:$normalizedAddress"
        }
        val cleanName = rawProductName.trim().lowercase()
        return when (category) {
            DeviceCategory.PHONE_MIC,
            DeviceCategory.PHONE_SPEAKER,
            DeviceCategory.PHONE_EARPIECE,
            DeviceCategory.WIRED_HEADSET_MIC,
            DeviceCategory.WIRED_HEADPHONES -> "${direction.name}:${category.name}"
            else -> {
                if (cleanName.isNotEmpty() && !isDeviceModelLikeName(cleanName, deviceModel)) {
                    "${direction.name}:${category.name}:$cleanName"
                } else {
                    "${direction.name}:${category.name}:$type"
                }
            }
        }
    }

    fun fromAndroidDevice(
        info: AudioDeviceInfo,
        direction: DeviceDirection,
        deviceModel: String,
        customNames: Map<String, String> = emptyMap()
    ): AudioEndpoint {
        val rawName = info.productName?.toString()?.trim().orEmpty()
        val address = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            info.address.orEmpty()
        } else {
            ""
        }
        val category = classify(info.type, direction)
        val stableKey = buildStableKey(direction, category, info.type, rawName, address, deviceModel)
        val friendly = buildFriendlyName(
            rawProductName = rawName,
            type = info.type,
            direction = direction,
            deviceModel = deviceModel,
            customName = customNames[stableKey]
        )
        return AudioEndpoint(
            id = info.id,
            direction = direction,
            type = info.type,
            typeLabel = typeLabel(info.type),
            rawProductName = rawName,
            address = address,
            sampleRates = info.sampleRates.toList(),
            channelCounts = info.channelCounts.toList(),
            encodings = info.encodings.toList(),
            category = category,
            friendlyName = friendly,
            stableKey = stableKey,
            isVirtualOrInternal = isVirtualOrInternal(info.type)
        )
    }

    fun groupVisibleEndpoints(
        endpoints: List<AudioEndpoint>,
        customNames: Map<String, String> = emptyMap()
    ): List<AudioDeviceGroup> {
        val visible = endpoints.filterNot { it.isVirtualOrInternal }
        val grouped = linkedMapOf<String, MutableList<AudioEndpoint>>()
        for (endpoint in visible) {
            grouped.getOrPut(endpoint.stableKey) { mutableListOf() }.add(endpoint)
        }

        return grouped.entries.map { (stableKey, groupEndpoints) ->
            val primary = pickPrimaryEndpoint(groupEndpoints)
            val displayName = customNames[stableKey]?.takeIf { it.isNotBlank() } ?: primary.friendlyName
            val subtitle = buildGroupSubtitle(primary.category, groupEndpoints)
            AudioDeviceGroup(
                stableKey = stableKey,
                direction = primary.direction,
                category = primary.category,
                displayName = displayName,
                subtitle = subtitle,
                primaryEndpoint = primary,
                endpoints = groupEndpoints
            )
        }.sortedWith(compareBy<AudioDeviceGroup> { categorySortOrder(it.category) }.thenBy { it.displayName })
    }

    private fun pickPrimaryEndpoint(endpoints: List<AudioEndpoint>): AudioEndpoint {
        // Prefer A2DP for Bluetooth output default, SCO/BLE for Bluetooth input, wired headset over generic analog
        return endpoints.firstOrNull { it.direction == DeviceDirection.OUTPUT && it.type == AudioDeviceTypes.BLUETOOTH_A2DP }
            ?: endpoints.firstOrNull { it.direction == DeviceDirection.INPUT && it.type == AudioDeviceTypes.BLUETOOTH_SCO }
            ?: endpoints.firstOrNull { it.type == AudioDeviceTypes.BLE_HEADSET }
            ?: endpoints.first()
    }

    private fun buildGroupSubtitle(category: DeviceCategory, endpoints: List<AudioEndpoint>): String {
        return when (category) {
            DeviceCategory.WIRED_HEADSET_MIC -> "3.5 mm headset microphone"
            DeviceCategory.WIRED_HEADPHONES -> "3.5 mm wired output"
            DeviceCategory.PHONE_MIC ->
                if (endpoints.size > 1) "Built-in microphones (${endpoints.size} endpoints)" else "Built-in phone mic"
            DeviceCategory.PHONE_SPEAKER -> "Built-in loudspeaker"
            DeviceCategory.PHONE_EARPIECE -> "Built-in call earpiece"
            DeviceCategory.BLUETOOTH_MIC -> {
                val profiles = endpoints.map { it.typeLabel }.distinct().joinToString(" · ")
                profiles.ifEmpty { "Bluetooth microphone" }
            }
            DeviceCategory.BLUETOOTH_OUTPUT -> {
                val hasA2dp = endpoints.any { it.type == AudioDeviceTypes.BLUETOOTH_A2DP }
                val hasComm = endpoints.any { it.isCommunicationOnlyBluetooth }
                when {
                    hasA2dp && hasComm -> "Bluetooth · Media (A2DP) & Call (SCO/BLE)"
                    hasA2dp -> "Bluetooth · Media (A2DP)"
                    hasComm -> "Bluetooth · Communication (SCO/BLE)"
                    else -> "Bluetooth audio"
                }
            }
            DeviceCategory.USB_AUDIO -> "USB audio endpoint"
            DeviceCategory.OTHER -> endpoints.firstOrNull()?.typeLabel ?: "Audio device"
        }
    }

    private fun categorySortOrder(category: DeviceCategory): Int = when (category) {
        DeviceCategory.WIRED_HEADSET_MIC -> 0
        DeviceCategory.BLUETOOTH_OUTPUT -> 0
        DeviceCategory.BLUETOOTH_MIC -> 1
        DeviceCategory.WIRED_HEADPHONES -> 1
        DeviceCategory.USB_AUDIO -> 2
        DeviceCategory.PHONE_MIC -> 3
        DeviceCategory.PHONE_SPEAKER -> 3
        DeviceCategory.PHONE_EARPIECE -> 4
        DeviceCategory.OTHER -> 5
    }
}
