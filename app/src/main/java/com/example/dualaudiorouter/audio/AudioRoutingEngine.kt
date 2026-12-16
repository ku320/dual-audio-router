package com.example.dualaudiorouter.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import com.example.dualaudiorouter.model.ActualRouteInfo
import com.example.dualaudiorouter.model.AudioDeviceGroup
import com.example.dualaudiorouter.model.AudioDeviceTypes
import com.example.dualaudiorouter.model.AudioEndpoint
import com.example.dualaudiorouter.model.AudioTestMode
import com.example.dualaudiorouter.model.BluetoothProfileMode
import com.example.dualaudiorouter.model.DeviceCategory
import com.example.dualaudiorouter.model.DeviceDirection
import com.example.dualaudiorouter.model.RouteVerificationStatus
import com.example.dualaudiorouter.model.RouteVerifier
import com.example.dualaudiorouter.model.RoutingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AudioProfileDecision(
    val useCommunicationMode: Boolean,
    val audioMode: Int,
    val audioSource: Int,
    val useCommunicationUsage: Boolean,
    val reason: String
)

object AudioProfilePolicy {
    fun resolve(
        requestedInput: AudioEndpoint?,
        requestedOutput: AudioEndpoint?,
        profileMode: BluetoothProfileMode
    ): AudioProfileDecision {
        val useComm = when (profileMode) {
            BluetoothProfileMode.MEDIA_A2DP -> false
            BluetoothProfileMode.COMMUNICATION_SCO_BLE -> true
            BluetoothProfileMode.AUTO -> {
                val inputNeedsComm = requestedInput?.isCommunicationOnlyBluetooth == true
                val outputNeedsComm = requestedOutput?.isCommunicationOnlyBluetooth == true ||
                    requestedOutput?.category == DeviceCategory.PHONE_EARPIECE
                inputNeedsComm || outputNeedsComm
            }
        }

        return if (useComm) {
            AudioProfileDecision(
                useCommunicationMode = true,
                audioMode = AudioManager.MODE_IN_COMMUNICATION,
                audioSource = if (requestedInput?.category == DeviceCategory.WIRED_HEADSET_MIC) {
                    MediaRecorder.AudioSource.MIC
                } else {
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION
                },
                useCommunicationUsage = true,
                reason = "Communication profile (${profileMode.label})"
            )
        } else {
            AudioProfileDecision(
                useCommunicationMode = false,
                audioMode = AudioManager.MODE_NORMAL,
                audioSource = MediaRecorder.AudioSource.MIC,
                useCommunicationUsage = false,
                reason = "Media profile (${profileMode.label})"
            )
        }
    }
}

class AudioRoutingEngine(
    context: Context,
    private val deviceManager: AudioDeviceManager,
    private val scope: CoroutineScope
) {
    private val audioManager = deviceManager.getAudioManager()
    private val recorder = AudioRecorder()
    private val playback = AudioPlayback()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _state = MutableStateFlow(RoutingState())
    val state: StateFlow<RoutingState> = _state.asStateFlow()

    private var savedMode: Int? = null
    private var savedSpeakerphone: Boolean? = null
    private var probeJob: Job? = null

    fun selectInputGroup(group: AudioDeviceGroup) {
        stopAllAudio()
        val endpoint = group.resolveEndpoint(profileMode = _state.value.bluetoothProfileMode)
        _state.update { current ->
            current.copy(
                selectedInputKey = group.stableKey,
                selectedInputEndpointId = endpoint.id,
                requestedInput = endpoint,
                verificationStatus = if (current.testMode == AudioTestMode.OFF) {
                    RouteVerificationStatus.IDLE
                } else {
                    current.verificationStatus
                }
            )
        }
        appendLog("Selected input: ${group.displayName} (${endpoint.typeLabel}, id=${endpoint.id})")
    }

    fun selectOutputGroup(group: AudioDeviceGroup) {
        stopAllAudio()
        val endpoint = group.resolveEndpoint(profileMode = _state.value.bluetoothProfileMode)
        _state.update { current ->
            current.copy(
                selectedOutputKey = group.stableKey,
                selectedOutputEndpointId = endpoint.id,
                requestedOutput = endpoint,
                verificationStatus = if (current.testMode == AudioTestMode.OFF) {
                    RouteVerificationStatus.IDLE
                } else {
                    current.verificationStatus
                }
            )
        }
        appendLog("Selected output: ${group.displayName} (${endpoint.typeLabel}, id=${endpoint.id})")
    }

    fun selectSpecificEndpoint(endpoint: AudioEndpoint) {
        stopAllAudio()
        _state.update { current ->
            if (endpoint.direction == DeviceDirection.INPUT) {
                current.copy(
                    selectedInputKey = endpoint.stableKey,
                    selectedInputEndpointId = endpoint.id,
                    requestedInput = endpoint
                )
            } else {
                current.copy(
                    selectedOutputKey = endpoint.stableKey,
                    selectedOutputEndpointId = endpoint.id,
                    requestedOutput = endpoint
                )
            }
        }
        appendLog("Selected ${endpoint.direction.name.lowercase()} endpoint: ${endpoint.typeLabel} (id=${endpoint.id})")
    }

    fun setBluetoothProfileMode(
        mode: BluetoothProfileMode,
        inputGroups: List<AudioDeviceGroup>,
        outputGroups: List<AudioDeviceGroup>
    ) {
        stopAllAudio()
        val current = _state.value
        val inGroup = inputGroups.firstOrNull { it.stableKey == current.selectedInputKey }
        val outGroup = outputGroups.firstOrNull { it.stableKey == current.selectedOutputKey }
        val resolvedIn = inGroup?.resolveEndpoint(profileMode = mode) ?: current.requestedInput
        val resolvedOut = outGroup?.resolveEndpoint(profileMode = mode) ?: current.requestedOutput

        _state.update {
            it.copy(
                bluetoothProfileMode = mode,
                selectedInputEndpointId = resolvedIn?.id,
                selectedOutputEndpointId = resolvedOut?.id,
                requestedInput = resolvedIn,
                requestedOutput = resolvedOut,
                verificationStatus = RouteVerificationStatus.IDLE,
                statusMessage = "Bluetooth profile set to ${mode.label}. Tap Apply Route to verify."
            )
        }
        appendLog("Bluetooth profile changed to ${mode.label}")
    }

    fun syncAvailableDevices(snapshot: DeviceDiscoverySnapshot) {
        val current = _state.value
        val matchedInGroup = snapshot.inputGroups.firstOrNull { it.stableKey == current.selectedInputKey }
            ?: snapshot.inputGroups.firstOrNull()
        val matchedOutGroup = snapshot.outputGroups.firstOrNull { it.stableKey == current.selectedOutputKey }
            ?: snapshot.outputGroups.firstOrNull()

        val resolvedIn = matchedInGroup?.resolveEndpoint(
            preferredEndpointId = current.selectedInputEndpointId,
            profileMode = current.bluetoothProfileMode
        )
        val resolvedOut = matchedOutGroup?.resolveEndpoint(
            preferredEndpointId = current.selectedOutputEndpointId,
            profileMode = current.bluetoothProfileMode
        )

        val previousReqIn = current.requestedInput
        val previousReqOut = current.requestedOutput
        val inputDisconnected = previousReqIn != null &&
            snapshot.rawInputs.none { it.id == previousReqIn.id }
        val outputDisconnected = previousReqOut != null &&
            snapshot.rawOutputs.none { it.id == previousReqOut.id }

        _state.update {
            it.copy(
                selectedInputKey = matchedInGroup?.stableKey,
                selectedOutputKey = matchedOutGroup?.stableKey,
                selectedInputEndpointId = resolvedIn?.id,
                selectedOutputEndpointId = resolvedOut?.id,
                requestedInput = resolvedIn,
                requestedOutput = resolvedOut,
                actualRoute = it.actualRoute.copy(
                    communicationDevice = snapshot.communicationDevice,
                    audioMode = snapshot.audioMode
                )
            )
        }

        if ((inputDisconnected || outputDisconnected) && (current.testMode != AudioTestMode.OFF || current.isProbing)) {
            appendLog("Active device disconnected (${snapshot.lastEventMessage}); stopping audio test.")
            stopAllAudio(restoreMode = true)
            _state.update {
                it.copy(
                    verificationStatus = RouteVerificationStatus.FAILED,
                    failureMessage = "Selected audio device disconnected (${snapshot.lastEventMessage}).",
                    statusMessage = "Audio test stopped after device disconnection."
                )
            }
        }
    }

    fun applySelectionsFromPreferences(inputKey: String?, outputKey: String?, snapshot: DeviceDiscoverySnapshot) {
        val inGroup = inputKey?.let { key -> snapshot.inputGroups.firstOrNull { it.stableKey == key } }
            ?: snapshot.inputGroups.firstOrNull()
        val outGroup = outputKey?.let { key -> snapshot.outputGroups.firstOrNull { it.stableKey == key } }
            ?: snapshot.outputGroups.firstOrNull()
        val mode = _state.value.bluetoothProfileMode
        val resolvedIn = inGroup?.resolveEndpoint(profileMode = mode)
        val resolvedOut = outGroup?.resolveEndpoint(profileMode = mode)

        _state.update {
            it.copy(
                selectedInputKey = inGroup?.stableKey,
                selectedOutputKey = outGroup?.stableKey,
                selectedInputEndpointId = resolvedIn?.id,
                selectedOutputEndpointId = resolvedOut?.id,
                requestedInput = resolvedIn,
                requestedOutput = resolvedOut
            )
        }
    }

    fun setMonitorVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _state.update { it.copy(monitorVolume = clamped) }
        if (_state.value.testMode == AudioTestMode.LIVE_MONITOR || _state.value.isPlayingBack) {
            playback.setVolume(clamped)
        }
    }

    fun applyAndVerifyRoute(hasRecordPermission: Boolean) {
        val current = _state.value
        val reqIn = current.requestedInput
        val reqOut = current.requestedOutput

        if (reqIn == null || reqOut == null) {
            _state.update {
                it.copy(
                    verificationStatus = RouteVerificationStatus.FAILED,
                    failureMessage = "Select both a microphone input and an audio output before applying.",
                    statusMessage = "Missing input or output selection."
                )
            }
            return
        }

        if (!hasRecordPermission) {
            _state.update {
                it.copy(
                    verificationStatus = RouteVerificationStatus.FAILED,
                    failureMessage = "Microphone permission is required to verify input routing with AudioRecord.",
                    statusMessage = "Grant microphone permission to apply and verify the route."
                )
            }
            return
        }

        val inputInfo = deviceManager.findInputDeviceInfo(reqIn.id)
        val outputInfo = deviceManager.findOutputDeviceInfo(reqOut.id)
        if (inputInfo == null || outputInfo == null) {
            _state.update {
                it.copy(
                    verificationStatus = RouteVerificationStatus.FAILED,
                    failureMessage = "One of the selected endpoints is no longer connected.",
                    statusMessage = "Refresh devices and re-select endpoints."
                )
            }
            return
        }

        stopAllAudio()

        // If an audio test is already running, re-apply configuration directly
        if (current.testMode == AudioTestMode.LIVE_MONITOR) {
            startLiveMonitor(hasRecordPermission = true)
            return
        }

        _state.update {
            it.copy(
                isProbing = true,
                actualRoute = ActualRouteInfo(),
                verificationStatus = RouteVerificationStatus.APPLYING,
                failureMessage = null,
                statusMessage = "Applying ${reqIn.friendlyName} -> ${reqOut.friendlyName}..."
            )
        }

        val profile = AudioProfilePolicy.resolve(reqIn, reqOut, current.bluetoothProfileMode)
        applyAudioManagerProfile(profile, outputInfo)
        appendLog("Applied ${profile.reason}: mode=${audioManager.mode}, reqIn=${reqIn.id}, reqOut=${reqOut.id}")

        probeJob = scope.launch {
            try {
                var latestActualIn: AudioDeviceInfo? = null
                var latestActualOut: AudioDeviceInfo? = null

                val trackOk = playback.startLiveStream(
                    sampleRateHz = 48000,
                    preferredDevice = outputInfo,
                    useCommunicationUsage = profile.useCommunicationUsage,
                    initialVolume = 0f,
                    onRoutedDeviceChanged = { dev -> latestActualOut = dev },
                    onError = { err -> appendLog("Output probe note: $err") }
                )

                // Write a brief silent frame so Android activates the output audio path and computes routedDevice
                if (trackOk) {
                    playback.writeLiveFrame(ShortArray(1024), 1024)
                }

                val recordOk = recorder.start(
                    scope = scope,
                    preferredDevice = inputInfo,
                    audioSource = profile.audioSource,
                    recordToBuffer = false,
                    onRoutedDeviceChanged = { dev -> latestActualIn = dev },
                    onLevelUpdate = { },
                    onAudioFrame = null,
                    onError = { err -> appendLog("Input probe note: $err") }
                )

                delay(350)

                val resolvedInInfo = recorder.currentRoutedDevice() ?: latestActualIn
                val resolvedOutInfo = playback.currentRoutedDevice() ?: latestActualOut

                val actualInEndpoint = deviceManager.mapAndroidDevice(resolvedInInfo, DeviceDirection.INPUT)
                val actualOutEndpoint = deviceManager.mapAndroidDevice(resolvedOutInfo, DeviceDirection.OUTPUT)

                recorder.stop()
                playback.stop()

                if (!recordOk && !trackOk) {
                    _state.update {
                        it.copy(
                            verificationStatus = RouteVerificationStatus.FAILED,
                            failureMessage = "Could not start verification streams on this device.",
                            statusMessage = "Verification failed."
                        )
                    }
                    return@launch
                }

                updateVerificationState(
                    reqIn = reqIn,
                    reqOut = reqOut,
                    actualIn = actualInEndpoint,
                    actualOut = actualOutEndpoint,
                    sampleRateHz = recorder.activeSampleRateHz
                )
            } finally {
                // Cancellation cleanup belongs to stopAllAudio; do not stop a newer session.
                if (isActive) {
                    playback.stop()
                    recorder.stop()
                    restoreAudioConfiguration()
                    _state.update { it.copy(isProbing = false) }
                }
            }
        }
    }

    fun startRecordTest(hasRecordPermission: Boolean) {
        if (!hasRecordPermission) {
            _state.update {
                it.copy(
                    verificationStatus = RouteVerificationStatus.FAILED,
                    failureMessage = "Microphone permission is required for recording.",
                    statusMessage = "Grant microphone permission first."
                )
            }
            return
        }

        val current = _state.value
        val reqIn = current.requestedInput
        val reqOut = current.requestedOutput
        if (reqIn == null || reqOut == null) {
            _state.update {
                it.copy(
                    failureMessage = "Select both an input and output device first.",
                    statusMessage = "Select input and output devices."
                )
            }
            return
        }

        stopAllAudio(restoreMode = false)

        val inputInfo = deviceManager.findInputDeviceInfo(reqIn.id)
        val outputInfo = deviceManager.findOutputDeviceInfo(reqOut.id)
        if (inputInfo == null || outputInfo == null) {
            reportSessionFailure("Selected endpoint disconnected. Refresh and select devices again.")
            return
        }
        val profile = AudioProfilePolicy.resolve(reqIn, reqOut, current.bluetoothProfileMode)
        applyAudioManagerProfile(profile, outputInfo)

        _state.update {
            it.copy(
                testMode = AudioTestMode.RECORD_AND_PLAYBACK,
                actualRoute = ActualRouteInfo(),
                isRecording = true,
                isPlayingBack = false,
                failureMessage = null,
                verificationStatus = RouteVerificationStatus.APPLYING,
                statusMessage = "Recording from ${reqIn.friendlyName}..."
            )
        }

        val started = recorder.start(
            scope = scope,
            preferredDevice = inputInfo,
            audioSource = profile.audioSource,
            recordToBuffer = true,
            onRoutedDeviceChanged = { dev ->
                val actualIn = deviceManager.mapAndroidDevice(dev, DeviceDirection.INPUT)
                val inputOk = actualIn != null && actualIn.id == reqIn.id
                _state.update { s ->
                    s.copy(
                        actualRoute = s.actualRoute.copy(
                            routedInput = actualIn,
                            sampleRateHz = recorder.activeSampleRateHz,
                            inputBufferBytes = recorder.activeBufferSizeBytes,
                            audioMode = audioManager.mode
                        ),
                        verificationStatus = if (inputOk) s.verificationStatus else RouteVerificationStatus.MISMATCH,
                        failureMessage = if (!inputOk && actualIn != null) {
                            "Requested input '${reqIn.friendlyName}', but Android routed '${actualIn.friendlyName}' (${actualIn.typeLabel})."
                        } else {
                            s.failureMessage
                        }
                    )
                }
            },
            onLevelUpdate = { metrics ->
                _state.update {
                    it.copy(
                        micAmplitude = metrics.normalizedAmplitude,
                        micPeakDb = metrics.peakDb,
                        recordedDurationMs = recorder.getRecordedDurationMs(),
                        hasRecordedClip = recorder.hasRecordedClip()
                    )
                }
            },
            onError = { err ->
                if (err.contains("setPreferredDevice")) appendLog(err) else scope.launch { reportSessionFailure("Recorder error: $err") }
            }
        )

        if (!started) {
            _state.update {
                it.copy(
                    testMode = AudioTestMode.OFF,
                    isRecording = false,
                    verificationStatus = RouteVerificationStatus.FAILED
                )
            }
        } else {
            appendLog("Started recording test (preferred input=${reqIn.typeLabel}, id=${reqIn.id})")
        }
    }

    fun stopRecordingAndPlay() {
        val current = _state.value
        val actualInDuringRecord = deviceManager.mapAndroidDevice(
            recorder.currentRoutedDevice(),
            DeviceDirection.INPUT
        ) ?: current.actualRoute.routedInput

        recorder.stop()
        val (samples, rate) = recorder.getRecordedClip()
        val durationMs = recorder.getRecordedDurationMs()

        _state.update {
            it.copy(
                isRecording = false,
                micAmplitude = 0f,
                micPeakDb = -60f,
                hasRecordedClip = samples.isNotEmpty(),
                recordedDurationMs = durationMs
            )
        }

        if (samples.isEmpty()) {
            _state.update {
                it.copy(
                    testMode = AudioTestMode.OFF,
                    statusMessage = "No audio samples were captured."
                )
            }
            return
        }

        playRecordedClip(actualInDuringRecord)
    }

    fun playRecordedClip(overrideActualInput: AudioEndpoint? = null) {
        val current = _state.value
        val (samples, rate) = recorder.getRecordedClip()
        if (samples.isEmpty()) {
            _state.update { it.copy(statusMessage = "Record a short clip first to play it back.") }
            return
        }

        val reqIn = current.requestedInput
        val reqOut = current.requestedOutput
        if (reqOut == null) {
            _state.update { it.copy(failureMessage = "Select an output device to play the recording.") }
            return
        }

        val outputInfo = deviceManager.findOutputDeviceInfo(reqOut.id)
        if (outputInfo == null) {
            reportSessionFailure("Selected endpoint disconnected. Refresh and select devices again.")
            return
        }
        val profile = AudioProfilePolicy.resolve(reqIn, reqOut, current.bluetoothProfileMode)
        applyAudioManagerProfile(profile, outputInfo)

        _state.update {
            it.copy(
                testMode = AudioTestMode.RECORD_AND_PLAYBACK,
                isPlayingBack = true,
                statusMessage = "Playing recorded clip to ${reqOut.friendlyName}..."
            )
        }

        val started = playback.playRecordedClip(
            scope = scope,
            samples = samples,
            sampleRateHz = rate,
            preferredDevice = outputInfo,
            useCommunicationUsage = profile.useCommunicationUsage,
            volume = 0.85f,
            onRoutedDeviceChanged = { dev ->
                val actualOut = deviceManager.mapAndroidDevice(dev, DeviceDirection.OUTPUT)
                val actualIn = overrideActualInput ?: _state.value.actualRoute.routedInput
                updateVerificationState(
                    reqIn = reqIn,
                    reqOut = reqOut,
                    actualIn = actualIn,
                    actualOut = actualOut,
                    sampleRateHz = rate
                )
            },
            onCompleted = {
                playback.stop()
                _state.update {
                    it.copy(
                        isPlayingBack = false,
                        testMode = AudioTestMode.OFF
                    )
                }
                appendLog("Completed recorded clip playback.")
            },
            onError = { err ->
                appendLog("Playback error: $err")
                _state.update {
                    it.copy(
                        isPlayingBack = false,
                        testMode = AudioTestMode.OFF,
                        failureMessage = err,
                        verificationStatus = RouteVerificationStatus.FAILED
                    )
                }
            }
        )
        if (!started) reportSessionFailure("Recorded clip playback could not start.")
    }

    fun startLiveMonitor(hasRecordPermission: Boolean) {
        if (!hasRecordPermission) {
            _state.update {
                it.copy(
                    verificationStatus = RouteVerificationStatus.FAILED,
                    failureMessage = "Microphone permission is required for live monitoring.",
                    statusMessage = "Grant microphone permission first."
                )
            }
            return
        }

        val current = _state.value
        val reqIn = current.requestedInput
        val reqOut = current.requestedOutput
        if (reqIn == null || reqOut == null) {
            _state.update {
                it.copy(
                    verificationStatus = RouteVerificationStatus.FAILED,
                    failureMessage = "Select both an input and output device first."
                )
            }
            return
        }

        stopAllAudio(restoreMode = false)

        val inputInfo = deviceManager.findInputDeviceInfo(reqIn.id)
        val outputInfo = deviceManager.findOutputDeviceInfo(reqOut.id)
        if (inputInfo == null || outputInfo == null) {
            reportSessionFailure("Selected endpoint disconnected. Refresh and select devices again.")
            return
        }
        val profile = AudioProfilePolicy.resolve(reqIn, reqOut, current.bluetoothProfileMode)
        applyAudioManagerProfile(profile, outputInfo)

        // Start live monitoring at low volume to reduce acoustic feedback
        val safeInitialVolume = current.monitorVolume.coerceAtMost(0.35f)
        _state.update {
            it.copy(
                monitorVolume = safeInitialVolume,
                testMode = AudioTestMode.LIVE_MONITOR,
                actualRoute = ActualRouteInfo(),
                isRecording = true,
                isPlayingBack = true,
                failureMessage = null,
                verificationStatus = RouteVerificationStatus.APPLYING,
                statusMessage = "Live monitoring active (starting at ${(safeInitialVolume * 100).toInt()}% volume)..."
            )
        }

        val recOk = recorder.start(
            scope = scope,
            preferredDevice = inputInfo,
            audioSource = profile.audioSource,
            recordToBuffer = false,
            onRoutedDeviceChanged = { dev ->
                val actualIn = deviceManager.mapAndroidDevice(dev, DeviceDirection.INPUT)
                val latestOut = _state.value.actualRoute.routedOutput
                updateVerificationState(
                    reqIn = reqIn,
                    reqOut = reqOut,
                    actualIn = actualIn,
                    actualOut = latestOut,
                    sampleRateHz = recorder.activeSampleRateHz
                )
            },
            onLevelUpdate = { metrics ->
                _state.update {
                    it.copy(
                        micAmplitude = metrics.normalizedAmplitude,
                        micPeakDb = metrics.peakDb
                    )
                }
            },
            onAudioFrame = { frame, count ->
                playback.writeLiveFrame(frame, count)
            },
            onError = { err ->
                if (err.contains("setPreferredDevice")) appendLog(err) else scope.launch { reportSessionFailure("Live monitor input error: $err") }
            }
        )

        if (!recOk) {
            stopAllAudio(restoreMode = true)
            return
        }

        val playOk = playback.startLiveStream(
            sampleRateHz = recorder.activeSampleRateHz,
            preferredDevice = outputInfo,
            useCommunicationUsage = profile.useCommunicationUsage,
            initialVolume = safeInitialVolume,
            onRoutedDeviceChanged = { dev ->
                val actualOut = deviceManager.mapAndroidDevice(dev, DeviceDirection.OUTPUT)
                val latestIn = _state.value.actualRoute.routedInput
                updateVerificationState(
                    reqIn = reqIn,
                    reqOut = reqOut,
                    actualIn = latestIn,
                    actualOut = actualOut,
                    sampleRateHz = recorder.activeSampleRateHz
                )
            },
            onError = { err ->
                if (err.contains("setPreferredDevice")) appendLog(err) else scope.launch { reportSessionFailure("Live monitor output error: $err") }
            }
        )

        if (!playOk) {
            stopAllAudio(restoreMode = true)
            return
        }

        appendLog("Started live monitor at ${(safeInitialVolume * 100).toInt()}% volume (${profile.reason})")
    }

    fun stopAllAudio(restoreMode: Boolean = true) {
        probeJob?.cancel()
        probeJob = null
        playback.stop()
        recorder.stop()
        if (restoreMode) {
            restoreAudioConfiguration()
        }
        _state.update {
            it.copy(
                testMode = AudioTestMode.OFF,
                isProbing = false,
                isRecording = false,
                isPlayingBack = false,
                micAmplitude = 0f,
                micPeakDb = -60f,
                statusMessage = if (it.verificationStatus == RouteVerificationStatus.VERIFIED_MATCH) {
                    it.statusMessage
                } else {
                    "Audio test stopped."
                }
            )
        }
    }

    fun reportSessionFailure(message: String) {
        stopAllAudio()
        appendLog(message)
        _state.update { it.copy(verificationStatus = RouteVerificationStatus.FAILED, failureMessage = message, statusMessage = message) }
    }

    fun release() {
        stopAllAudio(restoreMode = true)
    }

    private fun updateVerificationState(
        reqIn: AudioEndpoint?,
        reqOut: AudioEndpoint?,
        actualIn: AudioEndpoint?,
        actualOut: AudioEndpoint?,
        sampleRateHz: Int
    ) {
        val result = RouteVerifier.evaluate(reqIn, reqOut, actualIn, actualOut)
        val commDevice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val info = audioManager.communicationDevice
            val dir = if (info?.isSink == true) DeviceDirection.OUTPUT else DeviceDirection.INPUT
            deviceManager.mapAndroidDevice(info, dir)
        } else {
            null
        }

        @Suppress("DEPRECATION")
        val scoOn = audioManager.isBluetoothScoOn
        @Suppress("DEPRECATION")
        val speakerOn = audioManager.isSpeakerphoneOn

        _state.update { current ->
            current.copy(
                verificationStatus = result.status,
                statusMessage = result.summary,
                failureMessage = result.failureDetail,
                actualRoute = ActualRouteInfo(
                    routedInput = actualIn,
                    routedOutput = actualOut,
                    communicationDevice = commDevice,
                    audioMode = audioManager.mode,
                    sampleRateHz = sampleRateHz,
                    inputBufferBytes = recorder.activeBufferSizeBytes,
                    outputBufferBytes = playback.activeBufferSizeBytes,
                    bluetoothScoActive = scoOn,
                    speakerphoneOn = speakerOn
                )
            )
        }

        appendLog(
            "Verification=${result.status.name} | req=(${reqIn?.typeLabel}#${reqIn?.id} -> ${reqOut?.typeLabel}#${reqOut?.id}) | " +
                "actual=(${actualIn?.typeLabel}#${actualIn?.id} -> ${actualOut?.typeLabel}#${actualOut?.id})"
        )
    }

    private fun applyAudioManagerProfile(profile: AudioProfileDecision, outputInfo: AudioDeviceInfo?) {
        if (savedMode == null) {
            savedMode = audioManager.mode
            @Suppress("DEPRECATION")
            savedSpeakerphone = audioManager.isSpeakerphoneOn
        }

        try {
            audioManager.mode = profile.audioMode
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (profile.useCommunicationMode && outputInfo != null) {
                    val accepted = audioManager.setCommunicationDevice(outputInfo)
                    appendLog("setCommunicationDevice(${outputInfo.id}) -> $accepted")
                } else {
                    audioManager.clearCommunicationDevice()
                }
            } else {
                @Suppress("DEPRECATION")
                if (profile.useCommunicationMode && outputInfo?.type == AudioDeviceTypes.BLUETOOTH_SCO) {
                    audioManager.isSpeakerphoneOn = false
                    audioManager.startBluetoothSco()
                    audioManager.isBluetoothScoOn = true
                } else if (profile.useCommunicationMode && outputInfo?.type == AudioDeviceTypes.BUILTIN_SPEAKER) {
                    audioManager.isBluetoothScoOn = false
                    audioManager.stopBluetoothSco()
                    audioManager.isSpeakerphoneOn = true
                } else {
                    audioManager.isBluetoothScoOn = false
                    audioManager.stopBluetoothSco()
                    audioManager.isSpeakerphoneOn = false
                }
            }
        } catch (t: Throwable) {
            appendLog("AudioManager profile switch warning: ${t.message ?: t::class.java.simpleName}")
        }
    }

    fun restoreAudioConfiguration() {
        val prevMode = savedMode ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
                // Removing our request lets Android restore policy/other clients.
                // communicationDevice is an effective device, not proof of our ownership.
            } else {
                @Suppress("DEPRECATION")
                run {
                    audioManager.isBluetoothScoOn = false
                    audioManager.stopBluetoothSco()
                    savedSpeakerphone?.let { audioManager.isSpeakerphoneOn = it }
                }
            }
            audioManager.mode = prevMode
            appendLog("Restored previous AudioManager mode=$prevMode")
        } catch (t: Throwable) {
            appendLog("Restore AudioManager warning: ${t.message ?: t::class.java.simpleName}")
        } finally {
            savedMode = null
            savedSpeakerphone = null
        }
    }

    private fun appendLog(line: String) {
        android.util.Log.i("DualAudioRouter", line)
        val stamp = timeFormat.format(Date())
        val entry = "[$stamp] $line"
        _state.update { current ->
            val updated = (current.diagnosticLogs + entry).takeLast(120)
            current.copy(diagnosticLogs = updated)
        }
    }
}
