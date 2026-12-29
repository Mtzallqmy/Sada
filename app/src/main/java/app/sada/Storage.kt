package app.sada

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

@Entity
data class Playlist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long
)

@Entity(indices = [Index("playlistId")])
data class PlaylistTrack(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val uri: String,
    val title: String,
    val ordinal: Int
)

@Entity(indices = [Index("mediaUri")])
data class Bookmark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaUri: String,
    val positionMs: Long,
    val label: String,
    val createdAt: Long
)

data class PlaylistSummary(val playlist: Playlist, val trackCount: Int)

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

@Dao
interface PlaylistsDao {
    @Query("SELECT * FROM Playlist ORDER BY createdAt DESC")
    suspend fun all(): List<Playlist>

    @Insert
    suspend fun insertPlaylist(playlist: Playlist): Long

    @Query("UPDATE Playlist SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM Playlist WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM PlaylistTrack WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: Long)

    @Query("SELECT * FROM PlaylistTrack WHERE playlistId = :playlistId ORDER BY ordinal ASC, id ASC")
    suspend fun tracksFor(playlistId: Long): List<PlaylistTrack>

    @Query("SELECT COUNT(*) FROM PlaylistTrack WHERE playlistId = :playlistId")
    suspend fun countFor(playlistId: Long): Int

    @Query("SELECT EXISTS(SELECT 1 FROM PlaylistTrack WHERE playlistId = :playlistId AND uri = :uri)")
    suspend fun containsTrack(playlistId: Long, uri: String): Boolean

    @Insert
    suspend fun insertTrack(track: PlaylistTrack): Long

    @Query("DELETE FROM PlaylistTrack WHERE id = :id")
    suspend fun deleteTrack(id: Long)

    @Transaction
    suspend fun removePlaylistAndTracks(id: Long) {
        clearPlaylistTracks(id)
        deletePlaylist(id)
    }
}

@Dao
interface BookmarksDao {
    @Query("SELECT * FROM Bookmark WHERE mediaUri = :uri ORDER BY positionMs ASC")
    suspend fun forMedia(uri: String): List<Bookmark>

    @Insert
    suspend fun insert(bookmark: Bookmark): Long

    @Query("DELETE FROM Bookmark WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(
    entities = [Track::class, Playlist::class, PlaylistTrack::class, Bookmark::class],
    version = 2,
    exportSchema = false
)
abstract class Library : RoomDatabase() {
    abstract fun tracks(): Tracks
    abstract fun playlists(): PlaylistsDao
    abstract fun bookmarks(): BookmarksDao
}

private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `Playlist` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `PlaylistTrack` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `playlistId` INTEGER NOT NULL, `uri` TEXT NOT NULL, `title` TEXT NOT NULL, `ordinal` INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_PlaylistTrack_playlistId` ON `PlaylistTrack` (`playlistId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `Bookmark` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `mediaUri` TEXT NOT NULL, `positionMs` INTEGER NOT NULL, `label` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_Bookmark_mediaUri` ON `Bookmark` (`mediaUri`)")
    }
}

private val Context.store by preferencesDataStore("playback")

@Singleton
class Storage @Inject constructor(@ApplicationContext private val context: Context) {
    private val db by lazy {
        Room.databaseBuilder(context, Library::class.java, "queue.db")
            .addMigrations(MIGRATION_1_2)
            .build()
    }
    private val dao get() = db.tracks()
    private val playlistsDao get() = db.playlists()
    private val bookmarksDao get() = db.bookmarks()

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
        QueuePolicy.restore(
            dao.list().filter { it.uri in readable }.map { Entry(it.uri, it.title) },
            Cursor(state[current].orEmpty(), state[time] ?: 0)
        )
    }

    suspend fun resolveEntries(uris: List<Uri>, temporary: Boolean = false): List<Entry> = withContext(Dispatchers.IO) {
        uris.distinct().take(QueuePolicy.LIMIT).mapNotNull { uri ->
            if (!QueuePolicy.allowed(uri.toString())) return@mapNotNull null
            runCatching {
                val type = resolver.getType(uri).orEmpty()
                require(type == "application/ogg" || type.startsWith("audio/") || type.startsWith("video/"))
                val title = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
                if (!temporary) resolver.takePersistableUriPermission(uri, read)
                Entry(uri.toString(), (title ?: uri.lastPathSegment.orEmpty()).take(180))
            }.getOrNull()
        }
    }

    suspend fun select(uris: List<Uri>, temporary: Boolean = false): Queue? = withContext(Dispatchers.IO) {
        val entries = resolveEntries(uris, temporary)
        val queue = QueuePolicy.restore(entries, null) ?: return@withContext null
        if (!temporary) dao.replace(queue.items.mapIndexed { i, e -> Track(i, e.uri, e.title) })
        queue
    }

    suspend fun saveQueue(entries: List<Entry>) = withContext(Dispatchers.IO) {
        val readable = resolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }.toSet()
        val persistable = entries.filter { it.uri in readable }.take(QueuePolicy.LIMIT)
        dao.replace(persistable.mapIndexed { i, e -> Track(i, e.uri, e.title) })
    }

    suspend fun playlists(): List<PlaylistSummary> = withContext(Dispatchers.IO) {
        playlistsDao.all().map { PlaylistSummary(it, playlistsDao.countFor(it.id)) }
    }

    suspend fun createPlaylist(name: String): Long = withContext(Dispatchers.IO) {
        playlistsDao.insertPlaylist(Playlist(name = name.trim().take(64), createdAt = System.currentTimeMillis()))
    }

    suspend fun renamePlaylist(id: Long, name: String) = withContext(Dispatchers.IO) {
        playlistsDao.rename(id, name.trim().take(64))
    }

    suspend fun deletePlaylist(id: Long) = withContext(Dispatchers.IO) {
        playlistsDao.removePlaylistAndTracks(id)
    }

    suspend fun addTrackToPlaylist(playlistId: Long, uri: String, title: String): Boolean = withContext(Dispatchers.IO) {
        if (!QueuePolicy.allowed(uri)) return@withContext false
        if (playlistsDao.containsTrack(playlistId, uri)) return@withContext false
        val count = playlistsDao.countFor(playlistId)
        if (count >= QueuePolicy.LIMIT) return@withContext false
        playlistsDao.insertTrack(PlaylistTrack(playlistId = playlistId, uri = uri, title = title.take(180), ordinal = count))
        true
    }

    suspend fun playlistTracks(playlistId: Long): List<PlaylistTrack> = withContext(Dispatchers.IO) {
        playlistsDao.tracksFor(playlistId)
    }

    suspend fun removePlaylistTrack(trackId: Long) = withContext(Dispatchers.IO) {
        playlistsDao.deleteTrack(trackId)
    }

    suspend fun bookmarks(mediaUri: String): List<Bookmark> = withContext(Dispatchers.IO) {
        bookmarksDao.forMedia(mediaUri)
    }

    suspend fun addBookmark(mediaUri: String, positionMs: Long, label: String): Long = withContext(Dispatchers.IO) {
        bookmarksDao.insert(
            Bookmark(
                mediaUri = mediaUri,
                positionMs = positionMs.coerceAtLeast(0L),
                label = label.trim().take(64),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteBookmark(id: Long) = withContext(Dispatchers.IO) {
        bookmarksDao.delete(id)
    }
}
