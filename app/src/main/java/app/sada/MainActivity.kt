package app.sada

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model by viewModels<PlayerModel>()
    private var pip by mutableStateOf(false)
    private var incomingUris by mutableStateOf<List<android.net.Uri>>(emptyList())

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pip = isInPictureInPictureMode
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val received = runCatching { intent.incoming() }.getOrDefault(emptyList())
        if (received.isNotEmpty()) incomingUris = received
    }

    private fun buildPipParams(autoEnter: Boolean): PictureInPictureParams =
        PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .setAutoEnterEnabled(autoEnter)
            .setSeamlessResizeEnabled(true)
            .build()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        if (savedInstanceState == null) {
            incomingUris = runCatching { intent.incoming() }.getOrDefault(emptyList())
        }

        val pipSupported = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

        setContent {
            val s by model.state.collectAsStateWithLifecycle()
            val prefs = remember { getSharedPreferences("appearance", MODE_PRIVATE) }
            var themeMode by remember { mutableStateOf(SadaThemeMode.fromId(prefs.getInt("theme_v2", 0))) }
            var language by remember { mutableStateOf(AppLanguage.fromId(prefs.getInt("lang", 0))) }
            var page by remember { mutableIntStateOf(0) }
            var showSettingsSheet by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                model.controls.seekStepSeconds = prefs.getInt("seek_step", 10)
            }

            // Android 13+ notification permission prompt once when user starts playing
            val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
            LaunchedEffect(s.playing) {
                if (s.playing && Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("notif_asked", false)) {
                    if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        prefs.edit().putBoolean("notif_asked", true).apply()
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            // Android 12+ auto-PiP when video is actively playing
            LaunchedEffect(s.video, s.playing, s.audioOnly) {
                if (pipSupported) {
                    runCatching {
                        setPictureInPictureParams(buildPipParams(s.video && s.playing && !s.audioOnly))
                    }
                }
            }

            val pickerReplace = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                if (uris.isNotEmpty()) {
                    page = 0
                    model.load(uris)
                }
            }
            val pickerAppend = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                if (uris.isNotEmpty()) model.append(uris)
            }

            LaunchedEffect(s.busy, s.player, incomingUris) {
                if (!s.busy && s.player != null && incomingUris.isNotEmpty()) {
                    model.load(incomingUris, true)
                    incomingUris = emptyList()
                    page = 0
                }
            }

            SadaAppTheme(
                themeMode = themeMode,
                language = language,
                onLightBarsChange = { light ->
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = light
                    controller.isAppearanceLightNavigationBars = light
                }
            ) {
                if (pip && s.video) {
                    AndroidView(
                        factory = { PlayerView(it).apply { useController = false } },
                        modifier = Modifier.fillMaxSize(),
                        update = { it.player = s.player },
                        onRelease = { it.player = null }
                    )
                } else {
                    BackHandler(enabled = page != 0) { page = 0 }

                    Scaffold(
                        topBar = {
                            TopAppBar(
                                title = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        SadaBrandMark(playing = s.playing, modifier = Modifier.size(28.dp))
                                        Column {
                                            Text(
                                                txt("صدى", "Sada"),
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                },
                                actions = {
                                    IconButton(onClick = { showSettingsSheet = true }) {
                                        Icon(
                                            Icons.Rounded.Palette,
                                            contentDescription = txt("المظهر والإعدادات", "Appearance & Settings")
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { pickerReplace.launch(arrayOf("audio/*", "video/*")) },
                                        enabled = !s.busy && s.player != null,
                                        shape = RoundedCornerShape(14.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier.padding(end = 8.dp)
                                    ) {
                                        Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.open))
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.surface
                                )
                            )
                        },
                        bottomBar = {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (page != 0 && s.items.isNotEmpty()) {
                                    MiniPlayerBar(
                                        s = s,
                                        onExpand = { page = 0 }
                                    )
                                }
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    val destinations = listOf(
                                        Triple(0, Icons.Rounded.PlayCircle, txt("المشغّل", "Player")),
                                        Triple(1, Icons.Rounded.LibraryMusic, txt("المكتبة", "Library")),
                                        Triple(2, Icons.Rounded.Equalizer, txt("الاستوديو", "Studio")),
                                        Triple(3, Icons.Rounded.Bedtime, txt("المؤقت", "Timer")),
                                        Triple(4, Icons.Rounded.ContentCut, txt("التحرير", "Edit"))
                                    )
                                    destinations.forEach { (idx, icon, labelText) ->
                                        NavigationBarItem(
                                            selected = page == idx,
                                            onClick = { page = idx },
                                            icon = { Icon(icon, contentDescription = labelText) },
                                            label = { Text(labelText, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            s.error?.let { errRes ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Rounded.WarningAmber, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                        Text(
                                            stringResource(errRes),
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                            if (s.busy) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }

                            when (page) {
                                1 -> Shelf(model = model, s = s, onSelect = { page = 0 })
                                2 -> Studio(s = s, model = model)
                                3 -> TimerPanel(c = model.controls)
                                4 -> Editor(s = s, controls = model.controls)
                                else -> {
                                    if (s.items.isEmpty()) {
                                        EmptyStateView(
                                            icon = Icons.Rounded.GraphicEq,
                                            title = txt("أهلاً بك في صدى", "Welcome to Sada"),
                                            subtitle = stringResource(R.string.welcome),
                                            primaryLabel = stringResource(R.string.open),
                                            onPrimaryClick = { pickerReplace.launch(arrayOf("audio/*", "video/*")) },
                                            secondaryLabel = txt("تصفح مكتبة الجهاز", "Browse device library"),
                                            onSecondaryClick = { page = 1 }
                                        )
                                    } else {
                                        PlayerScreen(
                                            s = s,
                                            model = model,
                                            pipSupported = pipSupported,
                                            onEnterPip = {
                                                runCatching { enterPictureInPictureMode(buildPipParams(true)) }
                                            },
                                            onPickReplace = { pickerReplace.launch(arrayOf("audio/*", "video/*")) },
                                            onPickAppend = { pickerAppend.launch(arrayOf("audio/*", "video/*")) },
                                            onOpenTab = { page = it }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Appearance, Language & Preferences ModalBottomSheet
                    if (showSettingsSheet) {
                        ModalBottomSheet(onDismissRequest = { showSettingsSheet = false }) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Text(
                                    txt("المظهر والإعدادات", "Appearance & Preferences"),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )

                                // Themes
                                Text(txt("السمة والألوان", "Theme"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SadaThemeMode.entries.forEach { mode ->
                                        val selected = themeMode == mode
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    themeMode = mode
                                                    prefs.edit().putInt("theme_v2", mode.id).apply()
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .background(mode.swatchSurface),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(14.dp)
                                                            .clip(CircleShape)
                                                            .background(mode.swatchPrimary)
                                                    )
                                                }
                                                Text(
                                                    txt(mode.ar, mode.en),
                                                    modifier = Modifier.weight(1f),
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                )
                                                if (selected) {
                                                    Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                        }
                                    }
                                }

                                // Language
                                Text(txt("لغة الواجهة", "App Language"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    AppLanguage.entries.forEach { lang ->
                                        FilterChip(
                                            selected = language == lang,
                                            onClick = {
                                                language = lang
                                                prefs.edit().putInt("lang", lang.id).apply()
                                            },
                                            label = { Text(txt(lang.ar, lang.en)) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                // Seek step
                                Text(txt("مدة القفز للأمام والخلف", "Seek jump interval"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(5, 10, 15, 30).forEach { step ->
                                        FilterChip(
                                            selected = model.controls.seekStepSeconds == step,
                                            onClick = {
                                                model.controls.seekStepSeconds = step
                                                prefs.edit().putInt("seek_step", step).apply()
                                            },
                                            label = { Text(txt("$step ث", "${step}s")) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                HorizontalDivider()
                                Text(
                                    text = txt(
                                        "صدى ${BuildConfig.VERSION_NAME} • أندرويد 12+ • معمارية 64-بت • بدون إنترنت",
                                        "Sada ${BuildConfig.VERSION_NAME} • Android 12+ • 64-bit • Offline"
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerBar(s: Screen, onExpand: () -> Unit) {
    val p = s.player ?: return
    var progress by remember(p, s.index) { mutableFloatStateOf(0f) }
    LaunchedEffect(p, s.index, s.playing) {
        while (p.isConnected) {
            val dur = p.duration
            progress = if (dur > 0) (p.currentPosition.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
            delay(if (p.isPlaying) 500L else 1200L)
        }
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clickable(onClick = onExpand),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SadaBrandMark(playing = s.playing, modifier = Modifier.size(22.dp))
                Text(
                    text = s.items.getOrNull(s.index).orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        if (p.isPlaying) p.pause() else {
                            if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition()
                            if (p.playbackState == Player.STATE_IDLE) p.prepare()
                            p.play()
                        }
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (s.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(if (s.playing) R.string.pause else R.string.play),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = { p.seekToNextMediaItem() },
                    enabled = p.hasNextMediaItem(),
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = stringResource(R.string.next))
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
    }
}
