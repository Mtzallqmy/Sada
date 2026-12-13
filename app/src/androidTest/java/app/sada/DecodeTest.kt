package app.sada

import android.net.Uri
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class DecodeTest {
    @Test fun wavPlayback() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val file = File.createTempFile("tone", ".wav", context.cacheDir)
        val data = ByteBuffer.allocate(16044).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(16036).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(16000)
        repeat(8000) { data.putShort((500 * sin(it * 2 * Math.PI * 440 / 8000)).toInt().toShort()) }
        file.writeBytes(data.array())
        val done = CountDownLatch(1)
        lateinit var engine: ExoPlayer
        var end = -1L
        var failure: PlaybackException? = null
        instrumentation.runOnMainSync {
            engine = ExoPlayer.Builder(context).build()
            engine.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        end = engine.currentPosition
                        done.countDown()
                    }
                }
                override fun onPlayerError(error: PlaybackException) {
                    failure = error
                    done.countDown()
                }
            })
            engine.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            engine.prepare()
            engine.play()
        }
        try {
            assertTrue(done.await(15,TimeUnit.SECONDS))
            assertNull(failure)
            assertTrue("Position $end", end in 950L..1050L)
        } finally {
            instrumentation.runOnMainSync { engine.release() }
            file.delete()
        }
    }
}
