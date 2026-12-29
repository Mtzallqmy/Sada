package app.sada

import android.content.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import kotlinx.coroutines.*

fun Intent.incoming(): List<Uri> {
    val list = when (action) {
        Intent.ACTION_VIEW -> listOfNotNull(data)
        Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(this, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> return emptyList()
    }
    val clip = clipData
    return (list.take(200) + List(minOf(clip?.itemCount ?: 0, 200)) { clip?.getItemAt(it)?.uri })
        .filterNotNull().distinct().filter { QueuePolicy.allowed(it.toString()) }.take(200)
}

data class Song(
    val uri: Uri,
    val title: String,
    val folder: String,
    val video: Boolean,
    val date: Long,
    val artist: String = "",
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L
)

data class MediaInspect(
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val bitrateKbps: Int = 0,
    val sampleRateHz: Int = 0,
    val channels: Int = 0,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val audioCodec: String = "",
    val videoCodec: String = "",
    val supportsAudioExtract: Boolean = false,
    val supportsVideoExport: Boolean = false,
    val artwork: Bitmap? = null
)

private fun friendlyCodec(mime: String): String = when (mime) {
    "audio/mp4a-latm" -> "AAC"
    "audio/mpeg" -> "MP3"
    "audio/opus" -> "Opus"
    "audio/vorbis" -> "Vorbis"
    "audio/flac" -> "FLAC"
    "audio/raw" -> "PCM"
    "video/avc" -> "H.264 (AVC)"
    "video/hevc" -> "H.265 (HEVC)"
    "video/x-vnd.on2.vp9" -> "VP9"
    "video/av01" -> "AV1"
    else -> mime.substringAfter('/').uppercase()
}

suspend fun Context.inspectMedia(uri: Uri): MediaInspect = withContext(Dispatchers.IO) {
    var artist = ""
    var album = ""
    var durationMs = 0L
    var sizeBytes = 0L
    var bitrateKbps = 0
    var sampleRateHz = 0
    var channels = 0
    var videoWidth = 0
    var videoHeight = 0
    var audioCodec = ""
    var videoCodec = ""
    var supportsAudioExtract = false
    var supportsVideoExport = false
    var artwork: Bitmap? = null

    runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) sizeBytes = it.getLong(0)
        }
    }

    val retriever = MediaMetadataRetriever()
    runCatching {
        retriever.setDataSource(this@inspectMedia, uri)
        artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
        album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
        durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        bitrateKbps = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0) / 1000
        videoWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        videoHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val pic = retriever.embeddedPicture
        if (pic != null && pic.size <= 4 * 1024 * 1024) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(pic, 0, pic.size, opts)
            var sample = 1
            while (opts.outWidth / sample > 720 || opts.outHeight / sample > 720) sample *= 2
            artwork = BitmapFactory.decodeByteArray(
                pic,
                0,
                pic.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        }
    }
    runCatching { retriever.release() }

    val extractor = MediaExtractor()
    runCatching {
        extractor.setDataSource(this@inspectMedia, uri, null)
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("audio/") && audioCodec.isEmpty()) {
                audioCodec = friendlyCodec(mime)
                if (mime == "audio/mp4a-latm") supportsAudioExtract = true
                if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRateHz = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else if (mime.startsWith("video/") && videoCodec.isEmpty()) {
                videoCodec = friendlyCodec(mime)
                if (mime in listOf("video/avc", "video/hevc")) supportsVideoExport = true
                if (videoWidth == 0 && fmt.containsKey(MediaFormat.KEY_WIDTH)) videoWidth = fmt.getInteger(MediaFormat.KEY_WIDTH)
                if (videoHeight == 0 && fmt.containsKey(MediaFormat.KEY_HEIGHT)) videoHeight = fmt.getInteger(MediaFormat.KEY_HEIGHT)
            }
        }
    }
    runCatching { extractor.release() }

    MediaInspect(
        artist = artist,
        album = album,
        durationMs = durationMs,
        sizeBytes = sizeBytes,
        bitrateKbps = bitrateKbps,
        sampleRateHz = sampleRateHz,
        channels = channels,
        videoWidth = videoWidth,
        videoHeight = videoHeight,
        audioCodec = audioCodec,
        videoCodec = videoCodec,
        supportsAudioExtract = supportsAudioExtract,
        supportsVideoExport = supportsVideoExport,
        artwork = artwork
    )
}

suspend fun Context.catalog() = withContext(Dispatchers.IO) {
    val result = linkedMapOf<Uri, Song>()
    val resolver = contentResolver
    for (video in listOf(false, true)) {
        val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = if (video) {
            arrayOf("_id", "_display_name", "relative_path", "date_added", "duration", "_size")
        } else {
            arrayOf("_id", "_display_name", "relative_path", "date_added", "duration", "_size", "artist")
        }
        runCatching {
            resolver.query(collection, projection, null, null, "date_added DESC")?.use {
                while (it.moveToNext()) {
                    val uri = ContentUris.withAppendedId(collection, it.getLong(0))
                    val title = it.getString(1) ?: continue
                    val path = it.getString(2).orEmpty().trimEnd('/')
                    val date = it.getLong(3)
                    val duration = if (!it.isNull(4)) it.getLong(4) else 0L
                    val size = if (!it.isNull(5)) it.getLong(5) else 0L
                    val artist = if (!video && !it.isNull(6)) it.getString(6).orEmpty().takeUnless { a -> a == "<unknown>" }.orEmpty() else ""
                    result[uri] = Song(uri, title, path, video, date, artist, duration, size)
                }
            }
        }
    }
    resolver.persistedUriPermissions.filter { it.isReadPermission }.forEach { grant ->
        runCatching {
            val uri = grant.uri
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst()) {
                    val name = it.getString(0) ?: return@use
                    val size = if (!it.isNull(1)) it.getLong(1) else 0L
                    result[uri] = Song(
                        uri = uri,
                        title = name,
                        folder = uri.authority.orEmpty(),
                        video = resolver.getType(uri)?.startsWith("video/") == true,
                        date = grant.persistedTime / 1000,
                        sizeBytes = size
                    )
                }
            }
        }
    }
    result.values.sortedByDescending { it.date }
}
