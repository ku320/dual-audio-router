package com.example.dualaudiorouter.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.dualaudiorouter.model.AudioDeviceGroup
import com.example.dualaudiorouter.model.AudioDeviceMapper
import com.example.dualaudiorouter.model.AudioEndpoint
import com.example.dualaudiorouter.model.DeviceDirection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executor

data class DeviceDiscoverySnapshot(
    val inputGroups: List<AudioDeviceGroup> = emptyList(),
    val outputGroups: List<AudioDeviceGroup> = emptyList(),
    val rawInputs: List<AudioEndpoint> = emptyList(),
    val rawOutputs: List<AudioEndpoint> = emptyList(),
    val communicationDevice: AudioEndpoint? = null,
    val audioMode: Int = AudioManager.MODE_NORMAL,
    val lastEventMessage: String = "Initial scan"
)

class AudioDeviceManager(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { runnable -> mainHandler.post(runnable) }

    @Volatile
    private var customNames: Map<String, String> = emptyMap()

    private val _snapshot = MutableStateFlow(DeviceDiscoverySnapshot())
    val snapshot: StateFlow<DeviceDiscoverySnapshot> = _snapshot.asStateFlow()

    private var started = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            val labels = addedDevices.mapNotNull { it.productName?.toString()?.takeIf(String::isNotBlank) }.distinct()
            val message = if (labels.isNotEmpty()) {
                "Connected: ${labels.joinToString(", ")}"
            } else {
                "Audio device connected"
            }
            refresh(message)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val labels = removedDevices.mapNotNull { it.productName?.toString()?.takeIf(String::isNotBlank) }.distinct()
            val message = if (labels.isNotEmpty()) {
                "Disconnected: ${labels.joinToString(", ")}"
            } else {
                "Audio device disconnected"
            }
            refresh(message)
        }
    }

    private val commDeviceListener: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        AudioManager.OnCommunicationDeviceChangedListener {
            refresh("Communication device updated")
        }
    } else {
        null
    }

    fun start() {
        if (started) return
        started = true
        audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && commDeviceListener != null) {
            @Suppress("UNCHECKED_CAST")
            audioManager.addOnCommunicationDeviceChangedListener(
                mainExecutor,
                commDeviceListener as AudioManager.OnCommunicationDeviceChangedListener
            )
        }
        refresh("Listening for audio devices")
    }

    fun stop() {
        if (!started) return
        started = false
        audioManager.unregisterAudioDeviceCallback(deviceCallback)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && commDeviceListener != null) {
            @Suppress("UNCHECKED_CAST")
            audioManager.removeOnCommunicationDeviceChangedListener(
                commDeviceListener as AudioManager.OnCommunicationDeviceChangedListener
            )
        }
    }

    fun updateCustomNames(names: Map<String, String>) {
        if (customNames == names) return
        customNames = names
        refresh("Device names updated")
    }

    fun refresh(reason: String = "Refreshed devices") {
        val model = Build.MODEL.orEmpty()
        val names = customNames

        val rawInputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .map { AudioDeviceMapper.fromAndroidDevice(it, DeviceDirection.INPUT, model, names) }
        val rawOutputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .map { AudioDeviceMapper.fromAndroidDevice(it, DeviceDirection.OUTPUT, model, names) }

        val inputGroups = AudioDeviceMapper.groupVisibleEndpoints(rawInputs, names)
        val outputGroups = AudioDeviceMapper.groupVisibleEndpoints(rawOutputs, names)

        val commEndpoint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager.communicationDevice?.let {
                val dir = if (it.isSink) DeviceDirection.OUTPUT else DeviceDirection.INPUT
                AudioDeviceMapper.fromAndroidDevice(it, dir, model, names)
            }
        } else {
            null
        }

        _snapshot.value = DeviceDiscoverySnapshot(
            inputGroups = inputGroups,
            outputGroups = outputGroups,
            rawInputs = rawInputs,
            rawOutputs = rawOutputs,
            communicationDevice = commEndpoint,
            audioMode = audioManager.mode,
            lastEventMessage = reason
        )
    }

    fun findInputDeviceInfo(id: Int): AudioDeviceInfo? =
        audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.id == id }

    fun findOutputDeviceInfo(id: Int): AudioDeviceInfo? =
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == id }

    fun mapAndroidDevice(info: AudioDeviceInfo?, direction: DeviceDirection): AudioEndpoint? {
        info ?: return null
        return AudioDeviceMapper.fromAndroidDevice(
            info = info,
            direction = direction,
            deviceModel = Build.MODEL.orEmpty(),
            customNames = customNames
        )
    }

    fun getAudioManager(): AudioManager = audioManager
}
