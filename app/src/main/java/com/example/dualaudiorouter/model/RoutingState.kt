package com.example.dualaudiorouter.model

import android.media.AudioManager

enum class AudioTestMode(val label: String) {
    OFF("Idle"),
    RECORD_AND_PLAYBACK("Record & Playback"),
    LIVE_MONITOR("Live Monitor")
}

enum class RouteVerificationStatus(val label: String) {
    IDLE("Not applied"),
    APPLYING("Applying & verifying route..."),
    VERIFIED_MATCH("Verified: actual route matches request"),
    MISMATCH("Route mismatch: Android overrode requested route"),
    FAILED("Routing failed")
}

enum class ThemePreference(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

data class ActualRouteInfo(
    val routedInput: AudioEndpoint? = null,
    val routedOutput: AudioEndpoint? = null,
    val communicationDevice: AudioEndpoint? = null,
    val audioMode: Int = AudioManager.MODE_NORMAL,
    val sampleRateHz: Int = 48000,
    val inputBufferBytes: Int = 0,
    val outputBufferBytes: Int = 0,
    val bluetoothScoActive: Boolean = false,
    val speakerphoneOn: Boolean = false
) {
    val audioModeLabel: String
        get() = when (audioMode) {
            AudioManager.MODE_NORMAL -> "MODE_NORMAL"
            AudioManager.MODE_RINGTONE -> "MODE_RINGTONE"
            AudioManager.MODE_IN_CALL -> "MODE_IN_CALL"
            AudioManager.MODE_IN_COMMUNICATION -> "MODE_IN_COMMUNICATION"
            AudioManager.MODE_CALL_SCREENING -> "MODE_CALL_SCREENING"
            else -> "MODE_$audioMode"
        }
}

data class RoutingState(
    val selectedInputKey: String? = null,
    val selectedOutputKey: String? = null,
    val selectedInputEndpointId: Int? = null,
    val selectedOutputEndpointId: Int? = null,
    val bluetoothProfileMode: BluetoothProfileMode = BluetoothProfileMode.AUTO,
    val requestedInput: AudioEndpoint? = null,
    val requestedOutput: AudioEndpoint? = null,
    val verificationStatus: RouteVerificationStatus = RouteVerificationStatus.IDLE,
    val statusMessage: String = "Select input and output devices, then tap Apply Route.",
    val failureMessage: String? = null,
    val testMode: AudioTestMode = AudioTestMode.OFF,
    val isProbing: Boolean = false,
    val isRecording: Boolean = false,
    val isPlayingBack: Boolean = false,
    val hasRecordedClip: Boolean = false,
    val recordedDurationMs: Long = 0L,
    val micAmplitude: Float = 0f,
    val micPeakDb: Float = -60f,
    val monitorVolume: Float = DEFAULT_MONITOR_VOLUME,
    val actualRoute: ActualRouteInfo = ActualRouteInfo(),
    val diagnosticLogs: List<String> = emptyList()
) {
    companion object {
        const val DEFAULT_MONITOR_VOLUME = 0.20f
    }
}

data class RouteVerificationResult(
    val status: RouteVerificationStatus,
    val summary: String,
    val failureDetail: String? = null
)

object RouteVerifier {
    /**
     * Never reports [RouteVerificationStatus.VERIFIED_MATCH] unless both actual routed
     * endpoints from AudioRecord.getRoutedDevice() and AudioTrack.getRoutedDevice()
     * match the requested endpoints.
     */
    fun evaluate(
        requestedInput: AudioEndpoint?,
        requestedOutput: AudioEndpoint?,
        actualInput: AudioEndpoint?,
        actualOutput: AudioEndpoint?
    ): RouteVerificationResult {
        if (requestedInput == null || requestedOutput == null) {
            return RouteVerificationResult(
                status = RouteVerificationStatus.FAILED,
                summary = "Both an input device and an output device must be selected.",
                failureDetail = "Missing requested input or output device."
            )
        }
        if (actualInput == null && actualOutput == null) {
            return RouteVerificationResult(
                status = RouteVerificationStatus.FAILED,
                summary = "Unable to observe active routed devices from Android audio streams.",
                failureDetail = "AudioRecord.routedDevice and AudioTrack.routedDevice both returned null."
            )
        }
        if (actualInput == null) {
            return RouteVerificationResult(
                status = RouteVerificationStatus.MISMATCH,
                summary = "Output routed, but active input device could not be verified.",
                failureDetail = "Requested input '${requestedInput.friendlyName}' (${requestedInput.typeLabel}), actual input was null."
            )
        }
        if (actualOutput == null) {
            return RouteVerificationResult(
                status = RouteVerificationStatus.MISMATCH,
                summary = "Input routed, but active output device could not be verified.",
                failureDetail = "Requested output '${requestedOutput.friendlyName}' (${requestedOutput.typeLabel}), actual output was null."
            )
        }

        val inputMatches = actualInput.id == requestedInput.id
        val outputMatches = actualOutput.id == requestedOutput.id

        if (inputMatches && outputMatches) {
            return RouteVerificationResult(
                status = RouteVerificationStatus.VERIFIED_MATCH,
                summary = "Verified: ${actualInput.friendlyName} -> ${actualOutput.friendlyName}",
                failureDetail = null
            )
        }

        val mismatches = buildList {
            if (!inputMatches) {
                add(
                    "Input requested '${requestedInput.friendlyName}' (${requestedInput.typeLabel}, id=${requestedInput.id}) " +
                        "but Android routed '${actualInput.friendlyName}' (${actualInput.typeLabel}, id=${actualInput.id})."
                )
            }
            if (!outputMatches) {
                add(
                    "Output requested '${requestedOutput.friendlyName}' (${requestedOutput.typeLabel}, id=${requestedOutput.id}) " +
                        "but Android routed '${actualOutput.friendlyName}' (${actualOutput.typeLabel}, id=${actualOutput.id})."
                )
            }
        }

        val hint = if (requestedInput.category == DeviceCategory.WIRED_HEADSET_MIC &&
            requestedOutput.isBluetooth &&
            actualInput.isBluetooth
        ) {
            " Android forced Bluetooth mic during communication routing instead of keeping the 3.5 mm headset mic."
        } else if (requestedInput.category == DeviceCategory.WIRED_HEADSET_MIC &&
            requestedOutput.isBluetooth &&
            actualOutput.category == DeviceCategory.WIRED_HEADPHONES
        ) {
            " Android kept audio on the wired headset instead of routing output to Bluetooth."
        } else {
            ""
        }

        return RouteVerificationResult(
            status = RouteVerificationStatus.MISMATCH,
            summary = "Requested route was overridden by Android audio policy.",
            failureDetail = mismatches.joinToString(" ") + hint
        )
    }
}
