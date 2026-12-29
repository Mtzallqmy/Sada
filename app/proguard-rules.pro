# Sada ProGuard / R8 rules for 64-bit release builds
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Media3 / ExoPlayer
-dontwarn androidx.media3.**
-keep class androidx.media3.** { *; }

# Room entities and DAOs
-keep class app.sada.Track { *; }
-keep class app.sada.Playlist { *; }
-keep class app.sada.PlaylistTrack { *; }
-keep class app.sada.Bookmark { *; }
-keep class * extends androidx.room.RoomDatabase
