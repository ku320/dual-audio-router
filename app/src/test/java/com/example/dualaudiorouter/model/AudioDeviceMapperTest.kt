package com.example.dualaudiorouter.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioDeviceMapperTest {

    @Test
    fun `replaces RMX3870 model names with friendly labels for built-in devices`() {
        assertEquals(
            "Phone microphone",
            AudioDeviceMapper.buildFriendlyName("RMX3870", AudioDeviceTypes.BUILTIN_MIC, DeviceDirection.INPUT, "RMX3870")
        )
        assertEquals(
            "Phone speaker",
            AudioDeviceMapper.buildFriendlyName("RMX3870", AudioDeviceTypes.BUILTIN_SPEAKER, DeviceDirection.OUTPUT, "RMX3870")
        )
        assertEquals(
            "Phone earpiece",
            AudioDeviceMapper.buildFriendlyName("RMX3870", AudioDeviceTypes.BUILTIN_EARPIECE, DeviceDirection.OUTPUT, "RMX3870")
        )
    }

    @Test
    fun `preserves real bluetooth product name`() {
        val label = AudioDeviceMapper.buildFriendlyName(
            rawProductName = "Realme Buds T200x",
            type = AudioDeviceTypes.BLUETOOTH_A2DP,
            direction = DeviceDirection.OUTPUT,
            deviceModel = "RMX3870"
        )
        assertEquals("Realme Buds T200x", label)
    }

    @Test
    fun `filters virtual and internal devices while grouping bluetooth endpoints`() {
        val btAddress = "AA:BB:CC:11:22:33"
        val a2dpKey = AudioDeviceMapper.buildStableKey(
            DeviceDirection.OUTPUT,
            DeviceCategory.BLUETOOTH_OUTPUT,
            AudioDeviceTypes.BLUETOOTH_A2DP,
            "Realme Buds T200x",
            btAddress,
            "RMX3870"
        )
        val scoKey = AudioDeviceMapper.buildStableKey(
            DeviceDirection.OUTPUT,
            DeviceCategory.BLUETOOTH_OUTPUT,
            AudioDeviceTypes.BLUETOOTH_SCO,
            "Realme Buds T200x",
            btAddress,
            "RMX3870"
        )
        assertEquals(a2dpKey, scoKey)

        val endpoints = listOf(
            AudioEndpoint(
                id = 10,
                direction = DeviceDirection.OUTPUT,
                type = AudioDeviceTypes.BLUETOOTH_A2DP,
                typeLabel = "Bluetooth A2DP",
                rawProductName = "Realme Buds T200x",
                address = btAddress,
                sampleRates = listOf(48000),
                channelCounts = listOf(2),
                encodings = emptyList(),
                category = DeviceCategory.BLUETOOTH_OUTPUT,
                friendlyName = "Realme Buds T200x",
                stableKey = a2dpKey,
                isVirtualOrInternal = false
            ),
            AudioEndpoint(
                id = 11,
                direction = DeviceDirection.OUTPUT,
                type = AudioDeviceTypes.BLUETOOTH_SCO,
                typeLabel = "Bluetooth SCO",
                rawProductName = "Realme Buds T200x",
                address = btAddress,
                sampleRates = listOf(16000),
                channelCounts = listOf(1),
                encodings = emptyList(),
                category = DeviceCategory.BLUETOOTH_OUTPUT,
                friendlyName = "Realme Buds T200x",
                stableKey = scoKey,
                isVirtualOrInternal = false
            ),
            AudioEndpoint(
                id = 99,
                direction = DeviceDirection.OUTPUT,
                type = AudioDeviceTypes.TELEPHONY,
                typeLabel = "Telephony",
                rawProductName = "RMX3870",
                address = "",
                sampleRates = emptyList(),
                channelCounts = emptyList(),
                encodings = emptyList(),
                category = DeviceCategory.OTHER,
                friendlyName = "Telephony",
                stableKey = "OUTPUT:OTHER:18",
                isVirtualOrInternal = AudioDeviceMapper.isVirtualOrInternal(AudioDeviceTypes.TELEPHONY)
            )
        )

        val groups = AudioDeviceMapper.groupVisibleEndpoints(endpoints)
        assertEquals(1, groups.size)
        val btGroup = groups.first()
        assertEquals("Realme Buds T200x", btGroup.displayName)
        assertTrue(btGroup.hasMultipleEndpoints)
        assertEquals(2, btGroup.endpoints.size)
        assertEquals(10, btGroup.resolveEndpoint(profileMode = BluetoothProfileMode.MEDIA_A2DP).id)
        assertEquals(11, btGroup.resolveEndpoint(profileMode = BluetoothProfileMode.COMMUNICATION_SCO_BLE).id)
        assertFalse(groups.any { it.primaryEndpoint.id == 99 })
    }

    @Test
    fun `stable keys remain identical even when Android reassigns numeric IDs`() {
        val key1 = AudioDeviceMapper.buildStableKey(
            DeviceDirection.INPUT,
            DeviceCategory.WIRED_HEADSET_MIC,
            AudioDeviceTypes.WIRED_HEADSET,
            "RMX3870",
            "",
            "RMX3870"
        )
        val key2 = AudioDeviceMapper.buildStableKey(
            DeviceDirection.INPUT,
            DeviceCategory.WIRED_HEADSET_MIC,
            AudioDeviceTypes.WIRED_HEADSET,
            "RMX3870",
            "",
            "RMX3870"
        )
        val btKey = AudioDeviceMapper.buildStableKey(
            DeviceDirection.OUTPUT,
            DeviceCategory.BLUETOOTH_OUTPUT,
            AudioDeviceTypes.BLUETOOTH_A2DP,
            "Realme Buds T200x",
            "11:22:33:44:55:66",
            "RMX3870"
        )
        assertEquals(key1, key2)
        assertNotEquals(key1, btKey)
    }
}
