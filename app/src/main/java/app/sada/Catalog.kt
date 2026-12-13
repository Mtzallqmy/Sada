package app.sada

import android.content.*
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import kotlinx.coroutines.*

fun Intent.incoming(): List<Uri> {
    val list = when(action) {
        Intent.ACTION_VIEW -> listOfNotNull(data)
        Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(this,Intent.EXTRA_STREAM,Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(this,Intent.EXTRA_STREAM,Uri::class.java).orEmpty()
        else -> return emptyList()
    }
    val clip = clipData
    return (list.take(200) + List(minOf(clip?.itemCount ?: 0,200)) { clip?.getItemAt(it)?.uri })
        .filterNotNull().distinct().filter { QueuePolicy.allowed(it.toString()) }.take(200)
}

data class Song(val uri: Uri, val title: String, val folder: String, val video: Boolean, val date: Long)

suspend fun Context.catalog() = withContext(Dispatchers.IO) {
    val result = linkedMapOf<Uri,Song>()
    val resolver = contentResolver
    for (video in listOf(false,true)) {
        val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val folder = if (android.os.Build.VERSION.SDK_INT >= 29) "relative_path" else "_data"
        runCatching {
            resolver.query(collection,arrayOf("_id","_display_name",folder,"date_added"),null,null,"date_added DESC")?.use {
                while (it.moveToNext()) {
                    val uri = ContentUris.withAppendedId(collection,it.getLong(0))
                    val path = it.getString(2).orEmpty().substringBeforeLast('/')
                    result[uri] = Song(uri,it.getString(1) ?: continue,path,video,it.getLong(3))
                }
            }
        }
    }
    resolver.persistedUriPermissions.filter { it.isReadPermission }.forEach { grant ->
        runCatching {
            val uri = grant.uri
            resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
                if (it.moveToFirst()) result[uri] = Song(uri,it.getString(0) ?: return@use,
                    uri.authority.orEmpty(),resolver.getType(uri)?.startsWith("video/")==true,grant.persistedTime/1000)
            }
        }
    }
    result.values.sortedByDescending { it.date }
}
