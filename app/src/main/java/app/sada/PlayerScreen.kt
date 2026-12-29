package app.sada

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.util.Locale
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerScreen(
    s: Screen,
    model: PlayerModel,
    pipSupported: Boolean,
    onEnterPip: () -> Unit,
    onPickReplace: () -> Unit,
    onPickAppend: () -> Unit,
    onOpenTab: (Int) -> Unit
) {
    val p = s.player ?: return
    val ctx = LocalContext.current
    val c = model.controls
    val isArabic = LocalIsArabic.current
    val currentTitle = s.items.getOrNull(s.index).orEmpty()
    val currentUri = s.currentUri

    val starPrefs = remember { ctx.getSharedPreferences("stars", Context.MODE_PRIVATE) }
    var starred by remember(currentUri) { mutableStateOf(currentUri != null && starPrefs.contains(currentUri)) }
    var videoZoom by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showPlaylistSheet by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Visual Stage (Video viewport OR Acoustic Artwork / Visualizer)
        item {
            if (s.video && !s.audioOnly) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                    ) {
                        AndroidView(
                            factory = { context ->
                                PlayerView(context).apply {
                                    useController = false
                                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                            },
                            update = { view ->
                                view.player = p
                                view.resizeMode = if (videoZoom) {
                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                } else {
                                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                            },
                            onRelease = { it.player = null },
                            modifier = Modifier.fillMaxSize()
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilledTonalIconButton(
                                onClick = { videoZoom = !videoZoom },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                                )
                            ) {
                                Icon(
                                    if (videoZoom) Icons.Rounded.FitScreen else Icons.Rounded.ZoomOutMap,
                                    contentDescription = txt("تبديل أبعاد الفيديو", "Toggle video fit")
                                )
                            }
                            if (pipSupported) {
                                FilledTonalIconButton(
                                    onClick = onEnterPip,
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                                    )
                                ) {
                                    Icon(
                                        Icons.Rounded.PictureInPictureAlt,
                                        contentDescription = txt("نافذة عائمة", "Picture in picture")
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val gradient = Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    )
                )
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .background(gradient)
                    ) {
                        val art = s.inspect?.artwork
                        if (art != null) {
                            Image(
                                bitmap = art.asImageBitmap(),
                                contentDescription = currentTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(164.dp)
                                    .clip(RoundedCornerShape(22.dp))
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                ResonanceVisualizer(
                                    playing = s.playing,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(92.dp)
                                )
                                Spacer(Modifier.height(10.dp))
                                val badge = buildList {
                                    s.inspect?.audioCodec?.takeIf { it.isNotBlank() }?.let(::add)
                                    s.inspect?.bitrateKbps?.takeIf { it > 0 }?.let { add("$it kbps") }
                                    if (s.audioOnly && s.video) add(txt("صوت فقط", "Audio only"))
                                }.joinToString(" • ")
                                if (badge.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                                    ) {
                                        Text(
                                            text = badge,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Track Title, Artist, Favorite, Playlist, and Info actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = buildList {
                        s.inspect?.artist?.takeIf { it.isNotBlank() }?.let(::add)
                        s.inspect?.album?.takeIf { it.isNotBlank() }?.let(::add)
                        s.inspect?.sizeBytes?.takeIf { it > 0 }?.let { add(SadaFormat.fileSize(it, isArabic)) }
                    }.joinToString(" • ")
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = {
                    if (currentUri != null) {
                        if (starred) {
                            starPrefs.edit().remove(currentUri).apply()
                            starred = false
                        } else {
                            starPrefs.edit().putBoolean(currentUri, true).apply()
                            starred = true
                        }
                    }
                }) {
                    Icon(
                        imageVector = if (starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = txt("المفضلة", "Favorite"),
                        tint = if (starred) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { showPlaylistSheet = true }) {
                    Icon(
                        Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = txt("إضافة إلى قائمة", "Add to playlist")
                    )
                }
                IconButton(onClick = { showInfoSheet = true }) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = txt("معلومات الملف", "File info")
                    )
                }
            }
        }

        // 3. Active Status Badges (Sleep Timer / A-B Loop / Skip Silence / Speed)
        item {
            val activeSleep = c.sleep
            val activeSeg = c.segment
            if (activeSleep != null || c.tracks > 0 || activeSeg != null || c.skip || c.eqEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeSleep != null) {
                        var now by remember(activeSleep) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
                        LaunchedEffect(activeSleep) {
                            while (true) {
                                delay(500)
                                now = SystemClock.elapsedRealtime()
                            }
                        }
                        AssistChip(
                            onClick = { onOpenTab(3) },
                            leadingIcon = { Icon(Icons.Rounded.Bedtime, null, Modifier.size(16.dp)) },
                            label = { Text(SadaFormat.clock(activeSleep.left(now))) }
                        )
                    }
                    if (c.tracks > 0) {
                        AssistChip(
                            onClick = { onOpenTab(3) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, Modifier.size(16.dp)) },
                            label = { Text(txt("يتوقف بعد ${c.tracks}", "Stops in ${c.tracks}")) }
                        )
                    }
                    if (activeSeg != null) {
                        AssistChip(
                            onClick = { onOpenTab(2) },
                            leadingIcon = { Icon(Icons.Rounded.Repeat, null, Modifier.size(16.dp)) },
                            label = {
                                val bText = activeSeg.b?.let { SadaFormat.clock(it) } ?: "..."
                                Text("A–B  ${SadaFormat.clock(activeSeg.a)} – $bText")
                            }
                        )
                    }
                    if (c.skip) {
                        AssistChip(
                            onClick = { onOpenTab(2) },
                            leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, Modifier.size(16.dp)) },
                            label = { Text(txt("تخطّي الصمت", "Skip silence")) }
                        )
                    }
                    if (c.eqEnabled) {
                        AssistChip(
                            onClick = { onOpenTab(2) },
                            leadingIcon = { Icon(Icons.Rounded.Equalizer, null, Modifier.size(16.dp)) },
                            label = { Text(txt(c.eqPreset.ar, c.eqPreset.en)) }
                        )
                    }
                }
            }
        }

        // 4. Precision Transport & Seek Slider
        item {
            SectionCard {
                TransportSection(s, c.seekStepSeconds)
            }
        }

        // 5. Quick Action Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = s.audioOnly,
                    onClick = {
                        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !s.audioOnly).build()
                    },
                    leadingIcon = { Icon(Icons.Rounded.Headphones, null, Modifier.size(18.dp)) },
                    label = { Text(stringResource(R.string.music)) }
                )
                FilterChip(
                    selected = s.shuffle,
                    onClick = { p.shuffleModeEnabled = !s.shuffle },
                    leadingIcon = { Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp)) },
                    label = { Text(stringResource(R.string.shuffle)) }
                )
                FilterChip(
                    selected = s.repeat != Player.REPEAT_MODE_OFF,
                    onClick = {
                        p.repeatMode = when (s.repeat) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                            else -> Player.REPEAT_MODE_OFF
                        }
                    },
                    leadingIcon = {
                        Icon(
                            if (s.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            null,
                            Modifier.size(18.dp)
                        )
                    },
                    label = { Text(stringResource(listOf(R.string.off, R.string.one, R.string.all)[s.repeat])) }
                )
                FilterChip(
                    selected = s.speed != 1f || s.pitch != 1f,
                    onClick = { showSpeedSheet = true },
                    leadingIcon = { Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp)) },
                    label = { Text(String.format(Locale.US, "%.2f×", s.speed)) }
                )
            }
        }

        // 6. Queue Header + Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "${stringResource(R.string.queue)} (${s.items.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onPickAppend, enabled = !s.busy) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(txt("إضافة", "Add"))
                    }
                    TextButton(onClick = onPickReplace, enabled = !s.busy) {
                        Text(txt("تبديل", "Replace"))
                    }
                    if (s.items.isNotEmpty()) {
                        IconButton(onClick = { model.clearQueue() }) {
                            Icon(
                                Icons.Rounded.DeleteSweep,
                                contentDescription = txt("تفريغ القائمة", "Clear queue"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // 7. Interactive Queue Items
        itemsIndexed(s.items) { index, title ->
            val selected = index == s.index
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        p.seekToDefaultPosition(index)
                        p.prepare()
                        p.play()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier.size(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            SadaBrandMark(playing = s.playing, modifier = Modifier.size(22.dp))
                        } else {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (s.items.size > 1) {
                        IconButton(
                            onClick = { model.moveInQueue(index, index - 1) },
                            enabled = index > 0,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowUp, txt("تحريك لأعلى", "Move up"), Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { model.moveInQueue(index, index + 1) },
                            enabled = index < s.items.lastIndex,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, txt("تحريك لأسفل", "Move down"), Modifier.size(18.dp))
                        }
                    }
                    IconButton(
                        onClick = { model.removeFromQueue(index) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            txt("إزالة من القائمة", "Remove"),
                            Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    // Speed & Pitch Quick BottomSheet
    if (showSpeedSheet) {
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    txt("السرعة والنبرة", "Speed & Pitch"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { spd ->
                        FilterChip(
                            selected = kotlin.math.abs(s.speed - spd) < 0.03f,
                            onClick = { p.playbackParameters = PlaybackParameters(QueuePolicy.parameter(spd), s.pitch) },
                            label = { Text(String.format(Locale.US, "%.2f×", spd)) }
                        )
                    }
                }
                DialRow(stringResource(R.string.speed), s.speed, 0.25f..4f) {
                    p.playbackParameters = PlaybackParameters(QueuePolicy.parameter(it), s.pitch)
                }
                DialRow(stringResource(R.string.pitch), s.pitch, 0.5f..2f) {
                    p.playbackParameters = PlaybackParameters(s.speed, QueuePolicy.parameter(it, true))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { p.playbackParameters = PlaybackParameters.DEFAULT }) {
                        Text(stringResource(R.string.reset))
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // File Info ModalBottomSheet
    if (showInfoSheet) {
        ModalBottomSheet(onDismissRequest = { showInfoSheet = false }) {
            val info = s.inspect
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    txt("تفاصيل الملف", "Media details"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                InfoLine(txt("العنوان", "Title"), currentTitle)
                if (!info?.artist.isNullOrBlank()) InfoLine(txt("الفنان / القارئ", "Artist"), info!!.artist)
                if (!info?.album.isNullOrBlank()) InfoLine(txt("الألبوم", "Album"), info!!.album)
                if ((info?.durationMs ?: 0L) > 0L) InfoLine(txt("المدة", "Duration"), SadaFormat.clock(info!!.durationMs))
                if ((info?.sizeBytes ?: 0L) > 0L) InfoLine(txt("الحجم", "File size"), SadaFormat.fileSize(info!!.sizeBytes, isArabic))
                if (!info?.audioCodec.isNullOrBlank()) {
                    val details = buildList {
                        add(info!!.audioCodec)
                        if (info.sampleRateHz > 0) add("${info.sampleRateHz / 1000} kHz")
                        if (info.channels > 0) add(if (info.channels == 1) txt("أحادي", "Mono") else "${info.channels} ch")
                    }.joinToString(" • ")
                    InfoLine(txt("مسار الصوت", "Audio track"), details)
                }
                if (!info?.videoCodec.isNullOrBlank()) {
                    val details = buildList {
                        add(info!!.videoCodec)
                        if (info.videoWidth > 0 && info.videoHeight > 0) add("${info.videoWidth}×${info.videoHeight}")
                    }.joinToString(" • ")
                    InfoLine(txt("مسار الفيديو", "Video track"), details)
                }
                if ((info?.bitrateKbps ?: 0) > 0) InfoLine(txt("معدل البت", "Bitrate"), "${info!!.bitrateKbps} kbps")
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Add To Playlist ModalBottomSheet
    if (showPlaylistSheet && currentUri != null) {
        ModalBottomSheet(onDismissRequest = { showPlaylistSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    txt("إضافة إلى قائمة تشغيل", "Add to playlist"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text(txt("قائمة جديدة...", "New playlist...")) }
                    )
                    FilledTonalButton(
                        enabled = newPlaylistName.isNotBlank(),
                        onClick = {
                            model.createPlaylist(newPlaylistName)
                            newPlaylistName = ""
                        }
                    ) {
                        Text(txt("إنشاء", "Create"))
                    }
                }
                if (s.playlists.isEmpty()) {
                    Text(
                        txt("أنشئ قائمة تشغيل مخصصة لحفظ مقاطعك المفضلة.", "Create a custom playlist to organize your favorite tracks."),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    s.playlists.forEach { summary ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    model.addToPlaylist(summary.playlist.id, currentUri, currentTitle)
                                    showPlaylistSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(summary.playlist.name, fontWeight = FontWeight.Medium)
                                Text(
                                    txt("${summary.trackCount} مقطع", "${summary.trackCount} items"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DialRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, change: (Float) -> Unit) {
    var draft by remember { mutableStateOf<Float?>(null) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                String.format(Locale.US, "%.2f×", draft ?: value),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = (draft ?: value).coerceIn(range),
            onValueChange = { draft = it },
            valueRange = range,
            onValueChangeFinished = { draft?.let(change); draft = null }
        )
    }
}

@Composable
private fun TransportSection(s: Screen, seekStepSeconds: Int) {
    val p = s.player ?: return
    var time by remember(p, s.index) { mutableLongStateOf(p.currentPosition) }
    var duration by remember(p, s.index) { mutableLongStateOf(p.duration) }
    var preview by remember(p, s.index) { mutableStateOf<Float?>(null) }
    var showRemaining by remember { mutableStateOf(false) }

    LaunchedEffect(p, s.index, s.playing) {
        while (p.isConnected) {
            time = p.currentPosition
            duration = p.duration
            delay(if (p.isPlaying) 350L else 900L)
        }
    }

    val seekLabel = stringResource(R.string.seek)
    val shownTime = preview?.toLong() ?: time

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (duration > 0) {
            Slider(
                value = preview ?: time.toFloat().coerceIn(0f, duration.toFloat()),
                onValueChange = { preview = it },
                valueRange = 0f..duration.toFloat(),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = seekLabel },
                onValueChangeFinished = {
                    preview?.let {
                        time = it.toLong()
                        p.seekTo(time)
                    }
                    preview = null
                }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    SadaFormat.clock(shownTime),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (showRemaining) "-${SadaFormat.clock((duration - shownTime).coerceAtLeast(0L))}"
                    else SadaFormat.clock(duration),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable { showRemaining = !showRemaining }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { p.seekToPreviousMediaItem() },
                enabled = p.hasPreviousMediaItem()
            ) {
                Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.previous), Modifier.size(28.dp))
            }
            IconButton(
                onClick = { p.seekTo((p.currentPosition - seekStepSeconds * 1000L).coerceAtLeast(0L)) }
            ) {
                Icon(Icons.Rounded.Replay10, "-${seekStepSeconds}s", Modifier.size(26.dp))
            }
            FilledIconButton(
                onClick = {
                    if (p.isPlaying) p.pause() else {
                        if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition()
                        if (p.playbackState == Player.STATE_IDLE) p.prepare()
                        p.play()
                    }
                },
                modifier = Modifier.size(64.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = if (s.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (s.playing) R.string.pause else R.string.play),
                    modifier = Modifier.size(34.dp)
                )
            }
            IconButton(
                onClick = {
                    val target = p.currentPosition + seekStepSeconds * 1000L
                    p.seekTo(if (duration > 0) target.coerceAtMost(duration) else target)
                }
            ) {
                Icon(Icons.Rounded.Forward10, "+${seekStepSeconds}s", Modifier.size(26.dp))
            }
            IconButton(
                onClick = { p.seekToNextMediaItem() },
                enabled = p.hasNextMediaItem()
            ) {
                Icon(Icons.Rounded.SkipNext, stringResource(R.string.next), Modifier.size(28.dp))
            }
        }
    }
}
