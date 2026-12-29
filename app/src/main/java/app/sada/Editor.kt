package app.sada

import android.content.Context
import android.media.*
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.*

internal suspend fun cut(
    ctx: Context,
    source: Uri,
    dest: Uri,
    audio: Boolean,
    start: Long,
    end: Long,
    progress: (Float) -> Unit
) {
    require(source != dest && end > start)
    val tmp = File.createTempFile("clip", ".mp4", ctx.cacheDir)
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(ctx, source, null)
        val mux = MediaMuxer(tmp.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val mapping = mutableMapOf<Int, Int>()
            var video = false
            var sound = false
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val type = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (type == "audio/mp4a-latm" && !sound) sound = true
                else if (!audio && !video && type in listOf("video/avc", "video/hevc")) {
                    video = true
                    if (fmt.containsKey(MediaFormat.KEY_ROTATION)) {
                        mux.setOrientationHint(fmt.getInteger(MediaFormat.KEY_ROTATION))
                    }
                } else continue
                mapping[i] = mux.addTrack(fmt)
                extractor.selectTrack(i)
            }
            require(if (audio) sound else video)
            extractor.seekTo(start, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val base = extractor.sampleTime
            require(base >= 0)
            val buffer = ByteBuffer.allocateDirect(8 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            mux.start()
            var samples = 0
            while (extractor.sampleTime in base until end) {
                currentCoroutineContext().ensureActive()
                val time = extractor.sampleTime
                val size = extractor.readSampleData(buffer, 0)
                require(size in 1..buffer.capacity())
                val flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                info.set(0, size, time - base, flags)
                mux.writeSampleData(mapping.getValue(extractor.sampleTrackIndex), buffer, info)
                if (++samples % 50 == 0) progress((time - base).toFloat() / (end - base) * .9f)
                if (!extractor.advance()) break
            }
            require(samples > 0)
            mux.stop()
        } finally {
            mux.release()
        }
        currentCoroutineContext().ensureActive()
        ctx.contentResolver.openOutputStream(dest, "wt")!!.use { out ->
            tmp.inputStream().use { input ->
                val bytes = ByteArray(65536)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(bytes)
                    if (n < 0) break
                    out.write(bytes, 0, n)
                }
            }
        }
    } finally {
        extractor.release()
        tmp.delete()
    }
}

@Composable
fun Editor(s: Screen, controls: Controls) {
    val player = s.player
    val id = s.currentUri
    if (player == null || id == null) {
        EmptyStateView(
            icon = Icons.Rounded.ContentCut,
            title = txt("استوديو القص والتصدير", "Trim & Export Studio"),
            subtitle = txt("اختر ملف صوت أو فيديو لقص جزء منه أو استخراج الصوت بجودة أصلية بدون إعادة ضغط.", "Play an audio or video file to trim clips or extract AAC audio losslessly.")
        )
        return
    }

    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val totalDuration = player.duration.coerceAtLeast(s.inspect?.durationMs ?: 0L).coerceAtLeast(1000L)
    val trackTitle = s.items.getOrNull(s.index).orEmpty()

    var begin by remember(id) { mutableLongStateOf(0L) }
    var end by remember(id) { mutableLongStateOf(totalDuration) }
    var result by remember(id) { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var request by remember { mutableStateOf<Triple<String, Long, Long>?>(null) }

    LaunchedEffect(totalDuration) {
        if (end <= 0L || end > totalDuration) end = totalDuration
        if (begin >= end) begin = 0L
    }

    fun export(uri: Uri?, audio: Boolean) {
        val clip = request ?: return
        if (uri == null) return
        result = 0
        progress = 0f
        job = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    cut(ctx, Uri.parse(clip.first), uri, audio, clip.second * 1000L, clip.third * 1000L) {
                        progress = it
                    }
                }
                progress = 1f
                result = 1
            } catch (e: CancellationException) {
                result = 3
                throw e
            } catch (_: Exception) {
                result = 2
            } finally {
                job = null
            }
        }
    }

    val sound = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { export(it, true) }
    val video = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { export(it, false) }

    val info = s.inspect
    val clipDuration = (end - begin).coerceAtLeast(0L)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Track Compatibility Card
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.ContentCut, null, tint = MaterialTheme.colorScheme.primary)
                Text(txt("القص السريع واستخراج الصوت", "Lossless Trim & Extract"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(
                txt(
                    "قصّ بدون إعادة ترميز (سريع وبنفس الجودة الأصلية). يدعم صوت AAC وفيديو H.264/HEVC. يبدأ قصّ الفيديو من الإطار المفتاحي السابق، واترك الشاشة مفتوحة حتى اكتمال الحفظ.",
                    "Fast stream-copy trim without re-encoding. Supports AAC audio and H.264/HEVC video. Video starts at the preceding keyframe. Keep this screen open until saved."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (info != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = {},
                        leadingIcon = {
                            Icon(
                                if (info.supportsAudioExtract) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                                null,
                                Modifier.size(16.dp),
                                tint = if (info.supportsAudioExtract) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        label = {
                            Text(
                                if (info.audioCodec.isNotBlank()) "${txt("الصوت", "Audio")}: ${info.audioCodec}"
                                else txt("بدون صوت", "No audio")
                            )
                        }
                    )
                    if (info.videoCodec.isNotBlank()) {
                        AssistChip(
                            onClick = {},
                            leadingIcon = {
                                Icon(
                                    if (info.supportsVideoExport) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                                    null,
                                    Modifier.size(16.dp),
                                    tint = if (info.supportsVideoExport) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            label = { Text("${txt("الفيديو", "Video")}: ${info.videoCodec}") }
                        )
                    }
                }
            }
        }

        // 2. Interactive Visual Timeline Range Selector
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(txt("نطاق القص", "Trim range"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        txt("مدة المقطع: ${SadaFormat.clock(clipDuration)}", "Clip: ${SadaFormat.clock(clipDuration)}"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }

            RangeSlider(
                value = begin.toFloat().coerceIn(0f, totalDuration.toFloat())..end.toFloat().coerceIn(0f, totalDuration.toFloat()),
                onValueChange = { range ->
                    begin = range.start.toLong().coerceIn(0L, totalDuration)
                    end = range.endInclusive.toLong().coerceIn(begin, totalDuration)
                },
                valueRange = 0f..totalDuration.toFloat()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Start fine-tune card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(txt("البداية", "Start"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(SadaFormat.clockPrecise(begin), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilledTonalIconButton(
                                onClick = { begin = (begin - 1000L).coerceAtLeast(0L) },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Rounded.Remove, "-1s", Modifier.size(16.dp)) }
                            FilledTonalIconButton(
                                onClick = { begin = (begin + 1000L).coerceAtMost((end - 200L).coerceAtLeast(0L)) },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Rounded.Add, "+1s", Modifier.size(16.dp)) }
                        }
                        TextButton(
                            onClick = {
                                val pos = player.currentPosition.coerceIn(0L, totalDuration)
                                begin = pos
                                if (end <= begin) end = totalDuration
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(txt("من المشغّل", "From player"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                // End fine-tune card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(txt("النهاية", "End"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(SadaFormat.clockPrecise(end), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilledTonalIconButton(
                                onClick = { end = (end - 1000L).coerceAtLeast(begin + 200L) },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Rounded.Remove, "-1s", Modifier.size(16.dp)) }
                            FilledTonalIconButton(
                                onClick = { end = (end + 1000L).coerceAtMost(totalDuration) },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Rounded.Add, "+1s", Modifier.size(16.dp)) }
                        }
                        TextButton(
                            onClick = {
                                val pos = player.currentPosition.coerceIn(0L, totalDuration)
                                if (pos > begin) end = pos
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(txt("من المشغّل", "From player"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    modifier = Modifier.weight(1f),
                    enabled = end > begin + 200L,
                    shape = RoundedCornerShape(14.dp),
                    onClick = {
                        controls.segment = Segment(id, begin, end)
                        player.seekTo(begin)
                        player.prepare()
                        player.play()
                    }
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(txt("معاينة المقطع", "Preview clip"))
                }
                OutlinedButton(
                    shape = RoundedCornerShape(14.dp),
                    onClick = {
                        begin = 0L
                        end = totalDuration
                        controls.segment = null
                    }
                ) {
                    Text(txt("كامل الملف", "Full file"))
                }
            }
        }

        // 3. Export Actions Card
        SectionCard {
            if (job != null) {
                Text(
                    txt("جارٍ التصدير... ${(progress * 100).toInt()}%", "Exporting... ${(progress * 100).toInt()}%"),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                OutlinedButton(
                    onClick = { job?.cancel() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(txt("إلغاء التصدير", "Cancel export"))
                }
            } else {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = end > begin,
                    shape = RoundedCornerShape(16.dp),
                    onClick = {
                        request = Triple(id, begin, end)
                        sound.launch(SadaFormat.safeExportName(trackTitle, "m4a"))
                    }
                ) {
                    Icon(Icons.Rounded.AudioFile, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(txt("استخراج وحفظ الصوت (M4A)", "Extract & save audio (M4A)"))
                }
                FilledTonalButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = end > begin,
                    shape = RoundedCornerShape(16.dp),
                    onClick = {
                        request = Triple(id, begin, end)
                        video.launch(SadaFormat.safeExportName(trackTitle, "mp4"))
                    }
                ) {
                    Icon(Icons.Rounded.VideoFile, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(txt("قصّ وتصدير الفيديو (MP4)", "Trim & export video (MP4)"))
                }
            }

            if (result == 1) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary)
                        Text(txt("اكتمل الحفظ بنجاح!", "Saved successfully!"), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (result >= 2) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            txt("لم يكتمل التصدير. تأكد أن الملف بصيغة AAC أو H.264/HEVC.", "Export incomplete. Verify AAC audio or H.264/HEVC video."),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
