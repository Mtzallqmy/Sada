package app.sada

import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.Player
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class TimerTest {
    @Test fun stopAndRestoreVolume() {
        val env = InstrumentationRegistry.getInstrumentation()
        env.runOnMainSync {
            val p = ExoPlayer.Builder(env.targetContext).build()
            val controls = Controls()
            try {
                controls.attach(p)
                p.volume = 0.6f
                p.play()
                controls.start(10,true)
                controls.cancel()
                assertTrue(p.playWhenReady)
                controls.start(0,true)
                controls.tick()
                assertFalse(p.playWhenReady)
                assertEquals(.6f,p.volume,.001f)
                p.play()
                controls.tracks=2
                controls.transition(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
                assertTrue(p.playWhenReady)
                controls.transition(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
                assertFalse(p.playWhenReady)
            } finally {
                controls.detach()
                p.release()
            }
        }
    }
}
