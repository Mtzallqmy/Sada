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
    val index: Int = 0,
    val playing: Boolean = false,
    val video: Boolean = false,
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val audioOnly: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = 0,
    val error: Int? = null
)

@HiltViewModel
class PlayerModel @Inject constructor(
    @ApplicationContext context: Context, val controls: Controls, private val storage: Storage
) : ViewModel(), Player.Listener {
    val state = MutableStateFlow(Screen())
    private val connection = MediaController.Builder(context,
        SessionToken(context, ComponentName(context, Playback::class.java))).buildAsync()

    init {
        connection.addListener({
            if (!connection.isCancelled) {
                val player = runCatching { connection.get() }.getOrNull()
                if (player == null) state.value = Screen(error = R.string.connection_error)
                else {
                    state.value = Screen(player)
                    player.addListener(this)
                    if (player.mediaItemCount == 0) load(null) else {
                        state.value = state.value.copy(busy = false)
                        refresh(player)
                    }
                }
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(context))
    }

    fun load(uris: List<Uri>?, temporary: Boolean = false) {
        val p = state.value.player ?: return
        if (uris != null && (uris.isEmpty() || state.value.busy)) return
        state.value = state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val q = if (uris == null) storage.restore() else storage.select(uris,temporary)
                if (q != null) {
                    p.setMediaItems(q.items.map {
                        MediaItem.Builder().setMediaId(it.uri).setUri(it.uri)
                            .setMediaMetadata(MediaMetadata.Builder().setTitle(it.title).build()).build()
                    }, q.index, q.position)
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

    private fun refresh(p: Player) {
        state.value = state.value.copy(
            items = List(p.mediaItemCount) { p.getMediaItemAt(it).mediaMetadata.title.toString() },
            index = p.currentMediaItemIndex, playing = p.isPlaying,
            video = p.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO),
            speed = p.playbackParameters.speed, pitch = p.playbackParameters.pitch,
            shuffle = p.shuffleModeEnabled, repeat = p.repeatMode,
            audioOnly = C.TRACK_TYPE_VIDEO in p.trackSelectionParameters.disabledTrackTypes,
            error = if (p.playerError != null) R.string.decode_error else
                state.value.error?.takeUnless { it == R.string.decode_error }
        )
    }
    override fun onEvents(player: Player, events: Player.Events) = refresh(player)
    override fun onCleared() {
        state.value.player?.removeListener(this)
        MediaController.releaseFuture(connection)
    }
}
