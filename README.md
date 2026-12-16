# Dual Audio Router

Native Android (Kotlin + Jetpack Compose + Material 3) app for discovering audio input/output devices, selecting independent microphone and playback endpoints, and verifying actual Android audio routing via `AudioRecord.getRoutedDevice()` and `AudioTrack.getRoutedDevice()`.

## Implemented Capabilities (Phase 1 & Phase 2)

- **Device Discovery & Refinement**
  - Live `AudioDeviceCallback` and `OnCommunicationDeviceChangedListener` (API 31+) monitoring.
  - Friendly names for built-in phone mic, speaker, and earpiece (replacing raw OEM model strings such as `RMX3870`) while preserving actual Bluetooth device names (e.g. `Realme Buds T200x`).
  - Filters virtual/internal endpoints (`TELEPHONY`, `REMOTE_SUBMIX`, `FM_TUNER`, `BUILTIN_SPEAKER_SAFE`, etc.) from the Home screen while keeping raw telemetry visible in **Settings & Diagnostics**.
  - Groups duplicate endpoints (such as Bluetooth A2DP + SCO/BLE endpoints for the same headset) without hiding individual profile endpoints.
  - Edge-to-edge Material 3 UI with light/dark theme support and proper status/navigation bar insets.
- **In-App Audio Routing Engine**
  - Requests runtime `RECORD_AUDIO` permission and manages `AudioRecord` + `AudioTrack` lifecycles cleanly.
  - Applies `setPreferredDevice()` independently for capture and playback and verifies active routing via `getRoutedDevice()` and `AudioRouting.OnRoutingChangedListener`.
  - Never reports a route as verified unless both actual active input and output devices match the requested endpoints.
  - Supports **Media (A2DP)** vs **Communication (SCO/BLE)** profile testing separately.
  - Provides **Record Test & Playback**, **Live Monitor** (starting at 20% gain to reduce acoustic feedback), live RMS/dBFS microphone meter, and Jetpack DataStore persistence.

## Project Structure

```text
app/src/main/java/com/example/dualaudiorouter/
  MainActivity.kt
  audio/
    AudioDeviceManager.kt
    AudioPlayback.kt
    AudioRecorder.kt
    AudioRoutingEngine.kt
  data/
    PreferencesRepository.kt
  model/
    AudioDevice.kt
    RoutingState.kt
  ui/
    components/
      DeviceCard.kt
      MicLevelMeter.kt
    screens/
      DiagnosticsScreen.kt
      HomeScreen.kt
    theme/
      Theme.kt
  viewmodel/
    AudioRouterViewModel.kt
```

## Build & Test

### GitHub Actions
Push or open a PR to `main` (or trigger **Actions → Build Android APK → Run workflow**). The workflow runs:
1. `gradle testDebugUnitTest`
2. `gradle assembleDebug`
3. Uploads `DualAudioRouter-APK` (`app/build/outputs/apk/debug/app-debug.apk`).

### Local Android Studio
Open the root folder in Android Studio (JDK 17, Android SDK Platform 36, Build-Tools 36.0.0) and run `testDebugUnitTest` / `assembleDebug`.

## Target Device Verification Checklist (RMX3870 · Android 16)

1. Connect 3.5 mm wired headset and Realme Buds T200x.
2. Verify both appear cleanly on the Home screen (with real Bluetooth product name and friendly built-in names).
3. Test each routing pair using **Apply Route**, **Record Test**, and **Live Monitor**:
   - Wired 3.5 mm mic + Realme Buds T200x (`Media (A2DP)` profile)
   - Wired 3.5 mm mic + Realme Buds T200x (`Communication (SCO/BLE)` profile)
   - Phone mic + Realme Buds T200x
   - Bluetooth mic + Realme Buds T200x
   - Wired mic + Phone speaker
   - Wired mic + Wired earphones
4. Inspect **Settings & Diagnostics** to verify requested vs actual routed device IDs, types, sample rate, and export logs if Android's audio policy overrides any pair.

## System-Wide Routing Feasibility Note

- **In-app routing (Phase 2):** Standard Android public APIs (`AudioRecord.setPreferredDevice()`, `AudioTrack.setPreferredDevice()`, `AudioManager.setCommunicationDevice()`) control streams owned by this app only.
- **Cross-app routing (WhatsApp, Discord, ChatGPT Voice, games):** Standard third-party apps on unrooted Android cannot directly override another app's `AudioRecord`/`AudioTrack` preferred device or `AudioPolicy` routing rules. Any future Phase 4 investigation (standard APIs vs ADB/Shizuku vs root) must be verified empirically against Android 16 / RMX3870 audio policy rather than assumed.
