# Dual Audio Router — Handoff & TODO Status

**Last updated:** 2026-12-16  
**Repository:** `https://github.com/ku320/dual-audio-router`  
**GitHub `main` HEAD:** `791bba35b7164ebf324fb8e3fbbbfebb5c26fee4`  
**Local workspace:** `f:\google antigravity\New folder`  
**Target device:** Realme P1 5G (`RMX3870`), Android 16 (API 36), ADB serial `RCO7X8KNJVVSAEOZ`  
**Primary use case:** 3.5 mm wired earphone microphone (input) + Realme Buds T200x Bluetooth earbuds (output)

---

## Continuation status � 2026-12-16

- Verified remote main at `791bba35b7164ebf324fb8e3fbbbfebb5c26fee4`; original local files matched after line-ending normalization, with TODO.md the only addition.
- Bundled Git is available in this session; Java/Gradle/gh are not.
- ADB starts successfully with host access, but no devices are attached. Physical tests and diagnostic exports remain blocked awaiting reconnection and user audio confirmation.
- Phase 3 implementation prepared: foreground microphone/media playback service, Stop notification, audio focus, process-owned engine, disconnect cleanup and stale callback guards. **Not yet compiled or device-validated.**
- Existing signed-in Chrome located; use that session for GitHub Actions. The separate DevTools browser is signed out.
- Phase 4: inspected existing scripts only; their suppressed errors/saved preferences are not actual-route evidence. No root or system routing changes performed. See ROUTING_EVIDENCE.md and the read-only collector.
- Next: upload implementation to a review branch, run .github/workflows/main.yml, download successful artifact to E:\DOWNLOADS, reconnect target, test installed Phase 2 first, then install/test Phase 3.

---

## 1. Environment & Toolchain Notes for Next Agent

- **Local PC limitations:**
  - `java`, `javac`, `gradle`, and `git` are **NOT installed** on this Windows machine.
  - Android SDK (`platforms/android-36`, `build-tools/36.0.0`) is at `C:\Users\ranaj\AppData\Local\Android\Sdk`, and `adb` is at `C:\platform-tools\adb.exe`.
  - Browser downloads save to `E:\DOWNLOADS` (not `C:\Users\ranaj\Downloads`).
- **Building & CI:**
  - Builds and JVM unit tests run via GitHub Actions (`.github/workflows/main.yml`) using Java 17, `android-actions/setup-android@v4`, and Gradle `8.11.1`.
  - GitHub CLI (`gh`) and `git` are unavailable locally; repo updates were pushed via the authenticated Chrome browser session.
- **Current local vs GitHub diff:**
  - Only this `TODO.md` file is new locally (not yet pushed to `main`). All source/test/workflow files match `main` at `791bba3`.

---

## 2. Completed Work

### CI / Build Pipeline
- Fixed `.github/workflows/main.yml` (upgraded `setup-java@v4` -> `@v5`, `setup-android@v3` -> `@v4`, added `gradle testDebugUnitTest` before `gradle assembleDebug`).
- Verified CI builds:
  - Phase 2 PR run: `https://github.com/ku320/dual-audio-router/actions/runs/49749976481` (`Success` — `:app:testDebugUnitTest` & `:app:assembleDebug` passed).
  - `main` push run: `https://github.com/ku320/dual-audio-router/actions/runs/49750859769` (`Run Unit Tests`, `Build APK`, `Upload APK` all passed; artifact ID `16976986772`).

### Phase 1 — Device Discovery & UI Refinement (Implemented & Compiled)
- `app/src/main/java/com/example/dualaudiorouter/model/AudioDevice.kt`:
  - Friendly names for built-in devices (`Phone microphone`, `Phone speaker`, `Phone earpiece`), replacing `RMX3870` model strings while keeping real Bluetooth product names (e.g. `Realme Buds T200x`).
  - Filters virtual/internal devices (`TELEPHONY`, `REMOTE_SUBMIX`, `FM_TUNER`, `BUILTIN_SPEAKER_SAFE`, `ECHO_REFERENCE`, etc.) from the Home screen while keeping raw lists for diagnostics.
  - Groups duplicate endpoints (e.g., Bluetooth A2DP + SCO/BLE under one card) with endpoint-level `FilterChip` selection when expanded.
  - Generates stable reconnect-safe keys without hardcoding numeric `AudioDeviceInfo.id`.
- `app/src/main/java/com/example/dualaudiorouter/audio/AudioDeviceManager.kt`:
  - `AudioDeviceCallback` + API 31+ `OnCommunicationDeviceChangedListener` emitting `StateFlow<DeviceDiscoverySnapshot>`.
- `app/src/main/java/com/example/dualaudiorouter/ui/`:
  - Edge-to-edge Material 3 UI (`enableEdgeToEdge()`, `WindowInsets.safeDrawing`) fixing status-bar overlap.
  - Dark/Light/System themes (`Theme.kt`), animated compact cards (`DeviceCard.kt`), live level meter (`MicLevelMeter.kt`), clean `HomeScreen.kt` (no raw IDs or model numbers).

### Phase 2 — In-App Audio Routing Engine (Implemented & Compiled)
- `app/src/main/AndroidManifest.xml`: Added `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, `BLUETOOTH` (`maxSdkVersion=30`), `BLUETOOTH_CONNECT`.
- `app/build.gradle.kts`: Updated to `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`, added Lifecycle/ViewModel/Compose Icons/DataStore/Coroutines/JUnit4 dependencies.
- `app/src/main/java/com/example/dualaudiorouter/audio/AudioRecorder.kt`: `AudioRecord` capture, `setPreferredDevice()`, `AudioRouting.OnRoutingChangedListener`, RMS/dBFS metering, 30s clip buffer.
- `app/src/main/java/com/example/dualaudiorouter/audio/AudioPlayback.kt`: `AudioTrack` supporting separate `USAGE_MEDIA` (A2DP) and `USAGE_VOICE_COMMUNICATION` (SCO/BLE), `setPreferredDevice()`, `AudioRouting.OnRoutingChangedListener`, recorded clip playback, low-gain live monitor streaming.
- `app/src/main/java/com/example/dualaudiorouter/audio/AudioRoutingEngine.kt` & `model/RoutingState.kt`:
  - `AudioProfilePolicy` (`Auto`, `Media (A2DP)`, `Communication (SCO/BLE)`).
  - Silent verification probe on **Apply Route** + live verification during **Record Test** and **Live Monitor** (starts at 20% gain).
  - `RouteVerifier.evaluate()` never reports `VERIFIED_MATCH` unless both `AudioRecord.routedDevice` and `AudioTrack.routedDevice` IDs match the requested endpoints.
- `app/src/main/java/com/example/dualaudiorouter/data/PreferencesRepository.kt` & `viewmodel/AudioRouterViewModel.kt`: DataStore persistence + MVVM `StateFlow`.
- `app/src/main/java/com/example/dualaudiorouter/ui/screens/DiagnosticsScreen.kt`: Theme selector, remember-last-selection toggle, custom device renaming, live telemetry, raw endpoint list, diagnostic log export.

### Automated Tests & Device Install
- Unit tests written & passing in CI (`:app:testDebugUnitTest`):
  - `app/src/test/java/com/example/dualaudiorouter/model/AudioDeviceMapperTest.kt`
  - `app/src/test/java/com/example/dualaudiorouter/model/RouteVerifierAndPolicyTest.kt`
- APK installed & launched on `RMX3870`:
  - Extracted `E:\DOWNLOADS\DualAudioRouter-APK (1).zip` -> `C:\Users\ranaj\.gemini\antigravity\brain\326021e0-3722-4e59-b2ae-a6e7d640fcad\scratch\apk\app-debug.apk`.
  - Installed via `adb install -r` (`Success`) and launched (`PID 17210`, no crash in `logcat`), then ADB dropped (`no devices/emulators found`).

---

## 3. Immediate Next Step (Blocked on Physical Device Testing)

- [ ] **Reconnect `RMX3870` over ADB** (`adb devices -l`) and verify the Phase 2 app on physical hardware with both **3.5 mm wired headset** and **Realme Buds T200x** connected:
  - [ ] Capture UI screenshot / `uiautomator dump` to confirm no status/nav bar overlap and verify friendly names on `RMX3870`.
  - [ ] Grant `RECORD_AUDIO` permission and test **Apply Route**, **Record Test**, and **Live Monitor** for:
    1. Wired 3.5 mm mic + Realme Buds T200x (`Media (A2DP)`)
    2. Wired 3.5 mm mic + Realme Buds T200x (`Communication (SCO/BLE)`)
    3. Phone mic + Realme Buds T200x
    4. Bluetooth mic + Realme Buds T200x
    5. Wired mic + Phone speaker
    6. Wired mic + Wired earphones
  - [ ] Collect **Export Diagnostic Report** and `adb logcat` to verify whether `AudioRecord.routedDevice` and `AudioTrack.routedDevice` match requested devices or if `RMX3870` Android 16 audio policy overrides any pair.

---

## 4. Remaining Phases (Phase 3 implementation pending validation)

### Phase 3 — Background Audio Service
- [ ] Create `service/AudioRoutingService.kt` (Android 14–16 compliant foreground service with `foregroundServiceType="microphone|mediaPlayback"` where appropriate).
- [ ] Persistent notification with Stop action.
- [ ] Audio focus handling (`AudioFocusRequest`), BT/wired disconnect handling, and restoring previous `AudioManager` mode/communication state on stop.

### Phase 4 — System-Wide Routing Investigation (Outside-App Audio)
- [ ] Note: Current Phase 2 app only routes streams inside Dual Audio Router itself; it does **not** route WhatsApp, Discord, ChatGPT Voice, or games.
- [ ] Inspect `RMX3870` audio policy on-device (`adb shell dumpsys media.audio_policy`, `adb shell dumpsys audio`, `adb shell cmd audio ...`).
- [ ] Evaluate separately and document real feasibility/limitations (no fake functionality):
  1. Standard Android public APIs
  2. ADB-assisted configuration (`UID 2000` shell permissions check — do not assume `MODIFY_AUDIO_ROUTING`)
  3. Shizuku-assisted configuration (note: user also has prior scripts in `F:\google antigravity\module\shizuku-audio-router` / `F:\google antigravity\module\audio` outside this repo — inspect only if relevant during Phase 4)
  4. Optional root-based implementation

### Phase 5 — Settings & Diagnostics Additions
- [ ] Add user-configurable audio buffer size / sample rate settings UI in `DiagnosticsScreen.kt` (currently displays telemetry only).

### Phase 6 — Full Testing & Optimization
- [ ] Measure audio latency, quality, stability, battery impact, background behavior, and edge-case cleanup across all target combinations on `RMX3870`.

### Phase 7 — Packaging & Distribution
- [ ] Add Gradle wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.properties`, `gradle-wrapper.jar`) if desired (requires JDK or official Gradle wrapper download).
- [ ] Add release build signing instructions/configuration and GitHub Release workflow (optional).
