package app.sada

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.*
import androidx.media3.ui.PlayerView
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model by viewModels<PlayerModel>()

    private var pip by mutableStateOf(false)

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode,newConfig)
        pip = isInPictureInPictureMode
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            val s by model.state.collectAsState()
            val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
                model.load(it)
            }
            var page by remember { mutableIntStateOf(0) }
            var incoming by remember { mutableStateOf(if (savedInstanceState == null) runCatching { intent.incoming() }.getOrDefault(emptyList()) else emptyList()) }
            LaunchedEffect(s.busy,s.player) {
                if (!s.busy && s.player != null && incoming.isNotEmpty()) {
                    model.load(incoming,true)
                    incoming = emptyList()
                }
            }
            val prefs = remember { getSharedPreferences("appearance",MODE_PRIVATE) }
            var theme by remember { mutableIntStateOf(prefs.getInt("theme",0)) }
            var menu by remember { mutableStateOf(false) }
            SideEffect {
                androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).isAppearanceLightStatusBars = theme==1
            }
            MaterialTheme(colorScheme = if(theme==1) lightColorScheme(
                primary=Color(0xFF6235BB), secondary=Color(0xFF00687A),
                surface=Color(0xFFF8FAFC),onSurface=Color(0xFF0B1020)
            ) else darkColorScheme(
                primary = Color(0xFF22D3EE), secondary = Color(0xFFB9A2FF),
                surface = if(theme==2) Color.Black else Color(0xFF0B1020), onSurface = Color(0xFFF8FAFC)
            )) {
                if (pip && s.video) {
                    AndroidView(factory={ PlayerView(it).apply { useController=false } },
                        modifier=Modifier.fillMaxSize(),update={ it.player=s.player },onRelease={it.player=null})
                } else Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label("صدى","Sada"), style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary)
                            Box {
                                TextButton(onClick={menu=true}) { Text(label("المظهر","Theme")) }
                                DropdownMenu(expanded=menu,onDismissRequest={menu=false}) {
                                    listOf(label("ليلي","Midnight"),label("فاتح","Light"),"AMOLED").forEachIndexed { i,name ->
                                        DropdownMenuItem(text={Text(name)},onClick={
                                            theme=i
                                            prefs.edit().putInt("theme",i).apply()
                                            menu=false
                                        })
                                    }
                                }
                            }
                            Button(onClick = { page=0; picker.launch(arrayOf("audio/*","video/*")) },
                                enabled = !s.busy && s.player != null) { Text(stringResource(R.string.open)) }
                        }
                        s.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                        if (s.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        val pages = listOf(label("المشغّل","Player"),label("المكتبة","Library")) +
                            if (s.items.isEmpty()) emptyList() else listOf(label("المؤقت","Timer"),label("الصوت","Studio"),label("التحرير","Edit"))
                        Options(pages,page) { page=it }
                        if (page != 0 && s.items.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Text(s.items.getOrNull(s.index).orEmpty(),Modifier.weight(1f).clickable { page=0 },maxLines=1,overflow=TextOverflow.Ellipsis)
                                TextButton(onClick={s.player?.let { if(it.isPlaying) it.pause() else it.play() }}) {
                                    Text(stringResource(if(s.playing) R.string.pause else R.string.play))
                                }
                            }
                        }
                        androidx.activity.compose.BackHandler(enabled=page!=0) { page=0 }
                        if (page==1) Shelf(model) { page=0 }
                        else if (s.items.isEmpty()) {
                            Spacer(Modifier.height(64.dp))
                            Text(stringResource(R.string.welcome))
                        } else when(page) {
                            2 -> TimerPanel(model.controls)
                            3 -> Studio(s,model.controls)
                            4 -> Editor(s)
                            else -> {
                                if (s.video && packageManager.hasSystemFeature("android.software.picture_in_picture")) {
                                    TextButton(onClick={ runCatching { enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().build()) } }) {
                                        Text(label("نافذة عائمة","Picture in picture"))
                                    }
                                }
                                PlayerPanel(s)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun PlayerPanel(s: Screen) {
    val p = s.player ?: return
    LazyColumn(Modifier.widthIn(max = 680.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(s.items.getOrNull(s.index).orEmpty(), style = MaterialTheme.typography.titleLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (s.video && !s.audioOnly) {
                AndroidView(factory = { PlayerView(it).apply { useController = false } },
                    update = { it.player = p }, onRelease = { it.player = null },
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f/9f))
            }
            Transport(s)
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(s.audioOnly, {
                    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,!s.audioOnly).build()
                }, { Text(stringResource(R.string.music)) })
                FilterChip(s.shuffle, { p.shuffleModeEnabled = !s.shuffle },
                    { Text(stringResource(R.string.shuffle)) })
                FilterChip(s.repeat != 0, { p.repeatMode = when(s.repeat) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                    Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                    else -> Player.REPEAT_MODE_OFF
                } }, { Text(stringResource(listOf(R.string.off,R.string.one,R.string.all)[s.repeat])) })
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Dial(R.string.speed,s.speed,.25f..4f) {
                        p.playbackParameters = PlaybackParameters(QueuePolicy.parameter(it),s.pitch)
                    }
                    Dial(R.string.pitch,s.pitch,.5f..2f) {
                        p.playbackParameters = PlaybackParameters(s.speed,QueuePolicy.parameter(it,true))
                    }
                    TextButton(onClick = { p.playbackParameters = PlaybackParameters.DEFAULT }) {
                        Text(stringResource(R.string.reset))
                    }
                }
            }
        }
        item { Text(stringResource(R.string.queue),style = MaterialTheme.typography.titleMedium) }
        itemsIndexed(s.items) { index, title ->
            val selected = index == s.index
            Text("${index+1}   $title", Modifier.fillMaxWidth().clickable {
                p.seekToDefaultPosition(index)
                p.prepare()
                p.play()
            }.padding(vertical = 16.dp), color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun Dial(label: Int, value: Float, range: ClosedFloatingPointRange<Float>, change: (Float)->Unit) {
    var draft by remember { mutableStateOf<Float?>(null) }
    Text(stringResource(label) + "   %.2f×".format(draft ?: value))
    Slider((draft ?: value).coerceIn(range), { draft = it }, valueRange = range,
        onValueChangeFinished = { draft?.let(change); draft = null })
}

private fun clock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

@Composable
private fun Transport(s: Screen) {
    val p = s.player ?: return
    var time by remember(p,s.index) { mutableLongStateOf(p.currentPosition) }
    var duration by remember(p,s.index) { mutableLongStateOf(p.duration) }
    var preview by remember(p,s.index) { mutableStateOf<Float?>(null) }
    LaunchedEffect(p,s.index,s.playing) {
        while (p.isConnected) {
            time = p.currentPosition
            duration = p.duration
            delay(if (p.isPlaying) 500L else 1200L)
        }
    }
    val seekLabel = stringResource(R.string.seek)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        if (duration > 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(clock(preview?.toLong() ?: time))
                Text(clock(duration))
            }
            Slider(value = preview ?: time.toFloat().coerceIn(0f,duration.toFloat()),
                onValueChange = { preview = it }, valueRange = 0f..duration.toFloat(),
                modifier = Modifier.semantics { contentDescription = seekLabel },
                onValueChangeFinished = {
                    preview?.let { time = it.toLong(); p.seekTo(time) }
                    preview = null
                })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { p.seekToPreviousMediaItem() }, enabled = p.hasPreviousMediaItem()) {
                Text(stringResource(R.string.previous))
            }
            Button(onClick = {
                if (p.isPlaying) p.pause() else {
                    if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition()
                    if (p.playbackState == Player.STATE_IDLE) p.prepare()
                    p.play()
                }
            }) { Text(stringResource(if (s.playing) R.string.pause else R.string.play)) }
            TextButton(onClick = { p.seekToNextMediaItem() }, enabled = p.hasNextMediaItem()) {
                Text(stringResource(R.string.next))
            }
        }
    }
}
