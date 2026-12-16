package com.example.dualaudiorouter.viewmodel

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.dualaudiorouter.audio.AudioRuntime
import com.example.dualaudiorouter.service.AudioRoutingService
import com.example.dualaudiorouter.audio.DeviceDiscoverySnapshot
import com.example.dualaudiorouter.data.PreferencesRepository
import com.example.dualaudiorouter.data.UserPreferences
import com.example.dualaudiorouter.model.AudioDeviceGroup
import com.example.dualaudiorouter.model.AudioEndpoint
import com.example.dualaudiorouter.model.BluetoothProfileMode
import com.example.dualaudiorouter.model.RoutingState
import com.example.dualaudiorouter.model.ThemePreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AudioRouterUiState(
    val discovery: DeviceDiscoverySnapshot = DeviceDiscoverySnapshot(),
    val routing: RoutingState = RoutingState(),
    val preferences: UserPreferences = UserPreferences(),
    val hasRecordAudioPermission: Boolean = false
) {
    val selectedInputGroup: AudioDeviceGroup?
        get() = discovery.inputGroups.firstOrNull { it.stableKey == routing.selectedInputKey }

    val selectedOutputGroup: AudioDeviceGroup?
        get() = discovery.outputGroups.firstOrNull { it.stableKey == routing.selectedOutputKey }

    val isBluetoothSelected: Boolean
        get() = selectedInputGroup?.isBluetooth == true || selectedOutputGroup?.isBluetooth == true

    val connectionSummary: String
        get() {
            val bluetoothNames = discovery.outputGroups
                .filter { it.isBluetooth }
                .map { it.displayName }
                .distinct()
            val wiredConnected = discovery.inputGroups.any {
                it.category == com.example.dualaudiorouter.model.DeviceCategory.WIRED_HEADSET_MIC
            } || discovery.outputGroups.any {
                it.category == com.example.dualaudiorouter.model.DeviceCategory.WIRED_HEADPHONES
            }
            val parts = buildList {
                if (wiredConnected) add("3.5 mm wired connected")
                if (bluetoothNames.isNotEmpty()) add("Bluetooth: ${bluetoothNames.joinToString(", ")}")
                if (isEmpty()) add("Using built-in phone audio")
            }
            return parts.joinToString(" · ")
        }
}

class AudioRouterViewModel(application: Application) : AndroidViewModel(application) {

    private val preferencesRepository = PreferencesRepository(application)
    private val runtime = AudioRuntime.get(application)
    private val deviceManager = runtime.devices
    private val routingEngine = runtime.engine

    private val permissionGranted = MutableStateFlow(checkRecordPermission())

    val uiState: StateFlow<AudioRouterUiState> = combine(
        deviceManager.snapshot,
        routingEngine.state,
        preferencesRepository.preferences,
        permissionGranted
    ) { discovery, routing, prefs, hasPermission ->
        AudioRouterUiState(
            discovery = discovery,
            routing = routing,
            preferences = prefs,
            hasRecordAudioPermission = hasPermission
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AudioRouterUiState(hasRecordAudioPermission = checkRecordPermission())
    )

    init {
        deviceManager.start()

        viewModelScope.launch {
            if (runtime.preferencesInitialized) return@launch
            val prefs = preferencesRepository.preferences.first()
            deviceManager.updateCustomNames(prefs.customDeviceNames)
            routingEngine.setMonitorVolume(prefs.monitorVolume)
            routingEngine.setBluetoothProfileMode(
                mode = prefs.bluetoothProfileMode,
                inputGroups = deviceManager.snapshot.value.inputGroups,
                outputGroups = deviceManager.snapshot.value.outputGroups
            )
            if (prefs.rememberLastSelection) {
                routingEngine.applySelectionsFromPreferences(
                    inputKey = prefs.lastInputStableKey,
                    outputKey = prefs.lastOutputStableKey,
                    snapshot = deviceManager.snapshot.value
                )
            } else {
                routingEngine.syncAvailableDevices(deviceManager.snapshot.value)
            }
            runtime.preferencesInitialized = true
        }

        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                deviceManager.updateCustomNames(prefs.customDeviceNames)
            }
        }


    }

    fun refreshPermissionState() {
        permissionGranted.value = checkRecordPermission()
    }

    fun refreshDevices() {
        deviceManager.refresh("Manual device scan")
    }

    fun selectInputGroup(group: AudioDeviceGroup) {
        routingEngine.selectInputGroup(group)
        persistCurrentSelection()
    }

    fun selectOutputGroup(group: AudioDeviceGroup) {
        routingEngine.selectOutputGroup(group)
        persistCurrentSelection()
    }

    fun selectEndpoint(endpoint: AudioEndpoint) {
        routingEngine.selectSpecificEndpoint(endpoint)
        persistCurrentSelection()
    }

    fun setBluetoothProfileMode(mode: BluetoothProfileMode) {
        val snapshot = deviceManager.snapshot.value
        routingEngine.setBluetoothProfileMode(mode, snapshot.inputGroups, snapshot.outputGroups)
        viewModelScope.launch {
            preferencesRepository.setBluetoothProfileMode(mode)
        }
    }

    fun applyAndVerifyRoute() {
        refreshPermissionState()
        AudioRoutingService.send(getApplication(), AudioRoutingService.APPLY)
    }

    fun startRecordTest() {
        refreshPermissionState()
        AudioRoutingService.send(getApplication(), AudioRoutingService.RECORD)
    }

    fun stopRecordingAndPlay() {
        AudioRoutingService.send(getApplication(), AudioRoutingService.FINISH_RECORD)
    }

    fun playRecordedClip() {
        AudioRoutingService.send(getApplication(), AudioRoutingService.PLAY)
    }

    fun startLiveMonitor() {
        refreshPermissionState()
        AudioRoutingService.send(getApplication(), AudioRoutingService.MONITOR)
    }

    fun stopAudioTest() {
        AudioRoutingService.send(getApplication(), AudioRoutingService.STOP)
    }

    fun setMonitorVolume(volume: Float) {
        routingEngine.setMonitorVolume(volume)
        viewModelScope.launch {
            preferencesRepository.setMonitorVolume(volume)
        }
    }

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch {
            preferencesRepository.setThemePreference(theme)
        }
    }

    fun setRememberLastSelection(remember: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setRememberLastSelection(remember)
            if (remember) {
                val r = routingEngine.state.value
                preferencesRepository.saveSelectedDevices(r.selectedInputKey, r.selectedOutputKey)
            }
        }
    }

    fun setCustomDeviceName(stableKey: String, customName: String?) {
        viewModelScope.launch {
            preferencesRepository.setCustomDeviceName(stableKey, customName)
        }
    }

    fun buildDiagnosticReport(): String {
        val state = uiState.value
        val r = state.routing
        val d = state.discovery
        return buildString {
            appendLine("=== Dual Audio Router Diagnostics ===")
            appendLine("Scope: this app only; route observations are not physical audio confirmation.")
            appendLine("Record & playback observations are sequential, not proof of simultaneous routing.")
            appendLine("Active: probe=${r.isProbing}, recording=${r.isRecording}, playback=${r.isPlayingBack}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
            appendLine("Audio Mode: ${r.actualRoute.audioModeLabel} | BT SCO=${r.actualRoute.bluetoothScoActive} | Speakerphone=${r.actualRoute.speakerphoneOn}")
            appendLine("Sample Rate: ${r.actualRoute.sampleRateHz} Hz | InBuf=${r.actualRoute.inputBufferBytes} B | OutBuf=${r.actualRoute.outputBufferBytes} B")
            appendLine("Bluetooth Profile Mode: ${r.bluetoothProfileMode.label}")
            appendLine("Verification Status: ${r.verificationStatus.name} — ${r.statusMessage}")
            r.failureMessage?.let { appendLine("Failure Detail: $it") }
            appendLine("Requested Input: ${r.requestedInput?.let { "${it.friendlyName} [${it.typeLabel}, id=${it.id}]" } ?: "None"}")
            appendLine("Actual Routed Input: ${r.actualRoute.routedInput?.let { "${it.friendlyName} [${it.typeLabel}, id=${it.id}]" } ?: "Unverified / null"}")
            appendLine("Requested Output: ${r.requestedOutput?.let { "${it.friendlyName} [${it.typeLabel}, id=${it.id}]" } ?: "None"}")
            appendLine("Actual Routed Output: ${r.actualRoute.routedOutput?.let { "${it.friendlyName} [${it.typeLabel}, id=${it.id}]" } ?: "Unverified / null"}")
            appendLine("Communication Device: ${d.communicationDevice?.let { "${it.friendlyName} [${it.typeLabel}, id=${it.id}]" } ?: "None"}")
            appendLine()
            appendLine("--- Raw Input Endpoints (${d.rawInputs.size}) ---")
            d.rawInputs.forEach {
                appendLine("  id=${it.id} | ${it.typeLabel} (type=${it.type}) | raw='${it.rawProductName}' | addr='${it.address}' | virtual=${it.isVirtualOrInternal} | rates=${it.sampleRates}")
            }
            appendLine()
            appendLine("--- Raw Output Endpoints (${d.rawOutputs.size}) ---")
            d.rawOutputs.forEach {
                appendLine("  id=${it.id} | ${it.typeLabel} (type=${it.type}) | raw='${it.rawProductName}' | addr='${it.address}' | virtual=${it.isVirtualOrInternal} | rates=${it.sampleRates}")
            }
            appendLine()
            appendLine("--- Event Log ---")
            r.diagnosticLogs.forEach { appendLine(it) }
        }
    }

    private fun persistCurrentSelection() {
        val r = routingEngine.state.value
        viewModelScope.launch {
            preferencesRepository.saveSelectedDevices(r.selectedInputKey, r.selectedOutputKey)
        }
    }

    private fun checkRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun onCleared() {
        super.onCleared()
        // The foreground service owns the active session, not this screen.
    }
}
