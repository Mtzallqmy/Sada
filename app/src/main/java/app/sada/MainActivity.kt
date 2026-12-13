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

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model by viewModels<PlayerModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val s by model.state.collectAsState()
            val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
                model.load(it)
            }
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF22D3EE), secondary = Color(0xFFB9A2FF),
                surface = Color(0xFF0B1020), onSurface = Color(0xFFF8FAFC)
            )) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("صدى  Sada", style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary)
                            Button(onClick = { picker.launch(arrayOf("audio/*","video/*")) },
                                enabled = !s.busy && s.player != null) { Text(stringResource(R.string.open)) }
                        }
                        s.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                        if (s.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (s.items.isEmpty()) {
                            Spacer(Modifier.height(64.dp))
                            Text(stringResource(R.string.welcome))
                        } else PlayerPanel(s)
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
            AndroidView(factory = { PlayerView(it).apply {
                controllerShowTimeoutMs = 0
                controllerHideOnTouch = false
            } }, update = { it.player = p }, onRelease = { it.player = null },
                modifier = Modifier.fillMaxWidth().height(if (s.audioOnly) 130.dp else 240.dp))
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
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF191F39))) {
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
            }.padding(vertical = 16.dp), color = if (selected) MaterialTheme.colorScheme.primary else Color.White)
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
