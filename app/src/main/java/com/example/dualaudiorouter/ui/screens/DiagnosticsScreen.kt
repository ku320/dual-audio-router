package com.example.dualaudiorouter.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.dualaudiorouter.model.AudioDeviceGroup
import com.example.dualaudiorouter.model.AudioEndpoint
import com.example.dualaudiorouter.model.ThemePreference
import com.example.dualaudiorouter.viewmodel.AudioRouterUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsScreen(
    uiState: AudioRouterUiState,
    onBack: () -> Unit,
    onThemeChange: (ThemePreference) -> Unit,
    onRememberLastChange: (Boolean) -> Unit,
    onRenameDevice: (String, String?) -> Unit,
    onShareDiagnostics: () -> Unit
) {
    var editingGroup by remember { mutableStateOf<AudioDeviceGroup?>(null) }
    var draftName by remember { mutableStateOf("") }

    val r = uiState.routing
    val d = uiState.discovery

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Settings & Diagnostics") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onShareDiagnostics) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Export diagnostic logs"
                        )
                    }
                }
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
            item {
                DiagnosticCard(title = "Preferences") {
                    Text(
                        text = "Theme",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemePreference.entries.forEach { pref ->
                            FilterChip(
                                selected = uiState.preferences.themePreference == pref,
                                onClick = { onThemeChange(pref) },
                                label = { Text(pref.label) }
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Remember last device selection",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Restore matching devices by stable identity on launch",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.preferences.rememberLastSelection,
                            onCheckedChange = onRememberLastChange
                        )
                    }
                }
            }

            item {
                val allGroups = (d.inputGroups + d.outputGroups).distinctBy { it.stableKey }
                DiagnosticCard(title = "Custom device names") {
                    if (allGroups.isEmpty()) {
                        Text("No devices currently connected.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        allGroups.forEach { group ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = group.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "${group.direction.name} · ${group.subtitle}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        editingGroup = group
                                        draftName = uiState.preferences.customDeviceNames[group.stableKey]
                                            ?: group.displayName
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Rename device",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                DiagnosticCard(title = "Active routing telemetry") {
                    TechRow("Verification", r.verificationStatus.name)
                    TechRow("AudioManager mode", r.actualRoute.audioModeLabel)
                    TechRow("Bluetooth profile", r.bluetoothProfileMode.label)
                    TechRow("Sample rate", "${r.actualRoute.sampleRateHz} Hz")
                    TechRow("Buffers (In / Out)", "${r.actualRoute.inputBufferBytes} B / ${r.actualRoute.outputBufferBytes} B")
                    TechRow("BT SCO / Speakerphone", "${r.actualRoute.bluetoothScoActive} / ${r.actualRoute.speakerphoneOn}")
                    TechRow(
                        "Requested input",
                        r.requestedInput?.let { "${it.friendlyName} [id=${it.id}, ${it.typeLabel}]" } ?: "None"
                    )
                    TechRow(
                        "Actual input",
                        r.actualRoute.routedInput?.let { "${it.friendlyName} [id=${it.id}, ${it.typeLabel}]" } ?: "Null / Unverified"
                    )
                    TechRow(
                        "Requested output",
                        r.requestedOutput?.let { "${it.friendlyName} [id=${it.id}, ${it.typeLabel}]" } ?: "None"
                    )
                    TechRow(
                        "Actual output",
                        r.actualRoute.routedOutput?.let { "${it.friendlyName} [id=${it.id}, ${it.typeLabel}]" } ?: "Null / Unverified"
                    )
                    TechRow(
                        "Communication device",
                        d.communicationDevice?.let { "${it.friendlyName} [id=${it.id}, ${it.typeLabel}]" } ?: "None"
                    )
                }
            }

            item {
                DiagnosticCard(title = "Raw input endpoints (${d.rawInputs.size})") {
                    d.rawInputs.forEach { endpoint ->
                        RawEndpointItem(endpoint)
                    }
                }
            }

            item {
                DiagnosticCard(title = "Raw output endpoints (${d.rawOutputs.size})") {
                    d.rawOutputs.forEach { endpoint ->
                        RawEndpointItem(endpoint)
                    }
                }
            }

            item {
                DiagnosticCard(title = "Diagnostic log") {
                    OutlinedButton(
                        onClick = onShareDiagnostics,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Diagnostic Report")
                    }
                }
            }

            items(r.diagnosticLogs.asReversed()) { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    val targetGroup = editingGroup
    if (targetGroup != null) {
        AlertDialog(
            onDismissRequest = { editingGroup = null },
            title = { Text("Rename device") },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    label = { Text("Display name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameDevice(targetGroup.stableKey, draftName)
                        editingGroup = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            onRenameDevice(targetGroup.stableKey, null)
                            editingGroup = null
                        }
                    ) {
                        Text("Reset")
                    }
                    TextButton(onClick = { editingGroup = null }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}

@Composable
private fun DiagnosticCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            content()
        }
    }
}

@Composable
private fun TechRow(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(0.58f)
        )
    }
}

@Composable
private fun RawEndpointItem(endpoint: AudioEndpoint) {
    val rates = if (endpoint.sampleRates.isEmpty()) "any" else endpoint.sampleRates.joinToString(",")
    val hiddenTag = if (endpoint.isVirtualOrInternal) " · [filtered on home]" else ""
    Text(
        text = "id=${endpoint.id} | ${endpoint.typeLabel} (type=${endpoint.type})$hiddenTag\n" +
            "raw='${endpoint.rawProductName}' | addr='${endpoint.address}' | rates=$rates",
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 2.dp)
    )
}
