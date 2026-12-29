# Sada · صدى (v0.3.0 — Android 12+ • 64-bit)
Offline Arabic-first Material 3 media player, audio DSP studio, sleep timer, and lossless clip trimmer built for **Android 12+ (API 31–36)** and **64-bit (`arm64-v8a`) APKs**. See [Arabic guide](README.ar.md).

## Build & Verify
Use JDK 17+ (JVM target 17 configured for Java & Kotlin), Android SDK 36, and build tools 35.0.0:

```bash
./gradlew testDebugUnitTest lintDebug compileDebugAndroidTestKotlin assemblePreview assembleRelease
```

For instrumentation checks on an API 31+ `x86_64` emulator:

```bash
./gradlew connectedDebugAndroidTest
```

## Highlights
- **Android 12+ & 64-bit Ready**: `minSdk 31`, `targetSdk 36`, `arm64-v8a` ABI packaging with `useLegacyPackaging = false` (16 KB page alignment ready), Android 12+ SplashScreen API, Material You Dynamic Color & monochrome themed icon, predictive back, per-app locale config, and Auto-PiP for active video playback.
- **Arabic-First Material 3 UI**: 5 curated themes (Sada Midnight, Material You Dynamic, Arabian Emerald, AMOLED Black, Daylight), instant Arabic RTL / System / English language toggle, bottom navigation bar, floating mini-player bar, animated acoustic visualizer, and embedded artwork display.
- **Smart Library & Custom Playlists**: MediaStore + SAF catalog with search, sorting (newest/name/duration/size), folder browsing, play-all, favorites, and Room-persisted custom playlists (migrated cleanly from DB v1 to v2).
- **Audio Studio**: 8-preset Equalizer, Bass Boost, Loudness Enhancer, Room Reverb, Speed/Pitch presets & dials, Skip Silence, A–B Loop, and unlimited timestamped & labeled bookmarks per track.
- **Visual Trim & Export**: Dual-thumb `RangeSlider`, `±1s` fine controls, live clip preview, codec compatibility indicator, and fast stream-copy M4A/MP4 export.
