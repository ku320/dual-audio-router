package com.example.dualaudiorouter

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.os.Build
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.dualaudiorouter.ui.screens.DiagnosticsScreen
import com.example.dualaudiorouter.ui.screens.HomeScreen
import com.example.dualaudiorouter.ui.theme.DualAudioRouterTheme
import com.example.dualaudiorouter.viewmodel.AudioRouterViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: AudioRouterViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val context = LocalContext.current

            var showDiagnostics by rememberSaveable { mutableStateOf(false) }

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {
                viewModel.refreshPermissionState()
            }

            val devicePermissions = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { viewModel.refreshDevices() }
            LaunchedEffect(Unit) {
                val permissions = buildList {
                    if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
                    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                }
                if (permissions.isNotEmpty()) devicePermissions.launch(permissions.toTypedArray())
            }

            DualAudioRouterTheme(themePreference = uiState.preferences.themePreference) {
                if (showDiagnostics) {
                    BackHandler { showDiagnostics = false }
                    DiagnosticsScreen(
                        uiState = uiState,
                        onBack = { showDiagnostics = false },
                        onThemeChange = viewModel::setThemePreference,
                        onRememberLastChange = viewModel::setRememberLastSelection,
                        onRenameDevice = viewModel::setCustomDeviceName,
                        onShareDiagnostics = {
                            val report = viewModel.buildDiagnosticReport()
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Dual Audio Router Diagnostics")
                                putExtra(Intent.EXTRA_TEXT, report)
                            }
                            context.startActivity(Intent.createChooser(intent, "Export diagnostic logs"))
                        }
                    )
                } else {
                    HomeScreen(
                        uiState = uiState,
                        onRequestMicPermission = {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onRefreshDevices = viewModel::refreshDevices,
                        onSelectInputGroup = viewModel::selectInputGroup,
                        onSelectOutputGroup = viewModel::selectOutputGroup,
                        onSelectEndpoint = viewModel::selectEndpoint,
                        onSelectBluetoothProfile = viewModel::setBluetoothProfileMode,
                        onApplyRoute = {
                            if (!uiState.hasRecordAudioPermission) {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                viewModel.applyAndVerifyRoute()
                            }
                        },
                        onStartRecordTest = {
                            if (!uiState.hasRecordAudioPermission) {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                viewModel.startRecordTest()
                            }
                        },
                        onStopRecordingAndPlay = viewModel::stopRecordingAndPlay,
                        onPlayRecordedClip = viewModel::playRecordedClip,
                        onStartLiveMonitor = {
                            if (!uiState.hasRecordAudioPermission) {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                viewModel.startLiveMonitor()
                            }
                        },
                        onStopAudioTest = viewModel::stopAudioTest,
                        onMonitorVolumeChange = viewModel::setMonitorVolume,
                        onOpenDiagnostics = { showDiagnostics = true }
                    )
                }
            }
        }
    }
}
