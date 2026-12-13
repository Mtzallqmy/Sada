package app.sada

import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ExportTest {
    @Test fun shareValidation() {
        val item=Uri.parse("content://example/file/1")
        val intent=Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM,
            arrayListOf(item,item,Uri.parse("file:///data/secret")))
        assertEquals(listOf(item),intent.incoming())
    }

    @Test fun trimAndExtract() = runBlocking {
        val instr=InstrumentationRegistry.getInstrumentation()
        val ctx=instr.targetContext
        val dir=File(ctx.cacheDir,"tones").apply { mkdirs() }
        val file=File(dir,"source.mp4")
        val data=instr.context.assets.open("clip.b64").use { Base64.decode(it.readBytes(),Base64.DEFAULT) }
        file.writeBytes(data)
        fun uri(f: File) = FileProvider.getUriForFile(ctx,ctx.packageName+".fixture",f)
        for (audio in listOf(true,false)) {
            val out=File(dir,if(audio) "cut.m4a" else "cut.mp4")
            cut(ctx,uri(file),uri(out),audio,0,1000000) {}
            val ex=MediaExtractor()
            try {
                ex.setDataSource(out.path)
                assertEquals(if(audio) 1 else 2,ex.trackCount)
                for (i in 0 until ex.trackCount) {
                    val fmt=ex.getTrackFormat(i)
                    if(audio) assertEquals("audio/mp4a-latm",fmt.getString(MediaFormat.KEY_MIME))
                    assertTrue(fmt.getLong(MediaFormat.KEY_DURATION) in 850000L..1200000L)
                }
                assertArrayEquals(data,file.readBytes())
            } finally { ex.release();out.delete() }
        }
        file.delete()
        Unit
    }
}
