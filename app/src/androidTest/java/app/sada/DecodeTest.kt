package app.sada

import android.net.Uri
import android.content.ComponentName
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import android.content.Context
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
    private fun wav(context: Context): File {
        val directory = File(context.cacheDir, "tones").apply { mkdirs() }
        val file = File.createTempFile("tone", ".wav", directory)
        val data = ByteBuffer.allocate(16044).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(16036).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(16000)
        repeat(8000) { data.putShort((500 * sin(it * 2 * Math.PI * 440 / 8000)).toInt().toShort()) }
        file.writeBytes(data.array())
        return file
    }

    @Test fun controllerPlayback() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val file = wav(context)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fixture", file)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                val token = SessionToken(context, ComponentName(context, Playback::class.java))
                val connection = MediaController.Builder(context, token)
                    .setApplicationLooper(android.os.Looper.getMainLooper()).buildAsync()
                val controller = connection.get(30, TimeUnit.SECONDS)
                val started = CountDownLatch(1)
                val ended = CountDownLatch(1)
                try {
                    instrumentation.runOnMainSync {
                        controller.addListener(object : Player.Listener {
                            override fun onIsPlayingChanged(isPlaying: Boolean) {
                                if (isPlaying) started.countDown()
                            }
                            override fun onPlaybackStateChanged(playbackState: Int) {
                                if (playbackState == Player.STATE_ENDED) ended.countDown()
                            }
                        })
                        controller.setMediaItem(MediaItem.Builder().setUri(uri)
                            .setMediaId(uri.toString()).build())
                        controller.prepare()
                        controller.play()
                    }
                    assertTrue("Session did not play", started.await(30,TimeUnit.SECONDS))
                    assertTrue("Session did not finish", ended.await(30,TimeUnit.SECONDS))
                } finally {
                    instrumentation.runOnMainSync {
                        controller.clearMediaItems()
                        controller.release()
                    }
                }
            }
        } finally {
            file.delete()
        }
    }

    @Test fun wavPlayback() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val file = wav(context)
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
