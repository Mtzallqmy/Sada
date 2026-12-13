package app.sada

import android.content.Context
import android.media.*
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.*

internal suspend fun cut(ctx: Context, source: Uri, dest: Uri, audio: Boolean, start: Long, end: Long, progress: (Float)->Unit) {
    require(source != dest && end > start)
    val tmp = File.createTempFile("clip", ".mp4",ctx.cacheDir)
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(ctx,source,null)
        val mux = MediaMuxer(tmp.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val mapping = mutableMapOf<Int,Int>()
            var video = false
            var sound = false
            for (i in 0 until extractor.trackCount) {
                val fmt=extractor.getTrackFormat(i)
                val type=fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (type=="audio/mp4a-latm" && !sound) sound=true
                else if (!audio && !video && type in listOf("video/avc","video/hevc")) {
                    video=true
                    if(fmt.containsKey(MediaFormat.KEY_ROTATION)) mux.setOrientationHint(fmt.getInteger(MediaFormat.KEY_ROTATION))
                } else continue
                mapping[i]=mux.addTrack(fmt)
                extractor.selectTrack(i)
            }
            require(if(audio) sound else video)
            extractor.seekTo(start,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val base=extractor.sampleTime
            require(base>=0)
            val buffer=ByteBuffer.allocateDirect(8*1024*1024)
            val info=MediaCodec.BufferInfo()
            mux.start()
            var samples=0
            while(extractor.sampleTime in base until end) {
                currentCoroutineContext().ensureActive()
                val time=extractor.sampleTime
                val size=extractor.readSampleData(buffer,0)
                require(size in 1..buffer.capacity())
                val flags=if(extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.set(0,size,time-base,flags)
                mux.writeSampleData(mapping.getValue(extractor.sampleTrackIndex),buffer,info)
                if (++samples % 50 == 0) progress((time-base).toFloat()/(end-base)*.9f)
                if (!extractor.advance()) break
            }
            require(samples>0)
            mux.stop()
        } finally { mux.release() }
        currentCoroutineContext().ensureActive()
        ctx.contentResolver.openOutputStream(dest,"wt")!!.use { out ->
            tmp.inputStream().use { input ->
                val bytes=ByteArray(65536)
                while(true) {
                    currentCoroutineContext().ensureActive()
                    val n=input.read(bytes)
                    if(n<0) break
                    out.write(bytes,0,n)
                }
            }
        }
    } finally {
        extractor.release()
        tmp.delete()
    }
}

@Composable
fun Editor(s: Screen) {
    val player=s.player ?: return
    val id=player.currentMediaItem?.mediaId ?: return
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var begin by remember(id) { mutableLongStateOf(0L) }
    var end by remember(id) { mutableLongStateOf(player.duration) }
    var result by remember { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var request by remember { mutableStateOf<Triple<String,Long,Long>?>(null) }
    fun export(uri: Uri?, audio: Boolean) {
        val clip=request ?: return
        if(uri==null) return
        result=0
        progress=0f
        job=scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    cut(ctx,Uri.parse(clip.first),uri,audio,clip.second*1000L,clip.third*1000L) { progress=it }
                }
                result=1
            } catch(e: CancellationException) { result=3; throw e }
            catch(_:Exception) { result=2 }
            finally { job=null }
        }
    }
    val sound=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { export(it,true) }
    val video=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { export(it,false) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(label("قص وتصدير","Trim and export"),style=MaterialTheme.typography.headlineSmall)
        Text(label("حدّد الموضع من المشغّل ثم اضبط البداية والنهاية. يدعم AAC وفيديو H.264 وHEVC. يُحذف أي صوت غير AAC. يبدأ القص من الإطار المفتاحي السابق دون المؤثرات. ابق هنا حتى اكتمال الحفظ.","Seek in Player, then set each boundary. AAC and H.264/HEVC only. Starts at the previous keyframe. Non-AAC audio and effects are excluded. Stay here until saved."))
        OutlinedButton(onClick={begin=player.currentPosition}) { Text(label("البداية","Start")+"  ${begin/1000.0}s") }
        OutlinedButton(onClick={end=player.currentPosition}) { Text(label("النهاية","End")+"  ${end/1000.0}s") }
        TextButton(onClick={begin=0;end=player.duration}) { Text(label("الملف كاملًا","Full duration")) }
        if (job!=null) {
            LinearProgressIndicator(progress={progress})
            TextButton(onClick={job?.cancel()}) { Text(label("إلغاء","Cancel")) }
        } else {
            Button(enabled=end>begin,onClick={request=Triple(id,begin,end);sound.launch("Sada.m4a")}) { Text(label("استخراج الصوت","Extract audio")) }
            Button(enabled=end>begin,onClick={request=Triple(id,begin,end);video.launch("Sada.mp4")}) { Text(label("تصدير الفيديو","Export video")) }
        }
        if(result==1) Text(label("اكتمل الحفظ","Saved"))
        if(result>=2) Text(label("لم يكتمل التصدير. قد يبقى ملف فارغ أو جزئي.","Export incomplete. An empty or partial file may remain."))
    }
}
