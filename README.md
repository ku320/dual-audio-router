# Dual Audio Router — Phase 1

Android Kotlin / Jetpack Compose project. Detects audio input and output devices, refreshes on connection changes, and lets you choose UI preferences. **Does not actually route audio.**

## Build using only your phone
1. Create a new GitHub repository (for example `dual-audio-router`).
2. Upload **the contents of this ZIP** to the repository root, preserving `.github/workflows/build-apk.yml` and the `app` directory. GitHub mobile browser with Desktop site enabled can help with uploading; uploading a ZIP as one file does **not** unpack it.
3. Open the repository's **Actions** tab → **Build Android APK** → **Run workflow**. It also runs on pushes to `main`.
4. Once the workflow succeeds, open its run → **Artifacts** → download `DualAudioRouter-Phase1-debug` ZIP → extract `app-debug.apk` → install on Android.

The GitHub Actions workflow uses Java 17, Gradle 8.11.1 and Android SDK in GitHub's hosted runner. No Gradle wrapper is included. First build has not been tested here; if it fails, inspect the build log and adjust.
