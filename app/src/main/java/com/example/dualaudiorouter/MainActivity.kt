package com.example.dualaudiorouter

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { AudioDeviceScreen() } }
    }
}

private data class Device(val id: Int, val name: String, val type: String)

@Composable
fun AudioDeviceScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val manager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var inputs by remember { mutableStateOf(emptyList<Device>()) }
    var outputs by remember { mutableStateOf(emptyList<Device>()) }
    var chosenInput by remember { mutableStateOf<Int?>(null) }
    var chosenOutput by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(manager) {
        fun refresh() {
            inputs = manager.getDevices(AudioManager.GET_DEVICES_INPUTS).map { it.asDevice() }
            outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.asDevice() }
        }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
        }
        manager.registerAudioDeviceCallback(callback, null)
        refresh()
        onDispose { manager.unregisterAudioDeviceCallback(callback) }
    }

    Scaffold(topBar = { Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("Dual Audio Router", style = MaterialTheme.typography.headlineSmall)
            Text("Phase 1 · Device discovery", style = MaterialTheme.typography.bodySmall)
        }
    } }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { Text("Detected devices", style = MaterialTheme.typography.titleLarge) }
            item { Text("Selections are preferences only. Audio routing is not enabled yet.", style = MaterialTheme.typography.bodyMedium) }
            item { Text("Microphone inputs", style = MaterialTheme.typography.titleMedium) }
            if (inputs.isEmpty()) item { Text("No inputs detected") }
            items(inputs, key = { "in-${it.id}" }) { device ->
                DeviceCard(device, chosenInput == device.id) { chosenInput = device.id }
            }
            item { Text("Audio outputs", style = MaterialTheme.typography.titleMedium) }
            if (outputs.isEmpty()) item { Text("No outputs detected") }
            items(outputs, key = { "out-${it.id}" }) { device ->
                DeviceCard(device, chosenOutput == device.id) { chosenOutput = device.id }
            }
            item { Text("Connect your 3.5 mm headset and Bluetooth TWS, then check both lists.", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun DeviceCard(device: Device, selected: Boolean, onSelect: () -> Unit) {
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(device.name, style = MaterialTheme.typography.titleSmall)
                Text("${device.type} · ID ${device.id}", style = MaterialTheme.typography.bodySmall)
            }
            RadioButton(selected = selected, onClick = onSelect)
        }
    }
}

private fun AudioDeviceInfo.asDevice(): Device = Device(
    id = id,
    name = productName?.toString()?.takeIf { it.isNotBlank() } ?: "Unnamed device",
    type = when (type) {
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset (mic supported)"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth media"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth call audio"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE headset"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Built-in microphone"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Built-in speaker"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
        else -> "Audio type $type"
    }
)
