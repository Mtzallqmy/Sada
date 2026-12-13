# صدى · Sada

Development snapshot, phase 1. Minimum Android 8 (API 26). No release builds or signing material.

## Run and verify

Use JDK 17, Android SDK platform 36 and build tools 35.0.0. Set ANDROID_HOME or local.properties. Run `./gradlew testDebugUnitTest lintDebug compileDebugAndroidTestKotlin`. With a disposable device connected, run `./gradlew connectedDebugAndroidTest`. Open the root folder in Android Studio and run app in debug mode. First build requires access to Google Maven and Maven Central.

Select up to 200 distinct audio/video files with Android's document picker. A successful selection replaces the queue and starts playback. Tap a row to replay it. The system player surface includes transport and seeking. Use the chips to toggle video decoding, shuffle or repeat. Drag a slider and release to change speed or pitch. Reset restores both to 1.0.

## Boundaries

- Compose observes PlayerModel, a Hilt ViewModel that owns the MediaController connection. Playback owns the only ExoPlayer and publishes a MediaSession. Local audio focus management and becoming-noisy handling are enabled.
- Storage keeps ordered entries in Room and URI/time in Preferences DataStore. A conflated channel serializes checkpoints every five seconds during playback and on discontinuities. Restore is paused. Revoked grants are skipped. A process kill can lose the last checkpoint.
- Only content URIs returned by the picker with a persistent read grant and audio/video MIME type are imported. No blanket storage permission, network permission, cloud accounts or analytics. Document providers may themselves use a network. Names and URIs reside in app-private storage without additional encryption. Selecting new files releases previous grants where possible. Originals are never edited.
- Media3 and device decoders determine actual format support. No bundled native decoder or ABI-specific payload. No claim of ARM device validation. The development UI uses system fonts and a dark palette. Advanced library, sharing, timer, PiP, crossfade, studio, editing, AI, automotive integrations and production branding remain outstanding.

## Acceptance gates

The JVM tests cover queue policy only. DecodeTest writes a one-second PCM WAV and checks ExoPlayer reaches the expected end position. A second test opens a debug-only fixture URI through MediaController and checks the service starts and finishes playback. Neither test verifies audible output, document import or headphones. CI targets API 26 and 35 emulators and includes PR dependency review where enabled. Do not publish until all phases pass, including real devices, background playback, audio routing, RTL, efficiency, license and security reviews. No signing job is configured.
