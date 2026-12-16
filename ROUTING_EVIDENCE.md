# Routing evidence — RMX3870

## Status, 2026-12-16

Main was independently checked at `791bba35b7164ebf324fb8e3fbbbfebb5c26fee4`.
All original local tracked files matched that commit after CRLF/LF normalization;
only TODO.md was local-only. A bundled Git executable is now available; Java,
Gradle and gh remain unavailable. No local build was attempted.

ADB successfully started outside the restricted execution environment, but
`adb devices -l` returned an empty list twice. No device-specific route results,
logs, diagnostic exports, audio confirmations or root status have been obtained.

## What the APIs establish

- `AudioRecord/AudioTrack.setPreferredDevice` requests a route for that stream.
  Read `routedDevice` while the stream is active to establish Android's choice.
- `setCommunicationDevice` chooses an available output; Android selects its
  matching source. Other clients and audio-mode ownership affect priority.
  It does not promise independent wired input plus Bluetooth output in other apps.
- The foreground service keeps this app's streams alive. It is not a cross-app
  microphone injector or a system-wide routing service.
- Record Test observes capture and playback at different times. Only a live
  probe/monitor can establish concurrent routing, and neither proves audibility.
- ADB-started Shizuku has shell privileges, not automatically root/system
  permissions. Check its actual UID and permission results on this device.

Sources:
- https://developer.android.com/reference/android/media/AudioManager#setCommunicationDevice(android.media.AudioDeviceInfo)
- https://developer.android.com/develop/background-work/services/fgs/service-types
- https://developer.android.com/media/optimize/audio-focus
- https://github.com/RikkaApps/Shizuku

## Existing scripts: inspected, not executed

`F:\google antigravity\module\audio\audio_ctrl.sh` lines 155–230 and the older
`shizuku-audio-router/audio_ctrl.sh` use `cmd audio set-force-use`,
`cmd audio set-preferred-input`, custom settings and a persistent Bluetooth
property. They suppress command failures with `2>/dev/null || true` and save
requested choices in configuration. That output is not routing evidence.
Whether RMX3870 exposes those commands or consumes those settings is unknown.
Do not run the daemon or persistent-property writes as a feasibility test.

## Device evidence procedure

1. Run `tools/Collect-RoutingEvidence.ps1` from PowerShell. It selects only the
   expected serial, validates the model, records command exit codes and preserves
   stderr. It performs read-only checks and never runs su, roots, installs,
   changes settings, clears logs or starts a call.
2. With both headsets connected, record visible endpoint names/types/IDs.
3. In Media A2DP, select the wired microphone and Buds output. Apply Route,
   record five seconds, stop/play, then monitor at low volume. Repeat in
   Communication SCO/BLE using an actually available communication endpoint.
4. Export diagnostics after each operation. Record requested and observed input
   and output separately, including null/rejected/disconnected outcomes.
5. User confirms which output emitted sound and which microphone captured voice:
   keep phone/Buds microphones away, speak near the wired mic, then compare near
   phone/Buds. A level meter alone is not sufficient. Note latency, clipping and
   silence separately from route IDs.
6. Test background/screen-off, rotation, notification Stop, permission denial,
   wired/Bluetooth disconnect, focus interruption and rapid start/stop.
   Verify microphone indicator, service, focus and communication request clear.

## System-wide matrix (no completed tests)

| Target | Public API | ADB | Shizuku | Root feasibility | Physical confirmation |
|---|---|---|---|---|---|
| WhatsApp call | Pending | Pending | Pending | Not established | Pending |
| Discord voice | Pending | Pending | Pending | Not established | Pending |
| ChatGPT Voice | Pending | Pending | Pending | Not established | Pending |
| Game voice (title to identify) | Pending | Pending | Pending | Not established | Pending |

For each target, let the user start an intended test session. Capture baseline,
active input/output clients and mode owner while that app is active, and after
ending it. Keep this router's live monitor stopped when testing another app to
avoid confusing its streams with the target's. Any proposed ADB/Shizuku change
must first exist in on-device help/API evidence, report permission failures, and
have a recorded baseline and rollback. Recheck actual routes and physical audio.
Do not infer successful routing from an accepted command or preference.

Root feasibility requires device-specific policy/HAL evidence, verified root
availability and SELinux context. Presence of a su path alone proves neither
access nor workable routing. No rooting, bootloader unlock, policy edits, su
execution or persistent routing changes are part of this investigation.
