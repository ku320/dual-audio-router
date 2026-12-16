package com.example.dualaudiorouter.audio

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Process-owned state survives Activity recreation; only the service starts audio. */
class AudioRuntime private constructor(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val devices = AudioDeviceManager(context.applicationContext)
    val engine = AudioRoutingEngine(context.applicationContext, devices, scope)
    var preferencesInitialized = false

    init {
        devices.start()
        scope.launch { devices.snapshot.collect { engine.syncAvailableDevices(it) } }
    }

    companion object {
        @Volatile private var instance: AudioRuntime? = null
        fun get(context: Context): AudioRuntime = instance ?: synchronized(this) {
            instance ?: AudioRuntime(context).also { instance = it }
        }
    }
}
