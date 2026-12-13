# Sada · صدى
Android 8+, offline preview 0.2.0. See [Arabic instructions](README.ar.md).

Use JDK 17, Android SDK 36 and build tools 35.0.0. Run `./gradlew testDebugUnitTest lintDebug assemblePreview` and `./gradlew connectedDebugAndroidTest` with a disposable emulator. Preview uses app.sada.preview and a local development signature. There is no production signing configuration. A build from a different key requires removing the preview and losing its private data.

Compose and Hilt connect PlayerModel to a Media3 session and ExoPlayer service. Select up to 200 documents to replace the persisted Room queue. DataStore records checkpoints. Read grants remain for library access until revoked or app data is cleared. Shared files and MediaStore selections play temporarily. Scanning needs optional media access. External providers may use their own network. Favorites and one bookmark per item are local.

The timer uses elapsed realtime in the live service and ends on process death. A track counter includes the current item. The EQ requires Android audio effects support and may reset when the audio session changes. A/B repeat uses polling, not sample accuracy. PiP needs device support. Export copies tracks without transcoding, using a temporary file. Video starts at the preceding keyframe. Only AAC audio and AVC/HEVC video are considered. Non-AAC audio is omitted from video exports. Leave the editor open until completion. Canceled output can be incomplete.

Outstanding: custom software decoders, comprehensive playlists and metadata editing, true multitrack DSP and effects rendering, AI, automotive/casting features, complete visual system and hardware/security/production validation. No release APKs.
