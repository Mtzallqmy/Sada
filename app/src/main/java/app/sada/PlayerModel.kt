package app.sada

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.*
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

data class Screen(
    val player: MediaController? = null,
    val busy: Boolean = true,
    val items: List<String> = emptyList(),
    val uris: List<String> = emptyList(),
    val currentUri: String? = null,
    val index: Int = 0,
    val playing: Boolean = false,
    val video: Boolean = false,
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val audioOnly: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = 0,
    val error: Int? = null,
    val inspect: MediaInspect? = null,
    val bookmarks: List<Bookmark> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList()
)

@HiltViewModel
class PlayerModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    val controls: Controls,
    private val storage: Storage
) : ViewModel(), Player.Listener {
    val state = MutableStateFlow(Screen())
    private var inspectJob: Job? = null
    private var inspectedUri: String? = null

    private val connection = MediaController.Builder(
        appContext,
        SessionToken(appContext, ComponentName(appContext, Playback::class.java))
    ).buildAsync()

    init {
        refreshPlaylists()
        connection.addListener({
            if (!connection.isCancelled) {
                val player = runCatching { connection.get() }.getOrNull()
                if (player == null) state.value = state.value.copy(busy = false, error = R.string.connection_error)
                else {
                    state.value = state.value.copy(player = player)
                    player.addListener(this)
                    if (player.mediaItemCount == 0) load(null) else {
                        state.value = state.value.copy(busy = false)
                        refresh(player)
                    }
                }
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(appContext))
    }

    fun load(uris: List<Uri>?, temporary: Boolean = false) {
        val p = state.value.player ?: return
        if (uris != null && (uris.isEmpty() || state.value.busy)) return
        state.value = state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val q = if (uris == null) storage.restore() else storage.select(uris, temporary)
                if (q != null) {
                    p.setMediaItems(
                        q.items.map { entry ->
                            MediaItem.Builder().setMediaId(entry.uri).setUri(entry.uri)
                                .setMediaMetadata(MediaMetadata.Builder().setTitle(entry.title).build())
                                .build()
                        },
                        q.index,
                        q.position
                    )
                    p.prepare()
                    if (uris != null) p.play()
                }
                if (uris != null && q?.items?.size != uris.size)
                    state.value = state.value.copy(error = R.string.import_error)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.value = state.value.copy(error = R.string.import_error)
            } finally {
                state.value = state.value.copy(busy = false)
                refresh(p)
            }
        }
    }

    fun loadSongs(songs: List<Song>, startIndex: Int = 0) {
        val p = state.value.player ?: return
        val filtered = songs.filter { QueuePolicy.allowed(it.uri.toString()) }.distinctBy { it.uri }.take(QueuePolicy.LIMIT)
        if (filtered.isEmpty()) return
        val idx = startIndex.coerceIn(0, filtered.lastIndex)
        p.setMediaItems(
            filtered.map { song ->
                MediaItem.Builder().setMediaId(song.uri.toString()).setUri(song.uri)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(song.title)
                            .setArtist(song.artist.ifBlank { null })
                            .build()
                    ).build()
            },
            idx,
            0L
        )
        p.prepare()
        p.play()
        refresh(p)
    }

    fun append(uris: List<Uri>, temporary: Boolean = false) {
        val p = state.value.player ?: return
        if (uris.isEmpty() || state.value.busy) return
        if (p.mediaItemCount == 0) {
            load(uris, temporary)
            return
        }
        state.value = state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val existing = List(p.mediaItemCount) { p.getMediaItemAt(it).mediaId }.toSet()
                val remainingSlots = (QueuePolicy.LIMIT - p.mediaItemCount).coerceAtLeast(0)
                val entries = storage.resolveEntries(uris, temporary)
                    .filter { it.uri !in existing }
                    .take(remainingSlots)
                if (entries.isNotEmpty()) {
                    p.addMediaItems(entries.map { entry ->
                        MediaItem.Builder().setMediaId(entry.uri).setUri(entry.uri)
                            .setMediaMetadata(MediaMetadata.Builder().setTitle(entry.title).build())
                            .build()
                    })
                    persistCurrentQueue(p)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.value = state.value.copy(error = R.string.import_error)
            } finally {
                state.value = state.value.copy(busy = false)
                refresh(p)
            }
        }
    }

    fun appendSong(song: Song) {
        val p = state.value.player ?: return
        val id = song.uri.toString()
        if (!QueuePolicy.allowed(id)) return
        if (p.mediaItemCount == 0) {
            loadSongs(listOf(song), 0)
            return
        }
        val exists = (0 until p.mediaItemCount).any { p.getMediaItemAt(it).mediaId == id }
        if (!exists && p.mediaItemCount < QueuePolicy.LIMIT) {
            p.addMediaItem(
                MediaItem.Builder().setMediaId(id).setUri(song.uri)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(song.title)
                            .setArtist(song.artist.ifBlank { null })
                            .build()
                    ).build()
            )
            refresh(p)
        }
    }

    fun removeFromQueue(index: Int) {
        val p = state.value.player ?: return
        if (index !in 0 until p.mediaItemCount) return
        p.removeMediaItem(index)
        viewModelScope.launch { persistCurrentQueue(p) }
        refresh(p)
    }

    fun moveInQueue(from: Int, to: Int) {
        val p = state.value.player ?: return
        if (from !in 0 until p.mediaItemCount || to !in 0 until p.mediaItemCount || from == to) return
        p.moveMediaItem(from, to)
        viewModelScope.launch { persistCurrentQueue(p) }
        refresh(p)
    }

    fun clearQueue() {
        val p = state.value.player ?: return
        p.stop()
        p.clearMediaItems()
        controls.segment = null
        viewModelScope.launch { storage.saveQueue(emptyList()) }
        refresh(p)
    }

    private suspend fun persistCurrentQueue(p: Player) {
        val entries = List(p.mediaItemCount) { i ->
            val item = p.getMediaItemAt(i)
            Entry(item.mediaId, item.mediaMetadata.title?.toString().orEmpty())
        }
        runCatching { storage.saveQueue(entries) }
    }

    fun addBookmark(positionMs: Long, note: String) {
        val uri = state.value.currentUri ?: return
        viewModelScope.launch {
            storage.addBookmark(uri, positionMs, note)
            state.value = state.value.copy(bookmarks = storage.bookmarks(uri))
        }
    }

    fun deleteBookmark(id: Long) {
        val uri = state.value.currentUri ?: return
        viewModelScope.launch {
            storage.deleteBookmark(id)
            state.value = state.value.copy(bookmarks = storage.bookmarks(uri))
        }
    }

    fun refreshPlaylists() {
        viewModelScope.launch {
            val list = runCatching { storage.playlists() }.getOrDefault(emptyList())
            state.value = state.value.copy(playlists = list)
        }
    }

    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            storage.createPlaylist(name)
            refreshPlaylists()
        }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch {
            storage.deletePlaylist(id)
            refreshPlaylists()
        }
    }

    fun addToPlaylist(playlistId: Long, uri: String, title: String) {
        viewModelScope.launch {
            storage.addTrackToPlaylist(playlistId, uri, title)
            refreshPlaylists()
        }
    }

    fun playPlaylist(playlistId: Long, onReady: () -> Unit = {}) {
        val p = state.value.player ?: return
        viewModelScope.launch {
            val tracks = storage.playlistTracks(playlistId)
            val valid = tracks.filter { QueuePolicy.allowed(it.uri) }
            if (valid.isNotEmpty()) {
                p.setMediaItems(valid.map { t ->
                    MediaItem.Builder().setMediaId(t.uri).setUri(t.uri)
                        .setMediaMetadata(MediaMetadata.Builder().setTitle(t.title).build())
                        .build()
                }, 0, 0L)
                p.prepare()
                p.play()
                refresh(p)
                onReady()
            }
        }
    }

    suspend fun getPlaylistTracks(playlistId: Long): List<PlaylistTrack> = storage.playlistTracks(playlistId)

    fun removeTrackFromPlaylist(trackId: Long) {
        viewModelScope.launch {
            storage.removePlaylistTrack(trackId)
            refreshPlaylists()
        }
    }

    private fun refresh(p: Player) {
        val count = p.mediaItemCount
        val titles = List(count) { p.getMediaItemAt(it).mediaMetadata.title?.toString().orEmpty() }
        val ids = List(count) { p.getMediaItemAt(it).mediaId }
        val currentId = p.currentMediaItem?.mediaId
        state.value = state.value.copy(
            items = titles,
            uris = ids,
            currentUri = currentId,
            index = p.currentMediaItemIndex.coerceAtLeast(0),
            playing = p.isPlaying,
            video = p.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO),
            speed = p.playbackParameters.speed,
            pitch = p.playbackParameters.pitch,
            shuffle = p.shuffleModeEnabled,
            repeat = p.repeatMode,
            audioOnly = C.TRACK_TYPE_VIDEO in p.trackSelectionParameters.disabledTrackTypes,
            error = if (p.playerError != null) R.string.decode_error else
                state.value.error?.takeUnless { it == R.string.decode_error }
        )
        if (currentId != inspectedUri) {
            inspectedUri = currentId
            inspectJob?.cancel()
            if (currentId == null) {
                state.value = state.value.copy(inspect = null, bookmarks = emptyList())
            } else {
                inspectJob = viewModelScope.launch {
                    val marks = runCatching { storage.bookmarks(currentId) }.getOrDefault(emptyList())
                    state.value = state.value.copy(bookmarks = marks)
                    val info = runCatching { appContext.inspectMedia(Uri.parse(currentId)) }.getOrNull()
                    if (inspectedUri == currentId) {
                        state.value = state.value.copy(inspect = info)
                    }
                }
            }
        }
    }

    override fun onEvents(player: Player, events: Player.Events) = refresh(player)

    override fun onCleared() {
        inspectJob?.cancel()
        state.value.player?.removeListener(this)
        MediaController.releaseFuture(connection)
    }
}
