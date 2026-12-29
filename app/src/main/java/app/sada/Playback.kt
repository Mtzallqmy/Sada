package app.sada

import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

@AndroidEntryPoint
class Playback : MediaSessionService(), Player.Listener {
    @Inject lateinit var storage: Storage
    @Inject lateinit var controls: Controls
    private var ticker: Job? = null
    private lateinit var engine: ExoPlayer
    private lateinit var session: MediaSession
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val saves = Channel<Cursor>(Channel.CONFLATED)
    private var heartbeat: Job? = null

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        engine = ExoPlayer.Builder(this)
            .setAudioAttributes(attributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(10_000L)
            .setSeekForwardIncrementMs(10_000L)
            .build()
        controls.attach(engine)
        ticker = scope.launch {
            while (isActive) {
                controls.tick()
                delay(if (controls.segment != null) 60L else 250L)
            }
        }
        engine.addListener(this)
        session = MediaSession.Builder(this, engine)
            .setCallback(object : MediaSession.Callback {
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: List<MediaItem>
                ): ListenableFuture<List<MediaItem>> {
                    if (controller.uid != applicationInfo.uid || mediaItems.size > QueuePolicy.LIMIT ||
                        mediaItems.any { !QueuePolicy.allowed(it.mediaId) }) {
                        return Futures.immediateFailedFuture(SecurityException())
                    }
                    return Futures.immediateFuture(mediaItems.map {
                        MediaItem.Builder().setUri(it.mediaId).setMediaId(it.mediaId)
                            .setMediaMetadata(it.mediaMetadata).build()
                    })
                }
            }).build()
        scope.launch {
            for (cursor in saves) {
                try { storage.checkpoint(cursor) } catch (_: java.io.IOException) { }
            }
        }
        heartbeat = scope.launch {
            while (isActive) {
                delay(5000)
                if (engine.isPlaying) save()
            }
        }
    }

    private fun save() {
        val id = engine.currentMediaItem?.mediaId ?: return
        saves.trySend(Cursor(id, if (engine.playbackState == Player.STATE_ENDED) 0 else engine.currentPosition))
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_PLAYBACK_STATE_CHANGED
            )) save()
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onAudioSessionIdChanged(audioSessionId: Int) = controls.audioSession(audioSessionId)
    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = controls.transition(reason)
    override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_ENDED) controls.tracks = 0 }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        heartbeat?.cancel()
        ticker?.cancel()
        controls.detach()
        save()
        saves.close()
        engine.removeListener(this)
        session.release()
        engine.release()
        super.onDestroy()
    }
}
