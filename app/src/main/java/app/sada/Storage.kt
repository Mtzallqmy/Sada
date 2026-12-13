package app.sada

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import android.provider.OpenableColumns
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@HiltAndroidApp class Sada : Application()

@Entity
data class Track(@PrimaryKey val ordinal: Int, val uri: String, val title: String)

@Dao
interface Tracks {
    @Query("SELECT * FROM Track ORDER BY ordinal") suspend fun list(): List<Track>
    @Query("DELETE FROM Track") suspend fun clear()
    @Insert suspend fun insert(rows: List<Track>)
    @Transaction suspend fun replace(rows: List<Track>) {
        clear()
        insert(rows)
    }
}

@Database(entities = [Track::class], version = 1, exportSchema = false)
abstract class Library : RoomDatabase() {
    abstract fun tracks(): Tracks
}

private val Context.store by preferencesDataStore("playback")

@Singleton
class Storage @Inject constructor(@ApplicationContext private val context: Context) {
    private val dao by lazy {
        Room.databaseBuilder(context, Library::class.java, "queue.db").build().tracks()
    }
    private val resolver = context.contentResolver
    private val current = stringPreferencesKey("uri")
    private val time = longPreferencesKey("ms")
    private val read = Intent.FLAG_GRANT_READ_URI_PERMISSION

    suspend fun checkpoint(cursor: Cursor) {
        context.store.edit {
            it[current] = cursor.uri
            it[time] = cursor.position
        }
    }

    suspend fun restore(): Queue? = withContext(Dispatchers.IO) {
        val state = context.store.data.first()
        val readable = resolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }.toSet()
        QueuePolicy.restore(dao.list().filter { it.uri in readable }.map { Entry(it.uri,it.title) },
            Cursor(state[current].orEmpty(), state[time] ?: 0))
    }

    suspend fun select(uris: List<Uri>): Queue? = withContext(Dispatchers.IO) {
        val entries = uris.distinct().take(QueuePolicy.LIMIT).mapNotNull { uri ->
            if (!QueuePolicy.allowed(uri.toString())) return@mapNotNull null
            runCatching {
                val type = resolver.getType(uri).orEmpty()
                require(type.startsWith("audio/") || type.startsWith("video/"))
                val title = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null,null,null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
                resolver.takePersistableUriPermission(uri,read)
                Entry(uri.toString(), (title ?: uri.lastPathSegment.orEmpty()).take(180))
            }.getOrNull()
        }
        val queue = QueuePolicy.restore(entries,null) ?: return@withContext null
        val old = dao.list()
        dao.replace(queue.items.mapIndexed { i,e -> Track(i,e.uri,e.title) })
        val keep = queue.items.map { it.uri }.toSet()
        old.filterNot { it.uri in keep }.forEach {
            runCatching { resolver.releasePersistableUriPermission(it.uri.toUri(),read) }
        }
        queue
    }
}
