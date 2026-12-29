package app.sada

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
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
    private var bassBoost: BassBoost? = null
    private var loudness: LoudnessEnhancer? = null
    private var reverb: PresetReverb? = null

    var bands by mutableStateOf(listOf<Pair<Int, Float>>())
        private set
    var range = -10f..10f
    var eqEnabled by mutableStateOf(false)
        private set
    var eqPreset by mutableStateOf(EqPreset.FLAT)
        private set

    var bassSupported by mutableStateOf(false)
        private set
    var bassStrength by mutableIntStateOf(0)
        private set

    var loudnessSupported by mutableStateOf(false)
        private set
    var loudnessGainMb by mutableIntStateOf(0)
        private set

    var reverbSupported by mutableStateOf(false)
        private set
    var reverbPreset by mutableIntStateOf(PresetReverb.PRESET_NONE.toInt())
        private set

    var sleep by mutableStateOf<Sleep?>(null)
    var sleepTotalMs by mutableLongStateOf(0L)
        private set
    var tracks by mutableIntStateOf(0)
    var segment by mutableStateOf<Segment?>(null)
    var skip by mutableStateOf(false)
    var seekStepSeconds by mutableIntStateOf(10)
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
        runCatching { bassBoost?.release() }
        runCatching { loudness?.release() }
        runCatching { reverb?.release() }
        equalizer = null
        bassBoost = null
        loudness = null
        reverb = null
        bands = emptyList()
        eqEnabled = false
        eqPreset = EqPreset.FLAT
        bassSupported = false
        bassStrength = 0
        loudnessSupported = false
        loudnessGainMb = 0
        reverbSupported = false
        reverbPreset = PresetReverb.PRESET_NONE.toInt()
        if (id <= 0) return

        runCatching {
            val eq = Equalizer(0, id)
            equalizer = eq
            val limits = eq.bandLevelRange
            range = (limits[0] / 100f)..(limits[1] / 100f)
            bands = List(eq.numberOfBands.toInt()) {
                eq.getCenterFreq(it.toShort()) / 1000 to eq.getBandLevel(it.toShort()) / 100f
            }
            eqEnabled = eq.enabled
        }
        runCatching {
            val bass = BassBoost(0, id)
            if (bass.strengthSupported) {
                bassBoost = bass
                bassSupported = true
                bassStrength = bass.roundedStrength.toInt().coerceIn(0, 1000)
            } else {
                bass.release()
            }
        }
        runCatching {
            val loud = LoudnessEnhancer(id)
            loudness = loud
            loudnessSupported = true
            loudnessGainMb = 0
        }
        runCatching {
            val rev = PresetReverb(0, id)
            reverb = rev
            reverbSupported = true
            reverbPreset = PresetReverb.PRESET_NONE.toInt()
        }
    }

    fun toggleEq(enabled: Boolean) {
        val eq = equalizer ?: return
        runCatching {
            eq.enabled = enabled
            eqEnabled = eq.enabled
        }
    }

    fun adjust(i: Int, gain: Float) {
        val eq = equalizer ?: return
        runCatching {
            eq.enabled = true
            check(eq.enabled)
            eqEnabled = true
            eqPreset = EqPreset.CUSTOM
            eq.setBandLevel(i.toShort(), (gain.coerceIn(range) * 100).toInt().toShort())
            bands = bands.toMutableList().also { it[i] = it[i].first to eq.getBandLevel(i.toShort()) / 100f }
        }.onFailure { audioSession(0) }
    }

    fun applyPreset(preset: EqPreset) {
        val eq = equalizer ?: return
        runCatching {
            eq.enabled = preset != EqPreset.FLAT
            eqEnabled = eq.enabled
            val updated = bands.mapIndexed { i, band ->
                val target = preset.targetGainDb(band.first).coerceIn(range)
                eq.setBandLevel(i.toShort(), (target * 100).toInt().toShort())
                band.first to eq.getBandLevel(i.toShort()) / 100f
            }
            bands = updated
            eqPreset = preset
        }.onFailure { audioSession(0) }
    }

    fun setBass(strength: Int) {
        val bass = bassBoost ?: return
        val clamped = strength.coerceIn(0, 1000)
        runCatching {
            bass.setStrength(clamped.toShort())
            bass.enabled = clamped > 0
            bassStrength = clamped
        }.onFailure {
            bassSupported = false
            bassStrength = 0
        }
    }

    fun setLoudness(gainMb: Int) {
        val loud = loudness ?: return
        val clamped = gainMb.coerceIn(0, 1500)
        runCatching {
            loud.setTargetGain(clamped)
            loud.enabled = clamped > 0
            loudnessGainMb = clamped
        }.onFailure {
            loudnessSupported = false
            loudnessGainMb = 0
        }
    }

    fun setReverb(preset: Int) {
        val rev = reverb ?: return
        runCatching {
            rev.preset = preset.toShort()
            rev.enabled = preset != PresetReverb.PRESET_NONE.toInt()
            reverbPreset = preset
        }.onFailure {
            reverbSupported = false
            reverbPreset = PresetReverb.PRESET_NONE.toInt()
        }
    }

    fun resetAudioEffects() {
        applyPreset(EqPreset.FLAT)
        setBass(0)
        setLoudness(0)
        setReverb(PresetReverb.PRESET_NONE.toInt())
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
        sleepTotalMs = 0L
        tracks = 0
    }

    fun start(seconds: Int, fade: Boolean) {
        start(seconds, if (fade) 15 else 0)
    }

    fun start(seconds: Int, fadeSeconds: Int) {
        cancel()
        original = engine?.volume ?: 1f
        val durationMs = seconds.coerceAtLeast(0) * 1000L
        val fadeMs = if (fadeSeconds > 0) minOf(fadeSeconds * 1000L, durationMs) else 0L
        sleepTotalMs = durationMs
        sleep = Sleep(SystemClock.elapsedRealtime() + durationMs, fadeMs)
    }

    fun extendSleep(extraSeconds: Int) {
        val current = sleep ?: return
        val extraMs = extraSeconds * 1000L
        sleep = current.copy(deadline = current.deadline + extraMs)
        sleepTotalMs += extraMs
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
        segment?.let { if (p.isPlaying && it.loopAt(p.currentMediaItem?.mediaId, p.currentPosition)) p.seekTo(it.a) }
    }
}
