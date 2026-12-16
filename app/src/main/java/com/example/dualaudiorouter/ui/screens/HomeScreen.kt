package com.example.dualaudiorouter.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.dualaudiorouter.model.AudioDeviceGroup
import com.example.dualaudiorouter.model.AudioEndpoint
import com.example.dualaudiorouter.model.AudioTestMode
import com.example.dualaudiorouter.model.BluetoothProfileMode
import com.example.dualaudiorouter.model.RouteVerificationStatus
import com.example.dualaudiorouter.viewmodel.AudioRouterUiState
import com.example.dualaudiorouter.ui.components.DeviceCard
import com.example.dualaudiorouter.ui.components.MicLevelMeter
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    uiState: AudioRouterUiState,
    onRequestMicPermission: () -> Unit,
    onRefreshDevices: () -> Unit,
    onSelectInputGroup: (AudioDeviceGroup) -> Unit,
    onSelectOutputGroup: (AudioDeviceGroup) -> Unit,
    onSelectEndpoint: (AudioEndpoint) -> Unit,
    onSelectBluetoothProfile: (BluetoothProfileMode) -> Unit,
    onApplyRoute: () -> Unit,
    onStartRecordTest: () -> Unit,
    onStopRecordingAndPlay: () -> Unit,
    onPlayRecordedClip: () -> Unit,
    onStartLiveMonitor: () -> Unit,
    onStopAudioTest: () -> Unit,
    onMonitorVolumeChange: (Float) -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    val routing = uiState.routing
    val discovery = uiState.discovery

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Dual Audio Router",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = uiState.connectionSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefreshDevices) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh audio devices"
                        )
                    }
                    IconButton(onClick = onOpenDiagnostics) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Settings and diagnostics"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (!uiState.hasRecordAudioPermission) {
                item {
                    PermissionBanner(onRequestPermission = onRequestMicPermission)
                }
            }

            item {
                RouteSummaryCard(
                    uiState = uiState,
                    onApplyRoute = onApplyRoute
                )
            }

            item {
                AudioTestCard(
                    uiState = uiState,
                    onStartRecordTest = onStartRecordTest,
                    onStopRecordingAndPlay = onStopRecordingAndPlay,
                    onPlayRecordedClip = onPlayRecordedClip,
                    onStartLiveMonitor = onStartLiveMonitor,
                    onStopAudioTest = onStopAudioTest,
                    onMonitorVolumeChange = onMonitorVolumeChange
                )
            }

            if (uiState.isBluetoothSelected) {
                item {
                    BluetoothProfileCard(
                        selectedMode = routing.bluetoothProfileMode,
                        onSelectMode = onSelectBluetoothProfile
                    )
                }
            }

            item {
                SectionHeader(
                    title = "Microphone input",
                    subtitle = "Choose which microphone captures audio"
                )
            }

            if (discovery.inputGroups.isEmpty()) {
                item { EmptyDevicesCard("No microphone inputs detected.") }
            } else {
                items(discovery.inputGroups, key = { it.stableKey }) { group ->
                    DeviceCard(
                        group = group,
                        selected = group.stableKey == routing.selectedInputKey,
                        selectedEndpointId = routing.selectedInputEndpointId,
                        onSelectGroup = { onSelectInputGroup(group) },
                        onSelectEndpoint = onSelectEndpoint
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeader(
                    title = "Audio output",
                    subtitle = "Choose where audio plays back"
                )
            }

            if (discovery.outputGroups.isEmpty()) {
                item { EmptyDevicesCard("No audio outputs detected.") }
            } else {
                items(discovery.outputGroups, key = { it.stableKey }) { group ->
                    DeviceCard(
                        group = group,
                        selected = group.stableKey == routing.selectedOutputKey,
                        selectedEndpointId = routing.selectedOutputEndpointId,
                        onSelectGroup = { onSelectOutputGroup(group) },
                        onSelectEndpoint = onSelectEndpoint
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionBanner(onRequestPermission: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(14.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Microphone permission needed",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = "Required to capture microphone audio and verify the active input route.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Button(onClick = onRequestPermission) {
                Text("Grant")
            }
        }
    }
}

@Composable
private fun RouteSummaryCard(
    uiState: AudioRouterUiState,
    onApplyRoute: () -> Unit
) {
    val routing = uiState.routing
    val requestedInputName = uiState.selectedInputGroup?.displayName ?: "None selected"
    val requestedOutputName = uiState.selectedOutputGroup?.displayName ?: "None selected"
    val actualInputName = routing.actualRoute.routedInput?.friendlyName
    val actualOutputName = routing.actualRoute.routedOutput?.friendlyName

    val statusColor = when (routing.verificationStatus) {
        RouteVerificationStatus.VERIFIED_MATCH -> MaterialTheme.colorScheme.secondary
        RouteVerificationStatus.MISMATCH -> MaterialTheme.colorScheme.error
        RouteVerificationStatus.FAILED -> MaterialTheme.colorScheme.error
        RouteVerificationStatus.APPLYING -> MaterialTheme.colorScheme.primary
        RouteVerificationStatus.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val statusIcon = when (routing.verificationStatus) {
        RouteVerificationStatus.VERIFIED_MATCH -> Icons.Rounded.CheckCircle
        RouteVerificationStatus.MISMATCH -> Icons.Rounded.WarningAmber
        RouteVerificationStatus.FAILED -> Icons.Rounded.ErrorOutline
        RouteVerificationStatus.APPLYING,
        RouteVerificationStatus.IDLE -> Icons.Rounded.GraphicEq
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = routing.verificationStatus.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RouteLine(label = "Requested", value = "$requestedInputName → $requestedOutputName")
                RouteLine(
                    label = "Actual active",
                    value = if (actualInputName != null || actualOutputName != null) {
                        "${actualInputName ?: "Unverified"} → ${actualOutputName ?: "Unverified"}"
                    } else {
                        "Tap Apply Route or run an audio test to verify"
                    }
                )
            }

            AnimatedVisibility(visible = !routing.failureMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = routing.failureMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Button(
                onClick = onApplyRoute,
                enabled = routing.verificationStatus != RouteVerificationStatus.APPLYING,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (routing.verificationStatus == RouteVerificationStatus.APPLYING) {
                        "Applying & Verifying..."
                    } else {
                        "Apply Route"
                    }
                )
            }
        }
    }
}

@Composable
private fun RouteLine(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(88.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun AudioTestCard(
    uiState: AudioRouterUiState,
    onStartRecordTest: () -> Unit,
    onStopRecordingAndPlay: () -> Unit,
    onPlayRecordedClip: () -> Unit,
    onStartLiveMonitor: () -> Unit,
    onStopAudioTest: () -> Unit,
    onMonitorVolumeChange: (Float) -> Unit
) {
    val routing = uiState.routing
    val isLiveMonitor = routing.testMode == AudioTestMode.LIVE_MONITOR
    val isRecording = routing.isRecording && !isLiveMonitor
    val isPlayingBack = routing.isPlayingBack && !isLiveMonitor

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = "Audio test",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            MicLevelMeter(
                amplitude = routing.micAmplitude,
                peakDb = routing.micPeakDb,
                active = routing.isRecording
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRecording) {
                    Button(
                        onClick = onStopRecordingAndPlay,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Stop & Play (${routing.recordedDurationMs / 1000}s)")
                    }
                } else {
                    FilledTonalButton(
                        onClick = onStartRecordTest,
                        enabled = !isLiveMonitor && !isPlayingBack,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Record Test")
                    }
                }

                if (isLiveMonitor) {
                    Button(
                        onClick = onStopAudioTest,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Stop Monitor")
                    }
                } else {
                    OutlinedButton(
                        onClick = onStartLiveMonitor,
                        enabled = !isRecording && !isPlayingBack,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Live Monitor")
                    }
                }
            }

            if (routing.hasRecordedClip && !isRecording) {
                OutlinedButton(
                    onClick = if (isPlayingBack) onStopAudioTest else onPlayRecordedClip,
                    enabled = !isLiveMonitor,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = if (isPlayingBack) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (isPlayingBack) {
                            "Stop Recorded Playback"
                        } else {
                            "Play Recorded Clip (${String.format(Locale.US, "%.1f", routing.recordedDurationMs / 1000.0)}s)"
                        }
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            Column {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Live monitor gain (starts low to reduce feedback)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${(routing.monitorVolume * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Slider(
                    value = routing.monitorVolume,
                    onValueChange = onMonitorVolumeChange,
                    valueRange = 0.05f..1f
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BluetoothProfileCard(
    selectedMode: BluetoothProfileMode,
    onSelectMode: (BluetoothProfileMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bluetooth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Bluetooth profile test mode",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                BluetoothProfileMode.entries.forEach { mode ->
                    FilterChip(
                        selected = mode == selectedMode,
                        onClick = { onSelectMode(mode) },
                        label = { Text(mode.label) }
                    )
                }
            }

            Text(
                text = selectedMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmptyDevicesCard(message: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(14.dp)
        )
    }
}
