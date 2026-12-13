package app.sada

import android.media.audiofx.Equalizer
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Controls @Inject constructor() {
    private var engine: ExoPlayer? = null
    private var equalizer: Equalizer? = null
    var bands by mutableStateOf(listOf<Pair<Int,Float>>())
        private set
    var range = -10f..10f
    var sleep by mutableStateOf<Sleep?>(null)
    var tracks by mutableIntStateOf(0)
    var segment by mutableStateOf<Segment?>(null)
    var skip by mutableStateOf(false)
    private var original = 1f

    fun attach(player: ExoPlayer) { engine = player }
    fun detach() {
        cancel()
        segment = null
        engine = null
        audioSession(0)
        skip = false
    }
    fun audioSession(id: Int) {
        runCatching { equalizer?.release() }
        equalizer = null
        bands = emptyList()
        if (id <= 0) return
        runCatching {
            val eq = Equalizer(0,id)
            equalizer = eq
            val limits = eq.bandLevelRange
            range = (limits[0]/100f)..(limits[1]/100f)
            bands = List(eq.numberOfBands.toInt()) {
                eq.getCenterFreq(it.toShort())/1000 to eq.getBandLevel(it.toShort())/100f
            }
        }
    }
    fun adjust(i: Int, gain: Float) {
        val eq = equalizer ?: return
        runCatching {
            eq.enabled = true
            check(eq.enabled)
            eq.setBandLevel(i.toShort(),(gain.coerceIn(range)*100).toInt().toShort())
            bands = bands.toMutableList().also { it[i] = it[i].first to eq.getBandLevel(i.toShort())/100f }
        }.onFailure { audioSession(0) }
    }
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun silence() {
        val p = engine ?: return
        p.skipSilenceEnabled = !p.skipSilenceEnabled
        skip = p.skipSilenceEnabled
    }
    fun cancel() {
        if (sleep != null) engine?.volume = original
        sleep = null
        tracks = 0
    }
    fun start(seconds: Int, fade: Boolean) {
        cancel()
        original = engine?.volume ?: 1f
        sleep = Sleep(SystemClock.elapsedRealtime()+seconds*1000L,if (fade) minOf(15000L,seconds*1000L) else 0L)
    }
    fun transition(reason: Int) {
        segment = null
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) tracks = 0
        if (tracks > 0 && (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)) {
            tracks--
            if (tracks == 0) engine?.pause()
        }
    }
    fun tick() {
        val p = engine ?: return
        val now = SystemClock.elapsedRealtime()
        sleep?.let {
            if (now >= it.deadline) {
                p.pause()
                cancel()
            } else {
                val v = original * it.gain(now)
                if (v != p.volume) p.volume = v
            }
        }
        segment?.let { if (p.isPlaying && it.loopAt(p.currentMediaItem?.mediaId,p.currentPosition)) p.seekTo(it.a) }
    }
}
