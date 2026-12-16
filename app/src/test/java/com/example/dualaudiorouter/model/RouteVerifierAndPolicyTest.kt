package com.example.dualaudiorouter.model

import android.media.AudioManager
import android.media.MediaRecorder
import com.example.dualaudiorouter.audio.AudioMetrics
import com.example.dualaudiorouter.audio.AudioProfilePolicy
import com.example.dualaudiorouter.data.CustomNameCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteVerifierAndPolicyTest {

    private fun endpoint(
        id: Int,
        direction: DeviceDirection,
        type: Int,
        category: DeviceCategory,
        name: String
    ) = AudioEndpoint(
        id = id,
        direction = direction,
        type = type,
        typeLabel = AudioDeviceMapper.typeLabel(type),
        rawProductName = name,
        address = "",
        sampleRates = listOf(48000),
        channelCounts = listOf(1),
        encodings = emptyList(),
        category = category,
        friendlyName = name,
        stableKey = "${direction.name}:${category.name}:$id",
        isVirtualOrInternal = false
    )

    @Test
    fun `verifier reports VERIFIED_MATCH only when both input and output IDs match`() {
        val wiredMic = endpoint(5, DeviceDirection.INPUT, AudioDeviceTypes.WIRED_HEADSET, DeviceCategory.WIRED_HEADSET_MIC, "Wired earphone microphone")
        val budsOut = endpoint(12, DeviceDirection.OUTPUT, AudioDeviceTypes.BLUETOOTH_A2DP, DeviceCategory.BLUETOOTH_OUTPUT, "Realme Buds T200x")

        val result = RouteVerifier.evaluate(wiredMic, budsOut, wiredMic, budsOut)
        assertEquals(RouteVerificationStatus.VERIFIED_MATCH, result.status)
        assertNull(result.failureDetail)
    }

    @Test
    fun `verifier reports MISMATCH when Android forces bluetooth mic instead of wired mic`() {
        val wiredMic = endpoint(5, DeviceDirection.INPUT, AudioDeviceTypes.WIRED_HEADSET, DeviceCategory.WIRED_HEADSET_MIC, "Wired earphone microphone")
        val budsMic = endpoint(13, DeviceDirection.INPUT, AudioDeviceTypes.BLUETOOTH_SCO, DeviceCategory.BLUETOOTH_MIC, "Realme Buds T200x")
        val budsOut = endpoint(12, DeviceDirection.OUTPUT, AudioDeviceTypes.BLUETOOTH_A2DP, DeviceCategory.BLUETOOTH_OUTPUT, "Realme Buds T200x")

        val result = RouteVerifier.evaluate(wiredMic, budsOut, budsMic, budsOut)
        assertEquals(RouteVerificationStatus.MISMATCH, result.status)
        assertNotNull(result.failureDetail)
        assertTrue(result.failureDetail!!.contains("3.5 mm headset mic"))
    }

    @Test
    fun `verifier never reports success when actual devices are null`() {
        val wiredMic = endpoint(5, DeviceDirection.INPUT, AudioDeviceTypes.WIRED_HEADSET, DeviceCategory.WIRED_HEADSET_MIC, "Wired earphone microphone")
        val budsOut = endpoint(12, DeviceDirection.OUTPUT, AudioDeviceTypes.BLUETOOTH_A2DP, DeviceCategory.BLUETOOTH_OUTPUT, "Realme Buds T200x")

        val result = RouteVerifier.evaluate(wiredMic, budsOut, null, budsOut)
        assertEquals(RouteVerificationStatus.MISMATCH, result.status)

        val bothNull = RouteVerifier.evaluate(wiredMic, budsOut, null, null)
        assertEquals(RouteVerificationStatus.FAILED, bothNull.status)
    }

    @Test
    fun `profile policy separates A2DP media and communication SCO modes`() {
        val wiredMic = endpoint(5, DeviceDirection.INPUT, AudioDeviceTypes.WIRED_HEADSET, DeviceCategory.WIRED_HEADSET_MIC, "Wired earphone microphone")
        val budsA2dp = endpoint(12, DeviceDirection.OUTPUT, AudioDeviceTypes.BLUETOOTH_A2DP, DeviceCategory.BLUETOOTH_OUTPUT, "Realme Buds T200x")
        val budsSco = endpoint(14, DeviceDirection.OUTPUT, AudioDeviceTypes.BLUETOOTH_SCO, DeviceCategory.BLUETOOTH_OUTPUT, "Realme Buds T200x")

        val autoDecision = AudioProfilePolicy.resolve(wiredMic, budsA2dp, BluetoothProfileMode.AUTO)
        assertEquals(AudioManager.MODE_NORMAL, autoDecision.audioMode)
        assertEquals(MediaRecorder.AudioSource.MIC, autoDecision.audioSource)
        assertEquals(false, autoDecision.useCommunicationMode)

        val commDecision = AudioProfilePolicy.resolve(wiredMic, budsSco, BluetoothProfileMode.COMMUNICATION_SCO_BLE)
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, commDecision.audioMode)
        assertEquals(true, commDecision.useCommunicationMode)
    }

    @Test
    fun `audio metrics computes silence and signal amplitude accurately`() {
        val silent = AudioMetrics.computeLevel(ShortArray(256), 256)
        assertEquals(0f, silent.normalizedAmplitude, 0.0001f)
        assertEquals(-60f, silent.peakDb, 0.1f)

        val loud = AudioMetrics.computeLevel(ShortArray(256) { 12000 }, 256)
        assertEquals(1f, loud.normalizedAmplitude, 0.001f)
        assertTrue(loud.peakDb > -10f && loud.peakDb <= 0f)
    }

    @Test
    fun `custom name codec round trips names safely`() {
        val input = mapOf(
            "OUTPUT:BLUETOOTH_OUTPUT:aa:bb:cc" to "Realme Buds T200x",
            "INPUT:WIRED_HEADSET_MIC" to "3.5mm Mic"
        )
        val decoded = CustomNameCodec.decode(CustomNameCodec.encode(input))
        assertEquals(input, decoded)
    }
}
